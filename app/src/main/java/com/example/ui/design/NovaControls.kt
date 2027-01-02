package com.example.ui.design

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Precision
import coil.size.Scale
import coil.size.Size as CoilSize
import com.example.domain.EmblemKind
import com.example.domain.PosterUrlUpgrader
import com.example.domain.SmartIdentityEngine
import com.example.ui.theme.BrightScrim
import com.example.ui.theme.EcoBorder
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.ScrimDim
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WheelActiveStyle
import com.example.ui.theme.WheelNeighborStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.util.lerp
import java.io.File
import kotlin.math.abs

/** Shared flagship cubic-bezier easing for crisp, snappy 120fps tab & section transitions. */
val NovaTabEase = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
const val NovaTabEnterMs = 190
const val NovaTabExitMs = 125

/**
 * Media/Category filter chip row with a single continuous GPU-accelerated sliding pill indicator
 * (`drawRoundRect` with spring-interpolated float bounds — zero layout re-measurement or corner stretch).
 */
@Composable
fun MediaFilterChipRow(
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val chipBounds = remember { mutableStateMapOf<String, Pair<Float, Float>>() } // key -> (leftPx, widthPx)
    val activeBounds = chipBounds[selectedKey]
    val hasBounds = activeBounds != null

    val pillSpring = remember(tier.effectiveMotionTier) {
        tier.motionSpec<Float>()
    }
    val targetLeft = activeBounds?.first ?: 0f
    val targetWidth = activeBounds?.second ?: 0f
    val animatedLeft by animateFloatAsState(
        targetValue = targetLeft,
        animationSpec = pillSpring,
        label = "chip_pill_left"
    )
    val animatedWidth by animateFloatAsState(
        targetValue = targetWidth,
        animationSpec = pillSpring,
        label = "chip_pill_width"
    )
    val pillAlpha by animateFloatAsState(
        targetValue = if (hasBounds) 1f else 0f,
        animationSpec = tween(140, easing = NovaTabEase),
        label = "chip_pill_alpha"
    )

    // Gently keep the newly selected chip framed inside the viewport without abrupt jumps
    LaunchedEffect(selectedKey, activeBounds) {
        val bounds = activeBounds ?: return@LaunchedEffect
        val padPx = with(density) { 24.dp.toPx() }
        val chipLeft = bounds.first
        val chipRight = bounds.first + bounds.second
        val viewLeft = scrollState.value.toFloat()
        val viewportWidth = scrollState.viewportSize.toFloat()
        if (viewportWidth <= 0f) return@LaunchedEffect
        val targetScroll = when {
            chipLeft - padPx < viewLeft -> (chipLeft - padPx).coerceAtLeast(0f)
            chipRight + padPx > viewLeft + viewportWidth ->
                (chipRight + padPx - viewportWidth).coerceAtMost(scrollState.maxValue.toFloat())
            else -> null
        }
        if (targetScroll != null) {
            scrollState.animateScrollTo(targetScroll.toInt(), tween(220, easing = NovaTabEase))
        }
    }

    val strokePx = with(density) { 1.dp.toPx() }
    val visualHeightPx = with(density) { if (compact) 34.dp.toPx() else 0f }
    val compactCornerPx = with(density) { 10.dp.toPx() }
    val fillActive = if (compact) FrostCyan.copy(alpha = 0.12f) else FrostCyan.copy(alpha = 0.18f)
    val borderActive = if (compact) FrostCyan.copy(alpha = 0.38f) else FrostCyan.copy(alpha = 0.65f)
    val fillInactive = if (compact) Color(0xFF0F1016) else Color(0xFF111116)
    val borderInactive = if (compact) Color(0x16FFFFFF) else GlassBorder

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(start = 16.dp, end = if (compact) 24.dp else 16.dp)
            .drawBehind {
                if (pillAlpha > 0.01f && animatedWidth > 1f) {
                    val pillH = if (compact) visualHeightPx.coerceAtMost(size.height) else size.height
                    val pillTop = (size.height - pillH) / 2f
                    val corner = if (compact) {
                        CornerRadius(compactCornerPx, compactCornerPx)
                    } else {
                        CornerRadius(pillH / 2f, pillH / 2f)
                    }
                    drawRoundRect(
                        color = fillActive.copy(alpha = fillActive.alpha * pillAlpha),
                        topLeft = Offset(animatedLeft, pillTop),
                        size = Size(animatedWidth, pillH),
                        cornerRadius = corner
                    )
                    drawRoundRect(
                        color = borderActive.copy(alpha = borderActive.alpha * pillAlpha),
                        topLeft = Offset(animatedLeft + strokePx / 2f, pillTop + strokePx / 2f),
                        size = Size((animatedWidth - strokePx).coerceAtLeast(0f), (pillH - strokePx).coerceAtLeast(0f)),
                        cornerRadius = corner,
                        style = Stroke(width = strokePx)
                    )
                }
            },
        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEach { (key, label) ->
            val selected = key == selectedKey
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val fg by animateColorAsState(
                targetValue = if (selected) (if (compact) PureWhite else FrostCyan) else TextSecondary,
                animationSpec = tween(160, easing = NovaTabEase),
                label = "media_chip_fg"
            )
            val borderAlpha by animateFloatAsState(
                targetValue = if (selected) 0f else 1f,
                animationSpec = tween(140, easing = NovaTabEase),
                label = "media_chip_inactive_border"
            )

            Box(
                modifier = Modifier
                    .onGloballyPositioned { coords ->
                        val left = coords.positionInParent().x
                        val w = coords.size.width.toFloat()
                        val prev = chipBounds[key]
                        if (prev == null || abs(prev.first - left) > 0.5f || abs(prev.second - w) > 0.5f) {
                            chipBounds[key] = left to w
                        }
                    }
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .tactilePressScale(pressed, pressedScale = 0.94f)
                    .clip(RoundedCornerShape(if (compact) 10.dp else 999.dp))
                    .drawBehind {
                        if (borderAlpha > 0.01f) {
                            val pillH = if (compact) visualHeightPx.coerceAtMost(size.height) else size.height
                            val pillTop = (size.height - pillH) / 2f
                            val corner = if (compact) {
                                CornerRadius(compactCornerPx, compactCornerPx)
                            } else {
                                CornerRadius(pillH / 2f, pillH / 2f)
                            }
                            drawRoundRect(
                                color = fillInactive.copy(alpha = borderAlpha),
                                topLeft = Offset(0f, pillTop),
                                size = Size(size.width, pillH),
                                cornerRadius = corner
                            )
                            drawRoundRect(
                                color = borderInactive.copy(alpha = borderInactive.alpha * borderAlpha),
                                topLeft = Offset(strokePx / 2f, pillTop + strokePx / 2f),
                                size = Size((size.width - strokePx).coerceAtLeast(0f), (pillH - strokePx).coerceAtLeast(0f)),
                                cornerRadius = corner,
                                style = Stroke(width = strokePx)
                            )
                        }
                    }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null
                    ) {
                        if (key != selectedKey) {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        }
                        onSelect(key)
                    }
                    .padding(horizontal = if (compact) 13.dp else 16.dp, vertical = if (compact) 0.dp else 10.dp)
                    .testTag("media_chip_$key"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = fg,
                    fontFamily = InterFontFamily,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = if (compact) 12.5.sp else 13.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Reusable spring-driven Sliding Segmented Control using zero-layout-pass GPU `drawRoundRect`
 * so switching inner tabs (Timelines/Tags, Release/My Order, Performance Tier, Toast Speed)
 * glides smoothly at 60-120fps with subtle selection() haptics.
 */
@Composable
fun <T> SlidingSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    accentColor: Color = FrostCyan,
    containerColor: Color = OnyxRaised,
    tagPrefix: String = "segment"
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val density = LocalDensity.current
    val selectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val count = options.size.coerceAtLeast(1)

    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = tier.motionSpec(),
        label = "sliding_seg_idx"
    )
    val strokePx = with(density) { 1.dp.toPx() }
    val fillActive = accentColor.copy(alpha = 0.20f)
    val borderActive = accentColor.copy(alpha = 0.58f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(containerColor)
            .border(1.dp, GlassBorder, RoundedCornerShape(999.dp))
            .padding(4.dp)
            .drawBehind {
                val segWidth = size.width / count.toFloat()
                val left = segWidth * animatedIndex
                val corner = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    color = fillActive,
                    topLeft = Offset(left, 0f),
                    size = Size(segWidth, size.height),
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = borderActive,
                    topLeft = Offset(left + strokePx / 2f, strokePx / 2f),
                    size = Size((segWidth - strokePx).coerceAtLeast(0f), (size.height - strokePx).coerceAtLeast(0f)),
                    cornerRadius = corner,
                    style = Stroke(width = strokePx)
                )
            }
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            options.forEach { (key, label) ->
                val isSelected = key == selected
                val fg by animateColorAsState(
                    targetValue = if (isSelected) accentColor else TextSecondary,
                    animationSpec = tween(180, easing = NovaTabEase),
                    label = "seg_fg"
                )
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = if (compact) 40.dp else 44.dp)
                        .minimumInteractiveComponentSize()
                        .tactilePressScale(pressed, pressedScale = 0.95f)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null
                        ) {
                            if (key != selected) {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            }
                            onSelect(key)
                        }
                        .padding(horizontal = if (compact) 6.dp else 10.dp)
                        .testTag("${tagPrefix}_$key"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = fg,
                        fontFamily = InterFontFamily,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = if (compact) 11.sp else 13.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Expanding Status Chips (Blueprint 2.6, 3.3, 10.2, A-08):
 * Only the active chip displays its label and count ("Watching 12").
 * Inactive chips display vector icon inside a guaranteed 48dp x 48dp touch area.
 */
@Composable
fun ExpandingStatusChipRow(
    statuses: List<String>,
    counts: Map<String, Int>,
    selectedStatus: String,
    isMangaOnly: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        statuses.forEach { status ->
            val active = status == selectedStatus
            val accent = statusAccentColor(status)
            val label = statusDisplayLabel(status, isMangaOnly)
            val count = counts[status] ?: 0
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val bg by animateColorAsState(
                targetValue = if (active) accent.copy(alpha = 0.18f) else Color(0xFF111116),
                animationSpec = tier.motionSpec(),
                label = "status_chip_bg"
            )
            val borderColor by animateColorAsState(
                targetValue = if (active) accent.copy(alpha = 0.65f) else GlassBorder,
                animationSpec = tier.motionSpec(),
                label = "status_chip_border"
            )

            Surface(
                onClick = {
                    if (status != selectedStatus) {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    }
                    onSelect(status)
                },
                interactionSource = interactionSource,
                shape = RoundedCornerShape(999.dp),
                color = bg,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .then(if (active) Modifier.weight(1f, fill = false) else Modifier.widthIn(min = 48.dp))
                    .tactilePressScale(pressed, pressedScale = 0.94f)
                    .testTag("status_chip_$status")
                    .semantics { contentDescription = "$label, $count items" }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = if (active) 14.dp else 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    StatusVectorIcon(
                        status = status,
                        size = 18.dp,
                        tintOverride = if (active) accent else TextSecondary
                    )
                    AnimatedVisibility(
                        visible = active,
                        enter = expandHorizontally(animationSpec = tier.motionSpec()) + fadeIn(tween(tier.morphDurationMs)),
                        exit = shrinkHorizontally(animationSpec = tier.motionSpec()) + fadeOut(tween(120))
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = label,
                                color = accent,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = count.toString(),
                                color = accent.copy(alpha = 0.85f),
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Magnetic Liquid-Morph Status Track for the Plus sheet (Blueprint 3.5, 2.6).
 */
@Composable
fun MagneticStatusTrack(
    options: List<String>,
    selectedStatus: String,
    isManga: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    disabledOptions: Set<String> = emptySet(),
    onDisabledSelect: ((String) -> Unit)? = null
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val selectedIndex = options.indexOf(selectedStatus).coerceAtLeast(0)
    val density = LocalDensity.current
    val strokePx = with(density) { 1.dp.toPx() }
    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = tier.motionSpec(),
        label = "magnetic_indicator_idx"
    )
    val targetAccent = statusAccentColor(selectedStatus)
    val activeColor by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(180, easing = NovaTabEase),
        label = "magnetic_color"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(OnyxRaised)
            .border(1.dp, GlassBorder, RoundedCornerShape(999.dp))
            .padding(4.dp)
            .drawBehind {
                val count = options.size.coerceAtLeast(1)
                val segWidth = size.width / count.toFloat()
                val left = segWidth * animatedIndex
                val corner = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    color = activeColor.copy(alpha = 0.22f),
                    topLeft = Offset(left, 0f),
                    size = Size(segWidth, size.height),
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = activeColor.copy(alpha = 0.55f),
                    topLeft = Offset(left + strokePx / 2f, strokePx / 2f),
                    size = Size((segWidth - strokePx).coerceAtLeast(0f), (size.height - strokePx).coerceAtLeast(0f)),
                    cornerRadius = corner,
                    style = Stroke(width = strokePx)
                )
            }
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            options.forEach { status ->
                val selected = status == selectedStatus
                val isDisabled = status in disabledOptions
                val label = when {
                    status == "watching" && isManga -> "Reading"
                    status == "watching" -> "Watch"
                    status == "watchlist" -> "Plan"
                    status == "completed" -> "Done"
                    status == "onhold" -> "Hold"
                    status == "dropped" -> "Drop"
                    else -> status.replaceFirstChar { it.uppercase() }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            if (isDisabled) {
                                haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                onDisabledSelect?.invoke(status)
                            } else {
                                if (status != selectedStatus) {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                }
                                onSelect(status)
                            }
                        }
                        .testTag("track_status_$status"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = when {
                            isDisabled -> TextSecondary.copy(alpha = 0.36f)
                            selected -> activeColor
                            else -> TextSecondary
                        },
                        fontSize = 12.sp,
                        fontWeight = if (selected && !isDisabled) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * +1 / Counter button with elapsed-time gear shifting (Blueprint 3.3, C-10, C-11):
 * - Single tap fires instant optimistic +1
 * - Hold: first 2 seconds ~1 step / 400ms, then capped at 4 steps / sec (250ms)
 * - Cancels instantaneously on finger lift, touch cancel, or coroutine cancellation
 */
@Composable
fun CounterHoldButton(
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "+1",
    accent: Color = FrostCyan,
    testTag: String = "increment_button",
    contentDescriptionText: String = "Add one episode",
    enabled: Boolean = true,
    isFinalStep: Boolean = false,
    onBlockedClick: (() -> Unit)? = null
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val context = LocalContext.current
    val haptics = remember(context) { NovaHaptics(context) }
    val latestOnIncrement by rememberUpdatedState(onIncrement)
    val latestOnBlockedClick by rememberUpdatedState(onBlockedClick)
    val latestIsFinalStep by rememberUpdatedState(isFinalStep)
    val latestEnabled by rememberUpdatedState(enabled)
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }

    val bgColor by animateColorAsState(
        targetValue = when {
            !enabled -> GlassFillBright.copy(alpha = 0.4f)
            pressed -> accent.copy(alpha = 0.34f)
            else -> accent.copy(alpha = 0.18f)
        },
        animationSpec = tween(durationMillis = if (pressed) 70 else 160),
        label = "counter_btn_bg"
    )
    val borderAlpha by animateFloatAsState(
        targetValue = when {
            !enabled -> 0.2f
            pressed -> 0.9f
            else -> 0.55f
        },
        animationSpec = tier.pressSpringSpec(),
        label = "counter_btn_border"
    )

    Box(
        modifier = modifier
            .size(56.dp)
            .tactilePressScale(pressed && enabled, pressedScale = 0.90f)
            .testTag(testTag)
            .semantics { contentDescription = contentDescriptionText }
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .border(1.dp, accent.copy(alpha = borderAlpha), RoundedCornerShape(16.dp))
            .pointerInput(tier.hapticsEnabled, tier.activeTier) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume() // Prevent tap leakage to parent card/row clickables
                    if (!latestEnabled) {
                        latestOnBlockedClick?.let { blocked ->
                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                            blocked()
                        }
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                        return@awaitEachGesture
                    }
                    pressed = true
                    val hitFinal = latestIsFinalStep
                    latestOnIncrement()
                    if (hitFinal) {
                        haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                    } else {
                        haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                    }

                    val holdStart = System.currentTimeMillis()
                    var nextTickAt = holdStart + 450L
                    val holdJob = scope.launch {
                        while (latestEnabled) {
                            val now = System.currentTimeMillis()
                            val elapsed = now - holdStart
                            val interval = if (elapsed < 2000L) 400L else 250L // Gear shift, capped 4/sec
                            if (now >= nextTickAt) {
                                val stepFinal = latestIsFinalStep
                                latestOnIncrement()
                                if (stepFinal) {
                                    haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                    break
                                } else {
                                    haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                }
                                nextTickAt = now + interval
                            }
                            delay(40L)
                        }
                    }

                    try {
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        holdJob.cancel()
                        pressed = false
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (enabled) accent else TextTertiary,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Compact numeric picker wheel without system keyboard (Blueprint 3.5, D-5).
 * Shows active number in crisp white 34sp, neighbors at 20sp 40% opacity.
 */
@Composable
fun HapticPickerWheel(
    label: String,
    value: Int,
    minValue: Int,
    maxValue: Int,
    isOngoingUnlockActive: Boolean = false,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val context = LocalContext.current
    val haptics = remember(context) { NovaHaptics(context) }

    val range = remember(minValue, maxValue) {
        (minValue..maxValue.coerceAtLeast(minValue)).toList()
    }
    val initialIndex = (value - minValue).coerceIn(0, (range.size - 1).coerceAtLeast(0))
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val snapFlingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val scope = rememberCoroutineScope()
    val itemHeightDp = 48.dp
    val density = LocalDensity.current
    val itemHeightPx = with(density) { itemHeightDp.toPx() }
    var lastHapticValue by remember { mutableIntStateOf(value) }
    val latestValue by rememberUpdatedState(value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)

    val centeredIndex by remember {
        derivedStateOf {
            val offset = listState.firstVisibleItemScrollOffset
            val idx = listState.firstVisibleItemIndex + if (offset > itemHeightPx / 2f) 1 else 0
            idx.coerceIn(0, (range.size - 1).coerceAtLeast(0))
        }
    }

    LaunchedEffect(centeredIndex) {
        val newVal = range.getOrNull(centeredIndex) ?: return@LaunchedEffect
        if (newVal != lastHapticValue && newVal != latestValue) {
            lastHapticValue = newVal
            haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
            latestOnValueChange(newVal)
        }
    }

    LaunchedEffect(value, minValue, maxValue) {
        lastHapticValue = value
        val targetIdx = (value - minValue).coerceIn(0, (range.size - 1).coerceAtLeast(0))
        if (abs(listState.firstVisibleItemIndex - targetIdx) > 0 && !listState.isScrollInProgress) {
            listState.scrollToItem(targetIdx)
        }
    }

    val accent by animateColorAsState(
        targetValue = if (isOngoingUnlockActive || listState.isScrollInProgress) FrostCyan.copy(alpha = if (isOngoingUnlockActive) 1f else 0.45f) else GlassBorder,
        animationSpec = tier.motionSpec(),
        label = "wheel_border"
    )
    val centerBandBg by animateColorAsState(
        targetValue = when {
            isOngoingUnlockActive -> FrostCyan.copy(alpha = 0.14f)
            listState.isScrollInProgress -> Color(0x26FFFFFF)
            else -> GlassFillBright
        },
        animationSpec = tier.motionSpec(),
        label = "wheel_band_bg"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label.uppercase(),
            fontSize = 11.sp,
            letterSpacing = 1.2.sp,
            color = TextSecondary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .width(116.dp)
                .height(itemHeightDp * 3)
                .clip(RoundedCornerShape(20.dp))
                .background(OnyxRaised)
                .border(1.dp, accent, RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center
        ) {
            // Center highlight band
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .height(itemHeightDp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(centerBandBg)
            )
            LazyColumn(
                state = listState,
                flingBehavior = snapFlingBehavior,
                contentPadding = PaddingValues(vertical = itemHeightDp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize()
            ) {
                items(range.size, key = { range[it] }) { idx ->
                    val number = range[idx]
                    val isCenter = idx == centeredIndex
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(itemHeightDp)
                            .graphicsLayer {
                                val scrollPos = listState.firstVisibleItemIndex + (listState.firstVisibleItemScrollOffset / itemHeightPx)
                                val distance = abs(idx - scrollPos).coerceIn(0f, 1.5f)
                                val factor = 1f - (distance / 1.5f).coerceIn(0f, 1f)
                                val scale = lerp(0.76f, 1.0f, factor)
                                scaleX = scale
                                scaleY = scale
                                alpha = lerp(0.28f, 1.0f, factor)
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (number != value) {
                                    lastHapticValue = number
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    onValueChange(number)
                                    scope.launch {
                                        listState.animateScrollToItem(idx)
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = number.toString(),
                            style = if (isCenter) WheelActiveStyle else WheelNeighborStyle,
                            color = if (isCenter) {
                                if (isOngoingUnlockActive) FrostCyan else PureWhite
                            } else {
                                TextTertiary
                            },
                            maxLines = 1
                        )
                    }
                }
            }
            // Quick -/+ accessibility steppers tucked subtly on edges for precise single-tap control
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(2.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(enabled = value > minValue) {
                            val nextVal = (value - 1).coerceAtLeast(minValue)
                            if (nextVal != value) {
                                lastHapticValue = nextVal
                                haptics.decrementTick(view, tier.hapticsEnabled, tier.activeTier)
                                onValueChange(nextVal)
                                val targetIdx = (nextVal - minValue).coerceIn(0, (range.size - 1).coerceAtLeast(0))
                                scope.launch { listState.animateScrollToItem(targetIdx) }
                            }
                        }
                        .semantics { contentDescription = "Decrease $label" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(16.dp))
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(enabled = value < maxValue) {
                            val nextVal = (value + 1).coerceAtMost(maxValue)
                            if (nextVal != value) {
                                lastHapticValue = nextVal
                                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                onValueChange(nextVal)
                                val targetIdx = (nextVal - minValue).coerceIn(0, (range.size - 1).coerceAtLeast(0))
                                scope.launch { listState.animateScrollToItem(targetIdx) }
                            }
                        }
                        .semantics { contentDescription = "Increase $label" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/**
 * Floating glass Mini-Pad for replacing a counter number directly (Blueprint 3.3, D-25, C-19).
 * Replaces current number (never adds); empty confirm reverts cleanly; never displays NaN.
 */
@Composable
fun MiniPadDialog(
    title: String,
    currentValue: Int,
    maxValue: Int?,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
    cardModifier: Modifier = Modifier,
    unitLabel: String = "",
    isAiredLimit: Boolean = false,
    onExceedMax: ((Int) -> Unit)? = null
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    var buffer by remember(currentValue) { mutableStateOf("") }
    val displayText = if (buffer.isEmpty()) currentValue.toString() else buffer
    val unitSuffix = if (unitLabel.isNotBlank()) " $unitLabel" else ""
    val limitLabel = when {
        isAiredLimit && maxValue != null -> "Aired so far: $maxValue$unitSuffix"
        maxValue != null -> "Max $maxValue$unitSuffix"
        else -> "Ongoing (max 9999)"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimDim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .testTag("minipad_scrim"),
        contentAlignment = Alignment.Center
    ) {
        SpatialGlassSurface(
            modifier = cardModifier
                .widthIn(max = 312.dp)
                .padding(horizontal = 24.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(28.dp),
            isSheetLayer = true
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = title,
                    color = TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                AnimatedContent(
                    targetState = displayText,
                    transitionSpec = {
                        (slideInVertically(tween(130)) { it / 4 } + fadeIn(tween(130)) + scaleIn(initialScale = 0.92f, animationSpec = tween(130))) togetherWith
                            (slideOutVertically(tween(90)) { -it / 4 } + fadeOut(tween(90)))
                    },
                    label = "minipad_digit_roll"
                ) { shown ->
                    Text(
                        text = shown,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 40.sp,
                        color = if (buffer.isEmpty()) TextSecondary else PureWhite,
                        maxLines = 1
                    )
                }
                Text(
                    text = limitLabel,
                    color = TextTertiary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(16.dp))

                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("BS", "0", "OK")
                )
                rows.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        row.forEach { key ->
                            val isConfirm = key == "OK"
                            val isBackspace = key == "BS"
                            val interactionSource = remember { MutableInteractionSource() }
                            val pressed by interactionSource.collectIsPressedAsState()
                            val keyBg by animateColorAsState(
                                targetValue = when {
                                    isConfirm && pressed -> FrostCyan.copy(alpha = 0.82f)
                                    isConfirm -> FrostCyan
                                    pressed -> Color(0x2EFFFFFF)
                                    else -> GlassFillBright
                                },
                                animationSpec = tween(70),
                                label = "minipad_key_bg_$key"
                            )
                            Surface(
                                onClick = {
                                    when {
                                        isBackspace -> {
                                            haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                            if (buffer.isNotEmpty()) buffer = buffer.dropLast(1)
                                        }
                                        isConfirm -> {
                                            val parsed = buffer.toIntOrNull()
                                            if (parsed == null) {
                                                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                                onDismiss() // Empty/invalid reverts cleanly
                                            } else if (isAiredLimit && maxValue != null && parsed > maxValue) {
                                                haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                                buffer = maxValue.toString()
                                                onConfirm(parsed)
                                            } else {
                                                haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                                val upper = maxValue ?: 9999
                                                onConfirm(parsed.coerceIn(0, upper))
                                            }
                                        }
                                        else -> {
                                            if (buffer.length < 4) {
                                                val nextBuffer = buffer + key
                                                val candidate = nextBuffer.toIntOrNull()
                                                if (isAiredLimit && maxValue != null && candidate != null && candidate > maxValue) {
                                                    haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                                    buffer = maxValue.toString()
                                                    onExceedMax?.invoke(maxValue)
                                                } else {
                                                    haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                                    buffer = nextBuffer
                                                }
                                            }
                                        }
                                    }
                                },
                                interactionSource = interactionSource,
                                shape = RoundedCornerShape(16.dp),
                                color = keyBg,
                                border = BorderStroke(1.dp, if (isConfirm) FrostCyan else GlassBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
                                    .tactilePressScale(pressed, pressedScale = 0.90f)
                                    .testTag("minipad_key_$key")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    when {
                                        isBackspace -> Icon(
                                            Icons.AutoMirrored.Rounded.Backspace,
                                            contentDescription = "Backspace",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        isConfirm -> Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = "Confirm",
                                            tint = VoidBlack,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        else -> Text(
                                            text = key,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 20.sp,
                                            color = TextPrimary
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

/**
 * Poster image with strict fallback chain (Blueprint 3.5, A-10, A-21, D-16):
 * 1) Real provider URL or local custom gallery WebP file
 * 2) Skeleton Gloss while decoding
 * 3) Deterministic Outfit Bold initial glass tile (never shows a broken-image icon!)
 */
/** Subtle OLED-calibrated micro-contrast & richness filter so posters pop crisply off Void Black. */
private val PosterCrispnessColorFilter: ColorFilter by lazy {
    val contrast = 1.07f
    val brightness = -5.0f
    val saturation = 1.08f
    val lumR = 0.2126f
    val lumG = 0.7152f
    val lumB = 0.0722f
    val invSat = 1f - saturation
    val r = invSat * lumR
    val g = invSat * lumG
    val b = invSat * lumB
    val matrix = ColorMatrix(
        floatArrayOf(
            (r + saturation) * contrast, g * contrast, b * contrast, 0f, brightness,
            r * contrast, (g + saturation) * contrast, b * contrast, 0f, brightness,
            r * contrast, g * contrast, (b + saturation) * contrast, 0f, brightness,
            0f, 0f, 0f, 1f, 0f
        )
    )
    ColorFilter.colorMatrix(matrix)
}

/**
 * Zero-subcomposition compact poster thumbnail for high-velocity glass lists (Universal Search).
 * Avoids nested BoxWithConstraints + SubcomposeAsyncImage passes and skips regex emblem lookups
 * whenever a poster URL is present — preserving identical obsidian glass styling at 60-120Hz.
 */
@Composable
fun NovaCompactPosterThumb(
    title: String,
    posterUrlOrPath: String?,
    accentHex: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    targetWidthPx: Int = 180,
    targetHeightPx: Int = 270
) {
    val context = LocalContext.current
    val tier = LocalNovaTier.current
    val fallbackAccent = remember(title, accentHex) {
        ChameleonColor.parseHexOrNull(accentHex)?.let { ChameleonColor.calmAurora(it) }
            ?: ChameleonColor.deterministicPair(title).first
    }
    val upgradedUrl = remember(posterUrlOrPath, targetWidthPx) {
        if (!posterUrlOrPath.isNullOrBlank() && (posterUrlOrPath.startsWith("http://") || posterUrlOrPath.startsWith("https://"))) {
            PosterUrlUpgrader.upgradeForWidth(posterUrlOrPath, targetWidthPx, isBackdrop = false)
        } else {
            posterUrlOrPath
        }
    }
    val imageRequest = remember(upgradedUrl, targetWidthPx, targetHeightPx, tier.activeTier) {
        if (upgradedUrl.isNullOrBlank()) null
        else ImageRequest.Builder(context)
            .data(if (upgradedUrl.startsWith("http://") || upgradedUrl.startsWith("https://")) upgradedUrl else File(upgradedUrl))
            .memoryCacheKey("$upgradedUrl@${PosterUrlUpgrader.cacheSizeBucket(targetWidthPx)}")
            .diskCacheKey(upgradedUrl)
            .size(targetWidthPx, targetHeightPx)
            .scale(Scale.FILL)
            .precision(Precision.INEXACT)
            .crossfade(if (tier.activeTier == com.example.ui.theme.PerformanceTier.ECO_VAULT) 0 else 90)
            .allowRgb565(tier.activeTier == com.example.ui.theme.PerformanceTier.ECO_VAULT)
            .build()
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF141824), fallbackAccent.copy(alpha = 0.22f), Color(0xFF07090F))
                )
            )
            .border(1.dp, GlassBorder, shape),
        contentAlignment = Alignment.Center
    ) {
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = title.trim().take(2).uppercase(),
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = PureWhite.copy(alpha = 0.72f)
            )
        }
    }
}

/** Global reactive image policy supplied at the app root so Media & Artwork controls apply everywhere live. */
data class NovaImagePolicyState(
    val qualityMode: com.example.data.media.ImageQualityMode = com.example.data.media.ImageQualityMode.AUTO_ADAPTIVE,
    val effectiveTier: com.example.data.media.EffectiveImageTier = com.example.data.media.EffectiveImageTier.BALANCED_HD,
    val diskCacheCap: com.example.data.media.DiskCacheCap = com.example.data.media.DiskCacheCap.MB_300,
    val isDataSaver: Boolean = false,
    val isMetered: Boolean = false
)

val LocalNovaImagePolicy = compositionLocalOf { NovaImagePolicyState() }

@Composable
fun NovaPosterImage(
    title: String,
    posterUrlOrPath: String?,
    accentHexA: String?,
    accentHexB: String?,
    modifier: Modifier = Modifier,
    aspectRatioValue: Float = 2f / 3f,
    shape: Shape = RoundedCornerShape(16.dp),
    applyBrightScrim: Boolean = false,
    allowNetworkLoad: Boolean = true,
    targetWidthPx: Int = 520,
    targetHeightPx: Int = 780,
    fallbackPosterUrl: String? = null,
    franchiseEmblem: EmblemKind? = null,
    franchiseMonogram: String? = null,
    contentAlignment: Alignment = Alignment.Center,
    portraitHeroFallbackAlignment: Alignment? = null,
    isVaultPersistent: Boolean = false,
    slotKind: com.example.data.media.AssetSlotKind? = null,
    onPrimaryLoadFailed: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val (fallbackA, fallbackB) = remember(title, accentHexA, accentHexB) {
        val parsedA = ChameleonColor.parseHexOrNull(accentHexA)
        val parsedB = ChameleonColor.parseHexOrNull(accentHexB)
        if (parsedA != null && parsedB != null) {
            ChameleonColor.calmAurora(parsedA) to ChameleonColor.calmAurora(parsedB)
        } else if (parsedA != null) {
            ChameleonColor.calmAurora(parsedA) to ChameleonColor.deterministicPair(title).second
        } else {
            ChameleonColor.deterministicPair(title)
        }
    }
    val resolvedIdentity = remember(title, franchiseEmblem, franchiseMonogram) {
        if (franchiseEmblem != null && !franchiseMonogram.isNullOrBlank()) {
            franchiseEmblem to franchiseMonogram
        } else {
            val id = SmartIdentityEngine.resolve(title = title)
            val emblem = franchiseEmblem ?: id.emblem
            val mono = franchiseMonogram ?: id.monogram
            emblem to mono
        }
    }

    val tier = LocalNovaTier.current
    val imagePolicy = LocalNovaImagePolicy.current
    val loaderEpoch by NovaImagePipeline.loaderEpoch.collectAsStateWithLifecycle()
    val effectiveImageTier = imagePolicy.effectiveTier
    val isBackdropSlotCheck = aspectRatioValue >= 1.0f
    val isHeroFullFrameCheck = portraitHeroFallbackAlignment != null
    val maxTierDecodeW = com.example.data.media.AdaptiveImagePolicy.maxDecodeWidthFor(
        tier = effectiveImageTier,
        isHeroSlot = isHeroFullFrameCheck || isBackdropSlotCheck
    )

    // Track retries, raw-URL fallback, ephemeral-loader fallback & parent promotion
    var retryAttempt by remember(posterUrlOrPath) { mutableIntStateOf(0) }
    var useRawOriginalUrl by remember(posterUrlOrPath, effectiveImageTier) { mutableStateOf(false) }
    var useEphemeralLoaderFallback by remember(posterUrlOrPath, isVaultPersistent) { mutableStateOf(false) }
    var primaryExhausted by remember(posterUrlOrPath) { mutableStateOf(posterUrlOrPath.isNullOrBlank()) }
    var fallbackFailed by remember(fallbackPosterUrl) { mutableStateOf(fallbackPosterUrl.isNullOrBlank()) }
    var crossApiTriggered by remember(posterUrlOrPath, title) { mutableStateOf(false) }

    // Tier-1 trigger when primary URL is completely missing
    LaunchedEffect(posterUrlOrPath, title) {
        if (posterUrlOrPath.isNullOrBlank() && onPrimaryLoadFailed != null && !crossApiTriggered) {
            crossApiTriggered = true
            onPrimaryLoadFailed.invoke()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(aspectRatioValue)
            .clip(shape)
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Auto
            }
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF111521), Color(0xFF0A0D15), Color(0xFF06080E))
                )
            )
            .border(1.dp, GlassBorder, shape)
    ) {
        // Compute razor-sharp decode resolution from actual rendered slot size (bounded by tier)
        val measuredW = with(density) { maxWidth.toPx().toInt() }.takeIf { it in 1..4096 } ?: targetWidthPx
        val decodeW = maxOf(measuredW, (targetWidthPx * 0.9f).toInt()).coerceIn(96, maxTierDecodeW)
        val decodeH = (decodeW / aspectRatioValue.coerceAtLeast(0.4f)).toInt().coerceIn(96, (maxTierDecodeW * 1.6f).toInt())

        val isBackdropSlot = aspectRatioValue >= 1.0f
        val usingParentFallback = primaryExhausted && !fallbackPosterUrl.isNullOrBlank() && !fallbackFailed
        val activeRawUrl = when {
            !primaryExhausted && !posterUrlOrPath.isNullOrBlank() -> posterUrlOrPath
            usingParentFallback -> fallbackPosterUrl
            else -> null
        }

        val resolvedSlotKind = slotKind ?: if (isBackdropSlot) {
            com.example.data.media.AssetSlotKind.BACKDROP
        } else {
            com.example.data.media.AssetSlotKind.POSTER
        }
        val upgradedUrl = remember(activeRawUrl, decodeW, resolvedSlotKind, effectiveImageTier, useRawOriginalUrl) {
            if (useRawOriginalUrl) {
                activeRawUrl
            } else if (activeRawUrl != null && (activeRawUrl.startsWith("http://") || activeRawUrl.startsWith("https://"))) {
                PosterUrlUpgrader.resolveForTier(
                    url = activeRawUrl,
                    tier = effectiveImageTier,
                    slotKind = resolvedSlotKind,
                    targetWidthPx = decodeW
                )
            } else {
                activeRawUrl
            }
        }
        val isHeroFullFrame = portraitHeroFallbackAlignment != null
        val sizeBucket = PosterUrlUpgrader.cacheSizeBucket(decodeW)
        val tierTag = effectiveImageTier.name.take(1)
        val memCacheKey = remember(upgradedUrl, sizeBucket, isHeroFullFrame, tierTag) {
            when {
                upgradedUrl.isNullOrBlank() -> null
                isHeroFullFrame -> "${upgradedUrl}@${sizeBucket}@${tierTag}@hero_full"
                else -> "${upgradedUrl}@${sizeBucket}@$tierTag"
            }
        }

        val modelData: Any? = remember(upgradedUrl) {
            if (upgradedUrl.isNullOrBlank()) null
            else if (upgradedUrl.startsWith("http://") || upgradedUrl.startsWith("https://")) upgradedUrl
            else File(upgradedUrl).takeIf { it.exists() }
        }

        val activeImageLoader = remember(
            context,
            isVaultPersistent,
            imagePolicy.diskCacheCap,
            loaderEpoch,
            useEphemeralLoaderFallback
        ) {
            if (isVaultPersistent && !useEphemeralLoaderFallback) {
                NovaImagePipeline.vaultImageLoader(context)
            } else {
                NovaImagePipeline.ephemeralImageLoader(context)
            }
        }

        // O(1) cache check: hero slots strictly verify the un-cropped @hero_full memory key
        // so they never accidentally snap to a pre-center-cropped card/grid bitmap.
        val isCached = memCacheKey != null && (
            activeImageLoader.memoryCache?.get(MemoryCache.Key(memCacheKey)) != null ||
                (!isHeroFullFrame && NovaImageCache.isLoaded(upgradedUrl))
            )
        val shouldLoadImage = modelData != null && (allowNetworkLoad || isCached)

        val actualSlotAspect = remember(maxWidth, maxHeight, aspectRatioValue) {
            if (maxHeight.value > 0f && maxWidth.value > 0f) {
                (maxWidth.value / maxHeight.value).coerceIn(0.4f, 5.0f)
            } else {
                aspectRatioValue
            }
        }

        val imageRequest = remember(
            modelData,
            effectiveImageTier,
            isVaultPersistent,
            shouldLoadImage,
            decodeW,
            decodeH,
            memCacheKey,
            retryAttempt,
            isCached,
            isHeroFullFrame
        ) {
            if (!shouldLoadImage) null
            else ImageRequest.Builder(context)
                .data(modelData)
                .memoryCacheKey(memCacheKey)
                .diskCacheKey(upgradedUrl)
                .apply {
                    if (isHeroFullFrame) {
                        // Decode bounded width with natural full height so Compose BiasAlignment frames faces cleanly
                        size(CoilSize(maxTierDecodeW, Dimension.Undefined))
                        scale(Scale.FIT)
                        precision(Precision.INEXACT)
                    } else {
                        size(decodeW, decodeH)
                        scale(Scale.FILL)
                        precision(if (decodeW >= 620) Precision.EXACT else Precision.INEXACT)
                    }
                }
                // Instant snap on cache hits so fast scroll up/down never flashes blank
                .crossfade(if (isCached) 0 else tier.posterCrossfadeMs)
                .allowRgb565(effectiveImageTier == com.example.data.media.EffectiveImageTier.SAVER)
                .setParameter("retryAttempt", retryAttempt, memoryCacheKey = null)
                .build()
        }

        if (imageRequest != null) {
            SubcomposeAsyncImage(
                model = imageRequest,
                imageLoader = activeImageLoader,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                alignment = contentAlignment,
                filterQuality = FilterQuality.High,
                colorFilter = if (effectiveImageTier != com.example.data.media.EffectiveImageTier.SAVER) {
                    PosterCrispnessColorFilter
                } else null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Auto
                    }
            ) {
                when (painter.state) {
                    is AsyncImagePainter.State.Success -> {
                        if (!isHeroFullFrame) {
                            NovaImageCache.markLoaded(upgradedUrl)
                        }
                        val intrinsic = painter.intrinsicSize
                        val intrinsicRatio = if (intrinsic.width > 0f && intrinsic.height > 0f) {
                            intrinsic.width / intrinsic.height
                        } else null
                        val isPortraitOrSquare = intrinsicRatio != null && intrinsicRatio < 1.15f
                        val isTallerThanHeroSlot = intrinsicRatio != null && intrinsicRatio < (actualSlotAspect * 1.08f)
                        val resolvedAlignment = when {
                            isPortraitOrSquare && portraitHeroFallbackAlignment != null -> portraitHeroFallbackAlignment
                            isTallerThanHeroSlot && portraitHeroFallbackAlignment != null -> contentAlignment
                            else -> contentAlignment
                        }
                        SubcomposeAsyncImageContent(
                            alignment = resolvedAlignment,
                            contentScale = ContentScale.Crop
                        )
                        if (usingParentFallback) {
                            // Tier-2 glass + vector emblem overlay distinguishing franchise parent artwork
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color(0x4505070E), Color(0x70060811), Color(0xA605060C))
                                        )
                                    )
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .graphicsLayer { alpha = 0.92f }
                                ) {
                                    NovaEmblemBadge(
                                        emblem = resolvedIdentity.first,
                                        monogram = resolvedIdentity.second,
                                        accentColor = fallbackA,
                                        size = if (decodeW < 240) 26.dp else 40.dp,
                                        circular = true
                                    )
                                }
                            }
                        }
                    }
                    is AsyncImagePainter.State.Loading -> {
                        // Subtle obsidian matte shimmer-tinted placeholder (never harsh green)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            Color(0xFF141824),
                                            fallbackA.copy(alpha = 0.14f),
                                            Color(0xFF0A0C14)
                                        )
                                    )
                                )
                        )
                    }
                    is AsyncImagePainter.State.Error -> {
                        val errorState = painter.state as AsyncImagePainter.State.Error
                        val errorThrowable = errorState.result.throwable
                        LaunchedEffect(upgradedUrl, retryAttempt, usingParentFallback, useRawOriginalUrl, useEphemeralLoaderFallback, errorThrowable) {
                            Log.w(
                                "NOVA_IMG",
                                "Poster load failed [vault=$isVaultPersistent, ephFallback=$useEphemeralLoaderFallback, rawFallback=$useRawOriginalUrl, parentFallback=$usingParentFallback, retry=$retryAttempt] title='$title' url=$upgradedUrl cause=${errorThrowable.javaClass.simpleName}: ${errorThrowable.message}"
                            )
                            if (errorThrowable is kotlinx.coroutines.CancellationException) {
                                return@LaunchedEffect
                            }
                            val recentlyFailed = NovaImageCache.isRecentlyFailed(upgradedUrl)
                            if (!usingParentFallback && !useRawOriginalUrl && upgradedUrl != activeRawUrl && !activeRawUrl.isNullOrBlank()) {
                                // Rewritten CDN URL failed (e.g., missing size token) — retry raw original URL immediately.
                                useRawOriginalUrl = true
                            } else if (!usingParentFallback && isVaultPersistent && !useEphemeralLoaderFallback) {
                                // Persistent vault loader failed — fall back to ephemeral loader before giving up.
                                useEphemeralLoaderFallback = true
                            } else if (!usingParentFallback && !recentlyFailed && retryAttempt < 1) {
                                delay(600L)
                                retryAttempt += 1
                            } else if (!usingParentFallback) {
                                NovaImageCache.markFailed(upgradedUrl)
                                if (onPrimaryLoadFailed != null && !crossApiTriggered) {
                                    crossApiTriggered = true
                                    onPrimaryLoadFailed.invoke()
                                }
                                primaryExhausted = true
                            } else {
                                fallbackFailed = true
                            }
                        }
                        BrandedPosterFallback(
                            title = title,
                            emblem = resolvedIdentity.first,
                            monogram = resolvedIdentity.second,
                            accentA = fallbackA,
                            accentB = fallbackB,
                            compact = decodeW < 240
                        )
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF0C0F17))
                        )
                    }
                }
            }
        } else if (modelData != null) {
            // Fast-scroll deferred state: zero network/decode overhead, smooth obsidian tone
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF131722), fallbackA.copy(alpha = 0.12f), Color(0xFF090B12))
                        )
                    )
            )
        } else {
            BrandedPosterFallback(
                title = title,
                emblem = resolvedIdentity.first,
                monogram = resolvedIdentity.second,
                accentA = fallbackA,
                accentB = fallbackB,
                compact = decodeW < 240
            )
        }

        if (applyBrightScrim || ChameleonColor.isMostlyBright(fallbackA)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BrightScrim)
            )
        }
    }
}

