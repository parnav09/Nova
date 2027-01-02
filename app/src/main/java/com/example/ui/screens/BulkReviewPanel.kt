package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.BulkBatchLogic
import com.example.domain.BulkCommitBanner
import com.example.domain.BulkContentCategory
import com.example.domain.BulkContentRuleState
import com.example.domain.BulkContentRules
import com.example.domain.BulkMatchBucket
import com.example.domain.BulkReviewTab
import com.example.domain.BulkScanPhase
import com.example.domain.BulkScanUiState
import com.example.domain.BulkScannedItem
import com.example.domain.BulkShowsSubChip
import com.example.domain.BulkStackEngine
import com.example.domain.BulkStackEntry
import com.example.domain.StoryBlueprintCatalog
import com.example.ui.components.SmartDraftStatusChip
import com.example.ui.components.releaseChipTone
import com.example.ui.design.BulkObsidianTokens
import com.example.ui.design.NovaMotion
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.design.rememberNovaMotionProfile
import com.example.ui.theme.LocalNovaTier

private enum class BulkViewMode { COMPACT_LIST, POSTER_GRID }

/**
 * Quiet dark-luxury obsidian Bulk Review UI with unified Shows sub-chips,
 * context-aware Content Rules sheet, always-visible muted rosewood Clear pill,
 * and hitbox-safe directional tab transitions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BulkReviewPanel(
    scanState: BulkScanUiState,
    commitBanner: BulkCommitBanner?,
    onPauseScan: () -> Unit,
    onResumeScan: () -> Unit,
    onStopScan: () -> Unit,
    onAddMoreInput: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectAllInTab: (BulkReviewTab) -> Unit,
    onSelectVerifiedOnly: (BulkReviewTab) -> Unit,
    onApplyBatchStatus: (String) -> Unit,
    onCommitSelected: (onlyVerified: Boolean) -> Unit,
    onOpenSwitchMatch: (BulkScannedItem) -> Unit,
    onOpenItemDraft: (BulkScannedItem) -> Unit,
    onPreviewItem: ((BulkScannedItem) -> Unit)? = null,
    onClearQueue: (() -> Unit)? = null,
    onUndoCommit: () -> Unit,
    onRedoCommit: () -> Unit,
    onDismissBanner: () -> Unit,
    contentRuleState: BulkContentRuleState = BulkContentRuleState(),
    onToggleContentRule: ((BulkReviewTab, BulkShowsSubChip, BulkContentCategory, Boolean) -> Unit)? = null,
    onResetContentRules: ((BulkReviewTab, BulkShowsSubChip) -> Unit)? = null,
    onSelectAllInShows: ((BulkReviewTab, BulkShowsSubChip) -> Unit)? = null,
    onSelectVerifiedInShows: ((BulkReviewTab, BulkShowsSubChip) -> Unit)? = null,
    deltaToastMessage: String? = null,
    onDismissDeltaToast: (() -> Unit)? = null,
    blueprintCatalog: StoryBlueprintCatalog? = null,
    onToggleStackSelected: ((Set<String>) -> Unit)? = null,
    onRequestOpenRules: ((BulkReviewTab, BulkShowsSubChip) -> Unit)? = null,
    onRequestOpenFranchiseDrawer: ((String, BulkReviewTab, BulkShowsSubChip) -> Unit)? = null,
    onRetryFailed: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val motionProfile = rememberNovaMotionProfile()

    var selectedTab by remember { mutableStateOf(BulkReviewTab.ALL) }
    var showsSubChip by remember { mutableStateOf(BulkShowsSubChip.ALL) }
    var localRuleState by remember(contentRuleState) { mutableStateOf(contentRuleState) }
    var showRulesSheet by remember { mutableStateOf(false) }
    var activeDrawerFranchiseKey by remember { mutableStateOf<String?>(null) }
    var viewMode by remember { mutableStateOf(BulkViewMode.COMPACT_LIST) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val listStatesByTab = remember { mutableMapOf<String, LazyListState>() }
    val gridStatesByTab = remember { mutableMapOf<String, LazyGridState>() }

    val effectiveRuleState = if (onToggleContentRule != null) contentRuleState else localRuleState

    val tabCounts = remember(scanState.items, effectiveRuleState) {
        BulkReviewTab.entries.associateWith { tab ->
            scanState.items.count { item ->
                item.matchesTab(tab, BulkShowsSubChip.ALL) &&
                    BulkContentRules.matchesRules(item, effectiveRuleState)
            }
        }
    }
    val showsSubCounts = remember(scanState.items, effectiveRuleState) {
        BulkShowsSubChip.entries.associateWith { chip ->
            scanState.items.count { item ->
                item.matchesTab(BulkReviewTab.SHOWS, chip) &&
                    BulkContentRules.matchesRules(item, effectiveRuleState)
            }
        }
    }

    val hasSelected = scanState.selectedCount > 0
    val toastBottomPad = if (!deltaToastMessage.isNullOrBlank()) 56.dp else 0.dp
    val listBottomPad = (if (hasSelected) 120.dp else 20.dp) + toastBottomPad

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Undo / Summary Banner
            AnimatedVisibility(visible = commitBanner != null) {
                commitBanner?.let { banner ->
                    val bannerTint = if (banner.isUndone) BulkObsidianTokens.StatusLinen else BulkObsidianTokens.StatusSage
                    val bannerBg = if (banner.isUndone) BulkObsidianTokens.StatusLinenSoft else BulkObsidianTokens.StatusSageSoft
                    val canUndo = !banner.isUndone && banner.createdIds.isNotEmpty()
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = bannerBg,
                        border = BorderStroke(1.dp, bannerTint.copy(alpha = 0.42f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .testTag("bulk_commit_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = banner.message,
                                color = bannerTint,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (canUndo) {
                                Surface(
                                    onClick = {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                        onUndoCommit()
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = BulkObsidianTokens.SurfaceElevated,
                                    border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("bulk_banner_undo_button")
                                ) {
                                    Text(
                                        text = "Undo",
                                        color = BulkObsidianTokens.AccentIvory,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            IconButton(onClick = onDismissBanner) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = BulkObsidianTokens.TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Streaming Scan Strip
            StreamingScanStrip(
                scanState = scanState,
                onPause = onPauseScan,
                onResume = onResumeScan,
                onStop = onStopScan,
                onAddFoundSoFar = { onCommitSelected(true) },
                onAddMoreInput = onAddMoreInput,
                modifier = Modifier.padding(horizontal = 20.dp)
            )

            // Cap notice
            AnimatedVisibility(visible = !scanState.statusMessage.isNullOrBlank() && scanState.cappedOutCount > 0) {
                scanState.statusMessage?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BulkObsidianTokens.StatusLinenSoft,
                        border = BorderStroke(1.dp, BulkObsidianTokens.StatusLinen.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .testTag("bulk_cap_notice")
                    ) {
                        Text(
                            text = msg,
                            color = BulkObsidianTokens.StatusLinen,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            // Primary Tabs (All · Shows · Movies · Manga · Manhwa · Needs Check · Already Added) with subtle right-edge fade
            Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BulkReviewTab.entries.forEach { tab ->
                    val count = tabCounts[tab] ?: 0
                    val selected = tab == selectedTab
                    val mutedEmpty = count == 0 && tab != BulkReviewTab.ALL && !selected
                    Surface(
                        onClick = {
                            if (!selected) {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                selectedTab = tab
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) BulkObsidianTokens.AccentIvorySoft else BulkObsidianTokens.SurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            when {
                                selected -> BulkObsidianTokens.BorderActive
                                tab == BulkReviewTab.NEEDS_CHECK && count > 0 -> BulkObsidianTokens.StatusRosewood.copy(alpha = 0.38f)
                                else -> BulkObsidianTokens.BorderHairlineSubtle
                            }
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .alpha(if (mutedEmpty) 0.5f else 1f)
                            .testTag("bulk_tab_${tab.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = tab.label,
                                color = when {
                                    selected -> BulkObsidianTokens.AccentIvory
                                    tab == BulkReviewTab.NEEDS_CHECK && count > 0 -> BulkObsidianTokens.StatusRosewood
                                    else -> BulkObsidianTokens.TextSecondary
                                },
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                            Text(
                                text = count.toString(),
                                color = if (selected) BulkObsidianTokens.AccentIvoryMuted else BulkObsidianTokens.TextMuted,
                                fontSize = 11.sp,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(28.dp)
                    .height(48.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, BulkObsidianTokens.CanvasVoid)
                        )
                    )
            )
            }

            // Secondary Shows sub-chips row (All · Live-Action · Anime · K-Drama)
            AnimatedVisibility(
                visible = selectedTab == BulkReviewTab.SHOWS,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BulkShowsSubChip.entries.forEach { chip ->
                        val active = chip == showsSubChip
                        val count = showsSubCounts[chip] ?: 0
                        Surface(
                            onClick = {
                                if (!active) {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    showsSubChip = chip
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) BulkObsidianTokens.AccentIvorySoft else BulkObsidianTokens.SurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (active) BulkObsidianTokens.BorderActiveSoft else BulkObsidianTokens.BorderHairlineSubtle
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("bulk_shows_sub_${chip.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = chip.label,
                                    color = if (active) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1
                                )
                                Text(
                                    text = count.toString(),
                                    color = if (active) BulkObsidianTokens.AccentIvoryMuted else BulkObsidianTokens.TextMuted,
                                    fontSize = 10.5.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }
                }
            }

            // Non-clipping 2-row Split Toolbar (font-scale safe up to 1.3x+ with zero horizontal scroll clipping)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Row 1: Rules pill (left, ellipsizes safely) + List / Grid switcher (right, always visible)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = {
                            haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                            if (onRequestOpenRules != null) {
                                onRequestOpenRules(selectedTab, showsSubChip)
                            } else {
                                showRulesSheet = true
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = BulkObsidianTokens.SurfaceElevated,
                        border = BorderStroke(1.dp, BulkObsidianTokens.BorderActiveSoft),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .minimumInteractiveComponentSize()
                            .testTag("bulk_rules_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Tune,
                                contentDescription = "Content rules",
                                tint = BulkObsidianTokens.AccentIvory,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = effectiveRuleState.buttonLabel(selectedTab, showsSubChip),
                                color = BulkObsidianTokens.AccentIvory,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(
                            onClick = {
                                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                viewMode = BulkViewMode.COMPACT_LIST
                            },
                            modifier = Modifier.testTag("bulk_view_list")
                        ) {
                            Icon(
                                Icons.Rounded.ViewList,
                                contentDescription = "Compact List view",
                                tint = if (viewMode == BulkViewMode.COMPACT_LIST) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.TextMuted
                            )
                        }
                        IconButton(
                            onClick = {
                                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                viewMode = BulkViewMode.POSTER_GRID
                            },
                            modifier = Modifier.testTag("bulk_view_grid")
                        ) {
                            Icon(
                                Icons.Rounded.GridView,
                                contentDescription = "Poster Grid view",
                                tint = if (viewMode == BulkViewMode.POSTER_GRID) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.TextMuted
                            )
                        }
                    }
                }

                // Row 2: Flow-wrapping Selection, Retry Failed (N), and Clear pills (safe at 360dp & 1.3x font scale)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        ToolbarPill(
                            label = "Select All",
                            textColor = BulkObsidianTokens.TextPrimary,
                            borderColor = BulkObsidianTokens.BorderHairline,
                            testTag = "bulk_select_all_tab",
                            onClick = {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                if (selectedTab == BulkReviewTab.SHOWS && onSelectAllInShows != null) {
                                    onSelectAllInShows(selectedTab, showsSubChip)
                                } else {
                                    onSelectAllInTab(selectedTab)
                                }
                            }
                        )
                        ToolbarPill(
                            label = "Verified",
                            textColor = BulkObsidianTokens.StatusSage,
                            borderColor = BulkObsidianTokens.StatusSage.copy(alpha = 0.30f),
                            testTag = "bulk_select_verified_only",
                            onClick = {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                if (selectedTab == BulkReviewTab.SHOWS && onSelectVerifiedInShows != null) {
                                    onSelectVerifiedInShows(selectedTab, showsSubChip)
                                } else {
                                    onSelectVerifiedOnly(selectedTab)
                                }
                            }
                        )
                        if (onRetryFailed != null && scanState.retryFailedCount > 0 && !scanState.isActiveOrPaused) {
                            Surface(
                                onClick = {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    onRetryFailed()
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = BulkObsidianTokens.StatusLinenSoft,
                                border = BorderStroke(1.dp, BulkObsidianTokens.StatusLinen.copy(alpha = 0.42f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("bulk_retry_failed_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Retry failed items",
                                        tint = BulkObsidianTokens.StatusLinen,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Retry Failed (${scanState.retryFailedCount})",
                                        color = BulkObsidianTokens.StatusLinen,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    if (onClearQueue != null && scanState.items.isNotEmpty()) {
                        ToolbarPill(
                            label = "Clear",
                            textColor = BulkObsidianTokens.StatusRosewood,
                            borderColor = BulkObsidianTokens.StatusRosewood.copy(alpha = 0.34f),
                            testTag = "bulk_clear_queue_button",
                            onClick = {
                                haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                showClearConfirm = true
                            }
                        )
                    }
                }
            }

            // Main scrollable items region with hitbox-safe clipped slide transition
            AnimatedContent(
                targetState = Triple(selectedTab, showsSubChip, viewMode),
                transitionSpec = {
                    val (fromTab, fromChip, fromMode) = initialState
                    val (toTab, toChip, toMode) = targetState
                    val dir = when {
                        fromTab != toTab -> if (toTab.ordinal >= fromTab.ordinal) 1 else -1
                        fromChip != toChip -> if (toChip.ordinal >= fromChip.ordinal) 1 else -1
                        else -> if (toMode.ordinal >= fromMode.ordinal) 1 else -1
                    }
                    NovaMotion.tabSlideTransition(direction = dir, profile = motionProfile)
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
                label = "bulk_review_tab_content"
            ) { (tab, chip, mode) ->
                val rawTabItems = remember(scanState.items, tab, chip) {
                    scanState.items.filter { it.matchesTab(tab, chip) }
                }
                val tabItems = remember(rawTabItems, effectiveRuleState) {
                    rawTabItems.filter { BulkContentRules.matchesRules(it, effectiveRuleState) }
                }
                val stateKey = "${tab.name}_${chip.name}"
                val tabListState = remember(stateKey) { listStatesByTab.getOrPut(stateKey) { LazyListState() } }
                val tabGridState = remember(stateKey) { gridStatesByTab.getOrPut(stateKey) { LazyGridState() } }

                val stackedEntries = remember(tabItems, blueprintCatalog) {
                    BulkStackEngine.groupItems(tabItems, blueprintCatalog)
                }

                if (tabItems.isEmpty()) {
                    val hiddenByRules = rawTabItems.isNotEmpty()
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = when {
                                    hiddenByRules -> "No titles match your current rules."
                                    scanState.isActiveOrPaused -> "Matching titles… items will stream in here."
                                    else -> "No titles in ${if (tab == BulkReviewTab.SHOWS && chip != BulkShowsSubChip.ALL) chip.label else tab.label}."
                                },
                                color = BulkObsidianTokens.TextMuted,
                                fontSize = 13.sp
                            )
                            if (hiddenByRules) {
                                ToolbarPill(
                                    label = "Reset rules",
                                    textColor = BulkObsidianTokens.AccentIvory,
                                    borderColor = BulkObsidianTokens.BorderActiveSoft,
                                    testTag = "bulk_empty_reset_rules_button",
                                    onClick = {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                        if (onResetContentRules != null) {
                                            onResetContentRules(tab, chip)
                                        } else {
                                            localRuleState = localRuleState.resetFor(BulkContentRules.optionsFor(tab, chip))
                                        }
                                    }
                                )
                            }
                        }
                    }
                } else if (mode == BulkViewMode.COMPACT_LIST) {
                    LazyColumn(
                        state = tabListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = 2.dp,
                            bottom = listBottomPad
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(stackedEntries, key = { it.entryKey }) { entry ->
                            when (entry) {
                                is BulkStackEntry.Stacked -> BulkStackCard(
                                    stack = entry,
                                    onToggleStackSelect = {
                                        if (onToggleStackSelected != null) {
                                            onToggleStackSelected(entry.eligibleIds)
                                        } else {
                                            entry.eligibleIds.forEach(onToggleSelect)
                                        }
                                    },
                                    onOpenDrawer = {
                                        if (onRequestOpenFranchiseDrawer != null) {
                                            onRequestOpenFranchiseDrawer(entry.franchiseKey, selectedTab, showsSubChip)
                                        } else {
                                            activeDrawerFranchiseKey = entry.franchiseKey
                                        }
                                    }
                                )
                                is BulkStackEntry.Single -> {
                                    val item = entry.item
                                    BulkCompactRow(
                                        item = item,
                                        onToggleSelect = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            onToggleSelect(item.id)
                                        },
                                        onOpenSwitch = {
                                            haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                            onOpenSwitchMatch(item)
                                        },
                                        onOpenDraft = {
                                            haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                            onOpenItemDraft(item)
                                        },
                                        onPreview = onPreviewItem?.let { cb ->
                                            {
                                                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                                cb(item)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        state = tabGridState,
                        columns = GridCells.Adaptive(minSize = 104.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = 2.dp,
                            bottom = listBottomPad
                        ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(stackedEntries, key = { it.entryKey }) { entry ->
                            when (entry) {
                                is BulkStackEntry.Stacked -> BulkStackGridCard(
                                    stack = entry,
                                    onOpenDrawer = { activeDrawerFranchiseKey = entry.franchiseKey }
                                )
                                is BulkStackEntry.Single -> {
                                    val item = entry.item
                                    BulkPosterGridCard(
                                        item = item,
                                        onTap = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            if (item.isSelectable) onToggleSelect(item.id) else onOpenSwitchMatch(item)
                                        },
                                        onPreview = onPreviewItem?.takeIf { item.selectedCandidate != null }?.let { cb ->
                                            {
                                                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                                cb(item)
                                            }
                                        },
                                        onOpenDraft = { onOpenItemDraft(item) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Minimal obsidian bottom delta toast (`Fillers added · 3 series`)
        AnimatedVisibility(
            visible = !deltaToastMessage.isNullOrBlank(),
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 24.dp)
                .padding(bottom = if (hasSelected) 124.dp else 18.dp)
        ) {
            deltaToastMessage?.let { msg ->
                Surface(
                    onClick = { onDismissDeltaToast?.invoke() },
                    shape = RoundedCornerShape(999.dp),
                    color = BulkObsidianTokens.SurfaceElevated,
                    border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline),
                    shadowElevation = 6.dp,
                    modifier = Modifier.testTag("bulk_delta_toast")
                ) {
                    Text(
                        text = msg,
                        color = BulkObsidianTokens.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }

        // Floating bottom batch action bar
        AnimatedVisibility(
            visible = hasSelected,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = BulkObsidianTokens.SurfaceElevated,
                border = BorderStroke(1.dp, BulkObsidianTokens.BorderActiveSoft),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bulk_floating_batch_bar")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Selected: ${scanState.selectedCount}",
                            color = BulkObsidianTokens.TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                "watchlist" to "Plan",
                                "watching" to "Watch/Read",
                                "completed" to "Done"
                            ).forEach { (key, label) ->
                                Surface(
                                    onClick = {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                        onApplyBatchStatus(key)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = BulkObsidianTokens.SurfaceSubtle,
                                    border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairlineSubtle),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("bulk_batch_status_$key")
                                ) {
                                    Text(
                                        text = label,
                                        color = if (key == "completed") BulkObsidianTokens.StatusSage else BulkObsidianTokens.TextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    Button(
                        onClick = {
                            haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                            onCommitSelected(false)
                        },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BulkObsidianTokens.AccentIvory,
                            contentColor = BulkObsidianTokens.OnAccentInk
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("bulk_commit_selected_button")
                    ) {
                        Text(
                            text = "Add (${scanState.selectedCount})",
                            color = BulkObsidianTokens.OnAccentInk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }
    }

    if (onRequestOpenRules == null && showRulesSheet) {
        BulkContentRuleSheet(
            selectedTab = selectedTab,
            showsSubChip = showsSubChip,
            ruleState = effectiveRuleState,
            onToggleRule = { category, enabled ->
                if (onToggleContentRule != null) {
                    onToggleContentRule(selectedTab, showsSubChip, category, enabled)
                } else {
                    localRuleState = localRuleState.withToggle(category, enabled)
                }
            },
            onResetRules = {
                if (onResetContentRules != null) {
                    onResetContentRules(selectedTab, showsSubChip)
                } else {
                    localRuleState = localRuleState.resetFor(BulkContentRules.optionsFor(selectedTab, showsSubChip))
                }
            },
            onDismiss = { showRulesSheet = false }
        )
    }

    if (onRequestOpenFranchiseDrawer == null) activeDrawerFranchiseKey?.let { fKey ->
        val liveItemsForTab = remember(scanState.items, selectedTab, showsSubChip, effectiveRuleState) {
            scanState.items.filter {
                it.matchesTab(selectedTab, showsSubChip) &&
                    BulkContentRules.matchesRules(it, effectiveRuleState)
            }
        }
        val liveStack = remember(liveItemsForTab, blueprintCatalog, fKey) {
            BulkStackEngine.groupItems(liveItemsForTab, blueprintCatalog)
                .filterIsInstance<BulkStackEntry.Stacked>()
                .firstOrNull { it.franchiseKey == fKey }
        }
        if (liveStack != null) {
            BulkFranchiseDrawer(
                stack = liveStack,
                onToggleMemberSelect = onToggleSelect,
                onToggleAllEligible = {
                    if (onToggleStackSelected != null) {
                        onToggleStackSelected(liveStack.eligibleIds)
                    } else {
                        liveStack.eligibleIds.forEach(onToggleSelect)
                    }
                },
                onOpenSwitchMatch = onOpenSwitchMatch,
                onOpenItemDraft = onOpenItemDraft,
                onPreviewItem = onPreviewItem,
                onDismiss = { activeDrawerFranchiseKey = null }
            )
        } else {
            activeDrawerFranchiseKey = null
        }
    }

        if (showClearConfirm && onClearQueue != null) {
            val count = scanState.items.size
            AlertDialog(
                onDismissRequest = { showClearConfirm = false },
                shape = RoundedCornerShape(22.dp),
                containerColor = BulkObsidianTokens.SurfaceElevated,
                tonalElevation = 0.dp,
                title = {
                    Text(
                        text = "Clear Bulk Queue?",
                        color = BulkObsidianTokens.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = "Remove $count queued ${if (count == 1) "item" else "items"} from this draft? Items already saved in your Vault library will not be deleted.",
                        color = BulkObsidianTokens.TextSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp
                    )
                },
                dismissButton = {
                    Surface(
                        onClick = { showClearConfirm = false },
                        shape = RoundedCornerShape(999.dp),
                        color = BulkObsidianTokens.SurfaceSubtle,
                        border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("bulk_clear_cancel_button")
                    ) {
                        Text(
                            "Cancel",
                            color = BulkObsidianTokens.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                        )
                    }
                },
                confirmButton = {
                    Surface(
                        onClick = {
                            showClearConfirm = false
                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                            onClearQueue()
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = BulkObsidianTokens.StatusRosewoodSoft,
                        border = BorderStroke(1.dp, BulkObsidianTokens.StatusRosewood.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("bulk_clear_confirm_button")
                    ) {
                        Text(
                            "Clear Queue",
                            color = BulkObsidianTokens.StatusRosewood,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                        )
                    }
                }
            )
        }
    }

@Composable
private fun ToolbarPill(
    label: String,
    textColor: Color,
    borderColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = BulkObsidianTokens.SurfaceSubtle,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun StreamingScanStrip(
    scanState: BulkScanUiState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onAddFoundSoFar: () -> Unit,
    onAddMoreInput: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = when (scanState.phase) {
        BulkScanPhase.RATE_LIMITED -> BulkObsidianTokens.StatusRosewood
        BulkScanPhase.DONE -> BulkObsidianTokens.StatusSage
        BulkScanPhase.PAUSED -> BulkObsidianTokens.StatusLinen
        else -> BulkObsidianTokens.AccentIvory
    }
    val progress = if (scanState.totalCount > 0) {
        (scanState.scannedCount.toFloat() / scanState.totalCount.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BulkObsidianTokens.SurfaceSubtle,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (scanState.phase) {
                        BulkScanPhase.RATE_LIMITED -> "Cooldown ${scanState.cooldownRemainingSec}s · ${scanState.scannedCount}/${scanState.totalCount}"
                        BulkScanPhase.SCANNING -> "Scanning ${scanState.scannedCount}/${scanState.totalCount} · Found ${scanState.autoMatchedCount}"
                        BulkScanPhase.PAUSED -> "Paused ${scanState.scannedCount}/${scanState.totalCount} · Found ${scanState.autoMatchedCount}"
                        else -> "${scanState.items.size} items · ${scanState.autoMatchedCount} matched"
                    },
                    color = BulkObsidianTokens.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (scanState.isActiveOrPaused && scanState.etaLabel.isNotBlank()) {
                    SmartDraftStatusChip(label = scanState.etaLabel, tone = accent)
                }
            }

            if (scanState.isActiveOrPaused) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = accent,
                    trackColor = BulkObsidianTokens.BorderHairlineSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (scanState.isActiveOrPaused) {
                    if (scanState.phase == BulkScanPhase.PAUSED) {
                        CompactStripAction("Resume", Icons.Rounded.PlayArrow, BulkObsidianTokens.AccentIvory, onResume)
                    } else {
                        CompactStripAction("Pause", Icons.Rounded.Pause, BulkObsidianTokens.TextPrimary, onPause)
                    }
                    CompactStripAction("Stop", Icons.Rounded.Stop, BulkObsidianTokens.StatusRosewood, onStop)
                } else {
                    CompactStripAction("Add More", Icons.Rounded.Add, BulkObsidianTokens.AccentIvory, onAddMoreInput)
                }
                Spacer(Modifier.weight(1f))
                if (scanState.verifiedSelectableCount > 0 && scanState.isActiveOrPaused) {
                    Surface(
                        onClick = onAddFoundSoFar,
                        shape = RoundedCornerShape(999.dp),
                        color = BulkObsidianTokens.StatusSageSoft,
                        border = BorderStroke(1.dp, BulkObsidianTokens.StatusSage.copy(alpha = 0.42f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("bulk_add_found_so_far")
                    ) {
                        Text(
                            text = "Add Found (${scanState.verifiedSelectableCount})",
                            color = BulkObsidianTokens.StatusSage,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactStripAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = BulkObsidianTokens.SurfaceElevated,
        border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairlineSubtle),
        modifier = Modifier.minimumInteractiveComponentSize()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(14.dp))
            Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun BulkCompactRow(
    item: BulkScannedItem,
    onToggleSelect: () -> Unit,
    onOpenSwitch: () -> Unit,
    onOpenDraft: () -> Unit,
    onPreview: (() -> Unit)? = null
) {
    val summary = item.selectedCandidate?.summary
    val draft = remember(item) { item.toSmartDraftState() }
    val isAlready = item.bucket == BulkMatchBucket.ALREADY_ADDED
    val isCheck = item.bucket == BulkMatchBucket.NEEDS_CHECK ||
        item.bucket == BulkMatchBucket.NOT_FOUND ||
        item.bucket == BulkMatchBucket.FAILED
    val (relLabel, _) = releaseChipTone(
        airingStatus = summary?.airingStatus.orEmpty(),
        isOngoing = draft.isOngoing,
        isUnreleased = draft.effectiveIsUnreleased
    )
    val relTone = when {
        draft.effectiveIsUnreleased -> BulkObsidianTokens.StatusSlate
        relLabel.equals("Finished", true) || relLabel.equals("Completed", true) -> BulkObsidianTokens.StatusSage
        else -> BulkObsidianTokens.StatusLinen
    }
    val statusText = when {
        isAlready -> "In Vault"
        draft.effectiveIsUnreleased -> "Plan (Locked)"
        draft.isCaughtUp -> "${draft.activeLabel} · Caught Up"
        draft.status == "completed" -> "Completed"
        draft.status == "watching" && draft.progress > 0 ->
            if (draft.isReading) "Ch ${draft.progress}" else if (draft.isMovie) "${draft.progress}m" else "Ep ${draft.progress}"
        draft.status == "watching" -> draft.activeLabel
        else -> "Plan"
    }
    val statusTone = when {
        isAlready -> BulkObsidianTokens.AccentIvory
        draft.effectiveIsUnreleased -> BulkObsidianTokens.StatusSlate
        draft.status == "completed" -> BulkObsidianTokens.StatusSage
        draft.isCaughtUp -> BulkObsidianTokens.AccentIvory
        draft.status == "watching" -> BulkObsidianTokens.StatusLinen
        else -> BulkObsidianTokens.TextSecondary
    }

    Surface(
        onClick = { if (item.selectedCandidate != null && !isAlready) onOpenDraft() else onOpenSwitch() },
        shape = RoundedCornerShape(14.dp),
        color = BulkObsidianTokens.SurfaceElevated,
        border = BorderStroke(
            1.dp,
            when {
                item.selected && item.isSelectable -> BulkObsidianTokens.BorderActive
                isCheck -> BulkObsidianTokens.StatusRosewood.copy(alpha = 0.38f)
                else -> BulkObsidianTokens.BorderHairline
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isAlready) 0.56f else 1f)
            .testTag("bulk_row_${item.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (item.selected && item.isSelectable) BulkObsidianTokens.AccentIvory else Color.Transparent)
                    .border(
                        1.5.dp,
                        when {
                            !item.isSelectable -> BulkObsidianTokens.TextMuted.copy(alpha = 0.45f)
                            item.selected -> BulkObsidianTokens.AccentIvory
                            else -> BulkObsidianTokens.TextSecondary.copy(alpha = 0.55f)
                        },
                        CircleShape
                    )
                    .clickable(enabled = item.isSelectable, onClick = onToggleSelect),
                contentAlignment = Alignment.Center
            ) {
                if (item.selected && item.isSelectable) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = BulkObsidianTokens.OnAccentInk,
                        modifier = Modifier.size(14.dp)
                    )
                } else if (isAlready) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = "Already in Vault",
                        tint = BulkObsidianTokens.TextMuted,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = summary != null && onPreview != null) {
                        onPreview?.invoke()
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.width(42.dp)) {
                    NovaPosterImage(
                        title = summary?.title ?: item.cleanTitle,
                        posterUrlOrPath = summary?.posterUrl,
                        accentHexA = summary?.accentHex,
                        accentHexB = null,
                        shape = RoundedCornerShape(8.dp),
                        targetWidthPx = 140,
                        targetHeightPx = 210,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = summary?.title ?: item.cleanTitle,
                        color = BulkObsidianTokens.TextPrimary,
                        fontSize = 13.sp,
                        lineHeight = 16.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val seasonPartLabel = when {
                        BulkBatchLogic.isSeasonBadge(item.hintBadge) -> item.hintBadge
                        (item.selectedSeasons.firstOrNull() ?: 1) > 1 -> "S${item.selectedSeasons.first()}"
                        else -> null
                    }
                    val metaLine = listOfNotNull(
                        item.mediaKind.label,
                        item.selectedCandidate?.year?.takeIf { it.isNotBlank() },
                        seasonPartLabel
                    ).joinToString(" · ")
                    Text(
                        text = metaLine,
                        color = BulkObsidianTokens.TextMuted,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        SmartDraftStatusChip(label = statusText, tone = statusTone)
                        if (relLabel.isNotBlank() && !isAlready) {
                            SmartDraftStatusChip(label = relLabel, tone = relTone)
                        } else if (isCheck) {
                            SmartDraftStatusChip(label = item.bucket.label, tone = BulkObsidianTokens.StatusRosewood)
                        }
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (item.candidates.size > 1) {
                    Surface(
                        onClick = onOpenSwitch,
                        shape = RoundedCornerShape(999.dp),
                        color = BulkObsidianTokens.SurfaceSubtle,
                        border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                Icons.Rounded.SwapHoriz,
                                contentDescription = "Switch match",
                                tint = BulkObsidianTokens.AccentIvory,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "${item.candidates.size}",
                                color = BulkObsidianTokens.TextPrimary,
                                fontSize = 10.5.sp,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
                if (item.selectedCandidate != null && !isAlready) {
                    IconButton(onClick = onOpenDraft) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = "Edit draft item",
                            tint = BulkObsidianTokens.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BulkPosterGridCard(
    item: BulkScannedItem,
    onTap: () -> Unit,
    onPreview: (() -> Unit)? = null,
    onOpenDraft: () -> Unit
) {
    val summary = item.selectedCandidate?.summary
    val isAlready = item.bucket == BulkMatchBucket.ALREADY_ADDED
    val selectedBorder = when {
        item.selected && item.isSelectable -> BulkObsidianTokens.AccentIvory
        item.bucket == BulkMatchBucket.NEEDS_CHECK -> BulkObsidianTokens.StatusRosewood.copy(alpha = 0.5f)
        else -> BulkObsidianTokens.BorderHairlineSubtle
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BulkObsidianTokens.SurfaceSubtle,
        border = BorderStroke(if (item.selected && item.isSelectable) 1.5.dp else 1.dp, selectedBorder),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isAlready) 0.52f else 1f)
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onTap,
                onLongClick = onPreview
            )
            .testTag("bulk_grid_${item.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
            ) {
                NovaPosterImage(
                    title = summary?.title ?: item.cleanTitle,
                    posterUrlOrPath = summary?.posterUrl,
                    accentHexA = summary?.accentHex,
                    accentHexB = null,
                    shape = RoundedCornerShape(topStart = 13.dp, topEnd = 13.dp),
                    targetWidthPx = 220,
                    targetHeightPx = 330,
                    modifier = Modifier.fillMaxSize()
                )
                if (item.selected && item.isSelectable) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(BulkObsidianTokens.AccentIvory),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = BulkObsidianTokens.OnAccentInk,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                } else if (isAlready) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = BulkObsidianTokens.Scrim,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    ) {
                        Text(
                            "In Vault",
                            color = BulkObsidianTokens.AccentIvory,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = item.selectedCandidate != null && !isAlready, onClick = onOpenDraft)
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = summary?.title ?: item.cleanTitle,
                    color = BulkObsidianTokens.TextPrimary,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.mediaKind.label,
                    color = BulkObsidianTokens.TextMuted,
                    fontSize = 9.5.sp,
                    maxLines = 1
                )
            }
        }
    }
}
