package com.example.domain

import com.example.data.local.SeasonUnitEntity
import com.example.data.local.SeasonUnitType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Canonical episode/chapter count confidence status shared across Room, Sync,
 * Rollups, Backup V4, and Compose UI.
 */
enum class EpisodeCountStatus(val wireValue: String) {
    CONFIRMED("CONFIRMED"),
    AIRING_ONGOING("AIRING_ONGOING"),
    ESTIMATED("ESTIMATED"),
    TBA_UNKNOWN("TBA_UNKNOWN");

    companion object {
        fun normalize(raw: String?): EpisodeCountStatus? {
            val clean = raw?.trim()?.uppercase(Locale.US).orEmpty()
            if (clean.isEmpty()) return null
            return when (clean) {
                "CONFIRMED", "FINAL", "EXACT" -> CONFIRMED
                "AIRING_ONGOING", "ONGOING_OPEN", "ONGOING", "RELEASING" -> AIRING_ONGOING
                "ESTIMATED", "ANNOUNCED" -> ESTIMATED
                "TBA_UNKNOWN", "TBA", "UNKNOWN", "TBD" -> TBA_UNKNOWN
                else -> null
            }
        }

        fun normalizeWire(raw: String?): String? = normalize(raw)?.wireValue
    }
}

/**
 * Canonical release-eligibility state shared across all 7 media types:
 * Anime, TV Series, K-Drama, Movies, Manga, Manhwa, and Manhua.
 */
enum class ReleaseEligibilityState(val wireValue: String) {
    RELEASED_COMPLETE("RELEASED_COMPLETE"),
    AIRING_ONGOING("AIRING_ONGOING"),
    UPCOMING_UNRELEASED("UPCOMING_UNRELEASED"),
    HIATUS_TBA("HIATUS_TBA"),
    SPECIALS_ONLY("SPECIALS_ONLY");

    companion object {
        fun normalize(raw: String?): ReleaseEligibilityState? {
            val clean = raw?.trim()?.uppercase(Locale.US).orEmpty()
            if (clean.isEmpty()) return null
            return entries.firstOrNull { it.wireValue == clean }
        }

        fun normalizeWire(raw: String?): String? = normalize(raw)?.wireValue
    }
}

data class StructuralCountMetadata(
    val announcedTotalCours: Int? = null,
    val courNumber: Int? = null,
    val partNumber: Int? = null,
    val plannedReleaseLabel: String? = null
)

data class ResolvedUnitEligibility(
    val episodeCountStatus: EpisodeCountStatus,
    val releaseEligibilityState: ReleaseEligibilityState,
    val verifiedAiredCount: Int?,
    val scheduledUpcomingCount: Int?,
    val safeTotalEpisodes: Int?,
    val announcedTotalCours: Int?,
    val courNumber: Int?,
    val plannedReleaseLabel: String?,
    val isUpcoming: Boolean
)

data class RecapClampResult(
    val targetEpisode: Int,
    val wasClamped: Boolean,
    val reasonTooltip: String? = null
)

/**
 * Single source of truth for release eligibility, structural count parsing,
 * UTC timezone-safe airing checks, and cross-media display rules.
 */
object ReleaseEligibilityResolver {

