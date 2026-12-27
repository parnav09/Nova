package com.example.data.local

import com.example.domain.NovaTextUtils
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.security.MessageDigest
import java.util.UUID

/**
 * Backup & Restore v2 engine:
 * - Tamper-evident NOVA-VAULT-BACKUP-V2 envelope with unique UUID and SHA-256 checksum
 *   computed over a deterministic canonical representation of the `payload` object.
 * - Strictly rejects unrelated, fabricated, or checksum-mismatched JSON before any DB write.
 * - Accepts authentic legacy v1 backups (`appIdentity == "nova-anime-tracker"`, `schemaVersion == 1`).
 * - Excludes volatile cache/rollback keys (e.g., `pre_restore_snapshot`) to eliminate 2^N bloat.
 * - Preserves valid JSON-encoded settings verbatim instead of mangling them as plain text.
 * - Covers 100% of user data: items (incl. userRating/providerSyncedAt/providerMissing/schemaVer),
 *   tags, itemTags, links, notes, progressLogs, ghostMemory, franchises, radarStates, drafts, settings.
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
    val settings: List<SettingEntity>,
    val franchises: List<FranchiseEntity> = emptyList(),
    val radarStates: List<RadarStateEntity> = emptyList(),
    val drafts: List<DraftEntity> = emptyList(),
    val backupId: String = "",
    val isLegacyV1: Boolean = false,
    val exportTimeUtc: Long = 0L,
    val includesNotes: Boolean = true
)

sealed class BackupParseResult {
    data class Valid(val payload: BackupPayload) : BackupParseResult()
    data class Invalid(val reason: String, val code: String = "invalid") : BackupParseResult()
}

object BackupEngine {
    const val FORMAT_SIGNATURE = "NOVA-VAULT-BACKUP-V2"
    const val APP_IDENTITY = "nova-anime-tracker"
    const val APP_PACKAGE_ID = "com.aistudio.animetrackernova"
    const val CURRENT_SCHEMA_VERSION = 2
    const val INTEGRITY_ALGO = "SHA-256"

    private val EXCLUDED_SETTING_KEYS = setOf(
        "pre_restore_snapshot",
        "last_healed_catalog_ver",
        "radar_digest_etag",
        "radar_digest_ver",
        "timeline_blueprints_etag",
        "discovery_bundle_etag",
        "discovery_bundle_ver",
        "ongoing_tracker_last_run_at",
        "pending_offline_sync_flag",
        "last_auto_sweep_at",
        "smart_tag_backfill_ver",
        "radar_last_run_at",
        "tag_schema_ver",
        "first_launch_done",
        "reminder_dismissals",
        "last_backup_at",
        "timeline_skip_filler",
        "timeline_filler_overrides_json"
    )

    private val EXCLUDED_SETTING_PREFIXES = listOf(
        "quarantine_",
        "radar_fp:",
        "ongoing_alert:",
        "timeline_recheck:",
        "timeline_blueprints_",
        "radar_digest_",
        "discovery_bundle_",
        "cache_",
        "etag_"
    )

    fun isExportableSettingKey(key: String): Boolean {
        if (key.isBlank() || key in EXCLUDED_SETTING_KEYS) return false
        return EXCLUDED_SETTING_PREFIXES.none { key.startsWith(it, ignoreCase = true) }
    }

    fun canonicalProviderKey(source: String, providerId: String): String? {
        val cleanSource = source.trim().lowercase()
        val cleanId = providerId.trim()
        if (cleanId.isEmpty() || cleanSource == "custom") return null
        return "$cleanSource:$cleanId"
    }

    fun canonicalCustomKey(source: String, titleNorm: String, mediaType: String): String? {
        if (!source.equals("custom", ignoreCase = true)) return null
        val norm = titleNorm.trim().lowercase()
        if (norm.isEmpty()) return null
        return "custom:${mediaType.trim().lowercase()}:$norm"
    }

    private fun cleanFloatDouble(value: Float?): Any {
        if (value == null || !value.isFinite()) return JSONObject.NULL
        return kotlin.math.round(value.toDouble() * 100.0) / 100.0
    }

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
        nowUtcMs: Long = NovaTextUtils.utcNowMs(),
        franchises: List<FranchiseEntity> = emptyList(),
        radarStates: List<RadarStateEntity> = emptyList(),
        drafts: List<DraftEntity> = emptyList(),
        backupId: String = UUID.randomUUID().toString(),
        includeNotes: Boolean = true
    ): String {
        val exportableSettings = settings.filter { isExportableSettingKey(it.key) }
        val exportedNotes = if (includeNotes) notes else emptyList()

        val payload = JSONObject()
        payload.put("items", JSONArray().apply {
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
                    put("publicRating", cleanFloatDouble(item.publicRating))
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
                    put("userRating", cleanFloatDouble(item.userRating))
                    put("notesPageLimit", item.notesPageLimit)
                    put("createdAt", item.createdAt)
                    put("updatedAt", item.updatedAt)
                    put("lastProgressAt", item.lastProgressAt)
                    put("deletedAt", item.deletedAt ?: JSONObject.NULL)
                    put("trashExpiresAt", item.trashExpiresAt ?: JSONObject.NULL)
                    put("providerSyncedAt", item.providerSyncedAt ?: JSONObject.NULL)
                    put("providerMissing", item.providerMissing)
                    put("lastMetadataCheckAt", item.lastMetadataCheckAt)
                    put("isMetadataVerifiedFinal", item.isMetadataVerifiedFinal)
                    put("metadataLock", item.metadataLock)
                    put("schemaVer", item.schemaVer)
                })
            }
        })

        payload.put("tags", JSONArray().apply {
            tags.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("name", t.name)
                    put("colorHex", t.colorHex)
                    put("createdAt", t.createdAt)
                })
            }
        })

        payload.put("itemTags", JSONArray().apply {
            itemTags.forEach { it ->
                put(JSONObject().apply {
                    put("itemId", it.itemId)
                    put("tagId", it.tagId)
                })
            }
        })

        payload.put("links", JSONArray().apply {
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

        payload.put("notes", JSONArray().apply {
            exportedNotes.forEach { n ->
                put(JSONObject().apply {
                    put("id", n.id)
                    put("itemId", n.itemId)
                    put("pageIndex", n.pageIndex)
                    put("text", n.text)
                    put("updatedAt", n.updatedAt)
                    put("isAutoGenerated", n.isAutoGenerated)
                    put("coveredFromEp", n.coveredFromEp ?: JSONObject.NULL)
                    put("coveredToEp", n.coveredToEp ?: JSONObject.NULL)
                    put("language", n.language ?: JSONObject.NULL)
                    put("isPartial", n.isPartial)
                    put("highlightsJson", n.highlightsJson ?: JSONObject.NULL)
                })
            }
        })

        payload.put("progressLogs", JSONArray().apply {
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

        payload.put("ghostMemory", JSONArray().apply {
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

        payload.put("franchises", JSONArray().apply {
            franchises.forEach { f ->
                put(JSONObject().apply {
                    put("id", f.id)
                    put("name", f.name)
                    put("bannerUrl", f.bannerUrl ?: JSONObject.NULL)
                    put("createdAt", f.createdAt)
                })
            }
        })

        payload.put("radarStates", JSONArray().apply {
            radarStates.forEach { r ->
                put(JSONObject().apply {
                    put("itemId", r.itemId)
                    put("lastCheckedAt", r.lastCheckedAt)
                    put("lastKnownEpisodeCount", r.lastKnownEpisodeCount)
                    put("lastKnownSeasonCount", r.lastKnownSeasonCount)
                    put("lastNotifiedAt", r.lastNotifiedAt ?: JSONObject.NULL)
                })
            }
        })

        payload.put("drafts", JSONArray().apply {
            drafts.forEach { d ->
                put(JSONObject().apply {
                    put("key", d.key)
                    put("fieldsJson", d.fieldsJson)
                    put("imagePath", d.imagePath ?: JSONObject.NULL)
                    put("updatedAt", d.updatedAt)
                })
            }
        })

        payload.put("settings", JSONArray().apply {
            exportableSettings.forEach { s ->
                put(JSONObject().apply {
                    put("key", s.key)
                    put("value", s.value)
                })
            }
        })

        val checksum = computeSha256Hex(canonicalJson(payload))

        val root = JSONObject()
        root.put("formatSignature", FORMAT_SIGNATURE)
        root.put("appIdentity", APP_IDENTITY)
        root.put("appPackageId", APP_PACKAGE_ID)
        root.put("backupId", backupId)
        root.put("schemaVersion", CURRENT_SCHEMA_VERSION)
        root.put("appVersion", appVersion)
        root.put("exportTimeUtc", nowUtcMs)
        root.put("integrityAlgo", INTEGRITY_ALGO)
        root.put("checksum", checksum)
        root.put("includesNotes", includeNotes)
        root.put(
            "counts",
            JSONObject().apply {
                put("items", items.size)
                put("tags", tags.size)
                put("notes", exportedNotes.size)
                put("progressLogs", progressLogs.size)
                put("franchises", franchises.size)
                put("radarStates", radarStates.size)
                put("drafts", drafts.size)
                put("settings", exportableSettings.size)
            }
        )
        root.put("payload", payload)
        return root.toString()
    }

    fun parseAndValidate(rawContent: String): BackupParseResult {
        val cleaned = NovaTextUtils.stripUtf8Bom(rawContent).trim()
        if (cleaned.isEmpty()) return BackupParseResult.Invalid("Empty file", code = "empty")

        val root = runCatching { JSONObject(cleaned) }.getOrNull()
            ?: return BackupParseResult.Invalid("Malformed JSON", code = "malformed")

        val signature = root.optString("formatSignature", "")
        val identity = root.optString("appIdentity", "")

        val dataObj: JSONObject
        val schemaVersion: Int
        val backupId: String
        val isLegacyV1: Boolean

        if (signature.isNotEmpty()) {
            // Strict NOVA v2 envelope verification
            if (signature != FORMAT_SIGNATURE) {
                return BackupParseResult.Invalid(
                    "Unrecognized backup signature ($signature)",
                    code = "foreign"
                )
            }
            if (identity != APP_IDENTITY || root.optString("appPackageId", "") != APP_PACKAGE_ID) {
                return BackupParseResult.Invalid(
                    "Backup identity mismatch",
                    code = "foreign"
                )
            }
            val parsedVer = root.optInt("schemaVersion", -1)
            if (parsedVer != CURRENT_SCHEMA_VERSION) {
                return BackupParseResult.Invalid(
                    "Unsupported backup schema version ($parsedVer)",
                    code = "unsupported_version"
                )
            }
            val algo = root.optString("integrityAlgo", "")
            val expectedChecksum = root.optString("checksum", "").trim().lowercase()
            if (algo != INTEGRITY_ALGO || expectedChecksum.length != 64) {
                return BackupParseResult.Invalid(
                    "Missing or invalid SHA-256 integrity header",
                    code = "tampered"
                )
            }
            val payloadObj = root.optJSONObject("payload")
                ?: return BackupParseResult.Invalid("Missing backup payload object", code = "malformed")

            val actualChecksum = computeSha256Hex(canonicalJson(payloadObj))
            if (!constantTimeEquals(actualChecksum, expectedChecksum)) {
                return BackupParseResult.Invalid(
                    "Checksum mismatch — file was altered or corrupted",
                    code = "tampered"
                )
            }

            dataObj = payloadObj
            schemaVersion = parsedVer
            backupId = NovaTextUtils.sanitizePlainText(root.optString("backupId", ""))
            isLegacyV1 = false
        } else if (identity == APP_IDENTITY && root.optInt("schemaVersion", 1) == 1 && root.has("items")) {
            // Authentic legacy v1 backup support (no loose fallback for foreign JSON!)
            dataObj = root
            schemaVersion = 1
            backupId = ""
            isLegacyV1 = true
        } else {
            return BackupParseResult.Invalid(
                "File is not a genuine Anime Tracker Nova backup",
                code = "foreign"
            )
        }

        val itemsArr = dataObj.optJSONArray("items")
            ?: return BackupParseResult.Invalid("Missing items array", code = "malformed")

        val now = NovaTextUtils.utcNowMs()
        val items = mutableListOf<MediaItemEntity>()
        for (i in 0 until itemsArr.length()) {
            val o = itemsArr.optJSONObject(i) ?: continue
            val title = NovaTextUtils.sanitizePlainText(o.optString("title", ""))
            if (title.isEmpty()) continue
            val mediaType = o.optString("mediaType", "anime").lowercase()
            val status = o.optString("status", "watchlist").lowercase()
            val id = o.optString("id", "").ifBlank { UUID.randomUUID().toString() }
            items.add(
                MediaItemEntity(
                    id = id,
                    source = o.optString("source", "custom"),
                    providerId = o.optString("providerId", ""),
                    mediaType = mediaType,
                    title = title,
                    titleNorm = NovaTextUtils.normalizeTitle(title),
                    altTitlesJson = sanitizeJsonArrayOrDefault(o.optString("altTitlesJson", "[]"), "[]"),
                    status = status,
                    holdReason = o.optString("holdReason", ""),
                    isOngoing = o.optBoolean("isOngoing", false),
                    trackingMode = o.optString("trackingMode", "absolute"),
                    season = o.optInt("season", 1).coerceIn(1, 99),
                    episode = o.optInt("episode", 0).coerceAtLeast(0),
                    totalEpisodes = if (o.isNull("totalEpisodes")) null else o.optInt("totalEpisodes"),
                    airedCount = if (o.isNull("airedCount")) null else o.optInt("airedCount"),
                    totalSeasons = if (o.isNull("totalSeasons")) null else o.optInt("totalSeasons"),
                    seasonCountsJson = sanitizeJsonObjectOrDefault(o.optString("seasonCountsJson", "{}"), "{}"),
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
                    genresJson = sanitizeJsonArrayOrDefault(o.optString("genresJson", "[]"), "[]"),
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
                    userRating = if (o.isNull("userRating")) null else o.optDouble("userRating").toFloat(),
                    notesPageLimit = o.optInt("notesPageLimit", 5).coerceIn(2, 50),
                    createdAt = o.optLong("createdAt", now),
                    updatedAt = o.optLong("updatedAt", now),
                    lastProgressAt = o.optLong("lastProgressAt", now),
                    deletedAt = if (o.isNull("deletedAt")) null else o.optLong("deletedAt"),
                    trashExpiresAt = if (o.isNull("trashExpiresAt")) null else o.optLong("trashExpiresAt"),
                    providerSyncedAt = if (o.isNull("providerSyncedAt")) null else o.optLong("providerSyncedAt"),
                    providerMissing = o.optBoolean("providerMissing", false),
                    lastMetadataCheckAt = o.optLong("lastMetadataCheckAt", 0L).coerceAtLeast(0L),
                    isMetadataVerifiedFinal = o.optBoolean("isMetadataVerifiedFinal", false),
                    metadataLock = o.optBoolean("metadataLock", false),
                    schemaVer = o.optInt("schemaVer", 1).coerceAtLeast(1)
                )
            )
        }

        val tags = mutableListOf<TagEntity>()
        dataObj.optJSONArray("tags")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = NovaTextUtils.toTitleCaseTag(NovaTextUtils.sanitizePlainText(o.optString("name", "")))
                if (name.isEmpty()) continue
                tags.add(
                    TagEntity(
                        id = o.optString("id", "").ifBlank { UUID.randomUUID().toString() },
                        name = name,
                        colorHex = o.optString("colorHex", "#4DE3FF"),
                        createdAt = o.optLong("createdAt", now)
                    )
                )
            }
        }

        val itemTags = mutableListOf<ItemTagEntity>()
        dataObj.optJSONArray("itemTags")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val itemId = o.optString("itemId", "")
                val tagId = o.optString("tagId", "")
                if (itemId.isNotEmpty() && tagId.isNotEmpty()) itemTags.add(ItemTagEntity(itemId, tagId))
            }
        }

        val links = mutableListOf<ItemLinkEntity>()
        dataObj.optJSONArray("links")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val fromId = o.optString("fromItemId", "")
                val toId = o.optString("toItemId", "")
                if (fromId.isEmpty() || toId.isEmpty()) continue
                links.add(
                    ItemLinkEntity(
                        id = o.optString("id", "").ifBlank { UUID.randomUUID().toString() },
                        fromItemId = fromId,
                        toItemId = toId,
                        relation = o.optString("relation", "related"),
                        createdAt = o.optLong("createdAt", now)
                    )
                )
            }
        }

        val includesNotes = if (root.has("includesNotes") && !root.isNull("includesNotes")) {
            root.optBoolean("includesNotes", true)
        } else {
            true
        }
        val notes = mutableListOf<NotePageEntity>()
        if (includesNotes) {
            dataObj.optJSONArray("notes")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val itemId = o.optString("itemId", "")
                    if (itemId.isEmpty()) continue
                    val isAuto = o.optBoolean("isAutoGenerated", false)
                    val rawIdx = o.optInt("pageIndex", 0)
                    notes.add(
                        NotePageEntity(
                            id = o.optString("id", "").ifBlank { UUID.randomUUID().toString() },
                            itemId = itemId,
                            pageIndex = if (isAuto) rawIdx else rawIdx.coerceAtLeast(0),
                            text = NovaTextUtils.sanitizePlainText(o.optString("text", "")),
                            updatedAt = o.optLong("updatedAt", now),
                            isAutoGenerated = isAuto,
                            coveredFromEp = if (o.has("coveredFromEp") && !o.isNull("coveredFromEp")) o.optInt("coveredFromEp") else null,
                            coveredToEp = if (o.has("coveredToEp") && !o.isNull("coveredToEp")) o.optInt("coveredToEp") else null,
                            language = if (o.has("language") && !o.isNull("language")) o.optString("language").takeIf { it.isNotBlank() } else null,
                            isPartial = o.optBoolean("isPartial", false),
                            highlightsJson = if (o.has("highlightsJson") && !o.isNull("highlightsJson")) {
                                sanitizeJsonObjectOrDefault(o.optString("highlightsJson", ""), "").takeIf { it.isNotBlank() }
                                    ?: sanitizeJsonArrayOrDefault(o.optString("highlightsJson", ""), "").takeIf { it.isNotBlank() }
                            } else null
                        )
                    )
                }
            }
        }

        val logs = mutableListOf<ProgressLogEntity>()
        dataObj.optJSONArray("progressLogs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val itemId = o.optString("itemId", "")
                if (itemId.isEmpty()) continue
                logs.add(
                    ProgressLogEntity(
                        id = o.optString("id", "").ifBlank { UUID.randomUUID().toString() },
                        itemId = itemId,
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
        dataObj.optJSONArray("ghostMemory")?.let { arr ->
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

        val franchises = mutableListOf<FranchiseEntity>()
        dataObj.optJSONArray("franchises")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "")
                val name = NovaTextUtils.sanitizePlainText(o.optString("name", ""))
                if (id.isNotEmpty() && name.isNotEmpty()) {
                    franchises.add(
                        FranchiseEntity(
                            id = id,
                            name = name,
                            bannerUrl = if (o.isNull("bannerUrl")) null else o.optString("bannerUrl").takeIf { it.isNotBlank() },
                            createdAt = o.optLong("createdAt", now)
                        )
                    )
                }
            }
        }

        val radarStates = mutableListOf<RadarStateEntity>()
        dataObj.optJSONArray("radarStates")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val itemId = o.optString("itemId", "")
                if (itemId.isNotEmpty()) {
                    radarStates.add(
                        RadarStateEntity(
                            itemId = itemId,
                            lastCheckedAt = o.optLong("lastCheckedAt", 0L),
                            lastKnownEpisodeCount = o.optInt("lastKnownEpisodeCount", 0),
                            lastKnownSeasonCount = o.optInt("lastKnownSeasonCount", 0),
                            lastNotifiedAt = if (o.isNull("lastNotifiedAt")) null else o.optLong("lastNotifiedAt")
                        )
                    )
                }
            }
        }

        val drafts = mutableListOf<DraftEntity>()
        dataObj.optJSONArray("drafts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val key = o.optString("key", "")
                if (key.isNotEmpty()) {
                    drafts.add(
                        DraftEntity(
                            key = key,
                            fieldsJson = sanitizeJsonObjectOrDefault(o.optString("fieldsJson", "{}"), "{}"),
                            imagePath = if (o.isNull("imagePath")) null else o.optString("imagePath").takeIf { it.isNotBlank() },
                            updatedAt = o.optLong("updatedAt", now)
                        )
                    )
                }
            }
        }

        val settings = mutableListOf<SettingEntity>()
        dataObj.optJSONArray("settings")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val k = o.optString("key", "")
                if (!isExportableSettingKey(k)) continue
                val rawValue = o.optString("value", "")
                settings.add(SettingEntity(k, sanitizeSettingValue(k, rawValue)))
            }
        }

        return BackupParseResult.Valid(
            BackupPayload(
                schemaVersion = schemaVersion,
                items = items,
                tags = tags,
                itemTags = itemTags,
                links = links,
                notes = notes,
                progressLogs = logs,
                ghostMemory = ghosts,
                settings = settings,
                franchises = franchises,
                radarStates = radarStates,
                drafts = drafts,
                backupId = backupId,
                isLegacyV1 = isLegacyV1,
                exportTimeUtc = root.optLong("exportTimeUtc", 0L).takeIf { it > 0L }
                    ?: root.optLong("exportedAt", 0L).coerceAtLeast(0L),
                includesNotes = includesNotes
            )
        )
    }

    /** Per-item merge rule: keep newest progress timestamp (tie -> higher progress; newer deletion wins). */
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
            incoming.lastProgressAt > existing.lastProgressAt -> incoming.copy(id = existing.id)
            incoming.lastProgressAt < existing.lastProgressAt -> existing
            incoming.primaryProgress > existing.primaryProgress -> incoming.copy(id = existing.id)
            else -> existing
        }
    }

    /** Computes lowercase hex SHA-256 digest of UTF-8 content. */
    fun computeSha256Hex(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
        val out = StringBuilder(digest.size * 2)
        for (b in digest) {
            val hex = (b.toInt() and 0xFF).toString(16)
            if (hex.length == 1) out.append('0')
            out.append(hex)
        }
        return out.toString()
    }

    /**
     * Deterministic RFC 8259 canonical serializer (lexicographically sorted object keys,
     * no extra whitespace, no slash escaping) so SHA-256 verification survives pretty-printing
     * and key reordering across JSON libraries.
     */
    internal fun canonicalJson(value: Any?): String {
        return when (value) {
            null, JSONObject.NULL -> "null"
            is Boolean -> if (value) "true" else "false"
            is Int, is Long, is Short, is Byte -> value.toString()
            is Float -> canonicalNumber(value.toDouble())
            is Double -> canonicalNumber(value)
            is Number -> canonicalNumber(value.toDouble())
            is String -> quoteCanonicalString(value)
            is JSONArray -> {
                val sb = StringBuilder("[")
                for (i in 0 until value.length()) {
                    if (i > 0) sb.append(',')
                    sb.append(canonicalJson(value.opt(i)))
                }
                sb.append(']')
                sb.toString()
            }
            is JSONObject -> {
                val keys = value.keys().asSequence().toList().sorted()
                val sb = StringBuilder("{")
                keys.forEachIndexed { idx, k ->
                    if (idx > 0) sb.append(',')
                    sb.append(quoteCanonicalString(k)).append(':').append(canonicalJson(value.opt(k)))
                }
                sb.append('}')
                sb.toString()
            }
            else -> quoteCanonicalString(value.toString())
        }
    }

    private fun canonicalNumber(d: Double): String {
        if (!d.isFinite()) return "null"
        if (d == 0.0) return "0"
        return BigDecimal.valueOf(d).stripTrailingZeros().toPlainString()
    }

    private fun quoteCanonicalString(s: String): String {
        val sb = StringBuilder(s.length + 2).append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c.code < 0x20) {
                    sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
                } else {
                    sb.append(c)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }

    private fun sanitizeSettingValue(key: String, rawValue: String): String {
        val trimmed = rawValue.trim()
        if ((trimmed.startsWith("{") && trimmed.endsWith("}")) ||
            (trimmed.startsWith("[") && trimmed.endsWith("]"))
        ) {
            val isValidJson = if (trimmed.startsWith("{")) {
                runCatching { JSONObject(trimmed) }.isSuccess
            } else {
                runCatching { JSONArray(trimmed) }.isSuccess
            }
            if (isValidJson) return trimmed
        }
        return NovaTextUtils.sanitizePlainText(rawValue)
    }

    private fun sanitizeJsonObjectOrDefault(raw: String, defaultValue: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("{") && runCatching { JSONObject(trimmed) }.isSuccess) trimmed else defaultValue
    }

    private fun sanitizeJsonArrayOrDefault(raw: String, defaultValue: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("[") && runCatching { JSONArray(trimmed) }.isSuccess) trimmed else defaultValue
    }
}
