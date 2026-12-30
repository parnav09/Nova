package com.example.domain

import com.example.data.local.BulkImportDraftStore
import com.example.data.local.VaultWorkView
import com.example.data.remote.AniListClient
import com.example.data.remote.ProviderResult
import com.example.data.remote.TmdbClient
import com.example.data.remote.UnifiedMediaSummary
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
    ANIME("Anime"),
    SERIES("Series"),
    KDRAMA("K-Drama"),
    MOVIES("Movies"),
    MANGA("Manga"),
    MANHWA("Manhwa"),
    NEEDS_CHECK("Needs Check"),
    ALREADY_ADDED("Already Added")
}

data class BulkCommitBanner(
    val message: String,
    val createdIds: List<String>,
    val isUndone: Boolean = false
)

data class BulkCandidate(
    val summary: UnifiedMediaSummary,
    val mediaKind: SmartDraftMediaKind,
    val confidence: Float,
    val year: String
) {
    val providerKey: String get() = "${summary.source}:${summary.providerId}"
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
    val selected: Boolean = false
) {
    val isSelectable: Boolean get() = bucket != BulkMatchBucket.ALREADY_ADDED && selectedCandidate != null

    /** Shared conversion into Phase 1's pure SmartDraftState so drawer + batch Done stay 100% consistent. */
    fun toSmartDraftState(): SmartDraftState {
        val summary = selectedCandidate?.summary
        val airingStatus = summary?.airingStatus.orEmpty()
        val isOngoing = if (mediaKind == SmartDraftMediaKind.MOVIE) false else (summary?.isOngoing == true)
        val isHiatus = airingStatus.contains("hiatus", ignoreCase = true)
        val total = if (mediaKind.isReading) summary?.totalChapters else summary?.totalEpisodes
        val releaseDate = summary?.releaseDate.orEmpty()
        val isUnreleased = summary != null && TrackingEngine.isUnreleased(
            airingStatus = airingStatus,
            isOngoing = isOngoing,
            airedCount = null,
            total = total,
            releaseDate = releaseDate
        )
        val maxCap = when {
            isUnreleased -> 0
            mediaKind == SmartDraftMediaKind.MOVIE ->
                (summary?.runtimeMin?.takeIf { it > 0 } ?: TodayWatchTimeEngine.DEFAULT_MOVIE_RUNTIME_MIN)
            mediaKind.isReading -> total ?: summary?.nextAiringEp?.takeIf { it > 1 }?.minus(1)
            else -> {
                val aired = summary?.nextAiringEp?.takeIf { it > 1 }?.minus(1)
                if (isOngoing && aired != null && aired > 0) aired else total ?: aired
            }
        }
        val knownTotal = when {
            mediaKind == SmartDraftMediaKind.MOVIE -> maxCap
            isOngoing || isHiatus -> null
            else -> total
        }
        return SmartDraftState(
            mediaKind = mediaKind,
            status = if (isUnreleased) "watchlist" else status,
            progress = if (isUnreleased) 0 else progress,
            maxAvailable = maxCap,
            knownTotal = knownTotal,
            volume = volume,
            isOngoing = isOngoing,
            isHiatus = isHiatus,
            isUnreleased = isUnreleased,
            releaseDate = releaseDate
        )
    }

    fun matchesTab(tab: BulkReviewTab): Boolean = when (tab) {
        BulkReviewTab.ALL -> true
        BulkReviewTab.ANIME -> mediaKind == SmartDraftMediaKind.ANIME
        BulkReviewTab.SERIES -> mediaKind == SmartDraftMediaKind.SERIES
        BulkReviewTab.KDRAMA -> mediaKind == SmartDraftMediaKind.KDRAMA
        BulkReviewTab.MOVIES -> mediaKind == SmartDraftMediaKind.MOVIE
        BulkReviewTab.MANGA -> mediaKind == SmartDraftMediaKind.MANGA
        BulkReviewTab.MANHWA -> mediaKind == SmartDraftMediaKind.MANHWA
        BulkReviewTab.NEEDS_CHECK -> bucket == BulkMatchBucket.NEEDS_CHECK || bucket == BulkMatchBucket.NOT_FOUND || bucket == BulkMatchBucket.FAILED
        BulkReviewTab.ALREADY_ADDED -> bucket == BulkMatchBucket.ALREADY_ADDED
    }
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
    val items: List<BulkScannedItem> = emptyList()
) {
    val autoMatchedCount: Int get() = items.count { it.bucket == BulkMatchBucket.AUTO_MATCHED }
    val needsCheckCount: Int get() = items.count { it.bucket == BulkMatchBucket.NEEDS_CHECK }
    val alreadyAddedCount: Int get() = items.count { it.bucket == BulkMatchBucket.ALREADY_ADDED }
    val notFoundCount: Int get() = items.count { it.bucket == BulkMatchBucket.NOT_FOUND }
    val failedCount: Int get() = items.count { it.bucket == BulkMatchBucket.FAILED }
    val selectedCount: Int get() = items.count { it.selected && it.isSelectable }
    val verifiedSelectableCount: Int get() = items.count { it.bucket == BulkMatchBucket.AUTO_MATCHED && it.selectedCandidate != null }
    val isActiveOrPaused: Boolean
        get() = phase == BulkScanPhase.SCANNING ||
            phase == BulkScanPhase.PAUSED ||
            phase == BulkScanPhase.RATE_LIMITED
}

