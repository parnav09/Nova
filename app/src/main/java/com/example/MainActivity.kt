package com.example

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import com.example.ui.design.NovaMotion
import com.example.ui.design.NovaTabEase
import com.example.ui.design.NovaTabEnterMs
import com.example.ui.design.NovaTabExitMs
import com.example.ui.design.rememberNovaReducedMotion
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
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
import com.example.ui.screens.UpcomingReleasesScreen
import com.example.ui.NovaTab
import com.example.ui.NovaViewModel
import com.example.ui.SubRoute
import com.example.domain.CanonicalMediaMatcher
import com.example.domain.HomeStackEngine
import com.example.ui.design.MiniPadDialog
import com.example.ui.design.NovaImagePipeline
import com.example.ui.design.NovaToastPill
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.design.tactilePressScale
import com.example.ui.screens.DataSourcesScreen
import com.example.ui.screens.DesignLabScreen
import com.example.ui.screens.DetailsScreen
import com.example.ui.screens.DevLogsScreen
import com.example.ui.screens.FranchiseStackDrawer
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PlusBottomSheet
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SecretNotesScreen
import com.example.ui.screens.SuperTagScreen
import com.example.ui.screens.SystemHealthScreen
import com.example.ui.screens.TimelinesTagsScreen
import com.example.ui.screens.TrashScreen
import com.example.ui.screens.UniverseScreen
import com.example.ui.splash.NovaLogoSplashPortal
import com.example.ui.theme.AlertDotRed
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldSoft
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillStatic
import com.example.ui.theme.NovaTheme
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.PerformanceTier
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private val viewModel: NovaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Initialize private BYOK key store & recap source registry before ViewModels / UI load.
        com.example.data.remote.GeminiByokKeyStore.init(applicationContext)
        com.example.ai.RecapSourceRegistry.init(applicationContext)
        // Must run before App Check, setContent, ViewModels, or any Firebase AI Logic call.
        com.example.platform.ensureFirebaseAppWithDiagnostics(applicationContext)
        com.example.platform.configureAppCheck(this, intent)
        viewModel.configureLaunchSplash(hasSavedInstanceState = savedInstanceState != null)
        // Transparent dark system bars let #010028 launch canvas and #000000 live app flow edge-to-edge with zero seam
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        val savedCapMb = getSharedPreferences("nova_media_prefs", android.content.Context.MODE_PRIVATE)
            .getInt(
                com.example.data.media.AdaptiveImagePolicy.SETTING_DISK_CACHE_MB,
                com.example.data.media.DiskCacheCap.MB_300.mb
            )
        NovaImagePipeline.install(this, com.example.data.media.DiskCacheCap.fromMb(savedCapMb))
        handleIncomingIntent(intent)
        setContent {
            NovaApp(viewModel = viewModel)
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: android.content.Intent?) {
        if (intent == null) return
        val action = intent.action
        if (action == android.content.Intent.ACTION_VIEW) {
            val uri = intent.data
            if (uri != null && (uri.scheme == "content" || uri.scheme == "file")) {
                intent.data = null
                viewModel.inspectIncomingBackupUri(uri)
                return
            }
        } else if (action == android.content.Intent.ACTION_SEND) {
            val uri: android.net.Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM)
            }
            if (uri != null && (uri.scheme == "content" || uri.scheme == "file")) {
                intent.removeExtra(android.content.Intent.EXTRA_STREAM)
                viewModel.inspectIncomingBackupUri(uri)
                return
            }
        }

        val openHealth = intent.getBooleanExtra(com.example.platform.NotificationHelper.EXTRA_OPEN_HEALTH_INBOX, false)
        if (openHealth) {
            intent.removeExtra(com.example.platform.NotificationHelper.EXTRA_OPEN_HEALTH_INBOX)
            viewModel.pushRoute(SubRoute.SystemHealth)
            return
        }
        val timelineKey = intent.getStringExtra(com.example.platform.NotificationHelper.EXTRA_OPEN_TIMELINE_KEY)
        if (!timelineKey.isNullOrBlank()) {
            intent.removeExtra(com.example.platform.NotificationHelper.EXTRA_OPEN_TIMELINE_KEY)
            viewModel.openTimelineByKey(timelineKey)
            return
        }
        val itemId = intent.getStringExtra(com.example.platform.NotificationHelper.EXTRA_OPEN_ITEM_ID)
        if (!itemId.isNullOrBlank()) {
            intent.removeExtra(com.example.platform.NotificationHelper.EXTRA_OPEN_ITEM_ID)
            viewModel.openItemById(itemId)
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
    val plusSheet by viewModel.plusSheet.collectAsStateWithLifecycle()
    val miniPad by viewModel.miniPad.collectAsStateWithLifecycle()
    val activeStackKey by viewModel.activeStackKey.collectAsStateWithLifecycle()
    val unreadHealthCount by viewModel.unreadHealthCount.collectAsStateWithLifecycle()
    val activeToast by viewModel.activeToast.collectAsStateWithLifecycle()
    val extremeJumpConfirm by viewModel.extremeJumpConfirm.collectAsStateWithLifecycle()
    val showByokDialog by viewModel.showByokDialog.collectAsStateWithLifecycle()
    val hasGeminiKey by viewModel.hasGeminiKey.collectAsStateWithLifecycle()
    val hasCustomByokKey by viewModel.hasCustomByokKey.collectAsStateWithLifecycle()
    val maskedCustomByokKey by viewModel.maskedCustomByokKey.collectAsStateWithLifecycle()
    val primaryModelOverride by viewModel.primaryModelOverride.collectAsStateWithLifecycle()
    val fallbackModelOverride by viewModel.fallbackModelOverride.collectAsStateWithLifecycle()
    val timelineBuilderProgress by viewModel.timelineBuilderProgress.collectAsStateWithLifecycle()
    val pendingExternalRestore by viewModel.pendingExternalRestore.collectAsStateWithLifecycle()
    val externalRestoreError by viewModel.externalRestoreError.collectAsStateWithLifecycle()
    val bulkPreviewStack by viewModel.bulkPreviewStack.collectAsStateWithLifecycle()
    val tabSaveableStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

    val imeVisible = WindowInsets.isImeVisible

    LaunchedEffect(currentTab) {
        if (currentTab == NovaTab.TIMELINES) {
            viewModel.backfillMissingTimelineArtwork()
        }
    }

    // Re-evaluate hardware profile silently on resume (Battery Saver / network changes, C-01)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshHardwareSnapshot()
                viewModel.runLifecycleSweepNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Exact Blueprint 3.1 Back Policy: preview stack -> stack drawer -> sub-pages -> tab root -> Home -> native exit
    BackHandler(enabled = bulkPreviewStack.isNotEmpty() || activeStackKey != null || backStack.isNotEmpty() || plusSheet.isOpen || miniPad != null || currentTab != NovaTab.HOME) {
        viewModel.handleBack()
    }

    val homePortalScale = remember { mutableFloatStateOf(if (showSplash) 0.985f else 1f) }

    NovaTheme(tierConfig = tierConfig) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(VoidBlack)
        ) {
            // Root GPU modal blur strictly limited to Apex Mode (API 31+); Adaptive & Eco-Vault stay cool & crisp
            val modalBackdropBlur by animateDpAsState(
                targetValue = if (
                    plusSheet.isOpen &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    tierConfig.allowModalBackdropBlur
                ) 12.dp else 0.dp,
                animationSpec = tween(180),
                label = "plus_modal_backdrop_blur"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = if (showSplash) homePortalScale.floatValue else 1f
                        scaleX = s
                        scaleY = s
                    }
                    .then(if (modalBackdropBlur > 0.dp) Modifier.blur(modalBackdropBlur) else Modifier)
            ) {
            // Root tab content — each tab host collects ONLY its own state slices for zero cross-tab recomposition
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = {
                    fadeIn(tween(NovaTabEnterMs, easing = NovaTabEase)) togetherWith
                        fadeOut(tween(NovaTabExitMs))
                },
                modifier = Modifier.clipToBounds(),
                label = "tab_content"
            ) { tab ->
                tabSaveableStateHolder.SaveableStateProvider(tab.key) {
                    when (tab) {
                        NovaTab.HOME -> HomeTabHost(viewModel = viewModel)
                        NovaTab.UNIVERSE -> UniverseTabHost(viewModel = viewModel)
                        NovaTab.TIMELINES -> TimelinesTabHost(viewModel = viewModel)
                        NovaTab.PROFILE -> ProfileTabHost(viewModel = viewModel, unreadHealthCount = unreadHealthCount)
                    }
                }
            }

            // Sub-route Stack Overlay (Details, Notes, SuperTag, Trash, System Health, etc.)
            SubRouteOverlayHost(viewModel = viewModel, backStack = backStack)

            // Floating Onyx Island Bottom Navigation (5 items, Blueprint 3.1, hides on keyboard, sub-screens & open stack drawer)
            AnimatedVisibility(
                visible = backStack.isEmpty() && !imeVisible && !plusSheet.isOpen && miniPad == null && activeStackKey == null,
                enter = slideInVertically(animationSpec = tierConfig.sheetSpringSpec(), initialOffsetY = { it / 2 }) + fadeIn(tween(180)),
                exit = slideOutVertically(animationSpec = tierConfig.sheetSpringSpec(), targetOffsetY = { it / 2 }) + fadeOut(tween(130)),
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
            } // Close blurred live-app layer so overlays/modals/toasts stay razor sharp above it!

            // Franchise Stack Drawer rendered strictly ABOVE FloatingOnyxIsland so bottom cards are never clipped
            StackDrawerHost(viewModel = viewModel)

            // Toast Pill floating above Floating Onyx Island / Open Stack Drawer
            AnimatedVisibility(
                visible = activeToast != null,
                enter = fadeIn(tween(160)) + slideInVertically(animationSpec = tierConfig.motionSpec(), initialOffsetY = { it / 2 }),
                exit = fadeOut(tween(140)) + slideOutVertically(animationSpec = tierConfig.motionSpec(), targetOffsetY = { it / 2 }),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = if (backStack.isEmpty() && activeStackKey == null) 94.dp else 28.dp)
            ) {
                activeToast?.let { toast ->
                    NovaToastPill(
                        toast = toast,
                        onActionClick = viewModel::invokeToastAction
                    )
                }
            }

            // Plus Sheet Overlay (isolated state host)
            AnimatedVisibility(
                visible = plusSheet.isOpen,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(150))
            ) {
                PlusSheetHost(
                    viewModel = viewModel,
                    plusSheet = plusSheet,
                    sheetModifier = Modifier.animateEnterExit(
                        enter = slideInVertically(animationSpec = tierConfig.sheetSpringSpec(), initialOffsetY = { it }),
                        exit = slideOutVertically(animationSpec = tierConfig.sheetSpringSpec(), targetOffsetY = { it })
                    )
                )
            }

            // Bulk Import Read-Only DetailsScreen Preview Overlay (strictly above PlusSheetHost & outside blurred box)
            BulkPreviewOverlayHost(
                viewModel = viewModel,
                previewStack = bulkPreviewStack
            )

            // Mini-Pad Numeric Replace Overlay with smooth open/close transition
            var lastMiniPad by remember { mutableStateOf(miniPad) }
            if (miniPad != null) {
                lastMiniPad = miniPad
            }
            AnimatedVisibility(
                visible = miniPad != null,
                enter = fadeIn(tween(160)),
                exit = fadeOut(tween(140))
            ) {
                lastMiniPad?.let { target ->
                    MiniPadDialog(
                        title = target.title,
                        currentValue = target.currentValue,
                        maxValue = target.maxValue,
                        onConfirm = viewModel::confirmMiniPad,
                        onDismiss = viewModel::dismissMiniPad,
                        unitLabel = when {
                            target.isMinutes -> "min"
                            target.mediaType.equals("manga", ignoreCase = true) -> "Ch"
                            else -> "Ep"
                        },
                        isAiredLimit = target.isAiredLimit,
                        onExceedMax = { max -> viewModel.showAiredLimitToast(max, target.mediaType, target.isOngoing) },
                        cardModifier = Modifier.animateEnterExit(
                            enter = scaleIn(initialScale = 0.90f, animationSpec = tierConfig.sheetSpringSpec()) +
                                slideInVertically(animationSpec = tierConfig.sheetSpringSpec(), initialOffsetY = { 28 }) +
                                fadeIn(tween(150)),
                            exit = scaleOut(targetScale = 0.93f, animationSpec = tween(140)) + fadeOut(tween(130))
                        )
                    )
                }
            }

            if (showByokDialog) {
                com.example.ui.components.GeminiByokKeyDialog(
                    hasCustomKey = hasCustomByokKey,
                    maskedCustomKey = maskedCustomByokKey,
                    hasBuiltInKey = hasGeminiKey && !hasCustomByokKey,
                    onSave = viewModel::saveGeminiByokKey,
                    onClear = viewModel::clearGeminiByokKey,
                    onDismiss = viewModel::dismissByokDialog,
                    primaryModelOverride = primaryModelOverride,
                    fallbackModelOverride = fallbackModelOverride,
                    onSaveModels = viewModel::saveGeminiModelOverrides
                )
            }

            // Glassmorphic Extreme-Jump Confirmation Dialog (unknown ongoing titles > 1500)
            extremeJumpConfirm?.let { pending ->
                AlertDialog(
                    onDismissRequest = viewModel::dismissExtremeJumpConfirm,
                    containerColor = Color(0xF011121A),
                    titleContentColor = Color.White,
                    textContentColor = Color(0xFFD0D5E2),
                    title = {
                        Text(
                            text = "Confirm unusual count?",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Text(
                            text = com.example.domain.MediaTerminology.extremeJumpSubtitle(
                                mediaType = pending.mediaType,
                                value = pending.proposedValue
                            )
                        )
                    },
                    dismissButton = {
                        TextButton(
                            onClick = viewModel::dismissExtremeJumpConfirm,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Keep ${pending.currentValue}", color = FrostCyan, fontWeight = FontWeight.SemiBold)
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = viewModel::confirmExtremeJump,
                            colors = ButtonDefaults.buttonColors(containerColor = WatchlistGold, contentColor = VoidBlack),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Confirm ${pending.proposedValue}", fontWeight = FontWeight.Bold)
                        }
                    }
                )
            }

            // Centered obsidian real-progress overlay while building a Franchise Timeline
            com.example.ui.components.TimelineBuilderOverlay(
                state = timelineBuilderProgress,
                onCancel = viewModel::cancelTimelineBuild
            )

            // Direct "Open With" Backup Restore confirmation preview
            pendingExternalRestore?.let { pending ->
                com.example.ui.components.ExternalBackupRestoreDialog(
                    pending = pending,
                    onConfirm = viewModel::confirmPendingExternalRestore,
                    onDismiss = viewModel::dismissPendingExternalRestore
                )
            }

            // Dismissible notice for unrelated/damaged files opened via "Open With"
            externalRestoreError?.let { errMsg ->
                com.example.ui.components.ExternalBackupErrorDialog(
                    message = errMsg,
                    onDismiss = viewModel::dismissExternalRestoreError
                )
            }

            // Seamless real-logo launch portal (0.8s cold start only, zero fake vector loop, 0ms on warm resume)
            if (showSplash) {
                NovaLogoSplashPortal(
                    onHomeScaleChange = { homePortalScale.floatValue = it },
                    onInteractiveChange = { /* touch pass-through opens automatically at Stage 3 */ },
                    onFinished = {
                        homePortalScale.floatValue = 1f
                        viewModel.dismissSplash()
                    }
                )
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
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val density = LocalDensity.current
    val itemCenters = remember { mutableStateMapOf<NovaTab, Offset>() }
    val activeCenter = itemCenters[currentTab]
    val hasCenter = activeCenter != null

    val animCenterX by animateFloatAsState(
        targetValue = activeCenter?.x ?: 0f,
        animationSpec = tier.motionSpec(),
        label = "nav_gliding_x"
    )
    val animCenterY by animateFloatAsState(
        targetValue = activeCenter?.y ?: 0f,
        animationSpec = tier.motionSpec(),
        label = "nav_gliding_y"
    )
    val indicatorAlpha by animateFloatAsState(
        targetValue = if (hasCenter) 1f else 0f,
        animationSpec = tween(150, easing = NovaTabEase),
        label = "nav_gliding_alpha"
    )
    val pillRadiusPx = with(density) { 26.dp.toPx() }
    val strokePx = with(density) { 1.dp.toPx() }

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
                .padding(horizontal = 8.dp)
                .drawBehind {
                    if (indicatorAlpha > 0.01f) {
                        drawCircle(
                            color = FrostCyan.copy(alpha = 0.16f * indicatorAlpha),
                            radius = pillRadiusPx,
                            center = Offset(animCenterX, animCenterY)
                        )
                        drawCircle(
                            color = FrostCyan.copy(alpha = 0.34f * indicatorAlpha),
                            radius = pillRadiusPx - strokePx / 2f,
                            center = Offset(animCenterX, animCenterY),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx)
                        )
                    }
                },
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavIslandItem(
                selected = currentTab == NovaTab.HOME,
                label = stringResource(R.string.nav_home),
                icon = if (currentTab == NovaTab.HOME) Icons.Rounded.Home else Icons.Outlined.Home,
                onClick = {
                    if (currentTab != NovaTab.HOME) haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    onSelectTab(NovaTab.HOME)
                },
                onCenterMeasured = { if (itemCenters[NovaTab.HOME] != it) itemCenters[NovaTab.HOME] = it },
                testTag = "nav_home"
            )
            NavIslandItem(
                selected = currentTab == NovaTab.UNIVERSE,
                label = stringResource(R.string.nav_universe),
                icon = if (currentTab == NovaTab.UNIVERSE) Icons.Rounded.Public else Icons.Outlined.Public,
                onClick = {
                    if (currentTab != NovaTab.UNIVERSE) haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    onSelectTab(NovaTab.UNIVERSE)
                },
                onCenterMeasured = { if (itemCenters[NovaTab.UNIVERSE] != it) itemCenters[NovaTab.UNIVERSE] = it },
                testTag = "nav_universe"
            )

            // Center Plus Button (larger, Frost Cyan glow)
            val plusInteraction = remember { MutableInteractionSource() }
            val plusPressed by plusInteraction.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .tactilePressScale(plusPressed, pressedScale = 0.89f)
                    .shadow(12.dp, CircleShape, ambientColor = FrostCyan, spotColor = FrostCyan)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(FrostCyan, Color(0xFF28B9E8))))
                    .clickable(
                        interactionSource = plusInteraction,
                        indication = null
                    ) {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        onOpenPlus()
                    }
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
                onClick = {
                    if (currentTab != NovaTab.TIMELINES) haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    onSelectTab(NovaTab.TIMELINES)
                },
                onCenterMeasured = { if (itemCenters[NovaTab.TIMELINES] != it) itemCenters[NovaTab.TIMELINES] = it },
                testTag = "nav_timelines"
            )
            NavIslandItem(
                selected = currentTab == NovaTab.PROFILE,
                label = stringResource(R.string.nav_profile),
                icon = if (currentTab == NovaTab.PROFILE) Icons.Rounded.Person else Icons.Outlined.Person,
                showAlertDot = unreadHealth,
                onClick = {
                    if (currentTab != NovaTab.PROFILE) haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    onSelectTab(NovaTab.PROFILE)
                },
                onCenterMeasured = { if (itemCenters[NovaTab.PROFILE] != it) itemCenters[NovaTab.PROFILE] = it },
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
    onCenterMeasured: (Offset) -> Unit,
    testTag: String
) {
    val tier = LocalNovaTier.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val tint by animateColorAsState(
        targetValue = if (selected) FrostCyan else TextSecondary,
        animationSpec = tween(170, easing = NovaTabEase),
        label = "nav_tint"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1.0f,
        animationSpec = tier.motionSpec(),
        label = "nav_scale"
    )
    Box(
        modifier = Modifier
            .size(52.dp)
            .onGloballyPositioned { coords ->
                val pos = coords.positionInParent()
                onCenterMeasured(Offset(pos.x + coords.size.width / 2f, pos.y + coords.size.height / 2f))
            }
            .tactilePressScale(pressed, pressedScale = 0.88f)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .semantics { contentDescription = label }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
        )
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

@Composable
private fun HomeTabHost(viewModel: NovaViewModel) {
    val activeItems by viewModel.activeItems.collectAsStateWithLifecycle()
    val homeFilter by viewModel.homeFilter.collectAsStateWithLifecycle()
    val vaultStats by viewModel.vaultStats.collectAsStateWithLifecycle()
    val remindersOn by viewModel.remindersOn.collectAsStateWithLifecycle()
    val dismissedReminders by viewModel.dismissedReminders.collectAsStateWithLifecycle()
    val blueprintCatalog by viewModel.blueprintCatalog.collectAsStateWithLifecycle()

    HomeScreen(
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
        onGoToProfile = { viewModel.selectTab(NovaTab.PROFILE) },
        onOpenStack = viewModel::openStackDrawer,
        onResolveMissingArtwork = viewModel::resolveMissingArtwork,
        blueprintCatalog = blueprintCatalog,
        onOpenUpcomingReleases = { viewModel.pushRoute(SubRoute.UpcomingReleases) }
    )
}

@Composable
private fun UniverseTabHost(viewModel: NovaViewModel) {
    val universeState by viewModel.universeState.collectAsStateWithLifecycle()
    val activeItems by viewModel.activeItems.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.ensureUniverseLoaded()
    }

    UniverseScreen(
        state = universeState,
        vaultItems = activeItems,
        onSelectCategory = viewModel::setUniverseCategory,
        onSelectSubFilter = viewModel::setUniverseSubFilter,
        onSearchChange = viewModel::onUniverseSearchQueryChange,
        onSearchFocusChange = viewModel::setUniverseSearchFocused,
        onSubmitSearch = viewModel::submitUniverseSearch,
        onExitSearch = viewModel::exitUniverseSearch,
        onRemoveRecentSearch = viewModel::removeRecentSearch,
        onClearRecentSearches = viewModel::clearRecentSearches,
        onSelectGenre = viewModel::setUniverseGenre,
        onSelectYear = viewModel::setUniverseYearFilter,
        onSelectDiscoveryTag = viewModel::setUniverseDiscoveryTag,
        onClearSearchFilters = viewModel::clearUniverseSearchFilters,
        onRetrySearch = viewModel::retryUniverseSearch,
        onOpenSummary = viewModel::openUniverseSummaryAndReset,
        onAddFranchiseToTimeline = viewModel::addFranchiseToTimeline,
        onQuickAdd = viewModel::quickAddFromUniverse,
        onCreateCustom = { viewModel.openPlusSheet() },
        onLoadMore = { viewModel.loadUniverseDiscovery(universeState.selectedCategory, resetPage = false) },
        onLoadMoreSections = viewModel::loadMoreUniverseSections,
        onLoadMoreBento = viewModel::loadMoreBentoItems,
        onLoadMoreSearch = viewModel::loadMoreSearchResults,
        onGoToVault = { viewModel.selectTab(NovaTab.HOME) },
        onRetry = { viewModel.loadUniverseDiscovery(universeState.selectedCategory, resetPage = true, forceRefresh = true) }
    )
}

