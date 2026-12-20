package com.example.ui.splash

import androidx.compose.runtime.Immutable
import kotlin.math.pow

/**
 * Process-level gate ensuring the cold-start splash portal runs exactly once per
 * fresh process launch and skips instantaneously (0ms) on warm resumes, app
 * switches, orientation changes, and activity recreations.
 */
object SplashColdStartGate {
    @Volatile
    private var hasPlayedInProcess: Boolean = false

    fun shouldShowSplash(hasSavedInstanceState: Boolean): Boolean {
        return !hasPlayedInProcess && !hasSavedInstanceState
    }

    fun markCompleted() {
        hasPlayedInProcess = true
    }

    fun resetForTesting() {
        hasPlayedInProcess = false
    }
}

/**
 * Immutable snapshot produced from the single monotonic splash clock (0f..1f).
 * Every visual layer consumes these normalized values in lockstep—zero timer drift.
 */
@Immutable
data class SplashFrameState(
    val rawProgress: Float,
    val haloProgress: Float,
    val ribbonDrawProgress: Float,
    val energySweepPhase: Float,
    val flareIntensity: Float,
    val wispProgress: Float,
    val dustAlpha: Float,
    val wordmarkAlpha: Float,
    val wordmarkOffsetFactor: Float,
    val wordmarkTrackingFactor: Float,
    val splashScale: Float,
    val splashAlpha: Float,
    val homeScale: Float,
    val isInteractivePassThrough: Boolean,
    val isFinished: Boolean
)

/**
 * Pure Kotlin timeline math mapping the single 1.45s cold-start clock to the
 * 4 choreographed launch stages:
 *   - 0..120ms   (0.000..0.083): Seamless #03041A native-to-Compose core halo bloom
 *   - 120..620ms (0.083..0.428): Stage 1 — Expand & Ignite (lemniscate draw-in)
 *   - 520..1020ms(0.359..0.703): Stage 2 — Glow Sweep & Depth (energy pulse, wisps, flares)
 *   - 780..1160ms(0.538..0.800): Stage 3 — Wordmark Reveal ("NOVA" glides & illuminates)
 *   - 1160..1450ms(0.800..1.000):Stage 4 — Soft-Scale Portal Dissolve into live Home
 */
object SplashTimeline {
    const val COLD_START_DURATION_MS: Int = 1450
    const val SIMPLIFIED_DURATION_MS: Int = 680
    const val SKIP_ACCEL_DURATION_MS: Int = 240
    const val EXIT_STAGE_START: Float = 0.80f
    const val SKIP_ALLOWED_START: Float = 0.14f

    fun sample(rawProgress: Float, isSimplified: Boolean): SplashFrameState {
        val t = rawProgress.coerceIn(0f, 1f)
        return if (isSimplified) sampleSimplified(t) else sampleFull(t)
    }

