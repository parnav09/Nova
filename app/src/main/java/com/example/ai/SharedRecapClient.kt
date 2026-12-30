package com.example.ai

import android.content.Context
import com.example.data.local.EpisodeRecapPageEntity
import com.example.data.remote.ApiConfigProvider
import com.example.data.remote.ApiConfigRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

data class SharedRecapPageDto(
    val pageUnitNumber: Int,
    val recapFormatVersion: Int,
    val contentHash: String,
    val pageJson: JSONObject
)

sealed interface SharedClaimResult {
    data object UnconfiguredOrOffline : SharedClaimResult
    data class Resolved(
        val cached: List<SharedRecapPageDto>,
        val claimedByYou: List<Int>,
        val lockedByOther: List<Int>,
        val earliestLeaseExpiresAt: String? = null
    ) : SharedClaimResult
}

/**
 * Silent, ID-based client for the Supabase shared recap cache & atomic collision locks.
 *
 * Security & Privacy Guarantees:
 * - Uses ONLY `SUPABASE_URL` + publishable/anon `SUPABASE_ANON_KEY` (never `service_role`).
 * - Reuses `GeminiRestClient.sharedHttpClient`'s connection pool with tight timeouts (8s connect / 14s read).
 * - Gracefully no-ops whenever Supabase credentials are blank or unreachable.
 * - Transfers ONLY public episode recap JSON — never `My Ep Memory`, Manual notes, `progress_log`,
 *   `USER_OVERRIDDEN` flags, or Gemini API keys.
 * - Never logs keys or tokens.
 */
object SharedRecapClient {
    private const val PREFS_NAME = "nova_shared_recap_client"
    private const val KEY_OWNER_CLIENT_ID = "owner_client_id"
    const val DEFAULT_LEASE_SECONDS = 95
    const val POLL_INTERVAL_MS = 2_500L
    const val MAX_PEER_WAIT_POLLS = 44 // ~110s covering the 95s lease + expiry margin

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var cachedOwnerClientId: String = ""

