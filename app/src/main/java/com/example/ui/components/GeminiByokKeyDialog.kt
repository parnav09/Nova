package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * Private BYOK Gemini API key dialog shared between Profile -> AI Recaps and
 * System Health Inbox -> Update API Key. Never displays the full stored secret.
 */
@Composable
fun GeminiByokKeyDialog(
    hasCustomKey: Boolean,
    maskedCustomKey: String,
    hasBuiltInKey: Boolean,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    var keyDraft by remember { mutableStateOf("") }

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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                onClick = { onSave(keyDraft) },
                enabled = keyDraft.trim().length >= 8,
                colors = ButtonDefaults.buttonColors(
                    containerColor = FrostCyan,
                    contentColor = VoidBlack
                ),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("byok_save_button")
            ) {
                Text("Save Key", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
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
