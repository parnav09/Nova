package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.media.ExifInterface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AddItemOutcome
import com.example.data.NovaRepository
import com.example.data.RestoreOutcome
import com.example.data.local.DraftEntity
import com.example.data.local.ItemLinkEntity
import com.example.data.local.ItemTagEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.NotePageEntity
import com.example.data.local.NovaDatabase
import com.example.data.local.ProgressLogEntity
import com.example.data.local.SystemLogEntity
import com.example.data.local.TagEntity
import com.example.data.remote.ProviderResult
import com.example.data.remote.UnifiedMediaDetails
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.NovaTextUtils
import com.example.domain.StatusAutomationEngine
import com.example.ui.design.ActionMutex
import com.example.ui.design.ChameleonColor
import com.example.ui.design.NovaToastState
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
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
    val selectedCategory: String = "all", // all, movies, anime, series, manga
    val searchQuery: String = "",
    val trending: List<UnifiedMediaSummary> = emptyList(),
    val upcoming: List<UnifiedMediaSummary> = emptyList(),
    val searchResults: List<UnifiedMediaSummary> = emptyList(),
    val isLoading: Boolean = true,
    val isSearching: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isOffline: Boolean = false,
    val currentPage: Int = 1,
    val tmdbConfigured: Boolean = false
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
    val reorderMode: Boolean = false
)

data class MiniPadTarget(
    val itemId: String,
    val title: String,
    val currentValue: Int,
    val maxValue: Int?,
    val isVolume: Boolean = false
)

class NovaViewModel(application: Application) : AndroidViewModel(application) {
    private val db = NovaDatabase.getInstance(application)
    val repo = NovaRepository(db)
    val actionMutex = ActionMutex(350L)

    // --- Navigation ---
    private val _currentTab = MutableStateFlow(NovaTab.UNIVERSE)
    val currentTab: StateFlow<NovaTab> = _currentTab.asStateFlow()

    private val _backStack = MutableStateFlow<List<SubRoute>>(emptyList())
    val backStack: StateFlow<List<SubRoute>> = _backStack.asStateFlow()

    private val _showSplash = MutableStateFlow(true)
    val showSplash: StateFlow<Boolean> = _showSplash.asStateFlow()

    // --- Hardware & Tier ---
    private val _hardwareSnapshot = MutableStateFlow(PhantomProfiler.evaluate(application))
    val hardwareSnapshot: StateFlow<HardwareSnapshot> = _hardwareSnapshot.asStateFlow()

    private val _tierPref = MutableStateFlow(TierPreference.AUTO)
    val tierPref: StateFlow<TierPreference> = _tierPref.asStateFlow()

    private val _hapticsEnabled = MutableStateFlow(true)
    val hapticsEnabled: StateFlow<Boolean> = _hapticsEnabled.asStateFlow()

    private val _toastSpeed = MutableStateFlow(ToastSpeed.NORMAL)
    val toastSpeed: StateFlow<ToastSpeed> = _toastSpeed.asStateFlow()

    private val _remindersOn = MutableStateFlow(true)
    val remindersOn: StateFlow<Boolean> = _remindersOn.asStateFlow()

    private val _autoPauseOn = MutableStateFlow(true)
    val autoPauseOn: StateFlow<Boolean> = _autoPauseOn.asStateFlow()

    private val _notifOn = MutableStateFlow(false)
    val notifOn: StateFlow<Boolean> = _notifOn.asStateFlow()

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