@Composable
private fun TimelinesTabHost(viewModel: NovaViewModel) {
    val activeItems by viewModel.activeItems.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val itemTags by viewModel.itemTags.collectAsStateWithLifecycle()
    val blueprintCatalog by viewModel.blueprintCatalog.collectAsStateWithLifecycle()
    val timelineOrderMode by viewModel.timelineOrderMode.collectAsStateWithLifecycle()
    val pendingTimelineFocusKey by viewModel.pendingTimelineFocusKey.collectAsStateWithLifecycle()
    val timelineSkipFiller by viewModel.timelineSkipFiller.collectAsStateWithLifecycle()
    val timelineFillerOverrides by viewModel.timelineFillerOverrides.collectAsStateWithLifecycle()
    val timelineContentFilters by viewModel.timelineContentFilters.collectAsStateWithLifecycle()
    val franchiseLogos by viewModel.franchiseLogos.collectAsStateWithLifecycle()
    val tagsScreenModel by viewModel.tagsScreenModel.collectAsStateWithLifecycle()
    val timelineHubs by viewModel.timelineHubs.collectAsStateWithLifecycle()
    val userCreatedTagNamesLower by viewModel.userCreatedTagNamesLower.collectAsStateWithLifecycle()
    val remindMeKeys by viewModel.remindMeKeys.collectAsStateWithLifecycle()

    TimelinesTagsScreen(
        allItems = activeItems,
        tags = tags,
        itemTags = itemTags,
        blueprintCatalog = blueprintCatalog,
        orderMode = timelineOrderMode,
        onOrderModeChange = viewModel::setTimelineOrderMode,
        pendingFocusFranchiseKey = pendingTimelineFocusKey,
        onConsumePendingFocus = viewModel::consumePendingTimelineFocus,
        globalSkipFiller = timelineSkipFiller,
        perFranchiseSkipFiller = timelineFillerOverrides,
        perFranchiseContentFilters = timelineContentFilters,
        onSetContentFilter = viewModel::setFranchiseContentFilter,
        onResetContentFilter = viewModel::resetFranchiseContentFilter,
        onOpenDetails = viewModel::openDetailsForItem,
        onOpenTimelineNode = viewModel::openTimelineNodeDetails,
        onMarkTimelineNodeWatched = viewModel::markTimelineNodeWatched,
        onJumpToTimelineEpisode = viewModel::jumpToTimelineEpisode,
        onOpenSuperTag = { id -> viewModel.pushRoute(SubRoute.SuperTag(id)) },
        onOpenTimelineByKey = viewModel::openTimelineByKey,
        franchiseLogos = franchiseLogos,
        precomputedTagsModel = tagsScreenModel,
        precomputedTimelineHubs = timelineHubs,
        userCreatedTagNamesLower = userCreatedTagNamesLower,
        onRenameTag = viewModel::renameTag,
        onMergeTag = viewModel::mergeTagInto,
        onDeleteTag = viewModel::deleteTagCompletely,
        remindedKeys = remindMeKeys,
        onToggleRemindMe = { node -> viewModel.toggleRemindMe(node.canonicalKey, node.title) }
    )
}

