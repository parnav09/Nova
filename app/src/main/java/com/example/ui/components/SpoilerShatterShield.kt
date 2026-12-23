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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.AlertDotRed
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.Onyx
import com.example.ui.theme.PerformanceTier
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SpoilerGlassRed
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure state machine governing the 3-tap shatterable Spoiler Shield.
 * Easy to unit-test independently of Compose rendering.
 */
data class SpoilerShieldState(
    val tapCount: Int = 0,
    val requiredTaps: Int = DEFAULT_REQUIRED_TAPS,
    val impactNormX: Float = 0.5f,
    val impactNormY: Float = 0.5f
) {
    val isShattered: Boolean get() = tapCount >= requiredTaps
    val crackLevel: Int get() = tapCount.coerceIn(0, requiredTaps)
    val tapsRemaining: Int get() = (requiredTaps - tapCount).coerceAtLeast(0)

    fun registerTap(normX: Float = impactNormX, normY: Float = impactNormY): SpoilerShieldState {
        if (isShattered) return this
        return copy(
            tapCount = (tapCount + 1).coerceAtMost(requiredTaps),
            impactNormX = normX.coerceIn(0.12f, 0.88f),
            impactNormY = normY.coerceIn(0.18f, 0.82f)
        )
    }

    companion object {
        const val DEFAULT_REQUIRED_TAPS = 3
    }
}

/**
 * Interactive 3-tap "Tap to Shatter" Spoiler Shield with:
 * - Procedural radiating glass fracture lines escalating across taps 1 -> 2 -> 3
 * - Recoil shake & subtle crimson-cyan tension tint shift
 * - Outward glass shard/spark burst on final shatter (gracefully simplified in Eco-Vault)
 * - Progressive haptics and subtle crack audio (respects system mute & app settings)
 */
