package com.example.data.local

import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.NovaTextUtils
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.security.MessageDigest
import java.util.UUID

/**
 * Backup & Restore v3 engine (Unified 3-Layer Backend):
 * - Exports tamper-evident `NOVA-VAULT-BACKUP-V3` envelope containing `franchiseGroups`,
 *   `vaultWorks`, and `seasonUnits` (plus tags, links, notes, AI recaps, logs, ghostMemory,
 *   radarStates, drafts, and clean settings) with deterministic RFC 8259 SHA-256 checksum.
 * - Backward-compatible import automatically upgrades authentic `NOVA-VAULT-BACKUP-V2`
 *   (strict SHA-256 verified) and authentic legacy `v1` backups (`nova-anime-tracker`)
 *   into deduplicated 3-Layer records without losing notes, AI recaps, or progress history.
 */
data class BackupPayload(
    val schemaVersion: Int,
    val franchiseGroups: List<FranchiseGroupEntity>,
    val vaultWorks: List<VaultWorkEntity>,
    val seasonUnits: List<SeasonUnitEntity>,
    val tags: List<TagEntity>,
    val itemTags: List<ItemTagEntity>,
    val links: List<ItemLinkEntity>,
    val notes: List<NotePageEntity>,
    val progressLogs: List<ProgressLogEntity>,
    val ghostMemory: List<GhostMemoryEntity>,
    val settings: List<SettingEntity>,
    val radarStates: List<RadarStateEntity> = emptyList(),
    val drafts: List<DraftEntity> = emptyList(),
    val episodeRecapPages: List<EpisodeRecapPageEntity> = emptyList(),
    val episodeMemories: List<EpisodeMemoryEntity> = emptyList(),
    val mediaRefMap: List<MediaAssetRefEntity> = emptyList(),
    val backupId: String = "",
    val isLegacyV1: Boolean = false,
    val isConvertedFromV2: Boolean = false,
    val isConvertedFromV3: Boolean = false,
    val exportTimeUtc: Long = 0L,
    val includesNotes: Boolean = true
)

sealed class BackupParseResult {
    data class Valid(val payload: BackupPayload) : BackupParseResult()
    data class Invalid(val reason: String, val code: String = "invalid") : BackupParseResult()
}

object BackupEngine {
    const val FORMAT_SIGNATURE_V4 = "NOVA-VAULT-BACKUP-V4"
    const val FORMAT_SIGNATURE_V3 = "NOVA-VAULT-BACKUP-V3"
    const val FORMAT_SIGNATURE_V2 = "NOVA-VAULT-BACKUP-V2"
    const val FORMAT_SIGNATURE = FORMAT_SIGNATURE_V4
    const val APP_IDENTITY = "nova-anime-tracker"
    const val APP_PACKAGE_ID = "com.aistudio.animetrackernova"
    const val CURRENT_SCHEMA_VERSION = 4
    const val INTEGRITY_ALGO = "SHA-256"

    private val EXCLUDED_SETTING_KEYS = setOf(
        "pre_restore_snapshot",
        "last_healed_catalog_ver",
        "radar_digest_etag",
        "radar_digest_ver",
        "timeline_blueprints_etag",
        "discovery_bundle_etag",
        "discovery_bundle_ver",
        "pending_offline_sync_flag",
        "last_auto_sweep_at",
        "smart_tag_backfill_ver",
        "tag_schema_ver",
        "first_launch_done",
        "reminder_dismissals",
        "last_backup_at",
        "timeline_skip_filler",
        "timeline_filler_overrides_json",
        "backend_schema_version",
        "gemini_api_key",
        "gemini_byok_key",
        "gemini_primary_model_override",
        "gemini_fallback_model_override",
        "tmdb_api_key",
        "tmdb_bearer_token"
    )

    private val EXCLUDED_SETTING_PREFIXES = listOf(
        "quarantine_",
        "radar_fp:",
        "timeline_recheck:",
        "timeline_blueprints_",
        "radar_digest_",
        "discovery_bundle_",
        "cache_",
        "etag_",
        "api_key",
        "byok_",
        "secret_",
        "token_"
    )

    fun isExportableSettingKey(key: String): Boolean {
        if (key.isBlank() || key in EXCLUDED_SETTING_KEYS) return false
        val low = key.lowercase()
        if (low.contains("api_key") || low.contains("bearer") || low.contains("byok") || low.contains("secret")) {
            return false
        }
        return EXCLUDED_SETTING_PREFIXES.none { key.startsWith(it, ignoreCase = true) }
    }