    private val isoDateRegex = Regex("^(\\d{4})-(\\d{2})-(\\d{2})")
    private val courOfTotalRegex = Regex("(?i)\\bcour\\s*(\\d+)\\s*(?:of|/)\\s*(\\d+)\\b")
    private val partOfTotalRegex = Regex("(?i)\\bpart\\s*(\\d+)\\s*(?:of|/)\\s*(\\d+)\\b")
    private val totalCoursRegex = Regex("(?i)\\b(\\d+)[\\s-]*(?:cours?)\\b")
    private val courSingleRegex = Regex("(?i)\\bcour\\s*(\\d+)\\b")
    private val partSingleRegex = Regex("(?i)\\bpart\\s*(\\d+)\\b")
    private val volumeArcRegex = Regex("(?i)\\b\\d+[\\s-]*(?:volume|vol\\.?)[\\s-]*(?:arc|saga|box|set)\\b")
    private val trilogyRegex = Regex("(?i)\\b(trilogy|duology|tetralogy|three[\\s-]*parts?|3[\\s-]*parts?)\\b")
    private val specialTitleRegex = Regex(
        "(?i)\\b(cast\\s+special|recap\\s+special|talk\\s+special|special\\s+broadcast|" +
            "special\\s+program|behind\\s+the\\s+scenes|making\\s+of|episode\\s+0\\.\\d+|" +
            "intermission\\s+special|narration\\s+special)\\b"
    )
    private val plannedQuarterOrSeasonRegex = Regex(
        "(?i)\\b((?:winter|spring|summer|fall|autumn)\\s+20\\d{2}|q[1-4]\\s+20\\d{2}|20\\d{2})\\b"
    )
    private val tbaPhraseRegex = Regex("(?i)\\b(tba|tbd|to\\s+be\\s+announced|announced|coming\\s+soon|not\\s+yet\\s+aired)\\b")

