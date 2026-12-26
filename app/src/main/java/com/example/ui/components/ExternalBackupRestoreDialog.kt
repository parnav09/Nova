package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.NovaTextUtils
import com.example.ui.PendingExternalRestore
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold

@Composable
fun ExternalBackupRestoreDialog(
    pending: PendingExternalRestore,
    onConfirm: (replaceVault: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var replaceMode by remember(pending.backupId, pending.displayName) { mutableStateOf(false) }
    val dateLabel = remember(pending.exportTimeUtc) {
        if (pending.exportTimeUtc > 0L) NovaTextUtils.formatBackupDate(pending.exportTimeUtc)
        else "Unknown date"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xF511121A),
        titleContentColor = PureWhite,
        textContentColor = TextSecondary,
        icon = {
            Icon(
                imageVector = Icons.Rounded.VerifiedUser,
                contentDescription = null,
                tint = CompletedMint,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = "Restore NOVA Backup?",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = pending.displayName,
                    color = PureWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0x881A1D2B),
                    border = BorderStroke(1.dp, GlassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (pending.isLegacyV1) "Legacy v1 Backup  ·  $dateLabel"
                            else "Verified Backup v2 (SHA-256)  ·  $dateLabel",
                            color = if (pending.isLegacyV1) WatchlistGold else CompletedMint,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (pending.includesNotes) {
                                "${pending.itemCount} titles · ${pending.noteCount} notes · ${pending.tagCount} tags · ${pending.logCount} logs"
                            } else {
                                "${pending.itemCount} titles · ${pending.tagCount} tags · ${pending.logCount} logs"
                            },
                            color = PureWhite,
                            fontSize = 12.sp
                        )
                        if (!pending.includesNotes) {
                            Text(
                                text = "Notes excluded — existing local notes will be preserved",
                                color = FrostCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        if (pending.franchiseCount > 0) {
                            Text(
                                text = "${pending.franchiseCount} franchise hubs included",
                                color = TextTertiary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                // Safe Merge vs Replace Vault selector
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    RestoreModeOptionRow(
                        selected = !replaceMode,
                        title = "Safe Merge (Recommended)",
                        subtitle = "Keeps existing titles and updates newer progress",
                        onClick = { replaceMode = false },
                        testTag = "restore_mode_merge"
                    )
                    RestoreModeOptionRow(
                        selected = replaceMode,
                        title = "Replace Vault",
                        subtitle = "Replaces current Vault with this backup (undoable)",
                        onClick = { replaceMode = true },
                        testTag = "restore_mode_replace"
                    )
                }

                Text(
                    text = "A rollback snapshot is saved automatically so you can Undo Last Restore in Profile.",
                    color = TextTertiary,
                    fontSize = 11.sp
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("external_restore_cancel")
            ) {
                Text("Cancel", color = FrostCyan, fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(replaceMode) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (replaceMode) WatchlistGold else CompletedMint,
                    contentColor = VoidBlack
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("external_restore_confirm")
            ) {
                Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (replaceMode) "Replace Vault" else "Merge Backup",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}

@Composable
private fun RestoreModeOptionRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) FrostCyan.copy(alpha = 0.12f) else Color.Transparent,
        border = BorderStroke(1.dp, if (selected) FrostCyan.copy(alpha = 0.5f) else GlassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
                colors = RadioButtonDefaults.colors(
                    selectedColor = FrostCyan,
                    unselectedColor = TextTertiary
                )
            )
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = PureWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = TextTertiary, fontSize = 10.5.sp)
            }
        }
    }
}

@Composable
fun ExternalBackupErrorDialog(
    message: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xF511121A),
        titleContentColor = PureWhite,
        textContentColor = TextSecondary,
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = WatchlistGold,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text("Backup Not Imported", fontWeight = FontWeight.Bold)
        },
        text = {
            Text(message, fontSize = 13.sp)
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = FrostCyan, contentColor = VoidBlack),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("external_restore_error_ok")
            ) {
                Text("OK", fontWeight = FontWeight.Bold)
            }
        }
    )
}
