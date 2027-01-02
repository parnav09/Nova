package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.example.domain.BulkScannedItem
import com.example.domain.BulkStackEntry
import com.example.ui.components.SmartDraftStatusChip
import com.example.ui.design.BulkObsidianTokens
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OutfitFontFamily

/**
 * Isolated layered obsidian card representing a collapsed franchise stack inside Bulk Import's
 * Compact List view. Outer checkbox selects ONLY eligible released members.
 */
@Composable
fun BulkStackCard(
    stack: BulkStackEntry.Stacked,
    onToggleStackSelect: () -> Unit,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val coverSummary = stack.coverItem.selectedCandidate?.summary
    val hasEligible = stack.eligibleIds.isNotEmpty()
    val allSelected = stack.isAllEligibleSelected
    val partialSelected = stack.isPartialEligibleSelected

    Box(modifier = modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        // Subtle second stacked layer lip
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = BulkObsidianTokens.CanvasVoid,
            border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairlineSubtle),
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = 8.dp)
                .offset(y = 4.dp)
                .alpha(0.65f)
        ) {}

        Surface(
            onClick = {
                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                onOpenDrawer()
            },
            shape = RoundedCornerShape(14.dp),
            color = BulkObsidianTokens.SurfaceElevated,
            border = BorderStroke(
                1.dp,
                when {
                    allSelected -> BulkObsidianTokens.BorderActive
                    partialSelected -> BulkObsidianTokens.BorderActiveSoft
                    else -> BulkObsidianTokens.BorderHairline
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("bulk_stack_card_${stack.franchiseKey}")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Tri-state outer checkbox (selects eligible released members only!)
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                allSelected -> BulkObsidianTokens.AccentIvory
                                partialSelected -> BulkObsidianTokens.AccentIvorySoft
                                else -> Color.Transparent
                            }
                        )
                        .border(
                            1.5.dp,
                            when {
                                !hasEligible -> BulkObsidianTokens.TextMuted.copy(alpha = 0.4f)
                                allSelected || partialSelected -> BulkObsidianTokens.AccentIvory
                                else -> BulkObsidianTokens.TextSecondary.copy(alpha = 0.55f)
                            },
                            CircleShape
                        )
                        .clickable(enabled = hasEligible) {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            onToggleStackSelect()
                        }
                        .testTag("bulk_stack_check_${stack.franchiseKey}"),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        allSelected -> Icon(
                            Icons.Rounded.Check,
                            contentDescription = "All eligible selected",
                            tint = BulkObsidianTokens.OnAccentInk,
                            modifier = Modifier.size(14.dp)
                        )
                        partialSelected -> Icon(
                            Icons.Rounded.Remove,
                            contentDescription = "Partially selected",
                            tint = BulkObsidianTokens.AccentIvory,
                            modifier = Modifier.size(14.dp)
                        )
                        !hasEligible -> Icon(
                            Icons.Rounded.Lock,
                            contentDescription = "No eligible items to select",
                            tint = BulkObsidianTokens.TextMuted,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                // Layered poster stack thumbnail
                Box(
                    modifier = Modifier
                        .width(46.dp)
                        .height(64.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Box(
                        modifier = Modifier
                            .offset(x = 5.dp, y = (-2).dp)
                            .width(38.dp)
                            .height(58.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(BulkObsidianTokens.SurfaceSubtle)
                            .border(0.75.dp, BulkObsidianTokens.BorderHairline, RoundedCornerShape(7.dp))
                    )
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(60.dp)
                    ) {
                        NovaPosterImage(
                            title = stack.franchiseTitle,
                            posterUrlOrPath = coverSummary?.posterUrl,
                            accentHexA = coverSummary?.accentHex,
                            accentHexB = null,
                            shape = RoundedCornerShape(8.dp),
                            targetWidthPx = 140,
                            targetHeightPx = 210,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = stack.franchiseTitle,
                        color = BulkObsidianTokens.TextPrimary,
                        fontSize = 13.5.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stack.breakdownLabel,
                        color = BulkObsidianTokens.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SmartDraftStatusChip(
                            label = if (stack.selectedEligibleCount > 0) {
                                "${stack.selectedEligibleCount}/${stack.eligibleIds.size} selected"
                            } else {
                                "${stack.items.size} in stack"
                            },
                            tone = if (stack.selectedEligibleCount > 0) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.TextSecondary
                        )
                        if (stack.upcomingCount > 0) {
                            SmartDraftStatusChip(
                                label = "${stack.upcomingCount} Upcoming",
                                tone = BulkObsidianTokens.StatusSlate
                            )
                        }
                    }
                }

                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = "Open franchise stack",
                    tint = BulkObsidianTokens.TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * Layered obsidian poster card representing a collapsed franchise stack inside Poster Grid view.
 */
@Composable
fun BulkStackGridCard(
    stack: BulkStackEntry.Stacked,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coverSummary = stack.coverItem.selectedCandidate?.summary
    val borderColor = when {
        stack.isAllEligibleSelected -> BulkObsidianTokens.AccentIvory
        stack.isPartialEligibleSelected -> BulkObsidianTokens.BorderActiveSoft
        else -> BulkObsidianTokens.BorderHairline
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = BulkObsidianTokens.CanvasVoid,
            border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairlineSubtle),
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = 4.dp)
                .offset(y = (-3).dp)
                .alpha(0.75f)
        ) {}

        Surface(
            onClick = onOpenDrawer,
            shape = RoundedCornerShape(14.dp),
            color = BulkObsidianTokens.SurfaceElevated,
            border = BorderStroke(if (stack.isAllEligibleSelected) 1.5.dp else 1.dp, borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("bulk_stack_grid_${stack.franchiseKey}")
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                ) {
                    NovaPosterImage(
                        title = stack.franchiseTitle,
                        posterUrlOrPath = coverSummary?.posterUrl,
                        accentHexA = coverSummary?.accentHex,
                        accentHexB = null,
                        shape = RoundedCornerShape(topStart = 13.dp, topEnd = 13.dp),
                        targetWidthPx = 220,
                        targetHeightPx = 330,
                        modifier = Modifier.fillMaxSize()
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = BulkObsidianTokens.Scrim,
                        border = BorderStroke(0.75.dp, BulkObsidianTokens.BorderHairline),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = "×${stack.items.size}",
                            color = BulkObsidianTokens.AccentIvory,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stack.franchiseTitle,
                        color = BulkObsidianTokens.TextPrimary,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stack.breakdownLabel,
                        color = BulkObsidianTokens.TextMuted,
                        fontSize = 9.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Isolated bottom franchise drawer for Bulk Import mirroring Home Watchlist's sheet ergonomics.
 */
@Composable
fun BulkFranchiseDrawer(
    stack: BulkStackEntry.Stacked,
    onToggleMemberSelect: (String) -> Unit,
    onToggleAllEligible: () -> Unit,
    onOpenSwitchMatch: (BulkScannedItem) -> Unit,
    onOpenItemDraft: (BulkScannedItem) -> Unit,
    onPreviewItem: ((BulkScannedItem) -> Unit)?,
    onDismiss: () -> Unit
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val sheetContentShape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    var dragOffsetY by remember(stack.franchiseKey) { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BulkObsidianTokens.Scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .testTag("bulk_franchise_drawer_scrim"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            shape = sheetContentShape,
            color = BulkObsidianTokens.SurfaceElevated,
            border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline),
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, dragOffsetY.roundToInt().coerceAtLeast(0)) }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .navigationBarsPadding()
                .imePadding()
                .testTag("bulk_franchise_drawer_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 10.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(stack.franchiseKey) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (dragOffsetY > 140f) {
                                        onDismiss()
                                    } else {
                                        dragOffsetY = 0f
                                    }
                                },
                                onDragCancel = { dragOffsetY = 0f },
                                onVerticalDrag = { _, dragAmount ->
                                    dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                                }
                            )
                        }
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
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
                            text = stack.franchiseTitle,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = BulkObsidianTokens.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(stack.breakdownLabel)
                                if (stack.upcomingCount > 0) append(" · Upcoming stays on Plan")
                            },
                            color = BulkObsidianTokens.TextMuted,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (stack.eligibleIds.isNotEmpty()) {
                        Surface(
                            onClick = {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                onToggleAllEligible()
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (stack.isAllEligibleSelected) BulkObsidianTokens.AccentIvorySoft else BulkObsidianTokens.SurfaceSubtle,
                            border = BorderStroke(
                                1.dp,
                                if (stack.isAllEligibleSelected) BulkObsidianTokens.BorderActive else BulkObsidianTokens.BorderActiveSoft
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("bulk_drawer_select_eligible")
                        ) {
                            Text(
                                text = if (stack.isAllEligibleSelected) {
                                    "Clear (${stack.eligibleIds.size})"
                                } else {
                                    "Select All (${stack.eligibleIds.size})"
                                },
                                color = BulkObsidianTokens.AccentIvory,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("bulk_franchise_drawer_close")
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Close franchise stack",
                            tint = BulkObsidianTokens.TextSecondary
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(stack.items, key = { it.id }) { member ->
                        BulkCompactRow(
                            item = member,
                            onToggleSelect = {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                onToggleMemberSelect(member.id)
                            },
                            onOpenSwitch = {
                                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                onOpenSwitchMatch(member)
                            },
                            onOpenDraft = {
                                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                onOpenItemDraft(member)
                            },
                            onPreview = onPreviewItem?.let { cb ->
                                {
                                    haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                    cb(member)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
