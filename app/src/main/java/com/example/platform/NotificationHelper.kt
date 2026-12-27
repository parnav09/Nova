package com.example.platform

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object NotificationHelper {
    const val CHANNEL_ID = "nova_release_radar"
    const val CHANNEL_NAME = "New Seasons & Releases"
    const val CHANNEL_ID_HEALTH = "nova_system_health"
    const val CHANNEL_NAME_HEALTH = "Vault Health & Metadata"
    const val GROUP_KEY = "com.aistudio.animetrackernova.RADAR_GROUP"
    const val EXTRA_OPEN_ITEM_ID = "extra_open_item_id"
    const val EXTRA_OPEN_TIMELINE_KEY = "extra_open_timeline_key"
    const val EXTRA_OPEN_HEALTH_INBOX = "extra_open_health_inbox"
    private const val SUMMARY_NOTIFICATION_ID = 9001
    private const val HEALTH_NOTIFICATION_ID = 9042

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Alerts for newly announced seasons, episodes, and sequels across your Vault."
                }
                manager.createNotificationChannel(channel)
            }
            if (manager.getNotificationChannel(CHANNEL_ID_HEALTH) == null) {
                val healthChannel = NotificationChannel(
                    CHANNEL_ID_HEALTH,
                    CHANNEL_NAME_HEALTH,
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Quiet updates when Vault metadata fixes are ready for review in System Health."
                }
                manager.createNotificationChannel(healthChannel)
            }
        }
    }

    fun canPost(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun postRadarEvents(context: Context, events: List<RadarDiffEvent>) {
        if (events.isEmpty() || !canPost(context)) return
        ensureChannel(context)
        val nm = NotificationManagerCompat.from(context)

        for (event in events.take(5)) {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_ITEM_ID, event.itemId)
            }
            val pi = PendingIntent.getActivity(
                context,
                event.itemId.hashCode(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_nova)
                .setContentTitle(event.headline)
                .setContentText(event.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(event.body))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setGroup(GROUP_KEY)
                .setContentIntent(pi)
                .build()

            runCatching { nm.notify(event.fingerprint.hashCode(), notification) }
        }

        if (events.size > 1) {
            val summaryIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val summaryPi = PendingIntent.getActivity(
                context,
                SUMMARY_NOTIFICATION_ID,
                summaryIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val summary = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_nova)
                .setContentTitle("${events.size} new season & episode updates")
                .setContentText(events.take(3).joinToString(" · ") { it.title })
                .setGroup(GROUP_KEY)
                .setGroupSummary(true)
                .setAutoCancel(true)
                .setContentIntent(summaryPi)
                .build()
            runCatching { nm.notify(SUMMARY_NOTIFICATION_ID, summary) }
        }
    }

    /**
     * Posts a clear franchise-named alert when new phases, sagas, movies, or arcs are
     * silently added to a user's saved Timeline. Tapping opens that Timeline auto-expanded.
     */
    fun postTimelineUpdateAlert(context: Context, plan: com.example.domain.TimelineAppendPlan) {
        if (!canPost(context)) return
        ensureChannel(context)
        val nm = NotificationManagerCompat.from(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TIMELINE_KEY, plan.blueprintKey)
        }
        val pi = PendingIntent.getActivity(
            context,
            ("timeline_${plan.blueprintKey}").hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setContentTitle(plan.notificationTitle)
            .setContentText(plan.notificationBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(plan.notificationBody))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setGroup(GROUP_KEY)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(("timeline_${plan.blueprintKey}_${plan.newNodes.size}").hashCode(), notification) }
    }

    /**
     * Posts an exact-time drop alert for a single vault release.
     * Tapping opens that item's DetailsScreen directly via EXTRA_OPEN_ITEM_ID.
     */
    fun postSingleDropAlert(
        context: Context,
        itemId: String,
        title: String,
        body: String,
        fingerprint: String
    ) {
        if (itemId.isBlank() || !canPost(context)) return
        ensureChannel(context)
        val nm = NotificationManagerCompat.from(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_ITEM_ID, itemId)
        }
        val pi = PendingIntent.getActivity(
            context,
            ("drop_$itemId").hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setGroup(GROUP_KEY)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(("drop_$fingerprint").hashCode(), notification) }
    }

    /**
     * Posts a quiet, low-priority notification when background vault verification queues
     * metadata fixes for manual review. Tapping deep-links directly to SystemHealthScreen.
     */
    fun postSystemHealthPendingAlert(
        context: Context,
        title: String,
        body: String,
        pendingCount: Int
    ) {
        if (pendingCount <= 0 || !canPost(context)) return
        ensureChannel(context)
        val nm = NotificationManagerCompat.from(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_HEALTH_INBOX, true)
        }
        val pi = PendingIntent.getActivity(
            context,
            HEALTH_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID_HEALTH)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(HEALTH_NOTIFICATION_ID, notification) }
    }
}
