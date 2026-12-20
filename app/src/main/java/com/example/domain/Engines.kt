package com.example.domain

import java.text.BreakIterator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure text, date & time utilities (Blueprint 4.3, 4.9, D-03, D-39, D-42, D-44).
 */
object NovaTextUtils {
    fun normalizeTitle(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    fun toTitleCaseTag(raw: String): String =
        raw.trim()
            .replace(Regex("\\s+"), " ")
            .split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.lowercase(Locale.ROOT).replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
                }
            }

    fun sanitizePlainText(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        return raw
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("<[^>]*>"), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]"), "")
            .trim()
    }

    /** Grapheme-cluster-safe truncation so emojis and Japanese characters are never cut in half (D-42). */
    fun graphemeSafeTruncate(text: String, maxClusters: Int): String {
        if (text.isEmpty() || maxClusters <= 0) return ""
        val boundary = BreakIterator.getCharacterInstance(Locale.US)
        boundary.setText(text)
        var count = 0
        var end = boundary.first()
        while (end != BreakIterator.DONE && count < maxClusters) {
            val next = boundary.next()
            if (next == BreakIterator.DONE) break
            end = next
            count++
        }
        return if (end in 1 until text.length) text.substring(0, end).trimEnd() + "…" else text
    }

    /** Generates a 1-2 sentence hook (~160 chars) from provider synopsis (F-5). */
    fun buildHook(fullSynopsis: String): String {
        val clean = sanitizePlainText(fullSynopsis)
        if (clean.isEmpty()) return ""
        val sentences = clean.split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }
        val combined = when {
            sentences.isEmpty() -> clean
            sentences.size == 1 -> sentences[0]
            (sentences[0].length + sentences[1].length) <= 170 -> "${sentences[0]} ${sentences[1]}"
            else -> sentences[0]
        }
        return graphemeSafeTruncate(combined, 160)
    }

    fun stripUtf8Bom(raw: String): String =
        if (raw.startsWith("\uFEFF")) raw.removePrefix("\uFEFF") else raw

    fun utcNowMs(): Long = System.currentTimeMillis()

    fun formatReadableDate(epochMs: Long): String {
        val fmt = SimpleDateFormat("MMM d, yyyy", Locale.US)
        fmt.timeZone = TimeZone.getDefault()
        return fmt.format(Date(epochMs))
    }

    fun formatBackupDate(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(epochMs))
    }

    fun formatRelativeCountdown(targetUtcMs: Long, nowUtcMs: Long = utcNowMs()): String {
        val diffMs = targetUtcMs - nowUtcMs
        val absMs = abs(diffMs)
        val mins = absMs / 60_000L
        val hours = mins / 60L
        val days = hours / 24L
        return when {
            diffMs in -3_600_000L..60_000L -> "Airing now"
            diffMs > 0 && hours < 1 -> "Drops in ${mins.coerceAtLeast(1)} min"
            diffMs > 0 && hours < 24 -> "Drops in ${hours}h ${(mins % 60)}m"
            diffMs > 0 && days == 1L -> "Drops tomorrow"
            diffMs > 0 -> "Drops in $days days"
            hours < 24 -> "Aired ${hours.coerceAtLeast(1)}h ago"
            days == 1L -> "Aired yesterday"
            else -> "Aired $days days ago"
        }
    }

    fun formatMinutes(totalMinutes: Int, isEstimated: Boolean = false): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val hours = safe / 60
        val mins = safe % 60
        val raw = when {
            safe == 0 -> "0 min"
            hours == 0 -> "$mins min"
            mins == 0 -> "${hours}h"
            else -> "${hours}h ${mins}m"
        }
        return if (isEstimated && safe > 0) "about $raw" else raw
    }

    fun isSameLocalDay(aUtcMs: Long, bUtcMs: Long): Boolean {
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.US)
        fmt.timeZone = TimeZone.getDefault()
        return fmt.format(Date(aUtcMs)) == fmt.format(Date(bUtcMs))
    }
}

/**
 * Pure Fuzzy Search Engine (Blueprint 3.3, 3.4: finds "One Piece" from "One Peice").
 */
