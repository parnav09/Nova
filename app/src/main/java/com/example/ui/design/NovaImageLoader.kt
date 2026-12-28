package com.example.ui.design

import android.content.Context
import android.util.Log
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.LinkedHashMap
import java.util.concurrent.TimeUnit

/**
 * Process-wide record of URLs that have finished loading successfully so scrolling
 * quickly up/down or switching tabs never drops visible posters back to blank placeholders.
 */
object NovaImageCache {
    private const val MAX_LOADED_ENTRIES = 1200
    private const val MAX_FAILED_ENTRIES = 300
    private const val FAIL_COOLDOWN_MS = 20_000L

    private val loadedUrls: MutableMap<String, Boolean> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean =
                size > MAX_LOADED_ENTRIES
        }
    )
    private val failedUrls: MutableMap<String, Long> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Long>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
                size > MAX_FAILED_ENTRIES
        }
    )

    fun markLoaded(url: String?) {
        if (!url.isNullOrBlank()) {
            loadedUrls[url] = true
            failedUrls.remove(url)
        }
    }

    fun isLoaded(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return loadedUrls.containsKey(url)
    }

    fun markFailed(url: String?) {
        if (!url.isNullOrBlank()) {
            failedUrls[url] = System.currentTimeMillis()
        }
    }

    fun isRecentlyFailed(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val at = failedUrls[url] ?: return false
        return (System.currentTimeMillis() - at) < FAIL_COOLDOWN_MS
    }

    fun clear() {
        loadedUrls.clear()
        failedUrls.clear()
    }
}

/**
 * OkHttp interceptor performing lightweight automatic retries (up to 2 retries)
 * on transient image CDN failures (HTTP 429 rate limits, 5xx errors, and timeouts/IO glitches).
 */
private class ImageRetryInterceptor(
    private val maxRetries: Int = 2
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        var lastException: IOException? = null
        var attempt = 0
        while (attempt <= maxRetries) {
            try {
                val response = chain.proceed(request)
                if (response.isSuccessful) {
                    return response
                }
                val code = response.code
                val retryable = code == 429 || code in 500..504
                if (!retryable || attempt == maxRetries) {
                    return response
                }
                val retryAfterSec = response.header("Retry-After")?.toLongOrNull()
                val sleepMs = if (code == 429 && retryAfterSec != null) {
                    (retryAfterSec * 1000L).coerceIn(200L, 1200L)
                } else {
                    if (attempt == 0) 250L else 600L
                }
                response.close()
                Log.w("NOVA_IMG", "Retrying image (${code}) attempt=${attempt + 1}/$maxRetries: ${request.url}")
                Thread.sleep(sleepMs)
            } catch (io: IOException) {
                lastException = io
                if (attempt == maxRetries) {
                    Log.w("NOVA_IMG", "Image load failed after $maxRetries retries: ${request.url} (${io.message})")
                    throw io
                }
                val sleepMs = if (attempt == 0) 220L else 550L
                Log.w("NOVA_IMG", "Retrying image (IO: ${io.message}) attempt=${attempt + 1}/$maxRetries: ${request.url}")
                Thread.sleep(sleepMs)
            }
            attempt++
        }
        throw lastException ?: IOException("Image request failed")
    }
}

/** Installs the shared adaptive Coil ImageLoader with automatic retry, raw disk master retention, and configurable LRU cap. */
object NovaImagePipeline {
    @Volatile
    private var installed = false

    @Volatile
    private var currentCapMb: Int = com.example.data.media.DiskCacheCap.MB_300.mb

    fun install(
        context: Context,
        diskCacheCap: com.example.data.media.DiskCacheCap = com.example.data.media.DiskCacheCap.MB_300
    ) {
        if (installed && currentCapMb == diskCacheCap.mb) return
        synchronized(this) {
            if (installed && currentCapMb == diskCacheCap.mb) return
            val appCtx = context.applicationContext
            val okHttp = OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .addInterceptor(ImageRetryInterceptor(maxRetries = 2))
                .build()

            val memPercent = com.example.data.media.AdaptiveImagePolicy.recommendedMemoryCachePercent(appCtx)
            val diskBytes = com.example.data.media.AdaptiveImagePolicy.safeDiskCacheBytes(appCtx, diskCacheCap)

            val loader = ImageLoader.Builder(appCtx)
                .okHttpClient(okHttp)
                .memoryCache {
                    MemoryCache.Builder(appCtx)
                        .maxSizePercent(memPercent)
                        .strongReferencesEnabled(true)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(File(appCtx.cacheDir, "nova_image_cache"))
                        .maxSizeBytes(diskBytes)
                        .build()
                }
                .respectCacheHeaders(false)
                .allowHardware(true)
                .build()

            Coil.setImageLoader(loader)
            currentCapMb = diskCacheCap.mb
            installed = true
        }
    }

    /** Rebuilds the Coil ImageLoader with a newly selected LRU disk cache cap without wiping DB metadata refs. */
    fun updateDiskCacheCap(context: Context, cap: com.example.data.media.DiskCacheCap) {
        if (currentCapMb == cap.mb && installed) return
        synchronized(this) {
            installed = false
        }
        install(context, cap)
    }

    /** Returns approximate current size of Coil's disposable disk cache in bytes. */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun currentDiskCacheBytes(context: Context): Long = runCatching {
        Coil.imageLoader(context.applicationContext).diskCache?.size ?: 0L
    }.getOrDefault(0L)

    /**
     * Safely reads the untouched raw disk-cached master image file for high-res zoom or
     * Shareable Episode Glass Card exports (returns null if not yet cached offline).
     */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun openCachedMasterFile(context: Context, diskKeyOrUrl: String?): File? {
        val key = diskKeyOrUrl?.trim().orEmpty()
        if (key.isEmpty()) return null
        return runCatching {
            val disk = Coil.imageLoader(context.applicationContext).diskCache ?: return null
            disk.openSnapshot(key)?.use { snapshot ->
                val f = snapshot.data.toFile()
                if (f.exists() && f.length() > 0L) f else null
            }
        }.getOrNull()
    }

    /** Safely clears Coil memory + disk cache without deleting DB metadata refs or backups/. */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearCachesSafely(context: Context) {
        NovaImageCache.clear()
        runCatching {
            val loader = Coil.imageLoader(context.applicationContext)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
    }
}

