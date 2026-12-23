package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.TimelineBuilderProgress
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PerformanceTier
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlin.math.roundToInt

/**
 * Sleek centered obsidian glass overlay showing real async Timeline Builder progress
 * across franchise unification, upcoming verification, cast sync, and watch-order linking.
 */
@Composable
fun TimelineBuilderOverlay(
    state: TimelineBuilderProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val isEco = tier.activeTier == PerformanceTier.ECO_VAULT
    val animatedProgress by animateFloatAsState(
        targetValue = state.progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = if (isEco) 0 else 220),
        label = "timeline_build_progress"
    )
    val displayFraction = if (isEco) state.progress.coerceIn(0f, 1f) else animatedProgress
    val pct = (displayFraction * 100f).roundToInt().coerceIn(0, 100)

    AnimatedVisibility(
        visible = state.visible,
        enter = fadeIn(tween(if (isEco) 0 else 160)),
        exit = fadeOut(tween(if (isEco) 0 else 140)),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xB806070B))
                .clickable(enabled = true, onClick = {}) // Trap taps cleanly behind modal
                .testTag("timeline_builder_overlay"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 28.dp)
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF0F1118))
                    .border(0.85.dp, Color(0xFF282D3E), RoundedCornerShape(22.dp))
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(FrostCyan.copy(alpha = 0.12f))
                            .border(0.75.dp, FrostCyan.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = FrostCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.franchiseName.ifBlank { "Building Timeline" },
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Step ${state.currentStep.coerceAtLeast(1)} of ${state.totalSteps}",
                            fontFamily = InterFontFamily,
                            fontSize = 11.sp,
                            color = TextTertiary
                        )
                    }
                    Text(
                        text = "$pct%",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = FrostCyan
                    )
                }

                // Real progress bar track
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0xFF1A1E2B))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(displayFraction.coerceAtLeast(0.03f))
                            .height(6.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        FrostCyan.copy(alpha = 0.78f),
                                        Color(0xFF9BE7FF)
                                    )
                                )
                            )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.stageText.ifBlank { "Preparing your franchise..." },
                        fontFamily = InterFontFamily,
                        fontSize = 12.5.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 48.dp)
                            .drawBehind {
                                val h = 28.dp.toPx().coerceAtMost(size.height)
                                val top = (size.height - h) / 2f
                                val sw = 0.75.dp.toPx()
                                drawRoundRect(
                                    color = Color(0xFF181B26),
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, h),
                                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                                )
                                drawRoundRect(
                                    color = Color(0xFF2B3144),
                                    topLeft = Offset(sw / 2f, top + sw / 2f),
                                    size = Size((size.width - sw).coerceAtLeast(0f), (h - sw).coerceAtLeast(0f)),
                                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                                    style = Stroke(width = sw)
                                )
                            }
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onCancel)
                            .padding(horizontal = 12.dp)
                            .testTag("timeline_builder_cancel"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Cancel",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}
