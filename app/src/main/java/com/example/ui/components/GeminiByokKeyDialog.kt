package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.remote.BuildConfigApiConfigProvider
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.DroppedSoftRed
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack

/**
 * Private BYOK Gemini API key & optional runtime model override dialog shared between
 * Profile -> AI Recaps and System Health Inbox -> Update API Key.
 * Never displays the full stored secret and never exports overrides to JSON backups.
 */
@Composable
fun GeminiByokKeyDialog(
    hasCustomKey: Boolean,
    maskedCustomKey: String,
    hasBuiltInKey: Boolean,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    primaryModelOverride: String = "",
    fallbackModelOverride: String = "",
    onSaveModels: (primary: String, fallback: String) -> Unit = { _, _ -> }
) {
    var keyDraft by remember { mutableStateOf("") }
    var advancedExpanded by remember {
        mutableStateOf(primaryModelOverride.isNotBlank() || fallbackModelOverride.isNotBlank())
    }
    var primaryDraft by remember(primaryModelOverride) { mutableStateOf(primaryModelOverride) }
    var fallbackDraft by remember(fallbackModelOverride) { mutableStateOf(fallbackModelOverride) }

    val modelsChanged = primaryDraft.trim().removePrefix("models/") != primaryModelOverride.trim() ||
        fallbackDraft.trim().removePrefix("models/") != fallbackModelOverride.trim()
    val hasValidKeyDraft = keyDraft.trim().length >= 8
    val canConfirm = hasValidKeyDraft || modelsChanged

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Onyx,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "Gemini API Key",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = PureWhite
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = when {
                        hasCustomKey -> "Custom key stored privately ($maskedCustomKey). Paste a new key to replace it, or clear to revert."
                        hasBuiltInKey -> "Using the build-time key. Optionally paste your own key to override it privately on this device."
                        else -> "Paste your Google AI Studio Gemini API key to enable direct AI Recaps. It is stored privately on this device and never included in backups."
                    },
                    color = TextSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp
                )
                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    singleLine = true,
                    placeholder = {
                        Text("AIza…", color = TextTertiary, fontSize = 13.sp)
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedContainerColor = OnyxRaised,
                        unfocusedContainerColor = OnyxRaised,
                        focusedBorderColor = FrostCyan.copy(alpha = 0.65f),
                        unfocusedBorderColor = GlassBorder,
                        cursorColor = FrostCyan
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("byok_gemini_key_input")
                )

                // Expandable Advanced section for runtime model overrides (no APK rebuild required)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = OnyxRaised.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, GlassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { advancedExpanded = !advancedExpanded }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("byok_advanced_models_toggle"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Advanced · Models",
                                    color = TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Optional override (blank uses defaults)",
                                    color = TextTertiary,
                                    fontSize = 10.5.sp
                                )
                            }
                            Icon(
                                imageVector = if (advancedExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (advancedExpanded) "Hide model overrides" else "Show model overrides",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        AnimatedVisibility(visible = advancedExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val effectivePrimary = primaryDraft.trim().removePrefix("models/")
                                    .ifBlank { BuildConfigApiConfigProvider.DEFAULT_GEMINI_PRIMARY_MODEL }
                                val isFastPreset = effectivePrimary == BuildConfigApiConfigProvider.DEFAULT_GEMINI_PRIMARY_MODEL
                                val isDeepPreset = effectivePrimary == BuildConfigApiConfigProvider.DEEP_QUALITY_MODEL
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        onClick = {
                                            primaryDraft = ""
                                            fallbackDraft = ""
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (isFastPreset) FrostCyan.copy(alpha = 0.14f) else Onyx,
                                        border = BorderStroke(
                                            1.dp,
                                            if (isFastPreset) FrostCyan.copy(alpha = 0.55f) else GlassBorder
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("byok_preset_fast_chip")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Fast · Flash-Lite",
                                                color = if (isFastPreset) FrostCyan else TextSecondary,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (isFastPreset) FontWeight.SemiBold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                    Surface(
                                        onClick = {
                                            primaryDraft = BuildConfigApiConfigProvider.DEEP_QUALITY_MODEL
                                            fallbackDraft = BuildConfigApiConfigProvider.DEFAULT_GEMINI_PRIMARY_MODEL
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (isDeepPreset) ChampagneGold.copy(alpha = 0.14f) else Onyx,
                                        border = BorderStroke(
                                            1.dp,
                                            if (isDeepPreset) ChampagneGold.copy(alpha = 0.55f) else GlassBorder
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("byok_preset_deep_chip")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Deep · 3.6-Flash",
                                                color = if (isDeepPreset) ChampagneGold else TextSecondary,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (isDeepPreset) FontWeight.SemiBold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Primary model",
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                OutlinedTextField(
                                    value = primaryDraft,
                                    onValueChange = { primaryDraft = it },
                                    singleLine = true,
                                    placeholder = {
                                        Text(
                                            BuildConfigApiConfigProvider.DEFAULT_GEMINI_PRIMARY_MODEL,
                                            color = TextTertiary,
                                            fontSize = 12.sp
                                        )
                                    },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = TextPrimary,
                                        unfocusedTextColor = TextPrimary,
                                        focusedContainerColor = Onyx,
                                        unfocusedContainerColor = Onyx,
                                        focusedBorderColor = FrostCyan.copy(alpha = 0.65f),
                                        unfocusedBorderColor = GlassBorder,
                                        cursorColor = FrostCyan
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("byok_primary_model_input")
                                )
                                Text(
                                    text = "Fallback model",
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                OutlinedTextField(
                                    value = fallbackDraft,
                                    onValueChange = { fallbackDraft = it },
                                    singleLine = true,
                                    placeholder = {
                                        Text(
                                            BuildConfigApiConfigProvider.DEFAULT_GEMINI_FALLBACK_MODEL,
                                            color = TextTertiary,
                                            fontSize = 12.sp
                                        )
                                    },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = TextPrimary,
                                        unfocusedTextColor = TextPrimary,
                                        focusedContainerColor = Onyx,
                                        unfocusedContainerColor = Onyx,
                                        focusedBorderColor = FrostCyan.copy(alpha = 0.65f),
                                        unfocusedBorderColor = GlassBorder,
                                        cursorColor = FrostCyan
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("byok_fallback_model_input")
                                )
                                if (primaryDraft.isNotBlank() || fallbackDraft.isNotBlank()) {
                                    TextButton(
                                        onClick = {
                                            primaryDraft = ""
                                            fallbackDraft = ""
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("byok_reset_models_button")
                                    ) {
                                        Text("Reset to defaults", color = ChampagneGold, fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ChampagneGold.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.22f))
                ) {
                    Text(
                        text = "Never logged, never exported in JSON backups, and never shared with other services.",
                        color = ChampagneGold.copy(alpha = 0.9f),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (modelsChanged) {
                        onSaveModels(primaryDraft, fallbackDraft)
                    }
                    if (hasValidKeyDraft) {
                        onSave(keyDraft)
                    } else {
                        onDismiss()
                    }
                },
                enabled = canConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = FrostCyan,
                    contentColor = VoidBlack
                ),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("byok_save_button")
            ) {
                Text(
                    if (hasValidKeyDraft) "Save Key" else "Save",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (hasCustomKey) {
                    TextButton(
                        onClick = onClear,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("byok_clear_button")
                    ) {
                        Text("Clear", color = DroppedSoftRed, fontSize = 12.5.sp)
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("byok_cancel_button")
                ) {
                    Text("Cancel", color = TextSecondary, fontSize = 12.5.sp)
                }
            }
        }
    )
}
