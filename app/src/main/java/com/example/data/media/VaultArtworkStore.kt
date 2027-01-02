package com.example.data.media

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import coil.ImageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.domain.PosterUrlUpgrader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Dual-tier disk artwork storage manager:
 * - **Persistent Vault tier** (`filesDir/vault_art/`): survives Android Settings -> Clear Cache
 *   (and is excluded from Auto Backup via `backup_rules.xml` & `data_extraction_rules.xml`).
 * - **Ephemeral Discovery tier** (`cacheDir/nova_image_cache/`): fast disposable cache for
 *   Universe rails and Search results.
 *
 * Both tiers share ONE combined LRU budget controlled by [DiskCacheCap].
 */
object VaultArtworkStore {
    const val VAULT_ART_DIR_NAME = "vault_art"
    const val EPHEMERAL_CACHE_DIR_NAME = "nova_image_cache"
    const val DB_NAME = "nova_vault.db"

    private const val VAULT_BUDGET_RATIO = 0.75
    private const val MIN_VAULT_BYTES = 40L * 1024L * 1024L
    private const val MIN_EPHEMERAL_BYTES = 16L * 1024L * 1024L

    data class BudgetSplit(
        val vaultBytes: Long,
        val ephemeralBytes: Long
    )

    data class StorageBreakdown(
        val vaultArtworkBytes: Long = 0L,
        val ephemeralCacheBytes: Long = 0L,
        val vaultDbBytes: Long = 0L,
        val requestedCapBytes: Long = DiskCacheCap.MB_300.bytes,
        val effectiveCapBytes: Long = DiskCacheCap.MB_300.bytes,
        val wasClamped: Boolean = false
    ) {
        val totalArtworkBytes: Long get() = vaultArtworkBytes + ephemeralCacheBytes
    }

    fun vaultDir(context: Context): File = File(context.applicationContext.filesDir, VAULT_ART_DIR_NAME)
    fun ephemeralDir(context: Context): File = File(context.applicationContext.cacheDir, EPHEMERAL_CACHE_DIR_NAME)

    /** Splits a combined effective disk budget into 75% persistent Vault / 25% ephemeral Discovery. */
    fun splitBudget(effectiveTotalBytes: Long): BudgetSplit {
        val safeTotal = effectiveTotalBytes.coerceAtLeast(AdaptiveImagePolicy.MIN_SAFE_DISK_CACHE_BYTES)
        val rawVault = (safeTotal * VAULT_BUDGET_RATIO).toLong().coerceAtLeast(MIN_VAULT_BYTES)
        val vault = rawVault.coerceAtMost((safeTotal - MIN_EPHEMERAL_BYTES).coerceAtLeast(MIN_VAULT_BYTES))
        val ephemeral = (safeTotal - vault).coerceAtLeast(MIN_EPHEMERAL_BYTES)
        return BudgetSplit(vaultBytes = vault, ephemeralBytes = ephemeral)
    }

    fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return runCatching {
            dir.walkTopDown()
                .filter { it.isFile }
                .sumOf { it.length() }
        }.getOrDefault(0L)
    }

    fun measureVaultDbBytes(context: Context): Long {
        val dbFile = context.applicationContext.getDatabasePath(DB_NAME)
        val parent = dbFile.parentFile ?: return 0L
        val names = listOf(DB_NAME, "$DB_NAME-wal", "$DB_NAME-shm")
        return names.sumOf { name ->
            val f = File(parent, name)
            if (f.exists() && f.isFile) f.length() else 0L
        }
    }

    fun measureBreakdown(context: Context, requestedCap: DiskCacheCap): StorageBreakdown {
        val budget = AdaptiveImagePolicy.safeDiskCacheInfo(context, requestedCap)
        return StorageBreakdown(
            vaultArtworkBytes = directorySizeBytes(vaultDir(context)),
            ephemeralCacheBytes = directorySizeBytes(ephemeralDir(context)),
            vaultDbBytes = measureVaultDbBytes(context),
            requestedCapBytes = budget.requestedBytes,
            effectiveCapBytes = budget.effectiveBytes,
            wasClamped = budget.wasClamped
        )
    }

    /**
     * Pure directory-level LRU trimmer used when lowering the combined cap or verifying eviction
     * behavior in unit tests. Deletes oldest-modified regular files (skipping Coil journal files).
     */
    fun trimDirectoryToLimit(dir: File, maxBytes: Long): Long {
        if (!dir.exists()) return 0L
        val files = dir.walkTopDown()
            .filter { it.isFile && !it.name.equals("journal", ignoreCase = true) && !it.name.endsWith(".tmp") }
            .sortedBy { it.lastModified() }
            .toMutableList()
        var currentSize = files.sumOf { it.length() }
        val limit = maxBytes.coerceAtLeast(0L)
        var removedBytes = 0L
        var idx = 0
        while (currentSize > limit && idx < files.size) {
            val victim = files[idx++]
            val len = victim.length()
            if (runCatching { victim.delete() }.getOrDefault(false)) {
                currentSize -= len
                removedBytes += len
            }
        }
        return removedBytes
    }

    /** Deletes files inside both persistent Vault and ephemeral artwork caches while preserving DB & JSON caches. */
    fun clearAllArtworkDirs(context: Context) {
        runCatching {
            val vDir = vaultDir(context)
            if (vDir.exists()) vDir.deleteRecursively()
        }
        runCatching {
            val eDir = ephemeralDir(context)
            if (eDir.exists()) eDir.deleteRecursively()
        }
    }

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * Gentle, rate-limit-safe background prefetch pass that copies/downloads owned Vault &
     * Timeline poster URLs into the persistent `vault_art/` disk cache so clearing Android
     * app cache never leaves already-owned titles blank.
     */
    suspend fun prefetchOwnedVaultArtwork(
        context: Context,
        vaultLoader: ImageLoader,
        posterUrls: List<String>,
        tier: EffectiveImageTier,
        requestedCap: DiskCacheCap,
        maxItems: Int = 40
    ): Int = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        if (!isOnline(appCtx)) return@withContext 0
        val budget = AdaptiveImagePolicy.safeDiskCacheInfo(appCtx, requestedCap)
        val split = splitBudget(budget.effectiveBytes)
        val currentVaultBytes = directorySizeBytes(vaultDir(appCtx))
        // Stop early when persistent cache is >= 88% full to avoid churning existing art
        if (currentVaultBytes >= (split.vaultBytes * 0.88).toLong()) return@withContext 0

        val normalized = posterUrls
            .asSequence()
            .map { it.trim() }
            .filter { it.startsWith("http://") || it.startsWith("https://") }
            .mapNotNull { PosterUrlUpgrader.resolveForTier(it, tier, AssetSlotKind.POSTER, targetWidthPx = 520) }
            .distinct()
            .take(maxItems)
            .toList()
        if (normalized.isEmpty()) return@withContext 0

        val fetched = AtomicInteger(0)
        val sem = Semaphore(permits = 2)
        coroutineScope {
            normalized.map { url ->
                async {
                    sem.withPermit {
                        runCatching {
                            val req = ImageRequest.Builder(appCtx)
                                .data(url)
                                .diskCacheKey(url)
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .build()
                            val result = vaultLoader.execute(req)
                            if (result is coil.request.SuccessResult) {
                                fetched.incrementAndGet()
                            }
                        }
                    }
                }
            }.awaitAll()
        }
        fetched.get()
    }
}
