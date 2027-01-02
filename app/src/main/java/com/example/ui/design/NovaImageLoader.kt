package com.example.ui.design

import android.content.Context
import android.util.Log
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.network.HttpException
import coil.request.ErrorResult
import coil.request.ImageResult
import kotlinx.coroutines.delay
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
 * Non-blocking, cancellation-aware Coil interceptor retrying transient image failures
 * (HTTP 429, 5xx, IO glitches) with coroutine `delay()` instead of parking OkHttp threads
 * via `Thread.sleep()`.
 */
private class NonBlockingImageRetryInterceptor(
    private val maxRetries: Int = 2
) : coil.intercept.Interceptor {
    override suspend fun intercept(chain: coil.intercept.Interceptor.Chain): ImageResult {
        var attempt = 0
        var lastResult: ImageResult? = null
        while (attempt <= maxRetries) {
            val result = chain.proceed(chain.request)
            if (result !is ErrorResult) return result
            lastResult = result
            val t = result.throwable
            val httpCode = (t as? HttpException)?.response?.code
            val retryable = when {
                httpCode != null -> httpCode == 429 || httpCode in 500..504
                t is IOException -> true
                else -> false
            }
            if (!retryable || attempt == maxRetries) return result
            val retryAfterSec = (t as? HttpException)?.response?.header("Retry-After")?.toLongOrNull()
            val delayMs = if (httpCode == 429 && retryAfterSec != null) {
                (retryAfterSec * 1000L).coerceIn(200L, 1200L)
            } else {
                if (attempt == 0) 240L else 580L
            }
            Log.w("NOVA_IMG", "Retrying image (${httpCode ?: t.javaClass.simpleName}) attempt=${attempt + 1}/$maxRetries: ${chain.request.data}")
            delay(delayMs)
            attempt++
        }
        return lastResult ?: chain.proceed(chain.request)
    }
}

/**
 * Preserves origin `Cache-Control` / `ETag` / `no-store` directives while providing a safe
 * 24-hour fallback TTL only when known immutable artwork CDNs omit caching headers on 2xx responses.
 */
private class ArtworkCacheControlInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        if (!response.isSuccessful) return response
        val existingCacheControl = response.header("Cache-Control")
        val existingExpires = response.header("Expires")
        if (!existingCacheControl.isNullOrBlank() || !existingExpires.isNullOrBlank()) {
            return response
        }
        val host = chain.request().url.host.lowercase()
        val isKnownArtworkCdn = host.endsWith("image.tmdb.org") ||
            host.endsWith("anilist.co") ||
            host.endsWith("mangadex.org") ||
            host.endsWith("tvmaze.com")
        if (!isKnownArtworkCdn) return response
        return response.newBuilder()
            .header("Cache-Control", "public, max-age=86400")
            .build()
    }
}

/** Installs the shared adaptive Coil ImageLoader with non-blocking retry, raw disk master retention, and configurable LRU cap. */
object NovaImagePipeline {
    @Volatile
    private var installed = false
    private var activeLoader: ImageLoader? = null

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
            // Shares NovaHttpPool's dispatcher, HTTP/2 connection pool, and TLS session cache.
            val okHttp = com.example.data.remote.NovaHttpPool.baseClient.newBuilder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .addNetworkInterceptor(ArtworkCacheControlInterceptor())
                .build()

            val memPercent = com.example.data.media.AdaptiveImagePolicy.recommendedMemoryCachePercent(appCtx)
            val diskBytes = com.example.data.media.AdaptiveImagePolicy.safeDiskCacheBytes(appCtx, diskCacheCap)

            val loader = ImageLoader.Builder(appCtx)
                .okHttpClient(okHttp)
                .components {
                    add(NonBlockingImageRetryInterceptor(maxRetries = 2))
                }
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
                .respectCacheHeaders(true)
                .allowHardware(true)
                .build()

            val previousLoader = activeLoader
            Coil.setImageLoader(loader)
            activeLoader = loader
            currentCapMb = diskCacheCap.mb
            installed = true

            if (previousLoader != null) {
                runCatching { previousLoader.shutdown() }
            }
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