object FuzzySearchEngine {
    fun score(query: String, title: String, altTitles: List<String> = emptyList()): Int {
        val q = NovaTextUtils.normalizeTitle(query)
        if (q.isEmpty()) return 100
        val candidates = (listOf(title) + altTitles).map { NovaTextUtils.normalizeTitle(it) }
        var best = 0
        for (candidate in candidates) {
            if (candidate.isEmpty()) continue
            val candidateScore = when {
                candidate == q -> 100
                candidate.startsWith(q) -> 92
                candidate.contains(q) -> 80
                else -> {
                    val dist = levenshtein(q, candidate)
                    val maxLen = max(q.length, candidate.length).coerceAtLeast(1)
                    val wholeSim = ((1f - dist.toFloat() / maxLen) * 70f).roundToInt()
                    val words = candidate.split(" ")
                    val wordBest = words.maxOfOrNull { word ->
                        val wd = levenshtein(q, word)
                        val wMax = max(q.length, word.length).coerceAtLeast(1)
                        ((1f - wd.toFloat() / wMax) * 75f).roundToInt()
                    } ?: 0
                    val transpositionsMatch = if (isOneTranspositionAway(q, candidate) ||
                        words.any { isOneTranspositionAway(q, it) }
                    ) 74 else 0
                    max(max(wholeSim, wordBest), transpositionsMatch)
                }
            }
            if (candidateScore > best) best = candidateScore
        }
        return best
    }

    fun matches(query: String, title: String, altTitles: List<String> = emptyList()): Boolean {
        if (query.isBlank()) return true
        return score(query, title, altTitles) >= 48
    }

    private fun isOneTranspositionAway(a: String, b: String): Boolean {
        if (a.length != b.length || a.length < 3) return false
        val diffs = a.indices.filter { a[it] != b[it] }
        return diffs.size == 2 &&
            diffs[1] == diffs[0] + 1 &&
            a[diffs[0]] == b[diffs[1]] &&
            a[diffs[1]] == b[diffs[0]]
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            curr.copyInto(prev)
        }
        return prev[b.length]
    }
}

/**
 * Pure Content Classifier & Runtime Resolver (Blueprint Section 10.5).
 */
data class RuntimeResolution(
    val subtype: String,
    val runtimeMin: Int,
    val runtimeSource: String // "provider", "estimated", "user"
)

object ContentClassifierAndRuntimeResolver {
    private val defaultMinutesBySubtype = mapOf(
        "anime_tv" to 24,
        "anime_short" to 10,
        "anime_ona" to 20,
        "anime_ova_special" to 30,
        "anime_movie" to 100,
        "drama_asian" to 60,
        "drama_western" to 45,
        "sitcom_comedy" to 22,
        "animation_western" to 22,
        "documentary" to 50,
        "reality_talk" to 45,
        "miniseries" to 50,
        "movie" to 105,
        "manga" to 10
    )

    private val asianCountries = setOf("KR", "CN", "JP", "TW", "TH", "HK")

    fun classifySubtype(
        mediaType: String,
        providerFormat: String?,
        originCountry: String?,
        genres: List<String>,
        totalEpisodes: Int?
    ): String {
        val type = mediaType.lowercase(Locale.ROOT)
        val fmt = providerFormat?.uppercase(Locale.ROOT).orEmpty()
        val country = originCountry?.uppercase(Locale.ROOT).orEmpty()
        val lowerGenres = genres.map { it.lowercase(Locale.ROOT) }

        return when (type) {
            "manga" -> "manga"
            "movie" -> if (country == "JP" && lowerGenres.any { it.contains("animat") }) "anime_movie" else "movie"
            "anime" -> when (fmt) {
                "MOVIE" -> "anime_movie"
                "ONA" -> "anime_ona"
                "OVA", "SPECIAL" -> "anime_ova_special"
                "TV_SHORT" -> "anime_short"
                else -> "anime_tv"
            }
            else -> when {
                lowerGenres.any { it.contains("documentary") } -> "documentary"
                lowerGenres.any { it.contains("reality") || it.contains("talk") } -> "reality_talk"
                lowerGenres.any { it.contains("animation") || it.contains("kids") } -> "animation_western"
                lowerGenres.any { it.contains("comedy") || it.contains("sitcom") } &&
                    country !in asianCountries -> "sitcom_comedy"
                country in asianCountries -> "drama_asian"
                totalEpisodes != null && totalEpisodes in 2..8 -> "miniseries"
                else -> "drama_western"
            }
        }
    }

