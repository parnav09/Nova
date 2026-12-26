package com.example.ui.components

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.SpoilerTeaserResult
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.Onyx
import com.example.ui.theme.PerformanceTier
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Normalized tap impact coordinate inside the Spoilers Ahead glass bar. */
data class ImpactPoint(
    val normX: Float,
    val normY: Float,
    val stage: Int
)

/**
 * Pure state machine governing the fixed 10-tap mysterious glass-shatter shield.
 * Keeps multi-point impact history so fractures accumulate organically where the user taps.
 */
data class SpoilerShieldState(
    val tapCount: Int = 0,
    val requiredTaps: Int = DEFAULT_REQUIRED_TAPS,
    val impactNormX: Float = 0.5f,
    val impactNormY: Float = 0.5f,
    val impactHistory: List<ImpactPoint> = emptyList()
) {
    val isShattered: Boolean get() = tapCount >= requiredTaps
    val crackLevel: Int get() = tapCount.coerceIn(0, requiredTaps)
    val tapsRemaining: Int get() = (requiredTaps - tapCount).coerceAtLeast(0)

    fun registerTap(normX: Float = impactNormX, normY: Float = impactNormY): SpoilerShieldState {
        if (isShattered) return this
        val nextCount = (tapCount + 1).coerceAtMost(requiredTaps)
        val cx = normX.coerceIn(0.08f, 0.92f)
        val cy = normY.coerceIn(0.16f, 0.84f)
        return copy(
            tapCount = nextCount,
            impactNormX = cx,
            impactNormY = cy,
            impactHistory = impactHistory + ImpactPoint(cx, cy, nextCount)
        )
    }

    companion object {
        const val DEFAULT_REQUIRED_TAPS = 10
    }
}

private val GlassObsidian = Color(0xFF0E1017)
private val GlassObsidianStrained = Color(0xFF141824)
private val GlassEdgeSilver = Color(0xFFD5DCE8)
private val GlassIceLeak = Color(0xFF9AC8E8)
private val HighlightChampagne = Color(0xFFE5C996)

/**
 * Mysterious 10-tap "Spoilers Ahead" glass-shatter shield.
 *
 * Strictly displays ONLY the lock icon + "Spoilers Ahead" while locked/cracking
 * (no hint text, no tap countdown, no progress dashes/dots).
 * Shattering on tap 10 reveals the verified, season-scoped mystery teaser with
 * 1-2 subtly emphasized intrigue phrases.
 */
