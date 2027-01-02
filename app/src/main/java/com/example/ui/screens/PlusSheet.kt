package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.BulkImportDraftStore
import com.example.data.local.VaultWorkView
import com.example.data.remote.UnifiedMediaDetails
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.BulkCandidate
import com.example.domain.BulkCommitBanner
import com.example.domain.BulkContentCategory
import com.example.domain.BulkContentRules
import com.example.domain.BulkFileImporter
import com.example.domain.BulkFranchiseLookupResult
import com.example.domain.BulkReviewTab
import com.example.domain.BulkScanUiState
import com.example.domain.BulkScannedItem
import com.example.domain.BulkSeasonOption
import com.example.domain.BulkShowsSubChip
import com.example.domain.BulkStackEngine
import com.example.domain.BulkStackEntry
import com.example.domain.CanonicalMediaMatcher
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.MediaTerminology
import com.example.domain.NovaTextUtils
import com.example.domain.PlusCrossTabResolver
import com.example.domain.SeasonMetadataCodec
import com.example.domain.TodayWatchTimeEngine
import com.example.domain.TrackingEngine
import com.example.ui.PlusSheetState
import com.example.ui.components.SmartCompactStepper
import com.example.ui.components.SmartDraftMediaKind
import com.example.ui.components.SmartDraftReducer
import com.example.ui.components.SmartDraftState
import com.example.ui.components.SmartMovieRuntimeControl
import com.example.ui.components.resolveSmartDraftMediaKind
import com.example.ui.design.MagneticStatusTrack
import com.example.ui.design.NovaMotion
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.design.rememberNovaReducedMotion
import com.example.ui.design.tactilePressScale
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldSoft
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PerformanceTier
import com.example.ui.theme.PureWhite
import com.example.ui.theme.ScrimModal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private enum class PlusSearchPhase {
    IDLE,
    SEARCHING,
    RESULTS,
    EMPTY
}

