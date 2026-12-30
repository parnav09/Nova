package com.example.ai

import android.content.Context
import com.example.data.NovaRepository
import com.example.data.local.RecapJobEntity
import com.example.data.local.VaultWorkView
import com.example.data.remote.ApiConfigRegistry
import com.example.domain.NovaTextUtils
import com.example.platform.RecapQueueWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import org.json.JSONArray
import org.json.JSONObject
import android.os.SystemClock
import android.util.Log
import com.example.data.remote.VerifiedRecapContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * Single process-wide queue orchestrator for the Toggle-Strict, Identity-Locked,
 * Ordered 4-Stream Chunked Auto-Recap Engine.
 *
 * Concurrency & isolation guarantees:
 * - Dedicated [recapMutex] completely isolated from TMDB/AniList `VaultSyncLock.mutex`.
 * - Global Gemini concurrency = 1 with polite inter-request jitter (2.5–4.0s).
 * - Global circuit breakers (`PAUSED_QUOTA`, `PAUSED_AUTH`) stop queue hammering immediately.
 * - `PAUSED_FORMAT_ERROR` isolates ONLY the failing show so healthy shows behind it continue.
 */
data class ActiveRecapPhase(
    val workId: String,
    val storageKey: String,
    val label: String,
    val updatedAtMs: Long
)

object RecapQueueCoordinator {
    val recapMutex: Mutex = Mutex()
    private const val PERF_LOG_TAG = "RecapPerf"
    private const val PERF_RING_CAPACITY = 5
    private const val CTX_CACHE_TTL_MS = 15L * 60_000L
    private const val CTX_CACHE_MAX_ENTRIES = 24

    private data class CachedVerifiedContext(
        val context: VerifiedRecapContext?,
        val fetchedAtMs: Long,
        val workId: String,
        val unitId: String,
        val seasonNumber: Int,
        val maxEp: Int
    )

