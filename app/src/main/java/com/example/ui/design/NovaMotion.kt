package com.example.ui.design

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.NovaTierConfig
import com.example.ui.theme.PerformanceTier
import kotlin.math.roundToInt

/**
 * Mode-aware dark-luxury motion tokens & hitbox-safe transitions for Nova.
 * - Distinct 3-tier motion behavior honoring `APEX`, `ADAPTIVE`, and `ECO_VAULT` (plus system reduced motion).
 * - Uses layout-bound `slideInHorizontally` / `slideOutHorizontally` inside clipped containers so
 *   interactive hitboxes remain locked to visible element positions (avoiding unclipped `graphicsLayer` drift).
 * - Zero overshoot / cartoony bounce (critically damped curves).
 */
@Immutable
data class NovaMotionProfile(
    val tier: PerformanceTier,
    val reducedMotion: Boolean,
    val enterMs: Int,
    val exitMs: Int,
    val sheetEnterMs: Int,
    val sheetExitMs: Int,
    val slideEnterFraction: Float,
    val slideExitFraction: Float,
    val enableScale: Boolean,
    val enableSlide: Boolean
)

object NovaMotion {
    const val TAB_SLIDE_FRACTION: Float = 0.18f
    const val TAB_EXIT_SLIDE_FRACTION: Float = 0.12f
    const val TAB_ENTER_MS: Int = 260
    const val TAB_EXIT_MS: Int = 190
    const val ADAPTIVE_ENTER_MS: Int = 195
    const val ADAPTIVE_EXIT_MS: Int = 145
    const val SHEET_ENTER_MS: Int = 260
    const val SHEET_EXIT_MS: Int = 190
    const val REDUCED_FADE_MS: Int = 120

    val EmphasizedEaseOut: CubicBezierEasing = CubicBezierEasing(0.18f, 0.0f, 0.0f, 1.0f)
    val BalancedEaseOut: CubicBezierEasing = CubicBezierEasing(0.25f, 0.0f, 0.15f, 1.0f)

    fun profileFor(tierConfig: NovaTierConfig, systemReduced: Boolean = false): NovaMotionProfile {
        val effective = if (systemReduced || tierConfig.reducedMotion || !tierConfig.allowTabSlide) {
            PerformanceTier.ECO_VAULT
        } else {
            tierConfig.activeTier
        }
        return when (effective) {
            PerformanceTier.APEX -> NovaMotionProfile(
                tier = PerformanceTier.APEX,
                reducedMotion = false,
                enterMs = TAB_ENTER_MS,
                exitMs = TAB_EXIT_MS,
                sheetEnterMs = SHEET_ENTER_MS,
                sheetExitMs = SHEET_EXIT_MS,
                slideEnterFraction = 0.18f,
                slideExitFraction = 0.12f,
                enableScale = true,
                enableSlide = true
            )
            PerformanceTier.ADAPTIVE -> NovaMotionProfile(
                tier = PerformanceTier.ADAPTIVE,
                reducedMotion = false,
                enterMs = ADAPTIVE_ENTER_MS,
                exitMs = ADAPTIVE_EXIT_MS,
                sheetEnterMs = 200,
                sheetExitMs = 150,
                slideEnterFraction = 0.10f,
                slideExitFraction = 0.06f,
                enableScale = false,
                enableSlide = true
            )
            PerformanceTier.ECO_VAULT -> NovaMotionProfile(
                tier = PerformanceTier.ECO_VAULT,
                reducedMotion = true,
                enterMs = REDUCED_FADE_MS,
                exitMs = REDUCED_FADE_MS,
                sheetEnterMs = REDUCED_FADE_MS,
                sheetExitMs = REDUCED_FADE_MS,
                slideEnterFraction = 0f,
                slideExitFraction = 0f,
                enableScale = false,
                enableSlide = false
            )
        }
    }

    fun <T> pillSpring(reducedMotion: Boolean = false): SpringSpec<T> =
        if (reducedMotion) {
            spring(stiffness = Spring.StiffnessHigh, dampingRatio = Spring.DampingRatioNoBouncy)
        } else {
            spring(stiffness = 500f, dampingRatio = 0.92f)
        }