@Composable
private fun ProfileTabHost(viewModel: NovaViewModel, unreadHealthCount: Int) {
    val tierConfig = LocalNovaTier.current
    val displayName by viewModel.displayName.collectAsStateWithLifecycle()
    val activeItems by viewModel.activeItems.collectAsStateWithLifecycle()
    val trashItems by viewModel.trashItems.collectAsStateWithLifecycle()
    val vaultStats by viewModel.vaultStats.collectAsStateWithLifecycle()
    val hardware by viewModel.hardwareSnapshot.collectAsStateWithLifecycle()
    val tierPref by viewModel.tierPref.collectAsStateWithLifecycle()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val spoilerShatterSoundEnabled by viewModel.spoilerShatterSoundEnabled.collectAsStateWithLifecycle()
    val toastSpeed by viewModel.toastSpeed.collectAsStateWithLifecycle()
    val remindersOn by viewModel.remindersOn.collectAsStateWithLifecycle()
    val autoPauseOn by viewModel.autoPauseOn.collectAsStateWithLifecycle()
    val notifOn by viewModel.notifOn.collectAsStateWithLifecycle()
    val showBacklog by viewModel.showBacklog.collectAsStateWithLifecycle()
    val notesCapacityMode by viewModel.notesCapacityMode.collectAsStateWithLifecycle()
    val lastBackupAt by viewModel.lastBackupAt.collectAsStateWithLifecycle()
    val statusNotifPrefs by viewModel.statusNotifPrefs.collectAsStateWithLifecycle()
    val radarLastRunAt by viewModel.radarLastRunAt.collectAsStateWithLifecycle()
    val timelineSagaNotifOn by viewModel.timelineSagaNotifOn.collectAsStateWithLifecycle()
    val personalVaultStats by viewModel.personalVaultStats.collectAsStateWithLifecycle()
    val franchiseVaultStats by viewModel.franchiseVaultStats.collectAsStateWithLifecycle()
    val tagsScreenModel by viewModel.tagsScreenModel.collectAsStateWithLifecycle()
    val hasPreRestoreSnapshot by viewModel.hasPreRestoreSnapshot.collectAsStateWithLifecycle()
    val reviewFixesBeforeApply by viewModel.reviewFixesBeforeApply.collectAsStateWithLifecycle()
    val pendingFixCount by viewModel.pendingFixCount.collectAsStateWithLifecycle()
    val verificationLastRunAt by viewModel.verificationLastRunAt.collectAsStateWithLifecycle()
    val autoRecapOnPlusOne by viewModel.autoRecapOnPlusOne.collectAsStateWithLifecycle()
    val autoRecapAllFourStreams by viewModel.autoRecapAllFourStreams.collectAsStateWithLifecycle()
    val hasGeminiKey by viewModel.hasGeminiKey.collectAsStateWithLifecycle()
    val hasCustomByokKey by viewModel.hasCustomByokKey.collectAsStateWithLifecycle()
    val maskedCustomByokKey by viewModel.maskedCustomByokKey.collectAsStateWithLifecycle()
    val imageQualityMode by viewModel.imageQualityMode.collectAsStateWithLifecycle()
    val diskCacheCap by viewModel.diskCacheCap.collectAsStateWithLifecycle()
    val diskCacheUsageBytes by viewModel.diskCacheUsageBytes.collectAsStateWithLifecycle()

    ProfileScreen(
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
        onOpenDevLogs = { viewModel.pushRoute(SubRoute.DevLogs) },
        statusNotifPrefs = statusNotifPrefs,
        radarLastRunAt = radarLastRunAt,
        timelineSagaNotifOn = timelineSagaNotifOn,
        onStatusNotifChange = viewModel::setStatusNotifEnabled,
        onTimelineSagaNotifChange = viewModel::setTimelineSagaNotifOn,
        onCheckRadarNow = viewModel::runReleaseRadarCheckNow,
        personalStats = personalVaultStats,
        franchiseStats = franchiseVaultStats,
        franchiseItemIds = tagsScreenModel.franchiseItemIds,
        hasPreRestoreSnapshot = hasPreRestoreSnapshot,
        onUndoLastRestore = viewModel::undoLastRestore,
        spoilerShatterSoundEnabled = spoilerShatterSoundEnabled,
        onSpoilerShatterSoundChange = viewModel::setSpoilerShatterSoundEnabled,
        reviewFixesBeforeApply = reviewFixesBeforeApply,
        pendingFixCount = pendingFixCount,
        verificationLastRunAt = verificationLastRunAt,
        onReviewFixesChange = viewModel::setReviewFixesBeforeApply,
        onVerifyVaultNow = viewModel::runVaultVerificationNow,
        autoRecapOnPlusOne = autoRecapOnPlusOne,
        autoRecapAllFourStreams = autoRecapAllFourStreams,
        hasGeminiKey = hasGeminiKey,
        hasCustomByokKey = hasCustomByokKey,
        maskedCustomByokKey = maskedCustomByokKey,
        onAutoRecapOnPlusOneChange = viewModel::setAutoRecapOnPlusOne,
        onAutoRecapAllFourStreamsChange = viewModel::setAutoRecapAllFourStreams,
        onOpenByokKeyDialog = viewModel::openByokDialog,
        imageQualityMode = imageQualityMode,
        diskCacheCap = diskCacheCap,
        diskCacheUsageBytes = diskCacheUsageBytes,
        onImageQualityModeChange = viewModel::setImageQualityMode,
        onDiskCacheCapChange = viewModel::setDiskCacheCap,
        onClearImageCache = viewModel::clearImageCacheOnly
    )
}

