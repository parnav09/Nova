package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.design.NovaMotion
import com.example.ui.design.rememberNovaReducedMotion
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.BulkCandidate
import com.example.domain.BulkFranchiseLookupResult
import com.example.domain.BulkScannedItem
import com.example.domain.BulkSeasonOption
import com.example.domain.BulkTitleParser
import com.example.domain.buildSmartDraftStateFor
import com.example.ui.components.DraftBounds
import com.example.ui.components.SmartCompactStepper
import com.example.ui.components.SmartDraftMediaKind
import com.example.ui.components.SmartDraftReducer
import com.example.ui.components.SmartDraftStatusChip
import com.example.ui.components.SmartMovieRuntimeControl
import com.example.ui.components.SmartThreePillStatusBar
import com.example.ui.components.releaseChipTone
import com.example.ui.design.BulkObsidianTokens
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OutfitFontFamily

/**
 * Bulk draft drawer with:
 * - Lazy on-demand cross-media franchise switcher (`All`, primary type pinned visible, real counts,
 *   replace-on-switch with zero fake type mutations, calm empty state disabling Save).
 * - Structurally decoupled `Movie` (`durationMinutes`) vs `Episodic` / `Reading` draft bounds.
 * - Single-select radio `S1 / S2 / S3` switcher with verified `Upcoming` Plan locks and fresh
 *   recomputation on every season change (plus optional `+ Add another season` action).
 * - High-contrast obsidian text on `ChampagneGold` primary action button.
 * - Header poster + title preview tap opening read-only `DetailsScreen`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BulkItemDraftSheet(
    item: BulkScannedItem,
    onLoadFranchise: suspend (BulkScannedItem) -> BulkFranchiseLookupResult,
    onAddSiblingSeason: (BulkSeasonOption) -> Unit = {},
    onPreviewSummary: ((UnifiedMediaSummary) -> Unit)? = null,
    onApply: (
        nextKind: SmartDraftMediaKind,
        nextStatus: String,
        nextProgress: Int,
        nextVolume: Int,
        nextSeasons: List<Int>,
        replacementCandidate: BulkCandidate?
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()

    var activeCandidate by remember(item.id) { mutableStateOf(item.selectedCandidate) }
    var selectedFilterKind by remember(item.id) { mutableStateOf<SmartDraftMediaKind?>(null) } // null = All (active)
    var status by remember(item.id) { mutableStateOf(item.status) }
    var progress by remember(item.id) { mutableIntStateOf(item.progress) }
    var volume by remember(item.id) { mutableIntStateOf(item.volume) }
    var selectedSeason by remember(item.id) { mutableIntStateOf(item.selectedSeasons.firstOrNull() ?: 1) }
    var selectedPart by remember(item.id) { mutableStateOf<Int?>(null) }
    var activeAlreadyInVaultId by remember(item.id) { mutableStateOf(item.alreadyInVaultItemId) }
    var noticeText by remember(item.id) { mutableStateOf<String?>(null) }

    var franchiseResult by remember(item.id) { mutableStateOf<BulkFranchiseLookupResult?>(null) }
    var franchiseLoading by remember(item.id) { mutableStateOf(true) }

    LaunchedEffect(item.id) {
        franchiseLoading = true
        val res = runCatching { onLoadFranchise(item) }.getOrNull()
        franchiseResult = res
        franchiseLoading = false
    }

    val baseFranchiseTitle = remember(item.cleanTitle, activeCandidate, franchiseResult) {
        franchiseResult?.baseTitle?.takeIf { it.isNotBlank() }
            ?: BulkTitleParser.extractCoreFranchiseHead(activeCandidate?.summary?.title ?: item.cleanTitle)
    }

    val isViewingEmptyFormat = selectedFilterKind != null &&
        franchiseResult != null &&
        !franchiseLoading &&
        franchiseResult?.firstForKind(selectedFilterKind!!) == null

    val effectiveKind = activeCandidate?.mediaKind ?: item.mediaKind
    val summary = activeCandidate?.summary

    // Always rebuild draft bounds strictly from the active real candidate (never leak episode caps into Movie!)
    val currentDraft = remember(summary, effectiveKind, status, progress, volume) {
        buildSmartDraftStateFor(
            summary = summary,
            mediaKind = effectiveKind,
            status = status,
            progress = progress,
            volume = volume
        )
    }

    val (chipLabel, chipTone) = releaseChipTone(
        airingStatus = summary?.airingStatus.orEmpty(),
        isOngoing = currentDraft.isOngoing,
        isUnreleased = currentDraft.effectiveIsUnreleased
    )

    // Order format pills keeping "All" and the active item's real primary type immediately visible!
    val orderedFormatKinds = remember(item.mediaKind) {
        val rest = SmartDraftMediaKind.entries.filter { it != item.mediaKind }
        listOf(item.mediaKind) + rest
    }
    val countsByKind = franchiseResult?.countByKind.orEmpty()
    val seasonOptions = franchiseResult?.seasonOptions.orEmpty()
    val currentSeasonOption = seasonOptions.firstOrNull {
        it.seasonNumber == selectedSeason && it.partNumber == selectedPart
    } ?: seasonOptions.firstOrNull { it.seasonNumber == selectedSeason }

    fun applyCandidateReset(
        cand: BulkCandidate,
        seasonNum: Int? = null,
        partNum: Int? = null,
        vaultId: String? = null
    ) {
        activeCandidate = cand
        activeAlreadyInVaultId = vaultId
        val fresh = buildSmartDraftStateFor(
            summary = cand.summary,
            mediaKind = cand.mediaKind,
            status = "watchlist",
            progress = 0,
            volume = 0
        )
        status = fresh.status
        progress = fresh.progress
        volume = 0
        if (seasonNum != null) {
            selectedSeason = seasonNum
            selectedPart = partNum
        }
        // SmartThreePillStatusBar already renders the single authoritative "Upcoming (...) · locked to Plan" line.
        noticeText = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BulkObsidianTokens.Scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .testTag("bulk_item_draft_scrim"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            color = BulkObsidianTokens.SurfaceElevated,
            border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .navigationBarsPadding()
                .imePadding()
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
                            .background(BulkObsidianTokens.BorderHairline)
                    )
                }

                // Header — poster + title opens read-only DetailsScreen preview
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = summary != null && onPreviewSummary != null) {
                                summary?.let { s ->
                                    haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                    onPreviewSummary?.invoke(s)
                                }
                            }
                            .padding(end = 4.dp)
                            .testTag("bulk_drawer_preview_header"),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.width(50.dp)) {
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
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = summary?.title ?: item.cleanTitle,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                lineHeight = 20.sp,
                                color = BulkObsidianTokens.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SmartDraftStatusChip(label = effectiveKind.label, tone = BulkObsidianTokens.AccentIvory)
                                if (chipLabel.isNotBlank()) {
                                    SmartDraftStatusChip(label = chipLabel, tone = BulkObsidianTokens.StatusSlate.takeIf { currentDraft.effectiveIsUnreleased } ?: BulkObsidianTokens.StatusSage.takeIf { chipLabel.equals("Finished", true) || chipLabel.equals("Completed", true) } ?: BulkObsidianTokens.StatusLinen)
                                }
                                if (activeCandidate?.isUnverified == true) {
                                    SmartDraftStatusChip(label = "Unverified", tone = BulkObsidianTokens.StatusRosewood)
                                }
                                if (activeAlreadyInVaultId != null) {
                                    SmartDraftStatusChip(label = "In Vault", tone = BulkObsidianTokens.StatusSage)
                                }
                            }
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = BulkObsidianTokens.TextSecondary)
                    }
                }

                // Real cross-media franchise filter/switcher (`All` + primary type always visible first, trailing fade cue)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(end = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val allSelected = selectedFilterKind == null
                        Surface(
                            onClick = {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                selectedFilterKind = null
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (allSelected) BulkObsidianTokens.AccentIvorySoft else BulkObsidianTokens.SurfaceSubtle,
                            border = BorderStroke(
                                1.dp,
                                if (allSelected) BulkObsidianTokens.BorderActive else BulkObsidianTokens.BorderHairline
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("bulk_franchise_filter_all")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 13.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "All",
                                    color = if (allSelected) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (allSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }

                        orderedFormatKinds.forEach { kind ->
                            val isSelected = selectedFilterKind == kind || (selectedFilterKind == null && kind == effectiveKind)
                            val availCount = countsByKind[kind] ?: if (kind == item.mediaKind) 1 else 0
                            val hasRealEntry = availCount > 0
                            Surface(
                                onClick = {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    selectedFilterKind = kind
                                    val found = franchiseResult?.firstForKind(kind)
                                        ?: if (kind == item.mediaKind) item.selectedCandidate else null
                                    if (found != null) {
                                        if (found.providerKey != activeCandidate?.providerKey || found.mediaKind != activeCandidate?.mediaKind) {
                                            applyCandidateReset(found)
                                        }
                                    } else {
                                        noticeText = null
                                    }
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = if (isSelected) BulkObsidianTokens.AccentIvorySoft else BulkObsidianTokens.SurfaceSubtle,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) BulkObsidianTokens.BorderActive else BulkObsidianTokens.BorderHairline
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .alpha(if (hasRealEntry || franchiseLoading || isSelected) 1f else 0.56f)
                                    .testTag("bulk_franchise_filter_${kind.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (hasRealEntry) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(if (isSelected) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.StatusSage)
                                        )
                                    }
                                    Text(
                                        text = if (availCount > 1) "${kind.label} · $availCount" else kind.label,
                                        color = if (isSelected) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(26.dp)
                            .height(48.dp)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, BulkObsidianTokens.SurfaceElevated)
                                )
                            )
                    )
                    }

                    if (franchiseLoading) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(start = 4.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 1.5.dp,
                                color = BulkObsidianTokens.AccentIvory,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Checking other formats for $baseFranchiseTitle…",
                                color = BulkObsidianTokens.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                // Empty format state or decoupled controls with smooth clipped fade & height animation
                val draftReducedMotion = rememberNovaReducedMotion()
                AnimatedContent(
                    targetState = isViewingEmptyFormat,
                    transitionSpec = {
                        val ms = if (draftReducedMotion) NovaMotion.REDUCED_FADE_MS else 180
                        (fadeIn(tween(ms)) togetherWith fadeOut(tween(ms))) using SizeTransform(clip = true)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clipToBounds()
                        .animateContentSize(),
                    label = "bulk_draft_body_transition"
                ) { viewingEmpty ->
                if (viewingEmpty) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = BulkObsidianTokens.SurfaceElevated,
                        border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bulk_empty_format_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "No ${selectedFilterKind?.label.orEmpty()} found for $baseFranchiseTitle",
                                color = BulkObsidianTokens.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Switch back to an available format dot to keep editing this match.",
                                color = BulkObsidianTokens.TextMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                } else {
                    // Shared 3-pill status bar + decoupled media-specific progress controls
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = BulkObsidianTokens.SurfaceElevated,
                        border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline),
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

                            when (val b = currentDraft.effectiveBounds) {
                                is DraftBounds.Movie -> {
                                    SmartMovieRuntimeControl(
                                        watchedMinutes = currentDraft.progress,
                                        runtimeMin = b.durationMinutes,
                                        isUnreleased = b.isUnreleased,
                                        releaseDate = currentDraft.releaseDate,
                                        onMinutesChange = { min ->
                                            val res = SmartDraftReducer.applyProgress(currentDraft, min)
                                            status = res.state.status
                                            progress = res.state.progress
                                            noticeText = res.notice
                                        }
                                    )
                                }
                                is DraftBounds.Reading -> {
                                    SmartCompactStepper(
                                        label = "Chapter",
                                        value = currentDraft.progress,
                                        maxValue = currentDraft.effectiveMaxAvailable,
                                        unitSuffix = "ch",
                                        subtitle = if (currentDraft.isCaughtUp) "Caught up with latest release" else "Drives Plan / Reading / Completed",
                                        enabled = !b.isUnreleased,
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
                                is DraftBounds.Episodic -> {
                                    SmartCompactStepper(
                                        label = "Episode",
                                        value = currentDraft.progress,
                                        maxValue = currentDraft.effectiveMaxAvailable,
                                        unitSuffix = "ep",
                                        subtitle = when {
                                            b.isUnreleased -> null
                                            currentDraft.isCaughtUp -> "Caught up with latest aired episode"
                                            else -> null
                                        },
                                        enabled = !b.isUnreleased,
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

                            if (!currentDraft.effectiveIsUnreleased && !noticeText.isNullOrBlank()) {
                                Text(
                                    text = noticeText!!,
                                    color = BulkObsidianTokens.AccentIvory,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                    }
                }
                } // end bulk_draft_body_transition AnimatedContent

                // Anchored OUTSIDE AnimatedContent so switching seasons never causes height/slide overlap!
                if (!isViewingEmptyFormat && seasonOptions.size > 1 && effectiveKind != SmartDraftMediaKind.MOVIE && !effectiveKind.isReading) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Season",
                                color = BulkObsidianTokens.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            currentSeasonOption?.takeIf { it.year.isNotBlank() || it.isUnreleased }?.let { opt ->
                                Text(
                                    text = buildString {
                                        if (opt.year.isNotBlank()) append(opt.year)
                                        opt.episodeCount?.let {
                                            if (isNotEmpty()) append(" · ")
                                            append("$it ep")
                                        }
                                        if (opt.isUnreleased) {
                                            if (isNotEmpty()) append(" · ")
                                            append("Upcoming")
                                        }
                                    },
                                    color = if (opt.isUnreleased) BulkObsidianTokens.StatusSlate else BulkObsidianTokens.TextMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.End
                                )
                            }
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            seasonOptions.forEach { opt ->
                                val isActive = opt.seasonNumber == selectedSeason && opt.partNumber == selectedPart
                                val isLocked = opt.isUnreleased
                                val isAlready = opt.alreadyInVaultId != null
                                Surface(
                                    onClick = {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                        applyCandidateReset(
                                            cand = BulkCandidate(
                                                summary = opt.summary,
                                                mediaKind = opt.mediaKind,
                                                confidence = 0.96f,
                                                year = opt.year
                                            ),
                                            seasonNum = opt.seasonNumber,
                                            partNum = opt.partNumber,
                                            vaultId = opt.alreadyInVaultId
                                        )
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = when {
                                        isActive && isLocked -> BulkObsidianTokens.StatusSlateSoft
                                        isActive -> BulkObsidianTokens.AccentIvorySoft
                                        else -> BulkObsidianTokens.SurfaceSubtle
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        when {
                                            isActive && isLocked -> BulkObsidianTokens.StatusSlate.copy(alpha = 0.65f)
                                            isActive -> BulkObsidianTokens.BorderActive
                                            else -> BulkObsidianTokens.BorderHairline
                                        }
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .alpha(if (isLocked && !isActive) 0.72f else 1f)
                                        .testTag("bulk_season_radio_${opt.selectionKey}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 13.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (isLocked) {
                                            Icon(
                                                imageVector = Icons.Rounded.Lock,
                                                contentDescription = "Upcoming locked",
                                                tint = BulkObsidianTokens.StatusSlate,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                        Text(
                                            text = if (isLocked) "${opt.label} · Upcoming" else opt.label,
                                            color = when {
                                                isLocked -> BulkObsidianTokens.StatusSlate
                                                isActive -> BulkObsidianTokens.AccentIvory
                                                isAlready -> BulkObsidianTokens.StatusSage
                                                else -> BulkObsidianTokens.TextSecondary
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        val otherSeason = seasonOptions.firstOrNull {
                            (it.seasonNumber != selectedSeason || it.partNumber != selectedPart) &&
                                it.alreadyInVaultId == null &&
                                !it.isUnreleased
                        } ?: seasonOptions.firstOrNull {
                            (it.seasonNumber != selectedSeason || it.partNumber != selectedPart) &&
                                it.alreadyInVaultId == null
                        }
                        if (otherSeason != null) {
                            Surface(
                                onClick = {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    onAddSiblingSeason(otherSeason)
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = BulkObsidianTokens.SurfaceSubtle,
                                border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("bulk_add_another_season_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        tint = BulkObsidianTokens.AccentIvory,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Add ${otherSeason.label} as separate card",
                                        color = BulkObsidianTokens.TextPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))

                val canSave = !isViewingEmptyFormat && activeCandidate != null
                Button(
                    onClick = {
                        haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                        onApply(
                            effectiveKind,
                            if (currentDraft.effectiveIsUnreleased) "watchlist" else status,
                            if (currentDraft.effectiveIsUnreleased) 0 else progress,
                            if (effectiveKind.isReading) volume else 0,
                            listOf(selectedSeason),
                            activeCandidate
                        )
                        onDismiss()
                    },
                    enabled = canSave,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BulkObsidianTokens.AccentIvory,
                        contentColor = BulkObsidianTokens.OnAccentInk,
                        disabledContainerColor = BulkObsidianTokens.SurfaceSubtle,
                        disabledContentColor = BulkObsidianTokens.TextMuted
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("bulk_drawer_apply_button")
                ) {
                    Text(
                        text = if (isViewingEmptyFormat) "No Match Selected" else "Save Draft Changes",
                        color = if (canSave) BulkObsidianTokens.OnAccentInk else BulkObsidianTokens.TextMuted,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}
