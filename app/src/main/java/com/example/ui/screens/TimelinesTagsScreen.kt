package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import com.example.ui.design.NovaTabEase
import com.example.ui.design.NovaTabEnterMs
import com.example.ui.design.NovaTabExitMs
import com.example.ui.design.SlidingSegmentedControl
import kotlinx.coroutines.launch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ItemTagEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.TagEntity
import com.example.domain.CanonMode
import com.example.domain.EnrichedTimelineHub
import com.example.domain.NovaTextUtils
import com.example.domain.SmartIdentityEngine
import com.example.domain.SmartTagFilterEngine
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryTimelineEngine
import com.example.domain.StoryTimelineNode
import com.example.domain.TagFilterMode
import com.example.domain.TagSortOption
import com.example.domain.TimelineOrderMode
import com.example.domain.TimelineStatusTab
import com.example.ui.components.StoryTimelineRail
import com.example.ui.design.ChameleonColor
import com.example.ui.design.FranchiseLogoBadge
import com.example.ui.design.NovaEmblemBadge
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.AlertDotRed
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimelinesTagsScreen(
    allItems: List<MediaItemEntity>,
    tags: List<TagEntity>,
    itemTags: List<ItemTagEntity>,
    blueprintCatalog: StoryBlueprintCatalog = StoryBlueprintCatalog(),
    orderMode: TimelineOrderMode = TimelineOrderMode.MY_ORDER,
    onOrderModeChange: (TimelineOrderMode) -> Unit = {},
    pendingFocusFranchiseKey: String? = null,
    onConsumePendingFocus: () -> Unit = {},
    globalSkipFiller: Boolean = true,
    perFranchiseSkipFiller: Map<String, Boolean> = emptyMap(),
    onToggleFranchiseFiller: (String) -> Unit = {},
    onOpenDetails: (String) -> Unit,
    onOpenTimelineNode: (StoryTimelineNode) -> Unit = {},
    onMarkTimelineNodeWatched: (StoryTimelineNode) -> Unit = {},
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
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    var mode by remember { mutableStateOf("timeline") } // "timeline" or "tags"
    var statusTab by remember { mutableStateOf(TimelineStatusTab.WATCHING) }
    var selectedFranchiseKey by remember { mutableStateOf<String?>(null) } // null = All hubs
    var selectedTagIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var tagFilterMode by remember { mutableStateOf(TagFilterMode.AND) }
    var tagSortOption by remember { mutableStateOf(TagSortOption.RECENT) }
    val expandedDurationKeys = remember { mutableStateMapOf<String, Boolean>() }

    // Unified Story Timeline hubs (includes completed/on-hold so prequels & watched movies stay anchored)
    val timelineHubs = precomputedTimelineHubs ?: remember(allItems, blueprintCatalog, orderMode, globalSkipFiller, perFranchiseSkipFiller) {
        StoryTimelineEngine.groupVaultItemsForTimelines(
            allItems = allItems,
            catalog = blueprintCatalog,
            orderMode = orderMode,
            globalSkipFiller = globalSkipFiller,
            perFranchiseSkipFiller = perFranchiseSkipFiller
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

    // Per-hub expand/collapse state; smart default opens up to first 2 hubs + any airing today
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
        return expandedOverrides[hub.franchiseKey] ?: (hub.hasDropToday || index < 2 || statusFilteredHubs.size <= 2)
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
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Timelines & Tags",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            color = PureWhite
        )
        Spacer(Modifier.height(12.dp))

        // Top Segmented Switch: Timeline | Tags (GPU gliding pill)
        SlidingSegmentedControl(
            options = listOf("timeline" to "Timeline", "tags" to "Tags"),
            selected = mode,
            onSelect = { mode = it },
            tagPrefix = "timelines_tab"
        )

        Spacer(Modifier.height(14.dp))

        val filterAlpha = remember { Animatable(1f) }
        val filterLiftPx = remember { Animatable(0f) }
        LaunchedEffect(orderMode, selectedFranchiseKey) {
            filterAlpha.snapTo(0.28f)
            filterLiftPx.snapTo(14f)
            launch { filterAlpha.animateTo(1f, tween(NovaTabEnterMs, easing = NovaTabEase)) }
            launch { filterLiftPx.animateTo(0f, tween(NovaTabEnterMs, easing = NovaTabEase)) }
        }

        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                val dir = if (targetState == "tags") 1 else -1
                (fadeIn(tween(NovaTabEnterMs, easing = NovaTabEase)) +
                    slideInHorizontally(tween(NovaTabEnterMs, easing = NovaTabEase)) { full -> (dir * (full / 36)).coerceIn(-34, 34) }) togetherWith
                    (fadeOut(tween(NovaTabExitMs, easing = NovaTabEase)) +
                        slideOutHorizontally(tween(NovaTabExitMs, easing = NovaTabEase)) { full -> (-dir * (full / 48)).coerceIn(-24, 24) })
            },
            modifier = Modifier.weight(1f),
            label = "timelines_mode_content"
        ) { currentMode ->
        Column(modifier = Modifier.fillMaxSize()) {
        if (currentMode == "timeline") {
            // Status Tabs: Watching | Completed | All (with live counts)
            SlidingSegmentedControl(
                options = listOf(
                    TimelineStatusTab.WATCHING.key to "Watching · $watchingHubsCount",
                    TimelineStatusTab.COMPLETED.key to "Completed · $completedHubsCount",
                    TimelineStatusTab.ALL.key to "All · ${timelineHubs.size}"
                ),
                selected = effectiveStatusTab.key,
                onSelect = { key ->
                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    statusTab = TimelineStatusTab.fromKey(key)
                    selectedFranchiseKey = null
                },
                compact = true,
                tagPrefix = "timeline_status"
            )

            Spacer(Modifier.height(10.dp))

            // Order toggle (default My Order | Release Order) + Expand/Collapse All control
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SlidingSegmentedControl(
                    options = listOf(
                        TimelineOrderMode.MY_ORDER.key to TimelineOrderMode.MY_ORDER.label,
                        TimelineOrderMode.RELEASE_ORDER.key to TimelineOrderMode.RELEASE_ORDER.label
                    ),
                    selected = orderMode.key,
                    onSelect = { onOrderModeChange(TimelineOrderMode.fromKey(it)) },
                    compact = true,
                    tagPrefix = "timeline_order",
                    modifier = Modifier.weight(1f)
                )

                if (statusFilteredHubs.size >= 2 && selectedFranchiseKey == null) {
                    val allExpanded = statusFilteredHubs.indices.all { idx -> isGroupExpanded(statusFilteredHubs[idx], idx) }
                    Surface(
                        onClick = {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            val target = !allExpanded
                            statusFilteredHubs.forEach { expandedOverrides[it.franchiseKey] = target }
                        },
                        shape = CircleShape,
                        color = GlassFillBright,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("timeline_expand_toggle")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (allExpanded) Icons.Rounded.UnfoldLess else Icons.Rounded.UnfoldMore,
                                contentDescription = if (allExpanded) "Collapse all timelines" else "Expand all timelines",
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            if (statusFilteredHubs.size >= 2) {
                Spacer(Modifier.height(10.dp))
                // Crisp Franchise Quick-Switcher strip with iconic vector emblem badges
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item(key = "all_hubs") {
                        val active = selectedFranchiseKey == null
                        val totalCount = statusFilteredHubs.sumOf { it.vaultItems.size }
                        Surface(
                            onClick = {
                                if (selectedFranchiseKey != null) haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                selectedFranchiseKey = null
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) FrostCyan.copy(alpha = 0.2f) else OnyxRaised,
                            border = BorderStroke(1.dp, if (active) FrostCyan else GlassBorder),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("timeline_filter_all")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "All · $totalCount",
                                    color = if (active) FrostCyan else TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    items(statusFilteredHubs, key = { "pill_${it.franchiseKey}" }) { hub ->
                        val active = selectedFranchiseKey == hub.franchiseKey
                        val accent = ChameleonColor.parseHexOrNull(hub.accentHex) ?: FrostCyan
                        Surface(
                            onClick = {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                selectedFranchiseKey = if (active) null else hub.franchiseKey
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) accent.copy(alpha = 0.22f) else OnyxRaised,
                            border = BorderStroke(1.dp, if (active) accent else accent.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("timeline_filter_${hub.franchiseKey}")
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 8.dp, end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                NovaEmblemBadge(
                                    emblem = hub.emblem,
                                    monogram = hub.monogram,
                                    accentColor = accent,
                                    size = 24.dp,
                                    circular = true
                                )
                                Text(
                                    text = "${hub.franchiseName} · ${hub.vaultItems.size}",
                                    color = if (active) PureWhite else TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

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
                    Icon(Icons.Rounded.Schedule, contentDescription = null, tint = FrostCyan.copy(alpha = 0.6f), modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(
                        emptyTitle,
                        fontFamily = OutfitFontFamily,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = PureWhite,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        emptySub,
                        color = TextSecondary,
                        fontSize = 13.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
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
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(visibleHubs.size, key = { visibleHubs[it].franchiseKey }) { idx ->
                        val hub = visibleHubs[idx]
                        val expanded = isGroupExpanded(hub, idx)
                        val accent = ChameleonColor.parseHexOrNull(hub.accentHex) ?: FrostCyan
                        val upNextTitle = hub.timeline.upNextNodeIndex?.let { i -> hub.timeline.nodes.getOrNull(i)?.title }
                        val pct = (hub.releasedProgressFraction * 100f).toInt()
                        val showExact = expandedDurationKeys[hub.franchiseKey] == true
                        val subtitleLabel = when {
                            hub.hasDropToday -> "Airing today"
                            hub.nextAiringAt != null -> NovaTextUtils.formatRelativeCountdown(hub.nextAiringAt)
                            hub.isCompletedTimeline -> "Completed"
                            !upNextTitle.isNullOrBlank() && pct > 0 -> "$pct% · Next: $upNextTitle"
                            !upNextTitle.isNullOrBlank() -> "Next: $upNextTitle"
                            hub.watchingCount > 0 -> "${hub.watchingCount} watching"
                            else -> "${hub.plannedCount} planned"
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Flagship Franchise Hub Header Card
                            SpatialGlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (selectedFranchiseKey == null) {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            expandedOverrides[hub.franchiseKey] = !expanded
                                        }
                                    }
                                    .testTag("timeline_hub_${hub.franchiseKey}"),
                                shape = RoundedCornerShape(18.dp),
                                auroraAccent = if (hub.hasDropToday) AlertDotRed else accent
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                                            height = 38.dp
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
                                                    fontSize = 16.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (hub.timeline.isCuratedBlueprint && orderMode == TimelineOrderMode.MY_ORDER) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = FrostCyan.copy(alpha = 0.14f),
                                                        border = BorderStroke(0.5.dp, FrostCyan.copy(alpha = 0.45f))
                                                    ) {
                                                        Text(
                                                            text = "STORY",
                                                            color = FrostCyan,
                                                            fontSize = 8.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = "${hub.timeline.nodes.size} ${if (hub.timeline.nodes.size == 1) "step" else "steps"}",
                                                    color = TextSecondary,
                                                    fontSize = 12.sp
                                                )
                                                Text("·", color = TextTertiary, fontSize = 12.sp)
                                                Text(
                                                    text = subtitleLabel,
                                                    color = when {
                                                        hub.hasDropToday -> AlertDotRed
                                                        pct >= 100 -> CompletedMint
                                                        else -> accent
                                                    },
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (hub.droppedCount > 0) {
                                                    Text("·", color = TextTertiary, fontSize = 12.sp)
                                                    Text(
                                                        text = "${hub.droppedCount} dropped",
                                                        color = TextTertiary,
                                                        fontSize = 11.sp,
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
                                                tint = TextSecondary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }

                                    // Time watched / left & Upcoming badge strip (verified runtimes only; tap to inspect exact hours)
                                    if (hub.hasVerifiedRuntimeTotals || hub.hasUpcoming) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .clickable(enabled = hub.exactDurationTooltip.isNotBlank()) {
                                                    haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                                    expandedDurationKeys[hub.franchiseKey] = !showExact
                                                }
                                                .testTag("timeline_hub_time_${hub.franchiseKey}")
                                        ) {
                                            if (hub.watchedMinutes > 0) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = CompletedMint.copy(alpha = 0.12f),
                                                    border = BorderStroke(0.5.dp, CompletedMint.copy(alpha = 0.35f))
                                                ) {
                                                    Text(
                                                        text = "Watched ${NovaTextUtils.formatMinutesCompact(hub.watchedMinutes)}",
                                                        color = CompletedMint,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                            if (hub.remainingMinutes > 0) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = accent.copy(alpha = 0.12f),
                                                    border = BorderStroke(0.5.dp, accent.copy(alpha = 0.35f))
                                                ) {
                                                    Text(
                                                        text = "Left ${NovaTextUtils.formatMinutesCompact(hub.remainingMinutes)}",
                                                        color = accent,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                            if (hub.hasUpcoming) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = WatchlistGold.copy(alpha = 0.14f),
                                                    border = BorderStroke(0.5.dp, WatchlistGold.copy(alpha = 0.45f))
                                                ) {
                                                    Text(
                                                        text = if (hub.upcomingNodeCount == 1) "UPCOMING" else "${hub.upcomingNodeCount} UPCOMING",
                                                        color = WatchlistGold,
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        letterSpacing = 0.5.sp,
                                                        maxLines = 1,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }
                                        AnimatedVisibility(visible = showExact && hub.exactDurationTooltip.isNotBlank()) {
                                            Text(
                                                text = "Exact: ${hub.exactDurationTooltip} · Tap to collapse",
                                                color = TextTertiary,
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (!showExact && hub.exactDurationTooltip.isNotBlank()) {
                                            Text(
                                                text = "Tap time pills for exact hours",
                                                color = TextTertiary.copy(alpha = 0.72f),
                                                fontSize = 9.sp
                                            )
                                        }
                                    }

                                    // Slim universe completion progress bar (based strictly on released steps)
                                    if (hub.releasedNodeCount > 1 || hub.timeline.nodes.size > 1) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(3.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(GlassFillBright)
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

                            // Nested unified Story Timeline rail (with contextual Canon Only <-> Include Filler pill)
                            AnimatedVisibility(
                                visible = expanded,
                                enter = expandVertically(animationSpec = tier.motionSpec()) + fadeIn(),
                                exit = shrinkVertically(animationSpec = tier.motionSpec()) + fadeOut()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp, start = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (hub.timeline.hasFillerOption) {
                                        val isCanon = hub.timeline.canonMode == CanonMode.CANON_ONLY
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 22.dp, bottom = 2.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                onClick = {
                                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                    onToggleFranchiseFiller(hub.franchiseKey)
                                                },
                                                shape = RoundedCornerShape(999.dp),
                                                color = if (isCanon) FrostCyan.copy(alpha = 0.14f) else WatchlistGold.copy(alpha = 0.14f),
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isCanon) FrostCyan.copy(alpha = 0.48f) else WatchlistGold.copy(alpha = 0.48f)
                                                ),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("timeline_hub_filler_${hub.franchiseKey}")
                                            ) {
                                                Box(
                                                    modifier = Modifier.padding(horizontal = 12.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = if (isCanon) "Canon Only · Tap for Filler" else "Include Filler · Tap to Skip",
                                                        color = if (isCanon) FrostCyan else WatchlistGold,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                            if (isCanon && hub.timeline.totalSkippedFillerEpisodes > 0) {
                                                Text(
                                                    text = "${hub.timeline.totalSkippedFillerEpisodes} ep skipped",
                                                    color = TextTertiary,
                                                    fontSize = 11.sp,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }

                                    StoryTimelineRail(
                                        timeline = hub.timeline,
                                        accentColor = accent,
                                        onOpenNodeDetails = onOpenTimelineNode,
                                        onMarkNodeWatched = onMarkTimelineNodeWatched,
                                        onJumpToEpisode = onJumpToTimelineEpisode,
                                        onShowFiller = { onToggleFranchiseFiller(hub.franchiseKey) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // TAGS MODE: Blueprint-backed Franchise Hubs with inline expansion + Personal Vault separation
            com.example.ui.components.TagsHubSection(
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
