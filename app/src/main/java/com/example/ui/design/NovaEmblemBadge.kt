package com.example.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.EmblemKind
import com.example.ui.theme.OutfitFontFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Crisp, infinite-DPI vector emblem badge representing each franchise's iconic identity
 * (e.g., Hidden Leaf swirl for Naruto, Straw Hat crest for One Piece, Scout Wings for AoT,
 * Cursed Spiral for JJK, or a sleek geometric monogram fallback for lesser-known titles).
 */
@Composable
fun NovaEmblemBadge(
    emblem: EmblemKind,
    monogram: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    circular: Boolean = false
) {
    val shape = if (circular) CircleShape else RoundedCornerShape((size.value * 0.30f).dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.radialGradient(
                    listOf(
                        accentColor.copy(alpha = 0.28f),
                        accentColor.copy(alpha = 0.11f),
                        Color(0xFF0E0E15)
                    )
                )
            )
            .border(1.dp, accentColor.copy(alpha = 0.45f), shape),
        contentAlignment = Alignment.Center
    ) {
        if (emblem == EmblemKind.MONOGRAM) {
            Text(
                text = monogram.take(2).ifBlank { "N" },
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.38f).coerceIn(8f, 18f).sp,
                color = accentColor,
                maxLines = 1,
                softWrap = false
            )
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding((size.value * 0.18f).dp)
            ) {
                drawEmblemGlyph(emblem, accentColor)
            }
        }
    }
}

