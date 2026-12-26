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
import com.example.data.local.MediaItemEntity
import com.example.data.local.NovaDatabase
import com.example.data.local.RadarStateEntity
import com.example.data.remote.ProviderResult
import com.example.domain.NovaTextUtils
import com.example.domain.UpcomingReleasesEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Dedicated Ongoing Series & Anime Next-Episode Tracker.
 * Completely decoupled from the 12-hour Franchise Recheck worker:
 * - Runs every 6 hours on any CONNECTED network.
 * - Checks ONLY actively airing/releasing Vault titles (e.g., Siren, seasonal anime, ongoing K-Dramas).
 * - Guards against DST/timezone drift, delayed broadcasts, duplicate per-episode alerts, and rate limits.
 * - NEVER deletes Vault items or clamps down user-logged progress.
 */
class OngoingEpisodeTrackerWorker(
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
            val statusPrefs = repo.getAllStatusNotifPrefs()
            val mutedItemIds = UpcomingReleasesEngine.parseMutedItemIds(
                dao.getSetting(UpcomingReleasesEngine.KEY_MUTED_RELEASE_IDS)
            )
            val allActive = dao.getAllActiveItems()

            val ongoingCandidates = selectOngoingCandidates(
                items = allActive,
                nowMs = now
            )

            if (ongoingCandidates.isEmpty()) {
                ReleaseDropAlertScheduler.syncUpcomingAlerts(applicationContext, allActive, masterNotifOn, mutedItemIds, now)
                repo.setSetting(NovaRepository.KEY_ONGOING_LAST_RUN_AT, now.toString())
                return Result.success()
            }

            val radarByItemId = ongoingCandidates.mapNotNull { item ->
                dao.getRadarState(item.id)?.let { item.id to it }
            }.toMap()

            // Deduplicate by (source, providerId) and skip recently checked items unless approaching drop or forced
            val groupedByProvider = ongoingCandidates.groupBy {
                "${it.source.trim().lowercase()}:${it.providerId.trim()}"
            }
            val queue = groupedByProvider.entries
                .filter { (_, groupItems) ->
                    if (forceCheckAll) return@filter true
                    val lead = groupItems.first()
                    val lastChecked = groupItems.maxOfOrNull { radarByItemId[it.id]?.lastCheckedAt ?: 0L } ?: 0L
                    val next = lead.nextAiringAt
                    val approaching = next != null && next <= now + 24L * 3_600_000L
                    val staleMs = if (approaching) 90L * 60_000L else 4L * 3_600_000L
                    (now - lastChecked) >= staleMs
                }
                .sortedWith(
                    compareBy<Map.Entry<String, List<MediaItemEntity>>> { (_, groupItems) ->
                        val next = groupItems.mapNotNull { it.nextAiringAt }.minOrNull()
                        when {
                            next != null && next <= now + 12L * 3_600_000L -> 0
                            next != null && next <= now + UpcomingReleasesEngine.SEVEN_DAYS_MS -> 1
                            next != null -> 2
                            else -> 3
                        }
                    }.thenBy { (_, groupItems) ->
                        groupItems.minOfOrNull { radarByItemId[it.id]?.lastCheckedAt ?: 0L } ?: 0L
                    }
                )
                .take(if (forceCheckAll) groupedByProvider.size else MAX_BATCH_PER_RUN)

            val rateLimitedSources = mutableSetOf<String>()
            var transientFailures = 0

            for ((_, groupItems) in queue) {
                val lead = groupItems.first()
                val src = lead.source.trim().lowercase()
                if (src in rateLimitedSources) {
                    // Respect provider cooldown; keep last known good schedule untouched
                    transientFailures++
                    continue
                }
                try {
                    when (val res = repo.fetchScheduleLightCoalesced(src, lead.providerId, lead.mediaType)) {
                        is ProviderResult.Success -> {
                            val sched = res.data
                            for (item in groupItems) {
                                val prevRadar = radarByItemId[item.id]
                                val oldNextAt = item.nextAiringAt
                                val nextAt = sched.nextAiringAtUtcMs ?: oldNextAt
                                val nextEp = sched.nextAiringEp ?: item.nextAiringEp
                                val nextAired = sched.airedCount ?: item.airedCount
                                val nextStatus = sched.airingStatus.takeIf { it != "unknown" } ?: item.airingStatus
                                val nextTotal = sched.totalEpisodes ?: item.totalEpisodes
                                val nextRelDate = sched.releaseDate.ifBlank { item.releaseDate }

                                val changed = nextAt != item.nextAiringAt ||
                                    nextEp != item.nextAiringEp ||
                                    nextAired != item.airedCount ||
                                    nextStatus != item.airingStatus ||
                                    sched.isOngoing != item.isOngoing ||
                                    nextTotal != item.totalEpisodes ||
                                    nextRelDate != item.releaseDate

                                if (changed) {
                                    dao.updateItem(
                                        item.copy(
                                            nextAiringAt = nextAt,
                                            nextAiringEp = nextEp,
                                            airedCount = nextAired,
                                            airingStatus = nextStatus,
                                            isOngoing = sched.isOngoing,
                                            totalEpisodes = nextTotal,
                                            releaseDate = nextRelDate,
                                            providerSyncedAt = now,
                                            updatedAt = now
                                        )
                                    )
                                    if (oldNextAt != null && nextAt != null && kotlin.math.abs(nextAt - oldNextAt) > 10L * 60_000L) {
                                        // Delayed or rescheduled drop — clear stale pending alert so sync re-arms cleanly
                                        ReleaseDropAlertScheduler.cancelForItem(applicationContext, item.id)
                                    }
                                }

                                val updatedEpCount = nextAired
                                    ?: nextEp?.takeIf { it > 1 }?.minus(1)
                                    ?: nextTotal
                                    ?: 0
                                val canNotify = ReleaseRadarDiffEngine.shouldNotify(
                                    masterEnabled = masterNotifOn,
                                    statusPrefs = statusPrefs,
                                    itemStatus = item.status
                                ) && item.id !in mutedItemIds

                                dao.upsertRadarState(
                                    RadarStateEntity(
                                        itemId = item.id,
                                        lastCheckedAt = now,
                                        lastKnownEpisodeCount = updatedEpCount,
                                        lastKnownSeasonCount = prevRadar?.lastKnownSeasonCount ?: (item.totalSeasons ?: 1),
                                        lastNotifiedAt = if (canNotify) prevRadar?.lastNotifiedAt else prevRadar?.lastNotifiedAt
                                    )
                                )
                            }
                        }
                        is ProviderResult.Error -> {
                            if (res.code == 429) {
                                Log.w(TAG, "Provider '$src' returned 429; halting remaining '$src' checks this run")
                                rateLimitedSources.add(src)
                                transientFailures++
                            } else if (res.code >= 500 || res.category == "network") {
                                transientFailures++
                            }
                        }
                    }
                    // Polite spacing so AniList and TMDB never throttle background radar syncs
                    delay(if (src == "anilist") 650L else 300L)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.w(TAG, "Ongoing check skipped '${lead.title}': ${e.message}")
                    transientFailures++
                }
            }

            // Re-sync local drop alerts against the latest DB rows (arms new drops, cancels delayed/muted ones)
            val refreshedItems = dao.getAllActiveItems()
            ReleaseDropAlertScheduler.syncUpcomingAlerts(
                context = applicationContext,
                items = refreshedItems,
                masterEnabled = masterNotifOn,
                mutedItemIds = mutedItemIds,
                nowUtcMs = NovaTextUtils.utcNowMs()
            )
            repo.setSetting(NovaRepository.KEY_ONGOING_LAST_RUN_AT, now.toString())

            if ((rateLimitedSources.isNotEmpty() || transientFailures >= queue.size) && queue.isNotEmpty()) {
                Result.retry()
            } else {
                Result.success()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "OngoingEpisodeTrackerWorker failed: ${e.message}")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "NOVA_ONGOING"
        const val UNIQUE_PERIODIC_NAME = "nova_ongoing_tracker_periodic"
        const val UNIQUE_ONETIME_NAME = "nova_ongoing_tracker_manual"
        const val KEY_FORCE_CHECK = "force_check_ongoing"
        const val INTERVAL_HOURS = 6L
        const val MAX_BATCH_PER_RUN = 12

        /** Pure selector isolating strictly actively airing/releasing tracked titles. */
        fun selectOngoingCandidates(items: List<MediaItemEntity>, nowMs: Long): List<MediaItemEntity> {
            return items.filter { item ->
                if (item.deletedAt != null || item.providerId.isBlank()) return@filter false
                if (item.source.lowercase() !in setOf("anilist", "tmdb")) return@filter false
                if (item.status.equals("dropped", ignoreCase = true)) return@filter false
                val statusLow = item.airingStatus.lowercase()
                item.isOngoing ||
                    statusLow == "airing" ||
                    statusLow == "releasing" ||
                    (item.nextAiringAt != null && item.nextAiringAt >= nowMs - 7L * 86_400_000L)
            }
        }

        /** Stable per-episode dedup key using local calendar day to survive DST shifts cleanly. */
        fun buildEpisodeDedupKey(
            itemId: String,
            episode: Int,
            airDateUtcMs: Long?,
            timeZone: TimeZone = TimeZone.getDefault()
        ): String {
            val dayTag = if (airDateUtcMs != null) {
                val cal = java.util.Calendar.getInstance(timeZone).apply { timeInMillis = airDateUtcMs }
                "%04d-%02d-%02d".format(
                    cal.get(java.util.Calendar.YEAR),
                    cal.get(java.util.Calendar.MONTH) + 1,
                    cal.get(java.util.Calendar.DAY_OF_MONTH)
                )
            } else {
                "na"
            }
            return "ongoing_alert:$itemId:e$episode:$dayTag"
        }

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val jitterMinutes = ReleaseRadarWorker.computeDeviceJitterMinutes(context) % 45L
            val request = PeriodicWorkRequestBuilder<OngoingEpisodeTrackerWorker>(
                repeatInterval = INTERVAL_HOURS,
                repeatIntervalTimeUnit = TimeUnit.HOURS,
                flexTimeInterval = 45L,
                flexTimeIntervalUnit = TimeUnit.MINUTES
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

        fun enqueueCheckNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<OngoingEpisodeTrackerWorker>()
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
