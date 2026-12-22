package com.example.platform

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import com.example.ui.theme.PerformanceTier
import com.example.ui.theme.TierPreference

data class HardwareSnapshot(
    val memoryGb: Float,
    val isLowRamDevice: Boolean,
    val isPowerSaveMode: Boolean,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val isOnline: Boolean,
    val isMetered: Boolean,
    val maxRefreshHz: Int,
    val reducedMotion: Boolean,
    val allowedTiers: List<PerformanceTier>,
    val autoRecommendedTier: PerformanceTier
)

/**
 * Hidden Phantom Profiler (Blueprint 2.7, C-01, C-06..C-09):
 * Silently evaluates device capability, Battery Saver state, and network cost.
 * Never exposes "Level 1/2/3" labels and hides Apex Mode if hardware vetoes it.
 */
object PhantomProfiler {
    fun evaluate(context: Context): HardwareSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val memoryGb = (memInfo.totalMem / (1024f * 1024f * 1024f)).coerceAtLeast(1f)
        val isLowRam = am?.isLowRamDevice ?: false

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val powerSave = pm?.isPowerSaveMode ?: false

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, 80) ?: 80
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPercent = if (scale > 0) (level * 100 / scale) else 80
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = cm?.getNetworkCapabilities(activeNetwork)
        val isOnline = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val isMetered = cm?.isActiveNetworkMetered == true ||
            (caps != null && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))

        val maxRefreshHz = runCatching {
            val dm = context.getSystemService(android.hardware.display.DisplayManager::class.java)
            val display: Display? = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            display?.supportedModes?.maxOfOrNull { it.refreshRate.toInt() }
                ?: display?.refreshRate?.toInt()
                ?: 60
        }.getOrDefault(60)

        val reducedMotion = runCatching {
            val scaleVal = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
            scaleVal == 0f
        }.getOrDefault(false)

        val canUseApex = !isLowRam && memoryGb >= 3.2f
        val allowed = if (canUseApex) {
            listOf(PerformanceTier.APEX, PerformanceTier.ADAPTIVE, PerformanceTier.ECO_VAULT)
        } else {
            listOf(PerformanceTier.ADAPTIVE, PerformanceTier.ECO_VAULT)
        }

        val recommended = recommendTier(
            memoryGb = memoryGb,
            isLowRam = isLowRam,
            isPowerSaveMode = powerSave,
            batteryPercent = batteryPercent,
            isCharging = isCharging,
            maxRefreshHz = maxRefreshHz
        )

        return HardwareSnapshot(
            memoryGb = memoryGb,
            isLowRamDevice = isLowRam,
            isPowerSaveMode = powerSave,
            batteryPercent = batteryPercent,
            isCharging = isCharging,
            isOnline = isOnline,
            isMetered = isMetered,
            maxRefreshHz = maxRefreshHz,
            reducedMotion = reducedMotion,
            allowedTiers = allowed,
            autoRecommendedTier = recommended
        )
    }

    /** Pure Auto-mode tier resolver factoring in refresh rate (up to 144Hz), RAM, and battery. */
    fun recommendTier(
        memoryGb: Float,
        isLowRam: Boolean,
        isPowerSaveMode: Boolean,
        batteryPercent: Int,
        isCharging: Boolean,
        maxRefreshHz: Int
    ): PerformanceTier = when {
        isPowerSaveMode || (batteryPercent < 20 && !isCharging) -> PerformanceTier.ECO_VAULT
        isLowRam || memoryGb < 3.2f -> PerformanceTier.ECO_VAULT
        maxRefreshHz >= 90 && memoryGb >= 3.8f -> PerformanceTier.APEX
        memoryGb >= 5.5f -> PerformanceTier.APEX
        else -> PerformanceTier.ADAPTIVE
    }

    /** Hardware veto: manual preference can never exceed what the profiler allows (Blueprint 2.7). */
    fun resolveActiveTier(preference: TierPreference, snapshot: HardwareSnapshot): PerformanceTier {
        val desired = when (preference) {
            TierPreference.AUTO -> snapshot.autoRecommendedTier
            TierPreference.APEX -> PerformanceTier.APEX
            TierPreference.ADAPTIVE -> PerformanceTier.ADAPTIVE
            TierPreference.ECO_VAULT -> PerformanceTier.ECO_VAULT
        }
        return if (desired in snapshot.allowedTiers) desired else PerformanceTier.ADAPTIVE
    }

    fun getAvailableStorageBytes(context: Context): Long {
        return runCatching { context.filesDir.usableSpace }.getOrDefault(0L)
    }

    fun getUsedAppStorageBytes(context: Context): Long {
        return runCatching {
            val dbSize = context.getDatabasePath("nova_vault.db").takeIf { it.exists() }?.length() ?: 0L
            val cacheSize = folderSize(context.cacheDir)
            val filesSize = folderSize(context.filesDir)
            dbSize + cacheSize + filesSize
        }.getOrDefault(0L)
    }

    /** Virtual ceiling bar (Blueprint 3.8): 50 MB -> 200 MB at 45 MB -> 1 GB */
    fun virtualStorageCeilingBytes(usedBytes: Long): Long {
        val mb = usedBytes / (1024.0 * 1024.0)
        return when {
            mb < 45.0 -> 50L * 1024L * 1024L
            mb < 180.0 -> 200L * 1024L * 1024L
            else -> 1024L * 1024L * 1024L
        }
    }

    private fun folderSize(file: java.io.File?): Long {
        if (file == null || !file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { folderSize(it) } ?: 0L
    }
}