@Composable
private fun SubRouteOverlayHost(viewModel: NovaViewModel, backStack: List<SubRoute>) {
    AnimatedContent(
        targetState = backStack.lastOrNull(),
        transitionSpec = {
            fadeIn(tween(NovaTabEnterMs, easing = NovaTabEase)) togetherWith
                fadeOut(tween(NovaTabExitMs))
        },
        modifier = Modifier.clipToBounds(),
        label = "subroute_overlay"
    ) { route ->
        when (route) {
            null -> {}
            is SubRoute.Details -> {
                val activeItems by viewModel.activeItems.collectAsStateWithLifecycle()
                val detailRemote by viewModel.detailRemoteData.collectAsStateWithLifecycle()
                val detailLoading by viewModel.detailLoading.collectAsStateWithLifecycle()
                val vaultStats by viewModel.vaultStats.collectAsStateWithLifecycle()
                val blueprintCatalog by viewModel.blueprintCatalog.collectAsStateWithLifecycle()
                val timelineSkipFiller by viewModel.timelineSkipFiller.collectAsStateWithLifecycle()
                val timelineFillerOverrides by viewModel.timelineFillerOverrides.collectAsStateWithLifecycle()
                val timelineContentFilters by viewModel.timelineContentFilters.collectAsStateWithLifecycle()
                val notesCapacityMode by viewModel.notesCapacityMode.collectAsStateWithLifecycle()
                val remindMeKeys by viewModel.remindMeKeys.collectAsStateWithLifecycle()
                val detailCastChanges by viewModel.detailCastChanges.collectAsStateWithLifecycle()
                val spoilerShatterSoundEnabled by viewModel.spoilerShatterSoundEnabled.collectAsStateWithLifecycle()
                val matchingRemoteSummary = detailRemote?.summary?.takeIf { remoteSum ->
                    val routeSum = route.summary
                    if (routeSum != null) {
                        CanonicalMediaMatcher.canonicalKey(remoteSum.source, remoteSum.providerId) ==
                            CanonicalMediaMatcher.canonicalKey(routeSum.source, routeSum.providerId)
                    } else {
                        true
                    }
                }
                val resolvedLocalItem = route.itemId?.let { id ->
                    activeItems.firstOrNull { it.id == id }
                } ?: CanonicalMediaMatcher.findMatch(
                    activeItems = activeItems,
                    summary = route.summary ?: matchingRemoteSummary
                )
                val existingNotesForItem by remember(resolvedLocalItem?.id) {
                    resolvedLocalItem?.id?.let { viewModel.repo.observeNotes(it) }
                        ?: kotlinx.coroutines.flow.flowOf(emptyList())
                }.collectAsStateWithLifecycle(initialValue = emptyList())
                val effectiveNotesLimit = resolvedLocalItem?.let { item ->
                    val computed = viewModel.repo.computeSmartNoteCapacity(
                        mediaType = item.mediaType,
                        totalEpisodes = item.totalEpisodes,
                        mode = notesCapacityMode
                    )
                    val highestExisting = (existingNotesForItem
                        .filter { !it.isAutoGenerated && it.pageIndex >= 0 }
                        .maxOfOrNull { it.pageIndex }?.plus(1)) ?: 0
                    maxOf(computed, highestExisting)
                }
                DetailsScreen(
                    localItem = resolvedLocalItem,
                    fallbackSummary = route.summary,
                    remoteDetails = detailRemote,
                    isLoadingRemote = detailLoading,
                    stats = vaultStats,
                    allItems = activeItems,
                    blueprintCatalog = blueprintCatalog,
                    globalSkipFiller = timelineSkipFiller,
                    perFranchiseSkipFiller = timelineFillerOverrides,
                    perFranchiseContentFilters = timelineContentFilters,
                    effectiveNotesPageLimit = effectiveNotesLimit,
                    onSetContentFilter = viewModel::setFranchiseContentFilter,
                    onResetContentFilter = viewModel::resetFranchiseContentFilter,
                    onLoadSpoilerTeaser = viewModel::loadSpoilerTeaser,
                    onOpenTimelineNode = viewModel::openTimelineNodeDetails,
                    onMarkTimelineNodeWatched = viewModel::markTimelineNodeWatched,
                    onJumpToTimelineEpisode = viewModel::jumpToTimelineEpisode,
                    onBack = { viewModel.handleBack() },
                    onAddOrOpenPlus = { summary -> viewModel.quickAddFromUniverse(summary) },
                    onEditItem = { id -> viewModel.openPlusSheet(editingItemId = id) },
                    onStepProgress = viewModel::stepItemProgress,
                    onOpenNotes = { id, t, lim -> viewModel.pushRoute(SubRoute.Notes(id, t, lim)) },
                    onOpenRelation = viewModel::openDetailsForSummary,
                    onAddSuggestedPath = viewModel::addSuggestedPath,
                    castChangeKindByKey = detailCastChanges,
                    remindedKeys = remindMeKeys,
                    onToggleRemindMe = viewModel::toggleRemindMe,
                    spoilerShatterSoundEnabled = spoilerShatterSoundEnabled,
                    onSwitchSeasonUnit = viewModel::switchActiveSeasonUnit
                )
            }
            is SubRoute.Notes -> {
                val activeItems by viewModel.activeItems.collectAsStateWithLifecycle()
                val notes by viewModel.repo.observeManualNotes(route.itemId).collectAsStateWithLifecycle(initialValue = emptyList())
                val aiNotesEn by remember(route.itemId) {
                    viewModel.repo.observeAiNotes(
                        route.itemId,
                        com.example.ai.RecapPromptConfig.storageKeyFor(
                            com.example.ai.RecapPromptConfig.RecapLanguage.EN,
                            com.example.ai.RecapPromptConfig.SpoilerMode.FULL
                        )
                    )
                }.collectAsStateWithLifecycle(initialValue = emptyList())
                val aiNotesHing by remember(route.itemId) {
                    viewModel.repo.observeAiNotes(
                        route.itemId,
                        com.example.ai.RecapPromptConfig.storageKeyFor(
                            com.example.ai.RecapPromptConfig.RecapLanguage.HING,
                            com.example.ai.RecapPromptConfig.SpoilerMode.FULL
                        )
                    )
                }.collectAsStateWithLifecycle(initialValue = emptyList())
                val aiNotesEnSafe by remember(route.itemId) {
                    viewModel.repo.observeAiNotes(
                        route.itemId,
                        com.example.ai.RecapPromptConfig.storageKeyFor(
                            com.example.ai.RecapPromptConfig.RecapLanguage.EN,
                            com.example.ai.RecapPromptConfig.SpoilerMode.SPOILER_FREE
                        )
                    )
                }.collectAsStateWithLifecycle(initialValue = emptyList())
                val aiNotesHingSafe by remember(route.itemId) {
                    viewModel.repo.observeAiNotes(
                        route.itemId,
                        com.example.ai.RecapPromptConfig.storageKeyFor(
                            com.example.ai.RecapPromptConfig.RecapLanguage.HING,
                            com.example.ai.RecapPromptConfig.SpoilerMode.SPOILER_FREE
                        )
                    )
                }.collectAsStateWithLifecycle(initialValue = emptyList())
                val recapState by viewModel.recapUiState.collectAsStateWithLifecycle()
                val allRecapJobs by viewModel.recapJobs.collectAsStateWithLifecycle()
                val recapLang by viewModel.recapActiveLang.collectAsStateWithLifecycle()
                val recapSpoiler by viewModel.recapActiveSpoilerMode.collectAsStateWithLifecycle()
                val recapTone by viewModel.recapTone.collectAsStateWithLifecycle()
                val recapCursorsForWork by remember(route.itemId) {
                    viewModel.observeRecapCursorsForWork(route.itemId)
                }.collectAsStateWithLifecycle(initialValue = emptyList())
                val targetItem = remember(activeItems, route.itemId) {
                    activeItems.firstOrNull { it.id == route.itemId }
                }
                val recapJobsForWork = remember(allRecapJobs, route.itemId) {
                    allRecapJobs.filter { it.workId == route.itemId }
                }
                val lastProgressAtMs by androidx.compose.runtime.produceState<Long?>(initialValue = null, route.itemId) {
                    value = viewModel.getLatestProgressTimestampForWork(route.itemId)
                }
                androidx.compose.runtime.DisposableEffect(route.itemId) {
                    viewModel.setActiveRecapFocusWork(route.itemId)
                    onDispose { viewModel.setActiveRecapFocusWork(null) }
                }
                val currentProgress = targetItem?.let { item ->
                    if (item.isMovie) {
                        if (item.status.equals("completed", ignoreCase = true) || item.watchCount >= 1 || item.episode > 0) 1 else 0
                    } else {
                        item.primaryProgress.coerceAtLeast(0)
                    }
                } ?: 0
                val heroWashUrl = targetItem?.backdropUrl?.takeIf { it.isNotBlank() }
                    ?: targetItem?.posterUrl?.takeIf { it.isNotBlank() }
                val workUnits = remember(targetItem?.units) { targetItem?.units.orEmpty() }
                var selectedUnitId by remember(route.itemId, targetItem?.activeUnit?.unitId) {
                    androidx.compose.runtime.mutableStateOf(targetItem?.activeUnit?.unitId ?: workUnits.firstOrNull()?.unitId.orEmpty())
                }
                val activeUnit = remember(workUnits, selectedUnitId, targetItem?.activeUnit) {
                    workUnits.firstOrNull { it.unitId == selectedUnitId } ?: targetItem?.activeUnit ?: workUnits.firstOrNull()
                }
                val activeStorageKey = remember(recapLang, recapSpoiler) {
                    com.example.ai.RecapPromptConfig.storageKeyFor(recapLang, recapSpoiler)
                }
                val effectiveUnitId = activeUnit?.unitId.orEmpty()
                val episodePages by remember(route.itemId, effectiveUnitId, activeStorageKey) {
                    viewModel.observeEpisodeRecapPages(route.itemId, effectiveUnitId, activeStorageKey)
                }.collectAsStateWithLifecycle(initialValue = emptyList())
                val episodeMemories by remember(route.itemId, effectiveUnitId) {
                    viewModel.observeEpisodeMemoriesForUnit(route.itemId, effectiveUnitId)
                }.collectAsStateWithLifecycle(initialValue = emptyList())
                val allMediaRefs by remember {
                    viewModel.observeAllMediaAssetRefs()
                }.collectAsStateWithLifecycle(initialValue = emptyList())
                val mediaRefMap = remember(allMediaRefs) { allMediaRefs.associateBy { it.refId } }
                val progressLogsForWork by remember(route.itemId) {
                    viewModel.observeProgressLogsForWork(route.itemId)
                }.collectAsStateWithLifecycle(initialValue = emptyList())
                val castRoster by androidx.compose.runtime.produceState<List<com.example.data.remote.UnifiedCastMember>>(
                    initialValue = emptyList(),
                    targetItem?.source,
                    targetItem?.providerId
                ) {
                    val src = targetItem?.source.orEmpty()
                    val pid = targetItem?.providerId.orEmpty()
                    value = if (src.isNotBlank() && pid.isNotBlank()) {
                        runCatching { viewModel.repo.getCachedCast(src, pid) }.getOrDefault(emptyList())
                    } else emptyList()
                }
                val imageQualityMode by viewModel.imageQualityMode.collectAsStateWithLifecycle()
                val rehydrationSummary by viewModel.mediaRehydrationSummary.collectAsStateWithLifecycle()
                val imageTier = remember(imageQualityMode) { viewModel.resolveEffectiveImageTier() }
                SecretNotesScreen(
                    title = route.title,
                    pageLimit = route.pageLimit,
                    pages = notes,
                    onSavePage = { pageIdx, txt ->
                        viewModel.saveNotePage(route.itemId, pageIdx, txt)
                    },
                    onBack = { viewModel.handleBack() },
                    mediaType = targetItem?.mediaType ?: "anime",
                    currentProgress = currentProgress,
                    heroBackdropUrl = heroWashUrl,
                    isSeasonCompleted = targetItem?.status.equals("completed", ignoreCase = true),
                    lastProgressAtMs = lastProgressAtMs,
                    initialLang = recapLang,
                    initialSpoilerMode = recapSpoiler,
                    recapTone = recapTone,
                    recapJobsForWork = recapJobsForWork,
                    recapCursorsForWork = recapCursorsForWork,
                    aiNotesEn = aiNotesEn,
                    aiNotesHing = aiNotesHing,
                    aiNotesEnSafe = aiNotesEnSafe,
                    aiNotesHingSafe = aiNotesHingSafe,
                    recapState = recapState,
                    isCurrentItemGenerating = recapState.isGenerating && recapState.activeItemId == route.itemId,
                    onSelectionChange = { lang, spoiler ->
                        viewModel.setActiveRecapSelection(route.itemId, lang, spoiler)
                    },
                    onToneChange = viewModel::setRecapTone,
                    onTriggerRecap = { lang, spoilerMode, forceRestart ->
                        viewModel.startAiRecap(route.itemId, lang, forceRestart, spoilerMode)
                    },
                    onRegenerateEpisodePage = { pageNum, lang, spoilerMode ->
                        viewModel.regenerateEpisodePage(route.itemId, pageNum, lang, spoilerMode)
                    },
                    onCancelRecap = { lang, spoilerMode ->
                        viewModel.cancelAiRecap(route.itemId, lang, spoilerMode)
                    },
                    onContinueJob = viewModel::continueRecapJob,
                    onOpenSystemHealth = { viewModel.pushRoute(SubRoute.SystemHealth) },
                    onOpenByokDialog = viewModel::openByokDialog,
                    units = workUnits,
                    activeUnit = activeUnit,
                    episodePages = episodePages,
                    episodeMemories = episodeMemories,
                    mediaRefMap = mediaRefMap,
                    progressLogs = progressLogsForWork,
                    castRoster = castRoster,
                    imageTier = imageTier,
                    rehydrationSummary = rehydrationSummary,
                    onSelectUnit = { selectedUnitId = it },
                    onSaveEpisodeMemory = { unitId, pageNum, rating, tag, note ->
                        viewModel.saveEpisodeMemory(route.itemId, unitId, pageNum, rating, tag, note)
                    },
                    onUpgradeLegacyBatch = {
                        viewModel.triggerLegacyRecapUpgrade(route.itemId, recapLang, recapSpoiler)
                    },
                    onDismissRehydrationBanner = viewModel::dismissMediaRehydrationBanner,
                    onCheckPrebuiltLibrary = { unitId, pageNum, lang, spoilerMode, onResult ->
                        viewModel.checkSharedPageAvailability(route.itemId, unitId, pageNum, lang, spoilerMode, onResult)
                    },
                    onUsePrebuiltLibrary = { unitId, pageNum, lang, spoilerMode ->
                        viewModel.restoreSharedLibraryPage(route.itemId, unitId, pageNum, lang, spoilerMode)
                    }
                )
            }
            is SubRoute.SuperTag -> {
                val tags by viewModel.tags.collectAsStateWithLifecycle()
                val activeItems by viewModel.activeItems.collectAsStateWithLifecycle()
                val itemTags by viewModel.itemTags.collectAsStateWithLifecycle()
                val franchiseLogos by viewModel.franchiseLogos.collectAsStateWithLifecycle()
                val blueprintCatalog by viewModel.blueprintCatalog.collectAsStateWithLifecycle()

                if (route.tagId.startsWith("franchise:")) {
                    val fKey = route.tagId.removePrefix("franchise:")
                    val tagsScreenModel by viewModel.tagsScreenModel.collectAsStateWithLifecycle()
                    val hub = remember(tagsScreenModel, fKey) {
                        tagsScreenModel.franchiseHubs.firstOrNull { it.franchiseKey == fKey }
                    }
                    val resolvedLogo = hub?.let { h ->
                        h.blueprint?.logoUrl?.takeIf { it.isNotBlank() }
                            ?: franchiseLogos[h.franchiseKey.lowercase()]
                            ?: franchiseLogos[h.franchiseName.lowercase()]
                            ?: h.blueprint?.let { franchiseLogos[it.name.lowercase()] ?: franchiseLogos[it.key.lowercase()] }
                    }
                    SuperTagScreen(
                        tag = hub?.let {
                            com.example.data.local.TagEntity(
                                id = route.tagId,
                                name = it.franchiseName,
                                colorHex = it.accentHex,
                                createdAt = 0L
                            )
                        },
                        allItems = activeItems,
                        itemTags = itemTags,
                        onOpenDetails = viewModel::openDetailsForItem,
                        onBack = { viewModel.handleBack() },
                        logoUrl = resolvedLogo,
                        overrideItems = hub?.items
                    )
                } else {
                    val superTag = tags.firstOrNull { it.id == route.tagId }
                    val resolvedLogo = superTag?.let { t ->
                        val low = t.name.lowercase()
                        franchiseLogos[low] ?: blueprintCatalog.blueprints.firstOrNull {
                            it.name.equals(t.name, ignoreCase = true) ||
                                it.key.equals(t.name, ignoreCase = true) ||
                                it.matchTitleKeywords.any { kw -> kw.equals(t.name, ignoreCase = true) }
                        }?.let { bp -> bp.logoUrl ?: franchiseLogos[bp.key.lowercase()] }
                    }
                    SuperTagScreen(
                        tag = superTag,
                        allItems = activeItems,
                        itemTags = itemTags,
                        onOpenDetails = viewModel::openDetailsForItem,
                        onBack = { viewModel.handleBack() },
                        logoUrl = resolvedLogo
                    )
                }
            }
            SubRoute.Trash -> {
                val trashItems by viewModel.trashItems.collectAsStateWithLifecycle()
                TrashScreen(
                    trashItems = trashItems,
                    onRestore = viewModel::restoreFromTrash,
                    onDeleteForever = viewModel::deleteForever,
                    onBack = { viewModel.handleBack() }
                )
            }
            SubRoute.SystemHealth -> {
                val systemLogs by viewModel.systemLogs.collectAsStateWithLifecycle()
                val recapJobs by viewModel.recapJobs.collectAsStateWithLifecycle()
                val rehydrationSummary by viewModel.mediaRehydrationSummary.collectAsStateWithLifecycle()
                SystemHealthScreen(
                    logs = systemLogs,
                    onMarkRead = viewModel::markHealthLogsRead,
                    onClearAll = viewModel::clearHealthLogs,
                    onBack = { viewModel.handleBack() },
                    onApplyFix = viewModel::applyVaultFix,
                    onDismissLog = viewModel::dismissHealthLog,
                    onVerifyNow = viewModel::runVaultVerificationNow,
                    recapJobs = recapJobs,
                    onContinueRecapJob = viewModel::continueRecapJob,
                    onContinueAllPausedRecapJobs = viewModel::continueAllPausedRecapJobs,
                    onDismissRecapJob = viewModel::dismissRecapJob,
                    onOpenByokDialog = viewModel::openByokDialog,
                    mediaRehydrationSummary = rehydrationSummary,
                    onResumeMediaRehydration = viewModel::resumeMediaRehydration,
                    onDismissMediaRehydration = viewModel::dismissMediaRehydrationHealth
                )
            }
            SubRoute.DataSources -> DataSourcesScreen(onBack = { viewModel.handleBack() })
            SubRoute.DevLogs -> {
                val systemLogs by viewModel.systemLogs.collectAsStateWithLifecycle()
                val searchDebugSnapshot by viewModel.searchDebugSnapshot.collectAsStateWithLifecycle()
                DevLogsScreen(
                    logs = systemLogs,
                    onOpenDesignLab = { viewModel.pushRoute(SubRoute.DesignLab) },
                    onBack = { viewModel.handleBack() },
                    searchDebug = searchDebugSnapshot
                )
            }
            SubRoute.DesignLab -> DesignLabScreen(onBack = { viewModel.handleBack() })
            SubRoute.UpcomingReleases -> {
                val activeItems by viewModel.activeItems.collectAsStateWithLifecycle()
                val notifOn by viewModel.notifOn.collectAsStateWithLifecycle()
                val mutedIds by viewModel.mutedReleaseItemIds.collectAsStateWithLifecycle()
                val ongoingLastRunAt by viewModel.ongoingLastRunAt.collectAsStateWithLifecycle()
                UpcomingReleasesScreen(
                    allItems = activeItems,
                    globalNotifOn = notifOn,
                    mutedItemIds = mutedIds,
                    lastSyncedAtMs = ongoingLastRunAt,
                    onToggleMute = viewModel::toggleReleaseMute,
                    onOpenItem = { itemId -> viewModel.openItemById(itemId) },
                    onRefreshIfStale = { viewModel.refreshUpcomingReleasesIfStale(force = true) },
                    onBack = { viewModel.handleBack() }
                )
            }
        }
    }
}

