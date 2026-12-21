package com.example.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.PerformanceTier

// Exact artwork-sampled launch palette (matches adaptive icon background #010028 & nova_logo_art.png corners)
private val LaunchMidnightNavy = Color(0xFF010028)
private val LaunchOuterVignette = Color(0xFF000116)
private val HaloDeepIndigo = Color(0xFF0B1058)
private val HaloCosmicViolet = Color(0xFF3A147A)
private val HaloCyanKiss = Color(0xFF0A4E7A)

private val SweepCyan = Color(0xFF00E5FF)
private val SweepWhite = Color(0xFFFFFFFF)
private val SweepMagenta = Color(0xFFFF2A9D)

/**
 * Seamless 0.8s flagship launch portal built directly around the authentic NOVA logo artwork.
 * Blends invisibly out of the #010028 native OS splash window with:
 *   1. Soft breathing navy-violet-cyan ambient halo behind the mark
 *   2. Exact original NOVA artwork with feathered edge masking (zero visible square border)
 *   3. Soft diagonal specular light sweep gliding strictly across the 3D glass infinity ribbon
 *   4. Silky cross-scale dissolve into the already-mounted live app shell
 */
@Composable
fun NovaLogoSplashPortal(
    onHomeScaleChange: (Float) -> Unit,
    onInteractiveChange: (Boolean) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tierConfig = LocalNovaTier.current
    val isSimplified = tierConfig.effectiveMotionTier == PerformanceTier.ECO_VAULT || !tierConfig.allowAuroraGlow
    val durationMs = if (isSimplified) {
        SplashTimeline.SIMPLIFIED_DURATION_MS
    } else {
        SplashTimeline.COLD_START_DURATION_MS
    }

    val clock = remember { Animatable(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val appNameDesc = stringResource(R.string.app_name)
    val logoPainter = painterResource(id = R.drawable.nova_logo_art)

    // Reusable layer paint prevents per-frame allocation during light-sweep compositing
    val sweepLayerPaint = remember { Paint().apply { blendMode = BlendMode.Screen } }

    // If backgrounded mid-launch, mark gate completed so returning never shows a stuck overlay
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

    // Single monotonic launch clock driving every GPU layer in lockstep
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

    LaunchedEffect(frame.homeScale, frame.isInteractivePassThrough) {
        onHomeScaleChange(frame.homeScale)
        onInteractiveChange(frame.isInteractivePassThrough)
    }

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .testTag("nova_logo_splash")
            .semantics {
                if (!frame.isInteractivePassThrough) {
                    contentDescription = appNameDesc
                }
            }
    ) {
        val logoSize = min(maxWidth * 0.78f, maxHeight * 0.44f).coerceIn(220.dp, 360.dp)

        // 1. Icon-matched deep midnight-navy backdrop with soft outer vignette dissolving into live app
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = frame.backdropAlpha }
        ) {
            drawRect(color = LaunchMidnightNavy)
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to LaunchMidnightNavy.copy(alpha = 0f),
                        0.58f to LaunchMidnightNavy.copy(alpha = 0.25f),
                        1.0f to LaunchOuterVignette.copy(alpha = 0.85f)
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.47f),
                    radius = maxOf(size.width, size.height) * 0.72f
                )
            )
        }

        // 2. Ambient navy-violet-cyan halo breathing behind the authentic glass ribbon
        Canvas(
            modifier = Modifier
                .size(logoSize * 1.65f)
                .graphicsLayer {
                    alpha = frame.haloAlpha
                    scaleX = frame.haloScale
                    scaleY = frame.haloScale
                }
        ) {
            val haloCenter = Offset(size.width * 0.5f, size.height * 0.46f)
            val maxR = size.minDimension * 0.50f
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to HaloCyanKiss.copy(alpha = 0.46f),
                        0.32f to HaloCosmicViolet.copy(alpha = 0.42f),
                        0.66f to HaloDeepIndigo.copy(alpha = 0.30f),
                        1.0f to Color.Transparent
                    ),
                    center = haloCenter,
                    radius = maxR
                ),
                radius = maxR,
                center = haloCenter
            )
        }

        // 3. Authentic NOVA hero artwork + seamless edge feathering + glass ribbon light sweep
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(logoSize)
                .graphicsLayer {
                    alpha = frame.logoAlpha
                    scaleX = frame.logoScale
                    scaleY = frame.logoScale
                }
        ) {
            // Feathered real artwork: offscreen DstIn edge masks dissolve slightly brighter PNG borders
            // seamlessly into #010028 while keeping 100% brightness across the ribbon & NOVA typography
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            ) {
                Image(
                    painter = logoPainter,
                    contentDescription = appNameDesc,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val edgeX = 0.14f
                    val edgeY = 0.14f

                    // Horizontal seamless edge fade (left + right 14%)
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.0f to Color.Transparent,
                            edgeX to Color.Black,
                            (1f - edgeX) to Color.Black,
                            1.0f to Color.Transparent,
                            startX = 0f,
                            endX = w
                        ),
                        blendMode = BlendMode.DstIn
                    )
                    // Vertical seamless edge fade (top + bottom 14%)
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            edgeY to Color.Black,
                            (1f - edgeY) to Color.Black,
                            1.0f to Color.Transparent,
                            startY = 0f,
                            endY = h
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
            }

            // 4. Soft diagonal specular light sweep masked strictly over the 3D glass infinity ribbon
            if (!isSimplified && frame.sweepAlpha > 0.005f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val bounds = Rect(Offset.Zero, size)

                    drawContext.canvas.saveLayer(bounds, sweepLayerPaint)

                    // Moving angled sheen band traveling upper-left -> lower-right across the ribbon
                    val bandSpan = w * 0.42f
                    val startX = -w * 0.35f + frame.sweepProgress * (w * 1.65f)
                    val shearY = h * 0.28f
                    drawRect(
                        brush = Brush.linearGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.26f to SweepCyan.copy(alpha = frame.sweepAlpha * 0.55f),
                                0.50f to SweepWhite.copy(alpha = frame.sweepAlpha),
                                0.74f to SweepMagenta.copy(alpha = frame.sweepAlpha * 0.52f),
                                1.0f to Color.Transparent
                            ),
                            start = Offset(startX - bandSpan * 0.5f, h * 0.16f - shearY * 0.3f),
                            end = Offset(startX + bandSpan * 0.5f, h * 0.72f + shearY * 0.3f)
                        ),
                        size = size
                    )

                    // Soft elliptical DstIn mask locked strictly to the glass infinity ribbon region
                    // (keeps dark space corners & crisp white NOVA lettering untouched)
                    val ribbonCenter = Offset(w * 0.50f, h * 0.43f)
                    withTransform({
                        translate(left = ribbonCenter.x, top = ribbonCenter.y)
                        scale(scaleX = 1.0f, scaleY = 0.62f, pivot = Offset.Zero)
                    }) {
                        val maskRadius = w * 0.47f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Black,
                                    0.58f to Color.Black,
                                    0.86f to Color.Black.copy(alpha = 0.42f),
                                    1.0f to Color.Transparent
                                ),
                                center = Offset.Zero,
                                radius = maskRadius
                            ),
                            radius = maskRadius,
                            center = Offset.Zero,
                            blendMode = BlendMode.DstIn
                        )
                    }

                    drawContext.canvas.restore()
                }
            }
        }
    }
}
