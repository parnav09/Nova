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
import kotlin.math.abs

/**
 * Lightweight public TVmaze REST client strictly used as a secondary local fallback
 * for episode stills when TMDB or AniList lacks an exact verified still.
 *
 * Guardrails:
 * - Proper non-generic User-Agent.
 * - Strict ID (IMDb/TVDB) or high-confidence title + release-year verification.
 * - Exact `(season, number)` episode lookup only — never steals neighboring episodes.
 * - Resolved image URLs stay strictly on-device (`media_asset_refs`) and are never uploaded.
 */
class TvMazeClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build(),
    private val rateLimiter: ProviderRateLimiter = ProviderRateLimiter(350L)
) {
    @Volatile
    private var cooldownUntilMs: Long = 0L

    fun isCoolingDown(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs < cooldownUntilMs

    private fun setCooldownSeconds(seconds: Long) {
        val clamped = seconds.coerceIn(5L, 90L)
        cooldownUntilMs = System.currentTimeMillis() + clamped * 1_000L
    }

    /**
     * Resolves a verified TVmaze episode still URL for exact `(seasonNumber, episodeNumber)`.
     * Returns `null` if no high-confidence match exists or the episode lacks an image.
     */
    suspend fun fetchEpisodeStillUrl(
        title: String,
        seasonNumber: Int,
        episodeNumber: Int,
        releaseYear: Int? = null,
        imdbId: String? = null,
        theTvDbId: Int? = null
    ): String? = withContext(Dispatchers.IO) {
        if (seasonNumber <= 0 || episodeNumber <= 0 || isCoolingDown()) return@withContext null

        val showId = resolveVerifiedShowId(title, releaseYear, imdbId, theTvDbId)
            ?: return@withContext null

        val epUrl = "$BASE_URL/shows/$showId/episodebynumber?season=$seasonNumber&number=$episodeNumber"
        val epJson = executeGet(epUrl) ?: return@withContext null
        parseEpisodeImageUrl(epJson)
    }

    private suspend fun resolveVerifiedShowId(
        title: String,
        releaseYear: Int?,
        imdbId: String?,
        theTvDbId: Int?
    ): Int? {
        // 1. Strict external ID lookup first
        val cleanImdb = imdbId?.trim()?.takeIf { it.startsWith("tt") && it.length >= 7 }
        if (cleanImdb != null) {
            val encoded = URLEncoder.encode(cleanImdb, "UTF-8")
            executeGet("$BASE_URL/lookup/shows?imdb=$encoded")?.let { json ->
                runCatching { JSONObject(json).optInt("id", -1).takeIf { it > 0 } }.getOrNull()
                    ?.let { return it }
            }
        }
        if (theTvDbId != null && theTvDbId > 0) {
            executeGet("$BASE_URL/lookup/shows?thetvdb=$theTvDbId")?.let { json ->
                runCatching { JSONObject(json).optInt("id", -1).takeIf { it > 0 } }.getOrNull()
                    ?.let { return it }
            }
        }
        // 2. High-confidence title + optional year verification
        val cleanTitle = title.trim()
        if (cleanTitle.length < 2) return null
        val encodedTitle = URLEncoder.encode(cleanTitle, "UTF-8")
        val json = executeGet("$BASE_URL/singlesearch/shows?q=$encodedTitle") ?: return null
        return parseVerifiedShowId(json, cleanTitle, releaseYear)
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
                    val retrySec = response.header("Retry-After")?.toLongOrNull() ?: 15L
                    setCooldownSeconds(retrySec)
                    Log.w("NOVA_TVMAZE", "Rate limited (429); cooling down ${retrySec}s")
                    return null
                }
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w("NOVA_TVMAZE", "Request failed: ${t.message}")
            null
        }
    }

    companion object {
        const val BASE_URL = "https://api.tvmaze.com"
        private const val USER_AGENT = "AnimeTrackerNova/1.0 (https://github.com/parnav09/AnimeTrackerNova)"
        private const val MIN_TITLE_MATCH_SCORE = 82

        internal fun parseVerifiedShowId(
            rawJson: String,
            queryTitle: String,
            expectedYear: Int?
        ): Int? = runCatching {
            val obj = JSONObject(rawJson)
            val id = obj.optInt("id", -1)
            if (id <= 0) return@runCatching null
            val name = obj.optString("name", "").trim()
            if (name.isBlank()) return@runCatching null

            val score = FuzzySearchEngine.score(
                queryTitle.trim().lowercase(Locale.ROOT),
                name.lowercase(Locale.ROOT),
                listOf(name)
            )
            if (score < MIN_TITLE_MATCH_SCORE) return@runCatching null

            if (expectedYear != null && expectedYear in 1950..2100) {
                val premieredYear = obj.optString("premiered", "")
                    .take(4)
                    .toIntOrNull()
                if (premieredYear != null && abs(premieredYear - expectedYear) > 1) {
                    return@runCatching null
                }
            }
            id
        }.getOrNull()

        internal fun parseEpisodeImageUrl(rawJson: String): String? = runCatching {
            val obj = JSONObject(rawJson)
            val img = obj.optJSONObject("image") ?: return@runCatching null
            val original = img.optString("original", "").trim().takeIf { it.startsWith("http") }
            val medium = img.optString("medium", "").trim().takeIf { it.startsWith("http") }
            (original ?: medium)?.replaceFirst("http://", "https://")
        }.getOrNull()
    }
}