    private val ctxCacheLock = Any()
    private val verifiedCtxLru = object : LinkedHashMap<String, CachedVerifiedContext>(CTX_CACHE_MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedVerifiedContext>?): Boolean =
            size > CTX_CACHE_MAX_ENTRIES
    }

    private val perfRingLock = Any()
    private val perfRingBuffer = ArrayDeque<String>(PERF_RING_CAPACITY)
    private val _recentPerfLines = MutableStateFlow<List<String>>(emptyList())
    val recentPerfLines: StateFlow<List<String>> = _recentPerfLines.asStateFlow()

    fun invalidateVerifiedContextCache(workId: String? = null) {
        synchronized(ctxCacheLock) {
            if (workId.isNullOrBlank()) {
                verifiedCtxLru.clear()
            } else {
                val it = verifiedCtxLru.entries.iterator()
                while (it.hasNext()) {
                    if (it.next().value.workId == workId) it.remove()
                }
            }
        }
    }

    fun clearModelCooldowns(context: Context? = null) {
        GeminiRestClient.clearAllModelCooldowns()
        if (context != null) {
            com.example.data.remote.GeminiByokKeyStore.clearModelCooldowns(context)
        }
    }

    private fun getCachedVerifiedContext(workId: String, unitId: String, seasonNumber: Int, maxEp: Int): Pair<Boolean, VerifiedRecapContext?> {
        val now = System.currentTimeMillis()
        val exactKey = "$workId|$unitId|$seasonNumber|$maxEp"
        synchronized(ctxCacheLock) {
            verifiedCtxLru[exactKey]?.let { entry ->
                if (now - entry.fetchedAtMs < CTX_CACHE_TTL_MS) {
                    return true to entry.context
                } else {
                    verifiedCtxLru.remove(exactKey)
                }
            }
            // Reuse a wider cached range for the exact same (workId, unitId, seasonNumber)
            val wider = verifiedCtxLru.values.firstOrNull { entry ->
                (now - entry.fetchedAtMs) < CTX_CACHE_TTL_MS &&
                    entry.workId == workId &&
                    entry.unitId == unitId &&
                    entry.seasonNumber == seasonNumber &&
                    entry.maxEp >= maxEp &&
                    entry.context != null
            }
            if (wider != null) {
                val sliced = wider.context?.let { ctx ->
                    ctx.copy(episodes = ctx.episodes.filter { it.number <= maxEp })
                }
                return true to sliced
            }
            return false to null
        }
    }

    private fun putCachedVerifiedContext(workId: String, unitId: String, seasonNumber: Int, maxEp: Int, ctx: VerifiedRecapContext?) {
        val exactKey = "$workId|$unitId|$seasonNumber|$maxEp"
        synchronized(ctxCacheLock) {
            verifiedCtxLru[exactKey] = CachedVerifiedContext(
                context = ctx,
                fetchedAtMs = System.currentTimeMillis(),
                workId = workId,
                unitId = unitId,
                seasonNumber = seasonNumber,
                maxEp = maxEp
            )
        }
    }

    private fun recordPerfLine(line: String, isWarning: Boolean = false) {
        if (isWarning) Log.w(PERF_LOG_TAG, line) else Log.i(PERF_LOG_TAG, line)
        val snapshot = synchronized(perfRingLock) {
            if (perfRingBuffer.size >= PERF_RING_CAPACITY) perfRingBuffer.removeFirst()
            perfRingBuffer.addLast(line)
            perfRingBuffer.toList().asReversed()
        }
        _recentPerfLines.value = snapshot
    }

    @Volatile
    private var globalQuotaPauseUntilMs: Long = 0L

    @Volatile
    private var globalAuthBlocked: Boolean = false

    @Volatile
    private var activeFocusWorkId: String? = null

    @Volatile
    private var activeRunningWorkId: String? = null

    @Volatile
    private var activeRunningStorageKey: String? = null

    @Volatile
    var isActivePrimaryRequestInFlight: Boolean = false
        private set

    private val _activePhase = MutableStateFlow<ActiveRecapPhase?>(null)
    val activePhase: StateFlow<ActiveRecapPhase?> = _activePhase.asStateFlow()

    fun setActiveFocusWork(workId: String?) {
        activeFocusWorkId = workId
    }

    fun isCurrentlyExecuting(workId: String, storageKey: String): Boolean =
        activeRunningWorkId == workId && activeRunningStorageKey == storageKey

    private data class ClaimedLockInfo(
        val workKey: String,
        val unitKey: String,
        val streamKey: String,
        val pageNumbers: List<Int>,
        val ownerClientId: String,
        val requestId: String
    )

    private data class PeerWaitInfo(
        val pollCount: Int,
        val firstWaitElapsedMs: Long
    )

    private val activeClaimedLocks = ConcurrentHashMap<String, ClaimedLockInfo>()
    private val peerWaitState = ConcurrentHashMap<String, PeerWaitInfo>()
    private val singlePageRegenKeys = ConcurrentHashMap.newKeySet<String>()

    private suspend fun releaseLocksBestEffort(jobId: String) {
        val info = activeClaimedLocks.remove(jobId) ?: return
        runCatching {
            SharedRecapClient.releaseRecapLocks(
                workKey = info.workKey,
                unitKey = info.unitKey,
                streamKey = info.streamKey,
                pageNumbers = info.pageNumbers,
                ownerClientId = info.ownerClientId,
                requestId = info.requestId
            )
        }
    }

    private suspend fun releaseLocksForWork(workId: String, repo: NovaRepository) {
        val jobs = runCatching { repo.getRecapJobsForWork(workId) }.getOrDefault(emptyList())
        jobs.forEach { releaseLocksBestEffort(it.jobId) }
    }

    /**
     * Lock-free Supabase cache fast lane executed **outside** [recapMutex].
     * Never blocks behind an active Gemini job on another show and never grabs premature locks.
     * Commits any found shared pages locally as `LIBRARY_PREBUILT` (respecting `USER_OVERRIDDEN`).
     *
     * @return `true` if the entire requested range `fromCount..target` is now satisfied locally
     * (so callers can skip enqueueing a Gemini job completely).
     */
    suspend fun trySharedCacheFastLane(
        context: Context,
        repo: NovaRepository,
        work: VaultWorkView,
        language: RecapPromptConfig.RecapLanguage,
        spoilerMode: RecapPromptConfig.SpoilerMode,
        forceRebuild: Boolean
    ): Boolean {
        if (forceRebuild || !SharedRecapClient.isConfigured()) return false
        val workKey = RecapIdentityKey.buildWorkKey(work.source, work.providerId) ?: return false
        val activeUnit = work.activeUnit
        val isUpcomingMovie = work.isMovie && activeUnit != null &&
            com.example.domain.ReleaseEligibilityResolver.isUpcomingMovieUnit(work.mediaType, activeUnit)
        if (!isUpcomingMovie && activeUnit != null &&
            com.example.domain.ReleaseEligibilityResolver.isUnitUpcomingForSwitcher(activeUnit)
        ) {
            return false
        }
        val rawWatched = if (work.isMovie) {
            if (work.status.equals("completed", true) || work.watchCount >= 1 || work.episode > 0) 1 else 0
        } else {
            work.primaryProgress.coerceAtLeast(0)
        }
        val target = when {
            work.isMovie -> 1
            else -> com.example.domain.ReleaseEligibilityResolver.clampRecapTarget(
                watchedCount = rawWatched,
                verifiedAiredCount = activeUnit?.verifiedAiredCount,
                mediaType = work.mediaType
            ).targetEpisode
        }
        if (target <= 0) return false

        val storageKey = RecapPromptConfig.storageKeyFor(language, spoilerMode)
        val unitId = activeUnit?.unitId ?: "${work.workId}_s${work.season}_p${work.partNumber}"
        val unitKey = RecapIdentityKey.buildUnitKey(
            seasonNumber = activeUnit?.seasonNumber ?: work.season,
            partNumber = activeUnit?.partNumber ?: work.partNumber,
            unitId = unitId,
            isMovie = work.isMovie
        )
        val streamKey = storageKey.trim().lowercase().takeIf { it in RecapIdentityKey.ALLOWED_STREAM_KEYS } ?: "en"
        val cursor = repo.getRecapCursor(work.workId, storageKey)
        if (work.isMovie && cursor?.isComplete == true && cursor.targetCountSnapshot >= target) return true
        val fromCount = (cursor?.lastCoveredCount ?: 0) + 1
        if (fromCount > target) return true

        val fetchStart = SystemClock.elapsedRealtime()
        val hits = SharedRecapClient.fetchSharedPagesRange(
            workKey = workKey,
            unitKey = unitKey,
            streamKey = streamKey,
            fromPage = fromCount,
            toPage = target
        )
        if (hits.isEmpty()) return false

        val nowMs = NovaTextUtils.utcNowMs()
        val existingJob = repo.getRecapJob(work.workId, storageKey)
        val genId = (existingJob?.generationId ?: 0L) + 1L
        val entities = hits.map { dto ->
            SharedRecapClient.publicJsonToEntity(
                workId = work.workId,
                unitId = unitId,
                storageKey = storageKey,
                generationId = genId,
                nowMs = nowMs,
                dto = dto
            )
        }
        val dbStart = SystemClock.elapsedRealtime()
        repo.commitSharedLibraryPagesAtomic(
            workId = work.workId,
            unitId = unitId,
            storageKey = storageKey,
            pages = entities,
            targetCountSnapshot = target,
            allowOverwriteUserOverride = false,
            nowMs = nowMs,
            appContext = context.applicationContext
        )
        val dbCommitMs = (SystemClock.elapsedRealtime() - dbStart).coerceAtLeast(0L)
        val totalMs = (SystemClock.elapsedRealtime() - fetchStart).coerceAtLeast(0L)
        val hitNums = hits.map { it.pageUnitNumber }.toSet()
        val allCovered = (fromCount..target).all { pageNum ->
            pageNum in hitNums || !RecapSourceRegistry.canLibraryOverwrite(work.workId, unitId, pageNum, storageKey)
        }
        recordPerfLine(
            "RecapPerf: work=${work.workId} stream=$storageKey range=$fromCount-$target " +
                "model=supabase_cache fallback=false hingRewrite=false thinkingCfg=n/a " +
                "enqueueToStartMs=0 providerFetchMs=0 geminiHttpMs=0 dbCommitMs=$dbCommitMs " +
                "totalChunkMs=$totalMs sharedCacheHit=true sharedGapGen=${!allCovered} peerWaitMs=0"
        )
        return allCovered
    }

    private fun publishPhase(workId: String, storageKey: String, label: String) {
        _activePhase.value = ActiveRecapPhase(
            workId = workId,
            storageKey = storageKey,
            label = label,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    /**
     * Enqueues ordered recap jobs after a DELIBERATE user progress increment.
     * Never call from migrations, backup restores, bulk imports, undo/rollback, or worker syncs.
     */
    suspend fun enqueueForUserProgress(
        context: Context,
        repo: NovaRepository,
        work: VaultWorkView,
        newWatchedCount: Int,
        isMoviePrewatchAllowed: Boolean = false
    ) {
        if (work.deletedAt != null || work.status.equals("dropped", ignoreCase = true)) return
        if (!ApiConfigRegistry.current.hasGeminiApiKey) return
        val autoEnabled = repo.getSetting(NovaRepository.KEY_AUTO_RECAP_ON_PLUS_ONE, "true").toBooleanStrictOrNull() ?: true
        if (!autoEnabled) return
        if (newWatchedCount <= 0 && !isMoviePrewatchAllowed) return

        val allFour = repo.getSetting(NovaRepository.KEY_AUTO_RECAP_ALL_FOUR_STREAMS, "false").toBooleanStrictOrNull() ?: false
        val activeLang = RecapPromptConfig.RecapLanguage.fromCode(repo.getSetting(NovaRepository.KEY_RECAP_ACTIVE_LANG, "en"))
        val activeSpoiler = RecapPromptConfig.SpoilerMode.fromCode(repo.getSetting(NovaRepository.KEY_RECAP_ACTIVE_SPOILER, "full"))
        val tone = RecapTone.fromCode(repo.getSetting(NovaRepository.KEY_RECAP_TONE, RecapTone.CINEMATIC.code))
        val streams = RecapChunkPlanner.orderedStreams(activeLang, activeSpoiler, allFour)
        val now = NovaTextUtils.utcNowMs()
        val debounceUntil = now + RecapPromptConfig.AUTO_DEBOUNCE_MS
        val unitId = work.activeUnit?.unitId ?: "${work.workId}_s${work.season}_p${work.partNumber}"

        streams.forEachIndexed { idx, (lang, spoiler) ->
            val storageKey = RecapPromptConfig.storageKeyFor(lang, spoiler)
            val existingJob = repo.getRecapJob(work.workId, storageKey)
            val cursor = repo.getRecapCursor(work.workId, storageKey)
            val alreadyCovered = cursor?.lastCoveredCount ?: 0

            // Never re-queue a target the user explicitly dismissed until progress advances further
            if (existingJob?.dismissedForTargetCount == newWatchedCount && existingJob.state == RecapJobState.CANCELLED) {
                return@forEachIndexed
            }
            if (alreadyCovered >= newWatchedCount && !work.isMovie) return@forEachIndexed
            if (work.isMovie && cursor?.isComplete == true && cursor.targetCountSnapshot >= newWatchedCount) return@forEachIndexed

            val basePriority = if (work.workId == activeFocusWorkId) idx else 10 + idx
            val nextGen = (existingJob?.generationId ?: 0L) + if (existingJob?.state == RecapJobState.RUNNING) 0L else 1L
            val completed = existingJob?.takeIf { it.state != RecapJobState.CANCELLED && it.completedUpToCount < newWatchedCount }
                ?.completedUpToCount?.coerceAtLeast(alreadyCovered) ?: alreadyCovered

            repo.upsertRecapJob(
                RecapJobEntity(
                    jobId = existingJob?.jobId ?: "rjob_${work.workId}_$storageKey",
                    workId = work.workId,
                    primarySource = work.source,
                    primaryProviderId = work.providerId,
                    canonicalTitle = work.title,
                    storageKey = storageKey,
                    unitId = unitId,
                    seasonNumber = work.season,
                    partNumber = work.partNumber,
                    episodeOffset = work.episodeOffset,
                    generationId = if (existingJob?.state == RecapJobState.RUNNING && existingJob.targetCount <= newWatchedCount) {
                        existingJob.generationId
                    } else {
                        nextGen
                    },
                    isRebuild = false,
                    priority = basePriority,
                    tone = tone.code,
                    startCount = (completed + 1).coerceAtLeast(1),
                    completedUpToCount = completed,
                    targetCount = newWatchedCount.coerceAtLeast(1),
                    compactDigestJson = existingJob?.compactDigestJson.orEmpty(),
                    state = if (globalAuthBlocked) RecapJobState.PAUSED_AUTH
                    else if (now < globalQuotaPauseUntilMs) RecapJobState.PAUSED_QUOTA
                    else RecapJobState.QUEUED,
                    dismissedForTargetCount = null,
                    attemptCount = 0,
                    nextRunAtMs = if (now < globalQuotaPauseUntilMs) globalQuotaPauseUntilMs else debounceUntil,
                    debounceUntilMs = debounceUntil,
                    updatedAtMs = now
                )
            )
        }

        if (!globalAuthBlocked && now >= globalQuotaPauseUntilMs) {
            RecapQueueWorker.scheduleDrain(context, replaceExisting = false, initialDelayMs = RecapPromptConfig.AUTO_DEBOUNCE_MS)
        }
    }

    /** Debounced (~1s) catch-up enqueue when the user flips toggles to an out-of-sync stream. */
    suspend fun enqueueForToggleCatchUp(
        context: Context,
        repo: NovaRepository,
        work: VaultWorkView,
        language: RecapPromptConfig.RecapLanguage,
        spoilerMode: RecapPromptConfig.SpoilerMode
    ) {
        if (work.deletedAt != null || work.status.equals("dropped", ignoreCase = true)) return
        if (!ApiConfigRegistry.current.hasGeminiApiKey && !SharedRecapClient.isConfigured()) return
        val activeUnit = work.activeUnit
        if (activeUnit != null && com.example.domain.ReleaseEligibilityResolver.isUnitUpcomingForSwitcher(activeUnit)) {
            if (!(work.isMovie && com.example.domain.ReleaseEligibilityResolver.isUpcomingMovieUnit(work.mediaType, activeUnit))) {
                return
            }
        }
        val rawWatched = if (work.isMovie) {
            if (work.status.equals("completed", true) || work.watchCount >= 1 || work.episode > 0) 1 else 0
        } else {
            work.primaryProgress.coerceAtLeast(0)
        }
        val watched = if (work.isMovie) {
            rawWatched
        } else {
            com.example.domain.ReleaseEligibilityResolver.clampRecapTarget(
                watchedCount = rawWatched,
                verifiedAiredCount = activeUnit?.verifiedAiredCount,
                mediaType = work.mediaType
            ).targetEpisode
        }
        if (watched <= 0 && !work.isMovie) return
        val storageKey = RecapPromptConfig.storageKeyFor(language, spoilerMode)
        val cursor = repo.getRecapCursor(work.workId, storageKey)
        if ((cursor?.lastCoveredCount ?: 0) >= watched && watched > 0) return
        val existing = repo.getRecapJob(work.workId, storageKey)
        if (existing != null && existing.state in setOf(RecapJobState.QUEUED, RecapJobState.RUNNING, RecapJobState.PAUSED_QUOTA, RecapJobState.PAUSED_AUTH)) {
            return
        }
        if (existing?.dismissedForTargetCount == watched && existing.state == RecapJobState.CANCELLED) return

        val now = NovaTextUtils.utcNowMs()
        if (globalAuthBlocked || now < globalQuotaPauseUntilMs) return
        val debounce = now + RecapPromptConfig.TOGGLE_DEBOUNCE_MS
        val tone = RecapTone.fromCode(repo.getSetting(NovaRepository.KEY_RECAP_TONE, RecapTone.CINEMATIC.code))
        val completed = cursor?.lastCoveredCount ?: 0
        repo.upsertRecapJob(
            RecapJobEntity(
                jobId = existing?.jobId ?: "rjob_${work.workId}_$storageKey",
                workId = work.workId,
                primarySource = work.source,
                primaryProviderId = work.providerId,
                canonicalTitle = work.title,
                storageKey = storageKey,
                unitId = work.activeUnit?.unitId ?: "${work.workId}_s${work.season}_p${work.partNumber}",
                seasonNumber = work.season,
                partNumber = work.partNumber,
                episodeOffset = work.episodeOffset,
                generationId = (existing?.generationId ?: 0L) + 1L,
                isRebuild = false,
                priority = 0,
                tone = tone.code,
                startCount = (completed + 1).coerceAtLeast(1),
                completedUpToCount = completed,
                targetCount = watched.coerceAtLeast(1),
                compactDigestJson = existing?.compactDigestJson.orEmpty(),
                state = RecapJobState.QUEUED,
                dismissedForTargetCount = null,
                attemptCount = 0,
                nextRunAtMs = debounce,
                debounceUntilMs = debounce,
                updatedAtMs = now
            )
        )
        repo.promoteRecapWorkPriority(work.workId)
        RecapQueueWorker.scheduleDrain(context, replaceExisting = false, initialDelayMs = RecapPromptConfig.TOGGLE_DEBOUNCE_MS)
    }

    /** Manual trigger (delta catch-up or epoch-staged `Rebuild from Start`) bypassing debounce. */
    suspend fun enqueueManualRecap(
        context: Context,
        repo: NovaRepository,
        work: VaultWorkView,
        language: RecapPromptConfig.RecapLanguage,
        spoilerMode: RecapPromptConfig.SpoilerMode,
        forceRebuild: Boolean,
        toneOverride: RecapTone? = null
    ) {
        val activeUnit = work.activeUnit
        val isUpcomingMovie = work.isMovie && activeUnit != null &&
            com.example.domain.ReleaseEligibilityResolver.isUpcomingMovieUnit(work.mediaType, activeUnit)
        if (!isUpcomingMovie && activeUnit != null &&
            com.example.domain.ReleaseEligibilityResolver.isUnitUpcomingForSwitcher(activeUnit)
        ) {
            return
        }
        val rawWatched = if (work.isMovie) {
            if (work.status.equals("completed", true) || work.watchCount >= 1 || work.episode > 0) 1 else 0
        } else {
            work.primaryProgress.coerceAtLeast(0)
        }
        val target = when {
            work.isMovie -> 1
            else -> com.example.domain.ReleaseEligibilityResolver.clampRecapTarget(
                watchedCount = rawWatched,
                verifiedAiredCount = activeUnit?.verifiedAiredCount,
                mediaType = work.mediaType
            ).targetEpisode
        }
        if (target <= 0) return

        val storageKey = RecapPromptConfig.storageKeyFor(language, spoilerMode)
        if (!forceRebuild && SharedRecapClient.isConfigured()) {
            val fullySatisfied = trySharedCacheFastLane(
                context = context,
                repo = repo,
                work = work,
                language = language,
                spoilerMode = spoilerMode,
                forceRebuild = false
            )
            if (fullySatisfied) {
                repo.resolveRecapHealthCard(work.workId, storageKey, NovaTextUtils.utcNowMs())
                return
            }
        }

        val existing = repo.getRecapJob(work.workId, storageKey)
        val cursor = repo.getRecapCursor(work.workId, storageKey)
        val completed = if (forceRebuild) 0 else (cursor?.lastCoveredCount ?: 0).coerceAtMost(target - 1)
        val now = NovaTextUtils.utcNowMs()
        val tone = toneOverride ?: RecapTone.fromCode(repo.getSetting(NovaRepository.KEY_RECAP_TONE, RecapTone.CINEMATIC.code))

        globalQuotaPauseUntilMs = 0L
        globalAuthBlocked = false

        val executingSameTarget = isCurrentlyExecuting(work.workId, storageKey) &&
            !forceRebuild &&
            existing?.state == RecapJobState.RUNNING &&
            existing.targetCount == target
        if (executingSameTarget) {
            return
        }

        repo.upsertRecapJob(
            RecapJobEntity(
                jobId = existing?.jobId ?: "rjob_${work.workId}_$storageKey",
                workId = work.workId,
                primarySource = work.source,
                primaryProviderId = work.providerId,
                canonicalTitle = work.title,
                storageKey = storageKey,
                unitId = work.activeUnit?.unitId ?: "${work.workId}_s${work.season}_p${work.partNumber}",
                seasonNumber = work.season,
                partNumber = work.partNumber,
                episodeOffset = work.episodeOffset,
                generationId = (existing?.generationId ?: 0L) + 1L,
                isRebuild = forceRebuild,
                priority = 0,
                tone = tone.code,
                startCount = if (forceRebuild) 1 else (completed + 1).coerceAtLeast(1),
                completedUpToCount = completed,
                targetCount = target,
                compactDigestJson = if (forceRebuild) "" else existing?.compactDigestJson.orEmpty(),
                state = RecapJobState.QUEUED,
                dismissedForTargetCount = null,
                attemptCount = 0,
                lastErrorCode = null,
                lastErrorHuman = null,
                nextRunAtMs = now,
                debounceUntilMs = now,
                updatedAtMs = now
            )
        )
        repo.promoteRecapWorkPriority(work.workId)
        repo.resolveRecapHealthCard(work.workId, storageKey, now)
        // Avoid cancelling an already-running worker for the exact same (workId, storageKey)
        val shouldReplace = !isCurrentlyExecuting(work.workId, storageKey)
        RecapQueueWorker.scheduleDrain(context, replaceExisting = shouldReplace, initialDelayMs = 0L)
    }

    /**
     * Manual, user-triggered `"Upgrade to 1-Ep Pages"` action for legacy multi-episode batches.
     * Stages under `generationId++` so legacy batch text stays visible until solo pages commit.
     * Upgrades the currently viewed stream first (zero surprise 4x quota spike).
     */
    suspend fun enqueueLegacyUpgrade(
        context: Context,
        repo: NovaRepository,
        work: VaultWorkView,
        activeLanguage: RecapPromptConfig.RecapLanguage,
        activeSpoilerMode: RecapPromptConfig.SpoilerMode
    ) {
        enqueueManualRecap(
            context = context,
            repo = repo,
            work = work,
            language = activeLanguage,
            spoilerMode = activeSpoilerMode,
            forceRebuild = true
        )
    }

    /**
     * Stages a single-episode/chapter/movie rewrite under `generationId++` without wiping
     * other saved pages, `My Ep Memory`, or Manual notes. Marks the rewritten page as
     * [RecapPageSource.USER_OVERRIDDEN] once committed so future Library syncs won't overwrite it.
     */
    suspend fun enqueueSinglePageRegenerate(
        context: Context,
        repo: NovaRepository,
        work: VaultWorkView,
        pageUnitNumber: Int,
        language: RecapPromptConfig.RecapLanguage,
        spoilerMode: RecapPromptConfig.SpoilerMode,
        toneOverride: RecapTone? = null
    ) {
        val activeUnit = work.activeUnit
        val isUpcomingMovie = work.isMovie && activeUnit != null &&
            com.example.domain.ReleaseEligibilityResolver.isUpcomingMovieUnit(work.mediaType, activeUnit)
        if (!isUpcomingMovie && activeUnit != null &&
            com.example.domain.ReleaseEligibilityResolver.isUnitUpcomingForSwitcher(activeUnit)
        ) {
            return
        }
        val targetEp = if (work.isMovie) 1 else pageUnitNumber.coerceAtLeast(1)
        if (!work.isMovie) {
            val maxWatched = work.primaryProgress.coerceAtLeast(0)
            if (maxWatched <= 0 || targetEp > maxWatched) return
        }

        val storageKey = RecapPromptConfig.storageKeyFor(language, spoilerMode)
        val existing = repo.getRecapJob(work.workId, storageKey)
        val now = NovaTextUtils.utcNowMs()
        val tone = toneOverride ?: RecapTone.fromCode(repo.getSetting(NovaRepository.KEY_RECAP_TONE, RecapTone.CINEMATIC.code))

        globalQuotaPauseUntilMs = 0L
        globalAuthBlocked = false

        val jobId = existing?.jobId ?: "rjob_${work.workId}_$storageKey"
        val nextGen = (existing?.generationId ?: 0L) + 1L
        singlePageRegenKeys.add("$jobId:$nextGen")

        repo.upsertRecapJob(
            RecapJobEntity(
                jobId = jobId,
                workId = work.workId,
                primarySource = work.source,
                primaryProviderId = work.providerId,
                canonicalTitle = work.title,
                storageKey = storageKey,
                unitId = activeUnit?.unitId ?: "${work.workId}_s${work.season}_p${work.partNumber}",
                seasonNumber = activeUnit?.seasonNumber ?: work.season,
                partNumber = activeUnit?.partNumber ?: work.partNumber,
                episodeOffset = activeUnit?.episodeOffset ?: work.episodeOffset,
                generationId = nextGen,
                isRebuild = false,
                priority = 0,
                tone = tone.code,
                startCount = targetEp,
                completedUpToCount = (targetEp - 1).coerceAtLeast(0),
                targetCount = targetEp,
                compactDigestJson = existing?.compactDigestJson.orEmpty(),
                state = RecapJobState.QUEUED,
                dismissedForTargetCount = null,
                attemptCount = 0,
                lastErrorCode = null,
                lastErrorHuman = null,
                nextRunAtMs = now,
                debounceUntilMs = now,
                updatedAtMs = now
            )
        )
        repo.promoteRecapWorkPriority(work.workId)
        repo.resolveRecapHealthCard(work.workId, storageKey, now)
        val shouldReplace = !isCurrentlyExecuting(work.workId, storageKey)
        RecapQueueWorker.scheduleDrain(context, replaceExisting = shouldReplace, initialDelayMs = 0L)
    }

    suspend fun continueJob(context: Context, repo: NovaRepository, jobId: String) {
        val job = repo.getRecapJobById(jobId) ?: return
        val now = NovaTextUtils.utcNowMs()
        globalQuotaPauseUntilMs = 0L
        if (job.state == RecapJobState.PAUSED_AUTH) {
            if (!ApiConfigRegistry.current.hasGeminiApiKey) return
            globalAuthBlocked = false
        }
        repo.upsertRecapJob(
            job.copy(
                state = RecapJobState.QUEUED,
                attemptCount = 0,
                lastErrorCode = null,
                lastErrorHuman = null,
                nextRunAtMs = now,
                debounceUntilMs = now,
                updatedAtMs = now
            )
        )
        repo.resolveRecapHealthCard(job.workId, job.storageKey, now)
        val shouldReplace = !isCurrentlyExecuting(job.workId, job.storageKey)
        RecapQueueWorker.scheduleDrain(context, replaceExisting = shouldReplace, initialDelayMs = 0L)
    }

    suspend fun continueAllPaused(context: Context, repo: NovaRepository) {
        val paused = repo.getPausedRecapJobs()
        if (paused.isEmpty()) return
        val now = NovaTextUtils.utcNowMs()
        globalQuotaPauseUntilMs = 0L
        if (!globalAuthBlocked) {
            paused.forEach { job ->
                if (job.state != RecapJobState.PAUSED_AUTH) {
                    repo.upsertRecapJob(
                        job.copy(
                            state = RecapJobState.QUEUED,
                            attemptCount = 0,
                            lastErrorCode = null,
                            lastErrorHuman = null,
                            nextRunAtMs = now,
                            debounceUntilMs = now,
                            updatedAtMs = now
                        )
                    )
                    repo.resolveRecapHealthCard(job.workId, job.storageKey, now)
                }
            }
            RecapQueueWorker.scheduleDrain(context, replaceExisting = true, initialDelayMs = 0L)
        }
    }

    /** Cancels pending remaining chunks while preserving all saved partial chunks & silencing re-alerts. */
    suspend fun dismissJob(repo: NovaRepository, jobId: String) {
        val job = repo.getRecapJobById(jobId) ?: return
        val now = NovaTextUtils.utcNowMs()
        peerWaitState.remove(jobId)
        releaseLocksBestEffort(jobId)
        repo.upsertRecapJob(
            job.copy(
                state = RecapJobState.CANCELLED,
                generationId = job.generationId + 1L,
                dismissedForTargetCount = job.targetCount,
                updatedAtMs = now
            )
        )
        repo.resolveRecapHealthCard(job.workId, job.storageKey, now)
    }

    suspend fun onApiKeyUpdated(context: Context, repo: NovaRepository) {
        globalAuthBlocked = false
        globalQuotaPauseUntilMs = 0L
        clearModelCooldowns(context)
        val now = NovaTextUtils.utcNowMs()
        repo.resumeAllAuthPausedRecapJobs(now)
        val paused = repo.getActiveRecapJobs()
        paused.forEach { if (it.state == RecapJobState.QUEUED) repo.resolveRecapHealthCard(it.workId, it.storageKey, now) }
        if (paused.any { it.state == RecapJobState.QUEUED }) {
            RecapQueueWorker.scheduleDrain(context, replaceExisting = true, initialDelayMs = 0L)
        }
    }

    suspend fun onWorkRolledBack(repo: NovaRepository, workId: String, newMaxCount: Int) {
        val now = NovaTextUtils.utcNowMs()
        invalidateVerifiedContextCache(workId)
        releaseLocksForWork(workId, repo)
        repo.cancelRecapJobsAboveTarget(workId, newMaxCount, now)
    }

    suspend fun onWorkDeletedOrDropped(repo: NovaRepository, workId: String) {
        val now = NovaTextUtils.utcNowMs()
        invalidateVerifiedContextCache(workId)
        val jobs = repo.getRecapJobsForWork(workId)
        jobs.forEach {
            peerWaitState.remove(it.jobId)
            releaseLocksBestEffort(it.jobId)
        }
        repo.cancelAllActiveRecapJobsForWork(workId, now)
        for (job in jobs) {
            repo.resolveRecapHealthCard(workId, job.storageKey, now)
        }
    }

    /**
     * Single sequential queue drain executed exclusively by [RecapQueueWorker].
     * Returns the optional next wake-up delay in ms (or `null` when idle / globally halted).
     */
    suspend fun drainQueue(
        repo: NovaRepository,
        engine: AiRecapEngine? = null,
        appContext: Context? = null
    ): Long? {
        if (!recapMutex.tryLock()) return null
        val activeEngine = engine ?: AiRecapEngine(
            isOnlineCheck = appContext?.let { ctx ->
                { isNetworkAvailable(ctx) }
            }
        )
        var pendingArtworkEnqueue = false
        try {
            val nowInit = NovaTextUtils.utcNowMs()
            repo.recoverStuckRunningRecapJobs(nowInit)
            repo.resumeAllOfflinePausedRecapJobs(nowInit)

            while (true) {
                val now = NovaTextUtils.utcNowMs()
                if (globalAuthBlocked) return null
                if (now < globalQuotaPauseUntilMs) return (globalQuotaPauseUntilMs - now).coerceAtLeast(60_000L)

                val job = repo.getNextRunnableRecapJob(now) ?: run {
                    val soonest = repo.getEarliestQueuedRecapJob()
                    val rateLimited = repo.getEarliestRateLimitedRecapJob()
                    val nextAt = listOfNotNull(soonest?.nextRunAtMs, rateLimited?.nextRunAtMs).minOrNull()
                    return nextAt?.let { (it - now).coerceAtLeast(5_000L) }
                }

                // Fast-fail quota/auth check BEFORE touching AniList/TMDB metadata fetches
                if (globalAuthBlocked || job.state == RecapJobState.PAUSED_AUTH) return null
                if (now < globalQuotaPauseUntilMs || job.state == RecapJobState.PAUSED_QUOTA) {
                    return (globalQuotaPauseUntilMs - now).coerceAtLeast(60_000L)
                }

                val work = repo.getItemById(job.workId)
                if (work == null || work.deletedAt != null || work.status.equals("dropped", true)) {
                    repo.cancelAllActiveRecapJobsForWork(job.workId, now)
                    repo.resolveRecapHealthCard(job.workId, job.storageKey, now)
                    continue
                }

                val chunkTotalStart = SystemClock.elapsedRealtime()
                val enqueueToStartMs = (now - job.updatedAtMs).coerceAtLeast(0L)
                activeRunningWorkId = job.workId
                activeRunningStorageKey = job.storageKey
                isActivePrimaryRequestInFlight = (job.priority == 0)

                val runningJob = job.copy(state = RecapJobState.RUNNING, updatedAtMs = now)
                repo.upsertRecapJob(runningJob)

                val isPrint = com.example.domain.ReleaseEligibilityResolver.isPrintMedia(work.mediaType)
                val unitWord = if (isPrint) "Ch" else if (work.isMovie) "Act" else "Ep"
                val slice = RecapChunkPlanner.planNextChunk(
                    work = work,
                    fromCount = runningJob.completedUpToCount + 1,
                    targetCount = runningJob.targetCount,
                    isRetrySmaller = runningJob.attemptCount >= 1,
                    isHinglish = runningJob.storageKey.startsWith("hing", ignoreCase = true)
                )

                val regenKey = "${runningJob.jobId}:${runningJob.generationId}"
                val existingCursorForPatch = repo.getRecapCursor(work.workId, runningJob.storageKey)
                val isSinglePagePatch = !runningJob.isRebuild && (
                    singlePageRegenKeys.contains(regenKey) ||
                        (runningJob.startCount == runningJob.targetCount &&
                            (existingCursorForPatch?.lastCoveredCount ?: 0) >= runningJob.targetCount)
                    )

                val baseIdentity = RecapIdentityKey(
                    workId = work.workId,
                    primarySource = work.source,
                    primaryProviderId = work.providerId,
                    canonicalTitle = work.title,
                    unitId = slice.unitId,
                    seasonNumber = slice.seasonNumber,
                    partNumber = slice.partNumber,
                    episodeOffset = slice.episodeOffset,
                    chunkStart = slice.chunkStart,
                    chunkEnd = slice.chunkEnd,
                    storageKey = runningJob.storageKey,
                    generationId = runningJob.generationId
                )

                // Chunk-scoped Supabase shared cache lookup & collision lock (never on rebuild / single-page regen)
                val shouldUseShared = !runningJob.isRebuild &&
                    !isSinglePagePatch &&
                    baseIdentity.workKey != null &&
                    SharedRecapClient.isConfigured()
                val ownerClientId = SharedRecapClient.getOrCreateOwnerClientId(appContext)
                val chunkRequestId = "${runningJob.jobId}_g${runningJob.generationId}_c${slice.chunkStart}_${slice.chunkEnd}"
                var sharedGapGen = false
                var peerWaitMs = 0L
                var cachedMaxPageInChunk = 0
                var effectiveSlice = slice
                var claimedLockInfo: ClaimedLockInfo? = null

                if (shouldUseShared) {
                    val workKey = baseIdentity.workKey!!
                    val chunkPages = (slice.chunkStart..slice.chunkEnd).toList()
                    val claim = SharedRecapClient.claimRecapPages(
                        workKey = workKey,
                        unitKey = baseIdentity.unitKey,
                        streamKey = baseIdentity.streamKey,
                        pageNumbers = chunkPages,
                        ownerClientId = ownerClientId,
                        requestId = chunkRequestId,
                        leaseSeconds = SharedRecapClient.DEFAULT_LEASE_SECONDS
                    )
                    if (claim is SharedClaimResult.Resolved) {
                        val prevWait = peerWaitState[runningJob.jobId]
                        if (prevWait != null) {
                            peerWaitMs = (SystemClock.elapsedRealtime() - prevWait.firstWaitElapsedMs).coerceAtLeast(0L)
                        }
                        if (claim.cached.isNotEmpty()) {
                            val hitNow = NovaTextUtils.utcNowMs()
                            val hitEntities = claim.cached.map { dto ->
                                SharedRecapClient.publicJsonToEntity(
                                    workId = baseIdentity.workId,
                                    unitId = baseIdentity.unitId,
                                    storageKey = baseIdentity.storageKey,
                                    generationId = baseIdentity.generationId,
                                    nowMs = hitNow,
                                    dto = dto
                                )
                            }
                            repo.commitSharedLibraryPagesAtomic(
                                workId = baseIdentity.workId,
                                unitId = baseIdentity.unitId,
                                storageKey = baseIdentity.storageKey,
                                pages = hitEntities,
                                targetCountSnapshot = runningJob.targetCount,
                                allowOverwriteUserOverride = false,
                                nowMs = hitNow,
                                appContext = appContext
                            )
                            cachedMaxPageInChunk = claim.cached.maxOfOrNull { it.pageUnitNumber } ?: 0
                        }

                        if (claim.claimedByYou.isEmpty() && claim.lockedByOther.isEmpty()) {
                            // Entire chunk was satisfied from Supabase with ZERO Gemini calls
                            peerWaitState.remove(runningJob.jobId)
                            val nextCompleted = maxOf(runningJob.completedUpToCount, slice.chunkEnd)
                            val isDone = nextCompleted >= runningJob.targetCount
                            repo.upsertRecapJob(
                                runningJob.copy(
                                    completedUpToCount = nextCompleted,
                                    state = if (isDone) RecapJobState.COMPLETED else RecapJobState.QUEUED,
                                    attemptCount = 0,
                                    lastErrorCode = null,
                                    lastErrorHuman = null,
                                    nextRunAtMs = NovaTextUtils.utcNowMs(),
                                    updatedAtMs = NovaTextUtils.utcNowMs()
                                )
                            )
                            if (isDone) {
                                repo.resolveRecapHealthCard(runningJob.workId, runningJob.storageKey, NovaTextUtils.utcNowMs())
                            }
                            val totalChunkMs = (SystemClock.elapsedRealtime() - chunkTotalStart).coerceAtLeast(0L)
                            recordPerfLine(
                                "RecapPerf: work=${baseIdentity.workId} stream=${baseIdentity.storageKey} " +
                                    "range=${slice.chunkStart}-${slice.chunkEnd} model=supabase_cache fallback=false " +
                                    "hingRewrite=false thinkingCfg=n/a enqueueToStartMs=$enqueueToStartMs " +
                                    "providerFetchMs=0 geminiHttpMs=0 dbCommitMs=0 totalChunkMs=$totalChunkMs " +
                                    "sharedCacheHit=true sharedGapGen=false peerWaitMs=$peerWaitMs"
                            )
                            isActivePrimaryRequestInFlight = false
                            activeRunningWorkId = null
                            activeRunningStorageKey = null
                            if (repo.getNextRunnableRecapJob(NovaTextUtils.utcNowMs()) == null) {
                                _activePhase.value = null
                            }
                            continue
                        }

                        if (claim.lockedByOther.isNotEmpty()) {
                            // Release any partial claim immediately and poll without holding recapMutex
                            if (claim.claimedByYou.isNotEmpty()) {
                                runCatching {
                                    SharedRecapClient.releaseRecapLocks(
                                        workKey = workKey,
                                        unitKey = baseIdentity.unitKey,
                                        streamKey = baseIdentity.streamKey,
                                        pageNumbers = claim.claimedByYou,
                                        ownerClientId = ownerClientId,
                                        requestId = chunkRequestId
                                    )
                                }
                            }
                            val pollInfo = prevWait?.copy(pollCount = prevWait.pollCount + 1)
                                ?: PeerWaitInfo(pollCount = 1, firstWaitElapsedMs = SystemClock.elapsedRealtime())
                            if (pollInfo.pollCount <= SharedRecapClient.MAX_PEER_WAIT_POLLS) {
                                peerWaitState[runningJob.jobId] = pollInfo
                                val lockedMin = claim.lockedByOther.minOrNull() ?: slice.chunkStart
                                val lockedMax = claim.lockedByOther.maxOrNull() ?: slice.chunkEnd
                                val labelRange = if (lockedMin == lockedMax) "$unitWord $lockedMin" else "$unitWord $lockedMin–$lockedMax"
                                publishPhase(
                                    work.workId,
                                    runningJob.storageKey,
                                    "Another member is generating $labelRange · syncing…"
                                )
                                val requeueAt = NovaTextUtils.utcNowMs() + SharedRecapClient.POLL_INTERVAL_MS
                                repo.upsertRecapJob(
                                    runningJob.copy(
                                        state = RecapJobState.QUEUED,
                                        nextRunAtMs = requeueAt,
                                        updatedAtMs = NovaTextUtils.utcNowMs()
                                    )
                                )
                                isActivePrimaryRequestInFlight = false
                                activeRunningWorkId = null
                                activeRunningStorageKey = null
                                val anotherRunnable = repo.getNextRunnableRecapJob(NovaTextUtils.utcNowMs())
                                if (anotherRunnable != null && anotherRunnable.jobId != runningJob.jobId) {
                                    continue
                                }
                                return SharedRecapClient.POLL_INTERVAL_MS
                            } else {
                                // Lease wait cap exceeded — proceed with local Gemini generation fallback
                                peerWaitState.remove(runningJob.jobId)
                            }
                        } else if (claim.claimedByYou.isNotEmpty()) {
                            peerWaitState.remove(runningJob.jobId)
                            val lockInfo = ClaimedLockInfo(
                                workKey = workKey,
                                unitKey = baseIdentity.unitKey,
                                streamKey = baseIdentity.streamKey,
                                pageNumbers = claim.claimedByYou,
                                ownerClientId = ownerClientId,
                                requestId = chunkRequestId
                            )
                            claimedLockInfo = lockInfo
                            activeClaimedLocks[runningJob.jobId] = lockInfo
                            if (claim.cached.isNotEmpty()) {
                                sharedGapGen = true
                                val gapStart = claim.claimedByYou.minOrNull() ?: slice.chunkStart
                                val gapEnd = claim.claimedByYou.maxOrNull() ?: slice.chunkEnd
                                effectiveSlice = slice.copy(chunkStart = gapStart, chunkEnd = gapEnd)
                            }
                        }
                    }
                }

                val identity = baseIdentity.copy(
                    chunkStart = effectiveSlice.chunkStart,
                    chunkEnd = effectiveSlice.chunkEnd
                )

                // If Gemini key is missing on a cache miss, release any claimed locks immediately and pause cleanly
                if (!ApiConfigRegistry.current.hasGeminiApiKey) {
                    releaseLocksBestEffort(runningJob.jobId)
                    val authErr = GeminiApiException(
                        kind = RecapFailureKind.AUTH_INVALID,
                        errorCode = "MISSING_KEY",
                        message = "Gemini API key not configured. Add one in Profile → AI Recaps."
                    )
                    return handleChunkFailure(repo, runningJob, authErr, unitWord)
                }

                publishPhase(work.workId, runningJob.storageKey, "Fetching episode info…")
                val fetchStart = SystemClock.elapsedRealtime()
                val (cacheHit, cachedCtx) = getCachedVerifiedContext(
                    workId = work.workId,
                    unitId = identity.unitId,
                    seasonNumber = identity.seasonNumber,
                    maxEp = effectiveSlice.chunkEnd
                )
                val verifiedCtx = if (cacheHit) {
                    cachedCtx
                } else {
                    val fetched = runCatching {
                        repo.fetchVerifiedRecapContext(work, effectiveSlice.chunkEnd)
                    }.getOrNull()
                    if (fetched != null) {
                        putCachedVerifiedContext(
                            workId = work.workId,
                            unitId = identity.unitId,
                            seasonNumber = identity.seasonNumber,
                            maxEp = effectiveSlice.chunkEnd,
                            ctx = fetched
                        )
                    }
                    fetched
                }
                val providerFetchMs = (SystemClock.elapsedRealtime() - fetchStart).coerceAtLeast(0L)
                val verifiedEpisodes = verifiedCtx?.episodes.orEmpty()
                val resolvedSynopsis = verifiedCtx?.seriesSynopsis?.takeIf { it.isNotBlank() } ?: work.synopsis

                val priorNames = extractIntroducedNamesFromDigest(runningJob.compactDigestJson)
                val isMovieWatched = work.isMovie && (
                    work.status.equals("completed", true) || work.watchCount >= 1 || work.episode > 0
                )
                val franchisePriorTitles = if (work.isMovie && !isMovieWatched && !work.franchiseId.isNullOrBlank()) {
                    runCatching {
                        repo.getAllActiveItemsOnce()
                            .filter {
                                it.workId != work.workId &&
                                    it.isMovie &&
                                    it.franchiseId == work.franchiseId &&
                                    (work.releaseDate.isBlank() || it.releaseDate.isBlank() || it.releaseDate < work.releaseDate)
                            }
                            .sortedBy { it.releaseDate }
                            .map { it.title }
                            .take(6)
                    }.getOrDefault(emptyList())
                } else emptyList()

                val releaseYear = work.releaseDate.take(4).toIntOrNull()
                val verifiedCastNames = runCatching {
                    val isTmdb = work.source.equals("tmdb", ignoreCase = true)
                    repo.getCachedCast(work.source, work.providerId)
                        .take(10)
                        .mapNotNull { member ->
                            val rawName = if (isTmdb) {
                                member.role.takeIf { it.isNotBlank() && !it.equals("MAIN", true) && !it.equals("SUPPORTING", true) }
                                    ?: member.name
                            } else {
                                member.name
                            }
                            rawName.trim().takeIf { it.isNotEmpty() }
                        }
                        .distinct()
                }.getOrDefault(emptyList())

                val exactSeasonOrPartLabel = when {
                    work.isMovie -> null
                    identity.partNumber >= 2 -> "Season ${identity.seasonNumber} · Part ${identity.partNumber}"
                    identity.seasonNumber >= 1 -> "Season ${identity.seasonNumber}"
                    identity.seasonNumber == 0 -> "Specials (Season 0)"
                    else -> null
                }

                try {
                    val payload = activeEngine.generateIdentityLockedChunk(
                        identity = identity,
                        mediaType = work.mediaType,
                        subtype = work.subtype,
                        originCountry = work.originCountry,
                        overallCutoffEp = runningJob.targetCount,
                        isMovieWatched = isMovieWatched,
                        franchisePriorTitles = franchisePriorTitles,
                        crossesSeasonBoundary = effectiveSlice.crossesSeasonBoundary,
                        tone = RecapTone.fromCode(runningJob.tone),
                        unitWord = unitWord,
                        seriesSynopsis = resolvedSynopsis,
                        verifiedEpisodes = verifiedEpisodes,
                        previousDigestJson = runningJob.compactDigestJson.takeIf { it.isNotBlank() },
                        previouslyIntroducedNames = priorNames,
                        isRetrySmaller = effectiveSlice.isRetrySmaller,
                        onPhase = { phaseLabel ->
                            publishPhase(work.workId, runningJob.storageKey, phaseLabel)
                        },
                        releaseYear = releaseYear,
                        verifiedCastNames = verifiedCastNames,
                        exactSeasonOrPartLabel = exactSeasonOrPartLabel
                    )
                    val commitNowMs = NovaTextUtils.utcNowMs()
                    val epByNum = verifiedEpisodes.associateBy { it.number }
                    // Refinement 4: For watched Movies, pack ALL 2–3 Act pages into the SINGLE
                    // page_unit_number = 1 row (progress-gating <= 1 never hides Act II/III!).
                    val pagesToCommit: List<ParsedEpisodePage> = if (work.isMovie && isMovieWatched && payload.episodePages.size >= 2) {
                        val consolidatedBeats = payload.episodePages.flatMapIndexed { actIdx, actPage ->
                            val defaultActLabel = when (actIdx) {
                                0 -> "Act I"
                                1 -> "Act II"
                                2 -> "Act III"
                                else -> "Ending"
                            }
                            actPage.beats.map { b ->
                                b.copy(
                                    epRef = if (b.epRef.startsWith("act", true) || b.epRef.equals("ending", true)) b.epRef else defaultActLabel,
                                    title = b.title.ifBlank { actPage.hookTitle }
                                )
                            }
                        }
                        val mergedEntities = LinkedHashMap<String, RecapEntityChip>()
                        payload.episodePages.forEachIndexed { actIdx, actPage ->
                            val actTag = when (actIdx) {
                                0 -> "ACT I"
                                1 -> "ACT II"
                                2 -> "ACT III"
                                else -> "ENDING"
                            }
                            actPage.entities.forEach { e ->
                                val k = e.name.lowercase()
                                val prev = mergedEntities[k]
                                val mergedTags = ((prev?.actTags.orEmpty()) + e.actTags + actTag).distinct()
                                mergedEntities[k] = (prev ?: e).copy(
                                    statusLine = e.statusLine.ifBlank { prev?.statusLine.orEmpty() },
                                    episodeRoleSummary = (prev?.episodeRoleSummary.orEmpty() + e.episodeRoleSummary).distinct().take(4),
                                    connections = (prev?.connections.orEmpty() + e.connections).distinct().take(6),
                                    statusAfter = e.statusAfter.ifBlank { prev?.statusAfter.orEmpty() },
                                    standout = e.standout.ifBlank { prev?.standout.orEmpty() },
                                    actTags = mergedTags
                                )
                            }
                        }
                        listOf(
                            ParsedEpisodePage(
                                unitNumber = 1,
                                displayLabel = "FILM BREAKDOWN",
                                hookTitle = payload.hookTitle.ifBlank { payload.episodePages.first().hookTitle },
                                prevBridge = payload.episodePages.first().prevBridge,
                                pulseLines = payload.episodePages.first().pulseLines.take(2),
                                beats = consolidatedBeats,
                                entities = mergedEntities.values.toList().take(12),
                                nextUpHook = payload.episodePages.last().nextUpHook,
                                isMajorTwist = payload.episodePages.any { it.isMajorTwist }
                            )
                        )
                    } else {
                        payload.episodePages
                    }

                    // Build dedicated 1 Episode = 1 Personal Page rows (text NEVER waits on image downloads!)
                    val soloEntities = if (pagesToCommit.isNotEmpty()) {
                        pagesToCommit.map { page ->
                            val rawStillPath = epByNum[page.unitNumber]?.stillPath
                            val refId = if (appContext != null &&
                                work.source in setOf("tmdb", "anilist") &&
                                work.providerId.isNotBlank() && !work.providerId.startsWith("local:")
                            ) {
                                runCatching {
                                    com.example.data.media.MediaRehydrationCoordinator.ensureEpisodeStillRef(
                                        context = appContext,
                                        provider = work.source,
                                        providerWorkId = work.providerId,
                                        seasonNumber = identity.seasonNumber,
                                        episodeNumber = page.unitNumber,
                                        remotePath = rawStillPath,
                                        workId = work.workId,
                                        unitId = identity.unitId,
                                        enqueueIfMissing = true
                                    )
                                }.getOrNull()
                            } else null

                            val pulseJson = JSONArray().apply { page.pulseLines.forEach { put(it) } }.toString()
                            val beatsJson = JSONArray().apply {
                                page.beats.forEach { b ->
                                    put(
                                        JSONObject().apply {
                                            put("epRef", b.epRef)
                                            put("title", b.title)
                                            put("semanticPill", b.semanticPill)
                                            put("content", b.content)
                                            put("isMajorTwist", b.isMajorTwist)
                                            put(
                                                "highlights",
                                                JSONArray().apply {
                                                    b.highlights.forEach { h ->
                                                        put(JSONObject().put("text", h.text).put("category", h.category.jsonKey))
                                                    }
                                                }
                                            )
                                        }
                                    )
                                }
                            }.toString()
                            val entJson = RecapEntityCache.encodeArray(page.entities)

                            com.example.data.local.EpisodeRecapPageEntity(
                                workId = identity.workId,
                                unitId = identity.unitId,
                                pageUnitNumber = page.unitNumber,
                                storageKey = identity.storageKey,
                                displayLabel = page.displayLabel,
                                hookTitle = page.hookTitle,
                                prevBridge = page.prevBridge,
                                pulseLinesJson = pulseJson,
                                beatsJson = beatsJson,
                                entitiesJson = entJson,
                                nextUpHook = page.nextUpHook,
                                mediaRefId = refId,
                                isMajorTwist = page.isMajorTwist,
                                generationId = identity.generationId,
                                recapFormatVersion = RecapPromptConfig.RECAP_FORMAT_VERSION_V3,
                                updatedAt = commitNowMs
                            )
                        }
                    } else emptyList()

                    val dbStart = SystemClock.elapsedRealtime()
                    val committed = repo.commitRecapChunkAtomic(
                        payload = payload,
                        allowMoviePrewatchZero = work.isMovie,
                        nowMs = commitNowMs,
                        episodePages = soloEntities
                    )
                    if (committed && soloEntities.isNotEmpty()) {
                        if (runningJob.isRebuild || isSinglePagePatch) {
                            RecapSourceRegistry.markRange(
                                workId = identity.workId,
                                unitId = identity.unitId,
                                range = identity.chunkStart..identity.chunkEnd,
                                storageKey = identity.storageKey,
                                source = RecapPageSource.USER_OVERRIDDEN,
                                context = appContext
                            )
                        } else if (shouldUseShared && claimedLockInfo != null) {
                            // Strictly insert-only shared upload (ON CONFLICT DO NOTHING) — public fields only
                            val uploaded = SharedRecapClient.commitSharedRecapPages(
                                identity = identity,
                                mediaType = work.mediaType,
                                subtype = work.subtype,
                                pages = soloEntities,
                                ownerClientId = claimedLockInfo.ownerClientId,
                                requestId = claimedLockInfo.requestId
                            )
                            if (uploaded) {
                                activeClaimedLocks.remove(runningJob.jobId)
                            } else {
                                releaseLocksBestEffort(runningJob.jobId)
                            }
                        }
                        singlePageRegenKeys.remove(regenKey)
                        if (cachedMaxPageInChunk >= slice.chunkEnd && identity.chunkEnd < slice.chunkEnd) {
                            val updatedJob = repo.getRecapJobById(runningJob.jobId)
                            if (updatedJob != null && updatedJob.completedUpToCount < slice.chunkEnd) {
                                val nextDone = slice.chunkEnd >= updatedJob.targetCount
                                repo.upsertRecapJob(
                                    updatedJob.copy(
                                        completedUpToCount = slice.chunkEnd,
                                        state = if (nextDone) RecapJobState.COMPLETED else RecapJobState.QUEUED,
                                        updatedAtMs = NovaTextUtils.utcNowMs()
                                    )
                                )
                            }
                        }
                    } else {
                        releaseLocksBestEffort(runningJob.jobId)
                    }
                    val dbCommitMs = (SystemClock.elapsedRealtime() - dbStart).coerceAtLeast(0L)
                    val totalChunkMs = (SystemClock.elapsedRealtime() - chunkTotalStart).coerceAtLeast(0L)
                    val t = payload.telemetry
                    val postLocalMs = (totalChunkMs - providerFetchMs - t.geminiHttpMs - dbCommitMs).coerceAtLeast(0L)
                    recordPerfLine(
                        "RecapPerf: work=${identity.workId} stream=${identity.storageKey} range=${identity.chunkStart}-${identity.chunkEnd} " +
                            "model=${payload.modelUsed} fallback=${t.didFallback} hingRewrite=${t.didHingRewrite} " +
                            "thinkingCfg=${t.thinkingConfigState} schemaCfg=${t.schemaState} primaryStatus=${t.primaryStatus} " +
                            "primaryMs=${t.primaryMs} fallbackMs=${t.fallbackMs} finishReason=${t.finishReason} " +
                            "epChars=${t.epCharsCount} movieActs=${t.movieActsCount} enqueueToStartMs=$enqueueToStartMs " +
                            "providerFetchMs=$providerFetchMs geminiHttpMs=${t.geminiHttpMs} dbCommitMs=$dbCommitMs " +
                            "postLocalMs=$postLocalMs totalChunkMs=$totalChunkMs promptTok=${t.promptTokens} " +
                            "thoughtsTok=${t.thoughtsTokens} outputTok=${t.outputTokens} " +
                            "sharedCacheHit=false sharedGapGen=$sharedGapGen peerWaitMs=$peerWaitMs"
                    )

                    if (soloEntities.isNotEmpty()) {
                        pendingArtworkEnqueue = true
                    }
                    isActivePrimaryRequestInFlight = false

                    // Skip trailing jitter on the final / single chunk of this drain
                    val hasMoreRunnable = repo.getNextRunnableRecapJob(NovaTextUtils.utcNowMs()) != null
                    if (hasMoreRunnable) {
                        publishPhase(work.workId, runningJob.storageKey, "Cooling down…")
                        val jitter = Random.nextLong(
                            RecapPromptConfig.INTER_JOB_JITTER_MIN_MS,
                            RecapPromptConfig.INTER_JOB_JITTER_MAX_MS
                        )
                        delay(jitter)
                    } else {
                        _activePhase.value = null
                    }
                } catch (e: CancellationException) {
                    releaseLocksBestEffort(runningJob.jobId)
                    repo.upsertRecapJob(runningJob.copy(state = RecapJobState.QUEUED, updatedAtMs = NovaTextUtils.utcNowMs()))
                    throw e
                } catch (e: GeminiApiException) {
                    releaseLocksBestEffort(runningJob.jobId)
                    val totalChunkMs = (SystemClock.elapsedRealtime() - chunkTotalStart).coerceAtLeast(0L)
                    recordPerfLine(
                        "RecapPerf: work=${identity.workId} stream=${identity.storageKey} range=${identity.chunkStart}-${identity.chunkEnd} " +
                            "model=none error=${e.errorCode} enqueueToStartMs=$enqueueToStartMs " +
                            "providerFetchMs=$providerFetchMs totalChunkMs=$totalChunkMs " +
                            "sharedCacheHit=false sharedGapGen=$sharedGapGen peerWaitMs=$peerWaitMs",
                        isWarning = true
                    )
                    val nextDelay = handleChunkFailure(repo, runningJob, e, unitWord)
                    if (e.kind == RecapFailureKind.AUTH_INVALID ||
                        e.kind == RecapFailureKind.QUOTA_EXHAUSTED ||
                        e.kind == RecapFailureKind.OFFLINE_OR_TIMEOUT
                    ) {
                        return nextDelay
                    }
                    // On isolated CONTENT_OR_PARSE_ERROR, keep draining healthy shows behind this one!
                } catch (e: Exception) {
                    releaseLocksBestEffort(runningJob.jobId)
                    val totalChunkMs = (SystemClock.elapsedRealtime() - chunkTotalStart).coerceAtLeast(0L)
                    recordPerfLine(
                        "RecapPerf: work=${identity.workId} stream=${identity.storageKey} range=${identity.chunkStart}-${identity.chunkEnd} " +
                            "model=none error=UNEXPECTED_ERROR enqueueToStartMs=$enqueueToStartMs " +
                            "providerFetchMs=$providerFetchMs totalChunkMs=$totalChunkMs " +
                            "sharedCacheHit=false sharedGapGen=$sharedGapGen peerWaitMs=$peerWaitMs",
                        isWarning = true
                    )
                    val wrapped = GeminiApiException(
                        kind = RecapFailureKind.CONTENT_OR_PARSE_ERROR,
                        errorCode = "UNEXPECTED_ERROR",
                        message = e.message?.take(120) ?: "Unexpected error while building recap."
                    )
                    handleChunkFailure(repo, runningJob, wrapped, unitWord)
                } finally {
                    releaseLocksBestEffort(runningJob.jobId)
                    isActivePrimaryRequestInFlight = false
                    activeRunningWorkId = null
                    activeRunningStorageKey = null
                }
            }
            return null
        } finally {
            isActivePrimaryRequestInFlight = false
            activeRunningWorkId = null
            activeRunningStorageKey = null
            _activePhase.value = null
            if (pendingArtworkEnqueue && appContext != null) {
                runCatching {
                    com.example.platform.MediaRehydrationWorker.enqueue(appContext, replace = false)
                }
            }
            recapMutex.unlock()
        }
    }

    private suspend fun handleChunkFailure(
        repo: NovaRepository,
        job: RecapJobEntity,
        error: GeminiApiException,
        unitWord: String
    ): Long? {
        val now = NovaTextUtils.utcNowMs()
        val attempts = job.attemptCount + 1
        return when (error.kind) {
            RecapFailureKind.AUTH_INVALID -> {
                globalAuthBlocked = true
                val paused = job.copy(
                    state = RecapJobState.PAUSED_AUTH,
                    attemptCount = attempts,
                    lastErrorCode = error.errorCode,
                    lastErrorHuman = error.message,
                    updatedAtMs = now
                )
                repo.upsertRecapJob(paused)
                repo.upsertRecapHealthCard(paused, error.message ?: "Invalid Gemini API key.", "Needs Key", unitWord, now)
                null
            }
            RecapFailureKind.QUOTA_EXHAUSTED -> {
                val resetAt = computeNextQuotaResetMs(now)
                globalQuotaPauseUntilMs = resetAt
                val paused = job.copy(
                    state = RecapJobState.PAUSED_QUOTA,
                    attemptCount = attempts,
                    lastErrorCode = error.errorCode,
                    lastErrorHuman = error.message,
                    nextRunAtMs = resetAt,
                    updatedAtMs = now
                )
                repo.upsertRecapJob(paused)
                repo.upsertRecapHealthCard(paused, error.message ?: "Daily quota reached.", "Paused", unitWord, now)
                (resetAt - now).coerceAtLeast(60_000L)
            }
            RecapFailureKind.TRANSIENT_429 -> {
                val backoffMs = error.retryAfterMs ?: when (attempts) {
                    1 -> 30_000L
                    2 -> 120_000L
                    3 -> 600_000L
                    else -> 1_800_000L
                }
                val nextAt = now + backoffMs
                val sec = (backoffMs / 1000L).coerceAtLeast(1L)
                val human = "Rate limit paused · auto-resumes in ~${sec}s"
                val paused = job.copy(
                    state = RecapJobState.PAUSED_RATE_LIMIT,
                    attemptCount = attempts,
                    lastErrorCode = error.errorCode,
                    lastErrorHuman = human,
                    nextRunAtMs = nextAt,
                    updatedAtMs = now
                )
                repo.upsertRecapJob(paused)
                repo.upsertRecapHealthCard(paused, human, "Auto-resuming", unitWord, now)
                backoffMs
            }
            RecapFailureKind.OFFLINE_OR_TIMEOUT -> {
                val offlineMsg = "No internet connection. Auto-resumes when back online."
                val paused = job.copy(
                    state = RecapJobState.PAUSED_OFFLINE,
                    attemptCount = attempts,
                    lastErrorCode = error.errorCode,
                    lastErrorHuman = offlineMsg,
                    nextRunAtMs = now + 30_000L,
                    updatedAtMs = now
                )
                repo.upsertRecapJob(paused)
                repo.upsertRecapHealthCard(paused, offlineMsg, "Auto-resuming", unitWord, now)
                null // WorkManager NetworkType.CONNECTED handles wake-up cleanly
            }
            RecapFailureKind.MODEL_UNAVAILABLE -> {
                val msg = error.message ?: "Configured Gemini model is unavailable (404). Update models in Profile → AI Recaps."
                val paused = job.copy(
                    state = RecapJobState.PAUSED_FORMAT_ERROR,
                    attemptCount = attempts,
                    lastErrorCode = error.errorCode,
                    lastErrorHuman = msg,
                    updatedAtMs = now
                )
                repo.upsertRecapJob(paused)
                repo.upsertRecapHealthCard(paused, msg, "Model 404", unitWord, now)
                null // Never tight-loop on a dead model ID
            }
            RecapFailureKind.CONTENT_OR_PARSE_ERROR -> {
                if (attempts < 2 && error.errorCode != "IDENTITY_MISMATCH") {
                    // Retry once immediately with smaller chunk size
                    repo.upsertRecapJob(
                        job.copy(
                            state = RecapJobState.QUEUED,
                            attemptCount = attempts,
                            lastErrorCode = error.errorCode,
                            nextRunAtMs = now + 2_000L,
                            updatedAtMs = now
                        )
                    )
                    2_000L
                } else {
                    val paused = job.copy(
                        state = RecapJobState.PAUSED_FORMAT_ERROR,
                        attemptCount = attempts,
                        lastErrorCode = error.errorCode,
                        lastErrorHuman = error.message,
                        updatedAtMs = now
                    )
                    repo.upsertRecapJob(paused)
                    repo.upsertRecapHealthCard(
                        paused,
                        error.message ?: "Format error on this chunk. Other shows keep progressing.",
                        "Paused",
                        unitWord,
                        now
                    )
                    null
                }
            }
        }
    }

    /** Next `00:05 America/Los_Angeles` PT reset OR +6 hours, whichever is earlier. */
    private fun computeNextQuotaResetMs(nowMs: Long): Long {
        val sixHoursLater = nowMs + 6L * 3_600_000L
        val cal = Calendar.getInstance(TimeZone.getTimeZone("America/Los_Angeles")).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 5)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMs) add(Calendar.DAY_OF_YEAR, 1)
        }
        return minOf(sixHoursLater, cal.timeInMillis)
    }

    private fun extractIntroducedNamesFromDigest(digestJson: String): Set<String> {
        if (digestJson.isBlank()) return emptySet()
        return runCatching {
            val arr = JSONObject(digestJson).optJSONArray("entities") ?: JSONArray()
            buildSet {
                for (i in 0 until arr.length()) {
                    val n = arr.optJSONObject(i)?.optString("name", "")?.trim()
                    if (!n.isNullOrEmpty()) add(n)
                }
            }
        }.getOrDefault(emptySet())
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                ?: return@runCatching true
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }
}
