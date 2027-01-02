package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ItemTagEntity
import com.example.data.local.VaultWorkView
import com.example.data.local.TagEntity
import com.example.domain.CanonMode
import com.example.domain.EmblemKind
import com.example.domain.EnrichedTimelineHub
import com.example.domain.NovaTextUtils
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryTimelineEngine
import com.example.domain.StoryTimelineNode
import com.example.domain.TimelineOrderMode
import com.example.domain.TimelineStatusTab
import com.example.ui.components.StoryTimelineRail
import com.example.ui.components.TagsHubSection
import com.example.ui.components.TimelineStepFilter
import com.example.ui.design.ChameleonColor
import com.example.ui.design.FranchiseLogoBadge
import com.example.ui.design.NovaEmblemBadge
import com.example.ui.design.NovaTabEase
import com.example.ui.design.NovaTabEnterMs
import com.example.ui.design.NovaTabExitMs
import androidx.compose.ui.draw.clipToBounds
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.AlertDotRed
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold
import kotlinx.coroutines.launch

private val HubSurface = Color(0xFF0F1016)
private val HubBorder = Color(0x18FFFFFF)
private val ChipSurface = Color(0xFF13151E)
private val ChipBorder = Color(0x1CFFFFFF)
private val MenuSurface = Color(0xFF141620)
private val DividerHairline = Color(0x18FFFFFF)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimelinesTagsScreen(
    allItems: List<VaultWorkView>,
    tags: List<TagEntity>,
    itemTags: List<ItemTagEntity>,
    blueprintCatalog: StoryBlueprintCatalog = StoryBlueprintCatalog(),
    orderMode: TimelineOrderMode = TimelineOrderMode.MY_ORDER,
    onOrderModeChange: (TimelineOrderMode) -> Unit = {},
    pendingFocusFranchiseKey: String? = null,
    onConsumePendingFocus: () -> Unit = {},
    globalSkipFiller: Boolean = true,
    perFranchiseSkipFiller: Map<String, Boolean> = emptyMap(),
    perFranchiseContentFilters: Map<String, com.example.domain.TimelineContentFilter> = emptyMap(),
    onSetContentFilter: (String, com.example.domain.TimelineContentCategory, Boolean) -> Unit = { _, _, _ -> },
    onResetContentFilter: (String) -> Unit = {},
    onOpenDetails: (String) -> Unit,
    onOpenTimelineNode: (StoryTimelineNode) -> Unit = {},
    onMarkTimelineNodeWatched: (StoryTimelineNode) -> Unit = {},
    onAddTimelineNodeToVault: (StoryTimelineNode) -> Unit = onMarkTimelineNodeWatched,
    onMarkTimelineNodeComplete: (StoryTimelineNode) -> Unit = onMarkTimelineNodeWatched,
    onJumpToTimelineEpisode: (String, Int) -> Unit = { _, _ -> },
    onOpenSuperTag: (String) -> Unit,
    onOpenTimelineByKey: (String) -> Unit = {},
    franchiseLogos: Map<String, String> = emptyMap(),
    precomputedTagsModel: com.example.domain.TagsScreenModel? = null,
    precomputedTimelineHubs: List<EnrichedTimelineHub>? = null,
    userCreatedTagNamesLower: Set<String> = emptySet(),
    onRenameTag: (String, String) -> Unit = { _, _ -> },
    onMergeTag: (String, String, String) -> Unit = { _, _, _ -> },
    onDeleteTag: (String, String) -> Unit = { _, _ -> },
    remindedKeys: Set<String> = emptySet(),
    onToggleRemindMe: ((StoryTimelineNode) -> Unit)? = null,
    resolvedTimelinePosters: Map<String, String> = emptyMap(),
    onRequestPosterHydration: ((List<StoryTimelineNode>) -> Unit)? = null,
    inFlightTimelineKeys: Set<String> = emptySet(),
    enrichmentState: com.example.domain.TimelineEnrichmentState = com.example.domain.TimelineEnrichmentState(),
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    var mode by remember { mutableStateOf("timeline") } // "timeline" or "tags"
    var statusTab by remember { mutableStateOf(TimelineStatusTab.WATCHING) }
    var selectedFranchiseKey by remember { mutableStateOf<String?>(null) } // null = All hubs
    var orderMenuExpanded by remember { mutableStateOf(false) }
    val expandedDurationKeys = remember { mutableStateMapOf<String, Boolean>() }
    val stepFilters = remember { mutableStateMapOf<String, TimelineStepFilter>() }

    // Unified Story Timeline hubs (includes completed/on-hold so prequels & watched movies stay anchored)
    val timelineHubs = precomputedTimelineHubs ?: remember(allItems, blueprintCatalog, orderMode, globalSkipFiller, perFranchiseSkipFiller, perFranchiseContentFilters) {
        StoryTimelineEngine.groupVaultItemsForTimelines(
            allItems = allItems,
            catalog = blueprintCatalog,
            orderMode = orderMode,
            globalSkipFiller = globalSkipFiller,
            perFranchiseSkipFiller = perFranchiseSkipFiller,
            perFranchiseContentFilters = perFranchiseContentFilters
        )
    }

    val watchingHubsCount = remember(timelineHubs) { timelineHubs.count { !it.isCompletedTimeline } }
    val completedHubsCount = remember(timelineHubs) { timelineHubs.count { it.isCompletedTimeline } }
    val effectiveStatusTab = remember(statusTab, timelineHubs.size, watchingHubsCount, completedHubsCount) {
        when {
            timelineHubs.isEmpty() -> statusTab
            statusTab == TimelineStatusTab.WATCHING && watchingHubsCount == 0 -> TimelineStatusTab.ALL
            else -> statusTab
        }
    }

    val statusFilteredHubs = remember(timelineHubs, effectiveStatusTab) {
        when (effectiveStatusTab) {
            TimelineStatusTab.WATCHING -> timelineHubs.filter { !it.isCompletedTimeline }
            TimelineStatusTab.COMPLETED -> timelineHubs.filter { it.isCompletedTimeline }
            TimelineStatusTab.ALL -> timelineHubs
        }
    }

    // Per-hub expand/collapse state: strictly collapsed by default until user taps or opens a focused hub
    val expandedOverrides = remember { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(pendingFocusFranchiseKey) {
        if (!pendingFocusFranchiseKey.isNullOrBlank()) {
            mode = "timeline"
            statusTab = TimelineStatusTab.ALL
            selectedFranchiseKey = null
            onOrderModeChange(TimelineOrderMode.MY_ORDER)
            expandedOverrides[pendingFocusFranchiseKey] = true
            onConsumePendingFocus()
        }
    }
    fun isGroupExpanded(hub: EnrichedTimelineHub, index: Int): Boolean {
        if (selectedFranchiseKey != null) return true
        return expandedOverrides[hub.franchiseKey] ?: false
    }

    val visibleHubs = remember(statusFilteredHubs, selectedFranchiseKey) {
        if (selectedFranchiseKey == null) statusFilteredHubs
        else statusFilteredHubs.filter { it.franchiseKey == selectedFranchiseKey }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBlack)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        // Compact header row with integrated Expand/Collapse-All button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Timelines & Tags",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = PureWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (mode == "timeline" && statusFilteredHubs.size >= 2 && selectedFranchiseKey == null) {
                val allExpanded = statusFilteredHubs.indices.all { idx -> isGroupExpanded(statusFilteredHubs[idx], idx) }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            val target = !allExpanded
                            statusFilteredHubs.forEach { expandedOverrides[it.franchiseKey] = target }
                        }
                        .drawBehind {
                            val vis = 32.dp.toPx()
                            val left = (size.width - vis) / 2f
                            val top = (size.height - vis) / 2f
                            val radius = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                            drawRoundRect(
                                color = ChipSurface,
                                topLeft = Offset(left, top),
                                size = Size(vis, vis),
                                cornerRadius = radius
                            )
                            drawRoundRect(
                                color = Color(0x22FFFFFF),
                                topLeft = Offset(left, top),
                                size = Size(vis, vis),
                                cornerRadius = radius,
                                style = Stroke(width = 0.75.dp.toPx())
                            )
                        }
                        .testTag("timeline_expand_toggle"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (allExpanded) Icons.Rounded.UnfoldLess else Icons.Rounded.UnfoldMore,
                        contentDescription = if (allExpanded) "Collapse all timelines" else "Expand all timelines",
                        tint = TextSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        // Slim obsidian underline tab strip: Timeline | Tags
        UnderlineModeTabs(
            selectedMode = mode,
            onSelectMode = { target ->
                if (mode != target) {
                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    mode = target
                }
            }
        )

        Spacer(Modifier.height(6.dp))

        val filterAlpha = remember { Animatable(1f) }
        val filterLiftPx = remember { Animatable(0f) }
        LaunchedEffect(orderMode, selectedFranchiseKey) {
            filterAlpha.snapTo(0.28f)
            filterLiftPx.snapTo(12f)
            launch { filterAlpha.animateTo(1f, tween(NovaTabEnterMs, easing = NovaTabEase)) }
            launch { filterLiftPx.animateTo(0f, tween(NovaTabEnterMs, easing = NovaTabEase)) }
        }

        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                fadeIn(tween(NovaTabEnterMs, easing = NovaTabEase)) togetherWith
                    fadeOut(tween(NovaTabExitMs))
            },
            modifier = Modifier
                .weight(1f)
                .clipToBounds(),
            label = "timelines_mode_content"
        ) { currentMode ->
            Column(modifier = Modifier.fillMaxSize()) {
                if (currentMode == "timeline") {
                    // Single combined compact row: Status tabs (left) + Order dropdown (right)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val statusOptions = listOf(
                            Triple(TimelineStatusTab.WATCHING, "Watching", watchingHubsCount),
                            Triple(TimelineStatusTab.COMPLETED, "Completed", completedHubsCount),
                            Triple(TimelineStatusTab.ALL, "All", timelineHubs.size)
                        )
                        LazyRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            items(statusOptions, key = { it.first.key }) { (tab, label, count) ->
                                val active = effectiveStatusTab == tab
                                val bg = if (active) Color(0xFF171B26) else Color.Transparent
                                val stroke = if (active) FrostCyan.copy(alpha = 0.42f) else Color(0x00FFFFFF)
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .heightIn(min = 48.dp)
                                        .clickable {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            statusTab = tab
                                            selectedFranchiseKey = null
                                        }
                                        .drawBehind {
                                            if (active) {
                                                val visH = 28.dp.toPx()
                                                val top = (size.height - visH) / 2f
                                                val cr = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                                                drawRoundRect(
                                                    color = bg,
                                                    topLeft = Offset(0f, top),
                                                    size = Size(size.width, visH),
                                                    cornerRadius = cr
                                                )
                                                drawRoundRect(
                                                    color = stroke,
                                                    topLeft = Offset(0f, top),
                                                    size = Size(size.width, visH),
                                                    cornerRadius = cr,
                                                    style = Stroke(width = 0.75.dp.toPx())
                                                )
                                            }
                                        }
                                        .padding(horizontal = 9.dp)
                                        .testTag("timeline_status_${tab.key}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            color = if (active) PureWhite else TextTertiary,
                                            fontFamily = InterFontFamily,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = "$count",
                                            color = if (active) FrostCyan else TextTertiary.copy(alpha = 0.72f),
                                            fontFamily = InterFontFamily,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        // Compact Order dropdown pill (My Order / Release Order)
                        Box {
                            val orderLabel = if (orderMode == TimelineOrderMode.MY_ORDER) "My Order" else "Release"
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                        orderMenuExpanded = true
                                    }
                                    .drawBehind {
                                        val visH = 28.dp.toPx()
                                        val top = (size.height - visH) / 2f
                                        val cr = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                                        drawRoundRect(
                                            color = ChipSurface,
                                            topLeft = Offset(0f, top),
                                            size = Size(size.width, visH),
                                            cornerRadius = cr
                                        )
                                        drawRoundRect(
                                            color = Color(0x24FFFFFF),
                                            topLeft = Offset(0f, top),
                                            size = Size(size.width, visH),
                                            cornerRadius = cr,
                                            style = Stroke(width = 0.75.dp.toPx())
                                        )
                                    }
                                    .padding(start = 10.dp, end = 6.dp)
                                    .testTag("timeline_order_anchor"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = orderLabel,
                                        color = TextSecondary,
                                        fontFamily = InterFontFamily,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDropDown,
                                        contentDescription = "Change timeline order",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            val orderMenuShape = RoundedCornerShape(14.dp)
                            DropdownMenu(
                                expanded = orderMenuExpanded,
                                onDismissRequest = { orderMenuExpanded = false },
                                containerColor = Color(0xFF101218),
                                shape = orderMenuShape,
                                tonalElevation = 0.dp,
                                shadowElevation = 12.dp,
                                border = BorderStroke(1.dp, Color(0x33C9D1DC)),
                                modifier = Modifier
                                    .widthIn(min = 160.dp)
                                    .clip(orderMenuShape)
                                    .background(Color(0xFF101218))
                            ) {
                                listOf(TimelineOrderMode.MY_ORDER, TimelineOrderMode.RELEASE_ORDER).forEach { opt ->
                                    val selected = orderMode == opt
                                    val itemTag = if (opt == TimelineOrderMode.MY_ORDER) "timeline_order_my" else "timeline_order_release"
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = opt.label,
                                                color = if (selected) FrostCyan else PureWhite,
                                                fontFamily = InterFontFamily,
                                                fontSize = 13.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                            )
                                        },
                                        trailingIcon = if (selected) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = FrostCyan,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        } else null,
                                        onClick = {
                                            orderMenuExpanded = false
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            onOrderModeChange(opt)
                                        },
                                        modifier = Modifier.testTag(itemTag)
                                    )
                                }
                            }
                        }
                    }

                    // Compact Franchise Quick-Switcher strip with right-edge gradient fade
                    if (statusFilteredHubs.size >= 2) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                contentPadding = PaddingValues(end = 28.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                item(key = "all_hubs") {
                                    val active = selectedFranchiseKey == null
                                    val totalCount = statusFilteredHubs.sumOf { it.vaultItems.size }
                                    CompactFranchiseChip(
                                        active = active,
                                        accent = FrostCyan,
                                        label = "All",
                                        count = totalCount,
                                        tag = "timeline_filter_all",
                                        onClick = {
                                            if (selectedFranchiseKey != null) haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            selectedFranchiseKey = null
                                        }
                                    )
                                }
                                items(statusFilteredHubs, key = { "pill_${it.franchiseKey}" }) { hub ->
                                    val active = selectedFranchiseKey == hub.franchiseKey
                                    val accent = ChameleonColor.parseHexOrNull(hub.accentHex) ?: FrostCyan
                                    CompactFranchiseChip(
                                        active = active,
                                        accent = accent,
                                        label = hub.franchiseName,
                                        count = hub.vaultItems.size,
                                        emblem = hub.emblem,
                                        monogram = hub.monogram,
                                        tag = "timeline_filter_${hub.franchiseKey}",
                                        onClick = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            selectedFranchiseKey = if (active) null else hub.franchiseKey
                                        }
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(26.dp)
                                    .height(40.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(Color.Transparent, VoidBlack)
                                        )
                                    )
                            )
                        }
                    }

                    if (enrichmentState.isRunning) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = HubSurface,
                            border = BorderStroke(0.75.dp, HubBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .testTag("timeline_enrichment_status_strip")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = enrichmentState.label,
                                    color = TextSecondary,
                                    fontFamily = InterFontFamily,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (enrichmentState.activeTitle.isNotBlank()) {
                                    Text(
                                        text = enrichmentState.activeTitle,
                                        color = TextTertiary,
                                        fontFamily = InterFontFamily,
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = 10.dp).widthIn(max = 140.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    if (visibleHubs.isEmpty()) {
                        val (emptyTitle, emptySub) = when {
                            timelineHubs.isEmpty() -> "No active timelines yet" to "Add any anime, movie, or series to build its in-universe watch order with breakpoints."
                            effectiveStatusTab == TimelineStatusTab.COMPLETED -> "No completed timelines yet" to "Finish every released step in a franchise to move it here automatically."
                            effectiveStatusTab == TimelineStatusTab.WATCHING -> "All caught up" to "Every saved timeline is completed. Future seasons show an Upcoming badge."
                            else -> "No matching timelines" to "Try switching tabs to view all your tracked universes."
                        }
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = FrostCyan.copy(alpha = 0.55f), modifier = Modifier.size(40.dp))
                            Spacer(Modifier.height(10.dp))
                            Text(
                                emptyTitle,
                                fontFamily = OutfitFontFamily,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = PureWhite,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                emptySub,
                                color = TextSecondary,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.graphicsLayer {
                                alpha = filterAlpha.value
                                translationY = filterLiftPx.value
                            },
                            contentPadding = PaddingValues(bottom = 124.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(visibleHubs.size, key = { visibleHubs[it].franchiseKey }) { idx ->
                                val hub = visibleHubs[idx]
                                val expanded = isGroupExpanded(hub, idx)
                                val accent = ChameleonColor.parseHexOrNull(hub.accentHex) ?: FrostCyan
                                val upNextTitle = hub.timeline.upNextNodeIndex?.let { i -> hub.timeline.nodes.getOrNull(i)?.title }
                                val pct = (hub.releasedProgressFraction * 100f).toInt()
                                val showExact = expandedDurationKeys[hub.franchiseKey] == true
                                val currentStepFilter = stepFilters[hub.franchiseKey] ?: TimelineStepFilter.ALL
                                val subtitleLabel = when {
                                    hub.hasDropToday -> "Airing today"
                                    hub.nextAiringAt != null -> NovaTextUtils.formatRelativeCountdown(hub.nextAiringAt)
                                    hub.isCompletedTimeline -> "Completed"
                                    !upNextTitle.isNullOrBlank() && pct > 0 -> "$pct% · Next: $upNextTitle"
                                    !upNextTitle.isNullOrBlank() -> "Next: $upNextTitle"
                                    hub.watchingCount > 0 -> "${hub.watchingCount} watching"
                                    else -> "${hub.plannedCount} planned"
                                }
                                val cardBorder = when {
                                    hub.hasDropToday -> AlertDotRed.copy(alpha = 0.42f)
                                    expanded -> accent.copy(alpha = 0.24f)
                                    else -> HubBorder
                                }

                                Column(modifier = Modifier.fillMaxWidth()) {
                                    // Sleek Obsidian Franchise Hub Header Card
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = HubSurface,
                                        border = BorderStroke(0.75.dp, cardBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                if (selectedFranchiseKey == null) {
                                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                    expandedOverrides[hub.franchiseKey] = !expanded
                                                }
                                            }
                                            .testTag("timeline_hub_${hub.franchiseKey}")
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                val hubLogo = hub.logoUrl
                                                    ?: franchiseLogos[hub.franchiseKey.lowercase()]
                                                    ?: franchiseLogos[hub.franchiseName.lowercase()]
                                                FranchiseLogoBadge(
                                                    franchiseName = hub.franchiseName,
                                                    logoUrl = hubLogo,
                                                    emblem = hub.emblem,
                                                    monogram = hub.monogram,
                                                    accentColor = accent,
                                                    height = 32.dp
                                                )
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            text = hub.franchiseName,
                                                            color = PureWhite,
                                                            fontFamily = OutfitFontFamily,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 15.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false)
                                                        )
                                                        if (hub.timeline.isCuratedBlueprint && orderMode == TimelineOrderMode.MY_ORDER) {
                                                            Surface(
                                                                shape = RoundedCornerShape(5.dp),
                                                                color = FrostCyan.copy(alpha = 0.10f),
                                                                border = BorderStroke(0.5.dp, FrostCyan.copy(alpha = 0.30f))
                                                            ) {
                                                                Text(
                                                                    text = "STORY",
                                                                    color = FrostCyan,
                                                                    fontSize = 7.5.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    letterSpacing = 0.6.sp,
                                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.5.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                    ) {
                                                        Text(
                                                            text = "${hub.timeline.nodes.size} ${if (hub.timeline.nodes.size == 1) "step" else "steps"}",
                                                            color = TextSecondary,
                                                            fontSize = 11.5.sp
                                                        )
                                                        Text("·", color = TextTertiary, fontSize = 11.5.sp)
                                                        Text(
                                                            text = subtitleLabel,
                                                            color = when {
                                                                hub.hasDropToday -> AlertDotRed
                                                                pct >= 100 -> CompletedMint
                                                                else -> accent
                                                            },
                                                            fontSize = 11.5.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        if (hub.droppedCount > 0) {
                                                            Text("·", color = TextTertiary, fontSize = 11.5.sp)
                                                            Text(
                                                                text = "${hub.droppedCount} dropped",
                                                                color = TextTertiary,
                                                                fontSize = 10.5.sp,
                                                                fontWeight = FontWeight.Medium,
                                                                maxLines = 1
                                                            )
                                                        }
                                                    }
                                                }
                                                if (selectedFranchiseKey == null) {
                                                    Icon(
                                                        imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                                        contentDescription = if (expanded) "Collapse ${hub.franchiseName}" else "Expand ${hub.franchiseName}",
                                                        tint = TextTertiary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }

                                            // Restrained duration / upcoming pills with subtle info icon (no clunky helper line)
                                            if (hub.hasVerifiedRuntimeTotals || hub.hasUpcoming) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 48.dp)
                                                        .clickable(enabled = hub.exactDurationTooltip.isNotBlank()) {
                                                            haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                                            expandedDurationKeys[hub.franchiseKey] = !showExact
                                                        }
                                                        .testTag("timeline_hub_time_${hub.franchiseKey}"),
                                                    contentAlignment = Alignment.CenterStart
                                                ) {
                                                    FlowRow(
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                                        itemVerticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        if (hub.watchedMinutes > 0) {
                                                            HubMetricPill(
                                                                text = "Verified ${NovaTextUtils.formatMinutesCompact(hub.watchedMinutes)}",
                                                                tint = CompletedMint
                                                            )
                                                        }
                                                        if (hub.remainingMinutes > 0) {
                                                            HubMetricPill(
                                                                text = "Verified Left ${NovaTextUtils.formatMinutesCompact(hub.remainingMinutes)}",
                                                                tint = accent
                                                            )
                                                        }
                                                        if (hub.hasUpcoming) {
                                                            HubMetricPill(
                                                                text = if (hub.upcomingNodeCount == 1) "UPCOMING" else "${hub.upcomingNodeCount} UPCOMING",
                                                                tint = WatchlistGold,
                                                                uppercase = true
                                                            )
                                                        }
                                                        if (hub.exactDurationTooltip.isNotBlank()) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Info,
                                                                contentDescription = "Toggle exact duration",
                                                                tint = if (showExact) FrostCyan.copy(alpha = 0.85f) else TextTertiary.copy(alpha = 0.55f),
                                                                modifier = Modifier.size(13.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                AnimatedVisibility(visible = showExact && hub.exactDurationTooltip.isNotBlank()) {
                                                    Text(
                                                        text = "Exact: ${hub.exactDurationTooltip}",
                                                        color = TextSecondary,
                                                        fontSize = 10.5.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            // Slim 2.dp completion progress bar (based strictly on released steps)
                                            if (hub.releasedNodeCount > 1 || hub.timeline.nodes.size > 1) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(2.dp)
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(Color(0x14FFFFFF))
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth(hub.releasedProgressFraction.coerceIn(0f, 1f))
                                                            .fillMaxHeight()
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(if (hub.isCompletedTimeline) CompletedMint else accent)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Expanded nested rail with inline step filter + compact Filler mini-chip
                                    AnimatedVisibility(
                                        visible = expanded,
                                        enter = expandVertically(animationSpec = tier.motionSpec()) + fadeIn(),
                                        exit = shrinkVertically(animationSpec = tier.motionSpec()) + fadeOut()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 2.dp, start = 4.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            var showAddPopover by remember(hub.franchiseKey) { mutableStateOf(false) }
                                            // Single ultra-compact control row: All | Unwatched | Completed  +  Add popover
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 18.dp, end = 2.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    TimelineStepFilter.entries.forEach { sf ->
                                                        val active = currentStepFilter == sf
                                                        Box(
                                                            modifier = Modifier
                                                                .minimumInteractiveComponentSize()
                                                                .heightIn(min = 48.dp)
                                                                .clickable {
                                                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                                    stepFilters[hub.franchiseKey] = sf
                                                                }
                                                                .drawBehind {
                                                                    if (active) {
                                                                        val visH = 26.dp.toPx()
                                                                        val top = (size.height - visH) / 2f
                                                                        val cr = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                                                                        drawRoundRect(
                                                                            color = Color(0xFF171B26),
                                                                            topLeft = Offset(0f, top),
                                                                            size = Size(size.width, visH),
                                                                            cornerRadius = cr
                                                                        )
                                                                        drawRoundRect(
                                                                            color = accent.copy(alpha = 0.42f),
                                                                            topLeft = Offset(0f, top),
                                                                            size = Size(size.width, visH),
                                                                            cornerRadius = cr,
                                                                            style = Stroke(width = 0.75.dp.toPx())
                                                                        )
                                                                    }
                                                                }
                                                                .padding(horizontal = 8.dp)
                                                                .testTag("timeline_step_${hub.franchiseKey}_${sf.key}"),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Text(
                                                                text = sf.label,
                                                                color = if (active) PureWhite else TextTertiary,
                                                                fontFamily = InterFontFamily,
                                                                fontSize = 10.5.sp,
                                                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                                                maxLines = 1
                                                            )
                                                        }
                                                    }
                                                }

                                                val (coreCategories, optionalCategories) = remember(
                                                    hub.timeline.mediaProfile,
                                                    hub.timeline.availableOptionalCategories,
                                                    hub.timeline.hasSeriesEntries,
                                                    hub.timeline.hasMovieEntries
                                                ) {
                                                    com.example.domain.TimelineContentClassifier.menuOptionsFor(
                                                        profile = hub.timeline.mediaProfile,
                                                        optionalOverride = hub.timeline.availableOptionalCategories.takeIf { it.isNotEmpty() },
                                                        hasSeriesEntries = hub.timeline.hasSeriesEntries,
                                                        hasMovieEntries = hub.timeline.hasMovieEntries
                                                    )
                                                }
                                                val activeContentFilter = perFranchiseContentFilters[hub.franchiseKey]
                                                    ?: hub.timeline.contentFilter

                                                TimelineAddContentButton(
                                                    expanded = showAddPopover,
                                                    onExpandedChange = { showAddPopover = it },
                                                    franchiseKey = hub.franchiseKey,
                                                    coreCategories = coreCategories,
                                                    optionalCategories = optionalCategories,
                                                    filter = activeContentFilter,
                                                    testTag = "timeline_hub_add_${hub.franchiseKey}",
                                                    onToggle = { category, enabled ->
                                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                        onSetContentFilter(hub.franchiseKey, category, enabled)
                                                    },
                                                    onReset = {
                                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                        onResetContentFilter(hub.franchiseKey)
                                                        showAddPopover = false
                                                    }
                                                )
                                            }

                                            StoryTimelineRail(
                                                timeline = hub.timeline,
                                                accentColor = accent,
                                                onOpenNodeDetails = onOpenTimelineNode,
                                                onMarkNodeWatched = onMarkTimelineNodeWatched,
                                                onAddNodeToVault = onAddTimelineNodeToVault,
                                                onMarkNodeComplete = onMarkTimelineNodeComplete,
                                                onJumpToEpisode = onJumpToTimelineEpisode,
                                                onShowFiller = { showAddPopover = true },
                                                onResetFilters = { onResetContentFilter(hub.franchiseKey) },
                                                stepFilter = currentStepFilter,
                                                remindedKeys = remindedKeys,
                                                onToggleRemindMe = onToggleRemindMe,
                                                resolvedPosterUrls = resolvedTimelinePosters,
                                                onRequestPosterHydration = onRequestPosterHydration,
                                                inFlightKeys = inFlightTimelineKeys
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // TAGS MODE: Blueprint-backed Franchise Hubs with unified dark-luxury styling
                    TagsHubSection(
                        allItems = allItems,
                        tags = tags,
                        itemTags = itemTags,
                        blueprintCatalog = blueprintCatalog,
                        franchiseLogos = franchiseLogos,
                        precomputedModel = precomputedTagsModel,
                        userCreatedTagNamesLower = userCreatedTagNamesLower,
                        onRenameTag = onRenameTag,
                        onMergeTag = onMergeTag,
                        onDeleteTag = onDeleteTag,
                        onOpenDetails = onOpenDetails,
                        onOpenSuperTag = onOpenSuperTag,
                        onOpenTimelineByKey = { key ->
                            mode = "timeline"
                            selectedFranchiseKey = null
                            expandedOverrides[key] = true
                            onOrderModeChange(TimelineOrderMode.MY_ORDER)
                            onOpenTimelineByKey(key)
                        }
                    )
                }
            }
        }
    }
}

private val NovaTabExitMsEasing = androidx.compose.animation.core.FastOutLinearInEasing

@Composable
private fun UnderlineModeTabs(
    selectedMode: String,
    onSelectMode: (String) -> Unit
) {
    val tier = LocalNovaTier.current
    val options = listOf("timeline" to "Timeline", "tags" to "Tags")
    val selectedIndex = options.indexOfFirst { it.first == selectedMode }.coerceAtLeast(0)

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val tabWidth = maxWidth / options.size
        val indicatorOffset by animateDpAsState(
            targetValue = tabWidth * selectedIndex,
            animationSpec = if (tier.allowTabSlide) tween(200, easing = NovaTabEase) else tween(80),
            label = "timelines_underline_offset"
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth()) {
                options.forEach { (key, label) ->
                    val active = key == selectedMode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable { onSelectMode(key) }
                            .testTag("timelines_tab_$key"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (active) PureWhite else TextTertiary,
                            fontFamily = OutfitFontFamily,
                            fontSize = 13.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(0.75.dp)
                        .background(DividerHairline)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = indicatorOffset)
                        .width(tabWidth)
                        .height(2.dp)
                        .padding(horizontal = 24.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(FrostCyan)
                )
            }
        }
    }
}

@Composable
private fun CompactFranchiseChip(
    active: Boolean,
    accent: Color,
    label: String,
    count: Int,
    tag: String,
    emblem: EmblemKind? = null,
    monogram: String? = null,
    onClick: () -> Unit
) {
    val fill = if (active) accent.copy(alpha = 0.14f) else ChipSurface
    val stroke = if (active) accent.copy(alpha = 0.45f) else ChipBorder
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .drawBehind {
                val visH = 28.dp.toPx()
                val top = (size.height - visH) / 2f
                val cr = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                drawRoundRect(
                    color = fill,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, visH),
                    cornerRadius = cr
                )
                drawRoundRect(
                    color = stroke,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, visH),
                    cornerRadius = cr,
                    style = Stroke(width = 0.75.dp.toPx())
                )
            }
            .padding(start = if (emblem != null || monogram != null) 6.dp else 10.dp, end = 10.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (emblem != null && monogram != null) {
                NovaEmblemBadge(
                    emblem = emblem,
                    monogram = monogram,
                    accentColor = accent,
                    size = 18.dp,
                    circular = true
                )
            }
            Text(
                text = label,
                color = if (active) PureWhite else TextSecondary,
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$count",
                color = if (active) accent else TextTertiary,
                fontFamily = InterFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun HubMetricPill(
    text: String,
    tint: Color,
    uppercase: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = tint.copy(alpha = 0.09f),
        border = BorderStroke(0.5.dp, tint.copy(alpha = 0.28f))
    ) {
        Text(
            text = text,
            color = tint,
            fontFamily = InterFontFamily,
            fontSize = if (uppercase) 8.5.sp else 10.sp,
            fontWeight = if (uppercase) FontWeight.Bold else FontWeight.SemiBold,
            letterSpacing = if (uppercase) 0.5.sp else 0.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp)
        )
    }
}

@Composable
internal fun TimelineAddContentButton(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    franchiseKey: String,
    coreCategories: List<com.example.domain.TimelineContentCategory>,
    optionalCategories: List<com.example.domain.TimelineContentCategory>,
    filter: com.example.domain.TimelineContentFilter,
    testTag: String,
    onToggle: (com.example.domain.TimelineContentCategory, Boolean) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val enabledOptionalCount = optionalCategories.count { filter.isEnabled(it) }
    val disabledCoreCount = coreCategories.count { !filter.isEnabled(it) }
    val isCustomized = disabledCoreCount > 0 || enabledOptionalCount > 0
    val addAccent = if (isCustomized) FrostCyan else Color(0xFFC9D1DC)

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .heightIn(min = 48.dp)
                .clickable {
                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    onExpandedChange(!expanded)
                }
                .drawBehind {
                    val visH = 27.dp.toPx()
                    val top = (size.height - visH) / 2f
                    val cr = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                    drawRoundRect(
                        color = if (isCustomized) FrostCyan.copy(alpha = 0.11f) else Color(0xFF141722),
                        topLeft = Offset(0f, top),
                        size = Size(size.width, visH),
                        cornerRadius = cr
                    )
                    drawRoundRect(
                        color = if (isCustomized) FrostCyan.copy(alpha = 0.40f) else Color(0x28FFFFFF),
                        topLeft = Offset(0f, top),
                        size = Size(size.width, visH),
                        cornerRadius = cr,
                        style = Stroke(width = 0.75.dp.toPx())
                    )
                }
                .padding(horizontal = 10.dp)
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = "+",
                    color = addAccent,
                    fontFamily = OutfitFontFamily,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = when {
                        enabledOptionalCount > 0 -> "Add · $enabledOptionalCount"
                        disabledCoreCount > 0 -> "Add"
                        else -> "Add"
                    },
                    color = addAccent,
                    fontFamily = InterFontFamily,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                if (disabledCoreCount > 0) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(FrostCyan)
                    )
                }
            }
        }

        TimelineAddContentPopover(
            expanded = expanded,
            onDismiss = { onExpandedChange(false) },
            franchiseKey = franchiseKey,
            coreCategories = coreCategories,
            optionalCategories = optionalCategories,
            filter = filter,
            isCustomized = isCustomized,
            onToggle = onToggle,
            onReset = onReset
        )
    }
}

