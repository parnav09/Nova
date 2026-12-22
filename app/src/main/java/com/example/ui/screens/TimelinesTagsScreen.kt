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
    franchiseLogos: Map<String, String> = emptyMap(),
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    var mode by remember { mutableStateOf("timeline") } // "timeline" or "tags"
    var selectedFranchiseKey by remember { mutableStateOf<String?>(null) } // null = All hubs
    var selectedTagIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var tagFilterMode by remember { mutableStateOf(TagFilterMode.AND) }
    var tagSortOption by remember { mutableStateOf(TagSortOption.RECENT) }

    // Unified Story Timeline hubs (includes completed/on-hold so prequels & watched movies stay anchored)
    val timelineHubs = remember(allItems, blueprintCatalog, orderMode, globalSkipFiller, perFranchiseSkipFiller) {
        StoryTimelineEngine.groupVaultItemsForTimelines(
            allItems = allItems,
            catalog = blueprintCatalog,
            orderMode = orderMode,
            globalSkipFiller = globalSkipFiller,
            perFranchiseSkipFiller = perFranchiseSkipFiller
        )
    }

    // Per-hub expand/collapse state; smart default opens up to first 3 hubs + any airing today
    val expandedOverrides = remember { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(pendingFocusFranchiseKey) {
        if (!pendingFocusFranchiseKey.isNullOrBlank()) {
            mode = "timeline"
            selectedFranchiseKey = null
            onOrderModeChange(TimelineOrderMode.MY_ORDER)
            expandedOverrides[pendingFocusFranchiseKey] = true
            onConsumePendingFocus()
        }
    }
    fun isGroupExpanded(hub: EnrichedTimelineHub, index: Int): Boolean {
        if (selectedFranchiseKey != null) return true
        return expandedOverrides[hub.franchiseKey] ?: (hub.hasDropToday || index < 2 || timelineHubs.size <= 2)
    }

    val visibleHubs = remember(timelineHubs, selectedFranchiseKey) {
        if (selectedFranchiseKey == null) timelineHubs
        else timelineHubs.filter { it.franchiseKey == selectedFranchiseKey }
    }

    val tagFilterResult = remember(allItems, tags, itemTags, selectedTagIds, tagFilterMode, tagSortOption) {
        SmartTagFilterEngine.filterAndSort(
            allItems = allItems,
            allTags = tags,
            itemTags = itemTags,
            selectedTagIds = selectedTagIds,
            mode = tagFilterMode,
            sort = tagSortOption
        )
    }
    val tagCounts = tagFilterResult.dynamicCountsByTagId

    // Split tags cleanly: Iconic Franchises first, Studios/Genres/Custom below
    val (franchiseTags, detailTags) = remember(tags) {
        val paired = tags.map { it to SmartIdentityEngine.resolveTagVisual(it.name) }
        paired.filter { it.second.isFranchiseTag } to paired.filterNot { it.second.isFranchiseTag }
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

                if (timelineHubs.size >= 2 && selectedFranchiseKey == null) {
                    val allExpanded = timelineHubs.indices.all { idx -> isGroupExpanded(timelineHubs[idx], idx) }
                    Surface(
                        onClick = {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            val target = !allExpanded
                            timelineHubs.forEach { expandedOverrides[it.franchiseKey] = target }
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

            if (timelineHubs.size >= 2) {
                Spacer(Modifier.height(10.dp))
                // Crisp Franchise Quick-Switcher strip with iconic vector emblem badges
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item(key = "all_hubs") {
                        val active = selectedFranchiseKey == null
                        val totalCount = timelineHubs.sumOf { it.vaultItems.size }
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
                    items(timelineHubs, key = { "pill_${it.franchiseKey}" }) { hub ->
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
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, tint = FrostCyan.copy(alpha = 0.6f), modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("No active timelines yet", fontFamily = OutfitFontFamily, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                    Spacer(Modifier.height(6.dp))
                    Text("Add any anime, movie, or series to build its in-universe watch order with breakpoints.", color = TextSecondary, fontSize = 13.sp)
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
                        val pct = (hub.timeline.progressFraction * 100f).toInt()
                        val subtitleLabel = when {
                            hub.hasDropToday -> "Airing today"
                            hub.nextAiringAt != null -> NovaTextUtils.formatRelativeCountdown(hub.nextAiringAt)
                            !upNextTitle.isNullOrBlank() && pct > 0 -> "$pct% · Next: $upNextTitle"
                            !upNextTitle.isNullOrBlank() -> "Next: $upNextTitle"
                            pct >= 100 -> "Completed"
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

                                    // Slim universe completion progress bar
                                    if (hub.timeline.nodes.size > 1) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(3.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(GlassFillBright)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(hub.timeline.progressFraction.coerceIn(0f, 1f))
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(if (pct >= 100) CompletedMint else accent)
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
            // TAGS MODE: Iconic auto-detected Franchise Emblems first, then Studios/Genres/Custom
            if (tags.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.LocalOffer, contentDescription = null, tint = FrostCyan.copy(alpha = 0.6f), modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("No tags yet", fontFamily = OutfitFontFamily, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                    Spacer(Modifier.height(6.dp))
                    Text("Add any anime, movie, or series to automatically receive iconic franchise emblems and smart tags.", color = TextSecondary, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 124.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Obsidian-glass Multi-Tag AND/OR Filter Bar
                    item {
                        SpatialGlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tags_filter_bar"),
                            shape = RoundedCornerShape(18.dp),
                            auroraAccent = if (selectedTagIds.isNotEmpty()) FrostCyan else null
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = when {
                                            selectedTagIds.isEmpty() -> "Tap tags to combine filters"
                                            else -> "${tagFilterResult.matchingItems.size} ${if (tagFilterResult.matchingItems.size == 1) "match" else "matches"} · ${selectedTagIds.size} ${if (selectedTagIds.size == 1) "tag" else "tags"}"
                                        },
                                        color = if (selectedTagIds.isNotEmpty()) PureWhite else TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (selectedTagIds.isNotEmpty()) {
                                        Surface(
                                            onClick = {
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                selectedTagIds = emptySet()
                                            },
                                            shape = RoundedCornerShape(999.dp),
                                            color = GlassFillBright,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("tags_filter_clear")
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 12.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("Clear", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(TagFilterMode.AND, TagFilterMode.OR).forEach { m ->
                                        val active = tagFilterMode == m
                                        Surface(
                                            onClick = {
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                tagFilterMode = m
                                            },
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (active) FrostCyan.copy(alpha = 0.2f) else OnyxRaised,
                                            border = BorderStroke(1.dp, if (active) FrostCyan else GlassBorder),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("tags_mode_${m.name.lowercase()}")
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 12.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = m.label,
                                                    color = if (active) FrostCyan else TextSecondary,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }

                                    Spacer(Modifier.weight(1f))

                                    Surface(
                                        onClick = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            tagSortOption = tagSortOption.next()
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = OnyxRaised,
                                        border = BorderStroke(1.dp, GlassBorder),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("tags_sort_cycle")
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 12.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Sort: ${tagSortOption.label}",
                                                color = TextPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (franchiseTags.isNotEmpty()) {
                        item {
                            Text(
                                text = "FRANCHISES & EMBLEMS",
                                color = FrostCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.4.sp
                            )
                        }
                        item {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                franchiseTags.forEach { (tag, visual) ->
                                    val tagColor = ChameleonColor.parseHexOrNull(tag.colorHex)
                                        ?: ChameleonColor.parseHexOrNull(visual.accentHex)
                                        ?: FrostCyan
                                    val selected = tag.id in selectedTagIds
                                    val count = tagCounts[tag.id] ?: 0
                                    val dimmed = selectedTagIds.isNotEmpty() && !selected && count == 0 && tagFilterMode == TagFilterMode.AND
                                    val tagLogo = franchiseLogos[tag.name.lowercase()]
                                        ?: blueprintCatalog.blueprints.firstOrNull {
                                            it.name.equals(tag.name, ignoreCase = true) ||
                                                it.key.equals(tag.name, ignoreCase = true) ||
                                                it.matchTitleKeywords.any { kw -> kw.equals(tag.name, ignoreCase = true) }
                                        }?.let { bp -> bp.logoUrl ?: franchiseLogos[bp.key.lowercase()] }
                                    Surface(
                                        onClick = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            selectedTagIds = if (selected) selectedTagIds - tag.id else selectedTagIds + tag.id
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (selected) tagColor.copy(alpha = 0.25f) else OnyxRaised,
                                        border = BorderStroke(1.dp, if (selected) tagColor else tagColor.copy(alpha = if (dimmed) 0.18f else 0.45f)),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("tag_chip_${tag.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(start = 8.dp, end = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (!tagLogo.isNullOrBlank()) {
                                                FranchiseLogoBadge(
                                                    franchiseName = tag.name,
                                                    logoUrl = tagLogo,
                                                    emblem = visual.emblem,
                                                    monogram = visual.monogram,
                                                    accentColor = tagColor,
                                                    height = 24.dp
                                                )
                                            } else {
                                                NovaEmblemBadge(
                                                    emblem = visual.emblem,
                                                    monogram = visual.monogram,
                                                    accentColor = tagColor,
                                                    size = 26.dp,
                                                    circular = true
                                                )
                                            }
                                            Text(
                                                "${tag.name} · $count",
                                                color = when {
                                                    selected -> PureWhite
                                                    dimmed -> TextTertiary
                                                    else -> TextPrimary
                                                },
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (detailTags.isNotEmpty()) {
                        item {
                            Text(
                                text = "STUDIOS, GENRES & CUSTOM",
                                color = TextTertiary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.4.sp
                            )
                        }
                        item {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                detailTags.forEach { (tag, visual) ->
                                    val tagColor = ChameleonColor.parseHexOrNull(tag.colorHex)
                                        ?: ChameleonColor.parseHexOrNull(visual.accentHex)
                                        ?: FrostCyan
                                    val selected = tag.id in selectedTagIds
                                    val count = tagCounts[tag.id] ?: 0
                                    val dimmed = selectedTagIds.isNotEmpty() && !selected && count == 0 && tagFilterMode == TagFilterMode.AND
                                    Surface(
                                        onClick = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            selectedTagIds = if (selected) selectedTagIds - tag.id else selectedTagIds + tag.id
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (selected) tagColor.copy(alpha = 0.25f) else OnyxRaised,
                                        border = BorderStroke(1.dp, if (selected) tagColor else tagColor.copy(alpha = if (dimmed) 0.16f else 0.35f)),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("tag_chip_${tag.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(start = 8.dp, end = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                                        ) {
                                            NovaEmblemBadge(
                                                emblem = visual.emblem,
                                                monogram = visual.monogram,
                                                accentColor = tagColor,
                                                size = 24.dp,
                                                circular = true
                                            )
                                            Text(
                                                "${tag.name} · $count",
                                                color = when {
                                                    selected -> PureWhite
                                                    dimmed -> TextTertiary
                                                    else -> TextPrimary
                                                },
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (selectedTagIds.isNotEmpty()) {
                        val matching = tagFilterResult.matchingItems
                        val singleSelectedTag = if (selectedTagIds.size == 1) tags.firstOrNull { it.id == selectedTagIds.first() } else null
                        val typeBreakdown = tagFilterResult.countByMediaType.entries.joinToString(" · ") { (t, c) ->
                            "${t.replaceFirstChar { it.uppercase() }} $c"
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = singleSelectedTag?.name ?: "Combined Filter (${tagFilterMode.label})",
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 17.sp,
                                        color = PureWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (typeBreakdown.isNotBlank()) {
                                        Text(
                                            text = typeBreakdown,
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                                if (singleSelectedTag != null) {
                                    Surface(
                                        onClick = { onOpenSuperTag(singleSelectedTag.id) },
                                        shape = RoundedCornerShape(999.dp),
                                        color = FrostCyan.copy(alpha = 0.16f),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("open_super_tag_button")
                                    ) {
                                        Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                            Text("Open Super Tag", color = FrostCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                        if (matching.isEmpty()) {
                            item {
                                SpatialGlassSurface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text("No titles match all selected tags", color = PureWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text("Switch to Any (OR) or tap Clear to broaden results.", color = TextSecondary, fontSize = 12.sp)
                                    }
                                }
                            }
                        } else {
                            items(matching, key = { it.id }) { item ->
                                SpatialGlassSurface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenDetails(item.id) }
                                        .testTag("tag_result_${item.id}"),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        NovaPosterImage(
                                            title = item.title,
                                            posterUrlOrPath = item.posterUrl,
                                            accentHexA = item.accentA,
                                            accentHexB = item.accentB,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.width(42.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.title, color = PureWhite, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${item.mediaType.replaceFirstChar { it.uppercase() }} · ${item.status.replaceFirstChar { it.uppercase() }}", color = TextSecondary, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
        }
    }
}
