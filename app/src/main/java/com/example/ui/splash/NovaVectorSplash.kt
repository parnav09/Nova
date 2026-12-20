package com.example.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.PerformanceTier
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// Scoped cosmic launch tokens matched directly to the NOVA logo artwork (#03041A base)
private val CosmicMidnightBg = Color(0xFF03041A)
private val CosmicCornerDark = Color(0xFF020312)
private val CosmicCoreBloom = Color(0xFF0A0D3F)
private val CosmicCoreBright = Color(0xFF151C6B)

private val RibbonCobalt = Color(0xFF1B4DFF)
private val RibbonIceBlue = Color(0xFF68A2FF)
private val RibbonCyan = Color(0xFF00F0FF)
private val RibbonAquaBright = Color(0xFF8CFFFF)
private val RibbonViolet = Color(0xFF7A2BFF)
private val RibbonMagenta = Color(0xFFFF1F8F)
private val RibbonRose = Color(0xFFFF4DA6)
private val SpecularWhite = Color(0xFFFFFFFF)

private data class StarDustPoint(
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val baseAlpha: Float,
    val color: Color,
    val phaseOffset: Float
)

private val DeterministicDustPoints = listOf(
    StarDustPoint(0.14f, 0.24f, 1.3f, 0.55f, RibbonIceBlue, 0.05f),
    StarDustPoint(0.22f, 0.19f, 0.9f, 0.38f, SpecularWhite, 0.22f),
    StarDustPoint(0.31f, 0.27f, 1.1f, 0.48f, RibbonCyan, 0.40f),
    StarDustPoint(0.09f, 0.35f, 1.0f, 0.40f, RibbonViolet, 0.55f),
    StarDustPoint(0.16f, 0.47f, 1.4f, 0.50f, RibbonMagenta, 0.12f),
    StarDustPoint(0.12f, 0.56f, 0.9f, 0.36f, RibbonIceBlue, 0.65f),
    StarDustPoint(0.25f, 0.61f, 1.2f, 0.45f, RibbonViolet, 0.33f),
    StarDustPoint(0.34f, 0.68f, 1.0f, 0.38f, SpecularWhite, 0.78f),
    StarDustPoint(0.45f, 0.22f, 1.0f, 0.44f, RibbonIceBlue, 0.18f),
    StarDustPoint(0.56f, 0.18f, 1.2f, 0.52f, SpecularWhite, 0.44f),
    StarDustPoint(0.68f, 0.21f, 1.1f, 0.46f, RibbonMagenta, 0.60f),
    StarDustPoint(0.79f, 0.26f, 1.3f, 0.55f, RibbonIceBlue, 0.27f),
    StarDustPoint(0.88f, 0.34f, 0.9f, 0.40f, RibbonCyan, 0.71f),
    StarDustPoint(0.85f, 0.48f, 1.2f, 0.48f, RibbonCyan, 0.08f),
    StarDustPoint(0.91f, 0.58f, 1.0f, 0.36f, RibbonIceBlue, 0.50f),
    StarDustPoint(0.77f, 0.62f, 1.3f, 0.54f, RibbonCyan, 0.37f),
    StarDustPoint(0.66f, 0.67f, 0.9f, 0.40f, SpecularWhite, 0.84f),
    StarDustPoint(0.53f, 0.71f, 1.1f, 0.42f, RibbonMagenta, 0.15f),
    StarDustPoint(0.41f, 0.74f, 1.0f, 0.38f, RibbonViolet, 0.68f),
    StarDustPoint(0.28f, 0.33f, 0.8f, 0.35f, SpecularWhite, 0.49f),
    StarDustPoint(0.73f, 0.32f, 0.9f, 0.42f, RibbonRose, 0.24f),
    StarDustPoint(0.62f, 0.55f, 1.0f, 0.44f, RibbonCyan, 0.57f),
    StarDustPoint(0.39f, 0.58f, 0.9f, 0.40f, RibbonRose, 0.91f),
    StarDustPoint(0.19f, 0.71f, 1.1f, 0.38f, RibbonViolet, 0.31f)
)

/**
 * Precomputed parametric paths and reusable scratch Path objects keyed strictly
 * to viewport dimensions so every draw frame performs zero heap allocations.
 */
