package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AiRecapEngine
import com.example.ai.RecapHighlight
import com.example.ai.RecapPromptConfig.HighlightCategory
import com.example.ai.RecapPromptConfig.RecapLanguage
import com.example.data.local.NotePageEntity
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFill
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack

// Highlight colors are sourced verbatim from RecapPromptConfig.HighlightCategory:
// CHARACTER #9CC7E4 · TWIST #D9BE82 · POWER #56B6C2 · CRITICAL #C97882 · LOCATION #9AA4B2

data class RecapUiState(
    val isGenerating: Boolean = false,
    val activeItemId: String? = null,
    val activeLanguage: RecapLanguage = RecapLanguage.EN,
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
                        .heightIn(min = 30.dp)
                        .testTag("recap_lang_${entry.code}")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = entry.badge,
                            color = if (selected) ChampagneGold else TextTertiary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp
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
            enabled -> Color(0x24E6C88A)
            else -> GlassFill
        },
        border = BorderStroke(
            1.dp,
            when {
                isBusy -> Color(HighlightCategory.CRITICAL.fgArgb).copy(alpha = 0.45f)
                enabled -> ChampagneGold.copy(alpha = 0.42f)
                else -> GlassBorder
            }
        ),
        modifier = modifier
            .heightIn(min = 36.dp)
            .testTag("recap_action_button")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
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
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = if (isBusy) "Stop" else label,
                color = when {
                    isBusy -> Color(HighlightCategory.CRITICAL.fgArgb)
                    enabled -> PureWhite
                    else -> TextTertiary
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun RecapStepLoadingBar(
    stepText: String,
    progressFraction: Float,
    modifier: Modifier = Modifier
) {
    val animProgress by animateFloatAsState(
        targetValue = progressFraction.coerceIn(0.06f, 1f),
        animationSpec = tween(420),
        label = "recap_step_progress"
    )
    val shimmer = rememberInfiniteTransition(label = "recap_shimmer")
    val pulseAlpha by shimmer.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "recap_pulse_alpha"
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xCC111219),
        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            AnimatedContent(
                targetState = stepText,
                transitionSpec = {
                    (fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 }) togetherWith
                        (fadeOut(tween(140)) + slideOutVertically(tween(160)) { -it / 2 })
                },
                label = "recap_step_text"
            ) { text ->
                Text(
                    text = text,
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x22FFFFFF))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(animProgress)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(HighlightCategory.CHARACTER.fgArgb).copy(alpha = 0.72f * pulseAlpha),
                                    Color(HighlightCategory.TWIST.fgArgb).copy(alpha = 0.92f * pulseAlpha)
                                )
                            )
                        )
                )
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
    aiPages: List<NotePageEntity>,
    recapState: RecapUiState,
    isCurrentItemGenerating: Boolean,
    onLanguageChange: (RecapLanguage) -> Unit,
    onTriggerRecap: (forceRestart: Boolean) -> Unit,
    onCancelRecap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val unitWord = if (mediaType.equals("manga", ignoreCase = true)) "Ch" else "Ep"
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Compact AI toolbar row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (currentProgress > 0) {
                        "Spoiler-safe through $unitWord $currentProgress"
                    } else {
                        "Log progress first to unlock recaps"
                    },
                    color = TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (maxCovered > 0) {
                    val statusTag = if (hasPartial) {
                        "Saved up to $unitWord $maxCovered · Partial"
                    } else {
                        "Saved up to $unitWord $maxCovered · Complete"
                    }
                    Text(
                        text = statusTag,
                        color = if (hasPartial) Color(HighlightCategory.TWIST.fgArgb) else Color(HighlightCategory.CHARACTER.fgArgb),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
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
        }

        // Single-line step loading bar (replaces heavy spinner)
        AnimatedVisibility(
            visible = isCurrentItemGenerating && recapState.stepText.isNotBlank(),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180))
        ) {
            RecapStepLoadingBar(
                stepText = recapState.stepText,
                progressFraction = recapState.progressFraction
            )
        }

        // Inline recoverable error banner (preserves all saved checkpoints)
        val err = recapState.errorMessage
        if (!isCurrentItemGenerating && !err.isNullOrBlank()) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val debugTokenToCopy = if (
                com.example.BuildConfig.DEBUG && err.contains("App Check", ignoreCase = true)
            ) {
                remember(err) { com.example.platform.getStoredAppCheckDebugToken(context) }
            } else null

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(HighlightCategory.CRITICAL.bgArgb),
                border = BorderStroke(1.dp, Color(HighlightCategory.CRITICAL.fgArgb).copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = err,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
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
                                    modifier = Modifier.heightIn(min = 32.dp)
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

        // Highlight category legend (compact, muted luxury dots)
        if (aiPages.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                HighlightCategory.legendOrder.forEach { cat ->
                    val (fg, _) = categoryColors(cat)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(fg)
                        )
                        Text(
                            text = cat.label,
                            color = TextTertiary,
                            fontSize = 10.5.sp
                        )
                    }
                }
            }
        }

        // Arc-based paginated cards OR calm empty state
        if (aiPages.isEmpty() && !isCurrentItemGenerating) {
            SpatialGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = ChampagneGold.copy(alpha = 0.78f),
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = if (currentProgress > 0) {
                            "No ${language.displayName} recap yet"
                        } else {
                            "Nothing watched yet"
                        },
                        color = PureWhite,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                    Text(
                        text = if (currentProgress > 0) {
                            "Tap Recap to build concise, spoiler-safe story notes strictly up to $unitWord $currentProgress. Your manual notes stay untouched."
                        } else {
                            "Advance your progress past $unitWord 0 and tap Recap to generate spoiler-safe key points."
                        },
                        color = TextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(aiPages, key = { _, n -> n.id }) { idx, page ->
                    val fromEp = page.coveredFromEp ?: 1
                    val toEp = page.coveredToEp ?: currentProgress
                    val rangeLabel = if (fromEp == toEp) "$unitWord $fromEp" else "$unitWord $fromEp–$toEp"
                    val parsed = remember(page.highlightsJson, rangeLabel) {
                        AiRecapEngine.decodeHighlightsMetadata(page.highlightsJson, rangeLabel)
                    }
                    SpatialGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (aiPages.size > 1) {
                                            "ARC ${idx + 1} · $rangeLabel"
                                        } else {
                                            rangeLabel
                                        },
                                        color = Color(HighlightCategory.TWIST.fgArgb),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.2.sp
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = parsed.arcTitle,
                                        color = PureWhite,
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.5.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (page.isPartial) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = Color(HighlightCategory.TWIST.bgArgb),
                                        border = BorderStroke(1.dp, Color(HighlightCategory.TWIST.fgArgb).copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = "Partial",
                                            color = Color(HighlightCategory.TWIST.fgArgb),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                            if (parsed.statusLine.isNotBlank()) {
                                Text(
                                    text = parsed.statusLine,
                                    color = Color(HighlightCategory.LOCATION.fgArgb),
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            if (parsed.bullets.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                    parsed.bullets.forEach { bullet ->
                                        val bulletStyled = remember(bullet.content, bullet.highlights) {
                                            buildHighlightedRecapText(bullet.content, bullet.highlights)
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (bullet.epRef.isNotBlank()) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = Color(0x1E9AA4B2),
                                                    modifier = Modifier.padding(top = 2.dp)
                                                ) {
                                                    Text(
                                                        text = bullet.epRef,
                                                        color = Color(HighlightCategory.LOCATION.fgArgb),
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = bulletStyled,
                                                color = TextPrimary,
                                                fontSize = 13.5.sp,
                                                lineHeight = 20.5.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            } else {
                                val legacyStyled = remember(page.text, parsed.legacyHighlights) {
                                    buildHighlightedRecapText(page.text, parsed.legacyHighlights)
                                }
                                Text(
                                    text = legacyStyled,
                                    color = TextPrimary,
                                    fontSize = 13.5.sp,
                                    lineHeight = 21.sp
                                )
                            }
                        }
                    }
                }
                if (!isCurrentItemGenerating && aiPages.isNotEmpty() && currentProgress > 0) {
                    item(key = "recap_footer_regenerate") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onTriggerRecap(true) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Regenerate AI recap",
                                    tint = TextTertiary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Rebuild ${language.displayName} recap from $unitWord 1",
                                    color = TextTertiary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }
                }
            }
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
        // Enforce tie-breaker priority: CRITICAL > TWIST > POWER > CHARACTER > LOCATION
        // with exact character-for-character substring matching and non-overlapping spans.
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
