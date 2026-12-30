package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import com.example.ui.design.NovaImagePipeline
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * Obsidian-safe muted artwork palette extracted strictly on-device from the work's
 * safe poster or backdrop bitmap. Never uploaded to Supabase or GitHub.
 *
 * Scope lock: applied ONLY to "In Play Now" character sheet and "Last Page" Finale spread.
 * Episode journal cards remain pure obsidian + restrained champagne gold.
 */
data class AdaptiveArtworkTint(
    val ambientWash: Color,
    val accentHighlight: Color,
    val isMonochromeFallback: Boolean = false
) {
    companion object {
        val DefaultObsidianGold = AdaptiveArtworkTint(
            ambientWash = VoidBlack,
            accentHighlight = ChampagneGold,
            isMonochromeFallback = true
        )
    }
}

/**
 * Pure-Kotlin 64x36 vibrance-weighted dominant hue sampler (zero extra Gradle dependency).
 * Hard-clamps saturation and luminance so artwork tints stay calm, dark-luxury, and glare-free.
 */
object ArtworkPaletteExtractor {
    private const val SAMPLE_WIDTH = 64
    private const val SAMPLE_HEIGHT = 36
    private const val HUE_BUCKETS = 24 // 15-degree hue bins
    private const val MIN_MONOCHROME_SAT = 0.14f

    private val cache = LruCache<String, AdaptiveArtworkTint>(48)

    fun getCached(workKey: String): AdaptiveArtworkTint? =
        if (workKey.isBlank()) null else cache.get(workKey)

    fun clear() {
        cache.evictAll()
    }

    /**
     * Loads and extracts a cached obsidian-safe tint from Coil's already-cached master file
     * (never triggers extra network requests). Falls back smoothly to [AdaptiveArtworkTint.DefaultObsidianGold].
     */
    suspend fun extractOrCached(
        context: Context,
        workKey: String,
        safeArtworkUrl: String?
    ): AdaptiveArtworkTint = withContext(Dispatchers.IO) {
        if (workKey.isBlank()) return@withContext AdaptiveArtworkTint.DefaultObsidianGold
        cache.get(workKey)?.let { return@withContext it }
        if (safeArtworkUrl.isNullOrBlank()) return@withContext AdaptiveArtworkTint.DefaultObsidianGold

        val file = NovaImagePipeline.openCachedMasterFile(context, safeArtworkUrl)
            ?: return@withContext AdaptiveArtworkTint.DefaultObsidianGold

        val extracted = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val srcW = bounds.outWidth.coerceAtLeast(1)
            val srcH = bounds.outHeight.coerceAtLeast(1)
            var sample = 1
            while ((srcW / sample) > SAMPLE_WIDTH * 2 && (srcH / sample) > SAMPLE_HEIGHT * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts)
                ?: return@runCatching AdaptiveArtworkTint.DefaultObsidianGold
            val scaled = if (decoded.width > SAMPLE_WIDTH || decoded.height > SAMPLE_HEIGHT) {
                Bitmap.createScaledBitmap(decoded, SAMPLE_WIDTH, SAMPLE_HEIGHT, true)
                    .also { if (it !== decoded) decoded.recycle() }
            } else decoded
            try {
                val pixels = IntArray(scaled.width * scaled.height)
                scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
                extractFromPixels(pixels)
            } finally {
                scaled.recycle()
            }
        }.getOrDefault(AdaptiveArtworkTint.DefaultObsidianGold)

        cache.put(workKey, extracted)
        extracted
    }

    /**
     * Pure pixel-array sampler (unit-testable offline without Android Bitmap decoding).
     * Hard clamping invariants:
     * - Ambient wash: S <= 0.24, L in [0.10, 0.16], blended over #0A0B0D at alpha = 0.28f
     * - Accent highlight: S in [0.28, 0.48], L in [0.64, 0.74]
     * - Grayscale / low-vibrance artwork falls back cleanly to ChampagneGold (#D4B982)
     */
    internal fun extractFromPixels(pixels: IntArray): AdaptiveArtworkTint {
        if (pixels.isEmpty()) return AdaptiveArtworkTint.DefaultObsidianGold

        val bucketWeight = FloatArray(HUE_BUCKETS)
        val bucketSatSum = FloatArray(HUE_BUCKETS)
        val bucketLumSum = FloatArray(HUE_BUCKETS)
        val hsl = FloatArray(3)
        var totalVibrantWeight = 0f

        for (px in pixels) {
            val a = (px ushr 24) and 0xFF
            if (a < 180) continue
            ColorUtils.colorToHSL(px, hsl)
            val h = hsl[0]
            val s = hsl[1]
            val l = hsl[2]
            // Skip near-black, near-white, and desaturated noise pixels
            if (s < MIN_MONOCHROME_SAT || l < 0.08f || l > 0.92f) continue
            val vibranceWeight = s * (1f - kotlin.math.abs(l - 0.5f) * 1.4f).coerceAtLeast(0.15f)
            val bucket = ((h / 360f) * HUE_BUCKETS).toInt().coerceIn(0, HUE_BUCKETS - 1)
            bucketWeight[bucket] += vibranceWeight
            bucketSatSum[bucket] += s * vibranceWeight
            bucketLumSum[bucket] += l * vibranceWeight
            totalVibrantWeight += vibranceWeight
        }

        if (totalVibrantWeight < 2.5f) {
            return AdaptiveArtworkTint.DefaultObsidianGold
        }

        var bestBucket = 0
        var bestW = -1f
        for (i in 0 until HUE_BUCKETS) {
            if (bucketWeight[i] > bestW) {
                bestW = bucketWeight[i]
                bestBucket = i
            }
        }
        val dominantHue = ((bestBucket + 0.5f) * (360f / HUE_BUCKETS)) % 360f
        val avgSat = if (bestW > 0f) (bucketSatSum[bestBucket] / bestW) else 0.30f
        val avgLum = if (bestW > 0f) (bucketLumSum[bestBucket] / bestW) else 0.50f

        return clampToObsidianTint(dominantHue, avgSat, avgLum)
    }

    internal fun clampToObsidianTint(
        hueDeg: Float,
        rawSaturation: Float,
        rawLuminance: Float
    ): AdaptiveArtworkTint {
        if (rawSaturation < MIN_MONOCHROME_SAT) {
            return AdaptiveArtworkTint.DefaultObsidianGold
        }
        val h = ((hueDeg % 360f) + 360f) % 360f
        // Ambient wash: S <= 0.24, L in [0.10, 0.16]
        val washSat = min(rawSaturation, 0.24f).coerceAtLeast(0.08f)
        val washLum = rawLuminance.coerceIn(0.10f, 0.16f)
        val washArgb = ColorUtils.HSLToColor(floatArrayOf(h, washSat, washLum))
        // Blend over obsidian #0A0B0D at alpha = 0.28f
        val obsidianArgb = 0xFF0A0B0D.toInt()
        val blendedWashArgb = ColorUtils.blendARGB(obsidianArgb, washArgb, 0.28f)

        // Accent highlight: S in [0.28, 0.48], L in [0.64, 0.74]
        val accentSat = max(0.28f, min(rawSaturation, 0.48f))
        val accentLum = rawLuminance.coerceIn(0.64f, 0.74f)
        val accentArgb = ColorUtils.HSLToColor(floatArrayOf(h, accentSat, accentLum))

        return AdaptiveArtworkTint(
            ambientWash = Color(blendedWashArgb),
            accentHighlight = Color(accentArgb),
            isMonochromeFallback = false
        )
    }
}