    fun canonicalProviderKey(source: String, providerId: String): String? {
        val cleanSource = source.trim().lowercase()
        val cleanId = providerId.trim()
        if (cleanId.isEmpty() || cleanSource == "custom" || cleanId.startsWith("custom:") || cleanId.startsWith("local:")) return null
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
        vaultWorks: List<VaultWorkEntity>,
        seasonUnits: List<SeasonUnitEntity>,
        franchiseGroups: List<FranchiseGroupEntity>,
        tags: List<TagEntity>,
        itemTags: List<ItemTagEntity>,
        links: List<ItemLinkEntity>,
        notes: List<NotePageEntity>,
        progressLogs: List<ProgressLogEntity>,
        ghostMemory: List<GhostMemoryEntity>,
        settings: List<SettingEntity>,
        appVersion: String = "1.0.0",
        nowUtcMs: Long = NovaTextUtils.utcNowMs(),
        radarStates: List<RadarStateEntity> = emptyList(),
        drafts: List<DraftEntity> = emptyList(),
        episodeRecapPages: List<EpisodeRecapPageEntity> = emptyList(),
        episodeMemories: List<EpisodeMemoryEntity> = emptyList(),
        mediaAssetRefs: List<MediaAssetRefEntity> = emptyList(),
        backupId: String = UUID.randomUUID().toString(),
        includeNotes: Boolean = true
    ): String {
        val exportableSettings = settings.filter { isExportableSettingKey(it.key) }
        val exportedNotes = if (includeNotes) notes else emptyList()
        val exportedPages = if (includeNotes) episodeRecapPages else emptyList()
        val exportedMemories = if (includeNotes) episodeMemories else emptyList()
        val dedupMediaRefs = mediaAssetRefs.associateBy { it.refId }.values.toList()

        val payload = JSONObject()
        payload.put("franchiseGroups", JSONArray().apply {
            franchiseGroups.forEach { g ->
                put(JSONObject().apply {
                    put("groupId", g.groupId)
                    put("groupKey", g.groupKey)
                    put("name", g.name)
                    put("bannerUrl", g.bannerUrl ?: JSONObject.NULL)
                    put("tmdbCollectionId", g.tmdbCollectionId ?: JSONObject.NULL)
                    put("createdAt", g.createdAt)
                    put("updatedAt", g.updatedAt)
                })
            }
        })

        payload.put("vaultWorks", JSONArray().apply {
            vaultWorks.forEach { w ->
                put(JSONObject().apply {
                    put("workId", w.workId)
                    put("primarySource", w.primarySource)
                    put("primaryProviderId", w.primaryProviderId)
                    put("mediaType", w.mediaType)
                    put("title", w.title)
                    put("titleNorm", w.titleNorm)
                    put("altTitlesJson", w.altTitlesJson)
                    put("status", w.status)
                    put("holdReason", w.holdReason)
                    put("isOngoing", w.isOngoing)
                    put("trackingMode", w.trackingMode)
                    put("activeSeasonNumber", w.activeSeasonNumber)
                    put("activePartNumber", w.activePartNumber)
                    put("rolledProgress", w.rolledProgress)
                    put("rolledTotal", w.rolledTotal ?: JSONObject.NULL)
                    put("rolledAiredCount", w.rolledAiredCount ?: JSONObject.NULL)
                    put("totalSeasons", w.totalSeasons ?: JSONObject.NULL)
                    put("seasonCountsJson", w.seasonCountsJson)
                    put("watchCount", w.watchCount)
                    put("runtimeMin", w.runtimeMin)
                    put("runtimeSource", w.runtimeSource)
                    put("runtimeUserOverride", w.runtimeUserOverride ?: JSONObject.NULL)
                    put("subtype", w.subtype)
                    put("originCountry", w.originCountry)
                    put("network", w.network)
                    put("genresJson", w.genresJson)
                    put("studio", w.studio)
                    put("releaseDate", w.releaseDate)
                    put("airingStatus", w.airingStatus)
                    put("hook", w.hook)
                    put("synopsis", w.synopsis)
                    put("publicRating", cleanFloatDouble(w.publicRating))
                    put("posterUrl", w.posterUrl ?: JSONObject.NULL)
                    put("backdropUrl", w.backdropUrl ?: JSONObject.NULL)
                    put("posterKind", w.posterKind)
                    put("accentA", w.accentA ?: JSONObject.NULL)
                    put("accentB", w.accentB ?: JSONObject.NULL)
                    put("nextAiringAt", w.nextAiringAt ?: JSONObject.NULL)
                    put("nextAiringEp", w.nextAiringEp ?: JSONObject.NULL)
                    put("franchiseGroupId", w.franchiseGroupId ?: JSONObject.NULL)
                    put("tmdbCollectionId", w.tmdbCollectionId ?: JSONObject.NULL)
                    put("pinned", w.pinned)
                    put("sortOrder", w.sortOrder)
                    put("userRating", cleanFloatDouble(w.userRating))
                    put("notesPageLimit", w.notesPageLimit)
                    put("createdAt", w.createdAt)
                    put("updatedAt", w.updatedAt)
                    put("lastProgressAt", w.lastProgressAt)
                    put("deletedAt", w.deletedAt ?: JSONObject.NULL)
                    put("trashExpiresAt", w.trashExpiresAt ?: JSONObject.NULL)
                    put("providerSyncedAt", w.providerSyncedAt ?: JSONObject.NULL)
                    put("providerMissing", w.providerMissing)
                    put("lastMetadataCheckAt", w.lastMetadataCheckAt)
                    put("isMetadataVerifiedFinal", w.isMetadataVerifiedFinal)
                    put("metadataLock", w.metadataLock)
                    put("schemaVer", CURRENT_SCHEMA_VERSION)
                })
            }
        })

        payload.put("seasonUnits", JSONArray().apply {
            seasonUnits.forEach { u ->
                put(JSONObject().apply {
                    put("unitId", u.unitId)
                    put("parentWorkId", u.parentWorkId)
                    put("providerId", u.providerId)
                    put("unitType", u.unitType)
                    put("seasonNumber", u.seasonNumber)
                    put("partNumber", u.partNumber)
                    put("title", u.title)
                    put("episodeOffset", u.episodeOffset)
                    put("watchedCount", u.watchedCount)
                    put("totalEpisodes", u.totalEpisodes ?: JSONObject.NULL)
                    put("airedCount", u.airedCount ?: JSONObject.NULL)
                    put("volumesRead", u.volumesRead ?: JSONObject.NULL)
                    put("totalVolumes", u.totalVolumes ?: JSONObject.NULL)
                    put("runtimeMin", u.runtimeMin)
                    put("airingStatus", u.airingStatus)
                    put("isOngoing", u.isOngoing)
                    put("nextAiringAt", u.nextAiringAt ?: JSONObject.NULL)
                    put("nextAiringEp", u.nextAiringEp ?: JSONObject.NULL)
                    put("releaseDate", u.releaseDate)
                    put("unitStatus", u.unitStatus)
                    put("watchCount", u.watchCount)
                    put("isActive", u.isActive)
                    put("sortOrder", u.sortOrder)
                    put("updatedAt", u.updatedAt)
                    put("courNumber", u.courNumber ?: JSONObject.NULL)
                    put("episodeCountStatus", u.episodeCountStatus?.let {
                        com.example.domain.EpisodeCountStatus.normalizeWire(it)
                    } ?: JSONObject.NULL)
                    put("announcedTotalCours", u.announcedTotalCours ?: JSONObject.NULL)
                    put("plannedReleaseLabel", u.plannedReleaseLabel ?: JSONObject.NULL)
                    put("verifiedAiredCount", u.verifiedAiredCount ?: JSONObject.NULL)
                    put("scheduledUpcomingCount", u.scheduledUpcomingCount ?: JSONObject.NULL)
                    put("releaseEligibilityState", u.releaseEligibilityState?.let {
                        com.example.domain.ReleaseEligibilityState.normalizeWire(it)
                    } ?: JSONObject.NULL)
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

        // Deterministic season anchors (no volatile local auto-increment IDs)
        val worksById = vaultWorks.associateBy { it.workId }
        payload.put("seasonAnchors", JSONArray().apply {
            seasonUnits.forEach { u ->
                val parent = worksById[u.parentWorkId]
                put(JSONObject().apply {
                    put("unitId", u.unitId)
                    put("provider", parent?.primarySource ?: "anilist")
                    put("providerWorkId", parent?.primaryProviderId ?: u.providerId)
                    put("providerSeasonId", u.providerId)
                    put("seasonNumber", u.seasonNumber)
                    put("partNumber", u.partNumber)
                    put("episodeOffset", u.episodeOffset)
                    put("unitType", u.unitType)
                })
            }
        })

        // Normalized zero-binary mediaRefMap shared across all 4 AI streams & recurring cast
        payload.put("mediaRefMap", JSONObject().apply {
            dedupMediaRefs.forEach { ref ->
                put(ref.refId, JSONObject().apply {
                    put("refId", ref.refId)
                    put("provider", ref.provider)
                    put("kind", ref.kind)
                    put("providerWorkId", ref.providerWorkId)
                    put("seasonNumber", ref.seasonNumber)
                    put("episodeNumber", ref.episodeNumber)
                    put("entityId", ref.entityId)
                    put("remotePath", ref.remotePath ?: JSONObject.NULL)
                    put("aspectHint", ref.aspectHint ?: JSONObject.NULL)
                    put("preferredQualityHint", ref.preferredQualityHint ?: JSONObject.NULL)
                    put("updatedAt", ref.checksumOrUpdatedAt)
                })
            }
        })

        // Dedicated 1 Episode = 1 Personal Page records
        payload.put("episodeRecapPages", JSONArray().apply {
            exportedPages.forEach { p ->
                put(JSONObject().apply {
                    put("workId", p.workId)
                    put("unitId", p.unitId)
                    put("pageUnitNumber", p.pageUnitNumber)
                    put("storageKey", p.storageKey)
                    put("displayLabel", p.displayLabel)
                    put("hookTitle", p.hookTitle)
                    put("prevBridge", p.prevBridge)
                    put("pulseLinesJson", p.pulseLinesJson)
                    put("beatsJson", p.beatsJson)
                    put("entitiesJson", p.entitiesJson)
                    put("nextUpHook", p.nextUpHook)
                    put("mediaRefId", p.mediaRefId ?: JSONObject.NULL)
                    put("isMajorTwist", p.isMajorTwist)
                    put("generationId", p.generationId)
                    put("recapFormatVersion", p.recapFormatVersion)
                    put("updatedAt", p.updatedAt)
                })
            }
        })

        // Stream-shared My Ep Memory records (independent of storageKey)
        payload.put("episodeMemories", JSONArray().apply {
            exportedMemories.forEach { m ->
                put(JSONObject().apply {
                    put("workId", m.workId)
                    put("unitId", m.unitId)
                    put("pageUnitNumber", m.pageUnitNumber)
                    put("rating10", m.rating10 ?: JSONObject.NULL)
                    put("reactionTag", m.reactionTag ?: JSONObject.NULL)
                    put("noteText", m.noteText)
                    put("updatedAt", m.updatedAt)
                })
            }
        })

        val checksum = computeSha256Hex(canonicalJson(payload))

        val root = JSONObject()
        root.put("formatSignature", FORMAT_SIGNATURE_V4)
        root.put("appIdentity", APP_IDENTITY)
        root.put("appPackageId", APP_PACKAGE_ID)
        root.put("backupId", backupId)
        root.put("schemaVersion", CURRENT_SCHEMA_VERSION)
        root.put("appVersion", appVersion)
        root.put("exportTimeUtc", nowUtcMs)
        root.put("integrityAlgo", INTEGRITY_ALGO)
        root.put("checksum", checksum)
        root.put("includesNotes", includeNotes)
        root.put("containsImageBinaries", false)
        root.put(
            "counts",
            JSONObject().apply {
                put("vaultWorks", vaultWorks.size)
                put("seasonUnits", seasonUnits.size)
                put("franchiseGroups", franchiseGroups.size)
                put("items", vaultWorks.size)
                put("tags", tags.size)
                put("notes", exportedNotes.size)
                put("episodeRecapPages", exportedPages.size)
                put("episodeMemories", exportedMemories.size)
                put("mediaRefMap", dedupMediaRefs.size)
                put("progressLogs", progressLogs.size)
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
        val now = NovaTextUtils.utcNowMs()

        val dataObj: JSONObject
        val schemaVersion: Int
        val backupId: String
        val isLegacyV1: Boolean
        val isConvertedFromV2: Boolean
        val isConvertedFromV3: Boolean

        when {
            signature == FORMAT_SIGNATURE_V4 || signature == FORMAT_SIGNATURE_V3 || signature == FORMAT_SIGNATURE_V2 -> {
                if (identity != APP_IDENTITY || root.optString("appPackageId", "") != APP_PACKAGE_ID) {
                    return BackupParseResult.Invalid("Backup identity mismatch", code = "foreign")
                }
                val parsedVer = root.optInt("schemaVersion", -1)
                val expectedVer = when (signature) {
                    FORMAT_SIGNATURE_V4 -> 4
                    FORMAT_SIGNATURE_V3 -> 3
                    else -> 2
                }
                if (parsedVer != expectedVer) {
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
                isConvertedFromV2 = (signature == FORMAT_SIGNATURE_V2)
                isConvertedFromV3 = (signature == FORMAT_SIGNATURE_V3)
            }
            signature.isNotEmpty() -> {
                return BackupParseResult.Invalid("Unrecognized backup signature ($signature)", code = "foreign")
            }
            identity == APP_IDENTITY && root.optInt("schemaVersion", 1) == 1 && root.has("items") -> {
                dataObj = root
                schemaVersion = 1
                backupId = ""
                isLegacyV1 = true
                isConvertedFromV2 = false
                isConvertedFromV3 = false
            }
            else -> {
                return BackupParseResult.Invalid(
                    "File is not a genuine Anime Tracker Nova backup",
                    code = "foreign"
                )
            }
        }

        val franchiseGroups = mutableListOf<FranchiseGroupEntity>()
        val vaultWorks = mutableListOf<VaultWorkEntity>()
        val seasonUnits = mutableListOf<SeasonUnitEntity>()
        val remapWorkIds = mutableMapOf<String, String>()

        if (schemaVersion == 3 || schemaVersion == 4) {
            // Native 3-Layer V3 / V4 parse
            dataObj.optJSONArray("franchiseGroups")?.let { arr ->
                val seenKeys = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val groupId = o.optString("groupId", "").ifBlank { UUID.randomUUID().toString() }
                    val name = NovaTextUtils.sanitizePlainText(o.optString("name", "")).ifBlank { continue }
                    var groupKey = NovaTextUtils.sanitizePlainText(o.optString("groupKey", "")).ifBlank {
                        NovaTextUtils.normalizeTitle(name).ifBlank { groupId }
                    }
                    if (!seenKeys.add(groupKey)) groupKey = "${groupKey}_${groupId.take(8)}"
                    seenKeys.add(groupKey)
                    franchiseGroups.add(
                        FranchiseGroupEntity(
                            groupId = groupId,
                            groupKey = groupKey,
                            name = name,
                            bannerUrl = if (o.isNull("bannerUrl")) null else o.optString("bannerUrl").takeIf { it.isNotBlank() },
                            tmdbCollectionId = if (o.isNull("tmdbCollectionId")) null else o.optString("tmdbCollectionId").takeIf { it.isNotBlank() },
                            createdAt = o.optLong("createdAt", now),
                            updatedAt = o.optLong("updatedAt", now)
                        )
                    )
                }
            }

            val worksArr = dataObj.optJSONArray("vaultWorks")
                ?: return BackupParseResult.Invalid("Missing vaultWorks array", code = "malformed")
            val seenComposite = mutableMapOf<String, String>()
            for (i in 0 until worksArr.length()) {
                val o = worksArr.optJSONObject(i) ?: continue
                val title = NovaTextUtils.sanitizePlainText(o.optString("title", ""))
                if (title.isEmpty()) continue
                val workId = o.optString("workId", "").ifBlank { UUID.randomUUID().toString() }
                val source = o.optString("primarySource", "custom").trim().lowercase()
                val mediaType = o.optString("mediaType", "anime").trim().lowercase()
                val storedPid = VaultWorkView.canonicalStoredProviderId(workId, source, o.optString("primaryProviderId", ""))
                val comp = "$mediaType|$source|$storedPid"
                val existingId = seenComposite[comp]
                if (existingId != null) {
                    remapWorkIds[workId] = existingId
                    continue
                }
                seenComposite[comp] = workId
                val isOngoing = o.optBoolean("isOngoing", false)
                val airingStatus = o.optString("airingStatus", "unknown")
                val rolledTotal = if (o.isNull("rolledTotal")) null else o.optInt("rolledTotal")
                val rawAired = if (o.isNull("rolledAiredCount")) null else o.optInt("rolledAiredCount")
                vaultWorks.add(
                    VaultWorkEntity(
                        workId = workId,
                        primarySource = source,
                        primaryProviderId = storedPid,
                        mediaType = mediaType,
                        title = title,
                        titleNorm = NovaTextUtils.normalizeTitle(title),
                        altTitlesJson = sanitizeJsonArrayOrDefault(o.optString("altTitlesJson", "[]"), "[]"),
                        status = o.optString("status", "watchlist").lowercase(),
                        holdReason = o.optString("holdReason", ""),
                        isOngoing = isOngoing,
                        trackingMode = o.optString("trackingMode", "absolute"),
                        activeSeasonNumber = o.optInt("activeSeasonNumber", 1).coerceAtLeast(1),
                        activePartNumber = o.optInt("activePartNumber", 0).coerceAtLeast(0),
                        rolledProgress = o.optInt("rolledProgress", 0).coerceAtLeast(0),
                        rolledTotal = rolledTotal,
                        rolledAiredCount = VaultRollupEngine.guardAiredCount(rawAired, rolledTotal, isOngoing, airingStatus),
                        totalSeasons = if (o.isNull("totalSeasons")) null else o.optInt("totalSeasons"),
                        seasonCountsJson = sanitizeJsonObjectOrDefault(o.optString("seasonCountsJson", "{}"), "{}"),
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
                        airingStatus = airingStatus,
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
                        franchiseGroupId = if (o.isNull("franchiseGroupId")) null else o.optString("franchiseGroupId").takeIf { it.isNotBlank() },
                        tmdbCollectionId = if (o.isNull("tmdbCollectionId")) null else o.optString("tmdbCollectionId").takeIf { it.isNotBlank() },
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
                        schemaVer = CURRENT_SCHEMA_VERSION
                    )
                )
            }

            val validWorkIds = vaultWorks.map { it.workId }.toSet()
            dataObj.optJSONArray("seasonUnits")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val rawParent = o.optString("parentWorkId", "")
                    val parentWorkId = remapWorkIds[rawParent] ?: rawParent
                    if (parentWorkId !in validWorkIds) continue
                    val seasonNum = o.optInt("seasonNumber", 1).coerceAtLeast(1)
                    val partNum = o.optInt("partNumber", 0).coerceAtLeast(0)
                    val pid = o.optString("providerId", "").ifBlank { "local:$parentWorkId" }
                    val isOngoing = o.optBoolean("isOngoing", false)
                    val airingStatus = o.optString("airingStatus", "unknown")
                    val totalEp = if (o.isNull("totalEpisodes")) null else o.optInt("totalEpisodes")
                    val rawAired = if (o.isNull("airedCount")) null else o.optInt("airedCount")
                    seasonUnits.add(
                        SeasonUnitEntity(
                            unitId = o.optString("unitId", "").ifBlank {
                                VaultRollupEngine.unitIdFor(parentWorkId, pid, seasonNum, partNum)
                            },
                            parentWorkId = parentWorkId,
                            providerId = pid,
                            unitType = o.optString("unitType", SeasonUnitType.SEASON),
                            seasonNumber = seasonNum,
                            partNumber = partNum,
                            title = NovaTextUtils.sanitizePlainText(o.optString("title", "Season $seasonNum")),
                            episodeOffset = o.optInt("episodeOffset", 0).coerceAtLeast(0),
                            watchedCount = o.optInt("watchedCount", 0).coerceAtLeast(0),
                            totalEpisodes = totalEp,
                            airedCount = VaultRollupEngine.guardAiredCount(rawAired, totalEp, isOngoing, airingStatus),
                            volumesRead = if (o.isNull("volumesRead")) null else o.optInt("volumesRead"),
                            totalVolumes = if (o.isNull("totalVolumes")) null else o.optInt("totalVolumes"),
                            runtimeMin = o.optInt("runtimeMin", 24).coerceIn(1, 600),
                            airingStatus = airingStatus,
                            isOngoing = isOngoing,
                            nextAiringAt = if (o.isNull("nextAiringAt")) null else o.optLong("nextAiringAt"),
                            nextAiringEp = if (o.isNull("nextAiringEp")) null else o.optInt("nextAiringEp"),
                            releaseDate = NovaTextUtils.sanitizePlainText(o.optString("releaseDate", "")),
                            unitStatus = o.optString("unitStatus", "watchlist").lowercase(),
                            watchCount = o.optInt("watchCount", 0).coerceAtLeast(0),
                            isActive = o.optBoolean("isActive", false),
                            sortOrder = o.optInt("sortOrder", 0),
                            updatedAt = o.optLong("updatedAt", now),
                            courNumber = if (o.has("courNumber") && !o.isNull("courNumber")) o.optInt("courNumber") else null,
                            episodeCountStatus = if (o.has("episodeCountStatus") && !o.isNull("episodeCountStatus")) {
                                com.example.domain.EpisodeCountStatus.normalizeWire(o.optString("episodeCountStatus"))
                            } else null,
                            announcedTotalCours = if (o.has("announcedTotalCours") && !o.isNull("announcedTotalCours")) o.optInt("announcedTotalCours") else null,
                            plannedReleaseLabel = if (o.has("plannedReleaseLabel") && !o.isNull("plannedReleaseLabel")) {
                                NovaTextUtils.sanitizePlainText(o.optString("plannedReleaseLabel")).ifBlank { null }
                            } else null,
                            verifiedAiredCount = if (o.has("verifiedAiredCount") && !o.isNull("verifiedAiredCount")) o.optInt("verifiedAiredCount") else null,
                            scheduledUpcomingCount = if (o.has("scheduledUpcomingCount") && !o.isNull("scheduledUpcomingCount")) o.optInt("scheduledUpcomingCount") else null,
                            releaseEligibilityState = if (o.has("releaseEligibilityState") && !o.isNull("releaseEligibilityState")) {
                                com.example.domain.ReleaseEligibilityState.normalizeWire(o.optString("releaseEligibilityState"))
                            } else null
                        )
                    )
                }
            }
            // Guarantee at least 1 unit per work
            val unitsByWork = seasonUnits.groupBy { it.parentWorkId }
            vaultWorks.forEach { w ->
                if (unitsByWork[w.workId].isNullOrEmpty()) {
                    seasonUnits.add(
                        SeasonUnitEntity(
                            unitId = VaultRollupEngine.unitIdFor(w.workId, w.primaryProviderId, w.activeSeasonNumber, w.activePartNumber),
                            parentWorkId = w.workId,
                            providerId = w.primaryProviderId,
                            unitType = SeasonUnitType.fromLegacy(w.mediaType, w.subtype, w.activePartNumber),
                            seasonNumber = w.activeSeasonNumber,
                            partNumber = w.activePartNumber,
                            title = if (w.mediaType == "movie" || w.mediaType == "manga") w.title else "Season ${w.activeSeasonNumber}",
                            watchedCount = w.rolledProgress,
                            totalEpisodes = if (w.mediaType == "movie") 1 else w.rolledTotal,
                            airedCount = w.rolledAiredCount,
                            runtimeMin = w.runtimeMin,
                            airingStatus = w.airingStatus,
                            isOngoing = w.isOngoing,
                            nextAiringAt = w.nextAiringAt,
                            nextAiringEp = w.nextAiringEp,
                            releaseDate = w.releaseDate,
                            unitStatus = w.status,
                            watchCount = w.watchCount,
                            isActive = true,
                            updatedAt = w.updatedAt
                        )
                    )
                }
            }
        } else {
            // Legacy v1 or v2 -> automatic 3-Layer upgrade
            dataObj.optJSONArray("franchises")?.let { arr ->
                val seenKeys = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "").ifBlank { continue }
                    val name = NovaTextUtils.sanitizePlainText(o.optString("name", "")).ifBlank { continue }
                    var key = NovaTextUtils.normalizeTitle(name).ifBlank { id }
                    if (!seenKeys.add(key)) key = "${key}_${id.take(8)}"
                    seenKeys.add(key)
                    val created = o.optLong("createdAt", now)
                    franchiseGroups.add(
                        FranchiseGroupEntity(
                            groupId = id,
                            groupKey = key,
                            name = name,
                            bannerUrl = if (o.isNull("bannerUrl")) null else o.optString("bannerUrl").takeIf { it.isNotBlank() },
                            tmdbCollectionId = null,
                            createdAt = created,
                            updatedAt = created
                        )
                    )
                }
            }

            val itemsArr = dataObj.optJSONArray("items")
                ?: return BackupParseResult.Invalid("Missing items array", code = "malformed")
            val seenComposite = mutableMapOf<String, String>()
            for (i in 0 until itemsArr.length()) {
                val o = itemsArr.optJSONObject(i) ?: continue
                val title = NovaTextUtils.sanitizePlainText(o.optString("title", ""))
                if (title.isEmpty()) continue
                val id = o.optString("id", "").ifBlank { UUID.randomUUID().toString() }
                val source = o.optString("source", "custom").trim().lowercase()
                val mediaType = o.optString("mediaType", "anime").trim().lowercase()
                val storedPid = VaultWorkView.canonicalStoredProviderId(id, source, o.optString("providerId", ""))
                val comp = "$mediaType|$source|$storedPid"
                val existingId = seenComposite[comp]
                if (existingId != null) {
                    remapWorkIds[id] = existingId
                    continue
                }
                seenComposite[comp] = id

                val genresJson = sanitizeJsonArrayOrDefault(o.optString("genresJson", "[]"), "[]")
                val genres = runCatching {
                    val arr = JSONArray(genresJson)
                    List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
                }.getOrDefault(emptyList())
                val originCountry = NovaTextUtils.sanitizePlainText(o.optString("originCountry", ""))
                val totalEpisodes = if (o.isNull("totalEpisodes")) null else o.optInt("totalEpisodes")
                val rawSubtype = o.optString("subtype", "anime_tv")
                val refinedSubtype = ContentClassifierAndRuntimeResolver.classifySubtype(
                    mediaType = mediaType,
                    providerFormat = if (rawSubtype == "anime_movie") "MOVIE" else null,
                    originCountry = originCountry,
                    genres = genres,
                    totalEpisodes = totalEpisodes,
                    source = source
                )
                val season = o.optInt("season", 1).coerceIn(1, 99)
                val episode = o.optInt("episode", 0).coerceAtLeast(0)
                val chapter = o.optInt("chapter", 0).coerceAtLeast(0)
                val volume = o.optInt("volume", 0).coerceAtLeast(0)
                val totalChapters = if (o.isNull("totalChapters")) null else o.optInt("totalChapters")
                val isOngoing = o.optBoolean("isOngoing", false)
                val airingStatus = o.optString("airingStatus", "unknown")
                val rawAired = if (o.isNull("airedCount")) null else o.optInt("airedCount")
                val runtimeMin = o.optInt("runtimeMin", 24).coerceIn(1, 600)
                val status = o.optString("status", "watchlist").lowercase()
                val watchCount = o.optInt("watchCount", 0).coerceAtLeast(0)
                val updatedAt = o.optLong("updatedAt", now)
                val view = VaultWorkView.create(
                    id = id,
                    source = source,
                    providerId = storedPid,
                    mediaType = mediaType,
                    title = title,
                    titleNorm = NovaTextUtils.normalizeTitle(title),
                    altTitlesJson = sanitizeJsonArrayOrDefault(o.optString("altTitlesJson", "[]"), "[]"),
                    status = status,
                    holdReason = o.optString("holdReason", ""),
                    isOngoing = isOngoing,
                    trackingMode = o.optString("trackingMode", "absolute"),
                    season = season,
                    partNumber = 0,
                    episode = episode,
                    totalEpisodes = totalEpisodes,
                    airedCount = VaultRollupEngine.guardAiredCount(
                        rawAired,
                        if (mediaType == "manga") totalChapters else totalEpisodes,
                        isOngoing,
                        airingStatus
                    ),
                    totalSeasons = if (o.isNull("totalSeasons")) null else o.optInt("totalSeasons"),
                    seasonCountsJson = sanitizeJsonObjectOrDefault(o.optString("seasonCountsJson", "{}"), "{}"),
                    chapter = chapter,
                    volume = volume,
                    totalChapters = totalChapters,
                    watchCount = watchCount,
                    runtimeMin = runtimeMin,
                    runtimeSource = o.optString("runtimeSource", "estimated"),
                    runtimeUserOverride = if (o.isNull("runtimeUserOverride")) null else o.optInt("runtimeUserOverride"),
                    subtype = refinedSubtype,
                    originCountry = originCountry,
                    network = NovaTextUtils.sanitizePlainText(o.optString("network", "")),
                    genresJson = genresJson,
                    studio = NovaTextUtils.sanitizePlainText(o.optString("studio", "")),
                    releaseDate = NovaTextUtils.sanitizePlainText(o.optString("releaseDate", "")),
                    airingStatus = airingStatus,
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
                    updatedAt = updatedAt,
                    lastProgressAt = o.optLong("lastProgressAt", now),
                    deletedAt = if (o.isNull("deletedAt")) null else o.optLong("deletedAt"),
                    trashExpiresAt = if (o.isNull("trashExpiresAt")) null else o.optLong("trashExpiresAt"),
                    providerSyncedAt = if (o.isNull("providerSyncedAt")) null else o.optLong("providerSyncedAt"),
                    providerMissing = o.optBoolean("providerMissing", false),
                    lastMetadataCheckAt = o.optLong("lastMetadataCheckAt", 0L).coerceAtLeast(0L),
                    isMetadataVerifiedFinal = o.optBoolean("isMetadataVerifiedFinal", false),
                    metadataLock = o.optBoolean("metadataLock", false)
                )
                vaultWorks.add(view.work)
                seasonUnits.addAll(view.units)
            }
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
                val rawItemId = o.optString("itemId", "")
                val itemId = remapWorkIds[rawItemId] ?: rawItemId
                val tagId = o.optString("tagId", "")
                if (itemId.isNotEmpty() && tagId.isNotEmpty()) itemTags.add(ItemTagEntity(itemId, tagId))
            }
        }

        val links = mutableListOf<ItemLinkEntity>()
        dataObj.optJSONArray("links")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val fromId = remapWorkIds[o.optString("fromItemId", "")] ?: o.optString("fromItemId", "")
                val toId = remapWorkIds[o.optString("toItemId", "")] ?: o.optString("toItemId", "")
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
        } else true
        val notes = mutableListOf<NotePageEntity>()
        if (includesNotes) {
            dataObj.optJSONArray("notes")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val rawItemId = o.optString("itemId", "")
                    val itemId = remapWorkIds[rawItemId] ?: rawItemId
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
                val rawItemId = o.optString("itemId", "")
                val itemId = remapWorkIds[rawItemId] ?: rawItemId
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

        val radarStates = mutableListOf<RadarStateEntity>()
        dataObj.optJSONArray("radarStates")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val rawItemId = o.optString("itemId", "")
                val itemId = remapWorkIds[rawItemId] ?: rawItemId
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

        val mediaRefs = mutableListOf<MediaAssetRefEntity>()
        dataObj.optJSONObject("mediaRefMap")?.let { mapObj ->
            val keys = mapObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val o = mapObj.optJSONObject(key) ?: continue
                val provider = MediaAssetRefKey.normalizeProvider(o.optString("provider", "tmdb"))
                val kind = o.optString("kind", MediaAssetKind.EP_STILL).trim().lowercase()
                val providerWorkId = o.optString("providerWorkId", "").trim()
                if (providerWorkId.isEmpty()) continue
                val seasonNum = if (o.isNull("seasonNumber")) MediaAssetRefKey.NO_SEASON else o.optInt("seasonNumber", MediaAssetRefKey.NO_SEASON)
                val epNum = if (o.isNull("episodeNumber")) MediaAssetRefKey.NO_EPISODE else o.optInt("episodeNumber", MediaAssetRefKey.NO_EPISODE)
                val entityId = if (o.isNull("entityId")) MediaAssetRefKey.NO_ENTITY else o.optString("entityId", "").trim()
                val refId = MediaAssetRefKey.buildRefId(provider, kind, providerWorkId, seasonNum, epNum, entityId)
                val remotePath = if (o.isNull("remotePath")) null else o.optString("remotePath").takeIf {
                    it.isNotBlank() && !it.startsWith("data:image", ignoreCase = true)
                }
                mediaRefs.add(
                    MediaAssetRefEntity(
                        refId = refId,
                        provider = provider,
                        kind = kind,
                        providerWorkId = providerWorkId,
                        seasonNumber = if (seasonNum >= 0) seasonNum else MediaAssetRefKey.NO_SEASON,
                        episodeNumber = if (epNum >= 0) epNum else MediaAssetRefKey.NO_EPISODE,
                        entityId = entityId,
                        remotePath = remotePath,
                        aspectHint = if (o.isNull("aspectHint")) null else o.optString("aspectHint").takeIf { it.isNotBlank() },
                        preferredQualityHint = if (o.isNull("preferredQualityHint")) null else o.optString("preferredQualityHint").takeIf { it.isNotBlank() },
                        checksumOrUpdatedAt = o.optLong("updatedAt", now),
                        localResolvedUrl = null, // Rehydrated device-adaptively after restore
                        lastVerifiedAt = 0L
                    )
                )
            }
        }

        val episodePages = mutableListOf<EpisodeRecapPageEntity>()
        val validWorkIdsForExtras = vaultWorks.map { it.workId }.toSet()
        dataObj.optJSONArray("episodeRecapPages")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val rawWorkId = o.optString("workId", "")
                val workId = remapWorkIds[rawWorkId] ?: rawWorkId
                if (workId !in validWorkIdsForExtras) continue
                val unitId = o.optString("unitId", "").trim()
                if (unitId.isEmpty()) continue
                val storageKey = o.optString("storageKey", "en").trim().lowercase()
                if (storageKey !in setOf("en", "hing", "en_sf", "hing_sf")) continue
                val pageNum = o.optInt("pageUnitNumber", -1)
                if (pageNum < 0) continue
                episodePages.add(
                    EpisodeRecapPageEntity(
                        workId = workId,
                        unitId = unitId,
                        pageUnitNumber = pageNum,
                        storageKey = storageKey,
                        displayLabel = NovaTextUtils.sanitizePlainText(o.optString("displayLabel", "EPISODE $pageNum")),
                        hookTitle = NovaTextUtils.sanitizePlainText(o.optString("hookTitle", "")),
                        prevBridge = NovaTextUtils.sanitizePlainText(o.optString("prevBridge", "")),
                        pulseLinesJson = sanitizeJsonArrayOrDefault(o.optString("pulseLinesJson", "[]"), "[]"),
                        beatsJson = sanitizeJsonArrayOrDefault(o.optString("beatsJson", "[]"), "[]"),
                        entitiesJson = sanitizeJsonArrayOrDefault(o.optString("entitiesJson", "[]"), "[]"),
                        nextUpHook = NovaTextUtils.sanitizePlainText(o.optString("nextUpHook", "")),
                        mediaRefId = if (o.isNull("mediaRefId")) null else o.optString("mediaRefId").takeIf { it.isNotBlank() },
                        isMajorTwist = o.optBoolean("isMajorTwist", false),
                        generationId = o.optLong("generationId", 1L).coerceAtLeast(1L),
                        recapFormatVersion = o.optInt("recapFormatVersion", 3).coerceAtLeast(1),
                        updatedAt = o.optLong("updatedAt", now)
                    )
                )
            }
        }