/**
 * Pure batch status override helper reusing Phase 1's SmartDraftReducer verbatim.
 * Guarantees Ongoing/Airing/Hiatus items map safely to Watching/Reading + Caught Up,
 * and Upcoming items remain locked to Plan.
 */
object BulkBatchLogic {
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
}

/**
 * ViewModel-hosted Bulk Import scanner (`viewModelScope`).
 *
 * Guarantees:
 * - Zero Gemini / Auto-Recap calls anywhere.
 * - Pre-pass checks live Vault + in-memory cache pool with 0 network calls.
 * - Initial wave issues AT MOST 1 primary search query per title using clean `entry.searchQuery`
 *   (parenthetical year/tags stripped strictly from outbound query, year used to boost ranking!).
 * - Secondary `expandQueries` fallback runs ONLY for weak / `NEEDS_CHECK` / `NOT_FOUND` results.
 * - Calm HTTP 429 cooldown countdown preserving all already-matched items.
 * - Pause / Resume / Stop safe cancellation (always rethrows `CancellationException`).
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
        const val MAX_CANDIDATES = 5
        private const val RATE_LIMIT_BACKOFF_SEC = 18
        private const val ETA_MIN_SAMPLES = 3
    }

    private val _state = MutableStateFlow(BulkScanUiState())
    val state: StateFlow<BulkScanUiState> = _state.asStateFlow()

    private var scanJob: Job? = null
    private var pausedFlag: Boolean = false
    private var currentEntries: List<BulkTitleParser.ParsedBulkEntry> = emptyList()
    private var nextIndexToScan: Int = 0
    private var cachedVaultSnapshot: List<VaultWorkView> = emptyList()
    private var cachedPoolSnapshot: List<UnifiedMediaSummary> = emptyList()
    private val durationWindowMs = ArrayDeque<Long>()

    fun updateInputText(text: String) {
        _state.update { it.copy(rawPastedText = text) }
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
        _state.value = BulkScanUiState()
        onQueueEmptied()
    }

    // --- Phase 3 Review Mutations ---

    fun toggleItemSelected(itemId: String) {
        _state.update { cur ->
            cur.copy(items = cur.items.map { item ->
                if (item.id == itemId && item.isSelectable) item.copy(selected = !item.selected) else item
            })
        }
    }

    fun selectAllInTab(tab: BulkReviewTab) {
        _state.update { cur ->
            val selectableInTab = cur.items.filter { it.matchesTab(tab) && it.isSelectable }
            val allAlreadySelected = selectableInTab.isNotEmpty() && selectableInTab.all { it.selected }
            cur.copy(items = cur.items.map { item ->
                if (item.matchesTab(tab) && item.isSelectable) item.copy(selected = !allAlreadySelected) else item
            })
        }
    }

    fun selectVerifiedOnly(tab: BulkReviewTab) {
        _state.update { cur ->
            cur.copy(items = cur.items.map { item ->
                if (item.matchesTab(tab)) {
                    item.copy(selected = item.bucket == BulkMatchBucket.AUTO_MATCHED && item.selectedCandidate != null)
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

    fun switchCandidate(itemId: String, candidate: BulkCandidate, activeItems: List<VaultWorkView>) {
        _state.update { cur ->
            val next = cur.items.map { item ->
                if (item.id != itemId) return@map item
                val vaultMatch = CanonicalMediaMatcher.findExactTypeMatch(
                    activeItems = activeItems,
                    mediaType = candidate.mediaKind.coreMediaType,
                    source = candidate.summary.source,
                    providerId = candidate.summary.providerId,
                    title = candidate.summary.title
                )
                val isAlreadyInVault = vaultMatch != null
                val nextProgress = if (candidate.mediaKind == SmartDraftMediaKind.MOVIE) 0 else item.progress
                val temp = item.copy(
                    selectedCandidate = candidate,
                    mediaKind = candidate.mediaKind,
                    bucket = if (isAlreadyInVault) BulkMatchBucket.ALREADY_ADDED else BulkMatchBucket.AUTO_MATCHED,
                    alreadyInVaultItemId = vaultMatch?.id,
                    needsReason = null,
                    progress = nextProgress,
                    selected = !isAlreadyInVault
                )
                // Re-clamp against new candidate's release/ongoing rules
                val draft = SmartDraftReducer.applyProgress(temp.toSmartDraftState(), temp.progress).state
                temp.copy(status = draft.status, progress = draft.progress)
            }
            cur.copy(items = next)
        }
        emitDraftSnapshot()
    }

    fun updateItemDraft(
        itemId: String,
        nextKind: SmartDraftMediaKind,
        nextStatus: String,
        nextProgress: Int,
        nextVolume: Int,
        nextSeasons: List<Int>
    ) {
        _state.update { cur ->
            val next = cur.items.map { item ->
                if (item.id != itemId) return@map item
                item.copy(
                    mediaKind = nextKind,
                    status = nextStatus,
                    progress = nextProgress,
                    volume = nextVolume,
                    selectedSeasons = nextSeasons.distinct().sorted().ifEmpty { listOf(1) }
                )
            }
            cur.copy(items = next)
        }
        emitDraftSnapshot()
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

    // --- Scanning Engine ---

    fun startScan(
        activeItems: List<VaultWorkView>,
        localCachePool: List<UnifiedMediaSummary>
    ) {
        val cur = _state.value
        val parsed = BulkTitleParser.parse(cur.rawPastedText, cur.voiceChips)
        if (parsed.entries.isEmpty()) {
            _state.update {
                it.copy(statusMessage = "Paste titles or add voice chips first.")
            }
            return
        }

        stopScan()
        pausedFlag = false
        cachedVaultSnapshot = activeItems
        cachedPoolSnapshot = localCachePool
        currentEntries = parsed.entries
        nextIndexToScan = 0
        durationWindowMs.clear()

        val preResolved = mutableListOf<BulkScannedItem>()
        val pendingIndices = mutableListOf<Int>()

        parsed.entries.forEachIndexed { idx, entry ->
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
                    selected = false
                )
            } else {
                val localCandidates = scoreAndRankCandidates(entry, localCachePool)
                val top = localCandidates.firstOrNull()
                val second = localCandidates.getOrNull(1)
                val isStrongLocal = top != null &&
                    top.confidence >= 0.90f &&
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
            totalCount = parsed.entries.size,
            scannedCount = preResolved.size,
            etaLabel = if (pendingIndices.isEmpty()) "Done" else "Calculating…",
            cooldownRemainingSec = 0,
            statusMessage = when {
                parsed.cappedOutCount > 0 ->
                    "Loaded first ${parsed.softCap} titles (${parsed.cappedOutCount} extra ignored)"
                pendingIndices.isEmpty() ->
                    "All ${parsed.entries.size} titles matched locally"
                else -> null
            },
            cappedOutCount = parsed.cappedOutCount,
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
                    seasonCount = c.seasonCount
                )
                val kind = resolveSmartDraftMediaKind(
                    mediaType = c.mediaType,
                    originCountry = c.originCountry,
                    genres = emptyList(),
                    providerFormat = c.providerFormat
                )
                BulkCandidate(
                    summary = summary,
                    mediaKind = kind,
                    confidence = c.confidence,
                    year = c.year
                )
            }
            val selected = candidates.firstOrNull { it.providerKey == snap.selectedProviderKey }
                ?: candidates.firstOrNull()
            val bucket = runCatching { BulkMatchBucket.valueOf(snap.bucket) }
                .getOrDefault(BulkMatchBucket.NEEDS_CHECK)
            val kind = runCatching { SmartDraftMediaKind.valueOf(snap.mediaKindName) }
                .getOrDefault(selected?.mediaKind ?: SmartDraftMediaKind.ANIME)
            BulkScannedItem(
                id = snap.id,
                rawLine = snap.rawLine,
                cleanTitle = snap.cleanTitle,
                bucket = bucket,
                selectedCandidate = selected,
                candidates = candidates,
                mediaKind = kind,
                status = snap.status,
                progress = snap.progress,
                volume = snap.volume,
                selectedSeasons = snap.selectedSeasons.ifEmpty { listOf(1) },
                hintBadge = snap.hintBadge,
                alreadyInVaultItemId = snap.alreadyInVaultItemId,
                fromCachePrePass = false,
                selected = bucket == BulkMatchBucket.AUTO_MATCHED && selected != null
            )
        }
        val parsed = BulkTitleParser.parse(refreshed.rawPastedText, refreshed.voiceChips)
        currentEntries = parsed.entries
        _state.value = BulkScanUiState(
            phase = if (restoredItems.isNotEmpty() && restoredItems.size >= parsed.entries.size) {
                BulkScanPhase.DONE
            } else BulkScanPhase.IDLE,
            rawPastedText = refreshed.rawPastedText,
            voiceChips = refreshed.voiceChips,
            totalCount = max(parsed.entries.size, restoredItems.size),
            scannedCount = restoredItems.size,
            etaLabel = "",
            items = restoredItems,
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
                        confidence = c.confidence
                    )
                }
            )
        }
        return BulkImportDraftStore.BulkDraftPayload(
            updatedAtMs = System.currentTimeMillis(),
            rawPastedText = cur.rawPastedText,
            voiceChips = cur.voiceChips,
            items = slimItems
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
                        statusMessage = null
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
        val pool = mutableListOf<UnifiedMediaSummary>()
        var saw429 = false
        var sawHardError = false
        val outboundQuery = entry.searchQuery.ifBlank { entry.cleanTitle }

        // INITIAL WAVE: strictly 1 primary AniList query + 1 primary TMDB query (no parenthetical tags!)
        when (val aniRes = aniList.search(outboundQuery, mediaType = null, page = 1, perPage = 8)) {
            is ProviderResult.Success -> pool += aniRes.data
            is ProviderResult.Error -> {
                if (isRateLimitError(aniRes)) saw429 = true else sawHardError = true
            }
        }
        if (!saw429 && tmdb.isConfigured) {
            when (val tmdbRes = tmdb.search(outboundQuery, posterWidth = posterWidthProvider(), page = 1)) {
                is ProviderResult.Success -> pool += tmdbRes.data.take(8)
                is ProviderResult.Error -> {
                    if (isRateLimitError(tmdbRes)) saw429 = true else sawHardError = true
                }
            }
        }

        if (saw429 && pool.isEmpty()) {
            return buildFallbackItem(entry, BulkMatchBucket.FAILED, "Rate limited") to true
        }

        var ranked = scoreAndRankCandidates(entry, pool + cachedPoolSnapshot)
        var top = ranked.firstOrNull()

        // Secondary expandQueries retry runs ONLY for weak / missing initial wave matches!
        val needsRetry = !saw429 && (top == null || top.confidence < AUTO_MATCH_THRESHOLD)
        if (needsRetry) {
            val altQuery = UniversalSearchEngine.expandQueries(outboundQuery)
                .firstOrNull { !it.equals(outboundQuery, ignoreCase = true) && it.length >= 2 }
            if (altQuery != null) {
                when (val retryAni = aniList.search(altQuery, mediaType = null, page = 1, perPage = 6)) {
                    is ProviderResult.Success -> pool += retryAni.data
                    is ProviderResult.Error -> if (isRateLimitError(retryAni)) saw429 = true
                }
                if (!saw429 && tmdb.isConfigured && pool.none { it.source.equals("tmdb", ignoreCase = true) }) {
                    when (val retryTmdb = tmdb.search(altQuery, posterWidth = posterWidthProvider(), page = 1)) {
                        is ProviderResult.Success -> pool += retryTmdb.data.take(6)
                        is ProviderResult.Error -> if (isRateLimitError(retryTmdb)) saw429 = true
                    }
                }
                ranked = scoreAndRankCandidates(entry, pool + cachedPoolSnapshot)
                top = ranked.firstOrNull()
            }
        }

        if (ranked.isEmpty()) {
            val bucket = if (sawHardError) BulkMatchBucket.FAILED else BulkMatchBucket.NOT_FOUND
            return buildFallbackItem(entry, bucket, if (sawHardError) "Network error" else "No match found") to false
        }

        val winning = ranked.first()
        val vaultMatch = CanonicalMediaMatcher.findExactTypeMatch(
            activeItems = cachedVaultSnapshot,
            mediaType = winning.mediaKind.coreMediaType,
            source = winning.summary.source,
            providerId = winning.summary.providerId,
            title = winning.summary.title
        )
        val asksDifferentSeason = entry.hintSeasonStart != null &&
            vaultMatch != null &&
            vaultMatch.season != entry.hintSeasonStart
        if (vaultMatch != null && !asksDifferentSeason) {
            return buildScannedItemFromCandidates(
                entry = entry,
                candidates = ranked,
                bucket = BulkMatchBucket.ALREADY_ADDED,
                fromCache = false,
                needsReason = null,
                alreadyVaultId = vaultMatch.id
            ) to false
        }

        val second = ranked.getOrNull(1)
        val closeTie = second != null && (winning.confidence - second.confidence) < AMBIGUITY_TIE_GAP
        val crossMediaTie = closeTie && second != null && second.mediaKind != winning.mediaKind
        val sequelTie = closeTie && second != null &&
            NovaTextUtils.normalizeTitle(second.summary.title) != NovaTextUtils.normalizeTitle(winning.summary.title)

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
            candidates = ranked,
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
        pool: List<UnifiedMediaSummary>
    ): List<BulkCandidate> {
        val targetNorm = NovaTextUtils.normalizeTitle(entry.searchQuery.ifBlank { entry.cleanTitle })
        if (targetNorm.isBlank()) return emptyList()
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
                val candNorm = NovaTextUtils.normalizeTitle(name)
                if (candNorm.isBlank()) continue
                val base = scoreNormalizedPair(targetNorm, targetTokens, candNorm)
                if (base > bestScore) bestScore = base
            }
            if (bestScore < 0.35f) continue

            val year = summary.releaseDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
            // Year hint boost from stripped parenthetical e.g. "(2019)"
            if (!entry.hintYear.isNullOrBlank() && year == entry.hintYear) bestScore += 0.08f
            if (entry.hintChapter != null && kind.isReading) bestScore += 0.08f
            if (entry.hintEpisode != null && !kind.isReading && kind != SmartDraftMediaKind.MOVIE) bestScore += 0.06f
            if (entry.hintSeasonStart != null && !kind.isReading && kind != SmartDraftMediaKind.MOVIE) bestScore += 0.04f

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
        return deduped.values
            .sortedWith(compareByDescending<BulkCandidate> { it.confidence }.thenByDescending { it.summary.popularity ?: 0.0 })
            .take(MAX_CANDIDATES)
    }

    private fun scoreNormalizedPair(
        targetNorm: String,
        targetTokens: Set<String>,
        candNorm: String
    ): Float {
        if (targetNorm == candNorm) return 1.0f
        if (candNorm.startsWith("$targetNorm ") || targetNorm.startsWith("$candNorm ")) {
            val ratio = minOf(targetNorm.length, candNorm.length).toFloat() /
                maxOf(targetNorm.length, candNorm.length).toFloat()
            return 0.72f + (ratio * 0.22f)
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
        val norm = NovaTextUtils.normalizeTitle(entry.searchQuery.ifBlank { entry.cleanTitle })
        if (norm.isBlank()) return null
        val matches = activeItems.filter {
            NovaTextUtils.normalizeTitle(it.title) == norm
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
        val temp = BulkScannedItem(
            id = entry.id,
            rawLine = entry.rawLine,
            cleanTitle = entry.cleanTitle,
            bucket = bucket,
            selectedCandidate = winner,
            candidates = candidates.take(MAX_CANDIDATES),
            mediaKind = winner.mediaKind,
            status = defaultStatus,
            progress = rawProgress,
            volume = entry.hintVolume ?: 0,
            selectedSeasons = buildSelectedSeasons(entry),
            hintBadge = entry.hintBadgeLabel,
            alreadyInVaultItemId = alreadyVaultId,
            fromCachePrePass = fromCache,
            needsReason = needsReason,
            selected = bucket == BulkMatchBucket.AUTO_MATCHED
        )
        // Enforce Ongoing/Caught Up & Upcoming Plan locks immediately on parsed hints
        val initialDraft = if (entry.hintStatus != null) {
            SmartDraftReducer.applyManualStatus(temp.toSmartDraftState(), entry.hintStatus).state
        } else if (rawProgress > 0) {
            SmartDraftReducer.applyProgress(temp.toSmartDraftState(), rawProgress).state
        } else {
            temp.toSmartDraftState()
        }
        return temp.copy(status = initialDraft.status, progress = initialDraft.progress)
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
        mediaKind = if (entry.hintChapter != null || entry.hintVolume != null) SmartDraftMediaKind.MANGA else SmartDraftMediaKind.ANIME,
        status = entry.hintStatus ?: "watchlist",
        progress = entry.hintChapter ?: entry.hintEpisode ?: 0,
        volume = entry.hintVolume ?: 0,
        selectedSeasons = buildSelectedSeasons(entry),
        hintBadge = entry.hintBadgeLabel,
        needsReason = reason,
        selected = false
    )

    private fun buildSelectedSeasons(entry: BulkTitleParser.ParsedBulkEntry): List<Int> {
        val start = entry.hintSeasonStart ?: return listOf(1)
        val end = entry.hintSeasonEnd?.coerceAtLeast(start) ?: start
        return (start..minOf(end, start + 15)).toList()
    }

    private fun isRateLimitError(err: ProviderResult.Error): Boolean =
        err.code == 429 || err.category.equals("rate_limit", ignoreCase = true) ||
            err.message.contains("429") || err.message.contains("rate limit", ignoreCase = true)

    private fun emitDraftSnapshot() {
        onDraftDirty(buildDraftPayload())
    }
}
