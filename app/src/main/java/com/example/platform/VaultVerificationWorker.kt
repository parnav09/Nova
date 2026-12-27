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
import com.example.domain.UpcomingReleasesEngine
import com.example.domain.VaultVerificationEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Smart Background Vault Verification Worker.
 *
 * - Runs periodically every 12 hours on a connected network with battery-not-low constraint.
 * - Uses small throttled batches with polite per-provider delays + jitter and immediate HTTP 429 halt.
 * - Respects "Review fixes before applying" (default ON):
 *     * ON:  Queues reviewable pending fix cards in System Health + quiet notification deep-link.
 *     * OFF: Auto-applies verified metadata fixes, re-syncs alerts & AI recap bounds, and posts brief info cards.
 * - Persists per-item check timestamps immediately so interrupted/offline runs resume seamlessly.
 */
class VaultVerificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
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
            val mutedItemIds = UpcomingReleasesEngine.parseMutedItemIds(
                dao.getSetting(UpcomingReleasesEngine.KEY_MUTED_RELEASE_IDS)
            )
            val allActive = dao.getAllActiveItems()
            val batchLimit = if (forceCheckAll) MAX_MANUAL_BATCH else MAX_BATCH_PER_RUN
            val queue = VaultVerificationEngine.pickVerificationBatch(
                items = allActive,
                nowMs = now,
                maxBatch = batchLimit,
                force = forceCheckAll
            )

            if (queue.isEmpty()) {
                repo.setSetting(NovaRepository.KEY_VERIFICATION_LAST_RUN_AT, now.toString())
                return Result.success()
            }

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
                            val eval = VaultVerificationEngine.evaluateFix(
                                item = item,
                                sched = res.data,
                                nowMs = now,
                                autoApplied = !reviewBeforeApply
                            )
                            val proposal = eval.proposal
                            if (proposal != null) {
                                if (reviewBeforeApply) {
                                    // Record check timestamp immediately without mutating user metadata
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
                                val prevRadar = dao.getRadarState(item.id)
                                val epCount = res.data.airedCount
                                    ?: res.data.nextAiringEp?.takeIf { it > 1 }?.minus(1)
                                    ?: res.data.totalEpisodes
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
                        }
                        is ProviderResult.Error -> {
                            if (res.code == 429) {
                                Log.w(TAG, "Provider '$src' returned 429; halting remaining '$src' verification calls")
                                rateLimitedSources.add(src)
                                transientFailures++
                            } else if (res.code >= 500 || res.category == "network") {
                                transientFailures++
                            } else {
                                // Non-transient lookup error (e.g. 404/removed): still stamp check time to avoid hot loops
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
                    Log.w(TAG, "Vault verification skipped item ${item.id}: ${t.message}")
                    transientFailures++
                }

                // Polite spacing + jitter between provider requests
                val baseDelay = if (src == "anilist") 700L else 350L
                delay(baseDelay + Random.nextLong(80L, 260L))
            }

            if (autoAppliedFixes > 0) {
                val refreshedItems = dao.getAllActiveItems()
                ReleaseDropAlertScheduler.syncUpcomingAlerts(
                    applicationContext,
                    refreshedItems,
                    masterNotifOn,
                    mutedItemIds,
                    now
                )
            }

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

            if (rateLimitedSources.isNotEmpty() || (transientFailures > 0 && newlyQueuedFixes == 0 && autoAppliedFixes == 0)) {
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
        private const val UNIQUE_PERIODIC = "nova_vault_verification_periodic"
        private const val UNIQUE_NOW = "nova_vault_verification_now"
        private const val KEY_FORCE_VERIFY = "force_verify_all"
        private const val MAX_BATCH_PER_RUN = 10
        private const val MAX_MANUAL_BATCH = 25

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val jitterMinutes = ReleaseRadarWorker.computeDeviceJitterMinutes(context)
            val request = PeriodicWorkRequestBuilder<VaultVerificationWorker>(12, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInitialDelay(jitterMinutes, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC,
                    ExistingPeriodicWorkPolicy.KEEP,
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
