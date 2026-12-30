package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.domain.BulkScannedItem
import com.example.domain.TodayWatchTimeEngine
import com.example.ui.components.SmartCompactStepper
import com.example.ui.components.SmartDraftMediaKind
import com.example.ui.components.SmartDraftReducer
import com.example.ui.components.SmartDraftStatusChip
import com.example.ui.components.SmartMovieRuntimeControl
import com.example.ui.components.SmartThreePillStatusBar
import com.example.ui.components.releaseChipTone
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldSoft
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.ScrimModal
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack

/**
 * Inline modal draft drawer reusing Phase 1's exact SharedSmartDraftController.
 * Handles all 6 media kinds, Ongoing Caught Up, Upcoming Plan lock, chapter-only Manga/Manhwa
 * auto-switching, movie slider, and multi-season selection toggles.
 */
@Composable
fun BulkItemDraftSheet(
    item: BulkScannedItem,
    onApply: (
        nextKind: SmartDraftMediaKind,
        nextStatus: String,
        nextProgress: Int,
        nextVolume: Int,
        nextSeasons: List<Int>
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()

    val baseDraft = remember(item) { item.toSmartDraftState() }
    var mediaKind by remember(item) { mutableStateOf(item.mediaKind) }
    var status by remember(item) { mutableStateOf(baseDraft.status) }
    var progress by remember(item) { mutableIntStateOf(baseDraft.progress) }
    var volume by remember(item) { mutableIntStateOf(item.volume) }
    var selectedSeasons by remember(item) { mutableStateOf(item.selectedSeasons.ifEmpty { listOf(1) }) }
    var noticeText by remember(item) { mutableStateOf<String?>(null) }

    val summary = item.selectedCandidate?.summary
    val isTmdbSeries = summary?.source.equals("tmdb", ignoreCase = true) && !mediaKind.isReading && mediaKind != SmartDraftMediaKind.MOVIE
    val maxSelectedSeason = selectedSeasons.maxOrNull() ?: 1
    val maxSeasons: Int = when {
        mediaKind == SmartDraftMediaKind.MOVIE || mediaKind.isReading -> 1
        summary?.seasonCount != null && summary.seasonCount > 1 -> summary.seasonCount.coerceAtMost(20)
        summary?.source.equals("anilist", ignoreCase = true) && (summary?.isMultiSeason == true) -> 4
        maxSelectedSeason > 1 -> maxSelectedSeason.coerceAtMost(20)
        else -> 1
    }

    val currentDraft = remember(mediaKind, status, progress, volume, baseDraft) {
        baseDraft.copy(
            mediaKind = mediaKind,
            status = status,
            progress = progress,
            volume = volume
        )
    }

    val (chipLabel, chipTone) = releaseChipTone(
        airingStatus = summary?.airingStatus.orEmpty(),
        isOngoing = currentDraft.isOngoing,
        isUnreleased = currentDraft.isUnreleased
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimModal)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .testTag("bulk_item_draft_scrim"),
        contentAlignment = Alignment.BottomCenter
    ) {
        SpatialGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .navigationBarsPadding(),
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            isSheetLayer = true
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = 10.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color(0x38FFFFFF))
                    )
                }

                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.width(48.dp)) {
                        NovaPosterImage(
                            title = summary?.title ?: item.cleanTitle,
                            posterUrlOrPath = summary?.posterUrl,
                            accentHexA = summary?.accentHex,
                            accentHexB = null,
                            shape = RoundedCornerShape(10.dp),
                            targetWidthPx = 180,
                            targetHeightPx = 270,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = summary?.title ?: item.cleanTitle,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.5.sp,
                            color = PureWhite,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SmartDraftStatusChip(label = mediaKind.label, tone = ChampagneGold)
                            if (chipLabel.isNotBlank()) {
                                SmartDraftStatusChip(label = chipLabel, tone = chipTone)
                            }
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
                    }
                }

                // Shared 6-type media override strip
                SingleAddMediaKindStrip(
                    selectedKind = mediaKind,
                    onSelectKind = { nextKind ->
                        mediaKind = nextKind
                        val clamped = SmartDraftReducer.applyProgress(
                            currentDraft.copy(mediaKind = nextKind),
                            if (nextKind == SmartDraftMediaKind.MOVIE) 0 else progress
                        ).state
                        status = clamped.status
                        progress = clamped.progress
                    }
                )

                // Shared 3-pill auto-switching status bar + progress controls
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Onyx,
                    border = BorderStroke(1.dp, GlassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SmartThreePillStatusBar(
                            draft = currentDraft,
                            onSelectStatus = { req ->
                                val res = SmartDraftReducer.applyManualStatus(currentDraft, req)
                                status = res.state.status
                                progress = res.state.progress
                                noticeText = res.notice
                            }
                        )

                        when (mediaKind) {
                            SmartDraftMediaKind.MOVIE -> {
                                val runtime = summary?.runtimeMin?.takeIf { it > 0 }
                                    ?: TodayWatchTimeEngine.DEFAULT_MOVIE_RUNTIME_MIN
                                SmartMovieRuntimeControl(
                                    watchedMinutes = progress,
                                    runtimeMin = runtime,
                                    isUnreleased = currentDraft.isUnreleased,
                                    releaseDate = currentDraft.releaseDate,
                                    onMinutesChange = { min ->
                                        val res = SmartDraftReducer.applyProgress(currentDraft, min)
                                        status = res.state.status
                                        progress = res.state.progress
                                        noticeText = res.notice
                                    }
                                )
                            }
                            SmartDraftMediaKind.MANGA, SmartDraftMediaKind.MANHWA -> {
                                SmartCompactStepper(
                                    label = "Chapter",
                                    value = currentDraft.progress,
                                    maxValue = currentDraft.maxAvailable,
                                    unitSuffix = "ch",
                                    subtitle = if (currentDraft.isCaughtUp) "Caught up with latest release" else "Drives Plan / Reading / Completed",
                                    enabled = !currentDraft.isUnreleased,
                                    onChange = { nextCh ->
                                        val res = SmartDraftReducer.applyProgress(currentDraft, nextCh)
                                        status = res.state.status
                                        progress = res.state.progress
                                        noticeText = res.notice
                                    },
                                    testTagPrefix = "bulk_drawer_chapter"
                                )
                                SmartCompactStepper(
                                    label = "Volume (optional)",
                                    value = volume,
                                    maxValue = null,
                                    unitSuffix = "vol",
                                    subtitle = "Never changes status",
                                    onChange = { nextVol ->
                                        volume = SmartDraftReducer.applyVolume(currentDraft, nextVol).volume
                                    },
                                    testTagPrefix = "bulk_drawer_volume"
                                )
                            }
                            else -> {
                                SmartCompactStepper(
                                    label = "Episode",
                                    value = currentDraft.progress,
                                    maxValue = currentDraft.maxAvailable,
                                    unitSuffix = "ep",
                                    subtitle = if (currentDraft.isCaughtUp) "Caught up with latest aired episode" else null,
                                    enabled = !currentDraft.isUnreleased,
                                    onChange = { nextEp ->
                                        val res = SmartDraftReducer.applyProgress(currentDraft, nextEp)
                                        status = res.state.status
                                        progress = res.state.progress
                                        noticeText = res.notice
                                    },
                                    testTagPrefix = "bulk_drawer_episode"
                                )
                            }
                        }

                        if (!noticeText.isNullOrBlank()) {
                            Text(
                                text = noticeText!!,
                                color = ChampagneGold,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }

                // Multi-season toggles (distinguishing TMDB single-show seasons vs AniList separate works)
                if (maxSeasons > 1 && mediaKind != SmartDraftMediaKind.MOVIE && !mediaKind.isReading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (isTmdbSeries) {
                                "Season (tracked inside one series entry)"
                            } else {
                                "Seasons to include"
                            },
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            (1..maxSeasons).forEach { sNum ->
                                val active = sNum in selectedSeasons
                                Surface(
                                    onClick = {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                        selectedSeasons = if (isTmdbSeries) {
                                            listOf(sNum)
                                        } else {
                                            if (active && selectedSeasons.size > 1) {
                                                selectedSeasons - sNum
                                            } else if (!active) {
                                                (selectedSeasons + sNum).sorted()
                                            } else selectedSeasons
                                        }
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (active) ChampagneGoldSoft else OnyxRaised,
                                    border = BorderStroke(
                                        1.dp,
                                        if (active) ChampagneGold.copy(alpha = 0.65f) else GlassBorder
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("bulk_season_toggle_$sNum")
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "S$sNum",
                                            color = if (active) ChampagneGold else TextSecondary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))

                Button(
                    onClick = {
                        haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                        onApply(mediaKind, status, progress, volume, selectedSeasons)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ChampagneGold,
                        contentColor = VoidBlack
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("bulk_drawer_apply_button")
                ) {
                    Text("Save Draft Changes", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }
}
