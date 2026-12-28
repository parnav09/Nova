package com.example.ai

import android.content.Context
import org.json.JSONObject

/**
 * Source provenance for individual episode journal pages (`episode_recap_pages`).
 *
 * Non-breaking readiness contract for a future pre-built GitHub Recap Library:
 * - No URLs are hardcoded here.
 * - Future library syncs MUST check `!source.protectsFromLibraryOverwrite()` before replacing a page.
 * - `episode_memories` and Manual notes are strictly independent of recap source.
 */
enum class RecapPageSource(
    val code: String,
    val badgeLabel: String,
    val footerPrefix: String
) {
    AI_GENERATED(
        code = "ai_generated",
        badgeLabel = "AI",
        footerPrefix = "AI Recap"
    ),
    LIBRARY_PREBUILT(
        code = "library_prebuilt",
        badgeLabel = "Library",
        footerPrefix = "Library Recap"
    ),
    USER_OVERRIDDEN(
        code = "user_overridden",
        badgeLabel = "AI",
        footerPrefix = "AI Recap"
    );

    fun protectsFromLibraryOverwrite(): Boolean = this == USER_OVERRIDDEN

    companion object {
        fun fromCode(raw: String?): RecapPageSource =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: AI_GENERATED
    }
}

/**
 * Lightweight, zero-migration registry tracking per-page [RecapPageSource] overrides inside
 * private SharedPreferences (`nova_recap_page_sources`). Kept separate from Room schema v8 and
 * excluded from secrets/API logs. Defaults smoothly to [RecapPageSource.AI_GENERATED].
 */
object RecapSourceRegistry {
    private const val PREFS_NAME = "nova_recap_page_sources"
    private const val KEY_SOURCES_JSON = "page_sources_json"
    private const val MAX_TRACKED_ENTRIES = 1200

    private val lock = Any()

    @Volatile
    private var appContext: Context? = null

    private val cache = LinkedHashMap<String, String>(64, 0.75f, true)

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        synchronized(lock) {
            cache.clear()
            val raw = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_SOURCES_JSON, null)
                ?.trim()
                .orEmpty()
            if (raw.isNotEmpty()) {
                runCatching {
                    val obj = JSONObject(raw)
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optString(k, "").trim()
                        if (k.isNotBlank() && v.isNotBlank()) {
                            cache[k] = v
                        }
                    }
                }
            }
        }
    }

    fun buildPageKey(
        workId: String,
        unitId: String,
        pageUnitNumber: Int,
        storageKey: String
    ): String = "$workId|$unitId|$pageUnitNumber|$storageKey"

    fun getSource(
        workId: String,
        unitId: String,
        pageUnitNumber: Int,
        storageKey: String
    ): RecapPageSource {
        val key = buildPageKey(workId, unitId, pageUnitNumber, storageKey)
        val raw = synchronized(lock) { cache[key] }
        return RecapPageSource.fromCode(raw)
    }

    fun getSourcesForUnit(
        workId: String,
        unitId: String,
        storageKey: String
    ): Map<Int, RecapPageSource> {
        val prefix = "$workId|$unitId|"
        val suffix = "|$storageKey"
        return synchronized(lock) {
            buildMap {
                for ((key, value) in cache) {
                    if (key.startsWith(prefix) && key.endsWith(suffix)) {
                        val middle = key.removePrefix(prefix).removeSuffix(suffix)
                        middle.toIntOrNull()?.let { pageNum ->
                            put(pageNum, RecapPageSource.fromCode(value))
                        }
                    }
                }
            }
        }
    }

    fun markSource(
        workId: String,
        unitId: String,
        pageUnitNumber: Int,
        storageKey: String,
        source: RecapPageSource,
        context: Context? = null
    ) {
        val ctx = context?.applicationContext ?: appContext
        if (ctx != null) appContext = ctx
        val key = buildPageKey(workId, unitId, pageUnitNumber, storageKey)
        synchronized(lock) {
            if (source == RecapPageSource.AI_GENERATED) {
                cache.remove(key)
            } else {
                cache[key] = source.code
                while (cache.size > MAX_TRACKED_ENTRIES) {
                    val eldest = cache.entries.iterator()
                    if (eldest.hasNext()) {
                        eldest.next()
                        eldest.remove()
                    } else break
                }
            }
            persistLocked(ctx)
        }
    }

    fun markRange(
        workId: String,
        unitId: String,
        range: IntRange,
        storageKey: String,
        source: RecapPageSource,
        context: Context? = null
    ) {
        val ctx = context?.applicationContext ?: appContext
        if (ctx != null) appContext = ctx
        synchronized(lock) {
            for (ep in range) {
                val key = buildPageKey(workId, unitId, ep, storageKey)
                if (source == RecapPageSource.AI_GENERATED) {
                    cache.remove(key)
                } else {
                    cache[key] = source.code
                }
            }
            while (cache.size > MAX_TRACKED_ENTRIES) {
                val eldest = cache.entries.iterator()
                if (eldest.hasNext()) {
                    eldest.next()
                    eldest.remove()
                } else break
            }
            persistLocked(ctx)
        }
    }

    fun canLibraryOverwrite(
        workId: String,
        unitId: String,
        pageUnitNumber: Int,
        storageKey: String
    ): Boolean = !getSource(workId, unitId, pageUnitNumber, storageKey).protectsFromLibraryOverwrite()

    fun clearForWork(workId: String, context: Context? = null) {
        val ctx = context?.applicationContext ?: appContext
        val prefix = "$workId|"
        synchronized(lock) {
            val it = cache.entries.iterator()
            var changed = false
            while (it.hasNext()) {
                if (it.next().key.startsWith(prefix)) {
                    it.remove()
                    changed = true
                }
            }
            if (changed) persistLocked(ctx)
        }
    }

    private fun persistLocked(context: Context?) {
        val ctx = context ?: return
        val obj = JSONObject()
        for ((k, v) in cache) {
            obj.put(k, v)
        }
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SOURCES_JSON, if (obj.length() == 0) "" else obj.toString())
            .apply()
    }
}
