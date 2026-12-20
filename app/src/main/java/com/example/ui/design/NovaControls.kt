package com.example.ui.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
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
import java.io.File
import kotlin.math.abs

/** Media filter chip row with >=48dp touch targets. */
@Composable
fun MediaFilterChipRow(
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(options, key = { it.first }) { (key, label) ->
            val selected = key == selectedKey
            val bg by animateColorAsState(
                if (selected) FrostCyan.copy(alpha = 0.18f) else Color(0xFF111116),
                label = "media_chip_bg"
            )
            val border = if (selected) FrostCyan.copy(alpha = 0.6f) else GlassBorder
            val fg = if (selected) FrostCyan else TextSecondary

            Surface(
                onClick = { onSelect(key) },
                shape = RoundedCornerShape(999.dp),
                color = bg,
                border = BorderStroke(1.dp, border),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .testTag("media_chip_$key")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = fg,
                        fontFamily = InterFontFamily,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 13.sp,
                        maxLines = 1,
                        softWrap = false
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
            val bg by animateColorAsState(
                if (active) accent.copy(alpha = 0.18f) else Color(0xFF111116),
                label = "status_chip_bg"
            )
            val borderColor = if (active) accent.copy(alpha = 0.65f) else GlassBorder

            Surface(
                onClick = { onSelect(status) },
                shape = RoundedCornerShape(999.dp),
                color = bg,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .then(if (active) Modifier.weight(1f, fill = false) else Modifier.widthIn(min = 48.dp))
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
                    AnimatedVisibility(visible = active) {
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
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val selectedIndex = options.indexOf(selectedStatus).coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(OnyxRaised)
            .border(1.dp, GlassBorder, RoundedCornerShape(999.dp))
            .padding(4.dp)
    ) {
        val segmentWidth = maxWidth / options.size.coerceAtLeast(1)
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = tier.motionSpec(),
            label = "magnetic_indicator"
        )
        val activeColor = statusAccentColor(selectedStatus)

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .height(44.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(activeColor.copy(alpha = 0.22f))
                .border(1.dp, activeColor.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
        )

        Row(modifier = Modifier.fillMaxWidth()) {
            options.forEach { status ->
                val selected = status == selectedStatus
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
                        .clickable { onSelect(status) }
                        .testTag("track_status_$status"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (selected) activeColor else TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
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
    contentDescriptionText: String = "Add one episode"
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val context = LocalContext.current
    val haptics = remember(context) { NovaHaptics(context) }
    val latestOnIncrement by rememberUpdatedState(onIncrement)
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(56.dp)
            .testTag(testTag)
            .semantics { contentDescription = contentDescriptionText }
            .clip(RoundedCornerShape(16.dp))
            .background(if (pressed) accent.copy(alpha = 0.34f) else accent.copy(alpha = 0.18f))
            .border(1.dp, accent.copy(alpha = if (pressed) 0.9f else 0.55f), RoundedCornerShape(16.dp))
            .pointerInput(tier.hapticsEnabled, tier.activeTier) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    latestOnIncrement()
                    haptics.snap(view, tier.hapticsEnabled, tier.activeTier)

                    val holdStart = System.currentTimeMillis()
                    var nextTickAt = holdStart + 450L
                    val holdJob = scope.launch {
                        while (true) {
                            val now = System.currentTimeMillis()
                            val elapsed = now - holdStart
                            val interval = if (elapsed < 2000L) 400L else 250L // Gear shift, capped 4/sec
                            if (now >= nextTickAt) {
                                latestOnIncrement()
                                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                nextTickAt = now + interval
                            }
                            delay(40L)
                        }
                    }

                    waitForUpOrCancellation()
                    holdJob.cancel()
                    pressed = false
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = accent,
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
    val itemHeightDp = 48.dp
    val density = LocalDensity.current
    val itemHeightPx = with(density) { itemHeightDp.toPx() }

    val centeredIndex by remember {
        derivedStateOf {
            val offset = listState.firstVisibleItemScrollOffset
            val idx = listState.firstVisibleItemIndex + if (offset > itemHeightPx / 2f) 1 else 0
            idx.coerceIn(0, (range.size - 1).coerceAtLeast(0))
        }
    }

    LaunchedEffect(centeredIndex) {
        val newVal = range.getOrNull(centeredIndex) ?: return@LaunchedEffect
        if (newVal != value) {
            onValueChange(newVal)
            haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
        }
    }

    LaunchedEffect(value, minValue, maxValue) {
        val targetIdx = (value - minValue).coerceIn(0, (range.size - 1).coerceAtLeast(0))
        if (abs(listState.firstVisibleItemIndex - targetIdx) > 0 && !listState.isScrollInProgress) {
            listState.scrollToItem(targetIdx)
        }
    }

    val accent = if (isOngoingUnlockActive) FrostCyan else GlassBorder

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
                    .background(if (isOngoingUnlockActive) FrostCyan.copy(alpha = 0.14f) else GlassFillBright)
            )
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(vertical = itemHeightDp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize()
            ) {
                items(range, key = { it }) { number ->
                    val isCenter = number == range.getOrNull(centeredIndex)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(itemHeightDp)
                            .clickable {
                                val idx = (number - minValue).coerceIn(0, (range.size - 1).coerceAtLeast(0))
                                onValueChange(number)
                                haptics.snap(view, tier.hapticsEnabled, tier.activeTier)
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
                            onValueChange((value - 1).coerceAtLeast(minValue))
                            haptics.snap(view, tier.hapticsEnabled, tier.activeTier)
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
                            onValueChange((value + 1).coerceAtMost(maxValue))
                            haptics.snap(view, tier.hapticsEnabled, tier.activeTier)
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
    onDismiss: () -> Unit
) {
    var buffer by remember(currentValue) { mutableStateOf("") }
    val displayText = if (buffer.isEmpty()) currentValue.toString() else buffer
    val limitLabel = maxValue?.let { "Max $it" } ?: "Ongoing (max 9999)"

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
            modifier = Modifier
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
                Text(
                    text = displayText,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 40.sp,
                    color = if (buffer.isEmpty()) TextSecondary else PureWhite,
                    maxLines = 1
                )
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
                            Surface(
                                onClick = {
                                    when {
                                        isBackspace -> if (buffer.isNotEmpty()) buffer = buffer.dropLast(1)
                                        isConfirm -> {
                                            val parsed = buffer.toIntOrNull()
                                            if (parsed == null) {
                                                onDismiss() // Empty/invalid reverts cleanly
                                            } else {
                                                val upper = maxValue ?: 9999
                                                onConfirm(parsed.coerceIn(0, upper))
                                            }
                                        }
                                        buffer.length < 4 -> buffer += key
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = if (isConfirm) FrostCyan else GlassFillBright,
                                border = BorderStroke(1.dp, if (isConfirm) FrostCyan else GlassBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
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
@Composable
fun NovaPosterImage(
    title: String,
    posterUrlOrPath: String?,
    accentHexA: String?,
    accentHexB: String?,
    modifier: Modifier = Modifier,
    aspectRatioValue: Float = 2f / 3f,
    shape: Shape = RoundedCornerShape(16.dp),
    applyBrightScrim: Boolean = false
) {
    val context = LocalContext.current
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

    val modelData: Any? = remember(posterUrlOrPath) {
        if (posterUrlOrPath.isNullOrBlank()) null
        else if (posterUrlOrPath.startsWith("http://") || posterUrlOrPath.startsWith("https://")) posterUrlOrPath
        else File(posterUrlOrPath).takeIf { it.exists() }
    }

    Box(
        modifier = modifier
            .aspectRatio(aspectRatioValue)
            .clip(shape)
            .background(Brush.linearGradient(listOf(fallbackA.copy(alpha = 0.65f), fallbackB.copy(alpha = 0.45f), Onyx)))
            .border(1.dp, GlassBorder, shape)
    ) {
        if (modelData != null) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(context)
                    .data(modelData)
                    .crossfade(220)
                    .build(),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            ) {
                when (painter.state) {
                    is AsyncImagePainter.State.Success -> SubcomposeAsyncImageContent()
                    is AsyncImagePainter.State.Loading -> SkeletonGloss(modifier = Modifier.fillMaxSize(), shape = shape)
                    else -> GeneratedPosterFallback(title, fallbackA, fallbackB)
                }
            }
        } else {
            GeneratedPosterFallback(title, fallbackA, fallbackB)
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

@Composable
private fun GeneratedPosterFallback(title: String, colorA: Color, colorB: Color) {
    val initial = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "✦"
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(colorA.copy(alpha = 0.72f), colorB.copy(alpha = 0.55f), Color(0xFF0A0A10))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initial,
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 44.sp,
            color = PureWhite.copy(alpha = 0.85f),
            textAlign = TextAlign.Center
        )
    }
}