@Composable
private fun StackDrawerHost(viewModel: NovaViewModel) {
    val activeItems by viewModel.activeItems.collectAsStateWithLifecycle()
    val activeStackKey by viewModel.activeStackKey.collectAsStateWithLifecycle()
    val lastActiveStackMeta by viewModel.lastActiveStackMeta.collectAsStateWithLifecycle()
    val blueprintCatalog by viewModel.blueprintCatalog.collectAsStateWithLifecycle()
    val homeFilter by viewModel.homeFilter.collectAsStateWithLifecycle()
    val tierConfig = LocalNovaTier.current

    val liveStackEntry = remember(activeItems, activeStackKey, blueprintCatalog, homeFilter.mediaType) {
        activeStackKey?.let { key ->
            HomeStackEngine.resolveStackEntry(
                items = activeItems,
                key = key,
                blueprintCatalog = blueprintCatalog,
                mediaTypeFilter = homeFilter.mediaType
            )
        }
    }
    val activeStackItems = liveStackEntry?.items.orEmpty()
    LaunchedEffect(activeStackKey, activeStackItems.isEmpty()) {
        if (activeStackKey != null && activeStackItems.isEmpty()) {
            viewModel.closeStackDrawer()
        }
    }

    val drawerMeta = liveStackEntry ?: lastActiveStackMeta
    if (drawerMeta != null) {
        val view = LocalView.current
        val haptics = rememberNovaHaptics()
        FranchiseStackDrawer(
            visible = activeStackKey != null && activeStackItems.isNotEmpty(),
            franchiseName = drawerMeta.franchiseName,
            emblem = drawerMeta.emblem,
            accentHex = drawerMeta.accentHex,
            monogram = drawerMeta.monogram,
            status = activeStackKey?.status ?: drawerMeta.status,
            items = activeStackItems,
            metrics = drawerMeta.metrics,
            onDismiss = {
                haptics.tick(view, tierConfig.hapticsEnabled, tierConfig.activeTier)
                viewModel.closeStackDrawer()
            },
            onOpenDetails = { id ->
                haptics.selection(view, tierConfig.hapticsEnabled, tierConfig.activeTier)
                viewModel.closeStackDrawer()
                viewModel.openDetailsForItem(id)
            },
            onLongPressItem = { item ->
                haptics.thud(view, tierConfig.hapticsEnabled, tierConfig.activeTier)
                viewModel.closeStackDrawer()
                viewModel.openPlusSheet(editingItemId = item.id)
            },
            onIncrement = { item -> viewModel.stepItemProgress(item, 1) },
            onDecrement = { item ->
                haptics.decrementTick(view, tierConfig.hapticsEnabled, tierConfig.activeTier)
                viewModel.stepItemProgress(item, -1)
            },
            onOpenMiniPad = { item ->
                haptics.selection(view, tierConfig.hapticsEnabled, tierConfig.activeTier)
                viewModel.openMiniPad(item)
            },
            onResolveMissingArtwork = viewModel::resolveMissingArtwork
        )
    }
}

