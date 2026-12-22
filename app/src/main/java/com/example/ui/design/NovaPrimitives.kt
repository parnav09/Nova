package com.example.ui.design

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.R
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.DroppedSoftRed
import com.example.ui.theme.EcoBorder
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFill
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.GlassFillModalSheet
import com.example.ui.theme.GlassFillSheet
import com.example.ui.theme.GlassFillStatic
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.LogoViolet
import com.example.ui.theme.OnHoldAmber
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxEcoSurface
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PerformanceTier
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.WatchlistGold

/**
 * SpatialGlassSurface (Blueprint 2.2, 2.6, 3.1, A-11, B-01):
 * Automatically adapts appearance for Apex Mode, Adaptive Mode, and Eco-Vault.
 * Enforces the Single-Active-Glass rule when an overlay sheet sits above.
 */
@Composable
fun SpatialGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    bright: Boolean = false,
    isSheetLayer: Boolean = false,
    auroraAccent: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val tier = LocalNovaTier.current
    val borderColor = if (tier.activeTier == PerformanceTier.ECO_VAULT) EcoBorder else GlassBorder
    val backgroundBrush = when {
        isSheetLayer -> Brush.verticalGradient(
            listOf(GlassFillModalSheet, Onyx.copy(alpha = 0.97f))
        )
        tier.activeTier == PerformanceTier.ECO_VAULT -> Brush.verticalGradient(
            listOf(OnyxEcoSurface, OnyxEcoSurface)
        )
        tier.hasActiveOverlay -> Brush.verticalGradient(
            listOf(GlassFillStatic, GlassFillStatic)
        )
        bright -> Brush.linearGradient(
            listOf(GlassFillBright, GlassFill)
        )
        auroraAccent != null && tier.allowAuroraGlow -> Brush.linearGradient(
            listOf(auroraAccent.copy(alpha = 0.14f), GlassFill, Onyx.copy(alpha = 0.85f))
        )
        else -> Brush.verticalGradient(
            listOf(Color(0x16FFFFFF), Color(0x0AFFFFFF))
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundBrush, shape)
            .border(BorderStroke(1.dp, borderColor), shape),
        content = content
    )
}

/**
 * Skeleton Gloss (Blueprint 2.8, A-07, B-10):
 * Replaces loading spinners globally. Diagonal silver-violet shimmer (1400 ms loop),
 * paused automatically when the app is backgrounded or in reduced-motion mode.
 */
@Composable
fun SkeletonGloss(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp)
) {
    val tier = LocalNovaTier.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
    val shouldAnimate = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&
        !tier.reducedMotion &&
        tier.activeTier != PerformanceTier.ECO_VAULT

    val brush = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "skeleton_gloss")
        val shift by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1200f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shimmer_shift"
        )
        Brush.linearGradient(
            colors = listOf(
                Color(0xFF121218),
                Color(0xFF231F36), // subtle violet sheen
                Color(0xFF2B2E3C), // silver sheen
                Color(0xFF121218)
            ),
            start = Offset(shift - 400f, 0f),
            end = Offset(shift, 400f)
        )
    } else {
        Brush.linearGradient(
            listOf(Color(0xFF14141A), Color(0xFF1B1A24))
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(brush, shape)
            .border(1.dp, GlassBorder, shape)
    )
}

/** NOVA wordmark in crisp wide geometric capitals (Blueprint 1.3). */
@Composable
fun NovaWordmark(
    modifier: Modifier = Modifier,
    sizeSp: Int = 20
) {
    Text(
        text = stringResource(R.string.app_short_name),
        modifier = modifier,
        style = TextStyle(
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = sizeSp.sp,
            letterSpacing = (sizeSp * 0.28f).sp,
            color = PureWhite
        ),
        maxLines = 1,
        softWrap = false
    )
}

/** Back Chevron: 24dp visual icon inside guaranteed 48dp x 48dp hit target (Blueprint 2.4). */
@Composable
fun BackChevronButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "back_button"
) {
    IconButton(
        onClick = onClick,
        modifier = modifier
            .testTag(testTag)
            .clip(CircleShape)
            .background(Color(0x550A0A0C))
            .border(1.dp, GlassBorder, CircleShape)
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBackIos,
            contentDescription = stringResource(R.string.cd_back),
            tint = TextPrimary,
            modifier = Modifier
                .size(20.dp)
                .padding(start = 4.dp)
        )
    }
}

