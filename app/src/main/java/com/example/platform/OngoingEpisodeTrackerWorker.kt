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
import com.example.domain.SeasonMetadataCodec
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
            val masterNotifOn = dao.getSetting(NovaRepository.KEY_NOTIF_ON)?.toBooleanStrictOrNull() ?: false
            val statusPrefs = repo.getAllStatusNotifPrefs()

            val ongoingCandidates = selectOngoingCandidates(
                items = dao.getAllActiveItems(),
                nowMs = now
            )

            if (ongoingCandidates.isEmpty()) {
                repo.setSetting(NovaRepository.KEY_ONGOING_LAST_RUN_AT, now.toString())
                return Result.success()
            }

            val radarByItemId = ongoingCandidates.mapNotNull { item ->
                dao.getRadarState(item.id)?.let { item.id to it }
            }.toMap()

            // Prioritize titles airing soonest or overdue/delayed, capped to stay gentle on providers
            val queue = ongoingCandidates
                .sortedWith(
                    compareBy<MediaItemEntity> { item ->
                        val next = item.nextAiringAt
                        when {
                            next != null && next <= now + 12L * 3_600_000L -> 0
                            next != null -> 1
                            else -> 2
                        }
                    }.thenBy { radarByItemId[it.id]?.lastCheckedAt ?: 0L }
                )
                .take(if (forceCheckAll) ongoingCandidates.size else MAX_BATCH_PER_RUN)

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

                            val syncOutcome = repo.syncItemFromProviderSummaryWithOutcome(
                                itemId = item.id,
                                summary = details.summary,
                                explicitAiredCount = details.airedCount,
                                remoteDetails = details
                            )
                            if (syncOutcome.quarantined) {
                                Log.w(TAG, "Skipped radar advance/alert for '${item.title}' — provider match quarantined")
                                continue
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

                            val dedupEpKey = buildEpisodeDedupKey(
                                itemId = item.id,
                                episode = details.summary.nextAiringEp ?: updatedEpCount,
                                airDateUtcMs = details.summary.nextAiringAtUtcMs ?: item.nextAiringAt
                            )
                            val alreadyAlertedThisEp = dao.getSetting(dedupEpKey) == "1"

                            val willNotify = diff != null &&
                                !alreadyAlertedThisEp &&
                                ReleaseRadarDiffEngine.shouldNotify(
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

                            if (willNotify) {
                                repo.setSetting(fpKey, diff.fingerprint)
                                repo.setSetting(dedupEpKey, "1")
                                pendingAlerts.add(diff)
                            }
                        }
                        is ProviderResult.Error -> {
                            if (res.code == 429 || res.code >= 500) {
                                transientFailures++
                            }
                        }
                    }
                    // Gentle pacing so ongoing checks never collide with upstream limits
                    delay(if (item.source.equals("anilist", ignoreCase = true)) 450L else 220L)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.w(TAG, "Ongoing check skipped '${item.title}': ${e.message}")
                    transientFailures++
                }
            }

            repo.setSetting(NovaRepository.KEY_ONGOING_LAST_RUN_AT, now.toString())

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
