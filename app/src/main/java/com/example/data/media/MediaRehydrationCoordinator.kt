package com.example.data.media

import android.content.Context
import android.util.Log
import com.example.data.local.MediaAssetKind
import com.example.data.local.MediaAssetRefEntity
import com.example.data.local.MediaAssetRefKey
import com.example.data.local.MediaRehydrationJobEntity
import com.example.data.local.MediaRehydrationState
import com.example.data.local.NovaDatabase
import com.example.data.local.SystemLogEntity
import com.example.data.remote.AniListClient
import com.example.data.remote.ProviderResult
import com.example.data.remote.TmdbClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.random.Random

data class MediaRehydrationSummary(
    val total: Int = 0,
    val completed: Int = 0,
    val queued: Int = 0,
    val pausedOfflineOrLimit: Int = 0,
    val unavailableCount: Int = 0,
    val isRunning: Boolean = false,
    val dismissed: Boolean = false
) {
    val isPaused: Boolean get() = pausedOfflineOrLimit > 0 && !isRunning
    val isActive: Boolean get() = isRunning && !dismissed
    val statusText: String
        get() = when {
            isPaused -> buildString {
                append("Artwork restore paused · $completed / $total")
                if (unavailableCount > 0) append(" · $unavailableCount unavailable")
            }
            else -> buildString {
                append("Restoring HD artwork · $completed / $total")
                if (unavailableCount > 0) append(" · $unavailableCount skipped")
            }
        }
}

/**
 * Throttled, self-healing background artwork rehydration coordinator.
 * - Shares a single Mutex + jitter + 429 backoff (zero request storms on restore).
 * - Prioritizes the currently visible screen (`promoteWork`).
 * - Aggregates ALL paused offline/429/404 work into ONE single grouped System Health Inbox card
 *   (`GROUPED_HEALTH_HASH`) so a restore never spams 50+ separate Health cards.
 */
object MediaRehydrationCoordinator {
    const val CATEGORY_MEDIA_REHYDRATE = "media_rehydrate_paused"
    const val GROUPED_HEALTH_HASH = "media_rehydration_grouped_v1"

    private val mutex = Mutex()
    private val _summary = MutableStateFlow(MediaRehydrationSummary())
    val summary: StateFlow<MediaRehydrationSummary> = _summary.asStateFlow()

    @Volatile
    private var bannerDismissed = false

    suspend fun enqueueRefs(
        context: Context,
        refs: List<Pair<MediaAssetRefEntity, Pair<String, String>>>, // ref -> (workId, unitId)
        priority: Int = 10
    ) = withContext(Dispatchers.IO) {
        if (refs.isEmpty()) return@withContext
        val dao = NovaDatabase.getInstance(context).novaDao()
        val now = System.currentTimeMillis()
        val existingMap = dao.getAllMediaRehydrationJobs().associateBy { it.refId }
        val toUpsert = refs.mapNotNull { (ref, owner) ->
            val existing = existingMap[ref.refId]
            if (existing?.state == MediaRehydrationState.DONE && !ref.localResolvedUrl.isNullOrBlank()) {
                return@mapNotNull null
            }
            MediaRehydrationJobEntity(
                refId = ref.refId,
                workId = owner.first,
                unitId = owner.second,
                priority = minOf(existing?.priority ?: priority, priority),
                state = MediaRehydrationState.QUEUED,
                attemptCount = 0,
                nextRunAtMs = now,
                lastError = null,
                updatedAtMs = now
            )
        }
        if (toUpsert.isNotEmpty()) {
            bannerDismissed = false
            dao.upsertMediaRehydrationJobs(toUpsert)
            refreshSummary(context)
        }
    }

    suspend fun promoteWork(context: Context, workId: String) = withContext(Dispatchers.IO) {
        if (workId.isBlank()) return@withContext
        NovaDatabase.getInstance(context).novaDao().promoteMediaRehydrationForWork(workId)
    }

    suspend fun cancelForWork(context: Context, workId: String) = withContext(Dispatchers.IO) {
        NovaDatabase.getInstance(context).novaDao().deleteMediaRehydrationJobsForWork(workId)
        refreshSummary(context)
    }

    suspend fun resumeAll(context: Context) = withContext(Dispatchers.IO) {
        val dao = NovaDatabase.getInstance(context).novaDao()
        val now = System.currentTimeMillis()
        bannerDismissed = false
        dao.resumeAllPausedMediaRehydrationJobs(now)
        dao.resolveOpenLogsByHash(GROUPED_HEALTH_HASH, now)
        refreshSummary(context)
    }