/** Vector-only status iconography & accent color mapping (Blueprint 2.5). */
@Composable
fun statusAccentColor(status: String): Color = when (status.lowercase()) {
    "watching" -> FrostCyan
    "completed" -> CompletedMint
    "watchlist" -> WatchlistGold
    "onhold", "on_hold" -> OnHoldAmber
    "dropped" -> DroppedSoftRed
    else -> FrostCyan
}

@Composable
fun statusDisplayLabel(status: String, isManga: Boolean = false): String = when (status.lowercase()) {
    "watching" -> if (isManga) "Reading" else "Watching"
    "watchlist" -> "Watchlist"
    "completed" -> "Completed"
    "onhold", "on_hold" -> "On Hold"
    "dropped" -> "Dropped"
    else -> status.replaceFirstChar { it.uppercase() }
}

@Composable
fun StatusVectorIcon(
    status: String,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    tintOverride: Color? = null
) {
    val icon = when (status.lowercase()) {
        "watching" -> Icons.Rounded.PlayArrow
        "completed" -> Icons.Rounded.Check
        "watchlist" -> Icons.Rounded.Bookmark
        "onhold", "on_hold" -> Icons.Rounded.Pause
        "dropped" -> Icons.Rounded.Close
        else -> Icons.Rounded.PlayArrow
    }
    val tint = tintOverride ?: statusAccentColor(status)
    Icon(
        imageVector = icon,
        contentDescription = statusDisplayLabel(status),
        tint = tint,
        modifier = modifier.size(size)
    )
}

/** Pulsing indicator strictly for meaningful live states (airing / offline heartbeat). */
@Composable
fun PulsingLiveDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 8.dp,
    contentDescriptionText: String = "Live indicator"
) {
    val tier = LocalNovaTier.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val alpha = if (
        lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&
        !tier.reducedMotion &&
        tier.activeTier != PerformanceTier.ECO_VAULT
    ) {
        val transition = rememberInfiniteTransition(label = "live_dot")
        val a by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_alpha"
        )
        a
    } else {
        0.9f
    }

    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = contentDescriptionText }
            .shadow(elevation = if (tier.activeTier == PerformanceTier.APEX) 6.dp else 0.dp, shape = CircleShape)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha))
    )
}

/** Toast message pill floating above the Floating Onyx Island (Blueprint 3.1, 3.8). */
data class NovaToastState(
    val id: Long = System.currentTimeMillis(),
    val message: String,
    val actionLabel: String? = null,
    val isUndo: Boolean = false,
    val accent: Color = FrostCyan,
    val coalescingKey: String? = null,
    val onAction: (() -> Unit)? = null
)

@Composable
fun NovaToastPill(
    toast: NovaToastState,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .testTag("nova_toast_pill")
            .shadow(16.dp, RoundedCornerShape(999.dp)),
        shape = RoundedCornerShape(999.dp),
        color = Color(0xF014141A),
        border = BorderStroke(1.dp, toast.accent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(
                start = 18.dp,
                end = if (toast.actionLabel != null) 8.dp else 18.dp,
                top = 6.dp,
                bottom = 6.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(toast.accent)
            )
            AnimatedContent(
                targetState = toast.message,
                transitionSpec = {
                    (slideInVertically(tween(110)) { it / 3 } + fadeIn(tween(110))) togetherWith
                        (slideOutVertically(tween(90)) { -it / 3 } + fadeOut(tween(90)))
                },
                modifier = Modifier.weight(1f, fill = false),
                label = "nova_toast_msg"
            ) { msg ->
                Text(
                    text = msg,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (toast.actionLabel != null) {
                Surface(
                    onClick = onActionClick,
                    shape = RoundedCornerShape(999.dp),
                    color = toast.accent.copy(alpha = 0.16f),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("toast_action_button")
                ) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = toast.actionLabel,
                            color = toast.accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** Brand gradient accent reserved strictly for brand art & splash highlights. */
fun novaBrandGradient(): Brush = Brush.linearGradient(
    listOf(FrostCyan, LogoViolet, com.example.ui.theme.LogoMagenta)
)

@Composable
fun FullSizeOverlayScrim(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier.fillMaxSize(), content = content)
}

/**
 * GPU-accelerated tactile press feedback with zero layout shift (60-120fps smooth).
 * Scales subtly on press and rebounds cleanly with the active tier's spring curve.
 */
fun Modifier.tactilePressScale(
    pressed: Boolean,
    pressedScale: Float = 0.94f
): Modifier = composed {
    val tier = LocalNovaTier.current
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = tier.pressSpringSpec(),
        label = "tactile_press_scale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
