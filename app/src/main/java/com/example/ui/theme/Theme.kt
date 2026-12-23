package com.example.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

// Blueprint 2.6 & 2.7 Performance Tiers (Plain user-facing names, never Level 1/2/3)
enum class PerformanceTier(val displayName: String, val tagline: String) {
    APEX("Apex Mode", "Maximum visual quality & spring motion"),
    ADAPTIVE("Adaptive Mode", "Sharp imagery & balanced battery use"),
    ECO_VAULT("Eco-Vault", "Matte OLED minimalism & maximum savings")
}

enum class TierPreference(val key: String, val displayName: String) {
    AUTO("auto", "Auto"),
    APEX("apex", "Apex Mode"),
    ADAPTIVE("adaptive", "Adaptive Mode"),
    ECO_VAULT("eco", "Eco-Vault");

    companion object {
        fun fromKey(key: String?): TierPreference =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: AUTO
    }
}

enum class ToastSpeed(
    val key: String,
    val displayName: String,
    val baseMs: Long,
    val perWordMs: Long
) {
    RELAXED("relaxed", "Relaxed", 5000L, 800L),
    NORMAL("normal", "Normal", 4000L, 500L),
    FAST("fast", "Fast", 2000L, 200L);

    fun durationFor(message: String): Long {
        val words = message.trim().split(WHITESPACE_REGEX).count { it.isNotBlank() }.coerceAtLeast(1)
        return baseMs + words * perWordMs
    }

    companion object {
        private val WHITESPACE_REGEX = Regex("\\s+")
        fun fromKey(key: String?): ToastSpeed =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: NORMAL
    }
}

@Immutable
data class NovaTierConfig(
    val activeTier: PerformanceTier = PerformanceTier.ADAPTIVE,
    val reducedMotion: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val isMeteredOrSlow: Boolean = false,
    val hasActiveOverlay: Boolean = false,
    val maxRefreshHz: Int = 60
) {
    val effectiveMotionTier: PerformanceTier
        get() = if (reducedMotion) PerformanceTier.ECO_VAULT else activeTier

    val allowLiveGlass: Boolean
        get() = activeTier == PerformanceTier.APEX && !hasActiveOverlay

    /** Root GPU modal blur strictly limited to Apex Mode to keep Adaptive & Eco-Vault silky cool. */
    val allowModalBackdropBlur: Boolean
        get() = activeTier == PerformanceTier.APEX && !reducedMotion

    val allowAuroraGlow: Boolean
        get() = activeTier != PerformanceTier.ECO_VAULT && !reducedMotion

    val allowParallax: Boolean
        get() = effectiveMotionTier == PerformanceTier.APEX

    val allowTabSlide: Boolean
        get() = effectiveMotionTier != PerformanceTier.ECO_VAULT

    val allowIdleBackfill: Boolean
        get() = activeTier != PerformanceTier.ECO_VAULT && !isMeteredOrSlow

    val allowPrefetch: Boolean
        get() = activeTier == PerformanceTier.APEX && !isMeteredOrSlow

    val trimMemoryOnTabSwitch: Boolean
        get() = activeTier == PerformanceTier.ECO_VAULT

    val posterCrossfadeMs: Int
        get() = when (effectiveMotionTier) {
            PerformanceTier.APEX -> 140
            PerformanceTier.ADAPTIVE -> 90
            PerformanceTier.ECO_VAULT -> 0
        }

    val posterCardWidth: Int
        get() = when {
            isMeteredOrSlow && activeTier == PerformanceTier.ECO_VAULT -> 342
            isMeteredOrSlow -> 500
            activeTier == PerformanceTier.APEX -> 780
            activeTier == PerformanceTier.ADAPTIVE -> 500
            else -> 342
        }

    val posterDetailWidth: Int
        get() = when {
            isMeteredOrSlow -> 500
            activeTier == PerformanceTier.APEX -> 1280
            activeTier == PerformanceTier.ADAPTIVE -> 780
            else -> 500
        }

    fun <T> motionSpec(): FiniteAnimationSpec<T> = when (effectiveMotionTier) {
        PerformanceTier.APEX -> spring(
            dampingRatio = 0.80f,
            stiffness = 460f
        )
        PerformanceTier.ADAPTIVE -> spring(
            dampingRatio = 0.88f,
            stiffness = 360f
        )
        PerformanceTier.ECO_VAULT -> tween(
            durationMillis = 160,
            easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
        )
    }

    fun <T> sheetSpringSpec(): FiniteAnimationSpec<T> = when (effectiveMotionTier) {
        PerformanceTier.APEX -> spring(
            dampingRatio = 0.86f,
            stiffness = 400f
        )
        PerformanceTier.ADAPTIVE -> spring(
            dampingRatio = 0.92f,
            stiffness = 320f
        )
        PerformanceTier.ECO_VAULT -> tween(
            durationMillis = 170,
            easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
        )
    }

    fun pressSpringSpec(): FiniteAnimationSpec<Float> = when (effectiveMotionTier) {
        PerformanceTier.APEX -> spring(
            dampingRatio = 0.65f,
            stiffness = 750f
        )
        PerformanceTier.ADAPTIVE -> spring(
            dampingRatio = 0.82f,
            stiffness = 600f
        )
        PerformanceTier.ECO_VAULT -> tween(
            durationMillis = 90,
            easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
        )
    }

    val morphDurationMs: Int
        get() = when (effectiveMotionTier) {
            PerformanceTier.APEX -> 260
            PerformanceTier.ADAPTIVE -> 220
            PerformanceTier.ECO_VAULT -> 150
        }

    val heroTransitionMs: Int
        get() = when (effectiveMotionTier) {
            PerformanceTier.APEX -> 280
            PerformanceTier.ADAPTIVE -> 220
            PerformanceTier.ECO_VAULT -> 140
        }
}

val LocalNovaTier = staticCompositionLocalOf { NovaTierConfig() }

// Blueprint 2.4 Radii: cards 16, hero 24, sheets 28 top, pills full
val NovaShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
)

private val NovaDarkColorScheme = darkColorScheme(
    primary = FrostCyan,
    onPrimary = VoidBlack,
    primaryContainer = OnyxRaised,
    onPrimaryContainer = FrostCyan,
    secondary = LogoViolet,
    onSecondary = PureWhite,
    tertiary = CompletedMint,
    onTertiary = VoidBlack,
    background = VoidBlack,
    onBackground = TextPrimary,
    surface = Onyx,
    onSurface = TextPrimary,
    surfaceVariant = OnyxRaised,
    onSurfaceVariant = TextSecondary,
    outline = GlassBorder,
    outlineVariant = EcoBorder,
    error = DroppedSoftRed,
    onError = VoidBlack
)

@Composable
fun NovaTheme(
    tierConfig: NovaTierConfig = NovaTierConfig(),
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalNovaTier provides tierConfig) {
        MaterialTheme(
            colorScheme = NovaDarkColorScheme,
            typography = NovaTypography,
            shapes = NovaShapes,
            content = content
        )
    }
}