@Composable
fun SpoilerShatterShield(
    fullSynopsis: String,
    itemKey: Any?,
    soundEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val tier = com.example.ui.theme.LocalNovaTier.current
    val view = LocalView.current
    val context = LocalContext.current
    val haptics = rememberNovaHaptics()
    val scope = rememberCoroutineScope()

    var shieldState by remember(itemKey) { mutableStateOf(SpoilerShieldState()) }
    val shakeX = remember(itemKey) { Animatable(0f) }
    val flashAlpha = remember(itemKey) { Animatable(0f) }
    val burstProgress = remember(itemKey) { Animatable(0f) }

    val isEcoVault = tier.activeTier == PerformanceTier.ECO_VAULT || tier.reducedMotion
    val cardShape = RoundedCornerShape(20.dp)

    LaunchedEffect(shieldState.tapCount) {
        if (shieldState.tapCount == 0) return@LaunchedEffect
        val intensity = when (shieldState.tapCount) {
            1 -> 5.5f
            2 -> 10.5f
            else -> 14f
        }
        if (!isEcoVault) {
            flashAlpha.snapTo(if (shieldState.isShattered) 0.55f else 0.24f)
            launch { flashAlpha.animateTo(0f, tween(if (shieldState.isShattered) 340 else 190)) }
            if (shieldState.isShattered) {
                burstProgress.snapTo(0f)
                launch { burstProgress.animateTo(1f, tween(420)) }
            }
            launch {
                shakeX.snapTo(intensity)
                shakeX.animateTo(-intensity * 0.7f, tween(42))
                shakeX.animateTo(intensity * 0.45f, tween(42))
                shakeX.animateTo(0f, spring(stiffness = Spring.StiffnessHigh))
            }
        }
    }

    val glassTint = when {
        shieldState.isShattered -> Onyx
        shieldState.crackLevel == 2 -> Color(0xFF28121B)
        shieldState.crackLevel == 1 -> Color(0xFF241219)
        else -> SpoilerGlassRed
    }
    val borderTint = when {
        shieldState.isShattered -> GlassBorder
        shieldState.crackLevel == 2 -> FrostCyan.copy(alpha = 0.55f)
        shieldState.crackLevel == 1 -> AlertDotRed.copy(alpha = 0.65f)
        else -> AlertDotRed.copy(alpha = 0.45f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = shakeX.value }
            .clip(cardShape)
            .background(glassTint)
            .border(1.dp, borderTint, cardShape)
            .pointerInput(itemKey, shieldState.isShattered, soundEnabled, tier.hapticsEnabled) {
                detectTapGestures { offset ->
                    if (!shieldState.isShattered) {
                        val nx = if (size.width > 0) offset.x / size.width else 0.5f
                        val ny = if (size.height > 0) offset.y / size.height else 0.5f
                        val next = shieldState.registerTap(nx, ny)
                        shieldState = next
                        when {
                            next.isShattered -> haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                            next.crackLevel >= 2 -> haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            else -> haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                        }
                        if (soundEnabled && tier.hapticsEnabled) {
                            scope.launch(Dispatchers.IO) {
                                GlassCrackAudio.play(context, stage = next.crackLevel)
                            }
                        }
                    }
                }
            }
            .testTag("spoiler_shield_card")
    ) {
        // Procedural glass crack fracture & spark burst Canvas overlay
        if (!shieldState.isShattered && shieldState.crackLevel > 0) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val origin = Offset(size.width * shieldState.impactNormX, size.height * shieldState.impactNormY)
                val maxR = size.width.coerceAtLeast(size.height) * 0.9f
                val rng = Random(itemKey.hashCode() * 31 + 17)
                val primaryRays = if (shieldState.crackLevel == 1) 5 else 9
                val crackColor = if (shieldState.crackLevel >= 2) {
                    Color(0xD8E8FAFF)
                } else {
                    Color(0xB8FFFFFF)
                }
                val glowColor = if (shieldState.crackLevel >= 2) {
                    FrostCyan.copy(alpha = 0.28f)
                } else {
                    AlertDotRed.copy(alpha = 0.26f)
                }
                repeat(primaryRays) { i ->
                    val angle = (2.0 * PI * i / primaryRays) + (rng.nextFloat() - 0.5f) * 0.45
                    val reach = maxR * (if (shieldState.crackLevel == 1) 0.36f else 0.78f) * (0.65f + rng.nextFloat() * 0.45f)
                    val mid = Offset(
                        origin.x + cos(angle).toFloat() * reach * 0.46f + (rng.nextFloat() - 0.5f) * 14f,
                        origin.y + sin(angle).toFloat() * reach * 0.46f + (rng.nextFloat() - 0.5f) * 14f
                    )
                    val tip = Offset(
                        origin.x + cos(angle).toFloat() * reach,
                        origin.y + sin(angle).toFloat() * reach
                    )
                    val path = Path().apply {
                        moveTo(origin.x, origin.y)
                        lineTo(mid.x, mid.y)
                        lineTo(tip.x, tip.y)
                    }
                    drawPath(path, color = glowColor, style = Stroke(width = 3.2f, cap = StrokeCap.Round))
                    drawPath(path, color = crackColor, style = Stroke(width = 1.25f, cap = StrokeCap.Round))

                    if (shieldState.crackLevel >= 2) {
                        val branchAngle = angle + (if (rng.nextBoolean()) 0.55 else -0.55)
                        val branchEnd = Offset(
                            mid.x + cos(branchAngle).toFloat() * reach * 0.32f,
                            mid.y + sin(branchAngle).toFloat() * reach * 0.32f
                        )
                        drawLine(crackColor.copy(alpha = 0.7f), mid, branchEnd, strokeWidth = 0.9f, cap = StrokeCap.Round)
                    }
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color.White.copy(alpha = if (shieldState.crackLevel >= 2) 0.35f else 0.2f), Color.Transparent),
                        center = origin,
                        radius = if (shieldState.crackLevel >= 2) 48f else 28f
                    ),
                    radius = if (shieldState.crackLevel >= 2) 48f else 28f,
                    center = origin
                )
            }
        }

        // Shatter flash & lightweight glass shard particles (skipped in Eco-Vault)
        if (!isEcoVault && (flashAlpha.value > 0.01f || (shieldState.isShattered && burstProgress.value in 0.01f..0.99f))) {
            Canvas(modifier = Modifier.matchParentSize()) {
                if (flashAlpha.value > 0.01f) {
                    drawRect(
                        color = (if (shieldState.isShattered) FrostCyan else PureWhite).copy(alpha = flashAlpha.value)
                    )
                }
                if (shieldState.isShattered && burstProgress.value < 1f) {
                    val t = burstProgress.value
                    val origin = Offset(size.width * shieldState.impactNormX, size.height * shieldState.impactNormY)
                    val rng = Random(42)
                    repeat(14) { i ->
                        val angle = (2.0 * PI * i / 14) + rng.nextFloat() * 0.3
                        val dist = (45f + rng.nextFloat() * 165f) * t
                        val px = origin.x + cos(angle).toFloat() * dist
                        val py = origin.y + sin(angle).toFloat() * dist + t * t * 38f
                        val shardR = (6f + rng.nextFloat() * 5f) * (1f - t * 0.6f)
                        val color = if (i % 2 == 0) FrostCyan.copy(alpha = (1f - t) * 0.85f) else PureWhite.copy(alpha = (1f - t) * 0.75f)
                        drawCircle(color = color, radius = shardR, center = Offset(px, py))
                    }
                }
            }
        }

        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!shieldState.isShattered) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                    }
                    Text(
                        text = when {
                            shieldState.isShattered -> "FULL SYNOPSIS"
                            shieldState.crackLevel == 0 -> stringResource(R.string.spoiler_shield_title)
                            shieldState.tapsRemaining == 1 -> "1 tap left to shatter…"
                            else -> "${shieldState.tapsRemaining} taps left to shatter"
                        },
                        color = if (shieldState.isShattered) TextTertiary else PureWhite,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = if (shieldState.isShattered) 1.2.sp else 0.2.sp
                    )
                }
                if (!shieldState.isShattered) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(shieldState.requiredTaps) { idx ->
                            val cracked = idx < shieldState.crackLevel
                            Box(
                                modifier = Modifier
                                    .size(width = 10.dp, height = 3.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (cracked) FrostCyan else Color(0x45FFFFFF))
                            )
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = shieldState.isShattered,
                enter = fadeIn(tween(if (isEcoVault) 120 else 240)) + expandVertically()
            ) {
                Text(fullSynopsis, color = TextSecondary, fontSize = 14.sp, lineHeight = 21.sp)
            }
        }
    }
}

