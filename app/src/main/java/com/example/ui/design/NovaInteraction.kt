package com.example.ui.design

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.ui.theme.PerformanceTier

/**
 * Reusable, fail-silent native Android haptic feedback engine:
 * - Presets:
 *   * tick()      — ultra-light, crisp tap (numpad keys, scroll wheel steps, +1/-1 buttons)
 *   * selection() — smooth selection detent (tab switches, toggles, chips, wheel snaps)
 *   * success()   — subtle double/medium pulse (confirm/save episode count, add to Vault)
 *   * warning()   — light alert tap (delete/reset/discard actions)
 * - Throttles micro ticks/selections (~35 ms) so rapid scrolling never lags or over-vibrates.
 * - Every native call is wrapped in runCatching so unsupported devices fail silently.
 */
class NovaHaptics(
    private val context: Context? = null,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private var hasFiredMicro: Boolean = false
    private var lastMicroAtMs: Long = 0L

    /** Ultra-light, crisp tap for numpad keys, wheel steps, and quick + increments. */
    fun tick(
        view: View?,
        enabled: Boolean,
        @Suppress("UNUSED_PARAMETER") tier: PerformanceTier = PerformanceTier.APEX,
        isFlicking: Boolean = false
    ) {
        if (!enabled || isFlicking) return
        if (!tryConsumeMicroSlot(TICK_COOLDOWN_MS)) return
        performViewHaptic(view, HapticFeedbackConstants.CLOCK_TICK) {
            vibrateOneShot(10L, 48)
        }
    }

    /** Slightly softer, gentler tap tuned specifically for decrement (-1 / -) controls. */
    fun decrementTick(
        view: View?,
        enabled: Boolean,
        @Suppress("UNUSED_PARAMETER") tier: PerformanceTier = PerformanceTier.APEX
    ) {
        if (!enabled) return
        if (!tryConsumeMicroSlot(TICK_COOLDOWN_MS)) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            HapticFeedbackConstants.TEXT_HANDLE_MOVE
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        performViewHaptic(view, constant) {
            vibrateOneShot(8L, 30)
        }
    }

    /** Smooth selection detent for switching tabs, toggles, chips, status tracks, and wheel snaps. */
    fun selection(
        view: View?,
        enabled: Boolean,
        @Suppress("UNUSED_PARAMETER") tier: PerformanceTier = PerformanceTier.APEX
    ) {
        if (!enabled) return
        if (!tryConsumeMicroSlot(SELECTION_COOLDOWN_MS)) return
        val constant = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> HapticFeedbackConstants.SEGMENT_TICK
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 -> HapticFeedbackConstants.TEXT_HANDLE_MOVE
            else -> HapticFeedbackConstants.VIRTUAL_KEY
        }
        performViewHaptic(view, constant) {
            vibrateOneShot(14L, 64)
        }
    }

    /** Subtle double/medium pulse for confirming/saving an episode count or adding to Vault. */
    fun success(
        view: View?,
        enabled: Boolean,
        @Suppress("UNUSED_PARAMETER") tier: PerformanceTier = PerformanceTier.APEX
    ) {
        if (!enabled) return
        markMicroTimestamp()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && view != null) {
            val handled = runCatching { view.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }.getOrDefault(false)
            if (handled) return
        }
        vibrateSuccessPulse()
    }

    /** Light alert tap for delete, reset, clear, or discard actions. */
    fun warning(
        view: View?,
        enabled: Boolean,
        @Suppress("UNUSED_PARAMETER") tier: PerformanceTier = PerformanceTier.APEX
    ) {
        if (!enabled) return
        markMicroTimestamp()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && view != null) {
            val handled = runCatching { view.performHapticFeedback(HapticFeedbackConstants.REJECT) }.getOrDefault(false)
            if (handled) return
        }
        vibrateOneShot(24L, 140)
    }

    // Backwards-compatible aliases used across existing NOVA screens
    fun snap(view: View?, enabled: Boolean, tier: PerformanceTier = PerformanceTier.APEX) {
        selection(view, enabled, tier)
    }

    fun confirm(view: View?, enabled: Boolean, tier: PerformanceTier = PerformanceTier.APEX) {
        success(view, enabled, tier)
    }

    /** Subtle medium tap for long-press quick-entry popup trigger. */
    fun thud(
        view: View?,
        enabled: Boolean,
        @Suppress("UNUSED_PARAMETER") tier: PerformanceTier = PerformanceTier.APEX
    ) {
        if (!enabled) return
        markMicroTimestamp()
        performViewHaptic(view, HapticFeedbackConstants.LONG_PRESS) {
            vibrateOneShot(26L, 160)
        }
    }

    /** Exposed for unit testing throttle window behavior without hardware dependencies. */
    internal fun tryConsumeMicroSlot(cooldownMs: Long): Boolean {
        val now = clockMs()
        if (hasFiredMicro && now - lastMicroAtMs < cooldownMs) return false
        hasFiredMicro = true
        lastMicroAtMs = now
        return true
    }

    private fun markMicroTimestamp() {
        hasFiredMicro = true
        lastMicroAtMs = clockMs()
    }

    private fun performViewHaptic(view: View?, constant: Int, fallback: () -> Unit) {
        runCatching {
            val handled = view?.performHapticFeedback(constant) ?: false
            if (!handled && context != null) {
                fallback()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveVibrator(): Vibrator? {
        val ctx = context ?: return null
        return runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator
            } else {
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.takeIf { it.hasVibrator() }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun vibrateSuccessPulse() {
        runCatching {
            val vibrator = resolveVibrator() ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createWaveform(
                        longArrayOf(0L, 16L, 48L, 22L),
                        intArrayOf(0, 96, 0, 148),
                        -1
                    )
                )
            } else {
                vibrator.vibrate(longArrayOf(0L, 16L, 48L, 22L), -1)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        runCatching {
            val vibrator = resolveVibrator() ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            } else {
                vibrator.vibrate(durationMs)
            }
        }
    }

    companion object {
        const val TICK_COOLDOWN_MS = 40L
        const val SELECTION_COOLDOWN_MS = 40L
    }
}

@Composable
fun rememberNovaHaptics(): NovaHaptics {
    val context = LocalContext.current
    return remember(context) { NovaHaptics(context) }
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
