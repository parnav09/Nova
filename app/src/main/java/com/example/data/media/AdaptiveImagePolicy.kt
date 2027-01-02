package com.example.data.media

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.os.Build
import android.os.StatFs
import com.example.domain.TmdbEndpoints

/**
 * User-configurable image quality mode persisted in settings.
 * Fresh installs default to [AUTO_ADAPTIVE].
 */
enum class ImageQualityMode(val code: String, val label: String, val subtitle: String) {
    AUTO_ADAPTIVE(
        "auto",
        "Auto Adaptive",
        "4K/HD on high-RAM Wi-Fi, Balanced HD on constrained devices"
    ),
    ORIGINAL_4K(
        "original_4k",
        "4K Original",
        "Highest source stills & extraLarge portraits (viewport-decoded)"
    ),
    BALANCED_HD(
        "balanced_hd",
        "Balanced HD",
        "Crisp w1280/w780 artwork with faster loads"
    ),
    DATA_SAVER(
        "data_saver",
        "Data Saver",
        "Compact stills & portraits to conserve data"
    );

    companion object {
        fun fromCode(raw: String?): ImageQualityMode = when (raw?.trim()?.lowercase()) {
            "original_4k", "4k", "original" -> ORIGINAL_4K
            "balanced_hd", "balanced", "hd" -> BALANCED_HD
            "data_saver", "saver", "low" -> DATA_SAVER
            else -> AUTO_ADAPTIVE
        }
    }
}

/**
 * User-configurable LRU disk cache cap for Coil's high-res/4K master cache.
 * Fresh installs default to [MB_300].
 */
enum class DiskCacheCap(val mb: Int, val label: String) {
    MB_150(150, "150 MB"),
    MB_300(300, "300 MB"),
    MB_500(500, "500 MB"),
    GB_1(1024, "1 GB");

    val bytes: Long get() = mb.toLong() * 1024L * 1024L

    companion object {
        fun fromMb(raw: Int?): DiskCacheCap = values().firstOrNull { it.mb == raw } ?: MB_300
        fun fromString(raw: String?): DiskCacheCap = fromMb(raw?.trim()?.toIntOrNull())
    }
}

enum class EffectiveImageTier {
    HIGH_4K,
    BALANCED_HD,
    SAVER
}

/**
 * Semantic image slot determining valid TMDB size tokens.
 * Critically, TMDB `still_sizes` only support `w92`, `w185`, `w300`, and `original` —
 * requesting `w500`, `w780`, or `w1280` on episode stills returns HTTP 404.
 */
enum class AssetSlotKind {
    EP_STILL,
    BACKDROP,
    POSTER,
    CAST_PROFILE
}

/**
 * Device-aware image tier resolver & URL selector.
 * Adapts to RAM (>= 6 GB), system Data Saver, Eco-Vault mode, and user override.
 */
object AdaptiveImagePolicy {
    const val SETTING_QUALITY_MODE = "image_quality_mode"
    const val SETTING_DISK_CACHE_MB = "image_disk_cache_mb"
    const val HIGH_RAM_THRESHOLD_BYTES = 5_800_000_000L // ~6 GB physical RAM (accounts for reserved kernel memory)
    const val MIN_SAFE_DISK_CACHE_BYTES = 64L * 1024L * 1024L

    data class DiskCacheBudgetInfo(
        val requestedBytes: Long,
        val effectiveBytes: Long,
        val wasClamped: Boolean,
        val availableBytes: Long
    )

    /**
     * Explicit user choices (`ORIGINAL_4K`, `BALANCED_HD`, `DATA_SAVER`) strictly override
     * Eco-Vault and Data Saver caps. Only `AUTO_ADAPTIVE` adapts to device tier and network.
     */
    fun resolveTierPolicy(
        mode: ImageQualityMode,
        isEcoVault: Boolean,
        isDataSaver: Boolean,
        isHighRam: Boolean,
        isMetered: Boolean = false
    ): EffectiveImageTier = when (mode) {
        ImageQualityMode.ORIGINAL_4K -> EffectiveImageTier.HIGH_4K
        ImageQualityMode.BALANCED_HD -> EffectiveImageTier.BALANCED_HD
        ImageQualityMode.DATA_SAVER -> EffectiveImageTier.SAVER
        ImageQualityMode.AUTO_ADAPTIVE -> {
            if (isDataSaver) {
                EffectiveImageTier.SAVER
            } else if (isEcoVault || isMetered || !isHighRam) {
                EffectiveImageTier.BALANCED_HD
            } else {
                EffectiveImageTier.HIGH_4K
            }
        }
    }

    fun resolveTier(
        context: Context,
        mode: ImageQualityMode,
        isEcoVault: Boolean
    ): EffectiveImageTier = resolveTierPolicy(
        mode = mode,
        isEcoVault = isEcoVault,
        isDataSaver = isDataSaverEnabled(context),
        isHighRam = isHighRamDevice(context),
        isMetered = isMeteredConnection(context)
    )