private class SplashGeometryCache(
    val width: Float,
    val height: Float,
    val density: Float
) {
    val cx: Float = width * 0.5f
    val ribbonCy: Float = height * 0.44f
    val ribbonWidth: Float = min(width * 0.72f, height * 0.44f).coerceAtMost(330f * density)
    val a: Float = ribbonWidth * 0.5f
    val b: Float = a * 0.68f
    val baseStroke: Float = ribbonWidth * 0.084f

    // Primary lemniscate figure-eight (origin at top-left/bottom-right center crossover)
    val fullRibbonPath = Path()
    val fullRibbonMeasure = PathMeasure()
    val fullRibbonLength: Float

    // Inner twisted glass counter-strands for 3D refracted ribbon illusion
    val innerStrandAPath = Path()
    val innerStrandAMeasure = PathMeasure()
    val innerStrandALength: Float

    val innerStrandBPath = Path()
    val innerStrandBMeasure = PathMeasure()
    val innerStrandBLength: Float

    // Front crossover bridge (top-left -> bottom-right) rendered over back diagonal
    val frontBridgePath = Path()
    val frontBridgeMeasure = PathMeasure()
    val frontBridgeLength: Float

    // Secondary sweeping orbital wisps matching logo silhouette
    val upperRightWispPath = Path()
    val upperRightWispMeasure = PathMeasure()
    val upperRightWispLength: Float

    val lowerLeftWispPath = Path()
    val lowerLeftWispMeasure = PathMeasure()
    val lowerLeftWispLength: Float

    // 4 signature specular flare anchor positions matching nova_logo_art.png
    val leftCrownFlare: Offset
    val rightCrestFlare: Offset
    val lowerLeftFlare: Offset
    val lowerRightCyanFlare: Offset

    // Reusable zero-allocation scratch paths for PathMeasure.getSegment
    val scratchPathA = Path()
    val scratchPathB = Path()
    val scratchPathC = Path()

    // Wordmark metrics
    val wordmarkCenterY: Float = ribbonCy + b * 0.62f + ribbonWidth * 0.255f
    val wordmarkHeight: Float = (ribbonWidth * 0.145f).coerceIn(24f * density, 46f * density)
    val wordmarkStroke: Float = wordmarkHeight * 0.095f
    val wordmarkBaseWidth: Float = ribbonWidth * 0.66f

    // Ambient gradient brushes cached for viewport
    val canvasBgBrush = Brush.radialGradient(
        colorStops = arrayOf(
            0.0f to CosmicCoreBloom,
            0.48f to CosmicMidnightBg,
            1.0f to CosmicCornerDark
        ),
        center = Offset(cx, ribbonCy),
        radius = maxOf(width, height) * 0.72f
    )

    val outerAuraBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to RibbonCobalt,
            0.30f to RibbonViolet,
            0.52f to RibbonMagenta,
            0.78f to RibbonCyan,
            1.0f to RibbonCobalt
        ),
        start = Offset(cx - a * 1.1f, ribbonCy - b * 0.75f),
        end = Offset(cx + a * 1.1f, ribbonCy + b * 0.75f)
    )

    val glassBodyBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to RibbonIceBlue,
            0.24f to RibbonCobalt,
            0.48f to RibbonViolet,
            0.72f to RibbonMagenta,
            1.0f to RibbonCyan
        ),
        start = Offset(cx - a * 1.05f, ribbonCy - b * 0.85f),
        end = Offset(cx + a * 1.05f, ribbonCy + b * 0.85f)
    )

    val innerStrandABrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to SpecularWhite,
            0.28f to RibbonIceBlue,
            0.56f to RibbonRose,
            0.82f to RibbonAquaBright,
            1.0f to RibbonCyan
        ),
        start = Offset(cx - a, ribbonCy - b * 0.7f),
        end = Offset(cx + a, ribbonCy + b * 0.7f)
    )

    val innerStrandBBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to RibbonMagenta,
            0.35f to RibbonViolet,
            0.65f to RibbonCobalt,
            1.0f to RibbonCyan
        ),
        start = Offset(cx - a, ribbonCy + b * 0.7f),
        end = Offset(cx + a, ribbonCy - b * 0.7f)
    )

    val frontBridgeBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to RibbonIceBlue,
            0.38f to RibbonViolet,
            0.76f to RibbonCobalt,
            1.0f to RibbonCyan
        ),
        start = Offset(cx - a * 0.44f, ribbonCy - b * 0.44f),
        end = Offset(cx + a * 0.44f, ribbonCy + b * 0.44f)
    )

    init {
        val steps = 220
        val twoPi = (PI * 2.0).toFloat()

        fun lemniscatePoint(theta: Float): Offset {
            val s = sin(theta.toDouble()).toFloat()
            val c = cos(theta.toDouble()).toFloat()
            val denom = 1f + s * s
            return Offset(
                x = cx + (a * c) / denom,
                y = ribbonCy + (b * s * c) / denom
            )
        }

        fun normalOffset(theta: Float, magnitude: Float): Offset {
            val eps = 0.01f
            val p1 = lemniscatePoint(theta - eps)
            val p2 = lemniscatePoint(theta + eps)
            val tx = p2.x - p1.x
            val ty = p2.y - p1.y
            val len = sqrt(tx * tx + ty * ty).coerceAtLeast(0.001f)
            return Offset(-ty / len * magnitude, tx / len * magnitude)
        }

        // Start main curve at center crossover (theta = PI/2) for symmetrical liquid ignite
        val startTheta = (PI * 0.5).toFloat()
        for (i in 0..steps) {
            val theta = startTheta + (i.toFloat() / steps) * twoPi
            val p = lemniscatePoint(theta)
            val nA = normalOffset(theta, baseStroke * 0.42f * sin((theta * 2f + 0.35f).toDouble()).toFloat())
            val nB = normalOffset(theta, baseStroke * 0.36f * sin((theta * 2f - 1.05f).toDouble()).toFloat())
            if (i == 0) {
                fullRibbonPath.moveTo(p.x, p.y)
                innerStrandAPath.moveTo(p.x + nA.x, p.y + nA.y)
                innerStrandBPath.moveTo(p.x + nB.x, p.y + nB.y)
            } else {
                fullRibbonPath.lineTo(p.x, p.y)
                innerStrandAPath.lineTo(p.x + nA.x, p.y + nA.y)
                innerStrandBPath.lineTo(p.x + nB.x, p.y + nB.y)
            }
        }
        fullRibbonPath.close()
        innerStrandAPath.close()
        innerStrandBPath.close()

        fullRibbonMeasure.setPath(fullRibbonPath, false)
        fullRibbonLength = fullRibbonMeasure.length
        innerStrandAMeasure.setPath(innerStrandAPath, false)
        innerStrandALength = innerStrandAMeasure.length
        innerStrandBMeasure.setPath(innerStrandBPath, false)
        innerStrandBLength = innerStrandBMeasure.length

        // Front crossover bridge (bottom-right -> center -> top-left diagonal)
        val bridgeSpan = 0.44f
        val bridgeSteps = 32
        for (i in 0..bridgeSteps) {
            val frac = i.toFloat() / bridgeSteps
            val theta = (PI * 0.5).toFloat() - bridgeSpan + frac * (bridgeSpan * 2f)
            val p = lemniscatePoint(theta)
            if (i == 0) frontBridgePath.moveTo(p.x, p.y) else frontBridgePath.lineTo(p.x, p.y)
        }
        frontBridgeMeasure.setPath(frontBridgePath, false)
        frontBridgeLength = frontBridgeMeasure.length

        // Upper-right sweeping cobalt orbital arc curling beyond the right lobe
        upperRightWispPath.moveTo(cx + a * 0.28f, ribbonCy - b * 0.48f)
        upperRightWispPath.cubicTo(
            cx + a * 0.85f, ribbonCy - b * 1.18f,
            cx + a * 1.48f, ribbonCy - b * 0.42f,
            cx + a * 0.92f, ribbonCy + b * 0.42f
        )
        upperRightWispMeasure.setPath(upperRightWispPath, false)
        upperRightWispLength = upperRightWispMeasure.length

        // Lower-left swirling magenta-violet orbital ribbon arcing under NOVA
        lowerLeftWispPath.moveTo(cx - a * 0.55f, ribbonCy + b * 0.36f)
        lowerLeftWispPath.cubicTo(
            cx - a * 1.38f, ribbonCy + b * 0.52f,
            cx - a * 1.16f, ribbonCy + b * 1.24f,
            cx + a * 0.14f, wordmarkCenterY + wordmarkHeight * 0.92f
        )
        lowerLeftWispMeasure.setPath(lowerLeftWispPath, false)
        lowerLeftWispLength = lowerLeftWispMeasure.length

        // 4 signature flare coordinates matching the bundled NOVA logo
        leftCrownFlare = lemniscatePoint((PI * 0.78).toFloat())
        lowerLeftFlare = lemniscatePoint((PI * 1.26).toFloat())
        rightCrestFlare = lemniscatePoint((PI * 1.78).toFloat())
        lowerRightCyanFlare = lemniscatePoint((PI * 0.24).toFloat())
    }
}

