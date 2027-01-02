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

/**
 * Installs the dual-tier adaptive Coil ImageLoader architecture sharing:
 * - ONE process-wide [MemoryCache] (no duplicate RAM overhead)
 * - ONE shared `NovaHttpPool` OkHttp connection/dispatcher pool
 * - Persistent Vault disk cache (`filesDir/vault_art/`, 75% budget) surviving OS Clear Cache
 * - Ephemeral Discovery disk cache (`cacheDir/nova_image_cache/`, 25% budget) for Universe/Search
 */
object NovaImagePipeline {
    @Volatile
    private var installed = false
    @Volatile
    private var activeEphemeralLoader: ImageLoader? = null
    @Volatile
    private var activeVaultLoader: ImageLoader? = null
    @Volatile
    private var activeVaultDiskCache: DiskCache? = null
    @Volatile
    private var activeEphemeralDiskCache: DiskCache? = null
    @Volatile
    private var sharedMemoryCache: MemoryCache? = null

    @Volatile
    private var currentCapMb: Int = com.example.data.media.DiskCacheCap.MB_300.mb

    @Volatile
    private var lastNotifyMs: Long = 0L

    private val _cacheBytesVersion = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val cacheBytesVersion: kotlinx.coroutines.flow.StateFlow<Long> = _cacheBytesVersion

    private val _loaderEpoch = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val loaderEpoch: kotlinx.coroutines.flow.StateFlow<Long> = _loaderEpoch

    internal fun currentConfiguredCapMb(): Int = currentCapMb
    internal fun currentVaultDiskCacheRef(): DiskCache? = activeVaultDiskCache
    internal fun currentEphemeralDiskCacheRef(): DiskCache? = activeEphemeralDiskCache
    internal fun isInstalled(): Boolean = installed