    // --- Reactive Room Data ---
    val activeItems: StateFlow<List<MediaItemEntity>> = repo.activeItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val trashItems: StateFlow<List<MediaItemEntity>> = repo.trashItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tags: StateFlow<List<TagEntity>> = repo.tags
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val itemTags: StateFlow<List<ItemTagEntity>> = repo.itemTags
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val links: StateFlow<List<ItemLinkEntity>> = repo.links
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val progressLogs: StateFlow<List<ProgressLogEntity>> = repo.progressLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val systemLogs: StateFlow<List<SystemLogEntity>> = repo.systemLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vaultStats: StateFlow<VaultStats> = combine(activeItems, progressLogs) { items, logs ->
        val now = NovaTextUtils.utcNowMs()
        val fourteenDaysAgo = now - 14L * 86_400_000L
        var totalWatch = 0
        var todayWatch = 0
        var totalRead = 0
        var recentCount = 0
        var recentUnits = 0

        for (log in logs) {
            val mins = log.delta * log.runtimeMin
            if (log.mediaType == "manga") {
                totalRead += mins
            } else {
                totalWatch += mins
                // Blueprint 10.5: catchup excluded from Today so daily stats stay honest!
                if (log.kind != "catchup" && NovaTextUtils.isSameLocalDay(log.atUtc, now)) {
                    todayWatch += mins
                }
            }
            if (log.delta > 0 && log.atUtc >= fourteenDaysAgo) {
                recentCount++
                recentUnits += log.delta
            }
        }

        val backlog = items.filter { it.status == "watching" || it.status == "watchlist" }
            .sumOf { item ->
                if (item.mediaType == "manga") 0
                else {
                    val left = com.example.domain.TrackingEngine.remainingCount(
                        item.primaryProgress, item.primaryTotal, item.airedCount, item.isOngoing
                    ) ?: 0
                    left * item.runtimeMin
                }
            }

        VaultStats(
            totalWatchMinutes = totalWatch.coerceAtLeast(0),
            todayWatchMinutes = todayWatch.coerceAtLeast(0),
            totalReadingMinutes = totalRead.coerceAtLeast(0),
            backlogMinutes = backlog.coerceAtLeast(0),
            recentEntries14Days = recentCount,
            recentUnits14Days = recentUnits
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VaultStats())

    // --- UI States ---
    private val _homeFilter = MutableStateFlow(HomeFilterState())
    val homeFilter: StateFlow<HomeFilterState> = _homeFilter.asStateFlow()

    private val _universeState = MutableStateFlow(UniverseState(tmdbConfigured = repo.tmdb.isConfigured))
    val universeState: StateFlow<UniverseState> = _universeState.asStateFlow()

    private val _plusSheet = MutableStateFlow(PlusSheetState())
    val plusSheet: StateFlow<PlusSheetState> = _plusSheet.asStateFlow()

    private val _miniPad = MutableStateFlow<MiniPadTarget?>(null)
    val miniPad: StateFlow<MiniPadTarget?> = _miniPad.asStateFlow()

    private val _activeToast = MutableStateFlow<NovaToastState?>(null)
    val activeToast: StateFlow<NovaToastState?> = _activeToast.asStateFlow()
    private var toastJob: Job? = null

    private val _detailRemoteData = MutableStateFlow<UnifiedMediaDetails?>(null)
    val detailRemoteData: StateFlow<UnifiedMediaDetails?> = _detailRemoteData.asStateFlow()

    private val _detailLoading = MutableStateFlow(false)
    val detailLoading: StateFlow<Boolean> = _detailLoading.asStateFlow()

    private val _providerSearchResults = MutableStateFlow<List<UnifiedMediaSummary>>(emptyList())
    val providerSearchResults: StateFlow<List<UnifiedMediaSummary>> = _providerSearchResults.asStateFlow()

    private var universeSearchJob: Job? = null
    private var plusSearchJob: Job? = null
    private val pendingProgressWrites = mutableMapOf<String, Job>()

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
            hasActiveOverlay = sheet.isOpen
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NovaTierConfig())