@Composable
fun PlusBottomSheet(
    state: PlusSheetState,
    existingItem: VaultWorkView?,
    searchResults: List<UnifiedMediaSummary>,
    onSearchQuery: (String) -> Unit,
    onImportGallery: suspend (Uri) -> String?,
    onSaveDraft: (String, String, String, String?) -> Unit,
    onDiscardDraft: () -> Unit,
    onSave: (
        editingItemId: String?,
        source: String,
        providerId: String,
        mediaType: String,
        title: String,
        status: String,
        isOngoing: Boolean,
        season: Int,
        episode: Int,
        totalEpisodes: Int?,
        chapter: Int,
        volume: Int,
        totalChapters: Int?,
        watchCount: Int,
        runtimeOverrideMin: Int?,
        providerRuntimeMin: Int?,
        posterUrl: String?,
        backdropUrl: String?,
        accentHex: String?,
        publicRating: Float?,
        synopsis: String,
        studio: String,
        releaseDate: String,
        tagsRaw: String,
        providerFormat: String?,
        originCountry: String,
        genres: List<String>,
        watchedMinutes: Int,
        saveAndAddAnother: Boolean,
        airedCount: Int?,
        airingStatus: String,
        statusExplicitOverride: Boolean
    ) -> Unit,
    onDismiss: () -> Unit,
    sheetModifier: Modifier = Modifier,
    onShowToast: (String) -> Unit = {},
    onRequestExtremeJumpConfirm: (
        title: String,
        mediaType: String,
        currentValue: Int,
        proposedValue: Int,
        onConfirm: () -> Unit
    ) -> Unit = { _, _, _, _, cb -> cb() },
    remoteDetails: UnifiedMediaDetails? = null,
    activeItems: List<VaultWorkView> = emptyList(),
    candidatePool: List<UnifiedMediaSummary> = emptyList(),
    isSearching: Boolean = false,
    completedSearchQuery: String = "",
    onClearSuggestions: () -> Unit = {},
    onHydrateCrossTabCandidates: (String) -> Unit = {},
    onEditExisting: ((String) -> Unit)? = null,
    bulkScanState: BulkScanUiState = BulkScanUiState(),
    bulkAvailableDraft: BulkImportDraftStore.BulkDraftPayload? = null,
    onBulkInputTextChange: (String) -> Unit = {},
    onBulkAddVoiceChips: (List<String>) -> Unit = {},
    onBulkUpdateVoiceChip: (Int, String) -> Unit = { _, _ -> },
    onBulkSplitVoiceChip: (Int) -> Unit = {},
    onBulkRemoveVoiceChip: (Int) -> Unit = {},
    onBulkClearAll: () -> Unit = {},
    onBulkStartScan: () -> Unit = {},
    onBulkPauseScan: () -> Unit = {},
    onBulkResumeScan: () -> Unit = {},
    onBulkStopScan: () -> Unit = {},
    onBulkResumeDraft: () -> Unit = {},
    onBulkDiscardDraft: () -> Unit = {},
    bulkCommitBanner: BulkCommitBanner? = null,
    onBulkToggleSelect: (String) -> Unit = {},
    onBulkSelectAllInTab: (BulkReviewTab) -> Unit = {},
    onBulkSelectVerifiedOnly: (BulkReviewTab) -> Unit = {},
    onBulkApplyBatchStatus: (String) -> Unit = {},
    onBulkCommitSelected: (Boolean) -> Unit = {},
    onBulkSwitchCandidate: (String, BulkCandidate) -> Unit = { _, _ -> },
    onBulkApplySwitchSelections: (String, List<BulkCandidate>) -> Unit = { _, _ -> },
    onBulkAddSwitchSelectionsNow: (String, List<BulkCandidate>) -> Unit = { _, _ -> },
    onBulkLoadFranchise: suspend (BulkScannedItem) -> BulkFranchiseLookupResult = { item ->
        BulkFranchiseLookupResult(
            baseTitle = item.cleanTitle,
            alternatives = emptyList(),
            seasonOptions = emptyList()
        )
    },
    onBulkAddSiblingSeason: (String, BulkSeasonOption) -> Unit = { _, _ -> },
    onBulkPreviewSummary: ((UnifiedMediaSummary, String?) -> Unit)? = null,
    onBulkUpdateItemDraft: (String, SmartDraftMediaKind, String, Int, Int, List<Int>, BulkCandidate?) -> Unit = { _, _, _, _, _, _, _ -> },
    onBulkUndoCommit: () -> Unit = {},
    onBulkRedoCommit: () -> Unit = {},
    onBulkDismissBanner: () -> Unit = {},
    bulkBlueprintCatalog: StoryBlueprintCatalog? = null,
    onBulkToggleStackSelected: ((Set<String>) -> Unit)? = null,
    onBulkToggleContentRule: ((BulkReviewTab, BulkShowsSubChip, BulkContentCategory, Boolean) -> Unit)? = null,
    onBulkResetContentRules: ((BulkReviewTab, BulkShowsSubChip) -> Unit)? = null,
    onBulkSelectAllInShows: ((BulkReviewTab, BulkShowsSubChip) -> Unit)? = null,
    onBulkSelectVerifiedInShows: ((BulkReviewTab, BulkShowsSubChip) -> Unit)? = null,
    onBulkDismissDeltaToast: (() -> Unit)? = null,
    onBulkParseFileUri: (suspend (Uri) -> BulkFileImporter.ImportResult)? = null,
    onBulkApplyFileImport: ((BulkFileImporter.ImportResult.Success, Boolean) -> Unit)? = null,
    onBulkRetryFailed: (() -> Unit)? = null
) {
    val prefill = state.prefilledSummary
    val scope = rememberCoroutineScope()
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()

    val initialSource = existingItem?.source ?: prefill?.source ?: "custom"
    val initialFormat = prefill?.providerFormat
        ?: if (existingItem?.subtype == "anime_movie") "MOVIE" else null
    val initialProviderRuntime = prefill?.runtimeMin
        ?: existingItem?.runtimeMin?.takeIf { existingItem.runtimeSource == "provider" }
    val initialOriginCountry = existingItem?.originCountry ?: prefill?.originCountry ?: ""
    val initialGenres = remember(state, existingItem) {
        prefill?.genres?.takeIf { it.isNotEmpty() } ?: existingItem?.genresJson?.let { json ->
            runCatching {
                val arr = JSONArray(json)
                List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
            }.getOrDefault(emptyList())
        } ?: emptyList()
    }
    val initialMediaType = remember(state, existingItem) {
        when {
            existingItem != null -> ContentClassifierAndRuntimeResolver.resolveMediaType(
                source = existingItem.source,
                rawType = existingItem.mediaType,
                rawFormat = initialFormat,
                durationMin = initialProviderRuntime?.takeIf {
                    existingItem.subtype == "anime_movie" || existingItem.mediaType == "movie"
                },
                fallbackMediaType = existingItem.mediaType
            )
            prefill != null -> ContentClassifierAndRuntimeResolver.resolveMediaType(
                source = prefill.source,
                rawType = prefill.mediaType,
                rawFormat = prefill.providerFormat,
                durationMin = prefill.runtimeMin,
                fallbackMediaType = prefill.mediaType
            )
            else -> "anime"
        }
    }
    val initialMediaKind = remember(state, existingItem) {
        resolveSmartDraftMediaKind(
            mediaType = initialMediaType,
            originCountry = initialOriginCountry,
            genres = initialGenres,
            providerFormat = initialFormat
        )
    }

    var selectedHubTab by remember(state, existingItem) { mutableStateOf(AddHubTab.SINGLE) }
    var bulkSwitchSheetItemId by remember(state) { mutableStateOf<String?>(null) }
    var bulkDraftSheetItemId by remember(state) { mutableStateOf<String?>(null) }
    var bulkShowRulesSheet by remember(state) { mutableStateOf(false) }
    var bulkRulesTabContext by remember(state) { mutableStateOf(BulkReviewTab.ALL to BulkShowsSubChip.ALL) }
    var bulkDrawerFranchiseKey by remember(state) { mutableStateOf<String?>(null) }
    var bulkDrawerTabContext by remember(state) { mutableStateOf(BulkReviewTab.ALL to BulkShowsSubChip.ALL) }
    var source by remember(state, existingItem) { mutableStateOf(initialSource) }
    var providerId by remember(state, existingItem) { mutableStateOf(existingItem?.providerId ?: prefill?.providerId ?: "") }
    var providerFormat by remember(state, existingItem) { mutableStateOf(initialFormat) }
    var originCountry by remember(state, existingItem) { mutableStateOf(initialOriginCountry) }
    var providerOriginCountry by remember(state, existingItem) {
        mutableStateOf(
            if (initialSource.equals("custom", ignoreCase = true)) "" else initialOriginCountry
        )
    }
    var genres by remember(state, existingItem) { mutableStateOf(initialGenres) }
    var mediaKind by remember(state, existingItem) { mutableStateOf(initialMediaKind) }
    var mediaType by remember(state, existingItem) { mutableStateOf(initialMediaType) }
    var title by remember(state, existingItem) { mutableStateOf(existingItem?.title ?: prefill?.title ?: "") }
    var status by remember(state, existingItem) { mutableStateOf(existingItem?.status ?: "watchlist") }
    var statusExplicitOverride by remember(state, existingItem) {
        mutableStateOf(existingItem?.status?.lowercase() in setOf("completed", "onhold", "dropped"))
    }
    var isOngoing by remember(state, existingItem) { mutableStateOf(existingItem?.isOngoing ?: prefill?.isOngoing ?: false) }
    var airingStatus by remember(state, existingItem) {
        mutableStateOf(
            prefill?.airingStatus?.takeIf { it != "unknown" }
                ?: existingItem?.airingStatus
                ?: "unknown"
        )
    }
    var airedCount by remember(state, existingItem) {
        mutableStateOf(
            existingItem?.airedCount?.takeIf { it > 0 }
                ?: existingItem?.nextAiringEp?.takeIf { it > 1 }?.minus(1)
                ?: prefill?.nextAiringEp?.takeIf { it > 1 }?.minus(1)
        )
    }
    var season by remember(state, existingItem) { mutableIntStateOf(existingItem?.season ?: 1) }
    var episode by remember(state, existingItem) { mutableIntStateOf(existingItem?.episode ?: 0) }
    var totalEpisodes by remember(state, existingItem) { mutableStateOf(existingItem?.totalEpisodes ?: prefill?.totalEpisodes) }
    var chapter by remember(state, existingItem) { mutableIntStateOf(existingItem?.chapter ?: 0) }
    var volume by remember(state, existingItem) { mutableIntStateOf(existingItem?.volume ?: 0) }
    var totalChapters by remember(state, existingItem) { mutableStateOf(existingItem?.totalChapters ?: prefill?.totalChapters) }
    var watchCount by remember(state, existingItem) { mutableIntStateOf(existingItem?.watchCount ?: 0) }
    var watchedMinutes by remember(state, existingItem) { mutableIntStateOf(existingItem?.watchedMinutes ?: 0) }
    var runtimeOverride by remember(state, existingItem) { mutableStateOf(existingItem?.runtimeUserOverride) }
    var providerRuntime by remember(state, existingItem) { mutableStateOf(initialProviderRuntime) }
    var allowMovieRuntimeEdit by remember(state, existingItem) { mutableStateOf(false) }
    var posterUrl by remember(state, existingItem) { mutableStateOf(existingItem?.posterUrl ?: prefill?.posterUrl) }
    var backdropUrl by remember(state, existingItem) { mutableStateOf(existingItem?.backdropUrl ?: prefill?.backdropUrl) }
    var accentHex by remember(state, existingItem) { mutableStateOf(existingItem?.accentA ?: prefill?.accentHex) }
    var publicRating by remember(state, existingItem) { mutableStateOf(existingItem?.publicRating ?: prefill?.publicRating) }
    var synopsis by remember(state, existingItem) { mutableStateOf(existingItem?.synopsis ?: prefill?.synopsis ?: "") }
    var studio by remember(state, existingItem) { mutableStateOf(existingItem?.studio ?: prefill?.studio ?: "") }
    var releaseDate by remember(state, existingItem) { mutableStateOf(existingItem?.releaseDate ?: prefill?.releaseDate ?: "") }
    var tagsRaw by remember(state, existingItem) { mutableStateOf("") }
    var isSearchExpanded by remember(state, existingItem) { mutableStateOf(existingItem == null && prefill == null) }
    var moreOptionsExpanded by remember(state, existingItem) {
        mutableStateOf(
            existingItem != null || existingItem?.status?.lowercase() in setOf("onhold", "dropped")
        )
    }
    var saveAndAddAnother by remember { mutableStateOf(false) }
    var savedLock by remember { mutableStateOf(false) }
    var savedKeysInSession by remember(state) { mutableStateOf(emptySet<String>()) }
    var anchorTitle by remember(state, existingItem) { mutableStateOf(existingItem?.title ?: prefill?.title ?: "") }
    var anchorAltTitles by remember(state, existingItem) { mutableStateOf(prefill?.altTitles ?: emptyList()) }
    var anchorFranchiseKey by remember(state, existingItem) { mutableStateOf(prefill?.franchiseKey ?: existingItem?.franchiseId) }
    var tabCandidates by remember(state, existingItem) {
        mutableStateOf(
            if (existingItem == null && prefill != null) {
                PlusCrossTabResolver.buildCandidatesFromSeed(prefill, candidatePool)
            } else emptyMap()
        )
    }
    var totalInputText by remember(state, existingItem) {
        mutableStateOf(
            (existingItem?.totalEpisodes ?: prefill?.totalEpisodes ?: existingItem?.totalChapters ?: prefill?.totalChapters)
                ?.toString().orEmpty()
        )
    }

    // Keep per-tab candidates enriched as multi-provider results arrive for the anchored title
    LaunchedEffect(candidatePool, anchorTitle, anchorAltTitles, anchorFranchiseKey, existingItem) {
        if (existingItem == null && anchorTitle.isNotBlank() && candidatePool.isNotEmpty()) {
            val resolved = PlusCrossTabResolver.resolveTabCandidates(
                pool = candidatePool,
                anchorTitle = anchorTitle,
                anchorAltTitles = anchorAltTitles,
                anchorFranchiseKey = anchorFranchiseKey
            )
            if (resolved.isNotEmpty()) {
                val merged = resolved.toMutableMap()
                tabCandidates.forEach { (tab, pinned) ->
                    val candidate = merged[tab]
                    if (candidate == null ||
                        (pinned.source.equals(source, ignoreCase = true) &&
                            pinned.providerId == providerId &&
                            tab == mediaType)
                    ) {
                        merged[tab] = pinned
                    }
                }
                tabCandidates = merged
            }
        }
    }

    val applySummaryToForm: (UnifiedMediaSummary, String, SmartDraftMediaKind?) -> Unit =
        { summary, resolvedType, forcedKind ->
            source = summary.source
            providerId = summary.providerId
            providerFormat = summary.providerFormat
            val resolvedKind = forcedKind ?: resolveSmartDraftMediaKind(
                mediaType = resolvedType,
                originCountry = summary.originCountry,
                genres = summary.genres,
                providerFormat = summary.providerFormat
            )
            mediaKind = resolvedKind
            mediaType = resolvedKind.coreMediaType
            providerOriginCountry = summary.originCountry.orEmpty()
            originCountry = when {
                resolvedKind == SmartDraftMediaKind.KDRAMA || resolvedKind == SmartDraftMediaKind.MANHWA -> "KR"
                (resolvedKind == SmartDraftMediaKind.SERIES || resolvedKind == SmartDraftMediaKind.MANGA) &&
                    summary.originCountry.equals("KR", ignoreCase = true) -> summary.originCountry.orEmpty()
                else -> summary.originCountry.orEmpty()
            }
            genres = summary.genres
            title = summary.title
            val nextOngoing = if (resolvedType == "movie") false else summary.isOngoing
            isOngoing = nextOngoing
            airingStatus = summary.airingStatus
            val nextTotal = if (resolvedType == "manga") summary.totalChapters else summary.totalEpisodes
            val nextUnreleased = TrackingEngine.isUnreleased(
                airingStatus = summary.airingStatus,
                isOngoing = nextOngoing,
                airedCount = null,
                total = nextTotal,
                releaseDate = summary.releaseDate
            )
            airedCount = if (!nextUnreleased && resolvedType in setOf("anime", "series")) {
                TrackingEngine.effectiveAiredCount(null, summary.nextAiringEp, summary.isOngoing)
            } else null
            totalEpisodes = if (resolvedType == "movie") 1 else summary.totalEpisodes
            totalChapters = if (resolvedType == "manga") summary.totalChapters else null
            totalInputText = if (resolvedType == "movie") "" else (summary.totalEpisodes ?: summary.totalChapters)?.toString().orEmpty()
            providerRuntime = summary.runtimeMin
            runtimeOverride = null
            allowMovieRuntimeEdit = false
            watchedMinutes = 0
            episode = 0
            chapter = 0
            volume = 0
            watchCount = 0
            status = "watchlist"
            statusExplicitOverride = false
            posterUrl = summary.posterUrl
            backdropUrl = summary.backdropUrl?.takeIf { it.isNotBlank() && it != summary.posterUrl }
            accentHex = summary.accentHex
            publicRating = summary.publicRating
            synopsis = summary.synopsis
            studio = summary.studio
            releaseDate = summary.releaseDate
            savedLock = false
            isSearchExpanded = false
        }

    val clearFormForUnmatchedKind: (SmartDraftMediaKind) -> Unit = { targetKind ->
        mediaKind = targetKind
        mediaType = targetKind.coreMediaType
        source = "custom"
        providerId = ""
        providerFormat = null
        providerOriginCountry = ""
        originCountry = if (targetKind == SmartDraftMediaKind.KDRAMA || targetKind == SmartDraftMediaKind.MANHWA) "KR" else ""
        genres = emptyList()
        title = anchorTitle
        isOngoing = false
        airingStatus = "unknown"
        airedCount = null
        totalEpisodes = if (targetKind == SmartDraftMediaKind.MOVIE) 1 else null
        totalChapters = null
        totalInputText = ""
        providerRuntime = null
        runtimeOverride = null
        allowMovieRuntimeEdit = false
        watchedMinutes = 0
        episode = 0
        chapter = 0
        volume = 0
        watchCount = 0
        status = "watchlist"
        statusExplicitOverride = false
        posterUrl = null
        backdropUrl = null
        accentHex = null
        publicRating = null
        synopsis = ""
        studio = ""
        releaseDate = ""
        savedLock = false
    }

    val activeExactVaultMatch = remember(activeItems, mediaType, source, providerId, title, existingItem) {
        if (existingItem != null || title.isBlank()) null
        else CanonicalMediaMatcher.findExactTypeMatch(
            activeItems = activeItems,
            mediaType = mediaType,
            source = source,
            providerId = providerId,
            title = title
        )
    }
    val activeSessionKey = remember(mediaType, source, providerId, title) {
        "${mediaType.lowercase()}|${source.lowercase()}|${providerId.trim()}|${NovaTextUtils.normalizeTitle(title)}"
    }
    val isActiveTabSaved = existingItem == null &&
        title.isNotBlank() &&
        (activeExactVaultMatch != null || activeSessionKey in savedKeysInSession)

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val path = onImportGallery(uri)
                if (path != null) {
                    posterUrl = path
                    source = if (providerId.isBlank()) "custom" else source
                }
            }
        }
    }

    val matchedRemoteSeasons = remember(remoteDetails, source, providerId) {
        if (remoteDetails != null &&
            remoteDetails.summary.source.equals(source, ignoreCase = true) &&
            remoteDetails.summary.providerId == providerId
        ) {
            remoteDetails.seasons
        } else emptyList()
    }
    val initialSeason = existingItem?.season ?: 1
    val initialEpisode = existingItem?.episode ?: 0
    val storedSeasonCountsJson = existingItem?.seasonCountsJson ?: "{}"
    val storedTotalSeasons = remoteDetails?.totalSeasons
        ?.takeIf { matchedRemoteSeasons.isNotEmpty() || (existingItem != null && remoteDetails.summary.providerId == existingItem.providerId) }
        ?: existingItem?.totalSeasons
        ?: prefill?.seasonCount

    val seasonBounds = remember(
        season,
        storedTotalSeasons,
        storedSeasonCountsJson,
        totalEpisodes,
        airingStatus,
        posterUrl,
        releaseDate,
        matchedRemoteSeasons,
        mediaType
    ) {
        if (mediaType in setOf("series", "anime")) {
            SeasonMetadataCodec.resolveBounds(
                requestedSeason = season,
                storedTotalSeasons = storedTotalSeasons,
                storedSeasonCountsJson = storedSeasonCountsJson,
                storedTotalEpisodes = totalEpisodes,
                storedAiringStatus = airingStatus,
                storedPosterUrl = posterUrl,
                storedYear = releaseDate.take(4),
                remoteSeasons = matchedRemoteSeasons
            )
        } else null
    }

    val switchSeason: (Int) -> Unit = { targetSeason ->
        val boundedMax = seasonBounds?.seasonCount ?: 1
        val nextS = targetSeason.coerceIn(1, boundedMax)
        if (nextS != season) {
            season = nextS
            val nextBounds = SeasonMetadataCodec.resolveBounds(
                requestedSeason = nextS,
                storedTotalSeasons = storedTotalSeasons,
                storedSeasonCountsJson = storedSeasonCountsJson,
                storedTotalEpisodes = totalEpisodes,
                storedAiringStatus = airingStatus,
                storedPosterUrl = existingItem?.posterUrl ?: prefill?.posterUrl,
                storedYear = existingItem?.releaseDate?.take(4) ?: releaseDate.take(4),
                remoteSeasons = matchedRemoteSeasons
            )
            if (nextBounds.selectedSeasonEpisodes != null) {
                totalEpisodes = nextBounds.selectedSeasonEpisodes
                totalInputText = nextBounds.selectedSeasonEpisodes.toString()
            }
            if (nextBounds.selectedSeasonIsUpcoming) {
                airingStatus = "upcoming"
                isOngoing = false
                status = "watchlist"
                episode = 0
                statusExplicitOverride = false
            } else {
                airingStatus = nextBounds.selectedSeasonAiringStatus.takeIf { it != "unknown" } ?: "finished"
                val restoredEp = if (nextS == initialSeason) initialEpisode else 0
                val maxForNext = nextBounds.selectedSeasonEpisodes
                episode = if (maxForNext != null) restoredEp.coerceIn(0, maxForNext) else restoredEp
                if (nextS != initialSeason && status == "completed" && maxForNext != null && episode < maxForNext) {
                    status = if (episode > 0) "watching" else "watchlist"
                }
            }
            if (existingItem?.posterKind != "custom" && !nextBounds.selectedSeasonPosterUrl.isNullOrBlank()) {
                posterUrl = nextBounds.selectedSeasonPosterUrl
            }
        }
    }

    val effectiveSeasonEpisodes = if (mediaType == "series" && seasonBounds != null) {
        seasonBounds.selectedSeasonEpisodes
    } else totalEpisodes

    val effectiveAiringStatus = if (mediaType == "series" && seasonBounds?.selectedSeasonIsUpcoming == true) {
        "upcoming"
    } else airingStatus

    val effectiveReleaseDate = releaseDate.ifBlank { existingItem?.releaseDate ?: prefill?.releaseDate.orEmpty() }
    val isUnreleased = TrackingEngine.isUnreleased(
        airingStatus = effectiveAiringStatus,
        isOngoing = if (mediaType == "movie") false else isOngoing,
        airedCount = if (mediaType == "series" && seasonBounds?.selectedSeasonIsUpcoming == true) null else airedCount,
        total = if (mediaType == "manga") totalChapters else effectiveSeasonEpisodes,
        releaseDate = effectiveReleaseDate
    )
    val effectiveAiredCap = TrackingEngine.effectiveProgressCap(
        mediaType = mediaType,
        airedCount = if (mediaType == "series" && seasonBounds?.hasMultipleSeasons == true) null else airedCount,
        nextAiringEp = if (mediaType == "series" && seasonBounds?.hasMultipleSeasons == true) null else existingItem?.nextAiringEp,
        total = if (mediaType == "manga") totalChapters else effectiveSeasonEpisodes,
        isOngoing = if (mediaType == "series" && seasonBounds?.selectedSeasonIsUpcoming == false && seasonBounds.selectedSeasonAiringStatus == "finished") false else isOngoing,
        airingStatus = effectiveAiringStatus,
        releaseDate = effectiveReleaseDate
    )
    val effectiveMovieRuntime = (runtimeOverride ?: providerRuntime ?: TodayWatchTimeEngine.DEFAULT_MOVIE_RUNTIME_MIN).coerceAtLeast(1)
    val hasValidProviderMovieRuntime = providerRuntime != null && providerRuntime!! > 0

    // Unified immutable draft state feeding the shared SmartDraftReducer
    val currentDraft = remember(
        mediaKind, status, episode, chapter, watchedMinutes,
        effectiveAiredCap, effectiveSeasonEpisodes, totalChapters, effectiveMovieRuntime,
        volume, isOngoing, effectiveAiringStatus, isUnreleased, effectiveReleaseDate, watchCount
    ) {
        val isHiatus = effectiveAiringStatus.contains("hiatus", ignoreCase = true)
        val maxCap = when {
            mediaKind == SmartDraftMediaKind.MOVIE -> effectiveMovieRuntime
            mediaKind.isReading -> effectiveAiredCap ?: totalChapters
            else -> effectiveAiredCap ?: effectiveSeasonEpisodes
        }
        val knownTot = when {
            mediaKind == SmartDraftMediaKind.MOVIE -> effectiveMovieRuntime
            isOngoing || isHiatus -> null
            mediaKind.isReading -> totalChapters
            else -> effectiveSeasonEpisodes
        }
        SmartDraftState(
            mediaKind = mediaKind,
            status = if (isUnreleased) "watchlist" else status,
            progress = when {
                isUnreleased -> 0
                mediaKind == SmartDraftMediaKind.MOVIE -> watchedMinutes.coerceIn(0, effectiveMovieRuntime)
                mediaKind.isReading -> chapter
                else -> episode
            },
            maxAvailable = if (isUnreleased) 0 else maxCap,
            knownTotal = knownTot,
            volume = volume,
            isOngoing = if (mediaKind == SmartDraftMediaKind.MOVIE) false else isOngoing,
            isHiatus = isHiatus,
            isUnreleased = isUnreleased,
            releaseDate = effectiveReleaseDate,
            watchCount = if (isUnreleased) 0 else watchCount
        )
    }

    val applyDraftResult: (com.example.ui.components.DraftTransitionResult, Boolean) -> Unit =
        { result, isManualPill ->
            val next = result.state
            status = next.status
            statusExplicitOverride = isManualPill && next.status.lowercase() in setOf("completed", "onhold", "dropped")
            when {
                next.isMovie -> {
                    watchedMinutes = next.progress
                    watchCount = next.watchCount
                }
                next.isReading -> chapter = next.progress
                else -> episode = next.progress
            }
            if (!result.notice.isNullOrBlank()) {
                onShowToast(result.notice)
            }
        }

    // Keep local season clamped strictly within real existing seasons
    LaunchedEffect(seasonBounds?.seasonCount) {
        val maxS = seasonBounds?.seasonCount ?: return@LaunchedEffect
        if (season > maxS) season = maxS
        if (season < 1) season = 1
    }

    var lastAutoFilledSeason by remember(state, existingItem) { mutableIntStateOf(initialSeason) }
    LaunchedEffect(seasonBounds?.selectedSeasonEpisodes, mediaType, season) {
        val sEp = seasonBounds?.selectedSeasonEpisodes
        if (mediaType == "series" && sEp != null && seasonBounds.hasMultipleSeasons) {
            if (season != lastAutoFilledSeason || totalEpisodes == null) {
                totalEpisodes = sEp
                totalInputText = sEp.toString()
                lastAutoFilledSeason = season
            }
        }
    }

    LaunchedEffect(effectiveAiredCap, mediaType, isUnreleased) {
        if (isUnreleased) {
            status = "watchlist"
            episode = 0
            chapter = 0
            watchedMinutes = 0
            watchCount = 0
        } else if (effectiveAiredCap != null) {
            if (mediaType == "manga" && chapter > effectiveAiredCap) {
                chapter = effectiveAiredCap
            } else if (mediaType in setOf("anime", "series") && episode > effectiveAiredCap) {
                episode = effectiveAiredCap
            }
        }
    }

    // Debounced draft autosave
    LaunchedEffect(title, mediaType, status, posterUrl) {
        if (existingItem == null && title.isNotBlank()) {
            delay(400L)
            onSaveDraft(title, mediaType, status, posterUrl)
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = ChampagneGold,
        unfocusedBorderColor = GlassBorder,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = ChampagneGold,
        focusedContainerColor = OnyxRaised,
        unfocusedContainerColor = OnyxRaised
    )

    val hasSelectedMetadata = existingItem != null || providerId.isNotBlank() || prefill != null
    val previewYear = effectiveReleaseDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }
    val previewMetaSummary = when {
        mediaKind == SmartDraftMediaKind.MOVIE && effectiveMovieRuntime > 0 -> "$effectiveMovieRuntime min"
        mediaKind.isReading && totalChapters != null && totalChapters!! > 0 -> "$totalChapters ch"
        mediaKind.isReading && effectiveAiredCap != null && effectiveAiredCap > 0 -> "$effectiveAiredCap released"
        effectiveSeasonEpisodes != null && effectiveSeasonEpisodes > 0 -> "$effectiveSeasonEpisodes ep"
        effectiveAiredCap != null && effectiveAiredCap > 0 -> "$effectiveAiredCap aired"
        else -> ""
    }

    val selectMediaKind: (SmartDraftMediaKind) -> Unit = { targetKind ->
        val coreType = targetKind.coreMediaType
        val isSwitchingCore = mediaType != coreType
        if (existingItem != null) {
            mediaKind = targetKind
            mediaType = coreType
            if (targetKind == SmartDraftMediaKind.KDRAMA || targetKind == SmartDraftMediaKind.MANHWA) {
                if (originCountry.isBlank() || originCountry.equals("JP", ignoreCase = true)) {
                    originCountry = "KR"
                }
            } else if ((targetKind == SmartDraftMediaKind.SERIES || targetKind == SmartDraftMediaKind.MANGA) &&
                originCountry.equals("KR", ignoreCase = true) &&
                !providerOriginCountry.equals("KR", ignoreCase = true)
            ) {
                originCountry = ""
            }
            if (targetKind == SmartDraftMediaKind.MOVIE) {
                isOngoing = false
                allowMovieRuntimeEdit = false
                if (status !in listOf("watchlist", "watching", "completed")) {
                    status = "watchlist"
                }
                watchedMinutes = ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(
                    watchedMinutes,
                    effectiveMovieRuntime
                )
            }
        } else if (isSwitchingCore && anchorTitle.isNotBlank()) {
            val tabMatch = tabCandidates[coreType]
            if (tabMatch != null) {
                applySummaryToForm(tabMatch, coreType, targetKind)
            } else {
                clearFormForUnmatchedKind(targetKind)
            }
        } else {
            mediaKind = targetKind
            mediaType = coreType
            if (targetKind == SmartDraftMediaKind.KDRAMA || targetKind == SmartDraftMediaKind.MANHWA) {
                if (originCountry.isBlank() || originCountry.equals("JP", ignoreCase = true)) {
                    originCountry = "KR"
                }
            } else if ((targetKind == SmartDraftMediaKind.SERIES || targetKind == SmartDraftMediaKind.MANGA) &&
                originCountry.equals("KR", ignoreCase = true) &&
                !providerOriginCountry.equals("KR", ignoreCase = true)
            ) {
                originCountry = ""
            }
            if (targetKind == SmartDraftMediaKind.MOVIE) {
                isOngoing = false
                allowMovieRuntimeEdit = false
                if (status !in listOf("watchlist", "watching", "completed")) {
                    status = "watchlist"
                }
            }
        }
    }

    val isEcoMode = tier.activeTier == PerformanceTier.ECO_VAULT

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimModal)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .testTag("plus_sheet_scrim"),
        contentAlignment = Alignment.BottomCenter
    ) {
        SpatialGlassSurface(
            modifier = sheetModifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .imePadding()
                .navigationBarsPadding(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            isSheetLayer = true
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Sheet Handle
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color(0x38FFFFFF))
                    )
                }

                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (existingItem != null) "Edit Title" else "Add to Vault",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp,
                        color = PureWhite
                    )
                    IconButton(
                        onClick = {
                            haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("plus_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = TextSecondary
                        )
                    }
                }

                // Single Add vs Bulk Import mode switcher (New Add only)
                if (existingItem == null) {
                    AddModeSwitcherBar(
                        selectedTab = selectedHubTab,
                        onSelectTab = { selectedHubTab = it },
                        modifier = Modifier
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 12.dp)
                    )
                }

                val reducedMotion = rememberNovaReducedMotion()
                var showBulkInput by remember(state) { mutableStateOf(bulkScanState.items.isEmpty() && !bulkScanState.isActiveOrPaused) }
                val activeHubMode = if (existingItem == null) selectedHubTab else AddHubTab.SINGLE

                AnimatedContent(
                    targetState = activeHubMode,
                    transitionSpec = {
                        val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                        NovaMotion.tabSlideTransition(direction = dir, reducedMotion = reducedMotion)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .animateContentSize(animationSpec = tween(if (reducedMotion) NovaMotion.REDUCED_FADE_MS else NovaMotion.TAB_ENTER_MS, easing = NovaMotion.EmphasizedEaseOut)),
                    label = "add_hub_mode_content"
                ) { currentHubMode ->
                Column(modifier = Modifier.fillMaxSize()) {
                if (currentHubMode == AddHubTab.BULK) {
                    val showInputView = (showBulkInput && !bulkScanState.isActiveOrPaused) ||
                        (bulkScanState.items.isEmpty() && !bulkScanState.isActiveOrPaused)
                    AnimatedContent(
                        targetState = showInputView,
                        transitionSpec = {
                            val dir = if (targetState) -1 else 1
                            NovaMotion.tabSlideTransition(direction = dir, reducedMotion = reducedMotion)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipToBounds(),
                        label = "bulk_input_vs_review"
                    ) { isInput ->
                    if (isInput) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (bulkScanState.items.isNotEmpty()) {
                                Surface(
                                    onClick = { showBulkInput = false },
                                    shape = RoundedCornerShape(999.dp),
                                    color = ChampagneGoldSoft,
                                    border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.5f)),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                        Text(
                                            "Back to Review (${bulkScanState.items.size})",
                                            color = ChampagneGold,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            val biasingTitles = remember(activeItems) {
                                activeItems.map { it.title }.distinct().take(120)
                            }
                            BulkImportInputPanel(
                                scanState = bulkScanState,
                                availableDraft = bulkAvailableDraft,
                                biasingTitles = biasingTitles,
                                onInputTextChange = onBulkInputTextChange,
                                onAddVoiceChips = onBulkAddVoiceChips,
                                onUpdateVoiceChip = onBulkUpdateVoiceChip,
                                onSplitVoiceChip = onBulkSplitVoiceChip,
                                onRemoveVoiceChip = onBulkRemoveVoiceChip,
                                onClearAll = onBulkClearAll,
                                onStartScan = {
                                    showBulkInput = false
                                    onBulkStartScan()
                                },
                                onPauseScan = onBulkPauseScan,
                                onResumeScan = onBulkResumeScan,
                                onStopScan = onBulkStopScan,
                                onResumeDraft = {
                                    showBulkInput = false
                                    onBulkResumeDraft()
                                },
                                onDiscardDraft = onBulkDiscardDraft,
                                commitBanner = bulkCommitBanner,
                                onUndoCommit = onBulkUndoCommit,
                                onDismissBanner = onBulkDismissBanner,
                                onParseFileUri = onBulkParseFileUri,
                                onApplyFileImport = onBulkApplyFileImport
                            )
                            Spacer(Modifier.height(16.dp))
                        }
                    } else {
                        BulkReviewPanel(
                            scanState = bulkScanState,
                            commitBanner = bulkCommitBanner,
                            onPauseScan = onBulkPauseScan,
                            onResumeScan = onBulkResumeScan,
                            onStopScan = onBulkStopScan,
                            onAddMoreInput = { showBulkInput = true },
                            onToggleSelect = onBulkToggleSelect,
                            onSelectAllInTab = onBulkSelectAllInTab,
                            onSelectVerifiedOnly = onBulkSelectVerifiedOnly,
                            onApplyBatchStatus = onBulkApplyBatchStatus,
                            onCommitSelected = onBulkCommitSelected,
                            onOpenSwitchMatch = { bulkSwitchSheetItemId = it.id },
                            onOpenItemDraft = { bulkDraftSheetItemId = it.id },
                            onPreviewItem = onBulkPreviewSummary?.let { cb ->
                                { item ->
                                    item.selectedCandidate?.summary?.let { summary -> cb(summary, null) }
                                }
                            },
                            onClearQueue = onBulkClearAll,
                            onUndoCommit = onBulkUndoCommit,
                            onRedoCommit = onBulkRedoCommit,
                            onDismissBanner = onBulkDismissBanner,
                            contentRuleState = bulkScanState.contentRuleState,
                            onToggleContentRule = onBulkToggleContentRule,
                            onResetContentRules = onBulkResetContentRules,
                            onSelectAllInShows = onBulkSelectAllInShows,
                            onSelectVerifiedInShows = onBulkSelectVerifiedInShows,
                            deltaToastMessage = bulkScanState.deltaToastMessage,
                            onDismissDeltaToast = onBulkDismissDeltaToast,
                            blueprintCatalog = bulkBlueprintCatalog,
                            onToggleStackSelected = onBulkToggleStackSelected,
                            onRequestOpenRules = { tab, chip ->
                                bulkRulesTabContext = tab to chip
                                bulkShowRulesSheet = true
                            },
                            onRequestOpenFranchiseDrawer = { fKey, tab, chip ->
                                bulkDrawerTabContext = tab to chip
                                bulkDrawerFranchiseKey = fKey
                            },
                            onRetryFailed = onBulkRetryFailed,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    }
                    return@Column
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Draft recovery banner
                    state.restoredDraft?.let { draft ->
                        SingleAddDraftRecoveryCard(
                            onContinue = {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                runCatching {
                                    val o = JSONObject(draft.fieldsJson)
                                    val nextTitle = o.optString("title", title)
                                    val nextType = ContentClassifierAndRuntimeResolver.resolveMediaType(
                                        source = source,
                                        rawType = o.optString("mediaType", mediaType),
                                        rawFormat = providerFormat,
                                        fallbackMediaType = mediaType
                                    )
                                    title = nextTitle
                                    mediaType = nextType
                                    mediaKind = resolveSmartDraftMediaKind(nextType, originCountry, genres, providerFormat)
                                    status = o.optString("status", status)
                                    posterUrl = draft.imagePath ?: posterUrl
                                }
                                onDiscardDraft()
                            },
                            onDiscard = {
                                haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                onDiscardDraft()
                            }
                        )
                    }

                    // Search bar (hidden cleanly once a match is picked unless Change is tapped or Editing)
                    AnimatedVisibility(
                        visible = existingItem != null || isSearchExpanded || !hasSelectedMetadata,
                        enter = expandVertically(tween(180)) + fadeIn(tween(180)),
                        exit = shrinkVertically(tween(150)) + fadeOut(tween(120))
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = title,
                                onValueChange = { next ->
                                    title = next
                                    if (existingItem == null) {
                                        isSearchExpanded = true
                                        if (next.isBlank()) {
                                            anchorTitle = ""
                                            anchorAltTitles = emptyList()
                                            anchorFranchiseKey = null
                                            tabCandidates = emptyMap()
                                            source = "custom"
                                            providerId = ""
                                        }
                                        onSearchQuery(next)
                                    }
                                },
                                label = {
                                    Text(if (existingItem != null) "Title" else "Search anime, series, K-drama, manga…")
                                },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Search, contentDescription = null, tint = TextSecondary)
                                },
                                trailingIcon = {
                                    if (title.isNotBlank() && existingItem == null) {
                                        IconButton(onClick = {
                                            title = ""
                                            anchorTitle = ""
                                            anchorAltTitles = emptyList()
                                            anchorFranchiseKey = null
                                            tabCandidates = emptyMap()
                                            source = "custom"
                                            providerId = ""
                                            onClearSuggestions()
                                            isSearchExpanded = true
                                        }) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = "Clear search",
                                                tint = TextTertiary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("plus_title_input")
                            )

                            AnimatedVisibility(
                                visible = existingItem == null && isSearching && title.trim().length >= 2,
                                enter = expandVertically(tween(180)) + fadeIn(tween(180)),
                                exit = shrinkVertically(tween(160)) + fadeOut(tween(160))
                            ) {
                                SingleAddSearchHairlineBar(
                                    isEcoMode = isEcoMode,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp)
                                        .testTag("plus_search_progress_bar")
                                )
                            }
                        }
                    }

                    // Fuzzy search results (collapses automatically after selection!)
                    val plusSearchPhase = remember(
                        existingItem, isSearchExpanded, isSearching, searchResults, title, completedSearchQuery
                    ) {
                        val trimmed = title.trim()
                        when {
                            existingItem != null || !isSearchExpanded || trimmed.length < 2 -> PlusSearchPhase.IDLE
                            isSearching -> PlusSearchPhase.SEARCHING
                            searchResults.isNotEmpty() -> PlusSearchPhase.RESULTS
                            completedSearchQuery.isNotBlank() && trimmed.equals(completedSearchQuery, ignoreCase = true) ->
                                PlusSearchPhase.EMPTY
                            else -> PlusSearchPhase.IDLE
                        }
                    }

                    AnimatedContent(
                        targetState = plusSearchPhase,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
                        label = "plus_search_phase"
                    ) { phase ->
                        when (phase) {
                            PlusSearchPhase.IDLE -> Spacer(modifier = Modifier.fillMaxWidth().height(0.dp))
                            PlusSearchPhase.SEARCHING -> {
                                SingleAddSearchSkeletonList(
                                    isEcoMode = isEcoMode,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("plus_search_skeleton")
                                )
                            }
                            PlusSearchPhase.EMPTY -> {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = OnyxRaised,
                                    border = BorderStroke(1.dp, GlassBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("plus_search_empty")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SearchOff,
                                            contentDescription = null,
                                            tint = TextTertiary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "No titles found",
                                                color = TextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = "Try another spelling or add it manually below.",
                                                color = TextTertiary,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }
                            }
                            PlusSearchPhase.RESULTS -> {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Matches",
                                        color = TextTertiary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.4.sp
                                    )
                                    searchResults.take(5).forEach { result ->
                                        val resolvedType = ContentClassifierAndRuntimeResolver.resolveMediaType(
                                            source = result.source,
                                            rawType = result.mediaType,
                                            rawFormat = result.providerFormat,
                                            durationMin = result.runtimeMin,
                                            fallbackMediaType = result.mediaType
                                        )
                                        val inVault = remember(activeItems, result, resolvedType) {
                                            CanonicalMediaMatcher.findExactTypeMatch(
                                                activeItems = activeItems,
                                                mediaType = resolvedType,
                                                source = result.source,
                                                providerId = result.providerId,
                                                title = result.title
                                            ) != null
                                        }
                                        SingleAddSearchResultRow(
                                            result = result,
                                            inVault = inVault,
                                            onClick = {
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                anchorTitle = result.title
                                                anchorAltTitles = result.altTitles
                                                anchorFranchiseKey = result.franchiseKey
                                                tabCandidates = PlusCrossTabResolver.buildCandidatesFromSeed(
                                                    seed = result,
                                                    pool = candidatePool + searchResults
                                                )
                                                applySummaryToForm(result, resolvedType, null)
                                                onClearSuggestions()
                                                onHydrateCrossTabCandidates(result.title)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Selected preview card (collapsed search gives generous one-handed focus)
                    if (title.isNotBlank() && (hasSelectedMetadata || !isSearchExpanded)) {
                        SingleAddPreviewCard(
                            title = title,
                            posterUrl = posterUrl,
                            accentHex = accentHex,
                            mediaKind = mediaKind,
                            year = previewYear,
                            metaSummary = previewMetaSummary,
                            airingStatus = effectiveAiringStatus,
                            isOngoing = currentDraft.isOngoing,
                            isUnreleased = isUnreleased,
                            existingMatch = activeExactVaultMatch,
                            showChangeButton = existingItem == null,
                            onPickPoster = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onChangeTitle = {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                isSearchExpanded = true
                                if (title.trim().length >= 2) {
                                    onSearchQuery(title)
                                }
                            },
                            onEditExisting = onEditExisting
                        )
                    }

                    // 6-type media category selector strip (always visible)
                    SingleAddMediaKindStrip(
                        selectedKind = mediaKind,
                        onSelectKind = selectMediaKind
                    )

                    // PRIMARY QUICK ZONE: 3-pill Status Bar + media-tailored Progress Controls ALWAYS visible!
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Onyx,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            val disabledStatuses = buildSet {
                                if (isUnreleased) {
                                    add("watching")
                                    add("completed")
                                    add("onhold")
                                    add("dropped")
                                } else if (isOngoing) {
                                    add("completed")
                                }
                            }
                            MagneticStatusTrack(
                                options = listOf("watchlist", "watching", "completed", "onhold", "dropped"),
                                selectedStatus = status,
                                isManga = mediaKind == SmartDraftMediaKind.MANGA || mediaKind == SmartDraftMediaKind.MANHWA,
                                disabledOptions = disabledStatuses,
                                onDisabledSelect = { blocked ->
                                    if (isUnreleased) {
                                        onShowToast(MediaTerminology.toastNotReleased(mediaType))
                                    } else if (isOngoing && blocked == "completed") {
                                        val result = SmartDraftReducer.applyManualStatus(currentDraft, "completed")
                                        applyDraftResult(result, true)
                                    }
                                },
                                onSelect = { requested ->
                                    if (requested == "onhold" || requested == "dropped") {
                                        status = requested
                                    } else {
                                        val result = SmartDraftReducer.applyManualStatus(currentDraft, requested)
                                        applyDraftResult(result, true)
                                    }
                                }
                            )

                            // Media-tailored primary progress controls
                            when (mediaKind) {
                                SmartDraftMediaKind.MOVIE -> {
                                    SmartMovieRuntimeControl(
                                        watchedMinutes = watchedMinutes,
                                        runtimeMin = effectiveMovieRuntime,
                                        isUnreleased = isUnreleased,
                                        releaseDate = effectiveReleaseDate,
                                        onMinutesChange = { nextMin ->
                                            val result = SmartDraftReducer.applyProgress(currentDraft, nextMin)
                                            applyDraftResult(result, false)
                                        }
                                    )
                                    if (!isUnreleased && (status == "completed" || watchCount > 0)) {
                                        SmartCompactStepper(
                                            label = "Times watched",
                                            value = watchCount.coerceAtLeast(1),
                                            maxValue = 999,
                                            unitSuffix = "x",
                                            onChange = { nextCount ->
                                                watchCount = nextCount.coerceAtLeast(1)
                                                status = "completed"
                                                watchedMinutes = effectiveMovieRuntime
                                            },
                                            testTagPrefix = "movie_rewatch_stepper"
                                        )
                                    }
                                }
                                SmartDraftMediaKind.MANGA, SmartDraftMediaKind.MANHWA -> {
                                    // Chapter strictly drives 3-pill auto-switch
                                    SmartCompactStepper(
                                        label = "Chapter",
                                        value = currentDraft.progress,
                                        maxValue = currentDraft.maxAvailable,
                                        unitSuffix = "ch",
                                        subtitle = when {
                                            isUnreleased -> "Upcoming · locked at 0"
                                            currentDraft.isCaughtUp -> "Caught up with latest release"
                                            effectiveAiredCap != null -> if (isOngoing) "$effectiveAiredCap released" else "$effectiveAiredCap total"
                                            else -> "Drives Plan / Reading / Completed"
                                        },
                                        enabled = !isUnreleased,
                                        onChange = { nextCh ->
                                            val result = SmartDraftReducer.applyProgress(currentDraft, nextCh)
                                            applyDraftResult(result, false)
                                        },
                                        onBlockedMax = {
                                            onShowToast(
                                                if (isUnreleased) MediaTerminology.toastNotReleased("manga")
                                                else TrackingEngine.toastCaughtUpFor("manga")
                                            )
                                        },
                                        testTagPrefix = "manga_chapter_stepper"
                                    )
                                    // Volume NEVER alters status or triggers Completed
                                    SmartCompactStepper(
                                        label = if (mediaKind == SmartDraftMediaKind.MANHWA) "Volume (optional)" else "Volume",
                                        value = volume,
                                        maxValue = null,
                                        unitSuffix = "vol",
                                        subtitle = if (mediaKind == SmartDraftMediaKind.MANHWA) "Optional · never changes status" else "Does not auto-complete",
                                        enabled = true,
                                        onChange = { nextVol ->
                                            volume = SmartDraftReducer.applyVolume(currentDraft, nextVol).volume
                                        },
                                        testTagPrefix = "manga_volume_stepper"
                                    )
                                }
                                SmartDraftMediaKind.ANIME,
                                SmartDraftMediaKind.SERIES,
                                SmartDraftMediaKind.KDRAMA -> {
                                    if (isUnreleased) {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = OnyxRaised,
                                            border = BorderStroke(1.dp, WatchlistGold.copy(alpha = 0.36f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Lock,
                                                    contentDescription = null,
                                                    tint = WatchlistGold,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "Not released yet · progress locked at 0",
                                                    color = WatchlistGold,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    } else {
                                        if (seasonBounds != null && seasonBounds.hasMultipleSeasons) {
                                            SingleAddSeasonPillRow(
                                                seasonBounds = seasonBounds,
                                                selectedSeason = season,
                                                onSelectSeason = switchSeason
                                            )
                                        }
                                        if (!isOngoing && effectiveSeasonEpisodes == 0) {
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = OnyxRaised,
                                                border = BorderStroke(1.dp, GlassBorder),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "TBA — Episode count not announced yet",
                                                    color = TextSecondary,
                                                    fontSize = 12.5.sp,
                                                    modifier = Modifier.padding(14.dp)
                                                )
                                            }
                                        } else {
                                            SmartCompactStepper(
                                                label = "Episode",
                                                value = currentDraft.progress,
                                                maxValue = currentDraft.maxAvailable,
                                                unitSuffix = "ep",
                                                subtitle = when {
                                                    currentDraft.isCaughtUp -> "Caught up with latest aired episode"
                                                    effectiveAiredCap != null && seasonBounds?.hasMultipleSeasons == true && !isOngoing ->
                                                        "Season $season · $effectiveAiredCap episodes"
                                                    effectiveAiredCap != null -> "$effectiveAiredCap aired so far"
                                                    seasonBounds?.seasonCount == 1 -> "Season 1"
                                                    else -> null
                                                },
                                                enabled = !isUnreleased,
                                                onChange = { nextEp ->
                                                    val result = SmartDraftReducer.applyProgress(currentDraft, nextEp)
                                                    applyDraftResult(result, false)
                                                },
                                                onBlockedMax = {
                                                    onShowToast(
                                                        effectiveAiredCap?.let { TrackingEngine.toastAiredLimit(it) }
                                                            ?: TrackingEngine.toastCaughtUpFor(mediaType)
                                                    )
                                                },
                                                testTagPrefix = "video_episode_stepper"
                                            )
                                        }
                                    }
                                }
                            }

                            // Keep On Hold / Dropped quietly surfaced if already active
                            if (status.lowercase() in setOf("onhold", "dropped") && !moreOptionsExpanded) {
                                SingleAddSecondaryStatusRow(
                                    selectedStatus = status,
                                    isUnreleased = isUnreleased,
                                    onSelectStatus = { requested ->
                                        val result = SmartDraftReducer.applyManualStatus(currentDraft, requested)
                                        applyDraftResult(result, true)
                                    }
                                )
                            }
                        }
                    }

                    // Collapsible secondary controls ("More Options")
                    Surface(
                        onClick = {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            moreOptionsExpanded = !moreOptionsExpanded
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = GlassFillBright,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("plus_advanced_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "More Options",
                                color = TextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Icon(
                                imageVector = if (moreOptionsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (moreOptionsExpanded) "Collapse more options" else "Expand more options",
                                tint = TextSecondary
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = moreOptionsExpanded,
                        enter = expandVertically(animationSpec = tier.sheetSpringSpec()) + fadeIn(tween(tier.morphDurationMs)),
                        exit = shrinkVertically(animationSpec = tier.sheetSpringSpec()) + fadeOut(tween(130))
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            // On Hold / Dropped for Edit Existing & power users
                            if (mediaKind != SmartDraftMediaKind.MOVIE) {
                                SingleAddSecondaryStatusRow(
                                    selectedStatus = status,
                                    isUnreleased = isUnreleased,
                                    onSelectStatus = { requested ->
                                        val result = SmartDraftReducer.applyManualStatus(currentDraft, requested)
                                        applyDraftResult(result, true)
                                    }
                                )
                            }

                            // Ongoing toggle
                            if (mediaKind != SmartDraftMediaKind.MOVIE) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(
                                            text = MediaTerminology.ongoingToggleLabel(mediaType),
                                            color = TextPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "Stays in ${currentDraft.activeLabel} with Caught Up badge",
                                            color = TextTertiary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Switch(
                                        checked = isOngoing,
                                        onCheckedChange = { turnedOn ->
                                            if (isUnreleased) {
                                                haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                                isOngoing = turnedOn
                                                status = "watchlist"
                                                onShowToast(MediaTerminology.toastNotReleased(mediaType))
                                            } else if (turnedOn && status == "completed") {
                                                haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                                isOngoing = true
                                                status = "watching"
                                                onShowToast("Ongoing — moved to ${currentDraft.activeLabel}")
                                            } else {
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                isOngoing = turnedOn
                                            }
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = VoidBlack,
                                            checkedTrackColor = ChampagneGold
                                        )
                                    )
                                }
                            }

                            // Compact read-only franchise timeline defaults summary
                            SingleAddFranchiseDefaultsRow(mediaKind = mediaKind)

                            // Movie runtime lock / edit / restore (preserved exactly)
                            if (mediaKind == SmartDraftMediaKind.MOVIE &&
                                hasValidProviderMovieRuntime &&
                                !allowMovieRuntimeEdit &&
                                runtimeOverride == null
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Lock,
                                                contentDescription = "Locked runtime",
                                                tint = TextTertiary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text("Total runtime", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                        }
                                        Text(
                                            text = "Fixed from provider metadata",
                                            color = TextTertiary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = OnyxRaised,
                                            border = BorderStroke(1.dp, GlassBorder)
                                        ) {
                                            Text(
                                                text = "$effectiveMovieRuntime min",
                                                color = PureWhite,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                allowMovieRuntimeEdit = true
                                            },
                                            modifier = Modifier.testTag("movie_runtime_edit_button")
                                        ) {
                                            Icon(
                                                Icons.Rounded.Edit,
                                                contentDescription = "Override movie runtime",
                                                tint = TextTertiary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            } else {
                                val shownLen = runtimeOverride ?: providerRuntime ?: when {
                                    mediaKind.isReading -> TodayWatchTimeEngine.DEFAULT_MANGA_RUNTIME_MIN
                                    mediaKind == SmartDraftMediaKind.MOVIE -> TodayWatchTimeEngine.DEFAULT_MOVIE_RUNTIME_MIN
                                    mediaType == "series" -> TodayWatchTimeEngine.DEFAULT_SERIES_RUNTIME_MIN
                                    else -> TodayWatchTimeEngine.DEFAULT_ANIME_RUNTIME_MIN
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    SmartCompactStepper(
                                        label = when {
                                            mediaKind == SmartDraftMediaKind.MOVIE -> "Total runtime"
                                            mediaKind.isReading -> "Reading pace"
                                            else -> "Episode length"
                                        },
                                        value = shownLen,
                                        maxValue = 360,
                                        unitSuffix = "min",
                                        subtitle = if (runtimeOverride != null) "Custom override" else "Auto-resolved",
                                        onChange = { nextLen ->
                                            val clamped = nextLen.coerceIn(1, 360)
                                            runtimeOverride = clamped
                                            if (mediaKind == SmartDraftMediaKind.MOVIE) {
                                                watchedMinutes = ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(
                                                    watchedMinutes,
                                                    clamped
                                                )
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        testTagPrefix = "runtime_override_stepper"
                                    )
                                    if (mediaKind == SmartDraftMediaKind.MOVIE && hasValidProviderMovieRuntime) {
                                        IconButton(
                                            onClick = {
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                runtimeOverride = null
                                                allowMovieRuntimeEdit = false
                                                val resetCap = providerRuntime ?: TodayWatchTimeEngine.DEFAULT_MOVIE_RUNTIME_MIN
                                                watchedMinutes = ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(
                                                    watchedMinutes,
                                                    resetCap
                                                )
                                            },
                                            modifier = Modifier.testTag("movie_runtime_reset_button")
                                        ) {
                                            Icon(
                                                Icons.Rounded.Restore,
                                                contentDescription = "Restore fixed runtime",
                                                tint = ChampagneGold,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (!isOngoing && mediaKind != SmartDraftMediaKind.MOVIE) {
                                OutlinedTextField(
                                    value = totalInputText,
                                    onValueChange = { txt ->
                                        val digits = txt.filter { it.isDigit() }.take(4)
                                        totalInputText = digits
                                        val parsed = digits.toIntOrNull()
                                        if (mediaKind.isReading) totalChapters = parsed else totalEpisodes = parsed
                                    },
                                    label = {
                                        Text(if (mediaKind.isReading) "Total chapters (optional)" else "Total episodes (optional)")
                                    },
                                    singleLine = true,
                                    colors = fieldColors,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            OutlinedTextField(
                                value = tagsRaw,
                                onValueChange = { tagsRaw = it },
                                label = { Text("Tags (comma separated)") },
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (existingItem == null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            saveAndAddAnother = !saveAndAddAnother
                                        }
                                ) {
                                    Checkbox(
                                        checked = saveAndAddAnother,
                                        onCheckedChange = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            saveAndAddAnother = it
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = ChampagneGold,
                                            checkmarkColor = VoidBlack
                                        )
                                    )
                                    Text(
                                        stringResource(R.string.action_save_and_add_another),
                                        color = TextSecondary,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                }

                // Dynamic sticky bottom CTA
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    val saveInteraction = remember { MutableInteractionSource() }
                    val savePressed by saveInteraction.collectIsPressedAsState()
                    val saveBg by animateColorAsState(
                        targetValue = when {
                            savedLock || isActiveTabSaved -> CompletedMint
                            else -> ChampagneGold
                        },
                        animationSpec = tier.motionSpec(),
                        label = "plus_save_bg"
                    )
                    Button(
                        onClick = {
                            if (title.isBlank() || savedLock) return@Button
                            if (isActiveTabSaved) {
                                val matchId = activeExactVaultMatch?.id
                                if (matchId != null && onEditExisting != null) {
                                    onEditExisting(matchId)
                                } else {
                                    onShowToast("Already saved in your Vault as ${mediaKind.label}")
                                }
                                return@Button
                            }
                            val safeEp = when {
                                isUnreleased -> 0
                                mediaType in setOf("anime", "series") && effectiveAiredCap != null && episode > effectiveAiredCap -> {
                                    onShowToast(TrackingEngine.toastOverCapFor(mediaType, effectiveAiredCap, isOngoing))
                                    effectiveAiredCap
                                }
                                else -> episode
                            }
                            val safeCh = when {
                                isUnreleased -> 0
                                mediaType == "manga" && effectiveAiredCap != null && chapter > effectiveAiredCap -> {
                                    onShowToast(TrackingEngine.toastOverCapFor("manga", effectiveAiredCap, isOngoing))
                                    effectiveAiredCap
                                }
                                else -> chapter
                            }
                            val safeSaveStatus = if (isUnreleased) "watchlist" else status
                            val safeSaveWatchedMin = if (isUnreleased) 0 else watchedMinutes
                            val safeSaveWatchCount = if (isUnreleased) 0 else watchCount
                            val proposedPrimary = if (mediaKind.isReading) safeCh else safeEp
                            val currentPrimary = if (mediaKind.isReading) (existingItem?.chapter ?: 0) else (existingItem?.episode ?: 0)
                            val executeSave: () -> Unit = {
                                if (existingItem == null) {
                                    savedKeysInSession = savedKeysInSession + activeSessionKey
                                } else {
                                    savedLock = true
                                }
                                haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                onSave(
                                    existingItem?.id,
                                    source,
                                    providerId,
                                    mediaType,
                                    title,
                                    safeSaveStatus,
                                    isOngoing,
                                    season,
                                    safeEp,
                                    effectiveSeasonEpisodes,
                                    safeCh,
                                    volume,
                                    totalChapters,
                                    safeSaveWatchCount,
                                    runtimeOverride,
                                    providerRuntime,
                                    posterUrl,
                                    backdropUrl,
                                    accentHex,
                                    publicRating,
                                    synopsis,
                                    studio,
                                    releaseDate,
                                    tagsRaw,
                                    providerFormat,
                                    originCountry,
                                    genres,
                                    safeSaveWatchedMin,
                                    saveAndAddAnother,
                                    if (isUnreleased) null else airedCount,
                                    effectiveAiringStatus,
                                    statusExplicitOverride
                                )
                                if (saveAndAddAnother) {
                                    title = ""
                                    anchorTitle = ""
                                    anchorAltTitles = emptyList()
                                    anchorFranchiseKey = null
                                    tabCandidates = emptyMap()
                                    providerId = ""
                                    source = "custom"
                                    providerFormat = null
                                    originCountry = ""
                                    genres = emptyList()
                                    airedCount = null
                                    airingStatus = "unknown"
                                    episode = 0
                                    chapter = 0
                                    volume = 0
                                    watchedMinutes = 0
                                    allowMovieRuntimeEdit = false
                                    runtimeOverride = null
                                    providerRuntime = null
                                    posterUrl = null
                                    backdropUrl = null
                                    totalInputText = ""
                                    tagsRaw = ""
                                    status = "watchlist"
                                    statusExplicitOverride = false
                                    savedLock = false
                                    isSearchExpanded = true
                                    onClearSuggestions()
                                }
                            }
                            if (!isUnreleased &&
                                mediaKind != SmartDraftMediaKind.MOVIE &&
                                TrackingEngine.requiresExtremeJumpConfirm(proposedPrimary, currentPrimary, effectiveAiredCap)
                            ) {
                                onRequestExtremeJumpConfirm(title, mediaType, currentPrimary, proposedPrimary, executeSave)
                            } else {
                                executeSave()
                            }
                        },
                        enabled = title.isNotBlank(),
                        interactionSource = saveInteraction,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = saveBg,
                            contentColor = VoidBlack,
                            disabledContainerColor = GlassFillBright,
                            disabledContentColor = TextTertiary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .tactilePressScale(savePressed, pressedScale = 0.97f)
                            .testTag("plus_save_button")
                    ) {
                        val saveFgColor = if (title.isNotBlank()) VoidBlack else TextTertiary
                        if (savedLock || isActiveTabSaved) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = saveFgColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (activeExactVaultMatch != null && onEditExisting != null) {
                                    "Already in Library · Edit"
                                } else {
                                    stringResource(R.string.action_saved)
                                },
                                color = saveFgColor,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        } else {
                            Text(
                                text = if (existingItem != null) "Save Changes" else "Add to Vault",
                                color = saveFgColor,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                    }
                }
                } // end activeHubMode Column
                } // end add_hub_mode_content AnimatedContent
            }
        }

        // Unified Single-Window Bulk Overlay Stack (deterministic z-order + LIFO BackHandler)
        // Layer order: Rules (2) < FranchiseDrawer (3) < SwitchMatch (4A) < ItemDraft (4B) < MainActivity BulkPreviewOverlayHost (5)
        val sheetReducedMotion = rememberNovaReducedMotion()

        val liveDrawerStack: BulkStackEntry.Stacked? = remember(
            bulkDrawerFranchiseKey,
            bulkDrawerTabContext,
            bulkScanState.items,
            bulkScanState.contentRuleState,
            bulkBlueprintCatalog
        ) {
            val fKey = bulkDrawerFranchiseKey ?: return@remember null
            val (dTab, dChip) = bulkDrawerTabContext
            val filtered = bulkScanState.items.filter {
                it.matchesTab(dTab, dChip) &&
                    BulkContentRules.matchesRules(it, bulkScanState.contentRuleState)
            }
            BulkStackEngine.groupItems(filtered, bulkBlueprintCatalog)
                .filterIsInstance<BulkStackEntry.Stacked>()
                .firstOrNull { it.franchiseKey == fKey }
        }
        LaunchedEffect(bulkDrawerFranchiseKey, liveDrawerStack) {
            if (bulkDrawerFranchiseKey != null && liveDrawerStack == null) {
                bulkDrawerFranchiseKey = null
            }
        }

        val activeSwitchItem = bulkSwitchSheetItemId?.let { id ->
            bulkScanState.items.firstOrNull { it.id == id }
        }
        val activeDraftItem = bulkDraftSheetItemId?.let { id ->
            bulkScanState.items.firstOrNull { it.id == id }
        }
        LaunchedEffect(bulkSwitchSheetItemId, activeSwitchItem) {
            if (bulkSwitchSheetItemId != null && activeSwitchItem == null) {
                bulkSwitchSheetItemId = null
            }
        }
        LaunchedEffect(bulkDraftSheetItemId, activeDraftItem) {
            if (bulkDraftSheetItemId != null && activeDraftItem == null) {
                bulkDraftSheetItemId = null
            }
        }

        // Single LIFO BackHandler strictly for active Bulk overlays (zero leak when hidden)
        val anyBulkOverlayOpen = bulkShowRulesSheet || liveDrawerStack != null || activeSwitchItem != null || activeDraftItem != null
        BackHandler(enabled = anyBulkOverlayOpen) {
            when {
                activeDraftItem != null -> bulkDraftSheetItemId = null
                activeSwitchItem != null -> bulkSwitchSheetItemId = null
                liveDrawerStack != null -> bulkDrawerFranchiseKey = null
                bulkShowRulesSheet -> bulkShowRulesSheet = false
            }
        }

        // Layer 2: Bulk Content Rules Sheet
        AnimatedVisibility(
            visible = bulkShowRulesSheet,
            enter = fadeIn(tween(if (sheetReducedMotion) NovaMotion.REDUCED_FADE_MS else 180, easing = NovaMotion.EmphasizedEaseOut)),
            exit = fadeOut(tween(if (sheetReducedMotion) NovaMotion.REDUCED_FADE_MS else 150, easing = NovaMotion.EmphasizedEaseOut))
        ) {
            val (rTab, rChip) = bulkRulesTabContext
            BulkContentRuleSheet(
                selectedTab = rTab,
                showsSubChip = rChip,
                ruleState = bulkScanState.contentRuleState,
                onToggleRule = { category, enabled ->
                    onBulkToggleContentRule?.invoke(rTab, rChip, category, enabled)
                },
                onResetRules = {
                    onBulkResetContentRules?.invoke(rTab, rChip)
                },
                onDismiss = { bulkShowRulesSheet = false }
            )
        }

        // Layer 3: Bulk Franchise Drawer (refreshes live; sits BELOW SwitchMatch & ItemDraft!)
        var lastDrawerStack by remember { mutableStateOf<BulkStackEntry.Stacked?>(null) }
        if (liveDrawerStack != null) lastDrawerStack = liveDrawerStack
        AnimatedVisibility(
            visible = liveDrawerStack != null,
            enter = fadeIn(tween(if (sheetReducedMotion) NovaMotion.REDUCED_FADE_MS else 180, easing = NovaMotion.EmphasizedEaseOut)),
            exit = fadeOut(tween(if (sheetReducedMotion) NovaMotion.REDUCED_FADE_MS else 150, easing = NovaMotion.EmphasizedEaseOut))
        ) {
            lastDrawerStack?.let { drawerStack ->
                BulkFranchiseDrawer(
                    stack = drawerStack,
                    onToggleMemberSelect = onBulkToggleSelect,
                    onToggleAllEligible = {
                        if (onBulkToggleStackSelected != null) {
                            onBulkToggleStackSelected(drawerStack.eligibleIds)
                        } else {
                            drawerStack.eligibleIds.forEach(onBulkToggleSelect)
                        }
                    },
                    onOpenSwitchMatch = { member -> bulkSwitchSheetItemId = member.id },
                    onOpenItemDraft = { member -> bulkDraftSheetItemId = member.id },
                    onPreviewItem = onBulkPreviewSummary?.let { cb ->
                        { member ->
                            member.selectedCandidate?.summary?.let { summary -> cb(summary, null) }
                        }
                    },
                    onDismiss = { bulkDrawerFranchiseKey = null }
                )
            }
        }

        // Layer 4A: Bulk Switch Match Sheet (strictly ABOVE Franchise Drawer!)
        var lastSwitchItem by remember { mutableStateOf<BulkScannedItem?>(null) }
        if (activeSwitchItem != null) lastSwitchItem = activeSwitchItem
        AnimatedVisibility(
            visible = activeSwitchItem != null,
            enter = fadeIn(tween(if (sheetReducedMotion) NovaMotion.REDUCED_FADE_MS else 180, easing = NovaMotion.EmphasizedEaseOut)),
            exit = fadeOut(tween(if (sheetReducedMotion) NovaMotion.REDUCED_FADE_MS else 150, easing = NovaMotion.EmphasizedEaseOut))
        ) {
            lastSwitchItem?.let { swItem ->
                BulkSwitchMatchSheet(
                    item = swItem,
                    activeItems = activeItems,
                    onSelectCandidate = { cand -> onBulkSwitchCandidate(swItem.id, cand) },
                    onApplySelections = { cands -> onBulkApplySwitchSelections(swItem.id, cands) },
                    onAddSelectionsNow = { cands -> onBulkAddSwitchSelectionsNow(swItem.id, cands) },
                    onPreviewCandidate = onBulkPreviewSummary?.let { cb ->
                        { cand -> cb(cand.summary, swItem.id) }
                    },
                    onDismiss = { bulkSwitchSheetItemId = null }
                )
            }
        }

        // Layer 4B: Bulk Item Draft Sheet (explicit highest precedence above SwitchMatch & FranchiseDrawer!)
        var lastDraftItem by remember { mutableStateOf<BulkScannedItem?>(null) }
        if (activeDraftItem != null) lastDraftItem = activeDraftItem
        AnimatedVisibility(
            visible = activeDraftItem != null,
            enter = fadeIn(tween(if (sheetReducedMotion) NovaMotion.REDUCED_FADE_MS else 180, easing = NovaMotion.EmphasizedEaseOut)),
            exit = fadeOut(tween(if (sheetReducedMotion) NovaMotion.REDUCED_FADE_MS else 150, easing = NovaMotion.EmphasizedEaseOut))
        ) {
            lastDraftItem?.let { drItem ->
                BulkItemDraftSheet(
                    item = drItem,
                    onLoadFranchise = onBulkLoadFranchise,
                    onAddSiblingSeason = { opt -> onBulkAddSiblingSeason(drItem.id, opt) },
                    onPreviewSummary = onBulkPreviewSummary?.let { cb ->
                        { summary -> cb(summary, null) }
                    },
                    onApply = { kind, st, prog, vol, seasons, replacement ->
                        onBulkUpdateItemDraft(drItem.id, kind, st, prog, vol, seasons, replacement)
                    },
                    onDismiss = { bulkDraftSheetItemId = null }
                )
            }
        }
    }
}
