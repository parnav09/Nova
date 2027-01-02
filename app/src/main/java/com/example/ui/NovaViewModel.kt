package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.media.ExifInterface
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AddItemOutcome
import com.example.data.NovaRepository
import com.example.data.RestoreOutcome
import com.example.data.StatusUpdateOutcome
import com.example.data.local.DraftEntity
import com.example.data.local.ItemLinkEntity
import com.example.data.local.ItemTagEntity
import com.example.data.local.VaultWorkView
import com.example.data.local.NotePageEntity
import com.example.data.local.NovaDatabase
import com.example.data.local.ProgressLogEntity
import com.example.data.local.RecapJobEntity
import com.example.data.local.RecapStreamCursorEntity
import com.example.data.local.SystemLogEntity
import com.example.data.local.TagEntity
import com.example.data.remote.AniListClient
import com.example.data.remote.ApiConfigRegistry
import com.example.data.remote.GeminiByokKeyStore
import com.example.data.remote.ProviderResult
import com.example.data.remote.UnifiedMediaDetails
import com.example.data.remote.UnifiedMediaSummary
import com.example.data.remote.UnifiedSection
import com.example.domain.ActiveStackKey
import com.example.domain.CanonicalMediaMatcher
import com.example.domain.CastChangeKind
import com.example.domain.CastSyncEngine
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.FuzzySearchEngine
import com.example.domain.HomeStackEntry
import com.example.domain.MediaTerminology
import com.example.domain.NovaTextUtils
import com.example.domain.SearchMemoryCache
import com.example.domain.SearchRanker
import com.example.domain.SmartIdentityEngine
import com.example.domain.StatusAutomationEngine
import com.example.domain.TodayWatchTimeEngine
import com.example.data.TimelineBlueprintLoader
import com.example.domain.FranchisePlaylistPreview
import com.example.domain.GroupedSearchResults
import com.example.domain.SearchDebugSnapshot
import com.example.domain.SearchTierGrouper
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryTimelineNode
import com.example.domain.TimelineOrderMode
import com.example.domain.TrackingEngine
import com.example.domain.TrendingLoopBuffer
import com.example.domain.UniversalSearchEngine
import com.example.domain.UniverseMixer
import java.util.concurrent.atomic.AtomicLong
import com.example.domain.WatchTimeLogEntry
import com.example.ui.design.ActionMutex
import com.example.ui.splash.SplashColdStartGate
import com.example.ui.design.ChameleonColor
import com.example.ui.design.NovaToastState
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.DroppedSoftRed
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.NovaTierConfig
import com.example.ui.theme.PerformanceTier
import com.example.ui.theme.TierPreference
import com.example.ui.theme.ToastSpeed
import com.example.ui.theme.WatchlistGold
import com.example.platform.HardwareSnapshot
import com.example.platform.PhantomProfiler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.random.Random

enum class NovaTab(val key: String) {
    HOME("home"),
    UNIVERSE("universe"),
    TIMELINES("timelines"),
    PROFILE("profile")
}

sealed class SubRoute {
    data class Details(val itemId: String? = null, val summary: UnifiedMediaSummary? = null) : SubRoute()
    data class SuperTag(val tagId: String) : SubRoute()
    data class Notes(val itemId: String, val title: String, val pageLimit: Int) : SubRoute()
    data object Trash : SubRoute()
    data object SystemHealth : SubRoute()
    data object DataSources : SubRoute()
    data object DevLogs : SubRoute()
    data object DesignLab : SubRoute()
    data object UpcomingReleases : SubRoute()
}

data class VaultStats(
    val totalWatchMinutes: Int = 0,
    val todayWatchMinutes: Int = 0,
    val totalReadingMinutes: Int = 0,
    val backlogMinutes: Int = 0,
    val recentEntries14Days: Int = 0,
    val recentUnits14Days: Int = 0
)

data class UniverseState(
    val selectedCategory: String = "all", // all, movies, anime, series, manga, kdrama
    val searchQuery: String = "",
    val isSearchFocused: Boolean = false,
    val selectedGenre: String? = null,
    val selectedYearFilter: String? = null,
    val activeDiscoveryTag: String? = null, // top_rated, airing_now, upcoming
    val recentSearches: List<String> = emptyList(),
    val trending: List<UnifiedMediaSummary> = emptyList(),
    val upcoming: List<UnifiedMediaSummary> = emptyList(),
    val sections: List<UnifiedSection> = emptyList(),
    val searchResults: List<UnifiedMediaSummary> = emptyList(),
    val groupedSearch: GroupedSearchResults = GroupedSearchResults(),
    val hiddenCategoryCounts: Map<String, Int> = emptyMap(),
    val didYouMeanSuggestions: List<String> = emptyList(),
    val matchedAltTitles: Map<String, String> = emptyMap(),
    val isLoading: Boolean = false,
    val isSearching: Boolean = false,
    val isRefreshingSearch: Boolean = false,
    val isShowingCachedSearch: Boolean = false,
    val searchProviderWarnings: List<String> = emptyList(),
    val searchError: String? = null,
    val isLoadingMore: Boolean = false,
    val isOffline: Boolean = false,
    val currentPage: Int = 1,
    val visibleSearchLimit: Int = UniversalSearchEngine.PAGE_SIZE,
    val tmdbConfigured: Boolean = false,
    val tmdbAuthNotice: String? = null,
    val selectedSubFilter: String? = null,
    val sectionWave: Int = 1,
    val isLoadingMoreSections: Boolean = false,
    val hasMoreSections: Boolean = true,
    val offlineClearedNotice: Boolean = false,
    val bentoItems: List<UnifiedMediaSummary> = emptyList(),
    val bentoPage: Int = 1,
    val isLoadingMoreBento: Boolean = false,
    val hasMoreBento: Boolean = true,
    val dailyCacheDayKey: String = ""
)

data class PlusSheetState(
    val isOpen: Boolean = false,
    val editingItemId: String? = null,
    val prefilledSummary: UnifiedMediaSummary? = null,
    val restoredDraft: DraftEntity? = null
)

data class HomeFilterState(
    val mediaType: String = "all", // all, anime, manga, series, movie
    val status: String = "watching", // watching, watchlist, completed, onhold, dropped
    val sortMode: String = "updated", // updated, az, added, progress
    val searchQuery: String = "",
    val reorderMode: Boolean = false,
    val scope: String = "all" // all, personal, franchise (carried from Profile status jumps)
)

data class MiniPadTarget(
    val itemId: String,
    val title: String,
    val currentValue: Int,
    val maxValue: Int?,
    val isVolume: Boolean = false,
    val isMinutes: Boolean = false,
    val isAiredLimit: Boolean = false,
    val mediaType: String = "anime",
    val isOngoing: Boolean = false
)

data class ExtremeJumpConfirmTarget(
    val title: String,
    val mediaType: String,
    val currentValue: Int,
    val proposedValue: Int,
    val onConfirm: () -> Unit
)

data class TimelineBuilderProgress(
    val visible: Boolean = false,
    val franchiseName: String = "",
    val progress: Float = 0f,
    val stageText: String = "",
    val currentStep: Int = 0,
    val totalSteps: Int = 6,
    val isError: Boolean = false,
    val errorMessage: String = ""
)

data class PendingExternalRestore(
    val displayName: String,
    val rawJson: String,
    val itemCount: Int,
    val tagCount: Int,
    val noteCount: Int,
    val logCount: Int,
    val franchiseCount: Int,
    val exportTimeUtc: Long,
    val isLegacyV1: Boolean,
    val backupId: String,
    val includesNotes: Boolean = true
)

private data class ScopedStatsBundle(
    val all: VaultStats = VaultStats(),
    val personal: VaultStats = VaultStats(),
    val franchise: VaultStats = VaultStats()
)

class NovaViewModel(application: Application) : AndroidViewModel(application) {
    private val db = NovaDatabase.getInstance(application)
    val repo = NovaRepository(db)
    val actionMutex = ActionMutex(350L)
    private val _recapUiState = MutableStateFlow(com.example.ui.components.RecapUiState())
    val recapUiState: StateFlow<com.example.ui.components.RecapUiState> = _recapUiState.asStateFlow()

    // --- Toggle-Strict Auto-Recap Queue & BYOK State ---
    val recapJobs: StateFlow<List<RecapJobEntity>> = repo.observeAllRecapJobs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _autoRecapOnPlusOne = MutableStateFlow(true)
    val autoRecapOnPlusOne: StateFlow<Boolean> = _autoRecapOnPlusOne.asStateFlow()

    private val _autoRecapAllFourStreams = MutableStateFlow(false)
    val autoRecapAllFourStreams: StateFlow<Boolean> = _autoRecapAllFourStreams.asStateFlow()

    private val _recapActiveLang = MutableStateFlow(com.example.ai.RecapPromptConfig.RecapLanguage.EN)
    val recapActiveLang: StateFlow<com.example.ai.RecapPromptConfig.RecapLanguage> = _recapActiveLang.asStateFlow()

    private val _recapActiveSpoilerMode = MutableStateFlow(com.example.ai.RecapPromptConfig.SpoilerMode.FULL)
    val recapActiveSpoilerMode: StateFlow<com.example.ai.RecapPromptConfig.SpoilerMode> = _recapActiveSpoilerMode.asStateFlow()

    private val _recapTone = MutableStateFlow(com.example.ai.RecapTone.CINEMATIC)
    val recapTone: StateFlow<com.example.ai.RecapTone> = _recapTone.asStateFlow()

    private val _hasGeminiKey = MutableStateFlow(false)
    val hasGeminiKey: StateFlow<Boolean> = _hasGeminiKey.asStateFlow()

    private val _hasCustomByokKey = MutableStateFlow(false)
    val hasCustomByokKey: StateFlow<Boolean> = _hasCustomByokKey.asStateFlow()

    private val _maskedCustomByokKey = MutableStateFlow("")
    val maskedCustomByokKey: StateFlow<String> = _maskedCustomByokKey.asStateFlow()

    // --- Adaptive 4K Image Pipeline & Zero-Image V4 Rehydration State ---
    private val _imageQualityMode = MutableStateFlow(com.example.data.media.ImageQualityMode.AUTO_ADAPTIVE)
    val imageQualityMode: StateFlow<com.example.data.media.ImageQualityMode> = _imageQualityMode.asStateFlow()

    private val _diskCacheCap = MutableStateFlow(com.example.data.media.DiskCacheCap.MB_300)
    val diskCacheCap: StateFlow<com.example.data.media.DiskCacheCap> = _diskCacheCap.asStateFlow()

    private val _diskCacheUsageBytes = MutableStateFlow(0L)
    val diskCacheUsageBytes: StateFlow<Long> = _diskCacheUsageBytes.asStateFlow()

    private val _diskCacheBreakdown = MutableStateFlow(com.example.data.media.VaultArtworkStore.StorageBreakdown())
    val diskCacheBreakdown: StateFlow<com.example.data.media.VaultArtworkStore.StorageBreakdown> = _diskCacheBreakdown.asStateFlow()

    // --- Persistent Clear-Cache-safe Timeline Poster Hydration & 0ms Optimistic 2-Step State ---
    private val timelinePosterCacheStore = com.example.data.local.TimelinePosterCacheStore(application)
    private val _resolvedTimelinePosters = MutableStateFlow<Map<String, String>>(emptyMap())
    val resolvedTimelinePosters: StateFlow<Map<String, String>> = _resolvedTimelinePosters.asStateFlow()

    private val _optimisticTimelineStates = MutableStateFlow<Map<String, com.example.domain.TimelineOptimisticOverlay.OptimisticTimelineState>>(emptyMap())
    private val _inFlightTimelineKeys = MutableStateFlow<Set<String>>(emptySet())
    val inFlightTimelineKeys: StateFlow<Set<String>> = _inFlightTimelineKeys.asStateFlow()

    private val hydratingPosterKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private var timelinePosterHydrationJob: Job? = null
    private var vaultArtworkPrefetchJob: Job? = null

    val mediaRehydrationSummary: StateFlow<com.example.data.media.MediaRehydrationSummary> =
        com.example.data.media.MediaRehydrationCoordinator.summary

    private val _primaryModelOverride = MutableStateFlow("")
    val primaryModelOverride: StateFlow<String> = _primaryModelOverride.asStateFlow()

    private val _fallbackModelOverride = MutableStateFlow("")
    val fallbackModelOverride: StateFlow<String> = _fallbackModelOverride.asStateFlow()

    private val _showByokDialog = MutableStateFlow(false)
    val showByokDialog: StateFlow<Boolean> = _showByokDialog.asStateFlow()

    // --- Navigation (first launch -> UNIVERSE; returning users with vault items -> HOME synchronously) ---
    private val launchPrefs = application.getSharedPreferences("nova_media_prefs", android.content.Context.MODE_PRIVATE)
    private val _currentTab = MutableStateFlow(
        if (launchPrefs.getBoolean("last_known_vault_non_empty", false)) NovaTab.HOME else NovaTab.UNIVERSE
    )
    val currentTab: StateFlow<NovaTab> = _currentTab.asStateFlow()

    private val _backStack = MutableStateFlow<List<SubRoute>>(emptyList())
    val backStack: StateFlow<List<SubRoute>> = _backStack.asStateFlow()

    private val _showSplash = MutableStateFlow(SplashColdStartGate.shouldShowSplash(hasSavedInstanceState = false))
    val showSplash: StateFlow<Boolean> = _showSplash.asStateFlow()

    // --- Hardware & Tier ---
    private val _hardwareSnapshot = MutableStateFlow(PhantomProfiler.evaluate(application))
    val hardwareSnapshot: StateFlow<HardwareSnapshot> = _hardwareSnapshot.asStateFlow()

    private val _tierPref = MutableStateFlow(TierPreference.AUTO)
    val tierPref: StateFlow<TierPreference> = _tierPref.asStateFlow()

    private val _hapticsEnabled = MutableStateFlow(true)
    val hapticsEnabled: StateFlow<Boolean> = _hapticsEnabled.asStateFlow()

    private val _spoilerShatterSoundEnabled = MutableStateFlow(true)
    val spoilerShatterSoundEnabled: StateFlow<Boolean> = _spoilerShatterSoundEnabled.asStateFlow()

    private val _toastSpeed = MutableStateFlow(ToastSpeed.NORMAL)
    val toastSpeed: StateFlow<ToastSpeed> = _toastSpeed.asStateFlow()

    private val _remindersOn = MutableStateFlow(true)
    val remindersOn: StateFlow<Boolean> = _remindersOn.asStateFlow()

    private val _autoPauseOn = MutableStateFlow(true)
    val autoPauseOn: StateFlow<Boolean> = _autoPauseOn.asStateFlow()

    private val _notifOn = MutableStateFlow(true)
    val notifOn: StateFlow<Boolean> = _notifOn.asStateFlow()

    private val _mutedReleaseItemIds = MutableStateFlow<Set<String>>(emptySet())
    val mutedReleaseItemIds: StateFlow<Set<String>> = _mutedReleaseItemIds.asStateFlow()

    private val _statusNotifPrefs = MutableStateFlow(
        mapOf(
            "watching" to true,
            "watchlist" to true,
            "onhold" to true,
            "completed" to true,
            "dropped" to false
        )
    )
    val statusNotifPrefs: StateFlow<Map<String, Boolean>> = _statusNotifPrefs.asStateFlow()

    private val _radarLastRunAt = MutableStateFlow<Long?>(null)
    val radarLastRunAt: StateFlow<Long?> = _radarLastRunAt.asStateFlow()

    private val _ongoingLastRunAt = MutableStateFlow<Long?>(null)
    val ongoingLastRunAt: StateFlow<Long?> = _ongoingLastRunAt.asStateFlow()

    private val _reviewFixesBeforeApply = MutableStateFlow(true)
    val reviewFixesBeforeApply: StateFlow<Boolean> = _reviewFixesBeforeApply.asStateFlow()

    private val _verificationLastRunAt = MutableStateFlow<Long?>(null)
    val verificationLastRunAt: StateFlow<Long?> = _verificationLastRunAt.asStateFlow()

    private val _verificationIntervalHours = MutableStateFlow(
        com.example.platform.VaultVerificationWorker.getVerificationIntervalHours(application)
    )
    val verificationIntervalHours: StateFlow<Long> = _verificationIntervalHours.asStateFlow()

    private val _timelineEnrichmentState = MutableStateFlow(com.example.domain.TimelineEnrichmentState())
    val timelineEnrichmentState: StateFlow<com.example.domain.TimelineEnrichmentState> = _timelineEnrichmentState.asStateFlow()
    private var timelineEnrichmentJob: Job? = null
    private val artworkCooldownLock = Any()
    private var artworkCooldownsCache: Map<String, Long> = emptyMap()

    private val _timelineSagaNotifOn = MutableStateFlow(true)
    val timelineSagaNotifOn: StateFlow<Boolean> = _timelineSagaNotifOn.asStateFlow()

    private val _franchiseLogos = MutableStateFlow<Map<String, String>>(emptyMap())
    val franchiseLogos: StateFlow<Map<String, String>> = _franchiseLogos.asStateFlow()

    private val _searchDebugSnapshot = MutableStateFlow<SearchDebugSnapshot?>(null)
    val searchDebugSnapshot: StateFlow<SearchDebugSnapshot?> = _searchDebugSnapshot.asStateFlow()
    private var lastSearchLimitQueryKey: String? = null

    private val _showBacklog = MutableStateFlow(true)
    val showBacklog: StateFlow<Boolean> = _showBacklog.asStateFlow()

    private val _notesCapacityMode = MutableStateFlow("auto")
    val notesCapacityMode: StateFlow<String> = _notesCapacityMode.asStateFlow()

    private val _displayName = MutableStateFlow("Vault Explorer")
    val displayName: StateFlow<String> = _displayName.asStateFlow()

    private val _lastBackupAt = MutableStateFlow<Long?>(null)
    val lastBackupAt: StateFlow<Long?> = _lastBackupAt.asStateFlow()

    private val _dismissedReminders = MutableStateFlow<Map<String, Long>>(emptyMap())
    val dismissedReminders: StateFlow<Map<String, Long>> = _dismissedReminders.asStateFlow()

    // --- Unified Story Timeline State (defaults: My Order + Canon Only) ---
    private val blueprintLoader = TimelineBlueprintLoader(application)
    private val _blueprintCatalog = MutableStateFlow(StoryBlueprintCatalog())
    val blueprintCatalog: StateFlow<StoryBlueprintCatalog> = _blueprintCatalog.asStateFlow()

    private val _timelineOrderMode = MutableStateFlow(TimelineOrderMode.MY_ORDER)
    val timelineOrderMode: StateFlow<TimelineOrderMode> = _timelineOrderMode.asStateFlow()

    private val _timelineSkipFiller = MutableStateFlow(true)
    val timelineSkipFiller: StateFlow<Boolean> = _timelineSkipFiller.asStateFlow()

    private val _timelineFillerOverrides = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val timelineFillerOverrides: StateFlow<Map<String, Boolean>> = _timelineFillerOverrides.asStateFlow()

    private val _timelineContentFilters = MutableStateFlow<Map<String, com.example.domain.TimelineContentFilter>>(emptyMap())
    val timelineContentFilters: StateFlow<Map<String, com.example.domain.TimelineContentFilter>> = _timelineContentFilters.asStateFlow()

    private val _pendingTimelineFocusKey = MutableStateFlow<String?>(null)
    val pendingTimelineFocusKey: StateFlow<String?> = _pendingTimelineFocusKey.asStateFlow()

    private val _remindMeKeys = MutableStateFlow<Set<String>>(emptySet())
    val remindMeKeys: StateFlow<Set<String>> = _remindMeKeys.asStateFlow()

    private val _discoveredUpcomingByUniverse = MutableStateFlow<Map<String, List<UnifiedMediaSummary>>>(emptyMap())
    val discoveredUpcomingByUniverse: StateFlow<Map<String, List<UnifiedMediaSummary>>> = _discoveredUpcomingByUniverse.asStateFlow()

    private val _detailCastChanges = MutableStateFlow<Map<String, CastChangeKind>>(emptyMap())
    val detailCastChanges: StateFlow<Map<String, CastChangeKind>> = _detailCastChanges.asStateFlow()

    private val _timelineBuilderProgress = MutableStateFlow(TimelineBuilderProgress())
    val timelineBuilderProgress: StateFlow<TimelineBuilderProgress> = _timelineBuilderProgress.asStateFlow()

    private val _pendingExternalRestore = MutableStateFlow<PendingExternalRestore?>(null)
    val pendingExternalRestore: StateFlow<PendingExternalRestore?> = _pendingExternalRestore.asStateFlow()

    private val _externalRestoreError = MutableStateFlow<String?>(null)
    val externalRestoreError: StateFlow<String?> = _externalRestoreError.asStateFlow()

    private var timelineBuildJob: Job? = null