    suspend fun dismissBanner() {
        bannerDismissed = true
        _summary.value = _summary.value.copy(dismissed = true)
    }

    suspend fun dismissGroupedHealth(context: Context) = withContext(Dispatchers.IO) {
        val dao = NovaDatabase.getInstance(context).novaDao()
        dao.clearDismissedOrDoneMediaRehydrationJobs()
        dao.resolveOpenLogsByHash(GROUPED_HEALTH_HASH, System.currentTimeMillis())
        refreshSummary(context)
    }

    suspend fun refreshSummary(context: Context) = withContext(Dispatchers.IO) {
        val dao = NovaDatabase.getInstance(context).novaDao()
        val all = dao.getAllMediaRehydrationJobs()
        if (all.isEmpty()) {
            _summary.value = MediaRehydrationSummary(dismissed = bannerDismissed)
            dao.resolveOpenLogsByHash(GROUPED_HEALTH_HASH, System.currentTimeMillis())
            return@withContext
        }
        val completed = all.count { it.state == MediaRehydrationState.DONE }
        val queued = all.count { it.state == MediaRehydrationState.QUEUED }
        val paused = all.count {
            it.state == MediaRehydrationState.PAUSED_OFFLINE || it.state == MediaRehydrationState.PAUSED_RATE_LIMIT
        }
        val unavailable = all.count { it.state == MediaRehydrationState.FAILED_404 }
        val next = MediaRehydrationSummary(
            total = all.size,
            completed = completed,
            queued = queued,
            pausedOfflineOrLimit = paused,
            unavailableCount = unavailable,
            isRunning = mutex.isLocked,
            dismissed = bannerDismissed
        )
        _summary.value = next
        syncSingleGroupedHealthCard(dao, next)
    }

