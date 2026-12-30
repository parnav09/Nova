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
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.NovaTierConfig
import com.example.ui.theme.PerformanceTier
import kotlin.math.roundToInt

/**
 * Shared dark-luxury motion tokens & transitions for Nova.
 * - Uses GPU-friendly transforms (`IntOffset` / `graphicsLayer`) + alpha only (zero per-frame blurs).
 * - Zero overshoot / cartoony bounce (critically damped springs).
 * - Respects system `ANIMATOR_DURATION_SCALE == 0f` and `Eco-Vault` mode via crisp 120ms fade fallback.
 */
object NovaMotion {
    const val TAB_SLIDE_FRACTION: Float = 0.18f
    const val TAB_EXIT_SLIDE_FRACTION: Float = 0.12f
    const val TAB_ENTER_MS: Int = 240
    const val TAB_EXIT_MS: Int = 180
    const val SHEET_ENTER_MS: Int = 240
    const val SHEET_EXIT_MS: Int = 180
    const val REDUCED_FADE_MS: Int = 120

    val EmphasizedEaseOut: CubicBezierEasing = CubicBezierEasing(0.20f, 0.0f, 0.0f, 1.0f)

    fun <T> pillSpring(reducedMotion: Boolean = false): SpringSpec<T> =
        if (reducedMotion) {
            spring(stiffness = Spring.StiffnessHigh, dampingRatio = Spring.DampingRatioNoBouncy)
        } else {
            spring(stiffness = 500f, dampingRatio = 0.92f)
        }

    fun floatEnterSpec(reducedMotion: Boolean): TweenSpec<Float> =
        tween(
            durationMillis = if (reducedMotion) REDUCED_FADE_MS else TAB_ENTER_MS,
            easing = EmphasizedEaseOut
        )

    fun floatExitSpec(reducedMotion: Boolean): TweenSpec<Float> =
        tween(
            durationMillis = if (reducedMotion) REDUCED_FADE_MS else TAB_EXIT_MS,
            easing = EmphasizedEaseOut
        )

    fun offsetEnterSpec(): TweenSpec<IntOffset> =
        tween(durationMillis = TAB_ENTER_MS, easing = EmphasizedEaseOut)

    fun offsetExitSpec(): TweenSpec<IntOffset> =
        tween(durationMillis = TAB_EXIT_MS, easing = EmphasizedEaseOut)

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

    /** Directional 18% horizontal slide + subtle fade (`direction >= 0` enters from right). */
    fun tabSlideTransition(
        direction: Int,
        reducedMotion: Boolean
    ): ContentTransform {
        if (reducedMotion) {
            return fadeIn(floatEnterSpec(true)) togetherWith fadeOut(floatExitSpec(true))
        }
        val sign = if (direction >= 0) 1 else -1
        val enter = fadeIn(floatEnterSpec(false)) +
            slideInHorizontally(animationSpec = offsetEnterSpec()) { fullWidth ->
                (sign * fullWidth * TAB_SLIDE_FRACTION).roundToInt()
            }
        val exit = fadeOut(floatExitSpec(false)) +
            slideOutHorizontally(animationSpec = offsetExitSpec()) { fullWidth ->
                (-sign * fullWidth * TAB_EXIT_SLIDE_FRACTION).roundToInt()
            }
        return enter togetherWith exit
    }

    /** Crisp vertical sheet enter/exit (`240ms` / `180ms` or `120ms` fade under reduced motion). */
    fun sheetSlideEnter(reducedMotion: Boolean): EnterTransition =
        if (reducedMotion) {
            fadeIn(tween(REDUCED_FADE_MS, easing = EmphasizedEaseOut))
        } else {
            slideInVertically(
                animationSpec = tween(SHEET_ENTER_MS, easing = EmphasizedEaseOut),
                initialOffsetY = { fullHeight -> (fullHeight * 0.22f).roundToInt() }
            ) + fadeIn(tween(SHEET_ENTER_MS, easing = EmphasizedEaseOut))
        }

    fun sheetSlideExit(reducedMotion: Boolean): ExitTransition =
        if (reducedMotion) {
            fadeOut(tween(REDUCED_FADE_MS, easing = EmphasizedEaseOut))
        } else {
            slideOutVertically(
                animationSpec = tween(SHEET_EXIT_MS, easing = EmphasizedEaseOut),
                targetOffsetY = { fullHeight -> (fullHeight * 0.18f).roundToInt() }
            ) + fadeOut(tween(SHEET_EXIT_MS, easing = EmphasizedEaseOut))
        }

    /** Subtle scale + fade overlay open/close for DetailsScreen & read-only preview. */
    fun detailOverlayTransition(
        opening: Boolean,
        reducedMotion: Boolean,
        direction: Int = 1
    ): ContentTransform {
        if (reducedMotion) {
            return fadeIn(tween(REDUCED_FADE_MS, easing = EmphasizedEaseOut)) togetherWith
                fadeOut(tween(REDUCED_FADE_MS, easing = EmphasizedEaseOut))
        }
        return when {
            opening ->
                (fadeIn(tween(SHEET_ENTER_MS, easing = EmphasizedEaseOut)) +
                    slideInHorizontally(tween(SHEET_ENTER_MS, easing = EmphasizedEaseOut)) { full ->
                        (full * 0.10f).roundToInt()
                    } +
                    scaleIn(initialScale = 0.985f, animationSpec = tween(SHEET_ENTER_MS, easing = EmphasizedEaseOut))) togetherWith
                    fadeOut(tween(140, easing = EmphasizedEaseOut))
            else ->
                tabSlideTransition(direction = direction, reducedMotion = false)
        }
    }

    fun detailCloseTransition(reducedMotion: Boolean): ContentTransform =
        if (reducedMotion) {
            fadeIn(tween(REDUCED_FADE_MS, easing = EmphasizedEaseOut)) togetherWith
                fadeOut(tween(REDUCED_FADE_MS, easing = EmphasizedEaseOut))
        } else {
            fadeIn(tween(140, easing = EmphasizedEaseOut)) togetherWith
                (fadeOut(tween(SHEET_EXIT_MS, easing = EmphasizedEaseOut)) +
                    slideOutHorizontally(tween(SHEET_EXIT_MS, easing = EmphasizedEaseOut)) { full ->
                        (full * 0.10f).roundToInt()
                    } +
                    scaleOut(targetScale = 0.985f, animationSpec = tween(SHEET_EXIT_MS, easing = EmphasizedEaseOut)))
        }

    /** Smooth vertical scroll duration for Jump Bar / Last Page transitions. */
    fun jumpScrollSpec(reducedMotion: Boolean): TweenSpec<Float> =
        tween(
            durationMillis = if (reducedMotion) REDUCED_FADE_MS else 260,
            easing = EmphasizedEaseOut
        )
}

@Composable
fun rememberNovaReducedMotion(): Boolean {
    val context = LocalContext.current
    val tier = LocalNovaTier.current
    return remember(context, tier.activeTier, tier.allowTabSlide) {
        NovaMotion.isReducedMotion(context, tier)
    }
}