@Composable
fun SpoilerShatterShield(
    teaser: SpoilerTeaserResult,
    itemKey: Any?,
    soundEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val context = LocalContext.current
    val haptics = rememberNovaHaptics()
    val scope = rememberCoroutineScope()

    var shieldState by remember(itemKey) { mutableStateOf(SpoilerShieldState()) }
    val shakeX = remember(itemKey) { Animatable(0f) }
    val shakeY = remember(itemKey) { Animatable(0f) }
    val lockRotation = remember(itemKey) { Animatable(0f) }
    val flashAlpha = remember(itemKey) { Animatable(0f) }
    val shatterProgress = remember(itemKey) { Animatable(0f) }
    var crackAudioJob by remember(itemKey) { mutableStateOf<Job?>(null) }

    DisposableEffect(itemKey) {
        onDispose {
            crackAudioJob?.cancel()
            crackAudioJob = null
        }
    }

    val isEcoVault = tier.activeTier == PerformanceTier.ECO_VAULT || tier.reducedMotion
    val cardShape = RoundedCornerShape(20.dp)

    LaunchedEffect(shieldState.tapCount) {
        val stage = shieldState.crackLevel
        if (stage == 0) return@LaunchedEffect

        if (!isEcoVault) {
            val horizIntensity = when {
                shieldState.isShattered -> 16f
                stage >= 7 -> 7.5f + (stage - 7) * 2.2f
                stage >= 4 -> 3.8f + (stage - 4) * 1.1f
                else -> 1.4f + stage * 0.6f
            }
            val vertIntensity = if (stage >= 7 || shieldState.isShattered) horizIntensity * 0.28f else 0f

            // Restrained silver/ice sheen pulse (no loud neon flash)
            flashAlpha.snapTo(
                when {
                    shieldState.isShattered -> 0.34f
                    stage >= 7 -> 0.16f
                    stage >= 4 -> 0.09f
                    else -> 0.05f
                }
            )
            launch { flashAlpha.animateTo(0f, tween(if (shieldState.isShattered) 360 else 160)) }

            if (shieldState.isShattered) {
                shatterProgress.snapTo(0f)
                launch { shatterProgress.animateTo(1f, tween(520)) }
            }

            launch {
                shakeX.snapTo(horizIntensity)
                shakeX.animateTo(-horizIntensity * 0.72f, tween(38))
                shakeX.animateTo(horizIntensity * 0.44f, tween(36))
                if (stage >= 7) {
                    shakeX.animateTo(-horizIntensity * 0.24f, tween(32))
                }
                shakeX.animateTo(0f, spring(stiffness = Spring.StiffnessHigh))
            }
            if (vertIntensity > 0f) {
                launch {
                    shakeY.snapTo(-vertIntensity)
                    shakeY.animateTo(vertIntensity * 0.65f, tween(36))
                    shakeY.animateTo(0f, spring(stiffness = Spring.StiffnessHigh))
                }
            }
            if (stage >= 5 && !shieldState.isShattered) {
                val jitter = (stage - 4) * 2.4f * if (stage % 2 == 0) 1f else -1f
                launch {
                    lockRotation.snapTo(jitter)
                    lockRotation.animateTo(-jitter * 0.55f, tween(45))
                    lockRotation.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                }
            }
        }
    }

    val stageFraction = shieldState.crackLevel.toFloat() / shieldState.requiredTaps.toFloat()
    val glassBrush = if (shieldState.isShattered) {
        Brush.verticalGradient(listOf(Onyx, Onyx))
    } else {
        Brush.linearGradient(
            listOf(
                lerpColor(GlassObsidian, GlassObsidianStrained, stageFraction),
                Color(0xFF0A0C12),
                lerpColor(Color(0xFF10121B), Color(0xFF182030), stageFraction * 0.85f)
            )
        )
    }
    val borderColor = when {
        shieldState.isShattered -> Color(0x1EFFFFFF)
        shieldState.crackLevel >= 7 -> GlassIceLeak.copy(alpha = 0.44f + (shieldState.crackLevel - 7) * 0.08f)
        shieldState.crackLevel >= 4 -> GlassEdgeSilver.copy(alpha = 0.28f + (shieldState.crackLevel - 4) * 0.05f)
        shieldState.crackLevel >= 1 -> GlassEdgeSilver.copy(alpha = 0.20f)
        else -> Color(0x28FFFFFF)
    }

    val annotatedHook = remember(teaser.hookText, teaser.highlightedPhrases) {
        buildHighlightedTeaser(teaser.hookText, teaser.highlightedPhrases)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationX = shakeX.value
                translationY = shakeY.value
            }
            .clip(cardShape)
            .background(glassBrush)
            .border(width = if (shieldState.crackLevel >= 7 && !shieldState.isShattered) 1.dp else 0.85.dp, color = borderColor, shape = cardShape)
            .pointerInput(itemKey, shieldState.isShattered, soundEnabled, tier.hapticsEnabled, isEcoVault) {
                detectTapGestures { offset ->
                    if (!shieldState.isShattered) {
                        val nx = if (size.width > 0) offset.x / size.width else 0.5f
                        val ny = if (size.height > 0) offset.y / size.height else 0.5f
                        val next = shieldState.registerTap(nx, ny)
                        shieldState = next
                        when {
                            next.isShattered -> haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                            next.crackLevel >= 8 -> haptics.thud(view, tier.hapticsEnabled, tier.activeTier)
                            next.crackLevel >= 5 -> haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            else -> haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                        }
                        if (soundEnabled) {
                            crackAudioJob?.cancel()
                            crackAudioJob = scope.launch(Dispatchers.IO) {
                                GlassCrackAudio.play(context, stage = next.crackLevel)
                            }
                        }
                    }
                }
            }
            .testTag("spoiler_shield_card")
    ) {
        // Multi-point progressive fracture artwork (stages 1 -> 9)
        if (!shieldState.isShattered && shieldState.crackLevel > 0) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val stage = shieldState.crackLevel
                val w = size.width
                val h = size.height
                val maxSpan = w.coerceAtLeast(h)

                // Subtle internal backlight leaking through cracks starting at stage 4
                if (stage >= 4) {
                    val leakAlpha = ((stage - 3) / 7f) * 0.24f
                    val lastOrigin = Offset(w * shieldState.impactNormX, h * shieldState.impactNormY)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(GlassIceLeak.copy(alpha = leakAlpha), Color.Transparent),
                            center = lastOrigin,
                            radius = maxSpan * (0.28f + stage * 0.045f)
                        ),
                        radius = maxSpan * (0.28f + stage * 0.045f),
                        center = lastOrigin
                    )
                }

                // Draw cumulative fractures anchored at every actual impact point
                shieldState.impactHistory.forEachIndexed { idx, impact ->
                    val origin = Offset(w * impact.normX, h * impact.normY)
                    val rng = Random(itemKey.hashCode() * 97 + impact.stage * 31 + idx * 13)
                    val age = stage - impact.stage
                    val rayCount = when {
                        impact.stage <= 3 -> 3 + impact.stage
                        impact.stage <= 6 -> 5 + (impact.stage - 3)
                        else -> 7 + (impact.stage - 6)
                    }.coerceAtMost(10)
                    val reachFactor = when {
                        impact.stage <= 3 -> 0.14f + impact.stage * 0.055f + age * 0.018f
                        impact.stage <= 6 -> 0.26f + (impact.stage - 3) * 0.075f + age * 0.024f
                        else -> 0.44f + (impact.stage - 6) * 0.09f
                    }.coerceAtMost(0.95f)
                    val strokeW = when {
                        stage >= 7 -> 1.35f
                        stage >= 4 -> 1.05f
                        else -> 0.8f
                    }
                    val primaryAlpha = (0.34f + stage * 0.055f).coerceAtMost(0.88f)
                    val crackColor = GlassEdgeSilver.copy(alpha = primaryAlpha)
                    val edgeGlow = GlassIceLeak.copy(alpha = if (stage >= 4) (0.08f + (stage - 3) * 0.032f) else 0f)

                    repeat(rayCount) { r ->
                        val angle = (2.0 * PI * r / rayCount) + (rng.nextFloat() - 0.5f) * 0.52
                        val reach = maxSpan * reachFactor * (0.52f + rng.nextFloat() * 0.58f)
                        val p1 = Offset(
                            origin.x + cos(angle).toFloat() * reach * 0.36f + (rng.nextFloat() - 0.5f) * 10f,
                            origin.y + sin(angle).toFloat() * reach * 0.36f + (rng.nextFloat() - 0.5f) * 10f
                        )
                        val p2 = Offset(
                            origin.x + cos(angle).toFloat() * reach * 0.72f + (rng.nextFloat() - 0.5f) * 16f,
                            origin.y + sin(angle).toFloat() * reach * 0.72f + (rng.nextFloat() - 0.5f) * 16f
                        )
                        val tip = Offset(
                            origin.x + cos(angle).toFloat() * reach,
                            origin.y + sin(angle).toFloat() * reach
                        )
                        val path = Path().apply {
                            moveTo(origin.x, origin.y)
                            lineTo(p1.x, p1.y)
                            lineTo(p2.x, p2.y)
                            lineTo(tip.x, tip.y)
                        }
                        if (edgeGlow.alpha > 0.01f) {
                            drawPath(path, color = edgeGlow, style = Stroke(width = strokeW + 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                        drawPath(path, color = crackColor, style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))

                        // Branching spider-web fractures (mid & late stages)
                        if (stage >= 4 && (r % 2 == 0 || stage >= 7)) {
                            val bAngle = angle + (if (rng.nextBoolean()) 0.58 else -0.58)
                            val bTip = Offset(
                                p1.x + cos(bAngle).toFloat() * reach * 0.36f,
                                p1.y + sin(bAngle).toFloat() * reach * 0.36f
                            )
                            drawLine(
                                color = crackColor.copy(alpha = primaryAlpha * 0.72f),
                                start = p1,
                                end = bTip,
                                strokeWidth = strokeW * 0.72f,
                                cap = StrokeCap.Round
                            )
                            if (stage >= 7) {
                                val crossAngle = angle + (if (rng.nextBoolean()) -0.78 else 0.78)
                                val crossTip = Offset(
                                    p2.x + cos(crossAngle).toFloat() * reach * 0.28f,
                                    p2.y + sin(crossAngle).toFloat() * reach * 0.28f
                                )
                                drawLine(
                                    color = GlassIceLeak.copy(alpha = 0.55f),
                                    start = p2,
                                    end = crossTip,
                                    strokeWidth = strokeW * 0.65f,
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                    }

                    // Crisp micro impact star
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.24f + stage * 0.025f), Color.Transparent),
                            center = origin,
                            radius = 12f + stage * 2.4f
                        ),
                        radius = 12f + stage * 2.4f,
                        center = origin
                    )
                }

                // Subtle concentric webbing connecting nearby impacts in late tension stages (7-9)
                if (stage >= 7 && shieldState.impactHistory.size >= 2) {
                    val tensionAlpha = 0.28f + (stage - 7) * 0.10f
                    for (i in 1 until shieldState.impactHistory.size) {
                        val a = Offset(w * shieldState.impactHistory[i - 1].normX, h * shieldState.impactHistory[i - 1].normY)
                        val b = Offset(w * shieldState.impactHistory[i].normX, h * shieldState.impactHistory[i].normY)
                        val mid = Offset((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f + if (i % 2 == 0) 6f else -6f)
                        val bridge = Path().apply {
                            moveTo(a.x, a.y)
                            lineTo(mid.x, mid.y)
                            lineTo(b.x, b.y)
                        }
                        drawPath(bridge, color = GlassIceLeak.copy(alpha = tensionAlpha), style = Stroke(width = 1.0f, cap = StrokeCap.Round))
                    }
                }
            }
        }

        // Refined dark-luxury polygonal glass shard break on final tap 10 (skipped in Eco-Vault)
        if (!isEcoVault && (flashAlpha.value > 0.01f || (shieldState.isShattered && shatterProgress.value in 0.01f..0.99f))) {
            Canvas(modifier = Modifier.matchParentSize()) {
                if (flashAlpha.value > 0.01f) {
                    drawRect(
                        color = (if (shieldState.isShattered) GlassIceLeak else GlassEdgeSilver).copy(alpha = flashAlpha.value)
                    )
                }
                if (shieldState.isShattered && shatterProgress.value < 1f) {
                    val t = shatterProgress.value
                    val eased = 1f - (1f - t) * (1f - t)
                    val fade = (1f - t).coerceIn(0f, 1f)
                    val origin = Offset(size.width * shieldState.impactNormX, size.height * shieldState.impactNormY)
                    val rng = Random(itemKey.hashCode() * 17 + 10)
                    repeat(18) { i ->
                        val angle = (2.0 * PI * i / 18.0) + (rng.nextFloat() - 0.5f) * 0.28
                        val dist = (28f + rng.nextFloat() * 185f) * eased
                        val cx = origin.x + cos(angle).toFloat() * dist
                        val cy = origin.y + sin(angle).toFloat() * dist + t * t * 52f
                        val sLen = (8f + rng.nextFloat() * 14f) * (1f - t * 0.35f)
                        val sWid = sLen * (0.42f + rng.nextFloat() * 0.35f)
                        val rotDeg = (rng.nextFloat() * 360f) + t * (if (i % 2 == 0) 95f else -95f)
                        val shardPath = Path().apply {
                            moveTo(cx, cy - sLen * 0.6f)
                            lineTo(cx + sWid * 0.6f, cy - sLen * 0.1f)
                            lineTo(cx + sWid * 0.2f, cy + sLen * 0.55f)
                            lineTo(cx - sWid * 0.5f, cy + sLen * 0.2f)
                            close()
                        }
                        rotate(degrees = rotDeg, pivot = Offset(cx, cy)) {
                            drawPath(
                                path = shardPath,
                                color = if (i % 3 == 0) Color(0xFF1A2232).copy(alpha = fade * 0.9f)
                                else Color(0xFF10131C).copy(alpha = fade * 0.85f)
                            )
                            drawPath(
                                path = shardPath,
                                color = (if (i % 2 == 0) GlassEdgeSilver else GlassIceLeak).copy(alpha = fade * 0.78f),
                                style = Stroke(width = 1.0f, join = StrokeJoin.Round)
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!shieldState.isShattered) {
                // Strictly lock icon + "Spoilers Ahead" — zero hints, zero countdowns, zero dashes.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Spoilers Ahead",
                        tint = if (shieldState.crackLevel >= 7) GlassIceLeak else GlassEdgeSilver,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer {
                                rotationZ = lockRotation.value
                                val scale = 1f + (shieldState.crackLevel / 10f) * 0.08f
                                scaleX = scale
                                scaleY = scale
                            }
                    )
                    Text(
                        text = "Spoilers Ahead",
                        color = GlassEdgeSilver.copy(alpha = (0.92f + stageFraction * 0.08f).coerceAtMost(1f)),
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.25.sp
                    )
                }
            }
            AnimatedVisibility(
                visible = shieldState.isShattered,
                enter = fadeIn(tween(if (isEcoVault) 120 else 340)) + expandVertically(tween(if (isEcoVault) 120 else 320))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "MYSTERY TEASER",
                            color = TextTertiary,
                            fontFamily = InterFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp
                        )
                        if (teaser.scopeLabel.isNotBlank()) {
                            Text(
                                text = teaser.scopeLabel.uppercase(),
                                color = ChampagneGold.copy(alpha = 0.85f),
                                fontFamily = InterFontFamily,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.1.sp
                            )
                        }
                    }
                    Text(
                        text = annotatedHook,
                        color = TextSecondary,
                        fontFamily = InterFontFamily,
                        fontSize = 14.sp,
                        lineHeight = 22.sp
                    )
                }
            }
        }
    }
}

