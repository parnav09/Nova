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
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.minimumInteractiveComponentSize
import com.example.domain.CanonMode
import com.example.domain.NovaTextUtils
import com.example.domain.ResolvedStoryTimeline
import com.example.domain.StoryCanonClass
import com.example.domain.StoryTimelineNode
import com.example.domain.TimelineOrderMode
import com.example.domain.TimelineSyncEngine
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.SlidingSegmentedControl
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold

/** Per-hub step filter inside expanded franchise timelines. */
enum class TimelineStepFilter(val key: String, val label: String) {
    ALL("all", "All"),
    UNWATCHED("unwatched", "Unwatched"),
    COMPLETED("completed", "Completed")
}

/**
 * Shared control header for Details Franchise Timeline sheet.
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
                    val accent = if (isCanonOnly) FrostCyan else WatchlistGold
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 48.dp)
                            .drawBehind {
                                val pillH = 28.dp.toPx().coerceAtMost(size.height)
                                val pillTop = (size.height - pillH) / 2f
                                val corner = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                                val stroke = 0.75.dp.toPx()
                                drawRoundRect(
                                    color = accent.copy(alpha = 0.12f),
                                    topLeft = Offset(0f, pillTop),
                                    size = Size(size.width, pillH),
                                    cornerRadius = corner
                                )
                                drawRoundRect(
                                    color = accent.copy(alpha = 0.38f),
                                    topLeft = Offset(stroke / 2f, pillTop + stroke / 2f),
                                    size = Size((size.width - stroke).coerceAtLeast(0f), (pillH - stroke).coerceAtLeast(0f)),
                                    cornerRadius = corner,
                                    style = Stroke(width = stroke)
                                )
                            }
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                onToggleFiller()
                            }
                            .padding(horizontal = 10.dp)
                            .testTag("${tagPrefix}_filler_toggle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (isCanonOnly) Icons.Rounded.AutoAwesome else Icons.Rounded.FilterList,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (isCanonOnly) "Canon Only" else "Include Filler",
                                color = accent,
                                fontFamily = InterFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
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
                        color = TextTertiary,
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
 * with a refined hairline filament spine (Mint completed, pulsing Frost Cyan up next, Gold upcoming).
 */
