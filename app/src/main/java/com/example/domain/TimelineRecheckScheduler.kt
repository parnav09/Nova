package com.example.domain

import org.json.JSONObject
import kotlin.math.abs

/**
 * Per-Timeline low-load background recheck record stored in Room `settings` under
 * `"timeline_recheck:<franchiseKey>"` (zero schema migration required).
 */
data class TimelineRecheckRecord(
    val franchiseKey: String,
    val lastCheckedAtMs: Long,
    val lastKnownStatus: String, // "watching" or "completed"
    val lastNodeSignature: String = "",
    val lastNotifiedFingerprint: String = "",
    val nextDueAtMs: Long = 0L
) {
    fun toJson(): String = JSONObject().apply {
        put("key", franchiseKey)
        put("checkedAt", lastCheckedAtMs)
        put("status", lastKnownStatus)
        put("nodeSig", lastNodeSignature)
        put("notifiedFp", lastNotifiedFingerprint)
        put("nextDue", nextDueAtMs)
    }.toString()

    companion object {
        fun fromJson(raw: String?): TimelineRecheckRecord? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val key = obj.optString("key").trim()
                if (key.isEmpty()) return null
                TimelineRecheckRecord(
                    franchiseKey = key,
                    lastCheckedAtMs = obj.optLong("checkedAt", 0L),
                    lastKnownStatus = obj.optString("status", "watching"),
                    lastNodeSignature = obj.optString("nodeSig", ""),
                    lastNotifiedFingerprint = obj.optString("notifiedFp", ""),
                    nextDueAtMs = obj.optLong("nextDue", 0L)
                )
            }.getOrNull()
        }
    }
}

/**
 * Pure scheduler for saved Timeline auto-rechecks:
 * - Active (`Watching`) Timelines: every 2 days (±2h jitter)
 * - Finished (`Completed`) Timelines: every 5 days (±4h jitter)
 *
 * Also computes deduplicated alerts when a Timeline gains new seasons/movies,
 * receives a confirmed upcoming release date, or transitions from `Completed` back to `Watching`.
 */
object TimelineRecheckScheduler {
    const val SETTINGS_PREFIX = "timeline_recheck:"
    const val ACTIVE_INTERVAL_MS: Long = 2L * 24L * 3_600_000L
    const val COMPLETED_INTERVAL_MS: Long = 5L * 24L * 3_600_000L
    const val ACTIVE_JITTER_MAX_MS: Long = 2L * 3_600_000L
    const val COMPLETED_JITTER_MAX_MS: Long = 4L * 3_600_000L

    fun settingsKeyFor(franchiseKey: String): String =
        "$SETTINGS_PREFIX${franchiseKey.trim().lowercase()}"

    fun intervalFor(isCompletedTimeline: Boolean): Long =
        if (isCompletedTimeline) COMPLETED_INTERVAL_MS else ACTIVE_INTERVAL_MS

    /**
     * Computes next due timestamp with deterministic ±jitter derived from `jitterSeed`
     * so devices never hammer the Cloudflare Worker simultaneously.
     */
    fun computeNextDueAtMs(
        isCompletedTimeline: Boolean,
        nowMs: Long,
        jitterSeed: String
    ): Long {
        val baseInterval = intervalFor(isCompletedTimeline)
        val maxJitter = if (isCompletedTimeline) COMPLETED_JITTER_MAX_MS else ACTIVE_JITTER_MAX_MS
        val bucket = (abs(jitterSeed.hashCode().toLong()) % (maxJitter * 2L + 1L)) - maxJitter
        return nowMs + baseInterval + bucket
    }

    /** True if the saved Timeline has never been checked or has crossed its 2d/5d threshold. */
    fun isDueForRecheck(
        record: TimelineRecheckRecord?,
        isCompletedTimeline: Boolean,
        nowMs: Long,
        forceCheck: Boolean = false
    ): Boolean {
        if (forceCheck || record == null) return true
        val targetNextDue = if (record.nextDueAtMs > 0L) {
            record.nextDueAtMs
        } else {
            record.lastCheckedAtMs + intervalFor(isCompletedTimeline)
        }
        return nowMs >= targetNextDue
    }