private fun buildHighlightedTeaser(hookText: String, phrases: List<String>): AnnotatedString {
    if (hookText.isBlank() || phrases.isEmpty()) return AnnotatedString(hookText)
    return buildAnnotatedString {
        append(hookText)
        val lower = hookText.lowercase()
        var applied = 0
        for (rawPhrase in phrases) {
            if (applied >= 2) break
            val p = rawPhrase.trim()
            if (p.length < 3) continue
            val start = lower.indexOf(p.lowercase())
            if (start >= 0) {
                val end = (start + p.length).coerceAtMost(hookText.length)
                addStyle(
                    style = SpanStyle(
                        color = if (applied == 0) HighlightChampagne else FrostCyan.copy(alpha = 0.88f),
                        fontWeight = FontWeight.Medium
                    ),
                    start = start,
                    end = end
                )
                applied++
            }
        }
    }
}

private fun lerpColor(start: Color, end: Color, fraction: Float): Color {
    val t = fraction.coerceIn(0f, 1f)
    return Color(
        red = start.red + (end.red - start.red) * t,
        green = start.green + (end.green - start.green) * t,
        blue = start.blue + (end.blue - start.blue) * t,
        alpha = start.alpha + (end.alpha - start.alpha) * t
    )
}

/**
 * Escalating 10-stage procedural PCM glass-crack audio synthesizer.
 * Strictly respects device ringer mode (silent/vibrate) and media volume.
 */
