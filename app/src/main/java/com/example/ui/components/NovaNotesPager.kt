package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFill
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlin.math.absoluteValue

/**
 * Silent backend-only +5 page expansion calculator shared by Manual Notes and AI Recap Notes.
 * - Starts at [baseCap] (5 pages).
 * - Whenever saved/filled count reaches or exceeds the current 5-page boundary,
 *   silently expands by +[step] (5 -> 10 -> 15 -> 20...).
 * - Never prints any technical limit warning in the UI.
 */
fun computeSoftPageCap(
    filledOrHighestCount: Int,
    baseCap: Int = 5,
    step: Int = 5
): Int {
    val safeStep = step.coerceAtLeast(1)
    val safeBase = baseCap.coerceAtLeast(safeStep)
    val safeCount = filledOrHighestCount.coerceAtLeast(0)
    if (safeCount < safeBase) return safeBase
    val blocks = (safeCount / safeStep) + 1
    return blocks * safeStep
}

/** Formats "Ep 1" -> "Ep 01", "Ch 4" -> "Ch 04" for crisp vertical badge alignment. */
fun formatEpBadge(rawRef: String): String {
    val trimmed = rawRef.trim()
    val match = Regex("^([A-Za-z]+)\\s*0*(\\d+)$").matchEntire(trimmed) ?: return trimmed
    val prefix = match.groupValues[1]
    val num = match.groupValues[2].toIntOrNull() ?: return trimmed
    return if (num in 0..99) "$prefix ${num.toString().padStart(2, '0')}" else "$prefix $num"
}

data class NovaJumpPageItem(
    val index: Int,
    val badge: String,
    val title: String,
    val subtitle: String = "",
    val isPartial: Boolean = false
)

/**
 * Shared dark-luxury horizontal peek pager used by both Manual Notes and AI Recap Notes.
 * Shows a subtle recessed sliver of the previous/next card on left and right edges,
 * with smooth scale/alpha falloff and a crisp haptic tick on snap.
 */
@Composable
fun NovaPeekPager(
    state: PagerState,
    modifier: Modifier = Modifier,
    horizontalPeekPadding: Dp = 22.dp,
    pageSpacing: Dp = 12.dp,
    pageContent: @Composable (pageIndex: Int, isFocused: Boolean) -> Unit
) {
    val view = LocalView.current
    val tier = LocalNovaTier.current
    val haptics = rememberNovaHaptics()
    var hasSettledInitial by remember { mutableStateOf(false) }

    LaunchedEffect(state.settledPage) {
        if (!hasSettledInitial) {
            hasSettledInitial = true
        } else {
            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
        }
    }

    HorizontalPager(
        state = state,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = horizontalPeekPadding),
        pageSpacing = pageSpacing,
        beyondViewportPageCount = 1,
        key = { it }
    ) { page ->
        val rawOffset = ((state.currentPage - page) + state.currentPageOffsetFraction)
            .absoluteValue
            .coerceIn(0f, 1f)
        val focusAmount = 1f - rawOffset

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val scale = lerp(0.935f, 1f, focusAmount)
                    scaleX = scale
                    scaleY = scale
                    alpha = lerp(0.46f, 1f, focusAmount)
                }
        ) {
            pageContent(page, state.currentPage == page && rawOffset < 0.35f)
        }
    }
}

/**
 * Minimal obsidian pill page indicator ("Page 3 of 5" + animated dots / hairline counter).
 * Tapping opens the Quick Arc / Page Jump sheet without cluttering the screen.
 */
@Composable
fun NovaPageIndicator(
    currentPage: Int,
    pageCount: Int,
    accentColor: Color,
    onTapJump: () -> Unit,
    modifier: Modifier = Modifier,
    showPageLabel: Boolean = true,
    useTabularFormat: Boolean = false,
    onAddPage: (() -> Unit)? = null,
    testTag: String = "notes_page_indicator"
) {
    val safeCount = pageCount.coerceAtLeast(1)
    val safeCurrent = currentPage.coerceIn(0, safeCount - 1)
    val counterText = remember(safeCurrent, safeCount, useTabularFormat) {
        if (useTabularFormat) {
            "${(safeCurrent + 1).toString().padStart(2, '0')} / ${safeCount.toString().padStart(2, '0')}"
        } else if (safeCount > 8) {
            "${safeCurrent + 1} / $safeCount"
        } else {
            "Page ${safeCurrent + 1} of $safeCount"
        }
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            onClick = onTapJump,
            shape = RoundedCornerShape(999.dp),
            color = Color(0xD6101118),
            border = BorderStroke(1.dp, GlassBorder),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .heightIn(min = 34.dp)
                .testTag(testTag)
                .semantics { contentDescription = "Page ${safeCurrent + 1} of $safeCount. Tap to jump to a page." }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (safeCount in 2..8) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        repeat(safeCount) { idx ->
                            val active = idx == safeCurrent
                            val dotWidth by animateDpAsState(
                                targetValue = if (active) 18.dp else 5.dp,
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                label = "pager_dot_w"
                            )
                            val dotColor by animateColorAsState(
                                targetValue = if (active) accentColor else Color(0x3DFFFFFF),
                                animationSpec = tween(180),
                                label = "pager_dot_c"
                            )
                            Box(
                                modifier = Modifier
                                    .height(5.dp)
                                    .width(dotWidth)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                        }
                    }
                }
                if (showPageLabel || safeCount > 8 || safeCount == 1) {
                    if (safeCount in 2..8) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(10.dp)
                                .background(Color(0x24FFFFFF))
                        )
                    }
                    Text(
                        text = counterText,
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.4.sp,
                        maxLines = 1,
                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                    )
                }
                if (safeCount > 1) {
                    Icon(
                        imageVector = Icons.Rounded.UnfoldMore,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
        if (onAddPage != null) {
            Surface(
                onClick = onAddPage,
                shape = CircleShape,
                color = Color(0xD6101118),
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(34.dp)
                    .testTag("${testTag}_add_page")
                    .semantics { contentDescription = "Add or jump to new note page" }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "+",
                        color = accentColor,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

/**
 * Refined dark-glass modal sheet for quick jumping across Manual pages or AI Arc pages.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NovaPageJumpSheet(
    title: String,
    items: List<NovaJumpPageItem>,
    currentIndex: Int,
    accentColor: Color,
    onSelectPage: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Onyx,
        scrimColor = Color(0xB8000000),
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color(0x33FFFFFF))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                color = PureWhite,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(items, key = { _, item -> item.index }) { _, item ->
                    val selected = item.index == currentIndex
                    Surface(
                        onClick = { onSelectPage(item.index) },
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) accentColor.copy(alpha = 0.14f) else OnyxRaised,
                        border = BorderStroke(
                            1.dp,
                            if (selected) accentColor.copy(alpha = 0.45f) else GlassBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("jump_page_${item.index}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) accentColor.copy(alpha = 0.22f) else GlassFill
                            ) {
                                Text(
                                    text = item.badge,
                                    color = if (selected) accentColor else TextSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.4.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    color = if (selected) PureWhite else TextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (item.subtitle.isNotBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = item.subtitle,
                                        color = TextTertiary,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (item.isPartial) {
                                Text(
                                    text = "Partial",
                                    color = ChampagneGold.copy(alpha = 0.85f),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            } else if (selected) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(accentColor)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