    /** Builds a stable signature covering every node ID, upcoming state, and release date in a Timeline. */
    fun computeNodeSignature(nodes: List<StoryTimelineNode>): String {
        if (nodes.isEmpty()) return ""
        return nodes
            .sortedBy { "${it.canonicalKey}:${it.episodeStart ?: 0}" }
            .joinToString("|") { "${it.canonicalKey}:${if (it.isUpcoming) "U" else "R"}:${it.releaseDate}" }
            .hashCode()
            .toUInt()
            .toString(16)
    }

    /**
     * Evaluates whether a Timeline changed meaningfully since its last check and returns a
     * deduplicated notification payload (`TimelineAppendPlan`) if the user should be notified.
     */
    fun evaluateTimelineChangeAlert(
        hub: EnrichedTimelineHub,
        previous: TimelineRecheckRecord?,
        nowMs: Long,
        deviceJitterSeed: String = ""
    ): Pair<TimelineRecheckRecord, TimelineAppendPlan?> {
        val newStatus = if (hub.isCompletedTimeline) "completed" else "watching"
        val newSig = computeNodeSignature(hub.timeline.nodes)
        val combinedSeed = if (deviceJitterSeed.isBlank()) hub.franchiseKey else "$deviceJitterSeed:${hub.franchiseKey}"
        val nextDue = computeNextDueAtMs(hub.isCompletedTimeline, nowMs, combinedSeed)

        if (previous == null || previous.lastNodeSignature.isBlank()) {
            val initial = TimelineRecheckRecord(
                franchiseKey = hub.franchiseKey,
                lastCheckedAtMs = nowMs,
                lastKnownStatus = newStatus,
                lastNodeSignature = newSig,
                lastNotifiedFingerprint = "",
                nextDueAtMs = nextDue
            )
            return initial to null
        }

        val sigChanged = newSig != previous.lastNodeSignature
        // Only treat Completed -> Watching as a release reopen when timeline nodes/dates actually changed.
        // Manual episode unchecks must NEVER fire a fake "new release reopened your Timeline" alert.
        val reopenedFromCompleted = sigChanged && previous.lastKnownStatus == "completed" && !hub.isCompletedTimeline
        val fp = "${hub.franchiseKey}:$newStatus:$newSig"
        val alreadyNotified = fp == previous.lastNotifiedFingerprint

        val alert: TimelineAppendPlan? = if (sigChanged && !alreadyNotified) {
            val upcomingNode = hub.timeline.nodes.lastOrNull { it.isUpcoming }
            val (title, body) = when {
                reopenedFromCompleted -> {
                    val newestReleased = hub.timeline.nodes.lastOrNull { !it.isUpcoming && !it.segmentCompleted }?.title
                    "${hub.franchiseName} moved back to Watching" to (
                        if (!newestReleased.isNullOrBlank()) "$newestReleased is now ready in your ${hub.franchiseName} Timeline."
                        else "A new release reopened your ${hub.franchiseName} Timeline."
                    )
                }
                upcomingNode != null -> {
                    val dateLabel = MediaTerminology.formatShortDate(upcomingNode.releaseDate)
                    "${hub.franchiseName} Timeline Updated" to buildString {
                        append(upcomingNode.title)
                        if (!dateLabel.isNullOrBlank()) append(" scheduled for $dateLabel")
                        else append(" was updated in your Timeline")
                        append(".")
                    }
                }
                else -> {
                    "${hub.franchiseName} Timeline Updated" to "New entries or release dates were synced for ${hub.franchiseName}."
                }
            }
            TimelineAppendPlan(
                blueprintKey = hub.franchiseKey,
                franchiseName = hub.franchiseName,
                newNodes = emptyList(),
                notificationTitle = title,
                notificationBody = body
            )
        } else {
            null
        }

        val updated = TimelineRecheckRecord(
            franchiseKey = hub.franchiseKey,
            lastCheckedAtMs = nowMs,
            lastKnownStatus = newStatus,
            lastNodeSignature = newSig,
            lastNotifiedFingerprint = if (alert != null) fp else previous.lastNotifiedFingerprint,
            nextDueAtMs = nextDue
        )
        return updated to alert
    }
}
