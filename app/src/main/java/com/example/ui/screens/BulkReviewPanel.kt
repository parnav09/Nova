package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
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
import com.example.ui.design.NovaMotion
import com.example.ui.design.rememberNovaReducedMotion
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.BulkCommitBanner
import com.example.domain.BulkMatchBucket
import com.example.domain.BulkReviewTab
import com.example.domain.BulkScanPhase
import com.example.domain.BulkScanUiState
import com.example.domain.BulkScannedItem
import com.example.ui.components.SmartDraftMediaKind
import com.example.ui.components.SmartDraftStatusChip
import com.example.ui.components.releaseChipTone
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldSoft
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.DroppedSoftRed
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OnHoldAmber
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextMeta
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold

private enum class BulkViewMode { COMPACT_LIST, POSTER_GRID }

/**
 * Full Phase 3 Bulk Review UI optimized for 100–300+ items with zero nested vertical scrolling.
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
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val reducedMotion = rememberNovaReducedMotion()

    var selectedTab by remember { mutableStateOf(BulkReviewTab.ALL) }
    var viewMode by remember { mutableStateOf(BulkViewMode.COMPACT_LIST) }
    var showClearConfirm by remember { mutableStateOf(false) }
    val listStatesByTab = remember { mutableMapOf<BulkReviewTab, LazyListState>() }
    val gridStatesByTab = remember { mutableMapOf<BulkReviewTab, LazyGridState>() }

    val tabCounts = remember(scanState.items) {
        BulkReviewTab.entries.associateWith { tab ->
            scanState.items.count { it.matchesTab(tab) }
        }
    }
    val hasSelected = scanState.selectedCount > 0
    val listBottomPad = if (hasSelected) 118.dp else 20.dp

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Undo / Summary Banner
            AnimatedVisibility(visible = commitBanner != null) {
                commitBanner?.let { banner ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (banner.isUndone) OnyxRaised else CompletedMint.copy(alpha = 0.14f),
                        border = BorderStroke(
                            1.dp,
                            if (banner.isUndone) WatchlistGold.copy(alpha = 0.45f) else CompletedMint.copy(alpha = 0.45f)
                        ),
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
                                color = if (banner.isUndone) WatchlistGold else CompletedMint,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                onClick = {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    if (banner.isUndone) onRedoCommit() else onUndoCommit()
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = Onyx,
                                border = BorderStroke(1.dp, GlassBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("bulk_banner_undo_button")
                            ) {
                                Text(
                                    text = if (banner.isUndone) "Restore" else "Undo",
                                    color = ChampagneGold,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                            IconButton(onClick = onDismissBanner) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = TextTertiary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            // Streaming Scan Strip + Early "Add Found So Far"
            StreamingScanStrip(
                scanState = scanState,
                onPause = onPauseScan,
                onResume = onResumeScan,
                onStop = onStopScan,
                onAddFoundSoFar = { onCommitSelected(true) },
                onAddMoreInput = onAddMoreInput,
                modifier = Modifier.padding(horizontal = 20.dp)
            )

            // Calm inline notice when post-expansion 400-entry cap or queue status applies
            AnimatedVisibility(visible = !scanState.statusMessage.isNullOrBlank() && scanState.cappedOutCount > 0) {
                scanState.statusMessage?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = WatchlistGold.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, WatchlistGold.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .testTag("bulk_cap_notice")
                    ) {
                        Text(
                            text = msg,
                            color = WatchlistGold,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            // Category Filter Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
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
                        color = if (selected) ChampagneGoldSoft else OnyxRaised,
                        border = BorderStroke(
                            1.dp,
                            when {
                                selected -> ChampagneGold.copy(alpha = 0.65f)
                                tab == BulkReviewTab.NEEDS_CHECK && count > 0 -> WatchlistGold.copy(alpha = 0.35f)
                                else -> GlassBorder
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
                                    selected -> ChampagneGold
                                    tab == BulkReviewTab.NEEDS_CHECK && count > 0 -> WatchlistGold
                                    else -> TextSecondary
                                },
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                            Text(
                                text = count.toString(),
                                color = if (selected) ChampagneGold.copy(alpha = 0.85f) else TextTertiary,
                                fontSize = 11.sp,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            }

            // Selection helpers + Clear pill + Compact List / Poster Grid toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            onSelectAllInTab(selectedTab)
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = OnyxRaised,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("bulk_select_all_tab")
                    ) {
                        Text(
                            text = "Select All",
                            color = TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                    Surface(
                        onClick = {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            onSelectVerifiedOnly(selectedTab)
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = OnyxRaised,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("bulk_select_verified_only")
                    ) {
                        Text(
                            text = "Verified Only",
                            color = CompletedMint,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                    if (onClearQueue != null && scanState.items.isNotEmpty()) {
                        Surface(
                            onClick = {
                                haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                showClearConfirm = true
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = OnyxRaised,
                            border = BorderStroke(1.dp, DroppedSoftRed.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("bulk_clear_queue_button")
                        ) {
                            Text(
                                text = "Clear",
                                color = DroppedSoftRed,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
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
                            tint = if (viewMode == BulkViewMode.COMPACT_LIST) ChampagneGold else TextTertiary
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
                            tint = if (viewMode == BulkViewMode.POSTER_GRID) ChampagneGold else TextTertiary
                        )
                    }
                }
            }

            // Main scrollable items region with clipped 18% directional slides & per-tab scroll preservation
            AnimatedContent(
                targetState = selectedTab to viewMode,
                transitionSpec = {
                    val (fromTab, fromMode) = initialState
                    val (toTab, toMode) = targetState
                    val dir = when {
                        fromTab != toTab -> if (toTab.ordinal >= fromTab.ordinal) 1 else -1
                        else -> if (toMode.ordinal >= fromMode.ordinal) 1 else -1
                    }
                    NovaMotion.tabSlideTransition(direction = dir, reducedMotion = reducedMotion)
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
                label = "bulk_review_tab_content"
            ) { (tab, mode) ->
                val tabItems = remember(scanState.items, tab) {
                    scanState.items.filter { it.matchesTab(tab) }
                }
                val tabListState = remember(tab) { listStatesByTab.getOrPut(tab) { LazyListState() } }
                val tabGridState = remember(tab) { gridStatesByTab.getOrPut(tab) { LazyGridState() } }

                if (tabItems.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (scanState.isActiveOrPaused) {
                                "Matching titles… items will stream in here."
                            } else {
                                "No titles in ${tab.label}."
                            },
                            color = TextTertiary,
                            fontSize = 13.sp
                        )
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
                        items(tabItems, key = { it.id }) { item ->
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
                        items(tabItems, key = { it.id }) { item ->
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
                color = Color(0xF5121216),
                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.42f)),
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
                            color = PureWhite,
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
                                    color = OnyxRaised,
                                    border = BorderStroke(1.dp, GlassBorder),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("bulk_batch_status_$key")
                                ) {
                                    Text(
                                        text = label,
                                        color = if (key == "completed") CompletedMint else TextPrimary,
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
                            containerColor = ChampagneGold,
                            contentColor = VoidBlack
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("bulk_commit_selected_button")
                    ) {
                        Text(
                            text = "Add (${scanState.selectedCount})",
                            color = VoidBlack,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }
    }

    if (showClearConfirm && onClearQueue != null) {
        val count = scanState.items.size
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = OnyxRaised,
            title = {
                Text(
                    text = "Clear Bulk Queue?",
                    color = PureWhite,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Remove $count queued ${if (count == 1) "item" else "items"} from this draft? Items already saved in your Vault library will not be deleted.",
                    color = TextSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirm = false },
                    modifier = Modifier.testTag("bulk_clear_cancel_button")
                ) {
                    Text("Cancel", color = TextSecondary, fontWeight = FontWeight.Medium)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                        onClearQueue()
                    },
                    modifier = Modifier.testTag("bulk_clear_confirm_button")
                ) {
                    Text("Clear Queue", color = DroppedSoftRed, fontWeight = FontWeight.Bold)
                }
            }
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
        BulkScanPhase.RATE_LIMITED -> OnHoldAmber
        BulkScanPhase.DONE -> CompletedMint
        BulkScanPhase.PAUSED -> WatchlistGold
        else -> ChampagneGold
    }
    val progress = if (scanState.totalCount > 0) {
        (scanState.scannedCount.toFloat() / scanState.totalCount.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = OnyxRaised,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.34f)),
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
                    color = PureWhite,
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
                    trackColor = Color(0x22FFFFFF),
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
                        CompactStripAction("Resume", Icons.Rounded.PlayArrow, ChampagneGold, onResume)
                    } else {
                        CompactStripAction("Pause", Icons.Rounded.Pause, TextPrimary, onPause)
                    }
                    CompactStripAction("Stop", Icons.Rounded.Stop, DroppedSoftRed, onStop)
                } else {
                    CompactStripAction("Add More", Icons.Rounded.Add, ChampagneGold, onAddMoreInput)
                }
                Spacer(Modifier.weight(1f))
                if (scanState.verifiedSelectableCount > 0 && scanState.isActiveOrPaused) {
                    Surface(
                        onClick = onAddFoundSoFar,
                        shape = RoundedCornerShape(999.dp),
                        color = CompletedMint.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, CompletedMint.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("bulk_add_found_so_far")
                    ) {
                        Text(
                            text = "Add Found (${scanState.verifiedSelectableCount})",
                            color = CompletedMint,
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
        color = Onyx,
        border = BorderStroke(1.dp, GlassBorder),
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
private fun BulkCompactRow(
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
    val (relLabel, relTone) = releaseChipTone(
        airingStatus = summary?.airingStatus.orEmpty(),
        isOngoing = draft.isOngoing,
        isUnreleased = draft.effectiveIsUnreleased
    )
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
        isAlready -> ChampagneGold
        draft.effectiveIsUnreleased -> WatchlistGold
        draft.status == "completed" -> CompletedMint
        draft.isCaughtUp -> ChampagneGold
        draft.status == "watching" -> TextPrimary
        else -> TextSecondary
    }

    Surface(
        onClick = { if (item.selectedCandidate != null && !isAlready) onOpenDraft() else onOpenSwitch() },
        shape = RoundedCornerShape(14.dp),
        color = OnyxRaised,
        border = BorderStroke(
            1.dp,
            when {
                item.selected && item.isSelectable -> ChampagneGold.copy(alpha = 0.62f)
                isCheck -> WatchlistGold.copy(alpha = 0.35f)
                else -> GlassBorder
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
            // Checkbox (>= 48.dp touch target)
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (item.selected && item.isSelectable) ChampagneGold else Color.Transparent)
                    .border(
                        1.5.dp,
                        when {
                            !item.isSelectable -> TextTertiary.copy(alpha = 0.4f)
                            item.selected -> ChampagneGold
                            else -> TextSecondary.copy(alpha = 0.6f)
                        },
                        CircleShape
                    )
                    .clickable(enabled = item.isSelectable, onClick = onToggleSelect),
                contentAlignment = Alignment.Center
            ) {
                if (item.selected && item.isSelectable) {
                    Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = VoidBlack, modifier = Modifier.size(14.dp))
                } else if (isAlready) {
                    Icon(Icons.Rounded.Lock, contentDescription = "Already in Vault", tint = TextTertiary, modifier = Modifier.size(12.dp))
                }
            }

            // Poster + Title zone opens read-only DetailsScreen preview when candidate exists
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
                        color = PureWhite,
                        fontSize = 13.sp,
                        lineHeight = 16.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaLine = listOfNotNull(
                        item.mediaKind.label,
                        item.selectedCandidate?.year?.takeIf { it.isNotBlank() },
                        item.selectedSeasons.firstOrNull()?.takeIf { it > 1 || item.hintBadge?.contains("S") == true }
                            ?.let { "S$it" }
                    ).joinToString(" · ")
                    Text(
                        text = metaLine,
                        color = TextMeta,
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
                            SmartDraftStatusChip(label = item.bucket.label, tone = WatchlistGold)
                        }
                    }
                }
            }

            // Switch · N / Edit controls
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (item.candidates.size > 1) {
                    Surface(
                        onClick = onOpenSwitch,
                        shape = RoundedCornerShape(999.dp),
                        color = Onyx,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = "Switch match", tint = ChampagneGold, modifier = Modifier.size(12.dp))
                            Text(
                                text = "${item.candidates.size}",
                                color = TextPrimary,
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
                            tint = TextSecondary,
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
private fun BulkPosterGridCard(
    item: BulkScannedItem,
    onTap: () -> Unit,
    onPreview: (() -> Unit)? = null,
    onOpenDraft: () -> Unit
) {
    val summary = item.selectedCandidate?.summary
    val isAlready = item.bucket == BulkMatchBucket.ALREADY_ADDED
    val selectedBorder = when {
        item.selected && item.isSelectable -> ChampagneGold
        item.bucket == BulkMatchBucket.NEEDS_CHECK -> WatchlistGold.copy(alpha = 0.55f)
        else -> GlassBorder
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = OnyxRaised,
        border = BorderStroke(if (item.selected && item.isSelectable) 2.dp else 1.dp, selectedBorder),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isAlready) 0.5f else 1f)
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
                            .background(ChampagneGold),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = VoidBlack, modifier = Modifier.size(14.dp))
                    }
                } else if (isAlready) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xCC0A0A0E),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    ) {
                        Text(
                            "In Vault",
                            color = ChampagneGold,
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
                    color = TextPrimary,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.mediaKind.label,
                    color = TextTertiary,
                    fontSize = 9.5.sp,
                    maxLines = 1
                )
            }
        }
    }
}
