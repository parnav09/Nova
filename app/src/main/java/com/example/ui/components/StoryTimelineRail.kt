package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.CanonMode
import com.example.domain.NovaTextUtils
import com.example.domain.ResolvedStoryTimeline
import com.example.domain.StoryCanonClass
import com.example.domain.StoryTimelineNode
import com.example.domain.TimelineOrderMode
import com.example.domain.TimelineSyncEngine
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.SlidingSegmentedControl
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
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

/**
 * Shared control header for both Timelines & Tags tab and Details Franchise Timeline sheet.
 * Displays the sliding My Order / Release Order switcher, optional contextual Canon Only /
 * Include Filler pill, and compact source & episode summary metadata.
 */
@Composable
fun TimelineControlHeader(
    orderMode: TimelineOrderMode,
    onOrderModeChange: (TimelineOrderMode) -> Unit,
    hasFillerOption: Boolean,
    canonMode: CanonMode,
    onToggleFiller: () -> Unit,
    sourceLabel: String? = null,
    totalCanonEpisodes: Int = 0,
    totalSkippedFillerEpisodes: Int = 0,
    compact: Boolean = false,
    tagPrefix: String = "story_timeline",
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SlidingSegmentedControl(
            options = listOf(
                TimelineOrderMode.MY_ORDER.key to TimelineOrderMode.MY_ORDER.label,
                TimelineOrderMode.RELEASE_ORDER.key to TimelineOrderMode.RELEASE_ORDER.label
            ),
            selected = orderMode.key,
            onSelect = { key -> onOrderModeChange(TimelineOrderMode.fromKey(key)) },
            compact = compact,
            tagPrefix = "${tagPrefix}_order"
        )

        if (hasFillerOption || !sourceLabel.isNullOrBlank() || totalCanonEpisodes > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasFillerOption) {
                    val isCanonOnly = canonMode == CanonMode.CANON_ONLY
                    val pillColor by animateColorAsState(
                        targetValue = if (isCanonOnly) FrostCyan.copy(alpha = 0.16f) else WatchlistGold.copy(alpha = 0.16f),
                        label = "filler_pill_bg"
                    )
                    val borderColor by animateColorAsState(
                        targetValue = if (isCanonOnly) FrostCyan.copy(alpha = 0.55f) else WatchlistGold.copy(alpha = 0.55f),
                        label = "filler_pill_border"
                    )
                    Surface(
                        onClick = {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            onToggleFiller()
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = pillColor,
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("${tagPrefix}_filler_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isCanonOnly) Icons.Rounded.AutoAwesome else Icons.Rounded.FilterList,
                                contentDescription = null,
                                tint = if (isCanonOnly) FrostCyan else WatchlistGold,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isCanonOnly) "Canon Only" else "Include Filler",
                                color = if (isCanonOnly) FrostCyan else WatchlistGold,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }

                val summaryMeta = buildString {
                    if (totalCanonEpisodes > 0 && orderMode == TimelineOrderMode.MY_ORDER) {
                        append("$totalCanonEpisodes canon ep")
                        if (canonMode == CanonMode.CANON_ONLY && totalSkippedFillerEpisodes > 0) {
                            append(" · $totalSkippedFillerEpisodes skipped")
                        }
                    } else if (!sourceLabel.isNullOrBlank()) {
                        append(sourceLabel)
                    }
                }
                if (summaryMeta.isNotBlank()) {
                    Text(
                        text = summaryMeta,
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

/**
 * Connected vertical story rail shared across Timelines & Tags and Details Franchise Timeline sheet.
 * Renders Era/Phase headers, full-series episode range cards, and indented Breakpoint/Interlude cards
 * with a glowing vertical spine (Mint completed, pulsing Frost Cyan up next, Gold upcoming lock).
 */
@Composable
fun StoryTimelineRail(
    timeline: ResolvedStoryTimeline,
    accentColor: Color,
    onOpenNodeDetails: (StoryTimelineNode) -> Unit,
    onMarkNodeWatched: ((StoryTimelineNode) -> Unit)? = null,
    onJumpToEpisode: ((String, Int) -> Unit)? = null,
    onShowFiller: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val shouldPulse = timeline.upNextNodeIndex != null &&
        !tier.reducedMotion &&
        tier.activeTier != com.example.ui.theme.PerformanceTier.ECO_VAULT
    val pulseAlpha = if (shouldPulse) {
        val pulseTransition = rememberInfiniteTransition(label = "up_next_pulse")
        val a by pulseTransition.animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse),
            label = "up_next_alpha"
        )
        a
    } else {
        0.9f
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (timeline.nodes.isEmpty()) {
            Text(
                text = "No timeline entries available yet.",
                color = TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 12.dp)
            )
            return@Column
        }

        var lastPhase: String? = null
        timeline.nodes.forEachIndexed { idx, node ->
            // Show Era / Phase header when transitioning into a new phase (e.g., Phase 1, Naruto: Shippuden, New Era)
            if (timeline.orderMode == TimelineOrderMode.MY_ORDER && !node.phase.isNullOrBlank() && node.phase != lastPhase) {
                lastPhase = node.phase
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (idx == 0) 2.dp else 10.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Text(
                        text = node.phase.uppercase(),
                        color = accentColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.3.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(1.dp)
                            .background(accentColor.copy(alpha = 0.22f))
                    )
                }
            }

            val isBreakpoint = node.isBreakpoint && timeline.orderMode == TimelineOrderMode.MY_ORDER
            val spineColor = when {
                node.segmentCompleted -> CompletedMint
                node.isUpNext -> FrostCyan
                node.isUpcoming -> WatchlistGold.copy(alpha = 0.65f)
                else -> accentColor.copy(alpha = 0.34f)
            }
            val dotColor = when {
                node.segmentCompleted -> CompletedMint
                node.isUpNext -> FrostCyan
                node.isUpcoming -> WatchlistGold
                node.canonClass.isPureFiller -> WatchlistGold.copy(alpha = 0.7f)
                else -> TextTertiary
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Vertical glowing filament spine
                Box(
                    modifier = Modifier
                        .width(22.dp)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxSize()
                            .background(spineColor.copy(alpha = if (node.segmentCompleted) 0.75f else 0.38f))
                    )
                    if (node.isUpNext && !tier.reducedMotion) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .alpha(pulseAlpha * 0.45f)
                                .clip(CircleShape)
                                .background(FrostCyan)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(if (node.isUpNext) 10.dp else 8.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }

                // Subtle connector indent for breakpoint/interlude movie cards
                if (isBreakpoint) {
                    Box(
                        modifier = Modifier
                            .width(12.dp)
                            .height(2.dp)
                            .background(spineColor.copy(alpha = 0.48f))
                    )
                    Spacer(Modifier.width(4.dp))
                } else {
                    Spacer(Modifier.width(6.dp))
                }

                val isSymbolicUpcoming = node.isUpcoming && com.example.domain.SeasonPartConsolidator.isSymbolicPlaceholderId(node.providerId)
                val displayTitle = remember(node.nodeId, node.title, node.segmentCompleted, node.isUpcoming, timeline.nodes.size) {
                    com.example.domain.SeasonPartConsolidator.displayTitleForNode(node, timeline.nodes)
                }
                StoryNodeCard(
                    node = node,
                    displayTitle = displayTitle,
                    accentColor = accentColor,
                    isIndentedBreakpoint = isBreakpoint,
                    isClickable = !isSymbolicUpcoming,
                    onClick = {
                        if (!isSymbolicUpcoming) {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            onOpenNodeDetails(node)
                        }
                    },
                    onMarkWatched = if (node.isUpcoming) null else onMarkNodeWatched?.let { cb ->
                        {
                            haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                            cb(node)
                        }
                    },
                    onJumpToEnd = if (onJumpToEpisode != null && node.localItemId != null && node.episodeEnd != null && !node.isUpcoming && !node.segmentCompleted) {
                        {
                            haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                            onJumpToEpisode(node.localItemId, node.episodeEnd)
                        }
                    } else null,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Subtle collapsed filler footer when filler specials/movies are hidden
        if (timeline.hiddenFillerNodeCount > 0 && timeline.orderMode == TimelineOrderMode.MY_ORDER) {
            Surface(
                onClick = {
                    if (onShowFiller != null) {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        onShowFiller()
                    }
                },
                shape = RoundedCornerShape(999.dp),
                color = OnyxRaised,
                border = BorderStroke(1.dp, WatchlistGold.copy(alpha = 0.35f)),
                modifier = Modifier
                    .padding(start = 28.dp, top = 4.dp)
                    .heightIn(min = 48.dp)
                    .testTag("timeline_show_hidden_filler")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FilterList,
                        contentDescription = null,
                        tint = WatchlistGold,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "${timeline.hiddenFillerNodeCount} filler ${if (timeline.hiddenFillerNodeCount == 1) "entry" else "entries"} hidden · Show",
                        color = WatchlistGold,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun StoryNodeCard(
    node: StoryTimelineNode,
    displayTitle: String,
    accentColor: Color,
    isIndentedBreakpoint: Boolean,
    isClickable: Boolean,
    onClick: () -> Unit,
    onMarkWatched: (() -> Unit)?,
    onJumpToEnd: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val borderAccent = when {
        node.isCurrentDetail -> FrostCyan
        node.isUpNext -> FrostCyan.copy(alpha = 0.72f)
        node.segmentCompleted -> CompletedMint.copy(alpha = 0.38f)
        isIndentedBreakpoint -> accentColor.copy(alpha = 0.42f)
        else -> null
    }
    val aurora = when {
        node.isUpNext -> FrostCyan
        node.isCurrentDetail -> FrostCyan
        node.segmentCompleted -> CompletedMint
        else -> null
    }

    SpatialGlassSurface(
        modifier = modifier
            .then(if (borderAccent != null) Modifier.border(1.dp, borderAccent, RoundedCornerShape(16.dp)) else Modifier)
            .then(if (isClickable) Modifier.clickable(onClick = onClick) else Modifier)
            .testTag("timeline_node_${node.providerId}"),
        shape = RoundedCornerShape(16.dp),
        auroraAccent = aurora
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isIndentedBreakpoint && !node.breakpointNote.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PauseCircleOutline,
                        contentDescription = null,
                        tint = FrostCyan,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = node.breakpointNote,
                        color = FrostCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.width(if (isIndentedBreakpoint) 40.dp else 46.dp)) {
                    NovaPosterImage(
                        title = node.title,
                        posterUrlOrPath = node.posterUrl,
                        accentHexA = node.accentHex,
                        accentHexB = null,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (node.segmentCompleted) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(3.dp)
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(VoidBlack.copy(alpha = 0.85f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Completed",
                                tint = CompletedMint,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    } else if (node.isUpcoming) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(3.dp)
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(VoidBlack.copy(alpha = 0.85f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Upcoming",
                                tint = WatchlistGold,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    // Compact status & format chips row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (node.isCurrentDetail) {
                            TinyTagPill(label = "NOW", color = FrostCyan, filled = true)
                        } else if (node.isUpNext) {
                            TinyTagPill(label = "UP NEXT", color = FrostCyan, filled = false)
                        }
                        TinyTagPill(
                            label = node.formatBadge.uppercase(),
                            color = if (node.isUpcoming) WatchlistGold else TextSecondary,
                            filled = false
                        )
                        if (node.canonClass == StoryCanonClass.FILLER) {
                            TinyTagPill(label = "FILLER", color = WatchlistGold, filled = false)
                        } else if (node.canonClass == StoryCanonClass.ANIME_CANON) {
                            TinyTagPill(label = "ANIME CANON", color = CompletedMint, filled = false)
                        }
                    }

                    Text(
                        text = displayTitle,
                        color = PureWhite,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isIndentedBreakpoint) 13.sp else 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    val metaLine = buildString {
                        node.rangeLabel?.let { append(it) }
                        val releaseBadge = TimelineSyncEngine.formatReleaseBadge(node.releaseDate, node.isUpcoming)
                        if (!releaseBadge.isNullOrBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(releaseBadge)
                        }
                        if (!node.isUpcoming && node.isMovieOrSpecial && node.runtimeMin != null && node.runtimeMin > 0) {
                            if (isNotEmpty()) append(" · ")
                            append(NovaTextUtils.formatMinutesCompact(node.runtimeMin))
                        }
                        if (node.nextAiringAt != null) {
                            if (isNotEmpty()) append(" · ")
                            append(NovaTextUtils.formatRelativeCountdown(node.nextAiringAt))
                        }
                    }
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            color = if (node.isUpcoming) WatchlistGold else TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val multiSeasonLabel = if (!node.isMovieOrSpecial && (node.totalSeasons ?: 0) > 1) {
                        val epTotal = node.wholeSeriesTotalEpisodes
                        if (epTotal != null && epTotal > 0) "${node.totalSeasons} seasons · $epTotal ep total"
                        else "${node.totalSeasons} seasons"
                    } else null

                    val canonLine = buildString {
                        if (multiSeasonLabel != null) {
                            append(multiSeasonLabel)
                        } else if (node.canonEpisodesInSegment != null && !node.isMovieOrSpecial) {
                            append("${node.canonEpisodesInSegment} canon ep")
                            if (node.skippedFillerCount > 0) {
                                append(" (${node.skippedFillerCount} filler skipped)")
                            }
                        } else if (node.isUpcoming) {
                            append(if (node.releaseDate.isBlank()) "Upcoming · TBA · Locked to Plan" else "Unreleased · Locked to Plan")
                        } else if (node.segmentCompleted) {
                            append("Completed in Vault")
                        }
                    }
                    if (canonLine.isNotBlank()) {
                        Text(
                            text = canonLine,
                            color = if (node.segmentCompleted) CompletedMint else TextTertiary,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Progress bar for active multi-episode segments tracked in Vault
            if (!node.isMovieOrSpecial && node.isInVault && !node.isUpcoming) {
                val start = (node.episodeStart ?: 1).coerceAtLeast(1)
                val end = node.episodeEnd ?: node.totalEpisodes ?: start
                val span = (end - start + 1).coerceAtLeast(1)
                val doneInSeg = ((node.currentProgress - start + 1).coerceIn(0, span)).toFloat()
                val frac = if (node.segmentCompleted) 1f else (doneInSeg / span.toFloat()).coerceIn(0f, 1f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(GlassFillBright)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(frac)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (node.segmentCompleted) CompletedMint else FrostCyan)
                        )
                    }
                    Text(
                        text = if (node.segmentCompleted) "Done" else "Ep ${node.currentProgress}/$end",
                        color = if (node.segmentCompleted) CompletedMint else FrostCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (node.isUpcoming) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = WatchlistGold.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, WatchlistGold.copy(alpha = 0.44f)),
                        modifier = Modifier.testTag("timeline_upcoming_pill_${node.providerId}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Unreleased title",
                                tint = WatchlistGold,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "UPCOMING",
                                color = WatchlistGold,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp
                            )
                        }
                    }
                }
            } else if (!node.segmentCompleted && (onJumpToEnd != null || onMarkWatched != null)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onJumpToEnd != null && node.episodeEnd != null) {
                        Surface(
                            onClick = onJumpToEnd,
                            shape = RoundedCornerShape(999.dp),
                            color = FrostCyan.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, FrostCyan.copy(alpha = 0.42f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("timeline_jump_${node.providerId}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = FrostCyan, modifier = Modifier.size(15.dp))
                                Text("Mark to Ep ${node.episodeEnd}", color = FrostCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else if (onMarkWatched != null) {
                        Surface(
                            onClick = onMarkWatched,
                            shape = RoundedCornerShape(999.dp),
                            color = if (node.isInVault) CompletedMint.copy(alpha = 0.14f) else GlassFillBright,
                            border = BorderStroke(1.dp, if (node.isInVault) CompletedMint.copy(alpha = 0.42f) else GlassBorder),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("timeline_action_${node.providerId}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = if (node.isInVault) "Mark Watched" else "Add to Vault",
                                    color = if (node.isInVault) CompletedMint else TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TinyTagPill(label: String, color: Color, filled: Boolean) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (filled) color else color.copy(alpha = 0.12f),
        border = if (filled) null else BorderStroke(0.5.dp, color.copy(alpha = 0.36f))
    ) {
        Text(
            text = label,
            color = if (filled) VoidBlack else color,
            fontSize = 8.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}