@Composable
fun StoryTimelineRail(
    timeline: ResolvedStoryTimeline,
    accentColor: Color,
    onOpenNodeDetails: (StoryTimelineNode) -> Unit,
    onMarkNodeWatched: ((StoryTimelineNode) -> Unit)? = null,
    onJumpToEpisode: ((String, Int) -> Unit)? = null,
    onShowFiller: (() -> Unit)? = null,
    onResetFilters: (() -> Unit)? = null,
    stepFilter: TimelineStepFilter = TimelineStepFilter.ALL,
    remindedKeys: Set<String> = emptySet(),
    onToggleRemindMe: ((StoryTimelineNode) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val filteredNodes = remember(timeline.nodes, stepFilter) {
        when (stepFilter) {
            TimelineStepFilter.ALL -> timeline.nodes
            TimelineStepFilter.UNWATCHED -> timeline.nodes.filter { !it.segmentCompleted }
            TimelineStepFilter.COMPLETED -> timeline.nodes.filter { it.segmentCompleted }
        }
    }
    val shouldPulse = filteredNodes.any { it.isUpNext } &&
        !tier.reducedMotion &&
        tier.activeTier != com.example.ui.theme.PerformanceTier.ECO_VAULT
    val pulseAlpha = if (shouldPulse) {
        val pulseTransition = rememberInfiniteTransition(label = "up_next_pulse")
        val a by pulseTransition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(tween(1050), RepeatMode.Reverse),
            label = "up_next_alpha"
        )
        a
    } else {
        0.85f
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (filteredNodes.isEmpty()) {
            val isContentFiltered = stepFilter == TimelineStepFilter.ALL &&
                timeline.contentFilter.isCustomizedFor(timeline.mediaProfile)
            val emptyMsg = when {
                isContentFiltered -> com.example.domain.TimelineContentClassifier.emptyStateMessage(
                    timeline.contentFilter,
                    timeline.mediaProfile
                )
                stepFilter == TimelineStepFilter.UNWATCHED -> "All visible steps are completed."
                stepFilter == TimelineStepFilter.COMPLETED -> "No completed steps yet."
                else -> "No timeline entries available yet."
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF0E1017))
                    .border(0.75.dp, Color(0x1CFFFFFF), RoundedCornerShape(14.dp))
                    .padding(horizontal = 18.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = emptyMsg,
                    color = TextSecondary,
                    fontFamily = InterFontFamily,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
                if (isContentFiltered && onResetFilters != null) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                onResetFilters()
                            }
                            .drawBehind {
                                val visH = 30.dp.toPx().coerceAtMost(size.height)
                                val top = (size.height - visH) / 2f
                                val cr = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                                drawRoundRect(
                                    color = FrostCyan.copy(alpha = 0.10f),
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, visH),
                                    cornerRadius = cr
                                )
                                drawRoundRect(
                                    color = FrostCyan.copy(alpha = 0.34f),
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, visH),
                                    cornerRadius = cr,
                                    style = Stroke(width = 0.75.dp.toPx())
                                )
                            }
                            .padding(horizontal = 14.dp)
                            .testTag("timeline_empty_reset_filters"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Reset defaults",
                            color = FrostCyan,
                            fontFamily = InterFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            return@Column
        }

        var lastPhase: String? = null
        filteredNodes.forEachIndexed { idx, node ->
            // Show Era / Phase header when transitioning into a new phase
            if (timeline.orderMode == TimelineOrderMode.MY_ORDER && !node.phase.isNullOrBlank() && node.phase != lastPhase) {
                lastPhase = node.phase
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, top = if (idx == 0) 2.dp else 8.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.85f))
                    )
                    Text(
                        text = node.phase.uppercase(),
                        color = TextSecondary,
                        fontFamily = InterFontFamily,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(0.75.dp)
                            .background(Color(0x18FFFFFF))
                    )
                }
            }

            val isBreakpoint = node.isBreakpoint && timeline.orderMode == TimelineOrderMode.MY_ORDER
            val spineColor = when {
                node.segmentCompleted -> CompletedMint.copy(alpha = 0.52f)
                node.isUpNext -> FrostCyan.copy(alpha = 0.65f)
                node.isUpcoming -> WatchlistGold.copy(alpha = 0.42f)
                else -> Color(0x22FFFFFF)
            }
            val dotColor = when {
                node.segmentCompleted -> CompletedMint.copy(alpha = 0.9f)
                node.isUpNext -> FrostCyan
                node.isUpcoming -> WatchlistGold.copy(alpha = 0.88f)
                node.canonClass.isPureFiller -> WatchlistGold.copy(alpha = 0.58f)
                else -> TextTertiary
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Refined hairline filament spine
                Box(
                    modifier = Modifier
                        .width(18.dp)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(1.5.dp)
                            .fillMaxSize()
                            .background(spineColor)
                    )
                    if (node.isUpNext && !tier.reducedMotion) {
                        Box(
                            modifier = Modifier
                                .size(13.dp)
                                .alpha(pulseAlpha * 0.4f)
                                .clip(CircleShape)
                                .background(FrostCyan)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(if (node.isUpNext) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }

                // Subtle connector indent for breakpoint/interlude movie cards
                if (isBreakpoint) {
                    Box(
                        modifier = Modifier
                            .width(10.dp)
                            .height(1.dp)
                            .background(spineColor)
                    )
                    Spacer(Modifier.width(4.dp))
                } else {
                    Spacer(Modifier.width(5.dp))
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
                    isReminded = node.canonicalKey in remindedKeys,
                    onToggleRemindMe = if (node.isUpcoming && onToggleRemindMe != null) {
                        {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            onToggleRemindMe(node)
                        }
                    } else null,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Subtle collapsed optional-extras footer when extras/fillers are hidden
        val hiddenCount = maxOf(timeline.hiddenExtraNodeCount, timeline.hiddenFillerNodeCount)
        if (stepFilter != TimelineStepFilter.COMPLETED &&
            hiddenCount > 0 &&
            timeline.orderMode == TimelineOrderMode.MY_ORDER
        ) {
            val footerLabel = if (timeline.hiddenExtraNodeCount > timeline.hiddenFillerNodeCount) {
                "$hiddenCount ${if (hiddenCount == 1) "extra" else "extras"} hidden · Add"
            } else {
                "$hiddenCount filler hidden · Add"
            }
            Box(
                modifier = Modifier
                    .padding(start = 22.dp, top = 2.dp)
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .drawBehind {
                        val pillH = 28.dp.toPx().coerceAtMost(size.height)
                        val pillTop = (size.height - pillH) / 2f
                        val corner = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                        val stroke = 0.75.dp.toPx()
                        drawRoundRect(
                            color = Color(0xFF101118),
                            topLeft = Offset(0f, pillTop),
                            size = Size(size.width, pillH),
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            color = Color(0x32C9D1DC),
                            topLeft = Offset(stroke / 2f, pillTop + stroke / 2f),
                            size = Size((size.width - stroke).coerceAtLeast(0f), (pillH - stroke).coerceAtLeast(0f)),
                            cornerRadius = corner,
                            style = Stroke(width = stroke)
                        )
                    }
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = onShowFiller != null) {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        onShowFiller?.invoke()
                    }
                    .padding(horizontal = 10.dp)
                    .testTag("timeline_show_hidden_filler"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FilterList,
                        contentDescription = null,
                        tint = Color(0xFFC9D1DC),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = footerLabel,
                        color = Color(0xFFD5DCE8),
                        fontFamily = InterFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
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
    isReminded: Boolean = false,
    onToggleRemindMe: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(12.dp)
    val borderColor = when {
        node.isCurrentDetail -> FrostCyan.copy(alpha = 0.55f)
        node.isUpNext -> FrostCyan.copy(alpha = 0.36f)
        node.segmentCompleted -> CompletedMint.copy(alpha = 0.18f)
        isIndentedBreakpoint -> Color(0x1CFFFFFF)
        else -> Color(0x14FFFFFF)
    }
    val surfaceBg = when {
        node.isCurrentDetail || node.isUpNext -> Color(0xFF12151E)
        isIndentedBreakpoint -> Color(0xFF0D0E14)
        else -> Color(0xFF0F1016)
    }

    Box(
        modifier = modifier
            .clip(cardShape)
            .background(surfaceBg)
            .border(0.75.dp, borderColor, cardShape)
            .then(if (isClickable) Modifier.clickable(onClick = onClick) else Modifier)
            .testTag("timeline_node_${node.providerId}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (isIndentedBreakpoint && !node.breakpointNote.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PauseCircleOutline,
                        contentDescription = null,
                        tint = FrostCyan.copy(alpha = 0.78f),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = node.breakpointNote,
                        color = TextSecondary,
                        fontFamily = InterFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(if (isIndentedBreakpoint) 38.dp else 42.dp)
                        .height(if (isIndentedBreakpoint) 57.dp else 63.dp)
                ) {
                    NovaPosterImage(
                        title = node.title,
                        posterUrlOrPath = node.posterUrl,
                        accentHexA = node.accentHex,
                        accentHexB = null,
                        aspectRatioValue = 2f / 3f,
                        shape = RoundedCornerShape(8.dp),
                        targetWidthPx = 180,
                        targetHeightPx = 270,
                        onPrimaryLoadFailed = {
                            if (node.posterUrl.isNullOrBlank()) {
                                // Node poster missing: surface recovery handled by parent backfill
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    if (node.segmentCompleted) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(2.dp)
                                .size(15.dp)
                                .clip(CircleShape)
                                .background(VoidBlack.copy(alpha = 0.88f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Completed",
                                tint = CompletedMint,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    } else if (node.isUpcoming) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(2.dp)
                                .size(15.dp)
                                .clip(CircleShape)
                                .background(VoidBlack.copy(alpha = 0.88f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Upcoming",
                                tint = WatchlistGold,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (node.isCurrentDetail) {
                            TinyTagPill(label = "NOW", color = FrostCyan, filled = true)
                        } else if (node.isUpNext) {
                            TinyTagPill(label = "UP NEXT", color = FrostCyan, filled = false)
                        }
                        val fmtUpper = node.formatBadge.uppercase()
                        val exactExtra = node.extraBadgeLabel
                            ?: when {
                                node.canonClass == StoryCanonClass.FILLER -> "FILLER"
                                node.canonClass == StoryCanonClass.ANIME_CANON -> "ANIME CANON"
                                else -> null
                            }
                        if (exactExtra == null || !exactExtra.equals(fmtUpper, ignoreCase = true)) {
                            TinyTagPill(
                                label = fmtUpper,
                                color = if (node.isUpcoming) WatchlistGold else TextSecondary,
                                filled = false
                            )
                        }
                        if (!exactExtra.isNullOrBlank()) {
                            val badgeColor = when (exactExtra.uppercase()) {
                                "FILLER" -> WatchlistGold
                                "ANIME CANON" -> CompletedMint
                                "OVA", "OAD" -> FrostCyan
                                "ONA" -> Color(0xFF9FB8FF)
                                "SPECIAL", "RECAP" -> ChampagneGold
                                "SHORT" -> Color(0xFFC9D1DC)
                                "ONE-SHOT", "SIDE STORY", "SPIN-OFF" -> Color(0xFFCDB4FF)
                                else -> TextSecondary
                            }
                            TinyTagPill(label = exactExtra.uppercase(), color = badgeColor, filled = false)
                        }
                    }

                    Text(
                        text = displayTitle,
                        color = if (node.segmentCompleted) TextPrimary.copy(alpha = 0.88f) else PureWhite,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = if (isIndentedBreakpoint) 12.5.sp else 13.5.sp,
                        lineHeight = 17.sp,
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
                            color = if (node.isUpcoming) WatchlistGold.copy(alpha = 0.9f) else TextTertiary,
                            fontFamily = InterFontFamily,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val multiSeasonLabel = if (!node.isMovieOrSpecial && (node.totalSeasons ?: 0) > 1) {
                        val epTotal = node.wholeSeriesTotalEpisodes
                        if (epTotal != null && epTotal > 0) "${node.totalSeasons} seasons · $epTotal ep"
                        else "${node.totalSeasons} seasons"
                    } else null

                    val canonLine = buildString {
                        if (multiSeasonLabel != null) {
                            append(multiSeasonLabel)
                        } else if (node.canonEpisodesInSegment != null && !node.isMovieOrSpecial) {
                            append("${node.canonEpisodesInSegment} canon ep")
                            if (node.skippedFillerCount > 0) {
                                append(" · ${node.skippedFillerCount} skipped")
                            }
                        } else if (node.isUpcoming) {
                            append(if (node.releaseDate.isBlank()) "TBA · Locked to Plan" else "Unreleased · Locked to Plan")
                        } else if (node.segmentCompleted) {
                            append("Completed in Vault")
                        }
                    }
                    if (canonLine.isNotBlank()) {
                        Text(
                            text = canonLine,
                            color = if (node.segmentCompleted) CompletedMint.copy(alpha = 0.78f) else TextTertiary,
                            fontFamily = InterFontFamily,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Slim progress bar for active multi-episode segments tracked in Vault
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
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x16FFFFFF))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(frac)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (node.segmentCompleted) CompletedMint.copy(alpha = 0.85f) else FrostCyan)
                        )
                    }
                    Text(
                        text = if (node.segmentCompleted) "Done" else "Ep ${node.currentProgress}/$end",
                        color = if (node.segmentCompleted) CompletedMint.copy(alpha = 0.88f) else FrostCyan,
                        fontFamily = InterFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (node.isUpcoming) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val statusText = node.releaseStatusLabel?.takeIf { it.isNotBlank() } ?: "UPCOMING"
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = WatchlistGold.copy(alpha = 0.10f),
                        border = BorderStroke(0.5.dp, WatchlistGold.copy(alpha = 0.30f)),
                        modifier = Modifier.testTag("timeline_upcoming_pill_${node.providerId}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Unreleased title",
                                tint = WatchlistGold.copy(alpha = 0.9f),
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = statusText,
                                color = WatchlistGold.copy(alpha = 0.92f),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp
                            )
                        }
                    }
                    if (onToggleRemindMe != null) {
                        val remindAccent = if (isReminded) FrostCyan else TextSecondary
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 48.dp)
                                .drawBehind {
                                    val pillH = 26.dp.toPx().coerceAtMost(size.height)
                                    val pillTop = (size.height - pillH) / 2f
                                    val corner = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                                    val sw = 0.75.dp.toPx()
                                    drawRoundRect(
                                        color = if (isReminded) FrostCyan.copy(alpha = 0.14f) else Color(0xFF141722),
                                        topLeft = Offset(0f, pillTop),
                                        size = Size(size.width, pillH),
                                        cornerRadius = corner
                                    )
                                    drawRoundRect(
                                        color = if (isReminded) FrostCyan.copy(alpha = 0.42f) else Color(0x28FFFFFF),
                                        topLeft = Offset(sw / 2f, pillTop + sw / 2f),
                                        size = Size((size.width - sw).coerceAtLeast(0f), (pillH - sw).coerceAtLeast(0f)),
                                        cornerRadius = corner,
                                        style = Stroke(width = sw)
                                    )
                                }
                                .clip(RoundedCornerShape(7.dp))
                                .clickable(onClick = onToggleRemindMe)
                                .padding(horizontal = 9.dp)
                                .testTag("timeline_remind_${node.providerId}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isReminded) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                                    contentDescription = if (isReminded) "Reminder active" else "Remind me",
                                    tint = remindAccent,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = if (isReminded) "Reminded" else "Remind Me",
                                    color = remindAccent,
                                    fontFamily = InterFontFamily,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            } else if (!node.segmentCompleted && (onJumpToEnd != null || onMarkWatched != null)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onJumpToEnd != null && node.episodeEnd != null) {
                        CompactNodeActionChip(
                            label = "Mark to Ep ${node.episodeEnd}",
                            accent = FrostCyan,
                            showPlayIcon = true,
                            testTagValue = "timeline_jump_${node.providerId}",
                            onClick = onJumpToEnd
                        )
                    } else if (onMarkWatched != null) {
                        CompactNodeActionChip(
                            label = if (node.isInVault) "Mark Watched" else "Add to Vault",
                            accent = if (node.isInVault) CompletedMint else ChampagneGold,
                            showPlayIcon = false,
                            testTagValue = "timeline_action_${node.providerId}",
                            onClick = onMarkWatched
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactNodeActionChip(
    label: String,
    accent: Color,
    showPlayIcon: Boolean,
    testTagValue: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .drawBehind {
                val pillH = 28.dp.toPx().coerceAtMost(size.height)
                val pillTop = (size.height - pillH) / 2f
                val corner = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                val stroke = 0.75.dp.toPx()
                drawRoundRect(
                    color = accent.copy(alpha = 0.11f),
                    topLeft = Offset(0f, pillTop),
                    size = Size(size.width, pillH),
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = accent.copy(alpha = 0.32f),
                    topLeft = Offset(stroke / 2f, pillTop + stroke / 2f),
                    size = Size((size.width - stroke).coerceAtLeast(0f), (pillH - stroke).coerceAtLeast(0f)),
                    cornerRadius = corner,
                    style = Stroke(width = stroke)
                )
            }
            .clip(RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .testTag(testTagValue),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (showPlayIcon) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = accent, modifier = Modifier.size(13.dp))
            }
            Text(
                text = label,
                color = accent,
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TinyTagPill(label: String, color: Color, filled: Boolean) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (filled) color else color.copy(alpha = 0.09f))
            .then(
                if (filled) Modifier else Modifier.border(0.5.dp, color.copy(alpha = 0.24f), RoundedCornerShape(5.dp))
            )
            .padding(horizontal = 5.dp, vertical = 1.5.dp)
    ) {
        Text(
            text = label,
            color = if (filled) VoidBlack else color,
            fontFamily = InterFontFamily,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.55.sp,
            maxLines = 1
        )
    }
}
