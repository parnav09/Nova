package com.example.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.NovaRepository
import com.example.data.local.NovaDatabase
import com.example.data.local.SettingEntity
import com.example.data.local.VaultWorkView
import com.example.domain.NovaTextUtils
import com.example.domain.UpcomingReleaseEntry
import com.example.domain.UpcomingReleasesEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Play-policy-compliant local drop alert scheduler (no SCHEDULE_EXACT_ALARM permission required):
 * - Uses WorkManager unique OneTimeWorkRequest for reboot-safe delivery across the 7-day window.
 * - Layers AlarmManager.setAndAllowWhileIdle for same-day drops (<= 24h) so alerts fire promptly
 *   even when the app is closed and the device enters Doze.
 * - Deduplicates via persistent `drop_fired:<itemId>:<unit>:<airingAtUtc>` fingerprints.
 * - Automatically cancels and reschedules when a release is delayed, muted, or global alerts are disabled.
 */
object ReleaseDropAlertScheduler {
    private const val TAG = "NOVA_DROP_ALERT"
    private const val PREFS_NAME = "nova_drop_alerts"
    private const val SAME_DAY_ALARM_WINDOW_MS = 24L * 3_600_000L

    private const val EXTRA_ITEM_ID = "extra_drop_item_id"
    private const val EXTRA_FINGERPRINT = "extra_drop_fingerprint"
    private const val EXTRA_RELEASE_AT = "extra_drop_release_at"
    private const val EXTRA_TITLE = "extra_drop_title"
    private const val EXTRA_BODY = "extra_drop_body"

    private fun workName(itemId: String): String = "drop_alert_$itemId"
    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun syncUpcomingAlerts(
        context: Context,
        items: List<VaultWorkView>,
        masterEnabled: Boolean,
        mutedItemIds: Set<String>,
        nowUtcMs: Long = NovaTextUtils.utcNowMs()
    ) {
        val sp = prefs(context)
        if (!masterEnabled) {
            cancelAllPending(context, items.map { it.id })
            return
        }
        val entries = UpcomingReleasesEngine.resolveSevenDayDrops(items, nowUtcMs)
        val activeEligibleIds = mutableSetOf<String>()

        for (entry in entries) {
            val eligible = UpcomingReleasesEngine.shouldScheduleReleaseAlert(
                masterEnabled = masterEnabled,
                mutedItemIds = mutedItemIds,
                itemId = entry.item.id,
                itemStatus = entry.item.status
            )
            if (!eligible) {
                cancelForItem(context, entry.item.id)
                continue
            }
            activeEligibleIds.add(entry.item.id)
            val prevFp = sp.getString(entry.item.id, null)
            if (prevFp != entry.fingerprint) {
                // Cancel old alert if delayed/rescheduled, then schedule fresh one
                cancelForItem(context, entry.item.id)
                scheduleForEntry(context, entry, nowUtcMs)
            }
        }

        // Cancel stale pending alerts for items no longer in the 7-day eligible window
        val previouslyScheduled = sp.all.keys.toList()
        for (oldItemId in previouslyScheduled) {
            if (oldItemId !in activeEligibleIds) {
                cancelForItem(context, oldItemId)
            }
        }
    }

    fun scheduleForEntry(
        context: Context,
        entry: UpcomingReleaseEntry,
        nowUtcMs: Long = NovaTextUtils.utcNowMs()
    ) {
        val delayMs = (entry.releaseAtUtcMs - nowUtcMs).coerceAtLeast(1_500L)
        val title = UpcomingReleasesEngine.formatDropNotificationTitle(entry)
        val body = UpcomingReleasesEngine.formatDropNotificationBody(entry)

        // 1. Reboot-safe WorkManager delivery
        val work = OneTimeWorkRequestBuilder<ReleaseDropAlertWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(
                workDataOf(
                    EXTRA_ITEM_ID to entry.item.id,
                    EXTRA_FINGERPRINT to entry.fingerprint,
                    EXTRA_RELEASE_AT to entry.releaseAtUtcMs,
                    EXTRA_TITLE to title,
                    EXTRA_BODY to body
                )
            )
            .build()

        runCatching {
            WorkManager.getInstance(context).enqueueUniqueWork(
                workName(entry.item.id),
                ExistingWorkPolicy.REPLACE,
                work
            )
        }

        // 2. Doze-aware AlarmManager backup for same-day drops (no restricted exact-alarm permission needed)
        if (delayMs <= SAME_DAY_ALARM_WINDOW_MS) {
            runCatching {
                val alarmMgr = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return@runCatching
                val pi = buildAlarmPendingIntent(
                    context = context,
                    itemId = entry.item.id,
                    fingerprint = entry.fingerprint,
                    releaseAtUtcMs = entry.releaseAtUtcMs,
                    title = title,
                    body = body
                )
                alarmMgr.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    entry.releaseAtUtcMs,
                    pi
                )
            }
        }

