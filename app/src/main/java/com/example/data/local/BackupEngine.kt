package com.example.data.local

import com.example.domain.NovaTextUtils
import org.json.JSONArray
import org.json.JSONObject

/**
 * Backup & Restore engine (Blueprint 3.9, D-04..D-09, D-40):
 * - Fixed identity header ("nova-anime-tracker")
 * - Strips UTF-8 BOM before parsing
 * - Deep-scans required fields if header is missing
 * - Merges by newest UTC progress timestamp (tie -> higher progress; newer deletion wins)
 * - Sanitizes every imported text field as plain text
 */
data class BackupPayload(
    val schemaVersion: Int,
    val items: List<MediaItemEntity>,
    val tags: List<TagEntity>,
    val itemTags: List<ItemTagEntity>,
    val links: List<ItemLinkEntity>,
    val notes: List<NotePageEntity>,
    val progressLogs: List<ProgressLogEntity>,
    val ghostMemory: List<GhostMemoryEntity>,
    val settings: List<SettingEntity>
)

sealed class BackupParseResult {
    data class Valid(val payload: BackupPayload) : BackupParseResult()
    data class Invalid(val reason: String) : BackupParseResult()
}

object BackupEngine {
    const val APP_IDENTITY = "nova-anime-tracker"
    const val CURRENT_SCHEMA_VERSION = 1