/**
 * Full-screen dynamic Compose vector launch portal replacing the static PNG box shutter.
 * Syncs with the native #03041A launch window and reports [onPortalFrame] so the live
 * Home/Universe layer underneath can perform its subtle GPU soft-scale settle (0.97 -> 1.00).
 */
@Composable
fun NovaVectorSplashPortal(
    onHomeScaleChange: (Float) -> Unit,
    onInteractiveChange: (Boolean) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tierConfig = LocalNovaTier.current
    val isSimplified = tierConfig.effectiveMotionTier == PerformanceTier.ECO_VAULT
    val durationMs = if (isSimplified) {
        SplashTimeline.SIMPLIFIED_DURATION_MS
    } else {
        SplashTimeline.COLD_START_DURATION_MS
    }

    val clock = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val appNameDesc = stringResource(R.string.app_name)

    // Ensure sending the app to background mid-splash completes the gate cleanly
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && clock.value < 1f) {
                SplashColdStartGate.markCompleted()
                onHomeScaleChange(1f)
                onInteractiveChange(true)
                onFinished()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Drive single monotonic 0f..1f launch clock
    LaunchedEffect(durationMs) {
        clock.snapTo(0f)
        clock.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = durationMs, easing = LinearEasing)
        )
        SplashColdStartGate.markCompleted()
        onHomeScaleChange(1f)
        onInteractiveChange(true)
        onFinished()
    }

    val frame = SplashTimeline.sample(clock.value, isSimplified = isSimplified)

    // Push live Home GPU settle scale and touch pass-through state without relayout
    LaunchedEffect(frame.homeScale, frame.isInteractivePassThrough) {
        onHomeScaleChange(frame.homeScale)
        onInteractiveChange(frame.isInteractivePassThrough)
    }

    val densityPx = LocalDensity.current.density
    val tapInteraction = remember { MutableInteractionSource() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("nova_vector_splash")
            .semantics {
                if (!frame.isInteractivePassThrough) {
                    contentDescription = appNameDesc
                }
            }
            .then(
                if (!frame.isInteractivePassThrough) {
                    Modifier.clickable(
                        interactionSource = tapInteraction,
                        indication = null
                    ) {
                        // Gentle tap-to-skip once Stage 1 ignite is underway
                        if (clock.value >= SplashTimeline.SKIP_ALLOWED_START &&
                            clock.value < SplashTimeline.EXIT_STAGE_START
                        ) {
                            scope.launch {
                                clock.snapTo(SplashTimeline.EXIT_STAGE_START)
                                clock.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = SplashTimeline.SKIP_ACCEL_DURATION_MS,
                                        easing = LinearEasing
                                    )
                                )
                                SplashColdStartGate.markCompleted()
                                onHomeScaleChange(1f)
                                onInteractiveChange(true)
                                onFinished()
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
            .graphicsLayer {
                alpha = frame.splashAlpha
                scaleX = frame.splashScale
                scaleY = frame.splashScale
            }
    ) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }.coerceAtLeast(1f)
        val heightPx = with(LocalDensity.current) { maxHeight.toPx() }.coerceAtLeast(1f)
        val geo = remember(widthPx, heightPx, densityPx) {
            SplashGeometryCache(width = widthPx, height = heightPx, density = densityPx)
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCosmicBackground(geo, frame)

            if (!isSimplified) {
                drawStarDust(frame)
                drawOrbitalWisps(geo, frame)
                drawFloorHalo(geo, frame)
            }

            drawInfinityRibbon(geo, frame, tierConfig.activeTier, isSimplified)

            if (!isSimplified && frame.flareIntensity > 0.01f) {
                drawSpecularFlares(geo, frame)
            }

            if (frame.wordmarkAlpha > 0.005f) {
                drawNovaWordmark(geo, frame, densityPx)
            }
        }
    }
}