object GlassCrackAudio {
    fun shouldPlay(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return false
        return am.getStreamVolume(AudioManager.STREAM_MUSIC) > 0
    }

    suspend fun play(context: Context, stage: Int) {
        if (!shouldPlay(context)) return
        val s = stage.coerceIn(1, 10)
        val sampleRate = 22_050
        val isShatter = s >= 10
        val durationMs = if (isShatter) 220 else (34 + s * 6)
        val numSamples = (sampleRate * durationMs) / 1000
        val pcm = ShortArray(numSamples)
        val rng = Random(s * 997 + 13)

        // Progressively sharper tone, louder amplitude, richer fracture density
        val baseFreq = 2100.0 + s * 220.0
        val noiseWeight = (0.28 + s * 0.048).coerceAtMost(0.76)
        val toneWeight = 1.0 - noiseWeight
        val amp = if (isShatter) 0.28 else (0.08 + s * 0.015).coerceAtMost(0.22)
        val burstCount = if (isShatter) 5 else (1 + s / 3)

        for (i in 0 until numSamples) {
            val t = i.toDouble() / numSamples
            var env = (1.0 - t) * (1.0 - t)
            if (isShatter) {
                // Multi-shard layered crackle decay
                val shimmer = 0.55 + 0.45 * sin(2.0 * PI * 38.0 * t)
                env *= shimmer
            } else if (burstCount > 1) {
                val slot = (t * burstCount).toInt().coerceAtMost(burstCount - 1)
                val localT = (t * burstCount) - slot
                env *= (0.45 + 0.55 * (1.0 - localT))
            }
            val freqShift = if (isShatter) (1.0 + 0.25 * rng.nextDouble()) else (1.0 + 0.06 * sin(2.0 * PI * 18.0 * t))
            val tone = sin(2.0 * PI * baseFreq * freqShift * (i.toDouble() / sampleRate))
            val noise = rng.nextDouble() * 2.0 - 1.0
            val mix = tone * toneWeight + noise * noiseWeight
            pcm[i] = (mix * env * amp * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(numSamples * 2)
        var track: AudioTrack? = null
        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(pcm, 0, numSamples)
            track.play()
            delay((durationMs + 40).toLong())
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // AudioTrack initialization/playback errors must never crash the UI
        } finally {
            runCatching { track?.stop() }
            runCatching { track?.release() }
        }
    }
}
