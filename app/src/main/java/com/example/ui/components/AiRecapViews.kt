package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AiRecapEngine
import com.example.ai.RecapHighlight
import com.example.ai.RecapPromptConfig.HighlightCategory
import com.example.ai.RecapPromptConfig.RecapLanguage
import com.example.ai.RecapPromptConfig.SpoilerMode
import com.example.data.local.NotePageEntity
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFill
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlinx.coroutines.launch

// Highlight colors sourced verbatim from RecapPromptConfig.HighlightCategory:
// CHARACTER #9CC7E4 · TWIST #D9BE82 · POWER #56B6C2 · CRITICAL #C97882 · LOCATION #9AA4B2

data class RecapUiState(
    val isGenerating: Boolean = false,
    val activeItemId: String? = null,
    val activeLanguage: RecapLanguage = RecapLanguage.EN,
    val activeSpoilerMode: SpoilerMode = SpoilerMode.FULL,
    val stepIndex: Int = 0,
    val stepText: String = "",
    val progressFraction: Float = 0f,
    val errorMessage: String? = null
)

enum class NotesMode { MANUAL, AI }

@Composable
fun NotesModeToggle(
    mode: NotesMode,
    onSelect: (NotesMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.heightIn(min = 38.dp),
        shape = RoundedCornerShape(999.dp),
        color = Color(0xCC121319),
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            NotesModePill(
                label = "Manual",
                selected = mode == NotesMode.MANUAL,
                onClick = { onSelect(NotesMode.MANUAL) },
                testTag = "notes_mode_manual"
            )
            NotesModePill(
                label = "AI",
                selected = mode == NotesMode.AI,
                onClick = { onSelect(NotesMode.AI) },
                testTag = "notes_mode_ai"
            )
        }
    }
}

@Composable
private fun NotesModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val bg by animateColorAsState(
        targetValue = if (selected) GlassFillBright else Color.Transparent,
        animationSpec = tween(160),
        label = "notes_mode_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) PureWhite else TextSecondary,
        animationSpec = tween(160),
        label = "notes_mode_fg"
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = if (selected) BorderStroke(1.dp, GlassBorder) else null,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 32.dp)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = fg,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
        }
    }
}

