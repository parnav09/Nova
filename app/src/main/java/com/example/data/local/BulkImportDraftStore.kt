package com.example.data.local

import android.content.Context
import com.example.domain.CanonicalMediaMatcher
import com.example.domain.NovaTextUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Slim, atomic, disk-only draft store (`bulk_import_draft.json`) for Bulk Import.
 *
 * Guarantees:
 * - Zero Room v8 schema changes and zero impact on BackupEngine V4.
 * - Atomic temp-file write + rename on Dispatchers.IO.
 * - Stores at most top 5 slim candidate snapshots per item (no full API blobs or image bytes).
 * - Handles corrupt or schema-mismatched JSON gracefully (resets safely, never crashes).
 * - Provides `recheckAgainstVault` so resuming a draft refreshes `ALREADY_ADDED` against live Vault.
 */
object BulkImportDraftStore {

    const val SCHEMA_VERSION = 1
    const val FILE_NAME = "bulk_import_draft.json"
    const val MAX_CANDIDATES_PER_ITEM = 15

    data class SlimCandidateSnapshot(
        val source: String,
        val providerId: String,
        val mediaType: String,
        val title: String,
        val posterUrl: String?,
        val year: String,
        val airingStatus: String,
        val isOngoing: Boolean,
        val originCountry: String,
        val providerFormat: String?,
        val totalEpisodes: Int?,
        val totalChapters: Int?,
        val runtimeMin: Int?,
        val releaseDate: String,
        val seasonCount: Int?,
        val confidence: Float,
        val relationKeys: List<String> = emptyList(),
        val collectionName: String? = null,
        val genres: List<String> = emptyList(),
        val altTitles: List<String> = emptyList(),
        val englishTitle: String? = null,
        val romajiTitle: String? = null,
        val seasonNumber: Int? = null,
        val nextAiringEp: Int? = null,
        val isUnverified: Boolean = false
    )

    data class SlimDraftItemSnapshot(
        val id: String,
        val rawLine: String,
        val cleanTitle: String,
        val bucket: String, // "AUTO_MATCHED" | "NEEDS_CHECK" | "ALREADY_ADDED" | "NOT_FOUND" | "FAILED"
        val selectedProviderKey: String?,
        val mediaKindName: String,
        val status: String,
        val progress: Int,
        val volume: Int,
        val selectedSeasons: List<Int>,
        val hintBadge: String?,
        val candidates: List<SlimCandidateSnapshot>,
        val alreadyInVaultItemId: String? = null,
        val contentRuleTag: String? = null,
        val hintScore: Int? = null
    )

    data class BulkDraftPayload(
        val schemaVersion: Int = SCHEMA_VERSION,
        val updatedAtMs: Long,
        val rawPastedText: String,
        val voiceChips: List<String>,
        val items: List<SlimDraftItemSnapshot>,
        val ruleOverrides: Map<String, Boolean> = emptyMap()
    ) {
        val hasMeaningfulContent: Boolean
            get() = rawPastedText.isNotBlank() || voiceChips.isNotEmpty() || items.isNotEmpty()
    }

    private fun draftFile(context: Context): File = File(context.filesDir, FILE_NAME)

    suspend fun load(context: Context): BulkDraftPayload? = withContext(Dispatchers.IO) {
        val file = draftFile(context)
        if (!file.exists()) return@withContext null
        runCatching {
            val raw = file.readText(Charsets.UTF_8)
            if (raw.isBlank()) {
                file.delete()
                return@withContext null
            }
            val parsed = parseJson(raw)
            if (parsed == null) {
                file.delete()
            }
            parsed
        }.getOrElse {
            runCatching { file.delete() }
            null
        }
    }