private fun DrawScope.drawEmblemGlyph(emblem: EmblemKind, color: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.5f
    val r = minOf(w, h) * 0.44f
    val sw = (minOf(w, h) * 0.115f).coerceAtLeast(1.4f)
    val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)

    when (emblem) {
        EmblemKind.LEAF_SWIRL -> {
            // Iconic Konoha-inspired spiral + pointed leaf tail
            val swirl = Path().apply {
                moveTo(cx - r * 0.15f, cy)
                cubicTo(cx - r * 0.15f, cy - r * 0.45f, cx + r * 0.48f, cy - r * 0.45f, cx + r * 0.48f, cy + r * 0.05f)
                cubicTo(cx + r * 0.48f, cy + r * 0.62f, cx - r * 0.25f, cy + r * 0.72f, cx - r * 0.62f, cy + r * 0.28f)
                cubicTo(cx - r * 0.85f, cy - r * 0.08f, cx - r * 0.62f, cy - r * 0.68f, cx + r * 0.12f, cy - r * 0.76f)
            }
            drawPath(swirl, color, style = stroke)
            // Leaf stem + sharp crest triangle
            drawLine(color, Offset(cx + r * 0.12f, cy - r * 0.76f), Offset(cx + r * 0.82f, cy - r * 0.90f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(color, Offset(cx + r * 0.44f, cy - r * 0.36f), Offset(cx + r * 0.82f, cy - r * 0.90f), strokeWidth = sw * 0.85f, cap = StrokeCap.Round)
        }

        EmblemKind.STRAW_HAT -> {
            // Iconic domed straw hat silhouette with crimson-tinted band highlight
            val dome = Path().apply {
                moveTo(cx - r * 0.62f, cy + r * 0.18f)
                cubicTo(cx - r * 0.62f, cy - r * 0.68f, cx + r * 0.62f, cy - r * 0.68f, cx + r * 0.62f, cy + r * 0.18f)
            }
            drawPath(dome, color, style = stroke)
            // Band
            drawLine(Color(0xFFFF4D5E), Offset(cx - r * 0.56f, cy + r * 0.04f), Offset(cx + r * 0.56f, cy + r * 0.04f), strokeWidth = sw * 1.15f, cap = StrokeCap.Round)
            // Wide sweeping brim
            drawLine(color, Offset(cx - r * 0.96f, cy + r * 0.22f), Offset(cx + r * 0.96f, cy + r * 0.22f), strokeWidth = sw * 1.1f, cap = StrokeCap.Round)
        }

        EmblemKind.WINGS -> {
            // Twin swept scout wings
            val leftWing = Path().apply {
                moveTo(cx - r * 0.08f, cy + r * 0.78f)
                lineTo(cx - r * 0.88f, cy - r * 0.52f)
                lineTo(cx - r * 0.20f, cy - r * 0.16f)
                close()
            }
            val rightWing = Path().apply {
                moveTo(cx + r * 0.08f, cy + r * 0.78f)
                lineTo(cx + r * 0.88f, cy - r * 0.52f)
                lineTo(cx + r * 0.20f, cy - r * 0.16f)
                close()
            }
            drawPath(leftWing, color.copy(alpha = 0.85f))
            drawPath(rightWing, Color.White.copy(alpha = 0.90f))
        }

        EmblemKind.CURSED_SPIRAL -> {
            drawCircle(color, radius = r * 0.82f, center = Offset(cx, cy), style = stroke)
            val vortex = Path().apply {
                moveTo(cx, cy - r * 0.58f)
                cubicTo(cx + r * 0.55f, cy - r * 0.35f, cx + r * 0.45f, cy + r * 0.52f, cx - r * 0.15f, cy + r * 0.46f)
                cubicTo(cx - r * 0.45f, cy + r * 0.40f, cx - r * 0.38f, cy - r * 0.18f, cx + r * 0.06f, cy - r * 0.14f)
            }
            drawPath(vortex, color, style = stroke)
            drawCircle(color, radius = r * 0.16f, center = Offset(cx, cy))
        }

        EmblemKind.SUN_FLAME -> {
            val flame = Path().apply {
                moveTo(cx, cy - r * 0.92f)
                cubicTo(cx + r * 0.58f, cy - r * 0.32f, cx + r * 0.78f, cy + r * 0.24f, cx + r * 0.36f, cy + r * 0.74f)
                cubicTo(cx + r * 0.08f, cy + r * 0.92f, cx - r * 0.24f, cy + r * 0.90f, cx - r * 0.48f, cy + r * 0.68f)
                cubicTo(cx - r * 0.82f, cy + r * 0.26f, cx - r * 0.44f, cy - r * 0.44f, cx, cy - r * 0.92f)
            }
            drawPath(flame, color, style = stroke)
            drawCircle(color.copy(alpha = 0.85f), radius = r * 0.24f, center = Offset(cx, cy + r * 0.24f))
        }

        EmblemKind.DRAGON_STAR -> {
            drawCircle(color, radius = r * 0.86f, center = Offset(cx, cy), style = stroke)
            drawStar(cx, cy, r * 0.46f, r * 0.20f, 5, Color(0xFFFF4D5E))
        }

        EmblemKind.BLADE_CRESCENT -> {
            val blade = Path().apply {
                moveTo(cx - r * 0.72f, cy + r * 0.76f)
                cubicTo(cx - r * 0.20f, cy - r * 0.15f, cx + r * 0.25f, cy - r * 0.58f, cx + r * 0.84f, cy - r * 0.86f)
                cubicTo(cx + r * 0.42f, cy - r * 0.08f, cx - r * 0.05f, cy + r * 0.45f, cx - r * 0.72f, cy + r * 0.76f)
            }
            drawPath(blade, color)
        }

        EmblemKind.BOLT_SHIELD -> {
            val shield = Path().apply {
                moveTo(cx, cy - r * 0.86f)
                lineTo(cx + r * 0.76f, cy - r * 0.44f)
                lineTo(cx + r * 0.60f, cy + r * 0.44f)
                lineTo(cx, cy + r * 0.88f)
                lineTo(cx - r * 0.60f, cy + r * 0.44f)
                lineTo(cx - r * 0.76f, cy - r * 0.44f)
                close()
            }
            drawPath(shield, color, style = stroke)
            val bolt = Path().apply {
                moveTo(cx + r * 0.12f, cy - r * 0.42f)
                lineTo(cx - r * 0.20f, cy + r * 0.04f)
                lineTo(cx + r * 0.10f, cy + r * 0.04f)
                lineTo(cx - r * 0.14f, cy + r * 0.44f)
            }
            drawPath(bolt, color, style = stroke)
        }

        EmblemKind.DIAMOND_STAR -> {
            val diamond = Path().apply {
                moveTo(cx, cy - r * 0.90f)
                lineTo(cx + r * 0.82f, cy)
                lineTo(cx, cy + r * 0.90f)
                lineTo(cx - r * 0.82f, cy)
                close()
            }
            drawPath(diamond, color, style = stroke)
            drawCircle(color, radius = r * 0.22f, center = Offset(cx, cy))
        }

        EmblemKind.APPLE_INK -> {
            drawCircle(color, radius = r * 0.56f, center = Offset(cx - r * 0.20f, cy + r * 0.14f))
            drawCircle(color, radius = r * 0.56f, center = Offset(cx + r * 0.20f, cy + r * 0.14f))
            drawLine(color, Offset(cx, cy - r * 0.34f), Offset(cx + r * 0.18f, cy - r * 0.82f), strokeWidth = sw, cap = StrokeCap.Round)
        }

        EmblemKind.TRANS_CIRCLE -> {
            drawCircle(color, radius = r * 0.86f, center = Offset(cx, cy), style = stroke)
            val tri = Path().apply {
                moveTo(cx, cy - r * 0.78f)
                lineTo(cx + r * 0.68f, cy + r * 0.46f)
                lineTo(cx - r * 0.68f, cy + r * 0.46f)
                close()
            }
            drawPath(tri, color, style = Stroke(width = sw * 0.85f, join = StrokeJoin.Round))
            drawCircle(color, radius = r * 0.20f, center = Offset(cx, cy + r * 0.08f))
        }

        EmblemKind.STAR_FIVE -> {
            drawStar(cx, cy, r * 0.88f, r * 0.38f, 5, color)
        }

        EmblemKind.SAW_BOLT -> {
            drawLine(color, Offset(cx - r * 0.75f, cy + r * 0.58f), Offset(cx + r * 0.75f, cy - r * 0.58f), strokeWidth = sw * 1.4f, cap = StrokeCap.Round)
            for (i in -1..1) {
                val tx = cx + i * r * 0.36f
                val ty = cy - i * r * 0.28f
                drawLine(color, Offset(tx - r * 0.16f, ty - r * 0.26f), Offset(tx + r * 0.16f, ty + r * 0.26f), strokeWidth = sw * 0.9f, cap = StrokeCap.Round)
            }
        }

        EmblemKind.SHADOW_CROWN -> {
            val crown = Path().apply {
                moveTo(cx - r * 0.82f, cy + r * 0.52f)
                lineTo(cx - r * 0.82f, cy - r * 0.22f)
                lineTo(cx - r * 0.36f, cy + r * 0.12f)
                lineTo(cx, cy - r * 0.74f)
                lineTo(cx + r * 0.36f, cy + r * 0.12f)
                lineTo(cx + r * 0.82f, cy - r * 0.22f)
                lineTo(cx + r * 0.82f, cy + r * 0.52f)
                close()
            }
            drawPath(crown, color, style = stroke)
        }

        EmblemKind.LOTUS_STAR -> {
            drawStar(cx, cy, r * 0.88f, r * 0.28f, 4, color)
            drawStar(cx, cy, r * 0.56f, r * 0.22f, 4, color.copy(alpha = 0.65f), rotationRad = (PI / 4).toFloat())
        }

        EmblemKind.MASK_EYE -> {
            val eye = Path().apply {
                moveTo(cx - r * 0.92f, cy)
                cubicTo(cx - r * 0.44f, cy - r * 0.66f, cx + r * 0.44f, cy - r * 0.66f, cx + r * 0.92f, cy)
                cubicTo(cx + r * 0.44f, cy + r * 0.66f, cx - r * 0.44f, cy + r * 0.66f, cx - r * 0.92f, cy)
            }
            drawPath(eye, color, style = stroke)
            drawCircle(color, radius = r * 0.26f, center = Offset(cx, cy))
        }

        EmblemKind.CLOVER -> {
            val leafR = r * 0.36f
            drawCircle(color, radius = leafR, center = Offset(cx, cy - r * 0.34f))
            drawCircle(color, radius = leafR, center = Offset(cx - r * 0.34f, cy))
            drawCircle(color, radius = leafR, center = Offset(cx + r * 0.34f, cy))
            drawLine(color, Offset(cx, cy + r * 0.08f), Offset(cx, cy + r * 0.82f), strokeWidth = sw * 1.1f, cap = StrokeCap.Round)
        }

        EmblemKind.HEX_BALL -> {
            val hex = Path()
            for (i in 0..5) {
                val ang = (PI / 3.0 * i - PI / 6.0).toFloat()
                val px = cx + r * 0.82f * cos(ang)
                val py = cy + r * 0.82f * sin(ang)
                if (i == 0) hex.moveTo(px, py) else hex.lineTo(px, py)
            }
            hex.close()
            drawPath(hex, color, style = stroke)
            drawCircle(color, radius = r * 0.24f, center = Offset(cx, cy))
        }

        EmblemKind.AXE_WAVE -> {
            val wave = Path().apply {
                moveTo(cx - r * 0.85f, cy + r * 0.36f)
                cubicTo(cx - r * 0.4f, cy - r * 0.16f, cx + r * 0.2f, cy + r * 0.72f, cx + r * 0.85f, cy + r * 0.16f)
            }
            drawPath(wave, color, style = stroke)
            drawLine(color, Offset(cx - r * 0.24f, cy + r * 0.12f), Offset(cx + r * 0.34f, cy - r * 0.78f), strokeWidth = sw, cap = StrokeCap.Round)
        }

        EmblemKind.BRAND_MARK -> {
            val brand = Path().apply {
                moveTo(cx, cy - r * 0.86f)
                lineTo(cx, cy + r * 0.86f)
                moveTo(cx - r * 0.50f, cy - r * 0.36f)
                lineTo(cx + r * 0.50f, cy + r * 0.32f)
                lineTo(cx, cy + r * 0.86f)
                moveTo(cx + r * 0.50f, cy - r * 0.36f)
                lineTo(cx - r * 0.50f, cy + r * 0.32f)
                lineTo(cx, cy + r * 0.86f)
            }
            drawPath(brand, color, style = stroke)
        }

        EmblemKind.DELTA_SHIELD -> {
            val tri = Path().apply {
                moveTo(cx, cy - r * 0.82f)
                lineTo(cx + r * 0.82f, cy + r * 0.66f)
                lineTo(cx - r * 0.82f, cy + r * 0.66f)
                close()
            }
            drawPath(tri, color, style = stroke)
        }

        EmblemKind.GEASS_EYE -> {
            val bird = Path().apply {
                moveTo(cx, cy + r * 0.64f)
                cubicTo(cx - r * 0.18f, cy - r * 0.12f, cx - r * 0.76f, cy - r * 0.38f, cx - r * 0.86f, cy - r * 0.62f)
                moveTo(cx, cy + r * 0.64f)
                cubicTo(cx + r * 0.18f, cy - r * 0.12f, cx + r * 0.76f, cy - r * 0.38f, cx + r * 0.86f, cy - r * 0.62f)
                moveTo(cx - r * 0.42f, cy - r * 0.42f)
                lineTo(cx, cy + r * 0.04f)
                lineTo(cx + r * 0.42f, cy - r * 0.42f)
            }
            drawPath(bird, color, style = stroke)
        }

        EmblemKind.HOURGLASS -> {
            val hg = Path().apply {
                moveTo(cx - r * 0.60f, cy - r * 0.76f)
                lineTo(cx + r * 0.60f, cy - r * 0.76f)
                lineTo(cx - r * 0.60f, cy + r * 0.76f)
                lineTo(cx + r * 0.60f, cy + r * 0.76f)
                close()
            }
            drawPath(hg, color, style = stroke)
        }

        EmblemKind.LIGHTNING -> {
            val bolt = Path().apply {
                moveTo(cx + r * 0.18f, cy - r * 0.88f)
                lineTo(cx - r * 0.48f, cy + r * 0.08f)
                lineTo(cx + r * 0.08f, cy + r * 0.08f)
                lineTo(cx - r * 0.22f, cy + r * 0.88f)
                lineTo(cx + r * 0.48f, cy - r * 0.10f)
                lineTo(cx - r * 0.06f, cy - r * 0.10f)
                close()
            }
            drawPath(bolt, color)
        }

        EmblemKind.FIST_BURST -> {
            drawStar(cx, cy, r * 0.88f, r * 0.48f, 8, color)
            drawCircle(Color(0xFF0E0E15), radius = r * 0.24f, center = Offset(cx, cy))
        }

        EmblemKind.CRESCENT_STAR -> {
            drawArc(
                color = color,
                startAngle = 40f,
                sweepAngle = 250f,
                useCenter = false,
                topLeft = Offset(cx - r * 0.74f, cy - r * 0.74f),
                size = Size(r * 1.48f, r * 1.48f),
                style = stroke
            )
            drawStar(cx + r * 0.36f, cy - r * 0.22f, r * 0.28f, r * 0.12f, 4, color)
        }

        EmblemKind.WAVE_CREST -> {
            val wave1 = Path().apply {
                moveTo(cx - r * 0.82f, cy - r * 0.10f)
                cubicTo(cx - r * 0.32f, cy - r * 0.72f, cx + r * 0.32f, cy + r * 0.52f, cx + r * 0.82f, cy - r * 0.10f)
            }
            val wave2 = Path().apply {
                moveTo(cx - r * 0.72f, cy + r * 0.38f)
                cubicTo(cx - r * 0.24f, cy - r * 0.18f, cx + r * 0.24f, cy + r * 0.88f, cx + r * 0.72f, cy + r * 0.32f)
            }
            drawPath(wave1, color, style = stroke)
            drawPath(wave2, color.copy(alpha = 0.70f), style = stroke)
        }

        EmblemKind.ATOM_RING -> {
            drawOval(color, topLeft = Offset(cx - r * 0.86f, cy - r * 0.34f), size = Size(r * 1.72f, r * 0.68f), style = stroke)
            drawOval(color.copy(alpha = 0.78f), topLeft = Offset(cx - r * 0.34f, cy - r * 0.86f), size = Size(r * 0.68f, r * 1.72f), style = stroke)
            drawCircle(color, radius = r * 0.18f, center = Offset(cx, cy))
        }

        EmblemKind.CROWN_CREST -> {
            drawCircle(color, radius = r * 0.74f, center = Offset(cx, cy + r * 0.08f), style = Stroke(width = sw * 1.25f))
            drawRoundRect(
                color = color.copy(alpha = 0.65f),
                topLeft = Offset(cx - r * 0.36f, cy - r * 0.80f),
                size = Size(r * 0.72f, r * 0.22f),
                cornerRadius = CornerRadius(4f, 4f)
            )
        }

        EmblemKind.MUSIC_NOTE -> {
            drawCircle(color, radius = r * 0.26f, center = Offset(cx - r * 0.24f, cy + r * 0.44f))
            drawLine(color, Offset(cx, cy + r * 0.42f), Offset(cx, cy - r * 0.68f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(color, Offset(cx, cy - r * 0.68f), Offset(cx + r * 0.56f, cy - r * 0.34f), strokeWidth = sw * 1.15f, cap = StrokeCap.Round)
        }

        EmblemKind.MONOGRAM -> Unit
    }
}

private fun DrawScope.drawStar(
    cx: Float,
    cy: Float,
    outerR: Float,
    innerR: Float,
    points: Int,
    color: Color,
    rotationRad: Float = (-PI / 2.0).toFloat()
) {
    val path = Path()
    val total = points * 2
    for (i in 0 until total) {
        val rad = rotationRad + (PI * i / points).toFloat()
        val radius = if (i % 2 == 0) outerR else innerR
        val x = cx + cos(rad) * radius
        val y = cy + sin(rad) * radius
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}
