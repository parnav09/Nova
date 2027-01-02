package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.data.local.VaultWorkView
import com.example.domain.NovaTextUtils
import com.example.platform.HardwareSnapshot
import com.example.platform.PhantomProfiler
import com.example.ui.VaultStats
import com.example.ui.design.SlidingSegmentedControl
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.AlertDotRed
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.DroppedSoftRed
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.OnHoldAmber
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PerformanceTier
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.TierPreference
import com.example.ui.theme.ToastSpeed
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    displayName: String,
    items: List<VaultWorkView>,
    trashCount: Int,
    unreadHealthCount: Int,
    stats: VaultStats,
    hardware: HardwareSnapshot,
    tierPref: TierPreference,
    activeTier: PerformanceTier,
    hapticsEnabled: Boolean,
    toastSpeed: ToastSpeed,
    remindersOn: Boolean,
    autoPauseOn: Boolean,
    notifOn: Boolean,
    showBacklog: Boolean,
    notesCapacityMode: String,
    lastBackupAt: Long?,
    onDisplayNameChange: (String) -> Unit,
    onTierPrefChange: (TierPreference) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onToastSpeedChange: (ToastSpeed) -> Unit,
    onRemindersChange: (Boolean) -> Unit,
    onAutoPauseChange: (Boolean) -> Unit,
    onNotifChange: (Boolean) -> Unit,
    onShowBacklogChange: (Boolean) -> Unit,
    onNotesCapacityChange: (String) -> Unit,
    onCreateBackup: suspend (includeNotes: Boolean) -> File,
    onRestoreUri: (android.net.Uri) -> Unit,
    onForgetGhostMemory: () -> Unit,
    onClearCache: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenHealth: () -> Unit,
    onOpenDataSources: () -> Unit,
    onOpenDevLogs: () -> Unit,
    statusNotifPrefs: Map<String, Boolean> = mapOf(
        "watching" to true,
        "watchlist" to true,
        "onhold" to true,
        "completed" to true,
        "dropped" to false
    ),
    radarLastRunAt: Long? = null,
    timelineSagaNotifOn: Boolean = true,
    onStatusNotifChange: (String, Boolean) -> Unit = { _, _ -> },
    onTimelineSagaNotifChange: (Boolean) -> Unit = {},
    onCheckRadarNow: () -> Unit = {},
    personalStats: VaultStats = stats,
    franchiseStats: VaultStats = VaultStats(),
    franchiseItemIds: Set<String> = emptySet(),
    hasPreRestoreSnapshot: Boolean = false,
    onUndoLastRestore: () -> Unit = {},
    spoilerShatterSoundEnabled: Boolean = true,
    onSpoilerShatterSoundChange: (Boolean) -> Unit = {},
    reviewFixesBeforeApply: Boolean = true,
    pendingFixCount: Int = 0,
    verificationLastRunAt: Long? = null,
    verificationIntervalHours: Long = 12L,
    onReviewFixesChange: (Boolean) -> Unit = {},
    onVerifyVaultNow: () -> Unit = {},
    onVerificationIntervalChange: (Long) -> Unit = {},
    autoRecapOnPlusOne: Boolean = true,
    autoRecapAllFourStreams: Boolean = false,
    hasGeminiKey: Boolean = false,
    hasCustomByokKey: Boolean = false,
    maskedCustomByokKey: String = "",
    onAutoRecapOnPlusOneChange: (Boolean) -> Unit = {},
    onAutoRecapAllFourStreamsChange: (Boolean) -> Unit = {},
    onOpenByokKeyDialog: () -> Unit = {},
    imageQualityMode: com.example.data.media.ImageQualityMode = com.example.data.media.ImageQualityMode.AUTO_ADAPTIVE,
    diskCacheCap: com.example.data.media.DiskCacheCap = com.example.data.media.DiskCacheCap.MB_300,
    diskCacheUsageBytes: Long = 0L,
    diskCacheBreakdown: com.example.data.media.VaultArtworkStore.StorageBreakdown = com.example.data.media.VaultArtworkStore.StorageBreakdown(),
    onImageQualityModeChange: (com.example.data.media.ImageQualityMode) -> Unit = {},
    onDiskCacheCapChange: (com.example.data.media.DiskCacheCap) -> Unit = {},
    onClearImageCache: () -> Unit = {},
    onRefreshDiskCache: () -> Unit = {},
    onJumpToHomeStatus: (status: String, scope: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val scope = rememberCoroutineScope()
    var versionTaps by remember { mutableIntStateOf(0) }
    var editingName by remember { mutableStateOf(false) }
    var nameDraft by remember(displayName) { mutableStateOf(displayName) }
    var pendingRestoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var confirmUndoRestore by remember { mutableStateOf(false) }
    var showBackupOptionsDialog by remember { mutableStateOf(false) }
    var includeNotesInBackup by remember { mutableStateOf(true) }
    var backupBusy by remember { mutableStateOf(false) }
    var statsScope by remember { mutableStateOf("all") } // "all", "personal", "franchise"

    androidx.compose.runtime.LaunchedEffect(Unit) {
        onRefreshDiskCache()
    }

    val usedBytes = remember { PhantomProfiler.getUsedAppStorageBytes(context) }
    val availBytes = remember { PhantomProfiler.getAvailableStorageBytes(context) }
    val ceilingBytes = PhantomProfiler.virtualStorageCeilingBytes(usedBytes)
    val usedMb = usedBytes / (1024f * 1024f)
    val ceilingMb = ceilingBytes / (1024f * 1024f)
    val backupOverdue = lastBackupAt == null || (NovaTextUtils.utcNowMs() - lastBackupAt) > 30L * 86_400_000L

    // Notification permission requested STRICTLY when user toggles Alerts ON (Blueprint 3.8, 4.8)
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onNotifChange(granted)
    }

    // File picker for Restore Backup
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingRestoreUri = uri
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBlack)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Header Avatar + Key Stats
        item {
            SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), auroraAccent = FrostCyan) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(FrostCyan.copy(alpha = 0.2f))
                                .border(1.dp, FrostCyan.copy(alpha = 0.7f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                displayName.trim().firstOrNull()?.uppercase() ?: "N",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp,
                                color = PureWhite
                            )
                        }
                        Column(modifier = Modifier.weight(1f).clickable { editingName = true }) {
                            Text(displayName, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = PureWhite)
                            Text("Local Vault · Tap name to edit", color = TextTertiary, fontSize = 12.sp)
                        }
                    }

                    val scopedItems = remember(items, franchiseItemIds, statsScope) {
                        when (statsScope) {
                            "personal" -> items.filter { it.id !in franchiseItemIds }
                            "franchise" -> items.filter { it.id in franchiseItemIds }
                            else -> items
                        }
                    }
                    val activeStats = when (statsScope) {
                        "personal" -> personalStats
                        "franchise" -> franchiseStats
                        else -> stats
                    }
                    if (franchiseItemIds.isNotEmpty()) {
                        com.example.ui.design.SlidingSegmentedControl(
                            options = listOf(
                                "all" to "All (${items.size})",
                                "personal" to "Personal (${items.count { it.id !in franchiseItemIds }})",
                                "franchise" to "Franchises (${items.count { it.id in franchiseItemIds }})"
                            ),
                            selected = statsScope,
                            onSelect = { key ->
                                haptics.selection(view, hapticsEnabled, activeTier)
                                statsScope = key
                            },
                            compact = true,
                            tagPrefix = "profile_stats_scope"
                        )
                    }
                    var showExactHours by remember { mutableStateOf(false) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable {
                                haptics.tick(view, hapticsEnabled, activeTier)
                                showExactHours = !showExactHours
                            }
                            .testTag("profile_stats_duration_row"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            ProfileStat(
                                "Logged Watch",
                                if (showExactHours) NovaTextUtils.formatExactHours(activeStats.totalWatchMinutes)
                                else NovaTextUtils.formatMinutes(activeStats.totalWatchMinutes)
                            )
                            ProfileStat(
                                "Logged Today",
                                if (showExactHours) NovaTextUtils.formatExactHours(activeStats.todayWatchMinutes)
                                else NovaTextUtils.formatMinutes(activeStats.todayWatchMinutes)
                            )
                            ProfileStat(
                                "Logged Reading",
                                if (showExactHours) NovaTextUtils.formatExactHours(activeStats.totalReadingMinutes)
                                else NovaTextUtils.formatMinutes(activeStats.totalReadingMinutes)
                            )
                        }
                        Text(
                            text = if (showExactHours) "From activity log · Showing exact hours · Tap to auto-scale" else "From activity log · Tap totals for exact hours",
                            color = TextTertiary,
                            fontSize = 10.sp
                        )
                    }
                    if (showBacklog) {
                        val backlogText = if (showExactHours) {
                            "about ${NovaTextUtils.formatExactHours(activeStats.backlogMinutes)}"
                        } else {
                            NovaTextUtils.formatMinutes(activeStats.backlogMinutes, true)
                        }
                        Text(
                            text = "Est. Backlog: $backlogText across Watching & Watchlist",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable { showExactHours = !showExactHours }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val statusEntries = listOf(
                            Triple("watching", "Watching", FrostCyan),
                            Triple("watchlist", "Plan", WatchlistGold),
                            Triple("completed", "Done", CompletedMint),
                            Triple("onhold", "Hold", OnHoldAmber),
                            Triple("dropped", "Drop", DroppedSoftRed)
                        )
                        statusEntries.forEach { (statusKey, label, accent) ->
                            val count = scopedItems.count { it.status == statusKey }
                            Surface(
                                onClick = {
                                    haptics.selection(view, hapticsEnabled, activeTier)
                                    onJumpToHomeStatus(statusKey, statsScope)
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = accent.copy(alpha = 0.08f),
                                border = BorderStroke(0.75.dp, accent.copy(alpha = 0.24f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("profile_status_jump_$statusKey")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "$count",
                                        color = accent,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = label,
                                        color = accent.copy(alpha = 0.9f),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Gentle 30-day backup honesty reminder (Blueprint 4.6, D-25)
        if (backupOverdue && items.isNotEmpty()) {
            item {
                SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), auroraAccent = WatchlistGold) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Keep a private backup", color = WatchlistGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("All data stays on this phone. Clearing storage erases it.", color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 2. Display & Performance (Hardware-vetoed, plain tier names, NO Level 1/2/3!)
        item {
            SettingsCard("Display & Performance") {
                Text(
                    "Active: ${activeTier.displayName}  ·  Detected up to ${hardware.maxRefreshHz} Hz",
                    color = FrostCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(6.dp))
                val allowedPrefs = buildList {
                    add(TierPreference.AUTO)
                    if (PerformanceTier.APEX in hardware.allowedTiers) add(TierPreference.APEX)
                    add(TierPreference.ADAPTIVE)
                    add(TierPreference.ECO_VAULT)
                }
                SlidingSegmentedControl(
                    options = allowedPrefs.map { it to it.displayName.removeSuffix(" Mode") },
                    selected = tierPref,
                    onSelect = onTierPrefChange,
                    compact = true,
                    tagPrefix = "tier_pref"
                )
                SettingsSwitchRow("Haptics", "Tactile ticks and confirm feedback", hapticsEnabled) { enabled ->
                    if (enabled) haptics.selection(view, enabled = true, tier = activeTier)
                    onHapticsChange(enabled)
                }
                SettingsSwitchRow("Spoiler Shatter Sound", "Glass crack & chime audio on Spoiler Shield", spoilerShatterSoundEnabled) { enabled ->
                    haptics.selection(view, hapticsEnabled, activeTier)
                    onSpoilerShatterSoundChange(enabled)
                }
            }
        }

        // 3. Toast Speed & Preferences
        item {
            SettingsCard("Experience") {
                Text("Toast Speed", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                SlidingSegmentedControl(
                    options = ToastSpeed.entries.map { it to it.displayName },
                    selected = toastSpeed,
                    onSelect = onToastSpeedChange,
                    compact = true,
                    tagPrefix = "toast_speed"
                )
                SettingsSwitchRow("7-Day Inactivity Reminder", "Gentle Home card for Watching titles", remindersOn) {
                    haptics.selection(view, hapticsEnabled, activeTier)
                    onRemindersChange(it)
                }
                SettingsSwitchRow("Auto-Pause & Cleanup", "90d On Hold · 150d Dropped (Ongoing exempt)", autoPauseOn) {
                    haptics.selection(view, hapticsEnabled, activeTier)
                    onAutoPauseChange(it)
                }
                SettingsSwitchRow("Show Backlog Time", "Display remaining hours in stats", showBacklog) {
                    haptics.selection(view, hapticsEnabled, activeTier)
                    onShowBacklogChange(it)
                }
                SettingsSwitchRow("Release & Season Alerts", "Background radar every 12h on Wi-Fi", notifOn) { enable ->
                    haptics.selection(view, hapticsEnabled, activeTier)
                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                        if (granted) onNotifChange(true) else notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        onNotifChange(enable)
                    }
                }
                val lastCheckedText = remember(radarLastRunAt) {
                    if (radarLastRunAt == null || radarLastRunAt <= 0L) "Not checked yet"
                    else {
                        val minsAgo = ((NovaTextUtils.utcNowMs() - radarLastRunAt) / 60_000L).coerceAtLeast(0L)
                        when {
                            minsAgo < 2 -> "Just now"
                            minsAgo < 60 -> "$minsAgo min ago"
                            minsAgo < 1440 -> "${minsAgo / 60}h ago"
                            else -> "${minsAgo / 1440}d ago"
                        }
                    }
                }
                if (notifOn) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp)
                    ) {
                        Text(
                            "Alert Lists (All 5 Vault Lists)",
                            color = TextTertiary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                        )
                        listOf(
                            Triple("watching", "Watching", "New episodes & upcoming seasons"),
                            Triple("watchlist", "Watchlist / Plan", "Premiere unlocks & new seasons"),
                            Triple("onhold", "On Hold", "Returning seasons & new cours"),
                            Triple("completed", "Completed", "New seasons & sequel movies"),
                            Triple("dropped", "Dropped", "Optional updates for dropped titles")
                        ).forEach { (key, label, sub) ->
                            SettingsSwitchRow(
                                title = label,
                                subtitle = sub,
                                checked = statusNotifPrefs[key] ?: (key != "dropped")
                            ) { checked ->
                                haptics.selection(view, hapticsEnabled, activeTier)
                                onStatusNotifChange(key, checked)
                            }
                        }
                        SettingsSwitchRow(
                            title = "Timeline & Future Saga Alerts",
                            subtitle = "Auto-add & notify for new phases, arcs, and movies",
                            checked = timelineSagaNotifOn
                        ) { checked ->
                            haptics.selection(view, hapticsEnabled, activeTier)
                            onTimelineSagaNotifChange(checked)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Radar last checked: $lastCheckedText",
                        color = TextTertiary,
                        fontSize = 11.sp
                    )
                    Surface(
                        onClick = {
                            haptics.selection(view, hapticsEnabled, activeTier)
                            onCheckRadarNow()
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = FrostCyan.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, FrostCyan.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("radar_check_now_button")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Check now",
                                color = FrostCyan,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // 4. Data & Backup
        item {
            SettingsCard("Data & Backup") {
                Text(
                    "Backups are plain JSON files stored wherever you share them. Keep them private.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            if (backupBusy) return@Button
                            showBackupOptionsDialog = true
                        },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = FrostCyan, contentColor = VoidBlack),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("backup_export_button")
                    ) {
                        Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (backupBusy) "Processing" else "Backup", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Surface(
                        onClick = { restorePicker.launch(arrayOf("application/json", "*/*")) },
                        shape = RoundedCornerShape(999.dp),
                        color = GlassFillBright,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("backup_restore_button")
                    ) {
                        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Restore", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                }
                if (hasPreRestoreSnapshot) {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        onClick = { confirmUndoRestore = true },
                        shape = RoundedCornerShape(999.dp),
                        color = WatchlistGold.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, WatchlistGold.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("undo_last_restore_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Undo Last Restore",
                                color = WatchlistGold,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
                if (showBackupOptionsDialog) {
                    AlertDialog(
                        onDismissRequest = { showBackupOptionsDialog = false },
                        containerColor = Color(0xF511121A),
                        titleContentColor = PureWhite,
                        textContentColor = TextSecondary,
                        title = { Text("Export Backup", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    "Choose whether to include your Manual notes and AI Recaps inside this backup file.",
                                    fontSize = 12.5.sp,
                                    color = TextSecondary
                                )
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color(0x221A1C26),
                                    border = BorderStroke(1.dp, GlassBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { includeNotesInBackup = !includeNotesInBackup }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Include Notes",
                                                color = PureWhite,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = if (includeNotesInBackup) {
                                                    "Exports manual pages & AI recaps"
                                                } else {
                                                    "Skips notes (keeps restore smaller)"
                                                },
                                                color = TextTertiary,
                                                fontSize = 11.sp
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Switch(
                                            checked = includeNotesInBackup,
                                            onCheckedChange = { includeNotesInBackup = it },
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = VoidBlack,
                                                checkedTrackColor = FrostCyan
                                            ),
                                            modifier = Modifier.testTag("backup_include_notes_switch")
                                        )
                                    }
                                }
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = { showBackupOptionsDialog = false },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("Cancel", color = TextSecondary) }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    val withNotes = includeNotesInBackup
                                    showBackupOptionsDialog = false
                                    backupBusy = true
                                    scope.launch {
                                        val file = onCreateBackup(withNotes)
                                        backupBusy = false
                                        runCatching {
                                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "application/json"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                putExtra(Intent.EXTRA_TITLE, file.name)
                                                clipData = android.content.ClipData.newRawUri(file.name, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(intent, "Save NOVA Backup"))
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = FrostCyan, contentColor = VoidBlack),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("backup_confirm_export_button")
                            ) {
                                Text("Export", fontWeight = FontWeight.Bold)
                            }
                        }
                    )
                }
                if (confirmUndoRestore) {
                    AlertDialog(
                        onDismissRequest = { confirmUndoRestore = false },
                        containerColor = Color(0xF011121A),
                        titleContentColor = PureWhite,
                        textContentColor = TextSecondary,
                        title = { Text("Revert last restore?", fontWeight = FontWeight.Bold) },
                        text = { Text("This restores your Vault, tags, notes, and settings from right before your most recent backup import.") },
                        dismissButton = {
                            TextButton(
                                onClick = { confirmUndoRestore = false },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("Cancel", color = FrostCyan) }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    confirmUndoRestore = false
                                    onUndoLastRestore()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = WatchlistGold, contentColor = VoidBlack),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("Revert", fontWeight = FontWeight.Bold) }
                        }
                    )
                }
            }
        }

        // 5. Storage Manager (Virtual Tier Ceiling)
        item {
            SettingsCard("Storage Manager") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Used: ${String.format("%.1f", usedMb)} MB", color = PureWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("Tier cap: ${ceilingMb.toInt()} MB", color = TextSecondary, fontSize = 12.sp)
                }
                LinearProgressIndicator(
                    progress = { (usedBytes.toFloat() / ceilingBytes.toFloat()).coerceIn(0.02f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                    color = FrostCyan,
                    trackColor = OnyxRaised
                )
                Text(
                    "Device free space: ${String.format("%.1f", availBytes / (1024f * 1024f * 1024f))} GB",
                    color = TextTertiary,
                    fontSize = 11.sp
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = {
                            haptics.warning(view, hapticsEnabled, activeTier)
                            onClearCache()
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = GlassFillBright,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("Clear Cache", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Surface(
                        onClick = {
                            haptics.warning(view, hapticsEnabled, activeTier)
                            onForgetGhostMemory()
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = DroppedSoftRed.copy(alpha = 0.14f),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("Forget Deleted", color = DroppedSoftRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // 5a. Media & Artwork (Adaptive 4K Quality & LRU Disk Cache Cap)
        item {
            val cacheUsedMb = diskCacheUsageBytes / (1024f * 1024f)
            SettingsCard("Media & Artwork") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Image Quality", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(
                        text = imageQualityMode.subtitle,
                        color = TextTertiary,
                        fontSize = 11.sp
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        com.example.data.media.ImageQualityMode.entries.forEach { mode ->
                            val selected = mode == imageQualityMode
                            Surface(
                                onClick = {
                                    haptics.selection(view, hapticsEnabled, activeTier)
                                    onImageQualityModeChange(mode)
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) ChampagneGold.copy(alpha = 0.16f) else GlassFillBright,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) ChampagneGold.copy(alpha = 0.55f) else GlassBorder
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("image_quality_${mode.code}")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 13.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = mode.label,
                                        color = if (selected) ChampagneGold else TextSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    val effectiveCapMb = diskCacheBreakdown.effectiveCapBytes / (1024f * 1024f)
                    val vaultArtMb = diskCacheBreakdown.vaultArtworkBytes / (1024f * 1024f)
                    val ephArtMb = diskCacheBreakdown.ephemeralCacheBytes / (1024f * 1024f)
                    val dbKb = diskCacheBreakdown.vaultDbBytes / 1024f
                    val dbLabel = if (dbKb >= 1024f) "${String.format("%.1f", dbKb / 1024f)} MB" else "${dbKb.toInt()} KB"
                    val capDisplay = if (diskCacheBreakdown.wasClamped) {
                        "${effectiveCapMb.toInt()} MB cap"
                    } else {
                        diskCacheCap.label
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Disk Cache Cap", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(
                            text = "${String.format("%.1f", cacheUsedMb)} / $capDisplay",
                            color = TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    Text(
                        text = buildString {
                            append("Vault data: $dbLabel · Saved art: ${String.format("%.1f", vaultArtMb)} MB · Discovery: ${String.format("%.1f", ephArtMb)} MB")
                            if (diskCacheBreakdown.wasClamped) {
                                append(" · Clamped to 25% of free space")
                            }
                        },
                        color = TextTertiary,
                        fontSize = 10.5.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        com.example.data.media.DiskCacheCap.entries.forEach { cap ->
                            val selected = cap == diskCacheCap
                            Surface(
                                onClick = {
                                    haptics.selection(view, hapticsEnabled, activeTier)
                                    onDiskCacheCapChange(cap)
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) ChampagneGold.copy(alpha = 0.16f) else GlassFillBright,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) ChampagneGold.copy(alpha = 0.55f) else GlassBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("disk_cache_cap_${cap.mb}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = cap.label,
                                        color = if (selected) ChampagneGold else TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        onClick = {
                            haptics.warning(view, hapticsEnabled, activeTier)
                            onClearImageCache()
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = GlassFillBright,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .heightIn(min = 48.dp)
                            .testTag("clear_image_cache_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Clear All Artwork Cache (keeps Vault data)",
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // 5b. Automation (Smart Background Vault Verification)
        item {
            SettingsCard("Automation") {
                SettingsSwitchRow(
                    title = "Review fixes before applying",
                    subtitle = if (reviewFixesBeforeApply) {
                        "Queue episode mismatches in System Health so you approve every change."
                    } else {
                        "Auto-update verified episode details silently and post a brief summary."
                    },
                    checked = reviewFixesBeforeApply,
                    onCheckedChange = { enabled ->
                        haptics.selection(view, hapticsEnabled, activeTier)
                        onReviewFixesChange(enabled)
                    }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = "Background Vault Verification",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = verificationLastRunAt?.let {
                                "Last checked ${android.text.format.DateUtils.getRelativeTimeSpanString(it)}"
                            } ?: "Ongoing titles daily · finished titles once",
                            color = TextTertiary,
                            fontSize = 11.sp
                        )
                    }
                    Surface(
                        onClick = {
                            haptics.selection(view, hapticsEnabled, activeTier)
                            onVerifyVaultNow()
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = GlassFillBright,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("verify_vault_now_button")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Verify now",
                                color = FrostCyan,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Check interval",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(6L, 12L, 24L).forEach { hrs ->
                            val selected = verificationIntervalHours == hrs
                            Surface(
                                onClick = {
                                    haptics.selection(view, hapticsEnabled, activeTier)
                                    onVerificationIntervalChange(hrs)
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) FrostCyan.copy(alpha = 0.16f) else GlassFillBright,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) FrostCyan.copy(alpha = 0.65f) else GlassBorder
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("verify_interval_${hrs}h")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${hrs}h",
                                        color = if (selected) FrostCyan else TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5c. AI Recaps (Direct Gemini REST, Ordered 4-Stream Queue, Private BYOK Key)
        item {
            SettingsCard("AI Recaps") {
                SettingsSwitchRow(
                    title = "Auto-Recap on +1",
                    subtitle = if (autoRecapOnPlusOne) {
                        "Silently queues episode-locked recaps after a 5s pause."
                    } else {
                        "Manual only — tap Recap inside any title's Notes screen."
                    },
                    checked = autoRecapOnPlusOne,
                    onCheckedChange = { enabled ->
                        haptics.selection(view, hapticsEnabled, activeTier)
                        onAutoRecapOnPlusOneChange(enabled)
                    }
                )
                SettingsSwitchRow(
                    title = "Auto-generate all 4 streams",
                    subtitle = if (autoRecapAllFourStreams) {
                        "Queues active stream first, then the remaining EN/HING Full & Safe streams."
                    } else {
                        "Active stream only — saves quota for slower days."
                    },
                    checked = autoRecapAllFourStreams,
                    onCheckedChange = { allFour ->
                        haptics.selection(view, hapticsEnabled, activeTier)
                        onAutoRecapAllFourStreamsChange(allFour)
                    }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = "Gemini API Key (BYOK)",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        val activePrimaryModel = com.example.data.remote.ApiConfigRegistry.current.geminiPrimaryModel
                        val modelProfileLabel = when (activePrimaryModel) {
                            com.example.data.remote.BuildConfigApiConfigProvider.DEFAULT_GEMINI_PRIMARY_MODEL -> "Fast · flash-lite"
                            com.example.data.remote.BuildConfigApiConfigProvider.DEEP_QUALITY_MODEL -> "Deep · 3.6-flash"
                            else -> activePrimaryModel
                        }
                        val keyStatusLabel = when {
                            hasCustomByokKey -> "Custom key · $maskedCustomByokKey"
                            hasGeminiKey -> "Built-in build key active"
                            else -> "Not configured — add a key to enable AI Recaps"
                        }
                        Text(
                            text = if (hasGeminiKey) "$keyStatusLabel · $modelProfileLabel" else keyStatusLabel,
                            color = if (hasGeminiKey) TextTertiary else ChampagneGold,
                            fontSize = 11.sp
                        )
                    }
                    Surface(
                        onClick = {
                            haptics.selection(view, hapticsEnabled, activeTier)
                            onOpenByokKeyDialog()
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = GlassFillBright,
                        border = BorderStroke(1.dp, if (hasGeminiKey) GlassBorder else ChampagneGold.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("manage_gemini_key_button")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (hasCustomByokKey) "Update" else if (hasGeminiKey) "Override" else "Add Key",
                                color = if (hasGeminiKey) FrostCyan else ChampagneGold,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // 6. Vault Control Links: Trash, System Health, Data Sources
        item {
            SettingsCard("Vault & System") {
                NavSettingRow(Icons.Rounded.DeleteOutline, "Trash (60-day recovery)", "$trashCount items", onOpenTrash)
                NavSettingRow(
                    Icons.Rounded.HealthAndSafety,
                    "System Health Inbox",
                    when {
                        pendingFixCount == 1 -> "1 fix pending"
                        pendingFixCount > 1 -> "$pendingFixCount fixes pending"
                        unreadHealthCount > 0 -> "$unreadHealthCount unread"
                        else -> "Healthy"
                    },
                    onOpenHealth,
                    badgeDot = pendingFixCount > 0 || unreadHealthCount > 0
                )
                NavSettingRow(Icons.Rounded.Info, "Data Sources & Legal", "TMDB · AniList", onOpenDataSources)
                NavSettingRow(
                    Icons.Rounded.Storage,
                    "Notes Capacity",
                    notesCapacityMode.replaceFirstChar { it.uppercase() },
                    {
                        val next = when (notesCapacityMode) {
                            "auto" -> "light"
                            "light" -> "detailed"
                            "detailed" -> "hoarder"
                            else -> "auto"
                        }
                        haptics.selection(view, hapticsEnabled, activeTier)
                        onNotesCapacityChange(next)
                    }
                )
            }
        }

        // 7. About (7 taps on version opens hidden Developer Logs + Design Lab!)
        item {
            SpatialGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        versionTaps++
                        if (versionTaps >= 7) {
                            versionTaps = 0
                            onOpenDevLogs()
                        }
                    }
                    .testTag("about_version_card"),
                shape = RoundedCornerShape(18.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Anime Tracker Nova", color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("Version 1.0.0 · Local-First Edition", color = TextTertiary, fontSize = 12.sp)
                    }
                    if (versionTaps in 3..6) {
                        Text("${7 - versionTaps} taps", color = FrostCyan, fontSize = 11.sp)
                    }
                }
            }
        }
    }

    // Edit display name dialog
    if (editingName) {
        AlertDialog(
            onDismissRequest = { editingName = false },
            containerColor = Onyx,
            title = { Text("Display Name", color = PureWhite) },
            text = {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = { onDisplayNameChange(nameDraft); editingName = false }) {
                    Text("Save", color = FrostCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingName = false }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }

    // Irreversible confirmation #2 allowed by Blueprint D-10: Restore Backup
    pendingRestoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            containerColor = Onyx,
            title = { Text("Restore backup?", color = PureWhite) },
            text = {
                Text(
                    "Your current library will be merged safely by newest progress time, and a 7-day rollback snapshot is saved first.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    haptics.success(view, hapticsEnabled, activeTier)
                    onRestoreUri(uri)
                    pendingRestoreUri = null
                }) {
                    Text("Restore Backup", color = FrostCyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title.uppercase(), color = TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            content()
        }
    }
}

@Composable
private fun ProfileStat(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = PureWhite)
        Text(label, color = TextTertiary, fontSize = 11.sp)
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = TextTertiary, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = VoidBlack, checkedTrackColor = FrostCyan)
        )
    }
}

@Composable
private fun NavSettingRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    trailing: String,
    onClick: () -> Unit,
    badgeDot: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = FrostCyan, modifier = Modifier.size(20.dp))
        Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        if (badgeDot) {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(AlertDotRed))
        }
        Text(trailing, color = TextSecondary, fontSize = 12.sp)
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(18.dp))
    }
}
