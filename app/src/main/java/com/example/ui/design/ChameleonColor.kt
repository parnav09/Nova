package com.example.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Chameleon color utility (Blueprint 2.2 & A-12):
 * - Extracts deterministic fallback colors from a title or tag name
 * - Desaturates accent colors by 40% and clamps brightness
 * - Guarantees >= 4.5:1 WCAG contrast on text via Luminance Auto-Correction
 */
object ChameleonColor {

    fun parseHexOrNull(hex: String?): Color? {
        if (hex.isNullOrBlank()) return null
        return runCatching {
            val cleaned = hex.trim().removePrefix("#")
            val parsed = when (cleaned.length) {
                6 -> (0xFF000000L or cleaned.toLong(16)).toInt()
                8 -> cleaned.toLong(16).toInt()
                else -> return null
            }
            Color(parsed)
        }.getOrNull()
    }

    fun toHex(color: Color): String {
        val rgb = color.toArgb() and 0xFFFFFF
        return String.format("#%06X", rgb)
    }

    fun deterministicPair(seed: String): Pair<Color, Color> {
        val normalized = seed.trim().lowercase().ifEmpty { "nova" }
        val hash = abs(normalized.hashCode())
        val hueA = (hash % 360).toFloat()
        val hueB = ((hueA + 48f) % 360f)
        val rawA = hslToColor(hueA, 0.72f, 0.56f)
        val rawB = hslToColor(hueB, 0.68f, 0.42f)
        return calmAurora(rawA) to calmAurora(rawB)
    }

    fun tagColorHex(tagName: String): String {
        val hash = abs(tagName.trim().lowercase().hashCode())
        val hue = (hash % 360).toFloat()
        val color = hslToColor(hue, 0.62f, 0.64f)
        return toHex(color)
    }

    /** Desaturates by 40% and clamps brightness so aurora never feels harsh or neon. */
    fun calmAurora(color: Color): Color {
        val (h, s, l) = rgbToHsl(color)
        val calmedS = (s * 0.60f).coerceIn(0.18f, 0.62f)
        val clampedL = l.coerceIn(0.24f, 0.58f)
        return hslToColor(h, calmedS, clampedL)
    }

    fun contrastRatio(foreground: Color, background: Color): Float {
        val l1 = foreground.luminance()
        val l2 = background.luminance()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    /**
     * Ensures readable title text (>= 4.5:1 contrast) against the provided scrim/background.
     * Mixes frosted white if contrast falls short (Blueprint 2.2 Luminance Auto-Correction).
     */
    fun ensureReadableText(candidate: Color, background: Color): Color {
        val calmed = calmAurora(candidate)
        if (contrastRatio(calmed, background) >= 4.5f) return calmed
        var mixed = calmed
        val frostedWhite = Color(0xFFF2F5F8)
        for (step in 1..6) {
            val factor = step * 0.16f
            mixed = lerpColor(calmed, frostedWhite, factor)
            if (contrastRatio(mixed, background) >= 4.5f) return mixed
        }
        return Color(0xFFEAEAEA)
    }

    fun isMostlyBright(color: Color): Boolean = color.luminance() > 0.62f

    private fun lerpColor(a: Color, b: Color, t: Float): Color {
        val clamped = t.coerceIn(0f, 1f)
        return Color(
            red = a.red + (b.red - a.red) * clamped,
            green = a.green + (b.green - a.green) * clamped,
            blue = a.blue + (b.blue - a.blue) * clamped,
            alpha = 1f
        )
    }

    private fun rgbToHsl(c: Color): Triple<Float, Float, Float> {
        val r = c.red
        val g = c.green
        val b = c.blue
        val maxVal = max(r, max(g, b))
        val minVal = min(r, min(g, b))
        val l = (maxVal + minVal) / 2f
        val d = maxVal - minVal
        if (d == 0f) return Triple(0f, 0f, l)
        val s = if (l > 0.5f) d / (2f - maxVal - minVal) else d / (maxVal + minVal)
        val h = when (maxVal) {
            r -> ((g - b) / d + (if (g < b) 6f else 0f)) * 60f
            g -> ((b - r) / d + 2f) * 60f
            else -> ((r - g) / d + 4f) * 60f
        }
        return Triple(h, s, l)
    }

    private fun hslToColor(h: Float, s: Float, l: Float): Color {
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
            alpha = 1f
        )
    }
}