@Composable
private fun PlusSheetHost(
    viewModel: NovaViewModel,
    plusSheet: com.example.ui.PlusSheetState,
    sheetModifier: Modifier
) {
    val activeItems by viewModel.activeItems.collectAsStateWithLifecycle()
    val providerSearchResults by viewModel.providerSearchResults.collectAsStateWithLifecycle()
    val plusCandidatePool by viewModel.plusCandidatePool.collectAsStateWithLifecycle()
    val plusSearchLoading by viewModel.plusSearchLoading.collectAsStateWithLifecycle()
    val plusSearchCompletedQuery by viewModel.plusSearchCompletedQuery.collectAsStateWithLifecycle()
    val detailRemote by viewModel.detailRemoteData.collectAsStateWithLifecycle()
    val bulkScanState by viewModel.bulkScanState.collectAsStateWithLifecycle()
    val bulkBlueprintCatalog by viewModel.blueprintCatalog.collectAsStateWithLifecycle()
    val bulkAvailableDraft by viewModel.bulkAvailableDraft.collectAsStateWithLifecycle()
    val bulkCommitBanner by viewModel.bulkCommitBanner.collectAsStateWithLifecycle()
    val editingEntity = plusSheet.editingItemId?.let { id -> activeItems.firstOrNull { it.id == id } }

    PlusBottomSheet(
        state = plusSheet,
        existingItem = editingEntity,
        searchResults = providerSearchResults,
        onSearchQuery = viewModel::searchForPlusSheet,
        onImportGallery = viewModel::importGalleryPoster,
        onSaveDraft = viewModel::saveDraft,
        onDiscardDraft = viewModel::discardDraft,
        onSave = { editId, src, pid, type, title, st, ongoing, s, ep, totEp, ch, vol, totCh, wc, rtOv, rtProv, pUrl, bUrl, acc, rating, syn, stu, relDate, tagsRaw, provFmt, origCountry, genres, watchedMin, addMore, airedCnt, airStatus, explicitOverride ->
            viewModel.savePlusItem(
                editId, src, pid, type, title, st, ongoing, s, ep, totEp, ch, vol, totCh, wc,
                rtOv, rtProv, pUrl, bUrl, acc, rating, syn, stu, relDate, tagsRaw,
                provFmt, origCountry, genres, watchedMin, addMore, airedCnt, airStatus, explicitOverride
            ) {}
        },
        onDismiss = viewModel::closePlusSheet,
        onShowToast = { msg -> viewModel.showToast(msg, accent = WatchlistGold) },
        onRequestExtremeJumpConfirm = viewModel::requestExtremeJumpConfirm,
        remoteDetails = detailRemote,
        activeItems = activeItems,
        candidatePool = plusCandidatePool,
        isSearching = plusSearchLoading,
        completedSearchQuery = plusSearchCompletedQuery,
        onClearSuggestions = viewModel::clearPlusSuggestions,
        onHydrateCrossTabCandidates = viewModel::hydratePlusCrossTabCandidates,
        onEditExisting = { existingId -> viewModel.openPlusSheet(editingItemId = existingId) },
        bulkScanState = bulkScanState,
        bulkAvailableDraft = bulkAvailableDraft,
        onBulkInputTextChange = viewModel::updateBulkInputText,
        onBulkAddVoiceChips = viewModel::addBulkVoiceChips,
        onBulkUpdateVoiceChip = viewModel::updateBulkVoiceChip,
        onBulkSplitVoiceChip = viewModel::splitBulkVoiceChip,
        onBulkRemoveVoiceChip = viewModel::removeBulkVoiceChip,
        onBulkClearAll = viewModel::clearBulkImportAll,
        onBulkStartScan = viewModel::startBulkScan,
        onBulkPauseScan = viewModel::pauseBulkScan,
        onBulkResumeScan = viewModel::resumeBulkScan,
        onBulkStopScan = viewModel::stopBulkScan,
        onBulkResumeDraft = viewModel::resumeBulkDraft,
        onBulkDiscardDraft = viewModel::discardBulkDraft,
        bulkCommitBanner = bulkCommitBanner,
        onBulkToggleSelect = viewModel::toggleBulkSelect,
        onBulkSelectAllInTab = viewModel::selectAllBulkInTab,
        onBulkSelectVerifiedOnly = viewModel::selectVerifiedBulkOnly,
        onBulkApplyBatchStatus = viewModel::applyBulkBatchStatus,
        onBulkCommitSelected = viewModel::commitBulkSelected,
        onBulkSwitchCandidate = viewModel::switchBulkCandidate,
        onBulkApplySwitchSelections = viewModel::applyBulkSwitchSelections,
        onBulkAddSwitchSelectionsNow = viewModel::addBulkSwitchSelectionsNow,
        onBulkLoadFranchise = viewModel::loadBulkFranchiseAlternatives,
        onBulkAddSiblingSeason = viewModel::addBulkSiblingSeasonCard,
        onBulkPreviewSummary = viewModel::openBulkPreview,
        onBulkUpdateItemDraft = viewModel::updateBulkItemDraft,
        onBulkUndoCommit = viewModel::undoLastBulkCommit,
        onBulkRedoCommit = viewModel::redoLastBulkCommit,
        onBulkDismissBanner = viewModel::dismissBulkCommitBanner,
        bulkBlueprintCatalog = bulkBlueprintCatalog,
        onBulkToggleStackSelected = viewModel::toggleBulkStackSelected,
        onBulkToggleContentRule = viewModel::toggleBulkContentRule,
        onBulkResetContentRules = viewModel::resetBulkContentRules,
        onBulkSelectAllInShows = viewModel::selectAllBulkInShows,
        onBulkSelectVerifiedInShows = viewModel::selectVerifiedBulkInShows,
        onBulkDismissDeltaToast = viewModel::dismissBulkDeltaToast,
        sheetModifier = sheetModifier
    )
}