/**
 * Tier-3 ultimate branded fallback: sleek obsidian matte gradient with delicate geometric
 * ring watermark and crisp franchise vector emblem — never a raw giant letter on a flat green box.
 */
@Composable
private fun BrandedPosterFallback(
    title: String,
    emblem: EmblemKind,
    monogram: String,
    accentA: Color,
    accentB: Color,
    compact: Boolean
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFF141826),
                        Color(0xFF0C0F18),
                        Color(0xFF07080E)
                    )
                )
            )
    ) {
        // Subtle radial ambient glow + hairline concentric ring motif
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width * 0.5f, size.height * 0.44f)
            val minDim = size.minDimension
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accentA.copy(alpha = 0.22f), accentB.copy(alpha = 0.08f), Color.Transparent),
                    center = center,
                    radius = minDim * 0.95f
                ),
                radius = minDim * 0.95f,
                center = center
            )
            drawCircle(
                color = PureWhite.copy(alpha = 0.06f),
                radius = minDim * 0.36f,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )
            drawCircle(
                color = accentA.copy(alpha = 0.14f),
                radius = minDim * 0.50f,
                center = center,
                style = Stroke(width = 0.75.dp.toPx())
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (compact) 4.dp else 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            NovaEmblemBadge(
                emblem = emblem,
                monogram = monogram,
                accentColor = accentA,
                size = if (compact) 26.dp else 44.dp,
                circular = true
            )
            if (!compact) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = title.trim().ifBlank { "NOVA" },
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp,
                    letterSpacing = 0.4.sp,
                    color = PureWhite.copy(alpha = 0.58f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