    /** Returns UTC ISO date string `"yyyy-MM-dd"` for [epochMs]. */
    fun formatUtcIsoDate(epochMs: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(epochMs))
    }

    /**
     * Checks whether a unit or episode is released using exact UTC `airingAt` epoch timestamp
     * whenever provided (e.g. AniList simulcasts), falling back to UTC ISO `air_date <= todayUtc`.
     * Returns `null` when no date/timestamp is available (undated/TBA).
     */
    fun isReleasedUtc(
        airingAtUtcMs: Long?,
        airDateIso: String?,
        nowUtcMs: Long = System.currentTimeMillis()
    ): Boolean? {
        if (airingAtUtcMs != null && airingAtUtcMs > 0L) {
            return airingAtUtcMs <= nowUtcMs
        }
        val cleanDate = airDateIso?.trim().orEmpty()
        val match = isoDateRegex.find(cleanDate) ?: return null
        val normalized = "${match.groupValues[1]}-${match.groupValues[2]}-${match.groupValues[3]}"
        val todayUtc = formatUtcIsoDate(nowUtcMs)
        return normalized <= todayUtc
    }

    /** Extracts structural cour/part/release labels without polluting episode or chapter totals. */
    fun parseStructuralMetadata(
        title: String,
        synopsis: String = "",
        releaseStatusLabel: String? = null,
        airDateIso: String? = null,
        isUpcoming: Boolean = false
    ): StructuralCountMetadata {
        val combined = listOf(title, synopsis).filter { it.isNotBlank() }.joinToString(" · ")
        var courNum: Int? = null
        var totalCours: Int? = null
        var partNum: Int? = null

        courOfTotalRegex.find(combined)?.let {
            courNum = it.groupValues[1].toIntOrNull()
            totalCours = it.groupValues[2].toIntOrNull()
        }
        if (totalCours == null) {
            totalCoursRegex.find(combined)?.let {
                val n = it.groupValues[1].toIntOrNull()
                if (n != null && n in 2..6) totalCours = n
            }
        }
        if (courNum == null) {
            courSingleRegex.find(title)?.let {
                val n = it.groupValues[1].toIntOrNull()
                if (n != null && n in 1..6) courNum = n
            }
        }
        partOfTotalRegex.find(combined)?.let {
            partNum = it.groupValues[1].toIntOrNull()
            if (totalCours == null) {
                val total = it.groupValues[2].toIntOrNull()
                if (total != null && total in 2..6) totalCours = total
            }
        }
        if (partNum == null) {
            partSingleRegex.find(title)?.let {
                val n = it.groupValues[1].toIntOrNull()
                if (n != null && n in 1..12) partNum = n
            }
        }

        val plannedLabel = when {
            !airDateIso.isNullOrBlank() && isUpcoming -> {
                val m = isoDateRegex.find(airDateIso)
                if (m != null) "${m.groupValues[1]}-${m.groupValues[2]}-${m.groupValues[3]}"
                else airDateIso.trim()
            }
            !releaseStatusLabel.isNullOrBlank() && isUpcoming -> {
                releaseStatusLabel.trim().lowercase(Locale.US)
                    .replaceFirstChar { it.uppercase(Locale.US) }
            }
            isUpcoming -> {
                plannedQuarterOrSeasonRegex.find(combined)?.groupValues?.getOrNull(1)
                    ?: if (tbaPhraseRegex.containsMatchIn(combined)) "Announced · TBA" else "TBA"
            }
            else -> null
        }

        return StructuralCountMetadata(
            announcedTotalCours = totalCours,
            courNumber = courNum,
            partNumber = partNum,
            plannedReleaseLabel = plannedLabel
        )
    }

    /** Detects structural phrases that must NEVER be used as episode/chapter totals. */
    fun isLikelyStructuralCountPhrase(text: String, candidateCount: Int?): Boolean {
        if (candidateCount == null || candidateCount !in 2..6) return false
        return totalCoursRegex.containsMatchIn(text) ||
            trilogyRegex.containsMatchIn(text) ||
            volumeArcRegex.containsMatchIn(text)
    }

    /** True for cast specials, recap specials, and season-0 extras excluded from main counts. */
    fun isSpecialOrExtraUnit(seasonNumber: Int, title: String, unitType: String = ""): Boolean {
        if (seasonNumber == 0) return true
        val normType = unitType.trim().uppercase(Locale.US)
        if (normType == "SPECIAL" || normType == "SPECIALS" || normType == "EXTRA") return true
        return specialTitleRegex.containsMatchIn(title)
    }

    /**
     * Resolves canonical eligibility & safe episode/chapter counts from provider metadata.
     * Note: keeps `totalEpisodes` = null / `TBA_UNKNOWN` for undated or future-dated upcoming rows
     * so phantom `0/3` counters never enter the database.
     */
    fun resolveFromProvider(
        mediaType: String,
        seasonNumber: Int,
        title: String,
        rawEpisodeCount: Int?,
        rawAiredCount: Int?,
        airingStatus: String,
        isOngoing: Boolean,
        airDateIso: String?,
        nextAiringAtUtcMs: Long?,
        releaseStatusLabel: String? = null,
        synopsis: String = "",
        nowUtcMs: Long = System.currentTimeMillis()
    ): ResolvedUnitEligibility {
        val statusLower = airingStatus.trim().lowercase(Locale.US)
        val structural = parseStructuralMetadata(
            title = title,
            synopsis = synopsis,
            releaseStatusLabel = releaseStatusLabel,
            airDateIso = airDateIso,
            isUpcoming = statusLower == "upcoming"
        )

        if (isSpecialOrExtraUnit(seasonNumber, title)) {
            return ResolvedUnitEligibility(
                episodeCountStatus = if (rawEpisodeCount != null && rawEpisodeCount > 0) {
                    EpisodeCountStatus.CONFIRMED
                } else EpisodeCountStatus.TBA_UNKNOWN,
                releaseEligibilityState = ReleaseEligibilityState.SPECIALS_ONLY,
                verifiedAiredCount = rawAiredCount?.takeIf { it >= 0 },
                scheduledUpcomingCount = null,
                safeTotalEpisodes = rawEpisodeCount?.takeIf { it > 0 },
                announcedTotalCours = structural.announcedTotalCours,
                courNumber = structural.courNumber,
                plannedReleaseLabel = structural.plannedReleaseLabel,
                isUpcoming = statusLower == "upcoming"
            )
        }

        val releasedByClock = isReleasedUtc(nextAiringAtUtcMs, airDateIso, nowUtcMs)
        val explicitUpcoming = statusLower in setOf("upcoming", "not_yet_released", "planned", "rumored", "in production", "post production")
        val explicitHiatus = statusLower == "hiatus"
        val explicitAiring = isOngoing || statusLower in setOf("airing", "releasing", "ongoing")
        val explicitFinished = statusLower in setOf("finished", "completed", "ended", "released")

        val isPrint = isPrintMedia(mediaType)
        val isUpcoming = when {
            rawAiredCount != null && rawAiredCount > 0 -> false
            explicitUpcoming -> true
            releasedByClock == false && !explicitAiring && !explicitFinished -> true
            else -> false
        }

        val effectivePlannedLabel = if (isUpcoming) {
            structural.plannedReleaseLabel
                ?: parseStructuralMetadata(
                    title = title,
                    synopsis = synopsis,
                    releaseStatusLabel = releaseStatusLabel,
                    airDateIso = airDateIso,
                    isUpcoming = true
                ).plannedReleaseLabel
                ?: "TBA"
        } else null

        if (isUpcoming) {
            return ResolvedUnitEligibility(
                episodeCountStatus = EpisodeCountStatus.TBA_UNKNOWN,
                releaseEligibilityState = ReleaseEligibilityState.UPCOMING_UNRELEASED,
                verifiedAiredCount = 0,
                scheduledUpcomingCount = null,
                safeTotalEpisodes = null, // Never persist placeholder counts on upcoming TBA units
                announcedTotalCours = structural.announcedTotalCours,
                courNumber = structural.courNumber,
                plannedReleaseLabel = effectivePlannedLabel,
                isUpcoming = true
            )
        }

        val sanitizedTotal = rawEpisodeCount?.takeIf { count ->
            count > 0 && !(isPrint && isLikelyStructuralCountPhrase(title, count))
        }
        val state = when {
            explicitHiatus -> ReleaseEligibilityState.HIATUS_TBA
            explicitAiring -> ReleaseEligibilityState.AIRING_ONGOING
            explicitFinished || releasedByClock == true -> ReleaseEligibilityState.RELEASED_COMPLETE
            sanitizedTotal != null -> ReleaseEligibilityState.RELEASED_COMPLETE
            else -> ReleaseEligibilityState.AIRING_ONGOING
        }

        val countStatus = when {
            isPrint && sanitizedTotal == null -> EpisodeCountStatus.AIRING_ONGOING
            state == ReleaseEligibilityState.AIRING_ONGOING && sanitizedTotal == null -> EpisodeCountStatus.AIRING_ONGOING
            state == ReleaseEligibilityState.AIRING_ONGOING && sanitizedTotal != null -> EpisodeCountStatus.ESTIMATED
            state == ReleaseEligibilityState.HIATUS_TBA && sanitizedTotal == null -> EpisodeCountStatus.TBA_UNKNOWN
            sanitizedTotal != null -> EpisodeCountStatus.CONFIRMED
            else -> EpisodeCountStatus.TBA_UNKNOWN
        }

        val verifiedAired = when {
            rawAiredCount != null && rawAiredCount >= 0 -> rawAiredCount
            state == ReleaseEligibilityState.RELEASED_COMPLETE && sanitizedTotal != null -> sanitizedTotal
            state == ReleaseEligibilityState.RELEASED_COMPLETE && mediaType.equals("movie", true) -> 1
            else -> null
        }

        val scheduledUpcoming = if (sanitizedTotal != null && verifiedAired != null && sanitizedTotal > verifiedAired) {
            sanitizedTotal - verifiedAired
        } else null

        return ResolvedUnitEligibility(
            episodeCountStatus = countStatus,
            releaseEligibilityState = state,
            verifiedAiredCount = verifiedAired,
            scheduledUpcomingCount = scheduledUpcoming,
            safeTotalEpisodes = sanitizedTotal,
            announcedTotalCours = structural.announcedTotalCours,
            courNumber = structural.courNumber,
            plannedReleaseLabel = null,
            isUpcoming = false
        )
    }

    /**
     * Strict Null-vs-Zero reconciliation guard (Constraint #1):
     * Clears bogus `totalEpisodes` ONLY when remote/parsed data has CONFIRMED
     * `verifiedAiredCount == 0` (never treats `NULL` as `0`), unit is undated/future/unreleased,
     * AND user progress/notes/recaps are completely empty. Legitimate released 2–3 ep OVAs stay intact.
     */
    fun shouldClearPhantomTotal(
        unit: SeasonUnitEntity,
        hasNotes: Boolean,
        hasRecaps: Boolean,
        nowUtcMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (unit.totalEpisodes == null) return false
        if (unit.verifiedAiredCount != 0) return false // NULL or >= 1 is never cleared
        if (unit.watchedCount > 0 || unit.watchCount > 0 || hasNotes || hasRecaps) return false

        val elig = ReleaseEligibilityState.normalize(unit.releaseEligibilityState)
        val statusLower = unit.airingStatus.trim().lowercase(Locale.US)
        val releasedByClock = isReleasedUtc(unit.nextAiringAt, unit.releaseDate.ifBlank { null }, nowUtcMs)
        val unreleasedOrTba = elig == ReleaseEligibilityState.UPCOMING_UNRELEASED ||
            statusLower in setOf("upcoming", "not_yet_released", "tba", "planned", "rumored") ||
            releasedByClock == null ||
            releasedByClock == false

        return unreleasedOrTba
    }

    /** True when a unit belongs in the active top section of the Season Switcher. */
    fun isUnitActiveForSwitcher(
        unit: SeasonUnitEntity,
        nowUtcMs: Long = System.currentTimeMillis()
    ): Boolean {
        val elig = ReleaseEligibilityState.normalize(unit.releaseEligibilityState)
        if (elig == ReleaseEligibilityState.SPECIALS_ONLY) return false
        if (elig == ReleaseEligibilityState.UPCOMING_UNRELEASED) {
            return unit.watchedCount > 0 || (unit.verifiedAiredCount != null && unit.verifiedAiredCount >= 1)
        }
        val statusLower = unit.airingStatus.trim().lowercase(Locale.US)
        if (unit.verifiedAiredCount == 0 && unit.watchedCount == 0) return false
        if (statusLower == "upcoming" && unit.verifiedAiredCount == null && unit.watchedCount == 0) {
            val released = isReleasedUtc(unit.nextAiringAt, unit.releaseDate.ifBlank { null }, nowUtcMs)
            return released == true
        }
        // Keep legacy pre-sync rows (verifiedAiredCount == null) visible & usable!
        return true
    }

    /** True when a unit belongs in the muted read-only "UPCOMING" section below the divider. */
    fun isUnitUpcomingForSwitcher(
        unit: SeasonUnitEntity,
        nowUtcMs: Long = System.currentTimeMillis()
    ): Boolean {
        val elig = ReleaseEligibilityState.normalize(unit.releaseEligibilityState)
        if (elig == ReleaseEligibilityState.SPECIALS_ONLY) return false
        return !isUnitActiveForSwitcher(unit, nowUtcMs)
    }

    /** Human-readable label for a muted read-only "UPCOMING" row — NEVER renders fake `0/3`. */
    fun formatUpcomingRowLabel(unit: SeasonUnitEntity): String {
        val totalCours = unit.announcedTotalCours
        val courNum = unit.courNumber ?: unit.partNumber.takeIf { it >= 2 }
        val baseLabel = when {
            courNum != null && totalCours != null && totalCours >= 2 -> "Cour $courNum of $totalCours"
            courNum != null && courNum >= 2 -> "S${unit.seasonNumber} · Part $courNum"
            unit.unitType == SeasonUnitType.CANON_MOVIE -> unit.title.ifBlank { "Movie" }
            else -> "S${unit.seasonNumber}"
        }
        val planned = unit.plannedReleaseLabel?.takeIf { it.isNotBlank() } ?: "Announced · TBA"
        return "$baseLabel · $planned"
    }

    /** Formats progress cleanly across all 7 media types without fake totals or empty Volume labels. */
    fun formatProgressLabel(
        mediaType: String,
        watchedCount: Int,
        totalEpisodes: Int?,
        verifiedAiredCount: Int?,
        episodeCountStatus: String?,
        volumesRead: Int? = null,
        totalVolumes: Int? = null
    ): String {
        val isPrint = isPrintMedia(mediaType)
        val isManhwaOrManhua = isManhwaOrManhua(mediaType)
        val status = EpisodeCountStatus.normalize(episodeCountStatus)
        if (isPrint) {
            val chPart = if (totalEpisodes != null && totalEpisodes > 0 && status != EpisodeCountStatus.TBA_UNKNOWN) {
                "CH $watchedCount / $totalEpisodes"
            } else {
                "CH $watchedCount · Ongoing"
            }
            // Omit empty Volume labels on Manhwa/Manhua completely.
            val volPart = if (!isManhwaOrManhua && (totalVolumes != null && totalVolumes > 0 || (volumesRead ?: 0) > 0)) {
                " · Vol ${volumesRead ?: 0}${if (totalVolumes != null && totalVolumes > 0) "/$totalVolumes" else ""}"
            } else ""
            return "$chPart$volPart"
        }
        if (verifiedAiredCount != null && verifiedAiredCount > 0 && (totalEpisodes == null || verifiedAiredCount < totalEpisodes)) {
            return "$watchedCount / $verifiedAiredCount Aired"
        }
        return if (totalEpisodes != null && totalEpisodes > 0 && status != EpisodeCountStatus.TBA_UNKNOWN) {
            "$watchedCount / $totalEpisodes"
        } else {
            "EP $watchedCount · Ongoing"
        }
    }

    /**
     * Clamps auto-recap generation target to `min(watchedCount, verifiedAiredCount)` when
     * `verifiedAiredCount` is known, returning a calm tooltip when progress was bumped ahead.
     */
    fun clampRecapTarget(
        watchedCount: Int,
        verifiedAiredCount: Int?,
        mediaType: String
    ): RecapClampResult {
        if (verifiedAiredCount == null || verifiedAiredCount < 0) {
            return RecapClampResult(targetEpisode = watchedCount.coerceAtLeast(0), wasClamped = false)
        }
        if (watchedCount > verifiedAiredCount) {
            val unitLabel = if (isPrintMedia(mediaType)) "Ch" else "Ep"
            val verb = if (isPrintMedia(mediaType)) "released" else "aired"
            return RecapClampResult(
                targetEpisode = verifiedAiredCount,
                wasClamped = true,
                reasonTooltip = "$unitLabel $watchedCount hasn't $verb yet"
            )
        }
        return RecapClampResult(targetEpisode = watchedCount.coerceAtLeast(0), wasClamped = false)
    }

    fun isPrintMedia(mediaType: String): Boolean {
        val m = mediaType.trim().lowercase(Locale.US)
        return m == "manga" || m == "manhwa" || m == "manhua"
    }

    fun isManhwaOrManhua(mediaType: String): Boolean {
        val m = mediaType.trim().lowercase(Locale.US)
        return m == "manhwa" || m == "manhua"
    }

    fun isUpcomingMovieUnit(
        mediaType: String,
        unit: SeasonUnitEntity,
        nowUtcMs: Long = System.currentTimeMillis()
    ): Boolean {
        val isMovie = mediaType.equals("movie", true) || unit.unitType == SeasonUnitType.CANON_MOVIE
        if (!isMovie) return false
        val elig = ReleaseEligibilityState.normalize(unit.releaseEligibilityState)
        if (elig == ReleaseEligibilityState.UPCOMING_UNRELEASED) return true
        val statusLower = unit.airingStatus.trim().lowercase(Locale.US)
        if (statusLower in setOf("upcoming", "not_yet_released", "planned", "in production", "post production", "rumored")) {
            return true
        }
        val released = isReleasedUtc(unit.nextAiringAt, unit.releaseDate.ifBlank { null }, nowUtcMs)
        return released == false
    }
}