    private fun notifyCacheBytesChanged(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && (now - lastNotifyMs) < 1500L) return
        lastNotifyMs = now
        _cacheBytesVersion.value = _cacheBytesVersion.value + 1L
    }

    fun install(
        context: Context,
        diskCacheCap: com.example.data.media.DiskCacheCap = com.example.data.media.DiskCacheCap.MB_300
    ) {
        if (installed) {
            if (currentCapMb != diskCacheCap.mb) {
                updateDiskCacheCap(context, diskCacheCap)
            }
            return
        }
        synchronized(this) {
            if (installed) {
                if (currentCapMb != diskCacheCap.mb) {
                    currentCapMb = diskCacheCap.mb
                    _loaderEpoch.value = _loaderEpoch.value + 1L
                    notifyCacheBytesChanged(force = true)
                }
                return
            }
            val appCtx = context.applicationContext
            // Shares NovaHttpPool's dispatcher, HTTP/2 connection pool, and TLS session cache.
            // Never call shutdown() on this derived client or its parent pool.
            val okHttp = com.example.data.remote.NovaHttpPool.baseClient.newBuilder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .addNetworkInterceptor(ArtworkCacheControlInterceptor())
                .build()

            val memPercent = com.example.data.media.AdaptiveImagePolicy.recommendedMemoryCachePercent(appCtx)
            val memCache = sharedMemoryCache ?: MemoryCache.Builder(appCtx)
                .maxSizePercent(memPercent)
                .strongReferencesEnabled(true)
                .build()
                .also { sharedMemoryCache = it }

            val budget = com.example.data.media.AdaptiveImagePolicy.safeDiskCacheInfo(appCtx, diskCacheCap)
            val split = com.example.data.media.VaultArtworkStore.splitBudget(budget.effectiveBytes)

            val vaultDir = com.example.data.media.VaultArtworkStore.vaultDir(appCtx)
            val ephemeralDir = com.example.data.media.VaultArtworkStore.ephemeralDir(appCtx)
            // Safe to trim here because NO Coil DiskCache instance has been opened on these dirs yet.
            com.example.data.media.VaultArtworkStore.trimDirectoryToLimit(vaultDir, split.vaultBytes)
            com.example.data.media.VaultArtworkStore.trimDirectoryToLimit(ephemeralDir, split.ephemeralBytes)

            // Exactly ONE singleton DiskCache per directory per process — avoids Coil 2.7.0
            // DiskLruCache journal collisions (Coil DiskCache exposes no public close() method).
            val ephemeralCache = activeEphemeralDiskCache ?: DiskCache.Builder()
                .directory(ephemeralDir)
                .maxSizeBytes(split.ephemeralBytes)
                .build()
                .also { activeEphemeralDiskCache = it }

            val vaultCache = activeVaultDiskCache ?: DiskCache.Builder()
                .directory(vaultDir)
                .maxSizeBytes(split.vaultBytes)
                .build()
                .also { activeVaultDiskCache = it }

            val diskRefreshListener = object : coil.EventListener {
                override fun onSuccess(request: coil.request.ImageRequest, result: coil.request.SuccessResult) {
                    if (result.dataSource == coil.decode.DataSource.NETWORK) {
                        notifyCacheBytesChanged(force = false)
                    }
                }
            }

            val ephemeralLoader = ImageLoader.Builder(appCtx)
                .okHttpClient(okHttp)
                .components {
                    add(NonBlockingImageRetryInterceptor(maxRetries = 2))
                }
                .memoryCache { memCache }
                .diskCache { ephemeralCache }
                .eventListener(diskRefreshListener)
                .respectCacheHeaders(true)
                .allowHardware(true)
                .build()

            val vaultLoader = ImageLoader.Builder(appCtx)
                .okHttpClient(okHttp)
                .components {
                    add(NonBlockingImageRetryInterceptor(maxRetries = 2))
                }
                .memoryCache { memCache }
                .diskCache { vaultCache }
                .eventListener(diskRefreshListener)
                // Persistent owned Vault artwork ignores short CDN max-age once stored locally
                .respectCacheHeaders(false)
                .allowHardware(true)
                .build()

            Coil.setImageLoader(ephemeralLoader)
            activeEphemeralLoader = ephemeralLoader
            activeVaultLoader = vaultLoader
            currentCapMb = diskCacheCap.mb
            installed = true
            _loaderEpoch.value = _loaderEpoch.value + 1L
            notifyCacheBytesChanged(force = true)
        }
    }

    /** Returns the persistent Vault [ImageLoader] backed by `filesDir/vault_art/`. */
    fun vaultImageLoader(context: Context): ImageLoader {
        if (!installed) install(context.applicationContext, com.example.data.media.DiskCacheCap.fromMb(currentCapMb))
        return activeVaultLoader ?: Coil.imageLoader(context.applicationContext)
    }

    /** Returns the ephemeral Discovery [ImageLoader] backed by `cacheDir/nova_image_cache/`. */
    fun ephemeralImageLoader(context: Context): ImageLoader {
        if (!installed) install(context.applicationContext, com.example.data.media.DiskCacheCap.fromMb(currentCapMb))
        return activeEphemeralLoader ?: Coil.imageLoader(context.applicationContext)
    }

    /**
     * Atomically updates the configured disk cache cap without opening a second colliding
     * Coil `DiskCache` on `filesDir/vault_art/`, without shutting down `NovaHttpPool`, and
     * without clearing `sharedMemoryCache` or cancelling in-flight Home requests.
     * The tightened `maxSizeBytes` budget is trimmed & applied cleanly on the next cold start
     * before Coil opens the directory.
     */
    fun updateDiskCacheCap(context: Context, cap: com.example.data.media.DiskCacheCap) {
        synchronized(this) {
            if (!installed) {
                install(context, cap)
                return
            }
            if (currentCapMb == cap.mb) return
            currentCapMb = cap.mb
            _loaderEpoch.value = _loaderEpoch.value + 1L
            notifyCacheBytesChanged(force = true)
        }
    }

    /** Returns combined disk cache size (persistent Vault + ephemeral Discovery) in bytes. */
    fun currentDiskCacheBytes(context: Context): Long = runCatching {
        val appCtx = context.applicationContext
        val vBytes = com.example.data.media.VaultArtworkStore.directorySizeBytes(
            com.example.data.media.VaultArtworkStore.vaultDir(appCtx)
        )
        val eBytes = com.example.data.media.VaultArtworkStore.directorySizeBytes(
            com.example.data.media.VaultArtworkStore.ephemeralDir(appCtx)
        )
        vBytes + eBytes
    }.getOrDefault(0L)

    /** Returns full local storage breakdown (Vault artwork, ephemeral cache, Room DB size, clamp status). */
    fun currentStorageBreakdown(
        context: Context,
        requestedCap: com.example.data.media.DiskCacheCap = com.example.data.media.DiskCacheCap.fromMb(currentCapMb)
    ): com.example.data.media.VaultArtworkStore.StorageBreakdown =
        com.example.data.media.VaultArtworkStore.measureBreakdown(context.applicationContext, requestedCap)

    /**
     * Safely reads the untouched raw disk-cached master image file for high-res zoom or
     * Shareable Episode Glass Card exports (checks persistent Vault cache first, then ephemeral).
     */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun openCachedMasterFile(context: Context, diskKeyOrUrl: String?): File? {
        val key = diskKeyOrUrl?.trim().orEmpty()
        if (key.isEmpty()) return null
        val appCtx = context.applicationContext
        return runCatching {
            val vaultFile = activeVaultLoader?.diskCache?.openSnapshot(key)?.use { snapshot ->
                val f = snapshot.data.toFile()
                if (f.exists() && f.length() > 0L) f else null
            }
            if (vaultFile != null) return@runCatching vaultFile
            Coil.imageLoader(appCtx).diskCache?.openSnapshot(key)?.use { snapshot ->
                val f = snapshot.data.toFile()
                if (f.exists() && f.length() > 0L) f else null
            }
        }.getOrNull()
    }

    /**
     * Clears shared memory cache + BOTH ephemeral (`cacheDir/nova_image_cache/`) and
     * persistent Vault (`filesDir/vault_art/`) artwork caches while preserving Room DB records,
     * metadata URL refs, `timeline_poster_cache.json`, and `backups/`.
     */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun clearCachesSafely(context: Context) {
        val appCtx = context.applicationContext
        NovaImageCache.clear()
        runCatching { sharedMemoryCache?.clear() }
        runCatching { activeVaultLoader?.diskCache?.clear() }
        runCatching { activeEphemeralLoader?.diskCache?.clear() }
        runCatching { Coil.imageLoader(appCtx).diskCache?.clear() }
        com.example.data.media.VaultArtworkStore.clearAllArtworkDirs(appCtx)
        notifyCacheBytesChanged(force = true)
    }
}


