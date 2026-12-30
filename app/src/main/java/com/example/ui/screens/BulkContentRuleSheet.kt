package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.example.domain.BulkContentCategory
import com.example.domain.BulkContentRuleState
import com.example.domain.BulkContentRules
import com.example.domain.BulkReviewTab
import com.example.domain.BulkShowsSubChip
import com.example.ui.design.BulkObsidianTokens
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OutfitFontFamily

/**
 * Context-aware dark-luxury obsidian content rules sheet strictly scoped to Bulk Import.
 * Displays ONLY toggles relevant to the active tab and Shows sub-chip.
 */
@Composable
fun BulkContentRuleSheet(
    selectedTab: BulkReviewTab,
    showsSubChip: BulkShowsSubChip,
    ruleState: BulkContentRuleState,
    onToggleRule: (BulkContentCategory, Boolean) -> Unit,
    onResetRules: () -> Unit,
    onDismiss: () -> Unit
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val options = BulkContentRules.optionsFor(selectedTab, showsSubChip)
    val contextTitle = BulkContentRules.contextLabel(selectedTab, showsSubChip)
    val mainOptions = options.filter { it.defaultEnabled }
    val extraOptions = options.filter { !it.defaultEnabled }
    var dragOffsetY by remember(selectedTab, showsSubChip) { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BulkObsidianTokens.Scrim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .testTag("bulk_rules_sheet_scrim"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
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
                .testTag("bulk_rules_sheet_surface")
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
                        .pointerInput(selectedTab, showsSubChip) {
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
                        text = contextTitle,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = BulkObsidianTokens.TextPrimary
                    )
                    Text(
                        text = "Applies strictly to this Bulk Import queue",
                        color = BulkObsidianTokens.TextMuted,
                        fontSize = 11.5.sp
                    )
                }
                TextButton(
                    onClick = {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        onResetRules()
                    },
                    modifier = Modifier.testTag("bulk_rules_reset_button")
                ) {
                    Text(
                        text = "Reset",
                        color = BulkObsidianTokens.AccentIvoryMuted,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("bulk_rules_close_button")
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Close rules",
                        tint = BulkObsidianTokens.TextSecondary
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (mainOptions.isNotEmpty()) {
                    RuleSectionLabel("Core Releases")
                    mainOptions.forEach { category ->
                        RuleToggleRow(
                            category = category,
                            checked = ruleState.isEnabled(category),
                            onCheckedChange = { enabled ->
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                onToggleRule(category, enabled)
                            }
                        )
                    }
                }

                if (extraOptions.isNotEmpty()) {
                    if (mainOptions.isNotEmpty()) {
                        HorizontalDivider(
                            color = BulkObsidianTokens.BorderHairlineSubtle,
                            thickness = 0.75.dp,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                    RuleSectionLabel("Optional Extras & Editions")
                    extraOptions.forEach { category ->
                        RuleToggleRow(
                            category = category,
                            checked = ruleState.isEnabled(category),
                            onCheckedChange = { enabled ->
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                onToggleRule(category, enabled)
                            }
                        )
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleSectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        color = BulkObsidianTokens.TextMuted,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
    )
}

@Composable
private fun RuleToggleRow(
    category: BulkContentCategory,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        onClick = { onCheckedChange(!checked) },
        shape = RoundedCornerShape(14.dp),
        color = if (checked) BulkObsidianTokens.AccentIvorySoft else BulkObsidianTokens.SurfaceSubtle,
        border = BorderStroke(
            1.dp,
            if (checked) BulkObsidianTokens.BorderActiveSoft else BulkObsidianTokens.BorderHairlineSubtle
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bulk_rule_toggle_${category.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = category.label,
                    color = BulkObsidianTokens.TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = category.subtitle,
                    color = BulkObsidianTokens.TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!category.caveat.isNullOrBlank()) {
                    Text(
                        text = category.caveat,
                        color = BulkObsidianTokens.StatusLinen,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = BulkObsidianTokens.OnAccentInk,
                    checkedTrackColor = BulkObsidianTokens.AccentIvory,
                    uncheckedThumbColor = BulkObsidianTokens.TextSecondary,
                    uncheckedTrackColor = BulkObsidianTokens.CanvasVoid,
                    uncheckedBorderColor = BulkObsidianTokens.BorderHairline
                )
            )
        }
    }
}
