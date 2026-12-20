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
import com.example.domain.NovaTextUtils
import com.example.domain.SmartIdentityEngine
import com.example.domain.TimelineGroup
import com.example.domain.TimelineGroupEngine
import com.example.ui.design.ChameleonColor
import com.example.ui.design.NovaEmblemBadge
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.design.statusAccentColor
import com.example.ui.theme.AlertDotRed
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimelinesTagsScreen(
    allItems: List<MediaItemEntity>,
    tags: List<TagEntity>,
    itemTags: List<ItemTagEntity>,
    onOpenDetails: (String) -> Unit,
    onOpenSuperTag: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    var mode by remember { mutableStateOf("timeline") } // "timeline" or "tags"
    var matrixOrder by remember { mutableStateOf("release") } // "release" or "my"
    var selectedFranchiseKey by remember { mutableStateOf<String?>(null) } // null = All hubs
    var activeTagId by remember { mutableStateOf<String?>(null) }

    // Grouped Franchise Timeline Hubs so Naruto, One Piece, etc., are never jumbled together
    val timelineGroups = remember(allItems, matrixOrder) {
        TimelineGroupEngine.group(allItems, matrixOrder)
    }

    // Per-hub expand/collapse state; smart default opens up to first 3 hubs + any airing today
    val expandedOverrides = remember { mutableStateMapOf<String, Boolean>() }
    fun isGroupExpanded(group: TimelineGroup, index: Int): Boolean {
        if (selectedFranchiseKey != null) return true
        return expandedOverrides[group.franchiseKey] ?: (group.hasDropToday || index < 3 || timelineGroups.size <= 3)
    }

    val visibleGroups = remember(timelineGroups, selectedFranchiseKey) {
        if (selectedFranchiseKey == null) timelineGroups
        else timelineGroups.filter { it.franchiseKey == selectedFranchiseKey }
    }

    val tagCounts = remember(itemTags, allItems) {
        val activeIds = allItems.map { it.id }.toSet()
        itemTags.filter { it.itemId in activeIds }.groupBy { it.tagId }.mapValues { it.value.size }
    }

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
        LaunchedEffect(matrixOrder, selectedFranchiseKey) {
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
            // Order toggle (GPU gliding pill) + Expand/Collapse All control when multiple franchise hubs exist
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SlidingSegmentedControl(
                    options = listOf("release" to "Release Order", "my" to "My Order"),
                    selected = matrixOrder,
                    onSelect = { matrixOrder = it },
                    compact = true,
                    tagPrefix = "timeline_order",
                    modifier = Modifier.weight(1f)
                )

                if (timelineGroups.size >= 2 && selectedFranchiseKey == null) {
                    val allExpanded = timelineGroups.indices.all { idx -> isGroupExpanded(timelineGroups[idx], idx) }
                    Surface(
                        onClick = {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            val target = !allExpanded
                            timelineGroups.forEach { expandedOverrides[it.franchiseKey] = target }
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

            if (timelineGroups.size >= 2) {
                Spacer(Modifier.height(10.dp))
                // Crisp Franchise Quick-Switcher strip with iconic vector emblem badges
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item(key = "all_hubs") {
                        val active = selectedFranchiseKey == null
                        val totalCount = timelineGroups.sumOf { it.items.size }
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
                    items(timelineGroups, key = { "pill_${it.franchiseKey}" }) { group ->
                        val active = selectedFranchiseKey == group.franchiseKey
                        val accent = ChameleonColor.parseHexOrNull(group.accentHex) ?: FrostCyan
                        Surface(
                            onClick = {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                selectedFranchiseKey = if (active) null else group.franchiseKey
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) accent.copy(alpha = 0.22f) else OnyxRaised,
                            border = BorderStroke(1.dp, if (active) accent else accent.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("timeline_filter_${group.franchiseKey}")
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 8.dp, end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                NovaEmblemBadge(
                                    emblem = group.emblem,
                                    monogram = group.monogram,
                                    accentColor = accent,
                                    size = 24.dp,
                                    circular = true
                                )
                                Text(
                                    text = "${group.franchiseName} · ${group.items.size}",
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

            if (visibleGroups.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, tint = FrostCyan.copy(alpha = 0.6f), modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("No active drops yet", fontFamily = OutfitFontFamily, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                    Spacer(Modifier.height(6.dp))
                    Text("Items in Watching and Watchlist group automatically by franchise with live UTC countdowns.", color = TextSecondary, fontSize = 13.sp)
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
                    items(visibleGroups.size, key = { visibleGroups[it].franchiseKey }) { idx ->
                        val group = visibleGroups[idx]
                        val expanded = isGroupExpanded(group, idx)
                        val accent = ChameleonColor.parseHexOrNull(group.accentHex) ?: FrostCyan
                        val nextLabel = when {
                            group.hasDropToday -> "Airing today"
                            group.nextAiringAt != null -> NovaTextUtils.formatRelativeCountdown(group.nextAiringAt)
                            group.watchingCount > 0 -> "${group.watchingCount} watching"
                            else -> "${group.watchlistCount} planned"
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Flagship Franchise Hub Header Card
                            SpatialGlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (selectedFranchiseKey == null) {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            expandedOverrides[group.franchiseKey] = !expanded
                                        }
                                    }
                                    .testTag("timeline_hub_${group.franchiseKey}"),
                                shape = RoundedCornerShape(18.dp),
                                auroraAccent = if (group.hasDropToday) AlertDotRed else accent
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    NovaEmblemBadge(
                                        emblem = group.emblem,
                                        monogram = group.monogram,
                                        accentColor = accent,
                                        size = 38.dp
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = group.franchiseName,
                                            color = PureWhite,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "${group.items.size} ${if (group.items.size == 1) "entry" else "entries"}",
                                                color = TextSecondary,
                                                fontSize = 12.sp
                                            )
                                            Text("·", color = TextTertiary, fontSize = 12.sp)
                                            Text(
                                                text = nextLabel,
                                                color = if (group.hasDropToday) AlertDotRed else accent,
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
                                            contentDescription = if (expanded) "Collapse ${group.franchiseName}" else "Expand ${group.franchiseName}",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }

                            // Nested franchise-scoped timeline rail — never mixed with other titles
                            AnimatedVisibility(
                                visible = expanded,
                                enter = expandVertically(animationSpec = tier.motionSpec()) + fadeIn(),
                                exit = shrinkVertically(animationSpec = tier.motionSpec()) + fadeOut()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp, start = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    group.items.forEach { item ->
                                        val isToday = item.nextAiringAt?.let { NovaTextUtils.isSameLocalDay(it, NovaTextUtils.utcNowMs()) } == true
                                        val dotColor = if (isToday) AlertDotRed else statusAccentColor(item.status)
                                        val countdown = item.nextAiringAt?.let {
                                            val epLabel = item.nextAiringEp?.let { ep -> "Ep $ep · " }.orEmpty()
                                            epLabel + NovaTextUtils.formatRelativeCountdown(it)
                                        } ?: if (item.releaseDate.isNotBlank()) "Release ${item.releaseDate}" else "Schedule pending"

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(IntrinsicSize.Min),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(20.dp)
                                                    .fillMaxHeight(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(2.dp)
                                                        .fillMaxSize()
                                                        .background(accent.copy(alpha = 0.34f))
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .size(9.dp)
                                                        .clip(CircleShape)
                                                        .background(dotColor)
                                                )
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            SpatialGlassSurface(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable { onOpenDetails(item.id) },
                                                shape = RoundedCornerShape(16.dp),
                                                auroraAccent = if (isToday) AlertDotRed else null
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    NovaPosterImage(
                                                        title = item.title,
                                                        posterUrlOrPath = item.posterUrl,
                                                        accentHexA = item.accentA,
                                                        accentHexB = item.accentB,
                                                        shape = RoundedCornerShape(10.dp),
                                                        modifier = Modifier.width(46.dp)
                                                    )
                                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                        Text(
                                                            item.title,
                                                            color = PureWhite,
                                                            fontFamily = OutfitFontFamily,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 14.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            countdown,
                                                            color = if (isToday) AlertDotRed else accent,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Medium
                                                        )
                                                        Text(
                                                            "${item.mediaType.replaceFirstChar { it.uppercase() }} · ${item.status.replaceFirstChar { it.uppercase() }}",
                                                            color = TextTertiary,
                                                            fontSize = 11.sp
                                                        )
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
                                    val selected = activeTagId == tag.id
                                    val count = tagCounts[tag.id] ?: 0
                                    Surface(
                                        onClick = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            if (selected) onOpenSuperTag(tag.id) else activeTagId = tag.id
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (selected) tagColor.copy(alpha = 0.25f) else OnyxRaised,
                                        border = BorderStroke(1.dp, if (selected) tagColor else tagColor.copy(alpha = 0.45f)),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(start = 8.dp, end = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            NovaEmblemBadge(
                                                emblem = visual.emblem,
                                                monogram = visual.monogram,
                                                accentColor = tagColor,
                                                size = 26.dp,
                                                circular = true
                                            )
                                            Text(
                                                "${tag.name} · $count",
                                                color = if (selected) PureWhite else TextPrimary,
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
                                    val selected = activeTagId == tag.id
                                    val count = tagCounts[tag.id] ?: 0
                                    Surface(
                                        onClick = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            if (selected) onOpenSuperTag(tag.id) else activeTagId = tag.id
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (selected) tagColor.copy(alpha = 0.25f) else OnyxRaised,
                                        border = BorderStroke(1.dp, if (selected) tagColor else tagColor.copy(alpha = 0.35f)),
                                        modifier = Modifier.heightIn(min = 48.dp)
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
                                                color = if (selected) PureWhite else TextPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val selectedTag = tags.firstOrNull { it.id == activeTagId }
                    if (selectedTag != null) {
                        val linkedIds = itemTags.filter { it.tagId == selectedTag.id }.map { it.itemId }.toSet()
                        val matching = allItems.filter { it.id in linkedIds }
                        val selVisual = SmartIdentityEngine.resolveTagVisual(selectedTag.name)
                        val selColor = ChameleonColor.parseHexOrNull(selectedTag.colorHex) ?: FrostCyan
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    NovaEmblemBadge(
                                        emblem = selVisual.emblem,
                                        monogram = selVisual.monogram,
                                        accentColor = selColor,
                                        size = 32.dp
                                    )
                                    Text(selectedTag.name, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = PureWhite)
                                }
                                Surface(
                                    onClick = { onOpenSuperTag(selectedTag.id) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = FrostCyan.copy(alpha = 0.16f),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                        Text("Open Super Tag", color = FrostCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        items(matching, key = { it.id }) { item ->
                            SpatialGlassSurface(
                                modifier = Modifier.fillMaxWidth().clickable { onOpenDetails(item.id) },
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