    // --- Reactive Room Data ---
    val activeItems: StateFlow<List<VaultWorkView>> = repo.activeItems
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val trashItems: StateFlow<List<VaultWorkView>> = repo.trashItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(30_000L), emptyList())
    val tags: StateFlow<List<TagEntity>> = repo.tags
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 120_000L, replayExpirationMillis = Long.MAX_VALUE), emptyList())
    val itemTags: StateFlow<List<ItemTagEntity>> = repo.itemTags
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 120_000L, replayExpirationMillis = Long.MAX_VALUE), emptyList())
    val links: StateFlow<List<ItemLinkEntity>> = repo.links
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val progressLogs: StateFlow<List<ProgressLogEntity>> = repo.progressLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val systemLogs: StateFlow<List<SystemLogEntity>> = repo.systemLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unreadHealthCount: StateFlow<Int> = repo.systemLogs
        .map { logs -> logs.count { it.readAt == null } }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val pendingFixCount: StateFlow<Int> = repo.systemLogs
        .map { logs -> logs.count { it.category == com.example.domain.VaultVerificationEngine.CATEGORY_FIX_PENDING && it.resolvedAt == null } }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _hasPreRestoreSnapshot = MutableStateFlow(false)
    val hasPreRestoreSnapshot: StateFlow<Boolean> = _hasPreRestoreSnapshot.asStateFlow()

    private val _userCreatedTagNamesLower = MutableStateFlow<Set<String>>(emptySet())
    val userCreatedTagNamesLower: StateFlow<Set<String>> = _userCreatedTagNamesLower.asStateFlow()

    private val localDayKeyFlow: StateFlow<String> = flow {
        while (true) {
            val now = NovaTextUtils.utcNowMs()
            emit(NovaTextUtils.localDayKey(now))
            val sleepMs = NovaTextUtils.msUntilNextLocalMidnight(now) + 250L
            delay(sleepMs)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = NovaTextUtils.localDayKey(NovaTextUtils.utcNowMs())
    )

    /**
     * Off-main-thread shared TagsScreenModel so TagsHubSection & SuperTag reuse one computed model
     * without running FranchiseTagHubBuilder synchronously during composition.
     */
    val tagsScreenModel: StateFlow<com.example.domain.TagsScreenModel> = combine(
        activeItems,
        tags,
        itemTags,
        _blueprintCatalog,
        _userCreatedTagNamesLower
    ) { items, allTags, allItemTags, catalog, userTags ->
        com.example.domain.FranchiseTagHubBuilder.build(
            allItems = items,
            allTags = allTags,
            itemTags = allItemTags,
            blueprintCatalog = catalog,
            userCreatedTagNamesLower = userTags
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(stopTimeoutMillis = 120_000L, replayExpirationMillis = Long.MAX_VALUE),
            com.example.domain.TagsScreenModel(emptyList(), emptySet(), emptyList(), emptyList())
        )

    private fun computeBacklogMinutes(items: List<VaultWorkView>): Int {
        var backlog = 0
        for (item in items) {
            if (item.status != "watching" && item.status != "watchlist") continue
            if (item.mediaType.equals("manga", ignoreCase = true)) continue
            if (TrackingEngine.isUnreleased(
                    airingStatus = item.airingStatus,
                    isOngoing = item.isOngoing,
                    airedCount = item.airedCount,
                    total = item.primaryTotal,
                    releaseDate = item.releaseDate
                )
            ) continue
            val safeRuntime = TodayWatchTimeEngine.safeRuntimeMinutes(item.mediaType, item.runtimeMin)
            backlog += if (item.isMovie) {
                (safeRuntime - item.watchedMinutes).coerceAtLeast(0)
            } else {
                val cap = TrackingEngine.effectiveProgressCap(
                    mediaType = item.mediaType,
                    airedCount = item.airedCount,
                    nextAiringEp = item.nextAiringEp,
                    total = item.primaryTotal,
                    isOngoing = item.isOngoing,
                    airingStatus = item.airingStatus,
                    releaseDate = item.releaseDate
                )
                val left = when {
                    cap != null -> (cap - item.primaryProgress).coerceAtLeast(0)
                    else -> TrackingEngine.remainingCount(
                        item.primaryProgress, item.primaryTotal, item.airedCount, item.isOngoing
                    ) ?: 0
                }
                left * safeRuntime
            }
        }
        return backlog.coerceAtLeast(0)
    }

    /**
     * Single-pass stats bundle calculating All, Personal, and Franchise metrics together
     * over one scan of progress_log using unified TodayWatchTimeEngine & TrackingEngine math.
     */
    private val scopedStatsBundle: StateFlow<ScopedStatsBundle> = combine(
        activeItems,
        tagsScreenModel,
        progressLogs,
        localDayKeyFlow
    ) { items, model, allLogs, todayDayKey ->
        val activeIds = HashSet<String>(items.size * 2)
        val personalItems = model.personalItems
        val personalIds = HashSet<String>(personalItems.size * 2)
        val franchiseIds = model.franchiseItemIds
        val franchiseItems = ArrayList<VaultWorkView>(franchiseIds.size)
        for (item in items) {
            activeIds.add(item.id)
            if (item.id in franchiseIds) franchiseItems.add(item)
        }
        for (item in personalItems) {
            personalIds.add(item.id)
        }

        val now = NovaTextUtils.utcNowMs()
        val fourteenDaysAgo = now - 14L * 86_400_000L
        var allWatch = 0; var allRead = 0; var allToday = 0; var allRecentCount = 0; var allRecentUnits = 0
        var persWatch = 0; var persRead = 0; var persToday = 0; var persRecentCount = 0; var persRecentUnits = 0
        var franWatch = 0; var franRead = 0; var franToday = 0; var franRecentCount = 0; var franRecentUnits = 0

        for (log in allLogs) {
            val inAll = log.itemId in activeIds
            if (!inAll) continue
            val inPersonal = log.itemId in personalIds
            val inFranchise = log.itemId in franchiseIds
            val isManga = log.mediaType.equals("manga", ignoreCase = true)
            val safeRuntime = TodayWatchTimeEngine.safeRuntimeMinutes(log.mediaType, log.runtimeMin)
            val mins = log.delta * safeRuntime
            val isRecent = log.delta > 0 && log.atUtc >= fourteenDaysAgo
            val isTodayVideo = !isManga &&
                log.kind != TodayWatchTimeEngine.INITIAL_IMPORT_KIND &&
                NovaTextUtils.localDayKey(log.atUtc) == todayDayKey

            if (isManga) allRead += mins else allWatch += mins
            if (isTodayVideo) allToday += mins
            if (isRecent) { allRecentCount++; allRecentUnits += log.delta }

            if (inPersonal) {
                if (isManga) persRead += mins else persWatch += mins
                if (isTodayVideo) persToday += mins
                if (isRecent) { persRecentCount++; persRecentUnits += log.delta }
            }
            if (inFranchise) {
                if (isManga) franRead += mins else franWatch += mins
                if (isTodayVideo) franToday += mins
                if (isRecent) { franRecentCount++; franRecentUnits += log.delta }
            }
        }

        ScopedStatsBundle(
            all = VaultStats(
                totalWatchMinutes = allWatch.coerceAtLeast(0),
                todayWatchMinutes = allToday.coerceAtLeast(0),
                totalReadingMinutes = allRead.coerceAtLeast(0),
                backlogMinutes = computeBacklogMinutes(items),
                recentEntries14Days = allRecentCount,
                recentUnits14Days = allRecentUnits
            ),
            personal = VaultStats(
                totalWatchMinutes = persWatch.coerceAtLeast(0),
                todayWatchMinutes = persToday.coerceAtLeast(0),
                totalReadingMinutes = persRead.coerceAtLeast(0),
                backlogMinutes = computeBacklogMinutes(personalItems),
                recentEntries14Days = persRecentCount,
                recentUnits14Days = persRecentUnits
            ),
            franchise = VaultStats(
                totalWatchMinutes = franWatch.coerceAtLeast(0),
                todayWatchMinutes = franToday.coerceAtLeast(0),
                totalReadingMinutes = franRead.coerceAtLeast(0),
                backlogMinutes = computeBacklogMinutes(franchiseItems),
                recentEntries14Days = franRecentCount,
                recentUnits14Days = franRecentUnits
            )
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ScopedStatsBundle())

    val vaultStats: StateFlow<VaultStats> = scopedStatsBundle
        .map { it.all }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VaultStats())

    val personalVaultStats: StateFlow<VaultStats> = scopedStatsBundle
        .map { it.personal }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VaultStats())

    val franchiseVaultStats: StateFlow<VaultStats> = scopedStatsBundle
        .map { it.franchise }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VaultStats())

    /**
     * Off-main-thread Timeline hubs so TimelinesTagsScreen stays 60-144Hz smooth even on large Vaults.
     */
    val timelineHubs: StateFlow<List<com.example.domain.EnrichedTimelineHub>> = combine(
        combine(activeItems, _blueprintCatalog, _timelineOrderMode) { items, catalog, orderMode ->
            Triple(items, catalog, orderMode)
        },
        combine(_timelineSkipFiller, _timelineFillerOverrides, _discoveredUpcomingByUniverse, _timelineContentFilters) { skip, overrides, discovered, contentFilters ->
            listOf(skip, overrides, discovered, contentFilters)
        },
        combine(_optimisticTimelineStates, _resolvedTimelinePosters) { optimistic, posters ->
            optimistic to posters
        }
    ) { (items, catalog, orderMode), packed, (optimistic, posters) ->
        @Suppress("UNCHECKED_CAST")
        val skipFiller = packed[0] as Boolean
        @Suppress("UNCHECKED_CAST")
        val fillerOverrides = packed[1] as Map<String, Boolean>
        @Suppress("UNCHECKED_CAST")
        val discovered = packed[2] as Map<String, List<UnifiedMediaSummary>>
        @Suppress("UNCHECKED_CAST")
        val contentFilters = packed[3] as Map<String, com.example.domain.TimelineContentFilter>
        val baseHubs = com.example.domain.StoryTimelineEngine.groupVaultItemsForTimelines(
            allItems = items,
            catalog = catalog,
            orderMode = orderMode,
            globalSkipFiller = skipFiller,
            perFranchiseSkipFiller = fillerOverrides,
            extraDiscoveredByUniverse = discovered,
            perFranchiseContentFilters = contentFilters
        )
        com.example.domain.TimelineOptimisticOverlay.apply(baseHubs, optimistic, posters)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(stopTimeoutMillis = 120_000L, replayExpirationMillis = Long.MAX_VALUE),
            emptyList()
        )

    // --- UI States ---
    private val _homeFilter = MutableStateFlow(HomeFilterState())
    val homeFilter: StateFlow<HomeFilterState> = _homeFilter.asStateFlow()

    private val _universeState = MutableStateFlow(UniverseState(tmdbConfigured = repo.tmdb.isConfigured))
    val universeState: StateFlow<UniverseState> = _universeState.asStateFlow()

    private val _plusSheet = MutableStateFlow(PlusSheetState())
    val plusSheet: StateFlow<PlusSheetState> = _plusSheet.asStateFlow()

    private val _miniPad = MutableStateFlow<MiniPadTarget?>(null)
    val miniPad: StateFlow<MiniPadTarget?> = _miniPad.asStateFlow()

    private val _extremeJumpConfirm = MutableStateFlow<ExtremeJumpConfirmTarget?>(null)
    val extremeJumpConfirm: StateFlow<ExtremeJumpConfirmTarget?> = _extremeJumpConfirm.asStateFlow()

    private val _activeStackKey = MutableStateFlow<ActiveStackKey?>(null)
    val activeStackKey: StateFlow<ActiveStackKey?> = _activeStackKey.asStateFlow()

    private val _lastActiveStackMeta = MutableStateFlow<HomeStackEntry.Stacked?>(null)
    val lastActiveStackMeta: StateFlow<HomeStackEntry.Stacked?> = _lastActiveStackMeta.asStateFlow()

    private val checkedArtworkIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun openStackDrawer(entry: HomeStackEntry.Stacked) {
        _lastActiveStackMeta.value = entry
        _activeStackKey.value = ActiveStackKey(status = entry.status, franchiseKey = entry.franchiseKey)
    }

    fun closeStackDrawer() {
        _activeStackKey.value = null
    }

    /**
     * Tier-1 cross-API artwork recovery: silently queries TMDB for a matching poster/backdrop
     * whenever an AniList/custom item lacks artwork or fails to load, then caches it in Room.
     */
    fun resolveMissingArtwork(item: VaultWorkView) {
        if (!checkedArtworkIds.add(item.id)) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repo.hydrateArtworkAndSeasons(item) }
                .onFailure { Log.w("NOVA_TMDB", "Artwork/season hydration failed for '${item.title}': ${it.message}") }
        }
    }

    /** Silently hydrates missing posters and season counts with disk-backed failure cooldowns and gentle per-provider pacing. */
    private fun hydrateItemsArtworkAndSeasons(itemIds: List<String>) {
        if (itemIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val nowMs = NovaTextUtils.utcNowMs()
            val storedCooldowns = com.example.domain.TimelineEnrichmentQueue.decodeCooldowns(
                repo.getSetting(com.example.domain.TimelineEnrichmentQueue.KEY_ARTWORK_COOLDOWN, "")
            )
            var updatedCooldowns = com.example.domain.TimelineEnrichmentQueue.pruneExpired(storedCooldowns, nowMs)
            synchronized(artworkCooldownLock) { artworkCooldownsCache = updatedCooldowns }
            var cooldownsChanged = false

            val targets = itemIds.distinct()
                .filter { !com.example.domain.TimelineEnrichmentQueue.isInCooldown(updatedCooldowns, it, nowMs) }
                .mapNotNull { id -> repo.getItemById(id) }
                .filter { item ->
                    item.source.lowercase() in setOf("tmdb", "anilist") &&
                        item.providerId.isNotBlank() &&
                        (item.posterUrl.isNullOrBlank() || (item.mediaType == "series" && item.seasonCountsJson == "{}"))
                }
            val aniTargets = targets.filter { it.source.equals("anilist", ignoreCase = true) }
            val tmdbTargets = targets.filterNot { it.source.equals("anilist", ignoreCase = true) }

            for (target in aniTargets) {
                checkedArtworkIds.add(target.id)
                val ok = runCatching { repo.hydrateArtworkAndSeasons(target) }
                    .onFailure { Log.w("NOVA_ANILIST", "Timeline hydration skipped for '${target.title}': ${it.message}") }
                    .isSuccess
                if (!ok) {
                    updatedCooldowns = com.example.domain.TimelineEnrichmentQueue.recordFailure(updatedCooldowns, target.id, NovaTextUtils.utcNowMs())
                    cooldownsChanged = true
                }
                delay(com.example.domain.TimelineEnrichmentQueue.ANILIST_SPACING_MS)
            }
            for (target in tmdbTargets) {
                checkedArtworkIds.add(target.id)
                val ok = runCatching { repo.hydrateArtworkAndSeasons(target) }
                    .onFailure { Log.w("NOVA_TMDB", "Timeline hydration skipped for '${target.title}': ${it.message}") }
                    .isSuccess
                if (!ok) {
                    updatedCooldowns = com.example.domain.TimelineEnrichmentQueue.recordFailure(updatedCooldowns, target.id, NovaTextUtils.utcNowMs())
                    cooldownsChanged = true
                }
                delay(com.example.domain.TimelineEnrichmentQueue.TMDB_SPACING_MS + (Math.random() * 140.0).toLong())
            }
            if (cooldownsChanged) {
                synchronized(artworkCooldownLock) { artworkCooldownsCache = updatedCooldowns }
                repo.setSetting(
                    com.example.domain.TimelineEnrichmentQueue.KEY_ARTWORK_COOLDOWN,
                    com.example.domain.TimelineEnrichmentQueue.encodeCooldowns(updatedCooldowns)
                )
            }
        }
    }

    /** Backfills missing posters after the tab transition frame settles (skipped in Eco-Vault / metered or on cooldown). */
    fun backfillMissingTimelineArtwork() {
        if (!tierConfig.value.allowIdleBackfill) return
        val nowMs = NovaTextUtils.utcNowMs()
        val cooldowns = synchronized(artworkCooldownLock) { artworkCooldownsCache }
        val missingIds = activeItems.value
            .filter {
                it.source.lowercase() in setOf("tmdb", "anilist") &&
                    it.providerId.isNotBlank() &&
                    it.posterUrl.isNullOrBlank() &&
                    !com.example.domain.TimelineEnrichmentQueue.isInCooldown(cooldowns, it.id, nowMs) &&
                    checkedArtworkIds.add(it.id)
            }
            .take(if (tierConfig.value.activeTier == PerformanceTier.APEX) 12 else 6)
            .map { it.id }
        if (missingIds.isNotEmpty()) {
            artworkBackfillJob?.cancel()
            artworkBackfillJob = viewModelScope.launch {
                delay(450L) // Let first-frame Timelines layout render at 60–120Hz before any IO
                hydrateItemsArtworkAndSeasons(missingIds)
            }
        }
    }

    private val _activeToast = MutableStateFlow<NovaToastState?>(null)
    val activeToast: StateFlow<NovaToastState?> = _activeToast.asStateFlow()
    private var toastJob: Job? = null

    private val _detailRemoteData = MutableStateFlow<UnifiedMediaDetails?>(null)
    val detailRemoteData: StateFlow<UnifiedMediaDetails?> = _detailRemoteData.asStateFlow()

    private val _detailLoading = MutableStateFlow(false)
    val detailLoading: StateFlow<Boolean> = _detailLoading.asStateFlow()

    private val _providerSearchResults = MutableStateFlow<List<UnifiedMediaSummary>>(emptyList())
    val providerSearchResults: StateFlow<List<UnifiedMediaSummary>> = _providerSearchResults.asStateFlow()

    private val _plusSearchLoading = MutableStateFlow(false)
    val plusSearchLoading: StateFlow<Boolean> = _plusSearchLoading.asStateFlow()

    private val _plusSearchCompletedQuery = MutableStateFlow("")
    val plusSearchCompletedQuery: StateFlow<String> = _plusSearchCompletedQuery.asStateFlow()

    private val _plusCandidatePool = MutableStateFlow<List<UnifiedMediaSummary>>(emptyList())
    val plusCandidatePool: StateFlow<List<UnifiedMediaSummary>> = _plusCandidatePool.asStateFlow()
    private var plusHydrateJob: Job? = null
    private var plusSearchGeneration: Long = 0L

    private var universeSearchJob: Job? = null
    private var universeLocalFilterJob: Job? = null
    private var universeDiscoveryJob: Job? = null
    private var universeColdWave2Job: Job? = null
    private var detailFetchJob: Job? = null
    private var artworkBackfillJob: Job? = null
    private var plusSearchJob: Job? = null
    private var offlineEvictJob: Job? = null
    private val searchMemoryCache = SearchMemoryCache()
    private val searchRequestSeq = AtomicLong(0L)
    private val localFilterSeq = AtomicLong(0L)
    @Volatile private var cachedVaultSummaries: List<UnifiedMediaSummary> = emptyList()
    @Volatile private var cachedVaultSignature: Int = 0
    @Volatile private var cachedLocalCorpus: List<UnifiedMediaSummary> = emptyList()
    @Volatile private var cachedLocalCorpusSignature: Int = 0
    private var rawSearchPool: List<UnifiedMediaSummary> = emptyList()
    private var rawSearchPoolQueryKey: String = ""
    private var fetchedAnimeForQueryKey: String = ""
    private var fetchedMangaForQueryKey: String = ""
    private var fetchedTmdbForQueryKey: String = ""
    private val pendingProgressWrites = mutableMapOf<String, Job>()
    private val pendingOptimisticProgress = mutableMapOf<String, Int>()
    private data class BingeToastSession(
        val itemId: String,
        val baseProgress: Int,
        val baseStatus: String,
        val lastUpdateAtMs: Long
    )
    private var bingeSession: BingeToastSession? = null

    private var universeWaveJob: Job? = null
    private var lastObservedOnline: Boolean? = null

    private data class CachedUniverseTab(
        val fetchedAtMs: Long,
        val trending: List<UnifiedMediaSummary>,
        val upcoming: List<UnifiedMediaSummary>,
        val sections: List<UnifiedSection>,
        val tmdbAuthNotice: String?,
        val sectionWave: Int = 1,
        val hasMoreSections: Boolean = true
    )
    private val universeSessionCache = mutableMapOf<String, CachedUniverseTab>()
    private val universeCacheTtlMs = NovaRepository.DAILY_FEED_TTL_MS // Daily TTL refresh (24h + local-day rollover)
    private var bentoPaginationJob: Job? = null
    private val universeDiscoverySeq = java.util.concurrent.atomic.AtomicInteger(0)

    val tierConfig: StateFlow<NovaTierConfig> = combine(
        _hardwareSnapshot,
        _tierPref,
        _hapticsEnabled,
        _plusSheet
    ) { hw, pref, haptics, sheet ->
        val resolved = PhantomProfiler.resolveActiveTier(pref, hw)
        NovaTierConfig(
            activeTier = resolved,
            reducedMotion = hw.reducedMotion,
            hapticsEnabled = haptics,
            isMeteredOrSlow = hw.isMetered,
            hasActiveOverlay = sheet.isOpen,
            maxRefreshHz = hw.maxRefreshHz
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NovaTierConfig())

    private suspend fun hydrateSavedSettingsFromRepo() {
        _tierPref.value = TierPreference.fromKey(repo.getSetting(NovaRepository.KEY_TIER_PREF, "auto"))
        _hapticsEnabled.value = repo.getSetting(NovaRepository.KEY_HAPTICS_ON, "true").toBooleanStrictOrNull() ?: true
        _spoilerShatterSoundEnabled.value = repo.getSetting("spoiler_shatter_sound_on", "true").toBooleanStrictOrNull() ?: true
        _toastSpeed.value = ToastSpeed.fromKey(repo.getSetting(NovaRepository.KEY_TOAST_SPEED, "normal"))
        _remindersOn.value = repo.getSetting(NovaRepository.KEY_REMINDERS_ON, "true").toBooleanStrictOrNull() ?: true
        _autoPauseOn.value = repo.getSetting(NovaRepository.KEY_AUTOPAUSE_ON, "true").toBooleanStrictOrNull() ?: true
        _notifOn.value = repo.getSetting(NovaRepository.KEY_NOTIF_ON, "true").toBooleanStrictOrNull() ?: true
        _mutedReleaseItemIds.value = com.example.domain.UpcomingReleasesEngine.parseMutedItemIds(
            repo.getSetting(com.example.domain.UpcomingReleasesEngine.KEY_MUTED_RELEASE_IDS, "[]")
        )
        _timelineSagaNotifOn.value = repo.getTimelineSagaNotifEnabled()
        _statusNotifPrefs.value = repo.getAllStatusNotifPrefs()
        _radarLastRunAt.value = repo.getSetting(NovaRepository.KEY_RADAR_LAST_RUN_AT, "").toLongOrNull()
        _ongoingLastRunAt.value = repo.getSetting(NovaRepository.KEY_ONGOING_LAST_RUN_AT, "").toLongOrNull()
        _reviewFixesBeforeApply.value = repo.getSetting(NovaRepository.KEY_REVIEW_FIXES_BEFORE_APPLY, "true").toBooleanStrictOrNull() ?: true
        _verificationLastRunAt.value = repo.getSetting(NovaRepository.KEY_VERIFICATION_LAST_RUN_AT, "").toLongOrNull()
        _verificationIntervalHours.value = com.example.platform.VaultVerificationWorker.getVerificationIntervalHours(getApplication())
        val savedCooldownRaw = repo.getSetting(com.example.domain.TimelineEnrichmentQueue.KEY_ARTWORK_COOLDOWN, "")
        val prunedCooldowns = com.example.domain.TimelineEnrichmentQueue.pruneExpired(
            com.example.domain.TimelineEnrichmentQueue.decodeCooldowns(savedCooldownRaw),
            NovaTextUtils.utcNowMs()
        )
        synchronized(artworkCooldownLock) {
            artworkCooldownsCache = prunedCooldowns
        }
        // Resume any pending sequential mass-add timeline enrichment queue cleanly after restart
        viewModelScope.launch(Dispatchers.IO) {
            val savedQueue = com.example.domain.TimelineEnrichmentQueue.decodeQueue(
                repo.getSetting(com.example.domain.TimelineEnrichmentQueue.KEY_QUEUE, "")
            )
            if (savedQueue.isNotEmpty()) {
                startTimelineEnrichmentWorker()
            }
        }
        _showBacklog.value = repo.getSetting(NovaRepository.KEY_SHOW_BACKLOG, "true").toBooleanStrictOrNull() ?: true
        _notesCapacityMode.value = repo.getSetting(NovaRepository.KEY_NOTES_CAPACITY, "auto")
        _displayName.value = repo.getSetting(NovaRepository.KEY_DISPLAY_NAME, "Vault Explorer")
        _lastBackupAt.value = repo.getSetting(NovaRepository.KEY_LAST_BACKUP_AT, "").toLongOrNull()
        _dismissedReminders.value = parseDismissals(repo.getSetting(NovaRepository.KEY_REMINDER_DISMISSALS, "{}"))
        _timelineSkipFiller.value = repo.getTimelineSkipFiller()
        _timelineFillerOverrides.value = repo.getTimelineFillerOverrides()
        _timelineContentFilters.value = repo.getTimelineContentFilters()
        _hasPreRestoreSnapshot.value = repo.hasPreRestoreSnapshot()
        _userCreatedTagNamesLower.value = repo.getUserCreatedTagNamesLower()
        _remindMeKeys.value = repo.getRemindMeKeys()
        val knownUniverses = listOf("mcu", "marvel", "dc", "starwars") + _blueprintCatalog.value.blueprints.map { it.key }
        _discoveredUpcomingByUniverse.value = repo.getAllDiscoveredUpcoming(knownUniverses)
        val savedRecents = repo.getRecentSearches()
        _universeState.value = _universeState.value.copy(recentSearches = savedRecents)
        _autoRecapOnPlusOne.value = repo.getSetting(NovaRepository.KEY_AUTO_RECAP_ON_PLUS_ONE, "true").toBooleanStrictOrNull() ?: true
        _autoRecapAllFourStreams.value = repo.getSetting(NovaRepository.KEY_AUTO_RECAP_ALL_FOUR_STREAMS, "false").toBooleanStrictOrNull() ?: false
        _recapActiveLang.value = com.example.ai.RecapPromptConfig.RecapLanguage.fromCode(
            repo.getSetting(NovaRepository.KEY_RECAP_ACTIVE_LANG, "en")
        )
        _recapActiveSpoilerMode.value = com.example.ai.RecapPromptConfig.SpoilerMode.fromCode(
            repo.getSetting(NovaRepository.KEY_RECAP_ACTIVE_SPOILER, "full")
        )
        _recapTone.value = com.example.ai.RecapTone.fromCode(
            repo.getSetting(NovaRepository.KEY_RECAP_TONE, com.example.ai.RecapTone.CINEMATIC.code)
        )
        _imageQualityMode.value = com.example.data.media.ImageQualityMode.fromCode(
            repo.getSetting(com.example.data.media.AdaptiveImagePolicy.SETTING_QUALITY_MODE, "auto")
        )
        val savedCap = com.example.data.media.DiskCacheCap.fromString(
            repo.getSetting(com.example.data.media.AdaptiveImagePolicy.SETTING_DISK_CACHE_MB, "300")
        )
        _diskCacheCap.value = savedCap
        getApplication<Application>()
            .getSharedPreferences("nova_media_prefs", android.content.Context.MODE_PRIVATE)
            .edit()
            .putInt(com.example.data.media.AdaptiveImagePolicy.SETTING_DISK_CACHE_MB, savedCap.mb)
            .apply()
        com.example.ui.design.NovaImagePipeline.updateDiskCacheCap(getApplication(), savedCap)
        refreshDiskCacheUsage()
        refreshGeminiKeyState()
        viewModelScope.launch(Dispatchers.IO) {
            com.example.data.media.MediaRehydrationCoordinator.refreshSummary(getApplication())
        }
    }

    private fun refreshGeminiKeyState() {
        val ctx = getApplication<Application>()
        _hasGeminiKey.value = ApiConfigRegistry.current.hasGeminiApiKey
        _hasCustomByokKey.value = GeminiByokKeyStore.hasCustomKey(ctx)
        _maskedCustomByokKey.value = GeminiByokKeyStore.maskForUi(GeminiByokKeyStore.getCustomKey(ctx))
        _primaryModelOverride.value = GeminiByokKeyStore.getPrimaryModelOverride(ctx)
        _fallbackModelOverride.value = GeminiByokKeyStore.getFallbackModelOverride(ctx)
    }

    init {
        GeminiByokKeyStore.init(application)
        com.example.ai.RecapSourceRegistry.init(application)
        refreshGeminiKeyState()
        viewModelScope.launch {
            // Hydrate saved settings silently
            hydrateSavedSettingsFromRepo()

            // Reactively track background worker completion timestamps without fake polling delays
            launch {
                repo.settings.collect { rows ->
                    rows.firstOrNull { it.key == NovaRepository.KEY_RADAR_LAST_RUN_AT }
                        ?.value?.toLongOrNull()
                        ?.let { _radarLastRunAt.value = it }
                    rows.firstOrNull { it.key == NovaRepository.KEY_ONGOING_LAST_RUN_AT }
                        ?.value?.toLongOrNull()
                        ?.let { _ongoingLastRunAt.value = it }
                    rows.firstOrNull { it.key == NovaRepository.KEY_VERIFICATION_LAST_RUN_AT }
                        ?.value?.toLongOrNull()
                        ?.let { _verificationLastRunAt.value = it }
                }
            }

            // Keep Bulk Import queue rows live-synced whenever Vault items change (e.g. Add from preview, Delete, Undo)
            launch {
                activeItems.collect { items ->
                    val nonEmpty = items.isNotEmpty()
                    if (launchPrefs.getBoolean("last_known_vault_non_empty", false) != nonEmpty) {
                        launchPrefs.edit().putBoolean("last_known_vault_non_empty", nonEmpty).apply()
                    }
                    if (bulkImportScanner.state.value.items.isNotEmpty()) {
                        bulkImportScanner.refreshVaultMatches(items)
                    }
                }
            }

            // Schedule single unified background worker (replaces and cancels legacy workers internally)
            com.example.platform.VaultVerificationWorker.schedulePeriodic(getApplication())
            com.example.platform.ReleaseDropAlertScheduler.syncUpcomingAlerts(
                context = getApplication(),
                items = activeItems.value,
                masterEnabled = _notifOn.value,
                mutedItemIds = _mutedReleaseItemIds.value
            )

            // Immediately hydrate Clear-Cache-safe Timeline poster URL map from filesDir JSON
            launch(Dispatchers.IO) {
                timelinePosterCacheStore.load()
                val cachedPosters = timelinePosterCacheStore.getAllUrls()
                if (cachedPosters.isNotEmpty()) {
                    _resolvedTimelinePosters.value = cachedPosters
                }
            }

            // Live disk-cache meter updates whenever images download, cap changes, or cache clears
            launch {
                com.example.ui.design.NovaImagePipeline.cacheBytesVersion.collect {
                    refreshDiskCacheUsage()
                }
            }

            // Immediately load bundled watch-order blueprints (0ms network wait), then defer heavy sweeps off first frame
            launch(Dispatchers.IO) {
                val bundled = blueprintLoader.loadBundled()
                if (bundled.blueprints.isNotEmpty()) {
                    _blueprintCatalog.value = bundled
                }
                // Let Home / Profile / Timeline paint immediately from Room before background sweeps run
                delay(900L)
                val synced = repo.loadBlueprintCatalog(blueprintLoader, allowRemoteSync = true)
                val effectiveCatalog = if (synced.blueprints.isNotEmpty()) synced else bundled
                if (effectiveCatalog.blueprints.isNotEmpty()) {
                    _blueprintCatalog.value = effectiveCatalog
                    // Reload persisted upcoming discoveries now that all blueprint keys are known
                    val knownUniverses = (listOf("mcu", "marvel", "dc", "starwars") + effectiveCatalog.blueprints.map { it.key }).distinct()
                    _discoveredUpcomingByUniverse.value = repo.getAllDiscoveredUpcoming(knownUniverses)
                    // Automatic self-healing: swap any corrected IDs (e.g. 213305 -> 213375 VisionQuest)
                    val healedIds = runCatching { repo.reconcileAndHealTimelinesFromCatalog(effectiveCatalog) }
                        .getOrDefault(emptyList())
                    if (healedIds.isNotEmpty()) {
                        hydrateItemsArtworkAndSeasons(healedIds)
                    }
                    // Silently stamp missing franchise IDs from curated blueprints (non-destructive)
                    runCatching { repo.backfillMissingFranchiseIds(effectiveCatalog) }
                    // Silently auto-append newly added phases/sagas/movies for already-tracked Timelines
                    runCatching { repo.syncSavedTimelinesFromCatalog(effectiveCatalog) }
                    runCatching { repo.normalizeLegacyTagsIfNeeded(effectiveCatalog) }
                    runCatching { repo.runInactivityLifecycleSweep() }
                    // Gentle rate-limit-safe prefetch so already-owned Vault posters persist in filesDir/vault_art/
                    scheduleOwnedVaultArtworkPrefetch()
                    // Defer non-visible franchise logo fetching off the initial Home cold-start window
                    delay(900L)
                    if (_currentTab.value == NovaTab.TIMELINES || _franchiseLogos.value.isEmpty()) {
                        ensureFranchiseLogosLoaded(effectiveCatalog)
                    }
                }
            }

            // Reactive online/offline watcher with 3s grace debounce so brief elevator/Wi-Fi blips
            // don't wipe Universe; reconnect refreshes ONLY when Universe is the active tab.
            launch {
                com.example.platform.ConnectivityObserver.observeOnline(getApplication())
                    .collect { isOnline ->
                        val prev = lastObservedOnline
                        lastObservedOnline = isOnline
                        if (!isOnline) {
                            offlineEvictJob?.cancel()
                            offlineEvictJob = launch {
                                delay(3_000L)
                                if (!com.example.platform.ConnectivityObserver.isCurrentlyOnline(getApplication())) {
                                    evictEphemeralUniverseCacheOnOffline()
                                }
                            }
                        } else {
                            offlineEvictJob?.cancel()
                            offlineEvictJob = null
                            if (prev == false) {
                                _universeState.value = _universeState.value.copy(
                                    isOffline = false,
                                    offlineClearedNotice = false
                                )
                                if (_currentTab.value == NovaTab.UNIVERSE) {
                                    val activeCat = _universeState.value.selectedCategory
                                    loadUniverseDiscovery(activeCat, resetPage = true, forceRefresh = true)
                                }
                            }
                        }
                    }
            }

            // First launch lands on Universe; later launches land on Home (Blueprint 3.2)
            val completedFirst = repo.hasCompletedFirstLaunch()
            _currentTab.value = if (completedFirst) NovaTab.HOME else NovaTab.UNIVERSE
            if (!completedFirst) repo.markFirstLaunchDone()

            // Run hidden startup janitor; defer Universe discovery off the Home cold-start critical path
            launch { repo.runStartupJanitor() }
            if (!completedFirst) {
                launch { loadUniverseDiscovery(category = "all", resetPage = true) }
            }

            // Splash timing & exit are driven by NovaLogoSplashPortal's single monotonic 0.8s clock
        }
    }

    fun configureLaunchSplash(hasSavedInstanceState: Boolean) {
        if (!SplashColdStartGate.shouldShowSplash(hasSavedInstanceState)) {
            _showSplash.value = false
        }
    }

    fun dismissSplash() {
        SplashColdStartGate.markCompleted()
        _showSplash.value = false
    }

    fun refreshHardwareSnapshot() {
        _hardwareSnapshot.value = PhantomProfiler.evaluate(getApplication())
    }

    // --- Navigation & Back Policy (Blueprint 3.1) ---
    fun selectTab(tab: NovaTab) {
        val previousTab = _currentTab.value
        _backStack.value = emptyList()
        detailFetchJob?.cancel()
        detailFetchJob = null
        // Strict active-tab isolation: pause/cancel outgoing tab background jobs immediately
        if (previousTab != tab) {
            if (previousTab == NovaTab.UNIVERSE) {
                universeSearchJob?.cancel()
                universeLocalFilterJob?.cancel()
                universeDiscoveryJob?.cancel()
                universeColdWave2Job?.cancel()
                universeDiscoverySeq.incrementAndGet()
                universeWaveJob?.cancel()
                bentoPaginationJob?.cancel()
                val u = _universeState.value
                if (u.isLoading || u.isLoadingMore || u.isLoadingMoreSections || u.isLoadingMoreBento) {
                    _universeState.value = u.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        isLoadingMoreSections = false,
                        isLoadingMoreBento = false
                    )
                }
            }
            if (previousTab == NovaTab.TIMELINES) {
                artworkBackfillJob?.cancel()
            }
            if (tierConfig.value.trimMemoryOnTabSwitch) {
                // Eco-Vault: release off-screen RAM bitmaps while keeping the 150MB disk cache warm
                runCatching { coil.Coil.imageLoader(getApplication()).memoryCache?.clear() }
            }
        }
        _currentTab.value = tab
        if (tab == NovaTab.UNIVERSE) {
            ensureUniverseLoaded()
        }
        if (tab == NovaTab.TIMELINES && _franchiseLogos.value.isEmpty() && _blueprintCatalog.value.blueprints.isNotEmpty()) {
            ensureFranchiseLogosLoaded(_blueprintCatalog.value)
        }
    }

    fun openDetailsForItem(itemId: String) {
        _backStack.value = _backStack.value + SubRoute.Details(itemId = itemId)
        val item = activeItems.value.firstOrNull { it.id == itemId }
        if (item != null && item.providerId.isNotBlank() && item.source != "custom") {
            fetchRemoteDetails(item.source, item.providerId, item.mediaType)
        } else {
            detailFetchJob?.cancel()
            _detailRemoteData.value = null
            _detailLoading.value = false
        }
    }

    fun openDetailsForSummary(summary: UnifiedMediaSummary) {
        val existing = CanonicalMediaMatcher.findMatch(activeItems.value, summary)
        _backStack.value = _backStack.value + SubRoute.Details(itemId = existing?.id, summary = summary)
        fetchRemoteDetails(summary.source, summary.providerId, summary.mediaType)
    }

    private fun fetchRemoteDetails(source: String, providerId: String, mediaType: String) {
        detailFetchJob?.cancel()
        _detailLoading.value = true
        _detailRemoteData.value = null
        _detailCastChanges.value = emptyMap()
        detailFetchJob = viewModelScope.launch {
            // Capture cached cast BEFORE network fetch so we can compute NEW/UPDATED badges and serve offline fallback
            val cachedCastBefore = repo.getCachedCast(source, providerId)
            val width = tierConfig.value.posterDetailWidth
            when (val res = repo.loadDetailsWithCache(source, providerId, mediaType, width)) {
                is ProviderResult.Success -> {
                    val castDiff = CastSyncEngine.diffAndMerge(
                        cached = cachedCastBefore,
                        fresh = res.data.cast,
                        isComplete = res.data.castFetchedComplete
                    )
                    _detailCastChanges.value = castDiff.changeKindByKey
                    _detailRemoteData.value = res.data.copy(cast = castDiff.mergedCast)
                    // Self-heal any tracked Vault item whose saved type or runtime disagreed with the API
                    val matchedTracked = CanonicalMediaMatcher.findMatch(
                        activeItems = activeItems.value,
                        summary = res.data.summary
                    )
                    matchedTracked?.let { tracked ->
                        repo.syncItemFromProviderSummary(
                            itemId = tracked.id,
                            summary = res.data.summary,
                            explicitAiredCount = res.data.airedCount,
                            remoteDetails = res.data
                        )
                    }
                    // Direct cached MangaDex fallback when AniList has no chapter count for reading formats
                    val remoteSummary = res.data.summary
                    if (MediaTerminology.isReading(remoteSummary.mediaType) &&
                        remoteSummary.totalChapters == null &&
                        res.data.airedCount == null
                    ) {
                        val mdInfo = repo.resolveMangaReleasedInfo(
                            title = remoteSummary.title,
                            altTitles = remoteSummary.altTitles
                        )
                        if (mdInfo != null && (mdInfo.releasedChapters != null || mdInfo.totalVolumes != null)) {
                            val currentRemote = _detailRemoteData.value
                            if (currentRemote != null &&
                                currentRemote.summary.source == remoteSummary.source &&
                                currentRemote.summary.providerId == remoteSummary.providerId
                            ) {
                                _detailRemoteData.value = currentRemote.copy(
                                    summary = currentRemote.summary.copy(
                                        totalVolumes = mdInfo.totalVolumes ?: currentRemote.summary.totalVolumes
                                    ),
                                    airedCount = mdInfo.releasedChapters ?: currentRemote.airedCount
                                )
                            }
                            if (matchedTracked != null && mdInfo.releasedChapters != null) {
                                repo.syncItemFromProviderSummary(
                                    itemId = matchedTracked.id,
                                    summary = remoteSummary.copy(
                                        totalVolumes = mdInfo.totalVolumes ?: remoteSummary.totalVolumes
                                    ),
                                    explicitAiredCount = mdInfo.releasedChapters
                                )
                            }
                        }
                    }
                }
                is ProviderResult.Error -> {
                    if (cachedCastBefore.isNotEmpty()) {
                        val fallbackSummary = (_backStack.value.lastOrNull() as? SubRoute.Details)?.summary
                            ?: UnifiedMediaSummary(source = source, providerId = providerId, mediaType = mediaType, title = "")
                        _detailRemoteData.value = UnifiedMediaDetails(
                            summary = fallbackSummary,
                            hook = "",
                            fullSynopsis = "",
                            cast = cachedCastBefore,
                            castFetchedComplete = false
                        )
                    } else {
                        _detailRemoteData.value = null
                    }
                }
            }
            _detailLoading.value = false
        }
    }

    fun pushRoute(route: SubRoute) {
        _backStack.value = _backStack.value + route
    }

    /** Returns true if consumed internally; false lets Android exit natively from Home with no toast. */
    fun handleBack(): Boolean {
        if (_bulkPreviewStack.value.isNotEmpty()) {
            popBulkPreview()
            return true
        }
        if (_miniPad.value != null) {
            _miniPad.value = null
            return true
        }
        if (_plusSheet.value.isOpen) {
            closePlusSheet()
            return true
        }
        if (_activeStackKey.value != null) {
            closeStackDrawer()
            return true
        }
        if (_backStack.value.isNotEmpty()) {
            _backStack.value = _backStack.value.dropLast(1)
            return true
        }
        val uState = _universeState.value
        if (_currentTab.value == NovaTab.UNIVERSE && (uState.isSearchFocused || uState.searchQuery.isNotEmpty() || uState.activeDiscoveryTag != null || uState.selectedGenre != null || uState.selectedYearFilter != null)) {
            exitUniverseSearch()
            return true
        }
        if (_currentTab.value != NovaTab.HOME) {
            _currentTab.value = NovaTab.HOME
            return true
        }
        return false
    }

    // --- Toast Engine (Blueprint 3.1, 3.8) ---
    fun showToast(
        message: String,
        actionLabel: String? = null,
        isUndo: Boolean = false,
        accent: androidx.compose.ui.graphics.Color = FrostCyan,
        coalescingKey: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        toastJob?.cancel()
        val current = _activeToast.value
        val reuseSlot = coalescingKey != null && current != null && current.coalescingKey == coalescingKey
        val state = NovaToastState(
            id = if (reuseSlot) current!!.id else System.currentTimeMillis(),
            message = message,
            actionLabel = actionLabel,
            isUndo = isUndo,
            accent = accent,
            coalescingKey = coalescingKey,
            onAction = onAction
        )
        if (coalescingKey == null) {
            bingeSession = null
        }
        _activeToast.value = state
        val durationMs = if (isUndo) 5000L else _toastSpeed.value.durationFor(message)
        toastJob = viewModelScope.launch {
            delay(durationMs)
            if (_activeToast.value?.id == state.id) {
                _activeToast.value = null
                bingeSession = null
            }
        }
    }

    fun invokeToastAction() {
        val current = _activeToast.value ?: return
        _activeToast.value = null
        bingeSession = null
        toastJob?.cancel()
        current.onAction?.invoke()
    }

    // --- Home Filters & Counters ---
    fun setHomeMediaType(mediaType: String) {
        _homeFilter.value = _homeFilter.value.copy(mediaType = mediaType)
    }

    fun setHomeStatus(status: String) {
        _homeFilter.value = _homeFilter.value.copy(status = status, reorderMode = false)
    }

    fun setHomeScope(scope: String) {
        val clean = when (scope.trim().lowercase()) {
            "personal", "franchise" -> scope.trim().lowercase()
            else -> "all"
        }
        _homeFilter.value = _homeFilter.value.copy(scope = clean, reorderMode = false)
    }

    /** Atomically switches Home to the requested status + Profile scope (All / Personal / Franchises). */
    fun jumpToHomeStatus(status: String, scope: String = "all") {
        val cleanScope = when (scope.trim().lowercase()) {
            "personal", "franchise" -> scope.trim().lowercase()
            else -> "all"
        }
        _homeFilter.value = _homeFilter.value.copy(
            status = status,
            scope = cleanScope,
            searchQuery = "",
            reorderMode = false
        )
        selectTab(NovaTab.HOME)
    }

    fun setHomeSort(sort: String) {
        _homeFilter.value = _homeFilter.value.copy(sortMode = sort)
    }

    fun setHomeSearch(query: String) {
        _homeFilter.value = _homeFilter.value.copy(searchQuery = query)
    }

    fun toggleReorderMode() {
        _homeFilter.value = _homeFilter.value.copy(reorderMode = !_homeFilter.value.reorderMode)
    }

    private fun isItemUnreleased(item: VaultWorkView): Boolean =
        TrackingEngine.isUnreleased(
            airingStatus = item.airingStatus,
            isOngoing = item.isOngoing,
            airedCount = item.airedCount,
            total = item.primaryTotal,
            releaseDate = item.releaseDate
        )

    private fun isSeasonEntry(item: VaultWorkView): Boolean {
        if (item.isMovie || MediaTerminology.isReading(item.mediaType)) return false
        if (item.season > 1) return true
        return SEASON_ENTRY_REGEX.containsMatchIn(item.title)
    }

    private fun airedCapFor(item: VaultWorkView): Int? {
        if (isItemUnreleased(item)) return 0
        if (item.isMovie) return null
        return TrackingEngine.effectiveProgressCap(
            mediaType = item.mediaType,
            airedCount = item.airedCount,
            nextAiringEp = item.nextAiringEp,
            total = item.primaryTotal,
            isOngoing = item.isOngoing,
            airingStatus = item.airingStatus
        )
    }

    fun showAiredLimitToast(
        aired: Int,
        mediaType: String = "anime",
        isOngoing: Boolean = true
    ) {
        showToast(
            message = TrackingEngine.toastOverCapFor(mediaType, aired, isOngoing),
            accent = WatchlistGold,
            coalescingKey = "aired_limit_manual_${mediaType}_$aired"
        )
    }

    fun requestExtremeJumpConfirm(
        title: String,
        mediaType: String,
        currentValue: Int,
        proposedValue: Int,
        onConfirm: () -> Unit
    ) {
        _extremeJumpConfirm.value = ExtremeJumpConfirmTarget(
            title = title,
            mediaType = mediaType,
            currentValue = currentValue,
            proposedValue = proposedValue,
            onConfirm = onConfirm
        )
    }

    fun dismissExtremeJumpConfirm() {
        _extremeJumpConfirm.value = null
    }

    fun confirmExtremeJump() {
        val pending = _extremeJumpConfirm.value ?: return
        _extremeJumpConfirm.value = null
        pending.onConfirm()
    }

    fun stepItemProgress(item: VaultWorkView, delta: Int) {
        if (isItemUnreleased(item)) {
            if (delta > 0) {
                showToast(
                    message = MediaTerminology.toastNotReleased(item.mediaType, isSeason = isSeasonEntry(item)),
                    accent = WatchlistGold,
                    coalescingKey = "unreleased_${item.id}"
                )
            }
            if (item.primaryProgress != 0 || item.status != "watchlist") {
                viewModelScope.launch { repo.updateProgress(item.id, 0) }
            }
            return
        }
        val baseCurrent = pendingOptimisticProgress[item.id] ?: item.primaryProgress
        val stepAmount = if (item.isMovie) delta * 15 else delta
        val cap = airedCapFor(item)
        if (delta > 0 && cap != null && baseCurrent >= cap) {
            showToast(
                message = TrackingEngine.toastCaughtUpFor(item.mediaType),
                accent = WatchlistGold,
                coalescingKey = "aired_cap_${item.id}"
            )
            return
        }
        val upper = if (item.isMovie) {
            item.runtimeMin.takeIf { it > 0 } ?: Int.MAX_VALUE
        } else {
            TrackingEngine.maxAllowed(item.primaryTotal, item.isOngoing, airedCount = cap)
        }
        val target = (baseCurrent + stepAmount).coerceIn(0, upper)
        if (target == baseCurrent) return
        pendingOptimisticProgress[item.id] = target
        applyItemProgress(item, target)
    }

    fun applyItemProgress(
        item: VaultWorkView,
        targetProgress: Int,
        unlockPlusOne: Boolean = false,
        fromManualInput: Boolean = false,
        suppressProgressToast: Boolean = false
    ) {
        if (isItemUnreleased(item)) {
            if (targetProgress > 0 && !suppressProgressToast) {
                showToast(
                    message = MediaTerminology.toastNotReleased(item.mediaType, isSeason = isSeasonEntry(item)),
                    accent = WatchlistGold,
                    coalescingKey = "unreleased_${item.id}"
                )
            }
            pendingOptimisticProgress.remove(item.id)
            viewModelScope.launch { repo.updateProgress(item.id, 0) }
            return
        }
        val cap = airedCapFor(item)
        var effectiveTarget = targetProgress
        var clampedByCap = false
        if (cap != null && targetProgress > cap) {
            effectiveTarget = cap
            clampedByCap = true
            val msg = if (fromManualInput) {
                TrackingEngine.toastOverCapFor(item.mediaType, cap, item.isOngoing)
            } else {
                TrackingEngine.toastCaughtUpFor(item.mediaType)
            }
            showToast(
                message = msg,
                accent = WatchlistGold,
                coalescingKey = if (fromManualInput) "aired_limit_manual_${item.mediaType}_$cap" else "aired_cap_${item.id}"
            )
            val currentKnown = pendingOptimisticProgress[item.id] ?: item.primaryProgress
            if (currentKnown >= cap) {
                return
            }
        }
        val skipToast = suppressProgressToast || clampedByCap

        val nowMs = System.currentTimeMillis()
        val coalescingKey = "progress_${item.id}"
        val activeForSameItem = _activeToast.value?.coalescingKey == coalescingKey
        val session = if (bingeSession?.itemId == item.id && (activeForSameItem || nowMs - (bingeSession?.lastUpdateAtMs ?: 0L) <= 3500L)) {
            bingeSession!!.copy(lastUpdateAtMs = nowMs)
        } else {
            BingeToastSession(
                itemId = item.id,
                baseProgress = item.primaryProgress,
                baseStatus = item.status,
                lastUpdateAtMs = nowMs
            )
        }
        bingeSession = session
        pendingOptimisticProgress[item.id] = effectiveTarget

        pendingProgressWrites[item.id]?.cancel()
        pendingProgressWrites[item.id] = viewModelScope.launch {
            val prevCount = item.primaryProgress
            val updated = repo.updateProgress(item.id, effectiveTarget, unlockPlusOne)
            if (pendingOptimisticProgress[item.id] == effectiveTarget) {
                pendingOptimisticProgress.remove(item.id)
            }
            if (updated != null) {
                val appContext = getApplication<Application>()
                if (!updated.isMovie) {
                    if (updated.primaryProgress > prevCount) {
                        com.example.ai.RecapQueueCoordinator.enqueueForUserProgress(
                            context = appContext,
                            repo = repo,
                            work = updated,
                            newWatchedCount = updated.primaryProgress
                        )
                    } else if (updated.primaryProgress < prevCount) {
                        com.example.ai.RecapQueueCoordinator.onWorkRolledBack(
                            repo = repo,
                            workId = updated.workId,
                            newMaxCount = updated.primaryProgress
                        )
                    }
                } else if (updated.status.equals("completed", ignoreCase = true) && !item.status.equals("completed", ignoreCase = true)) {
                    com.example.ai.RecapQueueCoordinator.enqueueForUserProgress(
                        context = appContext,
                        repo = repo,
                        work = updated,
                        newWatchedCount = 1
                    )
                }
            }
            if (updated != null && !skipToast) {
                val netDelta = updated.primaryProgress - session.baseProgress
                val undoTarget = session.baseProgress
                val revertToWatchlist = updated.status == "watchlist" && session.baseStatus != "watchlist"
                val revertedFromCompleted = session.baseStatus == "completed" && updated.status == "watching"

                if (updated.isMovie) {
                    val startedFromWatchlist = session.baseStatus == "watchlist" && updated.status == "watching"
                    val movieMessage = when {
                        updated.status == "completed" && session.baseStatus != "completed" ->
                            "Completed ${item.title}"
                        revertedFromCompleted ->
                            "Watching · ${updated.watchedMinutes} / ${updated.runtimeMin} min"
                        revertToWatchlist ->
                            "Moved to Watchlist · 0 min"
                        startedFromWatchlist ->
                            "Moved to Watching · ${item.title}"
                        netDelta > 0 ->
                            "${updated.watchedMinutes} / ${updated.runtimeMin} min (+${netDelta}m)"
                        netDelta < 0 ->
                            "${updated.watchedMinutes} / ${updated.runtimeMin} min (${netDelta}m)"
                        else -> null
                    }
                    if (movieMessage != null) {
                        val isDone = updated.status == "completed" && session.baseStatus != "completed"
                        showToast(
                            message = movieMessage,
                            actionLabel = if (isDone) null else "Undo",
                            isUndo = !isDone && netDelta > 0,
                            accent = if (isDone) CompletedMint else FrostCyan,
                            coalescingKey = coalescingKey,
                            onAction = if (isDone) null else {
                                {
                                    pendingOptimisticProgress.remove(item.id)
                                    viewModelScope.launch {
                                        val reverted = repo.updateProgress(item.id, undoTarget)
                                        if (reverted != null && !reverted.isMovie) {
                                            com.example.ai.RecapQueueCoordinator.onWorkRolledBack(repo, reverted.workId, reverted.primaryProgress)
                                        }
                                    }
                                }
                            }
                        )
                    }
                } else {
                    val unit = if (item.mediaType == "manga") "Ch" else "Ep"
                    val isDone = updated.status == "completed" && session.baseStatus != "completed"
                    val startedFromWatchlist = session.baseStatus == "watchlist" && updated.status == "watching"
                    val message = when {
                        isDone -> "Completed ${item.title} · $unit ${updated.primaryProgress}"
                        revertedFromCompleted -> "Moved back to Watching · $unit ${updated.primaryProgress}"
                        revertToWatchlist -> "Moved to Watchlist · $unit 0"
                        startedFromWatchlist -> "Moved to Watching · ${item.title} · $unit ${updated.primaryProgress}"
                        netDelta > 1 -> "${item.title} · $unit ${updated.primaryProgress} (+$netDelta)"
                        netDelta == 1 -> "${item.title} · $unit ${updated.primaryProgress} (+1)"
                        netDelta < 0 -> "${item.title} · $unit ${updated.primaryProgress} ($netDelta)"
                        else -> null
                    }
                    if (message != null) {
                        showToast(
                            message = message,
                            actionLabel = if (isDone) null else "Undo",
                            isUndo = !isDone && netDelta != 0,
                            accent = if (isDone) CompletedMint else FrostCyan,
                            coalescingKey = coalescingKey,
                            onAction = if (isDone) null else {
                                {
                                    pendingOptimisticProgress.remove(item.id)
                                    viewModelScope.launch {
                                        val reverted = repo.updateProgress(item.id, undoTarget)
                                        if (reverted != null && !reverted.isMovie) {
                                            com.example.ai.RecapQueueCoordinator.onWorkRolledBack(repo, reverted.workId, reverted.primaryProgress)
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    fun stepVolume(item: VaultWorkView, delta: Int) {
        viewModelScope.launch { repo.incrementVolume(item.id, delta) }
    }

    fun openMiniPad(item: VaultWorkView) {
        if (isItemUnreleased(item)) {
            showToast(
                message = MediaTerminology.toastNotReleased(item.mediaType, isSeason = isSeasonEntry(item)),
                accent = WatchlistGold,
                coalescingKey = "unreleased_${item.id}"
            )
            return
        }
        val cap = airedCapFor(item)
        _miniPad.value = MiniPadTarget(
            itemId = item.id,
            title = item.title,
            currentValue = item.primaryProgress,
            maxValue = when {
                item.isMovie -> item.runtimeMin.takeIf { it > 0 }
                else -> cap
            },
            isMinutes = item.isMovie,
            isAiredLimit = cap != null && item.isOngoing,
            mediaType = item.mediaType,
            isOngoing = item.isOngoing
        )
    }

    fun dismissMiniPad() {
        _miniPad.value = null
    }

    fun confirmMiniPad(value: Int) {
        val target = _miniPad.value ?: return
        _miniPad.value = null
        val item = activeItems.value.firstOrNull { it.id == target.itemId } ?: return
        if (isItemUnreleased(item)) {
            applyItemProgress(item, 0, fromManualInput = true)
            if (value > 0) {
                showToast(
                    message = MediaTerminology.toastNotReleased(item.mediaType, isSeason = isSeasonEntry(item)),
                    accent = WatchlistGold,
                    coalescingKey = "unreleased_${item.id}"
                )
            }
            return
        }
        val cap = airedCapFor(item)
        if (!item.isMovie && TrackingEngine.requiresExtremeJumpConfirm(value, item.primaryProgress, cap)) {
            requestExtremeJumpConfirm(
                title = item.title,
                mediaType = item.mediaType,
                currentValue = item.primaryProgress,
                proposedValue = value,
                onConfirm = { applyItemProgress(item, value, fromManualInput = true) }
            )
            return
        }
        applyItemProgress(item, value, fromManualInput = true)
    }

    fun setItemStatus(itemId: String, status: String, holdReason: String = "") {
        pendingProgressWrites[itemId]?.cancel()
        pendingOptimisticProgress.remove(itemId)
        viewModelScope.launch {
            val targetItem = activeItems.value.firstOrNull { it.id == itemId }
            when (val outcome = repo.setStatus(itemId, status, holdReason)) {
                is StatusUpdateOutcome.BlockedUnreleased -> {
                    showToast(
                        MediaTerminology.toastNotReleased(
                            mediaType = outcome.mediaType,
                            isSeason = targetItem?.let(::isSeasonEntry) ?: false
                        ),
                        accent = WatchlistGold
                    )
                }
                is StatusUpdateOutcome.BlockedOngoing -> {
                    showToast(
                        MediaTerminology.toastOngoingCannotComplete(outcome.mediaType),
                        accent = WatchlistGold
                    )
                }
                is StatusUpdateOutcome.Updated -> {
                    val label = when {
                        outcome.status == "watching" -> MediaTerminology.activeStatusVerb(outcome.mediaType)
                        outcome.status == "watchlist" -> "Plan"
                        outcome.status == "completed" -> "Completed"
                        outcome.status == "onhold" -> "On Hold"
                        outcome.status == "dropped" -> "Dropped"
                        else -> outcome.status.replaceFirstChar { it.uppercase() }
                    }
                    if (outcome.status.equals("dropped", ignoreCase = true)) {
                        com.example.ai.RecapQueueCoordinator.onWorkDeletedOrDropped(repo, itemId)
                    } else if (outcome.status.equals("completed", ignoreCase = true) && targetItem?.isMovie == true) {
                        repo.getItemById(itemId)?.let { refreshed ->
                            com.example.ai.RecapQueueCoordinator.enqueueForUserProgress(
                                context = getApplication(),
                                repo = repo,
                                work = refreshed,
                                newWatchedCount = 1
                            )
                        }
                    }
                    showToast("Moved to $label", accent = FrostCyan)
                }
                StatusUpdateOutcome.NotFound -> Unit
            }
        }
    }

    fun togglePinItem(itemId: String) {
        viewModelScope.launch { repo.togglePin(itemId) }
    }

    fun deleteItemWithUndo(item: VaultWorkView) {
        pendingOptimisticProgress.remove(item.id)
        viewModelScope.launch {
            repo.softDelete(item.id)
            com.example.ai.RecapQueueCoordinator.onWorkDeletedOrDropped(repo, item.workId)
            showToast(
                "Moved ${item.title} to Trash",
                actionLabel = "Undo",
                isUndo = true,
                accent = DroppedSoftRed
            ) {
                viewModelScope.launch { repo.restoreFromTrash(item.id) }
            }
        }
    }

    fun restoreFromTrash(itemId: String) {
        viewModelScope.launch {
            repo.restoreFromTrash(itemId)
            showToast("Restored to Vault", accent = CompletedMint)
        }
    }

    fun deleteForever(itemId: String) {
        viewModelScope.launch {
            repo.deleteForever(itemId)
            showToast("Deleted permanently", accent = DroppedSoftRed)
        }
    }

    fun moveWatchlistItem(itemId: String, direction: Int) {
        viewModelScope.launch {
            val watchlist = activeItems.value
                .filter { it.status == "watchlist" }
                .sortedBy { it.sortOrder }
                .toMutableList()
            val idx = watchlist.indexOfFirst { it.id == itemId }
            val nextIdx = (idx + direction).coerceIn(0, watchlist.lastIndex)
            if (idx != -1 && nextIdx != idx) {
                val moved = watchlist.removeAt(idx)
                watchlist.add(nextIdx, moved)
                repo.updateWatchlistOrder(watchlist.map { it.id })
            }
        }
    }

    fun dismissReminderFor7Days(itemId: String) {
        val until = NovaTextUtils.utcNowMs() + StatusAutomationEngine.INACTIVITY_REMINDER_MS
        val next = _dismissedReminders.value.toMutableMap().apply { put(itemId, until) }
        _dismissedReminders.value = next
        viewModelScope.launch {
            val obj = JSONObject()
            next.forEach { (k, v) -> obj.put(k, v) }
            repo.setSetting(NovaRepository.KEY_REMINDER_DISMISSALS, obj.toString())
        }
    }

    // --- Universe Discovery & Search (Blueprint 3.4, 10.6) ---
    fun setUniverseCategory(category: String) {
        val normalized = category.lowercase(java.util.Locale.ROOT)
        val current = _universeState.value
        universeWaveJob?.cancel()
        _universeState.value = current.copy(
            selectedCategory = normalized,
            selectedSubFilter = null,
            currentPage = 1,
            sectionWave = 1,
            hasMoreSections = true,
            isLoadingMoreSections = false,
            tmdbAuthNotice = null
        )
        val hasFacetMode = current.searchQuery.trim().isNotEmpty() ||
            current.selectedGenre != null ||
            current.selectedYearFilter != null ||
            current.activeDiscoveryTag != null
        if (hasFacetMode) {
            reapplyUniverseSearchFilters()
            val trimmed = current.searchQuery.trim()
            if (trimmed.length >= 2) {
                val qKey = UniversalSearchEngine.cacheKeyFor(trimmed)
                val missingProvider = (UniversalSearchEngine.needsAniListAnime(category) && fetchedAnimeForQueryKey != qKey) ||
                    (UniversalSearchEngine.needsAniListManga(category) && fetchedMangaForQueryKey != qKey) ||
                    (UniversalSearchEngine.needsTmdb(category) && repo.tmdb.isConfigured && fetchedTmdbForQueryKey != qKey)
                if (missingProvider) {
                    launchUniverseSearchFetch(trimmed, category, forceRefresh = false)
                }
            }
        } else {
            loadUniverseDiscovery(category, resetPage = true)
        }
    }

    private fun interleaveLists(lists: List<List<UnifiedMediaSummary>>): List<UnifiedMediaSummary> {
        val nonEmpty = lists.filter { it.isNotEmpty() }
        if (nonEmpty.isEmpty()) return emptyList()
        val maxLen = nonEmpty.maxOf { it.size }
        val out = mutableListOf<UnifiedMediaSummary>()
        for (i in 0 until maxLen) {
            for (list in nonEmpty) {
                if (i < list.size) out.add(list[i])
            }
        }
        return out.distinctBy { "${it.source}:${it.providerId}" }
    }

    private fun enrichAndDedupe(items: List<UnifiedMediaSummary>): List<UnifiedMediaSummary> {
        return AniListClient.annotateMultiSeason(items.distinctBy { "${it.source}:${it.providerId}" })
    }

    fun setUniverseSubFilter(subFilterKey: String?) {
        val current = _universeState.value
        val next = if (current.selectedSubFilter == subFilterKey) null else subFilterKey
        _universeState.value = current.copy(selectedSubFilter = next)
    }

    private fun evictEphemeralUniverseCacheOnOffline() {
        universeDiscoveryJob?.cancel()
        universeColdWave2Job?.cancel()
        universeWaveJob?.cancel()
        bentoPaginationJob?.cancel()
        val current = _universeState.value
        val hasSnapshot = current.trending.isNotEmpty() || current.bentoItems.isNotEmpty()
        if (hasSnapshot) {
            // Preserve last valid daily snapshot during brief offline blips so Universal stays silky & populated
            _universeState.value = current.copy(
                isLoading = false,
                isLoadingMore = false,
                isLoadingMoreSections = false,
                isLoadingMoreBento = false,
                isOffline = true,
                offlineClearedNotice = false
            )
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val cat = current.selectedCategory.lowercase(java.util.Locale.ROOT)
            val fallback = repo.loadDailyFeedPage(
                category = cat,
                dayKey = com.example.domain.MediaTerminology.todayIsoDate(),
                page = 1,
                allowStaleFallback = true
            )
            if (fallback != null && fallback.items.isNotEmpty()) {
                _universeState.value = _universeState.value.copy(
                    trending = fallback.items.take(24),
                    bentoItems = fallback.items,
                    bentoPage = 1,
                    hasMoreBento = false,
                    dailyCacheDayKey = fallback.dayKey,
                    isLoading = false,
                    isLoadingMore = false,
                    isLoadingMoreSections = false,
                    isLoadingMoreBento = false,
                    isOffline = true,
                    offlineClearedNotice = false
                )
            } else {
                _universeState.value = _universeState.value.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    isLoadingMoreSections = false,
                    isLoadingMoreBento = false,
                    isOffline = true,
                    offlineClearedNotice = true
                )
            }
        }
    }

    /**
     * Cache-first loader invoked automatically when entering the Universe tab.
     * Immediately renders any valid cached daily snapshot (zero skeleton flash),
     * refreshes in the background if empty or stale, and preserves Home cold-start deferral.
     */
    fun ensureUniverseLoaded() {
        val current = _universeState.value
        val activeCat = current.selectedCategory.lowercase(java.util.Locale.ROOT)
        val todayKey = com.example.domain.MediaTerminology.todayIsoDate()
        val hasLoadedContent = current.trending.isNotEmpty() || current.bentoItems.isNotEmpty()
        val isFreshToday = current.dailyCacheDayKey == todayKey && hasLoadedContent
        if (isFreshToday && !current.isLoading) return
        if (universeDiscoveryJob?.isActive == true) return
        loadUniverseDiscovery(activeCat, resetPage = true)
    }

    fun loadUniverseDiscovery(category: String, resetPage: Boolean, forceRefresh: Boolean = false) {
        val normalizedCategory = category.lowercase(java.util.Locale.ROOT)
        val nowMs = NovaTextUtils.utcNowMs()
        val todayKey = com.example.domain.MediaTerminology.todayIsoDate(nowMs)
        val tmdbReady = repo.tmdb.isConfigured
        val categoryExpectsTmdb = normalizedCategory in setOf("all", "movies", "series", "kdrama")

        if (!com.example.platform.ConnectivityObserver.isCurrentlyOnline(getApplication())) {
            evictEphemeralUniverseCacheOnOffline()
            return
        }

        // Daily session cache fast-path: refresh automatically once per calendar day (or on forceRefresh)
        if (resetPage && !forceRefresh) {
            val cached = universeSessionCache[normalizedCategory]
            val cachedDayKey = cached?.let { com.example.domain.MediaTerminology.todayIsoDate(it.fetchedAtMs) }
            val staleBecauseMissingTmdb = categoryExpectsTmdb && tmdbReady && (
                cached?.tmdbAuthNotice != null || cached?.trending?.none { it.source == "tmdb" } == true
                )
            if (cached != null && !staleBecauseMissingTmdb && cachedDayKey == todayKey && (nowMs - cached.fetchedAtMs) < universeCacheTtlMs && cached.trending.isNotEmpty()) {
                val heroPool = com.example.domain.UniverseDiscoveryFeedEngine.buildHeroPool(
                    primary = cached.trending,
                    overflow = cached.sections.flatMap { it.items }
                )
                _universeState.value = _universeState.value.copy(
                    selectedCategory = normalizedCategory,
                    trending = heroPool,
                    upcoming = cached.upcoming,
                    sections = cached.sections,
                    bentoItems = cached.trending,
                    bentoPage = 1,
                    hasMoreBento = true,
                    isLoadingMoreBento = false,
                    dailyCacheDayKey = todayKey,
                    isLoading = false,
                    isLoadingMore = false,
                    isLoadingMoreSections = false,
                    isOffline = false,
                    offlineClearedNotice = false,
                    currentPage = 1,
                    sectionWave = cached.sectionWave,
                    hasMoreSections = cached.hasMoreSections,
                    tmdbConfigured = tmdbReady,
                    tmdbAuthNotice = cached.tmdbAuthNotice
                )
                return
            }
        }

        val page = if (resetPage) 1 else _universeState.value.currentPage + 1
        val seq = universeDiscoverySeq.incrementAndGet()
        if (!resetPage) {
            _universeState.value = _universeState.value.copy(
                isLoadingMore = true,
                tmdbConfigured = tmdbReady
            )
        } else {
            _universeState.value = _universeState.value.copy(
                selectedCategory = normalizedCategory,
                tmdbConfigured = tmdbReady
            )
        }
        universeDiscoveryJob?.cancel()
        if (resetPage) universeColdWave2Job?.cancel()
        universeDiscoveryJob = viewModelScope.launch {
            try {
            val todayKey = com.example.domain.MediaTerminology.todayIsoDate()
            // Persistent daily Room cache fast-path BEFORE showing skeleton (0 flash & 0 network on restart!)
            if (resetPage && !forceRefresh) {
                val diskPage = withContext(Dispatchers.IO) {
                    repo.loadDailyFeedPage(normalizedCategory, todayKey, page = 1, allowStaleFallback = false)
                }
                if (universeDiscoverySeq.get() != seq) return@launch
                val diskValid = diskPage != null && diskPage.items.isNotEmpty() &&
                    !(categoryExpectsTmdb && tmdbReady && diskPage.items.none { it.source == "tmdb" })
                if (diskValid && diskPage != null) {
                    val pure = com.example.domain.UniverseDiscoveryFeedEngine.strictlyFilterForCategory(normalizedCategory, diskPage.items)
                    val heroPool = com.example.domain.UniverseDiscoveryFeedEngine.buildHeroPool(pure)
                    val (sectionsRestored, upcomingRestored) = withContext(Dispatchers.IO) {
                        val metaRaw = repo.getSetting("universe_secs_meta_${normalizedCategory}_$todayKey", "")
                        val restoredSecs = mutableListOf<UnifiedSection>()
                        if (metaRaw.isNotBlank()) {
                            runCatching {
                                val arr = org.json.JSONArray(metaRaw)
                                for (i in 0 until arr.length()) {
                                    val obj = arr.optJSONObject(i) ?: continue
                                    val secId = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                                    val secTitle = obj.optString("title").ifBlank { "Trending Today" }
                                    val secMeta = obj.optString("meta")
                                    val secItems = com.example.domain.UniverseDiscoveryFeedEngine.strictlyFilterForCategory(
                                        normalizedCategory,
                                        repo.loadCachedSummaries("universe_sec_$secId")
                                    )
                                    if (secItems.isNotEmpty()) {
                                        restoredSecs.add(UnifiedSection(secId, secTitle, secMeta, secItems))
                                    }
                                }
                            }
                        }
                        val upItems = com.example.domain.UniverseDiscoveryFeedEngine.strictlyFilterForCategory(
                            normalizedCategory,
                            repo.loadCachedSummaries("universe_${normalizedCategory}_up")
                        )
                        val finalSecs = restoredSecs.ifEmpty {
                            listOf(
                                UnifiedSection("${normalizedCategory}_daily_trending", "Trending Today", "Refreshed daily · $todayKey", pure.take(20))
                            )
                        }
                        finalSecs to upItems
                    }
                    val wave2Complete = if (normalizedCategory == "all") {
                        val flag = withContext(Dispatchers.IO) {
                            repo.getSetting("universe_secs_complete_all_$todayKey", "") == "true"
                        }
                        val hasAllDeepRails = sectionsRestored.any { it.id == "all_action_thriller" } &&
                            sectionsRestored.any { it.id == "all_scifi_fantasy" } &&
                            sectionsRestored.any { it.id == "all_top_worldwide" }
                        flag && hasAllDeepRails
                    } else true
                    if (universeDiscoverySeq.get() != seq) return@launch
                    universeSessionCache[normalizedCategory] = CachedUniverseTab(
                        fetchedAtMs = diskPage.fetchedAtMs,
                        trending = pure,
                        upcoming = upcomingRestored,
                        sections = sectionsRestored,
                        tmdbAuthNotice = null,
                        sectionWave = 1,
                        hasMoreSections = true
                    )
                    _universeState.value = _universeState.value.copy(
                        selectedCategory = normalizedCategory,
                        trending = heroPool,
                        upcoming = upcomingRestored,
                        bentoItems = pure,
                        bentoPage = 1,
                        hasMoreBento = diskPage.hasMore,
                        isLoadingMoreBento = false,
                        dailyCacheDayKey = todayKey,
                        sections = sectionsRestored,
                        isLoading = false,
                        isLoadingMore = false,
                        isLoadingMoreSections = false,
                        isOffline = false,
                        offlineClearedNotice = false,
                        currentPage = 1,
                        tmdbConfigured = tmdbReady,
                        tmdbAuthNotice = null
                    )
                    if (normalizedCategory == "all" && !wave2Complete) {
                        val mangaSeed = pure.filter { it.mediaType == "manga" || it.mediaType == "manhwa" || it.mediaType == "novel" }
                        scheduleAllTabWave2(
                            seq = seq,
                            todaySaveKey = todayKey,
                            width = tierConfig.value.posterCardWidth,
                            tmdbReady = tmdbReady,
                            mangaTrendSeed = mangaSeed
                        )
                    }
                    return@launch
                }
            }
            if (resetPage && universeDiscoverySeq.get() == seq) {
                val stalePreview = if (!forceRefresh) {
                    withContext(Dispatchers.IO) {
                        repo.loadDailyFeedPage(normalizedCategory, todayKey, page = 1, allowStaleFallback = true)
                    }
                } else null
                if (universeDiscoverySeq.get() != seq) return@launch
                if (stalePreview != null && stalePreview.items.isNotEmpty()) {
                    val pureStale = com.example.domain.UniverseDiscoveryFeedEngine.strictlyFilterForCategory(normalizedCategory, stalePreview.items)
                    if (pureStale.isNotEmpty()) {
                        _universeState.value = _universeState.value.copy(
                            selectedCategory = normalizedCategory,
                            trending = com.example.domain.UniverseDiscoveryFeedEngine.buildHeroPool(pureStale),
                            bentoItems = pureStale,
                            sections = listOf(
                                UnifiedSection("${normalizedCategory}_daily_trending", "Trending Today", "Refreshing…", pureStale.take(20))
                            ),
                            isLoading = false,
                            isOffline = false,
                            offlineClearedNotice = false
                        )
                    } else {
                        _universeState.value = _universeState.value.copy(isLoading = true)
                    }
                } else {
                    _universeState.value = _universeState.value.copy(isLoading = true)
                }
            }
            val width = tierConfig.value.posterCardWidth
            val results = mutableListOf<UnifiedMediaSummary>()
            var upcomingList = if (resetPage) emptyList() else _universeState.value.upcoming
            val newSections = mutableListOf<UnifiedSection>()
            var anySuccess = false
            var anyTmdbSuccess = false
            var sawNetworkFail = false
            var sawTmdbError = false
            var authNotice: String? = if (!tmdbReady && categoryExpectsTmdb) {
                "TMDB_API_KEY is missing or placeholder. Add your key in Secrets for live Movies, Series, and K-Dramas."
            } else null

            if (!tmdbReady && categoryExpectsTmdb) {
                Log.e("NOVA_TMDB", "TMDB disabled on category='$category' — TMDB_API_KEY missing/placeholder.")
            }

            fun trackTmdbResult(res: ProviderResult<List<UnifiedMediaSummary>>): List<UnifiedMediaSummary> {
                return when (res) {
                    is ProviderResult.Success -> {
                        if (res.data.isNotEmpty()) {
                            anySuccess = true
                            anyTmdbSuccess = true
                        }
                        res.data
                    }
                    is ProviderResult.Error -> {
                        sawTmdbError = true
                        Log.e("NOVA_TMDB", "TMDB fetch failed on '$category' [${res.category} / HTTP ${res.code}]: ${res.message}")
                        when (res.category) {
                            "network" -> {
                                sawNetworkFail = true
                                if (authNotice == null) authNotice = "Could not reach TMDB (${res.message}). Check connection or retry."
                            }
                            "auth" -> authNotice = res.message
                            else -> if (authNotice == null) authNotice = "TMDB temporarily unavailable: ${res.message}"
                        }
                        emptyList()
                    }
                }
            }

            fun trackAniResult(res: ProviderResult<List<UnifiedMediaSummary>>): List<UnifiedMediaSummary> {
                return when (res) {
                    is ProviderResult.Success -> {
                        if (res.data.isNotEmpty()) anySuccess = true
                        res.data
                    }
                    is ProviderResult.Error -> {
                        Log.w("NOVA_ANILIST", "AniList fetch failed on '$category' [${res.category} / HTTP ${res.code}]: ${res.message}")
                        if (res.category == "network") sawNetworkFail = true
                        emptyList()
                    }
                }
            }

            coroutineScope {
                when (normalizedCategory) {
                    "kdrama" -> {
                        // Strict 100% Korean Live-Action Dramas ONLY (zero anime, zero non-KR TV)
                        val popDef = if (tmdbReady) async { repo.tmdb.fetchKoreanDramas(page = page, posterWidth = width, sortBy = "popularity.desc") } else null
                        if (resetPage) {
                            val airingDef = if (tmdbReady) async { repo.tmdb.fetchKoreanDramas(page = 1, posterWidth = width, sortBy = "popularity.desc", airingOnly = true) } else null
                            val romanceDef = if (tmdbReady) async { repo.tmdb.fetchKoreanDramas(page = 1, posterWidth = width, withGenres = "10749|18") } else null
                            val thrillerDef = if (tmdbReady) async { repo.tmdb.fetchKoreanDramas(page = 1, posterWidth = width, withGenres = "53|9648|80") } else null
                            val fantasyDef = if (tmdbReady) async { repo.tmdb.fetchKoreanDramas(page = 1, posterWidth = width, withGenres = "10765") } else null
                            val topDef = if (tmdbReady) async { repo.tmdb.fetchKoreanDramas(page = 1, posterWidth = width, sortBy = "vote_average.desc") } else null

                            fun pureKd(list: List<UnifiedMediaSummary>) =
                                com.example.domain.UniverseDiscoveryFeedEngine.strictlyFilterForCategory("kdrama", UniverseMixer.dedupe(list))

                            val popularKd = pureKd(popDef?.let { trackTmdbResult(it.await()) }.orEmpty()).take(20)
                            val airingKd = pureKd(airingDef?.let { trackTmdbResult(it.await()) }.orEmpty()).take(20)
                            val romanceKd = pureKd(romanceDef?.let { trackTmdbResult(it.await()) }.orEmpty()).take(20)
                            val thrillerKd = pureKd(thrillerDef?.let { trackTmdbResult(it.await()) }.orEmpty()).take(20)
                            val fantasyKd = pureKd(fantasyDef?.let { trackTmdbResult(it.await()) }.orEmpty()).take(20)
                            val topKd = pureKd(topDef?.let { trackTmdbResult(it.await()) }.orEmpty()).take(20)

                            val heroLoop = UniverseMixer.dedupe(popularKd + airingKd + topKd).take(24)
                            results.addAll(heroLoop)
                            upcomingList = airingKd

                            if (popularKd.isNotEmpty()) newSections.add(UnifiedSection("kdrama_trending", "Trending K-Dramas", "Pure Korean series", popularKd))
                            if (airingKd.isNotEmpty()) newSections.add(UnifiedSection("kdrama_airing", "On Air Right Now", "Currently airing", airingKd))
                            if (romanceKd.isNotEmpty()) newSections.add(UnifiedSection("kdrama_romance", "Romance & Drama", "Heartfelt Korean stories", romanceKd))
                            if (thrillerKd.isNotEmpty()) newSections.add(UnifiedSection("kdrama_thriller", "Thriller & Mystery", "High-stakes twists", thrillerKd))
                            if (fantasyKd.isNotEmpty()) newSections.add(UnifiedSection("kdrama_fantasy", "Fantasy & Sci-Fi", "Otherworldly K-Dramas", fantasyKd))
                            if (topKd.isNotEmpty()) newSections.add(UnifiedSection("kdrama_top", "Top Rated K-Dramas", "Highest acclaim", topKd))
                        } else {
                            val more = com.example.domain.UniverseDiscoveryFeedEngine.strictlyFilterForCategory(
                                "kdrama",
                                popDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            )
                            results.addAll(more)
                        }
                    }

                    "anime" -> {
                        // Strict 100% Anime Only (zero live-action movies or TV series)
                        val trendingDef = async { repo.aniList.fetchDiscovery("ANIME", "TRENDING_DESC", page = page, perPage = 24) }
                        if (resetPage) {
                            val airingDef = async { repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", status = "RELEASING", formats = listOf("TV", "TV_SHORT", "ONA"), page = 1, perPage = 24) }
                            val upDef = async { repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", status = "NOT_YET_RELEASED", page = 1, perPage = 20) }
                            val moviesDef = async { repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", formats = listOf("MOVIE"), page = 1, perPage = 22) }
                            val actionDef = async { repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", genres = listOf("Action"), page = 1, perPage = 22) }
                            val topDef = async { repo.aniList.fetchDiscovery("ANIME", "SCORE_DESC", formats = listOf("TV", "TV_SHORT", "ONA", "MOVIE"), page = 1, perPage = 24) }

                            val trendingAnime = enrichAndDedupe(UniverseMixer.strictlyAnime(trackAniResult(trendingDef.await()), 20))
                            val airingNow = enrichAndDedupe(UniverseMixer.strictlyAnime(trackAniResult(airingDef.await()), 20))
                            val upcomingAnime = enrichAndDedupe(UniverseMixer.strictlyAnime(trackAniResult(upDef.await()), 18))
                            val animeMovies = enrichAndDedupe(UniverseMixer.strictlyAnime(trackAniResult(moviesDef.await()), 20))
                            val actionShonen = enrichAndDedupe(UniverseMixer.strictlyAnime(trackAniResult(actionDef.await()), 20))
                            val topClassics = enrichAndDedupe(UniverseMixer.strictlyAnime(trackAniResult(topDef.await()), 20))

                            val heroLoop = UniverseMixer.dedupe(trendingAnime + airingNow + topClassics).take(24)
                            results.addAll(heroLoop)
                            upcomingList = upcomingAnime

                            if (trendingAnime.isNotEmpty()) newSections.add(UnifiedSection("anime_trending", "Trending Anime", "${trendingAnime.size} titles", trendingAnime))
                            if (airingNow.isNotEmpty()) newSections.add(UnifiedSection("anime_airing", "Airing This Season", "Releasing now", airingNow))
                            if (upcomingAnime.isNotEmpty()) newSections.add(UnifiedSection("anime_upcoming", "Upcoming Anime", "Next drops", upcomingAnime))
                            if (animeMovies.isNotEmpty()) newSections.add(UnifiedSection("anime_movies", "Anime Movies", "Feature films", animeMovies))
                            if (actionShonen.isNotEmpty()) newSections.add(UnifiedSection("anime_action", "Action & Shonen", "High-energy picks", actionShonen))
                            if (topClassics.isNotEmpty()) newSections.add(UnifiedSection("anime_top", "Top Rated Classics", "All-time best", topClassics))
                        } else {
                            results.addAll(UniverseMixer.strictlyAnime(trackAniResult(trendingDef.await()), 24))
                        }
                    }

                    "manga" -> {
                        // Strict 100% Manga Only
                        val trendingDef = async { repo.aniList.fetchDiscovery("MANGA", "TRENDING_DESC", page = page, perPage = 24) }
                        if (resetPage) {
                            val ongoingDef = async { repo.aniList.fetchDiscovery("MANGA", "POPULARITY_DESC", status = "RELEASING", page = 1, perPage = 22) }
                            val actionDarkDef = async { repo.aniList.fetchDiscovery("MANGA", "POPULARITY_DESC", genres = listOf("Action", "Supernatural"), page = 1, perPage = 22) }
                            val topDef = async { repo.aniList.fetchDiscovery("MANGA", "SCORE_DESC", page = 1, perPage = 24) }

                            val trendingManga = UniverseMixer.strictlyManga(trackAniResult(trendingDef.await()), 20)
                            val popularOngoing = UniverseMixer.strictlyManga(trackAniResult(ongoingDef.await()), 20)
                            val actionDark = UniverseMixer.strictlyManga(trackAniResult(actionDarkDef.await()), 20)
                            val topManga = UniverseMixer.strictlyManga(trackAniResult(topDef.await()), 20)

                            val heroLoop = UniverseMixer.dedupe(trendingManga + topManga).take(24)
                            results.addAll(heroLoop)
                            upcomingList = popularOngoing

                            if (trendingManga.isNotEmpty()) newSections.add(UnifiedSection("manga_trending", "Trending Manga", "${trendingManga.size} titles", trendingManga))
                            if (popularOngoing.isNotEmpty()) newSections.add(UnifiedSection("manga_ongoing", "Popular Ongoing", "Publishing now", popularOngoing))
                            if (actionDark.isNotEmpty()) newSections.add(UnifiedSection("manga_action_dark", "Action & Dark Fantasy", "Fan favorites", actionDark))
                            if (topManga.isNotEmpty()) newSections.add(UnifiedSection("manga_top", "Top Rated Manga", "Critically acclaimed", topManga))
                        } else {
                            results.addAll(UniverseMixer.strictlyManga(trackAniResult(trendingDef.await()), 24))
                        }
                    }

                    "movies" -> {
                        // Strict 70% Live-Action / Global Movies (TMDB) + 30% Anime Movies
                        val tmdbTrendDef = if (tmdbReady) async { repo.tmdb.fetchTrending("movie", width, page = page, excludeJpAnimation = true) } else null
                        val aniMoviesDef = async { repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", formats = listOf("MOVIE"), page = page, perPage = 20) }
                        if (resetPage) {
                            val tmdbUpcomingDef = if (tmdbReady) async { repo.tmdb.fetchUpcomingMovies(page = 1, posterWidth = width) } else null
                            val tmdbAnticipatedDef = if (tmdbReady) async { repo.tmdb.fetchAnticipatedMovies(page = 1, posterWidth = width) } else null
                            val tmdbActionDef = if (tmdbReady) async { repo.tmdb.fetchDiscoverMovies(sortBy = "popularity.desc", withGenres = "28|12", page = 1, posterWidth = width, excludeJpAnimation = true) } else null
                            val tmdbSciFiDef = if (tmdbReady) async { repo.tmdb.fetchDiscoverMovies(sortBy = "popularity.desc", withGenres = "878|53", page = 1, posterWidth = width, excludeJpAnimation = true) } else null
                            val tmdbTopDef = if (tmdbReady) async { repo.tmdb.fetchTopRatedMovies(page = 1, posterWidth = width) } else null
                            val tmdbAnimeMoviesDef = if (tmdbReady) async { repo.tmdb.fetchAnimeMovies(page = 1, posterWidth = width) } else null

                            val aniUpMovieDef = async { repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", status = "NOT_YET_RELEASED", formats = listOf("MOVIE"), page = 1, perPage = 16) }
                            val aniActionMovieDef = async { repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", formats = listOf("MOVIE"), genres = listOf("Action"), page = 1, perPage = 16) }
                            val aniSciFiMovieDef = async { repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", formats = listOf("MOVIE"), genres = listOf("Sci-Fi", "Thriller"), page = 1, perPage = 16) }
                            val aniTopMovieDef = async { repo.aniList.fetchDiscovery("ANIME", "SCORE_DESC", formats = listOf("MOVIE"), page = 1, perPage = 16) }

                            val tmdbTrend = tmdbTrendDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val tmdbUpcoming = tmdbUpcomingDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val tmdbAnticipated = tmdbAnticipatedDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val tmdbAction = tmdbActionDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val tmdbSciFi = tmdbSciFiDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val tmdbTop = tmdbTopDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val tmdbAnimeMovies = tmdbAnimeMoviesDef?.let { trackTmdbResult(it.await()) }.orEmpty()

                            val aniMovies = trackAniResult(aniMoviesDef.await()).map { it.copy(mediaType = "movie") }
                            val aniUpcoming = trackAniResult(aniUpMovieDef.await()).map { it.copy(mediaType = "movie") }
                            val aniAction = trackAniResult(aniActionMovieDef.await()).map { it.copy(mediaType = "movie") }
                            val aniSciFi = trackAniResult(aniSciFiMovieDef.await()).map { it.copy(mediaType = "movie") }
                            val aniTop = trackAniResult(aniTopMovieDef.await()).map { it.copy(mediaType = "movie") }

                            val animeMoviesAll = UniverseMixer.dedupe(aniMovies + tmdbAnimeMovies).take(20)
                            val trendingRow = UniverseMixer.mixMoviesTab(tmdbTrend, animeMoviesAll, targetCount = 20)
                            val upcomingLive = UniverseMixer.dedupe(tmdbAnticipated + tmdbUpcoming)
                            val upcomingRow = UniverseMixer.mixMoviesTab(upcomingLive, aniUpcoming, targetCount = 20)
                            val actionRow = UniverseMixer.mixMoviesTab(tmdbAction, aniAction, targetCount = 20)
                            val sciFiRow = UniverseMixer.mixMoviesTab(tmdbSciFi, aniSciFi, targetCount = 20)
                            val topRow = UniverseMixer.mixMoviesTab(tmdbTop, aniTop, targetCount = 20)

                            results.addAll(trendingRow)
                            upcomingList = upcomingRow

                            if (trendingRow.isNotEmpty()) newSections.add(UnifiedSection("movies_trending", "Trending Movies", "Live-Action & Anime", trendingRow))
                            if (upcomingRow.isNotEmpty()) newSections.add(UnifiedSection("movies_upcoming", "Upcoming Movies", "Coming soon", upcomingRow))
                            if (actionRow.isNotEmpty()) newSections.add(UnifiedSection("movies_action", "Action & Blockbusters", "Big-screen hits", actionRow))
                            if (animeMoviesAll.isNotEmpty()) newSections.add(UnifiedSection("movies_anime", "Anime Movies", "Feature films", animeMoviesAll))
                            if (sciFiRow.isNotEmpty()) newSections.add(UnifiedSection("movies_scifi", "Sci-Fi & Thriller", "Edge of your seat", sciFiRow))
                            if (topRow.isNotEmpty()) newSections.add(UnifiedSection("movies_top", "Top Rated Cinema", "Acclaimed films", topRow))
                        } else {
                            val tmdbMore = tmdbTrendDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val aniMore = trackAniResult(aniMoviesDef.await()).map { it.copy(mediaType = "movie") }
                            results.addAll(UniverseMixer.mixMoviesTab(tmdbMore, aniMore, targetCount = 20))
                        }
                    }

                    "series" -> {
                        // Strict 60% Live-Action TV & K-Dramas (TMDB) + 40% Anime Series
                        val tmdbTvDef = if (tmdbReady) async { repo.tmdb.fetchTrending("tv", width, page = page, excludeJpAnimation = true) } else null
                        val aniSeriesDef = async { repo.aniList.fetchDiscovery("ANIME", "TRENDING_DESC", formats = listOf("TV", "TV_SHORT", "ONA"), page = page, perPage = 22) }
                        if (resetPage) {
                            val tmdbBingeDef = if (tmdbReady) async { repo.tmdb.fetchDiscoverTv(sortBy = "popularity.desc", page = 1, posterWidth = width, excludeJpAnimation = true) } else null
                            val tmdbKdramaDef = if (tmdbReady) async { repo.tmdb.fetchKoreanDramas(page = 1, posterWidth = width) } else null
                            val tmdbSciFiMysDef = if (tmdbReady) async { repo.tmdb.fetchDiscoverTv(sortBy = "popularity.desc", withGenres = "10765|9648", page = 1, posterWidth = width, excludeJpAnimation = true) } else null
                            val tmdbTopTvDef = if (tmdbReady) async { repo.tmdb.fetchTopRatedTv(page = 1, posterWidth = width) } else null

                            val aniPopularDef = async { repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", formats = listOf("TV", "TV_SHORT", "ONA"), page = 1, perPage = 22) }
                            val aniSciFiMysDef = async { repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", formats = listOf("TV", "TV_SHORT", "ONA"), genres = listOf("Sci-Fi", "Mystery"), page = 1, perPage = 18) }
                            val aniTopTvDef = async { repo.aniList.fetchDiscovery("ANIME", "SCORE_DESC", formats = listOf("TV", "TV_SHORT", "ONA"), page = 1, perPage = 20) }

                            val tmdbTrend = tmdbTvDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val tmdbBinge = tmdbBingeDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val kdramas = tmdbKdramaDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val tmdbSciFiMys = tmdbSciFiMysDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val tmdbTopTv = tmdbTopTvDef?.let { trackTmdbResult(it.await()) }.orEmpty()

                            val aniTrend = enrichAndDedupe(UniverseMixer.strictlyAnime(trackAniResult(aniSeriesDef.await()), 22))
                            val aniPopular = enrichAndDedupe(UniverseMixer.strictlyAnime(trackAniResult(aniPopularDef.await()), 22))
                            val aniSciFiMys = enrichAndDedupe(UniverseMixer.strictlyAnime(trackAniResult(aniSciFiMysDef.await()), 18))
                            val aniTopTv = enrichAndDedupe(UniverseMixer.strictlyAnime(trackAniResult(aniTopTvDef.await()), 20))

                            val liveTrendingPool = UniverseMixer.dedupe(tmdbTrend + kdramas.take(6))
                            val trendingRow = UniverseMixer.mixSeriesTab(liveTrendingPool, aniTrend, targetCount = 20)
                            val bingeLivePool = UniverseMixer.dedupe(tmdbBinge + kdramas)
                            val bingeRow = UniverseMixer.mixSeriesTab(bingeLivePool, aniPopular, targetCount = 20)
                            val kdramaRow = UniverseMixer.dedupe(kdramas).take(20)
                            val animePicksRow = UniverseMixer.dedupe(aniTrend + aniPopular).take(20)
                            val sciFiMysRow = UniverseMixer.mixSeriesTab(tmdbSciFiMys, aniSciFiMys, targetCount = 20)
                            val topSeriesRow = UniverseMixer.mixSeriesTab(tmdbTopTv, aniTopTv, targetCount = 20)

                            results.addAll(trendingRow)
                            upcomingList = aniTrend.filter { it.airingStatus == "airing" || it.airingStatus == "upcoming" }.take(16)

                            if (trendingRow.isNotEmpty()) newSections.add(UnifiedSection("series_trending", "Trending Series", "TV, K-Dramas & Anime", trendingRow))
                            if (bingeRow.isNotEmpty()) newSections.add(UnifiedSection("series_binge", "Popular Binge-Worthy Shows", "Must-watch seasons", bingeRow))
                            if (kdramaRow.isNotEmpty()) newSections.add(UnifiedSection("series_kdramas", "K-Dramas", "Trending Korean series", kdramaRow))
                            if (animePicksRow.isNotEmpty()) newSections.add(UnifiedSection("series_anime_picks", "Anime Series Picks", "Top anime shows", animePicksRow))
                            if (sciFiMysRow.isNotEmpty()) newSections.add(UnifiedSection("series_scifi_mystery", "Sci-Fi & Mystery", "Mind-bending TV", sciFiMysRow))
                            if (topSeriesRow.isNotEmpty()) newSections.add(UnifiedSection("series_top", "Top Rated Series", "Critically acclaimed", topSeriesRow))
                        } else {
                            val tmdbMore = tmdbTvDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val aniMore = enrichAndDedupe(UniverseMixer.strictlyAnime(trackAniResult(aniSeriesDef.await()), 20))
                            results.addAll(UniverseMixer.mixSeriesTab(tmdbMore, aniMore, targetCount = 20))
                        }
                    }

                    else -> {
                        // "all" cold-open Wave 1 (above-the-fold): 5 TMDB + 3 AniList = 8 calls
                        // (down from 11 TMDB + 7 AniList = 18 calls upfront).
                        val tmdbMovieDef = if (tmdbReady) async { repo.tmdb.fetchTrending("movie", width, page = page, excludeJpAnimation = true) } else null
                        val tmdbTvDef = if (tmdbReady) async { repo.tmdb.fetchTrending("tv", width, page = page, excludeJpAnimation = true) } else null
                        val aniAnimeDef = async { repo.aniList.fetchDiscovery("ANIME", "TRENDING_DESC", page = page, perPage = 22) }
                        val aniMangaDef = async { repo.aniList.fetchDiscovery("MANGA", "TRENDING_DESC", page = page, perPage = 16) }

                        if (resetPage) {
                            val tmdbAnticipatedDef = if (tmdbReady) async { repo.tmdb.fetchAnticipatedMovies(page = 1, posterWidth = width) } else null
                            val tmdbUpcomingTvDef = if (tmdbReady) async { repo.tmdb.fetchUpcomingTv(page = 1, posterWidth = width) } else null
                            val tmdbKdramaDef = if (tmdbReady) async { repo.tmdb.fetchKoreanDramas(page = 1, posterWidth = width) } else null
                            val aniUpDef = async { repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", status = "NOT_YET_RELEASED", page = 1, perPage = 16) }

                            val movieTrend = tmdbMovieDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val tvTrend = tmdbTvDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val kdramas = tmdbKdramaDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val anticipatedMovies = tmdbAnticipatedDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val upcomingTv = tmdbUpcomingTvDef?.let { trackTmdbResult(it.await()) }.orEmpty()

                            val animeTrend = enrichAndDedupe(UniverseMixer.strictlyAnime(trackAniResult(aniAnimeDef.await()), 20))
                            val mangaTrend = UniverseMixer.strictlyManga(trackAniResult(aniMangaDef.await()), 14)
                            val animeUp = enrichAndDedupe(UniverseMixer.strictlyAnime(trackAniResult(aniUpDef.await()), 16))

                            val seriesMixPool = UniverseMixer.dedupe(tvTrend + kdramas.take(6))
                            val trendingRow = UniverseMixer.mixAllTab(movieTrend, seriesMixPool, animeTrend, mangaTrend, targetCount = 20)
                            val upcomingRow = UniverseMixer.mixByWeights(
                                buckets = listOf(
                                    UniverseMixer.WeightedBucket("up_movies", 40, anticipatedMovies),
                                    UniverseMixer.WeightedBucket("up_series", 30, upcomingTv),
                                    UniverseMixer.WeightedBucket("up_anime", 30, animeUp)
                                ),
                                targetCount = 20
                            )

                            results.addAll(trendingRow)
                            upcomingList = upcomingRow

                            if (trendingRow.isNotEmpty()) newSections.add(UnifiedSection("all_trending_now", "Trending Now", "Movies · Series · Anime · Manga", trendingRow))
                            if (upcomingRow.isNotEmpty()) newSections.add(UnifiedSection("all_upcoming_hype", "Upcoming Hype", "Most anticipated", upcomingRow))
                        } else {
                            val movieMore = tmdbMovieDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val tvMore = tmdbTvDef?.let { trackTmdbResult(it.await()) }.orEmpty()
                            val animeMore = enrichAndDedupe(UniverseMixer.strictlyAnime(trackAniResult(aniAnimeDef.await()), 18))
                            val mangaMore = UniverseMixer.strictlyManga(trackAniResult(aniMangaDef.await()), 12)
                            results.addAll(UniverseMixer.mixAllTab(movieMore, tvMore, animeMore, mangaMore, targetCount = 20))
                        }
                    }
                }
            }

            if (categoryExpectsTmdb && tmdbReady && !anyTmdbSuccess && sawTmdbError) {
                launch(Dispatchers.IO) {
                    repo.logSystemHealth(
                        category = "sync",
                        title = "TMDB Feed Notice",
                        humanText = authNotice ?: "TMDB returned no items for '$normalizedCategory'. Check TMDB_API_KEY and network connection.",
                        rawDetails = "category=$normalizedCategory, tmdbReady=$tmdbReady"
                    )
                }
            }

            if (universeDiscoverySeq.get() != seq) return@launch

            val rawMerged = if (resetPage) {
                UniverseMixer.dedupe(enrichAndDedupe(results))
            } else {
                UniverseMixer.dedupe(enrichAndDedupe(_universeState.value.trending + results))
            }
            val merged = com.example.domain.UniverseDiscoveryFeedEngine.strictlyFilterForCategory(normalizedCategory, rawMerged)
            val finalSections = if (resetPage) {
                newSections.mapNotNull { sec ->
                    val pure = com.example.domain.UniverseDiscoveryFeedEngine.strictlyFilterForCategory(normalizedCategory, sec.items)
                    if (pure.isNotEmpty()) sec.copy(items = pure) else null
                }
            } else {
                _universeState.value.sections
            }

            // Build ~40-50 unique poster-prioritized items for the infinite Hero Carousel using already-fetched data
            val heroPool = com.example.domain.UniverseDiscoveryFeedEngine.buildHeroPool(
                primary = merged,
                overflow = finalSections.flatMap { it.items }
            )

            // Persist daily feed snapshot in Room meta_cache for 24h TTL + offline resilience
            if (resetPage && anySuccess && merged.isNotEmpty()) {
                val todaySaveKey = com.example.domain.MediaTerminology.todayIsoDate()
                val bentoSeed = UniverseMixer.dedupe(heroPool + merged + finalSections.flatMap { it.items })
                launch(Dispatchers.IO) {
                    val dailyTtl = NovaRepository.DAILY_FEED_TTL_MS
                    repo.saveDailyFeedPage(normalizedCategory, todaySaveKey, page = 1, items = bentoSeed, hasMore = true)
                    repo.saveCachedSummaries("universe_${normalizedCategory}_main", heroPool, ttlMs = dailyTtl)
                    if (upcomingList.isNotEmpty()) {
                        repo.saveCachedSummaries("universe_${normalizedCategory}_up", upcomingList.take(24), ttlMs = dailyTtl)
                    }
                    val metaArr = org.json.JSONArray()
                    finalSections.forEach { sec ->
                        repo.saveCachedSummaries("universe_sec_${sec.id}", sec.items.take(TrendingLoopBuffer.MAX_TRENDING_POOL), ttlMs = dailyTtl)
                        metaArr.put(
                            org.json.JSONObject().apply {
                                put("id", sec.id)
                                put("title", sec.title)
                                put("meta", sec.meta)
                            }
                        )
                    }
                    repo.setSetting("universe_secs_meta_${normalizedCategory}_$todaySaveKey", metaArr.toString())
                    // Safety guard: never mark 'all' day cache complete after Wave 1 alone!
                    repo.setSetting(
                        "universe_secs_complete_${normalizedCategory}_$todaySaveKey",
                        if (normalizedCategory == "all") "false" else "true"
                    )
                }
            }

            // Do NOT lock session cache into AniList-only mode if TMDB is configured and errored!
            val bentoSeedAll = if (resetPage) {
                UniverseMixer.dedupe(heroPool + merged + finalSections.flatMap { it.items })
            } else {
                UniverseMixer.dedupe(_universeState.value.bentoItems + merged)
            }
            val cacheable = resetPage && anySuccess && merged.isNotEmpty() && !(categoryExpectsTmdb && tmdbReady && !anyTmdbSuccess && sawTmdbError)
            if (cacheable) {
                universeSessionCache[normalizedCategory] = CachedUniverseTab(
                    fetchedAtMs = NovaTextUtils.utcNowMs(),
                    trending = bentoSeedAll,
                    upcoming = upcomingList,
                    sections = finalSections,
                    tmdbAuthNotice = authNotice,
                    sectionWave = 1,
                    hasMoreSections = true
                )
            }

            val offlineNow = !anySuccess && sawNetworkFail
            if (offlineNow) {
                evictEphemeralUniverseCacheOnOffline()
            } else {
                _universeState.value = _universeState.value.copy(
                    selectedCategory = normalizedCategory,
                    trending = heroPool.ifEmpty { merged },
                    upcoming = upcomingList,
                    sections = finalSections,
                    bentoItems = bentoSeedAll,
                    bentoPage = if (resetPage) 1 else _universeState.value.bentoPage,
                    hasMoreBento = if (resetPage) true else _universeState.value.hasMoreBento,
                    isLoadingMoreBento = false,
                    dailyCacheDayKey = if (anySuccess) com.example.domain.MediaTerminology.todayIsoDate() else _universeState.value.dailyCacheDayKey,
                    isLoading = false,
                    isLoadingMore = false,
                    isLoadingMoreSections = false,
                    isOffline = false,
                    offlineClearedNotice = false,
                    currentPage = page,
                    sectionWave = if (resetPage) 1 else _universeState.value.sectionWave,
                    hasMoreSections = if (resetPage) true else _universeState.value.hasMoreSections,
                    tmdbAuthNotice = authNotice
                )
                if (resetPage && normalizedCategory == "all" && anySuccess && merged.isNotEmpty()) {
                    val mangaSeed = merged.filter { it.mediaType == "manga" || it.mediaType == "manhwa" || it.mediaType == "novel" }
                    scheduleAllTabWave2(
                        seq = seq,
                        todaySaveKey = com.example.domain.MediaTerminology.todayIsoDate(),
                        width = width,
                        tmdbReady = tmdbReady,
                        mangaTrendSeed = mangaSeed
                    )
                }
            }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e("NOVA_UNIVERSE", "loadUniverseDiscovery failed on '$normalizedCategory': ${t.message}", t)
                if (universeDiscoverySeq.get() == seq) {
                    _universeState.value = _universeState.value.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        isLoadingMoreSections = false,
                        isLoadingMoreBento = false,
                        tmdbAuthNotice = if (categoryExpectsTmdb) "Could not refresh discovery feed. Tap Retry to try again." else _universeState.value.tmdbAuthNotice
                    )
                }
            }
        }
    }

    /**
     * Unbounded infinite Bento grid pagination across every category tab (`All`, `Anime`, `Manga`, `Movies`, `Series`, `K-Drama`).
     * Reuses per-day Room cache pages when available, deduplicates canonically, and respects provider rate limits.
     */
    fun loadMoreBentoItems() {
        val current = _universeState.value
        if (current.isLoading || current.isLoadingMoreBento || !current.hasMoreBento || current.isOffline) return
        if (!com.example.platform.ConnectivityObserver.isCurrentlyOnline(getApplication())) return
        val category = current.selectedCategory.lowercase(java.util.Locale.ROOT)
        val nextPage = current.bentoPage + 1
        val todayKey = com.example.domain.MediaTerminology.todayIsoDate()

        _universeState.value = current.copy(isLoadingMoreBento = true)
        bentoPaginationJob?.cancel()
        bentoPaginationJob = viewModelScope.launch {
            val cachedPage = withContext(Dispatchers.IO) {
                repo.loadDailyFeedPage(category, todayKey, nextPage, allowStaleFallback = false)
            }
            val fetched: List<UnifiedMediaSummary> = if (cachedPage != null && cachedPage.items.isNotEmpty()) {
                cachedPage.items
            } else {
                val width = tierConfig.value.posterCardWidth
                val tmdbReady = repo.tmdb.isConfigured
                val raw = mutableListOf<UnifiedMediaSummary>()
                when (category) {
                    "kdrama" -> if (tmdbReady) {
                        val res = repo.tmdb.fetchKoreanDramas(page = nextPage, posterWidth = width, sortBy = "popularity.desc")
                        if (res is ProviderResult.Success) raw.addAll(res.data)
                    }
                    "anime" -> {
                        val res = repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", page = nextPage, perPage = 24)
                        if (res is ProviderResult.Success) raw.addAll(enrichAndDedupe(UniverseMixer.strictlyAnime(res.data, 24)))
                    }
                    "manga" -> {
                        val res = repo.aniList.fetchDiscovery("MANGA", "POPULARITY_DESC", page = nextPage, perPage = 24)
                        if (res is ProviderResult.Success) raw.addAll(UniverseMixer.strictlyManga(res.data, 24))
                    }
                    "movies" -> {
                        val mv = if (tmdbReady) {
                            repo.tmdb.fetchDiscoverMovies(sortBy = "popularity.desc", page = nextPage, posterWidth = width, excludeJpAnimation = true)
                                .let { if (it is ProviderResult.Success) it.data else emptyList() }
                        } else emptyList()
                        val an = repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", formats = listOf("MOVIE"), page = nextPage, perPage = 12)
                            .let { if (it is ProviderResult.Success) it.data.map { m -> m.copy(mediaType = "movie") } else emptyList() }
                        raw.addAll(UniverseMixer.mixMoviesTab(mv, an, targetCount = 24))
                    }
                    "series" -> {
                        val tv = if (tmdbReady) {
                            repo.tmdb.fetchDiscoverTv(sortBy = "popularity.desc", page = nextPage, posterWidth = width, excludeJpAnimation = true)
                                .let { if (it is ProviderResult.Success) it.data else emptyList() }
                        } else emptyList()
                        val an = repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", formats = listOf("TV", "TV_SHORT", "ONA"), page = nextPage, perPage = 14)
                            .let { if (it is ProviderResult.Success) enrichAndDedupe(UniverseMixer.strictlyAnime(it.data, 14)) else emptyList() }
                        raw.addAll(UniverseMixer.mixSeriesTab(tv, an, targetCount = 24))
                    }
                    else -> {
                        val mv = if (tmdbReady) {
                            repo.tmdb.fetchDiscoverMovies(sortBy = "popularity.desc", page = nextPage, posterWidth = width, excludeJpAnimation = true)
                                .let { if (it is ProviderResult.Success) it.data else emptyList() }
                        } else emptyList()
                        val tv = if (tmdbReady) {
                            repo.tmdb.fetchDiscoverTv(sortBy = "popularity.desc", page = nextPage, posterWidth = width, excludeJpAnimation = true)
                                .let { if (it is ProviderResult.Success) it.data else emptyList() }
                        } else emptyList()
                        val an = repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", page = nextPage, perPage = 14)
                            .let { if (it is ProviderResult.Success) enrichAndDedupe(UniverseMixer.strictlyAnime(it.data, 14)) else emptyList() }
                        val mg = repo.aniList.fetchDiscovery("MANGA", "POPULARITY_DESC", page = nextPage, perPage = 10)
                            .let { if (it is ProviderResult.Success) UniverseMixer.strictlyManga(it.data, 10) else emptyList() }
                        raw.addAll(UniverseMixer.mixAllTab(mv, tv, an, mg, targetCount = 24))
                    }
                }
                val pure = com.example.domain.UniverseDiscoveryFeedEngine.strictlyFilterForCategory(category, UniverseMixer.dedupe(raw))
                if (pure.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        repo.saveDailyFeedPage(category, todayKey, nextPage, pure, hasMore = pure.size >= 8)
                    }
                }
                pure
            }

            if (_universeState.value.selectedCategory == category) {
                val existingKeys = _universeState.value.bentoItems
                    .map { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
                    .toHashSet()
                val uniqueNew = fetched.filter { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) !in existingKeys }
                _universeState.value = _universeState.value.copy(
                    bentoItems = _universeState.value.bentoItems + uniqueNew,
                    bentoPage = nextPage,
                    hasMoreBento = uniqueNew.isNotEmpty() || (fetched.size >= 12 && nextPage < 40),
                    isLoadingMoreBento = false
                )
            } else {
                _universeState.value = _universeState.value.copy(isLoadingMoreBento = false)
            }
        }
    }

    /**
     * Progressive infinite vertical discovery loader: appends Wave 2, 3, ... curated rails
     * strictly filtered to the active category and deduplicated against existing rails.
     */
    fun loadMoreUniverseSections() {
        val current = _universeState.value
        if (current.isLoading || current.isLoadingMoreSections || !current.hasMoreSections || current.isOffline) return
        if (!com.example.platform.ConnectivityObserver.isCurrentlyOnline(getApplication())) {
            evictEphemeralUniverseCacheOnOffline()
            return
        }
        val category = current.selectedCategory.lowercase(java.util.Locale.ROOT)
        val nextWave = current.sectionWave + 1
        val specs = com.example.domain.UniverseDiscoveryFeedEngine.waveFor(category, nextWave)
        if (specs.isEmpty()) {
            _universeState.value = current.copy(hasMoreSections = false, isLoadingMoreSections = false)
            return
        }

        _universeState.value = current.copy(isLoadingMoreSections = true)
        universeWaveJob?.cancel()
        universeWaveJob = viewModelScope.launch {
            val width = tierConfig.value.posterCardWidth
            val tmdbReady = repo.tmdb.isConfigured
            val seenSectionIds = current.sections.map { it.id }.toMutableSet()
            val existingKeys = current.sections.flatMap { it.items }
                .map { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
                .toHashSet()
            val appended = mutableListOf<UnifiedSection>()

            for (spec in specs) {
                if (spec.id in seenSectionIds) continue
                val items = mutableListOf<UnifiedMediaSummary>()
                when (category) {
                    "kdrama" -> if (tmdbReady) {
                        val sort = if (spec.sortBy == "rating") "vote_average.desc" else "popularity.desc"
                        val res = repo.tmdb.fetchKoreanDramas(page = spec.page, posterWidth = width, sortBy = sort, withGenres = spec.tmdbGenres)
                        if (res is ProviderResult.Success) items.addAll(res.data)
                    }
                    "anime" -> {
                        val sort = if (spec.sortBy == "rating") "SCORE_DESC" else "TRENDING_DESC"
                        val res = repo.aniList.fetchDiscovery("ANIME", sort, page = spec.page, perPage = 22, genres = spec.aniListGenres.ifEmpty { null })
                        if (res is ProviderResult.Success) items.addAll(enrichAndDedupe(UniverseMixer.strictlyAnime(res.data, 20)))
                    }
                    "manga" -> {
                        val sort = if (spec.sortBy == "rating") "SCORE_DESC" else "TRENDING_DESC"
                        val res = repo.aniList.fetchDiscovery(
                            mediaType = "MANGA",
                            sort = sort,
                            page = spec.page,
                            perPage = 22,
                            genres = spec.aniListGenres.ifEmpty { null }
                        )
                        if (res is ProviderResult.Success) {
                            val filtered = if (spec.originCountry == "KR") {
                                res.data.filter { it.originCountry.equals("KR", ignoreCase = true) }
                            } else res.data
                            items.addAll(UniverseMixer.strictlyManga(filtered, 20))
                        }
                    }
                    "movies" -> {
                        val sortTmdb = if (spec.sortBy == "rating") "vote_average.desc" else "popularity.desc"
                        val sortAni = if (spec.sortBy == "rating") "SCORE_DESC" else "POPULARITY_DESC"
                        val tmdbItems = if (tmdbReady) {
                            val res = if (spec.sortBy == "rating" && spec.tmdbGenres == null) {
                                repo.tmdb.fetchTopRatedMovies(page = spec.page, posterWidth = width)
                            } else {
                                repo.tmdb.fetchDiscoverMovies(sortBy = sortTmdb, withGenres = spec.tmdbGenres, page = spec.page, posterWidth = width, excludeJpAnimation = true)
                            }
                            if (res is ProviderResult.Success) res.data else emptyList()
                        } else emptyList()
                        val aniItems = repo.aniList.fetchDiscovery("ANIME", sortAni, formats = listOf("MOVIE"), genres = spec.aniListGenres.ifEmpty { null }, page = spec.page, perPage = 14)
                            .let { if (it is ProviderResult.Success) it.data.map { m -> m.copy(mediaType = "movie") } else emptyList() }
                        items.addAll(UniverseMixer.mixMoviesTab(tmdbItems, aniItems, targetCount = 20))
                    }
                    "series" -> {
                        val sortTmdb = if (spec.sortBy == "rating") "vote_average.desc" else "popularity.desc"
                        val sortAni = if (spec.sortBy == "rating") "SCORE_DESC" else "POPULARITY_DESC"
                        val tmdbItems = if (tmdbReady) {
                            val res = if (spec.sortBy == "rating" && spec.tmdbGenres == null) {
                                repo.tmdb.fetchTopRatedTv(page = spec.page, posterWidth = width)
                            } else {
                                repo.tmdb.fetchDiscoverTv(sortBy = sortTmdb, withGenres = spec.tmdbGenres, page = spec.page, posterWidth = width, excludeJpAnimation = true)
                            }
                            if (res is ProviderResult.Success) res.data else emptyList()
                        } else emptyList()
                        val aniItems = repo.aniList.fetchDiscovery("ANIME", sortAni, formats = listOf("TV", "TV_SHORT", "ONA"), genres = spec.aniListGenres.ifEmpty { null }, page = spec.page, perPage = 16)
                            .let { if (it is ProviderResult.Success) enrichAndDedupe(UniverseMixer.strictlyAnime(it.data, 16)) else emptyList() }
                        items.addAll(UniverseMixer.mixSeriesTab(tmdbItems, aniItems, targetCount = 20))
                    }
                    else -> {
                        if (spec.originCountry == "KR" && tmdbReady) {
                            val res = repo.tmdb.fetchKoreanDramas(page = spec.page, posterWidth = width)
                            if (res is ProviderResult.Success) items.addAll(res.data)
                        } else {
                            val sortTmdb = if (spec.sortBy == "rating") "vote_average.desc" else "popularity.desc"
                            val sortAni = if (spec.sortBy == "rating") "SCORE_DESC" else "POPULARITY_DESC"
                            val mv = if (tmdbReady) {
                                repo.tmdb.fetchDiscoverMovies(sortBy = sortTmdb, withGenres = spec.tmdbGenres, page = spec.page, posterWidth = width, excludeJpAnimation = true)
                                    .let { if (it is ProviderResult.Success) it.data else emptyList() }
                            } else emptyList()
                            val tv = if (tmdbReady) {
                                repo.tmdb.fetchDiscoverTv(sortBy = sortTmdb, withGenres = spec.tmdbGenres, page = spec.page, posterWidth = width, excludeJpAnimation = true)
                                    .let { if (it is ProviderResult.Success) it.data else emptyList() }
                            } else emptyList()
                            val an = repo.aniList.fetchDiscovery("ANIME", sortAni, genres = spec.aniListGenres.ifEmpty { null }, page = spec.page, perPage = 16)
                                .let { if (it is ProviderResult.Success) enrichAndDedupe(UniverseMixer.strictlyAnime(it.data, 16)) else emptyList() }
                            val mg = repo.aniList.fetchDiscovery("MANGA", sortAni, page = spec.page, perPage = 12)
                                .let { if (it is ProviderResult.Success) UniverseMixer.strictlyManga(it.data, 12) else emptyList() }
                            items.addAll(UniverseMixer.mixAllTab(mv, tv, an, mg, targetCount = 20))
                        }
                    }
                }

                val pure = com.example.domain.UniverseDiscoveryFeedEngine.strictlyFilterForCategory(
                    category,
                    UniverseMixer.dedupe(items)
                )
                val freshOnly = pure.filter {
                    CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) !in existingKeys
                }.ifEmpty { pure }

                if (freshOnly.isNotEmpty()) {
                    freshOnly.forEach { existingKeys.add(CanonicalMediaMatcher.canonicalKey(it.source, it.providerId)) }
                    seenSectionIds.add(spec.id)
                    appended.add(UnifiedSection(spec.id, spec.title, spec.subtitle, freshOnly))
                }
            }

            if (_universeState.value.selectedCategory == category && !_universeState.value.isOffline) {
                val combinedSections = _universeState.value.sections + appended
                val hasMore = nextWave < com.example.domain.UniverseDiscoveryFeedEngine.MAX_INFINITE_WAVES && appended.isNotEmpty()
                _universeState.value = _universeState.value.copy(
                    sections = combinedSections,
                    sectionWave = nextWave,
                    hasMoreSections = hasMore,
                    isLoadingMoreSections = false
                )
                universeSessionCache[category]?.let { cached ->
                    universeSessionCache[category] = cached.copy(
                        sections = combinedSections,
                        sectionWave = nextWave,
                        hasMoreSections = hasMore
                    )
                }
            } else {
                _universeState.value = _universeState.value.copy(isLoadingMoreSections = false)
            }
        }
    }

    private fun collectLocalUniversePool(): List<UnifiedMediaSummary> {
        val vaultSnapshot = activeItems.value
        val vSig = 31 * vaultSnapshot.size + vaultSnapshot.fold(0) { acc, it -> acc xor it.id.hashCode() xor (it.updatedAt.toInt()) }
        val vaultSummaries = if (vSig == cachedVaultSignature && cachedVaultSummaries.isNotEmpty() == vaultSnapshot.any { it.providerId.isNotBlank() }) {
            cachedVaultSummaries
        } else {
            val built = buildList(vaultSnapshot.size) {
                for (v in vaultSnapshot) {
                    if (v.providerId.isBlank()) continue
                    add(
                        UnifiedMediaSummary(
                            source = v.source,
                            providerId = v.providerId,
                            mediaType = v.mediaType,
                            title = v.title,
                            posterUrl = v.posterUrl,
                            backdropUrl = v.backdropUrl,
                            accentHex = v.accentA,
                            publicRating = v.publicRating,
                            totalEpisodes = v.totalEpisodes,
                            totalChapters = v.totalChapters,
                            runtimeMin = v.runtimeMin.takeIf { it > 0 },
                            originCountry = v.originCountry.takeIf { it.isNotBlank() },
                            genres = runCatching {
                                val arr = org.json.JSONArray(v.genresJson)
                                List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
                            }.getOrDefault(emptyList()),
                            airingStatus = v.airingStatus,
                            isOngoing = v.isOngoing,
                            releaseDate = v.releaseDate,
                            synopsis = v.synopsis,
                            studio = v.studio
                        )
                    )
                }
            }
            cachedVaultSignature = vSig
            cachedVaultSummaries = built
            built
        }

        val u = _universeState.value
        val cSig = 31 * (31 * (31 * vSig + u.trending.size) + u.sections.size) + universeSessionCache.size * 17 + u.upcoming.size
        if (cSig == cachedLocalCorpusSignature && cachedLocalCorpus.isNotEmpty()) {
            return cachedLocalCorpus
        }
        val combined = buildList {
            addAll(u.trending)
            addAll(u.upcoming)
            u.sections.forEach { addAll(it.items) }
            universeSessionCache.values.forEach { cached ->
                addAll(cached.trending)
                addAll(cached.upcoming)
                cached.sections.forEach { addAll(it.items) }
            }
            addAll(vaultSummaries)
        }.distinctBy { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
        cachedLocalCorpusSignature = cSig
        cachedLocalCorpus = combined
        return combined
    }

    private fun reapplyUniverseSearchFilters(
        poolOverride: List<UnifiedMediaSummary>? = null,
        queryOverride: String? = null,
        isSearchingFlag: Boolean? = null,
        isRefreshingFlag: Boolean? = null,
        isCachedFlag: Boolean? = null,
        warningsOverride: List<String>? = null,
        errorOverride: String? = null
    ) {
        val u = _universeState.value
        val activeQuery = (queryOverride ?: u.searchQuery).trim()
        val selectedCategory = u.selectedCategory
        val selectedGenre = u.selectedGenre
        val selectedYear = u.selectedYearFilter
        val activeDiscoveryTag = u.activeDiscoveryTag
        val catalogSnapshot = _blueprintCatalog.value
        val vaultSnapshot = activeItems.value
        val rawPoolSnapshot = rawSearchPool
        val rawPoolKeySnapshot = rawSearchPoolQueryKey
        val activeKey = UniversalSearchEngine.cacheKeyFor(activeQuery)
        val seq = localFilterSeq.incrementAndGet()

        universeLocalFilterJob?.cancel()
        universeLocalFilterJob = viewModelScope.launch(Dispatchers.Default) {
            val corpus = collectLocalUniversePool()
            if (localFilterSeq.get() != seq) return@launch
            val sourcePool = when {
                poolOverride != null -> poolOverride
                activeQuery.length >= 2 && rawPoolKeySnapshot == activeKey && rawPoolSnapshot.isNotEmpty() ->
                    (rawPoolSnapshot + corpus)
                else -> corpus
            }
            val processed = UniversalSearchEngine.processAndFilter(
                rawPool = sourcePool,
                query = activeQuery,
                selectedCategory = selectedCategory,
                selectedGenre = selectedGenre,
                selectedYear = selectedYear,
                discoveryTag = activeDiscoveryTag,
                vaultItems = vaultSnapshot,
                didYouMeanCorpus = corpus,
                catalog = catalogSnapshot
            )
            if (localFilterSeq.get() != seq) return@launch
            val grouped = if (activeQuery.isNotEmpty() || selectedGenre != null || selectedYear != null || activeDiscoveryTag != null) {
                SearchTierGrouper.group(
                    query = activeQuery,
                    rankedItems = processed.items,
                    catalog = catalogSnapshot,
                    vaultItems = vaultSnapshot,
                    selectedCategory = selectedCategory
                )
            } else {
                GroupedSearchResults()
            }
            if (localFilterSeq.get() != seq) return@launch
            if (activeQuery.length >= 2) {
                _searchDebugSnapshot.value = processed.debugSnapshot
            }
            val resetLimit = activeKey != lastSearchLimitQueryKey
            if (resetLimit) {
                lastSearchLimitQueryKey = activeKey
            }
            val latest = _universeState.value
            _universeState.value = latest.copy(
                searchResults = processed.items,
                groupedSearch = grouped,
                hiddenCategoryCounts = processed.hiddenCategoryCounts,
                didYouMeanSuggestions = processed.didYouMeanSuggestions,
                matchedAltTitles = processed.matchedAltTitles,
                visibleSearchLimit = if (resetLimit) UniversalSearchEngine.PAGE_SIZE else latest.visibleSearchLimit,
                isSearching = isSearchingFlag ?: latest.isSearching,
                isRefreshingSearch = isRefreshingFlag ?: latest.isRefreshingSearch,
                isShowingCachedSearch = isCachedFlag ?: latest.isShowingCachedSearch,
                searchProviderWarnings = warningsOverride ?: latest.searchProviderWarnings,
                searchError = errorOverride
            )
        }
    }

    fun loadMoreSearchResults() {
        val u = _universeState.value
        val total = if (u.groupedSearch.hasAnyResults) u.groupedSearch.flatItems.size else u.searchResults.size
        if (u.visibleSearchLimit < total) {
            _universeState.value = u.copy(
                visibleSearchLimit = (u.visibleSearchLimit + UniversalSearchEngine.PAGE_SIZE).coerceAtMost(total)
            )
        }
    }

    fun setUniverseSearchFocused(focused: Boolean) {
        _universeState.value = _universeState.value.copy(isSearchFocused = focused)
    }

    /**
     * Unified Search reset: optionally persists the query to Recent Searches first,
     * then clears the input, facets, focus, and displayed results so returning starts clean.
     */
    fun resetUniverseSearch(saveQuery: Boolean = true) {
        val prev = _universeState.value
        val trimmed = prev.searchQuery.trim()
        val nextRecents = if (saveQuery && trimmed.length >= 2) {
            (listOf(trimmed) + prev.recentSearches)
                .distinctBy { it.lowercase() }
                .take(NovaRepository.MAX_RECENT_SEARCHES)
                .also { updated -> viewModelScope.launch { repo.saveRecentSearches(updated) } }
        } else {
            prev.recentSearches
        }
        universeSearchJob?.cancel()
        searchRequestSeq.incrementAndGet()
        _universeState.value = prev.copy(
            searchQuery = "",
            isSearchFocused = false,
            recentSearches = nextRecents,
            selectedGenre = null,
            selectedYearFilter = null,
            activeDiscoveryTag = null,
            searchResults = emptyList(),
            groupedSearch = GroupedSearchResults(),
            hiddenCategoryCounts = emptyMap(),
            didYouMeanSuggestions = emptyList(),
            matchedAltTitles = emptyMap(),
            isSearching = false,
            isRefreshingSearch = false,
            isShowingCachedSearch = false,
            searchProviderWarnings = emptyList(),
            searchError = null
        )
    }

    fun exitUniverseSearch() {
        resetUniverseSearch(saveQuery = false)
    }

    /** Saves query to Recent Searches, preserves scroll & results for Back navigation, then opens Details. */
    fun openUniverseSummaryAndReset(summary: UnifiedMediaSummary) {
        val prev = _universeState.value
        val trimmed = prev.searchQuery.trim()
        if (trimmed.length >= 2) {
            val nextRecents = (listOf(trimmed) + prev.recentSearches)
                .distinctBy { it.lowercase() }
                .take(NovaRepository.MAX_RECENT_SEARCHES)
            _universeState.value = prev.copy(recentSearches = nextRecents, isSearchFocused = false)
            viewModelScope.launch { repo.saveRecentSearches(nextRecents) }
        }
        openDetailsForSummary(summary)
    }

    /**
     * One-tap Franchise Playlist action:
     * adds missing mainline canon + key canon movies cleanly (zero duplicates), saves & resets Search,
     * switches to Timelines tab in My Order, and auto-expands the target universe hub.
     */
    fun cancelTimelineBuild() {
        timelineBuildJob?.cancel()
        timelineBuildJob = null
        _timelineBuilderProgress.value = TimelineBuilderProgress()
        showToast("Timeline build canceled", accent = WatchlistGold)
    }

    fun toggleRemindMe(canonicalKey: String, title: String) {
        val norm = canonicalKey.trim().lowercase()
        if (norm.isBlank()) return
        viewModelScope.launch {
            val (nowOn, updatedSet) = repo.toggleRemindMeKey(norm)
            _remindMeKeys.value = updatedSet
            val msg = if (nowOn) "Reminder on for $title" else "Reminder turned off for $title"
            showToast(msg, accent = if (nowOn) FrostCyan else WatchlistGold, coalescingKey = "remind_$norm")
        }
    }

    fun addFranchiseToTimeline(preview: FranchisePlaylistPreview) {
        timelineBuildJob?.cancel()
        _timelineBuilderProgress.value = TimelineBuilderProgress(
            visible = true,
            franchiseName = preview.universeName,
            progress = 0.08f,
            stageText = "Preparing your franchise...",
            currentStep = 1,
            totalSteps = 6
        )

        timelineBuildJob = viewModelScope.launch {
            try {
                // Step 2: Check AniList & TMDB blueprint / relations
                _timelineBuilderProgress.value = _timelineBuilderProgress.value.copy(
                    progress = 0.22f,
                    stageText = "Checking AniList & TMDB relations...",
                    currentStep = 2
                )
                val catalog = _blueprintCatalog.value
                val bp = catalog.blueprints.firstOrNull { it.key.equals(preview.universeKey, ignoreCase = true) }

                var addedCount = 0
                val linkedIds = mutableListOf<String>()
                val totalSummaries = preview.canonSummaries.size.coerceAtLeast(1)
                preview.canonSummaries.forEachIndexed { idx, summary ->
                    when (val outcome = repo.addFromSummary(summary, status = "watchlist")) {
                        is AddItemOutcome.Added -> {
                            addedCount++
                            linkedIds.add(outcome.item.id)
                        }
                        is AddItemOutcome.Duplicate -> linkedIds.add(outcome.existing.id)
                        is AddItemOutcome.InTrash -> Unit
                    }
                    val stepFrac = 0.22f + 0.16f * ((idx + 1).toFloat() / totalSummaries.toFloat())
                    _timelineBuilderProgress.value = _timelineBuilderProgress.value.copy(progress = stepFrac)
                }

                // Step 3: Verify movies, OVAs & upcoming studio-gated announcements
                _timelineBuilderProgress.value = _timelineBuilderProgress.value.copy(
                    progress = 0.45f,
                    stageText = "Verifying movies, OVAs & upcoming announcements...",
                    currentStep = 3
                )
                val discovered = runCatching {
                    repo.discoverUpcomingForFranchise(preview.universeKey, bp, forceRefresh = false)
                }.getOrDefault(emptyList())
                if (discovered.isNotEmpty()) {
                    _discoveredUpcomingByUniverse.value = _discoveredUpcomingByUniverse.value + (preview.universeKey to discovered)
                }

                // Step 4: Sync posters, per-season counts & cast cache (paced)
                _timelineBuilderProgress.value = _timelineBuilderProgress.value.copy(
                    progress = 0.65f,
                    stageText = "Syncing cast & characters...",
                    currentStep = 4
                )
                if (linkedIds.isNotEmpty()) {
                    val sampleItems = activeItems.value.filter { it.id in linkedIds }.take(4)
                    sampleItems.forEachIndexed { idx, item ->
                        if (item.source in setOf("anilist", "tmdb") && item.providerId.isNotBlank()) {
                            runCatching { repo.hydrateArtworkAndSeasons(item, tierConfig.value.posterDetailWidth) }
                            val castFrac = 0.65f + 0.17f * ((idx + 1).toFloat() / sampleItems.size.toFloat())
                            _timelineBuilderProgress.value = _timelineBuilderProgress.value.copy(progress = castFrac)
                            delay(100L)
                        }
                    }
                    if (linkedIds.size > 4) {
                        hydrateItemsArtworkAndSeasons(linkedIds.drop(4))
                    }
                }

                // Step 5: Arrange watch order & chain links
                _timelineBuilderProgress.value = _timelineBuilderProgress.value.copy(
                    progress = 0.88f,
                    stageText = "Arranging watch order & tags...",
                    currentStep = 5
                )
                for (i in 0 until linkedIds.size - 1) {
                    repo.linkItems(linkedIds[i], linkedIds[i + 1], "suggested_path")
                }

                // Step 6: Sync to Timeline and reveal smoothly
                _timelineBuilderProgress.value = _timelineBuilderProgress.value.copy(
                    progress = 1.0f,
                    stageText = "Syncing to your Timeline...",
                    currentStep = 6
                )
                delay(180L)

                resetUniverseSearch(saveQuery = true)
                _timelineOrderMode.value = TimelineOrderMode.MY_ORDER
                _pendingTimelineFocusKey.value = preview.universeKey
                _currentTab.value = NovaTab.TIMELINES
                _backStack.value = emptyList()
                _timelineBuilderProgress.value = TimelineBuilderProgress()

                val msg = if (addedCount > 0) {
                    "Added $addedCount titles to ${preview.universeName} Timeline"
                } else {
                    "Opened ${preview.universeName} Timeline"
                }
                showToast(msg, accent = CompletedMint)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                _timelineBuilderProgress.value = TimelineBuilderProgress()
                showToast("Couldn't finish building ${preview.universeName}. Saved entries are safe.", accent = WatchlistGold)
            }
        }
    }

    fun consumePendingTimelineFocus() {
        _pendingTimelineFocusKey.value = null
    }

    fun setUniverseGenre(genre: String?) {
        val next = if (_universeState.value.selectedGenre.equals(genre, ignoreCase = true)) null else genre
        _universeState.value = _universeState.value.copy(selectedGenre = next)
        reapplyUniverseSearchFilters()
    }

    fun setUniverseYearFilter(year: String?) {
        val next = if (_universeState.value.selectedYearFilter == year) null else year
        _universeState.value = _universeState.value.copy(selectedYearFilter = next)
        reapplyUniverseSearchFilters()
    }

    fun setUniverseDiscoveryTag(tag: String?) {
        val next = if (_universeState.value.activeDiscoveryTag == tag) null else tag
        _universeState.value = _universeState.value.copy(activeDiscoveryTag = next)
        reapplyUniverseSearchFilters()
    }

    fun clearUniverseSearchFilters() {
        _universeState.value = _universeState.value.copy(
            selectedGenre = null,
            selectedYearFilter = null,
            activeDiscoveryTag = null
        )
        reapplyUniverseSearchFilters()
    }

    fun submitUniverseSearch(query: String) {
        val clean = query.trim()
        if (!UniversalSearchEngine.isMeaningfulQuery(clean)) return
        val updated = (listOf(clean) + _universeState.value.recentSearches)
            .distinctBy { it.lowercase() }
            .take(NovaRepository.MAX_RECENT_SEARCHES)
        _universeState.value = _universeState.value.copy(
            searchQuery = clean,
            recentSearches = updated
        )
        viewModelScope.launch { repo.saveRecentSearches(updated) }
        val qKey = UniversalSearchEngine.cacheKeyFor(clean)
        if (rawSearchPoolQueryKey != qKey || _universeState.value.searchResults.isEmpty()) {
            launchUniverseSearchFetch(clean, _universeState.value.selectedCategory, forceRefresh = false, immediate = true)
        }
    }

    fun removeRecentSearch(query: String) {
        val updated = _universeState.value.recentSearches.filterNot { it.equals(query, ignoreCase = true) }
        _universeState.value = _universeState.value.copy(recentSearches = updated)
        viewModelScope.launch { repo.saveRecentSearches(updated) }
    }

    fun clearRecentSearches() {
        _universeState.value = _universeState.value.copy(recentSearches = emptyList())
        viewModelScope.launch { repo.saveRecentSearches(emptyList()) }
    }

    fun retryUniverseSearch() {
        repo.aniList.clearCooldown()
        repo.tmdb.clearCooldown()
        val trimmed = _universeState.value.searchQuery.trim()
        if (trimmed.length >= 2) {
            launchUniverseSearchFetch(trimmed, _universeState.value.selectedCategory, forceRefresh = true)
        } else {
            loadUniverseDiscovery(_universeState.value.selectedCategory, resetPage = true, forceRefresh = true)
        }
    }

    fun onUniverseSearchQueryChange(query: String) {
        val prev = _universeState.value
        _universeState.value = prev.copy(
            searchQuery = query,
            isSearchFocused = if (query.isNotEmpty()) true else prev.isSearchFocused,
            searchError = null
        )
        universeSearchJob?.cancel()
        val trimmed = query.trim()

        if (trimmed.isEmpty()) {
            searchRequestSeq.incrementAndGet()
            localFilterSeq.incrementAndGet()
            universeLocalFilterJob?.cancel()
            val hasFacet = prev.selectedGenre != null || prev.selectedYearFilter != null || prev.activeDiscoveryTag != null
            if (hasFacet) {
                reapplyUniverseSearchFilters(
                    queryOverride = "",
                    isSearchingFlag = false,
                    isRefreshingFlag = false,
                    isCachedFlag = false,
                    warningsOverride = emptyList()
                )
            } else {
                lastSearchLimitQueryKey = null
                _universeState.value = _universeState.value.copy(
                    searchResults = emptyList(),
                    groupedSearch = GroupedSearchResults(),
                    hiddenCategoryCounts = emptyMap(),
                    didYouMeanSuggestions = emptyList(),
                    matchedAltTitles = emptyMap(),
                    visibleSearchLimit = UniversalSearchEngine.PAGE_SIZE,
                    isSearching = false,
                    isRefreshingSearch = false,
                    isShowingCachedSearch = false,
                    searchProviderWarnings = emptyList(),
                    searchError = null
                )
            }
            return
        }

        // Instant 0ms local match for 1-char or punctuation-only typing (zero network spam!)
        if (!UniversalSearchEngine.isMeaningfulQuery(trimmed)) {
            searchRequestSeq.incrementAndGet()
            reapplyUniverseSearchFilters(
                queryOverride = trimmed,
                isSearchingFlag = false,
                isRefreshingFlag = false,
                isCachedFlag = false,
                warningsOverride = emptyList()
            )
            return
        }

        val qKey = UniversalSearchEngine.cacheKeyFor(trimmed)
        val memFresh = searchMemoryCache.getFresh(qKey)
        if (memFresh != null) {
            rawSearchPool = memFresh.items
            rawSearchPoolQueryKey = qKey
            if (memFresh.scope == "all") {
                fetchedAnimeForQueryKey = qKey
                fetchedMangaForQueryKey = qKey
                fetchedTmdbForQueryKey = qKey
            }
            reapplyUniverseSearchFilters(
                poolOverride = memFresh.items + collectLocalUniversePool(),
                queryOverride = trimmed,
                isSearchingFlag = false,
                isRefreshingFlag = false,
                isCachedFlag = true,
                warningsOverride = emptyList()
            )
            // If active category needs a provider not yet in mem cache, supplement quietly
            val missingProvider = (UniversalSearchEngine.needsAniListAnime(_universeState.value.selectedCategory) && fetchedAnimeForQueryKey != qKey) ||
                (UniversalSearchEngine.needsAniListManga(_universeState.value.selectedCategory) && fetchedMangaForQueryKey != qKey) ||
                (UniversalSearchEngine.needsTmdb(_universeState.value.selectedCategory) && repo.tmdb.isConfigured && fetchedTmdbForQueryKey != qKey)
            if (!missingProvider) return
        } else {
            // Stale-while-revalidate: keep previous visible items softly dimmed instead of wiping blank!
            val keepExisting = _universeState.value.searchResults.isNotEmpty()
            if (!keepExisting) {
                reapplyUniverseSearchFilters(
                    queryOverride = trimmed,
                    isSearchingFlag = true,
                    isRefreshingFlag = true,
                    isCachedFlag = false,
                    warningsOverride = emptyList()
                )
            } else {
                _universeState.value = _universeState.value.copy(
                    isRefreshingSearch = true,
                    isSearching = false,
                    searchProviderWarnings = emptyList()
                )
            }
        }

        launchUniverseSearchFetch(trimmed, _universeState.value.selectedCategory, forceRefresh = false)
    }

    private fun launchUniverseSearchFetch(
        query: String,
        categoryContext: String,
        forceRefresh: Boolean,
        immediate: Boolean = false
    ) {
        val trimmed = query.trim()
        if (!UniversalSearchEngine.isMeaningfulQuery(trimmed)) return
        val intent = UniversalSearchEngine.parseIntent(trimmed)
        val cleanQuery = intent.cleanQuery
        val qKey = UniversalSearchEngine.cacheKeyFor(trimmed)
        val requestId = searchRequestSeq.incrementAndGet()
        val posterWidth = tierConfig.value.posterCardWidth
        // Smart 500 ms debounce during typing; immediate 0 ms on explicit keyboard Search/retry
        val debounceMs = if (forceRefresh || immediate) 0L else UniversalSearchEngine.DEBOUNCE_MS

        universeSearchJob?.cancel()
        universeSearchJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            if (searchRequestSeq.get() != requestId) return@launch

            val localCorpus = collectLocalUniversePool()
            if (!forceRefresh) {
                // Check L2 persistent Room cache before touching the network
                val roomHit = repo.loadCachedSearchPool(qKey, allowStale = false)
                if (roomHit != null && searchRequestSeq.get() == requestId) {
                    val (cachedItems, _) = roomHit
                    val mergedCache = (rawSearchPool.takeIf { rawSearchPoolQueryKey == qKey }.orEmpty() + cachedItems)
                        .distinctBy { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
                    searchMemoryCache.put(qKey, mergedCache, "all")
                    rawSearchPool = mergedCache
                    rawSearchPoolQueryKey = qKey
                    fetchedAnimeForQueryKey = qKey
                    fetchedMangaForQueryKey = qKey
                    fetchedTmdbForQueryKey = qKey
                    reapplyUniverseSearchFilters(
                        poolOverride = mergedCache + localCorpus,
                        queryOverride = trimmed,
                        isSearchingFlag = false,
                        isRefreshingFlag = false,
                        isCachedFlag = true,
                        warningsOverride = emptyList()
                    )
                    return@launch
                }
            }

            _universeState.value = _universeState.value.copy(
                isRefreshingSearch = true,
                isSearching = _universeState.value.searchResults.isEmpty(),
                searchError = null
            )

            val variants = UniversalSearchEngine.expandQueries(cleanQuery, _blueprintCatalog.value)
            val primaryQuery = variants.firstOrNull() ?: cleanQuery
            val secondaryQuery = variants.firstOrNull { !it.equals(primaryQuery, ignoreCase = true) }
            // Fetch page 1 by default to protect AniList/TMDB quota; only auto-fetch page 2 on explicit submit of short/common queries
            val pages = if (immediate && UniversalSearchEngine.isShortOrCommonQuery(cleanQuery)) listOf(1, 2) else listOf(1)

            val wantAnime = UniversalSearchEngine.needsAniListAnime(categoryContext)
            val wantManga = UniversalSearchEngine.needsAniListManga(categoryContext)
            val wantTmdbMovie = UniversalSearchEngine.needsTmdbMovies(categoryContext) && repo.tmdb.isConfigured
            val wantTmdbTv = UniversalSearchEngine.needsTmdbTv(categoryContext) && repo.tmdb.isConfigured

            val accumulated = if (rawSearchPoolQueryKey == qKey && !forceRefresh) {
                rawSearchPool.toMutableList()
            } else {
                mutableListOf()
            }
            val warnings = mutableListOf<String>()
            var anyNetworkSuccess = false
            var anyNetworkError = false

            fun snapshotAccumulated(): List<UnifiedMediaSummary> = synchronized(accumulated) { accumulated.toList() }
            fun snapshotWarnings(): List<String> = synchronized(warnings) { warnings.distinct() }
            fun recordWarning(msg: String) { synchronized(warnings) { warnings.add(msg) } }

            fun publishPartial(done: Boolean, cachedFlag: Boolean = false, errorMsg: String? = null) {
                if (searchRequestSeq.get() != requestId) return
                val dedupedPool = AniListClient.annotateMultiSeason(
                    UniversalSearchEngine.dedupeAndMergeAcrossProviders(snapshotAccumulated())
                )
                rawSearchPool = dedupedPool
                rawSearchPoolQueryKey = qKey
                reapplyUniverseSearchFilters(
                    poolOverride = dedupedPool + localCorpus,
                    queryOverride = trimmed,
                    isSearchingFlag = !done && dedupedPool.isEmpty() && _universeState.value.searchResults.isEmpty(),
                    isRefreshingFlag = !done,
                    isCachedFlag = cachedFlag,
                    warningsOverride = snapshotWarnings(),
                    errorOverride = errorMsg
                )
            }

            coroutineScope {
                val jobs = mutableListOf<Job>()

                if (wantAnime) {
                    jobs += launch {
                        var okCount = 0
                        for (pg in pages) {
                            if (searchRequestSeq.get() != requestId) return@launch
                            when (val res = repo.aniList.search(primaryQuery, "ANIME", page = pg, perPage = UniversalSearchEngine.PAGE_SIZE)) {
                                is ProviderResult.Success -> {
                                    okCount++
                                    anyNetworkSuccess = true
                                    synchronized(accumulated) { accumulated.addAll(res.data) }
                                    if (pg == 1 && res.data.size < UniversalSearchEngine.PAGE_SIZE) break
                                }
                                is ProviderResult.Error -> {
                                    anyNetworkError = true
                                    if (pg == 1) {
                                        recordWarning(
                                            if (res.code == 429) "AniList is resting — showing available results"
                                            else "AniList unavailable — showing available results"
                                        )
                                    }
                                    Log.w("NOVA_SEARCH", "AniList anime search error p$pg for '$trimmed': ${res.message}")
                                    break
                                }
                            }
                        }
                        if (okCount > 0 && searchRequestSeq.get() == requestId) {
                            fetchedAnimeForQueryKey = qKey
                            if (secondaryQuery != null && snapshotAccumulated().count { it.source == "anilist" && it.mediaType == "anime" } < 6) {
                                val sec = repo.aniList.search(secondaryQuery, "ANIME", page = 1, perPage = UniversalSearchEngine.PAGE_SIZE)
                                if (sec is ProviderResult.Success && searchRequestSeq.get() == requestId) {
                                    synchronized(accumulated) { accumulated.addAll(sec.data) }
                                }
                            }
                            publishPartial(done = false)
                        }
                    }
                }

                if (wantManga) {
                    jobs += launch {
                        var okCount = 0
                        for (pg in pages) {
                            if (searchRequestSeq.get() != requestId) return@launch
                            when (val res = repo.aniList.search(primaryQuery, "MANGA", page = pg, perPage = UniversalSearchEngine.PAGE_SIZE)) {
                                is ProviderResult.Success -> {
                                    okCount++
                                    anyNetworkSuccess = true
                                    synchronized(accumulated) { accumulated.addAll(res.data) }
                                    if (pg == 1 && res.data.size < UniversalSearchEngine.PAGE_SIZE) break
                                }
                                is ProviderResult.Error -> {
                                    anyNetworkError = true
                                    if (pg == 1) {
                                        recordWarning(
                                            if (res.code == 429) "AniList is resting — showing available results"
                                            else "AniList unavailable — showing available results"
                                        )
                                    }
                                    Log.w("NOVA_SEARCH", "AniList manga search error p$pg for '$trimmed': ${res.message}")
                                    break
                                }
                            }
                        }
                        if (okCount > 0 && searchRequestSeq.get() == requestId) {
                            fetchedMangaForQueryKey = qKey
                            publishPartial(done = false)
                        }
                    }
                }

                if (wantTmdbMovie) {
                    jobs += launch {
                        var okCount = 0
                        for (pg in pages) {
                            if (searchRequestSeq.get() != requestId) return@launch
                            when (val res = repo.tmdb.searchMovies(primaryQuery, posterWidth, page = pg)) {
                                is ProviderResult.Success -> {
                                    okCount++
                                    anyNetworkSuccess = true
                                    synchronized(accumulated) { accumulated.addAll(res.data) }
                                    if (pg == 1 && res.data.size < UniversalSearchEngine.PAGE_SIZE) break
                                }
                                is ProviderResult.Error -> {
                                    anyNetworkError = true
                                    if (pg == 1) {
                                        recordWarning(
                                            if (res.code == 429) "TMDB is resting — showing available results"
                                            else "TMDB unreachable — showing AniList & cached results"
                                        )
                                    }
                                    Log.w("NOVA_TMDB", "TMDB movie search error p$pg for '$trimmed': ${res.message}")
                                    break
                                }
                            }
                        }
                        if (okCount > 0 && searchRequestSeq.get() == requestId) {
                            if (!wantTmdbTv) fetchedTmdbForQueryKey = qKey
                            publishPartial(done = false)
                        }
                    }
                }

                if (wantTmdbTv) {
                    jobs += launch {
                        var okCount = 0
                        for (pg in pages) {
                            if (searchRequestSeq.get() != requestId) return@launch
                            when (val res = repo.tmdb.searchTv(primaryQuery, posterWidth, page = pg)) {
                                is ProviderResult.Success -> {
                                    okCount++
                                    anyNetworkSuccess = true
                                    synchronized(accumulated) { accumulated.addAll(res.data) }
                                    if (pg == 1 && res.data.size < UniversalSearchEngine.PAGE_SIZE) break
                                }
                                is ProviderResult.Error -> {
                                    anyNetworkError = true
                                    if (pg == 1) {
                                        recordWarning(
                                            if (res.code == 429) "TMDB is resting — showing available results"
                                            else "TMDB unreachable — showing AniList & cached results"
                                        )
                                    }
                                    Log.w("NOVA_TMDB", "TMDB tv search error p$pg for '$trimmed': ${res.message}")
                                    break
                                }
                            }
                        }
                        if (okCount > 0 && searchRequestSeq.get() == requestId) {
                            fetchedTmdbForQueryKey = qKey
                            if (secondaryQuery != null && snapshotAccumulated().count { it.source == "tmdb" && it.mediaType == "series" } < 6) {
                                val sec = repo.tmdb.searchTv(secondaryQuery, posterWidth, page = 1)
                                if (sec is ProviderResult.Success && searchRequestSeq.get() == requestId) {
                                    synchronized(accumulated) { accumulated.addAll(sec.data) }
                                }
                            }
                            publishPartial(done = false)
                        }
                    }
                }

                jobs.forEach { it.join() }
            }

            if (searchRequestSeq.get() != requestId) return@launch

            val finalAccumulated = snapshotAccumulated()
            if (anyNetworkSuccess && finalAccumulated.isNotEmpty()) {
                val finalPool = AniListClient.annotateMultiSeason(
                    UniversalSearchEngine.dedupeAndMergeAcrossProviders(finalAccumulated)
                )
                searchMemoryCache.put(qKey, finalPool, UniversalSearchEngine.normalizeScope(categoryContext))
                viewModelScope.launch {
                    repo.saveCachedSummaries(qKey, finalPool.take(120), NovaRepository.SEARCH_CACHE_FRESH_MS)
                }
                publishPartial(done = true, cachedFlag = false, errorMsg = null)
            } else if (!anyNetworkSuccess && anyNetworkError) {
                // Offline / provider down: silently search cached results + user's Vault — never show a dead error screen
                val staleMem = searchMemoryCache.getStale(qKey)?.items
                val staleRoom = if (staleMem.isNullOrEmpty()) repo.loadCachedSearchPool(qKey, allowStale = true)?.first else null
                val fallback = staleMem ?: staleRoom.orEmpty()
                val mergedOfflinePool = (fallback + localCorpus)
                    .distinctBy { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
                rawSearchPool = fallback
                rawSearchPoolQueryKey = qKey
                reapplyUniverseSearchFilters(
                    poolOverride = mergedOfflinePool,
                    queryOverride = trimmed,
                    isSearchingFlag = false,
                    isRefreshingFlag = false,
                    isCachedFlag = true,
                    warningsOverride = if (fallback.isNotEmpty()) (snapshotWarnings() + "Showing offline cache").distinct() else listOf("Offline — searching your Vault & cache"),
                    errorOverride = null
                )
            } else {
                publishPartial(done = true, cachedFlag = false, errorMsg = null)
            }
        }
    }

    private suspend fun executeSmartSearch(
        query: String,
        categoryContext: String,
        posterWidth: Int,
        includeTmdb: Boolean = true
    ): List<UnifiedMediaSummary> = coroutineScope {
        val trimmed = query.trim()
        val variants = UniversalSearchEngine.expandQueries(trimmed)
        val primaryQuery = variants.firstOrNull() ?: trimmed
        val secondaryQuery = variants.firstOrNull { !it.equals(primaryQuery, ignoreCase = true) }

        val animePrimaryDef = async { repo.aniList.search(primaryQuery, "ANIME", perPage = 16) }
        val mangaPrimaryDef = async { repo.aniList.search(primaryQuery, "MANGA", perPage = 16) }
        val tmdbPrimaryDef = if (includeTmdb && repo.tmdb.isConfigured) {
            async { repo.tmdb.search(primaryQuery, maxOf(posterWidth, 780)) }
        } else null

        val pool = mutableListOf<UnifiedMediaSummary>()
        listOfNotNull(animePrimaryDef, mangaPrimaryDef, tmdbPrimaryDef).forEach { def ->
            when (val res = def.await()) {
                is ProviderResult.Success -> pool.addAll(res.data)
                is ProviderResult.Error -> {
                    Log.w("NOVA_TMDB", "Search provider error for '$trimmed' [${res.category} / HTTP ${res.code}]: ${res.message}")
                }
            }
        }
        if (secondaryQuery != null && pool.size < 8) {
            val secAnime = async { repo.aniList.search(secondaryQuery, "ANIME", perPage = 12) }
            val secTmdb = if (includeTmdb && repo.tmdb.isConfigured) async { repo.tmdb.search(secondaryQuery, maxOf(posterWidth, 780)) } else null
            listOfNotNull(secAnime, secTmdb).forEach { def ->
                val res = def.await()
                if (res is ProviderResult.Success) pool.addAll(res.data)
            }
        }

        val deduped = AniListClient.annotateMultiSeason(
            (pool + collectLocalUniversePool()).distinctBy { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
        )
        UniversalSearchEngine.processAndFilter(
            rawPool = deduped,
            query = trimmed,
            selectedCategory = categoryContext,
            vaultItems = activeItems.value
        ).items
    }

    fun quickAddFromUniverse(summary: UnifiedMediaSummary) {
        if (!actionMutex.tryAcquire()) return
        val existing = CanonicalMediaMatcher.findMatch(activeItems.value, summary)
        if (existing != null) {
            showToast("Already in your Vault", actionLabel = "Open", accent = WatchlistGold) {
                openDetailsForItem(existing.id)
            }
            return
        }
        val authoritativeType = ContentClassifierAndRuntimeResolver.resolveMediaType(
            source = summary.source,
            rawType = summary.mediaType,
            rawFormat = summary.providerFormat,
            durationMin = summary.runtimeMin,
            fallbackMediaType = summary.mediaType
        )
        // Smart Quick Add: Movies add silently to Watchlist; others open prefilled Plus sheet (Blueprint 3.4)
        if (authoritativeType == "movie") {
            viewModelScope.launch {
                when (val outcome = repo.addFromSummary(summary.copy(mediaType = "movie"), status = "watchlist")) {
                    is AddItemOutcome.Added -> showToast("Added ${summary.title}", accent = CompletedMint)
                    is AddItemOutcome.Duplicate -> showToast("Already in your Vault", accent = WatchlistGold)
                    is AddItemOutcome.InTrash -> showToast("Found in Trash", actionLabel = "Restore", accent = WatchlistGold) {
                        restoreFromTrash(outcome.trashed.id)
                    }
                }
            }
        } else {
            openPlusSheet(prefilledSummary = summary.copy(mediaType = authoritativeType))
        }
    }

    // --- Plus Sheet (Add & Edit) ---
    fun openPlusSheet(editingItemId: String? = null, prefilledSummary: UnifiedMediaSummary? = null) {
        viewModelScope.launch {
            val draft = if (editingItemId == null && prefilledSummary == null) repo.getDraft() else null
            _providerSearchResults.value = emptyList()
            _plusCandidatePool.value = listOfNotNull(prefilledSummary)
            _plusSheet.value = PlusSheetState(
                isOpen = true,
                editingItemId = editingItemId,
                prefilledSummary = prefilledSummary,
                restoredDraft = draft
            )
            if (editingItemId == null && prefilledSummary != null && prefilledSummary.title.isNotBlank()) {
                hydratePlusCrossTabCandidates(prefilledSummary.title)
            }
            // Ensure real per-season metadata is loaded when editing a series/anime straight from Home/Timeline
            if (editingItemId != null) {
                val item = activeItems.value.firstOrNull { it.id == editingItemId } ?: repo.getItemById(editingItemId)
                if (item != null &&
                    item.source.lowercase() in setOf("tmdb", "anilist") &&
                    item.providerId.isNotBlank()
                ) {
                    val cachedRemote = _detailRemoteData.value
                    val matchesCachedRemote = cachedRemote?.summary?.let { remote ->
                        CanonicalMediaMatcher.canonicalKey(remote.source, remote.providerId) ==
                            CanonicalMediaMatcher.canonicalKey(item.source, item.providerId)
                    } == true
                    if (!matchesCachedRemote || cachedRemote.seasons.isEmpty()) {
                        fetchRemoteDetails(item.source, item.providerId, item.mediaType)
                    }
                }
            }
        }
        // Check for uncommitted Bulk Import draft on disk only when scanner is idle and empty
        val currentBulk = bulkImportScanner.state.value
        if (!currentBulk.isActiveOrPaused &&
            currentBulk.rawPastedText.isBlank() &&
            currentBulk.voiceChips.isEmpty() &&
            currentBulk.items.isEmpty() &&
            _bulkAvailableDraft.value == null
        ) {
            viewModelScope.launch {
                val saved = com.example.data.local.BulkImportDraftStore.load(getApplication())
                if (saved != null && saved.hasMeaningfulContent) {
                    _bulkAvailableDraft.value = saved
                }
            }
        }
    }

    // --- Bulk Import Scanner (hosted in viewModelScope — survives sheet close!) ---
    private var bulkDraftSaveJob: kotlinx.coroutines.Job? = null
    private val _bulkAvailableDraft = MutableStateFlow<com.example.data.local.BulkImportDraftStore.BulkDraftPayload?>(null)
    val bulkAvailableDraft: StateFlow<com.example.data.local.BulkImportDraftStore.BulkDraftPayload?> =
        _bulkAvailableDraft.asStateFlow()

    private val bulkImportScanner: com.example.domain.BulkImportScanner by lazy {
        com.example.domain.BulkImportScanner(
            scope = viewModelScope,
            aniList = repo.aniList,
            tmdb = repo.tmdb,
            posterWidthProvider = { tierConfig.value.posterCardWidth },
            onDraftDirty = { payload ->
                scheduleBulkDraftSave(payload)
            },
            onQueueEmptied = {
                bulkDraftSaveJob?.cancel()
                _bulkAvailableDraft.value = null
                viewModelScope.launch {
                    com.example.data.local.BulkImportDraftStore.clear(getApplication())
                }
            }
        )
    }
    val bulkScanState: StateFlow<com.example.domain.BulkScanUiState>
        get() = bulkImportScanner.state

    private val _bulkCommitBanner = MutableStateFlow<com.example.domain.BulkCommitBanner?>(null)
    val bulkCommitBanner: StateFlow<com.example.domain.BulkCommitBanner?> = _bulkCommitBanner.asStateFlow()

    private fun scheduleBulkDraftSave(payload: com.example.data.local.BulkImportDraftStore.BulkDraftPayload) {
        bulkDraftSaveJob?.cancel()
        bulkDraftSaveJob = viewModelScope.launch {
            delay(1_500L)
            com.example.data.local.BulkImportDraftStore.save(getApplication(), payload)
        }
    }

    fun updateBulkInputText(text: String) = bulkImportScanner.updateInputText(text)
    fun addBulkVoiceChips(phrases: List<String>) = bulkImportScanner.addVoiceChips(phrases)
    fun updateBulkVoiceChip(index: Int, text: String) = bulkImportScanner.updateVoiceChip(index, text)
    fun splitBulkVoiceChip(index: Int) = bulkImportScanner.splitVoiceChip(index)
    fun removeBulkVoiceChip(index: Int) = bulkImportScanner.removeVoiceChip(index)

    fun clearBulkImportAll() {
        bulkDraftSaveJob?.cancel()
        bulkImportScanner.clearAllInput()
        _bulkAvailableDraft.value = null
        _bulkCommitBanner.value = null
        viewModelScope.launch {
            com.example.data.local.BulkImportDraftStore.clear(getApplication())
        }
    }

    fun startBulkScan() {
        bulkImportScanner.startScan(
            activeItems = activeItems.value,
            localCachePool = _plusCandidatePool.value
        )
    }

    fun pauseBulkScan() = bulkImportScanner.pauseScan()

    fun resumeBulkScan() {
        bulkImportScanner.resumeScan(
            activeItems = activeItems.value,
            localCachePool = _plusCandidatePool.value
        )
    }

    fun stopBulkScan() = bulkImportScanner.stopScan()

    /** Reads & parses a user-selected TXT/CSV/MAL XML/AniList JSON file strictly off the UI thread. */
    suspend fun parseBulkFileUri(uri: android.net.Uri): com.example.domain.BulkFileImporter.ImportResult =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val resolver = getApplication<android.app.Application>().contentResolver
            val displayName = runCatching {
                resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()
            val mimeType = runCatching { resolver.getType(uri) }.getOrNull()
            val stream = runCatching { resolver.openInputStream(uri) }.getOrNull()
                ?: return@withContext com.example.domain.BulkFileImporter.ImportResult.Error(
                    "Couldn't open that file. Please try again."
                )
            stream.use { input ->
                com.example.domain.BulkFileImporter.parseStream(
                    inputStream = input,
                    fileName = displayName,
                    mimeType = mimeType,
                    activeVaultItems = activeItems.value,
                    trashedVaultItems = trashItems.value
                )
            }
        }

    fun applyBulkFileImport(
        result: com.example.domain.BulkFileImporter.ImportResult.Success,
        replaceExisting: Boolean
    ) {
        bulkImportScanner.applyImportedFileLines(
            formattedLines = result.formattedLines,
            richEntries = result.entries,
            replaceExisting = replaceExisting,
            summaryMessage = result.summaryMessage,
            cappedOutCount = result.cappedOutCount
        )
    }

    fun retryFailedBulkItems() {
        bulkImportScanner.retryFailedItems(
            activeItems = activeItems.value,
            localCachePool = _plusCandidatePool.value
        )
    }

    fun resumeBulkDraft() {
        val draft = _bulkAvailableDraft.value ?: return
        bulkImportScanner.restoreDraftPayload(draft, activeItems.value)
        _bulkAvailableDraft.value = null
    }

    fun discardBulkDraft() {
        bulkDraftSaveJob?.cancel()
        _bulkAvailableDraft.value = null
        viewModelScope.launch {
            com.example.data.local.BulkImportDraftStore.clear(getApplication())
        }
    }

    fun toggleBulkSelect(itemId: String) = bulkImportScanner.toggleItemSelected(itemId)
    fun toggleBulkStackSelected(memberIds: Set<String>) = bulkImportScanner.toggleStackSelected(memberIds)
    fun selectAllBulkInTab(tab: com.example.domain.BulkReviewTab) = bulkImportScanner.selectAllInTab(tab)
    fun selectVerifiedBulkOnly(tab: com.example.domain.BulkReviewTab) = bulkImportScanner.selectVerifiedOnly(tab)
    fun selectAllBulkInShows(
        tab: com.example.domain.BulkReviewTab,
        showsSubChip: com.example.domain.BulkShowsSubChip
    ) = bulkImportScanner.selectAllInTab(tab, showsSubChip)
    fun selectVerifiedBulkInShows(
        tab: com.example.domain.BulkReviewTab,
        showsSubChip: com.example.domain.BulkShowsSubChip
    ) = bulkImportScanner.selectVerifiedOnly(tab, showsSubChip)
    fun toggleBulkContentRule(
        tab: com.example.domain.BulkReviewTab,
        showsSubChip: com.example.domain.BulkShowsSubChip,
        category: com.example.domain.BulkContentCategory,
        enabled: Boolean
    ) = bulkImportScanner.toggleContentRule(
        tab = tab,
        showsSubChip = showsSubChip,
        category = category,
        enabled = enabled,
        blueprintCatalog = _blueprintCatalog.value,
        activeItems = activeItems.value
    )
    fun resetBulkContentRules(
        tab: com.example.domain.BulkReviewTab,
        showsSubChip: com.example.domain.BulkShowsSubChip
    ) = bulkImportScanner.resetContentRules(tab, showsSubChip)
    fun dismissBulkDeltaToast() = bulkImportScanner.dismissDeltaToast()
    fun applyBulkBatchStatus(requestedStatus: String) = bulkImportScanner.applyBatchStatusToSelected(requestedStatus)
    fun switchBulkCandidate(itemId: String, candidate: com.example.domain.BulkCandidate) =
        bulkImportScanner.switchCandidate(itemId, candidate, activeItems.value)

    fun applyBulkSwitchSelections(itemId: String, candidates: List<com.example.domain.BulkCandidate>) {
        if (candidates.isEmpty()) return
        bulkImportScanner.applySwitchSelections(itemId, candidates, activeItems.value)
    }

    fun refreshBulkVaultMatches() {
        bulkImportScanner.refreshVaultMatches(activeItems.value)
    }

    fun addBulkSwitchSelectionsNow(
        itemId: String,
        candidates: List<com.example.domain.BulkCandidate>
    ) {
        if (candidates.isEmpty()) return
        val distinct = candidates.distinctBy { "${it.providerKey}:${it.mediaKind.name}" }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val createdIds = mutableListOf<String>()
            val addedViews = mutableListOf<VaultWorkView>()
            val addedByKind = linkedMapOf<String, Int>()
            var skippedDuplicates = 0
            for (cand in distinct) {
                val coreType = cand.mediaKind.coreMediaType
                val summaryForAdd = cand.summary.copy(
                    mediaType = coreType,
                    originCountry = when (cand.mediaKind) {
                        com.example.ui.components.SmartDraftMediaKind.KDRAMA,
                        com.example.ui.components.SmartDraftMediaKind.MANHWA -> "KR"
                        else -> cand.summary.originCountry
                    }
                )
                when (val outcome = repo.addFromSummary(summaryForAdd, status = "watchlist")) {
                    is AddItemOutcome.Added -> {
                        createdIds += outcome.item.id
                        addedViews += outcome.item
                        addedByKind[cand.mediaKind.label] = (addedByKind[cand.mediaKind.label] ?: 0) + 1
                    }
                    is AddItemOutcome.Duplicate,
                    is AddItemOutcome.InTrash -> skippedDuplicates++
                }
            }
            if (addedViews.isNotEmpty()) {
                runCatching {
                    com.example.platform.ReleaseDropAlertScheduler.syncUpcomingAlerts(
                        context = getApplication(),
                        items = activeItems.value + addedViews,
                        masterEnabled = _notifOn.value,
                        mutedItemIds = _mutedReleaseItemIds.value
                    )
                }
            }
            // Refresh matching queue rows immediately so Switch Match / Review show In Vault & unchecked
            bulkImportScanner.refreshVaultMatches(activeItems.value + addedViews)
            val breakdown = addedByKind.entries.joinToString(", ") { (k, v) -> "$v $k" }
            val msg = buildString {
                if (createdIds.isNotEmpty()) {
                    append("Added ${createdIds.size} ")
                    append(if (createdIds.size == 1) "title" else "titles")
                    if (breakdown.isNotBlank()) append(" ($breakdown)")
                } else {
                    append("Already in your Vault")
                }
                if (skippedDuplicates > 0 && createdIds.isNotEmpty()) append(" · $skippedDuplicates skipped")
            }
            if (createdIds.isNotEmpty()) {
                val snapshot = com.example.domain.BulkCommitUndoSnapshot(
                    createdVaultIds = createdIds.toList(),
                    enqueuedTimelineKeys = emptySet(),
                    restoredDraftItems = emptyList(),
                    skippedDuplicates = skippedDuplicates
                )
                _bulkCommitBanner.value = com.example.domain.BulkCommitBanner(
                    message = msg,
                    createdIds = createdIds,
                    isUndone = false,
                    undoSnapshot = snapshot
                )
                showToast(msg, actionLabel = "Undo", isUndo = true, accent = CompletedMint) {
                    undoLastBulkCommit()
                }
            } else {
                showToast(msg, accent = WatchlistGold)
            }
        }
    }

    fun quickAddFromBulkPreview(summary: UnifiedMediaSummary) {
        if (!actionMutex.tryAcquire()) return
        val existing = CanonicalMediaMatcher.findMatch(activeItems.value, summary)
        if (existing != null) {
            showToast("Already in your Vault", accent = WatchlistGold)
            bulkImportScanner.refreshVaultMatches(activeItems.value)
            return
        }
        val authoritativeType = ContentClassifierAndRuntimeResolver.resolveMediaType(
            source = summary.source,
            rawType = summary.mediaType,
            rawFormat = summary.providerFormat,
            durationMin = summary.runtimeMin,
            fallbackMediaType = summary.mediaType
        )
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            when (val outcome = repo.addFromSummary(summary.copy(mediaType = authoritativeType), status = "watchlist")) {
                is AddItemOutcome.Added -> {
                    runCatching {
                        com.example.platform.ReleaseDropAlertScheduler.syncUpcomingAlerts(
                            context = getApplication(),
                            items = activeItems.value + outcome.item,
                            masterEnabled = _notifOn.value,
                            mutedItemIds = _mutedReleaseItemIds.value
                        )
                    }
                    bulkImportScanner.refreshVaultMatches(activeItems.value + outcome.item)
                    showToast("Added ${summary.title}", accent = CompletedMint)
                }
                is AddItemOutcome.Duplicate -> {
                    bulkImportScanner.refreshVaultMatches(activeItems.value)
                    showToast("Already in your Vault", accent = WatchlistGold)
                }
                is AddItemOutcome.InTrash -> {
                    showToast("Found in Trash", actionLabel = "Restore", accent = WatchlistGold) {
                        restoreFromTrash(outcome.trashed.id)
                    }
                }
            }
        }
    }

    suspend fun loadBulkFranchiseAlternatives(
        item: com.example.domain.BulkScannedItem
    ): com.example.domain.BulkFranchiseLookupResult =
        bulkImportScanner.loadFranchiseAlternatives(item, activeItems.value)

    fun addBulkSiblingSeasonCard(
        sourceItemId: String,
        option: com.example.domain.BulkSeasonOption
    ) = bulkImportScanner.addSiblingSeasonCard(sourceItemId, option, activeItems.value)

    fun updateBulkItemDraft(
        itemId: String,
        nextKind: com.example.ui.components.SmartDraftMediaKind,
        nextStatus: String,
        nextProgress: Int,
        nextVolume: Int,
        nextSeasons: List<Int>,
        replacementCandidate: com.example.domain.BulkCandidate? = null
    ) = bulkImportScanner.updateItemDraft(
        itemId = itemId,
        nextKind = nextKind,
        nextStatus = nextStatus,
        nextProgress = nextProgress,
        nextVolume = nextVolume,
        nextSeasons = nextSeasons,
        replacementCandidate = replacementCandidate,
        activeItems = activeItems.value
    )

    fun dismissBulkCommitBanner() {
        _bulkCommitBanner.value = null
    }

    // --- Isolated Bulk Import Read-Only DetailsScreen Preview Stack (never mutates normal _backStack) ---
    data class BulkPreviewTarget(
        val summary: UnifiedMediaSummary,
        val switchItemId: String? = null
    )

    private val _bulkPreviewStack = MutableStateFlow<List<BulkPreviewTarget>>(emptyList())
    val bulkPreviewStack: StateFlow<List<BulkPreviewTarget>> = _bulkPreviewStack.asStateFlow()

    private val _bulkPreviewRemoteData = MutableStateFlow<UnifiedMediaDetails?>(null)
    val bulkPreviewRemoteData: StateFlow<UnifiedMediaDetails?> = _bulkPreviewRemoteData.asStateFlow()

    private val _bulkPreviewLoading = MutableStateFlow(false)
    val bulkPreviewLoading: StateFlow<Boolean> = _bulkPreviewLoading.asStateFlow()

    private val _bulkPreviewError = MutableStateFlow<String?>(null)
    val bulkPreviewError: StateFlow<String?> = _bulkPreviewError.asStateFlow()

    private var bulkPreviewFetchJob: Job? = null
    private val bulkPreviewDetailsCache = object : LinkedHashMap<String, UnifiedMediaDetails>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, UnifiedMediaDetails>?): Boolean =
            size > 24
    }

    fun openBulkPreview(summary: UnifiedMediaSummary, switchItemId: String? = null) {
        _bulkPreviewStack.value = listOf(BulkPreviewTarget(summary = summary, switchItemId = switchItemId))
        loadBulkPreviewDetails(summary)
    }

    fun pushBulkPreviewRelation(summary: UnifiedMediaSummary) {
        val current = _bulkPreviewStack.value
        val activeSwitchId = current.lastOrNull()?.switchItemId
        _bulkPreviewStack.value = current + BulkPreviewTarget(summary = summary, switchItemId = activeSwitchId)
        loadBulkPreviewDetails(summary)
    }

    fun popBulkPreview() {
        val current = _bulkPreviewStack.value
        if (current.isEmpty()) return
        val next = current.dropLast(1)
        _bulkPreviewStack.value = next
        val top = next.lastOrNull()
        if (top == null) {
            bulkPreviewFetchJob?.cancel()
            _bulkPreviewRemoteData.value = null
            _bulkPreviewLoading.value = false
            _bulkPreviewError.value = null
        } else {
            loadBulkPreviewDetails(top.summary)
        }
    }

    fun clearBulkPreview() {
        bulkPreviewFetchJob?.cancel()
        _bulkPreviewStack.value = emptyList()
        _bulkPreviewRemoteData.value = null
        _bulkPreviewLoading.value = false
        _bulkPreviewError.value = null
    }

    fun retryBulkPreview() {
        val top = _bulkPreviewStack.value.lastOrNull()?.summary ?: return
        loadBulkPreviewDetails(top)
    }

    fun useActiveBulkPreviewMatch() {
        val top = _bulkPreviewStack.value.lastOrNull() ?: return
        val targetItemId = top.switchItemId ?: return
        val remote = _bulkPreviewRemoteData.value?.summary
        val chosenSummary = if (remote != null &&
            CanonicalMediaMatcher.canonicalKey(remote.source, remote.providerId) ==
            CanonicalMediaMatcher.canonicalKey(top.summary.source, top.summary.providerId)
        ) {
            remote
        } else {
            top.summary
        }
        val kind = com.example.ui.components.resolveSmartDraftMediaKind(
            mediaType = chosenSummary.mediaType,
            originCountry = chosenSummary.originCountry,
            genres = chosenSummary.genres,
            providerFormat = chosenSummary.providerFormat
        )
        val year = chosenSummary.releaseDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
        switchBulkCandidate(
            itemId = targetItemId,
            candidate = com.example.domain.BulkCandidate(
                summary = chosenSummary,
                mediaKind = kind,
                confidence = 0.96f,
                year = year
            )
        )
        clearBulkPreview()
    }

    private fun loadBulkPreviewDetails(summary: UnifiedMediaSummary) {
        bulkPreviewFetchJob?.cancel()
        _bulkPreviewError.value = null
        val key = CanonicalMediaMatcher.canonicalKey(summary.source, summary.providerId)
        val cached = synchronized(bulkPreviewDetailsCache) { bulkPreviewDetailsCache[key] }
        if (cached != null) {
            _bulkPreviewRemoteData.value = cached
            _bulkPreviewLoading.value = false
            return
        }
        _bulkPreviewRemoteData.value = null
        if (summary.providerId.isBlank() || summary.source.equals("custom", ignoreCase = true)) {
            _bulkPreviewLoading.value = false
            return
        }
        _bulkPreviewLoading.value = true
        bulkPreviewFetchJob = viewModelScope.launch {
            val width = tierConfig.value.posterDetailWidth
            when (val res = repo.loadDetailsWithCache(summary.source, summary.providerId, summary.mediaType, width)) {
                is ProviderResult.Success -> {
                    synchronized(bulkPreviewDetailsCache) {
                        bulkPreviewDetailsCache[key] = res.data
                    }
                    val stillTop = _bulkPreviewStack.value.lastOrNull()?.summary
                    if (stillTop != null && CanonicalMediaMatcher.canonicalKey(stillTop.source, stillTop.providerId) == key) {
                        _bulkPreviewRemoteData.value = res.data
                        _bulkPreviewError.value = null
                    }
                }
                is ProviderResult.Error -> {
                    val stillTop = _bulkPreviewStack.value.lastOrNull()?.summary
                    if (stillTop != null && CanonicalMediaMatcher.canonicalKey(stillTop.source, stillTop.providerId) == key) {
                        _bulkPreviewRemoteData.value = null
                        _bulkPreviewError.value = res.message.ifBlank { "Couldn't load details right now." }
                    }
                }
            }
            _bulkPreviewLoading.value = false
        }
    }

    /**
     * Guarded Bulk Commit on Dispatchers.IO:
     * - Calls `repo.addItem(...)` directly => ZERO Gemini / Auto-Recap calls (`suppressAutoRecap = true`).
     * - Handles partial multi-season duplicates cleanly & records EVERY created ID for batch Undo.
     * - Fires ONE coalesced ReleaseDropAlertScheduler.syncUpcomingAlerts pass after the batch loop.
     * - Keeps uncommitted items in the queue (`Keep Remaining`).
     */
    fun commitBulkSelected(onlyVerified: Boolean = false) {
        val snapshot = bulkImportScanner.state.value.items
        val targets = if (onlyVerified) {
            snapshot.filter { it.bucket == com.example.domain.BulkMatchBucket.AUTO_MATCHED && it.selectedCandidate != null }
        } else {
            snapshot.filter { it.selected && it.isSelectable }
        }
        if (targets.isEmpty()) return

        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val now = NovaTextUtils.utcNowMs()
            val createdIds = mutableListOf<String>()
            val committedDraftIds = mutableSetOf<String>()
            val addedByKind = linkedMapOf<String, Int>()
            var skippedDuplicates = 0
            val addedViews = mutableListOf<VaultWorkView>()

            for (item in targets) {
                val cand = item.selectedCandidate ?: continue
                val summary = cand.summary
                val mediaKind = item.mediaKind
                val coreType = mediaKind.coreMediaType
                val draftState = com.example.ui.components.SmartDraftReducer.applyManualStatus(
                    item.toSmartDraftState(),
                    item.status
                ).state
                val finalStatus = draftState.status
                val safeProgress = if (draftState.isUnreleased) 0 else item.progress.coerceAtLeast(0).let { p ->
                    val cap = draftState.maxAvailable
                    if (cap != null && cap >= 0) p.coerceAtMost(cap) else p
                }

                // Distinguish AniList separate-work seasons vs TMDB single-show seasons
                val isAniListMulti = summary.source.equals("anilist", ignoreCase = true) &&
                    !mediaKind.isReading &&
                    mediaKind != com.example.ui.components.SmartDraftMediaKind.MOVIE &&
                    item.selectedSeasons.size > 1

                val seasonList = if (isAniListMulti) item.selectedSeasons.sorted() else listOf(item.selectedSeasons.firstOrNull() ?: 1)
                var itemCreatedAny = false
                var itemHadDuplicate = false

                for ((sIdx, seasonNum) in seasonList.withIndex()) {
                    val matchedSeasonCand = if (isAniListMulti) {
                        item.candidates.firstOrNull {
                            it.summary.source.equals("anilist", ignoreCase = true) &&
                                it.summary.seasonNumber == seasonNum
                        }
                    } else null
                    val sSummary = matchedSeasonCand?.summary ?: summary
                    val seasonTitle = when {
                        matchedSeasonCand != null -> matchedSeasonCand.summary.title
                        isAniListMulti && seasonNum > 1 -> "${sSummary.title} Season $seasonNum"
                        else -> sSummary.title
                    }
                    val origin = when {
                        mediaKind == com.example.ui.components.SmartDraftMediaKind.KDRAMA ||
                            mediaKind == com.example.ui.components.SmartDraftMediaKind.MANHWA -> "KR"
                        else -> sSummary.originCountry.orEmpty()
                    }
                    val resolved = ContentClassifierAndRuntimeResolver.resolve(
                        mediaType = coreType,
                        providerFormat = sSummary.providerFormat,
                        originCountry = origin.ifBlank { null },
                        genres = sSummary.genres,
                        totalEpisodes = if (coreType == "movie") 1 else sSummary.totalEpisodes,
                        providerRuntimeMin = sSummary.runtimeMin,
                        userOverrideMin = null,
                        source = sSummary.source
                    )
                    val safeOngoing = if (coreType == "movie") false else sSummary.isOngoing
                    val effectivePid = if (isAniListMulti && matchedSeasonCand == null && sIdx > 0 && sSummary.providerId.isNotBlank()) {
                        "${sSummary.providerId}_s$seasonNum"
                    } else {
                        sSummary.providerId
                    }
                    val isMovie = coreType == "movie"
                    val isReading = mediaKind.isReading
                    val safeMovieMin = if (isMovie && !draftState.isUnreleased) {
                        if (finalStatus == "completed") resolved.runtimeMin else safeProgress.coerceAtMost(resolved.runtimeMin)
                    } else 0
                    val safeEp = when {
                        draftState.isUnreleased -> 0
                        isMovie -> safeMovieMin
                        !isReading -> safeProgress
                        else -> 0
                    }
                    val safeCh = if (isReading && !draftState.isUnreleased) safeProgress else 0
                    val (accA, accB) = if (!sSummary.accentHex.isNullOrBlank()) {
                        val base = ChameleonColor.parseHexOrNull(sSummary.accentHex)
                        if (base != null) {
                            ChameleonColor.toHex(ChameleonColor.calmAurora(base)) to
                                ChameleonColor.toHex(ChameleonColor.deterministicPair(seasonTitle).second)
                        } else {
                            val p = ChameleonColor.deterministicPair(seasonTitle)
                            ChameleonColor.toHex(p.first) to ChameleonColor.toHex(p.second)
                        }
                    } else {
                        val p = ChameleonColor.deterministicPair(seasonTitle)
                        ChameleonColor.toHex(p.first) to ChameleonColor.toHex(p.second)
                    }

                    val work = VaultWorkView.create(
                        id = UUID.randomUUID().toString(),
                        source = sSummary.source,
                        providerId = effectivePid,
                        mediaType = coreType,
                        title = NovaTextUtils.sanitizePlainText(seasonTitle),
                        titleNorm = NovaTextUtils.normalizeTitle(seasonTitle),
                        status = if (draftState.isUnreleased) "watchlist" else finalStatus,
                        isOngoing = safeOngoing,
                        airingStatus = sSummary.airingStatus,
                        airedCount = if (draftState.isUnreleased || isMovie) null else sSummary.nextAiringEp?.takeIf { it > 1 }?.minus(1),
                        season = seasonNum,
                        episode = safeEp,
                        totalEpisodes = when (coreType) {
                            "movie" -> 1
                            "anime", "series" -> sSummary.totalEpisodes
                            else -> null
                        },
                        chapter = safeCh,
                        volume = if (isReading) item.volume else 0,
                        totalChapters = if (isReading) sSummary.totalChapters else null,
                        watchCount = if (isMovie && finalStatus == "completed") 1 else 0,
                        runtimeMin = resolved.runtimeMin,
                        runtimeSource = resolved.runtimeSource,
                        runtimeUserOverride = null,
                        subtype = resolved.subtype,
                        originCountry = origin,
                        genresJson = if (sSummary.genres.isNotEmpty()) org.json.JSONArray(sSummary.genres).toString() else "[]",
                        studio = sSummary.studio,
                        releaseDate = sSummary.releaseDate,
                        hook = NovaTextUtils.buildHook(sSummary.synopsis),
                        synopsis = sSummary.synopsis,
                        publicRating = sSummary.publicRating,
                        posterUrl = sSummary.posterUrl,
                        backdropUrl = sSummary.backdropUrl?.takeIf { it.isNotBlank() && it != sSummary.posterUrl },
                        posterKind = if (sSummary.posterUrl.isNullOrBlank()) "generated" else "provider",
                        accentA = accA,
                        accentB = accB,
                        createdAt = now,
                        updatedAt = now,
                        lastProgressAt = now,
                        totalSeasons = sSummary.seasonCount
                    )
                    when (val outcome = repo.addItem(work)) {
                        is com.example.data.AddItemOutcome.Added -> {
                            createdIds += outcome.item.id
                            addedViews += outcome.item
                            itemCreatedAny = true
                            addedByKind[mediaKind.label] = (addedByKind[mediaKind.label] ?: 0) + 1
                        }
                        is com.example.data.AddItemOutcome.Duplicate,
                        is com.example.data.AddItemOutcome.InTrash -> {
                            skippedDuplicates++
                            itemHadDuplicate = true
                        }
                    }
                }
                if (itemCreatedAny || itemHadDuplicate) {
                    committedDraftIds += item.id
                }
            }

            // Compute ONLY the timeline enrichment keys that were NOT already queued before this commit
            val newlyEnqueuedTimelineKeys: Set<String> = if (addedViews.isNotEmpty()) {
                val catalog = _blueprintCatalog.value
                val existingKeys = com.example.domain.TimelineEnrichmentQueue.decodeQueue(
                    repo.getSetting(com.example.domain.TimelineEnrichmentQueue.KEY_QUEUE, "")
                ).map { it.franchiseKey.trim().lowercase() }.toSet()
                addedViews
                    .filter { it.source.lowercase() in setOf("anilist", "tmdb") && it.providerId.isNotBlank() }
                    .map { SmartIdentityEngine.resolveForItem(it, catalog).franchiseKey.trim().lowercase() }
                    .filter { it.isNotBlank() && it !in existingKeys }
                    .toSet()
            } else emptySet()

            // ONE coalesced release-alert sync + deduplicated sequential timeline enrichment enqueue after batch commit
            if (addedViews.isNotEmpty()) {
                runCatching {
                    com.example.platform.ReleaseDropAlertScheduler.syncUpcomingAlerts(
                        context = getApplication(),
                        items = activeItems.value + addedViews,
                        masterEnabled = _notifOn.value,
                        mutedItemIds = _mutedReleaseItemIds.value
                    )
                }
                enqueueTimelineEnrichmentForViews(addedViews)
            }

            // Snapshot exact committed review entries (matches, stacks, season picks, selections intact)
            // Rollback snapshot is intentionally in-memory for the active session (cleared on dismiss, new commit, or process death).
            val committedDraftSnapshot = targets.filter { it.id in committedDraftIds }

            // Keep Remaining in queue (deletes bulk_import_draft.json automatically when emptied!)
            bulkImportScanner.removeCommittedItems(committedDraftIds)

            val breakdown = addedByKind.entries.joinToString(", ") { (k, v) -> "$v $k" }
            val summaryMsg = buildString {
                if (createdIds.isNotEmpty()) {
                    append("Added ${createdIds.size} ")
                    append(if (createdIds.size == 1) "title" else "titles")
                    if (breakdown.isNotBlank()) append(" ($breakdown)")
                } else {
                    append("No new titles added")
                }
                if (skippedDuplicates > 0) append(" · $skippedDuplicates skipped")
            }
            if (createdIds.isNotEmpty()) {
                val undoSnapshot = com.example.domain.BulkCommitUndoSnapshot(
                    createdVaultIds = createdIds.toList(),
                    enqueuedTimelineKeys = newlyEnqueuedTimelineKeys,
                    restoredDraftItems = committedDraftSnapshot,
                    skippedDuplicates = skippedDuplicates
                )
                _bulkCommitBanner.value = com.example.domain.BulkCommitBanner(
                    message = summaryMsg,
                    createdIds = createdIds,
                    isUndone = false,
                    undoSnapshot = undoSnapshot
                )
                // Keep Undo visible and tappable even if the user closes the Bulk sheet or commits all items
                showToast(summaryMsg, actionLabel = "Undo", isUndo = true, accent = CompletedMint) {
                    undoLastBulkCommit()
                }
            } else {
                showToast(summaryMsg, accent = WatchlistGold)
            }
        }
    }

    /**
     * True rollback for the last Bulk commit (in-memory session snapshot, cleared on dismiss,
     * new commit, or process death):
     * - Permanently deletes ONLY the brand-new IDs inserted by that exact commit via `repo.deleteForever`
     *   (zero Trash clutter, zero `trashedKeys` / Ghost Memory entries, pre-existing Vault items untouched).
     * - Cancels scheduled `ReleaseDropAlertScheduler` alerts/alarms for those rolled-back IDs.
     * - Strips ONLY the timeline enrichment keys newly queued by that commit from `KEY_QUEUE`.
     * - Restores the committed `BulkScannedItem` entries straight back into Bulk Review with matches,
     *   stacks, season picks, and selections intact (zero API quota spent).
     */
    fun undoLastBulkCommit() {
        val banner = _bulkCommitBanner.value ?: return
        val snapshot = banner.undoSnapshot
        val idsToDelete = snapshot?.createdVaultIds?.ifEmpty { null } ?: banner.createdIds
        if (banner.isUndone || idsToDelete.isEmpty()) return
        // Immediately lock banner state to prevent double-taps during IO rollback
        _bulkCommitBanner.value = banner.copy(
            message = "Undoing ${idsToDelete.size} added ${if (idsToDelete.size == 1) "title" else "titles"}…",
            isUndone = true,
            undoSnapshot = null
        )
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val rolledBackIdSet = idsToDelete.toSet()
            idsToDelete.forEach { id ->
                runCatching {
                    com.example.platform.ReleaseDropAlertScheduler.cancelForItem(getApplication(), id)
                }
                runCatching { repo.deleteForever(id) }
            }
            if (snapshot != null && snapshot.enqueuedTimelineKeys.isNotEmpty()) {
                runCatching {
                    val existingQueue = com.example.domain.TimelineEnrichmentQueue.decodeQueue(
                        repo.getSetting(com.example.domain.TimelineEnrichmentQueue.KEY_QUEUE, "")
                    )
                    val remaining = existingQueue.filterNot {
                        it.franchiseKey.trim().lowercase() in snapshot.enqueuedTimelineKeys
                    }
                    if (remaining.size != existingQueue.size) {
                        repo.setSetting(
                            com.example.domain.TimelineEnrichmentQueue.KEY_QUEUE,
                            com.example.domain.TimelineEnrichmentQueue.encodeQueue(remaining)
                        )
                    }
                }
            }
            val liveWithoutRolledBack = activeItems.value.filterNot { it.id in rolledBackIdSet }
            if (snapshot != null && snapshot.restoredDraftItems.isNotEmpty()) {
                bulkImportScanner.restoreCommittedItems(snapshot.restoredDraftItems, liveWithoutRolledBack)
            } else {
                bulkImportScanner.refreshVaultMatches(liveWithoutRolledBack)
            }
            val restoredCount = snapshot?.restoredDraftItems?.size ?: 0
            val msg = buildString {
                append("Rolled back ${idsToDelete.size} ")
                append(if (idsToDelete.size == 1) "title" else "titles")
                if (restoredCount > 0) append(" · returned to review")
            }
            _bulkCommitBanner.value = com.example.domain.BulkCommitBanner(
                message = msg,
                createdIds = emptyList(),
                isUndone = true,
                undoSnapshot = null
            )
            showToast(msg, accent = WatchlistGold)
        }
    }

    /** Kept as safe no-op alias for binary/signature compatibility; Undo is a single-direction rollback. */
    fun redoLastBulkCommit() = Unit

    fun closePlusSheet() {
        plusSearchJob?.cancel()
        plusHydrateJob?.cancel()
        plusSearchGeneration++
        _plusSheet.value = PlusSheetState(isOpen = false)
        _providerSearchResults.value = emptyList()
        _plusSearchLoading.value = false
        _plusSearchCompletedQuery.value = ""
        _plusCandidatePool.value = emptyList()
    }

    fun clearPlusSuggestions() {
        plusSearchJob?.cancel()
        plusSearchGeneration++
        _providerSearchResults.value = emptyList()
        _plusSearchLoading.value = false
        _plusSearchCompletedQuery.value = ""
    }

    fun searchForPlusSheet(query: String) {
        plusSearchJob?.cancel()
        val generation = ++plusSearchGeneration
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _providerSearchResults.value = emptyList()
            _plusSearchLoading.value = false
            _plusSearchCompletedQuery.value = ""
            return
        }
        // Flip loading on immediately so the hairline rail + skeleton rows respond on the first keystroke
        _plusSearchLoading.value = true
        _plusSearchCompletedQuery.value = ""
        plusSearchJob = viewModelScope.launch {
            try {
                delay(280L)
                val found = executeSmartSearch(
                    query = trimmed,
                    categoryContext = "all",
                    posterWidth = tierConfig.value.posterCardWidth,
                    includeTmdb = true
                )
                if (generation != plusSearchGeneration) return@launch
                _providerSearchResults.value = found.take(24)
                _plusCandidatePool.value = (_plusCandidatePool.value + found)
                    .distinctBy { "${it.mediaType.lowercase()}|${CanonicalMediaMatcher.canonicalKey(it.source, it.providerId)}" }
                _plusSearchCompletedQuery.value = trimmed
                _plusSearchLoading.value = false
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (generation == plusSearchGeneration) {
                    _providerSearchResults.value = emptyList()
                    _plusSearchCompletedQuery.value = trimmed
                    _plusSearchLoading.value = false
                }
            }
        }
    }

    fun hydratePlusCrossTabCandidates(title: String) {
        val clean = title.trim()
        if (clean.length < 2) return
        plusHydrateJob?.cancel()
        plusHydrateJob = viewModelScope.launch {
            val found = executeSmartSearch(
                query = clean,
                categoryContext = "all",
                posterWidth = tierConfig.value.posterCardWidth,
                includeTmdb = true
            )
            _plusCandidatePool.value = (_plusCandidatePool.value + found)
                .distinctBy { "${it.mediaType.lowercase()}|${CanonicalMediaMatcher.canonicalKey(it.source, it.providerId)}" }
        }
    }

    fun saveDraft(title: String, mediaType: String, status: String, imagePath: String?) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val obj = JSONObject().apply {
                put("title", title)
                put("mediaType", mediaType)
                put("status", status)
            }
            repo.saveDraft(obj.toString(), imagePath)
        }
    }

    fun discardDraft() {
        viewModelScope.launch { repo.clearDraft() }
        _plusSheet.value = _plusSheet.value.copy(restoredDraft = null)
    }

    fun savePlusItem(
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
        airedCount: Int? = null,
        airingStatus: String = "unknown",
        statusExplicitOverride: Boolean = false,
        onSaved: (VaultWorkView?) -> Unit
    ) {
        if (!actionMutex.tryAcquire()) return
        val cleanTitle = NovaTextUtils.sanitizePlainText(title)
        if (cleanTitle.isEmpty()) return

        viewModelScope.launch {
            val now = NovaTextUtils.utcNowMs()
            val parsedTags = tagsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val normalizedType = ContentClassifierAndRuntimeResolver.resolveMediaType(
                source = source,
                rawType = mediaType,
                rawFormat = providerFormat,
                durationMin = providerRuntimeMin?.takeIf { mediaType == "movie" || providerFormat.equals("MOVIE", true) },
                fallbackMediaType = mediaType
            )

            if (editingItemId != null) {
                val existing = activeItems.value.firstOrNull { it.id == editingItemId }
                if (existing != null) {
                    val effectiveOrigin = if (source.equals("custom", ignoreCase = true)) {
                        originCountry
                    } else {
                        originCountry.ifBlank { existing.originCountry }
                    }
                    val effectiveGenres = genres.ifEmpty {
                        runCatching {
                            val arr = org.json.JSONArray(existing.genresJson)
                            List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
                        }.getOrDefault(emptyList())
                    }
                    val resolved = ContentClassifierAndRuntimeResolver.resolve(
                        mediaType = normalizedType,
                        providerFormat = providerFormat ?: if (existing.subtype == "anime_movie") "MOVIE" else null,
                        originCountry = effectiveOrigin,
                        network = existing.network,
                        genres = effectiveGenres,
                        totalEpisodes = if (normalizedType == "movie") 1 else totalEpisodes,
                        providerRuntimeMin = providerRuntimeMin ?: existing.runtimeMin.takeIf { existing.runtimeSource == "provider" },
                        userOverrideMin = runtimeOverrideMin,
                        source = source
                    )
                    val safeEditOngoing = if (normalizedType == "movie") false else isOngoing
                    val effectiveAiringStatus = if (airingStatus != "unknown") airingStatus else existing.airingStatus
                    val editTotal = if (normalizedType == "manga") totalChapters else totalEpisodes
                    val isEditUnreleased = TrackingEngine.isUnreleased(
                        airingStatus = effectiveAiringStatus,
                        isOngoing = safeEditOngoing,
                        airedCount = airedCount ?: existing.airedCount,
                        total = editTotal,
                        releaseDate = releaseDate.ifBlank { existing.releaseDate }
                    )
                    val (guardedStatus, blockedStatus) = TrackingEngine.enforceStatusTransition(
                        mediaType = normalizedType,
                        requestedStatus = status,
                        isOngoing = safeEditOngoing,
                        isUnreleased = isEditUnreleased
                    )
                    val clampedMovieMinutes = if (normalizedType == "movie") {
                        if (isEditUnreleased) 0
                        else ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(watchedMinutes, resolved.runtimeMin)
                    } else 0
                    val movieCompleted = !isEditUnreleased && normalizedType == "movie" && (
                        guardedStatus == "completed" || (resolved.runtimeMin > 0 && clampedMovieMinutes >= resolved.runtimeMin)
                    )
                    val finalStatus = when {
                        isEditUnreleased -> "watchlist"
                        normalizedType != "movie" -> guardedStatus
                        movieCompleted -> "completed"
                        clampedMovieMinutes > 0 && guardedStatus == "watchlist" -> "watching"
                        else -> guardedStatus
                    }
                    val finalMovieMinutes = if (isEditUnreleased) 0
                    else if (normalizedType == "movie" && movieCompleted && resolved.runtimeMin > 0) {
                        resolved.runtimeMin
                    } else clampedMovieMinutes

                    val effectiveCap = TrackingEngine.effectiveProgressCap(
                        mediaType = normalizedType,
                        airedCount = airedCount ?: existing.airedCount,
                        nextAiringEp = existing.nextAiringEp,
                        total = editTotal,
                        isOngoing = safeEditOngoing,
                        airingStatus = effectiveAiringStatus
                    )
                    val userLoweredProgressBelowTotal = !isEditUnreleased &&
                        normalizedType != "movie" &&
                        editTotal != null && editTotal > 0 &&
                        (if (normalizedType == "manga") chapter else episode) < editTotal
                    val effectiveFinalStatus = when {
                        isEditUnreleased -> "watchlist"
                        normalizedType != "movie" && finalStatus == "completed" && userLoweredProgressBelowTotal && !statusExplicitOverride -> {
                            val p = if (normalizedType == "manga") chapter else episode
                            if (p <= 0) "watchlist" else "watching"
                        }
                        else -> finalStatus
                    }
                    val completingNonMovieNow = !isEditUnreleased &&
                        normalizedType != "movie" &&
                        !safeEditOngoing &&
                        effectiveFinalStatus == "completed" &&
                        !userLoweredProgressBelowTotal
                    val rawEpisode = when {
                        isEditUnreleased -> 0
                        normalizedType == "movie" -> finalMovieMinutes
                        normalizedType == "anime" || normalizedType == "series" -> if (completingNonMovieNow) {
                            TrackingEngine.completedProgressFor(episode, totalEpisodes, effectiveCap)
                        } else {
                            episode
                        }
                        else -> 0
                    }
                    val rawChapter = if (!isEditUnreleased && normalizedType == "manga") {
                        if (completingNonMovieNow) {
                            TrackingEngine.completedProgressFor(chapter, totalChapters, effectiveCap)
                        } else {
                            chapter
                        }
                    } else 0
                    val exceededEpisodeCap = !isEditUnreleased && normalizedType in setOf("anime", "series") && effectiveCap != null && rawEpisode > effectiveCap
                    val exceededChapterCap = !isEditUnreleased && normalizedType == "manga" && effectiveCap != null && rawChapter > effectiveCap
                    val finalEpisode = if (isEditUnreleased) 0 else if (normalizedType in setOf("anime", "series") && effectiveCap != null) rawEpisode.coerceIn(0, effectiveCap) else rawEpisode
                    val finalChapter = if (isEditUnreleased) 0 else if (normalizedType == "manga" && effectiveCap != null) rawChapter.coerceIn(0, effectiveCap) else rawChapter
                    val triedTrackUnreleased = isEditUnreleased && (blockedStatus || episode > 0 || chapter > 0 || watchedMinutes > 0)

                    // Reset irrelevant fields safely when media type changes (D-37)
                    val updated = existing.withFields(
                        mediaType = normalizedType,
                        title = cleanTitle,
                        titleNorm = NovaTextUtils.normalizeTitle(cleanTitle),
                        status = effectiveFinalStatus,
                        isOngoing = safeEditOngoing,
                        airingStatus = effectiveAiringStatus,
                        airedCount = when {
                            isEditUnreleased -> null
                            normalizedType == "movie" -> null
                            normalizedType == "manga" -> airedCount ?: existing.airedCount
                            else -> effectiveCap ?: existing.airedCount
                        },
                        season = if (normalizedType == "series" || normalizedType == "anime") season else 1,
                        episode = finalEpisode,
                        totalEpisodes = when (normalizedType) {
                            "movie" -> 1
                            "anime", "series" -> totalEpisodes
                            else -> null
                        },
                        chapter = finalChapter,
                        volume = if (normalizedType == "manga") volume else 0,
                        totalChapters = if (normalizedType == "manga") totalChapters else null,
                        watchCount = if (!isEditUnreleased && normalizedType == "movie") {
                            if (movieCompleted) watchCount.coerceAtLeast(1) else 0
                        } else 0,
                        runtimeMin = resolved.runtimeMin,
                        runtimeSource = resolved.runtimeSource,
                        runtimeUserOverride = runtimeOverrideMin,
                        subtype = resolved.subtype,
                        originCountry = effectiveOrigin,
                        genresJson = if (effectiveGenres.isNotEmpty()) org.json.JSONArray(effectiveGenres).toString() else existing.genresJson,
                        posterUrl = posterUrl ?: existing.posterUrl,
                        posterKind = if (!posterUrl.isNullOrBlank() && !posterUrl.startsWith("http")) "custom" else existing.posterKind,
                        backdropUrl = backdropUrl ?: existing.backdropUrl,
                        accentA = accentHex?.takeIf { it.isNotBlank() } ?: existing.accentA,
                        publicRating = publicRating ?: existing.publicRating,
                        synopsis = synopsis.ifBlank { existing.synopsis },
                        studio = studio.ifBlank { existing.studio },
                        releaseDate = releaseDate.ifBlank { existing.releaseDate },
                        updatedAt = now,
                        lastProgressAt = now
                    )
                    repo.updateItemAndTags(updated, parsedTags.ifEmpty { null })
                    syncLinkedSystemsForItem(updated)
                    when {
                        triedTrackUnreleased -> showToast(
                            MediaTerminology.toastNotReleased(normalizedType, isSeason = isSeasonEntry(updated)),
                            accent = WatchlistGold
                        )
                        blockedStatus -> showToast(
                            MediaTerminology.toastOngoingCannotComplete(normalizedType),
                            accent = WatchlistGold
                        )
                        (exceededEpisodeCap || exceededChapterCap) && effectiveCap != null ->
                            showAiredLimitToast(effectiveCap, normalizedType, safeEditOngoing)
                        else -> showToast("Updated $cleanTitle", accent = CompletedMint)
                    }
                    onSaved(updated)
                    if (!saveAndAddAnother) closePlusSheet()
                    return@launch
                }
            }

            val resolved = ContentClassifierAndRuntimeResolver.resolve(
                mediaType = normalizedType,
                providerFormat = providerFormat,
                originCountry = originCountry.ifBlank { null },
                genres = genres,
                totalEpisodes = if (normalizedType == "movie") 1 else totalEpisodes,
                providerRuntimeMin = providerRuntimeMin,
                userOverrideMin = runtimeOverrideMin,
                source = source
            )
            val safeNewOngoing = if (normalizedType == "movie") false else isOngoing
            val newTotal = if (normalizedType == "manga") totalChapters else totalEpisodes
            val isNewUnreleased = TrackingEngine.isUnreleased(
                airingStatus = airingStatus,
                isOngoing = safeNewOngoing,
                airedCount = airedCount,
                total = newTotal,
                releaseDate = releaseDate
            )
            val (guardedNewStatus, blockedNewStatus) = TrackingEngine.enforceStatusTransition(
                mediaType = normalizedType,
                requestedStatus = status,
                isOngoing = safeNewOngoing,
                isUnreleased = isNewUnreleased
            )
            val clampedMovieMinutes = if (normalizedType == "movie") {
                if (isNewUnreleased) 0
                else ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(watchedMinutes, resolved.runtimeMin)
            } else 0
            val movieCompleted = !isNewUnreleased && normalizedType == "movie" && (
                guardedNewStatus == "completed" || (resolved.runtimeMin > 0 && clampedMovieMinutes >= resolved.runtimeMin)
            )
            val finalStatus = when {
                isNewUnreleased -> "watchlist"
                normalizedType != "movie" -> guardedNewStatus
                movieCompleted -> "completed"
                clampedMovieMinutes > 0 && guardedNewStatus == "watchlist" -> "watching"
                else -> guardedNewStatus
            }
            val finalMovieMinutes = if (isNewUnreleased) 0
            else if (normalizedType == "movie" && movieCompleted && resolved.runtimeMin > 0) {
                resolved.runtimeMin
            } else clampedMovieMinutes

            val (accA, accB) = if (!accentHex.isNullOrBlank()) {
                val base = ChameleonColor.parseHexOrNull(accentHex)
                if (base != null) {
                    ChameleonColor.toHex(ChameleonColor.calmAurora(base)) to
                        ChameleonColor.toHex(ChameleonColor.deterministicPair(cleanTitle).second)
                } else {
                    val p = ChameleonColor.deterministicPair(cleanTitle)
                    ChameleonColor.toHex(p.first) to ChameleonColor.toHex(p.second)
                }
            } else {
                val p = ChameleonColor.deterministicPair(cleanTitle)
                ChameleonColor.toHex(p.first) to ChameleonColor.toHex(p.second)
            }

            val newProgressCap = TrackingEngine.effectiveProgressCap(
                mediaType = normalizedType,
                airedCount = airedCount,
                nextAiringEp = null,
                total = newTotal,
                isOngoing = safeNewOngoing,
                airingStatus = airingStatus
            )
            val exceededNewEpisode = !isNewUnreleased && normalizedType in setOf("anime", "series") && newProgressCap != null && episode > newProgressCap
            val exceededNewChapter = !isNewUnreleased && normalizedType == "manga" && newProgressCap != null && chapter > newProgressCap
            val autoFillNew = !isNewUnreleased && normalizedType != "movie" && !safeNewOngoing && finalStatus == "completed"
            val safeNewEpisode = when {
                isNewUnreleased -> 0
                normalizedType == "movie" -> finalMovieMinutes
                normalizedType == "anime" || normalizedType == "series" -> {
                    val base = if (newProgressCap != null) episode.coerceIn(0, newProgressCap) else episode
                    if (autoFillNew) TrackingEngine.completedProgressFor(base, totalEpisodes, newProgressCap) else base
                }
                else -> 0
            }
            val safeNewChapter = if (!isNewUnreleased && normalizedType == "manga") {
                val base = if (newProgressCap != null) chapter.coerceIn(0, newProgressCap) else chapter
                if (autoFillNew) TrackingEngine.completedProgressFor(base, totalChapters, newProgressCap) else base
            } else 0
            val triedTrackNewUnreleased = isNewUnreleased && (blockedNewStatus || episode > 0 || chapter > 0 || watchedMinutes > 0)

            val newItem = VaultWorkView.create(
                id = UUID.randomUUID().toString(),
                source = source,
                providerId = providerId,
                mediaType = normalizedType,
                title = cleanTitle,
                titleNorm = NovaTextUtils.normalizeTitle(cleanTitle),
                status = finalStatus,
                isOngoing = safeNewOngoing,
                airingStatus = airingStatus,
                airedCount = if (isNewUnreleased || normalizedType == "movie") null else (airedCount ?: newProgressCap.takeIf { safeNewOngoing }),
                season = season,
                episode = safeNewEpisode,
                totalEpisodes = when (normalizedType) {
                    "movie" -> 1
                    "anime", "series" -> totalEpisodes
                    else -> null
                },
                chapter = safeNewChapter,
                volume = if (normalizedType == "manga") volume else 0,
                totalChapters = if (normalizedType == "manga") totalChapters else null,
                watchCount = if (!isNewUnreleased && normalizedType == "movie") {
                    if (movieCompleted) watchCount.coerceAtLeast(1) else 0
                } else 0,
                runtimeMin = resolved.runtimeMin,
                runtimeSource = resolved.runtimeSource,
                runtimeUserOverride = runtimeOverrideMin,
                subtype = resolved.subtype,
                originCountry = originCountry,
                genresJson = if (genres.isNotEmpty()) org.json.JSONArray(genres).toString() else "[]",
                studio = studio,
                releaseDate = releaseDate,
                hook = NovaTextUtils.buildHook(synopsis),
                synopsis = synopsis,
                publicRating = publicRating,
                posterUrl = posterUrl,
                backdropUrl = backdropUrl?.takeIf { it.isNotBlank() && it != posterUrl },
                posterKind = when {
                    posterUrl.isNullOrBlank() -> "generated"
                    posterUrl.startsWith("http") -> "provider"
                    else -> "custom"
                },
                accentA = accA,
                accentB = accB,
                createdAt = now,
                updatedAt = now,
                lastProgressAt = now
            )

            when (val outcome = repo.addItem(newItem, parsedTags)) {
                is AddItemOutcome.Added -> {
                    repo.clearDraft()
                    when {
                        triedTrackNewUnreleased -> showToast(
                            MediaTerminology.toastNotReleased(normalizedType, isSeason = isSeasonEntry(outcome.item)),
                            accent = WatchlistGold
                        )
                        blockedNewStatus -> showToast(
                            MediaTerminology.toastOngoingCannotComplete(normalizedType),
                            accent = WatchlistGold
                        )
                        (exceededNewEpisode || exceededNewChapter) && newProgressCap != null ->
                            showAiredLimitToast(newProgressCap, normalizedType, safeNewOngoing)
                        else -> showToast("Added $cleanTitle to Vault", accent = CompletedMint)
                    }
                    // Silently backfill MangaDex released chapters for newly added ongoing manga/manhwa with null count
                    if (normalizedType == "manga" && outcome.item.isOngoing && outcome.item.airedCount == null && outcome.item.totalChapters == null) {
                        viewModelScope.launch {
                            val mdInfo = repo.resolveMangaReleasedInfo(outcome.item.title)
                            val rel = mdInfo?.releasedChapters
                            if (rel != null && rel > 0) {
                                val tempSummary = UnifiedMediaSummary(
                                    source = outcome.item.source,
                                    providerId = outcome.item.providerId,
                                    mediaType = "manga",
                                    title = outcome.item.title,
                                    totalVolumes = mdInfo.totalVolumes,
                                    airingStatus = outcome.item.airingStatus,
                                    isOngoing = outcome.item.isOngoing
                                )
                                repo.syncItemFromProviderSummary(outcome.item.id, tempSummary, explicitAiredCount = rel)
                            }
                        }
                    }
                    syncLinkedSystemsForItem(outcome.item)
                    enqueueTimelineEnrichmentForViews(listOf(outcome.item))
                    onSaved(outcome.item)
                    if (!saveAndAddAnother) closePlusSheet()
                }
                is AddItemOutcome.Duplicate -> {
                    showToast("Already in your Vault", actionLabel = "Update it", accent = WatchlistGold) {
                        openPlusSheet(editingItemId = outcome.existing.id)
                    }
                    onSaved(null)
                }
                is AddItemOutcome.InTrash -> {
                    showToast("Found in Trash", actionLabel = "Restore", accent = WatchlistGold) {
                        restoreFromTrash(outcome.trashed.id)
                    }
                    onSaved(null)
                }
            }
        }
    }

    /** Downsample gallery photo safely to max 800px WebP (Blueprint 3.5, B-08). */
    suspend fun importGalleryPoster(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = getApplication<Application>().contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val maxDim = 800
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDim * 2 || bounds.outHeight / sampleSize > maxDim * 2) {
                sampleSize *= 2
            }
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sampleSize })
            } ?: return@withContext null

            val rotation = resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f

            val rotated = if (rotation != 0f) {
                val m = Matrix().apply { postRotate(rotation) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
            } else decoded

            val scale = minOf(1f, maxDim.toFloat() / maxOf(rotated.width, 1))
            val finalBitmap = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    rotated,
                    (rotated.width * scale).toInt().coerceAtLeast(1),
                    (rotated.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else rotated

            val dir = File(getApplication<Application>().filesDir, "posters").apply { mkdirs() }
            val outFile = File(dir, "custom_${UUID.randomUUID()}.webp")
            FileOutputStream(outFile).use { fos ->
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                finalBitmap.compress(format, 82, fos)
            }
            outFile.absolutePath
        }.getOrNull()
    }

    // --- Suggested Path Batch Add (Unified through centered obsidian TimelineBuilderOverlay!) ---
    fun addSuggestedPath(
        originItemId: String?,
        relations: List<UnifiedMediaSummary>,
        franchiseKey: String? = null,
        franchiseName: String? = null
    ) {
        val label = franchiseName?.takeIf { it.isNotBlank() }
            ?: relations.firstOrNull()?.title?.take(28)
            ?: "Story Timeline"
        val distinctSummaries = relations.distinctBy { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
        val resolvedIdentity = SmartIdentityEngine.resolve(label)
        val movieCount = distinctSummaries.count { it.mediaType.equals("movie", ignoreCase = true) }
        val preview = FranchisePlaylistPreview(
            universeKey = franchiseKey?.takeIf { it.isNotBlank() } ?: label.lowercase().replace(NON_ALNUM_REGEX, "_"),
            universeName = label,
            providerScope = distinctSummaries.firstOrNull()?.source?.uppercase() ?: "MIXED",
            emblem = resolvedIdentity.emblem,
            accentHex = "#67E8F9",
            monogram = resolvedIdentity.monogram,
            mainlineCount = (distinctSummaries.size - movieCount).coerceAtLeast(0),
            movieCount = movieCount,
            totalCanonCount = distinctSummaries.size,
            inVaultCount = 0,
            previewPosterUrls = distinctSummaries.mapNotNull { it.posterUrl?.takeIf { u -> u.isNotBlank() } }.take(4),
            canonSummaries = distinctSummaries
        )
        timelineBuildJob?.cancel()
        _timelineBuilderProgress.value = TimelineBuilderProgress(
            visible = true,
            franchiseName = label,
            progress = 0.08f,
            stageText = "Preparing $label...",
            currentStep = 1,
            totalSteps = 6
        )
        timelineBuildJob = viewModelScope.launch {
            try {
                _timelineBuilderProgress.value = _timelineBuilderProgress.value.copy(
                    progress = 0.20f,
                    stageText = "Adding verified steps to your Vault...",
                    currentStep = 2
                )
                var addedCount = 0
                val linkedIds = mutableListOf<String>()
                originItemId?.let { linkedIds.add(it) }
                val total = preview.canonSummaries.size.coerceAtLeast(1)
                preview.canonSummaries.forEachIndexed { idx, summary ->
                    when (val outcome = repo.addFromSummary(summary, status = "watchlist")) {
                        is AddItemOutcome.Added -> {
                            addedCount++
                            linkedIds.add(outcome.item.id)
                        }
                        is AddItemOutcome.Duplicate -> linkedIds.add(outcome.existing.id)
                        is AddItemOutcome.InTrash -> Unit
                    }
                    _timelineBuilderProgress.value = _timelineBuilderProgress.value.copy(
                        progress = 0.20f + 0.25f * ((idx + 1).toFloat() / total.toFloat())
                    )
                }

                _timelineBuilderProgress.value = _timelineBuilderProgress.value.copy(
                    progress = 0.50f,
                    stageText = "Checking episodes, fillers & upcoming slate...",
                    currentStep = 3
                )
                val catalog = _blueprintCatalog.value
                val bp = catalog.blueprints.firstOrNull {
                    it.key.equals(preview.universeKey, ignoreCase = true) ||
                        it.name.equals(preview.universeName, ignoreCase = true)
                }
                if (bp != null) {
                    val discovered = runCatching {
                        repo.discoverUpcomingForFranchise(bp.key, bp, forceRefresh = false)
                    }.getOrDefault(emptyList())
                    if (discovered.isNotEmpty()) {
                        _discoveredUpcomingByUniverse.value = _discoveredUpcomingByUniverse.value + (bp.key to discovered)
                    }
                }

                _timelineBuilderProgress.value = _timelineBuilderProgress.value.copy(
                    progress = 0.68f,
                    stageText = "Verifying posters & season counts...",
                    currentStep = 4
                )
                val targetsNeedingPoster = activeItems.value
                    .filter { it.id in linkedIds && (it.posterUrl.isNullOrBlank() || it.airedCount == null || it.isOngoing) }
                    .take(6)
                targetsNeedingPoster.forEachIndexed { idx, item ->
                    runCatching { repo.hydrateArtworkAndSeasons(item, tierConfig.value.posterDetailWidth) }
                    _timelineBuilderProgress.value = _timelineBuilderProgress.value.copy(
                        progress = 0.68f + 0.16f * ((idx + 1).toFloat() / targetsNeedingPoster.size.coerceAtLeast(1).toFloat())
                    )
                }
                val remainingIds = linkedIds.filterNot { id -> targetsNeedingPoster.any { it.id == id } }
                if (remainingIds.isNotEmpty()) {
                    hydrateItemsArtworkAndSeasons(remainingIds)
                }

                _timelineBuilderProgress.value = _timelineBuilderProgress.value.copy(
                    progress = 0.88f,
                    stageText = "Linking watch order & verifying franchise logo...",
                    currentStep = 5
                )
                for (i in 0 until linkedIds.size - 1) {
                    repo.linkItems(linkedIds[i], linkedIds[i + 1], "suggested_path")
                }
                if (bp != null) {
                    val logo = runCatching { repo.loadFranchiseLogoCached(bp.key, bp, null) }.getOrNull()
                    if (!logo.isNullOrBlank()) {
                        _franchiseLogos.value = _franchiseLogos.value + (bp.key.lowercase() to logo) + (bp.name.lowercase() to logo)
                    }
                }

                _timelineBuilderProgress.value = _timelineBuilderProgress.value.copy(
                    progress = 1.0f,
                    stageText = "Ready!",
                    currentStep = 6
                )
                delay(160L)
                _timelineBuilderProgress.value = TimelineBuilderProgress()
                showToast(
                    if (addedCount > 0) "Added $addedCount titles in order" else "All titles already in your Vault",
                    accent = CompletedMint
                )
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                _timelineBuilderProgress.value = TimelineBuilderProgress()
                showToast("Saved entries are safe. Retry when online.", accent = WatchlistGold)
            }
        }
    }

    // --- Settings Persistence ---
    fun setTierPreference(pref: TierPreference) {
        _tierPref.value = pref
        viewModelScope.launch { repo.setSetting(NovaRepository.KEY_TIER_PREF, pref.key) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        _hapticsEnabled.value = enabled
        viewModelScope.launch { repo.setSetting(NovaRepository.KEY_HAPTICS_ON, enabled.toString()) }
    }

    fun setSpoilerShatterSoundEnabled(enabled: Boolean) {
        _spoilerShatterSoundEnabled.value = enabled
        viewModelScope.launch { repo.setSetting("spoiler_shatter_sound_on", enabled.toString()) }
    }

    fun setToastSpeed(speed: ToastSpeed) {
        _toastSpeed.value = speed
        viewModelScope.launch { repo.setSetting(NovaRepository.KEY_TOAST_SPEED, speed.key) }
    }

    fun setRemindersOn(on: Boolean) {
        _remindersOn.value = on
        viewModelScope.launch { repo.setSetting(NovaRepository.KEY_REMINDERS_ON, on.toString()) }
    }

    fun setAutoPauseOn(on: Boolean) {
        _autoPauseOn.value = on
        viewModelScope.launch {
            repo.setSetting(NovaRepository.KEY_AUTOPAUSE_ON, on.toString())
            if (on) {
                runCatching { repo.runInactivityLifecycleSweep() }
            }
        }
    }

    fun runLifecycleSweepNow() {
        if (!_autoPauseOn.value) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repo.runInactivityLifecycleSweep() }
        }
    }

    fun setNotifOn(on: Boolean) {
        _notifOn.value = on
        viewModelScope.launch {
            repo.setSetting(NovaRepository.KEY_NOTIF_ON, on.toString())
            val ctx = getApplication<Application>()
            if (on) {
                com.example.platform.VaultVerificationWorker.schedulePeriodic(ctx)
                com.example.platform.ReleaseDropAlertScheduler.syncUpcomingAlerts(
                    context = ctx,
                    items = activeItems.value,
                    masterEnabled = true,
                    mutedItemIds = _mutedReleaseItemIds.value
                )
            } else {
                com.example.platform.ReleaseDropAlertScheduler.cancelAllPending(
                    context = ctx,
                    extraItemIds = activeItems.value.map { it.id }
                )
            }
        }
    }

    fun toggleReleaseMute(itemId: String, itemTitle: String) {
        val current = _mutedReleaseItemIds.value.toMutableSet()
        val nowMuted = if (itemId in current) {
            current.remove(itemId)
            false
        } else {
            current.add(itemId)
            true
        }
        val updated = current.toSet()
        _mutedReleaseItemIds.value = updated
        viewModelScope.launch {
            repo.setSetting(
                com.example.domain.UpcomingReleasesEngine.KEY_MUTED_RELEASE_IDS,
                com.example.domain.UpcomingReleasesEngine.encodeMutedItemIds(updated)
            )
            val ctx = getApplication<Application>()
            if (nowMuted) {
                com.example.platform.ReleaseDropAlertScheduler.cancelForItem(ctx, itemId)
                showToast("Alerts muted for $itemTitle")
            } else {
                com.example.platform.ReleaseDropAlertScheduler.syncUpcomingAlerts(
                    context = ctx,
                    items = activeItems.value,
                    masterEnabled = _notifOn.value,
                    mutedItemIds = updated
                )
                showToast("Alerts on for $itemTitle")
            }
        }
    }

    fun refreshUpcomingReleasesIfStale(force: Boolean = false) {
        val last = _ongoingLastRunAt.value ?: 0L
        val ageMs = NovaTextUtils.utcNowMs() - last
        if (!force && ageMs < 30L * 60_000L) return
        com.example.platform.VaultVerificationWorker.enqueueVerifyNow(getApplication())
        showToast("Checking upcoming schedule…")
    }

    fun setStatusNotifEnabled(status: String, enabled: Boolean) {
        val norm = status.lowercase()
        _statusNotifPrefs.value = _statusNotifPrefs.value.toMutableMap().apply { put(norm, enabled) }
        viewModelScope.launch { repo.setStatusNotifEnabled(norm, enabled) }
    }

    fun runReleaseRadarCheckNow() {
        com.example.platform.VaultVerificationWorker.enqueueVerifyNow(getApplication())
        showToast("Checking ongoing episodes & saved franchises…", accent = FrostCyan)
    }

    fun setTimelineSagaNotifOn(on: Boolean) {
        _timelineSagaNotifOn.value = on
        viewModelScope.launch { repo.setTimelineSagaNotifEnabled(on) }
    }

    fun openTimelineByKey(franchiseKey: String) {
        if (franchiseKey.isBlank()) return
        _timelineOrderMode.value = TimelineOrderMode.MY_ORDER
        _pendingTimelineFocusKey.value = franchiseKey
        _currentTab.value = NovaTab.TIMELINES
        _backStack.value = emptyList()
    }

    fun ensureFranchiseLogosLoaded(catalog: StoryBlueprintCatalog = _blueprintCatalog.value) {
        viewModelScope.launch(Dispatchers.IO) {
            val items = activeItems.value
            val currentMap = _franchiseLogos.value.toMutableMap()
            var changed = false
            for (bp in catalog.blueprints) {
                val key = bp.key.lowercase()
                if (currentMap[key].isNullOrBlank()) {
                    val sample = items.firstOrNull {
                        bp.matchesProviderKey(it.source, it.providerId) ||
                            bp.matchesFranchiseKeyOrTitle(it.franchiseId, it.title)
                    }
                    if (sample != null || !bp.logoUrl.isNullOrBlank()) {
                        val url = runCatching { repo.loadFranchiseLogoCached(key, bp, sample) }.getOrNull()
                        if (!url.isNullOrBlank()) {
                            currentMap[key] = url
                            currentMap[bp.name.lowercase()] = url
                            changed = true
                        }
                        delay(com.example.domain.TimelineEnrichmentQueue.LOGO_FETCH_SPACING_MS + (Math.random() * 140.0).toLong())
                    }
                }
            }
            // Also resolve logos for non-blueprint multi-entry Franchise Hubs with TMDB entries
            val nonBpGroups = items
                .filter { it.status != "dropped" && it.source.equals("tmdb", ignoreCase = true) }
                .groupBy { SmartIdentityEngine.resolveForItem(it, catalog).franchiseKey }
                .filter { (key, list) -> list.size >= 2 && currentMap[key.lowercase()].isNullOrBlank() }
            for ((groupKey, list) in nonBpGroups) {
                val keyLow = groupKey.lowercase()
                val sample = list.first()
                val officialName = SmartIdentityEngine.resolveForItem(sample, catalog).franchiseName
                val url = runCatching { repo.loadFranchiseLogoCached(keyLow, null, sample) }.getOrNull()
                if (!url.isNullOrBlank()) {
                    currentMap[keyLow] = url
                    currentMap[officialName.lowercase()] = url
                    changed = true
                }
                delay(com.example.domain.TimelineEnrichmentQueue.LOGO_FETCH_SPACING_MS + (Math.random() * 140.0).toLong())
            }
            if (changed) _franchiseLogos.value = currentMap
        }
    }

    fun openItemById(itemId: String) {
        if (itemId.isBlank()) return
        viewModelScope.launch {
            val item = activeItems.value.firstOrNull { it.id == itemId } ?: repo.getItemById(itemId)
            if (item != null) {
                openDetailsForItem(item.id)
            }
        }
    }

    fun setShowBacklog(show: Boolean) {
        _showBacklog.value = show
        viewModelScope.launch { repo.setSetting(NovaRepository.KEY_SHOW_BACKLOG, show.toString()) }
    }

    fun setNotesCapacityMode(mode: String) {
        _notesCapacityMode.value = mode
        viewModelScope.launch { repo.setSetting(NovaRepository.KEY_NOTES_CAPACITY, mode) }
    }

    fun setDisplayName(name: String) {
        val clean = NovaTextUtils.sanitizePlainText(name).ifEmpty { "Vault Explorer" }
        _displayName.value = clean
        viewModelScope.launch { repo.setSetting(NovaRepository.KEY_DISPLAY_NAME, clean) }
    }

    fun forgetGhostMemory() {
        viewModelScope.launch {
            repo.forgetGhostMemory()
            showToast("Cleared deleted titles' memory", accent = FrostCyan)
        }
    }

    fun clearEphemeralCache() {
        viewModelScope.launch(Dispatchers.IO) {
            repo.clearMetaCache()
            searchMemoryCache.clear()
            rawSearchPool = emptyList()
            rawSearchPoolQueryKey = ""
            fetchedAnimeForQueryKey = ""
            fetchedMangaForQueryKey = ""
            fetchedTmdbForQueryKey = ""
            com.example.ui.design.NovaImagePipeline.clearCachesSafely(getApplication())
            checkedArtworkIds.clear()
            // Never wipe backups/ or Coil's active disk-cache directory out from under it
            getApplication<Application>().cacheDir.listFiles()?.forEach { child ->
                if (child.name != "backups" && child.name != "nova_image_cache") {
                    runCatching { child.deleteRecursively() }
                }
            }
            _diskCacheUsageBytes.value = com.example.ui.design.NovaImagePipeline.currentDiskCacheBytes(getApplication())
            withContext(Dispatchers.Main) {
                showToast("Cache cleared (backups preserved)", accent = CompletedMint)
            }
        }
    }

    fun markHealthLogsRead() {
        viewModelScope.launch { repo.markHealthLogsRead() }
    }

    fun clearHealthLogs() {
        viewModelScope.launch { repo.clearHealthLogs() }
    }

    fun setReviewFixesBeforeApply(enabled: Boolean) {
        _reviewFixesBeforeApply.value = enabled
        viewModelScope.launch {
            repo.setSetting(NovaRepository.KEY_REVIEW_FIXES_BEFORE_APPLY, enabled.toString())
        }
    }

    fun runVaultVerificationNow() {
        com.example.platform.VaultVerificationWorker.enqueueVerifyNow(getApplication())
        showToast("Verifying Vault metadata in background…", accent = FrostCyan)
    }

    fun setVerificationIntervalHours(hours: Long) {
        val applied = com.example.platform.VaultVerificationWorker.setVerificationIntervalHours(getApplication(), hours)
        _verificationIntervalHours.value = applied
        showToast("Background checks set to every ${applied}h", accent = FrostCyan)
    }

    /** Enqueues deduplicated franchise keys into the persistent sequential enrichment queue (safe for 200–300 title bulk adds). */
    fun enqueueTimelineEnrichmentForViews(views: List<VaultWorkView>) {
        if (views.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val catalog = _blueprintCatalog.value
            val nowMs = NovaTextUtils.utcNowMs()
            val incoming = views
                .filter { it.source.lowercase() in setOf("anilist", "tmdb") && it.providerId.isNotBlank() }
                .map { v ->
                    val identity = SmartIdentityEngine.resolveForItem(v, catalog)
                    com.example.domain.TimelineEnrichmentItem(
                        franchiseKey = identity.franchiseKey,
                        source = v.source.lowercase(),
                        providerId = v.providerId,
                        mediaType = v.mediaType,
                        title = v.title,
                        enqueuedAtMs = nowMs
                    )
                }
            if (incoming.isEmpty()) return@launch
            val existing = com.example.domain.TimelineEnrichmentQueue.decodeQueue(
                repo.getSetting(com.example.domain.TimelineEnrichmentQueue.KEY_QUEUE, "")
            )
            val merged = com.example.domain.TimelineEnrichmentQueue.enqueueDeduplicated(existing, incoming)
            repo.setSetting(
                com.example.domain.TimelineEnrichmentQueue.KEY_QUEUE,
                com.example.domain.TimelineEnrichmentQueue.encodeQueue(merged)
            )
            startTimelineEnrichmentWorker()
        }
    }

    private fun startTimelineEnrichmentWorker() {
        if (timelineEnrichmentJob?.isActive == true) return
        timelineEnrichmentJob = viewModelScope.launch(Dispatchers.IO) {
            var processed = 0
            try {
                while (true) {
                    val queue = com.example.domain.TimelineEnrichmentQueue.decodeQueue(
                        repo.getSetting(com.example.domain.TimelineEnrichmentQueue.KEY_QUEUE, "")
                    )
                    if (queue.isEmpty()) break
                    val total = processed + queue.size
                    val next = queue.first()
                    _timelineEnrichmentState.value = com.example.domain.TimelineEnrichmentState(
                        isRunning = true,
                        processed = processed,
                        total = total,
                        activeTitle = next.title
                    )

                    val matchedLocal = activeItems.value.firstOrNull {
                        it.source.equals(next.source, true) && it.providerId == next.providerId
                    }
                    var hitRateLimit = false
                    var hitOffline = false
                    if (matchedLocal != null) {
                        val outcome = runCatching {
                            repo.hydrateArtworkAndSeasons(matchedLocal)
                        }
                        val errMsg = outcome.exceptionOrNull()?.message?.lowercase().orEmpty()
                        if (errMsg.contains("429") || errMsg.contains("rate limit")) {
                            hitRateLimit = true
                        } else if (errMsg.contains("offline") || errMsg.contains("unknownhost") || errMsg.contains("timeout")) {
                            hitOffline = true
                        }
                    }

                    if (hitOffline) {
                        _timelineEnrichmentState.value = com.example.domain.TimelineEnrichmentState(
                            isRunning = true,
                            processed = processed,
                            total = total,
                            activeTitle = next.title,
                            pausedReason = "Waiting for connection"
                        )
                        delay(15_000L)
                        continue
                    }

                    if (hitRateLimit) {
                        _timelineEnrichmentState.value = com.example.domain.TimelineEnrichmentState(
                            isRunning = true,
                            processed = processed,
                            total = total,
                            activeTitle = next.title,
                            pausedReason = "Cooling down (rate limit)"
                        )
                        delay(com.example.domain.TimelineEnrichmentQueue.RATE_LIMIT_BACKOFF_MS)
                        continue
                    }

                    // Persist remaining queue after each single franchise completes
                    val latestQueue = com.example.domain.TimelineEnrichmentQueue.decodeQueue(
                        repo.getSetting(com.example.domain.TimelineEnrichmentQueue.KEY_QUEUE, "")
                    )
                    val remaining = latestQueue.filterNot { it.franchiseKey == next.franchiseKey }
                    repo.setSetting(
                        com.example.domain.TimelineEnrichmentQueue.KEY_QUEUE,
                        com.example.domain.TimelineEnrichmentQueue.encodeQueue(remaining)
                    )
                    processed++
                    _timelineEnrichmentState.value = com.example.domain.TimelineEnrichmentState(
                        isRunning = remaining.isNotEmpty(),
                        processed = processed,
                        total = processed + remaining.size,
                        activeTitle = next.title
                    )
                    if (remaining.isNotEmpty()) {
                        val baseSpacing = com.example.domain.TimelineEnrichmentQueue.spacingForSource(next.source)
                        delay(baseSpacing + (Math.random() * 160.0).toLong())
                    }
                }
            } finally {
                _timelineEnrichmentState.value = com.example.domain.TimelineEnrichmentState()
            }
        }
    }

    fun switchActiveSeasonUnit(workId: String, unitId: String) {
        viewModelScope.launch {
            repo.switchActiveUnit(workId, unitId)
        }
    }

    fun applyVaultFix(logId: String) {
        viewModelScope.launch {
            val log = repo.getSystemLogById(logId) ?: return@launch
            val proposal = com.example.domain.VaultVerificationEngine.VaultFixProposal.fromJson(log.rawJson)
            if (proposal == null) {
                repo.dismissSystemLog(logId)
                return@launch
            }
            val updated = repo.applyVaultMetadataFix(
                proposal = proposal,
                autoApplied = false,
                logIdToResolve = logId
            )
            if (updated != null) {
                syncLinkedSystemsForItem(updated)
                val sectionNote = if (proposal.proposedStatus != proposal.currentStatus) {
                    " → ${com.example.domain.VaultVerificationEngine.formatSectionLabel(proposal.proposedStatus)}"
                } else ""
                showToast("Applied fix for ${updated.title}$sectionNote", accent = CompletedMint)
            } else {
                showToast("Entry no longer in Vault; cleared alert", accent = WatchlistGold)
            }
        }
    }

    fun dismissHealthLog(logId: String) {
        viewModelScope.launch {
            repo.dismissSystemLog(logId)
        }
    }

    /**
     * Cross-system linked propagation after any item save or metadata fix:
     * keeps AI recap partial flags and scheduled release drop notifications immediately in sync.
     * Vault stats, Time Left, Home, Timeline, Details, and all 5 status tabs update automatically
     * via Room reactive Flows.
     */
    private fun syncLinkedSystemsForItem(item: VaultWorkView) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repo.syncAiRecapPartialFlags(item) }
            runCatching {
                com.example.platform.ReleaseDropAlertScheduler.syncUpcomingAlerts(
                    context = getApplication(),
                    items = daoItemsSnapshotWith(item),
                    masterEnabled = _notifOn.value,
                    mutedItemIds = _mutedReleaseItemIds.value
                )
            }
        }
    }

    private fun daoItemsSnapshotWith(updated: VaultWorkView): List<VaultWorkView> {
        val current = activeItems.value
        val idx = current.indexOfFirst { it.id == updated.id }
        return if (idx >= 0) {
            current.toMutableList().apply { set(idx, updated) }
        } else {
            current + updated
        }
    }

    suspend fun createBackupFile(includeNotes: Boolean = true): File = withContext(Dispatchers.IO) {
        val json = repo.exportBackupJson(includeNotes = includeNotes)
        val dir = File(getApplication<Application>().filesDir, "backups").apply { mkdirs() }
        val fileName = "NOVA-Backup-${NovaTextUtils.formatBackupDate(NovaTextUtils.utcNowMs())}.nova.json"
        val out = File(dir, fileName)
        out.writeText(json, Charsets.UTF_8)
        val now = NovaTextUtils.utcNowMs()
        repo.setSetting(NovaRepository.KEY_LAST_BACKUP_AT, now.toString())
        withContext(Dispatchers.Main) {
            _lastBackupAt.value = now
            showToast("Backup ready: $fileName", accent = CompletedMint)
        }
        out
    }

    /** Safely reads & validates an externally opened backup URI without touching Room until user confirms. */
    fun inspectIncomingBackupUri(uri: Uri) {
        viewModelScope.launch {
            val readResult = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = getApplication<Application>().contentResolver
                    val displayName = resolver.query(
                        uri,
                        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }?.takeIf { it.isNotBlank() }
                        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                        ?: "backup.json"
                    val raw = resolver.openInputStream(uri)?.use { stream ->
                        val buffer = ByteArray(8192)
                        val out = java.io.ByteArrayOutputStream()
                        var total = 0
                        while (true) {
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_BACKUP_FILE_BYTES) {
                                return@runCatching Triple(displayName, "", true)
                            }
                            out.write(buffer, 0, read)
                        }
                        out.toString(Charsets.UTF_8.name())
                    } ?: ""
                    Triple(displayName, raw, false)
                }.getOrNull()
            }
            if (readResult == null) {
                _externalRestoreError.value = "Could not read this file. Your Vault was not changed."
                return@launch
            }
            val (displayName, raw, tooLarge) = readResult
            if (tooLarge) {
                _externalRestoreError.value = "This file is too large to be a NOVA backup (max 25 MB). Your Vault was not changed."
                return@launch
            }
            if (raw.isBlank()) {
                _externalRestoreError.value = "This file is empty or unreadable. Your Vault was not changed."
                return@launch
            }
            when (val parsed = com.example.data.local.BackupEngine.parseAndValidate(raw)) {
                is com.example.data.local.BackupParseResult.Valid -> {
                    val p = parsed.payload
                    _pendingExternalRestore.value = PendingExternalRestore(
                        displayName = displayName,
                        rawJson = raw,
                        itemCount = p.vaultWorks.count { it.deletedAt == null },
                        tagCount = p.tags.size,
                        noteCount = com.example.data.local.InternalJournalNotes.filterUserVisibleNotes(p.notes).size,
                        logCount = p.progressLogs.size,
                        franchiseCount = p.franchiseGroups.size,
                        exportTimeUtc = p.exportTimeUtc,
                        isLegacyV1 = p.isLegacyV1,
                        backupId = p.backupId,
                        includesNotes = p.includesNotes
                    )
                }
                is com.example.data.local.BackupParseResult.Invalid -> {
                    _externalRestoreError.value = when (parsed.code) {
                        "tampered" -> "\"$displayName\" failed checksum verification — it may be edited or corrupted. Your Vault was not changed."
                        "foreign" -> "\"$displayName\" is not an Anime Tracker Nova backup file. Your Vault was not changed."
                        "unsupported_version" -> "\"$displayName\" was created by a newer version of NOVA. Your Vault was not changed."
                        else -> "\"$displayName\" is not a valid backup file. Your Vault was not changed."
                    }
                }
            }
        }
    }

    fun dismissPendingExternalRestore() {
        _pendingExternalRestore.value = null
    }

    fun dismissExternalRestoreError() {
        _externalRestoreError.value = null
    }

    fun confirmPendingExternalRestore(replaceVault: Boolean) {
        val pending = _pendingExternalRestore.value ?: return
        _pendingExternalRestore.value = null
        viewModelScope.launch {
            applyBackupJson(pending.rawJson, replaceVault = replaceVault)
        }
    }

    fun restoreFromUri(uri: Uri, replaceVault: Boolean = false) {
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
                        val buffer = ByteArray(8192)
                        val out = java.io.ByteArrayOutputStream()
                        var total = 0
                        while (true) {
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_BACKUP_FILE_BYTES) return@use null
                            out.write(buffer, 0, read)
                        }
                        out.toString(Charsets.UTF_8.name())
                    }
                }.getOrNull()
            }
            if (raw.isNullOrBlank()) {
                showToast("This backup file is invalid or damaged. Nothing was changed.", accent = DroppedSoftRed)
                return@launch
            }
            applyBackupJson(raw, replaceVault = replaceVault)
        }
    }

    private suspend fun applyBackupJson(raw: String, replaceVault: Boolean) {
        when (val res = repo.restoreFromBackupJson(raw, replaceVault = replaceVault)) {
            is RestoreOutcome.Restored -> {
                clearTransientStateAfterRestore()
                hydrateSavedSettingsFromRepo()
                refreshHardwareSnapshot()
                com.example.platform.VaultVerificationWorker.schedulePeriodic(getApplication())
                viewModelScope.launch(Dispatchers.IO) {
                    val catalog = _blueprintCatalog.value
                    val healedIds = runCatching { repo.reconcileAndHealTimelinesFromCatalog(catalog) }
                        .getOrDefault(emptyList())
                    if (healedIds.isNotEmpty()) {
                        hydrateItemsArtworkAndSeasons(healedIds)
                    }
                    runCatching { repo.syncSavedTimelinesFromCatalog(catalog) }
                    runCatching { repo.normalizeLegacyTagsIfNeeded(catalog, force = res.isLegacyV1) }
                    _userCreatedTagNamesLower.value = repo.getUserCreatedTagNamesLower()
                    ensureFranchiseLogosLoaded(catalog)
                    // Politely rehydrate zero-image V4 metadata refs in background (single grouped Health card if offline/429)
                    com.example.platform.MediaRehydrationWorker.enqueue(getApplication(), replace = true)
                }
                val prefix = when {
                    replaceVault -> "Replaced Vault:"
                    res.isLegacyV1 -> "Migrated v1 backup:"
                    else -> "Restored:"
                }
                val settingsNote = if (res.settingsApplied > 0) " • settings applied" else ""
                showToast(
                    "$prefix ${res.addedCount} added, ${res.mergedCount} merged$settingsNote",
                    accent = CompletedMint
                )
            }
            is RestoreOutcome.Invalid -> showToast(res.message, accent = DroppedSoftRed)
        }
    }

    private fun clearTransientStateAfterRestore() {
        pendingProgressWrites.values.forEach { it.cancel() }
        pendingProgressWrites.clear()
        pendingOptimisticProgress.clear()
        checkedArtworkIds.clear()
        searchMemoryCache.clear()
        _activeStackKey.value = null
        _lastActiveStackMeta.value = null
    }

    fun undoLastRestore() {
        viewModelScope.launch {
            when (val res = repo.undoLastRestore()) {
                is RestoreOutcome.Restored -> {
                    clearTransientStateAfterRestore()
                    hydrateSavedSettingsFromRepo()
                    refreshHardwareSnapshot()
                    com.example.platform.VaultVerificationWorker.schedulePeriodic(getApplication())
                    showToast("Reverted to pre-restore Vault (${res.addedCount} titles)", accent = CompletedMint)
                }
                is RestoreOutcome.Invalid -> showToast(res.message, accent = DroppedSoftRed)
            }
        }
    }

    fun renameTag(tagId: String, newName: String) {
        viewModelScope.launch {
            val ok = repo.renameTag(tagId, newName)
            if (ok) {
                _userCreatedTagNamesLower.value = repo.getUserCreatedTagNamesLower()
                showToast("Tag updated", accent = CompletedMint)
            } else {
                showToast("Enter a valid single tag name", accent = WatchlistGold)
            }
        }
    }

    fun mergeTagInto(sourceTagId: String, destinationTagId: String, destinationName: String) {
        viewModelScope.launch {
            if (repo.mergeTagInto(sourceTagId, destinationTagId)) {
                _userCreatedTagNamesLower.value = repo.getUserCreatedTagNamesLower()
                showToast("Merged into $destinationName", accent = CompletedMint)
            }
        }
    }

    fun deleteTagCompletely(tagId: String, tagName: String) {
        viewModelScope.launch {
            if (repo.deleteTagCompletely(tagId)) {
                _userCreatedTagNamesLower.value = repo.getUserCreatedTagNamesLower()
                showToast("Deleted tag $tagName", accent = FrostCyan)
            }
        }
    }

    fun saveNotePage(itemId: String, pageIndex: Int, text: String) {
        viewModelScope.launch { repo.saveNotePage(itemId, pageIndex, text) }
    }

    fun observeRecapCursorsForWork(workId: String): Flow<List<RecapStreamCursorEntity>> =
        repo.observeRecapCursorsForWork(workId)

    suspend fun getLatestProgressTimestampForWork(workId: String): Long? =
        repo.getLatestProgressTimestampForWork(workId)

    fun setActiveRecapFocusWork(workId: String?) {
        com.example.ai.RecapQueueCoordinator.setActiveFocusWork(workId)
    }

    fun setAutoRecapOnPlusOne(enabled: Boolean) {
        _autoRecapOnPlusOne.value = enabled
        viewModelScope.launch {
            repo.setSetting(NovaRepository.KEY_AUTO_RECAP_ON_PLUS_ONE, enabled.toString())
        }
    }

    fun setAutoRecapAllFourStreams(allFour: Boolean) {
        _autoRecapAllFourStreams.value = allFour
        viewModelScope.launch {
            repo.setSetting(NovaRepository.KEY_AUTO_RECAP_ALL_FOUR_STREAMS, allFour.toString())
        }
    }

    fun setRecapTone(tone: com.example.ai.RecapTone) {
        _recapTone.value = tone
        viewModelScope.launch {
            repo.setSetting(NovaRepository.KEY_RECAP_TONE, tone.code)
        }
    }

    fun setActiveRecapSelection(
        itemId: String?,
        language: com.example.ai.RecapPromptConfig.RecapLanguage,
        spoilerMode: com.example.ai.RecapPromptConfig.SpoilerMode
    ) {
        _recapActiveLang.value = language
        _recapActiveSpoilerMode.value = spoilerMode
        viewModelScope.launch {
            repo.setSetting(NovaRepository.KEY_RECAP_ACTIVE_LANG, language.code)
            repo.setSetting(NovaRepository.KEY_RECAP_ACTIVE_SPOILER, spoilerMode.code)
            if (itemId != null && _autoRecapOnPlusOne.value && ApiConfigRegistry.current.hasGeminiApiKey) {
                val work = repo.getItemById(itemId)
                if (work != null) {
                    com.example.ai.RecapQueueCoordinator.enqueueForToggleCatchUp(
                        context = getApplication(),
                        repo = repo,
                        work = work,
                        language = language,
                        spoilerMode = spoilerMode
                    )
                }
            }
        }
    }

    fun openByokDialog() {
        refreshGeminiKeyState()
        _showByokDialog.value = true
    }

    fun dismissByokDialog() {
        _showByokDialog.value = false
    }

    fun saveGeminiByokKey(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            clearGeminiByokKey()
            return
        }
        GeminiByokKeyStore.saveCustomKey(getApplication(), trimmed)
        refreshGeminiKeyState()
        _showByokDialog.value = false
        viewModelScope.launch {
            com.example.ai.RecapQueueCoordinator.onApiKeyUpdated(getApplication(), repo)
        }
        showToast("Gemini API key saved privately", accent = CompletedMint)
    }

    fun saveGeminiModelOverrides(primaryModel: String, fallbackModel: String) {
        GeminiByokKeyStore.saveModelOverrides(getApplication(), primaryModel, fallbackModel)
        com.example.ai.RecapQueueCoordinator.clearModelCooldowns(getApplication())
        refreshGeminiKeyState()
        showToast("Gemini model settings updated", accent = CompletedMint)
    }

    fun clearGeminiByokKey() {
        GeminiByokKeyStore.clearCustomKey(getApplication())
        refreshGeminiKeyState()
        _showByokDialog.value = false
        viewModelScope.launch {
            com.example.ai.RecapQueueCoordinator.onApiKeyUpdated(getApplication(), repo)
        }
        showToast("Custom Gemini key cleared", accent = FrostCyan)
    }

    fun continueRecapJob(jobId: String) {
        viewModelScope.launch {
            com.example.ai.RecapQueueCoordinator.continueJob(getApplication(), repo, jobId)
        }
    }

    fun continueAllPausedRecapJobs() {
        viewModelScope.launch {
            com.example.ai.RecapQueueCoordinator.continueAllPaused(getApplication(), repo)
        }
    }

    fun dismissRecapJob(jobId: String) {
        viewModelScope.launch {
            com.example.ai.RecapQueueCoordinator.dismissJob(repo, jobId)
        }
    }

    fun cancelAiRecap(itemId: String? = null, language: com.example.ai.RecapPromptConfig.RecapLanguage? = null, spoilerMode: com.example.ai.RecapPromptConfig.SpoilerMode? = null) {
        val targetItemId = itemId ?: _recapUiState.value.activeItemId
        val targetLang = language ?: _recapActiveLang.value
        val targetSpoiler = spoilerMode ?: _recapActiveSpoilerMode.value
        if (targetItemId != null) {
            val storageKey = com.example.ai.RecapPromptConfig.storageKeyFor(targetLang, targetSpoiler)
            viewModelScope.launch {
                val job = repo.getRecapJob(targetItemId, storageKey)
                if (job != null) {
                    com.example.ai.RecapQueueCoordinator.dismissJob(repo, job.jobId)
                }
            }
        }
        _recapUiState.value = _recapUiState.value.copy(
            isGenerating = false,
            stepText = "",
            progressFraction = 0f
        )
    }

    /**
     * Direct-REST, identity-locked, persistent queue entrypoint for manual Recap / Rebuild.
     * Supports Movie 0/1 pre-watch briefing as well as Anime/Series/K-Drama/Manga/Manhwa/Manhua.
     */
    fun startAiRecap(
        itemId: String,
        language: com.example.ai.RecapPromptConfig.RecapLanguage,
        forceRestart: Boolean = false,
        spoilerMode: com.example.ai.RecapPromptConfig.SpoilerMode = com.example.ai.RecapPromptConfig.SpoilerMode.FULL
    ) {
        val hasGeminiKey = ApiConfigRegistry.current.hasGeminiApiKey
        val canTrySharedFirst = !forceRestart && com.example.ai.SharedRecapClient.isConfigured()
        if (!hasGeminiKey && !canTrySharedFirst) {
            _recapUiState.value = com.example.ui.components.RecapUiState(
                isGenerating = false,
                activeItemId = itemId,
                activeLanguage = language,
                activeSpoilerMode = spoilerMode,
                errorMessage = "Gemini API key not configured. Add one in Profile → AI Recaps."
            )
            openByokDialog()
            return
        }
        _recapActiveLang.value = language
        _recapActiveSpoilerMode.value = spoilerMode
        _recapUiState.value = _recapUiState.value.copy(
            isGenerating = false,
            activeItemId = itemId,
            activeLanguage = language,
            activeSpoilerMode = spoilerMode,
            errorMessage = null
        )
        viewModelScope.launch {
            repo.setSetting(NovaRepository.KEY_RECAP_ACTIVE_LANG, language.code)
            repo.setSetting(NovaRepository.KEY_RECAP_ACTIVE_SPOILER, spoilerMode.code)
            val work = repo.getItemById(itemId)
            if (work == null) {
                _recapUiState.value = _recapUiState.value.copy(errorMessage = "Title not found in Vault.")
                return@launch
            }
            val isManga = work.mediaType.equals("manga", ignoreCase = true) ||
                work.mediaType.equals("manhwa", ignoreCase = true)
            val unitWord = if (isManga) "Ch" else "Ep"
            val target = if (work.isMovie) 1 else work.primaryProgress.coerceAtLeast(0)
            if (target <= 0 && !work.isMovie) {
                _recapUiState.value = _recapUiState.value.copy(
                    errorMessage = "Log at least $unitWord 1 before generating a recap."
                )
                return@launch
            }
            if (canTrySharedFirst) {
                val satisfied = com.example.ai.RecapQueueCoordinator.trySharedCacheFastLane(
                    context = getApplication(),
                    repo = repo,
                    work = work,
                    language = language,
                    spoilerMode = spoilerMode,
                    forceRebuild = false
                )
                if (satisfied) {
                    val storageKey = com.example.ai.RecapPromptConfig.storageKeyFor(language, spoilerMode)
                    repo.resolveRecapHealthCard(work.workId, storageKey, NovaTextUtils.utcNowMs())
                    return@launch
                }
            }
            if (!ApiConfigRegistry.current.hasGeminiApiKey) {
                _recapUiState.value = com.example.ui.components.RecapUiState(
                    isGenerating = false,
                    activeItemId = itemId,
                    activeLanguage = language,
                    activeSpoilerMode = spoilerMode,
                    errorMessage = "Gemini API key not configured. Add one in Profile → AI Recaps."
                )
                openByokDialog()
                return@launch
            }
            com.example.ai.RecapQueueCoordinator.enqueueManualRecap(
                context = getApplication(),
                repo = repo,
                work = work,
                language = language,
                spoilerMode = spoilerMode,
                forceRebuild = forceRestart,
                toneOverride = _recapTone.value
            )
        }
    }

    // --- Adaptive 4K Image Settings & Per-Season Episode Journal Helpers ---
    fun setImageQualityMode(mode: com.example.data.media.ImageQualityMode) {
        _imageQualityMode.value = mode
        viewModelScope.launch {
            repo.setSetting(com.example.data.media.AdaptiveImagePolicy.SETTING_QUALITY_MODE, mode.code)
        }
    }

    fun setDiskCacheCap(cap: com.example.data.media.DiskCacheCap) {
        _diskCacheCap.value = cap
        getApplication<Application>()
            .getSharedPreferences("nova_media_prefs", android.content.Context.MODE_PRIVATE)
            .edit()
            .putInt(com.example.data.media.AdaptiveImagePolicy.SETTING_DISK_CACHE_MB, cap.mb)
            .apply()
        com.example.ui.design.NovaImagePipeline.updateDiskCacheCap(getApplication(), cap)
        viewModelScope.launch {
            repo.setSetting(com.example.data.media.AdaptiveImagePolicy.SETTING_DISK_CACHE_MB, cap.mb.toString())
            refreshDiskCacheUsage()
        }
    }

    fun refreshDiskCacheUsage() {
        viewModelScope.launch(Dispatchers.IO) {
            val breakdown = com.example.ui.design.NovaImagePipeline.currentStorageBreakdown(
                getApplication(),
                _diskCacheCap.value
            )
            _diskCacheBreakdown.value = breakdown
            _diskCacheUsageBytes.value = breakdown.totalArtworkBytes
        }
    }

    fun clearImageCacheOnly() {
        viewModelScope.launch(Dispatchers.IO) {
            com.example.ui.design.NovaImagePipeline.clearCachesSafely(getApplication())
            val breakdown = com.example.ui.design.NovaImagePipeline.currentStorageBreakdown(
                getApplication(),
                _diskCacheCap.value
            )
            _diskCacheBreakdown.value = breakdown
            _diskCacheUsageBytes.value = breakdown.totalArtworkBytes
            withContext(Dispatchers.Main) {
                showToast("Artwork cache cleared (Vault data kept)", accent = CompletedMint)
            }
        }
    }

    private fun scheduleOwnedVaultArtworkPrefetch() {
        if (vaultArtworkPrefetchJob?.isActive == true) return
        val ctx = getApplication<Application>()
        if (com.example.data.media.AdaptiveImagePolicy.isDataSaverEnabled(ctx)) return
        val ownedUrls = activeItems.value.mapNotNull { it.posterUrl?.takeIf { u -> u.isNotBlank() } }
        val timelineUrls = _resolvedTimelinePosters.value.values.toList()
        val combined = (ownedUrls + timelineUrls).distinct()
        if (combined.isEmpty()) return
        vaultArtworkPrefetchJob = viewModelScope.launch(Dispatchers.IO) {
            val fetched = com.example.data.media.VaultArtworkStore.prefetchOwnedVaultArtwork(
                context = ctx,
                vaultLoader = com.example.ui.design.NovaImagePipeline.vaultImageLoader(ctx),
                posterUrls = combined,
                tier = resolveEffectiveImageTier(),
                requestedCap = _diskCacheCap.value,
                maxItems = 36
            )
            if (fetched > 0) {
                refreshDiskCacheUsage()
            }
        }
    }

    fun resolveEffectiveImageTier(): com.example.data.media.EffectiveImageTier =
        com.example.data.media.AdaptiveImagePolicy.resolveTier(
            context = getApplication(),
            mode = _imageQualityMode.value,
            isEcoVault = tierConfig.value.activeTier == com.example.ui.theme.PerformanceTier.ECO_VAULT
        )

    fun observeEpisodeRecapPages(workId: String, unitId: String, storageKey: String) =
        repo.observeEpisodeRecapPages(workId, unitId, storageKey)

    fun observeEpisodeMemoriesForUnit(workId: String, unitId: String) =
        repo.observeEpisodeMemoriesForUnit(workId, unitId)

    fun observeAllMediaAssetRefs() = repo.observeAllMediaAssetRefs()
    fun observeMaxManualNotePageIndex(itemId: String) = repo.observeMaxManualNotePageIndex(itemId)
    fun observeMediaAssetRefsForWork(workId: String, provider: String, providerWorkId: String) =
        repo.observeMediaAssetRefsForWork(workId, provider, providerWorkId)

    fun observeProgressLogsForWork(workId: String) = repo.observeProgressLogsForWork(workId)

    fun saveEpisodeMemory(
        workId: String,
        unitId: String,
        pageUnitNumber: Int,
        rating10: Int?,
        reactionTag: String?,
        noteText: String
    ) {
        viewModelScope.launch {
            val isClearing = rating10 == null && reactionTag.isNullOrBlank() && noteText.isBlank()
            val previous = if (isClearing) {
                repo.getEpisodeMemoriesForWork(workId)
                    .firstOrNull { it.unitId == unitId && it.pageUnitNumber == pageUnitNumber }
            } else null
            repo.saveEpisodeMemory(workId, unitId, pageUnitNumber, rating10, reactionTag, noteText)
            if (isClearing && previous != null) {
                showToast(
                    message = "Memory cleared",
                    actionLabel = "Undo",
                    isUndo = true,
                    accent = com.example.ui.theme.ChampagneGold,
                    onAction = {
                        viewModelScope.launch {
                            repo.saveEpisodeMemory(
                                workId = previous.workId,
                                unitId = previous.unitId,
                                pageUnitNumber = previous.pageUnitNumber,
                                rating10 = previous.rating10,
                                reactionTag = previous.reactionTag,
                                noteText = previous.noteText
                            )
                            showToast("Memory restored", accent = CompletedMint)
                        }
                    }
                )
            } else if (!isClearing) {
                showToast("Memory saved", accent = CompletedMint)
            }
        }
    }

    fun regenerateEpisodePage(
        itemId: String,
        pageUnitNumber: Int,
        language: com.example.ai.RecapPromptConfig.RecapLanguage,
        spoilerMode: com.example.ai.RecapPromptConfig.SpoilerMode
    ) {
        if (!ApiConfigRegistry.current.hasGeminiApiKey) {
            openByokDialog()
            return
        }
        _recapActiveLang.value = language
        _recapActiveSpoilerMode.value = spoilerMode
        viewModelScope.launch {
            val work = repo.getItemById(itemId) ?: return@launch
            com.example.ai.RecapQueueCoordinator.enqueueSinglePageRegenerate(
                context = getApplication(),
                repo = repo,
                work = work,
                pageUnitNumber = pageUnitNumber,
                language = language,
                spoilerMode = spoilerMode,
                toneOverride = _recapTone.value
            )
        }
    }

    /**
     * Read-only Supabase lookup used ONLY when opening Recap Actions on a `USER_OVERRIDDEN` page
     * to show `"Use Pre-Built Library"` only when a shared copy actually exists.
     */
    fun checkSharedPageAvailability(
        itemId: String,
        unitId: String,
        pageUnitNumber: Int,
        language: com.example.ai.RecapPromptConfig.RecapLanguage,
        spoilerMode: com.example.ai.RecapPromptConfig.SpoilerMode,
        onResult: (Boolean) -> Unit
    ) {
        if (!com.example.ai.SharedRecapClient.isConfigured()) {
            onResult(false)
            return
        }
        val storageKey = com.example.ai.RecapPromptConfig.storageKeyFor(language, spoilerMode)
        val localSource = com.example.ai.RecapSourceRegistry.getSource(itemId, unitId, pageUnitNumber, storageKey)
        if (localSource != com.example.ai.RecapPageSource.USER_OVERRIDDEN) {
            onResult(false)
            return
        }
        viewModelScope.launch {
            val work = repo.getItemById(itemId)
            val workKey = work?.let { com.example.ai.RecapIdentityKey.buildWorkKey(it.source, it.providerId) }
            if (work == null || workKey == null) {
                onResult(false)
                return@launch
            }
            val unit = work.units.firstOrNull { it.unitId == unitId } ?: work.activeUnit
            val unitKey = com.example.ai.RecapIdentityKey.buildUnitKey(
                seasonNumber = unit?.seasonNumber ?: work.season,
                partNumber = unit?.partNumber ?: work.partNumber,
                unitId = unitId,
                isMovie = work.isMovie
            )
            val streamKey = storageKey.trim().lowercase()
                .takeIf { it in com.example.ai.RecapIdentityKey.ALLOWED_STREAM_KEYS } ?: "en"
            val hit = com.example.ai.SharedRecapClient.fetchSingleSharedPage(
                workKey = workKey,
                unitKey = unitKey,
                streamKey = streamKey,
                pageUnitNumber = pageUnitNumber
            )
            onResult(hit != null)
        }
    }

    /**
     * Explicit user tap on `"Use Pre-Built Library"` — swaps only this single page back to
     * `LIBRARY_PREBUILT`, leaving `My Ep Memory`, `Manual` notes, and all other pages untouched.
     */
    fun restoreSharedLibraryPage(
        itemId: String,
        unitId: String,
        pageUnitNumber: Int,
        language: com.example.ai.RecapPromptConfig.RecapLanguage,
        spoilerMode: com.example.ai.RecapPromptConfig.SpoilerMode
    ) {
        if (!com.example.ai.SharedRecapClient.isConfigured()) return
        val storageKey = com.example.ai.RecapPromptConfig.storageKeyFor(language, spoilerMode)
        viewModelScope.launch {
            val work = repo.getItemById(itemId) ?: return@launch
            val workKey = com.example.ai.RecapIdentityKey.buildWorkKey(work.source, work.providerId) ?: return@launch
            val unit = work.units.firstOrNull { it.unitId == unitId } ?: work.activeUnit
            val unitKey = com.example.ai.RecapIdentityKey.buildUnitKey(
                seasonNumber = unit?.seasonNumber ?: work.season,
                partNumber = unit?.partNumber ?: work.partNumber,
                unitId = unitId,
                isMovie = work.isMovie
            )
            val streamKey = storageKey.trim().lowercase()
                .takeIf { it in com.example.ai.RecapIdentityKey.ALLOWED_STREAM_KEYS } ?: "en"
            val dto = com.example.ai.SharedRecapClient.fetchSingleSharedPage(
                workKey = workKey,
                unitKey = unitKey,
                streamKey = streamKey,
                pageUnitNumber = pageUnitNumber
            ) ?: run {
                showToast("Shared copy not available", accent = FrostCyan)
                return@launch
            }
            val nowMs = NovaTextUtils.utcNowMs()
            val genId = (repo.getRecapJob(work.workId, storageKey)?.generationId ?: 0L) + 1L
            val entity = com.example.ai.SharedRecapClient.publicJsonToEntity(
                workId = work.workId,
                unitId = unitId,
                storageKey = storageKey,
                generationId = genId,
                nowMs = nowMs,
                dto = dto
            )
            val written = repo.commitSharedLibraryPagesAtomic(
                workId = work.workId,
                unitId = unitId,
                storageKey = storageKey,
                pages = listOf(entity),
                targetCountSnapshot = maxOf(pageUnitNumber, work.primaryProgress),
                allowOverwriteUserOverride = true,
                nowMs = nowMs,
                appContext = getApplication()
            )
            if (written.isNotEmpty()) {
                showToast("Restored from Library", accent = CompletedMint)
            }
        }
    }

    fun triggerLegacyRecapUpgrade(
        itemId: String,
        language: com.example.ai.RecapPromptConfig.RecapLanguage,
        spoilerMode: com.example.ai.RecapPromptConfig.SpoilerMode
    ) {
        if (!ApiConfigRegistry.current.hasGeminiApiKey) {
            openByokDialog()
            return
        }
        viewModelScope.launch {
            val work = repo.getItemById(itemId) ?: return@launch
            com.example.ai.RecapQueueCoordinator.enqueueLegacyUpgrade(
                context = getApplication(),
                repo = repo,
                work = work,
                activeLanguage = language,
                activeSpoilerMode = spoilerMode
            )
            showToast("Upgrading to 1-Ep Pages…", accent = com.example.ui.theme.ChampagneGold)
        }
    }

    fun resumeMediaRehydration() {
        viewModelScope.launch {
            com.example.data.media.MediaRehydrationCoordinator.resumeAll(getApplication())
            com.example.platform.MediaRehydrationWorker.enqueue(getApplication(), replace = true)
        }
    }

    fun dismissMediaRehydrationBanner() {
        viewModelScope.launch {
            com.example.data.media.MediaRehydrationCoordinator.dismissBanner()
        }
    }

    fun dismissMediaRehydrationHealth() {
        viewModelScope.launch {
            com.example.data.media.MediaRehydrationCoordinator.dismissGroupedHealth(getApplication())
        }
    }

    fun setTimelineOrderMode(mode: TimelineOrderMode) {
        _timelineOrderMode.value = mode
    }

    fun setTimelineSkipFiller(skipFiller: Boolean) {
        _timelineSkipFiller.value = skipFiller
        viewModelScope.launch { repo.setTimelineSkipFiller(skipFiller) }
    }

    fun toggleFranchiseFiller(franchiseKey: String) {
        val currentFilter = _timelineContentFilters.value[franchiseKey]
            ?: com.example.domain.TimelineContentFilter(
                includeFillers = !(_timelineFillerOverrides.value[franchiseKey] ?: _timelineSkipFiller.value)
            )
        setFranchiseContentFilter(
            franchiseKey = franchiseKey,
            category = com.example.domain.TimelineContentCategory.FILLERS,
            enabled = !currentFilter.includeFillers
        )
    }

    fun setFranchiseContentFilter(
        franchiseKey: String,
        category: com.example.domain.TimelineContentCategory,
        enabled: Boolean
    ) {
        val currentFilter = _timelineContentFilters.value[franchiseKey]
            ?: com.example.domain.TimelineContentFilter(
                includeFillers = !(_timelineFillerOverrides.value[franchiseKey] ?: _timelineSkipFiller.value)
            )
        val updatedFilter = currentFilter.withToggle(category, enabled)
        val updatedFiltersMap = _timelineContentFilters.value.toMutableMap().apply {
            put(franchiseKey, updatedFilter)
        }
        _timelineContentFilters.value = updatedFiltersMap
        viewModelScope.launch { repo.saveTimelineContentFilters(updatedFiltersMap) }

        if (category == com.example.domain.TimelineContentCategory.FILLERS) {
            val updatedLegacy = _timelineFillerOverrides.value.toMutableMap().apply {
                put(franchiseKey, !enabled)
            }
            _timelineFillerOverrides.value = updatedLegacy
            viewModelScope.launch { repo.saveTimelineFillerOverrides(updatedLegacy) }
        }

        // Toggle-ON behavior: reveal cached entries immediately, otherwise trigger lazy refresh & show calm obsidian toast
        if (enabled && !category.isCore) {
            val hub = timelineHubs.value.firstOrNull { it.franchiseKey == franchiseKey }
            val franchiseName = hub?.franchiseName ?: franchiseKey
            val hasCategory = when (category) {
                com.example.domain.TimelineContentCategory.FILLERS ->
                    hub?.timeline?.availableOptionalCategories?.contains(category) == true ||
                        (hub?.timeline?.hiddenFillerNodeCount ?: 0) > 0
                else ->
                    hub?.timeline?.availableOptionalCategories?.contains(category) == true ||
                        hub?.timeline?.nodes?.any { it.contentCategory == category } == true
            }
            if (!hasCategory) {
                // Lazy fetch if hub has provider items, while showing calm feedback immediately
                hub?.vaultItems?.firstOrNull { it.source.lowercase() in setOf("anilist", "tmdb") && it.providerId.isNotBlank() }?.let { sample ->
                    enqueueTimelineEnrichmentForViews(listOf(sample))
                }
                showToast(
                    message = com.example.domain.TimelineContentClassifier.emptyCategoryToast(franchiseName, category),
                    accent = com.example.ui.theme.TextSecondary
                )
            }
        }
    }

    fun resetFranchiseContentFilter(franchiseKey: String) {
        val updatedFiltersMap = _timelineContentFilters.value.toMutableMap().apply {
            put(franchiseKey, com.example.domain.TimelineContentFilter.DEFAULT)
        }
        _timelineContentFilters.value = updatedFiltersMap
        viewModelScope.launch { repo.saveTimelineContentFilters(updatedFiltersMap) }

        val updatedLegacy = _timelineFillerOverrides.value.toMutableMap().apply {
            put(franchiseKey, true)
        }
        _timelineFillerOverrides.value = updatedLegacy
        viewModelScope.launch { repo.saveTimelineFillerOverrides(updatedLegacy) }
    }

    suspend fun loadSpoilerTeaser(cacheKey: String): com.example.domain.SpoilerTeaserResult? {
        return repo.loadSpoilerTeaser(cacheKey)
    }

    fun openTimelineNodeDetails(node: StoryTimelineNode) {
        val localId = node.localItemId
        if (!localId.isNullOrBlank() && activeItems.value.any { it.id == localId }) {
            openDetailsForItem(localId)
            return
        }
        if (node.providerId.isNotBlank()) {
            val summary = UnifiedMediaSummary(
                source = node.source,
                providerId = node.providerId,
                mediaType = node.mediaType,
                title = node.title,
                posterUrl = node.posterUrl,
                accentHex = node.accentHex,
                totalEpisodes = node.totalEpisodes,
                runtimeMin = node.runtimeMin,
                providerFormat = node.formatBadge.uppercase(),
                airingStatus = if (node.isUpcoming) "upcoming" else "finished",
                isOngoing = false,
                releaseDate = node.releaseDate
            )
            openDetailsForSummary(summary)
        }
    }

    /**
     * Viewport-first Timeline poster hydration backed by Clear-Cache-safe `timeline_poster_cache.json`
     * with a 24h negative-cache cooldown for confirmed missing posters / 404s.
     */
    fun requestTimelinePosterHydration(nodes: List<StoryTimelineNode>) {
        if (nodes.isEmpty()) return
        val ctx = getApplication<Application>()
        if (!com.example.platform.ConnectivityObserver.isCurrentlyOnline(ctx)) return
        val nowMs = System.currentTimeMillis()
        val currentResolved = _resolvedTimelinePosters.value
        val candidates = nodes.filter { node ->
            val key = node.canonicalKey
            node.posterUrl.isNullOrBlank() &&
                currentResolved[key].isNullOrBlank() &&
                node.source.lowercase() in setOf("tmdb", "anilist") &&
                node.providerId.isNotBlank() &&
                !com.example.domain.SeasonPartConsolidator.isSymbolicPlaceholderId(node.providerId) &&
                !timelinePosterCacheStore.isInNegativeCooldown(key, nowMs) &&
                hydratingPosterKeys.add(key)
        }
        if (candidates.isEmpty()) return

        timelinePosterHydrationJob = viewModelScope.launch(Dispatchers.IO) {
            val found = mutableMapOf<String, String>()
            val notFound = mutableListOf<String>()
            val sem = kotlinx.coroutines.sync.Semaphore(permits = 2)
            kotlinx.coroutines.coroutineScope {
                candidates.take(24).map { node ->
                    async {
                        sem.withPermit {
                            val key = node.canonicalKey
                            val cachedUrl = timelinePosterCacheStore.getUrl(key)
                            if (!cachedUrl.isNullOrBlank()) {
                                synchronized(found) { found[key] = cachedUrl }
                                return@withPermit
                            }
                            val res = runCatching {
                                repo.loadDetailsWithCache(
                                    source = node.source.lowercase(),
                                    providerId = node.providerId,
                                    mediaType = node.mediaType,
                                    width = 500
                                )
                            }.getOrNull()
                            val url = (res as? ProviderResult.Success)?.data?.summary?.posterUrl?.takeIf { it.isNotBlank() }
                            if (url != null) {
                                synchronized(found) { found[key] = url }
                            } else if (res is ProviderResult.Success) {
                                synchronized(notFound) { notFound.add(key) }
                            } else {
                                // Transient network failure: allow retry later, skip 24h negative stamp
                                hydratingPosterKeys.remove(key)
                            }
                            delay(if (node.source.equals("anilist", true)) 280L else 140L)
                        }
                    }
                }.awaitAll()
            }
            if (found.isNotEmpty()) {
                timelinePosterCacheStore.putBatchUrls(found, System.currentTimeMillis())
                _resolvedTimelinePosters.value = _resolvedTimelinePosters.value + found
                // Gently prefetch newly resolved Timeline posters into persistent vault_art/
                runCatching {
                    com.example.data.media.VaultArtworkStore.prefetchOwnedVaultArtwork(
                        context = ctx,
                        vaultLoader = com.example.ui.design.NovaImagePipeline.vaultImageLoader(ctx),
                        posterUrls = found.values.toList(),
                        tier = resolveEffectiveImageTier(),
                        requestedCap = _diskCacheCap.value,
                        maxItems = found.size
                    )
                }
            }
            if (notFound.isNotEmpty()) {
                timelinePosterCacheStore.markBatchNotFound(notFound, System.currentTimeMillis())
            }
        }
    }

    /**
     * Step 1 of the 2-step Timeline action flow: instantaneously adds the title to the Vault
     * as Plan (`watchlist`, progress 0), then runs metadata-only enrichment asynchronously
     * WITHOUT ever clobbering user `status` or `watchCount` if the user taps Step 2 right away.
     */
    fun addTimelineNodeToVault(node: StoryTimelineNode) {
        if (node.isUpcoming) {
            val isReminded = node.canonicalKey in _remindMeKeys.value
            showToast(
                message = "Not released yet — unlocks on release.",
                actionLabel = if (isReminded) null else "Remind Me",
                accent = WatchlistGold,
                coalescingKey = "unreleased_${node.nodeId}",
                onAction = if (isReminded) null else {
                    { toggleRemindMe(node.canonicalKey, node.title) }
                }
            )
            return
        }
        val key = node.canonicalKey
        if (!_inFlightTimelineKeys.value.contains(key)) {
            _inFlightTimelineKeys.value = _inFlightTimelineKeys.value + key
        } else {
            return
        }
        val existingLocal = node.localItemId?.let { id -> activeItems.value.firstOrNull { it.id == id } }
            ?: activeItems.value.firstOrNull {
                it.source.equals(node.source, true) && it.providerId == node.providerId
            }
        if (existingLocal != null) {
            _inFlightTimelineKeys.value = _inFlightTimelineKeys.value - key
            showToast("Already in your Vault", accent = WatchlistGold, coalescingKey = "in_vault_$key")
            return
        }

        val hydratedPoster = node.posterUrl?.takeIf { it.isNotBlank() } ?: _resolvedTimelinePosters.value[key]
        // 0ms optimistic flip to IN_VAULT_UNWATCHED (button immediately flips to "Mark Watched" / "Mark Read")
        _optimisticTimelineStates.value = _optimisticTimelineStates.value + (
            key to com.example.domain.TimelineOptimisticOverlay.OptimisticTimelineState(
                kind = com.example.domain.TimelineOptimisticOverlay.ActionKind.IN_VAULT_UNWATCHED,
                targetProgress = 0,
                targetRuntimeMin = node.runtimeMin
            )
        )

        val summary = UnifiedMediaSummary(
            source = node.source,
            providerId = node.providerId,
            mediaType = node.mediaType,
            title = node.title,
            posterUrl = hydratedPoster,
            accentHex = node.accentHex,
            totalEpisodes = node.totalEpisodes,
            runtimeMin = node.runtimeMin,
            providerFormat = node.formatBadge.uppercase(),
            airingStatus = "finished",
            isOngoing = false,
            releaseDate = node.releaseDate
        )
        viewModelScope.launch {
            try {
                when (val outcome = repo.addFromSummary(summary, status = "watchlist", initialProgress = 0)) {
                    is AddItemOutcome.Added -> {
                        val addedId = outcome.item.id
                        // Only clear optimistic state if user hasn't already escalated this key to COMPLETED
                        val cur = _optimisticTimelineStates.value[key]
                        if (cur?.kind == com.example.domain.TimelineOptimisticOverlay.ActionKind.IN_VAULT_UNWATCHED) {
                            _optimisticTimelineStates.value = _optimisticTimelineStates.value - key
                        } else if (cur != null) {
                            _optimisticTimelineStates.value = _optimisticTimelineStates.value + (key to cur.copy(localItemId = addedId))
                        }
                        showToast("Added ${node.title} to Plan", accent = ChampagneGold, coalescingKey = "added_$key")
                        // Async metadata-only enrichment (Guard #4): never overwrites status/watchCount & reconciles completed progress
                        launch(Dispatchers.IO) {
                            runCatching {
                                val res = repo.loadDetailsWithCache(
                                    source = node.source.lowercase(),
                                    providerId = node.providerId,
                                    mediaType = node.mediaType,
                                    width = 780
                                )
                                if (res is ProviderResult.Success) {
                                    repo.syncItemFromProviderSummaryWithOutcome(
                                        itemId = addedId,
                                        summary = res.data.summary,
                                        explicitAiredCount = res.data.airedCount,
                                        remoteDetails = res.data,
                                        preserveUserStatusAndReconcileCompleted = true
                                    )
                                    val poster = res.data.summary.posterUrl?.takeIf { it.isNotBlank() }
                                    if (poster != null) {
                                        timelinePosterCacheStore.putUrl(key, poster)
                                        _resolvedTimelinePosters.value = _resolvedTimelinePosters.value + (key to poster)
                                    }
                                }
                            }
                        }
                    }
                    is AddItemOutcome.Duplicate -> {
                        _optimisticTimelineStates.value = _optimisticTimelineStates.value - key
                        showToast("Already in your Vault", accent = WatchlistGold)
                    }
                    is AddItemOutcome.InTrash -> {
                        _optimisticTimelineStates.value = _optimisticTimelineStates.value - key
                        showToast("Found in Trash", actionLabel = "Restore", accent = WatchlistGold) {
                            restoreFromTrash(outcome.trashed.id)
                        }
                    }
                }
            } catch (t: Throwable) {
                _optimisticTimelineStates.value = _optimisticTimelineStates.value - key
                showToast("Could not add ${node.title}", accent = DroppedSoftRed)
            } finally {
                _inFlightTimelineKeys.value = _inFlightTimelineKeys.value - key
            }
        }
    }

    /**
     * Step 2 of the 2-step Timeline action flow: instantaneously marks an owned title Completed
     * with full runtime/episode/chapter progress across all 6 media types, persisting atomically
     * with clean rollback on failure.
     */
    fun markTimelineNodeComplete(node: StoryTimelineNode) {
        if (node.isUpcoming) {
            addTimelineNodeToVault(node)
            return
        }
        val key = node.canonicalKey
        val local = node.localItemId?.let { id -> activeItems.value.firstOrNull { it.id == id } }
            ?: activeItems.value.firstOrNull {
                it.source.equals(node.source, true) && it.providerId == node.providerId
            }
        if (local == null) {
            addTimelineNodeToVault(node)
            return
        }
        val localTotalEp = local.totalEpisodes
        if (node.episodeEnd != null && localTotalEp != null && node.episodeEnd < localTotalEp && !node.isMovieOrSpecial) {
            if (local.episode >= node.episodeEnd) {
                showToast(
                    "Already past Ep ${node.episodeEnd}",
                    accent = FrostCyan,
                    coalescingKey = "already_past_${node.nodeId}"
                )
            } else {
                applyItemProgress(local, node.episodeEnd, fromManualInput = false)
            }
            return
        }
        if (key in _inFlightTimelineKeys.value) return
        _inFlightTimelineKeys.value = _inFlightTimelineKeys.value + key

        val targetProgress = com.example.domain.TimelineOptimisticOverlay.resolveCompletedTargetProgress(
            mediaType = local.mediaType,
            totalEpisodes = local.totalEpisodes ?: node.totalEpisodes,
            totalChapters = local.totalChapters,
            runtimeMin = local.runtimeMin.takeIf { it > 0 } ?: node.runtimeMin,
            episodeEnd = node.episodeEnd
        )
        // 0ms optimistic flip to COMPLETED across Timeline header, bar, Next Up, and counts
        _optimisticTimelineStates.value = _optimisticTimelineStates.value + (
            key to com.example.domain.TimelineOptimisticOverlay.OptimisticTimelineState(
                kind = com.example.domain.TimelineOptimisticOverlay.ActionKind.COMPLETED,
                targetProgress = targetProgress,
                targetRuntimeMin = local.runtimeMin.takeIf { it > 0 } ?: node.runtimeMin,
                localItemId = local.id
            )
        )
        viewModelScope.launch {
            try {
                setItemStatus(local.id, "completed")
                // Keep optimistic overlay briefly until Room Flow delivers the committed completed row
                delay(180L)
                _optimisticTimelineStates.value = _optimisticTimelineStates.value - key
                if (local.posterUrl.isNullOrBlank()) {
                    resolveMissingArtwork(local)
                }
            } catch (t: Throwable) {
                _optimisticTimelineStates.value = _optimisticTimelineStates.value - key
                showToast("Could not mark ${node.title} complete", accent = DroppedSoftRed)
            } finally {
                _inFlightTimelineKeys.value = _inFlightTimelineKeys.value - key
            }
        }
    }

    /** Backwards-compatible router strictly preserving the 2-step flow (never auto-completes unowned titles). */
    fun markTimelineNodeWatched(node: StoryTimelineNode) {
        if (!node.isInVault && node.localItemId == null) {
            addTimelineNodeToVault(node)
        } else {
            markTimelineNodeComplete(node)
        }
    }

    fun jumpToTimelineEpisode(localItemId: String, targetEp: Int) {
        val local = activeItems.value.firstOrNull { it.id == localItemId } ?: return
        applyItemProgress(local, targetEp.coerceAtLeast(0), fromManualInput = false)
    }

    private fun parseDismissals(json: String): Map<String, Long> = runCatching {
        val obj = JSONObject(json)
        val map = mutableMapOf<String, Long>()
        obj.keys().forEach { key -> map[key] = obj.optLong(key, 0L) }
        map
    }.getOrDefault(emptyMap())

    private fun scheduleAllTabWave2(
        seq: Int,
        todaySaveKey: String,
        width: Int,
        tmdbReady: Boolean,
        mangaTrendSeed: List<UnifiedMediaSummary>
    ) {
        universeColdWave2Job?.cancel()
        universeColdWave2Job = viewModelScope.launch {
            kotlinx.coroutines.delay(250L)
            if (universeDiscoverySeq.get() != seq) return@launch
            if (!com.example.platform.ConnectivityObserver.isCurrentlyOnline(getApplication())) return@launch

            val wave2Sections = mutableListOf<UnifiedSection>()
            var sawTmdbError = false
            var anyTmdbSuccess = false

            fun trackTmdb(res: ProviderResult<List<UnifiedMediaSummary>>): List<UnifiedMediaSummary> = when (res) {
                is ProviderResult.Success -> {
                    if (res.data.isNotEmpty()) anyTmdbSuccess = true
                    res.data
                }
                is ProviderResult.Error -> {
                    sawTmdbError = true
                    emptyList()
                }
            }

            fun trackAni(res: ProviderResult<List<UnifiedMediaSummary>>): List<UnifiedMediaSummary> = when (res) {
                is ProviderResult.Success -> res.data
                is ProviderResult.Error -> emptyList()
            }

            try {
                // Wave 2 (deferred below-the-fold): 6 TMDB + 4 AniList = 10 calls.
                coroutineScope {
                    val tmdbActionMovieDef = if (tmdbReady) async { repo.tmdb.fetchDiscoverMovies(sortBy = "popularity.desc", withGenres = "28|53", page = 1, posterWidth = width, excludeJpAnimation = true) } else null
                    val tmdbActionTvDef = if (tmdbReady) async { repo.tmdb.fetchDiscoverTv(sortBy = "popularity.desc", withGenres = "10759|80", page = 1, posterWidth = width, excludeJpAnimation = true) } else null
                    val tmdbSciFiMovieDef = if (tmdbReady) async { repo.tmdb.fetchDiscoverMovies(sortBy = "popularity.desc", withGenres = "878|14", page = 1, posterWidth = width, excludeJpAnimation = true) } else null
                    val tmdbSciFiTvDef = if (tmdbReady) async { repo.tmdb.fetchDiscoverTv(sortBy = "popularity.desc", withGenres = "10765", page = 1, posterWidth = width, excludeJpAnimation = true) } else null
                    val tmdbTopMovieDef = if (tmdbReady) async { repo.tmdb.fetchTopRatedMovies(page = 1, posterWidth = width) } else null
                    val tmdbTopTvDef = if (tmdbReady) async { repo.tmdb.fetchTopRatedTv(page = 1, posterWidth = width) } else null

                    val aniActionDef = async { repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", genres = listOf("Action", "Thriller"), page = 1, perPage = 18) }
                    val aniSciFiDef = async { repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", genres = listOf("Sci-Fi", "Fantasy"), page = 1, perPage = 18) }
                    val aniTopDef = async { repo.aniList.fetchDiscovery("ANIME", "SCORE_DESC", page = 1, perPage = 18) }
                    val mangaTopDef = async { repo.aniList.fetchDiscovery("MANGA", "SCORE_DESC", page = 1, perPage = 12) }

                    val actionMovies = tmdbActionMovieDef?.let { trackTmdb(it.await()) }.orEmpty()
                    val actionTv = tmdbActionTvDef?.let { trackTmdb(it.await()) }.orEmpty()
                    val sciFiMovies = tmdbSciFiMovieDef?.let { trackTmdb(it.await()) }.orEmpty()
                    val sciFiTv = tmdbSciFiTvDef?.let { trackTmdb(it.await()) }.orEmpty()
                    val topMovies = tmdbTopMovieDef?.let { trackTmdb(it.await()) }.orEmpty()
                    val topTv = tmdbTopTvDef?.let { trackTmdb(it.await()) }.orEmpty()

                    val animeAction = UniverseMixer.strictlyAnime(trackAni(aniActionDef.await()), 18)
                    val animeSciFi = UniverseMixer.strictlyAnime(trackAni(aniSciFiDef.await()), 18)
                    val animeTop = UniverseMixer.strictlyAnime(trackAni(aniTopDef.await()), 18)
                    val mangaTop = UniverseMixer.strictlyManga(trackAni(mangaTopDef.await()), 12)

                    val mangaForAction = mangaTrendSeed.ifEmpty { mangaTop }
                    val actionRow = UniverseMixer.mixAllTab(actionMovies, actionTv, animeAction, mangaForAction, targetCount = 20)
                    val sciFiRow = UniverseMixer.mixAllTab(sciFiMovies, sciFiTv, animeSciFi, mangaTop, targetCount = 20)
                    val topRow = UniverseMixer.mixAllTab(topMovies, topTv, animeTop, mangaTop, targetCount = 20)

                    if (actionRow.isNotEmpty()) wave2Sections.add(UnifiedSection("all_action_thriller", "Action & Thriller", "Global adrenaline", actionRow))
                    if (sciFiRow.isNotEmpty()) wave2Sections.add(UnifiedSection("all_scifi_fantasy", "Sci-Fi & Fantasy", "Otherworldly picks", sciFiRow))
                    if (topRow.isNotEmpty()) wave2Sections.add(UnifiedSection("all_top_worldwide", "Top Rated Worldwide", "Highest acclaim", topRow))
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w("NOVA_UNIVERSE", "Universe Wave 2 deferred load failed: ${t.message}")
                return@launch
            }

            if (universeDiscoverySeq.get() != seq || wave2Sections.isEmpty()) return@launch
            val current = _universeState.value
            if (current.selectedCategory != "all") return@launch

            val pureWave2 = wave2Sections.mapNotNull { sec ->
                val pure = com.example.domain.UniverseDiscoveryFeedEngine.strictlyFilterForCategory("all", sec.items)
                if (pure.isNotEmpty()) sec.copy(items = pure) else null
            }
            if (pureWave2.isEmpty()) return@launch

            val byId = LinkedHashMap<String, UnifiedSection>()
            current.sections.forEach { byId[it.id] = it }
            pureWave2.forEach { byId[it.id] = it }
            val mergedSections = byId.values.toList()
            val mergedBento = UniverseMixer.dedupe(current.bentoItems + pureWave2.flatMap { it.items })
            val mergedHero = com.example.domain.UniverseDiscoveryFeedEngine.buildHeroPool(
                primary = current.trending.ifEmpty { mergedBento },
                overflow = mergedSections.flatMap { it.items }
            )

            _universeState.value = current.copy(
                trending = mergedHero,
                sections = mergedSections,
                bentoItems = mergedBento
            )

            val fullyComplete = pureWave2.size == 3 && !(tmdbReady && !anyTmdbSuccess && sawTmdbError)
            universeSessionCache["all"]?.let { prev ->
                universeSessionCache["all"] = prev.copy(
                    trending = mergedBento,
                    sections = mergedSections
                )
            }
            launch(Dispatchers.IO) {
                val dailyTtl = NovaRepository.DAILY_FEED_TTL_MS
                repo.saveDailyFeedPage("all", todaySaveKey, page = 1, items = mergedBento, hasMore = true)
                repo.saveCachedSummaries("universe_all_main", mergedHero, ttlMs = dailyTtl)
                val metaArr = org.json.JSONArray()
                mergedSections.forEach { sec ->
                    repo.saveCachedSummaries("universe_sec_${sec.id}", sec.items.take(TrendingLoopBuffer.MAX_TRENDING_POOL), ttlMs = dailyTtl)
                    metaArr.put(
                        org.json.JSONObject().apply {
                            put("id", sec.id)
                            put("title", sec.title)
                            put("meta", sec.meta)
                        }
                    )
                }
                repo.setSetting("universe_secs_meta_all_$todaySaveKey", metaArr.toString())
                repo.setSetting("universe_secs_complete_all_$todaySaveKey", if (fullyComplete) "true" else "false")
            }
        }
    }

    override fun onCleared() {
        universeColdWave2Job?.cancel()
        universeDiscoveryJob?.cancel()
        universeWaveJob?.cancel()
        bentoPaginationJob?.cancel()
        repo.aniList.cancelInFlight()
        repo.tmdb.cancelInFlight()
        super.onCleared()
    }

    companion object {
        private const val MAX_BACKUP_FILE_BYTES = 25 * 1024 * 1024
        private val SEASON_ENTRY_REGEX = Regex("""(?i)\b(season\s*\d+|part\s*\d+|cour\s*\d+|kouhen|k[oō]hen|2nd|3rd|4th|final\s+season|s\d+)\b|後編""")
        private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    }
}
