package com.example.domain

import com.example.data.local.MediaItemEntity
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class ReleaseBucket(val label: String) {
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    THIS_WEEK("This Week")
}

data class UpcomingReleaseEntry(
    val item: MediaItemEntity,
    val releaseAtUtcMs: Long,
    val unitLabel: String,
    val mediaBadge: String,
    val bucket: ReleaseBucket,
    val countdownLabel: String,
    val exactTimeLabel: String,
    val fingerprint: String
)

data class UpcomingReleaseGroup(
    val bucket: ReleaseBucket,
    val entries: List<UpcomingReleaseEntry>
)

/**
 * Pure, timezone-safe 7-day Upcoming Releases Radar engine.
 * - Filters strictly to active vault items (Watching, Reading, Watchlist) dropping in 0–168 hours.
 * - Converts UTC airing timestamps into the user's local timezone for DST-safe grouping.
 * - Produces unique fingerprints (`itemId:unit:airingAtUtc`) to guarantee 1-time notifications
 *   and automatic invalidation when a release is delayed or rescheduled.
 */
object UpcomingReleasesEngine {
    const val SEVEN_DAYS_MS: Long = 7L * 24L * 60L * 60_000L
    const val KEY_MUTED_RELEASE_IDS = "radar_muted_item_ids_json"
    private const val ALERT_FIRED_PREFIX = "drop_fired:"
    private const val ALERT_SCHEDULED_PREFIX = "drop_sched:"

    private val ELIGIBLE_STATUSES = setOf("watching", "reading", "watchlist")
    private val PART_TITLE_REGEX = Regex("(?i)\\bpart\\s*(\\d{1,2})\\b")

    fun alertFiredKey(fingerprint: String): String = "$ALERT_FIRED_PREFIX$fingerprint"
    fun alertScheduledKey(itemId: String): String = "$ALERT_SCHEDULED_PREFIX$itemId"

