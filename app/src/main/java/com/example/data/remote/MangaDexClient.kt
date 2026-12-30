package com.example.data.remote

import android.util.Log
import com.example.domain.FuzzySearchEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.floor

data class MangaDexReleaseInfo(
    val releasedChapters: Int?,
    val totalVolumes: Int?,
    val matchedTitle: String = "",
    val mangaDexId: String = "",
    val status: String = "unknown"
)

/**
 * Lightweight public MangaDex REST client used purely as a cached fallback
 * when AniList returns `chapters: null` for ongoing Manga/Manhwa/Novels.
 * Enforces mandatory User-Agent, fuzzy title verification, gentle rate limiting,
 * HTTP 429 cooldown, and coroutine-cancellable OkHttp requests.
 */
class MangaDexClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build(),
    private val rateLimiter: ProviderRateLimiter = ProviderRateLimiter(300L)
) {
    @Volatile
    private var cooldownUntilMs: Long = 0L

    fun isCoolingDown(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs < cooldownUntilMs

    private fun setCooldownSeconds(seconds: Long) {
        val clamped = seconds.coerceIn(5L, 90L)
        cooldownUntilMs = System.currentTimeMillis() + clamped * 1_000L
    }

    suspend fun fetchReleasedChapterInfo(
        title: String,
        altTitles: List<String> = emptyList()
    ): MangaDexReleaseInfo? = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.length < 2 || isCoolingDown()) return@withContext null

        val match = findBestMangaMatch(cleanTitle, altTitles) ?: return@withContext null
        val aggregateEn = fetchAggregate(match.id, englishOnly = true)
        val aggregate = if (aggregateEn != null && (aggregateEn.first != null || aggregateEn.second != null)) {
            aggregateEn
        } else {
            fetchAggregate(match.id, englishOnly = false)
        }

        val bestChapters = listOfNotNull(match.lastChapter, aggregate?.first)
            .filter { it in 1..4999 }
            .maxOrNull()
        val bestVolumes = aggregate?.second?.takeIf { it in 1..999 }

        if (bestChapters == null && bestVolumes == null) {
            return@withContext null
        }

        MangaDexReleaseInfo(
            releasedChapters = bestChapters,
            totalVolumes = bestVolumes,
            matchedTitle = match.title,
            mangaDexId = match.id,
            status = match.status
        )
    }

    /**
     * Fetches the highest spoiler-safe MangaDex volume cover (`.512.jpg`) strictly where
     * `volume <= maxVolume`. Never leaks future volume covers.
     */
    suspend fun fetchVolumeCoverUrl(
        title: String,
        maxVolume: Int,
        altTitles: List<String> = emptyList(),
        existingMangaDexId: String? = null
    ): String? = withContext(Dispatchers.IO) {
        if (maxVolume <= 0 || isCoolingDown()) return@withContext null
        val mangaId = existingMangaDexId?.trim()?.takeIf { it.isNotBlank() }
            ?: findBestMangaMatch(title.trim(), altTitles)?.id
            ?: return@withContext null
        val encodedId = URLEncoder.encode(mangaId, "UTF-8")
        val json = executeGet("$BASE_URL/cover?manga%5B%5D=$encodedId&limit=100&order%5Bvolume%5D=desc")
            ?: return@withContext null
        parseSafeVolumeCoverUrl(json, mangaId, maxVolume)
    }

    internal data class MangaCandidate(
        val id: String,
        val title: String,
        val lastChapter: Int?,
        val status: String = "unknown"
    )

    private suspend fun findBestMangaMatch(
        queryTitle: String,
        altTitles: List<String>
    ): MangaCandidate? {
        val encoded = URLEncoder.encode(queryTitle, "UTF-8")
        val url = "$BASE_URL/manga?title=$encoded&limit=5&order%5Brelevance%5D=desc"
        val json = executeGet(url) ?: return null
        return parseBestCandidateJson(json, queryTitle, altTitles)
    }

    private suspend fun fetchAggregate(
        mangaDexId: String,
        englishOnly: Boolean
    ): Pair<Int?, Int?>? {
        if (mangaDexId.isBlank() || isCoolingDown()) return null
        val query = if (englishOnly) "?translatedLanguage%5B%5D=en" else ""
        val url = "$BASE_URL/manga/$mangaDexId/aggregate$query"
        val json = executeGet(url) ?: return null
        return parseAggregateJson(json)
    }

    private suspend fun executeGet(url: String): String? {
        if (isCoolingDown()) return null
        rateLimiter.awaitSlot()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        return try {
            httpClient.newCall(request).awaitResponse().use { response ->
                if (response.code == 429) {
                    val retry = response.header("X-RateLimit-Retry-After")?.toLongOrNull()
                        ?: response.header("Retry-After")?.toLongOrNull()
                        ?: 15L
                    // X-RateLimit-Retry-After on MangaDex may be epoch seconds
                    val delaySec = if (retry > 1_000_000_000L) {
                        (retry - (System.currentTimeMillis() / 1_000L)).coerceAtLeast(5L)
                    } else retry
                    setCooldownSeconds(delaySec)
                    Log.w("NOVA_MANGADEX", "Rate limited (429); cooling down ${delaySec}s")
                    return null
                }
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w("NOVA_MANGADEX", "Request failed: ${t.message}")
            null
        }
    }

    companion object {
        const val BASE_URL = "https://api.mangadex.org"
        private const val USER_AGENT = "AnimeTrackerNova/1.0 (https://github.com/anime-tracker-nova)"
        private const val MIN_TITLE_MATCH_SCORE = 68

        /**
         * Pure parser + fuzzy title verifier (unit-testable offline).
         * Rejects weak matches so spin-offs/anthologies never poison released counts.
         */
        internal fun parseBestCandidateJson(
            rawJson: String,
            queryTitle: String,
            queryAltTitles: List<String> = emptyList()
        ): MangaCandidate? = runCatching {
            val root = JSONObject(rawJson)
            val data = root.optJSONArray("data") ?: return@runCatching null
            val queryVariants = (listOf(queryTitle) + queryAltTitles)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase(Locale.ROOT) }

            var best: MangaCandidate? = null
            var bestScore = 0

            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val attrs = obj.optJSONObject("attributes") ?: continue

                val titles = mutableListOf<String>()
                attrs.optJSONObject("title")?.let { titleObj ->
                    titleObj.keys().forEach { k ->
                        titleObj.optString(k).takeIf { it.isNotBlank() }?.let { titles.add(it) }
                    }
                }
                attrs.optJSONArray("altTitles")?.let { arr ->
                    for (j in 0 until arr.length()) {
                        val altObj = arr.optJSONObject(j) ?: continue
                        altObj.keys().forEach { k ->
                            altObj.optString(k).takeIf { it.isNotBlank() }?.let { titles.add(it) }
                        }
                    }
                }
                val primaryTitle = attrs.optJSONObject("title")?.optString("en")
                    ?.takeIf { it.isNotBlank() }
                    ?: titles.firstOrNull().orEmpty()
                if (primaryTitle.isBlank()) continue

                val score = queryVariants.maxOfOrNull { q ->
                    FuzzySearchEngine.score(q, primaryTitle, titles)
                } ?: 0

                if (score >= MIN_TITLE_MATCH_SCORE && score > bestScore) {
                    val lastChRaw = attrs.optString("lastChapter", "").trim()
                    val lastCh = parsePlausibleChapterNumber(lastChRaw)
                    val rawStatus = attrs.optString("status", "").trim().lowercase(Locale.ROOT)
                    val normStatus = when (rawStatus) {
                        "ongoing" -> "airing"
                        "hiatus" -> "hiatus"
                        "completed" -> "finished"
                        "cancelled" -> "cancelled"
                        else -> "unknown"
                    }
                    bestScore = score
                    best = MangaCandidate(id = id, title = primaryTitle, lastChapter = lastCh, status = normStatus)
                }
            }
            best
        }.getOrNull()

        /**
         * Pure parser for MangaDex `/aggregate` JSON.
         * Extracts highest plausible chapter integer and highest numeric volume count.
         */
        fun parseAggregateJson(rawJson: String): Pair<Int?, Int?>? = runCatching {
            val root = JSONObject(rawJson)
            val volumesObj = root.optJSONObject("volumes") ?: return@runCatching null
            var maxChapter = 0
            var maxVolume = 0

            volumesObj.keys().forEach { volKey ->
                if (!volKey.equals("none", ignoreCase = true)) {
                    val volNum = volKey.toDoubleOrNull()?.let { floor(it).toInt() }
                    if (volNum != null && volNum in 1..999 && volNum > maxVolume) {
                        maxVolume = volNum
                    }
                }
                val volNode = volumesObj.optJSONObject(volKey) ?: return@forEach
                val chaptersObj = volNode.optJSONObject("chapters") ?: return@forEach
                chaptersObj.keys().forEach { chKey ->
                    val parsed = parsePlausibleChapterNumber(chKey)
                    if (parsed != null && parsed > maxChapter) {
                        maxChapter = parsed
                    }
                }
            }

            if (maxChapter == 0 && maxVolume == 0) null
            else (maxChapter.takeIf { it > 0 } to maxVolume.takeIf { it > 0 })
        }.getOrNull()

        /** Parses chapter labels like "245", "245.5" -> 245, ignoring "none" or bogus outliers >= 5000. */
        internal fun parsePlausibleChapterNumber(raw: String): Int? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.equals("none", ignoreCase = true) || trimmed.equals("null", ignoreCase = true)) {
                return null
            }
            val value = trimmed.toDoubleOrNull() ?: return null
            val floored = floor(value).toInt()
            return floored.takeIf { it in 1..4999 }
        }

        /**
         * Pure parser for MangaDex `/cover` JSON.
         * Strictly picks the highest numeric volume strictly `<= maxVolume` (never future volumes).
         */
        internal fun parseSafeVolumeCoverUrl(
            rawJson: String,
            mangaId: String,
            maxVolume: Int
        ): String? = runCatching {
            if (maxVolume <= 0 || mangaId.isBlank()) return@runCatching null
            val data = JSONObject(rawJson).optJSONArray("data") ?: return@runCatching null
            var bestVol = -1
            var bestFile: String? = null
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val attrs = obj.optJSONObject("attributes") ?: continue
                val volRaw = attrs.optString("volume", "").trim()
                val volNum = volRaw.toDoubleOrNull()?.let { floor(it).toInt() } ?: continue
                if (volNum !in 1..maxVolume) continue
                val fileName = attrs.optString("fileName", "").trim().takeIf { it.isNotBlank() && it != "null" }
                    ?: continue
                if (volNum > bestVol) {
                    bestVol = volNum
                    bestFile = fileName
                }
            }
            bestFile?.let { "https://uploads.mangadex.org/covers/$mangaId/$it.512.jpg" }
        }.getOrNull()
    }
}