    fun resolve(
        mediaType: String,
        providerFormat: String? = null,
        originCountry: String? = null,
        network: String? = null,
        genres: List<String> = emptyList(),
        totalEpisodes: Int? = null,
        providerRuntimeMin: Int? = null,
        userOverrideMin: Int? = null
    ): RuntimeResolution {
        val subtype = classifySubtype(mediaType, providerFormat, originCountry, genres, totalEpisodes)
        // Priority 1: User override
        if (userOverrideMin != null && userOverrideMin > 0) {
            return RuntimeResolution(subtype, userOverrideMin.coerceIn(1, 600), "user")
        }
        // Priority 2/3: Provider length
        if (providerRuntimeMin != null && providerRuntimeMin > 0) {
            return RuntimeResolution(subtype, providerRuntimeMin.coerceIn(1, 600), "provider")
        }
        // Priority 4/5: Subtype default + optional network hint (<= 15 min)
        val base = defaultMinutesBySubtype[subtype] ?: 30
        val networkHint = when {
            network.isNullOrBlank() -> 0
            network.contains("tvN", ignoreCase = true) ||
                network.contains("JTBC", ignoreCase = true) ||
                network.contains("Netflix", ignoreCase = true) && subtype == "drama_asian" -> 5
            network.contains("HBO", ignoreCase = true) && subtype == "drama_western" -> 10
            network.contains("Disney", ignoreCase = true) && subtype == "drama_western" -> -5
            else -> 0
        }.coerceIn(-15, 15)
        return RuntimeResolution(subtype, (base + networkHint).coerceAtLeast(5), "estimated")
    }
}

/**
 * Pure Tracking Engine (Blueprint 3.3, 3.5, 10.4, 10.5, D-24..D-26, D-45..D-47).
 */
data class ProgressStepResult(
    val nextProgress: Int,
    val delta: Int,
    val completedNow: Boolean,
    val movedToWatching: Boolean,
    val ledgerKind: String, // "live", "catchup", "correction"
    val rubberBandedAtLimit: Boolean
)

object TrackingEngine {
    const val ONGOING_MAX = 9999
    const val SEASON_MAX = 99
    const val CATCHUP_THRESHOLD = 3

    fun maxAllowed(total: Int?, isOngoing: Boolean, unlockPlusOne: Boolean = false): Int {
        return when {
            total != null && total > 0 && isOngoing && unlockPlusOne -> (total + 1).coerceAtMost(ONGOING_MAX)
            total != null && total > 0 -> total
            isOngoing -> ONGOING_MAX
            else -> ONGOING_MAX
        }
    }

    fun step(
        currentStatus: String,
        currentProgress: Int,
        targetProgress: Int,
        total: Int?,
        isOngoing: Boolean,
        unlockPlusOne: Boolean = false
    ): ProgressStepResult {
        val safeCurrent = currentProgress.coerceAtLeast(0)
        val upper = maxAllowed(total, isOngoing, unlockPlusOne)
        val clamped = targetProgress.coerceIn(0, upper)
        val rubberBanded = targetProgress > upper && !isOngoing
        val delta = clamped - safeCurrent
        val ledgerKind = when {
            delta < 0 -> "correction"
            delta > CATCHUP_THRESHOLD -> "catchup"
            else -> "live"
        }
        val movedToWatching = currentStatus.equals("watchlist", ignoreCase = true) && safeCurrent == 0 && clamped >= 1
        val completedNow = !isOngoing && total != null && total > 0 && clamped >= total && safeCurrent < total
        return ProgressStepResult(
            nextProgress = clamped,
            delta = delta,
            completedNow = completedNow,
            movedToWatching = movedToWatching,
            ledgerKind = ledgerKind,
            rubberBandedAtLimit = rubberBanded
        )
    }

    fun remainingCount(progress: Int, total: Int?, airedCount: Int?, isOngoing: Boolean): Int? {
        val referenceTotal = when {
            isOngoing && airedCount != null && airedCount > 0 -> airedCount
            total != null && total > 0 -> total
            else -> null
        } ?: return null
        return (referenceTotal - progress).coerceAtLeast(0)
    }

    fun newAiredEpisodes(progress: Int, airedCount: Int?, isOngoing: Boolean): Int {
        if (!isOngoing || airedCount == null || airedCount <= 0) return 0
        return (airedCount - progress).coerceAtLeast(0)
    }

    fun isCaughtUp(progress: Int, airedCount: Int?, total: Int?, isOngoing: Boolean): Boolean {
        if (!isOngoing) return false
        val ref = airedCount ?: total ?: return false
        return ref > 0 && progress >= ref
    }

    fun formatCardCounter(
        mediaType: String,
        season: Int,
        episode: Int,
        totalEpisodes: Int?,
        chapter: Int,
        volume: Int,
        totalChapters: Int?,
        watchCount: Int,
        status: String
    ): String = when (mediaType.lowercase(Locale.ROOT)) {
        "manga" -> buildString {
            append("Ch $chapter")
            if (totalChapters != null && totalChapters > 0) append(" / $totalChapters")
            if (volume > 0) append(" · Vol $volume")
        }
        "movie" -> when {
            watchCount >= 2 -> "Watched x$watchCount"
            status.equals("completed", ignoreCase = true) || watchCount == 1 -> "Watched"
            else -> "Not watched"
        }
        "series" -> buildString {
            append("S${season.toString().padStart(2, '0')} · Ep $episode")
            if (totalEpisodes != null && totalEpisodes > 0) append(" / $totalEpisodes")
        }
        else -> buildString {
            append("Ep $episode")
            if (totalEpisodes != null && totalEpisodes > 0) append(" / $totalEpisodes")
        }
    }

