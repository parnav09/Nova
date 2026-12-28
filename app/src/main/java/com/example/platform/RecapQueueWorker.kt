package com.example.platform

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.ai.RecapQueueCoordinator
import com.example.data.NovaRepository
import com.example.data.local.NovaDatabase
import com.example.data.remote.GeminiByokKeyStore
import java.util.concurrent.TimeUnit

/**
 * Single unique WorkManager worker draining `recap_job_queue` sequentially.
 * - Unique work name: `nova_recap_queue_drain`
 * - Policy: `KEEP` for automatic background triggers (zero duplicate workers),
 *   `REPLACE` only for explicit user `Continue` / `Continue All` / API-key-updated / manual rebuild.
 * - Constraint: `NetworkType.CONNECTED` so offline jobs auto-resume seamlessly on reconnect.
 */
class RecapQueueWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        GeminiByokKeyStore.init(applicationContext)
        val db = NovaDatabase.getInstance(applicationContext)
        val repo = NovaRepository(db, db.novaDao())
        val nextDelayMs = RecapQueueCoordinator.drainQueue(repo, appContext = applicationContext)
        if (nextDelayMs != null && nextDelayMs > 0L) {
            scheduleFollowUp(
                context = applicationContext,
                initialDelayMs = nextDelayMs
            )
        }
        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "nova_recap_queue_drain"

        fun scheduleDrain(
            context: Context,
            replaceExisting: Boolean = false,
            initialDelayMs: Long = 0L
        ) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<RecapQueueWorker>()
                .setConstraints(constraints)
                .setInitialDelay(initialDelayMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                req
            )
        }

        private fun scheduleFollowUp(
            context: Context,
            initialDelayMs: Long
        ) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<RecapQueueWorker>()
                .setConstraints(constraints)
                .setInitialDelay(initialDelayMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                req
            )
        }
    }
}