    fun serialize(
        items: List<MediaItemEntity>,
        tags: List<TagEntity>,
        itemTags: List<ItemTagEntity>,
        links: List<ItemLinkEntity>,
        notes: List<NotePageEntity>,
        progressLogs: List<ProgressLogEntity>,
        ghostMemory: List<GhostMemoryEntity>,
        settings: List<SettingEntity>,
        appVersion: String = "1.0.0",
        nowUtcMs: Long = NovaTextUtils.utcNowMs()
    ): String {
        val root = JSONObject()
        root.put("appIdentity", APP_IDENTITY)
        root.put("schemaVersion", CURRENT_SCHEMA_VERSION)
        root.put("appVersion", appVersion)
        root.put("exportTimeUtc", nowUtcMs)
        root.put(
            "counts",
            JSONObject().apply {
                put("items", items.size)
                put("tags", tags.size)
                put("notes", notes.size)
                put("progressLogs", progressLogs.size)
            }
        )

        root.put("items", JSONArray().apply {
            items.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    put("source", item.source)
                    put("providerId", item.providerId)
                    put("mediaType", item.mediaType)
                    put("title", item.title)
                    put("titleNorm", item.titleNorm)
                    put("altTitlesJson", item.altTitlesJson)
                    put("status", item.status)
                    put("holdReason", item.holdReason)
                    put("isOngoing", item.isOngoing)
                    put("trackingMode", item.trackingMode)
                    put("season", item.season)
                    put("episode", item.episode)
                    put("totalEpisodes", item.totalEpisodes ?: JSONObject.NULL)
                    put("airedCount", item.airedCount ?: JSONObject.NULL)
                    put("totalSeasons", item.totalSeasons ?: JSONObject.NULL)
                    put("seasonCountsJson", item.seasonCountsJson)
                    put("chapter", item.chapter)
                    put("volume", item.volume)
                    put("totalChapters", item.totalChapters ?: JSONObject.NULL)
                    put("watchCount", item.watchCount)
                    put("runtimeMin", item.runtimeMin)
                    put("runtimeSource", item.runtimeSource)
                    put("runtimeUserOverride", item.runtimeUserOverride ?: JSONObject.NULL)
                    put("subtype", item.subtype)
                    put("originCountry", item.originCountry)
                    put("network", item.network)
                    put("genresJson", item.genresJson)
                    put("studio", item.studio)
                    put("releaseDate", item.releaseDate)
                    put("airingStatus", item.airingStatus)
                    put("hook", item.hook)
                    put("synopsis", item.synopsis)
                    put("publicRating", item.publicRating?.toDouble() ?: JSONObject.NULL)
                    put("posterUrl", item.posterUrl ?: JSONObject.NULL)
                    put("backdropUrl", item.backdropUrl ?: JSONObject.NULL)
                    put("posterKind", item.posterKind)
                    put("accentA", item.accentA ?: JSONObject.NULL)
                    put("accentB", item.accentB ?: JSONObject.NULL)
                    put("nextAiringAt", item.nextAiringAt ?: JSONObject.NULL)
                    put("nextAiringEp", item.nextAiringEp ?: JSONObject.NULL)
                    put("franchiseId", item.franchiseId ?: JSONObject.NULL)
                    put("pinned", item.pinned)
                    put("sortOrder", item.sortOrder)
                    put("notesPageLimit", item.notesPageLimit)
                    put("createdAt", item.createdAt)
                    put("updatedAt", item.updatedAt)
                    put("lastProgressAt", item.lastProgressAt)
                    put("deletedAt", item.deletedAt ?: JSONObject.NULL)
                    put("trashExpiresAt", item.trashExpiresAt ?: JSONObject.NULL)
                })
            }
        })

        root.put("tags", JSONArray().apply {
            tags.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("name", t.name)
                    put("colorHex", t.colorHex)
                    put("createdAt", t.createdAt)
                })
            }
        })

        root.put("itemTags", JSONArray().apply {
            itemTags.forEach { it ->
                put(JSONObject().apply {
                    put("itemId", it.itemId)
                    put("tagId", it.tagId)
                })
            }
        })

        root.put("links", JSONArray().apply {
            links.forEach { l ->
                put(JSONObject().apply {
                    put("id", l.id)
                    put("fromItemId", l.fromItemId)
                    put("toItemId", l.toItemId)
                    put("relation", l.relation)
                    put("createdAt", l.createdAt)
                })
            }
        })

        root.put("notes", JSONArray().apply {
            notes.forEach { n ->
                put(JSONObject().apply {
                    put("id", n.id)
                    put("itemId", n.itemId)
                    put("pageIndex", n.pageIndex)
                    put("text", n.text)
                    put("updatedAt", n.updatedAt)
                })
            }
        })

        root.put("progressLogs", JSONArray().apply {
            progressLogs.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("itemId", p.itemId)
                    put("mediaType", p.mediaType)
                    put("delta", p.delta)
                    put("runtimeMin", p.runtimeMin)
                    put("kind", p.kind)
                    put("atUtc", p.atUtc)
                })
            }
        })

        root.put("ghostMemory", JSONArray().apply {
            ghostMemory.forEach { g ->
                put(JSONObject().apply {
                    put("providerKey", g.providerKey)
                    put("status", g.status)
                    put("season", g.season)
                    put("episode", g.episode)
                    put("chapter", g.chapter)
                    put("volume", g.volume)
                    put("updatedAt", g.updatedAt)
                })
            }
        })

        root.put("settings", JSONArray().apply {
            settings.forEach { s ->
                put(JSONObject().apply {
                    put("key", s.key)
                    put("value", s.value)
                })
            }
        })

        return root.toString()
    }

    fun parseAndValidate(rawContent: String): BackupParseResult {
        val cleaned = NovaTextUtils.stripUtf8Bom(rawContent).trim()
        if (cleaned.isEmpty()) return BackupParseResult.Invalid("Empty file")

        val root = runCatching { JSONObject(cleaned) }.getOrNull()
            ?: return BackupParseResult.Invalid("Malformed JSON")

        val identity = root.optString("appIdentity", "")
        val itemsArr = root.optJSONArray("items")
            ?: return BackupParseResult.Invalid("Missing items array")

        if (identity != APP_IDENTITY) {
            // Deep scan fallback per Blueprint 3.9 step 2
            val looksValid = (0 until itemsArr.length()).let { range ->
                if (itemsArr.length() == 0) false
                else range.all { idx ->
                    val obj = itemsArr.optJSONObject(idx) ?: return@all false
                    obj.has("title") && obj.has("mediaType") && obj.has("status")
                }
            }
            if (!looksValid) return BackupParseResult.Invalid("Identity mismatch")
        }

        val now = NovaTextUtils.utcNowMs()
        val items = mutableListOf<MediaItemEntity>()
        for (i in 0 until itemsArr.length()) {
            val o = itemsArr.optJSONObject(i) ?: continue
            val title = NovaTextUtils.sanitizePlainText(o.optString("title", ""))
            if (title.isEmpty()) continue
            val mediaType = o.optString("mediaType", "anime").lowercase()
            val status = o.optString("status", "watchlist").lowercase()
            val id = o.optString("id", java.util.UUID.randomUUID().toString())
            items.add(
                MediaItemEntity(
                    id = id,
                    source = o.optString("source", "custom"),
                    providerId = o.optString("providerId", ""),
                    mediaType = mediaType,
                    title = title,
                    titleNorm = NovaTextUtils.normalizeTitle(title),
                    altTitlesJson = o.optString("altTitlesJson", "[]"),
                    status = status,
                    holdReason = o.optString("holdReason", ""),
                    isOngoing = o.optBoolean("isOngoing", false),
                    trackingMode = o.optString("trackingMode", "absolute"),
                    season = o.optInt("season", 1).coerceIn(1, 99),
                    episode = o.optInt("episode", 0).coerceAtLeast(0),
                    totalEpisodes = if (o.isNull("totalEpisodes")) null else o.optInt("totalEpisodes"),
                    airedCount = if (o.isNull("airedCount")) null else o.optInt("airedCount"),
                    totalSeasons = if (o.isNull("totalSeasons")) null else o.optInt("totalSeasons"),
                    seasonCountsJson = o.optString("seasonCountsJson", "{}"),
                    chapter = o.optInt("chapter", 0).coerceAtLeast(0),
                    volume = o.optInt("volume", 0).coerceAtLeast(0),
                    totalChapters = if (o.isNull("totalChapters")) null else o.optInt("totalChapters"),
                    watchCount = o.optInt("watchCount", 0).coerceAtLeast(0),
                    runtimeMin = o.optInt("runtimeMin", 24).coerceIn(1, 600),
                    runtimeSource = o.optString("runtimeSource", "estimated"),
                    runtimeUserOverride = if (o.isNull("runtimeUserOverride")) null else o.optInt("runtimeUserOverride"),
                    subtype = o.optString("subtype", "anime_tv"),
                    originCountry = NovaTextUtils.sanitizePlainText(o.optString("originCountry", "")),
                    network = NovaTextUtils.sanitizePlainText(o.optString("network", "")),
                    genresJson = o.optString("genresJson", "[]"),
                    studio = NovaTextUtils.sanitizePlainText(o.optString("studio", "")),
                    releaseDate = NovaTextUtils.sanitizePlainText(o.optString("releaseDate", "")),
                    airingStatus = o.optString("airingStatus", "unknown"),
                    hook = NovaTextUtils.sanitizePlainText(o.optString("hook", "")),
                    synopsis = NovaTextUtils.sanitizePlainText(o.optString("synopsis", "")),
                    publicRating = if (o.isNull("publicRating")) null else o.optDouble("publicRating").toFloat(),
                    posterUrl = if (o.isNull("posterUrl")) null else o.optString("posterUrl").takeIf { it.isNotBlank() },
                    backdropUrl = if (o.isNull("backdropUrl")) null else o.optString("backdropUrl").takeIf { it.isNotBlank() },
                    posterKind = o.optString("posterKind", "generated"),
                    accentA = if (o.isNull("accentA")) null else o.optString("accentA").takeIf { it.isNotBlank() },
                    accentB = if (o.isNull("accentB")) null else o.optString("accentB").takeIf { it.isNotBlank() },
                    nextAiringAt = if (o.isNull("nextAiringAt")) null else o.optLong("nextAiringAt"),
                    nextAiringEp = if (o.isNull("nextAiringEp")) null else o.optInt("nextAiringEp"),
                    franchiseId = if (o.isNull("franchiseId")) null else o.optString("franchiseId").takeIf { it.isNotBlank() },
                    pinned = o.optBoolean("pinned", false),
                    sortOrder = o.optInt("sortOrder", 0),
                    notesPageLimit = o.optInt("notesPageLimit", 5).coerceIn(2, 50),
                    createdAt = o.optLong("createdAt", now),
                    updatedAt = o.optLong("updatedAt", now),
                    lastProgressAt = o.optLong("lastProgressAt", now),
                    deletedAt = if (o.isNull("deletedAt")) null else o.optLong("deletedAt"),
                    trashExpiresAt = if (o.isNull("trashExpiresAt")) null else o.optLong("trashExpiresAt")
                )
            )
        }

        val tags = mutableListOf<TagEntity>()
        root.optJSONArray("tags")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = NovaTextUtils.toTitleCaseTag(NovaTextUtils.sanitizePlainText(o.optString("name", "")))
                if (name.isEmpty()) continue
                tags.add(
                    TagEntity(
                        id = o.optString("id", java.util.UUID.randomUUID().toString()),
                        name = name,
                        colorHex = o.optString("colorHex", "#4DE3FF"),
                        createdAt = o.optLong("createdAt", now)
                    )
                )
            }
        }

        val itemTags = mutableListOf<ItemTagEntity>()
        root.optJSONArray("itemTags")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val itemId = o.optString("itemId", "")
                val tagId = o.optString("tagId", "")
                if (itemId.isNotEmpty() && tagId.isNotEmpty()) itemTags.add(ItemTagEntity(itemId, tagId))
            }
        }

        val links = mutableListOf<ItemLinkEntity>()
        root.optJSONArray("links")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                links.add(
                    ItemLinkEntity(
                        id = o.optString("id", java.util.UUID.randomUUID().toString()),
                        fromItemId = o.optString("fromItemId", ""),
                        toItemId = o.optString("toItemId", ""),
                        relation = o.optString("relation", "related"),
                        createdAt = o.optLong("createdAt", now)
                    )
                )
            }
        }

        val notes = mutableListOf<NotePageEntity>()
        root.optJSONArray("notes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                notes.add(
                    NotePageEntity(
                        id = o.optString("id", java.util.UUID.randomUUID().toString()),
                        itemId = o.optString("itemId", ""),
                        pageIndex = o.optInt("pageIndex", 0).coerceAtLeast(0),
                        text = NovaTextUtils.sanitizePlainText(o.optString("text", "")),
                        updatedAt = o.optLong("updatedAt", now)
                    )
                )
            }
        }

        val logs = mutableListOf<ProgressLogEntity>()
        root.optJSONArray("progressLogs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                logs.add(
                    ProgressLogEntity(
                        id = o.optString("id", java.util.UUID.randomUUID().toString()),
                        itemId = o.optString("itemId", ""),
                        mediaType = o.optString("mediaType", "anime"),
                        delta = o.optInt("delta", 0),
                        runtimeMin = o.optInt("runtimeMin", 24),
                        kind = o.optString("kind", "live"),
                        atUtc = o.optLong("atUtc", now)
                    )
                )
            }
        }

        val ghosts = mutableListOf<GhostMemoryEntity>()
        root.optJSONArray("ghostMemory")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val key = o.optString("providerKey", "")
                if (key.isNotEmpty()) {
                    ghosts.add(
                        GhostMemoryEntity(
                            providerKey = key,
                            status = o.optString("status", "watchlist"),
                            season = o.optInt("season", 1),
                            episode = o.optInt("episode", 0),
                            chapter = o.optInt("chapter", 0),
                            volume = o.optInt("volume", 0),
                            updatedAt = o.optLong("updatedAt", now)
                        )
                    )
                }
            }
        }

        val settings = mutableListOf<SettingEntity>()
        root.optJSONArray("settings")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val k = o.optString("key", "")
                if (k.isNotEmpty()) settings.add(SettingEntity(k, NovaTextUtils.sanitizePlainText(o.optString("value", ""))))
            }
        }

        return BackupParseResult.Valid(
            BackupPayload(
                schemaVersion = root.optInt("schemaVersion", 1),
                items = items,
                tags = tags,
                itemTags = itemTags,
                links = links,
                notes = notes,
                progressLogs = logs,
                ghostMemory = ghosts,
                settings = settings
            )
        )
    }

    /** Per-item merge rule (Blueprint 3.9 step 4, D-07): never overwrite newer progress. */
    fun mergeItem(existing: MediaItemEntity, incoming: MediaItemEntity): MediaItemEntity {
        val existingDel = existing.deletedAt
        val incomingDel = incoming.deletedAt
        if (existingDel != null && incomingDel == null && existingDel > incoming.updatedAt) {
            return existing
        }
        if (incomingDel != null && existingDel == null && incomingDel > existing.updatedAt) {
            return incoming
        }
        return when {
            incoming.lastProgressAt > existing.lastProgressAt -> incoming
            incoming.lastProgressAt < existing.lastProgressAt -> existing
            incoming.primaryProgress > existing.primaryProgress -> incoming
            else -> existing
        }
    }
}
