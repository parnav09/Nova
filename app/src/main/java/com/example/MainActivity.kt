package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.NovaTab
import com.example.ui.NovaViewModel
import com.example.ui.SubRoute
import com.example.ui.design.MiniPadDialog
import com.example.ui.design.NovaToastPill
import com.example.ui.screens.DataSourcesScreen
import com.example.ui.screens.DesignLabScreen
import com.example.ui.screens.DetailsScreen
import com.example.ui.screens.DevLogsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PlusBottomSheet
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SecretNotesScreen
import com.example.ui.screens.SuperTagScreen
import com.example.ui.screens.SystemHealthScreen
import com.example.ui.screens.TimelinesTagsScreen
import com.example.ui.screens.TrashScreen
import com.example.ui.screens.UniverseScreen
import com.example.ui.theme.AlertDotRed
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillStatic
import com.example.ui.theme.LogoNavyBg
import com.example.ui.theme.NovaTheme
import com.example.ui.theme.PerformanceTier
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack

class MainActivity : ComponentActivity() {
    private val viewModel: NovaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK)
        )
        setContent {
            NovaApp(viewModel = viewModel)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NovaApp(viewModel: NovaViewModel) {
    val tierConfig by viewModel.tierConfig.collectAsStateWithLifecycle()
    val showSplash by viewModel.showSplash.collectAsStateWithLifecycle()
    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val backStack by viewModel.backStack.collectAsStateWithLifecycle()
    val activeItems by viewModel.activeItems.collectAsStateWithLifecycle()
    val trashItems by viewModel.trashItems.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val itemTags by viewModel.itemTags.collectAsStateWithLifecycle()
    val systemLogs by viewModel.systemLogs.collectAsStateWithLifecycle()
    val vaultStats by viewModel.vaultStats.collectAsStateWithLifecycle()
    val homeFilter by viewModel.homeFilter.collectAsStateWithLifecycle()
    val universeState by viewModel.universeState.collectAsStateWithLifecycle()
    val plusSheet by viewModel.plusSheet.collectAsStateWithLifecycle()
    val providerSearchResults by viewModel.providerSearchResults.collectAsStateWithLifecycle()
    val miniPad by viewModel.miniPad.collectAsStateWithLifecycle()
    val activeToast by viewModel.activeToast.collectAsStateWithLifecycle()
    val detailRemote by viewModel.detailRemoteData.collectAsStateWithLifecycle()
    val detailLoading by viewModel.detailLoading.collectAsStateWithLifecycle()
    val hardware by viewModel.hardwareSnapshot.collectAsStateWithLifecycle()
    val tierPref by viewModel.tierPref.collectAsStateWithLifecycle()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val toastSpeed by viewModel.toastSpeed.collectAsStateWithLifecycle()
    val remindersOn by viewModel.remindersOn.collectAsStateWithLifecycle()
    val autoPauseOn by viewModel.autoPauseOn.collectAsStateWithLifecycle()
    val notifOn by viewModel.notifOn.collectAsStateWithLifecycle()
    val showBacklog by viewModel.showBacklog.collectAsStateWithLifecycle()
    val notesCapacityMode by viewModel.notesCapacityMode.collectAsStateWithLifecycle()
    val displayName by viewModel.displayName.collectAsStateWithLifecycle()
    val lastBackupAt by viewModel.lastBackupAt.collectAsStateWithLifecycle()
    val dismissedReminders by viewModel.dismissedReminders.collectAsStateWithLifecycle()

    val unreadHealthCount = systemLogs.count { it.readAt == null }
    val imeVisible = WindowInsets.isImeVisible

    // Re-evaluate hardware profile silently on resume (Battery Saver / network changes, C-01)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshHardwareSnapshot()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Exact Blueprint 3.1 Back Policy: sub-pages -> tab root -> Home -> native exit (no toast!)
    BackHandler(enabled = backStack.isNotEmpty() || plusSheet.isOpen || miniPad != null || currentTab != NovaTab.HOME) {
        viewModel.handleBack()
    }

    NovaTheme(tierConfig = tierConfig) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(VoidBlack)
        ) {
            // Root tab content
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "tab_content"
            ) { tab ->
                when (tab) {
                    NovaTab.HOME -> HomeScreen(
                        allItems = activeItems,
                        filter = homeFilter,
                        stats = vaultStats,
                        remindersOn = remindersOn,
                        dismissedReminders = dismissedReminders,
                        onMediaTypeChange = viewModel::setHomeMediaType,
                        onStatusChange = viewModel::setHomeStatus,
                        onSearchChange = viewModel::setHomeSearch,
                        onSortChange = viewModel::setHomeSort,
                        onToggleReorder = viewModel::toggleReorderMode,
                        onMoveOrder = viewModel::moveWatchlistItem,
                        onOpenDetails = viewModel::openDetailsForItem,
                        onOpenPlus = { viewModel.openPlusSheet() },
                        onEditItem = { id -> viewModel.openPlusSheet(editingItemId = id) },
                        onStepProgress = viewModel::stepItemProgress,
                        onOpenMiniPad = viewModel::openMiniPad,
                        onSetStatus = viewModel::setItemStatus,
                        onTogglePin = viewModel::togglePinItem,
                        onDeleteItem = viewModel::deleteItemWithUndo,
                        onDismissReminder = viewModel::dismissReminderFor7Days,
                        onGoToTimelines = { viewModel.selectTab(NovaTab.TIMELINES) },
                        onGoToProfile = { viewModel.selectTab(NovaTab.PROFILE) }
                    )

                    NovaTab.UNIVERSE -> UniverseScreen(
                        state = universeState,
                        vaultItems = activeItems,
                        onSelectCategory = viewModel::setUniverseCategory,
                        onSearchChange = viewModel::onUniverseSearchQueryChange,
                        onOpenSummary = viewModel::openDetailsForSummary,
                        onQuickAdd = viewModel::quickAddFromUniverse,
                        onCreateCustom = { viewModel.openPlusSheet() },
                        onLoadMore = { viewModel.loadUniverseDiscovery(universeState.selectedCategory, resetPage = false) },
                        onGoToVault = { viewModel.selectTab(NovaTab.HOME) },
                        onRetry = { viewModel.loadUniverseDiscovery(universeState.selectedCategory, resetPage = true) }
                    )

                    NovaTab.TIMELINES -> TimelinesTagsScreen(
                        allItems = activeItems,
                        tags = tags,
                        itemTags = itemTags,
                        onOpenDetails = viewModel::openDetailsForItem,
                        onOpenSuperTag = { id -> viewModel.pushRoute(SubRoute.SuperTag(id)) }
                    )

                    NovaTab.PROFILE -> ProfileScreen(
                        displayName = displayName,
                        items = activeItems,
                        trashCount = trashItems.size,
                        unreadHealthCount = unreadHealthCount,
                        stats = vaultStats,
                        hardware = hardware,
                        tierPref = tierPref,
                        activeTier = tierConfig.activeTier,
                        hapticsEnabled = hapticsEnabled,
                        toastSpeed = toastSpeed,
                        remindersOn = remindersOn,
                        autoPauseOn = autoPauseOn,
                        notifOn = notifOn,
                        showBacklog = showBacklog,
                        notesCapacityMode = notesCapacityMode,
                        lastBackupAt = lastBackupAt,
                        onDisplayNameChange = viewModel::setDisplayName,
                        onTierPrefChange = viewModel::setTierPreference,
                        onHapticsChange = viewModel::setHapticsEnabled,
                        onToastSpeedChange = viewModel::setToastSpeed,
                        onRemindersChange = viewModel::setRemindersOn,
                        onAutoPauseChange = viewModel::setAutoPauseOn,
                        onNotifChange = viewModel::setNotifOn,
                        onShowBacklogChange = viewModel::setShowBacklog,
                        onNotesCapacityChange = viewModel::setNotesCapacityMode,
                        onCreateBackup = viewModel::createBackupFile,
                        onRestoreUri = viewModel::restoreFromUri,
                        onForgetGhostMemory = viewModel::forgetGhostMemory,
                        onClearCache = viewModel::clearEphemeralCache,
                        onOpenTrash = { viewModel.pushRoute(SubRoute.Trash) },
                        onOpenHealth = { viewModel.pushRoute(SubRoute.SystemHealth) },
                        onOpenDataSources = { viewModel.pushRoute(SubRoute.DataSources) },
                        onOpenDevLogs = { viewModel.pushRoute(SubRoute.DevLogs) }
                    )
                }
            }

            // Sub-route Stack Overlay (Details, Notes, SuperTag, Trash, System Health, etc.)
            backStack.lastOrNull()?.let { route ->
                when (route) {
                    is SubRoute.Details -> DetailsScreen(
                        localItem = route.itemId?.let { id -> activeItems.firstOrNull { it.id == id } },
                        fallbackSummary = route.summary,
                        remoteDetails = detailRemote,
                        isLoadingRemote = detailLoading,
                        stats = vaultStats,
                        onBack = { viewModel.handleBack() },
                        onAddOrOpenPlus = { summary -> viewModel.quickAddFromUniverse(summary) },
                        onEditItem = { id -> viewModel.openPlusSheet(editingItemId = id) },
                        onStepProgress = viewModel::stepItemProgress,
                        onOpenNotes = { id, t, lim -> viewModel.pushRoute(SubRoute.Notes(id, t, lim)) },
                        onOpenRelation = viewModel::openDetailsForSummary,
                        onAddSuggestedPath = viewModel::addSuggestedPath
                    )
                    is SubRoute.Notes -> {
                        val notes by viewModel.repo.observeNotes(route.itemId).collectAsStateWithLifecycle(initialValue = emptyList())
                        SecretNotesScreen(
                            title = route.title,
                            pageLimit = route.pageLimit,
                            pages = notes,
                            onSavePage = { pageIdx, txt ->
                                viewModel.saveNotePage(route.itemId, pageIdx, txt)
                            },
                            onBack = { viewModel.handleBack() }
                        )
                    }
                    is SubRoute.SuperTag -> SuperTagScreen(
                        tag = tags.firstOrNull { it.id == route.tagId },
                        allItems = activeItems,
                        itemTags = itemTags,
                        onOpenDetails = viewModel::openDetailsForItem,
                        onBack = { viewModel.handleBack() }
                    )
                    SubRoute.Trash -> TrashScreen(
                        trashItems = trashItems,
                        onRestore = viewModel::restoreFromTrash,
                        onDeleteForever = viewModel::deleteForever,
                        onBack = { viewModel.handleBack() }
                    )
                    SubRoute.SystemHealth -> SystemHealthScreen(
                        logs = systemLogs,
                        onMarkRead = viewModel::markHealthLogsRead,
                        onClearAll = viewModel::clearHealthLogs,
                        onBack = { viewModel.handleBack() }
                    )
                    SubRoute.DataSources -> DataSourcesScreen(onBack = { viewModel.handleBack() })
                    SubRoute.DevLogs -> DevLogsScreen(
                        logs = systemLogs,
                        onOpenDesignLab = { viewModel.pushRoute(SubRoute.DesignLab) },
                        onBack = { viewModel.handleBack() }
                    )
                    SubRoute.DesignLab -> DesignLabScreen(onBack = { viewModel.handleBack() })
                }
            }

            // Floating Onyx Island Bottom Navigation (5 items, Blueprint 3.1, hides on keyboard & sub-screens)
            AnimatedVisibility(
                visible = backStack.isEmpty() && !imeVisible && !plusSheet.isOpen && miniPad == null,
                enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                FloatingOnyxIsland(
                    currentTab = currentTab,
                    unreadHealth = unreadHealthCount > 0,
                    hasOverlay = plusSheet.isOpen,
                    onSelectTab = viewModel::selectTab,
                    onOpenPlus = { viewModel.openPlusSheet() }
                )
            }

            // Toast Pill floating above Floating Onyx Island
            AnimatedVisibility(
                visible = activeToast != null,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = if (backStack.isEmpty()) 94.dp else 86.dp)
            ) {
                activeToast?.let { toast ->
                    NovaToastPill(
                        toast = toast,
                        onActionClick = viewModel::invokeToastAction
                    )
                }
            }

            // Plus Sheet Overlay
            AnimatedVisibility(
                visible = plusSheet.isOpen,
                enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
            ) {
                val editingEntity = plusSheet.editingItemId?.let { id -> activeItems.firstOrNull { it.id == id } }
                PlusBottomSheet(
                    state = plusSheet,
                    existingItem = editingEntity,
                    searchResults = providerSearchResults,
                    onSearchQuery = viewModel::searchForPlusSheet,
                    onImportGallery = viewModel::importGalleryPoster,
                    onSaveDraft = viewModel::saveDraft,
                    onDiscardDraft = viewModel::discardDraft,
                    onSave = { editId, src, pid, type, title, st, ongoing, s, ep, totEp, ch, vol, totCh, wc, rtOv, rtProv, pUrl, bUrl, acc, rating, syn, stu, relDate, tagsRaw, addMore ->
                        viewModel.savePlusItem(
                            editId, src, pid, type, title, st, ongoing, s, ep, totEp, ch, vol, totCh, wc,
                            rtOv, rtProv, pUrl, bUrl, acc, rating, syn, stu, relDate, tagsRaw, addMore
                        ) {}
                    },
                    onDismiss = viewModel::closePlusSheet
                )
            }

            // Mini-Pad Numeric Replace Overlay
            miniPad?.let { target ->
                MiniPadDialog(
                    title = target.title,
                    currentValue = target.currentValue,
                    maxValue = target.maxValue,
                    onConfirm = viewModel::confirmMiniPad,
                    onDismiss = viewModel::dismissMiniPad
                )
            }

            // Cold-start Portal Splash using your custom NOVA logo (Blueprint 1.3, 2.6, 3.2)
            AnimatedVisibility(
                visible = showSplash,
                exit = fadeOut(tween(380))
            ) {
                val logoScale by animateFloatAsState(
                    targetValue = if (tierConfig.activeTier == PerformanceTier.APEX) 1.06f else 1.0f,
                    animationSpec = tween(durationMillis = 900),
                    label = "splash_zoom"
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.radialGradient(listOf(LogoNavyBg, VoidBlack))),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.nova_logo_art),
                        contentDescription = stringResource(R.string.app_name),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(260.dp)
                            .scale(logoScale)
                    )
                }
            }
        }
    }
}

