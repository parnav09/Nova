package com.example.data.local

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Atomic, Clear-Cache-safe JSON store at `filesDir/timeline_poster_cache.json` mapping
 * Timeline node `canonicalKey` -> hydrated remote poster URL (plus a 24h negative-cache
 * cooldown for confirmed missing / 404 posters so we never hammer TMDB/AniList).
 */
class TimelinePosterCacheStore(
    private val cacheFile: File
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, FILE_NAME))

    data class Entry(
        val url: String? = null,
        val fetchedAtMs: Long = 0L,
        val failedAtMs: Long = 0L
    )

    private val lock = Any()
    private val entries = ConcurrentHashMap<String, Entry>()

    @Volatile
    private var loaded = false

    fun load() {
        synchronized(lock) {
            if (loaded) return
            entries.clear()
            if (cacheFile.exists() && cacheFile.length() > 0L) {
                runCatching {
                    val root = JSONObject(cacheFile.readText(Charsets.UTF_8))
                    val keys = root.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val obj = root.optJSONObject(k) ?: continue
                        val url = obj.optString("url").takeIf { it.isNotBlank() && it != "null" }
                        val fetchedAt = obj.optLong("fetchedAtMs", 0L)
                        val failedAt = obj.optLong("failedAtMs", 0L)
                        if (url != null || failedAt > 0L) {
                            entries[k] = Entry(url = url, fetchedAtMs = fetchedAt, failedAtMs = failedAt)
                        }
                    }
                }
            }
            loaded = true
        }
    }

    fun getUrl(canonicalKey: String): String? {
        if (!loaded) load()
        return entries[canonicalKey]?.url?.takeIf { it.isNotBlank() }
    }

    fun getAllUrls(): Map<String, String> {
        if (!loaded) load()
        return entries.mapNotNull { (k, v) ->
            v.url?.takeIf { it.isNotBlank() }?.let { k to it }
        }.toMap()
    }

    fun isInNegativeCooldown(canonicalKey: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!loaded) load()
        val entry = entries[canonicalKey] ?: return false
        if (!entry.url.isNullOrBlank()) return false
        return entry.failedAtMs > 0L && (nowMs - entry.failedAtMs) < NEGATIVE_COOLDOWN_MS
    }

    fun putUrl(canonicalKey: String, url: String, nowMs: Long = System.currentTimeMillis()) {
        val clean = url.trim()
        if (canonicalKey.isBlank() || clean.isBlank()) return
        if (!loaded) load()
        entries[canonicalKey] = Entry(url = clean, fetchedAtMs = nowMs, failedAtMs = 0L)
        persistAtomically()
    }

    fun putBatchUrls(updates: Map<String, String>, nowMs: Long = System.currentTimeMillis()) {
        if (updates.isEmpty()) return
        if (!loaded) load()
        var changed = false
        updates.forEach { (k, url) ->
            val clean = url.trim()
            if (k.isNotBlank() && clean.isNotBlank()) {
                entries[k] = Entry(url = clean, fetchedAtMs = nowMs, failedAtMs = 0L)
                changed = true
            }
        }
        if (changed) persistAtomically()
    }

    fun markNotFound(canonicalKey: String, nowMs: Long = System.currentTimeMillis()) {
        if (canonicalKey.isBlank()) return
        if (!loaded) load()
        val existing = entries[canonicalKey]
        if (!existing?.url.isNullOrBlank()) return
        entries[canonicalKey] = Entry(url = null, fetchedAtMs = 0L, failedAtMs = nowMs)
        persistAtomically()
    }

    fun markBatchNotFound(keys: Collection<String>, nowMs: Long = System.currentTimeMillis()) {
        if (keys.isEmpty()) return
        if (!loaded) load()
        var changed = false
        keys.forEach { k ->
            if (k.isNotBlank() && entries[k]?.url.isNullOrBlank()) {
                entries[k] = Entry(url = null, fetchedAtMs = 0L, failedAtMs = nowMs)
                changed = true
            }
        }
        if (changed) persistAtomically()
    }

    private fun persistAtomically() {
        synchronized(lock) {
            runCatching {
                cacheFile.parentFile?.mkdirs()
                val root = JSONObject()
                entries.forEach { (k, entry) ->
                    val obj = JSONObject()
                    if (!entry.url.isNullOrBlank()) obj.put("url", entry.url)
                    if (entry.fetchedAtMs > 0L) obj.put("fetchedAtMs", entry.fetchedAtMs)
                    if (entry.failedAtMs > 0L) obj.put("failedAtMs", entry.failedAtMs)
                    root.put(k, obj)
                }
                val tmp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
                tmp.writeText(root.toString(), Charsets.UTF_8)
                if (!tmp.renameTo(cacheFile)) {
                    cacheFile.writeText(root.toString(), Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    companion object {
        const val FILE_NAME = "timeline_poster_cache.json"
        const val NEGATIVE_COOLDOWN_MS = 24L * 60L * 60L * 1000L
    }
}