private fun DrawScope.drawCosmicBackground(geo: SplashGeometryCache, frame: SplashFrameState) {
    // Seamless base matching native OS launch window (#03041A)
    drawRect(color = CosmicMidnightBg)
    drawRect(brush = geo.canvasBgBrush)

    // Soft ambient bloom directly behind the infinity ribbon core
    if (frame.haloProgress > 0.005f) {
        val radius = geo.ribbonWidth * (0.72f + 0.16f * frame.haloProgress)
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to CosmicCoreBright.copy(alpha = 0.62f * frame.haloProgress),
                    0.42f to RibbonViolet.copy(alpha = 0.14f * frame.haloProgress),
                    0.75f to RibbonCobalt.copy(alpha = 0.06f * frame.haloProgress),
                    1.0f to Color.Transparent
                ),
                center = Offset(geo.cx, geo.ribbonCy),
                radius = radius
            ),
            radius = radius,
            center = Offset(geo.cx, geo.ribbonCy)
        )
    }
}

private fun DrawScope.drawStarDust(frame: SplashFrameState) {
    if (frame.dustAlpha <= 0.01f) return
    val phase = frame.energySweepPhase * (PI * 2.0).toFloat()
    for (pt in DeterministicDustPoints) {
        val breathe = 0.62f + 0.38f * sin((phase + pt.phaseOffset * 6.28f).toDouble()).toFloat()
        val a = (pt.baseAlpha * breathe * frame.dustAlpha).coerceIn(0f, 1f)
        if (a <= 0.01f) continue
        drawCircle(
            color = pt.color.copy(alpha = a),
            radius = pt.radiusDp.dp.toPx(),
            center = Offset(size.width * pt.xFraction, size.height * pt.yFraction)
        )
    }
}

