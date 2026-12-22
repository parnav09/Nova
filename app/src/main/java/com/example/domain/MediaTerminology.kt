package com.example.domain

import java.util.Locale

/**
 * Single source of truth for medium-aware status, progress, caught-up, and validation copy.
 * Ensures reading formats (Manga / Manhwa / Manhua / Novel / One-Shot) never show video/anime labels.
 */
object MediaTerminology {
    const val EXTREME_JUMP_THRESHOLD = 1500

    private val READING_TYPES = setOf("manga", "manhwa", "manhua", "novel", "one_shot", "oneshot", "comic")

    fun isReading(mediaType: String?): Boolean {
        val norm = mediaType?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return norm in READING_TYPES
    }

    fun isMovie(mediaType: String?): Boolean =
        mediaType?.trim()?.equals("movie", ignoreCase = true) == true

    /** Normalized status badge string: "ONGOING" for reading formats, "AIRING" for video formats. */
    fun statusBadge(mediaType: String?, rawAiringStatus: String?): String {
        val status = rawAiringStatus?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (status.isEmpty() || status == "unknown" || status == "null") return ""
        return when (status) {
            "airing", "releasing", "ongoing", "publishing" ->
                if (isReading(mediaType)) "ONGOING" else "AIRING"
            "finished", "completed", "ended" -> "FINISHED"
            "upcoming", "not_yet_released" -> "UPCOMING"
            "hiatus" -> "HIATUS"
            "cancelled", "canceled" -> "CANCELLED"
            else -> status.uppercase(Locale.ROOT)
        }
    }

    fun progressStatLabel(mediaType: String?): String =
        if (isReading(mediaType)) "Read" else "Watched"

    fun releasedStatLabel(mediaType: String?): String =
        if (isReading(mediaType)) "Released" else "Aired"

    fun fourthStatLabel(
        mediaType: String?,
        hasRemaining: Boolean,
        hasVolumeFallback: Boolean = false
    ): String {
        if (!isReading(mediaType)) return "Time Left"
        return if (!hasRemaining && hasVolumeFallback) "Volumes" else "Remaining"
    }

    fun unitShort(mediaType: String?): String =
        if (isReading(mediaType)) "Ch" else "Ep"

    fun unitSingular(mediaType: String?): String =
        if (isReading(mediaType)) "chapter" else "episode"

    fun unitPlural(mediaType: String?): String =
        if (isReading(mediaType)) "chapters" else "episodes"

    fun caughtUpPill(mediaType: String?, progress: Int, cap: Int): String =
        if (isReading(mediaType)) {
            "Caught up · Ch $progress ($cap released)"
        } else {
            "Caught up · Ep $progress ($cap aired)"
        }

    fun toastCaughtUp(mediaType: String?): String = when {
        isMovie(mediaType) -> "Movie already completed."
        isReading(mediaType) -> "All caught up. Next chapter hasn't released yet."
        else -> "All caught up. Next episode hasn't aired yet."
    }

    fun toastOverCap(mediaType: String?, cap: Int): String = when {
        isMovie(mediaType) -> "Can't exceed movie runtime."
        isReading(mediaType) -> "Only $cap chapters have been released so far."
        else -> "Only $cap episodes have aired so far."
    }

    fun toastFinishedCap(mediaType: String?, total: Int): String = when {
        isMovie(mediaType) -> "Can't exceed movie runtime."
        isReading(mediaType) -> "This title has $total chapters total."
        else -> "This title has $total episodes total."
    }

    fun extremeJumpSubtitle(mediaType: String?, value: Int): String {
        val kind = if (isReading(mediaType)) "released chapter" else "aired episode"
        return "$value is unusually high with no $kind count available yet."
    }

    fun progressFieldLabel(mediaType: String?): String =
        if (isReading(mediaType)) "Chapter" else "Episode"

    fun activeStatusVerb(mediaType: String?): String =
        if (isReading(mediaType)) "Reading" else "Watching"

    fun activeStatusShort(mediaType: String?): String =
        if (isReading(mediaType)) "Reading" else "Watch"

    fun ongoingToggleLabel(mediaType: String?): String =
        if (isReading(mediaType)) "Ongoing / Releasing" else "Ongoing / Currently Airing"

    fun toastOngoingCannotComplete(mediaType: String?): String =
        "This title is still ongoing. Kept in ${activeStatusVerb(mediaType)}."

    fun isUnreleasedStatus(airingStatus: String?): Boolean {
        val norm = airingStatus?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return norm in setOf(
            "upcoming",
            "not_yet_released",
            "unreleased",
            "not yet released",
            "tba",
            "planned",
            "in production",
            "post production",
            "rumored"
        )
    }

    /** Current local calendar day in ISO YYYY-MM-DD format (API 24+ safe). */
    fun todayIsoDate(nowMs: Long = System.currentTimeMillis()): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(java.util.Date(nowMs))
    }

    /**
     * Returns true when a provider/blueprint release date is strictly in the future
     * relative to [todayIso] (supports YYYY-MM-DD, YYYY-MM, and YYYY).
     */
    fun isFutureReleaseDate(releaseDate: String?, todayIso: String = todayIsoDate()): Boolean {
        val clean = releaseDate?.trim().orEmpty()
        if (clean.isBlank() || todayIso.length < 10) return false
        val todayPrefix = todayIso.take(10)
        return when {
            clean.matches(Regex("^\\d{4}-\\d{2}-\\d{2}.*$")) -> clean.take(10) > todayPrefix
            clean.matches(Regex("^\\d{4}-\\d{2}$")) -> clean > todayPrefix.take(7)
            clean.matches(Regex("^\\d{4}$")) -> clean > todayPrefix.take(4)
            else -> false
        }
    }

    /** Authoritative unreleased check combining explicit status flags and future release dates. */
    fun isUnreleased(
        airingStatus: String?,
        releaseDate: String? = null,
        todayIso: String = todayIsoDate()
    ): Boolean = isUnreleasedStatus(airingStatus) || isFutureReleaseDate(releaseDate, todayIso)

    private val shortMonths = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    /** Formats ISO dates as "Dec 17, 2027", "Dec 2027", or "2027" with zero locale drift. */
    fun formatShortDate(raw: String?): String? {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank()) return null
        val fullMatch = Regex("^(\\d{4})-(\\d{2})-(\\d{2})").find(clean)
        if (fullMatch != null) {
            val year = fullMatch.groupValues[1]
            val month = fullMatch.groupValues[2].toIntOrNull()
            val day = fullMatch.groupValues[3].toIntOrNull()
            if (month != null && month in 1..12 && day != null && day in 1..31) {
                return "${shortMonths[month - 1]} $day, $year"
            }
        }
        val ymMatch = Regex("^(\\d{4})-(\\d{2})$").find(clean)
        if (ymMatch != null) {
            val year = ymMatch.groupValues[1]
            val month = ymMatch.groupValues[2].toIntOrNull()
            if (month != null && month in 1..12) {
                return "${shortMonths[month - 1]} $year"
            }
        }
        if (clean.matches(Regex("^\\d{4}$"))) return clean
        return clean.take(10).ifBlank { null }
    }

    fun toastNotReleased(mediaType: String?, isSeason: Boolean = false): String = when {
        isSeason && !isReading(mediaType) && !isMovie(mediaType) -> "This season hasn't aired yet."
        isReading(mediaType) -> "This title hasn't released yet."
        isMovie(mediaType) -> "This movie hasn't released yet."
        else -> "This title hasn't aired yet."
    }
}
