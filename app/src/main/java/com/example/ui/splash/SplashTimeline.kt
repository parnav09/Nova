package com.example.ui.splash

import androidx.compose.runtime.Immutable
import kotlin.math.pow
import kotlin.math.sin

/**
 * Process-level gate ensuring the cold-start launch portal runs exactly once per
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
 * Every visual layer reads these normalized GPU-ready values in lockstep—zero timer drift.
 */
@Immutable
data class SplashFrameState(
    val rawProgress: Float,
    val backdropAlpha: Float,
    val haloAlpha: Float,
    val haloScale: Float,
    val logoAlpha: Float,
    val logoScale: Float,
    val sweepProgress: Float,
    val sweepAlpha: Float,
    val homeScale: Float,
    val isInteractivePassThrough: Boolean,
    val isFinished: Boolean
)

/**
 * Pure Kotlin choreography math mapping the ultra-fast 0.8s cold-start clock
 * to 3 continuous stages built around the real NOVA logo artwork:
 *   - 0..260ms   (0.000..0.325): Stage 1 — Living Emergence (navy-violet halo blooms, real logo settles 0.94 -> 1.00)
 *   - 140..620ms (0.175..0.775): Stage 2 — Cinematic Glass Light Sweep (soft feathered diagonal sheen glides across ribbon)
 *   - 560..800ms (0.700..1.000): Stage 3 — Silky Portal Dissolve (logo lifts 1.00 -> 1.055, Home settles 0.985 -> 1.00)
 */
object SplashTimeline {
    const val COLD_START_DURATION_MS: Int = 800
    const val SIMPLIFIED_DURATION_MS: Int = 480
    const val EXIT_STAGE_START: Float = 0.70f

    fun sample(rawProgress: Float, isSimplified: Boolean): SplashFrameState {
        val t = rawProgress.coerceIn(0f, 1f)
        return if (isSimplified) sampleSimplified(t) else sampleFull(t)
    }

    private fun sampleFull(t: Float): SplashFrameState {
        // Stage 1: Real logo emerges smoothly out of the icon-matched #010028 canvas
        val logoIn = easeOutCubic(segment(t, 0.0f, 0.28f))
        val emergeScale = lerp(0.94f, 1.00f, easeOutQuint(segment(t, 0.0f, 0.44f)))

        // Ambient navy-violet halo breathes gently behind the glass infinity ribbon
        val haloIn = easeOutCubic(segment(t, 0.0f, 0.34f))
        val haloPulse = 0.94f + 0.06f * sin(segment(t, 0.12f, 0.76f) * Math.PI).toFloat()
        val haloScale = lerp(0.90f, 1.04f, easeOutCubic(segment(t, 0.0f, 0.78f))) * haloPulse

        // Stage 2: Soft diagonal glass reflection sweeps across the ribbon (140ms..620ms)
        val sweepProgress = easeInOutCubic(segment(t, 0.175f, 0.775f))
        val sweepWindow = sin(segment(t, 0.175f, 0.775f) * Math.PI).toFloat().coerceIn(0f, 1f)
        val sweepAlpha = sweepWindow * 0.28f

        // Stage 3: Silky Portal Dissolve (560ms..800ms)
        val exitRaw = segment(t, EXIT_STAGE_START, 1.0f)
        val exitEase = easeInOutCubic(exitRaw)
        val portalZoom = lerp(1.00f, 1.055f, easeInCubic(exitRaw))
        val logoAlpha = (logoIn * (1f - exitEase)).coerceIn(0f, 1f)
        val backdropAlpha = (1f - exitEase).coerceIn(0f, 1f)
        val haloAlpha = (haloIn * haloPulse * (1f - exitEase)).coerceIn(0f, 1f)
        val homeScale = lerp(0.985f, 1.00f, easeOutCubic(exitRaw))

        return SplashFrameState(
            rawProgress = t,
            backdropAlpha = backdropAlpha,
            haloAlpha = haloAlpha,
            haloScale = haloScale,
            logoAlpha = logoAlpha,
            logoScale = emergeScale * portalZoom,
            sweepProgress = sweepProgress,
            sweepAlpha = sweepAlpha,
            homeScale = homeScale,
            isInteractivePassThrough = t >= EXIT_STAGE_START,
            isFinished = t >= 1.0f
        )
    }

    /**
     * Eco-Vault / Reduced Motion calm path (480ms): crisp opacity reveal and
     * dissolve with minimal scale and zero moving light sweep.
     */
    private fun sampleSimplified(t: Float): SplashFrameState {
        val enter = easeOutCubic(segment(t, 0.0f, 0.34f))
        val exitRaw = segment(t, 0.64f, 1.0f)
        val exit = easeInOutCubic(exitRaw)

        return SplashFrameState(
            rawProgress = t,
            backdropAlpha = (1f - exit).coerceIn(0f, 1f),
            haloAlpha = (0.58f * enter * (1f - exit)).coerceIn(0f, 1f),
            haloScale = 1.0f,
            logoAlpha = (enter * (1f - exit)).coerceIn(0f, 1f),
            logoScale = lerp(0.99f, 1.02f, exit),
            sweepProgress = 0f,
            sweepAlpha = 0f,
            homeScale = lerp(0.994f, 1.00f, exit),
            isInteractivePassThrough = t >= 0.64f,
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
