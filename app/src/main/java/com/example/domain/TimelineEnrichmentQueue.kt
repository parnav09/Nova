package com.example.domain

import org.json.JSONArray
import org.json.JSONObject

/**
 * Deduplicated franchise enrichment work item persisted in Room `settings` JSON
 * (no Room v9 schema migration required).
 */
data class TimelineEnrichmentItem(
    val franchiseKey: String,
    val source: String,
    val providerId: String,
    val mediaType: String,
    val title: String,
    val enqueuedAtMs: Long
)

/**
 * Live progress state surfaced in a subtle non-blocking inline strip inside
 * `Timeline & Tags` strictly while the sequential enrichment queue is active.
 */
data class TimelineEnrichmentState(
    val isRunning: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val activeTitle: String = "",
    val pausedReason: String? = null
) {
    val label: String
        get() = when {
            !pausedReason.isNullOrBlank() && total > 0 -> "$pausedReason · $processed / $total"
            total > 0 -> "Syncing timelines · $processed / $total"
            else -> "Syncing timelines…"
        }
}

/**
 * Pure persistence & rate-limit helpers for sequential mass-add Timeline enrichment
 * and disk-backed artwork retry cooldowns.
 */
object TimelineEnrichmentQueue {
    const val KEY_QUEUE = "timeline_enrichment_queue_json"
    const val KEY_ARTWORK_COOLDOWN = "timeline_artwork_retry_cooldown_json"

    // AniList safe sequential spacing: ~1,350 ms keeps throughput strictly <= 26-44 req/min bursts
    const val ANILIST_SPACING_MS = 1_350L
    const val TMDB_SPACING_MS = 380L
    const val LOGO_FETCH_SPACING_MS = 450L
    const val RATE_LIMIT_BACKOFF_MS = 25_000L
    const val ARTWORK_RETRY_COOLDOWN_MS = 6L * 3_600_000L

    fun enqueueDeduplicated(
        existing: List<TimelineEnrichmentItem>,
        incoming: List<TimelineEnrichmentItem>,
        maxQueueSize: Int = 400
    ): List<TimelineEnrichmentItem> {
        if (incoming.isEmpty()) return existing
        val byKey = LinkedHashMap<String, TimelineEnrichmentItem>()
        existing.forEach { item ->
            val k = item.franchiseKey.trim().lowercase()
            if (k.isNotBlank()) byKey[k] = item.copy(franchiseKey = k)
        }
        incoming.forEach { item ->
            val k = item.franchiseKey.trim().lowercase()
            if (k.isNotBlank() && k !in byKey) {
                byKey[k] = item.copy(franchiseKey = k)
            }
        }
        return byKey.values.toList().take(maxQueueSize)
    }

    fun encodeQueue(items: List<TimelineEnrichmentItem>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("k", item.franchiseKey)
                    put("s", item.source)
                    put("p", item.providerId)
                    put("m", item.mediaType)
                    put("t", item.title)
                    put("at", item.enqueuedAtMs)
                }
            )
        }
        return arr.toString()
    }

    fun decodeQueue(raw: String?): List<TimelineEnrichmentItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val key = o.optString("k").trim().lowercase()
                    if (key.isEmpty()) continue
                    add(
                        TimelineEnrichmentItem(
                            franchiseKey = key,
                            source = o.optString("s"),
                            providerId = o.optString("p"),
                            mediaType = o.optString("m"),
                            title = o.optString("t"),
                            enqueuedAtMs = o.optLong("at", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun spacingForSource(source: String): Long =
        if (source.equals("anilist", ignoreCase = true)) ANILIST_SPACING_MS else TMDB_SPACING_MS

    fun encodeCooldowns(map: Map<String, Long>): String {
        val obj = JSONObject()
        map.forEach { (id, untilMs) ->
            if (id.isNotBlank() && untilMs > 0L) obj.put(id, untilMs)
        }
        return obj.toString()
    }

    fun decodeCooldowns(raw: String?): Map<String, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val out = LinkedHashMap<String, Long>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optLong(k, 0L)
                if (v > 0L) out[k] = v
            }
            out
        }.getOrDefault(emptyMap())
    }

    fun isInCooldown(cooldowns: Map<String, Long>, id: String, nowMs: Long): Boolean {
        val until = cooldowns[id] ?: return false
        return nowMs < until
    }

    fun recordFailure(
        cooldowns: Map<String, Long>,
        id: String,
        nowMs: Long,
        cooldownMs: Long = ARTWORK_RETRY_COOLDOWN_MS
    ): Map<String, Long> {
        val out = pruneExpired(cooldowns, nowMs).toMutableMap()
        if (id.isNotBlank()) out[id] = nowMs + cooldownMs
        return out
    }

    fun pruneExpired(cooldowns: Map<String, Long>, nowMs: Long): Map<String, Long> =
        cooldowns.filterValues { it > nowMs }
}