private fun DrawScope.drawOrbitalWisps(geo: SplashGeometryCache, frame: SplashFrameState) {
    val p = frame.wispProgress
    if (p <= 0.01f) return

    // Upper-right cobalt orbital wisp
    geo.scratchPathA.reset()
    geo.upperRightWispMeasure.getSegment(0f, geo.upperRightWispLength * p, geo.scratchPathA, true)
    drawPath(
        path = geo.scratchPathA,
        brush = Brush.linearGradient(
            listOf(RibbonCobalt.copy(alpha = 0.05f), RibbonCobalt.copy(alpha = 0.34f * p), RibbonCyan.copy(alpha = 0.18f * p)),
            start = Offset(geo.cx + geo.a * 0.25f, geo.ribbonCy - geo.b * 0.85f),
            end = Offset(geo.cx + geo.a * 1.25f, geo.ribbonCy + geo.b * 0.35f)
        ),
        style = Stroke(width = geo.baseStroke * 0.72f, cap = StrokeCap.Round)
    )
    drawPath(
        path = geo.scratchPathA,
        color = RibbonIceBlue.copy(alpha = 0.38f * p),
        style = Stroke(width = geo.baseStroke * 0.14f, cap = StrokeCap.Round)
    )

    // Lower-left swirling magenta-violet orbital ribbon
    geo.scratchPathB.reset()
    geo.lowerLeftWispMeasure.getSegment(0f, geo.lowerLeftWispLength * p, geo.scratchPathB, true)
    drawPath(
        path = geo.scratchPathB,
        brush = Brush.linearGradient(
            listOf(RibbonViolet.copy(alpha = 0.08f), RibbonMagenta.copy(alpha = 0.30f * p), RibbonCobalt.copy(alpha = 0.04f)),
            start = Offset(geo.cx - geo.a * 1.15f, geo.ribbonCy + geo.b * 0.35f),
            end = Offset(geo.cx + geo.a * 0.2f, geo.wordmarkCenterY + geo.wordmarkHeight)
        ),
        style = Stroke(width = geo.baseStroke * 0.65f, cap = StrokeCap.Round)
    )
    drawPath(
        path = geo.scratchPathB,
        color = RibbonRose.copy(alpha = 0.34f * p),
        style = Stroke(width = geo.baseStroke * 0.12f, cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawFloorHalo(geo: SplashGeometryCache, frame: SplashFrameState) {
    val glowAlpha = (frame.wispProgress * 0.55f + frame.wordmarkAlpha * 0.45f).coerceIn(0f, 1f)
    if (glowAlpha <= 0.01f) return
    val haloY = geo.wordmarkCenterY + geo.wordmarkHeight * 0.88f
    val haloWidth = geo.wordmarkBaseWidth * 1.55f
    val haloHeight = geo.wordmarkHeight * 0.95f
    drawOval(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to RibbonMagenta.copy(alpha = 0.28f * glowAlpha),
                0.45f to RibbonViolet.copy(alpha = 0.15f * glowAlpha),
                0.78f to RibbonCobalt.copy(alpha = 0.07f * glowAlpha),
                1.0f to Color.Transparent
            ),
            center = Offset(geo.cx, haloY),
            radius = haloWidth * 0.5f
        ),
        topLeft = Offset(geo.cx - haloWidth * 0.5f, haloY - haloHeight * 0.5f),
        size = Size(haloWidth, haloHeight)
    )
}

private fun DrawScope.drawInfinityRibbon(
    geo: SplashGeometryCache,
    frame: SplashFrameState,
    activeTier: PerformanceTier,
    isSimplified: Boolean
) {
    val drawP = frame.ribbonDrawProgress
    if (drawP <= 0.002f) return

    // Trim symmetrically out from center crossover for dramatic dual-head ignite
    val fullLen = geo.fullRibbonLength
    val halfSpan = (fullLen * 0.5f) * drawP
    val seg = geo.scratchPathA
    seg.reset()
    if (drawP >= 0.996f) {
        seg.addPath(geo.fullRibbonPath)
    } else {
        geo.fullRibbonMeasure.getSegment(0f, halfSpan, seg, true)
        geo.scratchPathB.reset()
        geo.fullRibbonMeasure.getSegment((fullLen - halfSpan).coerceAtLeast(0f), fullLen, geo.scratchPathB, true)
        seg.addPath(geo.scratchPathB)
    }

    val stroke = geo.baseStroke

    // Layered soft neon bloom (stacked alpha strokes, zero runtime blur stall)
    if (!isSimplified) {
        val auraScale = if (activeTier == PerformanceTier.APEX) 1.0f else 0.72f
        drawPath(
            path = seg,
            brush = geo.outerAuraBrush,
            alpha = 0.11f * auraScale,
            style = Stroke(width = stroke * 3.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = seg,
            brush = geo.outerAuraBrush,
            alpha = 0.22f * auraScale,
            style = Stroke(width = stroke * 1.95f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = seg,
            brush = geo.outerAuraBrush,
            alpha = 0.42f,
            style = Stroke(width = stroke * 1.25f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    } else {
        drawPath(
            path = seg,
            brush = geo.outerAuraBrush,
            alpha = 0.22f,
            style = Stroke(width = stroke * 1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }

    // Translucent 3D glass body
    drawPath(
        path = seg,
        brush = geo.glassBodyBrush,
        alpha = if (isSimplified) 0.90f else 0.86f,
        style = Stroke(width = stroke * 0.86f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )

    // Secondary twisted inner glass strands (Apex & Adaptive)
    if (!isSimplified) {
        val innerP = (drawP * 1.05f - 0.05f).coerceIn(0f, 1f)
        if (innerP > 0.02f) {
            trimSymmetric(geo.innerStrandAMeasure, geo.innerStrandALength, geo.innerStrandAPath, innerP, geo.scratchPathB, geo.scratchPathC)
            drawPath(
                path = geo.scratchPathB,
                brush = geo.innerStrandABrush,
                alpha = 0.72f,
                style = Stroke(width = stroke * 0.24f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            if (activeTier == PerformanceTier.APEX) {
                trimSymmetric(geo.innerStrandBMeasure, geo.innerStrandBLength, geo.innerStrandBPath, innerP, geo.scratchPathB, geo.scratchPathC)
                drawPath(
                    path = geo.scratchPathB,
                    brush = geo.innerStrandBBrush,
                    alpha = 0.56f,
                    style = Stroke(width = stroke * 0.18f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
    }

    // Crisp rim sheen
    drawPath(
        path = seg,
        brush = geo.innerStrandABrush,
        alpha = if (isSimplified) 0.42f else 0.52f,
        style = Stroke(width = stroke * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )

    // Depth-ordered front diagonal crossover bridge (top-left -> bottom-right over back band)
    if (drawP > 0.12f) {
        val bridgeAlpha = ((drawP - 0.12f) / 0.22f).coerceIn(0f, 1f)
        // Subtle dark cushion creates genuine 3D overlap shadow where the glass ribbon twists over
        drawPath(
            path = geo.frontBridgePath,
            color = CosmicMidnightBg.copy(alpha = 0.68f * bridgeAlpha),
            style = Stroke(width = stroke * 1.08f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = geo.frontBridgePath,
            brush = geo.frontBridgeBrush,
            alpha = 0.94f * bridgeAlpha,
            style = Stroke(width = stroke * 0.80f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = geo.frontBridgePath,
            brush = Brush.linearGradient(
                listOf(SpecularWhite.copy(alpha = 0.78f * bridgeAlpha), RibbonAquaBright.copy(alpha = 0.45f * bridgeAlpha)),
                start = Offset(geo.cx - geo.a * 0.42f, geo.ribbonCy - geo.b * 0.42f),
                end = Offset(geo.cx + geo.a * 0.42f, geo.ribbonCy + geo.b * 0.42f)
            ),
            style = Stroke(width = stroke * 0.15f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }

    // Traveling cyan -> violet -> magenta energy pulse along the completed loop (Stage 2)
    if (!isSimplified && frame.energySweepPhase > 0.01f && drawP > 0.55f) {
        val pulseAlpha = sin((frame.energySweepPhase * PI).toDouble()).toFloat().coerceIn(0f, 1f)
        val pulseLen = fullLen * 0.20f
        val head = (frame.energySweepPhase * fullLen * 1.15f) % fullLen
        val tail = head - pulseLen

        geo.scratchPathB.reset()
        if (tail >= 0f) {
            geo.fullRibbonMeasure.getSegment(tail, head, geo.scratchPathB, true)
        } else {
            geo.fullRibbonMeasure.getSegment(fullLen + tail, fullLen, geo.scratchPathB, true)
            geo.scratchPathC.reset()
            geo.fullRibbonMeasure.getSegment(0f, head, geo.scratchPathC, true)
            geo.scratchPathB.addPath(geo.scratchPathC)
        }

        drawPath(
            path = geo.scratchPathB,
            color = RibbonCyan.copy(alpha = 0.36f * pulseAlpha),
            style = Stroke(width = stroke * 1.55f, cap = StrokeCap.Round)
        )
        drawPath(
            path = geo.scratchPathB,
            color = SpecularWhite.copy(alpha = 0.76f * pulseAlpha),
            style = Stroke(width = stroke * 0.20f, cap = StrokeCap.Round)
        )
    }
}

private fun trimSymmetric(
    measure: PathMeasure,
    totalLen: Float,
    fullPath: Path,
    progress: Float,
    outPath: Path,
    scratch: Path
) {
    outPath.reset()
    if (progress >= 0.996f) {
        outPath.addPath(fullPath)
        return
    }
    val halfSpan = totalLen * 0.5f * progress
    measure.getSegment(0f, halfSpan, outPath, true)
    scratch.reset()
    measure.getSegment((totalLen - halfSpan).coerceAtLeast(0f), totalLen, scratch, true)
    outPath.addPath(scratch)
}

private fun DrawScope.drawSpecularFlares(geo: SplashGeometryCache, frame: SplashFrameState) {
    val intensity = frame.flareIntensity
    // 4 signature crest flares matching the bundled NOVA artwork
    drawCrestFlare(geo.leftCrownFlare, geo.ribbonWidth * 0.14f, SpecularWhite, RibbonIceBlue, 0.92f * intensity)
    drawCrestFlare(geo.rightCrestFlare, geo.ribbonWidth * 0.13f, SpecularWhite, RibbonMagenta, 0.88f * intensity)
    drawCrestFlare(geo.lowerLeftFlare, geo.ribbonWidth * 0.10f, SpecularWhite, RibbonRose, 0.68f * intensity)
    drawCrestFlare(geo.lowerRightCyanFlare, geo.ribbonWidth * 0.16f, SpecularWhite, RibbonCyan, 0.96f * intensity)
}

private fun DrawScope.drawCrestFlare(
    center: Offset,
    radius: Float,
    coreColor: Color,
    haloColor: Color,
    alpha: Float
) {
    if (alpha <= 0.01f) return
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.0f to coreColor.copy(alpha = 0.92f * alpha),
                0.22f to haloColor.copy(alpha = 0.58f * alpha),
                0.55f to haloColor.copy(alpha = 0.16f * alpha),
                1.0f to Color.Transparent
            ),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
    // Subtle crisp crossed starlight glint
    val arm = radius * 0.58f
    val glintStroke = (radius * 0.045f).coerceAtLeast(1f)
    drawLine(
        color = coreColor.copy(alpha = 0.72f * alpha),
        start = Offset(center.x - arm, center.y),
        end = Offset(center.x + arm, center.y),
        strokeWidth = glintStroke,
        cap = StrokeCap.Round
    )
    drawLine(
        color = coreColor.copy(alpha = 0.55f * alpha),
        start = Offset(center.x, center.y - arm * 0.72f),
        end = Offset(center.x, center.y + arm * 0.72f),
        strokeWidth = glintStroke,
        cap = StrokeCap.Round
    )
}

/**
 * Custom geometric uppercase "NOVA" wordmark matching the exact iconic letterforms
 * of the logo: open N, geometric O, pointed V, and crossbar-less inverted chevron A (Λ).
 */
private fun DrawScope.drawNovaWordmark(
    geo: SplashGeometryCache,
    frame: SplashFrameState,
    densityPx: Float
) {
    val alpha = frame.wordmarkAlpha.coerceIn(0f, 1f)
    val h = geo.wordmarkHeight
    val strokeW = geo.wordmarkStroke
    val glyphW = h * 0.98f
    val trackingScale = 0.86f + 0.14f * frame.wordmarkTrackingFactor
    val totalW = geo.wordmarkBaseWidth * trackingScale
    val gap = ((totalW - glyphW * 4f) / 3f).coerceAtLeast(glyphW * 0.25f)
    val actualW = glyphW * 4f + gap * 3f
    val startX = geo.cx - actualW * 0.5f
    val glideY = frame.wordmarkOffsetFactor * (10f * densityPx)
    val topY = geo.wordmarkCenterY - h * 0.5f + glideY
    val bottomY = topY + h
    val color = SpecularWhite.copy(alpha = alpha)

    val sharpStroke = Stroke(width = strokeW, cap = StrokeCap.Square, join = StrokeJoin.Miter)
    val path = geo.scratchPathA

    // Subtle soft white halo behind the wordmark for airy luminance on cosmic indigo
    val glowStroke = Stroke(width = strokeW * 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val glowColor = RibbonIceBlue.copy(alpha = 0.14f * alpha)

    // N
    var x = startX
    path.reset()
    path.moveTo(x, bottomY)
    path.lineTo(x, topY)
    path.lineTo(x + glyphW, bottomY)
    path.lineTo(x + glyphW, topY)
    drawPath(path, glowColor, style = glowStroke)
    drawPath(path, color, style = sharpStroke)

    // O
    x += glyphW + gap
    val oCenter = Offset(x + glyphW * 0.5f, (topY + bottomY) * 0.5f)
    val oRadius = h * 0.50f
    drawOval(
        color = glowColor,
        topLeft = Offset(oCenter.x - glyphW * 0.5f, oCenter.y - oRadius),
        size = Size(glyphW, oRadius * 2f),
        style = glowStroke
    )
    drawOval(
        color = color,
        topLeft = Offset(oCenter.x - glyphW * 0.5f, oCenter.y - oRadius),
        size = Size(glyphW, oRadius * 2f),
        style = sharpStroke
    )

    // V
    x += glyphW + gap
    path.reset()
    path.moveTo(x, topY)
    path.lineTo(x + glyphW * 0.5f, bottomY)
    path.lineTo(x + glyphW, topY)
    drawPath(path, glowColor, style = glowStroke)
    drawPath(path, color, style = sharpStroke)

    // A (signature crossbar-less inverted chevron Λ mirroring V)
    x += glyphW + gap
    path.reset()
    path.moveTo(x, bottomY)
    path.lineTo(x + glyphW * 0.5f, topY)
    path.lineTo(x + glyphW, bottomY)
    drawPath(path, glowColor, style = glowStroke)
    drawPath(path, color, style = sharpStroke)
}
