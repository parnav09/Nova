package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.design.NovaMotion
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.design.rememberNovaReducedMotion
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldSoft
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextSecondary

enum class AddHubTab(val label: String) {
    SINGLE("Single Add"),
    BULK("Bulk Import")
}

/**
 * Calm dark-luxury segmented switcher at the top of the center `+` sheet with a
 * continuous sliding champagne-gold capsule indicator (`graphicsLayer` translation only).
 */
@Composable
fun AddModeSwitcherBar(
    selectedTab: AddHubTab,
    onSelectTab: (AddHubTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val reducedMotion = rememberNovaReducedMotion()
    val density = LocalDensity.current
    val tabs = AddHubTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)

    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = if (reducedMotion) tween(NovaMotion.REDUCED_FADE_MS) else NovaMotion.pillSpring(),
        label = "add_mode_pill_index"
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Onyx,
        border = BorderStroke(1.dp, GlassBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
        ) {
            val gapPx = with(density) { 4.dp.toPx() }
            val segmentWidth = (maxWidth - 4.dp) / tabs.size.toFloat()
            val segmentWidthPx = with(density) { segmentWidth.toPx() }

            // Continuous sliding champagne-gold capsule
            Box(
                modifier = Modifier
                    .width(segmentWidth)
                    .height(48.dp)
                    .graphicsLayer {
                        translationX = animatedIndex * (segmentWidthPx + gapPx)
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(ChampagneGoldSoft)
                    .border(1.dp, ChampagneGold.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tabs.forEach { tab ->
                    val selected = tab == selectedTab
                    val textColor by animateColorAsState(
                        targetValue = if (selected) ChampagneGold else TextSecondary,
                        animationSpec = tween(if (reducedMotion) NovaMotion.REDUCED_FADE_MS else 180),
                        label = "add_mode_text_${tab.name}"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (!selected) {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    onSelectTab(tab)
                                }
                            }
                            .testTag("add_hub_tab_${tab.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.label,
                            color = textColor,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** Calm Phase 2 preview panel inside Bulk Import tab until Bulk Import engine lands. */
@Composable
fun BulkImportPhasePlaceholder(
    onSwitchToSingle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = OnyxRaised,
        border = BorderStroke(1.dp, GlassBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ChampagneGoldSoft)
                    .border(1.dp, ChampagneGold.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.LibraryAdd,
                    contentDescription = null,
                    tint = ChampagneGold,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = "Bulk Import Queue",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = PureWhite
            )
            Text(
                text = "Paste lists or dictate titles with live wave matching, Switch disambiguation, and zero Gemini burst — landing in Phase 2 & 3.",
                color = TextSecondary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center
            )
            Surface(
                onClick = onSwitchToSingle,
                shape = RoundedCornerShape(999.dp),
                color = ChampagneGoldSoft,
                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.45f)),
                modifier = Modifier.padding(top = 6.dp).heightIn(min = 48.dp)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Back to Single Add",
                        color = ChampagneGold,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