    fun floatEnterSpec(reducedMotion: Boolean, durationMs: Int = if (reducedMotion) REDUCED_FADE_MS else TAB_ENTER_MS): TweenSpec<Float> =
        tween(
            durationMillis = durationMs,
            easing = EmphasizedEaseOut
        )

    fun floatExitSpec(reducedMotion: Boolean, durationMs: Int = if (reducedMotion) REDUCED_FADE_MS else TAB_EXIT_MS): TweenSpec<Float> =
        tween(
            durationMillis = durationMs,
            easing = EmphasizedEaseOut
        )

    fun offsetEnterSpec(durationMs: Int = TAB_ENTER_MS): TweenSpec<IntOffset> =
        tween(durationMillis = durationMs, easing = EmphasizedEaseOut)

    fun offsetExitSpec(durationMs: Int = TAB_EXIT_MS): TweenSpec<IntOffset> =
        tween(durationMillis = durationMs, easing = EmphasizedEaseOut)

    fun isSystemReducedMotion(context: Context): Boolean = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }.getOrDefault(false)

    fun isReducedMotion(context: Context, tierConfig: NovaTierConfig): Boolean =
        tierConfig.activeTier == PerformanceTier.ECO_VAULT ||
            !tierConfig.allowTabSlide ||
            isSystemReducedMotion(context)

    /**
     * Directional slide + subtle fade honoring exact 3-tier `NovaMotionProfile`.
     * Always wrap `AnimatedContent` with `Modifier.clipToBounds()` so exiting and entering
     * layout bounds stay locked to rendered bounds (hitbox-safe transitions).
     */
    fun tabSlideTransition(
        direction: Int,
        profile: NovaMotionProfile
    ): ContentTransform {
        if (!profile.enableSlide || profile.reducedMotion) {
            return fadeIn(floatEnterSpec(true, profile.enterMs)) togetherWith
                fadeOut(floatExitSpec(true, profile.exitMs))
        }
        val easing = if (profile.tier == PerformanceTier.APEX) EmphasizedEaseOut else BalancedEaseOut
        val sign = if (direction >= 0) 1 else -1
        val enter = fadeIn(tween(profile.enterMs, easing = easing)) +
            slideInHorizontally(animationSpec = tween(profile.enterMs, easing = easing)) { fullWidth ->
                (sign * fullWidth * profile.slideEnterFraction).roundToInt()
            }
        val exit = fadeOut(tween(profile.exitMs, easing = easing)) +
            slideOutHorizontally(animationSpec = tween(profile.exitMs, easing = easing)) { fullWidth ->
                (-sign * fullWidth * profile.slideExitFraction).roundToInt()
            }
        return enter togetherWith exit
    }

    /** Backwards-compatible overload delegating to profile timing. */
    fun tabSlideTransition(
        direction: Int,
        reducedMotion: Boolean
    ): ContentTransform {
        val profile = if (reducedMotion) {
            profileFor(NovaTierConfig(activeTier = PerformanceTier.ECO_VAULT, reducedMotion = true))
        } else {
            profileFor(NovaTierConfig(activeTier = PerformanceTier.APEX))
        }
        return tabSlideTransition(direction, profile)
    }

    /** Crisp vertical sheet enter/exit aligned with `NovaMotionProfile`. */
    fun sheetSlideEnter(profile: NovaMotionProfile): EnterTransition =
        if (!profile.enableSlide || profile.reducedMotion) {
            fadeIn(tween(profile.sheetEnterMs, easing = EmphasizedEaseOut))
        } else {
            val fraction = if (profile.tier == PerformanceTier.APEX) 0.20f else 0.12f
            val easing = if (profile.tier == PerformanceTier.APEX) EmphasizedEaseOut else BalancedEaseOut
            slideInVertically(
                animationSpec = tween(profile.sheetEnterMs, easing = easing),
                initialOffsetY = { fullHeight -> (fullHeight * fraction).roundToInt() }
            ) + fadeIn(tween(profile.sheetEnterMs, easing = easing))
        }

    fun sheetSlideExit(profile: NovaMotionProfile): ExitTransition =
        if (!profile.enableSlide || profile.reducedMotion) {
            fadeOut(tween(profile.sheetExitMs, easing = EmphasizedEaseOut))
        } else {
            val fraction = if (profile.tier == PerformanceTier.APEX) 0.16f else 0.09f
            val easing = if (profile.tier == PerformanceTier.APEX) EmphasizedEaseOut else BalancedEaseOut
            slideOutVertically(
                animationSpec = tween(profile.sheetExitMs, easing = easing),
                targetOffsetY = { fullHeight -> (fullHeight * fraction).roundToInt() }
            ) + fadeOut(tween(profile.sheetExitMs, easing = easing))
        }

    fun sheetSlideEnter(reducedMotion: Boolean): EnterTransition =
        sheetSlideEnter(
            profileFor(
                NovaTierConfig(
                    activeTier = if (reducedMotion) PerformanceTier.ECO_VAULT else PerformanceTier.APEX,
                    reducedMotion = reducedMotion
                )
            )
        )

    fun sheetSlideExit(reducedMotion: Boolean): ExitTransition =
        sheetSlideExit(
            profileFor(
                NovaTierConfig(
                    activeTier = if (reducedMotion) PerformanceTier.ECO_VAULT else PerformanceTier.APEX,
                    reducedMotion = reducedMotion
                )
            )
        )

    /** Subtle scale + slide overlay open/close for DetailsScreen & read-only preview. */
    fun detailOverlayTransition(
        opening: Boolean,
        profile: NovaMotionProfile,
        direction: Int = 1
    ): ContentTransform {
        if (!profile.enableSlide || profile.reducedMotion) {
            return fadeIn(tween(profile.enterMs, easing = EmphasizedEaseOut)) togetherWith
                fadeOut(tween(profile.exitMs, easing = EmphasizedEaseOut))
        }
        return when {
            opening -> {
                val baseEnter = fadeIn(tween(profile.sheetEnterMs, easing = EmphasizedEaseOut)) +
                    slideInHorizontally(tween(profile.sheetEnterMs, easing = EmphasizedEaseOut)) { full ->
                        (full * (if (profile.tier == PerformanceTier.APEX) 0.10f else 0.06f)).roundToInt()
                    }
                val enter = if (profile.enableScale) {
                    baseEnter + scaleIn(
                        initialScale = 0.985f,
                        animationSpec = tween(profile.sheetEnterMs, easing = EmphasizedEaseOut)
                    )
                } else {
                    baseEnter
                }
                enter togetherWith fadeOut(tween(130, easing = EmphasizedEaseOut))
            }
            else -> tabSlideTransition(direction = direction, profile = profile)
        }
    }

    fun detailOverlayTransition(
        opening: Boolean,
        reducedMotion: Boolean,
        direction: Int = 1
    ): ContentTransform = detailOverlayTransition(
        opening = opening,
        profile = profileFor(
            NovaTierConfig(
                activeTier = if (reducedMotion) PerformanceTier.ECO_VAULT else PerformanceTier.APEX,
                reducedMotion = reducedMotion
            )
        ),
        direction = direction
    )

    fun detailCloseTransition(reducedMotion: Boolean): ContentTransform =
        if (reducedMotion) {
            fadeIn(tween(REDUCED_FADE_MS, easing = EmphasizedEaseOut)) togetherWith
                fadeOut(tween(REDUCED_FADE_MS, easing = EmphasizedEaseOut))
        } else {
            fadeIn(tween(130, easing = EmphasizedEaseOut)) togetherWith
                (fadeOut(tween(SHEET_EXIT_MS, easing = EmphasizedEaseOut)) +
                    slideOutHorizontally(tween(SHEET_EXIT_MS, easing = EmphasizedEaseOut)) { full ->
                        (full * 0.10f).roundToInt()
                    } +
                    scaleOut(targetScale = 0.985f, animationSpec = tween(SHEET_EXIT_MS, easing = EmphasizedEaseOut)))
        }

    fun jumpScrollSpec(reducedMotion: Boolean): TweenSpec<Float> =
        tween(
            durationMillis = if (reducedMotion) REDUCED_FADE_MS else 260,
            easing = EmphasizedEaseOut
        )
}

@Composable
fun rememberNovaMotionProfile(): NovaMotionProfile {
    val context = LocalContext.current
    val tier = LocalNovaTier.current
    return remember(context, tier.activeTier, tier.allowTabSlide, tier.reducedMotion) {
        NovaMotion.profileFor(tier, NovaMotion.isSystemReducedMotion(context))
    }
}

@Composable
fun rememberNovaReducedMotion(): Boolean = rememberNovaMotionProfile().reducedMotion