    init {
        viewModelScope.launch {
            // Hydrate saved settings silently
            _tierPref.value = TierPreference.fromKey(repo.getSetting(NovaRepository.KEY_TIER_PREF, "auto"))
            _hapticsEnabled.value = repo.getSetting(NovaRepository.KEY_HAPTICS_ON, "true").toBooleanStrictOrNull() ?: true
            _toastSpeed.value = ToastSpeed.fromKey(repo.getSetting(NovaRepository.KEY_TOAST_SPEED, "normal"))
            _remindersOn.value = repo.getSetting(NovaRepository.KEY_REMINDERS_ON, "true").toBooleanStrictOrNull() ?: true
            _autoPauseOn.value = repo.getSetting(NovaRepository.KEY_AUTOPAUSE_ON, "true").toBooleanStrictOrNull() ?: true
            _notifOn.value = repo.getSetting(NovaRepository.KEY_NOTIF_ON, "false").toBooleanStrictOrNull() ?: false
            _showBacklog.value = repo.getSetting(NovaRepository.KEY_SHOW_BACKLOG, "true").toBooleanStrictOrNull() ?: true
            _notesCapacityMode.value = repo.getSetting(NovaRepository.KEY_NOTES_CAPACITY, "auto")
            _displayName.value = repo.getSetting(NovaRepository.KEY_DISPLAY_NAME, "Vault Explorer")
            _lastBackupAt.value = repo.getSetting(NovaRepository.KEY_LAST_BACKUP_AT, "").toLongOrNull()
            _dismissedReminders.value = parseDismissals(repo.getSetting(NovaRepository.KEY_REMINDER_DISMISSALS, "{}"))

            // First launch lands on Universe; later launches land on Home (Blueprint 3.2)
            val completedFirst = repo.hasCompletedFirstLaunch()
            _currentTab.value = if (completedFirst) NovaTab.HOME else NovaTab.UNIVERSE
            if (!completedFirst) repo.markFirstLaunchDone()

            // Run hidden startup janitor + initial live Universe load
            launch { repo.runStartupJanitor() }
            launch { loadUniverseDiscovery(category = "all", resetPage = true) }

            // Splash portal duration (0.8-1.2s Apex, soft crossfade lower)
            delay(if (_hardwareSnapshot.value.autoRecommendedTier == PerformanceTier.APEX) 1050L else 750L)
            _showSplash.value = false
        }
    }

    fun refreshHardwareSnapshot() {
        _hardwareSnapshot.value = PhantomProfiler.evaluate(getApplication())
    }

    // --- Navigation & Back Policy (Blueprint 3.1) ---
    fun selectTab(tab: NovaTab) {
        _backStack.value = emptyList()
        _currentTab.value = tab
        if (tab == NovaTab.UNIVERSE && _universeState.value.trending.isEmpty() && !_universeState.value.isLoading) {
            loadUniverseDiscovery(_universeState.value.selectedCategory, resetPage = true)
        }
    }

    fun openDetailsForItem(itemId: String) {
        _backStack.value = _backStack.value + SubRoute.Details(itemId = itemId)
        val item = activeItems.value.firstOrNull { it.id == itemId }
        if (item != null && item.providerId.isNotBlank() && item.source != "custom") {
            fetchRemoteDetails(item.source, item.providerId, item.mediaType)
        } else {
            _detailRemoteData.value = null
            _detailLoading.value = false
        }
    }

    fun openDetailsForSummary(summary: UnifiedMediaSummary) {
        val existing = activeItems.value.firstOrNull {
            it.source == summary.source && it.providerId == summary.providerId
        }
        _backStack.value = _backStack.value + SubRoute.Details(itemId = existing?.id, summary = summary)
        fetchRemoteDetails(summary.source, summary.providerId, summary.mediaType)
    }

    private fun fetchRemoteDetails(source: String, providerId: String, mediaType: String) {
        _detailLoading.value = true
        _detailRemoteData.value = null
        viewModelScope.launch {
            val width = tierConfig.value.posterDetailWidth
            when (val res = repo.loadDetailsWithCache(source, providerId, mediaType, width)) {
                is ProviderResult.Success -> _detailRemoteData.value = res.data
                is ProviderResult.Error -> _detailRemoteData.value = null
            }
            _detailLoading.value = false
        }
    }

    fun pushRoute(route: SubRoute) {
        _backStack.value = _backStack.value + route
    }