    /**
     * Drains up to [maxBatch] queued artwork refs safely with jitter & 429 cooldown protection.
     * Safe to invoke from both foreground restore and [com.example.platform.MediaRehydrationWorker].
     */
    suspend fun processQueueBatch(
        context: Context,
        tmdbClient: TmdbClient = TmdbClient(),
        aniListClient: AniListClient = AniListClient(),
        maxBatch: Int = 20
    ): Int = withContext(Dispatchers.IO) {
        if (!mutex.tryLock()) return@withContext 0
        var processed = 0
        try {
            val dao = NovaDatabase.getInstance(context).novaDao()
            refreshSummary(context)
            while (processed < maxBatch) {
                if (com.example.ai.RecapQueueCoordinator.isActivePrimaryRequestInFlight) {
                    break
                }
                val now = System.currentTimeMillis()
                val batch = dao.getNextRunnableMediaRehydrationJobs(now, limit = 1)
                val job = batch.firstOrNull() ?: break
                val ref = dao.getMediaAssetRef(job.refId)
                if (ref == null) {
                    dao.upsertMediaRehydrationJob(job.copy(state = MediaRehydrationState.DONE, updatedAtMs = now))
                    continue
                }

                val outcome = resolveSingleRef(context, ref, tmdbClient, aniListClient)
                when (outcome) {
                    is RefOutcome.Resolved -> {
                        dao.upsertMediaAssetRef(
                            ref.copy(
                                remotePath = outcome.remotePath ?: ref.remotePath,
                                localResolvedUrl = outcome.url,
                                lastVerifiedAt = now
                            )
                        )
                        dao.upsertMediaRehydrationJob(
                            job.copy(state = MediaRehydrationState.DONE, lastError = null, updatedAtMs = now)
                        )
                    }
                    RefOutcome.Unavailable404 -> {
                        // Silently fall back to obsidian gradient/monogram — never spam Health cards per 404
                        dao.upsertMediaRehydrationJob(
                            job.copy(state = MediaRehydrationState.FAILED_404, lastError = "Unavailable (404)", updatedAtMs = now)
                        )
                    }
                    is RefOutcome.RateLimited -> {
                        dao.upsertMediaRehydrationJob(
                            job.copy(
                                state = MediaRehydrationState.PAUSED_RATE_LIMIT,
                                attemptCount = job.attemptCount + 1,
                                nextRunAtMs = now + outcome.retryAfterMs,
                                lastError = outcome.reason,
                                updatedAtMs = now
                            )
                        )
                        break // Stop batch cleanly to honor provider ceiling
                    }
                    is RefOutcome.Offline -> {
                        dao.upsertMediaRehydrationJob(
                            job.copy(
                                state = MediaRehydrationState.PAUSED_OFFLINE,
                                attemptCount = job.attemptCount + 1,
                                nextRunAtMs = now + 60_000L,
                                lastError = outcome.reason,
                                updatedAtMs = now
                            )
                        )
                        break
                    }
                }
                processed++
                delay(Random.nextLong(650L, 1_150L))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w("NOVA_MEDIA", "Rehydration batch error: ${t.message}")
        } finally {
            mutex.unlock()
            refreshSummary(context)
        }
        processed
    }

    private sealed class RefOutcome {
        data class Resolved(val url: String, val remotePath: String? = null) : RefOutcome()
        data object Unavailable404 : RefOutcome()
        data class RateLimited(val reason: String, val retryAfterMs: Long = 20_000L) : RefOutcome()
        data class Offline(val reason: String) : RefOutcome()
    }

    private suspend fun resolveSingleRef(
        context: Context,
        ref: MediaAssetRefEntity,
        tmdbClient: TmdbClient,
        aniListClient: AniListClient
    ): RefOutcome {
        val tier = AdaptiveImagePolicy.resolveTier(context, ImageQualityMode.AUTO_ADAPTIVE, isEcoVault = false)
        // Fast path: already have a usable remote path/URL for TMDB/AniList
        val existingPath = ref.remotePath?.takeIf { it.isNotBlank() && it != "null" }
        if (existingPath != null && ref.provider == "anilist") {
            val upgraded = AdaptiveImagePolicy.upgradeAniListUrl(existingPath, tier)
            if (!upgraded.isNullOrBlank()) return RefOutcome.Resolved(upgraded, existingPath)
        }

        return when (ref.provider) {
            "tmdb" -> {
                if (existingPath != null && (existingPath.startsWith("/") || existingPath.startsWith("http"))) {
                    val url = AdaptiveImagePolicy.buildTmdbImageUrl(
                        existingPath,
                        tier,
                        isBackdropOrStill = ref.kind == MediaAssetKind.EP_STILL || ref.kind == MediaAssetKind.BACKDROP
                    )
                    if (!url.isNullOrBlank()) return RefOutcome.Resolved(url, existingPath)
                }
                // Self-healing lookup for missing/churned TMDB episode still or movie backdrop
                when (ref.kind) {
                    MediaAssetKind.EP_STILL -> {
                        if (ref.seasonNumber < 0 || ref.episodeNumber <= 0) return RefOutcome.Unavailable404
                        when (val res = tmdbClient.fetchEpisodeStillPath(ref.providerWorkId, ref.seasonNumber, ref.episodeNumber)) {
                            is ProviderResult.Success -> {
                                val fp = res.data ?: return RefOutcome.Unavailable404
                                val url = AdaptiveImagePolicy.buildTmdbImageUrl(fp, tier, isBackdropOrStill = true)
                                    ?: return RefOutcome.Unavailable404
                                RefOutcome.Resolved(url, fp)
                            }
                            is ProviderResult.Error -> mapProviderError(res)
                        }
                    }
                    MediaAssetKind.BACKDROP -> {
                        when (val res = tmdbClient.fetchMovieBackdropPaths(ref.providerWorkId, maxCount = 4)) {
                            is ProviderResult.Success -> {
                                val idx = (ref.episodeNumber.coerceAtLeast(1) - 1).coerceIn(0, (res.data.size - 1).coerceAtLeast(0))
                                val fp = res.data.getOrNull(idx) ?: return RefOutcome.Unavailable404
                                val url = AdaptiveImagePolicy.buildTmdbImageUrl(fp, tier, isBackdropOrStill = true)
                                    ?: return RefOutcome.Unavailable404
                                RefOutcome.Resolved(url, fp)
                            }
                            is ProviderResult.Error -> mapProviderError(res)
                        }
                    }
                    else -> RefOutcome.Unavailable404
                }
            }
            "anilist" -> {
                val idInt = ref.providerWorkId.toIntOrNull() ?: return RefOutcome.Unavailable404
                if (ref.kind == MediaAssetKind.POSTER || ref.kind == MediaAssetKind.VOLUME_COVER || ref.kind == MediaAssetKind.BACKDROP) {
                    when (val res = aniListClient.fetchDetails(idInt.toString())) {
                        is ProviderResult.Success -> {
                            val candidate = if (ref.kind == MediaAssetKind.BACKDROP) {
                                res.data.summary.backdropUrl ?: res.data.summary.posterUrl
                            } else {
                                res.data.summary.posterUrl
                            }
                            val upgraded = AdaptiveImagePolicy.upgradeAniListUrl(candidate, tier)
                                ?: return RefOutcome.Unavailable404
                            RefOutcome.Resolved(upgraded, candidate)
                        }
                        is ProviderResult.Error -> mapProviderError(res)
                    }
                } else {
                    RefOutcome.Unavailable404
                }
            }
            else -> RefOutcome.Unavailable404
        }
    }

    private fun mapProviderError(err: ProviderResult.Error): RefOutcome = when {
        err.code == 429 || err.category == "api_limit" -> RefOutcome.RateLimited(err.message, 25_000L)
        err.code == 404 || err.category == "not_found" -> RefOutcome.Unavailable404
        err.category == "network" -> RefOutcome.Offline(err.message)
        else -> RefOutcome.Unavailable404
    }

    private suspend fun syncSingleGroupedHealthCard(
        dao: com.example.data.local.NovaDao,
        s: MediaRehydrationSummary
    ) {
        val now = System.currentTimeMillis()
        if (!s.isPaused) {
            dao.resolveOpenLogsByHash(GROUPED_HEALTH_HASH, now)
            return
        }
        val existing = dao.findOpenLogByHash(GROUPED_HEALTH_HASH)
        val humanText = buildString {
            append("${s.completed} / ${s.total} artwork refs ready")
            if (s.pausedOfflineOrLimit > 0) append(" · ${s.pausedOfflineOrLimit} paused (offline/rate limit)")
            if (s.unavailableCount > 0) append(" · ${s.unavailableCount} unavailable")
            append(". Notes and recaps remain 100% readable offline.")
        }
        dao.upsertSystemLog(
            SystemLogEntity(
                id = existing?.id ?: UUID.randomUUID().toString(),
                hash = GROUPED_HEALTH_HASH,
                category = CATEGORY_MEDIA_REHYDRATE,
                title = "Artwork restore paused",
                humanText = humanText,
                rawJson = "",
                count = s.pausedOfflineOrLimit,
                firstAt = existing?.firstAt ?: now,
                lastAt = now,
                readAt = existing?.readAt,
                resolvedAt = null
            )
        )
    }

    /** Convenience helper to ensure a single episode still ref exists in `media_asset_refs` and return its `ref_id`. */
    suspend fun ensureEpisodeStillRef(
        context: Context,
        provider: String,
        providerWorkId: String,
        seasonNumber: Int,
        episodeNumber: Int,
        remotePath: String?,
        workId: String,
        unitId: String,
        enqueueIfMissing: Boolean = true
    ): String {
        val dao = NovaDatabase.getInstance(context).novaDao()
        val normProvider = MediaAssetRefKey.normalizeProvider(provider)
        val refId = MediaAssetRefKey.buildRefId(
            provider = normProvider,
            kind = MediaAssetKind.EP_STILL,
            providerWorkId = providerWorkId,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber
        )
        val now = System.currentTimeMillis()
        val existing = dao.getMediaAssetRef(refId)
        val cleanPath = remotePath?.takeIf { it.isNotBlank() && it != "null" }
        val resolvedUrl = cleanPath?.let {
            if (normProvider == "tmdb") {
                AdaptiveImagePolicy.buildTmdbImageUrl(it, EffectiveImageTier.HIGH_4K, isBackdropOrStill = true)
            } else {
                AdaptiveImagePolicy.upgradeAniListUrl(it, EffectiveImageTier.HIGH_4K)
            }
        } ?: existing?.localResolvedUrl

        val updated = MediaAssetRefEntity(
            refId = refId,
            provider = normProvider,
            kind = MediaAssetKind.EP_STILL,
            providerWorkId = providerWorkId.trim(),
            seasonNumber = if (seasonNumber >= 0) seasonNumber else MediaAssetRefKey.NO_SEASON,
            episodeNumber = if (episodeNumber >= 0) episodeNumber else MediaAssetRefKey.NO_EPISODE,
            entityId = MediaAssetRefKey.NO_ENTITY,
            remotePath = cleanPath ?: existing?.remotePath,
            aspectHint = "16:9",
            preferredQualityHint = "original",
            checksumOrUpdatedAt = now,
            localResolvedUrl = resolvedUrl,
            lastVerifiedAt = if (!resolvedUrl.isNullOrBlank()) now else (existing?.lastVerifiedAt ?: 0L)
        )
        dao.upsertMediaAssetRef(updated)
        if (enqueueIfMissing && resolvedUrl.isNullOrBlank()) {
            enqueueRefs(context, listOf(updated to (workId to unitId)), priority = 5)
        }
        return refId
    }
}