@Composable
private fun BulkPreviewOverlayHost(
    viewModel: NovaViewModel,
    previewStack: List<NovaViewModel.BulkPreviewTarget>
) {
    val reducedMotion = rememberNovaReducedMotion()
    BackHandler(enabled = previewStack.isNotEmpty()) {
        viewModel.popBulkPreview()
    }
    AnimatedContent(
        targetState = previewStack.lastOrNull(),
        transitionSpec = {
            when {
                targetState != null && initialState == null ->
                    NovaMotion.detailOverlayTransition(opening = true, reducedMotion = reducedMotion)
                targetState == null && initialState != null ->
                    NovaMotion.detailCloseTransition(reducedMotion = reducedMotion)
                else ->
                    NovaMotion.tabSlideTransition(direction = 1, reducedMotion = reducedMotion)
            }
        },
        modifier = Modifier.clipToBounds(),
        label = "bulk_preview_overlay"
    ) { target ->
        if (target != null) {
            val activeItems by viewModel.activeItems.collectAsStateWithLifecycle()
            val previewRemote by viewModel.bulkPreviewRemoteData.collectAsStateWithLifecycle()
            val previewLoading by viewModel.bulkPreviewLoading.collectAsStateWithLifecycle()
            val previewError by viewModel.bulkPreviewError.collectAsStateWithLifecycle()
            val vaultStats by viewModel.vaultStats.collectAsStateWithLifecycle()
            val blueprintCatalog by viewModel.blueprintCatalog.collectAsStateWithLifecycle()
            val timelineSkipFiller by viewModel.timelineSkipFiller.collectAsStateWithLifecycle()
            val timelineFillerOverrides by viewModel.timelineFillerOverrides.collectAsStateWithLifecycle()
            val timelineContentFilters by viewModel.timelineContentFilters.collectAsStateWithLifecycle()
            val remindMeKeys by viewModel.remindMeKeys.collectAsStateWithLifecycle()
            val spoilerShatterSoundEnabled by viewModel.spoilerShatterSoundEnabled.collectAsStateWithLifecycle()

            val matchingLocal = remember(activeItems, target.summary, previewRemote?.summary) {
                CanonicalMediaMatcher.findMatch(
                    activeItems = activeItems,
                    summary = target.summary
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(VoidBlack)
            ) {
                DetailsScreen(
                    localItem = matchingLocal,
                    fallbackSummary = target.summary,
                    remoteDetails = previewRemote,
                    isLoadingRemote = previewLoading,
                    stats = vaultStats,
                    allItems = activeItems,
                    blueprintCatalog = blueprintCatalog,
                    globalSkipFiller = timelineSkipFiller,
                    perFranchiseSkipFiller = timelineFillerOverrides,
                    perFranchiseContentFilters = timelineContentFilters,
                    effectiveNotesPageLimit = null,
                    onSetContentFilter = viewModel::setFranchiseContentFilter,
                    onResetContentFilter = viewModel::resetFranchiseContentFilter,
                    onLoadSpoilerTeaser = viewModel::loadSpoilerTeaser,
                    onOpenTimelineNode = { node ->
                        if (node.providerId.isNotBlank()) {
                            viewModel.pushBulkPreviewRelation(
                                com.example.data.remote.UnifiedMediaSummary(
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
                                    isOngoing = false
                                )
                            )
                        }
                    },
                    onMarkTimelineNodeWatched = {},
                    onJumpToTimelineEpisode = { _, _ -> },
                    onBack = viewModel::popBulkPreview,
                    onAddOrOpenPlus = viewModel::quickAddFromBulkPreview,
                    onEditItem = {},
                    onStepProgress = { _, _ -> },
                    onOpenNotes = { _, _, _ -> },
                    onOpenRelation = viewModel::pushBulkPreviewRelation,
                    onAddSuggestedPath = viewModel::addSuggestedPath,
                    castChangeKindByKey = emptyMap(),
                    remindedKeys = remindMeKeys,
                    onToggleRemindMe = viewModel::toggleRemindMe,
                    spoilerShatterSoundEnabled = spoilerShatterSoundEnabled,
                    onSwitchSeasonUnit = viewModel::switchActiveSeasonUnit
                )

                // Bulk-only remote error banner with Retry
                if (previewRemote == null && !previewLoading && !previewError.isNullOrBlank()) {
                    val haptics = rememberNovaHaptics()
                    val view = LocalView.current
                    val tier = LocalNovaTier.current
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = OnyxRaised,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(start = 68.dp, end = 16.dp, top = 8.dp)
                            .fillMaxWidth()
                            .testTag("details_remote_error_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Could not load full details",
                                    color = PureWhite,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = previewError.orEmpty(),
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                onClick = {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    viewModel.retryBulkPreview()
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = ChampagneGoldSoft,
                                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("details_remote_retry_button")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Retry",
                                        color = ChampagneGold,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // Bulk-only bottom docked action bar (strictly isolated outside DetailsScreen)
                if (target.switchItemId != null) {
                    val haptics = rememberNovaHaptics()
                    val view = LocalView.current
                    val tier = LocalNovaTier.current
                    val targetSummary = previewRemote?.summary ?: target.summary
                    val isUnreleased = targetSummary.airingStatus.equals("upcoming", ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, VoidBlack.copy(alpha = 0.94f), VoidBlack)
                                )
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 18.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (matchingLocal == null && !isUnreleased) {
                                Surface(
                                    onClick = {
                                        haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                        viewModel.quickAddFromBulkPreview(targetSummary)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = OnyxRaised,
                                    border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.52f)),
                                    modifier = Modifier
                                        .heightIn(min = 54.dp)
                                        .testTag("details_preview_add_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 18.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Add,
                                            contentDescription = "Add to Vault",
                                            tint = ChampagneGold,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Add",
                                            color = ChampagneGold,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            }
                            Button(
                                onClick = {
                                    haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                    viewModel.useActiveBulkPreviewMatch()
                                },
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ChampagneGold,
                                    contentColor = VoidBlack
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 54.dp)
                                    .testTag("details_use_preview_match_button")
                            ) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = VoidBlack,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Use This Match",
                                    color = VoidBlack,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                            }
                        }
                    }
                } else if (matchingLocal != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, VoidBlack.copy(alpha = 0.94f), VoidBlack)
                                )
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 18.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = OnyxRaised,
                            border = BorderStroke(1.dp, CompletedMint.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("details_preview_in_library_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = CompletedMint,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Preview · Already in Library",
                                    color = CompletedMint,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
