package com.example.platform

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.NovaRepository
import com.example.data.TimelineBlueprintLoader
import com.example.data.local.NovaDatabase
import com.example.data.local.RadarStateEntity
import com.example.data.local.VaultWorkView
import com.example.data.remote.ProviderResult
import com.example.domain.NovaTextUtils
import com.example.domain.UpcomingReleasesEngine
import com.example.domain.VaultVerificationEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Shared process-wide mutex preventing foreground refresh/sync calls and the unified
 * [VaultVerificationWorker] from firing concurrent provider requests or overlapping DB writes.
 */
object VaultSyncLock {
    val mutex: Mutex = Mutex()
}

/**
 * Single Unified Background Worker for Anime Tracker Nova.
 * Consolidates all periodic background work into one schedule:
 * - Uses one unique WorkManager schedule (`ExistingPeriodicWorkPolicy.UPDATE`, `NetworkType.CONNECTED`).
 * - Shares [VaultSyncLock.mutex] with foreground refresh flows.
 * - Executes one compact edge radar digest + blueprint check, then one throttled provider batch
 *   powering BOTH Vault metadata verification AND airing/drop alert scheduling.
 * - Gradually links ungrouped legacy migrated works into `FranchiseGroupEntity` (max 2 per run,
 *   zero startup API burst).
 * - Halts remaining calls per provider immediately on HTTP `429`.
 */
class VaultVerificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!VaultSyncLock.mutex.tryLock()) {
            Log.d(TAG, "Skipping background cycle — foreground sync currently holds VaultSyncLock")
            return Result.success()
        }
        return try {
            runUnifiedSync()
        } finally {
            VaultSyncLock.mutex.unlock()
        }
    }

    private suspend fun runUnifiedSync(): Result {
        val forceCheckAll = inputData.getBoolean(KEY_FORCE_VERIFY, false)
        val db = NovaDatabase.getInstance(applicationContext)
        val dao = db.novaDao()
        val repo = NovaRepository(db, dao)
        val now = NovaTextUtils.utcNowMs()

        return try {
            val reviewBeforeApply = dao.getSetting(NovaRepository.KEY_REVIEW_FIXES_BEFORE_APPLY)
                ?.toBooleanStrictOrNull() ?: true
            val masterNotifOn = dao.getSetting(NovaRepository.KEY_NOTIF_ON)
                ?.toBooleanStrictOrNull() ?: true
            val timelineSagaNotifOn = repo.getTimelineSagaNotifEnabled()
            val mutedItemIds = UpcomingReleasesEngine.parseMutedItemIds(
                dao.getSetting(UpcomingReleasesEngine.KEY_MUTED_RELEASE_IDS)
            )

            // 1. Optional compact edge radar digest & blueprint reconciliation
            var loadedCatalog = com.example.domain.StoryBlueprintCatalog()
            runCatching {
                val loader = TimelineBlueprintLoader(applicationContext)
                val digestEtag = dao.getSetting(TimelineBlueprintLoader.CACHE_KEY_DIGEST_ETAG)
                val digestVer = dao.getSetting(TimelineBlueprintLoader.CACHE_KEY_DIGEST_VER)?.toIntOrNull() ?: 0
                val digestResult = loader.fetchRadarDigestIfProxyConfigured(digestVer, digestEtag)
                if (digestResult != null) {
                    val (body, newEtag) = digestResult
                    val json = org.json.JSONObject(body)
                    val nextVer = json.optInt("version", digestVer)
                    val patches = TimelineBlueprintLoader.parseRadarDigestPatches(body)
                    if (patches.isNotEmpty()) {
                        repo.applyRadarDigestPatches(patches)
                    }
                    if (nextVer > digestVer) {
                        repo.setSetting(TimelineBlueprintLoader.CACHE_KEY_DIGEST_VER, nextVer.toString())
                    }
                    if (!newEtag.isNullOrBlank()) {
                        repo.setSetting(TimelineBlueprintLoader.CACHE_KEY_DIGEST_ETAG, newEtag)
                    }
                }
                val catalog = repo.loadBlueprintCatalog(loader, allowRemoteSync = true)
                loadedCatalog = catalog
                repo.reconcileAndHealTimelinesFromCatalog(catalog)
                val appliedPlans = repo.syncSavedTimelinesFromCatalog(catalog)
                if (masterNotifOn && timelineSagaNotifOn && appliedPlans.isNotEmpty()) {
                    val trashedKeys = repo.getTrashedCanonicalKeys()
                    val notifiedIds = repo.getTimelineRecheckNotifiedIds().toMutableSet()
                    var notifiedChanged = false
                    appliedPlans.forEach { plan ->
                        val mainNewNodes = plan.newNodes.filter { it.canonicalKey !in trashedKeys }
                        val fp = "catalog:${plan.blueprintKey}:${mainNewNodes.joinToString(",") { it.canonicalKey }}"
                        if (mainNewNodes.isNotEmpty() && fp !in notifiedIds) {
                            NotificationHelper.postTimelineUpdateAlert(applicationContext, plan)
                            notifiedIds.add(fp)
                            notifiedChanged = true
                        }
                    }
                    if (notifiedChanged) {
                        repo.saveTimelineRecheckNotifiedIds(notifiedIds)
                    }
                }
            }

            // 2. Single throttled batch powering BOTH metadata verification AND airing/radar alerts
            val allActive = repo.getActiveWorksSnapshot()
            val batchLimit = if (forceCheckAll) MAX_MANUAL_BATCH else MAX_BATCH_PER_RUN
            val queue = VaultVerificationEngine.pickVerificationBatch(
                items = allActive,
                nowMs = now,
                maxBatch = batchLimit,
                force = forceCheckAll
            )

            val rateLimitedSources = mutableSetOf<String>()
            var transientFailures = 0
            var newlyQueuedFixes = 0
            var autoAppliedFixes = 0
            var lastAutoOrPendingTitle = ""

            for (item in queue) {
                val src = item.source.trim().lowercase()
                if (src in rateLimitedSources) {
                    transientFailures++
                    continue
                }
                try {
                    when (val res = repo.fetchScheduleLightCoalesced(src, item.providerId, item.mediaType)) {
                        is ProviderResult.Success -> {
                            val sched = res.data
                            val eval = VaultVerificationEngine.evaluateFix(
                                item = item,
                                sched = sched,
                                nowMs = now,
                                autoApplied = !reviewBeforeApply
                            )
                            val proposal = eval.proposal
                            if (proposal != null) {
                                if (reviewBeforeApply) {
                                    repo.recordMetadataCheckOutcome(
                                        itemId = item.id,
                                        checkedAtMs = now,
                                        markVerifiedFinal = false
                                    )
                                    repo.queueVaultFixProposal(proposal)
                                    newlyQueuedFixes++
                                    lastAutoOrPendingTitle = item.title
                                } else {
                                    val updated = repo.applyVaultMetadataFix(
                                        proposal = proposal,
                                        autoApplied = true,
                                        logIdToResolve = null
                                    )
                                    if (updated != null) {
                                        autoAppliedFixes++
                                        lastAutoOrPendingTitle = updated.title
                                    }
                                }
                            } else {
                                repo.recordMetadataCheckOutcome(
                                    itemId = item.id,
                                    checkedAtMs = now,
                                    markVerifiedFinal = eval.shouldMarkFinal
                                )
                                // Update ongoing airing schedule directly on active unit without touching user progress
                                if (item.isOngoing || sched.isOngoing || sched.nextAiringAtUtcMs != null) {
                                    val oldNextAt = item.nextAiringAt
                                    val nextAt = sched.nextAiringAtUtcMs ?: oldNextAt
                                    val changed = nextAt != item.nextAiringAt ||
                                        sched.nextAiringEp != item.nextAiringEp ||
                                        sched.airedCount != item.airedCount ||
                                        (sched.airingStatus != "unknown" && sched.airingStatus != item.airingStatus)
                                    if (changed) {
                                        repo.syncUnitScheduleOnly(
                                            workId = item.id,
                                            nextAiringAt = nextAt,
                                            nextAiringEp = sched.nextAiringEp,
                                            airedCount = sched.airedCount,
                                            airingStatus = sched.airingStatus,
                                            isOngoing = sched.isOngoing,
                                            totalEpisodes = sched.totalEpisodes,
                                            releaseDate = sched.releaseDate,
                                            nowMs = now
                                        )
                                        if (oldNextAt != null && nextAt != null && kotlin.math.abs(nextAt - oldNextAt) > 10L * 60_000L) {
                                            ReleaseDropAlertScheduler.cancelForItem(applicationContext, item.id)
                                        }
                                    }
                                }
                            }
                            val prevRadar = dao.getRadarState(item.id)
                            val epCount = sched.airedCount
                                ?: sched.nextAiringEp?.takeIf { it > 1 }?.minus(1)
                                ?: sched.totalEpisodes
                                ?: item.totalEpisodes
                                ?: 0
                            dao.upsertRadarState(
                                RadarStateEntity(
                                    itemId = item.id,
                                    lastCheckedAt = now,
                                    lastKnownEpisodeCount = epCount,
                                    lastKnownSeasonCount = prevRadar?.lastKnownSeasonCount ?: (item.totalSeasons ?: 1),
                                    lastNotifiedAt = prevRadar?.lastNotifiedAt
                                )
                            )
                        }
                        is ProviderResult.Error -> {
                            if (res.code == 429) {
                                Log.w(TAG, "Provider '$src' returned 429; halting remaining '$src' calls")
                                rateLimitedSources.add(src)
                                transientFailures++
                            } else if (res.code >= 500 || res.category == "network") {
                                transientFailures++
                            } else {
                                repo.recordMetadataCheckOutcome(
                                    itemId = item.id,
                                    checkedAtMs = now,
                                    markVerifiedFinal = false
                                )
                            }
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.w(TAG, "Verification skipped item ${item.id}: ${t.message}")
                    transientFailures++
                }

                val baseDelay = if (src == "anilist") 700L else 350L
                delay(baseDelay + Random.nextLong(80L, 260L))
            }

            // 2b. Staggered Timeline recheck (max 2 hubs per run, reusing VaultSyncLock + 429 guard + trashedKeys + dedup set)
            runCatching {
                val activeForTimelines = repo.getActiveWorksSnapshot()
                if (activeForTimelines.isNotEmpty()) {
                    val trashedKeys = repo.getTrashedCanonicalKeys()
                    val remindedKeys = repo.getRemindMeKeys()
                    val notifiedIds = repo.getTimelineRecheckNotifiedIds().toMutableSet()
                    var notifiedChanged = false
                    val hubs = com.example.domain.StoryTimelineEngine.groupVaultItemsForTimelines(
                        allItems = activeForTimelines,
                        catalog = loadedCatalog,
                        orderMode = com.example.domain.TimelineOrderMode.MY_ORDER,
                        globalSkipFiller = true,
                        nowUtcMs = now
                    )
                    val recordsByKey = repo.getTimelineRecheckRecords(hubs.map { it.franchiseKey })
                    val dueHubs = com.example.domain.TimelineRecheckScheduler.pickStaggeredBatch(
                        hubs = hubs,
                        recordsByKey = recordsByKey,
                        nowMs = now,
                        maxBatch = 2,
                        forceCheck = forceCheckAll
                    )
                    val jitterSeed = getDeviceJitterSeed(applicationContext)
                    for (hub in dueHubs) {
                        val hubSources = hub.vaultItems.map { it.source.trim().lowercase() }.toSet()
                        if (hubSources.isNotEmpty() && hubSources.all { it in rateLimitedSources }) {
                            continue
                        }
                        val prevRec = recordsByKey[hub.franchiseKey]
                        val (updatedRec, alert) = com.example.domain.TimelineRecheckScheduler.evaluateTimelineChangeAlert(
                            hub = hub,
                            previous = prevRec,
                            nowMs = now,
                            deviceJitterSeed = jitterSeed,
                            remindedKeys = remindedKeys,
                            trashedKeys = trashedKeys,
                            notifiedIds = notifiedIds
                        )
                        repo.saveTimelineRecheckRecord(updatedRec)
                        if (alert != null && masterNotifOn && timelineSagaNotifOn) {
                            val fp = updatedRec.lastNotifiedFingerprint
                            if (fp.isNotBlank() && fp !in notifiedIds) {
                                NotificationHelper.postTimelineUpdateAlert(applicationContext, alert)
                                notifiedIds.add(fp)
                                notifiedChanged = true
                            }
                        }
                        if ("anilist" in hubSources) {
                            delay(1_350L + Random.nextLong(60L, 180L))
                        }
                    }
                    if (notifiedChanged) {
                        repo.saveTimelineRecheckNotifiedIds(notifiedIds)
                    }
                }
            }.onFailure { t ->
                Log.w(TAG, "Timeline recheck step skipped: ${t.message}")
            }

            // 3. Gradual background FranchiseGroup linking (max 2 ungrouped works per run, rate-limit safe)
            if (rateLimitedSources.isEmpty()) {
                runCatching {
                    val linked = repo.linkGradualFranchiseBatch(maxItems = 2, rateLimitedSources = rateLimitedSources)
                    if (linked > 0) Log.d(TAG, "Gradually linked $linked migrated works to FranchiseGroups")
                }
            }

            // 4. Re-sync drop alerts against fresh 3-Layer rows
            val refreshedItems: List<VaultWorkView> = repo.getActiveWorksSnapshot()
            ReleaseDropAlertScheduler.syncUpcomingAlerts(
                context = applicationContext,
                items = refreshedItems,
                masterEnabled = masterNotifOn,
                mutedItemIds = mutedItemIds,
                nowUtcMs = NovaTextUtils.utcNowMs()
            )

            if (reviewBeforeApply && newlyQueuedFixes > 0) {
                val totalPending = dao.countOpenLogsByCategory(VaultVerificationEngine.CATEGORY_FIX_PENDING)
                val headline = if (totalPending == 1) {
                    "1 Vault fix ready for review"
                } else {
                    "$totalPending Vault fixes ready for review"
                }
                val body = if (newlyQueuedFixes == 1 && lastAutoOrPendingTitle.isNotBlank()) {
                    "Review updated episode details for $lastAutoOrPendingTitle in System Health."
                } else {
                    "Open System Health to review and apply updated episode details."
                }
                NotificationHelper.postSystemHealthPendingAlert(
                    context = applicationContext,
                    title = headline,
                    body = body,
                    pendingCount = totalPending
                )
            }

            repo.setSetting(NovaRepository.KEY_VERIFICATION_LAST_RUN_AT, now.toString())

            if (rateLimitedSources.isNotEmpty() || (transientFailures > 0 && queue.isNotEmpty() && newlyQueuedFixes == 0 && autoAppliedFixes == 0 && transientFailures >= queue.size)) {
                Result.retry()
            } else {
                Result.success()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "VaultVerificationWorker transient error: ${t.message}")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "VaultVerifyWorker"
        const val UNIQUE_PERIODIC = "nova_vault_verification_periodic"
        const val UNIQUE_NOW = "nova_vault_verification_now"
        private const val KEY_FORCE_VERIFY = "force_verify_all"
        private const val MAX_BATCH_PER_RUN = 12
        private const val MAX_MANUAL_BATCH = 25

        private val LEGACY_UNIQUE_WORK_NAMES = listOf(
            "nova_release_radar_periodic",
            "nova_release_radar_manual",
            "nova_ongoing_tracker_periodic",
            "nova_ongoing_tracker_manual"
        )

        /** Cancels all retired legacy background worker schedules cleanly on startup. */
        fun cancelLegacyWorkers(context: Context) {
            runCatching {
                val wm = WorkManager.getInstance(context)
                LEGACY_UNIQUE_WORK_NAMES.forEach { name ->
                    wm.cancelUniqueWork(name)
                }
            }
        }

        fun getDeviceJitterSeed(context: Context): String {
            val prefs = context.getSharedPreferences("nova_sync_meta", Context.MODE_PRIVATE)
            return prefs.getString("device_jitter_seed", null) ?: run {
                val created = UUID.randomUUID().toString()
                prefs.edit().putString("device_jitter_seed", created).apply()
                created
            }
        }

        fun computeDeviceJitterMinutes(context: Context): Long {
            val seed = getDeviceJitterSeed(context)
            return (seed.hashCode().toLong() and 0x7FFFFFFFL) % 90L
        }

        const val KEY_VERIFICATION_INTERVAL_HOURS = "verification_interval_hours"
        const val DEFAULT_INTERVAL_HOURS = 12L
        val ALLOWED_INTERVAL_HOURS = listOf(6L, 12L, 24L)

        fun getVerificationIntervalHours(context: Context): Long {
            val prefs = context.getSharedPreferences("nova_sync_meta", Context.MODE_PRIVATE)
            val saved = prefs.getLong(KEY_VERIFICATION_INTERVAL_HOURS, DEFAULT_INTERVAL_HOURS)
            return if (saved in ALLOWED_INTERVAL_HOURS) saved else DEFAULT_INTERVAL_HOURS
        }

        fun setVerificationIntervalHours(context: Context, hours: Long): Long {
            val safeHours = if (hours in ALLOWED_INTERVAL_HOURS) hours else DEFAULT_INTERVAL_HOURS
            val prefs = context.getSharedPreferences("nova_sync_meta", Context.MODE_PRIVATE)
            prefs.edit().putLong(KEY_VERIFICATION_INTERVAL_HOURS, safeHours).apply()
            schedulePeriodic(context)
            return safeHours
        }

        fun schedulePeriodic(context: Context) {
            cancelLegacyWorkers(context)
            val intervalHours = getVerificationIntervalHours(context)
            val flexHours = (intervalHours / 6L).coerceAtLeast(1L)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val jitterMinutes = computeDeviceJitterMinutes(context)
            val request = PeriodicWorkRequestBuilder<VaultVerificationWorker>(
                repeatInterval = intervalHours,
                repeatIntervalTimeUnit = TimeUnit.HOURS,
                flexTimeInterval = flexHours,
                flexTimeIntervalUnit = TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .setInitialDelay(jitterMinutes, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            }
        }

        fun enqueueVerifyNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<VaultVerificationWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_FORCE_VERIFY to true))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    UNIQUE_NOW,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            }
        }
    }
}
