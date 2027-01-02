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
    val nextDueAtMs: Long = 0L,
    val castSignature: String = ""
) {
    fun toJson(): String = JSONObject().apply {
        put("key", franchiseKey)
        put("checkedAt", lastCheckedAtMs)
        put("status", lastKnownStatus)
        put("nodeSig", lastNodeSignature)
        put("notifiedFp", lastNotifiedFingerprint)
        put("nextDue", nextDueAtMs)
        if (castSignature.isNotBlank()) put("castSig", castSignature)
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
                    nextDueAtMs = obj.optLong("nextDue", 0L),
                    castSignature = obj.optString("castSig", "")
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
    const val KEY_NOTIFIED_IDS = "timeline_recheck_notified_ids"
    private const val MAX_NOTIFIED_IDS = 250
    const val ACTIVE_INTERVAL_MS: Long = 2L * 24L * 3_600_000L
    const val COMPLETED_INTERVAL_MS: Long = 5L * 24L * 3_600_000L
    const val ACTIVE_JITTER_MAX_MS: Long = 2L * 3_600_000L
    const val COMPLETED_JITTER_MAX_MS: Long = 4L * 3_600_000L

    private val NON_MAIN_EXTRA_BADGES = setOf(
        "OVA", "OAD", "ONA", "SPECIAL", "RECAP", "FILLER", "SHORT", "MUSIC", "BTS", "MAKING-OF", "PROMO", "ONE-SHOT", "SIDE STORY", "SPIN-OFF"
    )
    private val NON_MAIN_FORMATS = setOf("OVA", "OAD", "ONA", "SPECIAL", "RECAP", "TV_SHORT", "MUSIC", "ONE_SHOT")
    private val NON_MAIN_TITLE_REGEX = Regex(
        "(?i)\\b(ova|oad|ona|recap|summary|digest|behind[- ]the[- ]scenes|making[- ]of|music video|short film|webisode|interview|talk show|variety)\\b"
    )

    fun settingsKeyFor(franchiseKey: String): String =
        "$SETTINGS_PREFIX${franchiseKey.trim().lowercase()}"

    fun parseNotifiedIds(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun encodeNotifiedIds(ids: Set<String>): String =
        ids.toList().takeLast(MAX_NOTIFIED_IDS).joinToString("\n")

    /**
     * Returns true ONLY for genuinely main-lineup entries (Main Series / Seasons / Dramas /
     * Main Feature Films / Main Manga-Manhwa). Excludes OVAs, ONAs, Specials, Fillers, Recaps,
     * Shorts, Music, BTS, and other non-main extras so background alerts never spam.
     */
    fun isMainLineupNode(node: StoryTimelineNode): Boolean {
        if (node.canonClass == StoryCanonClass.FILLER) return false
        val fmt = node.formatBadge.trim().uppercase()
        if (fmt in NON_MAIN_FORMATS || fmt in NON_MAIN_EXTRA_BADGES) return false
        val cat = node.contentCategory
        if (!node.contentCategory.isMainLineup) return false
        if (node.extraBadgeLabel?.trim()?.uppercase() in NON_MAIN_EXTRA_BADGES) return false
        if (NON_MAIN_TITLE_REGEX.containsMatchIn(node.title)) return false
        return true
    }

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

    /**
     * Picks up to [maxBatch] stalest due franchise hubs for this background run so traffic stays
     * smooth and burst-free across concurrent users (default 2 hubs per periodic run).
     */
    fun pickStaggeredBatch(
        hubs: List<EnrichedTimelineHub>,
        recordsByKey: Map<String, TimelineRecheckRecord>,
        nowMs: Long,
        maxBatch: Int = 2,
        forceCheck: Boolean = false
    ): List<EnrichedTimelineHub> {
        if (hubs.isEmpty() || maxBatch <= 0) return emptyList()
        return hubs
            .filter { hub ->
                isDueForRecheck(
                    record = recordsByKey[hub.franchiseKey],
                    isCompletedTimeline = hub.isCompletedTimeline,
                    nowMs = nowMs,
                    forceCheck = forceCheck
                )
            }
            .sortedWith(
                compareBy<EnrichedTimelineHub>(
                    { recordsByKey[it.franchiseKey]?.lastCheckedAtMs ?: 0L },
                    { if (it.isCompletedTimeline) 1 else 0 },
                    { it.franchiseKey }
                )
            )
            .take(maxBatch)
    }

    /** Builds a stable signature covering every main-lineup, non-trashed node ID, upcoming state, and release date. */
    fun computeNodeSignature(
        nodes: List<StoryTimelineNode>,
        trashedKeys: Set<String> = emptySet()
    ): String {
        val mainNodes = nodes.filter { isMainLineupNode(it) && it.canonicalKey !in trashedKeys }
        if (mainNodes.isEmpty()) return ""
        return mainNodes
            .sortedBy { "${it.canonicalKey}:${it.episodeStart ?: 0}" }
            .joinToString("|") { "${it.canonicalKey}:${if (it.isUpcoming) "U" else "R"}:${it.releaseDate}" }
            .hashCode()
            .toUInt()
            .toString(16)
    }

    /**
     * Evaluates whether a Timeline changed meaningfully since its last check and returns a
     * deduplicated notification payload (`TimelineAppendPlan`) if the user should be notified.
     * Strictly ignores non-main extras and trashed entries, and checks both [previous] fingerprint
     * and the persisted [notifiedIds] dedup set.
     */
    fun evaluateTimelineChangeAlert(
        hub: EnrichedTimelineHub,
        previous: TimelineRecheckRecord?,
        nowMs: Long,
        deviceJitterSeed: String = "",
        updatedCastSignature: String = "",
        remindedKeys: Set<String> = emptySet(),
        trashedKeys: Set<String> = emptySet(),
        notifiedIds: Set<String> = emptySet()
    ): Pair<TimelineRecheckRecord, TimelineAppendPlan?> {
        val eligibleNodes = hub.timeline.nodes.filter { isMainLineupNode(it) && it.canonicalKey !in trashedKeys }
        val newStatus = if (hub.isCompletedTimeline) "completed" else "watching"
        val newSig = computeNodeSignature(eligibleNodes, trashedKeys)
        val combinedSeed = if (deviceJitterSeed.isBlank()) hub.franchiseKey else "$deviceJitterSeed:${hub.franchiseKey}"
        val nextDue = computeNextDueAtMs(hub.isCompletedTimeline, nowMs, combinedSeed)
        val effectiveCastSig = updatedCastSignature.ifBlank { previous?.castSignature.orEmpty() }

        if (previous == null || previous.lastNodeSignature.isBlank()) {
            val initial = TimelineRecheckRecord(
                franchiseKey = hub.franchiseKey,
                lastCheckedAtMs = nowMs,
                lastKnownStatus = newStatus,
                lastNodeSignature = newSig,
                lastNotifiedFingerprint = "",
                nextDueAtMs = nextDue,
                castSignature = effectiveCastSig
            )
            return initial to null
        }

        val sigChanged = newSig.isNotBlank() && newSig != previous.lastNodeSignature
        val castChanged = updatedCastSignature.isNotBlank() &&
            previous.castSignature.isNotBlank() &&
            updatedCastSignature != previous.castSignature
        // Only treat Completed -> Watching as a release reopen when main-lineup nodes/dates actually changed.
        val reopenedFromCompleted = sigChanged && previous.lastKnownStatus == "completed" && !hub.isCompletedTimeline
        val fp = "${hub.franchiseKey}:$newStatus:$newSig:$effectiveCastSig"
        val alreadyNotified = fp == previous.lastNotifiedFingerprint || fp in notifiedIds

        val alert: TimelineAppendPlan? = if ((sigChanged || castChanged) && !alreadyNotified) {
            val remindedNode = eligibleNodes.firstOrNull { it.canonicalKey in remindedKeys && it.isUpcoming }
            val upcomingNode = remindedNode ?: eligibleNodes.lastOrNull { it.isUpcoming }
            val (title, body) = when {
                reopenedFromCompleted -> {
                    val newestReleased = eligibleNodes.lastOrNull { !it.isUpcoming && !it.segmentCompleted }?.title
                    "${hub.franchiseName} moved back to Watching" to (
                        if (!newestReleased.isNullOrBlank()) "$newestReleased is now ready in your ${hub.franchiseName} Timeline."
                        else "A new release reopened your ${hub.franchiseName} Timeline."
                    )
                }
                sigChanged && remindedNode != null -> {
                    val dateLabel = MediaTerminology.formatShortDate(remindedNode.releaseDate)
                    "Reminder: ${remindedNode.title}" to buildString {
                        append(remindedNode.releaseStatusLabel ?: "Upcoming update")
                        if (!dateLabel.isNullOrBlank()) append(" · $dateLabel")
                        append(" in ${hub.franchiseName}.")
                    }
                }
                sigChanged && upcomingNode != null -> {
                    val dateLabel = MediaTerminology.formatShortDate(upcomingNode.releaseDate)
                    "${hub.franchiseName} Timeline Updated" to buildString {
                        append(upcomingNode.title)
                        if (!dateLabel.isNullOrBlank()) append(" scheduled for $dateLabel")
                        else append(" was updated in your Timeline")
                        append(".")
                    }
                }
                castChanged -> {
                    "${hub.franchiseName} Cast Updated" to "New cast or character announcements were synced for ${hub.franchiseName}."
                }
                else -> {
                    "${hub.franchiseName} Timeline Updated" to "New main entries or release dates were synced for ${hub.franchiseName}."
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
            lastNodeSignature = newSig.ifBlank { previous.lastNodeSignature },
            lastNotifiedFingerprint = if (alert != null) fp else previous.lastNotifiedFingerprint,
            nextDueAtMs = nextDue,
            castSignature = effectiveCastSig
        )
        return updated to alert
    }
}
