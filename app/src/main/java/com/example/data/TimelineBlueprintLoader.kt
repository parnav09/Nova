package com.example.data

import android.content.Context
import android.util.Log
import com.example.domain.BlueprintCatalogParser
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.TmdbEndpoints
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Deduplicates concurrent identical network requests so fast scrolling or tapping
 * never fans out duplicate API calls to AniList or the TMDB Cloudflare Worker.
 */
class SingleFlightCoordinator {
    private val mutex = Mutex()
    private val inFlight = ConcurrentHashMap<String, Deferred<Any?>>()

    @Suppress("UNCHECKED_CAST")
    suspend fun <T> run(key: String, block: suspend () -> T): T = coroutineScope {
        val existing: Deferred<T>? = mutex.withLock {
            inFlight[key] as? Deferred<T>
        }
        if (existing != null && existing.isActive) {
            return@coroutineScope existing.await()
        }
        val deferred = async { block() }
        mutex.withLock { inFlight[key] = deferred }
        try {
            deferred.await()
        } finally {
            mutex.withLock {
                if (inFlight[key] === deferred) inFlight.remove(key)
            }
        }
    }
}

/**
 * Offline-first loader for the curated watch-order blueprint catalog:
 * 1. Immediately loads bundled assets/timeline_blueprints.json (0ms network cost).
 * 2. Optionally syncs remote edge-cached updates from a Cloudflare Worker manifest URL
 *    using ETag conditional requests (silent zero-error fallback when unconfigured or offline).
 */
