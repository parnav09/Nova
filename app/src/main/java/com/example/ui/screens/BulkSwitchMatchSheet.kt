package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.VaultWorkView
import com.example.domain.BulkBatchLogic
import com.example.domain.BulkCandidate
import com.example.domain.BulkScannedItem
import com.example.domain.CanonicalMediaMatcher
import com.example.domain.TrackingEngine
import com.example.ui.components.SmartDraftMediaKind
import com.example.ui.components.SmartDraftStatusChip
import com.example.ui.components.releaseChipTone
import com.example.ui.design.BulkObsidianTokens
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OutfitFontFamily

private fun BulkCandidate.switchSelectionKey(): String = "${providerKey}:${mediaKind.name}"

/**
 * Dark-luxury multi-select bottom sheet showing ALL matched candidates with split tap zones:
 * - Left zone (poster + title): opens full-parity `DetailsScreen` preview (with `"Use This Match"` bar).
 * - Right zone (status chip + checkbox column): toggles multi-selection WITHOUT closing or jumping.
 * - Pinned bottom bar: primary gold `Apply to Queue (N)` + secondary `Add Now (N)`.
 */
@Composable
fun BulkSwitchMatchSheet(
    item: BulkScannedItem,
    activeItems: List<VaultWorkView> = emptyList(),
    onSelectCandidate: (BulkCandidate) -> Unit = {},
    onApplySelections: ((List<BulkCandidate>) -> Unit)? = null,
    onAddSelectionsNow: ((List<BulkCandidate>) -> Unit)? = null,
    onPreviewCandidate: ((BulkCandidate) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val currentKey = item.selectedCandidate?.switchSelectionKey()

    val vaultMatchedKeys = remember(item.candidates, activeItems) {
        if (activeItems.isEmpty()) emptySet()
        else item.candidates.mapNotNull { cand ->
            val found = CanonicalMediaMatcher.findExactTypeMatch(
                activeItems = activeItems,
                mediaType = cand.mediaKind.coreMediaType,
                source = cand.summary.source,
                providerId = cand.summary.providerId,
                title = cand.summary.title
            )
            if (found != null) cand.switchSelectionKey() else null
        }.toSet()
    }

    val selectedKeys = remember(item.id) {
        mutableStateListOf<String>().apply {
            if (currentKey != null && currentKey !in vaultMatchedKeys) {
                add(currentKey)
            }
        }
    }

    val selectedCandidates = remember(selectedKeys.toList(), item.candidates, vaultMatchedKeys) {
        item.candidates.filter { cand ->
            val k = cand.switchSelectionKey()
            k in selectedKeys && k !in vaultMatchedKeys
        }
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
            .testTag("bulk_switch_match_scrim"),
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
                    .padding(horizontal = 20.dp)
                    .padding(top = 10.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Switch Match",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = BulkObsidianTokens.TextPrimary
                        )
                        Text(
                            text = "Tap poster/title to preview · check one or more",
                            color = BulkObsidianTokens.TextMuted,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (item.candidates.isNotEmpty()) {
                        Text(
                            text = "${item.candidates.size} found",
                            color = BulkObsidianTokens.TextMuted,
                            fontSize = 11.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("bulk_switch_close")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = BulkObsidianTokens.TextSecondary)
                    }
                }

                if (item.candidates.isEmpty()) {
                    Text(
                        text = "No alternate matches available for this line.",
                        color = BulkObsidianTokens.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 18.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                    ) {
                        items(item.candidates, key = { it.switchSelectionKey() }) { cand ->
                            val candKey = cand.switchSelectionKey()
                            val isInVault = candKey in vaultMatchedKeys
                            val isChecked = !isInVault && candKey in selectedKeys
                            val isUpcoming = TrackingEngine.isUnreleased(
                                airingStatus = cand.summary.airingStatus,
                                isOngoing = if (cand.mediaKind == SmartDraftMediaKind.MOVIE) false else cand.summary.isOngoing,
                                airedCount = null,
                                total = if (cand.mediaKind.isReading) cand.summary.totalChapters else cand.summary.totalEpisodes,
                                releaseDate = cand.summary.releaseDate
                            )
                            val (chipLabel, chipTone) = releaseChipTone(
                                airingStatus = cand.summary.airingStatus,
                                isOngoing = cand.summary.isOngoing,
                                isUnreleased = isUpcoming
                            )
                            val explicitPart = BulkBatchLogic.extractExplicitPartNumber(cand.summary)
                            val seasonTag = BulkBatchLogic.extractExplicitSeasonNumber(cand.summary)?.let { sNum ->
                                BulkBatchLogic.formatSeasonPartLabel(sNum, explicitPart)
                            } ?: explicitPart?.let { "P$it" }
                            val countText = when {
                                cand.mediaKind == SmartDraftMediaKind.MOVIE && cand.summary.runtimeMin != null && cand.summary.runtimeMin > 0 ->
                                    "${cand.summary.runtimeMin}m"
                                cand.mediaKind.isReading && cand.summary.totalChapters != null && cand.summary.totalChapters > 0 ->
                                    "${cand.summary.totalChapters} ch"
                                cand.summary.totalEpisodes != null && cand.summary.totalEpisodes > 0 ->
                                    "${cand.summary.totalEpisodes} ep"
                                else -> null
                            }
                            val meta = listOfNotNull(
                                cand.mediaKind.label,
                                seasonTag,
                                cand.year.takeIf { it.isNotBlank() },
                                countText
                            ).joinToString(" · ")

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = when {
                                    isChecked -> BulkObsidianTokens.AccentIvorySoft
                                    else -> BulkObsidianTokens.SurfaceSubtle
                                },
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        isChecked -> BulkObsidianTokens.BorderActive
                                        isInVault -> BulkObsidianTokens.StatusSage.copy(alpha = 0.28f)
                                        else -> BulkObsidianTokens.BorderHairline
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 68.dp)
                                    .alpha(if (isInVault) 0.56f else 1f)
                                    .testTag("bulk_switch_option_${cand.summary.providerId}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    // LEFT TAP ZONE: Poster + Title -> full-parity DetailsScreen preview
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                                if (onPreviewCandidate != null) {
                                                    onPreviewCandidate(cand)
                                                } else if (!isInVault) {
                                                    if (candKey in selectedKeys) selectedKeys.remove(candKey)
                                                    else selectedKeys.add(candKey)
                                                }
                                            }
                                            .padding(end = 4.dp)
                                            .testTag("bulk_switch_preview_${cand.summary.providerId}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                                    ) {
                                        Box(modifier = Modifier.width(42.dp)) {
                                            NovaPosterImage(
                                                title = cand.summary.title,
                                                posterUrlOrPath = cand.summary.posterUrl,
                                                accentHexA = cand.summary.accentHex,
                                                accentHexB = null,
                                                shape = RoundedCornerShape(8.dp),
                                                targetWidthPx = 140,
                                                targetHeightPx = 210,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(
                                                text = cand.summary.title,
                                                color = if (isChecked) BulkObsidianTokens.TextPrimary else BulkObsidianTokens.TextPrimary.copy(alpha = 0.9f),
                                                fontSize = 13.5.sp,
                                                lineHeight = 17.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = meta,
                                                color = BulkObsidianTokens.TextMuted,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (isUpcoming && !isInVault) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Lock,
                                                        contentDescription = "Locked to Plan",
                                                        tint = BulkObsidianTokens.StatusSlate,
                                                        modifier = Modifier.size(11.dp)
                                                    )
                                                    Text(
                                                        text = "Plan",
                                                        color = BulkObsidianTokens.StatusSlate,
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // RIGHT TAP ZONE: Checkbox + status chip (never dismisses or jumps!)
                                    Column(
                                        horizontalAlignment = Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(enabled = !isInVault) {
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                if (candKey in selectedKeys) {
                                                    selectedKeys.remove(candKey)
                                                } else {
                                                    selectedKeys.add(candKey)
                                                }
                                            }
                                            .padding(start = 4.dp)
                                            .testTag("bulk_switch_select_${cand.summary.providerId}")
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(if (isChecked) BulkObsidianTokens.AccentIvory else Color.Transparent)
                                                .border(
                                                    1.5.dp,
                                                    when {
                                                        isInVault -> BulkObsidianTokens.StatusSage.copy(alpha = 0.55f)
                                                        isChecked -> BulkObsidianTokens.AccentIvory
                                                        else -> BulkObsidianTokens.TextSecondary.copy(alpha = 0.65f)
                                                    },
                                                    CircleShape
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            when {
                                                isInVault -> Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = "In Vault",
                                                    tint = BulkObsidianTokens.StatusSage,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                isChecked -> Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = "Selected match",
                                                    tint = BulkObsidianTokens.OnAccentInk,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                        val mutedChipTone = when {
                                            isUpcoming -> BulkObsidianTokens.StatusSlate
                                            chipLabel.equals("Finished", true) || chipLabel.equals("Completed", true) -> BulkObsidianTokens.StatusSage
                                            else -> BulkObsidianTokens.StatusLinen
                                        }
                                        if (isInVault) {
                                            SmartDraftStatusChip(label = "In Vault", tone = BulkObsidianTokens.StatusSage)
                                        } else if (cand.isUnverified) {
                                            SmartDraftStatusChip(label = "Unverified", tone = BulkObsidianTokens.StatusRosewood)
                                        } else if (chipLabel.isNotBlank()) {
                                            SmartDraftStatusChip(label = chipLabel, tone = mutedChipTone)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = BulkObsidianTokens.BorderHairline, thickness = 0.75.dp)

                    val selCount = selectedCandidates.size
                    val canAct = selCount > 0
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (!canAct) return@OutlinedButton
                                haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                if (onAddSelectionsNow != null) {
                                    onAddSelectionsNow(selectedCandidates)
                                } else {
                                    selectedCandidates.firstOrNull()?.let(onSelectCandidate)
                                }
                                onDismiss()
                            },
                            enabled = canAct,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(
                                1.dp,
                                if (canAct) BulkObsidianTokens.BorderActive else BulkObsidianTokens.BorderHairline
                            ),
                            modifier = Modifier
                                .weight(0.44f)
                                .heightIn(min = 50.dp)
                                .testTag("bulk_switch_add_now_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = if (canAct) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (canAct) "Add Now ($selCount)" else "Add Now",
                                color = if (canAct) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.TextMuted,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }

                        Button(
                            onClick = {
                                if (!canAct) return@Button
                                haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                if (onApplySelections != null) {
                                    onApplySelections(selectedCandidates)
                                } else {
                                    selectedCandidates.firstOrNull()?.let(onSelectCandidate)
                                }
                                onDismiss()
                            },
                            enabled = canAct,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BulkObsidianTokens.AccentIvory,
                                contentColor = BulkObsidianTokens.OnAccentInk,
                                disabledContainerColor = BulkObsidianTokens.SurfaceSubtle,
                                disabledContentColor = BulkObsidianTokens.TextMuted
                            ),
                            modifier = Modifier
                                .weight(0.56f)
                                .heightIn(min = 50.dp)
                                .testTag("bulk_switch_apply_queue_button")
                        ) {
                            Text(
                                text = if (canAct) "Apply to Queue ($selCount)" else "Select Match",
                                color = if (canAct) BulkObsidianTokens.OnAccentInk else BulkObsidianTokens.TextMuted,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