/**
 * Synthesizes ultra-short, subtle glass-crack / shatter PCM ticks without bundling binary audio files.
 * Strictly respects device ringer mode (silent/vibrate) and media volume.
 */
object GlassCrackAudio {
    fun shouldPlay(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return false
        return am.getStreamVolume(AudioManager.STREAM_MUSIC) > 0
    }

    fun play(context: Context, stage: Int) {
        if (!shouldPlay(context)) return
        runCatching {
            val sampleRate = 22_050
            val durationMs = when (stage) {
                1 -> 42
                2 -> 68
                else -> 130
            }
            val numSamples = (sampleRate * durationMs) / 1000
            val pcm = ShortArray(numSamples)
            val rng = Random(stage * 997)
            val baseFreq = when (stage) {
                1 -> 2600.0
                2 -> 3400.0
                else -> 4100.0
            }
            for (i in 0 until numSamples) {
                val t = i.toDouble() / numSamples
                val env = (1.0 - t) * (1.0 - t)
                val tone = sin(2.0 * PI * baseFreq * (i.toDouble() / sampleRate))
                val noise = (rng.nextDouble() * 2.0 - 1.0)
                val mix = if (stage >= 3) (tone * 0.45 + noise * 0.55) else (tone * 0.6 + noise * 0.4)
                val amp = if (stage >= 3) 0.22 else 0.14
                pcm[i] = (mix * env * amp * Short.MAX_VALUE).toInt().toShort()
            }
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(numSamples * 2)
            val track = AudioTrack.Builder()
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
            Thread.sleep((durationMs + 40).toLong())
            track.release()
        }
    }
}
