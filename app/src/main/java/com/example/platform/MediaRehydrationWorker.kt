package com.example.platform

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.media.MediaRehydrationCoordinator

/**
 * Throttled, resumable WorkManager runner for post-restore / missing artwork rehydration.
 * Shares [MediaRehydrationCoordinator]'s Mutex and emits only ONE grouped System Health Inbox card.
 */
class MediaRehydrationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            MediaRehydrationCoordinator.processQueueBatch(applicationContext, maxBatch = 25)
            val s = MediaRehydrationCoordinator.summary.value
            if (s.queued > 0 && !s.isPaused) {
                val deferMs = if (com.example.ai.RecapQueueCoordinator.isActivePrimaryRequestInFlight) 10_000L else 0L
                enqueue(applicationContext, replace = true, initialDelayMs = deferMs)
            }
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "nova_media_rehydration_worker"

        fun enqueue(context: Context, replace: Boolean = false, initialDelayMs: Long = 0L) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<MediaRehydrationWorker>()
                .setConstraints(constraints)
                .setInitialDelay(initialDelayMs.coerceAtLeast(0L), java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                req
            )
        }
    }
}