    fun formatTimeLeftLine(
        mediaType: String,
        progress: Int,
        total: Int?,
        airedCount: Int?,
        isOngoing: Boolean,
        runtimeMin: Int,
        runtimeSource: String,
        status: String
    ): String {
        val isEst = runtimeSource == "estimated"
        if (mediaType.equals("movie", ignoreCase = true)) {
            return if (status.equals("completed", ignoreCase = true)) {
                "Finished · ${NovaTextUtils.formatMinutes(runtimeMin, isEst)}"
            } else {
                NovaTextUtils.formatMinutes(runtimeMin, isEst)
            }
        }
        if (isOngoing && isCaughtUp(progress, airedCount, total, true)) {
            return "Caught up"
        }
        val newEps = newAiredEpisodes(progress, airedCount, isOngoing)
        if (isOngoing && newEps > 0) {
            val mins = newEps * runtimeMin
            return "$newEps to catch up · ${NovaTextUtils.formatMinutes(mins, isEst)}"
        }
        val left = remainingCount(progress, total, airedCount, isOngoing)
        return when {
            left == null -> if (isOngoing) "Ongoing" else "Total TBA"
            left == 0 -> "Completed"
            else -> {
                val mins = left * runtimeMin
                val unit = if (mediaType.equals("manga", ignoreCase = true)) "ch" else "left"
                "$left $unit · ${NovaTextUtils.formatMinutes(mins, isEst)}"
            }
        }
    }

    /** Estimates finish date using user's last 14 days of activity (needs >= 3 entries). */
    fun estimateFinishLabel(
        remainingUnits: Int?,
        recentEntriesLast14Days: Int,
        totalUnitsLast14Days: Int,
        nowUtcMs: Long = NovaTextUtils.utcNowMs()
    ): String? {
        if (remainingUnits == null || remainingUnits <= 0) return null
        if (recentEntriesLast14Days < 3 || totalUnitsLast14Days <= 0) return null
        val pacePerDay = totalUnitsLast14Days / 14.0
        if (pacePerDay <= 0.05) return null
        val daysNeeded = (remainingUnits / pacePerDay).coerceAtMost(3650.0)
        val finishMs = nowUtcMs + (daysNeeded * 86_400_000.0).toLong()
        return "Finish by ${NovaTextUtils.formatReadableDate(finishMs)} at your recent pace"
    }
}

/**
 * Pure Status Automation Engine (Blueprint 3.3, 3.12, D-13, D-27, D-35).
 */
object StatusAutomationEngine {
    const val INACTIVITY_REMINDER_MS = 7L * 86_400_000L
    const val AUTO_PAUSE_MS = 45L * 86_400_000L
    const val TRASH_EXPIRY_MS = 60L * 86_400_000L

    fun shouldShowInactivityReminder(
        status: String,
        lastProgressAtUtc: Long,
        dismissedUntilUtc: Long?,
        remindersEnabled: Boolean,
        nowUtcMs: Long = NovaTextUtils.utcNowMs()
    ): Boolean {
        if (!remindersEnabled) return false
        if (!status.equals("watching", ignoreCase = true)) return false
        if (dismissedUntilUtc != null && nowUtcMs < dismissedUntilUtc) return false
        val elapsed = nowUtcMs - lastProgressAtUtc
        return elapsed >= INACTIVITY_REMINDER_MS && elapsed < AUTO_PAUSE_MS
    }

    fun shouldAutoPause(
        status: String,
        lastProgressAtUtc: Long,
        autoPauseEnabled: Boolean,
        nowUtcMs: Long = NovaTextUtils.utcNowMs()
    ): Boolean {
        if (!autoPauseEnabled) return false
        if (!status.equals("watching", ignoreCase = true)) return false
        return (nowUtcMs - lastProgressAtUtc) >= AUTO_PAUSE_MS
    }

    fun shouldResurrectNewSeason(
        status: String,
        lastKnownTotalOrSeason: Int,
        newTotalOrSeason: Int
    ): Boolean {
        return status.equals("completed", ignoreCase = true) && newTotalOrSeason > lastKnownTotalOrSeason
    }
}