    /** Viewport-safe decode cap per quality tier to prevent OOM even under explicit 4K Original. */
    fun maxDecodeWidthFor(tier: EffectiveImageTier, isHeroSlot: Boolean = false): Int = when (tier) {
        EffectiveImageTier.HIGH_4K -> if (isHeroSlot) 1440 else 1080
        EffectiveImageTier.BALANCED_HD -> if (isHeroSlot) 1080 else 760
        EffectiveImageTier.SAVER -> if (isHeroSlot) 680 else 440
    }

    fun isHighRamDevice(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        if (am.isLowRamDevice) return false
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem >= HIGH_RAM_THRESHOLD_BYTES
    }

    fun isMeteredConnection(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        return runCatching { cm.isActiveNetworkMetered }.getOrDefault(false)
    }

    fun isDataSaverEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        return runCatching {
            cm.isActiveNetworkMetered &&
                cm.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
        }.getOrDefault(false)
    }

    /** Recommends a safe memory cache percentage of app heap (15–20% for 4K anti-OOM safety). */
    fun recommendedMemoryCachePercent(context: Context): Double {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0.16
        return if (am.isLowRamDevice || !isHighRamDevice(context)) 0.15 else 0.20
    }

    /** Pure storage clamp calculation (never consumes >25% of free space, floor 64 MB). */
    fun computeDiskCacheBudget(requestedBytes: Long, availableBytes: Long): DiskCacheBudgetInfo {
        val safeMax = (availableBytes / 4L).coerceAtLeast(MIN_SAFE_DISK_CACHE_BYTES)
        val effective = requestedBytes.coerceAtMost(safeMax)
        return DiskCacheBudgetInfo(
            requestedBytes = requestedBytes,
            effectiveBytes = effective,
            wasClamped = effective < requestedBytes,
            availableBytes = availableBytes
        )
    }

    /** Caps disk cache safely against available storage on small devices with clamp transparency. */
    fun safeDiskCacheInfo(context: Context, requested: DiskCacheCap): DiskCacheBudgetInfo {
        val requestedBytes = requested.bytes
        val availBytes = runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            stat.availableBytes
        }.getOrDefault(requestedBytes * 4L)
        return computeDiskCacheBudget(requestedBytes, availBytes)
    }

    /** Caps disk cache safely against available storage on small devices. */
    fun safeDiskCacheBytes(context: Context, requested: DiskCacheCap): Long =
        safeDiskCacheInfo(context, requested).effectiveBytes

    /**
     * Resolves a TMDB image path/URL using strictly valid size tokens for the target [AssetSlotKind].
     * Always routes through [TmdbEndpoints.imageBaseUrl] (proxy-safe).
     */
    fun buildTmdbImageUrlForSlot(
        remotePathOrUrl: String?,
        tier: EffectiveImageTier,
        slotKind: AssetSlotKind,
        imageBaseUrl: String = TmdbEndpoints.imageBaseUrl
    ): String? {
        val raw = remotePathOrUrl?.trim().orEmpty()
        if (raw.isEmpty() || raw == "null") return null
        val sizeToken = when (slotKind) {
            AssetSlotKind.EP_STILL -> when (tier) {
                EffectiveImageTier.HIGH_4K -> "original"
                EffectiveImageTier.BALANCED_HD -> "w300"
                EffectiveImageTier.SAVER -> "w300"
            }
            AssetSlotKind.BACKDROP -> when (tier) {
                EffectiveImageTier.HIGH_4K -> "original"
                EffectiveImageTier.BALANCED_HD -> "w1280"
                EffectiveImageTier.SAVER -> "w780"
            }
            AssetSlotKind.POSTER -> when (tier) {
                EffectiveImageTier.HIGH_4K -> "w780"
                EffectiveImageTier.BALANCED_HD -> "w500"
                EffectiveImageTier.SAVER -> "w342"
            }
            AssetSlotKind.CAST_PROFILE -> when (tier) {
                EffectiveImageTier.HIGH_4K -> "w342"
                EffectiveImageTier.BALANCED_HD -> "w342"
                EffectiveImageTier.SAVER -> "w185"
            }
        }
        val cleanBase = TmdbEndpoints.sanitizeBaseUrl(imageBaseUrl, TmdbEndpoints.DEFAULT_IMAGE_BASE_URL)
        return if (raw.startsWith("http://") || raw.startsWith("https://")) {
            val regex = Regex("(https?://[^/]+(?:/[^/]+)*/t/p)/(w\\d+|original)/")
            val match = regex.find(raw)
            if (match != null) raw.replaceFirst(match.value, "$cleanBase/$sizeToken/") else raw
        } else {
            val path = if (raw.startsWith("/")) raw else "/$raw"
            "$cleanBase/$sizeToken$path"
        }
    }

    /**
     * Legacy convenience wrapper delegating to [buildTmdbImageUrlForSlot].
     * Prefer [buildTmdbImageUrlForSlot] with explicit [AssetSlotKind.EP_STILL] for episode stills.
     */
    fun buildTmdbImageUrl(
        remotePathOrUrl: String?,
        tier: EffectiveImageTier,
        isBackdropOrStill: Boolean,
        imageBaseUrl: String = TmdbEndpoints.imageBaseUrl
    ): String? = buildTmdbImageUrlForSlot(
        remotePathOrUrl = remotePathOrUrl,
        tier = tier,
        slotKind = if (isBackdropOrStill) AssetSlotKind.BACKDROP else AssetSlotKind.POSTER,
        imageBaseUrl = imageBaseUrl
    )

    /** Upgrades AniList cover/character URLs according to the effective quality tier. */
    fun upgradeAniListUrl(rawUrl: String?, tier: EffectiveImageTier): String? {
        val url = rawUrl?.trim().orEmpty()
        if (url.isEmpty() || url == "null") return null
        if (!url.contains("anilistcdn/")) return url
        val coverTarget = when (tier) {
            // AniList GraphQL extraLarge maps to /cover/large/ on s4.anilist.co; /cover/extraLarge/ 404s.
            EffectiveImageTier.HIGH_4K -> "/cover/large/"
            EffectiveImageTier.BALANCED_HD -> "/cover/large/"
            EffectiveImageTier.SAVER -> "/cover/medium/"
        }
        val charTarget = when (tier) {
            EffectiveImageTier.HIGH_4K -> "/character/large/"
            EffectiveImageTier.BALANCED_HD -> "/character/large/"
            EffectiveImageTier.SAVER -> "/character/medium/"
        }
        return url
            .replace(Regex("/cover/(small|medium|large|extraLarge)/"), coverTarget)
            .replace(Regex("/character/(small|medium|large)/"), charTarget)
    }

    /**
     * Real spoiler masking helper for API 24–30 (and fallback software bitmaps):
     * downsamples an artwork bitmap down to a tiny ~44px-wide buffer and applies a fast
     * box/stack blur pass so bright twist frames can never bleed through under Safe mode
     * or unrevealed Twist banners.
     */
    fun createSpoilerBlurredBitmap(source: Bitmap, targetWidth: Int = 44, radius: Int = 3): Bitmap {
        val safeW = source.width.coerceAtLeast(1)
        val safeH = source.height.coerceAtLeast(1)
        val scaledW = targetWidth.coerceIn(16, 72)
        val scaledH = ((safeH.toFloat() / safeW.toFloat()) * scaledW).toInt().coerceIn(12, 72)
        val soft = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }
        val small = Bitmap.createScaledBitmap(soft, scaledW, scaledH, true)
        val mutable = if (small.isMutable) small else small.copy(Bitmap.Config.ARGB_8888, true)
        if (mutable !== small) small.recycle()
        if (soft !== source) soft.recycle()
        fastBoxBlurInPlace(mutable, radius.coerceIn(1, 5))
        return mutable
    }

    private fun fastBoxBlurInPlace(bitmap: Bitmap, radius: Int) {
        val w = bitmap.width
        val h = bitmap.height
        val pix = IntArray(w * h)
        bitmap.getPixels(pix, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        val div = radius * 2 + 1

        // Horizontal + vertical 2-pass box blur (ultra-fast on ~44×25 buffer)
        repeat(2) {
            for (y in 0 until h) {
                val rowOff = y * w
                for (x in 0 until w) {
                    var r = 0; var g = 0; var b = 0
                    for (k in -radius..radius) {
                        val cx = (x + k).coerceIn(0, w - 1)
                        val c = pix[rowOff + cx]
                        r += (c shr 16) and 0xFF
                        g += (c shr 8) and 0xFF
                        b += c and 0xFF
                    }
                    tmp[rowOff + x] = (0xFF shl 24) or ((r / div) shl 16) or ((g / div) shl 8) or (b / div)
                }
            }
            for (x in 0 until w) {
                for (y in 0 until h) {
                    var r = 0; var g = 0; var b = 0
                    for (k in -radius..radius) {
                        val cy = (y + k).coerceIn(0, h - 1)
                        val c = tmp[cy * w + x]
                        r += (c shr 16) and 0xFF
                        g += (c shr 8) and 0xFF
                        b += c and 0xFF
                    }
                    pix[y * w + x] = (0xFF shl 24) or ((r / div) shl 16) or ((g / div) shl 8) or (b / div)
                }
            }
        }
        bitmap.setPixels(pix, 0, w, 0, 0, w, h)
    }
}