@Composable
fun RecapSpoilerModeToggle(
    spoilerMode: SpoilerMode,
    enabled: Boolean,
    onSelect: (SpoilerMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = Color(0xCC121319),
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Row(
            modifier = Modifier.padding(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SpoilerMode.entries.forEach { entry ->
                val selected = entry == spoilerMode
                val bg by animateColorAsState(
                    targetValue = when {
                        selected && entry == SpoilerMode.SPOILER_FREE ->
                            Color(HighlightCategory.CHARACTER.fgArgb).copy(alpha = 0.18f)
                        selected -> GlassFillBright
                        else -> Color.Transparent
                    },
                    animationSpec = tween(160),
                    label = "spoiler_mode_bg"
                )
                val fg by animateColorAsState(
                    targetValue = when {
                        selected && entry == SpoilerMode.SPOILER_FREE -> Color(HighlightCategory.CHARACTER.fgArgb)
                        selected -> PureWhite
                        else -> TextTertiary
                    },
                    animationSpec = tween(160),
                    label = "spoiler_mode_fg"
                )
                Surface(
                    onClick = { if (enabled) onSelect(entry) },
                    shape = RoundedCornerShape(999.dp),
                    color = bg,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 30.dp)
                        .testTag("recap_spoiler_${entry.code}")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (entry == SpoilerMode.SPOILER_FREE) "Spoiler-Free" else "Full",
                            color = fg,
                            fontSize = 10.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RecapLanguageToggle(
    language: RecapLanguage,
    enabled: Boolean,
    onSelect: (RecapLanguage) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = Color(0xCC121319),
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Row(
            modifier = Modifier.padding(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RecapLanguage.entries.forEach { entry ->
                val selected = entry == language
                Surface(
                    onClick = { if (enabled) onSelect(entry) },
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) ChampagneGold.copy(alpha = 0.18f) else Color.Transparent,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 30.dp)
                        .testTag("recap_lang_${entry.code}")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = entry.badge,
                            color = if (selected) ChampagneGold else TextTertiary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RecapActionButton(
    label: String,
    isBusy: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = { if (isBusy) onCancel() else if (enabled) onClick() },
        shape = RoundedCornerShape(999.dp),
        color = when {
            isBusy -> Color(0x28C45A68)
            enabled -> Color(0x22D9BE82)
            else -> GlassFill
        },
        border = BorderStroke(
            1.dp,
            when {
                isBusy -> Color(HighlightCategory.CRITICAL.fgArgb).copy(alpha = 0.45f)
                enabled -> ChampagneGold.copy(alpha = 0.40f)
                else -> GlassBorder
            }
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 34.dp)
            .testTag("recap_action_button")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (isBusy) Icons.Rounded.Close else Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = when {
                    isBusy -> Color(HighlightCategory.CRITICAL.fgArgb)
                    enabled -> ChampagneGold
                    else -> TextTertiary
                },
                modifier = Modifier.size(13.5.dp)
            )
            Text(
                text = if (isBusy) "Stop" else label,
                color = when {
                    isBusy -> Color(HighlightCategory.CRITICAL.fgArgb)
                    enabled -> PureWhite
                    else -> TextTertiary
                },
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

/**
 * Luxury living generation rail:
 * - Continuous ~60fps multi-stop obsidian / icy-blue / champagne-gold / cyan shimmer sweep
 * - Subtle breathing indicator dot beside minimal concise phase text
 * - Zero verbose filler text, zero harsh neon glow
 */
@Composable
fun RecapStepLoadingBar(
    stepText: String,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "recap_living_rail")
    val shimmerOffset by infinite.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1650, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "recap_shimmer_sweep"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 920, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "recap_dot_breathe"
    )

    val obsidian = Color(0xFF14151C)
    val icyBlue = Color(HighlightCategory.CHARACTER.fgArgb)
    val gold = Color(HighlightCategory.TWIST.fgArgb)
    val cyan = Color(HighlightCategory.POWER.fgArgb)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xD90E0F15),
        border = BorderStroke(1.dp, Color(0x1EFFFFFF))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .graphicsLayer {
                            val s = 0.85f + 0.30f * breathe
                            scaleX = s
                            scaleY = s
                            alpha = 0.52f + 0.48f * breathe
                        }
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(icyBlue, gold))
                        )
                )
                AnimatedContent(
                    targetState = stepText,
                    transitionSpec = {
                        (fadeIn(tween(200)) + slideInVertically(tween(220)) { it / 2 }) togetherWith
                            (fadeOut(tween(150)) + slideOutVertically(tween(170)) { -it / 2 })
                    },
                    label = "recap_phase_label"
                ) { text ->
                    Text(
                        text = text,
                        color = TextPrimary.copy(alpha = 0.92f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Continuous multi-stop shimmer rail
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(obsidian)
            ) {
                val startStop = (shimmerOffset - 0.35f).coerceIn(0f, 1f)
                val midA = (shimmerOffset - 0.12f).coerceIn(0f, 1f)
                val midB = shimmerOffset.coerceIn(0f, 1f)
                val midC = (shimmerOffset + 0.12f).coerceIn(0f, 1f)
                val endStop = (shimmerOffset + 0.35f).coerceIn(0f, 1f)

                val railBrush = if (endStop > startStop + 0.01f) {
                    Brush.horizontalGradient(
                        0f to obsidian,
                        startStop to obsidian,
                        midA to icyBlue.copy(alpha = 0.78f),
                        midB to gold.copy(alpha = 0.95f),
                        midC to cyan.copy(alpha = 0.78f),
                        endStop to obsidian,
                        1f to obsidian
                    )
                } else {
                    Brush.horizontalGradient(listOf(obsidian, icyBlue.copy(alpha = 0.45f), obsidian))
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(railBrush)
                )
            }
        }
    }
}

/**
 * Dark-glass skeleton card matching the exact peek-pager card geometry,
 * featuring a subtle diagonal light sweep across faint rounded episode rows.
 */
@Composable
private fun RecapSkeletonCard(
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "recap_skeleton_sweep")
    val sweep by infinite.animateFloat(
        initialValue = -400f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1550, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "recap_skeleton_x"
    )
    val rowBrush = Brush.linearGradient(
        colors = listOf(
            Color(0x12FFFFFF),
            Color(0x28E8EEF5),
            Color(0x12FFFFFF)
        ),
        start = Offset(sweep - 260f, sweep - 260f),
        end = Offset(sweep + 120f, sweep + 120f)
    )

    SpatialGlassSurface(
        modifier = modifier.fillMaxSize(),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .width(96.dp)
                        .height(10.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(rowBrush)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.68f)
                        .height(20.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(rowBrush)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(rowBrush)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0x12FFFFFF))
            )
            repeat(5) { idx ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(20.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(rowBrush)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(if (idx % 2 == 0) 0.96f else 0.88f)
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(rowBrush)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(if (idx % 3 == 0) 0.62f else 0.76f)
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(rowBrush)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiRecapPanel(
    mediaType: String,
    currentProgress: Int,
    language: RecapLanguage,
    spoilerMode: SpoilerMode,
    aiPages: List<NotePageEntity>,
    recapState: RecapUiState,
    isCurrentItemGenerating: Boolean,
    onLanguageChange: (RecapLanguage) -> Unit,
    onSpoilerModeChange: (SpoilerMode) -> Unit,
    onTriggerRecap: (forceRestart: Boolean) -> Unit,
    onCancelRecap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val unitWord = if (
        mediaType.equals("manga", ignoreCase = true) ||
        mediaType.equals("manhwa", ignoreCase = true)
    ) "Ch" else "Ep"

    val maxCovered = remember(aiPages) {
        aiPages.mapNotNull { it.coveredToEp }.maxOrNull() ?: 0
    }
    val hasPartial = remember(aiPages, maxCovered, currentProgress) {
        aiPages.any { it.isPartial } || (maxCovered in 1 until currentProgress)
    }
    val canGenerate = currentProgress > 0 && (aiPages.isEmpty() || maxCovered < currentProgress || hasPartial)
    val buttonLabel = when {
        aiPages.isEmpty() -> "Recap"
        hasPartial || maxCovered < currentProgress -> "Continue"
        else -> "Recap"
    }

    // Silent backend-only +5 page expansion cap (never displayed as a limit warning).
    val silentSoftCap = remember(aiPages.size) {
        computeSoftPageCap(filledOrHighestCount = aiPages.size, baseCap = 5, step = 5)
    }
    // Live pager count: real pages + 1 sleek skeleton slot while generating the next page.
    val pagerItemCount = remember(aiPages.size, isCurrentItemGenerating, silentSoftCap) {
        val rawCount = aiPages.size + if (isCurrentItemGenerating) 1 else 0
        rawCount.coerceAtLeast(1).coerceAtMost(silentSoftCap)
    }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pagerItemCount })
    val scope = rememberCoroutineScope()
    var showJumpSheet by remember { mutableStateOf(false) }

    // Smoothly focus the latest skeleton card when a new chunk begins, then crossfade in place.
    LaunchedEffect(aiPages.size, isCurrentItemGenerating) {
        if (isCurrentItemGenerating && aiPages.isNotEmpty() && pagerItemCount > 1) {
            val target = (pagerItemCount - 1).coerceAtLeast(0)
            if (pagerState.currentPage != target) {
                pagerState.animateScrollToPage(target)
            }
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Row 1: Language toggle (left) + Recap/Continue action (right) — generous breathing room on all widths
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            RecapLanguageToggle(
                language = language,
                enabled = !isCurrentItemGenerating,
                onSelect = onLanguageChange
            )
            RecapActionButton(
                label = buttonLabel,
                isBusy = isCurrentItemGenerating,
                enabled = currentProgress > 0 && (canGenerate || aiPages.isNotEmpty()),
                onClick = { onTriggerRecap(false) },
                onCancel = onCancelRecap
            )
        }

        // Row 2: Restrained Spoiler Mode toggle + conditional "Spoiler-free" badge (ONLY when active) & saved range
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            RecapSpoilerModeToggle(
                spoilerMode = spoilerMode,
                enabled = !isCurrentItemGenerating,
                onSelect = onSpoilerModeChange
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (spoilerMode == SpoilerMode.SPOILER_FREE) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(HighlightCategory.CHARACTER.bgArgb),
                        border = BorderStroke(
                            1.dp,
                            Color(HighlightCategory.CHARACTER.fgArgb).copy(alpha = 0.28f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = Color(HighlightCategory.CHARACTER.fgArgb),
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = "Spoiler-free",
                                color = Color(HighlightCategory.CHARACTER.fgArgb),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
                if (maxCovered > 0) {
                    Text(
                        text = if (hasPartial) "$unitWord 1–$maxCovered · Partial" else "$unitWord 1–$maxCovered",
                        color = if (hasPartial) Color(HighlightCategory.TWIST.fgArgb) else TextTertiary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Luxury living shimmer progress bar
        AnimatedVisibility(
            visible = isCurrentItemGenerating && recapState.stepText.isNotBlank(),
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            RecapStepLoadingBar(stepText = recapState.stepText)
        }

        // Inline recoverable error banner (preserves all saved checkpoints + debug token copy)
        val err = recapState.errorMessage
        if (!isCurrentItemGenerating && !err.isNullOrBlank()) {
            val context = LocalContext.current
            val debugTokenToCopy = if (
                com.example.BuildConfig.DEBUG && err.contains("App Check", ignoreCase = true)
            ) {
                remember(err) { com.example.platform.getStoredAppCheckDebugToken(context) }
            } else null

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(HighlightCategory.CRITICAL.bgArgb),
                border = BorderStroke(1.dp, Color(HighlightCategory.CRITICAL.fgArgb).copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = err,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        lineHeight = 16.5.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (debugTokenToCopy != null || currentProgress > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (debugTokenToCopy != null) {
                                Surface(
                                    onClick = {
                                        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                        cm?.setPrimaryClip(
                                            android.content.ClipData.newPlainText("App Check Debug Token", debugTokenToCopy)
                                        )
                                        android.widget.Toast.makeText(
                                            context,
                                            "Debug token copied",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = GlassFillBright,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .heightIn(min = 32.dp)
                                        .testTag("copy_appcheck_debug_token")
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Copy Token",
                                            color = FrostCyan,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            if (currentProgress > 0) {
                                Surface(
                                    onClick = { onTriggerRecap(false) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = GlassFillBright,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .heightIn(min = 32.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (maxCovered > 0) "Continue" else "Retry",
                                            color = ChampagneGold,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Restrained 5-token legend (visible once pages exist)
        if (aiPages.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
            ) {
                HighlightCategory.legendOrder.forEach { cat ->
                    val (fg, _) = categoryColors(cat)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.5.dp)
                                .clip(CircleShape)
                                .background(fg)
                        )
                        Text(
                            text = cat.label,
                            color = TextTertiary,
                            fontSize = 10.sp,
                            letterSpacing = 0.2.sp
                        )
                    }
                }
            }
        }

        // Main peek-pager content area with smooth crossfade from skeleton -> finished card
        if (aiPages.isEmpty() && !isCurrentItemGenerating) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                SpatialGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 34.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = ChampagneGold.copy(alpha = 0.78f),
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = when {
                                currentProgress <= 0 -> "Nothing logged yet"
                                spoilerMode == SpoilerMode.SPOILER_FREE -> "No spoiler-free ${language.displayName} recap"
                                else -> "No ${language.displayName} recap yet"
                            },
                            color = PureWhite,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.5.sp,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = when {
                                currentProgress <= 0 ->
                                    "Advance past $unitWord 0 and tap Recap for episode-by-episode notes."
                                spoilerMode == SpoilerMode.SPOILER_FREE ->
                                    "Tap Recap for light, twist-free ${unitWord}-by-${unitWord} notes through $unitWord $currentProgress."
                                else ->
                                    "Tap Recap for crisp ${unitWord}-by-${unitWord} notes strictly through $unitWord $currentProgress. Manual notes stay untouched."
                            },
                            color = TextSecondary,
                            fontSize = 12.5.sp,
                            lineHeight = 18.5.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            NovaPeekPager(
                state = pagerState,
                modifier = Modifier.weight(1f)
            ) { pageIndex, _ ->
                val pageEntity = aiPages.getOrNull(pageIndex)
                AnimatedContent(
                    targetState = pageEntity,
                    transitionSpec = { fadeIn(tween(340)) togetherWith fadeOut(tween(220)) },
                    label = "recap_card_crossfade_$pageIndex"
                ) { entity ->
                    if (entity == null) {
                        RecapSkeletonCard()
                    } else {
                        AiRecapPageCard(
                            page = entity,
                            arcNumber = pageIndex + 1,
                            totalArcs = aiPages.size,
                            unitWord = unitWord,
                            currentProgress = currentProgress,
                            language = language,
                            showRebuildFooter = !isCurrentItemGenerating && pageIndex == aiPages.lastIndex && currentProgress > 0,
                            onRebuild = { onTriggerRecap(true) }
                        )
                    }
                }
            }

            // Minimal obsidian page indicator + tap-to-jump
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                NovaPageIndicator(
                    currentPage = pagerState.currentPage,
                    pageCount = pagerItemCount,
                    accentColor = if (spoilerMode == SpoilerMode.SPOILER_FREE) {
                        Color(HighlightCategory.CHARACTER.fgArgb)
                    } else {
                        ChampagneGold
                    },
                    onTapJump = { if (aiPages.size > 1) showJumpSheet = true },
                    testTag = "ai_notes_page_indicator"
                )
            }
        }
    }

    if (showJumpSheet) {
        val jumpItems = remember(aiPages, unitWord, currentProgress) {
            aiPages.mapIndexed { idx, page ->
                val fromEp = page.coveredFromEp ?: 1
                val toEp = page.coveredToEp ?: currentProgress
                val range = if (fromEp == toEp) "$unitWord $fromEp" else "$unitWord $fromEp–$toEp"
                val parsed = AiRecapEngine.decodeHighlightsMetadata(page.highlightsJson, range)
                NovaJumpPageItem(
                    index = idx,
                    badge = formatEpBadge("$unitWord $fromEp") + if (toEp > fromEp) "–${toEp.toString().padStart(2, '0')}" else "",
                    title = parsed.arcTitle,
                    subtitle = parsed.statusLine,
                    isPartial = page.isPartial
                )
            }
        }
        NovaPageJumpSheet(
            title = "Jump to Arc",
            items = jumpItems,
            currentIndex = pagerState.currentPage,
            accentColor = ChampagneGold,
            onSelectPage = { idx ->
                showJumpSheet = false
                scope.launch { pagerState.animateScrollToPage(idx) }
            },
            onDismiss = { showJumpSheet = false }
        )
    }
}

@Composable
private fun AiRecapPageCard(
    page: NotePageEntity,
    arcNumber: Int,
    totalArcs: Int,
    unitWord: String,
    currentProgress: Int,
    language: RecapLanguage,
    showRebuildFooter: Boolean,
    onRebuild: () -> Unit
) {
    val fromEp = page.coveredFromEp ?: 1
    val toEp = page.coveredToEp ?: currentProgress
    val rangeLabel = if (fromEp == toEp) "$unitWord $fromEp" else "$unitWord $fromEp–$toEp"
    val parsed = remember(page.highlightsJson, rangeLabel) {
        AiRecapEngine.decodeHighlightsMetadata(page.highlightsJson, rangeLabel)
    }

    SpatialGlassSurface(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(24.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "header") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (totalArcs > 1) {
                                    "ARC $arcNumber · $rangeLabel"
                                } else {
                                    rangeLabel
                                },
                                color = Color(HighlightCategory.TWIST.fgArgb),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            )
                            if (page.isPartial) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color(HighlightCategory.TWIST.bgArgb),
                                    border = BorderStroke(
                                        1.dp,
                                        Color(HighlightCategory.TWIST.fgArgb).copy(alpha = 0.35f)
                                    )
                                ) {
                                    Text(
                                        text = "Partial",
                                        color = Color(HighlightCategory.TWIST.fgArgb),
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = parsed.arcTitle,
                            color = PureWhite,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            lineHeight = 22.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (parsed.statusLine.isNotBlank()) {
                            Spacer(Modifier.height(1.dp))
                            Text(
                                text = parsed.statusLine,
                                color = Color(HighlightCategory.LOCATION.fgArgb),
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color(0x14FFFFFF))
                        )
                    }
                }

                if (parsed.bullets.isNotEmpty()) {
                    itemsIndexed(
                        items = parsed.bullets,
                        key = { idx, b -> "${page.id}_${b.epRef}_$idx" }
                    ) { _, bullet ->
                        val bulletStyled = remember(bullet.content, bullet.highlights) {
                            buildHighlightedRecapText(bullet.content, bullet.highlights)
                        }
                        val formattedBadge = remember(bullet.epRef) {
                            formatEpBadge(bullet.epRef)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (formattedBadge.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = Color(0x1E9AA4B2),
                                    border = BorderStroke(0.5.dp, Color(0x289AA4B2)),
                                    modifier = Modifier.padding(top = 2.dp)
                                ) {
                                    Text(
                                        text = formattedBadge,
                                        color = Color(HighlightCategory.LOCATION.fgArgb),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.3.sp,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                                    )
                                }
                            }
                            Text(
                                text = bulletStyled,
                                color = TextPrimary,
                                fontSize = 13.5.sp,
                                lineHeight = 21.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                } else {
                    item(key = "legacy_text") {
                        val legacyStyled = remember(page.text, parsed.legacyHighlights) {
                            buildHighlightedRecapText(page.text, parsed.legacyHighlights)
                        }
                        Text(
                            text = legacyStyled,
                            color = TextPrimary,
                            fontSize = 13.5.sp,
                            lineHeight = 21.5.sp
                        )
                    }
                }

                if (showRebuildFooter) {
                    item(key = "rebuild_footer") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(onClick = onRebuild)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Rebuild AI recap",
                                    tint = TextTertiary,
                                    modifier = Modifier.size(13.5.dp)
                                )
                                Text(
                                    text = "Rebuild ${language.displayName} from $unitWord 1",
                                    color = TextTertiary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }
                }
            }

            // Subtle bottom edge fade so scrolled episode lines dissolve cleanly into obsidian
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(22.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xCC0A0A0E))
                        )
                    )
            )
        }
    }
}

private fun categoryColors(category: HighlightCategory): Pair<Color, Color> =
    Color(category.fgArgb) to Color(category.bgArgb)

private fun buildHighlightedRecapText(
    rawText: String,
    highlights: List<RecapHighlight>
): AnnotatedString {
    if (highlights.isEmpty() || rawText.isBlank()) {
        return AnnotatedString(rawText)
    }
    return buildAnnotatedString {
        append(rawText)
        val occupied = BooleanArray(rawText.length)
        val sorted = highlights
            .filter { it.text.length >= 2 }
            .sortedWith(
                compareByDescending<RecapHighlight> { it.category.priority }
                    .thenByDescending { it.text.length }
            )
            .take(com.example.ai.RecapPromptConfig.MAX_HIGHLIGHTS_PER_BULLET)
        for (h in sorted) {
            val (fg, bg) = categoryColors(h.category)
            val idx = rawText.indexOf(h.text, ignoreCase = false)
            if (idx < 0) continue
            val end = (idx + h.text.length).coerceAtMost(rawText.length)
            var overlaps = false
            for (i in idx until end) {
                if (occupied[i]) {
                    overlaps = true
                    break
                }
            }
            if (!overlaps) {
                for (i in idx until end) occupied[i] = true
                addStyle(
                    style = SpanStyle(
                        color = fg,
                        background = bg,
                        fontWeight = FontWeight.Medium
                    ),
                    start = idx,
                    end = end
                )
            }
        }
    }
}