    /** Returns true if consumed internally; false lets Android exit natively from Home with no toast. */
    fun handleBack(): Boolean {
        if (_miniPad.value != null) {
            _miniPad.value = null
            return true
        }
        if (_plusSheet.value.isOpen) {
            closePlusSheet()
            return true
        }
        if (_backStack.value.isNotEmpty()) {
            _backStack.value = _backStack.value.dropLast(1)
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
        onAction: (() -> Unit)? = null
    ) {
        toastJob?.cancel()
        val state = NovaToastState(
            id = System.currentTimeMillis(),
            message = message,
            actionLabel = actionLabel,
            isUndo = isUndo,
            accent = accent,
            onAction = onAction
        )
        _activeToast.value = state
        val durationMs = if (isUndo) 5000L else _toastSpeed.value.durationFor(message)
        toastJob = viewModelScope.launch {
            delay(durationMs)
            if (_activeToast.value?.id == state.id) _activeToast.value = null
        }
    }

    fun invokeToastAction() {
        val current = _activeToast.value ?: return
        _activeToast.value = null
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

    fun setHomeSort(sort: String) {
        _homeFilter.value = _homeFilter.value.copy(sortMode = sort)
    }

    fun setHomeSearch(query: String) {
        _homeFilter.value = _homeFilter.value.copy(searchQuery = query)
    }

    fun toggleReorderMode() {
        _homeFilter.value = _homeFilter.value.copy(reorderMode = !_homeFilter.value.reorderMode)
    }

    fun stepItemProgress(item: MediaItemEntity, delta: Int) {
        val target = (item.primaryProgress + delta).coerceAtLeast(0)
        applyItemProgress(item, target)
    }

    fun applyItemProgress(item: MediaItemEntity, targetProgress: Int, unlockPlusOne: Boolean = false) {
        val previousProgress = item.primaryProgress
        pendingProgressWrites[item.id]?.cancel()
        pendingProgressWrites[item.id] = viewModelScope.launch {
            val updated = repo.updateProgress(item.id, targetProgress, unlockPlusOne)
            if (updated != null) {
                val appliedDelta = updated.primaryProgress - previousProgress
                if (appliedDelta != 0) {
                    val unit = if (item.mediaType == "manga") "Ch" else "Ep"
                    when {
                        updated.status == "completed" && item.status != "completed" -> {
                            showToast("Congratulations! You finished ${item.title}", accent = CompletedMint)
                        }
                        appliedDelta == 1 -> showToast(
                            "1 $unit added",
                            actionLabel = "Undo",
                            isUndo = true,
                            accent = FrostCyan
                        ) {
                            viewModelScope.launch { repo.updateProgress(item.id, previousProgress) }
                        }
                        appliedDelta > 1 -> showToast("Updated to $unit ${updated.primaryProgress}", accent = FrostCyan)
                    }
                }
            }
        }
    }

    fun stepVolume(item: MediaItemEntity, delta: Int) {
        viewModelScope.launch { repo.incrementVolume(item.id, delta) }
    }

    fun openMiniPad(item: MediaItemEntity) {
        _miniPad.value = MiniPadTarget(
            itemId = item.id,
            title = item.title,
            currentValue = item.primaryProgress,
            maxValue = if (item.isOngoing) null else item.primaryTotal
        )
    }

    fun dismissMiniPad() {
        _miniPad.value = null
    }

    fun confirmMiniPad(value: Int) {
        val target = _miniPad.value ?: return
        _miniPad.value = null
        val item = activeItems.value.firstOrNull { it.id == target.itemId } ?: return
        applyItemProgress(item, value)
    }

    fun setItemStatus(itemId: String, status: String, holdReason: String = "") {
        viewModelScope.launch {
            repo.setStatus(itemId, status, holdReason)
            showToast("Moved to ${status.replaceFirstChar { it.uppercase() }}", accent = FrostCyan)
        }
    }

    fun togglePinItem(itemId: String) {
        viewModelScope.launch { repo.togglePin(itemId) }
    }

    fun deleteItemWithUndo(item: MediaItemEntity) {
        viewModelScope.launch {
            repo.softDelete(item.id)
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
        _universeState.value = _universeState.value.copy(selectedCategory = category, currentPage = 1)
        loadUniverseDiscovery(category, resetPage = true)
    }

    fun loadUniverseDiscovery(category: String, resetPage: Boolean) {
        val page = if (resetPage) 1 else _universeState.value.currentPage + 1
        _universeState.value = _universeState.value.copy(
            isLoading = resetPage,
            isLoadingMore = !resetPage,
            tmdbConfigured = repo.tmdb.isConfigured
        )
        viewModelScope.launch {
            val width = tierConfig.value.posterCardWidth
            val results = mutableListOf<UnifiedMediaSummary>()
            var upcomingList = if (resetPage) emptyList() else _universeState.value.upcoming
            var anySuccess = false
            var sawNetworkFail = false

            when (category) {
                "anime" -> {
                    when (val res = repo.aniList.fetchDiscovery("ANIME", "TRENDING_DESC", page = page)) {
                        is ProviderResult.Success -> { results.addAll(res.data); anySuccess = true }
                        is ProviderResult.Error -> sawNetworkFail = res.category == "network"
                    }
                    if (resetPage) {
                        when (val up = repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", status = "NOT_YET_RELEASED", page = 1, perPage = 14)) {
                            is ProviderResult.Success -> upcomingList = up.data
                            is ProviderResult.Error -> Unit
                        }
                    }
                }
                "manga" -> {
                    when (val res = repo.aniList.fetchDiscovery("MANGA", "TRENDING_DESC", page = page)) {
                        is ProviderResult.Success -> { results.addAll(res.data); anySuccess = true }
                        is ProviderResult.Error -> sawNetworkFail = res.category == "network"
                    }
                    if (resetPage) {
                        when (val up = repo.aniList.fetchDiscovery("MANGA", "POPULARITY_DESC", status = "RELEASING", page = 1, perPage = 14)) {
                            is ProviderResult.Success -> upcomingList = up.data
                            is ProviderResult.Error -> Unit
                        }
                    }
                }
                "movies" -> {
                    if (repo.tmdb.isConfigured) {
                        when (val res = repo.tmdb.fetchTrending("movie", width)) {
                            is ProviderResult.Success -> { results.addAll(res.data); anySuccess = true }
                            is ProviderResult.Error -> sawNetworkFail = res.category == "network"
                        }
                    }
                    // Include anime movies from AniList (Blueprint 3.4: Movies includes anime movies!)
                    when (val res = repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", page = page, perPage = 20)) {
                        is ProviderResult.Success -> {
                            results.addAll(res.data.filter { it.mediaType == "movie" })
                            anySuccess = true
                        }
                        is ProviderResult.Error -> sawNetworkFail = sawNetworkFail || res.category == "network"
                    }
                }
                "series" -> {
                    if (repo.tmdb.isConfigured) {
                        when (val res = repo.tmdb.fetchTrending("tv", width)) {
                            is ProviderResult.Success -> { results.addAll(res.data); anySuccess = true }
                            is ProviderResult.Error -> sawNetworkFail = res.category == "network"
                        }
                    } else {
                        anySuccess = true // Honest state: TMDB optional key missing
                    }
                }
                else -> {
                    // Daily-seeded shuffle mix across anime, manga, and optional TMDB
                    val seed = NovaTextUtils.formatBackupDate(NovaTextUtils.utcNowMs()).hashCode()
                    val animeRes = repo.aniList.fetchDiscovery("ANIME", "TRENDING_DESC", page = page, perPage = 14)
                    val mangaRes = repo.aniList.fetchDiscovery("MANGA", "TRENDING_DESC", page = page, perPage = 10)
                    if (animeRes is ProviderResult.Success) { results.addAll(animeRes.data); anySuccess = true }
                    if (mangaRes is ProviderResult.Success) { results.addAll(mangaRes.data); anySuccess = true }
                    if (repo.tmdb.isConfigured) {
                        val tmdbMovie = repo.tmdb.fetchTrending("movie", width)
                        if (tmdbMovie is ProviderResult.Success) { results.addAll(tmdbMovie.data.take(6)); anySuccess = true }
                    }
                    if (!anySuccess && (animeRes is ProviderResult.Error && animeRes.category == "network")) {
                        sawNetworkFail = true
                    }
                    if (results.isNotEmpty()) {
                        results.shuffle(Random(seed + page))
                    }
                    if (resetPage) {
                        when (val up = repo.aniList.fetchDiscovery("ANIME", "POPULARITY_DESC", status = "NOT_YET_RELEASED", page = 1, perPage = 12)) {
                            is ProviderResult.Success -> upcomingList = up.data
                            is ProviderResult.Error -> Unit
                        }
                    }
                }
            }

            val merged = if (resetPage) {
                results.distinctBy { "${it.source}:${it.providerId}" }
            } else {
                (_universeState.value.trending + results).distinctBy { "${it.source}:${it.providerId}" }
            }

            _universeState.value = _universeState.value.copy(
                trending = merged,
                upcoming = upcomingList,
                isLoading = false,
                isLoadingMore = false,
                isOffline = !anySuccess && sawNetworkFail,
                currentPage = page
            )
        }
    }

    fun onUniverseSearchQueryChange(query: String) {
        _universeState.value = _universeState.value.copy(searchQuery = query)
        universeSearchJob?.cancel()
        if (query.trim().length < 2) {
            _universeState.value = _universeState.value.copy(searchResults = emptyList(), isSearching = false)
            return
        }
        universeSearchJob = viewModelScope.launch {
            delay(300L) // Blueprint 3.4: 300ms debounce
            _universeState.value = _universeState.value.copy(isSearching = true)
            val combined = mutableListOf<UnifiedMediaSummary>()
            val anilistFilter = when (_universeState.value.selectedCategory) {
                "anime" -> "ANIME"
                "manga" -> "MANGA"
                else -> null
            }
            when (val res = repo.aniList.search(query, anilistFilter)) {
                is ProviderResult.Success -> combined.addAll(res.data)
                is ProviderResult.Error -> Unit
            }
            if (repo.tmdb.isConfigured) {
                when (val res = repo.tmdb.search(query, tierConfig.value.posterCardWidth)) {
                    is ProviderResult.Success -> combined.addAll(res.data)
                    is ProviderResult.Error -> Unit
                }
            }
            _universeState.value = _universeState.value.copy(
                searchResults = combined.distinctBy { "${it.source}:${it.providerId}" },
                isSearching = false
            )
        }
    }

    fun quickAddFromUniverse(summary: UnifiedMediaSummary) {
        if (!actionMutex.tryAcquire()) return
        val existing = activeItems.value.firstOrNull {
            it.source == summary.source && it.providerId == summary.providerId
        }
        if (existing != null) {
            showToast("Already in your Vault", actionLabel = "Open", accent = WatchlistGold) {
                openDetailsForItem(existing.id)
            }
            return
        }
        // Smart Quick Add: Movies add silently to Watchlist; others open prefilled Plus sheet (Blueprint 3.4)
        if (summary.mediaType == "movie") {
            viewModelScope.launch {
                when (val outcome = repo.addFromSummary(summary, status = "watchlist")) {
                    is AddItemOutcome.Added -> showToast("Added ${summary.title}", accent = CompletedMint)
                    is AddItemOutcome.Duplicate -> showToast("Already in your Vault", accent = WatchlistGold)
                    is AddItemOutcome.InTrash -> showToast("Found in Trash", actionLabel = "Restore", accent = WatchlistGold) {
                        restoreFromTrash(outcome.trashed.id)
                    }
                }
            }
        } else {
            openPlusSheet(prefilledSummary = summary)
        }
    }

    // --- Plus Sheet (Add & Edit) ---
    fun openPlusSheet(editingItemId: String? = null, prefilledSummary: UnifiedMediaSummary? = null) {
        viewModelScope.launch {
            val draft = if (editingItemId == null && prefilledSummary == null) repo.getDraft() else null
            _providerSearchResults.value = emptyList()
            _plusSheet.value = PlusSheetState(
                isOpen = true,
                editingItemId = editingItemId,
                prefilledSummary = prefilledSummary,
                restoredDraft = draft
            )
        }
    }

    fun closePlusSheet() {
        _plusSheet.value = PlusSheetState(isOpen = false)
        _providerSearchResults.value = emptyList()
    }

    fun searchForPlusSheet(query: String) {
        plusSearchJob?.cancel()
        if (query.trim().length < 2) {
            _providerSearchResults.value = emptyList()
            return
        }
        plusSearchJob = viewModelScope.launch {
            delay(300L)
            val list = mutableListOf<UnifiedMediaSummary>()
            when (val res = repo.aniList.search(query, perPage = 8)) {
                is ProviderResult.Success -> list.addAll(res.data)
                is ProviderResult.Error -> Unit
            }
            if (repo.tmdb.isConfigured) {
                when (val res = repo.tmdb.search(query)) {
                    is ProviderResult.Success -> list.addAll(res.data.take(6))
                    is ProviderResult.Error -> Unit
                }
            }
            _providerSearchResults.value = list.distinctBy { "${it.source}:${it.providerId}" }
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
        saveAndAddAnother: Boolean,
        onSaved: (MediaItemEntity?) -> Unit
    ) {
        if (!actionMutex.tryAcquire()) return
        val cleanTitle = NovaTextUtils.sanitizePlainText(title)
        if (cleanTitle.isEmpty()) return

        viewModelScope.launch {
            val now = NovaTextUtils.utcNowMs()
            val parsedTags = tagsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }

            if (editingItemId != null) {
                val existing = activeItems.value.firstOrNull { it.id == editingItemId }
                if (existing != null) {
                    val resolved = ContentClassifierAndRuntimeResolver.resolve(
                        mediaType = mediaType,
                        originCountry = existing.originCountry,
                        network = existing.network,
                        totalEpisodes = totalEpisodes,
                        providerRuntimeMin = providerRuntimeMin ?: existing.runtimeMin.takeIf { existing.runtimeSource == "provider" },
                        userOverrideMin = runtimeOverrideMin
                    )
                    // Reset irrelevant fields safely when media type changes (D-37)
                    val updated = existing.copy(
                        mediaType = mediaType,
                        title = cleanTitle,
                        titleNorm = NovaTextUtils.normalizeTitle(cleanTitle),
                        status = status,
                        isOngoing = isOngoing,
                        season = if (mediaType == "series" || mediaType == "anime") season else 1,
                        episode = if (mediaType == "anime" || mediaType == "series") episode else 0,
                        totalEpisodes = if (mediaType == "anime" || mediaType == "series") totalEpisodes else null,
                        chapter = if (mediaType == "manga") chapter else 0,
                        volume = if (mediaType == "manga") volume else 0,
                        totalChapters = if (mediaType == "manga") totalChapters else null,
                        watchCount = if (mediaType == "movie") watchCount else 0,
                        runtimeMin = resolved.runtimeMin,
                        runtimeSource = resolved.runtimeSource,
                        runtimeUserOverride = runtimeOverrideMin,
                        subtype = resolved.subtype,
                        posterUrl = posterUrl ?: existing.posterUrl,
                        posterKind = if (!posterUrl.isNullOrBlank() && !posterUrl.startsWith("http")) "custom" else existing.posterKind,
                        updatedAt = now,
                        lastProgressAt = now
                    )
                    repo.updateItemAndTags(updated, parsedTags)
                    showToast("Updated $cleanTitle", accent = CompletedMint)
                    onSaved(updated)
                    if (!saveAndAddAnother) closePlusSheet()
                    return@launch
                }
            }

            val resolved = ContentClassifierAndRuntimeResolver.resolve(
                mediaType = mediaType,
                totalEpisodes = totalEpisodes,
                providerRuntimeMin = providerRuntimeMin,
                userOverrideMin = runtimeOverrideMin
            )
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

            val newItem = MediaItemEntity(
                id = UUID.randomUUID().toString(),
                source = source,
                providerId = providerId,
                mediaType = mediaType,
                title = cleanTitle,
                titleNorm = NovaTextUtils.normalizeTitle(cleanTitle),
                status = status,
                isOngoing = isOngoing,
                season = season,
                episode = if (mediaType == "anime" || mediaType == "series") episode else 0,
                totalEpisodes = if (mediaType == "anime" || mediaType == "series") totalEpisodes else null,
                chapter = if (mediaType == "manga") chapter else 0,
                volume = if (mediaType == "manga") volume else 0,
                totalChapters = if (mediaType == "manga") totalChapters else null,
                watchCount = if (mediaType == "movie") watchCount else 0,
                runtimeMin = resolved.runtimeMin,
                runtimeSource = resolved.runtimeSource,
                runtimeUserOverride = runtimeOverrideMin,
                subtype = resolved.subtype,
                studio = studio,
                releaseDate = releaseDate,
                hook = NovaTextUtils.buildHook(synopsis),
                synopsis = synopsis,
                publicRating = publicRating,
                posterUrl = posterUrl,
                backdropUrl = backdropUrl ?: posterUrl,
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
                    showToast("Added $cleanTitle to Vault", accent = CompletedMint)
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

    // --- Suggested Path Batch Add (Blueprint 10.3, D-48) ---
    fun addSuggestedPath(originItemId: String?, relations: List<UnifiedMediaSummary>) {
        viewModelScope.launch {
            var addedCount = 0
            val linkedIds = mutableListOf<String>()
            originItemId?.let { linkedIds.add(it) }
            for (summary in relations) {
                when (val outcome = repo.addFromSummary(summary, status = "watchlist")) {
                    is AddItemOutcome.Added -> {
                        addedCount++
                        linkedIds.add(outcome.item.id)
                    }
                    is AddItemOutcome.Duplicate -> linkedIds.add(outcome.existing.id)
                    is AddItemOutcome.InTrash -> Unit
                }
            }
            for (i in 0 until linkedIds.size - 1) {
                repo.linkItems(linkedIds[i], linkedIds[i + 1], "suggested_path")
            }
            showToast(
                if (addedCount > 0) "Added $addedCount titles in order" else "All titles already in your Vault",
                accent = CompletedMint
            )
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
        viewModelScope.launch { repo.setSetting(NovaRepository.KEY_AUTOPAUSE_ON, on.toString()) }
    }

    fun setNotifOn(on: Boolean) {
        _notifOn.value = on
        viewModelScope.launch { repo.setSetting(NovaRepository.KEY_NOTIF_ON, on.toString()) }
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
            getApplication<Application>().cacheDir.deleteRecursively()
            withContext(Dispatchers.Main) {
                showToast("Cache cleared", accent = CompletedMint)
            }
        }
    }

    fun markHealthLogsRead() {
        viewModelScope.launch { repo.markHealthLogsRead() }
    }

    fun clearHealthLogs() {
        viewModelScope.launch { repo.clearHealthLogs() }
    }

    suspend fun createBackupFile(): File = withContext(Dispatchers.IO) {
        val json = repo.exportBackupJson()
        val dir = File(getApplication<Application>().cacheDir, "backups").apply { mkdirs() }
        val fileName = "NOVA-Backup-${NovaTextUtils.formatBackupDate(NovaTextUtils.utcNowMs())}.json"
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

    fun restoreFromUri(uri: Uri) {
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (raw.isNullOrBlank()) {
                showToast("This backup file is invalid or damaged. Nothing was changed.", accent = DroppedSoftRed)
                return@launch
            }
            when (val res = repo.restoreFromBackupJson(raw)) {
                is RestoreOutcome.Restored -> showToast(
                    "Restored ${res.addedCount} added, ${res.mergedCount} merged",
                    accent = CompletedMint
                )
                is RestoreOutcome.Invalid -> showToast(res.message, accent = DroppedSoftRed)
            }
        }
    }

    fun saveNotePage(itemId: String, pageIndex: Int, text: String) {
        viewModelScope.launch { repo.saveNotePage(itemId, pageIndex, text) }
    }

    private fun parseDismissals(json: String): Map<String, Long> = runCatching {
        val obj = JSONObject(json)
        val map = mutableMapOf<String, Long>()
        obj.keys().forEach { key -> map[key] = obj.optLong(key, 0L) }
        map
    }.getOrDefault(emptyMap())
}
