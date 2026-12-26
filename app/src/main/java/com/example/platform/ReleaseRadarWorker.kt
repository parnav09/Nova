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
import com.example.data.local.NovaDatabase
import com.example.data.remote.ProviderResult
import com.example.domain.NovaTextUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

/**
 * Battery-friendly background Release & Season Radar (no foreground service, Play-policy compliant).
 * Checks saved TMDB/AniList titles across all 5 Vault lists every 12 hours on unmetered Wi-Fi,
 * unlocks newly announced/released seasons, hydrates missing posters, updates countdowns,
 * and sends deduplicated notifications honoring per-status toggles.
 */
class ReleaseRadarWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val forceCheckAll = inputData.getBoolean(KEY_FORCE_CHECK, false)
        val db = NovaDatabase.getInstance(applicationContext)
        val dao = db.novaDao()
        val repo = NovaRepository(db, dao)
        val now = NovaTextUtils.utcNowMs()

        return try {
            val masterNotifOn = dao.getSetting(NovaRepository.KEY_NOTIF_ON)?.toBooleanStrictOrNull() ?: true
            val timelineSagaNotifOn = repo.getTimelineSagaNotifEnabled()

            // Step 1: Try compact edge-cached Worker Radar Digest (1 HTTP call per phone per 12h)
            val loader = com.example.data.TimelineBlueprintLoader(applicationContext)
            val digestEtag = dao.getSetting(com.example.data.TimelineBlueprintLoader.CACHE_KEY_DIGEST_ETAG)
            val digestVer = dao.getSetting(com.example.data.TimelineBlueprintLoader.CACHE_KEY_DIGEST_VER)?.toIntOrNull() ?: 0
            val coveredByDigest = mutableSetOf<String>()
            runCatching {
                val digestResult = loader.fetchRadarDigestIfProxyConfigured(digestVer, digestEtag)
                if (digestResult != null) {
                    val (body, newEtag) = digestResult
                    val json = org.json.JSONObject(body)
                    val nextVer = json.optInt("version", digestVer)
                    val patches = com.example.data.TimelineBlueprintLoader.parseRadarDigestPatches(body)
                    if (patches.isNotEmpty()) {
                        coveredByDigest.addAll(repo.applyRadarDigestPatches(patches))
                        Log.i(TAG, "Applied ${coveredByDigest.size} delta updates from edge radar digest")
                    }
                    if (nextVer > digestVer) {
                        repo.setSetting(com.example.data.TimelineBlueprintLoader.CACHE_KEY_DIGEST_VER, nextVer.toString())
                    }
                    if (!newEtag.isNullOrBlank()) {
                        repo.setSetting(com.example.data.TimelineBlueprintLoader.CACHE_KEY_DIGEST_ETAG, newEtag)
                    }
                }
            }

            // Step 2: Version-merged catalog sync, automatic self-healing of bad/replaced IDs,
            // future-date unreleased correction, and silent auto-append of new phases/sagas/movies as Plan
            runCatching {
                val catalog = repo.loadBlueprintCatalog(loader, allowRemoteSync = true)
                val healedIds = repo.reconcileAndHealTimelinesFromCatalog(catalog)
                if (healedIds.isNotEmpty()) {
                    Log.i(TAG, "Self-healed ${healedIds.size} Timeline entries automatically")
                }
                val appliedPlans = repo.syncSavedTimelinesFromCatalog(catalog)
                if (masterNotifOn && timelineSagaNotifOn && appliedPlans.isNotEmpty()) {
                    appliedPlans.forEach { plan ->
                        NotificationHelper.postTimelineUpdateAlert(applicationContext, plan)
                    }
                }
                val remindedKeys = repo.getRemindMeKeys()
                val activeItemsForHubs = dao.getAllActiveItems()
                val timelineContentFilters = repo.getTimelineContentFilters()
                val preliminaryHubs = com.example.domain.StoryTimelineEngine.groupVaultItemsForTimelines(
                    allItems = activeItemsForHubs,
                    catalog = catalog,
                    orderMode = com.example.domain.TimelineOrderMode.MY_ORDER,
                    globalSkipFiller = repo.getTimelineSkipFiller(),
                    perFranchiseSkipFiller = repo.getTimelineFillerOverrides(),
                    nowUtcMs = now,
                    perFranchiseContentFilters = timelineContentFilters
                )
                val recordsByKey = preliminaryHubs.mapNotNull { h ->
                    val recKey = com.example.domain.TimelineRecheckScheduler.settingsKeyFor(h.franchiseKey)
                    com.example.domain.TimelineRecheckRecord.fromJson(dao.getSetting(recKey))?.let { h.franchiseKey to it }
                }.toMap()
                val dueBatch = com.example.domain.TimelineRecheckScheduler.pickStaggeredBatch(
                    hubs = preliminaryHubs,
                    recordsByKey = recordsByKey,
                    nowMs = now,
                    maxBatch = if (forceCheckAll) preliminaryHubs.size else 2,
                    forceCheck = forceCheckAll
                )
                val discoveredByUniverse = if (dueBatch.isNotEmpty()) {
                    val map = LinkedHashMap<String, List<com.example.data.remote.UnifiedMediaSummary>>()
                    for (hub in dueBatch) {
                        val bp = catalog.blueprints.firstOrNull { it.key == hub.franchiseKey }
                        val found = runCatching {
                            repo.discoverUpcomingForFranchise(hub.franchiseKey, bp, forceRefresh = forceCheckAll)
                        }.getOrDefault(emptyList())
                        if (found.isNotEmpty()) map[hub.franchiseKey] = found
                    }
                    map
                } else {
                    emptyMap()
                }
                val refreshedHubs = if (discoveredByUniverse.isEmpty()) {
                    preliminaryHubs
                } else {
                    com.example.domain.StoryTimelineEngine.groupVaultItemsForTimelines(
                        allItems = activeItemsForHubs,
                        catalog = catalog,
                        orderMode = com.example.domain.TimelineOrderMode.MY_ORDER,
                        globalSkipFiller = repo.getTimelineSkipFiller(),
                        perFranchiseSkipFiller = repo.getTimelineFillerOverrides(),
                        nowUtcMs = now,
                        extraDiscoveredByUniverse = discoveredByUniverse,
                        perFranchiseContentFilters = timelineContentFilters
                    )
                }.associateBy { it.franchiseKey }

                val alertedKeys = appliedPlans.map { it.blueprintKey }.toSet()
                for (baseHub in dueBatch) {
                    val hub = refreshedHubs[baseHub.franchiseKey] ?: baseHub
                    val recKey = com.example.domain.TimelineRecheckScheduler.settingsKeyFor(hub.franchiseKey)
                    val prevRec = recordsByKey[hub.franchiseKey]

                    // Light cast sync for up to 2 key items in this due hub (never wipes cache on offline/error)
                    val castSamples = hub.vaultItems
                        .filter { it.source in setOf("anilist", "tmdb") && it.providerId.isNotBlank() }
                        .take(2)
                    val castSigs = mutableListOf<String>()
                    for (sample in castSamples) {
                        runCatching {
                            when (val res = repo.loadDetailsWithCache(sample.source, sample.providerId, sample.mediaType, width = 780)) {
                                is ProviderResult.Success -> {
                                    castSigs.add(
                                        "${sample.source}:${sample.providerId}=" +
                                            com.example.domain.CastSyncEngine.computeSignature(res.data.cast)
                                    )
                                }
                                is ProviderResult.Error -> Unit
                            }
                        }
                        delay(180L)
                    }
                    val combinedCastSig = if (castSigs.isNotEmpty()) {
                        castSigs.sorted().joinToString("|").hashCode().toUInt().toString(16)
                    } else {
                        ""
                    }

                    val (updatedRec, alertPlan) = com.example.domain.TimelineRecheckScheduler.evaluateTimelineChangeAlert(
                        hub = hub,
                        previous = prevRec,
                        nowMs = now,
                        deviceJitterSeed = getDeviceJitterSeed(applicationContext),
                        updatedCastSignature = combinedCastSig,
                        remindedKeys = remindedKeys
                    )
                    repo.setSetting(recKey, updatedRec.toJson())
                    if (alertPlan != null &&
                        masterNotifOn &&
                        timelineSagaNotifOn &&
                        hub.franchiseKey !in alertedKeys
                    ) {
                        NotificationHelper.postTimelineUpdateAlert(applicationContext, alertPlan)
                    }
                }
            }

            // Step 3 (Ongoing Episode Tracking) is now cleanly decoupled into OngoingEpisodeTrackerWorker
            // running every 6 hours on connected network with its own budget and DST-safe dedup keys.
            val mutedItemIds = com.example.domain.UpcomingReleasesEngine.parseMutedItemIds(
                dao.getSetting(com.example.domain.UpcomingReleasesEngine.KEY_MUTED_RELEASE_IDS)
            )
            ReleaseDropAlertScheduler.syncUpcomingAlerts(
                context = applicationContext,
                items = dao.getAllActiveItems(),
                masterEnabled = masterNotifOn,
                mutedItemIds = mutedItemIds,
                nowUtcMs = now
            )
            repo.setSetting(NovaRepository.KEY_RADAR_LAST_RUN_AT, now.toString())
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "ReleaseRadarWorker failed: ${e.message}")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "NOVA_RADAR"
        const val UNIQUE_PERIODIC_NAME = "nova_release_radar_periodic"
        const val UNIQUE_ONETIME_NAME = "nova_release_radar_manual"
        const val KEY_FORCE_CHECK = "force_check_all"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .setRequiresBatteryNotLow(true)
                .build()
            // Deterministic per-device jitter (0-90 min) so simultaneous friend devices never spike together
            val jitterMinutes = computeDeviceJitterMinutes(context)
            val request = PeriodicWorkRequestBuilder<ReleaseRadarWorker>(
                repeatInterval = 12L,
                repeatIntervalTimeUnit = TimeUnit.HOURS,
                flexTimeInterval = 2L,
                flexTimeIntervalUnit = TimeUnit.HOURS
            )
                .setInitialDelay(jitterMinutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.MINUTES)
                .build()

            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        }

        internal fun getDeviceJitterSeed(context: Context): String {
            val prefs = context.getSharedPreferences("nova_sync_meta", Context.MODE_PRIVATE)
            return prefs.getString("device_jitter_seed", null) ?: run {
                val created = java.util.UUID.randomUUID().toString()
                prefs.edit().putString("device_jitter_seed", created).apply()
                created
            }
        }

        internal fun computeDeviceJitterMinutes(context: Context): Long {
            val seed = getDeviceJitterSeed(context)
            return (seed.hashCode().toLong() and 0x7FFFFFFFL) % 90L
        }

        fun enqueueCheckNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<ReleaseRadarWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_FORCE_CHECK to true))
                .build()

            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    UNIQUE_ONETIME_NAME,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            }
        }
    }
}