        val episodeMemories = mutableListOf<EpisodeMemoryEntity>()
        dataObj.optJSONArray("episodeMemories")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val rawWorkId = o.optString("workId", "")
                val workId = remapWorkIds[rawWorkId] ?: rawWorkId
                if (workId !in validWorkIdsForExtras) continue
                val unitId = o.optString("unitId", "").trim()
                if (unitId.isEmpty()) continue
                val pageNum = o.optInt("pageUnitNumber", -1)
                if (pageNum < 0) continue
                episodeMemories.add(
                    EpisodeMemoryEntity(
                        workId = workId,
                        unitId = unitId,
                        pageUnitNumber = pageNum,
                        rating10 = if (o.isNull("rating10")) null else o.optInt("rating10").takeIf { it in 1..10 },
                        reactionTag = if (o.isNull("reactionTag")) null else NovaTextUtils.sanitizePlainText(o.optString("reactionTag", "")).takeIf { it.isNotBlank() },
                        noteText = NovaTextUtils.sanitizePlainText(o.optString("noteText", "")),
                        updatedAt = o.optLong("updatedAt", now)
                    )
                )
            }
        }

        return BackupParseResult.Valid(
            BackupPayload(
                schemaVersion = CURRENT_SCHEMA_VERSION,
                franchiseGroups = franchiseGroups,
                vaultWorks = vaultWorks,
                seasonUnits = seasonUnits,
                tags = tags,
                itemTags = itemTags,
                links = links,
                notes = notes,
                progressLogs = logs,
                ghostMemory = ghosts,
                settings = settings,
                radarStates = radarStates,
                drafts = drafts,
                episodeRecapPages = episodePages,
                episodeMemories = episodeMemories,
                mediaRefMap = mediaRefs.distinctBy { it.refId },
                backupId = backupId,
                isLegacyV1 = isLegacyV1,
                isConvertedFromV2 = isConvertedFromV2,
                isConvertedFromV3 = isConvertedFromV3,
                exportTimeUtc = root.optLong("exportTimeUtc", 0L).takeIf { it > 0L }
                    ?: root.optLong("exportedAt", 0L).coerceAtLeast(0L),
                includesNotes = includesNotes
            )
        )
    }

    /** Per-work merge rule: newest progress timestamp wins (tie -> higher rolled progress; newer deletion wins). */
    fun mergeWork(existing: VaultWorkEntity, incoming: VaultWorkEntity): VaultWorkEntity {
        val existingDel = existing.deletedAt
        val incomingDel = incoming.deletedAt
        if (existingDel != null && incomingDel == null && existingDel > incoming.updatedAt) {
            return existing
        }
        if (incomingDel != null && existingDel == null && incomingDel > existing.updatedAt) {
            return incoming
        }
        return when {
            incoming.lastProgressAt > existing.lastProgressAt -> incoming.copy(workId = existing.workId)
            incoming.lastProgressAt < existing.lastProgressAt -> existing
            incoming.rolledProgress > existing.rolledProgress -> incoming.copy(workId = existing.workId)
            else -> existing
        }
    }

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
