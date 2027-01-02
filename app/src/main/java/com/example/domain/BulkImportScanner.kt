package com.example.domain

import com.example.data.local.BulkImportDraftStore
import com.example.data.local.VaultWorkView
import com.example.data.remote.AniListClient
import com.example.data.remote.ProviderResult
import com.example.data.remote.TmdbClient
import com.example.data.remote.UnifiedMediaSummary
import com.example.ui.components.DraftBounds
import com.example.ui.components.SmartDraftMediaKind
import com.example.ui.components.SmartDraftReducer
import com.example.ui.components.SmartDraftState
import com.example.ui.components.resolveSmartDraftMediaKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.roundToInt

enum class BulkMatchBucket(val label: String) {
    AUTO_MATCHED("Matched"),
    NEEDS_CHECK("Needs Check"),
    ALREADY_ADDED("Already Added"),
    NOT_FOUND("Not Found"),
    FAILED("Failed")
}

enum class BulkScanPhase {
    IDLE,
    SCANNING,
    PAUSED,
    RATE_LIMITED,
    DONE,
    STOPPED
}

enum class BulkReviewTab(val label: String) {
    ALL("All"),
    SHOWS("Shows"),
    MOVIES("Movies"),
    MANGA("Manga"),
    MANHWA("Manhwa"),
    NEEDS_CHECK("Needs Check"),
    ALREADY_ADDED("Already Added")
}

data class BulkCommitUndoSnapshot(
    val createdVaultIds: List<String>,
    val enqueuedTimelineKeys: Set<String>,
    val restoredDraftItems: List<BulkScannedItem>,
    val skippedDuplicates: Int = 0
)

data class BulkCommitBanner(
    val message: String,
    val createdIds: List<String>,
    val isUndone: Boolean = false,
    val undoSnapshot: BulkCommitUndoSnapshot? = null
)

data class BulkCandidate(
    val summary: UnifiedMediaSummary,
    val mediaKind: SmartDraftMediaKind,
    val confidence: Float,
    val year: String,
    val isUnverified: Boolean = false
) {
    val providerKey: String get() = "${summary.source}:${summary.providerId}"
}

data class BulkSeasonOption(
    val seasonNumber: Int,
    val label: String,
    val summary: UnifiedMediaSummary,
    val mediaKind: SmartDraftMediaKind,
    val year: String,
    val episodeCount: Int?,
    val isOngoing: Boolean,
    val isUnreleased: Boolean,
    val alreadyInVaultId: String? = null,
    val partNumber: Int? = null
) {
    val selectionKey: String get() = "${seasonNumber}_${partNumber ?: 1}"
}

data class BulkFranchiseLookupResult(
    val baseTitle: String,
    val alternatives: List<BulkCandidate>,
    val seasonOptions: List<BulkSeasonOption>,
    val isLoading: Boolean = false
) {
    val countByKind: Map<SmartDraftMediaKind, Int>
        get() = alternatives.groupingBy { it.mediaKind }.eachCount()

    fun firstForKind(kind: SmartDraftMediaKind): BulkCandidate? =
        alternatives.firstOrNull { it.mediaKind == kind }
}

data class BulkScannedItem(
    val id: String,
    val rawLine: String,
    val cleanTitle: String,
    val bucket: BulkMatchBucket,
    val selectedCandidate: BulkCandidate?,
    val candidates: List<BulkCandidate>,
    val mediaKind: SmartDraftMediaKind,
    val status: String, // "watchlist" | "watching" | "completed"
    val progress: Int,
    val volume: Int,
    val selectedSeasons: List<Int>,
    val hintBadge: String?,
    val alreadyInVaultItemId: String? = null,
    val fromCachePrePass: Boolean = false,
    val needsReason: String? = null,
    val selected: Boolean = false,
    val contentRuleTag: String? = null,
    val hintScore: Int? = null
) {
    val isSelectable: Boolean get() = bucket != BulkMatchBucket.ALREADY_ADDED && selectedCandidate != null

    /**
     * Structurally decoupled conversion into SmartDraftState.
     * Guarantees Movie runtime NEVER inherits Anime/Series episode counts and never invents fake durations.
     */
    fun toSmartDraftState(): SmartDraftState = buildSmartDraftStateFor(
        summary = selectedCandidate?.summary,
        mediaKind = mediaKind,
        status = status,
        progress = progress,
        volume = volume
    )

    fun matchesTab(
        tab: BulkReviewTab,
        showsSubChip: BulkShowsSubChip = BulkShowsSubChip.ALL
    ): Boolean = when (tab) {
        BulkReviewTab.ALL -> true
        BulkReviewTab.SHOWS -> when (showsSubChip) {
            BulkShowsSubChip.ALL -> mediaKind == SmartDraftMediaKind.ANIME ||
                mediaKind == SmartDraftMediaKind.SERIES ||
                mediaKind == SmartDraftMediaKind.KDRAMA
            BulkShowsSubChip.LIVE_ACTION -> mediaKind == SmartDraftMediaKind.SERIES
            BulkShowsSubChip.ANIME -> mediaKind == SmartDraftMediaKind.ANIME
            BulkShowsSubChip.KDRAMA -> mediaKind == SmartDraftMediaKind.KDRAMA
        }
        BulkReviewTab.MOVIES -> mediaKind == SmartDraftMediaKind.MOVIE
        BulkReviewTab.MANGA -> mediaKind == SmartDraftMediaKind.MANGA
        BulkReviewTab.MANHWA -> mediaKind == SmartDraftMediaKind.MANHWA
        BulkReviewTab.NEEDS_CHECK -> bucket == BulkMatchBucket.NEEDS_CHECK || bucket == BulkMatchBucket.NOT_FOUND || bucket == BulkMatchBucket.FAILED
        BulkReviewTab.ALREADY_ADDED -> bucket == BulkMatchBucket.ALREADY_ADDED
    }
}

/**
 * Shared pure builder producing decoupled `DraftBounds` (`Movie`, `Reading`, `Episodic`)
 * strictly from the selected real provider summary.
 */
fun buildSmartDraftStateFor(
    summary: UnifiedMediaSummary?,
    mediaKind: SmartDraftMediaKind,
    status: String,
    progress: Int,
    volume: Int
): SmartDraftState {
    val isMovie = mediaKind == SmartDraftMediaKind.MOVIE
    val isReading = mediaKind.isReading
    val airingStatus = summary?.airingStatus.orEmpty()
    val isOngoing = if (isMovie) false else (summary?.isOngoing == true)
    val isHiatus = !isMovie && airingStatus.contains("hiatus", ignoreCase = true)
    val total = when {
        isMovie -> null
        isReading -> summary?.totalChapters
        else -> summary?.totalEpisodes
    }
    val releaseDate = summary?.releaseDate.orEmpty()
    val isUnreleased = summary != null && TrackingEngine.isUnreleased(
        airingStatus = airingStatus,
        isOngoing = isOngoing,
        airedCount = null,
        total = total,
        releaseDate = releaseDate
    )
    val bounds: DraftBounds = when {
        isMovie -> {
            val summaryIsTrueMovie = summary != null && (
                summary.mediaType.equals("movie", ignoreCase = true) ||
                    summary.providerFormat.equals("MOVIE", ignoreCase = true)
                )
            DraftBounds.Movie(
                durationMinutes = if (summaryIsTrueMovie) summary?.runtimeMin?.takeIf { it > 0 } else null,
                isUnreleased = isUnreleased
            )
        }
        isReading -> {
            val released = summary?.nextAiringEp?.takeIf { it > 1 }?.minus(1)
            val maxCh = if (isUnreleased) 0 else total ?: released
            DraftBounds.Reading(
                maxChapters = maxCh,
                knownTotalChapters = if (isOngoing || isHiatus) null else total,
                isOngoing = isOngoing,
                isHiatus = isHiatus,
                isUnreleased = isUnreleased
            )
        }
        else -> {
            val aired = summary?.nextAiringEp?.takeIf { it > 1 }?.minus(1)
            val maxEp = when {
                isUnreleased -> 0
                isOngoing && aired != null && aired > 0 -> aired
                else -> total ?: aired
            }
            DraftBounds.Episodic(
                maxEpisodes = maxEp,
                knownTotalEpisodes = if (isOngoing || isHiatus) null else total,
                isOngoing = isOngoing,
                isHiatus = isHiatus,
                isUnreleased = isUnreleased
            )
        }
    }
    val effectiveCap = when (bounds) {
        is DraftBounds.Movie -> if (bounds.isUnreleased) 0 else bounds.durationMinutes
        is DraftBounds.Reading -> if (bounds.isUnreleased) 0 else bounds.maxChapters
        is DraftBounds.Episodic -> if (bounds.isUnreleased) 0 else bounds.maxEpisodes
    }
    val clampedProgress = when {
        isUnreleased -> 0
        isMovie && effectiveCap == null -> progress.coerceAtLeast(0)
        effectiveCap != null && effectiveCap >= 0 -> progress.coerceIn(0, effectiveCap)
        else -> progress.coerceAtLeast(0)
    }
    return SmartDraftState(
        mediaKind = mediaKind,
        status = if (isUnreleased) "watchlist" else status,
        progress = clampedProgress,
        maxAvailable = effectiveCap,
        knownTotal = when (bounds) {
            is DraftBounds.Movie -> if (bounds.isUnreleased) null else bounds.durationMinutes
            is DraftBounds.Reading -> if (bounds.isOngoing || bounds.isHiatus) null else bounds.knownTotalChapters
            is DraftBounds.Episodic -> if (bounds.isOngoing || bounds.isHiatus) null else bounds.knownTotalEpisodes
        },
        volume = volume,
        isOngoing = isOngoing,
        isHiatus = isHiatus,
        isUnreleased = isUnreleased,
        releaseDate = releaseDate,
        bounds = bounds
    )
}

data class BulkScanUiState(
    val phase: BulkScanPhase = BulkScanPhase.IDLE,
    val rawPastedText: String = "",
    val voiceChips: List<String> = emptyList(),
    val totalCount: Int = 0,
    val scannedCount: Int = 0,
    val etaLabel: String = "",
    val cooldownRemainingSec: Int = 0,
    val statusMessage: String? = null,
    val cappedOutCount: Int = 0,
    val dedupedCount: Int = 0,
    val items: List<BulkScannedItem> = emptyList(),
    val contentRuleState: BulkContentRuleState = BulkContentRuleState(),
    val deltaToastMessage: String? = null
) {
    val autoMatchedCount: Int get() = items.count { it.bucket == BulkMatchBucket.AUTO_MATCHED }
    val needsCheckCount: Int get() = items.count { it.bucket == BulkMatchBucket.NEEDS_CHECK }
    val alreadyAddedCount: Int get() = items.count { it.bucket == BulkMatchBucket.ALREADY_ADDED }
    val notFoundCount: Int get() = items.count { it.bucket == BulkMatchBucket.NOT_FOUND }
    val failedCount: Int get() = items.count { it.bucket == BulkMatchBucket.FAILED }
    val retryFailedCount: Int get() = items.count {
        it.bucket == BulkMatchBucket.FAILED || it.bucket == BulkMatchBucket.NOT_FOUND
    }
    val selectedCount: Int get() = items.count { it.selected && it.isSelectable }
    val verifiedSelectableCount: Int get() = items.count {
        it.bucket == BulkMatchBucket.AUTO_MATCHED && it.selectedCandidate != null && !it.toSmartDraftState().effectiveIsUnreleased
    }
    val isActiveOrPaused: Boolean
        get() = phase == BulkScanPhase.SCANNING ||
            phase == BulkScanPhase.PAUSED ||
            phase == BulkScanPhase.RATE_LIMITED
}

/**
 * Pure batch status override & season classification helpers reusable in unit tests.
 */
object BulkBatchLogic {
    private val NON_MAIN_SEASON_REGEX = Regex(
        """(?i)\b(?:ova|ona|special|specials|recap|movie|film|prologue|epilogue|pilot|picture\s+drama|minis|chibi)\b"""
    )
    private val SPLIT_COUR_PART_REGEX = Regex(
        """(?i)\b(?:part|cour)\s*([2-9])\b|\b(?:second|2nd)\s+(?:half|cour)\b|\bk[oō]hen\b|後編"""
    )
    private val SEASON_BADGE_REGEX = Regex("""(?i)^S\d+(?:\s*P\d+)?$""")
    private val EXPLICIT_SEASON_NUM_REGEX = Regex(
        """(?i)\b(?:season|s\.?)\s*(\d{1,2})\b|\b(\d{1,2})(?:st|nd|rd|th)\s+season\b"""
    )
    private val ROMAN_SEASON_SUFFIX = Regex(
        """(?i)(?:\s|^)(ii|iii|iv|v|vi)\s*$"""
    )
    private val CONNECTOR_MULTIPLY_GLYPH = Regex("""(?<=[A-Za-z0-9])\s*[×✕✖]\s*(?=[A-Za-z0-9])""")
    private val CONNECTOR_ASCII_X = Regex("""(?<=[A-Za-z0-9])\s+[xX]\s+(?=[A-Za-z0-9])""")