    private fun sampleFull(t: Float): SplashFrameState {
        // Core ambient radial halo blooms right away from frame zero
        val haloIn = easeOutCubic(segment(t, 0.0f, 0.36f))
        val haloExit = easeInOutCubic(segment(t, EXIT_STAGE_START, 1.0f))
        val haloProgress = (haloIn * (1f - 0.35f * haloExit)).coerceIn(0f, 1f)

        // Stage 1: Expand & Ignite (120ms..620ms, starting gently at 4% so frame 1 is alive)
        val ribbonDraw = easeOutQuint(segment(t, 0.04f, 0.44f))
        val igniteScale = lerp(0.92f, 1.00f, easeOutCubic(segment(t, 0.0f, 0.46f)))

        // Stage 2: Glow Sweep & Depth (520ms..1020ms + graceful continuation through exit)
        val energySweep = segment(t, 0.30f, 1.0f)
        val flareRise = easeOutCubic(segment(t, 0.36f, 0.60f))
        val flareSettle = 1f - 0.28f * easeInOutCubic(segment(t, 0.72f, 1.0f))
        val flareIntensity = (flareRise * flareSettle).coerceIn(0f, 1f)

        // Lagged orbital wisps & floor halo trace out gracefully behind the ribbon
        val wispProgress = easeOutCubic(segment(t, 0.28f, 0.74f))

        // Gentle deterministic starlight dust breathes in without distracting shimmer
        val dustIn = easeOutCubic(segment(t, 0.16f, 0.56f))
        val dustAlpha = (dustIn * (1f - easeInOutCubic(segment(t, EXIT_STAGE_START, 0.96f)))).coerceIn(0f, 1f)

        // Stage 3: Wordmark Reveal (780ms..1160ms)
        val wordmarkEase = easeOutCubic(segment(t, 0.52f, 0.78f))
        val wordmarkOffsetFactor = 1f - wordmarkEase
        val wordmarkTrackingFactor = easeOutCubic(segment(t, 0.52f, 0.84f))

        // Stage 4: Soft-Scale Portal Dissolve (1160ms..1450ms)
        val exitRaw = segment(t, EXIT_STAGE_START, 1.0f)
        val exitEase = easeInOutCubic(exitRaw)
        val portalZoom = lerp(1.00f, 1.12f, easeInCubic(exitRaw))
        val splashScale = igniteScale * portalZoom
        val splashAlpha = (1f - exitEase).coerceIn(0f, 1f)
        val homeScale = lerp(0.97f, 1.00f, easeOutCubic(exitRaw))

        return SplashFrameState(
            rawProgress = t,
            haloProgress = haloProgress,
            ribbonDrawProgress = ribbonDraw,
            energySweepPhase = energySweep,
            flareIntensity = flareIntensity,
            wispProgress = wispProgress,
            dustAlpha = dustAlpha,
            wordmarkAlpha = wordmarkEase,
            wordmarkOffsetFactor = wordmarkOffsetFactor,
            wordmarkTrackingFactor = wordmarkTrackingFactor,
            splashScale = splashScale,
            splashAlpha = splashAlpha,
            homeScale = homeScale,
            isInteractivePassThrough = t >= EXIT_STAGE_START,
            isFinished = t >= 1.0f
        )
    }

    /**
     * Eco-Vault / Reduced Motion calm path: clean single-pass vector draw-in
     * and gentle opacity crossfade with minimal scale and zero orbital dust.
     */
    private fun sampleSimplified(t: Float): SplashFrameState {
        val draw = easeOutCubic(segment(t, 0.0f, 0.55f))
        val wordmark = easeOutCubic(segment(t, 0.30f, 0.66f))
        val exit = easeInOutCubic(segment(t, 0.72f, 1.0f))

        return SplashFrameState(
            rawProgress = t,
            haloProgress = (0.72f * (1f - 0.5f * exit)).coerceIn(0f, 1f),
            ribbonDrawProgress = draw,
            energySweepPhase = 0f,
            flareIntensity = 0f,
            wispProgress = 0f,
            dustAlpha = 0f,
            wordmarkAlpha = wordmark,
            wordmarkOffsetFactor = 0f,
            wordmarkTrackingFactor = 1f,
            splashScale = lerp(1.00f, 1.02f, exit),
            splashAlpha = (1f - exit).coerceIn(0f, 1f),
            homeScale = lerp(0.99f, 1.00f, exit),
            isInteractivePassThrough = t >= 0.72f,
            isFinished = t >= 1.0f
        )
    }

    private fun segment(t: Float, start: Float, end: Float): Float {
        if (end <= start) return if (t >= end) 1f else 0f
        return ((t - start) / (end - start)).coerceIn(0f, 1f)
    }

    private fun lerp(start: Float, end: Float, fraction: Float): Float {
        return start + (end - start) * fraction
    }

    private fun easeOutCubic(x: Float): Float {
        val inv = 1f - x.coerceIn(0f, 1f)
        return 1f - inv * inv * inv
    }

    private fun easeOutQuint(x: Float): Float {
        val inv = 1f - x.coerceIn(0f, 1f)
        return 1f - inv.pow(5)
    }

    private fun easeInCubic(x: Float): Float {
        val c = x.coerceIn(0f, 1f)
        return c * c * c
    }

    private fun easeInOutCubic(x: Float): Float {
        val c = x.coerceIn(0f, 1f)
        return if (c < 0.5f) {
            4f * c * c * c
        } else {
            1f - (-2f * c + 2f).pow(3) / 2f
        }
    }
}