/**
 * Floating Onyx Island — Locked 5-item bottom navigation (Blueprint D-3, 3.1).
 * Exact order: Home · Universe · Plus (center glowing cyan) · Timelines & Tags · Profile.
 */
@Composable
private fun FloatingOnyxIsland(
    currentTab: NovaTab,
    unreadHealth: Boolean,
    hasOverlay: Boolean,
    onSelectTab: (NovaTab) -> Unit,
    onOpenPlus: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(68.dp)
            .shadow(20.dp, RoundedCornerShape(999.dp))
            .testTag("floating_onyx_island"),
        shape = RoundedCornerShape(999.dp),
        color = if (hasOverlay) GlassFillStatic else Color(0xE80C0C12),
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavIslandItem(
                selected = currentTab == NovaTab.HOME,
                label = stringResource(R.string.nav_home),
                icon = if (currentTab == NovaTab.HOME) Icons.Rounded.Home else Icons.Outlined.Home,
                onClick = { onSelectTab(NovaTab.HOME) },
                testTag = "nav_home"
            )
            NavIslandItem(
                selected = currentTab == NovaTab.UNIVERSE,
                label = stringResource(R.string.nav_universe),
                icon = if (currentTab == NovaTab.UNIVERSE) Icons.Rounded.Public else Icons.Outlined.Public,
                onClick = { onSelectTab(NovaTab.UNIVERSE) },
                testTag = "nav_universe"
            )

            // Center Plus Button (larger, Frost Cyan glow)
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .shadow(12.dp, CircleShape, ambientColor = FrostCyan, spotColor = FrostCyan)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(FrostCyan, Color(0xFF28B9E8))))
                    .clickable(onClick = onOpenPlus)
                    .semantics { contentDescription = "Add title to Vault" }
                    .testTag("nav_plus"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = VoidBlack, modifier = Modifier.size(28.dp))
            }

            NavIslandItem(
                selected = currentTab == NovaTab.TIMELINES,
                label = stringResource(R.string.nav_timelines),
                icon = if (currentTab == NovaTab.TIMELINES) Icons.Rounded.Timeline else Icons.Outlined.Timeline,
                onClick = { onSelectTab(NovaTab.TIMELINES) },
                testTag = "nav_timelines"
            )
            NavIslandItem(
                selected = currentTab == NovaTab.PROFILE,
                label = stringResource(R.string.nav_profile),
                icon = if (currentTab == NovaTab.PROFILE) Icons.Rounded.Person else Icons.Outlined.Person,
                showAlertDot = unreadHealth,
                onClick = { onSelectTab(NovaTab.PROFILE) },
                testTag = "nav_profile"
            )
        }
    }
}

@Composable
private fun NavIslandItem(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    showAlertDot: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    val tint = if (selected) FrostCyan else TextSecondary
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(if (selected) FrostCyan.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        if (showAlertDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-10).dp, y = 10.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(AlertDotRed)
            )
        }
    }
}
