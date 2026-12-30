package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.example.domain.BulkCandidate
import com.example.domain.BulkScannedItem
import com.example.domain.TrackingEngine
import com.example.ui.components.SmartDraftMediaKind
import com.example.ui.components.SmartDraftStatusChip
import com.example.ui.components.releaseChipTone
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldSoft
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.ScrimModal
import com.example.ui.theme.TextMeta
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary

/**
 * Compact dark-luxury bottom sheet showing up to top 5 fuzzy candidates for disambiguation.
 */
@Composable
fun BulkSwitchMatchSheet(
    item: BulkScannedItem,
    onSelectCandidate: (BulkCandidate) -> Unit,
    onDismiss: () -> Unit
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val currentKey = item.selectedCandidate?.providerKey

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimModal)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .testTag("bulk_switch_match_scrim"),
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
                    .padding(horizontal = 20.dp)
                    .padding(top = 10.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
                            color = PureWhite
                        )
                        Text(
                            text = "Parsed: \"${item.cleanTitle}\"",
                            color = TextTertiary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("bulk_switch_close")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
                    }
                }

                if (item.candidates.isEmpty()) {
                    Text(
                        text = "No alternate matches available for this line.",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 18.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp)
                    ) {
                        items(item.candidates.take(5), key = { "${it.providerKey}:${it.mediaKind.name}" }) { cand ->
                            val isSelected = cand.providerKey == currentKey && cand.mediaKind == item.mediaKind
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
                                cand.year.takeIf { it.isNotBlank() },
                                countText
                            ).joinToString(" · ")

                            Surface(
                                onClick = {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    onSelectCandidate(cand)
                                    onDismiss()
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) ChampagneGoldSoft else OnyxRaised,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) ChampagneGold.copy(alpha = 0.65f) else GlassBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 64.dp)
                                    .testTag("bulk_switch_option_${cand.summary.providerId}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(11.dp)
                                ) {
                                    Box(modifier = Modifier.width(40.dp)) {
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
                                            color = if (isSelected) PureWhite else TextPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = meta,
                                            color = TextMeta,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Current match",
                                                tint = ChampagneGold,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        if (chipLabel.isNotBlank()) {
                                            SmartDraftStatusChip(label = chipLabel, tone = chipTone)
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
}
