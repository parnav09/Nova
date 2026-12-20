package com.example.ui.design

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import com.example.ui.theme.PerformanceTier

/**
 * Tier-gated, throttled haptics engine (Blueprint 2.6, C-03, C-04):
 * - Maximum 3 haptic events per second (333 ms cooldown for micro ticks)
 * - Eco-Vault fires only on major actions (Add, Delete, Completed)
 * - Adaptive fires on snap/confirm/major
 * - Apex adds subtle light wheel/carousel ticks
 */
class NovaHaptics(private val context: Context) {
    private var lastTickAtMs: Long = 0L

    fun tick(view: View?, enabled: Boolean, tier: PerformanceTier, isFlicking: Boolean = false) {
        if (!enabled || isFlicking || tier != PerformanceTier.APEX) return
        val now = System.currentTimeMillis()
        if (now - lastTickAtMs < 334L) return // Max 3/sec (C-04)
        lastTickAtMs = now
        view?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun snap(view: View?, enabled: Boolean, tier: PerformanceTier) {
        if (!enabled || tier == PerformanceTier.ECO_VAULT) return
        val now = System.currentTimeMillis()
        if (now - lastTickAtMs < 200L) return
        lastTickAtMs = now
        view?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun confirm(view: View?, enabled: Boolean, @Suppress("UNUSED_PARAMETER") tier: PerformanceTier) {
        if (!enabled) return
        lastTickAtMs = System.currentTimeMillis()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view?.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        } else {
            vibrateOneShot(22L, 120)
        }
    }

    fun thud(view: View?, enabled: Boolean, tier: PerformanceTier) {
        if (!enabled) return
        if (tier == PerformanceTier.ECO_VAULT) {
            confirm(view, true, tier)
            return
        }
        vibrateOneShot(28L, 180)
    }

    @Suppress("DEPRECATION")
    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            } else {
                vibrator.vibrate(durationMs)
            }
        }
    }
}

/**
 * Global Action Mutex (Blueprint 3.1, C-15, D-38):
 * Ignores rapid double-taps within 350 ms so clones and double actions cannot fire.
 */
class ActionMutex(private val cooldownMs: Long = 350L) {
    private var lastActionMs: Long = 0L

    fun tryAcquire(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (nowMs - lastActionMs < cooldownMs) return false
        lastActionMs = nowMs
        return true
    }
}