    private val supabaseHttpClient by lazy {
        GeminiRestClient.sharedHttpClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(14, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    private fun config(): ApiConfigProvider = ApiConfigRegistry.current

    fun isConfigured(): Boolean = config().hasSupabaseConfig

    fun getOrCreateOwnerClientId(context: Context?): String {
        if (cachedOwnerClientId.length >= 8) return cachedOwnerClientId
        val ctx = context?.applicationContext
        if (ctx != null) {
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existing = prefs.getString(KEY_OWNER_CLIENT_ID, null)?.trim().orEmpty()
            if (existing.length >= 8) {
                cachedOwnerClientId = existing
                return existing
            }
            val created = "nova_${UUID.randomUUID().toString().replace("-", "")}"
            prefs.edit().putString(KEY_OWNER_CLIENT_ID, created).apply()
            cachedOwnerClientId = created
            return created
        }
        val ephemeral = "nova_${UUID.randomUUID().toString().replace("-", "")}"
        cachedOwnerClientId = ephemeral
        return ephemeral
    }

    private fun normalizedBaseUrl(rawUrl: String): String {
        var clean = rawUrl.trim().trimEnd('/')
        if (clean.endsWith("/rest/v1", ignoreCase = true)) {
            clean = clean.dropLast("/rest/v1".length).trimEnd('/')
        }
        return clean
    }

    private fun isJwtKey(key: String): Boolean =
        key.startsWith("eyJ") && key.count { it == '.' } == 2

    private fun Request.Builder.addSupabaseHeaders(rawKey: String): Request.Builder {
        val cleanKey = rawKey.trim()
        return this
            .addHeader("apikey", cleanKey)
            .apply {
                // Legacy anon keys are JWTs; newer sb_publishable_... keys use apikey only.
                if (isJwtKey(cleanKey)) {
                    addHeader("Authorization", "Bearer $cleanKey")
                }
            }
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "application/json")
    }

    /**
     * Lock-free read-only lookup for fast-lane cache hits (bypasses `recapMutex` and never
     * acquires premature locks on multi-chunk batches).
     */
    suspend fun fetchSharedPagesRange(
        workKey: String,
        unitKey: String,
        streamKey: String,
        fromPage: Int,
        toPage: Int
    ): List<SharedRecapPageDto> = withContext(Dispatchers.IO) {
        val cfg = config()
        if (!cfg.hasSupabaseConfig || fromPage > toPage) return@withContext emptyList()
        runCatching {
            val encWork = URLEncoder.encode(workKey, "UTF-8")
            val encUnit = URLEncoder.encode(unitKey, "UTF-8")
            val encStream = URLEncoder.encode(streamKey, "UTF-8")
            val baseUrl = normalizedBaseUrl(cfg.supabaseUrl)
            if (baseUrl.isBlank()) return@withContext emptyList()
            val url = "$baseUrl/rest/v1/shared_recap_pages" +
                "?select=page_unit_number,recap_format_version,content_hash,episode_page_json" +
                "&work_key=eq.$encWork" +
                "&unit_key=eq.$encUnit" +
                "&stream_key=eq.$encStream" +
                "&page_unit_number=gte.$fromPage" +
                "&page_unit_number=lte.$toPage" +
                "&order=page_unit_number.asc"
            val req = Request.Builder()
                .url(url)
                .addSupabaseHeaders(cfg.supabaseAnonKey)
                .get()
                .build()
            supabaseHttpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                val body = res.body?.string().orEmpty()
                if (body.isBlank()) return@use emptyList()
                parsePageRows(JSONArray(body))
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Read-only single-page check used when opening Recap Actions on a `USER_OVERRIDDEN` page
     * to decide whether `"Use Pre-Built Library"` should be displayed.
     */
    suspend fun fetchSingleSharedPage(
        workKey: String,
        unitKey: String,
        streamKey: String,
        pageUnitNumber: Int
    ): SharedRecapPageDto? =
        fetchSharedPagesRange(workKey, unitKey, streamKey, pageUnitNumber, pageUnitNumber).firstOrNull()

    /**
     * Atomic per-chunk claim RPC (`claim_recap_pages`).
     * Cleans expired leases, returns `cached` JSON hits, `claimed_by_you`, or `locked_by_other`.
     */
    suspend fun claimRecapPages(
        workKey: String,
        unitKey: String,
        streamKey: String,
        pageNumbers: List<Int>,
        ownerClientId: String,
        requestId: String,
        leaseSeconds: Int = DEFAULT_LEASE_SECONDS
    ): SharedClaimResult = withContext(Dispatchers.IO) {
        val cfg = config()
        val cleanPages = pageNumbers.distinct().sorted().take(25)
        if (!cfg.hasSupabaseConfig || cleanPages.isEmpty()) {
            return@withContext SharedClaimResult.UnconfiguredOrOffline
        }
        runCatching {
            val payload = JSONObject().apply {
                put("p_work_key", workKey)
                put("p_unit_key", unitKey)
                put("p_stream_key", streamKey)
                put("p_page_numbers", JSONArray().apply { cleanPages.forEach { put(it) } })
                put("p_owner_client_id", ownerClientId)
                put("p_request_id", requestId)
                put("p_lease_seconds", leaseSeconds.coerceIn(30, 180))
            }
            val baseUrl = normalizedBaseUrl(cfg.supabaseUrl)
            if (baseUrl.isBlank()) return@withContext SharedClaimResult.UnconfiguredOrOffline
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/rpc/claim_recap_pages")
                .addSupabaseHeaders(cfg.supabaseAnonKey)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            supabaseHttpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use SharedClaimResult.UnconfiguredOrOffline
                val raw = res.body?.string().orEmpty()
                if (raw.isBlank()) return@use SharedClaimResult.UnconfiguredOrOffline
                val arr = JSONArray(raw)
                val cached = mutableListOf<SharedRecapPageDto>()
                val claimed = mutableListOf<Int>()
                val locked = mutableListOf<Int>()
                var earliestExpiry: String? = null
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val pNum = obj.optInt("page_unit_number", -1)
                    if (pNum < 0) continue
                    when (obj.optString("status", "")) {
                        "cached" -> {
                            val pageObj = obj.optJSONObject("episode_page_json") ?: JSONObject()
                            cached.add(
                                SharedRecapPageDto(
                                    pageUnitNumber = pNum,
                                    recapFormatVersion = obj.optInt("recap_format_version", 3),
                                    contentHash = obj.optString("content_hash", ""),
                                    pageJson = pageObj
                                )
                            )
                        }
                        "claimed_by_you" -> claimed.add(pNum)
                        "locked_by_other" -> {
                            locked.add(pNum)
                            val exp = obj.optString("lease_expires_at", "").takeIf { it.isNotBlank() }
                            if (exp != null && (earliestExpiry == null || exp < earliestExpiry!!)) {
                                earliestExpiry = exp
                            }
                        }
                    }
                }
                SharedClaimResult.Resolved(
                    cached = cached,
                    claimedByYou = claimed,
                    lockedByOther = locked,
                    earliestLeaseExpiresAt = earliestExpiry
                )
            }
        }.getOrDefault(SharedClaimResult.UnconfiguredOrOffline)
    }

    /**
     * Strictly insert-only commit (`commit_shared_recap_pages` with `ON CONFLICT DO NOTHING` server-side).
     * Never uploads `My Ep Memory`, Manual notes, `progress_log`, or `USER_OVERRIDDEN` flags.
     */
    suspend fun commitSharedRecapPages(
        identity: RecapIdentityKey,
        mediaType: String,
        subtype: String,
        pages: List<EpisodeRecapPageEntity>,
        ownerClientId: String,
        requestId: String,
        renewPages: List<Int> = emptyList(),
        leaseSeconds: Int = DEFAULT_LEASE_SECONDS
    ): Boolean = withContext(Dispatchers.IO) {
        val cfg = config()
        val workKey = identity.workKey ?: return@withContext false
        if (!cfg.hasSupabaseConfig || pages.isEmpty()) return@withContext false
        runCatching {
            val pagesArr = JSONArray().apply {
                pages.take(25).forEach { entity ->
                    val pub = entityToPublicJson(entity)
                    put(
                        JSONObject().apply {
                            put("page_unit_number", entity.pageUnitNumber)
                            put("recap_format_version", entity.recapFormatVersion)
                            put("content_hash", sha256Hex(pub.toString()))
                            put("episode_page_json", pub)
                        }
                    )
                }
            }
            val metaObj = JSONObject().apply {
                put("provider", identity.primarySource.trim().lowercase())
                put("provider_work_id", identity.primaryProviderId.trim())
                put("media_type", RecapIdentityKey.mediaBucketFor(mediaType, subtype))
                put("canonical_title", identity.canonicalTitle.take(200))
                put("folder_slug", identity.folderSlug)
                put("season_number", identity.seasonNumber)
                put("part_number", identity.partNumber)
                put("episode_offset", identity.episodeOffset)
            }
            val payload = JSONObject().apply {
                put("p_work_key", workKey)
                put("p_unit_key", identity.unitKey)
                put("p_stream_key", identity.streamKey)
                put("p_pages_json", pagesArr)
                put("p_owner_client_id", ownerClientId)
                put("p_metadata_json", metaObj)
                put("p_request_id", requestId)
                if (renewPages.isNotEmpty()) {
                    put("p_renew_pages", JSONArray().apply { renewPages.take(25).forEach { put(it) } })
                }
                put("p_lease_seconds", leaseSeconds.coerceIn(30, 180))
            }
            val baseUrl = normalizedBaseUrl(cfg.supabaseUrl)
            if (baseUrl.isBlank()) return@withContext false
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/rpc/commit_shared_recap_pages")
                .addSupabaseHeaders(cfg.supabaseAnonKey)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            supabaseHttpClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    /**
     * Immediately releases active locks owned by `(ownerClientId, requestId)` on cancel, offline,
     * `DAILY_QUOTA`, or auth failure so waiting peers auto-claim cleanly without sitting out 95s.
     */
    suspend fun releaseRecapLocks(
        workKey: String?,
        unitKey: String,
        streamKey: String,
        pageNumbers: List<Int>,
        ownerClientId: String,
        requestId: String? = null
    ): Int = withContext(Dispatchers.IO) {
        val cfg = config()
        val cleanPages = pageNumbers.distinct().take(25)
        if (!cfg.hasSupabaseConfig || workKey.isNullOrBlank() || cleanPages.isEmpty()) {
            return@withContext 0
        }
        runCatching {
            val payload = JSONObject().apply {
                put("p_work_key", workKey)
                put("p_unit_key", unitKey)
                put("p_stream_key", streamKey)
                put("p_page_numbers", JSONArray().apply { cleanPages.forEach { put(it) } })
                put("p_owner_client_id", ownerClientId)
                if (!requestId.isNullOrBlank()) {
                    put("p_request_id", requestId)
                }
            }
            val baseUrl = normalizedBaseUrl(cfg.supabaseUrl)
            if (baseUrl.isBlank()) return@withContext 0
            val req = Request.Builder()
                .url("$baseUrl/rest/v1/rpc/release_recap_locks")
                .addSupabaseHeaders(cfg.supabaseAnonKey)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            supabaseHttpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use 0
                res.body?.string()?.trim()?.toIntOrNull() ?: 0
            }
        }.getOrDefault(0)
    }

    private fun parsePageRows(arr: JSONArray): List<SharedRecapPageDto> {
        val out = mutableListOf<SharedRecapPageDto>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val pNum = obj.optInt("page_unit_number", -1)
            if (pNum < 0) continue
            val pageObj = obj.optJSONObject("episode_page_json") ?: JSONObject()
            out.add(
                SharedRecapPageDto(
                    pageUnitNumber = pNum,
                    recapFormatVersion = obj.optInt("recap_format_version", 3),
                    contentHash = obj.optString("content_hash", ""),
                    pageJson = pageObj
                )
            )
        }
        return out
    }

    /** Extracts strictly public recap content (excludes local media refs, memories, manual notes). */
    fun entityToPublicJson(entity: EpisodeRecapPageEntity): JSONObject = JSONObject().apply {
        val beatsArr = runCatching { JSONArray(entity.beatsJson) }.getOrDefault(JSONArray())
        val entitiesArr = runCatching { JSONArray(entity.entitiesJson) }.getOrDefault(JSONArray())
        put("display_label", entity.displayLabel)
        put("hook_title", entity.hookTitle)
        put("prev_bridge", entity.prevBridge)
        put("pulse_lines", runCatching { JSONArray(entity.pulseLinesJson) }.getOrDefault(JSONArray()))
        put("beats", beatsArr)
        put("entities", entitiesArr)
        // Additive Movie Act spread inside the single page_unit_number = 1 row (zero SQL/version bump)
        if (entity.pageUnitNumber == 1 && beatsArr.length() >= 2 && isMovieActBeats(beatsArr)) {
            put("acts", beatsArr)
        }
        put("next_up_hook", entity.nextUpHook)
        put("is_major_twist", entity.isMajorTwist)
        put("recap_format_version", RecapPromptConfig.RECAP_FORMAT_VERSION_V3)
    }

    private fun isMovieActBeats(beatsArr: JSONArray): Boolean {
        var actHits = 0
        for (i in 0 until beatsArr.length()) {
            val epRef = beatsArr.optJSONObject(i)?.optString("epRef", "").orEmpty().trim()
            if (epRef.startsWith("act", ignoreCase = true) || epRef.equals("ending", ignoreCase = true)) {
                actHits++
            }
        }
        return actHits >= 2
    }

    fun publicJsonToEntity(
        workId: String,
        unitId: String,
        storageKey: String,
        generationId: Long,
        nowMs: Long,
        dto: SharedRecapPageDto
    ): EpisodeRecapPageEntity {
        val j = dto.pageJson
        val rawBeats = j.optJSONArray("beats")
        val rawActs = j.optJSONArray("acts")
        val effectiveBeatsJson = when {
            rawBeats != null && rawBeats.length() > 0 -> rawBeats.toString()
            rawActs != null && rawActs.length() > 0 -> rawActs.toString()
            else -> "[]"
        }
        return EpisodeRecapPageEntity(
            workId = workId,
            unitId = unitId,
            pageUnitNumber = dto.pageUnitNumber,
            storageKey = storageKey,
            displayLabel = j.optString("display_label", "EPISODE ${dto.pageUnitNumber.toString().padStart(2, '0')}"),
            hookTitle = j.optString("hook_title", ""),
            prevBridge = j.optString("prev_bridge", ""),
            pulseLinesJson = j.optJSONArray("pulse_lines")?.toString() ?: "[]",
            beatsJson = effectiveBeatsJson,
            entitiesJson = j.optJSONArray("entities")?.toString() ?: "[]",
            nextUpHook = j.optString("next_up_hook", ""),
            mediaRefId = null,
            isMajorTwist = j.optBoolean("is_major_twist", false),
            generationId = generationId,
            recapFormatVersion = RecapPromptConfig.RECAP_FORMAT_VERSION_V3,
            updatedAt = nowMs
        )
    }

    private fun sha256Hex(raw: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val chars = CharArray(bytes.size * 2)
        val hex = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }
}