    /**
     * Neutralizes mid-title connector `x`/`×`/`✕`/`✖` (both spaced like `"Spy x Family"`
     * and unspaced like `"Spy×Family"`) strictly for season-number probing so shared
     * Roman-numeral regexes never misread `x` as Season 10. Original display titles stay intact.
     */
    fun sanitizeConnectorXForSeasonProbe(raw: String): String =
        raw
            .replace(CONNECTOR_MULTIPLY_GLYPH, " ")
            .replace(CONNECTOR_ASCII_X, " ")

    /** Strict badge test — avoids false positives like `"Special".contains("S")`. */
    fun isSeasonBadge(badge: String?): Boolean =
        !badge.isNullOrBlank() && SEASON_BADGE_REGEX.matches(badge.trim())

    /** Formats e.g. `S1`, `S2`, `S3`, or `S3 P2` consistently for Bulk-only season UI. */
    fun formatSeasonPartLabel(seasonNumber: Int, partNumber: Int? = null): String =
        if (partNumber != null && partNumber >= 2) "S$seasonNumber P$partNumber" else "S$seasonNumber"

    /** True when a raw provider candidate lacks poster, release date, overview, counts, AND ratings/votes. */
    fun isMetadataGhost(summary: UnifiedMediaSummary): Boolean {
        val hasPoster = !summary.posterUrl.isNullOrBlank()
        val hasDate = summary.releaseDate.trim().let { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        val hasSynopsis = summary.synopsis.trim().let { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        val hasVotes = (summary.voteCount ?: 0) > 0
        val hasRating = (summary.publicRating ?: 0f) > 0f
        val hasCounts = (summary.totalEpisodes ?: 0) > 0 || (summary.totalChapters ?: 0) > 0 || (summary.runtimeMin ?: 0) > 0
        return !hasPoster && !hasDate && !hasSynopsis && !hasVotes && !hasRating && !hasCounts
    }

    /**
     * Hides metadata-empty ghost entries whenever at least 1 real verified match exists.
     * Only when ZERO real matches exist are ghosts kept, explicitly marked `isUnverified = true`.
     */
    fun filterGhostCandidates(candidates: List<BulkCandidate>): List<BulkCandidate> {
        if (candidates.isEmpty()) return emptyList()
        val verified = candidates.filterNot { isMetadataGhost(it.summary) }
        return if (verified.isNotEmpty()) {
            verified
        } else {
            candidates.map { it.copy(isUnverified = true) }
        }
    }

    fun applyBatchStatusOverride(
        items: List<BulkScannedItem>,
        targetIds: Set<String>,
        requestedStatus: String
    ): List<BulkScannedItem> = items.map { item ->
        if (item.id !in targetIds || !item.isSelectable) return@map item
        val next = SmartDraftReducer.applyManualStatus(item.toSmartDraftState(), requestedStatus).state
        item.copy(
            status = next.status,
            progress = next.progress
        )
    }

    fun removeCommitted(
        items: List<BulkScannedItem>,
        committedDraftIds: Set<String>
    ): List<BulkScannedItem> = items.filterNot { it.id in committedDraftIds }

    /** Rejects TMDB season_number == 0 Specials, Movies, OVAs, ONAs, Recaps, and Specials from numbered Season slots. */
    fun isMainNumberedSeasonWork(summary: UnifiedMediaSummary): Boolean {
        if (summary.seasonNumber == 0) return false
        val fmt = summary.providerFormat?.uppercase(Locale.ROOT).orEmpty()
        if (fmt in setOf("MOVIE", "OVA", "ONA", "SPECIAL", "MUSIC")) return false
        val t = summary.title
        if (NON_MAIN_SEASON_REGEX.containsMatchIn(t)) return false
        return true
    }

    /** Detects split-cour / second-half / Kouhen continuation markers (never maps them to a brand-new season number). */
    fun extractExplicitPartNumber(summary: UnifiedMediaSummary): Int? {
        val fromEngine = FranchiseSeasonEngine.extractPartNumberFromAny(
            title = summary.title,
            altTitles = buildList {
                summary.englishTitle?.let(::add)
                summary.romajiTitle?.let(::add)
                addAll(summary.altTitles)
            }
        )
        if (fromEngine != null && fromEngine >= 2) return fromEngine
        val names = buildList {
            add(summary.title)
            summary.englishTitle?.let(::add)
            summary.romajiTitle?.let(::add)
            addAll(summary.altTitles)
        }
        for (n in names) {
            val m = SPLIT_COUR_PART_REGEX.find(n) ?: continue
            val digit = m.groupValues.getOrNull(1)?.toIntOrNull()
            return digit?.takeIf { it >= 2 } ?: 2
        }
        return null
    }

    /** Extract explicit season number if present (delegating to read-only FranchiseSeasonEngine + altTitles, ignoring S0). */
    fun extractExplicitSeasonNumber(summary: UnifiedMediaSummary): Int? {
        if (!isMainNumberedSeasonWork(summary)) return null
        if (summary.seasonNumber == 0) return null
        summary.seasonNumber?.takeIf { it in 1..40 }?.let { return it }
        val rawAlts = buildList {
            summary.englishTitle?.let(::add)
            summary.romajiTitle?.let(::add)
            addAll(summary.altTitles)
        }
        val probedTitle = sanitizeConnectorXForSeasonProbe(summary.title)
        val probedAlts = rawAlts.map(::sanitizeConnectorXForSeasonProbe)
        val fromEngine = FranchiseSeasonEngine.extractSeasonNumberFromAny(probedTitle, probedAlts)
        if (fromEngine != null && fromEngine in 1..40) return fromEngine
        val names = listOf(probedTitle) + probedAlts
        for (n in names) {
            val m = EXPLICIT_SEASON_NUM_REGEX.find(n)
            if (m != null) {
                val parsed = (m.groupValues[1].ifBlank { m.groupValues[2] }).toIntOrNull()
                if (parsed != null && parsed in 1..40) return parsed
            }
            val r = ROMAN_SEASON_SUFFIX.find(n.trim())
            if (r != null) {
                when (r.groupValues[1].lowercase(Locale.ROOT)) {
                    "ii" -> return 2
                    "iii" -> return 3
                    "iv" -> return 4
                    "v" -> return 5
                    "vi" -> return 6
                }
            }
        }
        return null
    }

    private fun sortableReleaseDate(raw: String): String {
        val cleaned = raw.trim()
        if (cleaned.isBlank() || cleaned.equals("null", ignoreCase = true)) return "9999-99-99"
        return when {
            cleaned.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) -> cleaned
            cleaned.matches(Regex("^\\d{4}-\\d{2}$")) -> "$cleaned-28"
            cleaned.matches(Regex("^\\d{4}$")) -> "$cleaned-12-31"
            else -> cleaned.take(10).ifBlank { "9999-99-99" }
        }
    }

    /**
     * Build clean, chronological released-first season & split-cour options (S1, S2, S3, S3 P2…)
     * mirroring `FranchiseTimelineResolver`'s ordering without modifying shared resolvers.
     * Strictly locks to exact `preferredKind` (zero cross-kind bleed) and drops TMDB S0 Specials.
     */
    fun buildMainSeasonOptions(
        baseTitle: String,
        pool: List<UnifiedMediaSummary>,
        preferredKind: SmartDraftMediaKind,
        activeItems: List<VaultWorkView>
    ): List<BulkSeasonOption> {
        if (preferredKind == SmartDraftMediaKind.MOVIE || preferredKind.isReading) return emptyList()
        val headCompact = BulkTitleParser.compactSpacingKey(BulkTitleParser.extractCoreFranchiseHead(baseTitle))
        if (headCompact.length < 2) return emptyList()

        val matchingSeries = pool.filter { s ->
            if (!isMainNumberedSeasonWork(s)) return@filter false
            if (isMetadataGhost(s)) return@filter false
            val resolvedType = ContentClassifierAndRuntimeResolver.resolveMediaType(
                source = s.source,
                rawType = s.mediaType,
                rawFormat = s.providerFormat,
                durationMin = s.runtimeMin,
                fallbackMediaType = s.mediaType
            )
            val kind = resolveSmartDraftMediaKind(resolvedType, s.originCountry, s.genres, s.providerFormat)
            // Strict exact kind match prevents K-Drama / Live-Action / Anime cross-kind bleed
            if (kind != preferredKind) return@filter false
            val candHead = BulkTitleParser.compactSpacingKey(BulkTitleParser.extractCoreFranchiseHead(s.title))
            val candFull = BulkTitleParser.compactSpacingKey(s.title)
            val engHead = s.englishTitle?.let { BulkTitleParser.compactSpacingKey(BulkTitleParser.extractCoreFranchiseHead(it)) }.orEmpty()
            val romHead = s.romajiTitle?.let { BulkTitleParser.compactSpacingKey(BulkTitleParser.extractCoreFranchiseHead(it)) }.orEmpty()
            candHead == headCompact || engHead == headCompact || romHead == headCompact ||
                (headCompact.length >= 4 && candFull.startsWith(headCompact))
        }.distinctBy { "${it.source}:${it.providerId}" }

        if (matchingSeries.isEmpty()) return emptyList()

        fun isUpcomingSummary(s: UnifiedMediaSummary): Boolean = TrackingEngine.isUnreleased(
            airingStatus = s.airingStatus,
            isOngoing = s.isOngoing,
            airedCount = null,
            total = s.totalEpisodes,
            releaseDate = s.releaseDate
        )

        // Released-first, strictly chronological comparator (fixes S1 dropping behind S2/S3!)
        val sorted = matchingSeries.sortedWith(
            compareBy<UnifiedMediaSummary>(
                { if (isUpcomingSummary(it)) 1 else 0 },
                { sortableReleaseDate(it.releaseDate) },
                { if (it.providerFormat.equals("TV", ignoreCase = true)) 0 else 1 },
                { extractExplicitSeasonNumber(it) ?: 99 },
                { extractExplicitPartNumber(it) ?: 0 },
                { it.providerId.toIntOrNull() ?: Int.MAX_VALUE }
            )
        )

        val assigned = LinkedHashMap<String, BulkSeasonOption>()
        var currentSeason = 0
        var currentPart = 1

        for ((idx, s) in sorted.withIndex()) {
            val explicitSeason = extractExplicitSeasonNumber(s)
            val explicitPart = extractExplicitPartNumber(s)
            val (sNum, pNum) = when {
                idx == 0 -> {
                    val base = explicitSeason ?: 1
                    val pt = explicitPart ?: 1
                    currentSeason = base
                    currentPart = pt
                    base to pt
                }
                explicitPart != null && explicitPart >= 2 && (explicitSeason == null || explicitSeason == currentSeason) -> {
                    val resolvedPt = if (explicitPart > currentPart) explicitPart else currentPart + 1
                    currentPart = resolvedPt
                    currentSeason to resolvedPt
                }
                explicitSeason != null && explicitSeason == currentSeason -> {
                    val nextPt = currentPart + 1
                    currentPart = nextPt
                    currentSeason to nextPt
                }
                explicitSeason != null && explicitSeason > currentSeason -> {
                    currentSeason = explicitSeason
                    currentPart = explicitPart ?: 1
                    currentSeason to currentPart
                }
                else -> {
                    currentSeason += 1
                    currentPart = 1
                    currentSeason to 1
                }
            }

            val dedupeKey = "${sNum}_${pNum}"
            if (dedupeKey in assigned) continue

            val year = s.releaseDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
            val isUnrel = isUpcomingSummary(s)
            val vaultHit = activeItems.firstOrNull { v ->
                (v.source.equals(s.source, true) && v.providerId == s.providerId && v.mediaType == preferredKind.coreMediaType) ||
                    (pNum == 1 && BulkTitleParser.compactSpacingKey(BulkTitleParser.extractCoreFranchiseHead(v.title)) == headCompact &&
                        v.season == sNum && v.mediaType == preferredKind.coreMediaType)
            }
            val effectivePart = pNum.takeIf { it >= 2 }
            assigned[dedupeKey] = BulkSeasonOption(
                seasonNumber = sNum,
                label = formatSeasonPartLabel(sNum, effectivePart),
                summary = s.copy(mediaType = preferredKind.coreMediaType, seasonNumber = sNum),
                mediaKind = preferredKind,
                year = year,
                episodeCount = s.totalEpisodes?.takeIf { it > 0 },
                isOngoing = s.isOngoing && !isUnrel,
                isUnreleased = isUnrel,
                alreadyInVaultId = vaultHit?.id,
                partNumber = effectivePart
            )
        }
        return assigned.values.sortedWith(
            compareBy<BulkSeasonOption>({ it.seasonNumber }, { it.partNumber ?: 1 })
        )
    }
}

/**
 * ViewModel-hosted Bulk Import scanner (`viewModelScope`).
 *
 * Guarantees:
 * - Zero Gemini / Auto-Recap calls anywhere.
 * - Initial wave stays fast & rate-limit safe (`AniListClient <= 26 req/min` / `1,350ms` spacing).
 * - Progressive 3-tier fallback ladder runs ONLY on weak / `Not Found` matches.
 * - Multi-season hints like `(Season 1, 2)` auto-expand into separate review cards with stable
 *   `{baseId}:s{N}` IDs, per-season Vault checks, released-only auto-selection, and post-expansion
 *   `400`-entry soft cap notice.
 * - Cross-media franchise lookups are strictly lazy, on-demand, and cached in memory per base title.
 */
class BulkImportScanner(
    private val scope: CoroutineScope,
    private val aniList: AniListClient,
    private val tmdb: TmdbClient,
    private val posterWidthProvider: () -> Int = { 342 },
    private val onDraftDirty: (BulkImportDraftStore.BulkDraftPayload) -> Unit = {},
    private val onQueueEmptied: () -> Unit = {}
) {
    companion object {
        const val AUTO_MATCH_THRESHOLD = 0.72f
        const val AMBIGUITY_TIE_GAP = 0.12f
        const val MAX_CANDIDATES = 15
        private const val RATE_LIMIT_BACKOFF_SEC = 18
        private const val ETA_MIN_SAMPLES = 3
        private const val MIN_REQUEST_SPACING_MS = 1_350L
    }

    private val _state = MutableStateFlow(BulkScanUiState())
    val state: StateFlow<BulkScanUiState> = _state.asStateFlow()

    private var scanJob: Job? = null
    private var deltaJob: Job? = null
    private var deltaToastJob: Job? = null
    private var pausedFlag: Boolean = false
    private var currentEntries: List<BulkTitleParser.ParsedBulkEntry> = emptyList()
    private var nextIndexToScan: Int = 0
    private var cachedVaultSnapshot: List<VaultWorkView> = emptyList()
    private var cachedPoolSnapshot: List<UnifiedMediaSummary> = emptyList()
    private val durationWindowMs = ArrayDeque<Long>()

    // Lazy in-memory cache per normalized base franchise head (never populated eagerly!)
    private val franchiseLookupCache = ConcurrentHashMap<String, List<UnifiedMediaSummary>>()

    // Rich imported metadata (score, status, progress, format) preserved across file import -> scan
    private val importedHintsByKey = LinkedHashMap<String, BulkTitleParser.ParsedBulkEntry>()

    fun updateInputText(text: String) {
        _state.update { it.copy(rawPastedText = text) }
        emitDraftSnapshot()
    }

    /**
     * Loads parsed entries from a TXT/CSV/MAL XML/AniList JSON file into the draft text box
     * while preserving rich parsed metadata (`hintStatus`, `hintEpisode`/`Chapter`/`Volume`,
     * `hintScore`, `requestedSeasons`, `hintFormatTag`) for the upcoming scan.
     */
    fun applyImportedFileLines(
        formattedLines: List<String>,
        richEntries: List<BulkTitleParser.ParsedBulkEntry>,
        replaceExisting: Boolean,
        summaryMessage: String?,
        cappedOutCount: Int = 0
    ) {
        if (replaceExisting) {
            importedHintsByKey.clear()
        }
        richEntries.forEach { entry ->
            val prev = importedHintsByKey[entry.normalizedKey]
            importedHintsByKey[entry.normalizedKey] = if (prev == null) {
                entry
            } else {
                val mergedSeasons = (prev.effectiveSeasons + entry.effectiveSeasons).distinct().sorted()
                entry.copy(
                    id = prev.id,
                    requestedSeasons = if (mergedSeasons.size > 1) mergedSeasons else entry.requestedSeasons,
                    hintSeasonStart = mergedSeasons.firstOrNull() ?: entry.hintSeasonStart ?: prev.hintSeasonStart,
                    hintSeasonEnd = mergedSeasons.lastOrNull()?.takeIf { it > (mergedSeasons.firstOrNull() ?: 0) }
                        ?: entry.hintSeasonEnd ?: prev.hintSeasonEnd,
                    hintEpisode = entry.hintEpisode ?: prev.hintEpisode,
                    hintChapter = entry.hintChapter ?: prev.hintChapter,
                    hintVolume = entry.hintVolume ?: prev.hintVolume,
                    hintStatus = entry.hintStatus ?: prev.hintStatus,
                    hintFormatTag = entry.hintFormatTag ?: prev.hintFormatTag,
                    hintYear = entry.hintYear ?: prev.hintYear,
                    hintScore = entry.hintScore ?: prev.hintScore
                )
            }
        }
        _state.update { cur ->
            val nextText = if (replaceExisting) {
                formattedLines.joinToString("\n")
            } else {
                val existingLines = cur.rawPastedText
                    .replace("\r\n", "\n")
                    .replace('\r', '\n')
                    .split('\n')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                val seenKeys = mutableSetOf<String>()
                existingLines.forEach { line ->
                    BulkTitleParser.parseSingleLine(line, "k")?.normalizedKey?.let { seenKeys.add(it) }
                }
                cur.voiceChips.forEach { chip ->
                    BulkTitleParser.parseSingleLine(chip, "v")?.normalizedKey?.let { seenKeys.add(it) }
                }
                val novelLines = formattedLines.filter { line ->
                    val key = BulkTitleParser.parseSingleLine(line, "f")?.normalizedKey ?: return@filter false
                    seenKeys.add(key)
                }
                (existingLines + novelLines).joinToString("\n")
            }
            cur.copy(
                rawPastedText = nextText,
                voiceChips = if (replaceExisting) emptyList() else cur.voiceChips,
                statusMessage = summaryMessage,
                cappedOutCount = cappedOutCount
            )
        }
        emitDraftSnapshot()
    }

    fun addVoiceChips(phrases: List<String>) {
        val cleaned = phrases.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return
        _state.update { cur ->
            val merged = (cur.voiceChips + cleaned).distinctBy { it.lowercase(Locale.ROOT) }
            cur.copy(voiceChips = merged)
        }
        emitDraftSnapshot()
    }

    fun updateVoiceChip(index: Int, newText: String) {
        val trimmed = newText.trim()
        _state.update { cur ->
            if (index !in cur.voiceChips.indices) return@update cur
            val next = cur.voiceChips.toMutableList()
            if (trimmed.isEmpty()) next.removeAt(index) else next[index] = trimmed
            cur.copy(voiceChips = next)
        }
        emitDraftSnapshot()
    }

    fun splitVoiceChip(index: Int) {
        _state.update { cur ->
            if (index !in cur.voiceChips.indices) return@update cur
            val splitParts = BulkTitleParser.splitVoicePhrase(cur.voiceChips[index])
            if (splitParts.size < 2) return@update cur
            val next = cur.voiceChips.toMutableList()
            next.removeAt(index)
            next.addAll(index, splitParts)
            cur.copy(voiceChips = next.distinctBy { it.lowercase(Locale.ROOT) })
        }
        emitDraftSnapshot()
    }

    fun removeVoiceChip(index: Int) {
        _state.update { cur ->
            if (index !in cur.voiceChips.indices) return@update cur
            val next = cur.voiceChips.toMutableList().also { it.removeAt(index) }
            cur.copy(voiceChips = next)
        }
        emitDraftSnapshot()
    }

    fun clearAllInput() {
        stopScan()
        currentEntries = emptyList()
        nextIndexToScan = 0
        durationWindowMs.clear()
        importedHintsByKey.clear()
        _state.value = BulkScanUiState()
        onQueueEmptied()
    }

    // --- Phase 3 Review & Drawer Mutations ---

    fun toggleItemSelected(itemId: String) {
        _state.update { cur ->
            cur.copy(items = cur.items.map { item ->
                if (item.id == itemId && item.isSelectable) item.copy(selected = !item.selected) else item
            })
        }
    }

    /**
     * Outer stack checkbox toggle: selects ONLY eligible released members matching active rules
     * (excludes `Already Added` and keeps `Upcoming` unselected / locked on `Plan`).
     */
    fun toggleStackSelected(memberIds: Set<String>) {
        if (memberIds.isEmpty()) return
        _state.update { cur ->
            val stackMembers = cur.items.filter { it.id in memberIds }
            val eligibleIds = BulkStackEngine.eligibleIdsForStack(stackMembers)
            if (eligibleIds.isEmpty()) return@update cur
            val allSelected = stackMembers.filter { it.id in eligibleIds }.all { it.selected }
            cur.copy(items = cur.items.map { item ->
                if (item.id in eligibleIds) item.copy(selected = !allSelected) else item
            })
        }
    }

    fun dismissDeltaToast() {
        deltaToastJob?.cancel()
        _state.update { it.copy(deltaToastMessage = null) }
    }

    private fun showDeltaToast(message: String) {
        deltaToastJob?.cancel()
        _state.update { it.copy(deltaToastMessage = message) }
        deltaToastJob = scope.launch {
            delay(4_500L)
            _state.update { cur ->
                if (cur.deltaToastMessage == message) cur.copy(deltaToastMessage = null) else cur
            }
        }
    }

    fun resetContentRules(tab: BulkReviewTab, showsSubChip: BulkShowsSubChip) {
        deltaJob?.cancel()
        val categories = BulkContentRules.optionsFor(tab, showsSubChip)
        _state.update { cur ->
            cur.copy(contentRuleState = cur.contentRuleState.resetFor(categories))
        }
        emitDraftSnapshot()
    }

    /**
     * Context-aware Content Rule toggle with lightweight, pause/resume-safe, rate-limit-safe
     * delta fetch strictly for queued items not yet checked for `category`.
     * Never fabricates filler flags; emits one minimal series-counted bottom toast.
     */
    fun toggleContentRule(
        tab: BulkReviewTab,
        showsSubChip: BulkShowsSubChip,
        category: BulkContentCategory,
        enabled: Boolean,
        blueprintCatalog: StoryBlueprintCatalog?,
        activeItems: List<VaultWorkView>
    ) {
        _state.update { cur ->
            cur.copy(contentRuleState = cur.contentRuleState.withToggle(category, enabled))
        }
        emitDraftSnapshot()

        if (!enabled || !category.requiresDeltaFetch) return

        deltaJob?.cancel()
        deltaJob = scope.launch {
            val snapshotItems = _state.value.items
            val checkedMap = _state.value.contentRuleState.checkedCategoriesByItemId
            val candidatesToCheck = snapshotItems.filter { item ->
                item.bucket != BulkMatchBucket.ALREADY_ADDED &&
                    item.bucket != BulkMatchBucket.NOT_FOUND &&
                    item.bucket != BulkMatchBucket.FAILED &&
                    item.selectedCandidate != null &&
                    category !in checkedMap[item.id].orEmpty()
            }
            if (candidatesToCheck.isEmpty()) {
                val existingMatches = _state.value.items
                    .filter { BulkContentRules.classify(it) == category }
                    .map { BulkTitleParser.compactSpacingKey(BulkTitleParser.extractCoreFranchiseHead(it.selectedCandidate?.summary?.title ?: it.cleanTitle)) }
                    .distinct()
                    .count()
                if (existingMatches > 0) {
                    showDeltaToast(BulkContentRules.formatDeltaToast(category, existingMatches))
                }
                return@launch
            }

            if (category == BulkContentCategory.FILLERS) {
                val matchedSeries = mutableSetOf<String>()
                val checkedIds = candidatesToCheck.map { it.id }.toSet()
                for (item in candidatesToCheck) {
                    val s = item.selectedCandidate?.summary ?: continue
                    val bp = blueprintCatalog?.findForProvider(
                        source = s.source,
                        providerId = s.providerId,
                        franchiseKey = s.franchiseKey,
                        title = s.title
                    )
                    if (bp != null && bp.hasFillerContent) {
                        matchedSeries.add(bp.key.lowercase(Locale.ROOT))
                    }
                }
                _state.update { cur ->
                    val nextChecked = cur.contentRuleState.checkedCategoriesByItemId.toMutableMap()
                    checkedIds.forEach { id ->
                        nextChecked[id] = nextChecked[id].orEmpty() + category
                    }
                    cur.copy(
                        contentRuleState = cur.contentRuleState.copy(checkedCategoriesByItemId = nextChecked)
                    )
                }
                showDeltaToast(BulkContentRules.formatDeltaToast(category, matchedSeries.size))
                return@launch
            }

            // Lightweight delta fetch grouped by unique franchise head (rate-limit safe, skips cached heads)
            val seenProviderKeys = _state.value.items.mapNotNull { it.selectedCandidate?.providerKey }.toMutableSet()
            val updatedHeads = mutableSetOf<String>()
            val newExtras = mutableListOf<BulkScannedItem>()
            val byHead = candidatesToCheck.groupBy { item ->
                val title = item.selectedCandidate?.summary?.title ?: item.cleanTitle
                BulkTitleParser.compactSpacingKey(BulkTitleParser.extractCoreFranchiseHead(title))
            }.filterKeys { it.length >= 3 }

            var hitNetwork = false
            for ((headKey, groupItems) in byHead) {
                if (pausedFlag) break
                val seedItem = groupItems.first()
                val seedSummary = seedItem.selectedCandidate?.summary ?: continue
                val coreHead = BulkTitleParser.extractCoreFranchiseHead(seedSummary.title).ifBlank { seedItem.cleanTitle }

                val cachedList = franchiseLookupCache[headKey]
                val pool = if (cachedList != null) {
                    cachedList
                } else {
                    // Only query remotely when current hint/cache doesn't already cover this franchise
                    if (hitNetwork) delay(MIN_REQUEST_SPACING_MS)
                    hitNetwork = true
                    val fetched = when (val ani = aniList.search(coreHead, mediaType = null, page = 1, perPage = 16)) {
                        is ProviderResult.Success -> ani.data
                        is ProviderResult.Error -> emptyList()
                    }
                    if (fetched.isNotEmpty()) franchiseLookupCache[headKey] = fetched
                    fetched
                }

                val matchingExtras = pool.filter { candSummary ->
                    val tempKind = resolveSmartDraftMediaKind(
                        mediaType = candSummary.mediaType,
                        originCountry = candSummary.originCountry,
                        genres = candSummary.genres,
                        providerFormat = candSummary.providerFormat
                    )
                    val tempItem = BulkScannedItem(
                        id = "tmp_${candSummary.providerId}",
                        rawLine = coreHead,
                        cleanTitle = candSummary.title,
                        bucket = BulkMatchBucket.AUTO_MATCHED,
                        selectedCandidate = BulkCandidate(candSummary, tempKind, 0.9f, candSummary.releaseDate.take(4)),
                        candidates = emptyList(),
                        mediaKind = tempKind,
                        status = "watchlist",
                        progress = 0,
                        volume = 0,
                        selectedSeasons = listOf(1),
                        hintBadge = null
                    )
                    val candHead = BulkTitleParser.compactSpacingKey(BulkTitleParser.extractCoreFranchiseHead(candSummary.title))
                    val matchesFranchise = candHead == headKey || (headKey.length >= 4 && candHead.contains(headKey))
                    matchesFranchise && BulkContentRules.classify(tempItem) == category
                }

                for (extra in matchingExtras) {
                    val pKey = "${extra.source}:${extra.providerId}"
                    if (pKey in seenProviderKeys) continue
                    seenProviderKeys.add(pKey)
                    val kind = resolveSmartDraftMediaKind(
                        mediaType = extra.mediaType,
                        originCountry = extra.originCountry,
                        genres = extra.genres,
                        providerFormat = extra.providerFormat
                    )
                    val year = extra.releaseDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
                    val vaultMatch = CanonicalMediaMatcher.findExactTypeMatch(
                        activeItems = activeItems,
                        mediaType = kind.coreMediaType,
                        source = extra.source,
                        providerId = extra.providerId,
                        title = extra.title
                    )
                    val cand = BulkCandidate(extra.copy(mediaType = kind.coreMediaType), kind, 0.88f, year)
                    newExtras += BulkScannedItem(
                        id = "delta_${category.name.lowercase(Locale.ROOT)}_${extra.source}_${extra.providerId}",
                        rawLine = seedItem.rawLine,
                        cleanTitle = extra.title,
                        bucket = if (vaultMatch != null) BulkMatchBucket.ALREADY_ADDED else BulkMatchBucket.AUTO_MATCHED,
                        selectedCandidate = cand,
                        candidates = listOf(cand),
                        mediaKind = kind,
                        status = "watchlist",
                        progress = 0,
                        volume = 0,
                        selectedSeasons = listOf(1),
                        hintBadge = category.label,
                        alreadyInVaultItemId = vaultMatch?.id,
                        selected = false,
                        contentRuleTag = category.name
                    )
                    updatedHeads.add(headKey)
                }
            }

            val checkedIds = candidatesToCheck.map { it.id }.toSet()
            _state.update { cur ->
                val nextChecked = cur.contentRuleState.checkedCategoriesByItemId.toMutableMap()
                checkedIds.forEach { id ->
                    nextChecked[id] = nextChecked[id].orEmpty() + category
                }
                val mergedItems = if (newExtras.isEmpty()) cur.items else {
                    val existingIds = cur.items.map { it.id }.toSet()
                    cur.items + newExtras.filter { it.id !in existingIds }
                }
                cur.copy(
                    items = mergedItems,
                    totalCount = max(cur.totalCount, mergedItems.size),
                    contentRuleState = cur.contentRuleState.copy(checkedCategoriesByItemId = nextChecked)
                )
            }
            if (newExtras.isNotEmpty()) emitDraftSnapshot()
            showDeltaToast(BulkContentRules.formatDeltaToast(category, updatedHeads.size))
        }
    }

    fun selectAllInTab(
        tab: BulkReviewTab,
        showsSubChip: BulkShowsSubChip = BulkShowsSubChip.ALL
    ) {
        _state.update { cur ->
            val selectableInTab = cur.items.filter { it.matchesTab(tab, showsSubChip) && it.isSelectable }
            val allAlreadySelected = selectableInTab.isNotEmpty() && selectableInTab.all { it.selected }
            cur.copy(items = cur.items.map { item ->
                if (item.matchesTab(tab, showsSubChip) && item.isSelectable) item.copy(selected = !allAlreadySelected) else item
            })
        }
    }

    fun selectVerifiedOnly(
        tab: BulkReviewTab,
        showsSubChip: BulkShowsSubChip = BulkShowsSubChip.ALL
    ) {
        _state.update { cur ->
            cur.copy(items = cur.items.map { item ->
                if (item.matchesTab(tab, showsSubChip)) {
                    val isUnrel = item.toSmartDraftState().effectiveIsUnreleased
                    item.copy(selected = item.bucket == BulkMatchBucket.AUTO_MATCHED && item.selectedCandidate != null && !isUnrel)
                } else item
            })
        }
    }

    fun clearSelection() {
        _state.update { cur -> cur.copy(items = cur.items.map { it.copy(selected = false) }) }
    }

    fun applyBatchStatusToSelected(requestedStatus: String) {
        _state.update { cur ->
            val selectedIds = cur.items.filter { it.selected && it.isSelectable }.map { it.id }.toSet()
            if (selectedIds.isEmpty()) return@update cur
            cur.copy(items = BulkBatchLogic.applyBatchStatusOverride(cur.items, selectedIds, requestedStatus))
        }
        emitDraftSnapshot()
    }

    /** Scoped strictly to `itemId` — never leaks stale season numbers (fixes MASHLE 2023 showing S2). */
    fun switchCandidate(itemId: String, candidate: BulkCandidate, activeItems: List<VaultWorkView>) {
        applySwitchSelections(itemId = itemId, selectedCandidates = listOf(candidate), activeItems = activeItems)
    }

    /**
     * Multi-select Switch Match applier:
     * - 1 selection replaces `itemId` in place cleanly.
     * - N > 1 selections replaces `itemId` with the first and inserts the remaining selections
     *   right after it as independent queue cards (respecting Upcoming Plan locks & Vault checks).
     */
    fun applySwitchSelections(
        itemId: String,
        selectedCandidates: List<BulkCandidate>,
        activeItems: List<VaultWorkView>
    ) {
        if (selectedCandidates.isEmpty()) return
        val distinctSelections = selectedCandidates.distinctBy { "${it.providerKey}:${it.mediaKind.name}" }
        _state.update { cur ->
            val targetIdx = cur.items.indexOfFirst { it.id == itemId }
            if (targetIdx < 0) return@update cur
            val baseItem = cur.items[targetIdx]
            val mergedCandidates = (distinctSelections + baseItem.candidates)
                .distinctBy { "${it.providerKey}:${it.mediaKind.name}" }
                .take(MAX_CANDIDATES)
            val builtRows = distinctSelections.mapIndexed { idx, candidate ->
                val vaultMatch = CanonicalMediaMatcher.findExactTypeMatch(
                    activeItems = activeItems,
                    mediaType = candidate.mediaKind.coreMediaType,
                    source = candidate.summary.source,
                    providerId = candidate.summary.providerId,
                    title = candidate.summary.title
                )
                val isAlreadyInVault = vaultMatch != null
                val cleanDraft = buildSmartDraftStateFor(
                    summary = candidate.summary,
                    mediaKind = candidate.mediaKind,
                    status = "watchlist",
                    progress = 0,
                    volume = if (idx == 0 && candidate.mediaKind.isReading) baseItem.volume else 0
                )
                // Derive season + part strictly from the NEW candidate (resolves via Bulk chronological helper when available)
                val poolForSeason = (listOf(candidate.summary) + baseItem.candidates.map { it.summary })
                val resolvedOpt = if (candidate.mediaKind != SmartDraftMediaKind.MOVIE && !candidate.mediaKind.isReading) {
                    val core = BulkTitleParser.extractCoreFranchiseHead(candidate.summary.title).ifBlank { baseItem.cleanTitle }
                    BulkBatchLogic.buildMainSeasonOptions(
                        baseTitle = core,
                        pool = poolForSeason,
                        preferredKind = candidate.mediaKind,
                        activeItems = activeItems
                    ).firstOrNull {
                        it.summary.source.equals(candidate.summary.source, true) &&
                            it.summary.providerId == candidate.summary.providerId
                    }
                } else null
                val seasonNum = resolvedOpt?.seasonNumber
                    ?: BulkBatchLogic.extractExplicitSeasonNumber(candidate.summary)
                    ?: 1
                val partNum = resolvedOpt?.partNumber
                    ?: BulkBatchLogic.extractExplicitPartNumber(candidate.summary)
                val seasonBadge = if (seasonNum > 1 || (partNum != null && partNum >= 2)) {
                    BulkBatchLogic.formatSeasonPartLabel(seasonNum, partNum)
                } else null
                val cleanHintBadge = baseItem.hintBadge
                    ?.takeIf { idx == 0 && !BulkBatchLogic.isSeasonBadge(it) && !it.contains("Season", ignoreCase = true) }
                baseItem.copy(
                    id = if (idx == 0) baseItem.id else "${baseItem.id}:sw_${candidate.summary.providerId}_${candidate.mediaKind.name.lowercase()}",
                    cleanTitle = if (idx == 0) baseItem.cleanTitle else candidate.summary.title,
                    selectedCandidate = candidate,
                    candidates = (listOf(candidate) + mergedCandidates.filterNot {
                        it.providerKey == candidate.providerKey && it.mediaKind == candidate.mediaKind
                    }).take(MAX_CANDIDATES),
                    mediaKind = candidate.mediaKind,
                    bucket = if (isAlreadyInVault) BulkMatchBucket.ALREADY_ADDED else BulkMatchBucket.AUTO_MATCHED,
                    alreadyInVaultItemId = vaultMatch?.id,
                    needsReason = null,
                    status = cleanDraft.status,
                    progress = cleanDraft.progress,
                    volume = cleanDraft.volume,
                    selectedSeasons = listOf(seasonNum),
                    hintBadge = seasonBadge ?: cleanHintBadge,
                    selected = !isAlreadyInVault && !cleanDraft.effectiveIsUnreleased
                )
            }
            val next = cur.items.toMutableList()
            next.removeAt(targetIdx)
            val existingIds = next.map { it.id }.toSet()
            val dedupedRows = builtRows.filterIndexed { idx, row -> idx == 0 || row.id !in existingIds }
            next.addAll(targetIdx, dedupedRows)
            cur.copy(items = next)
        }
        emitDraftSnapshot()
    }

    /**
     * Live queue sync invoked whenever the Vault changes (e.g., Add Single / Add Season / Add All
     * inside DetailsScreen preview opened from Bulk Import). Immediately flips matching queue rows
     * to ALREADY_ADDED / unchecked so returning and tapping Add (N) never double-adds.
     */
    fun refreshVaultMatches(activeItems: List<VaultWorkView>) {
        cachedVaultSnapshot = activeItems
        _state.update { cur ->
            if (cur.items.isEmpty()) return@update cur
            var anyChanged = false
            val next = cur.items.map { item ->
                val cand = item.selectedCandidate ?: return@map item
                val vaultMatch = CanonicalMediaMatcher.findExactTypeMatch(
                    activeItems = activeItems,
                    mediaType = cand.mediaKind.coreMediaType,
                    source = cand.summary.source,
                    providerId = cand.summary.providerId,
                    title = cand.summary.title
                )
                if (vaultMatch != null && (item.bucket != BulkMatchBucket.ALREADY_ADDED || item.selected || item.alreadyInVaultItemId != vaultMatch.id)) {
                    anyChanged = true
                    item.copy(
                        bucket = BulkMatchBucket.ALREADY_ADDED,
                        alreadyInVaultItemId = vaultMatch.id,
                        selected = false
                    )
                } else if (vaultMatch == null && item.bucket == BulkMatchBucket.ALREADY_ADDED && item.alreadyInVaultItemId != null) {
                    anyChanged = true
                    item.copy(
                        bucket = BulkMatchBucket.AUTO_MATCHED,
                        alreadyInVaultItemId = null
                    )
                } else {
                    item
                }
            }
            if (anyChanged) cur.copy(items = next) else cur
        }
    }

    /**
     * Save drawer edits strictly using the real selected candidate (never mutating an Anime into a fake Movie!).
     */
    fun updateItemDraft(
        itemId: String,
        nextKind: SmartDraftMediaKind,
        nextStatus: String,
        nextProgress: Int,
        nextVolume: Int,
        nextSeasons: List<Int>,
        replacementCandidate: BulkCandidate? = null,
        activeItems: List<VaultWorkView> = cachedVaultSnapshot
    ) {
        _state.update { cur ->
            val next = cur.items.map { item ->
                if (item.id != itemId) return@map item
                val effectiveCandidate = replacementCandidate ?: item.selectedCandidate
                val effectiveKind = replacementCandidate?.mediaKind ?: item.mediaKind
                val vaultMatch = effectiveCandidate?.let { cand ->
                    CanonicalMediaMatcher.findExactTypeMatch(
                        activeItems = activeItems,
                        mediaType = cand.mediaKind.coreMediaType,
                        source = cand.summary.source,
                        providerId = cand.summary.providerId,
                        title = cand.summary.title
                    )
                }
                val isAlready = vaultMatch != null
                val draft = buildSmartDraftStateFor(
                    summary = effectiveCandidate?.summary,
                    mediaKind = effectiveKind,
                    status = nextStatus,
                    progress = nextProgress,
                    volume = if (effectiveKind.isReading) nextVolume else 0
                )
                val finalStatus = if (draft.effectiveIsUnreleased) "watchlist" else draft.status
                val finalProgress = if (draft.effectiveIsUnreleased) 0 else draft.progress
                val updatedCandidates = if (replacementCandidate != null) {
                    (listOf(replacementCandidate) + item.candidates.filterNot {
                        it.providerKey == replacementCandidate.providerKey && it.mediaKind == replacementCandidate.mediaKind
                    }).take(MAX_CANDIDATES)
                } else item.candidates

                item.copy(
                    selectedCandidate = effectiveCandidate,
                    candidates = updatedCandidates,
                    mediaKind = effectiveKind,
                    bucket = when {
                        isAlready -> BulkMatchBucket.ALREADY_ADDED
                        effectiveCandidate != null -> BulkMatchBucket.AUTO_MATCHED
                        else -> item.bucket
                    },
                    alreadyInVaultItemId = vaultMatch?.id,
                    status = finalStatus,
                    progress = finalProgress,
                    volume = if (effectiveKind.isReading) nextVolume else 0,
                    selectedSeasons = nextSeasons.distinct().sorted().ifEmpty { listOf(1) },
                    selected = when {
                        isAlready -> false
                        draft.effectiveIsUnreleased -> false
                        else -> item.selected
                    }
                )
            }
            cur.copy(items = next)
        }
        emitDraftSnapshot()
    }

    /** Optional explicit "+ Add another season" action from inside BulkItemDraftSheet. */
    fun addSiblingSeasonCard(
        sourceItemId: String,
        option: BulkSeasonOption,
        activeItems: List<VaultWorkView>
    ) {
        _state.update { cur ->
            if (cur.items.size >= BulkTitleParser.DEFAULT_SOFT_CAP) {
                return@update cur.copy(
                    statusMessage = "Queue capped at ${BulkTitleParser.DEFAULT_SOFT_CAP} items"
                )
            }
            val srcIdx = cur.items.indexOfFirst { it.id == sourceItemId }
            if (srcIdx < 0) return@update cur
            val src = cur.items[srcIdx]
            val baseId = src.id.substringBefore(":s")
            val newId = if (option.partNumber != null && option.partNumber >= 2) {
                "$baseId:s${option.seasonNumber}p${option.partNumber}"
            } else {
                "$baseId:s${option.seasonNumber}"
            }
            if (cur.items.any { it.id == newId }) return@update cur
            val vaultMatch = activeItems.firstOrNull { v ->
                v.source.equals(option.summary.source, true) &&
                    v.providerId == option.summary.providerId &&
                    v.mediaType == option.mediaKind.coreMediaType
            }
            val isAlready = vaultMatch != null
            val cand = BulkCandidate(
                summary = option.summary,
                mediaKind = option.mediaKind,
                confidence = 0.96f,
                year = option.year
            )
            // Inherit valid alternate matches (starting with the chosen sibling) rather than a dead 1-item list
            val inheritedCandidates = (listOf(cand) + src.candidates.filterNot {
                it.providerKey == cand.providerKey && it.mediaKind == cand.mediaKind
            }).take(MAX_CANDIDATES)
            val newItem = BulkScannedItem(
                id = newId,
                rawLine = src.rawLine,
                cleanTitle = option.summary.title,
                bucket = if (isAlready) BulkMatchBucket.ALREADY_ADDED else BulkMatchBucket.AUTO_MATCHED,
                selectedCandidate = cand,
                candidates = inheritedCandidates,
                mediaKind = option.mediaKind,
                status = "watchlist",
                progress = 0,
                volume = 0,
                selectedSeasons = listOf(option.seasonNumber),
                hintBadge = option.label,
                alreadyInVaultItemId = vaultMatch?.id,
                selected = !isAlready && !option.isUnreleased
            )
            val nextList = cur.items.toMutableList()
            nextList.add(srcIdx + 1, newItem)
            cur.copy(items = nextList, totalCount = max(cur.totalCount, nextList.size), scannedCount = nextList.size)
        }
        emitDraftSnapshot()
    }

    /** Lazy, cached cross-media + season lookup triggered strictly when opening BulkItemDraftSheet or tapping a format pill. */
    suspend fun loadFranchiseAlternatives(
        item: BulkScannedItem,
        activeItems: List<VaultWorkView>
    ): BulkFranchiseLookupResult {
        val seedTitle = item.selectedCandidate?.summary?.title ?: item.cleanTitle
        val coreHead = BulkTitleParser.extractCoreFranchiseHead(seedTitle).ifBlank { seedTitle }
        val cacheKey = BulkTitleParser.compactSpacingKey(coreHead).ifBlank { seedTitle.lowercase(Locale.ROOT) }

        val mergedPool = LinkedHashMap<String, UnifiedMediaSummary>()
        fun addAll(list: List<UnifiedMediaSummary>) {
            list.forEach { s ->
                mergedPool["${s.source}:${s.providerId}:${s.mediaType}"] = s
            }
        }
        item.selectedCandidate?.summary?.let { addAll(listOf(it)) }
        addAll(item.candidates.map { it.summary })
        addAll(cachedPoolSnapshot)

        val cached = franchiseLookupCache[cacheKey]
        if (cached != null) {
            addAll(cached)
        } else {
            val fetched = mutableListOf<UnifiedMediaSummary>()
            val queries = listOf(coreHead).distinct()
            for (q in queries) {
                when (val ani = aniList.search(q, mediaType = null, page = 1, perPage = 16)) {
                    is ProviderResult.Success -> fetched += ani.data
                    is ProviderResult.Error -> Unit
                }
                if (tmdb.isConfigured) {
                    when (val tm = tmdb.search(q, posterWidth = posterWidthProvider(), page = 1)) {
                        is ProviderResult.Success -> fetched += tm.data.take(12)
                        is ProviderResult.Error -> Unit
                    }
                }
            }
            if (fetched.isNotEmpty()) {
                franchiseLookupCache[cacheKey] = fetched
                addAll(fetched)
            }
        }

        val allSummaries = mergedPool.values.toList()
        val syntheticEntry = BulkTitleParser.ParsedBulkEntry(
            id = item.id,
            rawLine = item.rawLine,
            cleanTitle = coreHead,
            normalizedKey = BulkTitleParser.normalizeForSearch(coreHead),
            searchQuery = coreHead
        )
        val rankedAll = scoreAndRankCandidates(syntheticEntry, allSummaries, limit = 24)
            .filter { cand ->
                val ch = BulkTitleParser.compactSpacingKey(BulkTitleParser.extractCoreFranchiseHead(cand.summary.title))
                val cf = BulkTitleParser.compactSpacingKey(cand.summary.title)
                val eh = cand.summary.englishTitle?.let { BulkTitleParser.compactSpacingKey(BulkTitleParser.extractCoreFranchiseHead(it)) }.orEmpty()
                ch == cacheKey || eh == cacheKey || (cacheKey.length >= 4 && (cf.contains(cacheKey) || cacheKey.contains(ch)))
            }
        val preferredSeasonKind = if (item.mediaKind == SmartDraftMediaKind.MOVIE || item.mediaKind.isReading) {
            rankedAll.firstOrNull { !it.mediaKind.isReading && it.mediaKind != SmartDraftMediaKind.MOVIE }?.mediaKind ?: item.mediaKind
        } else item.mediaKind

        val seasons = BulkBatchLogic.buildMainSeasonOptions(
            baseTitle = coreHead,
            pool = allSummaries,
            preferredKind = preferredSeasonKind,
            activeItems = activeItems
        )

        return BulkFranchiseLookupResult(
            baseTitle = coreHead,
            alternatives = rankedAll,
            seasonOptions = seasons,
            isLoading = false
        )
    }

    /** `Keep Remaining`: remove only committed items and persist updated slim draft (or delete when empty). */
    fun removeCommittedItems(committedDraftIds: Set<String>) {
        if (committedDraftIds.isEmpty()) return
        var emptied = false
        _state.update { cur ->
            val remaining = BulkBatchLogic.removeCommitted(cur.items, committedDraftIds)
            if (remaining.isEmpty() && !cur.isActiveOrPaused) {
                emptied = true
                BulkScanUiState()
            } else {
                cur.copy(
                    items = remaining,
                    statusMessage = "Kept ${remaining.size} remaining in queue"
                )
            }
        }
        if (emptied) {
            currentEntries = emptyList()
            nextIndexToScan = 0
            onQueueEmptied()
        } else {
            emitDraftSnapshot()
        }
    }

    /** Restores committed review items back into the Bulk Review queue on true-rollback Undo (zero API calls). */
    fun restoreCommittedItems(
        itemsToRestore: List<BulkScannedItem>,
        activeItems: List<VaultWorkView>
    ) {
        if (itemsToRestore.isEmpty()) return
        cachedVaultSnapshot = activeItems
        _state.update { cur ->
            val existingIds = cur.items.map { it.id }.toSet()
            val cleaned = itemsToRestore
                .filter { it.id !in existingIds }
                .map { item ->
                    val cand = item.selectedCandidate
                    val stillInVault = if (cand != null) {
                        CanonicalMediaMatcher.findExactTypeMatch(
                            activeItems = activeItems,
                            mediaType = cand.mediaKind.coreMediaType,
                            source = cand.summary.source,
                            providerId = cand.summary.providerId,
                            title = cand.summary.title
                        )
                    } else null
                    val draft = buildSmartDraftStateFor(
                        summary = cand?.summary,
                        mediaKind = item.mediaKind,
                        status = item.status,
                        progress = item.progress,
                        volume = item.volume
                    )
                    val restoredBucket = when {
                        stillInVault != null -> BulkMatchBucket.ALREADY_ADDED
                        cand == null -> item.bucket
                        item.bucket == BulkMatchBucket.ALREADY_ADDED ->
                            if (cand.confidence >= AUTO_MATCH_THRESHOLD) BulkMatchBucket.AUTO_MATCHED else BulkMatchBucket.NEEDS_CHECK
                        else -> item.bucket
                    }
                    item.copy(
                        bucket = restoredBucket,
                        alreadyInVaultItemId = stillInVault?.id,
                        selected = restoredBucket != BulkMatchBucket.ALREADY_ADDED &&
                            cand != null &&
                            !draft.effectiveIsUnreleased &&
                            (item.selected || restoredBucket == BulkMatchBucket.AUTO_MATCHED)
                    )
                }
            val merged = cleaned + cur.items
            cur.copy(
                phase = if (merged.isNotEmpty() && !cur.isActiveOrPaused) BulkScanPhase.DONE else cur.phase,
                items = merged,
                totalCount = max(cur.totalCount, merged.size),
                scannedCount = max(cur.scannedCount, merged.size),
                statusMessage = "Restored ${cleaned.size} ${if (cleaned.size == 1) "item" else "items"} to review"
            )
        }
        emitDraftSnapshot()
    }

    /**
     * Re-scans ONLY items currently in `FAILED` or `NOT_FOUND` buckets through the existing
     * rate-limit-safe Stage 1 scanner, updating those slots in place without touching any
     * verified items, franchise stacks, selections, or draft edits.
     */
    fun retryFailedItems(
        activeItems: List<VaultWorkView> = cachedVaultSnapshot,
        localCachePool: List<UnifiedMediaSummary> = cachedPoolSnapshot
    ) {
        val cur = _state.value
        if (cur.phase == BulkScanPhase.SCANNING || cur.phase == BulkScanPhase.RATE_LIMITED) return
        val failedTargets = cur.items.filter {
            it.bucket == BulkMatchBucket.FAILED || it.bucket == BulkMatchBucket.NOT_FOUND
        }
        if (failedTargets.isEmpty()) return

        pausedFlag = false
        cachedVaultSnapshot = activeItems
        cachedPoolSnapshot = localCachePool
        val retryEntries = failedTargets.map { failed ->
            val reparsed = BulkTitleParser.parseSingleLine(failed.rawLine, failed.id)
                ?: BulkTitleParser.ParsedBulkEntry(
                    id = failed.id,
                    rawLine = failed.rawLine,
                    cleanTitle = failed.cleanTitle,
                    normalizedKey = BulkTitleParser.normalizeForSearch(failed.cleanTitle),
                    searchQuery = failed.cleanTitle
                )
            val rich = importedHintsByKey[reparsed.normalizedKey]
            reparsed.copy(
                id = failed.id,
                hintSeasonStart = failed.selectedSeasons.firstOrNull()?.takeIf { it > 1 }
                    ?: reparsed.hintSeasonStart ?: rich?.hintSeasonStart,
                requestedSeasons = if (failed.selectedSeasons.any { it > 1 }) failed.selectedSeasons
                    else reparsed.requestedSeasons.ifEmpty { rich?.requestedSeasons.orEmpty() },
                hintStatus = reparsed.hintStatus ?: failed.status.takeIf { it != "watchlist" } ?: rich?.hintStatus,
                hintEpisode = if (!failed.mediaKind.isReading && failed.progress > 0) failed.progress
                    else reparsed.hintEpisode ?: rich?.hintEpisode,
                hintChapter = if (failed.mediaKind.isReading && failed.progress > 0) failed.progress
                    else reparsed.hintChapter ?: rich?.hintChapter,
                hintVolume = if (failed.volume > 0) failed.volume else reparsed.hintVolume ?: rich?.hintVolume,
                hintScore = failed.hintScore ?: reparsed.hintScore ?: rich?.hintScore,
                hintFormatTag = reparsed.hintFormatTag ?: rich?.hintFormatTag
            )
        }

        _state.update {
            it.copy(
                phase = BulkScanPhase.SCANNING,
                cooldownRemainingSec = 0,
                etaLabel = "Retrying ${retryEntries.size}…",
                statusMessage = "Retrying ${retryEntries.size} unresolved ${if (retryEntries.size == 1) "item" else "items"}"
            )
        }

        scanJob?.cancel()
        scanJob = scope.launch {
            try {
                for ((pos, entry) in retryEntries.withIndex()) {
                    if (pausedFlag) return@launch
                    val (resolved, hitRateLimit) = resolveSingleEntry(entry)
                    val finalResolved = if (hitRateLimit) {
                        for (sec in RATE_LIMIT_BACKOFF_SEC downTo 1) {
                            if (pausedFlag) return@launch
                            _state.update {
                                it.copy(
                                    phase = BulkScanPhase.RATE_LIMITED,
                                    cooldownRemainingSec = sec,
                                    statusMessage = "Rate limit reached · cooling down ${sec}s"
                                )
                            }
                            delay(1_000L)
                        }
                        _state.update {
                            it.copy(
                                phase = BulkScanPhase.SCANNING,
                                cooldownRemainingSec = 0,
                                statusMessage = "Retrying ${entry.cleanTitle}…"
                            )
                        }
                        resolveSingleEntry(entry).first
                    } else {
                        resolved
                    }

                    // Replace ONLY the targeted row in place (preserving all verified rows & edits)
                    _state.update { stateNow ->
                        val updatedItems = stateNow.items.map { existing ->
                            if (existing.id == entry.id) finalResolved else existing
                        }
                        stateNow.copy(
                            items = updatedItems,
                            etaLabel = if (pos == retryEntries.lastIndex) "Done" else "Retrying ${retryEntries.size - pos - 1} left…"
                        )
                    }
                    emitDraftSnapshot()
                }
                _state.update {
                    it.copy(
                        phase = BulkScanPhase.DONE,
                        cooldownRemainingSec = 0,
                        etaLabel = "Done",
                        statusMessage = if (it.cappedOutCount > 0) it.statusMessage else null
                    )
                }
                emitDraftSnapshot()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _state.update {
                    it.copy(
                        phase = BulkScanPhase.DONE,
                        cooldownRemainingSec = 0,
                        etaLabel = "Done",
                        statusMessage = "Retry interrupted — unresolved items remain ready to retry."
                    )
                }
                emitDraftSnapshot()
            }
        }
    }

    // --- Scanning Engine ---

    fun startScan(
        activeItems: List<VaultWorkView>,
        localCachePool: List<UnifiedMediaSummary>
    ) {
        val cur = _state.value
        val parsed = BulkTitleParser.parse(cur.rawPastedText, cur.voiceChips, softCap = Int.MAX_VALUE)
        if (parsed.entries.isEmpty()) {
            _state.update {
                it.copy(statusMessage = "Paste titles or add voice chips first.")
            }
            return
        }

        // Merge any rich imported metadata (status, progress, volume, score, format) back onto parsed entries
        val enrichedEntries = parsed.entries.map { entry ->
            val rich = importedHintsByKey[entry.normalizedKey] ?: return@map entry
            entry.copy(
                hintStatus = entry.hintStatus ?: rich.hintStatus,
                hintEpisode = entry.hintEpisode ?: rich.hintEpisode,
                hintChapter = entry.hintChapter ?: rich.hintChapter,
                hintVolume = entry.hintVolume ?: rich.hintVolume,
                hintScore = entry.hintScore ?: rich.hintScore,
                hintFormatTag = entry.hintFormatTag ?: rich.hintFormatTag,
                hintYear = entry.hintYear ?: rich.hintYear
            )
        }

        // Expand explicit multi-season lines cleanly BEFORE applying the 400-entry soft cap
        val expandedAll = mutableListOf<BulkTitleParser.ParsedBulkEntry>()
        for (entry in enrichedEntries) {
            val seasons = entry.effectiveSeasons
            if (seasons.size > 1 && entry.hintChapter == null && entry.hintVolume == null && entry.hintFormatTag != "movie") {
                for (sNum in seasons) {
                    expandedAll += entry.copy(
                        id = "${entry.id}:s$sNum",
                        hintSeasonStart = sNum,
                        hintSeasonEnd = null,
                        requestedSeasons = listOf(sNum)
                    )
                }
            } else {
                expandedAll += entry
            }
        }
        val cappedEntries = expandedAll.take(BulkTitleParser.DEFAULT_SOFT_CAP)
        val postCapTrimmed = (expandedAll.size - cappedEntries.size).coerceAtLeast(0)

        stopScan()
        pausedFlag = false
        cachedVaultSnapshot = activeItems
        cachedPoolSnapshot = localCachePool
        currentEntries = cappedEntries
        nextIndexToScan = 0
        durationWindowMs.clear()

        val preResolved = mutableListOf<BulkScannedItem>()
        val pendingIndices = mutableListOf<Int>()

        cappedEntries.forEachIndexed { idx, entry ->
            val vaultMatch = findVaultMatchRespectingSeason(activeItems, entry)
            if (vaultMatch != null) {
                val kind = resolveSmartDraftMediaKind(
                    mediaType = vaultMatch.mediaType,
                    originCountry = vaultMatch.originCountry,
                    genres = emptyList(),
                    providerFormat = if (vaultMatch.subtype == "anime_movie") "MOVIE" else null
                )
                preResolved += BulkScannedItem(
                    id = entry.id,
                    rawLine = entry.rawLine,
                    cleanTitle = entry.cleanTitle,
                    bucket = BulkMatchBucket.ALREADY_ADDED,
                    selectedCandidate = null,
                    candidates = emptyList(),
                    mediaKind = kind,
                    status = vaultMatch.status,
                    progress = if (kind.isReading) vaultMatch.chapter else vaultMatch.episode,
                    volume = vaultMatch.volume,
                    selectedSeasons = buildSelectedSeasons(entry),
                    hintBadge = entry.hintBadgeLabel,
                    alreadyInVaultItemId = vaultMatch.id,
                    fromCachePrePass = true,
                    selected = false,
                    hintScore = entry.hintScore
                )
            } else {
                val localCandidates = scoreAndRankCandidates(entry, localCachePool)
                val top = localCandidates.firstOrNull()
                val second = localCandidates.getOrNull(1)
                val isStrongLocal = top != null &&
                    top.confidence >= 0.90f &&
                    entry.hintSeasonStart == null &&
                    (second == null || (top.confidence - second.confidence) >= AMBIGUITY_TIE_GAP)
                if (isStrongLocal && top != null) {
                    preResolved += buildScannedItemFromCandidates(
                        entry = entry,
                        candidates = localCandidates,
                        bucket = BulkMatchBucket.AUTO_MATCHED,
                        fromCache = true,
                        needsReason = null
                    )
                } else {
                    pendingIndices += idx
                }
            }
        }

        _state.value = cur.copy(
            phase = if (pendingIndices.isEmpty()) BulkScanPhase.DONE else BulkScanPhase.SCANNING,
            totalCount = cappedEntries.size,
            scannedCount = preResolved.size,
            etaLabel = if (pendingIndices.isEmpty()) "Done" else "Calculating…",
            cooldownRemainingSec = 0,
            statusMessage = when {
                postCapTrimmed > 0 ->
                    "Loaded first ${BulkTitleParser.DEFAULT_SOFT_CAP} items ($postCapTrimmed extra trimmed after season expansion)"
                pendingIndices.isEmpty() ->
                    "All ${cappedEntries.size} items matched locally"
                else -> null
            },
            cappedOutCount = postCapTrimmed,
            dedupedCount = parsed.dedupedCount,
            items = preResolved
        )
        emitDraftSnapshot()

        if (pendingIndices.isNotEmpty()) {
            launchWorker(pendingIndices)
        }
    }

    fun pauseScan() {
        if (_state.value.phase == BulkScanPhase.SCANNING || _state.value.phase == BulkScanPhase.RATE_LIMITED) {
            pausedFlag = true
            scanJob?.cancel()
            scanJob = null
            _state.update {
                it.copy(
                    phase = BulkScanPhase.PAUSED,
                    cooldownRemainingSec = 0,
                    statusMessage = "Paused at ${it.scannedCount} / ${it.totalCount}"
                )
            }
            emitDraftSnapshot()
        }
    }

    fun resumeScan(
        activeItems: List<VaultWorkView> = cachedVaultSnapshot,
        localCachePool: List<UnifiedMediaSummary> = cachedPoolSnapshot
    ) {
        if (_state.value.phase != BulkScanPhase.PAUSED) return
        cachedVaultSnapshot = activeItems
        cachedPoolSnapshot = localCachePool
        pausedFlag = false

        val alreadyDoneIds = _state.value.items.map { it.id }.toSet()
        val remainingIndices = currentEntries.indices.filter { idx ->
            currentEntries[idx].id !in alreadyDoneIds
        }
        if (remainingIndices.isEmpty()) {
            _state.update { it.copy(phase = BulkScanPhase.DONE, etaLabel = "Done", statusMessage = null) }
            emitDraftSnapshot()
            return
        }
        _state.update { it.copy(phase = BulkScanPhase.SCANNING, statusMessage = null) }
        launchWorker(remainingIndices)
    }

    fun stopScan() {
        pausedFlag = false
        scanJob?.cancel()
        scanJob = null
        _state.update { cur ->
            if (cur.isActiveOrPaused) {
                cur.copy(
                    phase = BulkScanPhase.STOPPED,
                    cooldownRemainingSec = 0,
                    etaLabel = "Stopped",
                    statusMessage = "Stopped · kept ${cur.items.size} resolved items"
                )
            } else cur
        }
    }

    fun restoreDraftPayload(
        payload: BulkImportDraftStore.BulkDraftPayload,
        activeItems: List<VaultWorkView>
    ) {
        stopScan()
        val refreshed = BulkImportDraftStore.recheckAgainstVault(payload, activeItems)
        val restoredItems = refreshed.items.map { snap ->
            val candidates = snap.candidates.map { c ->
                val summary = UnifiedMediaSummary(
                    source = c.source,
                    providerId = c.providerId,
                    mediaType = c.mediaType,
                    title = c.title,
                    posterUrl = c.posterUrl,
                    airingStatus = c.airingStatus,
                    isOngoing = c.isOngoing,
                    originCountry = c.originCountry.takeIf { it.isNotBlank() },
                    providerFormat = c.providerFormat,
                    totalEpisodes = c.totalEpisodes,
                    totalChapters = c.totalChapters,
                    runtimeMin = c.runtimeMin,
                    releaseDate = c.releaseDate,
                    seasonCount = c.seasonCount,
                    collectionName = c.collectionName,
                    genres = c.genres,
                    altTitles = c.altTitles,
                    englishTitle = c.englishTitle,
                    romajiTitle = c.romajiTitle,
                    seasonNumber = c.seasonNumber,
                    nextAiringEp = c.nextAiringEp,
                    relationHints = c.relationKeys.mapNotNull { raw ->
                        val parts = raw.split('|')
                        if (parts.size < 3) null else com.example.data.remote.UnifiedRelationHint(
                            relationType = parts[2],
                            targetSource = parts[0],
                            targetProviderId = parts[1],
                            targetFormat = parts.getOrNull(3)?.takeIf { it.isNotBlank() }
                        )
                    }
                )
                val kind = resolveSmartDraftMediaKind(
                    mediaType = c.mediaType,
                    originCountry = c.originCountry,
                    genres = c.genres,
                    providerFormat = c.providerFormat
                )
                BulkCandidate(
                    summary = summary,
                    mediaKind = kind,
                    confidence = c.confidence,
                    year = c.year,
                    isUnverified = c.isUnverified
                )
            }
            val selected = candidates.firstOrNull { it.providerKey == snap.selectedProviderKey }
                ?: candidates.firstOrNull()
            val bucket = runCatching { BulkMatchBucket.valueOf(snap.bucket) }
                .getOrDefault(BulkMatchBucket.NEEDS_CHECK)
            val kind = selected?.mediaKind ?: runCatching { SmartDraftMediaKind.valueOf(snap.mediaKindName) }
                .getOrDefault(SmartDraftMediaKind.ANIME)
            val safeDraft = buildSmartDraftStateFor(
                summary = selected?.summary,
                mediaKind = kind,
                status = snap.status,
                progress = snap.progress,
                volume = snap.volume
            )
            BulkScannedItem(
                id = snap.id,
                rawLine = snap.rawLine,
                cleanTitle = snap.cleanTitle,
                bucket = bucket,
                selectedCandidate = selected,
                candidates = candidates,
                mediaKind = kind,
                status = if (safeDraft.effectiveIsUnreleased) "watchlist" else safeDraft.status,
                progress = if (safeDraft.effectiveIsUnreleased) 0 else safeDraft.progress,
                volume = snap.volume,
                selectedSeasons = snap.selectedSeasons.ifEmpty { listOf(1) },
                hintBadge = snap.hintBadge,
                alreadyInVaultItemId = snap.alreadyInVaultItemId,
                fromCachePrePass = false,
                selected = bucket == BulkMatchBucket.AUTO_MATCHED && selected != null && !safeDraft.effectiveIsUnreleased,
                contentRuleTag = snap.contentRuleTag,
                hintScore = snap.hintScore
            )
        }
        val restoredOverrides = refreshed.ruleOverrides.mapNotNull { (k, v) ->
            BulkContentCategory.entries.firstOrNull { it.name == k }?.let { it to v }
        }.toMap()
        val parsed = BulkTitleParser.parse(refreshed.rawPastedText, refreshed.voiceChips)
        currentEntries = parsed.entries
        _state.value = BulkScanUiState(
            phase = if (restoredItems.isNotEmpty()) BulkScanPhase.DONE else BulkScanPhase.IDLE,
            rawPastedText = refreshed.rawPastedText,
            voiceChips = refreshed.voiceChips,
            totalCount = max(parsed.entries.size, restoredItems.size),
            scannedCount = restoredItems.size,
            etaLabel = "",
            items = restoredItems,
            contentRuleState = BulkContentRuleState(overrides = restoredOverrides),
            statusMessage = "Draft restored · Vault status refreshed"
        )
    }

    fun buildDraftPayload(): BulkImportDraftStore.BulkDraftPayload {
        val cur = _state.value
        val slimItems = cur.items.map { item ->
            BulkImportDraftStore.SlimDraftItemSnapshot(
                id = item.id,
                rawLine = item.rawLine,
                cleanTitle = item.cleanTitle,
                bucket = item.bucket.name,
                selectedProviderKey = item.selectedCandidate?.providerKey,
                mediaKindName = item.mediaKind.name,
                status = item.status,
                progress = item.progress,
                volume = item.volume,
                selectedSeasons = item.selectedSeasons,
                hintBadge = item.hintBadge,
                alreadyInVaultItemId = item.alreadyInVaultItemId,
                contentRuleTag = item.contentRuleTag,
                hintScore = item.hintScore,
                candidates = item.candidates.take(MAX_CANDIDATES).map { c ->
                    BulkImportDraftStore.SlimCandidateSnapshot(
                        source = c.summary.source,
                        providerId = c.summary.providerId,
                        mediaType = c.summary.mediaType,
                        title = c.summary.title,
                        posterUrl = c.summary.posterUrl,
                        year = c.year,
                        airingStatus = c.summary.airingStatus,
                        isOngoing = c.summary.isOngoing,
                        originCountry = c.summary.originCountry.orEmpty(),
                        providerFormat = c.summary.providerFormat,
                        totalEpisodes = c.summary.totalEpisodes,
                        totalChapters = c.summary.totalChapters,
                        runtimeMin = c.summary.runtimeMin,
                        releaseDate = c.summary.releaseDate,
                        seasonCount = c.summary.seasonCount,
                        confidence = c.confidence,
                        relationKeys = c.summary.relationHints.take(12).map { h ->
                            "${h.targetSource}|${h.targetProviderId}|${h.relationType}|${h.targetFormat.orEmpty()}"
                        },
                        collectionName = c.summary.collectionName,
                        genres = c.summary.genres,
                        altTitles = c.summary.altTitles.take(12),
                        englishTitle = c.summary.englishTitle,
                        romajiTitle = c.summary.romajiTitle,
                        seasonNumber = c.summary.seasonNumber,
                        nextAiringEp = c.summary.nextAiringEp,
                        isUnverified = c.isUnverified
                    )
                }
            )
        }
        return BulkImportDraftStore.BulkDraftPayload(
            updatedAtMs = System.currentTimeMillis(),
            rawPastedText = cur.rawPastedText,
            voiceChips = cur.voiceChips,
            items = slimItems,
            ruleOverrides = cur.contentRuleState.overrides.mapKeys { it.key.name }
        )
    }

    private fun launchWorker(pendingIndices: List<Int>) {
        scanJob = scope.launch {
            try {
                for (pos in pendingIndices.indices) {
                    if (pausedFlag) return@launch
                    val entryIndex = pendingIndices[pos]
                    val entry = currentEntries.getOrNull(entryIndex) ?: continue
                    val startMs = System.currentTimeMillis()

                    val (resolved, hitRateLimit) = resolveSingleEntry(entry)
                    if (hitRateLimit) {
                        for (sec in RATE_LIMIT_BACKOFF_SEC downTo 1) {
                            if (pausedFlag) return@launch
                            _state.update {
                                it.copy(
                                    phase = BulkScanPhase.RATE_LIMITED,
                                    cooldownRemainingSec = sec,
                                    statusMessage = "Rate limit reached · cooling down ${sec}s"
                                )
                            }
                            delay(1_000L)
                        }
                        _state.update {
                            it.copy(
                                phase = BulkScanPhase.SCANNING,
                                cooldownRemainingSec = 0,
                                statusMessage = null
                            )
                        }
                        val (retried, _) = resolveSingleEntry(entry)
                        appendResolvedItem(retried, startMs, pendingIndices.size - pos - 1)
                    } else {
                        appendResolvedItem(resolved, startMs, pendingIndices.size - pos - 1)
                    }
                    nextIndexToScan = entryIndex + 1
                }

                _state.update {
                    it.copy(
                        phase = BulkScanPhase.DONE,
                        cooldownRemainingSec = 0,
                        etaLabel = "Done",
                        statusMessage = if (it.cappedOutCount > 0) it.statusMessage else null
                    )
                }
                emitDraftSnapshot()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _state.update {
                    it.copy(
                        phase = BulkScanPhase.PAUSED,
                        statusMessage = "Scan interrupted · tap Resume to continue"
                    )
                }
                emitDraftSnapshot()
            }
        }
    }

    private suspend fun resolveSingleEntry(
        entry: BulkTitleParser.ParsedBulkEntry
    ): Pair<BulkScannedItem, Boolean> {
        val outboundQuery = entry.searchQuery.ifBlank { entry.cleanTitle }
        val coreHead = BulkTitleParser.extractCoreFranchiseHead(outboundQuery)
        val cacheKey = BulkTitleParser.compactSpacingKey(coreHead)
        val pool = mutableListOf<UnifiedMediaSummary>()
        var saw429 = false
        var sawHardError = false

        // Reuse session franchise cache immediately when an expanded sibling season already searched this franchise!
        franchiseLookupCache[cacheKey]?.let { pool += it }

        // TIER 1: Exact stripped canonical query (strictly 1 primary call per provider when not cached!)
        if (pool.isEmpty()) {
            when (val aniRes = aniList.search(outboundQuery, mediaType = null, page = 1, perPage = 12)) {
                is ProviderResult.Success -> pool += aniRes.data
                is ProviderResult.Error -> {
                    if (isRateLimitError(aniRes)) saw429 = true else sawHardError = true
                }
            }
            if (!saw429 && tmdb.isConfigured) {
                when (val tmdbRes = tmdb.search(outboundQuery, posterWidth = posterWidthProvider(), page = 1)) {
                    is ProviderResult.Success -> pool += tmdbRes.data.take(10)
                    is ProviderResult.Error -> {
                        if (isRateLimitError(tmdbRes)) saw429 = true else sawHardError = true
                    }
                }
            }
        }

        if (saw429 && pool.isEmpty()) {
            return buildFallbackItem(entry, BulkMatchBucket.FAILED, "Rate limited") to true
        }

        var ranked = scoreAndRankCandidates(entry, pool + cachedPoolSnapshot)
        var top = ranked.firstOrNull()

        // TIER 2 & TIER 3 Progressive Fallback Ladder (strictly ONLY for weak / missing matches!)
        val fallbackQueries = buildList {
            val compactNoSpaces = BulkTitleParser.compactSpacingKey(outboundQuery)
            if (compactNoSpaces.length >= 3 && !compactNoSpaces.equals(outboundQuery, ignoreCase = true)) {
                add(compactNoSpaces)
            }
            val normalizedClean = BulkTitleParser.normalizeForSearch(outboundQuery)
            if (normalizedClean.length >= 3 && !normalizedClean.equals(outboundQuery, ignoreCase = true)) {
                add(normalizedClean)
            }
            if (coreHead.length >= 3 && !coreHead.equals(outboundQuery, ignoreCase = true)) {
                add(coreHead)
            }
            UniversalSearchEngine.expandQueries(outboundQuery)
                .firstOrNull { !it.equals(outboundQuery, ignoreCase = true) && it.length >= 2 }
                ?.let { add(it) }
        }.distinctBy { it.lowercase(Locale.ROOT) }.take(2)

        for (altQuery in fallbackQueries) {
            if (saw429 || (top != null && top.confidence >= AUTO_MATCH_THRESHOLD)) break
            when (val retryAni = aniList.search(altQuery, mediaType = null, page = 1, perPage = 10)) {
                is ProviderResult.Success -> pool += retryAni.data
                is ProviderResult.Error -> if (isRateLimitError(retryAni)) saw429 = true
            }
            if (!saw429 && tmdb.isConfigured) {
                when (val retryTmdb = tmdb.search(altQuery, posterWidth = posterWidthProvider(), page = 1)) {
                    is ProviderResult.Success -> pool += retryTmdb.data.take(8)
                    is ProviderResult.Error -> if (isRateLimitError(retryTmdb)) saw429 = true
                }
            }
            ranked = scoreAndRankCandidates(entry, pool + cachedPoolSnapshot)
            top = ranked.firstOrNull()
        }

        // Store fetched pool in session franchise cache so sibling expanded seasons (S1, S2, S3) cost 0 extra calls!
        if (pool.isNotEmpty() && cacheKey.length >= 2) {
            franchiseLookupCache[cacheKey] = pool.distinctBy { "${it.source}:${it.providerId}:${it.mediaType}" }
        }

        if (ranked.isEmpty()) {
            val bucket = if (sawHardError) BulkMatchBucket.FAILED else BulkMatchBucket.NOT_FOUND
            return buildFallbackItem(entry, bucket, if (sawHardError) "Network error" else "No match found") to false
        }

        // If this card targets a specific expanded season number (e.g. S1, S2, S3), match the exact main season entry!
        val requestedSeason = entry.hintSeasonStart
        val seasonOptions = if (requestedSeason != null) {
            BulkBatchLogic.buildMainSeasonOptions(
                baseTitle = coreHead,
                pool = pool,
                preferredKind = ranked.first().mediaKind,
                activeItems = cachedVaultSnapshot
            )
        } else emptyList()

        val exactSeasonOption = requestedSeason?.let { rn ->
            seasonOptions.firstOrNull { it.seasonNumber == rn }
        }
        val winning = if (exactSeasonOption != null) {
            BulkCandidate(
                summary = exactSeasonOption.summary,
                mediaKind = exactSeasonOption.mediaKind,
                confidence = 0.96f,
                year = exactSeasonOption.year
            )
        } else ranked.first()

        // Deduplicate switch candidates: keep winner first, prefer alternate formats/franchises over duplicate same-kind noise
        val alternateMatches = ranked.filterNot {
            it.providerKey == winning.providerKey && it.mediaKind == winning.mediaKind
        }
        val orderedCandidates = BulkBatchLogic.filterGhostCandidates(
            (listOf(winning) + alternateMatches)
        ).take(MAX_CANDIDATES)

        val vaultMatch = CanonicalMediaMatcher.findExactTypeMatch(
            activeItems = cachedVaultSnapshot,
            mediaType = winning.mediaKind.coreMediaType,
            source = winning.summary.source,
            providerId = winning.summary.providerId,
            title = winning.summary.title
        ) ?: if (requestedSeason != null) {
            findVaultMatchRespectingSeason(cachedVaultSnapshot, entry)
        } else null

        if (vaultMatch != null) {
            return buildScannedItemFromCandidates(
                entry = entry,
                candidates = orderedCandidates,
                bucket = BulkMatchBucket.ALREADY_ADDED,
                fromCache = false,
                needsReason = null,
                alreadyVaultId = vaultMatch.id
            ) to false
        }

        val second = orderedCandidates.getOrNull(1)
        val closeTie = second != null && (winning.confidence - second.confidence) < AMBIGUITY_TIE_GAP
        val crossMediaTie = closeTie && second != null && second.mediaKind != winning.mediaKind && entry.hintFormatTag == null
        val sequelTie = closeTie && second != null &&
            BulkTitleParser.compactSpacingKey(second.summary.title) != BulkTitleParser.compactSpacingKey(winning.summary.title) &&
            exactSeasonOption == null

        val (bucket, reason) = when {
            winning.confidence < AUTO_MATCH_THRESHOLD ->
                BulkMatchBucket.NEEDS_CHECK to "Low match confidence"
            crossMediaTie ->
                BulkMatchBucket.NEEDS_CHECK to "Close match across ${winning.mediaKind.label} & ${second!!.mediaKind.label}"
            sequelTie ->
                BulkMatchBucket.NEEDS_CHECK to "Multiple close titles found"
            else ->
                BulkMatchBucket.AUTO_MATCHED to null
        }

        return buildScannedItemFromCandidates(
            entry = entry,
            candidates = orderedCandidates,
            bucket = bucket,
            fromCache = false,
            needsReason = reason
        ) to false
    }

    private fun appendResolvedItem(item: BulkScannedItem, startedAtMs: Long, remainingAfter: Int) {
        val elapsed = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(250L)
        durationWindowMs.addLast(elapsed)
        while (durationWindowMs.size > 12) durationWindowMs.removeFirst()

        val eta = computeEtaLabel(remainingAfter)
        _state.update { cur ->
            val nextItems = cur.items + item
            cur.copy(
                scannedCount = nextItems.size,
                etaLabel = eta,
                items = nextItems
            )
        }
        emitDraftSnapshot()
    }

    private fun computeEtaLabel(remainingItems: Int): String {
        if (remainingItems <= 0) return "Done"
        if (durationWindowMs.size < ETA_MIN_SAMPLES) return "Calculating…"
        val avgMs = durationWindowMs.average()
        val totalSec = ((avgMs * remainingItems) / 1000.0).roundToInt().coerceAtLeast(1)
        return if (totalSec < 60) {
            "~${totalSec}s left"
        } else {
            val mins = totalSec / 60
            val secs = totalSec % 60
            if (secs >= 10) "~${mins}m ${secs}s left" else "~${mins}m left"
        }
    }

    private fun scoreAndRankCandidates(
        entry: BulkTitleParser.ParsedBulkEntry,
        pool: List<UnifiedMediaSummary>,
        limit: Int = MAX_CANDIDATES
    ): List<BulkCandidate> {
        val targetNorm = BulkTitleParser.normalizeForSearch(entry.searchQuery.ifBlank { entry.cleanTitle })
        val targetCompact = BulkTitleParser.compactSpacingKey(entry.searchQuery.ifBlank { entry.cleanTitle })
        if (targetNorm.isBlank() && targetCompact.isBlank()) return emptyList()
        val targetTokens = targetNorm.split(' ').filter { it.isNotBlank() }.toSet()

        val deduped = LinkedHashMap<String, BulkCandidate>()
        for (summary in pool) {
            val resolvedType = ContentClassifierAndRuntimeResolver.resolveMediaType(
                source = summary.source,
                rawType = summary.mediaType,
                rawFormat = summary.providerFormat,
                durationMin = summary.runtimeMin,
                fallbackMediaType = summary.mediaType
            )
            val kind = resolveSmartDraftMediaKind(
                mediaType = resolvedType,
                originCountry = summary.originCountry,
                genres = summary.genres,
                providerFormat = summary.providerFormat
            )
            val allNames = buildList {
                add(summary.title)
                summary.englishTitle?.let { add(it) }
                summary.romajiTitle?.let { add(it) }
                addAll(summary.altTitles)
            }
            var bestScore = 0f
            for (name in allNames) {
                val candNorm = BulkTitleParser.normalizeForSearch(name)
                val candCompact = BulkTitleParser.compactSpacingKey(name)
                if (candNorm.isBlank() && candCompact.isBlank()) continue
                val base = scoreNormalizedPair(targetNorm, targetCompact, targetTokens, candNorm, candCompact)
                if (base > bestScore) bestScore = base
            }
            if (bestScore < 0.35f) continue

            val year = summary.releaseDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
            if (!entry.hintYear.isNullOrBlank() && year == entry.hintYear) bestScore += 0.08f
            if (!entry.hintFormatTag.isNullOrBlank() && kind.name.equals(entry.hintFormatTag, ignoreCase = true)) {
                bestScore += 0.10f
            }
            if (entry.hintChapter != null && kind.isReading) bestScore += 0.08f
            if (entry.hintEpisode != null && !kind.isReading && kind != SmartDraftMediaKind.MOVIE) bestScore += 0.06f
            if (entry.hintSeasonStart != null && !kind.isReading && kind != SmartDraftMediaKind.MOVIE) {
                if (BulkBatchLogic.isMainNumberedSeasonWork(summary)) bestScore += 0.05f
            }

            val clamped = bestScore.coerceIn(0f, 1f)
            val key = "${summary.source}:${summary.providerId}:${kind.coreMediaType}"
            val prev = deduped[key]
            if (prev == null || clamped > prev.confidence) {
                deduped[key] = BulkCandidate(
                    summary = summary.copy(mediaType = kind.coreMediaType),
                    mediaKind = kind,
                    confidence = clamped,
                    year = year
                )
            }
        }
        val sorted = deduped.values
            .sortedWith(
                compareByDescending<BulkCandidate> { !BulkBatchLogic.isMetadataGhost(it.summary) }
                    .thenByDescending { it.confidence }
                    .thenByDescending { it.summary.popularity ?: 0.0 }
            )
        return BulkBatchLogic.filterGhostCandidates(sorted).take(limit)
    }

    private fun scoreNormalizedPair(
        targetNorm: String,
        targetCompact: String,
        targetTokens: Set<String>,
        candNorm: String,
        candCompact: String
    ): Float {
        if (targetNorm.isNotEmpty() && targetNorm == candNorm) return 1.0f
        if (targetCompact.isNotEmpty() && targetCompact == candCompact) return 0.99f // Dandadan == Dan Da Dan, Spy x Family == SPY×FAMILY
        if (candNorm.startsWith("$targetNorm ") || targetNorm.startsWith("$candNorm ")) {
            val ratio = minOf(targetNorm.length, candNorm.length).toFloat() /
                maxOf(targetNorm.length, candNorm.length).toFloat()
            return 0.72f + (ratio * 0.22f)
        }
        if (targetCompact.length >= 5 && (candCompact.startsWith(targetCompact) || targetCompact.startsWith(candCompact))) {
            val ratio = minOf(targetCompact.length, candCompact.length).toFloat() /
                maxOf(targetCompact.length, candCompact.length).toFloat()
            if (ratio >= 0.55f) return 0.68f + (ratio * 0.22f)
        }
        val candTokens = candNorm.split(' ').filter { it.isNotBlank() }.toSet()
        if (candTokens.isEmpty() || targetTokens.isEmpty()) return 0f
        val overlap = targetTokens.intersect(candTokens).size.toFloat()
        if (overlap <= 0f) return 0f
        val jaccard = overlap / targetTokens.union(candTokens).size.toFloat()
        val coverage = overlap / targetTokens.size.toFloat()
        return (jaccard * 0.65f + coverage * 0.35f).coerceIn(0f, 0.91f)
    }

    private fun findVaultMatchRespectingSeason(
        activeItems: List<VaultWorkView>,
        entry: BulkTitleParser.ParsedBulkEntry
    ): VaultWorkView? {
        val targetCompact = BulkTitleParser.compactSpacingKey(entry.searchQuery.ifBlank { entry.cleanTitle })
        if (targetCompact.isBlank()) return null
        val matches = activeItems.filter {
            BulkTitleParser.compactSpacingKey(BulkTitleParser.extractCoreFranchiseHead(it.title)) == targetCompact ||
                BulkTitleParser.compactSpacingKey(it.title) == targetCompact
        }
        if (matches.isEmpty()) return null
        val reqSeason = entry.hintSeasonStart ?: return matches.first()
        return matches.firstOrNull { it.season == reqSeason }
    }

    private fun buildScannedItemFromCandidates(
        entry: BulkTitleParser.ParsedBulkEntry,
        candidates: List<BulkCandidate>,
        bucket: BulkMatchBucket,
        fromCache: Boolean,
        needsReason: String?,
        alreadyVaultId: String? = null
    ): BulkScannedItem {
        val winner = candidates.first()
        val isReading = winner.mediaKind.isReading
        val defaultStatus = when {
            entry.hintStatus != null -> entry.hintStatus
            (entry.hintEpisode ?: 0) > 0 && !isReading -> "watching"
            (entry.hintChapter ?: 0) > 0 && isReading -> "watching"
            else -> "watchlist"
        }
        val rawProgress = when {
            isReading -> entry.hintChapter ?: 0
            winner.mediaKind == SmartDraftMediaKind.MOVIE -> 0
            else -> entry.hintEpisode ?: 0
        }
        val baseDraft = buildSmartDraftStateFor(
            summary = winner.summary,
            mediaKind = winner.mediaKind,
            status = defaultStatus,
            progress = rawProgress,
            volume = entry.hintVolume ?: 0
        )
        val initialDraft = when {
            baseDraft.effectiveIsUnreleased -> baseDraft.copy(status = "watchlist", progress = 0)
            entry.hintStatus != null -> SmartDraftReducer.applyManualStatus(baseDraft, entry.hintStatus).state
            rawProgress > 0 -> SmartDraftReducer.applyProgress(baseDraft, rawProgress).state
            else -> baseDraft
        }
        val autoSelect = bucket == BulkMatchBucket.AUTO_MATCHED && !initialDraft.effectiveIsUnreleased
        val seasonNum = entry.hintSeasonStart ?: BulkBatchLogic.extractExplicitSeasonNumber(winner.summary) ?: 1
        return BulkScannedItem(
            id = entry.id,
            rawLine = entry.rawLine,
            cleanTitle = entry.cleanTitle,
            bucket = bucket,
            selectedCandidate = winner,
            candidates = candidates.take(MAX_CANDIDATES),
            mediaKind = winner.mediaKind,
            status = initialDraft.status,
            progress = initialDraft.progress,
            volume = entry.hintVolume ?: 0,
            selectedSeasons = listOf(seasonNum),
            hintBadge = entry.hintBadgeLabel,
            alreadyInVaultItemId = alreadyVaultId,
            fromCachePrePass = fromCache,
            needsReason = needsReason,
            selected = autoSelect,
            hintScore = entry.hintScore
        )
    }

    private fun buildFallbackItem(
        entry: BulkTitleParser.ParsedBulkEntry,
        bucket: BulkMatchBucket,
        reason: String
    ): BulkScannedItem = BulkScannedItem(
        id = entry.id,
        rawLine = entry.rawLine,
        cleanTitle = entry.cleanTitle,
        bucket = bucket,
        selectedCandidate = null,
        candidates = emptyList(),
        mediaKind = when (entry.hintFormatTag) {
            "manga" -> SmartDraftMediaKind.MANGA
            "manhwa" -> SmartDraftMediaKind.MANHWA
            "movie" -> SmartDraftMediaKind.MOVIE
            "series" -> SmartDraftMediaKind.SERIES
            "kdrama" -> SmartDraftMediaKind.KDRAMA
            else -> if (entry.hintChapter != null || entry.hintVolume != null) SmartDraftMediaKind.MANGA else SmartDraftMediaKind.ANIME
        },
        status = entry.hintStatus ?: "watchlist",
        progress = entry.hintChapter ?: entry.hintEpisode ?: 0,
        volume = entry.hintVolume ?: 0,
        selectedSeasons = buildSelectedSeasons(entry),
        hintBadge = entry.hintBadgeLabel,
        needsReason = reason,
        selected = false,
        hintScore = entry.hintScore
    )

    private fun buildSelectedSeasons(entry: BulkTitleParser.ParsedBulkEntry): List<Int> =
        entry.effectiveSeasons.ifEmpty { listOf(1) }

    private fun isRateLimitError(err: ProviderResult.Error): Boolean =
        err.code == 429 || err.category.equals("rate_limit", ignoreCase = true) ||
            err.message.contains("429") || err.message.contains("rate limit", ignoreCase = true)

    private fun emitDraftSnapshot() {
        onDraftDirty(buildDraftPayload())
    }
}