class TimelineBlueprintLoader(
    private val context: Context,
    private val httpClient: OkHttpClient = com.example.data.remote.NovaHttpPool.derive(
        connectTimeoutSec = 5L,
        readTimeoutSec = 6L,
        writeTimeoutSec = 6L
    )
) {
    @Volatile
    private var memoryCatalog: StoryBlueprintCatalog? = null

    suspend fun loadBundled(): StoryBlueprintCatalog = withContext(Dispatchers.IO) {
        memoryCatalog?.let { return@withContext it }
        val raw = runCatching {
            context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
        }.getOrDefault("")
        val parsed = BlueprintCatalogParser.parseCatalog(raw)
        memoryCatalog = parsed
        parsed
    }

    /**
     * Optional Cloudflare Worker manifest sync. If a remote blueprint JSON is valid and newer,
     * returns it alongside its ETag so NovaRepository can persist it into Room meta_cache.
     */
    suspend fun fetchRemoteManifestIfProxyConfigured(
        cachedEtag: String?
    ): Pair<String, String?>? = withContext(Dispatchers.IO) {
        if (!TmdbEndpoints.isUsingProxy) return@withContext null
        val workerOrigin = extractOrigin(TmdbEndpoints.apiBaseUrl) ?: return@withContext null
        val url = "$workerOrigin/nova/timelines/manifest.json"
        try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .apply {
                    if (!cachedEtag.isNullOrBlank()) header("If-None-Match", cachedEtag)
                }
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (res.code == 304) return@withContext null
                if (!res.isSuccessful) return@withContext null
                val body = res.body?.string().orEmpty()
                val parsed = BlueprintCatalogParser.parseCatalog(body)
                if (parsed.blueprints.isEmpty()) return@withContext null
                memoryCatalog = parsed
                body to res.header("ETag")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d("NOVA_TIMELINE", "Worker blueprint sync skipped: ${t.message}")
            null
        }
    }

    /**
     * Fetches the compact edge-cached Release Radar delta digest (1 HTTP call per phone per 12h)
     * using ETag conditional requests. Returns null on 304, unconfigured proxy, or offline.
     */
    suspend fun fetchRadarDigestIfProxyConfigured(
        sinceVersion: Int,
        cachedEtag: String?
    ): Pair<String, String?>? = withContext(Dispatchers.IO) {
        if (!TmdbEndpoints.isUsingProxy) return@withContext null
        val workerOrigin = extractOrigin(TmdbEndpoints.apiBaseUrl) ?: return@withContext null
        val url = "$workerOrigin/nova/radar/digest.json?since=$sinceVersion"
        try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .apply {
                    if (!cachedEtag.isNullOrBlank()) header("If-None-Match", cachedEtag)
                }
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (res.code == 304 || !res.isSuccessful) return@withContext null
                val body = res.body?.string().orEmpty()
                if (body.isBlank()) return@withContext null
                body to res.header("ETag")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d("NOVA_TIMELINE", "Worker radar digest skipped: ${t.message}")
            null
        }
    }

    /**
     * Fetches a single franchise's full phase/saga bundle (including official logoUrl & posters)
     * from the Cloudflare Worker edge cache.
     */
    suspend fun fetchFranchiseBundleIfProxyConfigured(
        franchiseKey: String,
        cachedEtag: String?
    ): Pair<String, String?>? = withContext(Dispatchers.IO) {
        if (!TmdbEndpoints.isUsingProxy || franchiseKey.isBlank()) return@withContext null
        val workerOrigin = extractOrigin(TmdbEndpoints.apiBaseUrl) ?: return@withContext null
        val url = "$workerOrigin/nova/franchise/${franchiseKey.lowercase()}.json"
        try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .apply {
                    if (!cachedEtag.isNullOrBlank()) header("If-None-Match", cachedEtag)
                }
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (res.code == 304 || !res.isSuccessful) return@withContext null
                val body = res.body?.string().orEmpty()
                if (body.isBlank()) return@withContext null
                body to res.header("ETag")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d("NOVA_TIMELINE", "Worker franchise bundle skipped for $franchiseKey: ${t.message}")
            null
        }
    }

    /**
     * Fetches the pre-baked multi-user Discovery Bundle (1 edge-cached KV snapshot replacing
     * 10-12 parallel Universe startup requests per user) using ETag conditional revalidation.
     */
    suspend fun fetchDiscoveryBundleIfProxyConfigured(
        cachedEtag: String?
    ): Pair<String, String?>? = withContext(Dispatchers.IO) {
        val workerOrigin = TmdbEndpoints.workerOrigin ?: return@withContext null
        val url = "$workerOrigin/nova/discovery/bundle"
        try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .apply {
                    if (!cachedEtag.isNullOrBlank()) header("If-None-Match", cachedEtag)
                }
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (res.code == 304 || !res.isSuccessful) return@withContext null
                val body = res.body?.string().orEmpty()
                if (body.isBlank()) return@withContext null
                body to res.header("ETag")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d("NOVA_DISCOVERY", "Worker discovery bundle skipped: ${t.message}")
            null
        }
    }

    fun updateMemoryCache(catalog: StoryBlueprintCatalog) {
        if (catalog.blueprints.isNotEmpty()) {
            memoryCatalog = catalog
        }
    }

    private fun extractOrigin(baseUrl: String): String? {
        return Regex("^(https?://[^/]+)").find(baseUrl)?.groupValues?.getOrNull(1)
    }

    companion object {
        const val ASSET_NAME = "timeline_blueprints.json"
        const val CACHE_KEY_MANIFEST = "timeline_blueprints_manifest_v2"
        const val CACHE_KEY_ETAG = "timeline_blueprints_etag_v2"
        const val CACHE_KEY_DIGEST_ETAG = "radar_digest_etag_v1"
        const val CACHE_KEY_DIGEST_VER = "radar_digest_version_v1"
        const val CACHE_KEY_BUNDLE_ETAG = "discovery_bundle_etag_v1"
        const val CACHE_KEY_BUNDLE_JSON = "discovery_bundle_json_v1"
        const val MANIFEST_TTL_MS = 24L * 60L * 60_000L
        const val TMDB_COLLECTION_TTL_MS = 7L * 24L * 60L * 60_000L
        const val LOGO_CACHE_TTL_MS = 30L * 24L * 60L * 60_000L

        /** Parses compact edge-cached delta metadata updates from /nova/radar/digest.json. */
        fun parseRadarDigestPatches(rawJson: String): List<RadarDigestPatch> = runCatching {
            val root = org.json.JSONObject(rawJson)
            val arr = root.optJSONArray("updatedItems") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val source = o.optString("source").trim().lowercase()
                    val providerId = o.optString("providerId").trim()
                    if (source.isBlank() || providerId.isBlank()) continue
                    add(
                        RadarDigestPatch(
                            source = source,
                            providerId = providerId,
                            airingStatus = o.optString("airingStatus").takeIf { it.isNotBlank() && it != "null" },
                            releaseDate = o.optString("releaseDate").takeIf { it.isNotBlank() && it != "null" },
                            totalEpisodes = o.optInt("totalEpisodes", -1).takeIf { it > 0 },
                            runtimeMin = o.optInt("runtimeMin", -1).takeIf { it > 0 },
                            nextAiringAt = o.optLong("nextAiringAt", -1L).takeIf { it > 0L },
                            nextAiringEp = o.optInt("nextAiringEp", -1).takeIf { it > 0 }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}

data class RadarDigestPatch(
    val source: String,
    val providerId: String,
    val airingStatus: String? = null,
    val releaseDate: String? = null,
    val totalEpisodes: Int? = null,
    val runtimeMin: Int? = null,
    val nextAiringAt: Long? = null,
    val nextAiringEp: Int? = null
)