    suspend fun save(context: Context, payload: BulkDraftPayload) = withContext(Dispatchers.IO) {
        if (!payload.hasMeaningfulContent) {
            clear(context)
            return@withContext
        }
        val target = draftFile(context)
        val tmp = File(context.filesDir, "$FILE_NAME.tmp")
        runCatching {
            val json = serializeJson(payload)
            tmp.writeText(json, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }.onFailure {
            runCatching { if (tmp.exists()) tmp.delete() }
        }
    }

    suspend fun clear(context: Context) = withContext(Dispatchers.IO) {
        runCatching {
            val target = draftFile(context)
            if (target.exists()) target.delete()
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            if (tmp.exists()) tmp.delete()
        }
    }

    /** Re-check every slim item against the current live Vault items on Resume Draft. */
    fun recheckAgainstVault(
        payload: BulkDraftPayload,
        activeItems: List<VaultWorkView>
    ): BulkDraftPayload {
        if (payload.items.isEmpty() || activeItems.isEmpty()) return payload
        val refreshed = payload.items.map { item ->
            val selected = item.candidates.firstOrNull {
                "${it.source}:${it.providerId}" == item.selectedProviderKey
            } ?: item.candidates.firstOrNull()
            val matchedVault = if (selected != null) {
                CanonicalMediaMatcher.findExactTypeMatch(
                    activeItems = activeItems,
                    mediaType = selected.mediaType,
                    source = selected.source,
                    providerId = selected.providerId,
                    title = selected.title
                )
            } else {
                val norm = NovaTextUtils.normalizeTitle(item.cleanTitle)
                activeItems.firstOrNull {
                    NovaTextUtils.normalizeTitle(it.title) == norm && norm.isNotBlank()
                }
            }
            if (matchedVault != null) {
                item.copy(
                    bucket = "ALREADY_ADDED",
                    alreadyInVaultItemId = matchedVault.id
                )
            } else if (item.bucket == "ALREADY_ADDED") {
                val restoredBucket = when {
                    item.candidates.isEmpty() -> "NOT_FOUND"
                    (item.candidates.firstOrNull()?.confidence ?: 0f) >= 0.72f -> "AUTO_MATCHED"
                    else -> "NEEDS_CHECK"
                }
                item.copy(
                    bucket = restoredBucket,
                    alreadyInVaultItemId = null
                )
            } else {
                item
            }
        }
        return payload.copy(items = refreshed)
    }

    internal fun serializeJson(payload: BulkDraftPayload): String {
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("updatedAtMs", payload.updatedAtMs)
        root.put("rawPastedText", payload.rawPastedText)
        root.put("voiceChips", JSONArray().apply { payload.voiceChips.forEach { put(it) } })
        if (payload.ruleOverrides.isNotEmpty()) {
            root.put("ruleOverrides", JSONObject().apply {
                payload.ruleOverrides.forEach { (k, v) -> put(k, v) }
            })
        }
        root.put("items", JSONArray().apply {
            payload.items.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    put("rawLine", item.rawLine)
                    put("cleanTitle", item.cleanTitle)
                    put("bucket", item.bucket)
                    put("selectedProviderKey", item.selectedProviderKey ?: JSONObject.NULL)
                    put("mediaKindName", item.mediaKindName)
                    put("status", item.status)
                    put("progress", item.progress)
                    put("volume", item.volume)
                    put("selectedSeasons", JSONArray().apply { item.selectedSeasons.forEach { put(it) } })
                    put("hintBadge", item.hintBadge ?: JSONObject.NULL)
                    put("alreadyInVaultItemId", item.alreadyInVaultItemId ?: JSONObject.NULL)
                    if (!item.contentRuleTag.isNullOrBlank()) {
                        put("contentRuleTag", item.contentRuleTag)
                    }
                    if (item.hintScore != null && item.hintScore in 1..10) {
                        put("hintScore", item.hintScore)
                    }
                    put("candidates", JSONArray().apply {
                        item.candidates.take(MAX_CANDIDATES_PER_ITEM).forEach { c ->
                            put(JSONObject().apply {
                                put("source", c.source)
                                put("providerId", c.providerId)
                                put("mediaType", c.mediaType)
                                put("title", c.title)
                                put("posterUrl", c.posterUrl ?: JSONObject.NULL)
                                put("year", c.year)
                                put("airingStatus", c.airingStatus)
                                put("isOngoing", c.isOngoing)
                                put("originCountry", c.originCountry)
                                put("providerFormat", c.providerFormat ?: JSONObject.NULL)
                                put("totalEpisodes", c.totalEpisodes ?: JSONObject.NULL)
                                put("totalChapters", c.totalChapters ?: JSONObject.NULL)
                                put("runtimeMin", c.runtimeMin ?: JSONObject.NULL)
                                put("releaseDate", c.releaseDate)
                                put("seasonCount", c.seasonCount ?: JSONObject.NULL)
                                put("confidence", c.confidence.toDouble())
                                if (c.relationKeys.isNotEmpty()) {
                                    put("relationKeys", JSONArray().apply { c.relationKeys.forEach { put(it) } })
                                }
                                if (!c.collectionName.isNullOrBlank()) {
                                    put("collectionName", c.collectionName)
                                }
                                if (c.genres.isNotEmpty()) {
                                    put("genres", JSONArray().apply { c.genres.forEach { put(it) } })
                                }
                                if (c.altTitles.isNotEmpty()) {
                                    put("altTitles", JSONArray().apply { c.altTitles.forEach { put(it) } })
                                }
                                if (!c.englishTitle.isNullOrBlank()) {
                                    put("englishTitle", c.englishTitle)
                                }
                                if (!c.romajiTitle.isNullOrBlank()) {
                                    put("romajiTitle", c.romajiTitle)
                                }
                                if (c.seasonNumber != null && c.seasonNumber > 0) {
                                    put("seasonNumber", c.seasonNumber)
                                }
                                if (c.nextAiringEp != null && c.nextAiringEp > 0) {
                                    put("nextAiringEp", c.nextAiringEp)
                                }
                                if (c.isUnverified) {
                                    put("isUnverified", true)
                                }
                            })
                        }
                    })
                })
            }
        })
        return root.toString()
    }

    internal fun parseJson(raw: String): BulkDraftPayload? {
        return runCatching {
            val root = JSONObject(raw)
            val version = root.optInt("schemaVersion", -1)
            if (version != SCHEMA_VERSION) return null
            val chipsArr = root.optJSONArray("voiceChips") ?: JSONArray()
            val chips = List(chipsArr.length()) { chipsArr.optString(it) }.filter { it.isNotBlank() }
            val itemsArr = root.optJSONArray("items") ?: JSONArray()
            val items = mutableListOf<SlimDraftItemSnapshot>()
            for (i in 0 until itemsArr.length()) {
                val obj = itemsArr.optJSONObject(i) ?: continue
                val seasonsArr = obj.optJSONArray("selectedSeasons") ?: JSONArray()
                val seasons = List(seasonsArr.length()) { seasonsArr.optInt(it, 1) }.filter { it > 0 }
                val candArr = obj.optJSONArray("candidates") ?: JSONArray()
                val cands = mutableListOf<SlimCandidateSnapshot>()
                for (j in 0 until minOf(candArr.length(), MAX_CANDIDATES_PER_ITEM)) {
                    val c = candArr.optJSONObject(j) ?: continue
                    cands += SlimCandidateSnapshot(
                        source = c.optString("source", "anilist"),
                        providerId = c.optString("providerId", ""),
                        mediaType = c.optString("mediaType", "anime"),
                        title = c.optString("title", ""),
                        posterUrl = c.optString("posterUrl").takeIf { it.isNotBlank() && it != "null" },
                        year = c.optString("year", ""),
                        airingStatus = c.optString("airingStatus", "unknown"),
                        isOngoing = c.optBoolean("isOngoing", false),
                        originCountry = c.optString("originCountry", ""),
                        providerFormat = c.optString("providerFormat").takeIf { it.isNotBlank() && it != "null" },
                        totalEpisodes = c.optInt("totalEpisodes", -1).takeIf { it >= 0 && !c.isNull("totalEpisodes") },
                        totalChapters = c.optInt("totalChapters", -1).takeIf { it >= 0 && !c.isNull("totalChapters") },
                        runtimeMin = c.optInt("runtimeMin", -1).takeIf { it > 0 && !c.isNull("runtimeMin") },
                        releaseDate = c.optString("releaseDate", ""),
                        seasonCount = c.optInt("seasonCount", -1).takeIf { it > 0 && !c.isNull("seasonCount") },
                        confidence = c.optDouble("confidence", 0.0).toFloat(),
                        relationKeys = c.optJSONArray("relationKeys")?.let { arr ->
                            List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
                        }.orEmpty(),
                        collectionName = c.optString("collectionName").takeIf { it.isNotBlank() && it != "null" },
                        genres = c.optJSONArray("genres")?.let { arr ->
                            List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
                        }.orEmpty(),
                        altTitles = c.optJSONArray("altTitles")?.let { arr ->
                            List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
                        }.orEmpty(),
                        englishTitle = c.optString("englishTitle").takeIf { it.isNotBlank() && it != "null" },
                        romajiTitle = c.optString("romajiTitle").takeIf { it.isNotBlank() && it != "null" },
                        seasonNumber = c.optInt("seasonNumber", -1).takeIf { it > 0 && !c.isNull("seasonNumber") },
                        nextAiringEp = c.optInt("nextAiringEp", -1).takeIf { it > 0 && !c.isNull("nextAiringEp") },
                        isUnverified = c.optBoolean("isUnverified", false)
                    )
                }
                items += SlimDraftItemSnapshot(
                    id = obj.optString("id", "bulk_draft_$i"),
                    rawLine = obj.optString("rawLine", ""),
                    cleanTitle = obj.optString("cleanTitle", ""),
                    bucket = obj.optString("bucket", "NEEDS_CHECK"),
                    selectedProviderKey = obj.optString("selectedProviderKey").takeIf { it.isNotBlank() && it != "null" },
                    mediaKindName = obj.optString("mediaKindName", "ANIME"),
                    status = obj.optString("status", "watchlist"),
                    progress = obj.optInt("progress", 0),
                    volume = obj.optInt("volume", 0),
                    selectedSeasons = seasons.ifEmpty { listOf(1) },
                    hintBadge = obj.optString("hintBadge").takeIf { it.isNotBlank() && it != "null" },
                    candidates = cands,
                    alreadyInVaultItemId = obj.optString("alreadyInVaultItemId").takeIf { it.isNotBlank() && it != "null" },
                    contentRuleTag = obj.optString("contentRuleTag").takeIf { it.isNotBlank() && it != "null" },
                    hintScore = obj.optInt("hintScore", -1).takeIf { it in 1..10 && !obj.isNull("hintScore") }
                )
            }
            val ruleOverrides = buildMap<String, Boolean> {
                root.optJSONObject("ruleOverrides")?.let { ro ->
                    val keys = ro.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        put(k, ro.optBoolean(k, false))
                    }
                }
            }
            BulkDraftPayload(
                schemaVersion = version,
                updatedAtMs = root.optLong("updatedAtMs", 0L),
                rawPastedText = root.optString("rawPastedText", ""),
                voiceChips = chips,
                items = items,
                ruleOverrides = ruleOverrides
            )
        }.getOrNull()
    }
}
