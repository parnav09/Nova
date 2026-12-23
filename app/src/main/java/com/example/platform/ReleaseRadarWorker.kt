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
import com.example.data.local.RadarStateEntity
import com.example.data.remote.ProviderResult
import com.example.domain.NovaTextUtils
import com.example.domain.SeasonMetadataCodec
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
            val masterNotifOn = dao.getSetting(NovaRepository.KEY_NOTIF_ON)?.toBooleanStrictOrNull() ?: false
            val timelineSagaNotifOn = repo.getTimelineSagaNotifEnabled()
            val statusPrefs = repo.getAllStatusNotifPrefs()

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
                val preliminaryHubs = com.example.domain.StoryTimelineEngine.groupVaultItemsForTimelines(
                    allItems = activeItemsForHubs,
                    catalog = catalog,
                    orderMode = com.example.domain.TimelineOrderMode.MY_ORDER,
                    globalSkipFiller = repo.getTimelineSkipFiller(),
                    perFranchiseSkipFiller = repo.getTimelineFillerOverrides(),
                    nowUtcMs = now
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
                        extraDiscoveredByUniverse = discoveredByUniverse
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

            // Step 3: Gentle per-item fallback checks ONLY for tracked titles not yet covered by edge digest
            val allItems = dao.getAllActiveItems().filterNot { item ->
                val cKey = com.example.domain.CanonicalMediaMatcher.canonicalKey(item.source, item.providerId)
                !forceCheckAll && cKey in coveredByDigest
            }
            val radarByItemId = allItems.mapNotNull { item ->
                dao.getRadarState(item.id)?.let { item.id to it }
            }.toMap()

            val queue = ReleaseRadarDiffEngine.prioritizeItemsForSync(
                items = allItems,
                radarByItemId = radarByItemId,
                nowMs = now,
                forceCheckAll = forceCheckAll,
                maxBatch = ReleaseRadarDiffEngine.DEFAULT_BATCH_LIMIT
            )

            val pendingAlerts = mutableListOf<RadarDiffEvent>()
            var transientFailures = 0

            for (item in queue) {
                try {
                    when (val res = repo.loadDetailsWithCache(item.source, item.providerId, item.mediaType, width = 780)) {
                        is ProviderResult.Success -> {
                            val details = res.data
                            val prevRadar = radarByItemId[item.id]
                            val fpKey = "radar_fp:${item.id}"
                            val lastFp = dao.getSetting(fpKey)

                            val diff = ReleaseRadarDiffEngine.computeDiff(
                                item = item,
                                previousRadar = prevRadar,
                                details = details,
                                lastNotifiedFingerprint = lastFp
                            )

                            val synced = repo.syncItemFromProviderSummary(
                                itemId = item.id,
                                summary = details.summary,
                                explicitAiredCount = details.airedCount,
                                remoteDetails = details
                            )
                            // If provider lacks a poster, silently attempt cross-API fallback
                            if ((synced ?: item).posterUrl.isNullOrBlank()) {
                                runCatching { repo.resolveFallbackArtwork(synced ?: item) }
                            }

                            val bounds = SeasonMetadataCodec.resolveBounds(
                                requestedSeason = item.season,
                                storedTotalSeasons = details.totalSeasons ?: details.seasons.count { it.seasonNumber > 0 }.takeIf { it > 0 } ?: item.totalSeasons,
                                storedSeasonCountsJson = if (details.seasons.isNotEmpty()) SeasonMetadataCodec.encode(details.seasons) else item.seasonCountsJson,
                                storedTotalEpisodes = details.summary.totalEpisodes ?: item.totalEpisodes,
                                storedAiringStatus = details.summary.airingStatus.takeIf { it != "unknown" } ?: item.airingStatus,
                                remoteSeasons = details.seasons
                            )
                            val updatedEpCount = details.airedCount
                                ?: details.summary.nextAiringEp?.takeIf { it > 1 }?.minus(1)
                                ?: bounds.wholeSeriesTotalEpisodes
                                ?: details.summary.totalEpisodes
                                ?: item.airedCount
                                ?: item.totalEpisodes
                                ?: 0

                            val willNotify = diff != null && ReleaseRadarDiffEngine.shouldNotify(
                                masterEnabled = masterNotifOn,
                                statusPrefs = statusPrefs,
                                itemStatus = item.status
                            )

                            dao.upsertRadarState(
                                RadarStateEntity(
                                    itemId = item.id,
                                    lastCheckedAt = now,
                                    lastKnownEpisodeCount = updatedEpCount,
                                    lastKnownSeasonCount = bounds.seasonCount,
                                    lastNotifiedAt = if (willNotify) now else prevRadar?.lastNotifiedAt
                                )
                            )

                            if (diff != null) {
                                repo.setSetting(fpKey, diff.fingerprint)
                                if (willNotify) {
                                    pendingAlerts.add(diff)
                                }
                            }
                        }
                        is ProviderResult.Error -> {
                            if (res.code == 429 || res.code >= 500) {
                                transientFailures++
                            }
                            if ((item.posterUrl).isNullOrBlank()) {
                                runCatching { repo.resolveFallbackArtwork(item) }
                            }
                        }
                    }
                    // Gentle rate-limit pacing between provider calls
                    delay(180L)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.w(TAG, "Radar skipped '${item.title}': ${e.message}")
                    transientFailures++
                }
            }

            repo.setSetting(NovaRepository.KEY_RADAR_LAST_RUN_AT, now.toString())

            if (pendingAlerts.isNotEmpty()) {
                NotificationHelper.postRadarEvents(applicationContext, pendingAlerts)
            }

            if (transientFailures > 0 && transientFailures >= queue.size && queue.isNotEmpty()) {
                Result.retry()
            } else {
                Result.success()
            }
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
