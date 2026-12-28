package com.example.ui.components

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.AiRecapEngine
import com.example.ai.RecapBullet
import com.example.ai.RecapEntityChip
import com.example.ai.RecapHighlight
import com.example.ai.RecapJobState
import com.example.ai.RecapPromptConfig.HighlightCategory
import com.example.ai.RecapPromptConfig.RecapLanguage
import com.example.ai.RecapPromptConfig.SpoilerMode
import com.example.ai.RecapTone
import com.example.data.local.EpisodeMemoryEntity
import com.example.data.local.EpisodeRecapPageEntity
import com.example.data.local.MediaAssetRefEntity
import com.example.data.local.NotePageEntity
import com.example.data.local.ProgressLogEntity
import com.example.data.local.RecapJobEntity
import com.example.data.local.RecapStreamCursorEntity
import com.example.data.local.SeasonUnitEntity
import com.example.data.media.EffectiveImageTier
import com.example.data.media.MediaRehydrationSummary
import com.example.data.remote.UnifiedCastMember
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFill
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.Onyx
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlinx.coroutines.launch

private const val FOURTEEN_DAYS_MS = 14L * 86_400_000L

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
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.height(34.dp),
            shape = RoundedCornerShape(999.dp),
            color = Color(0xCC121319),
            border = BorderStroke(1.dp, GlassBorder)
        ) {
            Row(
                modifier = Modifier.padding(2.dp),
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
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .height(30.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(bg)
                .padding(horizontal = 13.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = fg,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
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
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = Color(0xCC121319),
            border = BorderStroke(1.dp, GlassBorder),
            modifier = Modifier.height(30.dp)
        ) {
            Row(modifier = Modifier.padding(2.dp), verticalAlignment = Alignment.CenterVertically) {
                RecapLanguage.entries.forEach { entry ->
                    val selected = entry == language
                    val bg by animateColorAsState(
                        if (selected) GlassFillBright else Color.Transparent,
                        tween(160),
                        label = "lang_bg"
                    )
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(enabled = enabled) { onSelect(entry) }
                            .testTag("recap_lang_${entry.code}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .height(26.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(bg)
                                .padding(horizontal = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = entry.badge,
                                color = if (selected) ChampagneGold else TextTertiary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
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
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = Color(0xCC121319),
            border = BorderStroke(1.dp, GlassBorder),
            modifier = Modifier.height(30.dp)
        ) {
            Row(modifier = Modifier.padding(2.dp), verticalAlignment = Alignment.CenterVertically) {
                SpoilerMode.entries.forEach { entry ->
                    val selected = entry == spoilerMode
                    val bg by animateColorAsState(
                        if (selected) GlassFillBright else Color.Transparent,
                        tween(160),
                        label = "sp_bg"
                    )
                    val fg by animateColorAsState(
                        when {
                            selected && entry == SpoilerMode.SPOILER_FREE -> Color(HighlightCategory.CHARACTER.fgArgb)
                            selected -> PureWhite
                            else -> TextTertiary
                        },
                        tween(160),
                        label = "sp_fg"
                    )
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(enabled = enabled) { onSelect(entry) }
                            .testTag("recap_spoiler_${entry.code}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .height(26.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(bg)
                                .padding(horizontal = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = entry.label,
                                color = fg,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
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
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(enabled = isBusy || enabled) {
                if (isBusy) onCancel() else if (enabled) onClick()
            }
            .testTag("recap_action_button"),
        contentAlignment = Alignment.Center
    ) {
        // Unified matte-obsidian + single ChampagneGold hairline accent (no harsh red clash)
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = when {
                isBusy -> Color(0xCC181A22)
                enabled -> Color(0x1FD9BE82)
                else -> GlassFill
            },
            border = BorderStroke(
                1.dp,
                when {
                    isBusy -> GlassBorder
                    enabled -> ChampagneGold.copy(alpha = 0.42f)
                    else -> GlassBorder
                }
            ),
            modifier = Modifier.height(30.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (isBusy) Icons.Rounded.Close else Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = when {
                        isBusy -> TextSecondary
                        enabled -> ChampagneGold
                        else -> TextTertiary
                    },
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = if (isBusy) "Stop" else label,
                    color = when {
                        isBusy -> TextPrimary
                        enabled -> PureWhite
                        else -> TextTertiary
                    },
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Sleek ~35.dp editorial loading strip with tabular range counter and sweeping hairline bar.
 */
@Composable
fun RecapStepLoadingBar(
    stepText: String,
    progressLabel: String = "",
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "recap_editorial_strip")
    val sweep by infinite.animateFloat(
        initialValue = -0.45f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1550, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "recap_sweep"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "recap_breathe"
    )

    val obsidian = Color(0xFF14151C)
    val gold = ChampagneGold
    val cyan = FrostCyan

    Surface(
        modifier = modifier.fillMaxWidth().height(36.dp),
        shape = RoundedCornerShape(12.dp),
        color = Color(0xE00E0F15),
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .graphicsLayer { alpha = breathe }
                            .clip(CircleShape)
                            .background(gold)
                    )
                    Text(
                        text = stepText,
                        color = TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (progressLabel.isNotBlank()) {
                    Text(
                        text = progressLabel,
                        color = TextTertiary,
                        fontSize = 10.5.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        maxLines = 1
                    )
                }
            }

            // Bottom hairline sweep
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(obsidian)
            ) {
                val startStop = (sweep - 0.30f).coerceIn(0f, 1f)
                val midStop = sweep.coerceIn(0f, 1f)
                val endStop = (sweep + 0.30f).coerceIn(0f, 1f)
                val brush = if (endStop > startStop + 0.01f) {
                    Brush.horizontalGradient(
                        0f to obsidian,
                        startStop to obsidian,
                        midStop to gold.copy(alpha = 0.9f),
                        endStop to cyan.copy(alpha = 0.55f),
                        1f to obsidian
                    )
                } else {
                    Brush.horizontalGradient(listOf(obsidian, gold.copy(alpha = 0.4f), obsidian))
                }
                Box(modifier = Modifier.fillMaxSize().background(brush))
            }
        }
    }
}

@Composable
internal fun RecapSkeletonCard(modifier: Modifier = Modifier) {
    val infinite = rememberInfiniteTransition(label = "recap_skeleton")
    val sweep by infinite.animateFloat(
        initialValue = -350f,
        targetValue = 1150f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "skel_x"
    )
    val brush = Brush.linearGradient(
        colors = listOf(Color(0x10FFFFFF), Color(0x24E8EEF5), Color(0x10FFFFFF)),
        start = Offset(sweep - 220f, sweep - 220f),
        end = Offset(sweep + 120f, sweep + 120f)
    )

    SpatialGlassSurface(
        modifier = modifier.fillMaxSize(),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(Modifier.width(90.dp).height(10.dp).clip(RoundedCornerShape(6.dp)).background(brush))
            Box(Modifier.fillMaxWidth(0.72f).height(20.dp).clip(RoundedCornerShape(8.dp)).background(brush))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x0AFFFFFF))
            )
            repeat(4) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(brush)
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
    spoilerMode: SpoilerMode,
    aiPages: List<NotePageEntity>,
    recapState: RecapUiState,
    isCurrentItemGenerating: Boolean,
    onLanguageChange: (RecapLanguage) -> Unit,
    onSpoilerModeChange: (SpoilerMode) -> Unit,
    onTriggerRecap: (forceRestart: Boolean) -> Unit,
    onCancelRecap: () -> Unit,
    modifier: Modifier = Modifier,
    tone: RecapTone = RecapTone.CINEMATIC,
    activeJob: RecapJobEntity? = null,
    streamCursor: RecapStreamCursorEntity? = null,
    isSeasonCompleted: Boolean = false,
    lastProgressAtMs: Long? = null,
    onToneChange: (RecapTone) -> Unit = {},
    onContinueJob: (String) -> Unit = {},
    onOpenSystemHealth: () -> Unit = {},
    onOpenByokDialog: () -> Unit = {},
    workTitle: String = "",
    units: List<SeasonUnitEntity> = emptyList(),
    activeUnit: SeasonUnitEntity? = null,
    episodePages: List<EpisodeRecapPageEntity> = emptyList(),
    episodeMemories: List<EpisodeMemoryEntity> = emptyList(),
    mediaRefMap: Map<String, MediaAssetRefEntity> = emptyMap(),
    progressLogs: List<ProgressLogEntity> = emptyList(),
    castRoster: List<UnifiedCastMember> = emptyList(),
    heroBackdropUrl: String? = null,
    imageTier: EffectiveImageTier = EffectiveImageTier.BALANCED_HD,
    rehydrationSummary: MediaRehydrationSummary = MediaRehydrationSummary(),
    onSelectUnit: (String) -> Unit = {},
    onSaveEpisodeMemory: (unitId: String, pageUnitNumber: Int, rating10: Int?, reactionTag: String?, noteText: String) -> Unit = { _, _, _, _, _ -> },
    onOpenFullCast: (() -> Unit)? = null,
    onUpgradeLegacyBatch: () -> Unit = {},
    onDismissRehydrationBanner: () -> Unit = {},
    onActivePageLabelChanged: ((String) -> Unit)? = null,
    onRegenerateEpisodePage: ((pageUnitNumber: Int) -> Unit)? = null,
    hasPrebuiltLibraryEntry: ((pageUnitNumber: Int) -> Boolean) = { false },
    onCheckPrebuiltLibrary: ((unitId: String, pageUnitNumber: Int, onResult: (Boolean) -> Unit) -> Unit)? = null,
    onUsePrebuiltLibrary: ((pageUnitNumber: Int) -> Unit)? = null
) {
    val isMovie = mediaType.equals("movie", ignoreCase = true)
    val unitWord = when {
        com.example.domain.ReleaseEligibilityResolver.isPrintMedia(mediaType) -> "Ch"
        isMovie -> "Act"
        else -> "Ep"
    }

    val maxSoloCovered = remember(episodePages) {
        episodePages.maxOfOrNull { it.pageUnitNumber } ?: 0
    }
    val hasSoloJournalPages = episodePages.isNotEmpty()
    // Hide superseded legacy batch cards once solo v3 pages cover the exact range
    val visibleLegacyPages = remember(aiPages, maxSoloCovered) {
        if (maxSoloCovered <= 0) aiPages
        else aiPages.filter { (it.coveredToEp ?: 0) > maxSoloCovered }
    }
    val showLegacyUpgradeButton = remember(visibleLegacyPages, isCurrentItemGenerating) {
        !isCurrentItemGenerating && visibleLegacyPages.any { page ->
            val from = page.coveredFromEp ?: 1
            val to = page.coveredToEp ?: from
            to > from || !hasSoloJournalPages
        }
    }

    val maxCovered = remember(aiPages, episodePages, streamCursor) {
        maxOf(
            aiPages.mapNotNull { it.coveredToEp }.maxOrNull() ?: 0,
            maxSoloCovered,
            streamCursor?.lastCoveredCount ?: 0
        )
    }
    val hasPartial = remember(aiPages, maxCovered, currentProgress, isMovie) {
        !isMovie && (aiPages.any { it.isPartial } || (maxCovered in 1 until currentProgress))
    }
    val isOutOfSync = !isMovie && maxCovered in 1 until currentProgress
    val canGenerate = isMovie || (currentProgress > 0 && (aiPages.isEmpty() || maxCovered < currentProgress || hasPartial))
    val buttonLabel = when {
        isMovie && aiPages.isEmpty() -> if (currentProgress > 0) "Breakdown" else "Pre-Watch"
        aiPages.isEmpty() -> "Recap"
        hasPartial || maxCovered < currentProgress -> "Continue"
        else -> "Recap"
    }

    val daysSinceLastProgress = remember(lastProgressAtMs) {
        val last = lastProgressAtMs ?: return@remember 0
        val diff = System.currentTimeMillis() - last
        if (diff >= FOURTEEN_DAYS_MS) (diff / 86_400_000L).toInt() else 0
    }

    val showToneMenu = remember { mutableStateOf(false) }
    val pagerItemCount = remember(visibleLegacyPages.size, isCurrentItemGenerating) {
        (visibleLegacyPages.size + if (isCurrentItemGenerating && visibleLegacyPages.isEmpty()) 1 else 0).coerceAtLeast(1)
    }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pagerItemCount })
    val scope = rememberCoroutineScope()
    var showJumpSheet by remember { mutableStateOf(false) }

    val isPausedJob = activeJob?.state in RecapJobState.pausedStates
    val errorMatchesSelection = recapState.activeItemId == null ||
        (recapState.activeLanguage == language && recapState.activeSpoilerMode == spoilerMode)
    val inlineError = recapState.errorMessage?.takeIf { errorMatchesSelection }

    val livePhase by com.example.ai.RecapQueueCoordinator.activePhase.collectAsStateWithLifecycle()
    val matchingLivePhase = remember(livePhase, activeJob) {
        val p = livePhase ?: return@remember null
        if (activeJob != null && p.workId == activeJob.workId && p.storageKey == activeJob.storageKey) p.label
        else null
    }
    val editorialStepLabel = remember(matchingLivePhase, activeJob, recapState, unitWord, currentProgress) {
        when {
            !matchingLivePhase.isNullOrBlank() && activeJob?.state == RecapJobState.RUNNING -> matchingLivePhase
            activeJob?.state == RecapJobState.RUNNING -> {
                val from = (activeJob.completedUpToCount + 1).coerceAtLeast(1)
                val to = activeJob.targetCount.coerceAtLeast(from)
                if (isMovie) "Writing Act breakdown…" else if (from == to) "Writing $unitWord $from…" else "Writing $unitWord $from–$to…"
            }
            activeJob?.state == RecapJobState.QUEUED -> "Queued in background"
            recapState.stepText.isNotBlank() -> recapState.stepText
            else -> "Preparing recap"
        }
    }
    val editorialProgressCounter = remember(activeJob, unitWord, currentProgress, isMovie) {
        if (isMovie) ""
        else if (activeJob != null && activeJob.targetCount > 0) {
            "$unitWord ${activeJob.completedUpToCount}/${activeJob.targetCount}"
        } else if (currentProgress > 0) {
            "$unitWord $maxCovered/$currentProgress"
        } else ""
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Unified single-row matte-obsidian AI toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RecapLanguageToggle(
                    language = language,
                    enabled = !isCurrentItemGenerating,
                    onSelect = onLanguageChange
                )
                RecapSpoilerModeToggle(
                    spoilerMode = spoilerMode,
                    enabled = !isCurrentItemGenerating,
                    onSelect = onSpoilerModeChange
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val hasHealthAlert = isPausedJob || !inlineError.isNullOrBlank() || rehydrationSummary.isPaused
                Box {
                    Surface(
                        onClick = { showToneMenu.value = true },
                        shape = CircleShape,
                        color = Color(0xCC121319),
                        border = BorderStroke(
                            1.dp,
                            if (hasHealthAlert) ChampagneGold.copy(alpha = 0.42f) else GlassBorder
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(30.dp)
                            .testTag("recap_tone_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Recap settings & tone: ${tone.label}",
                                tint = if (hasHealthAlert) ChampagneGold else TextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            if (hasHealthAlert) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(5.dp)
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(ChampagneGold)
                                )
                            }
                        }
                    }
                    DropdownMenu(
                        expanded = showToneMenu.value,
                        onDismissRequest = { showToneMenu.value = false },
                        containerColor = Onyx
                    ) {
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Open System Health Inbox",
                                        color = if (hasHealthAlert) ChampagneGold else FrostCyan,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    if (hasHealthAlert) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(ChampagneGold)
                                        )
                                    }
                                }
                            },
                            onClick = {
                                showToneMenu.value = false
                                onOpenSystemHealth()
                            },
                            modifier = Modifier.testTag("tune_open_inbox_item")
                        )
                        androidx.compose.material3.HorizontalDivider(
                            color = GlassBorder.copy(alpha = 0.6f),
                            thickness = 0.75.dp,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                        RecapTone.entries.forEach { preset ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = preset.label,
                                        color = if (preset == tone) ChampagneGold else TextPrimary,
                                        fontWeight = if (preset == tone) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 13.sp
                                    )
                                },
                                onClick = {
                                    showToneMenu.value = false
                                    onToneChange(preset)
                                }
                            )
                        }
                    }
                }
                RecapActionButton(
                    label = buttonLabel,
                    isBusy = isCurrentItemGenerating,
                    enabled = canGenerate || aiPages.isNotEmpty(),
                    onClick = { onTriggerRecap(false) },
                    onCancel = onCancelRecap
                )
            }
        }

        // Single thin ~32-34.dp dismissible priority pill (Error/Paused > Active Recap > Artwork Restore).
        // Full diagnostics stay strictly inside System Health Inbox; offline/stalled artwork stays silent.
        val clampInfo = remember(currentProgress, activeUnit?.verifiedAiredCount, mediaType, isMovie) {
            if (isMovie) com.example.domain.RecapClampResult(currentProgress, false)
            else com.example.domain.ReleaseEligibilityResolver.clampRecapTarget(
                watchedCount = currentProgress,
                verifiedAiredCount = activeUnit?.verifiedAiredCount,
                mediaType = mediaType
            )
        }
        val pillEventKey = remember(isPausedJob, activeJob?.updatedAtMs, inlineError, isCurrentItemGenerating, rehydrationSummary.isActive, clampInfo.reasonTooltip) {
            when {
                isPausedJob && activeJob != null -> "paused_${activeJob.jobId}_${activeJob.updatedAtMs}"
                !inlineError.isNullOrBlank() -> "err_${inlineError.hashCode()}"
                isCurrentItemGenerating -> "gen_$editorialProgressCounter"
                rehydrationSummary.isActive -> "art_${rehydrationSummary.completed}_${rehydrationSummary.total}"
                clampInfo.wasClamped -> "clamp_${currentProgress}_${activeUnit?.verifiedAiredCount}"
                else -> null
            }
        }
        var dismissedPillKey by remember { mutableStateOf<String?>(null) }
        val activePillKind = when {
            pillEventKey == null || pillEventKey == dismissedPillKey -> 0
            !isCurrentItemGenerating && (isPausedJob || !inlineError.isNullOrBlank()) -> 1 // Error/Paused
            isCurrentItemGenerating -> 2 // Active Recap
            rehydrationSummary.isActive -> 3 // Live online Artwork Restore only
            clampInfo.wasClamped -> 4 // Calm clamp tooltip
            else -> 0
        }
        AnimatedVisibility(
            visible = activePillKind != 0,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            when (activePillKind) {
                1 -> {
                    val isAuthIssue = activeJob?.state == RecapJobState.PAUSED_AUTH ||
                        inlineError?.contains("API key", ignoreCase = true) == true
                    val shortText = when {
                        isPausedJob && activeJob != null -> {
                            val pending = "Paused · ${unitWord} ${activeJob.completedUpToCount + 1}–${activeJob.targetCount}"
                            val reason = activeJob.lastErrorHuman?.takeIf { it.isNotBlank() }?.substringBefore(".")
                            if (!reason.isNullOrBlank()) "$pending · $reason" else pending
                        }
                        else -> inlineError.orEmpty().substringBefore(" | ").ifBlank { "Recap paused" }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xE0111219),
                        border = BorderStroke(0.85.dp, ChampagneGold.copy(alpha = 0.34f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 32.dp)
                            .clickable {
                                if (isAuthIssue) onOpenByokDialog() else onOpenSystemHealth()
                            }
                            .testTag("recap_paused_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = shortText,
                                color = ChampagneGold,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (!isAuthIssue && isPausedJob && activeJob != null) {
                                Text(
                                    text = "Continue",
                                    color = FrostCyan,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable { onContinueJob(activeJob.jobId) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                        .testTag("recap_paused_continue_button")
                                )
                            }
                            Text(
                                text = if (isAuthIssue) "Key" else "Inbox",
                                color = if (!isAuthIssue && isPausedJob) TextSecondary else FrostCyan,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable { dismissedPillKey = pillEventKey },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss status",
                                    tint = TextTertiary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
                2 -> {
                    RecapStepLoadingBar(
                        stepText = editorialStepLabel,
                        progressLabel = editorialProgressCounter
                    )
                }
                3, 4 -> {
                    val text = if (activePillKind == 3) rehydrationSummary.statusText else clampInfo.reasonTooltip.orEmpty()
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xD811131A),
                        border = BorderStroke(0.75.dp, GlassBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 32.dp)
                            .testTag("recap_priority_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = text,
                                color = TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        if (activePillKind == 3) onDismissRehydrationBanner()
                                        dismissedPillKey = pillEventKey
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss notice",
                                    tint = TextTertiary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Main 1-Ep Glass Journal Book OR legacy batch fallback / editorial empty card
        if (hasSoloJournalPages && visibleLegacyPages.isEmpty()) {
            EpisodeJournalBook(
                workTitle = workTitle.ifBlank { "Journal" },
                mediaType = mediaType,
                units = units,
                activeUnit = activeUnit,
                pages = episodePages,
                memories = episodeMemories,
                mediaRefMap = mediaRefMap,
                progressLogs = progressLogs,
                castRoster = castRoster,
                heroBackdropUrl = heroBackdropUrl,
                currentProgress = currentProgress,
                language = language,
                spoilerMode = spoilerMode,
                imageTier = imageTier,
                rehydrationSummary = rehydrationSummary,
                isGenerating = isCurrentItemGenerating,
                onSelectUnit = onSelectUnit,
                onSaveEpisodeMemory = onSaveEpisodeMemory,
                onOpenFullCast = onOpenFullCast,
                onRebuild = { onTriggerRecap(true) },
                onRegeneratePage = onRegenerateEpisodePage,
                hasPrebuiltLibraryEntry = hasPrebuiltLibraryEntry,
                onCheckPrebuiltLibrary = onCheckPrebuiltLibrary,
                onUsePrebuiltLibrary = onUsePrebuiltLibrary,
                onDismissRehydrationBanner = onDismissRehydrationBanner,
                onOpenSystemHealth = onOpenSystemHealth,
                onActivePageLabelChanged = onActivePageLabelChanged,
                modifier = Modifier.weight(1f)
            )
        } else if (aiPages.isEmpty() && episodePages.isEmpty() && !isCurrentItemGenerating) {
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
                        if (spoilerMode == SpoilerMode.SPOILER_FREE) {
                            SpoilerFreeBadge()
                        }
                        Text(
                            text = when {
                                isMovie && currentProgress <= 0 -> "Pre-watch briefing ready"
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
                                isMovie && currentProgress <= 0 ->
                                    "Tap Pre-Watch for a spoiler-free primer before you start the film."
                                currentProgress <= 0 ->
                                    "Advance past $unitWord 0 and tap Recap for beat-by-beat notes."
                                spoilerMode == SpoilerMode.SPOILER_FREE ->
                                    "Tap Recap for light, twist-free notes through $unitWord $currentProgress."
                                else ->
                                    "Tap Recap for crisp ${unitWord}-by-${unitWord} beats strictly through $unitWord $currentProgress."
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
                val pageEntity = visibleLegacyPages.getOrNull(pageIndex)
                AnimatedContent(
                    targetState = pageEntity,
                    transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
                    label = "recap_card_$pageIndex"
                ) { entity ->
                    if (entity == null) {
                        RecapSkeletonCard()
                    } else {
                        AiRecapPageCard(
                            page = entity,
                            arcNumber = pageIndex + 1,
                            totalArcs = visibleLegacyPages.size,
                            unitWord = unitWord,
                            currentProgress = currentProgress,
                            language = language,
                            spoilerMode = spoilerMode,
                            maxCovered = maxCovered,
                            isOutOfSync = isOutOfSync && pageIndex == visibleLegacyPages.lastIndex,
                            isSeasonCompleted = isSeasonCompleted && pageIndex == visibleLegacyPages.lastIndex,
                            daysSinceLastProgress = if (pageIndex == 0) daysSinceLastProgress else 0,
                            showRebuildFooter = !isCurrentItemGenerating && pageIndex == visibleLegacyPages.lastIndex,
                            showUpgradeButton = showLegacyUpgradeButton,
                            onUpgradeLegacyBatch = onUpgradeLegacyBatch,
                            onRebuild = { onTriggerRecap(true) }
                        )
                    }
                }
            }

            // Adaptive bottom dock: HIDE "Page 1 of 1" on single-page AI Recap -> slim utility footer
            if (pagerItemCount > 1) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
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
                        useTabularFormat = true,
                        onTapJump = { if (aiPages.size > 1) showJumpSheet = true },
                        testTag = "ai_notes_page_indicator"
                    )
                }
            } else {
                val updatedAgo = remember(aiPages.lastOrNull()?.updatedAt) {
                    val ts = aiPages.lastOrNull()?.updatedAt ?: 0L
                    if (ts > 0L) DateUtils.getRelativeTimeSpanString(ts).toString() else ""
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = buildString {
                            if (updatedAgo.isNotBlank()) append("Updated $updatedAgo")
                            if (maxCovered > 0 && !isMovie) {
                                if (isNotEmpty()) append(" · ")
                                append("$unitWord 1–$maxCovered")
                            }
                        }.ifBlank { "Ready" },
                        color = TextTertiary,
                        fontSize = 11.sp,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (showLegacyUpgradeButton) {
                            Surface(
                                onClick = onUpgradeLegacyBatch,
                                shape = RoundedCornerShape(999.dp),
                                color = ChampagneGold.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("upgrade_legacy_recap_button")
                            ) {
                                Text(
                                    text = "Upgrade to 1-Ep Pages",
                                    color = ChampagneGold,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                        if (!isCurrentItemGenerating && aiPages.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onTriggerRecap(true) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Rebuild recap",
                                    tint = TextTertiary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text("Rebuild", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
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
                    title = parsed.hookTitle.ifBlank { parsed.arcTitle },
                    subtitle = parsed.scopeLabel.ifBlank { parsed.statusLine },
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiRecapPageCard(
    page: NotePageEntity,
    arcNumber: Int,
    totalArcs: Int,
    unitWord: String,
    currentProgress: Int,
    language: RecapLanguage,
    spoilerMode: SpoilerMode,
    maxCovered: Int,
    isOutOfSync: Boolean,
    isSeasonCompleted: Boolean,
    daysSinceLastProgress: Int,
    showRebuildFooter: Boolean,
    showUpgradeButton: Boolean = false,
    onUpgradeLegacyBatch: () -> Unit = {},
    onRebuild: () -> Unit
) {
    val fromEp = page.coveredFromEp ?: 1
    val toEp = page.coveredToEp ?: currentProgress
    val rangeLabel = if (fromEp == toEp) "$unitWord $fromEp" else "$unitWord $fromEp–$toEp"
    val parsed = remember(page.highlightsJson, rangeLabel) {
        AiRecapEngine.decodeHighlightsMetadata(page.highlightsJson, rangeLabel)
    }
    var selectedEntity by remember(page.id) { mutableStateOf<RecapEntityChip?>(null) }

    SpatialGlassSurface(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(24.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "hero_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = parsed.scopeLabel.ifBlank {
                                    if (totalArcs > 1) "ARC $arcNumber · $rangeLabel" else rangeLabel
                                }.uppercase(),
                                color = ChampagneGold,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (spoilerMode == SpoilerMode.SPOILER_FREE) {
                                    SpoilerFreeBadge()
                                }
                                if (isOutOfSync) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = ChampagneGold.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = "Out of sync ($unitWord $maxCovered → $currentProgress)",
                                            color = ChampagneGold,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (daysSinceLastProgress >= 14) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = FrostCyan.copy(alpha = 0.10f),
                                border = BorderStroke(1.dp, FrostCyan.copy(alpha = 0.25f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Rounded.History, contentDescription = null, tint = FrostCyan, modifier = Modifier.size(12.dp))
                                    Text(
                                        text = "Back after $daysSinceLastProgress days · 30s Refresher",
                                        color = FrostCyan,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        Text(
                            text = parsed.hookTitle.ifBlank { parsed.arcTitle },
                            color = PureWhite,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            lineHeight = 23.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (parsed.priorArcBridge.isNotBlank()) {
                            Text(
                                text = parsed.priorArcBridge,
                                color = TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 16.5.sp
                            )
                        }
                    }
                }

                // 2-line 10-Second Pulse (TL;DR)
                if (parsed.tldrLines.isNotEmpty() || parsed.statusLine.isNotBlank()) {
                    item(key = "pulse_tldr") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xCC12131B),
                            border = BorderStroke(1.dp, GlassBorder)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "10-SECOND PULSE",
                                    color = TextTertiary,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp
                                )
                                val lines = if (parsed.tldrLines.isNotEmpty()) parsed.tldrLines.take(2) else listOf(parsed.statusLine)
                                lines.forEach { line ->
                                    Text(
                                        text = line,
                                        color = TextPrimary,
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // Expandable Beat Cards (v2) or graceful plain-text fallback
                if (parsed.bullets.isNotEmpty()) {
                    itemsIndexed(
                        items = parsed.bullets,
                        key = { idx, b -> "${page.id}_${b.epRef}_$idx" }
                    ) { idx, bullet ->
                        RecapBeatCard(
                            bullet = bullet,
                            initiallyExpanded = idx == parsed.bullets.lastIndex || parsed.bullets.size <= 3,
                            allowTwistBlur = spoilerMode == SpoilerMode.FULL && bullet.isMajorTwist
                        )
                    }
                } else {
                    item(key = "legacy_text") {
                        Text(
                            text = buildHighlightedRecapText(page.text, parsed.legacyHighlights),
                            color = TextPrimary,
                            fontSize = 13.5.sp,
                            lineHeight = 21.5.sp
                        )
                    }
                }

                // Tappable Key Entity Chips ("In Play Right Now")
                if (parsed.entities.isNotEmpty()) {
                    item(key = "entities_strip") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "IN PLAY RIGHT NOW",
                                color = TextTertiary,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                parsed.entities.take(5).forEach { entity ->
                                    val selected = selectedEntity?.name == entity.name
                                    Surface(
                                        onClick = {
                                            selectedEntity = if (selected) null else entity
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (selected) FrostCyan.copy(alpha = 0.16f) else GlassFillBright,
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) FrostCyan.copy(alpha = 0.45f) else GlassBorder
                                        ),
                                        modifier = Modifier.heightIn(min = 32.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = entity.name,
                                                color = if (selected) FrostCyan else TextPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                            AnimatedVisibility(visible = selectedEntity != null) {
                                selectedEntity?.let { ent ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xCC12131B),
                                        border = BorderStroke(1.dp, FrostCyan.copy(alpha = 0.25f))
                                    ) {
                                        Text(
                                            text = "${ent.name} — ${ent.statusLine}",
                                            color = TextSecondary,
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            modifier = Modifier.fillMaxWidth().padding(11.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Next-Up Cliffhanger Hook
                if (parsed.cliffhangerHook.isNotBlank()) {
                    item(key = "cliffhanger") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ChampagneGold.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.24f))
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "NEXT-UP HOOK",
                                    color = ChampagneGold,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp
                                )
                                Text(
                                    text = parsed.cliffhangerHook,
                                    color = TextPrimary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                }

                // Season / Volume Wrapped card when completed
                if (isSeasonCompleted) {
                    item(key = "season_wrapped") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF101116),
                            border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.55f))
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = "SEASON WRAPPED",
                                    color = ChampagneGold,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.4.sp
                                )
                                Text(
                                    text = "Completed $rangeLabel in ${language.displayName}.",
                                    color = PureWhite,
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp
                                )
                                if (parsed.nextCheckpointSummary.isNotBlank()) {
                                    Text(
                                        text = parsed.nextCheckpointSummary,
                                        color = TextSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp
                                    )
                                }
                            }
                        }
                    }
                }

                if (showRebuildFooter && totalArcs > 1) {
                    item(key = "rebuild_footer") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showUpgradeButton) {
                                Surface(
                                    onClick = onUpgradeLegacyBatch,
                                    shape = RoundedCornerShape(999.dp),
                                    color = ChampagneGold.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("upgrade_legacy_recap_multi_button")
                                ) {
                                    Text(
                                        text = "Upgrade to 1-Ep Pages",
                                        color = ChampagneGold,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(onClick = onRebuild)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Rebuild AI recap", tint = TextTertiary, modifier = Modifier.size(13.dp))
                                Text("Rebuild ${language.displayName} from $unitWord 1", color = TextTertiary, fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(22.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC0A0A0E))))
            )
        }
    }
}

@Composable
private fun RecapBeatCard(
    bullet: RecapBullet,
    initiallyExpanded: Boolean,
    allowTwistBlur: Boolean
) {
    var expanded by remember(bullet.epRef) { mutableStateOf(initiallyExpanded) }
    var twistRevealed by remember(bullet.epRef) { mutableStateOf(!allowTwistBlur) }
    val styledContent = remember(bullet.content, bullet.highlights) {
        buildHighlightedRecapText(bullet.content, bullet.highlights)
    }
    val badge = remember(bullet.epRef) { formatEpBadge(bullet.epRef) }
    val pillColor = remember(bullet.semanticPill) { semanticPillColor(bullet.semanticPill) }

    Surface(
        onClick = {
            if (!twistRevealed) twistRevealed = true
            else expanded = !expanded
        },
        shape = RoundedCornerShape(16.dp),
        color = Color(0xC811121A),
        border = BorderStroke(
            1.dp,
            if (bullet.isMajorTwist && twistRevealed) ChampagneGold.copy(alpha = 0.35f) else GlassBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (badge.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = Color(0x1E9AA4B2)
                        ) {
                            Text(
                                text = badge,
                                color = Color(HighlightCategory.LOCATION.fgArgb),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = pillColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = bullet.semanticPill.ifBlank { "Setup" },
                            color = pillColor,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    if (bullet.title.isNotBlank()) {
                        Text(
                            text = bullet.title,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse beat" else "Expand beat",
                    tint = TextTertiary,
                    modifier = Modifier.size(16.dp)
                )
            }

            if (expanded) {
                Box {
                    Text(
                        text = styledContent,
                        color = TextPrimary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        modifier = if (!twistRevealed) Modifier.blur(10.dp) else Modifier
                    )
                    if (!twistRevealed) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0xDD101118))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Rounded.Visibility, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(13.dp))
                            Text("Tap to reveal twist", color = ChampagneGold, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpoilerFreeBadge() {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color(HighlightCategory.CHARACTER.bgArgb),
        border = BorderStroke(1.dp, Color(HighlightCategory.CHARACTER.fgArgb).copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = Color(HighlightCategory.CHARACTER.fgArgb),
                modifier = Modifier.size(9.5.dp)
            )
            Text(
                text = "Spoiler-free",
                color = Color(HighlightCategory.CHARACTER.fgArgb),
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

private fun semanticPillColor(pill: String): Color = when (pill.trim().lowercase()) {
    "twist" -> Color(HighlightCategory.TWIST.fgArgb)
    "fight", "power-up", "power up" -> Color(HighlightCategory.POWER.fgArgb)
    "emotional", "critical" -> Color(HighlightCategory.CRITICAL.fgArgb)
    "romance" -> Color(0xFFD99BA8)
    "lore" -> Color(HighlightCategory.CHARACTER.fgArgb)
    else -> Color(HighlightCategory.LOCATION.fgArgb)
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