        prefs(context).edit().putString(entry.item.id, entry.fingerprint).apply()
    }

    fun cancelForItem(context: Context, itemId: String) {
        runCatching { WorkManager.getInstance(context).cancelUniqueWork(workName(itemId)) }
        runCatching {
            val alarmMgr = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            val intent = Intent(context, ReleaseDropReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context,
                itemId.hashCode(),
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmMgr?.cancel(pi)
                pi.cancel()
            }
        }
        prefs(context).edit().remove(itemId).apply()
    }

    fun cancelAllPending(context: Context, extraItemIds: Collection<String> = emptyList()) {
        val sp = prefs(context)
        val allIds = (sp.all.keys + extraItemIds).distinct()
        allIds.forEach { cancelForItem(context, it) }
        sp.edit().clear().apply()
    }

    private fun buildAlarmPendingIntent(
        context: Context,
        itemId: String,
        fingerprint: String,
        releaseAtUtcMs: Long,
        title: String,
        body: String
    ): PendingIntent {
        val intent = Intent(context, ReleaseDropReceiver::class.java).apply {
            putExtra(EXTRA_ITEM_ID, itemId)
            putExtra(EXTRA_FINGERPRINT, fingerprint)
            putExtra(EXTRA_RELEASE_AT, releaseAtUtcMs)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_BODY, body)
        }
        return PendingIntent.getBroadcast(
            context,
            itemId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Shared atomic firing guard called by both AlarmManager receiver and WorkManager worker.
     * Re-checks live DB state so muted, deleted, globally-disabled, or rescheduled alerts never fire.
     */
    suspend fun fireIfStillValid(
        context: Context,
        itemId: String,
        fingerprint: String,
        scheduledReleaseAtUtcMs: Long,
        title: String,
        body: String
    ) {
        if (itemId.isBlank() || fingerprint.isBlank()) return
        val db = NovaDatabase.getInstance(context)
        val dao = db.novaDao()

        val masterNotifOn = dao.getSetting(NovaRepository.KEY_NOTIF_ON)?.toBooleanStrictOrNull() ?: true
        if (!masterNotifOn) return

        val muted = UpcomingReleasesEngine.parseMutedItemIds(
            dao.getSetting(UpcomingReleasesEngine.KEY_MUTED_RELEASE_IDS)
        )
        val workWithUnits = dao.getWorkWithUnitsById(itemId) ?: return
        val item = VaultWorkView(workWithUnits.work, workWithUnits.units)
        if (item.deletedAt != null) return
        if (!UpcomingReleasesEngine.shouldScheduleReleaseAlert(masterNotifOn, muted, itemId, item.status)) {
            return
        }

        // If a provider recheck delayed/rescheduled this drop after scheduling, skip the stale alert
        val liveNextAt = item.nextAiringAt
        if (liveNextAt != null && kotlin.math.abs(liveNextAt - scheduledReleaseAtUtcMs) > 10L * 60_000L) {
            Log.d(TAG, "Skipped stale drop alert for '${item.title}' (rescheduled)")
            return
        }

        val firedKey = UpcomingReleasesEngine.alertFiredKey(fingerprint)
        if (dao.getSetting(firedKey) == "1") return

        // Persist fired flag BEFORE posting to guarantee at-most-once delivery across Alarm + WorkManager
        dao.upsertSetting(SettingEntity(firedKey, "1"))
        NotificationHelper.postSingleDropAlert(
            context = context,
            itemId = itemId,
            title = title,
            body = body,
            fingerprint = fingerprint
        )
        prefs(context).edit().remove(itemId).apply()
    }

    internal const val KEY_ITEM_ID = EXTRA_ITEM_ID
    internal const val KEY_FINGERPRINT = EXTRA_FINGERPRINT
    internal const val KEY_RELEASE_AT = EXTRA_RELEASE_AT
    internal const val KEY_TITLE = EXTRA_TITLE
    internal const val KEY_BODY = EXTRA_BODY
}

class ReleaseDropAlertWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val itemId = inputData.getString(ReleaseDropAlertScheduler.KEY_ITEM_ID).orEmpty()
        val fingerprint = inputData.getString(ReleaseDropAlertScheduler.KEY_FINGERPRINT).orEmpty()
        val releaseAt = inputData.getLong(ReleaseDropAlertScheduler.KEY_RELEASE_AT, 0L)
        val title = inputData.getString(ReleaseDropAlertScheduler.KEY_TITLE).orEmpty()
        val body = inputData.getString(ReleaseDropAlertScheduler.KEY_BODY).orEmpty()
        return try {
            ReleaseDropAlertScheduler.fireIfStillValid(
                context = applicationContext,
                itemId = itemId,
                fingerprint = fingerprint,
                scheduledReleaseAtUtcMs = releaseAt,
                title = title,
                body = body
            )
            Result.success()
        } catch (t: Throwable) {
            Result.success()
        }
    }
}

class ReleaseDropReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val itemId = intent.getStringExtra(ReleaseDropAlertScheduler.KEY_ITEM_ID).orEmpty()
        val fingerprint = intent.getStringExtra(ReleaseDropAlertScheduler.KEY_FINGERPRINT).orEmpty()
        val releaseAt = intent.getLongExtra(ReleaseDropAlertScheduler.KEY_RELEASE_AT, 0L)
        val title = intent.getStringExtra(ReleaseDropAlertScheduler.KEY_TITLE).orEmpty()
        val body = intent.getStringExtra(ReleaseDropAlertScheduler.KEY_BODY).orEmpty()
        if (itemId.isBlank() || fingerprint.isBlank()) return

        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        val receiverJob = SupervisorJob()
        CoroutineScope(receiverJob + Dispatchers.IO).launch {
            try {
                ReleaseDropAlertScheduler.fireIfStillValid(
                    context = appCtx,
                    itemId = itemId,
                    fingerprint = fingerprint,
                    scheduledReleaseAtUtcMs = releaseAt,
                    title = title,
                    body = body
                )
            } finally {
                pendingResult.finish()
                receiverJob.cancel()
            }
        }
    }
}