@Composable
internal fun TimelineAddContentPopover(
    expanded: Boolean,
    onDismiss: () -> Unit,
    franchiseKey: String,
    coreCategories: List<com.example.domain.TimelineContentCategory>,
    optionalCategories: List<com.example.domain.TimelineContentCategory>,
    filter: com.example.domain.TimelineContentFilter,
    isCustomized: Boolean,
    onToggle: (com.example.domain.TimelineContentCategory, Boolean) -> Unit,
    onReset: () -> Unit
) {
    val popoverShape = RoundedCornerShape(14.dp)
    if (expanded) {
        androidx.compose.ui.window.Popup(
            alignment = Alignment.TopStart,
            properties = androidx.compose.ui.window.PopupProperties(focusable = false),
            onDismissRequest = onDismiss
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }
    }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF101218),
        shape = popoverShape,
        tonalElevation = 0.dp,
        shadowElevation = 16.dp,
        border = BorderStroke(1.dp, Color(0x33C9D1DC)),
        modifier = Modifier
            .width(238.dp)
            .clip(popoverShape)
            .background(Color(0xFF101218))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "TIMELINE CONTENT",
                    color = TextTertiary,
                    fontFamily = InterFontFamily,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                if (isCustomized) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onReset)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("timeline_add_reset_$franchiseKey"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Reset",
                            color = FrostCyan,
                            fontFamily = InterFontFamily,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (coreCategories.isNotEmpty()) {
                Text(
                    text = "Core",
                    color = Color(0xFF9EA8BC),
                    fontFamily = InterFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                )
                coreCategories.forEach { cat ->
                    PopoverToggleRow(
                        label = cat.label,
                        subtitle = cat.subtitle,
                        checked = filter.isEnabled(cat),
                        accent = PureWhite,
                        testTag = "timeline_toggle_${franchiseKey}_${cat.key}",
                        onToggle = { onToggle(cat, !filter.isEnabled(cat)) }
                    )
                }
            }

            if (optionalCategories.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                        .height(0.5.dp)
                        .background(DividerHairline)
                )
                Text(
                    text = "Optional Extras",
                    color = Color(0xFF9EA8BC),
                    fontFamily = InterFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
                optionalCategories.forEach { cat ->
                    val accent = when (cat) {
                        com.example.domain.TimelineContentCategory.FILLERS -> WatchlistGold
                        com.example.domain.TimelineContentCategory.OVA,
                        com.example.domain.TimelineContentCategory.ONA -> FrostCyan
                        com.example.domain.TimelineContentCategory.SPECIALS,
                        com.example.domain.TimelineContentCategory.RECAPS,
                        com.example.domain.TimelineContentCategory.VARIETY -> com.example.ui.theme.ChampagneGold
                        else -> TextSecondary
                    }
                    PopoverToggleRow(
                        label = cat.label,
                        subtitle = cat.subtitle,
                        checked = filter.isEnabled(cat),
                        accent = accent,
                        testTag = "timeline_toggle_${franchiseKey}_${cat.key}",
                        onToggle = { onToggle(cat, !filter.isEnabled(cat)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PopoverToggleRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    testTag: String,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (checked) accent.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = onToggle)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = label,
                color = if (checked) PureWhite else TextSecondary,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
            Text(
                text = subtitle,
                color = TextTertiary,
                fontFamily = InterFontFamily,
                fontSize = 10.sp,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        // Sleek dark-luxury capsule switch visual (parent row owns 48.dp touch target)
        Box(
            modifier = Modifier
                .size(width = 34.dp, height = 19.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (checked) accent.copy(alpha = 0.28f) else Color(0xFF1A1E2A))
                .border(
                    width = 0.75.dp,
                    color = if (checked) accent.copy(alpha = 0.78f) else Color(0x28FFFFFF),
                    shape = RoundedCornerShape(999.dp)
                )
                .padding(2.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(if (checked) accent else Color(0xFF6B7385))
            )
        }
    }
}