    fun resolveSevenDayDrops(
        items: List<MediaItemEntity>,
        nowUtcMs: Long = NovaTextUtils.utcNowMs(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<UpcomingReleaseEntry> {
        val windowEndMs = nowUtcMs + SEVEN_DAYS_MS
        return items.mapNotNull { item ->
            if (item.deletedAt != null) return@mapNotNull null
            if (item.status.lowercase(Locale.ROOT) !in ELIGIBLE_STATUSES) return@mapNotNull null

            val releaseAtMs = resolveReleaseTimestampUtc(item, nowUtcMs, timeZone)
                ?: return@mapNotNull null
            if (releaseAtMs <= nowUtcMs || releaseAtMs > windowEndMs) return@mapNotNull null

            val unitLabel = formatNextUnitLabel(item)
            val unitKey = unitLabel.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "")
            val dayDelta = NovaTextUtils.localCalendarDayDelta(nowUtcMs, releaseAtMs, timeZone)
            val bucket = when {
                dayDelta <= 0 -> ReleaseBucket.TODAY
                dayDelta == 1 -> ReleaseBucket.TOMORROW
                else -> ReleaseBucket.THIS_WEEK
            }
            val countdownLabel = formatDropCountdown(releaseAtMs, nowUtcMs, bucket, timeZone)
            val exactTimeLabel = formatLocalDropTime(releaseAtMs, bucket, timeZone)

            UpcomingReleaseEntry(
                item = item,
                releaseAtUtcMs = releaseAtMs,
                unitLabel = unitLabel,
                mediaBadge = formatMediaBadge(item),
                bucket = bucket,
                countdownLabel = countdownLabel,
                exactTimeLabel = exactTimeLabel,
                fingerprint = buildFingerprint(item.id, unitKey, releaseAtMs)
            )
        }.sortedBy { it.releaseAtUtcMs }
    }

    fun groupChronologically(entries: List<UpcomingReleaseEntry>): List<UpcomingReleaseGroup> {
        if (entries.isEmpty()) return emptyList()
        return ReleaseBucket.entries.mapNotNull { bucket ->
            val groupItems = entries.filter { it.bucket == bucket }
            if (groupItems.isEmpty()) null else UpcomingReleaseGroup(bucket, groupItems)
        }
    }

    fun buildFingerprint(itemId: String, unitKey: String, airingAtUtcMs: Long): String =
        "${itemId.trim()}:${unitKey.ifBlank { "drop" }}:$airingAtUtcMs"

    fun formatDropNotificationTitle(entry: UpcomingReleaseEntry): String =
        "${entry.item.title} • ${entry.unitLabel}"

    fun formatDropNotificationBody(entry: UpcomingReleaseEntry): String = when {
        entry.item.isMovie -> "${entry.item.title} is out now — tap to open."
        entry.item.mediaType.equals("manga", ignoreCase = true) -> "${entry.unitLabel} is out now — tap to read."
        else -> "${entry.unitLabel} is out now — tap to track."
    }

    fun shouldScheduleReleaseAlert(
        masterEnabled: Boolean,
        mutedItemIds: Set<String>,
        itemId: String,
        itemStatus: String
    ): Boolean {
        if (!masterEnabled) return false
        if (itemId in mutedItemIds) return false
        return itemStatus.lowercase(Locale.ROOT) in ELIGIBLE_STATUSES
    }

    fun parseMutedItemIds(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return runCatching {
            val arr = JSONArray(raw)
            buildSet {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.getOrDefault(emptySet())
    }

    fun encodeMutedItemIds(ids: Set<String>): String {
        val arr = JSONArray()
        ids.filter { it.isNotBlank() }.sorted().forEach { arr.put(it) }
        return arr.toString()
    }

    fun formatMediaBadge(item: MediaItemEntity): String {
        val mt = item.mediaType.lowercase(Locale.ROOT)
        val sub = item.subtype.lowercase(Locale.ROOT)
        val country = item.originCountry.uppercase(Locale.ROOT)
        return when {
            mt == "movie" -> "Movie"
            mt == "manga" -> "Manga"
            sub.contains("kdrama") || (mt == "series" && country.contains("KR")) -> "K-Drama"
            mt == "anime" -> "Anime"
            else -> "Series"
        }
    }

    fun formatNextUnitLabel(item: MediaItemEntity): String {
        val mt = item.mediaType.lowercase(Locale.ROOT)
        if (item.isMovie || mt == "movie") return "Movie"
        if (mt == "manga") {
            val nextCh = item.nextAiringEp?.takeIf { it > 0 } ?: (item.chapter + 1).coerceAtLeast(1)
            return "Ch $nextCh"
        }
        val partMatch = PART_TITLE_REGEX.find(item.title)
        val nextEp = item.nextAiringEp?.takeIf { it > 0 }
        return when {
            nextEp != null -> "Ep $nextEp"
            partMatch != null && item.airedCount == null && item.episode == 0 ->
                "Part ${partMatch.groupValues[1]}"
            else -> "Ep ${(item.airedCount ?: item.episode) + 1}"
        }
    }

    private fun resolveReleaseTimestampUtc(
        item: MediaItemEntity,
        nowUtcMs: Long,
        timeZone: TimeZone
    ): Long? {
        item.nextAiringAt?.takeIf { it > 0L }?.let { return it }
        // Only fall back to exact YYYY-MM-DD release dates for upcoming movies/unaired premieres
        val cleanDate = item.releaseDate.trim()
        if (!cleanDate.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) return null
        val isMovieOrUnreleased = item.isMovie ||
            item.airingStatus.equals("upcoming", ignoreCase = true) ||
            MediaTerminology.isFutureReleaseDate(cleanDate, MediaTerminology.todayIsoDate(nowUtcMs))
        if (!isMovieOrUnreleased) return null
        return runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                this.timeZone = timeZone
                isLenient = false
            }
            val parsed = fmt.parse(cleanDate)?.time ?: return null
            // Schedule daytime premiere fallback at 09:00 local time rather than midnight
            val candidate = parsed + 9L * 3_600_000L
            candidate.takeIf { it > nowUtcMs }
        }.getOrNull()
    }

    fun formatDropCountdown(
        targetUtcMs: Long,
        nowUtcMs: Long,
        bucket: ReleaseBucket,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val diffMs = (targetUtcMs - nowUtcMs).coerceAtLeast(0L)
        val totalMins = diffMs / 60_000L
        val hours = totalMins / 60L
        val mins = totalMins % 60L
        val days = hours / 24L
        val remHours = hours % 24L
        return when (bucket) {
            ReleaseBucket.TODAY -> when {
                hours < 1L -> "Drops in ${totalMins.coerceAtLeast(1L)}m"
                else -> "Drops in ${hours}h ${mins}m"
            }
            ReleaseBucket.TOMORROW -> formatLocalTimeOnly(targetUtcMs, timeZone)
            ReleaseBucket.THIS_WEEK -> if (days >= 1L) "In ${days}d ${remHours}h" else "In ${hours}h ${mins}m"
        }
    }

    fun formatLocalDropTime(
        targetUtcMs: Long,
        bucket: ReleaseBucket,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val timeStr = formatLocalTimeOnly(targetUtcMs, timeZone)
        return when (bucket) {
            ReleaseBucket.TODAY -> "Today · $timeStr"
            ReleaseBucket.TOMORROW -> {
                val dayFmt = SimpleDateFormat("EEE", Locale.US).apply { this.timeZone = timeZone }
                "${dayFmt.format(Date(targetUtcMs))} · $timeStr"
            }
            ReleaseBucket.THIS_WEEK -> {
                val dateFmt = SimpleDateFormat("EEE, MMM d", Locale.US).apply { this.timeZone = timeZone }
                "${dateFmt.format(Date(targetUtcMs))} · $timeStr"
            }
        }
    }

    private fun formatLocalTimeOnly(targetUtcMs: Long, timeZone: TimeZone): String {
        val fmt = SimpleDateFormat("h:mm a", Locale.US).apply { this.timeZone = timeZone }
        return fmt.format(Date(targetUtcMs))
    }
}
