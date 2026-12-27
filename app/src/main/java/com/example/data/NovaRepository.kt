package com.example.data

import android.util.Log
import androidx.room.withTransaction
import com.example.data.local.BackupEngine
import com.example.data.local.BackupParseResult
import com.example.data.local.DraftEntity
import com.example.data.local.GhostMemoryEntity
import com.example.data.local.ItemLinkEntity
import com.example.data.local.ItemTagEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.MetaCacheEntity
import com.example.data.local.NotePageEntity
import com.example.data.local.NovaDao
import com.example.data.local.NovaDatabase
import com.example.data.local.ProgressLogEntity
import com.example.data.local.RadarStateEntity
import com.example.data.local.SettingEntity
import com.example.data.local.SystemLogEntity
import com.example.data.local.TagEntity
import com.example.data.remote.AniListClient
import com.example.data.remote.MangaDexClient
import com.example.data.remote.MangaDexReleaseInfo
import com.example.data.remote.ProviderResult
import com.example.data.remote.TmdbClient
import com.example.data.remote.UnifiedMediaDetails
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.BlueprintCatalogParser
import com.example.domain.CanonicalGenreNormalizer
import com.example.domain.CanonicalMediaMatcher
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.NovaTextUtils
import com.example.domain.PosterUrlUpgrader
import com.example.domain.SmartIdentityEngine
import com.example.domain.StatusAutomationEngine
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryOrderBlueprint
import com.example.domain.TimelineAppendPlan
import com.example.domain.TimelineSyncEngine
import com.example.domain.TodayWatchTimeEngine
import com.example.domain.TrackingEngine
import com.example.data.remote.UnifiedCastMember
import com.example.data.remote.UnifiedRelation
import com.example.domain.CastDiffResult
import com.example.domain.CastSyncEngine
import com.example.domain.FranchiseCrossCheckGate
import com.example.ui.design.ChameleonColor
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

sealed class AddItemOutcome {
    data class Added(val item: MediaItemEntity) : AddItemOutcome()
    data class Duplicate(val existing: MediaItemEntity) : AddItemOutcome()
    data class InTrash(val trashed: MediaItemEntity) : AddItemOutcome()
}

sealed class StatusUpdateOutcome {
    data class Updated(val status: String, val mediaType: String) : StatusUpdateOutcome()
    data class BlockedOngoing(val keptStatus: String, val mediaType: String) : StatusUpdateOutcome()
    data class BlockedUnreleased(val keptStatus: String, val mediaType: String) : StatusUpdateOutcome()
    data object NotFound : StatusUpdateOutcome()
}

sealed class RestoreOutcome {
    data class Restored(
        val mergedCount: Int,
        val addedCount: Int,
        val isLegacyV1: Boolean = false,
        val settingsApplied: Int = 0
    ) : RestoreOutcome()
    data class Invalid(val message: String) : RestoreOutcome()
}

data class SyncSummaryOutcome(
    val item: MediaItemEntity?,
    val quarantined: Boolean = false
)

/**
 * Unified local-first repository connecting Room, AniList, and optional TMDB.
 * Every UI action writes locally first so the Vault always works offline.
 */
class NovaRepository(
    private val db: NovaDatabase,
    private val dao: NovaDao = db.novaDao(),
    val aniList: AniListClient = AniListClient(),
    val tmdb: TmdbClient = TmdbClient(),
    val mangaDex: MangaDexClient = MangaDexClient()
) {
    val activeItems: Flow<List<MediaItemEntity>> = dao.observeActiveItems()
    val trashItems: Flow<List<MediaItemEntity>> = dao.observeTrashItems()
    val tags: Flow<List<TagEntity>> = dao.observeTags()
    val itemTags: Flow<List<ItemTagEntity>> = dao.observeItemTags()
    val links: Flow<List<ItemLinkEntity>> = dao.observeAllLinks()
    val progressLogs: Flow<List<ProgressLogEntity>> = dao.observeProgressLogs()
    val systemLogs: Flow<List<SystemLogEntity>> = dao.observeSystemLogs()
    val settings: Flow<List<SettingEntity>> = dao.observeSettings()
    private val singleFlight = SingleFlightCoordinator()

    fun observeItem(id: String): Flow<MediaItemEntity?> = dao.observeItemById(id)
    fun observeNotes(itemId: String): Flow<List<NotePageEntity>> = dao.observeNotesForItem(itemId)
    fun observeManualNotes(itemId: String): Flow<List<NotePageEntity>> = dao.observeManualNotesForItem(itemId)
    fun observeAiNotes(itemId: String, language: String): Flow<List<NotePageEntity>> =
        dao.observeAiNotesForItemAndLanguage(itemId, language)
    suspend fun getAiNotes(itemId: String, language: String): List<NotePageEntity> =
        dao.getAiNotesForItemAndLanguage(itemId, language)
    fun observeLinksForItem(itemId: String): Flow<List<ItemLinkEntity>> = dao.observeLinksForItem(itemId)

    /**
     * Fetches verified episode titles/overviews strictly capped at [maxEp] for AI recap grounding.
     * Falls back cleanly to local synopsis when offline or provider is unavailable.
     */
    suspend fun fetchVerifiedRecapContext(
        item: MediaItemEntity,
        maxEp: Int
    ): com.example.data.remote.VerifiedRecapContext {
        val fallback = com.example.data.remote.VerifiedRecapContext(
            providerTitle = item.title,
            seriesSynopsis = item.synopsis,
            episodes = emptyList()
        )
        val normSrc = item.source.trim().lowercase()
        val pid = item.providerId.trim()
        if (pid.isBlank() || normSrc == "custom") return fallback
        val result = when (normSrc) {
            "anilist" -> aniList.fetchVerifiedEpisodesUpTo(pid, item.mediaType, maxEp)
            "tmdb" -> tmdb.fetchVerifiedEpisodesUpTo(pid, item.mediaType, item.season, maxEp)
            else -> return fallback
        }
        return when (result) {
            is ProviderResult.Success -> {
                val ctx = result.data
                ctx.copy(
                    providerTitle = ctx.providerTitle.ifBlank { item.title },
                    seriesSynopsis = ctx.seriesSynopsis.ifBlank { item.synopsis }
                )
            }
            is ProviderResult.Error -> fallback
        }
    }

    /** Deduplicated lightweight schedule fetch for radar checks (no cast/images/relations payload). */
    suspend fun fetchScheduleLightCoalesced(
        source: String,
        providerId: String,
        mediaType: String
    ): ProviderResult<com.example.data.remote.LightweightAiringSchedule> {
        val normSrc = source.trim().lowercase()
        val cleanId = providerId.trim()
        if (cleanId.isBlank()) return ProviderResult.Error("anomaly", "Missing provider ID")
        return singleFlight.run("sched_light:$normSrc:$cleanId") {
            when (normSrc) {
                "anilist" -> aniList.fetchScheduleLight(cleanId, mediaType)
                "tmdb" -> tmdb.fetchScheduleLight(cleanId, mediaType)
                else -> ProviderResult.Error("unsupported", "Schedule lookup unsupported for $normSrc")
            }
        }
    }

    /** Hidden startup janitor (Blueprint 3.2, D-22): purges expired Trash, meta cache, read logs, stale alert keys, orphans. */
    suspend fun runStartupJanitor() {
        val now = NovaTextUtils.utcNowMs()
        dao.purgeExpiredTrash(now)
        dao.deleteOrphanProgressLogs()
        dao.purgeExpiredMetaCache(now)
        dao.purgeOldReadLogs(now - 7L * 86_400_000L)
        purgeStaleOngoingAlertKeys(now)
        dao.sweepOrphanTags()
        sanitizeExistingVaultItems(now)
        backfillSmartTagsIfNeeded()
        applyAutoPauseIfEnabled(now)
    }

    /** Purges ongoing_alert:* dedup keys older than 30 days to prevent unbounded settings table growth. */
    private suspend fun purgeStaleOngoingAlertKeys(nowMs: Long) {
        val cutoffDay = com.example.domain.MediaTerminology.todayIsoDate(nowMs - 30L * 86_400_000L)
        val rows = dao.getSettingsByPrefix("ongoing_alert:")
        for (row in rows) {
            val dayTag = row.key.substringAfterLast(':')
            if (dayTag.length == 10 && dayTag[4] == '-' && dayTag[7] == '-' && dayTag < cutoffDay) {
                dao.deleteSettingByKey(row.key)
            }
        }
    }

    /**
     * Runs smart-tag backfill once per tag-backfill version using in-memory batch maps
     * instead of N+1 per-item SQLite queries on every cold start.
     */
    private suspend fun backfillSmartTagsIfNeeded(catalog: StoryBlueprintCatalog? = null) {
        val currentVer = dao.getSetting(KEY_SMART_TAG_BACKFILL_VER)?.toIntOrNull() ?: 0
        if (currentVer >= TARGET_SMART_TAG_BACKFILL_VER) return
        backfillSmartTagsSilently(catalog)
        dao.upsertSetting(SettingEntity(KEY_SMART_TAG_BACKFILL_VER, TARGET_SMART_TAG_BACKFILL_VER.toString()))
    }

    private suspend fun backfillSmartTagsSilently(catalog: StoryBlueprintCatalog? = null) {
        val items = dao.getAllActiveItems()
        if (items.isEmpty()) return
        val existingTagsByLower = dao.getAllTags().associateBy { it.name.lowercase() }.toMutableMap()
        val existingLinksByItem = dao.getAllItemTags()
            .groupBy({ it.itemId }, { it.tagId })
            .mapValues { it.value.toMutableSet() }
            .toMutableMap()
        val now = NovaTextUtils.utcNowMs()
        db.withTransaction {
            for (item in items) {
                val identity = SmartIdentityEngine.resolveForItem(item, catalog)
                if (identity.autoTagNames.isEmpty()) continue
                val attached = existingLinksByItem.getOrPut(item.id) { mutableSetOf() }
                for (raw in identity.autoTagNames) {
                    for (cleanRaw in CanonicalGenreNormalizer.expandAndNormalizeTagName(NovaTextUtils.sanitizePlainText(raw), allowFormatNames = false)) {
                        val clean = cleanRaw.trim()
                        if (clean.isEmpty() ||
                            CanonicalGenreNormalizer.isFormatTagName(clean) ||
                            CanonicalGenreNormalizer.isLegacyNicknameTag(clean)
                        ) continue
                        val visual = SmartIdentityEngine.resolveTagVisual(clean)
                        if (visual.isFranchiseTag) continue
                        val keyLower = clean.lowercase()
                        val tag = existingTagsByLower[keyLower] ?: TagEntity(
                            id = UUID.randomUUID().toString(),
                            name = clean,
                            colorHex = ChameleonColor.tagColorHex(clean),
                            createdAt = now
                        ).also {
                            dao.upsertTag(it)
                            existingTagsByLower[keyLower] = it
                        }
                        if (attached.add(tag.id)) {
                            dao.attachTag(ItemTagEntity(item.id, tag.id))
                        }
                    }
                }
            }
        }
    }

    /**
     * One-time idempotent migration that:
     * 1. Removes auto-injected format tags (Cinema, Series, Anime, Manga) from the tag cloud.
     * 2. Removes legacy hardcoded franchise nickname tags (e.g., Multiverse, Galactic, One Ring).
     * 3. Splits compound genres (e.g., Sci-Fi & Fantasy -> Sci-Fi + Fantasy) and merges synonyms
     *    (e.g., Science Fiction / Sci-fi -> Sci-Fi) while remapping all item_tags safely.
     * 4. Re-attaches canonical normalized genres for active items without duplicating rows.
     */
    suspend fun normalizeLegacyTagsIfNeeded(
        catalog: StoryBlueprintCatalog? = null,
        force: Boolean = false
    ) {
        val currentVer = dao.getSetting(KEY_TAG_SCHEMA_VER)?.toIntOrNull() ?: 0
        if (!force && currentVer >= TARGET_TAG_SCHEMA_VER) return

        val now = NovaTextUtils.utcNowMs()
        val userTagNamesLower = getUserCreatedTagNamesLower()
        db.withTransaction {
            val allTags = dao.getAllTags()
            val canonicalTagByLower = allTags
                .filterNot {
                    CanonicalGenreNormalizer.isFormatTagName(it.name) ||
                        (CanonicalGenreNormalizer.isLegacyNicknameTag(it.name) && it.name.lowercase() !in userTagNamesLower)
                }
                .associateBy { it.name.lowercase() }
                .toMutableMap()

            for (tag in allTags) {
                val rawName = tag.name.trim()
                val isUserTag = rawName.lowercase() in userTagNamesLower
                if (CanonicalGenreNormalizer.isFormatTagName(rawName) ||
                    (CanonicalGenreNormalizer.isLegacyNicknameTag(rawName) && !isUserTag)
                ) {
                    dao.deleteItemTagsByTagId(tag.id)
                    dao.deleteTagById(tag.id)
                    canonicalTagByLower.remove(rawName.lowercase())
                    continue
                }

                val expanded = CanonicalGenreNormalizer.expandAndNormalizeTagName(rawName, allowFormatNames = false)
                if (expanded.isEmpty()) {
                    dao.deleteItemTagsByTagId(tag.id)
                    dao.deleteTagById(tag.id)
                    continue
                }

                val exactSingleMatch = expanded.size == 1 && expanded.first() == rawName
                if (exactSingleMatch) continue

                val linkedItemIds = dao.getItemIdsForTag(tag.id)
                for (targetName in expanded) {
                    val keyLower = targetName.lowercase()
                    val existing = canonicalTagByLower[keyLower] ?: dao.findTagByName(targetName)
                    val targetTag = if (existing != null) {
                        existing
                    } else {
                        val visual = SmartIdentityEngine.resolveTagVisual(targetName)
                        TagEntity(
                            id = UUID.randomUUID().toString(),
                            name = targetName,
                            colorHex = if (visual.isFranchiseTag) visual.accentHex else ChameleonColor.tagColorHex(targetName),
                            createdAt = now
                        ).also { dao.upsertTag(it) }
                    }
                    canonicalTagByLower[keyLower] = targetTag
                    linkedItemIds.forEach { itemId ->
                        if (targetTag.id != tag.id) {
                            dao.attachTag(ItemTagEntity(itemId, targetTag.id))
                        }
                    }
                }
                val keptSelf = expanded.any { it.equals(rawName, ignoreCase = true) && canonicalTagByLower[it.lowercase()]?.id == tag.id }
                if (!keptSelf) {
                    dao.deleteItemTagsByTagId(tag.id)
                    dao.deleteTagById(tag.id)
                    canonicalTagByLower.remove(rawName.lowercase())
                }
            }

            // Re-run canonical smart tagging so every title carries all normalized genres
            backfillSmartTagsSilently(catalog)
            dao.sweepOrphanTags()
            dao.upsertSetting(SettingEntity(KEY_TAG_SCHEMA_VER, TARGET_TAG_SCHEMA_VER.toString()))
        }
    }

    suspend fun attachSmartTagsSilently(
        item: MediaItemEntity,
        blueprintCatalog: StoryBlueprintCatalog? = null
    ) {
        val identity = SmartIdentityEngine.resolveForItem(item, blueprintCatalog)
        if (identity.autoTagNames.isEmpty()) return
        val existingIds = dao.getTagIdsForItem(item.id).toSet()
        val now = NovaTextUtils.utcNowMs()
        for (raw in identity.autoTagNames) {
            for (cleanRaw in CanonicalGenreNormalizer.expandAndNormalizeTagName(NovaTextUtils.sanitizePlainText(raw), allowFormatNames = false)) {
                val clean = cleanRaw.trim()
                if (clean.isEmpty() ||
                    CanonicalGenreNormalizer.isFormatTagName(clean) ||
                    CanonicalGenreNormalizer.isLegacyNicknameTag(clean)
                ) continue
                val visual = SmartIdentityEngine.resolveTagVisual(clean)
                if (visual.isFranchiseTag) continue
                val existingTag = dao.findTagByName(clean)
                val tag = existingTag ?: TagEntity(
                    id = UUID.randomUUID().toString(),
                    name = clean,
                    colorHex = ChameleonColor.tagColorHex(clean),
                    createdAt = now
                ).also { dao.upsertTag(it) }
                if (tag.id !in existingIds) {
                    dao.attachTag(ItemTagEntity(item.id, tag.id))
                }
            }
        }
    }

    /**
     * Lightweight sanitization check ensuring previously misclassified Vault items
     * (e.g., an anime movie mistakenly saved as manga or with unclamped runtime) self-heal cleanly.
     */
    private suspend fun sanitizeExistingVaultItems(now: Long) {
        val items = dao.getAllActiveItems()
        for (item in items) {
            val normalizedType = when {
                item.subtype.equals("anime_movie", ignoreCase = true) ||
                    item.subtype.equals("movie", ignoreCase = true) -> "movie"
                item.mediaType.lowercase() !in setOf("anime", "manga", "series", "movie") ->
                    ContentClassifierAndRuntimeResolver.resolveMediaType(
                        source = item.source,
                        rawType = item.mediaType,
                        durationMin = item.runtimeMin.takeIf { it >= 45 && item.totalChapters == null }
                    )
                else -> item.mediaType.lowercase()
            }
            val itemUnreleased = TrackingEngine.isUnreleased(
                airingStatus = item.airingStatus,
                isOngoing = item.isOngoing,
                airedCount = item.airedCount,
                total = if (normalizedType == "manga") item.totalChapters else item.totalEpisodes,
                releaseDate = item.releaseDate
            )
            // Vault protection: startup sanitization must NEVER silently clamp down user-logged
            // non-movie episode/chapter counts when provider counts lag or are stale.
            val safeEpisode = when {
                itemUnreleased -> 0
                normalizedType == "movie" && item.runtimeMin > 0 ->
                    ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(item.episode, item.runtimeMin)
                else -> item.episode.coerceAtLeast(0)
            }
            val safeChapter = when {
                itemUnreleased -> 0
                normalizedType == "manga" -> item.chapter.coerceAtLeast(0)
                else -> 0
            }
            val fixedStatus = when {
                itemUnreleased -> "watchlist"
                normalizedType == "movie" && item.runtimeMin > 0 && safeEpisode >= item.runtimeMin -> "completed"
                else -> item.status
            }
            val fixedWatchCount = if (itemUnreleased) 0 else if (fixedStatus == "completed" && normalizedType == "movie") item.watchCount.coerceAtLeast(1) else item.watchCount
            val derivedVideoAired = if (normalizedType == "anime" || normalizedType == "series") {
                TrackingEngine.effectiveAiredCount(item.airedCount, item.nextAiringEp, item.isOngoing)
            } else null
            val airedChanged = derivedVideoAired != null && derivedVideoAired != item.airedCount
            if (normalizedType != item.mediaType || safeEpisode != item.episode || safeChapter != item.chapter || fixedStatus != item.status || fixedWatchCount != item.watchCount || airedChanged) {
                val fixed = if (normalizedType == "movie") {
                    item.copy(
                        mediaType = "movie",
                        chapter = 0,
                        volume = 0,
                        totalChapters = null,
                        episode = safeEpisode,
                        totalEpisodes = 1,
                        status = fixedStatus,
                        watchCount = fixedWatchCount,
                        updatedAt = now
                    )
                } else {
                    item.copy(
                        mediaType = normalizedType,
                        status = fixedStatus,
                        episode = safeEpisode,
                        chapter = safeChapter,
                        watchCount = fixedWatchCount,
                        airedCount = if (normalizedType == "manga") item.airedCount else (derivedVideoAired ?: item.airedCount),
                        updatedAt = now
                    )
                }
                dao.updateItem(fixed)
            }
        }
    }

    /**
     * Authoritative sync when remote details refresh for a tracked Vault item.
     * Repairs misclassified media types & refreshes non-overridden provider runtimes without losing progress.
     */
    suspend fun syncItemFromProviderSummary(
        itemId: String,
        summary: UnifiedMediaSummary,
        explicitAiredCount: Int? = null,
        remoteDetails: UnifiedMediaDetails? = null
    ): MediaItemEntity? = syncItemFromProviderSummaryWithOutcome(
        itemId = itemId,
        summary = summary,
        explicitAiredCount = explicitAiredCount,
        remoteDetails = remoteDetails
    ).item

    /**
     * Authoritative sync returning a distinct quarantined flag so background workers never
     * advance radar state or fire notifications for blocked/mismatched provider payloads.
     */
    suspend fun syncItemFromProviderSummaryWithOutcome(
        itemId: String,
        summary: UnifiedMediaSummary,
        explicitAiredCount: Int? = null,
        remoteDetails: UnifiedMediaDetails? = null
    ): SyncSummaryOutcome {
        val existing = dao.getItemById(itemId) ?: return SyncSummaryOutcome(null)
        val existingAltsForCheck = parseJsonStringList(existing.altTitlesJson)
        val identityCheck = com.example.domain.IdentityIntegrityGate.verifyProviderMatch(
            expectedTitle = existing.title,
            expectedMediaType = existing.mediaType,
            expectedReleaseDate = existing.releaseDate,
            expectedAltTitles = existingAltsForCheck,
            candidate = summary
        )
        val cKey = CanonicalMediaMatcher.canonicalKey(existing.source, existing.providerId)
        val qSettingKey = com.example.domain.IdentityIntegrityGate.QUARANTINE_SETTING_PREFIX + cKey
        if (!identityCheck.isVerified) {
            val now = NovaTextUtils.utcNowMs()
            val prevRecord = com.example.domain.QuarantineRecord.fromJson(dao.getSetting(qSettingKey))
            val catalogVer = dao.getSetting(KEY_LAST_HEALED_CATALOG_VER)?.toIntOrNull() ?: 1
            val nextRecord = com.example.domain.QuarantineRecord(
                canonicalKey = cKey,
                expectedTitle = existing.title,
                receivedTitle = summary.title,
                reason = identityCheck.reason?.name ?: "MISMATCH",
                detectedAtMs = prevRecord?.detectedAtMs ?: now,
                catalogVersion = catalogVer,
                recheckAttempts = prevRecord?.recheckAttempts ?: 0,
                lastRecheckAtMs = now
            )
            dao.upsertSetting(SettingEntity(qSettingKey, nextRecord.toJson()))
            logSystemHealth(
                category = "integrity",
                title = "Blocked Wrong Title Match",
                humanText = "Blocked '${summary.title}' from overwriting '${existing.title}' ($cKey). Overwrite quarantined for automatic background re-check.",
                rawDetails = identityCheck.detail
            )
            return SyncSummaryOutcome(existing, quarantined = true)
        } else if (dao.getSetting(qSettingKey) != null) {
            dao.upsertSetting(SettingEntity(qSettingKey, ""))
        }
        val authoritativeType = ContentClassifierAndRuntimeResolver.resolveMediaType(
            source = summary.source,
            rawType = summary.mediaType,
            rawFormat = summary.providerFormat,
            durationMin = summary.runtimeMin,
            fallbackMediaType = existing.mediaType
        )
        val resolved = ContentClassifierAndRuntimeResolver.resolve(
            mediaType = authoritativeType,
            providerFormat = summary.providerFormat,
            originCountry = summary.originCountry ?: existing.originCountry,
            network = existing.network,
            genres = summary.genres.ifEmpty { parseJsonStringList(existing.genresJson) },
            totalEpisodes = summary.totalEpisodes ?: existing.totalEpisodes,
            providerRuntimeMin = summary.runtimeMin ?: existing.runtimeMin.takeIf { existing.runtimeSource == "provider" },
            userOverrideMin = existing.runtimeUserOverride,
            source = summary.source
        )
        val nextAiredCount = when (authoritativeType) {
            "movie" -> existing.airedCount
            "manga" -> explicitAiredCount?.takeIf { it > 0 }
                ?: summary.totalChapters?.takeIf { it > 0 }
                ?: existing.airedCount?.takeIf { it > 0 }
            else -> explicitAiredCount?.takeIf { it > 0 }
                ?: summary.nextAiringEp?.takeIf { it > 1 }?.minus(1)
                ?: if (summary.isOngoing) existing.airedCount?.takeIf { it > 0 } else existing.airedCount
        }
        val effectiveSyncCap = TrackingEngine.effectiveProgressCap(
            mediaType = authoritativeType,
            airedCount = nextAiredCount,
            nextAiringEp = summary.nextAiringEp,
            total = if (authoritativeType == "manga") (summary.totalChapters ?: existing.totalChapters) else (summary.totalEpisodes ?: existing.totalEpisodes),
            isOngoing = summary.isOngoing
        )
        // Vault protection: background syncs must NEVER silently clamp down user-logged progress
        // when a transient or partial provider response reports a lower episode/chapter count.
        val clampedNonMovieEpisode = existing.episode.coerceAtLeast(0)
        val clampedChapter = existing.chapter.coerceAtLeast(0)

        val effectiveAiringStatus = if (summary.airingStatus != "unknown") summary.airingStatus else existing.airingStatus
        val effectiveReleaseDate = summary.releaseDate.ifBlank { existing.releaseDate }
        val effectiveIsOngoing = when {
            summary.isOngoing -> true
            summary.airingStatus != "unknown" -> false
            else -> existing.isOngoing
        }
        val effectiveNextAiringAt = summary.nextAiringAtUtcMs ?: existing.nextAiringAt
        val effectiveNextAiringEp = summary.nextAiringEp ?: existing.nextAiringEp
        val syncUnreleased = TrackingEngine.isUnreleased(
            airingStatus = effectiveAiringStatus,
            isOngoing = effectiveIsOngoing,
            airedCount = nextAiredCount,
            total = if (authoritativeType == "manga") (summary.totalChapters ?: existing.totalChapters) else (summary.totalEpisodes ?: existing.totalEpisodes),
            releaseDate = effectiveReleaseDate
        )
        val safeClampedEpisode = if (syncUnreleased) 0 else clampedNonMovieEpisode
        val safeClampedChapter = if (syncUnreleased) 0 else clampedChapter

        val typeChanged = !existing.mediaType.equals(authoritativeType, ignoreCase = true)
        val runtimeChanged = existing.runtimeMin != resolved.runtimeMin || existing.runtimeSource != resolved.runtimeSource
        val subtypeChanged = existing.subtype != resolved.subtype
        val totalChanged = (authoritativeType == "manga" && summary.totalChapters != null && summary.totalChapters != existing.totalChapters) ||
            (authoritativeType != "manga" && summary.totalEpisodes != null && summary.totalEpisodes != existing.totalEpisodes)
        val statusMustReset = syncUnreleased && existing.status != "watchlist"
        val airingChanged = (summary.airingStatus != "unknown" && summary.airingStatus != existing.airingStatus) ||
            effectiveIsOngoing != existing.isOngoing ||
            effectiveNextAiringAt != existing.nextAiringAt ||
            effectiveNextAiringEp != existing.nextAiringEp ||
            effectiveReleaseDate != existing.releaseDate ||
            nextAiredCount != existing.airedCount ||
            safeClampedEpisode != existing.episode ||
            safeClampedChapter != existing.chapter ||
            statusMustReset

        // Safe anime-only title upgrade: promote official or harmonized English title & preserve Romaji in altTitles
        val hasAuthoritativeEnglish = authoritativeType == "anime" &&
            existing.source != "custom" &&
            summary.title.isNotBlank() &&
            (
                !summary.englishTitle.isNullOrBlank() ||
                    (!summary.romajiTitle.isNullOrBlank() && !summary.title.equals(summary.romajiTitle, ignoreCase = true))
            )
        val nextTitle = if (hasAuthoritativeEnglish && !summary.title.equals(existing.title, ignoreCase = false)) {
            summary.title
        } else {
            existing.title
        }
        val titleChanged = nextTitle != existing.title
        val existingAlts = parseJsonStringList(existing.altTitlesJson)
        val mergedAlts = if (titleChanged || (authoritativeType == "anime" && !summary.romajiTitle.isNullOrBlank())) {
            (existingAlts + listOfNotNull(
                existing.title.takeIf { titleChanged },
                summary.romajiTitle
            ) + summary.altTitles)
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.equals(nextTitle, ignoreCase = true) }
                .distinct()
        } else {
            existingAlts
        }
        val nextAltTitlesJson = JSONArray(mergedAlts).toString()
        val altsChanged = nextAltTitlesJson != existing.altTitlesJson

        val encodedSeasonsJson = remoteDetails?.seasons
            ?.takeIf { it.isNotEmpty() }
            ?.let { com.example.domain.SeasonMetadataCodec.encode(it) }
        val nextSeasonCountsJson = encodedSeasonsJson ?: existing.seasonCountsJson
        val seasonCountsChanged = nextSeasonCountsJson != existing.seasonCountsJson

        val nextTotalSeasons = remoteDetails?.totalSeasons
            ?: remoteDetails?.seasons?.count { it.seasonNumber > 0 }?.takeIf { it > 0 }
            ?: summary.seasonCount
            ?: existing.totalSeasons
        val totalSeasonsChanged = nextTotalSeasons != existing.totalSeasons

        val perSeasonBounds = if (authoritativeType == "series" && nextSeasonCountsJson != "{}") {
            com.example.domain.SeasonMetadataCodec.resolveBounds(
                requestedSeason = existing.season,
                storedTotalSeasons = nextTotalSeasons,
                storedSeasonCountsJson = nextSeasonCountsJson,
                storedTotalEpisodes = summary.totalEpisodes ?: existing.totalEpisodes,
                storedAiringStatus = effectiveAiringStatus,
                remoteSeasons = remoteDetails?.seasons.orEmpty()
            )
        } else null
        val authoritativeTotalEpisodes = when {
            authoritativeType == "movie" -> 1
            authoritativeType == "manga" -> null
            perSeasonBounds?.selectedSeasonEpisodes != null -> perSeasonBounds.selectedSeasonEpisodes
            else -> summary.totalEpisodes ?: existing.totalEpisodes
        }
        val effectiveTotalChanged = totalChanged ||
            (authoritativeType != "manga" && authoritativeTotalEpisodes != null && authoritativeTotalEpisodes != existing.totalEpisodes)

        val nextPosterUrl = existing.posterUrl?.takeIf { it.isNotBlank() } ?: summary.posterUrl?.takeIf { it.isNotBlank() }
        val existingRealBackdrop = existing.backdropUrl?.takeIf { it.isNotBlank() && it != existing.posterUrl && !it.contains("/cover/", ignoreCase = true) }
        val summaryRealBackdrop = summary.backdropUrl?.takeIf { it.isNotBlank() && it != summary.posterUrl && !it.contains("/cover/", ignoreCase = true) }
        val nextBackdropUrl = existingRealBackdrop ?: summaryRealBackdrop ?: existing.backdropUrl?.takeIf { it.isNotBlank() }
        val artworkChanged = (nextPosterUrl != existing.posterUrl && !nextPosterUrl.isNullOrBlank()) ||
            (nextBackdropUrl != existing.backdropUrl && !nextBackdropUrl.isNullOrBlank())

        if (!typeChanged && !runtimeChanged && !subtypeChanged && !effectiveTotalChanged && !airingChanged && !titleChanged && !altsChanged && !seasonCountsChanged && !totalSeasonsChanged && !artworkChanged) {
            return SyncSummaryOutcome(existing)
        }

        val now = NovaTextUtils.utcNowMs()
        val updated = if (authoritativeType == "movie") {
            val clampedMinutes = if (syncUnreleased) 0 else ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(
                if (typeChanged && existing.status == "completed") resolved.runtimeMin else existing.episode,
                resolved.runtimeMin
            )
            val nextStatus = when {
                syncUnreleased -> "watchlist"
                resolved.runtimeMin > 0 && clampedMinutes >= resolved.runtimeMin -> "completed"
                clampedMinutes > 0 && existing.status == "watchlist" -> "watching"
                else -> existing.status
            }
            existing.copy(
                mediaType = "movie",
                subtype = resolved.subtype,
                runtimeMin = resolved.runtimeMin,
                runtimeSource = resolved.runtimeSource,
                episode = clampedMinutes,
                totalEpisodes = 1,
                chapter = 0,
                volume = 0,
                totalChapters = null,
                status = nextStatus,
                watchCount = if (syncUnreleased) 0 else if (nextStatus == "completed") existing.watchCount.coerceAtLeast(1) else existing.watchCount,
                airingStatus = effectiveAiringStatus,
                isOngoing = false,
                originCountry = summary.originCountry?.takeIf { it.isNotBlank() } ?: existing.originCountry,
                genresJson = if (summary.genres.isNotEmpty()) JSONArray(summary.genres).toString() else existing.genresJson,
                posterUrl = nextPosterUrl,
                backdropUrl = nextBackdropUrl,
                posterKind = if (!nextPosterUrl.isNullOrBlank() && existing.posterKind == "generated") "provider" else existing.posterKind,
                providerSyncedAt = now,
                updatedAt = now
            )
        } else {
            existing.copy(
                title = nextTitle,
                titleNorm = if (titleChanged) NovaTextUtils.normalizeTitle(nextTitle) else existing.titleNorm,
                altTitlesJson = nextAltTitlesJson,
                mediaType = authoritativeType,
                subtype = resolved.subtype,
                runtimeMin = resolved.runtimeMin,
                runtimeSource = resolved.runtimeSource,
                status = if (syncUnreleased) "watchlist" else existing.status,
                episode = safeClampedEpisode,
                chapter = safeClampedChapter,
                totalEpisodes = authoritativeTotalEpisodes,
                totalSeasons = nextTotalSeasons,
                seasonCountsJson = nextSeasonCountsJson,
                totalChapters = if (authoritativeType == "manga") (summary.totalChapters ?: existing.totalChapters) else null,
                airingStatus = effectiveAiringStatus,
                isOngoing = effectiveIsOngoing,
                releaseDate = effectiveReleaseDate,
                airedCount = nextAiredCount,
                nextAiringAt = effectiveNextAiringAt,
                nextAiringEp = effectiveNextAiringEp,
                originCountry = summary.originCountry?.takeIf { it.isNotBlank() } ?: existing.originCountry,
                genresJson = if (summary.genres.isNotEmpty()) JSONArray(summary.genres).toString() else existing.genresJson,
                posterUrl = nextPosterUrl,
                backdropUrl = nextBackdropUrl,
                posterKind = if (!nextPosterUrl.isNullOrBlank() && existing.posterKind == "generated") "provider" else existing.posterKind,
                providerSyncedAt = now,
                updatedAt = now
            )
        }
        dao.updateItem(updated)
        attachSmartTagsSilently(updated)
        return SyncSummaryOutcome(updated)
    }

    private suspend fun applyAutoPauseIfEnabled(now: Long) {
        runInactivityLifecycleSweep(now)
    }

    /**
     * Evaluates every active item individually against the confirmed lifecycle rules:
     * - Ongoing / currently airing / unreleased titles are strictly EXEMPT.
     * - Finished / fixed-total entries (including movies):
     *   Watchlist -> On Hold at 90d idle, Dropped at 150d idle.
     *   Watching  -> On Hold at 45d idle, Dropped at 150d idle.
     *   On Hold   -> Dropped at 150d idle.
     */
    suspend fun runInactivityLifecycleSweep(now: Long = NovaTextUtils.utcNowMs(), force: Boolean = false): Int {
        val autoPauseOn = dao.getSetting(KEY_AUTOPAUSE_ON)?.toBooleanStrictOrNull() ?: true
        if (!autoPauseOn) return 0
        if (!force) {
            val lastSweep = dao.getSetting(KEY_LAST_AUTO_SWEEP_AT)?.toLongOrNull() ?: 0L
            if (lastSweep > 0L && (now - lastSweep) < AUTO_SWEEP_DEDUP_MS) {
                return 0
            }
        }
        dao.upsertSetting(SettingEntity(KEY_LAST_AUTO_SWEEP_AT, now.toString()))
        val items = dao.getAllActiveItems()
        var movedCount = 0
        for (item in items) {
            val decision = StatusAutomationEngine.evaluateLifecycleTransition(
                status = item.status,
                holdReason = item.holdReason,
                mediaType = item.mediaType,
                isOngoing = item.isOngoing,
                airingStatus = item.airingStatus,
                lastProgressAtUtc = item.lastProgressAt,
                createdAtUtc = item.createdAt,
                autoPauseEnabled = true,
                airedCount = item.airedCount,
                total = item.primaryTotal,
                releaseDate = item.releaseDate,
                nowUtcMs = now
            ) ?: continue
            dao.updateItem(
                item.copy(
                    status = decision.nextStatus,
                    holdReason = decision.holdReason,
                    updatedAt = now
                )
            )
            movedCount++
        }
        return movedCount
    }

    /**
     * Safely stamps missing `franchise_id` values from curated blueprints without altering
     * user status, progress, or deleting any Vault records.
     */
    suspend fun backfillMissingFranchiseIds(catalog: StoryBlueprintCatalog): Int {
        if (catalog.blueprints.isEmpty()) return 0
        val items = dao.getAllActiveItems()
        var stamped = 0
        for (item in items) {
            val resolvedKey = catalog.findForProvider(
                source = item.source,
                providerId = item.providerId,
                franchiseKey = item.franchiseId,
                title = item.title
            )?.key ?: continue
            val current = item.franchiseId?.trim()?.lowercase().orEmpty()
            if (current != resolvedKey.lowercase() && (current.isBlank() || current == "marvel")) {
                dao.updateItem(item.copy(franchiseId = resolvedKey))
                stamped++
            }
        }
        return stamped
    }

    suspend fun getItemById(id: String): MediaItemEntity? = dao.getItemById(id)

    suspend fun getSetting(key: String, default: String): String = dao.getSetting(key) ?: default
    suspend fun setSetting(key: String, value: String) = dao.upsertSetting(SettingEntity(key, value))

    suspend fun hasCompletedFirstLaunch(): Boolean = getSetting(KEY_FIRST_LAUNCH_DONE, "false") == "true"
    suspend fun markFirstLaunchDone() = setSetting(KEY_FIRST_LAUNCH_DONE, "true")

    suspend fun getDraft(key: String = "plus_sheet"): DraftEntity? = dao.getDraft(key)
    suspend fun saveDraft(fieldsJson: String, imagePath: String? = null, key: String = "plus_sheet") {
        dao.upsertDraft(DraftEntity(key, fieldsJson, imagePath, NovaTextUtils.utcNowMs()))
    }
    suspend fun clearDraft(key: String = "plus_sheet") = dao.deleteDraft(key)

    /** Add or deduplicate a provider/custom item (Blueprint 3.5, D-01..D-03, Ghost Memory). */
    suspend fun addItem(item: MediaItemEntity, tagNames: List<String> = emptyList()): AddItemOutcome {
        val normSource = item.source.lowercase().trim()
        val normProviderId = item.providerId.trim()
        val canonicalItem = item.copy(source = normSource, providerId = normProviderId)
        if (normProviderId.isNotBlank()) {
            dao.findActiveByProviderAndType(normSource, normProviderId, canonicalItem.mediaType)?.let { return AddItemOutcome.Duplicate(it) }
            dao.findTrashedByProviderAndType(normSource, normProviderId, canonicalItem.mediaType)?.let { return AddItemOutcome.InTrash(it) }
            val activeSameType = dao.getAllActiveItems().filter { it.mediaType.equals(canonicalItem.mediaType, ignoreCase = true) }
            CanonicalMediaMatcher.findExactTypeMatch(
                activeItems = activeSameType,
                mediaType = canonicalItem.mediaType,
                source = normSource,
                providerId = normProviderId,
                title = canonicalItem.title
            )?.let { return AddItemOutcome.Duplicate(it) }
        }
        dao.findActiveByNormalizedTitle(canonicalItem.titleNorm, canonicalItem.mediaType)?.let { return AddItemOutcome.Duplicate(it) }

        val ghostKey = CanonicalMediaMatcher.canonicalKey(normSource, normProviderId)
        val restoredItem = if (normProviderId.isNotBlank()) {
            val ghost = dao.getGhostMemory(ghostKey)
            if (ghost != null && canonicalItem.primaryProgress == 0) {
                canonicalItem.copy(
                    status = ghost.status,
                    season = ghost.season,
                    episode = ghost.episode,
                    chapter = ghost.chapter,
                    volume = ghost.volume
                )
            } else canonicalItem
        } else canonicalItem

        val normalizedType = ContentClassifierAndRuntimeResolver.resolveMediaType(
            source = restoredItem.source,
            rawType = restoredItem.mediaType,
            rawFormat = if (restoredItem.subtype == "anime_movie") "MOVIE" else null,
            durationMin = restoredItem.runtimeMin.takeIf { restoredItem.runtimeSource == "provider" && it >= 45 },
            fallbackMediaType = restoredItem.mediaType
        )
        val resolved = ContentClassifierAndRuntimeResolver.resolve(
            mediaType = normalizedType,
            providerFormat = if (restoredItem.subtype == "anime_movie") "MOVIE" else null,
            originCountry = restoredItem.originCountry,
            network = restoredItem.network,
            genres = parseJsonStringList(restoredItem.genresJson),
            totalEpisodes = if (normalizedType == "movie") 1 else restoredItem.totalEpisodes,
            providerRuntimeMin = if (restoredItem.runtimeSource == "provider") restoredItem.runtimeMin else null,
            userOverrideMin = restoredItem.runtimeUserOverride,
            source = restoredItem.source
        )
        val notesMode = dao.getSetting(KEY_NOTES_CAPACITY) ?: "auto"
        val noteCapacity = computeSmartNoteCapacity(normalizedType, restoredItem.totalEpisodes, notesMode)
        val finalItem = if (normalizedType == "movie") {
            val clampedMin = ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(restoredItem.episode, resolved.runtimeMin)
            val nextStatus = when {
                resolved.runtimeMin > 0 && clampedMin >= resolved.runtimeMin -> "completed"
                restoredItem.status == "completed" -> "completed"
                clampedMin > 0 && restoredItem.status == "watchlist" -> "watching"
                else -> restoredItem.status
            }
            val finalMin = if (nextStatus == "completed" && resolved.runtimeMin > 0) resolved.runtimeMin else clampedMin
            restoredItem.copy(
                mediaType = "movie",
                subtype = resolved.subtype,
                runtimeMin = resolved.runtimeMin,
                runtimeSource = resolved.runtimeSource,
                episode = finalMin,
                totalEpisodes = 1,
                chapter = 0,
                volume = 0,
                totalChapters = null,
                isOngoing = false,
                status = nextStatus,
                watchCount = if (nextStatus == "completed") restoredItem.watchCount.coerceAtLeast(1) else 0,
                notesPageLimit = noteCapacity
            )
        } else {
            restoredItem.copy(
                mediaType = normalizedType,
                subtype = resolved.subtype,
                runtimeMin = resolved.runtimeMin,
                runtimeSource = resolved.runtimeSource,
                notesPageLimit = noteCapacity
            )
        }

        db.withTransaction {
            dao.upsertItem(finalItem)
            if (tagNames.isNotEmpty()) {
                attachTagsByNames(finalItem.id, tagNames)
            }
            attachSmartTagsSilently(finalItem)
            if (finalItem.primaryProgress > 0) {
                dao.insertProgressLog(
                    ProgressLogEntity(
                        id = UUID.randomUUID().toString(),
                        itemId = finalItem.id,
                        mediaType = finalItem.mediaType,
                        delta = finalItem.primaryProgress,
                        runtimeMin = if (finalItem.isMovie) 1 else TodayWatchTimeEngine.safeRuntimeMinutes(finalItem.mediaType, finalItem.runtimeMin),
                        kind = TodayWatchTimeEngine.INITIAL_IMPORT_KIND,
                        atUtc = finalItem.createdAt
                    )
                )
            }
        }
        return AddItemOutcome.Added(finalItem)
    }

    suspend fun addFromSummary(
        summary: UnifiedMediaSummary,
        status: String = "watchlist",
        initialProgress: Int = 0
    ): AddItemOutcome {
        val now = NovaTextUtils.utcNowMs()
        val authoritativeType = ContentClassifierAndRuntimeResolver.resolveMediaType(
            source = summary.source,
            rawType = summary.mediaType,
            rawFormat = summary.providerFormat,
            durationMin = summary.runtimeMin,
            fallbackMediaType = summary.mediaType
        )
        val resolved = ContentClassifierAndRuntimeResolver.resolve(
            mediaType = authoritativeType,
            providerFormat = summary.providerFormat,
            originCountry = summary.originCountry,
            genres = summary.genres,
            totalEpisodes = if (authoritativeType == "movie") 1 else summary.totalEpisodes,
            providerRuntimeMin = summary.runtimeMin,
            source = summary.source
        )
        val (accentA, accentB) = if (!summary.accentHex.isNullOrBlank()) {
            val base = ChameleonColor.parseHexOrNull(summary.accentHex)
            if (base != null) {
                ChameleonColor.toHex(ChameleonColor.calmAurora(base)) to
                    ChameleonColor.toHex(ChameleonColor.deterministicPair(summary.title).second)
            } else {
                val p = ChameleonColor.deterministicPair(summary.title)
                ChameleonColor.toHex(p.first) to ChameleonColor.toHex(p.second)
            }
        } else {
            val p = ChameleonColor.deterministicPair(summary.title)
            ChameleonColor.toHex(p.first) to ChameleonColor.toHex(p.second)
        }

        val safeIsOngoing = if (authoritativeType == "movie") false else summary.isOngoing
        val summaryTotal = if (authoritativeType == "manga") summary.totalChapters else summary.totalEpisodes
        val isUnreleased = TrackingEngine.isUnreleased(
            airingStatus = summary.airingStatus,
            isOngoing = safeIsOngoing,
            airedCount = null,
            total = summaryTotal,
            releaseDate = summary.releaseDate
        )
        val (effectiveStatus, _) = TrackingEngine.enforceStatusTransition(
            mediaType = authoritativeType,
            requestedStatus = status,
            isOngoing = safeIsOngoing,
            isUnreleased = isUnreleased
        )
        val movieWatched = if (authoritativeType == "movie") {
            if (isUnreleased) 0
            else if (effectiveStatus == "completed") resolved.runtimeMin
            else ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(initialProgress, resolved.runtimeMin)
        } else 0
        val nonMovieCap = if (authoritativeType != "movie") {
            TrackingEngine.effectiveProgressCap(
                mediaType = authoritativeType,
                airedCount = null,
                nextAiringEp = summary.nextAiringEp,
                total = summaryTotal,
                isOngoing = safeIsOngoing,
                airingStatus = summary.airingStatus
            )
        } else null
        val resolvedEpisode = when {
            isUnreleased -> 0
            authoritativeType == "manga" -> 0
            authoritativeType == "movie" -> movieWatched
            else -> {
                val base = if (nonMovieCap != null) initialProgress.coerceIn(0, nonMovieCap) else initialProgress
                if (effectiveStatus == "completed" && !safeIsOngoing) {
                    TrackingEngine.completedProgressFor(base, summary.totalEpisodes, nonMovieCap)
                } else {
                    base
                }
            }
        }
        val resolvedChapter = if (!isUnreleased && authoritativeType == "manga") {
            val base = if (nonMovieCap != null) initialProgress.coerceIn(0, nonMovieCap) else initialProgress
            if (effectiveStatus == "completed" && !safeIsOngoing) {
                TrackingEngine.completedProgressFor(base, summary.totalChapters, nonMovieCap)
            } else {
                base
            }
        } else 0

        val item = MediaItemEntity(
            id = UUID.randomUUID().toString(),
            source = summary.source,
            providerId = summary.providerId,
            mediaType = authoritativeType,
            title = summary.title,
            titleNorm = NovaTextUtils.normalizeTitle(summary.title),
            altTitlesJson = JSONArray(summary.altTitles).toString(),
            status = effectiveStatus,
            isOngoing = safeIsOngoing,
            episode = resolvedEpisode,
            totalEpisodes = if (authoritativeType == "movie") 1 else if (authoritativeType == "manga") null else summary.totalEpisodes,
            chapter = resolvedChapter,
            totalChapters = if (authoritativeType == "manga") summary.totalChapters else null,
            watchCount = if (!isUnreleased && authoritativeType == "movie" && (effectiveStatus == "completed" || (resolved.runtimeMin > 0 && movieWatched >= resolved.runtimeMin))) 1 else 0,
            runtimeMin = resolved.runtimeMin,
            runtimeSource = resolved.runtimeSource,
            subtype = resolved.subtype,
            originCountry = summary.originCountry.orEmpty(),
            genresJson = JSONArray(summary.genres).toString(),
            studio = summary.studio,
            releaseDate = summary.releaseDate,
            airingStatus = summary.airingStatus,
            hook = NovaTextUtils.buildHook(summary.synopsis),
            synopsis = summary.synopsis,
            publicRating = summary.publicRating,
            posterUrl = summary.posterUrl,
            backdropUrl = summary.backdropUrl?.takeIf { it.isNotBlank() && it != summary.posterUrl },
            posterKind = if (!summary.posterUrl.isNullOrBlank()) "provider" else "generated",
            accentA = accentA,
            accentB = accentB,
            airedCount = if (authoritativeType in setOf("anime", "series")) {
                TrackingEngine.effectiveAiredCount(null, summary.nextAiringEp, summary.isOngoing)
            } else null,
            nextAiringAt = summary.nextAiringAtUtcMs,
            nextAiringEp = summary.nextAiringEp,
            franchiseId = summary.franchiseKey?.trim()?.lowercase()?.takeIf { it.isNotBlank() }?.let { if (it == "marvel") "mcu" else it },
            createdAt = now,
            updatedAt = now,
            lastProgressAt = now
        )
        val outcome = addItem(item)
        if (outcome is AddItemOutcome.Added && summary.synopsis.isNotBlank()) {
            runCatching {
                val teaser = com.example.domain.SpoilerTeaserEngine.distill(
                    title = summary.title,
                    mediaType = authoritativeType,
                    rawSynopsis = summary.synopsis,
                    source = summary.source,
                    providerId = summary.providerId,
                    explicitSeason = summary.seasonNumber,
                    genres = summary.genres,
                    verified = true
                )
                saveSpoilerTeaser(teaser)
            }
        }
        return outcome
    }

    suspend fun updateItemAndTags(item: MediaItemEntity, tagNames: List<String>? = null) {
        val now = NovaTextUtils.utcNowMs()
        db.withTransaction {
            val previous = dao.getItemById(item.id)
            val isUnreleased = TrackingEngine.isUnreleased(
                airingStatus = item.airingStatus,
                isOngoing = item.isOngoing,
                airedCount = item.airedCount,
                total = item.primaryTotal,
                releaseDate = item.releaseDate
            )
            val airedCap = if (!item.isMovie) {
                TrackingEngine.effectiveProgressCap(
                    mediaType = item.mediaType,
                    airedCount = item.airedCount,
                    nextAiringEp = item.nextAiringEp,
                    total = item.primaryTotal,
                    isOngoing = item.isOngoing,
                    airingStatus = item.airingStatus,
                    releaseDate = item.releaseDate
                )
            } else null
            val safeEpisode = if (isUnreleased) 0 else if (!item.isMovie && !item.mediaType.equals("manga", ignoreCase = true) && airedCap != null) item.episode.coerceIn(0, airedCap) else item.episode
            val safeChapter = if (isUnreleased) 0 else if (item.mediaType.equals("manga", ignoreCase = true) && airedCap != null) item.chapter.coerceIn(0, airedCap) else item.chapter
            val updatedItem = item.copy(
                status = if (isUnreleased) "watchlist" else item.status,
                episode = safeEpisode,
                chapter = safeChapter,
                watchCount = if (isUnreleased) 0 else item.watchCount,
                updatedAt = now
            )
            dao.upsertItem(updatedItem)
            if (previous != null) {
                val sameUnitFamily = previous.isMovie == updatedItem.isMovie &&
                    (previous.mediaType.equals("manga", ignoreCase = true) == updatedItem.mediaType.equals("manga", ignoreCase = true)) &&
                    previous.season == updatedItem.season
                if (sameUnitFamily) {
                    val delta = updatedItem.primaryProgress - previous.primaryProgress
                    if (delta != 0) {
                        dao.insertProgressLog(
                            ProgressLogEntity(
                                id = UUID.randomUUID().toString(),
                                itemId = updatedItem.id,
                                mediaType = updatedItem.mediaType,
                                delta = delta,
                                runtimeMin = if (updatedItem.isMovie) {
                                    1
                                } else {
                                    TodayWatchTimeEngine.safeRuntimeMinutes(updatedItem.mediaType, updatedItem.runtimeMin)
                                },
                                kind = if (delta < 0) "correction" else "live",
                                atUtc = now
                            )
                        )
                    }
                }
            }
            if (tagNames != null) {
                val existingTagIds = dao.getTagIdsForItem(item.id).toSet()
                val existingTagsByLower = dao.getAllTags()
                    .filter { it.id in existingTagIds }
                    .associateBy { it.name.trim().lowercase() }
                val preservedTags = mutableListOf<TagEntity>()
                val newlyAddedUserNames = mutableListOf<String>()
                for (raw in tagNames) {
                    val expanded = CanonicalGenreNormalizer.expandAndNormalizeTagName(
                        NovaTextUtils.sanitizePlainText(raw),
                        allowFormatNames = false
                    )
                    for (clean in expanded) {
                        if (clean.isEmpty()) continue
                        val low = clean.lowercase()
                        val prevTag = existingTagsByLower[low]
                        if (prevTag != null) {
                            preservedTags.add(prevTag)
                        } else {
                            newlyAddedUserNames.add(clean)
                        }
                    }
                }
                dao.clearTagsForItem(item.id)
                preservedTags.distinctBy { it.id }.forEach { dao.attachTag(ItemTagEntity(item.id, it.id)) }
                if (newlyAddedUserNames.isNotEmpty()) {
                    attachTagsByNames(item.id, newlyAddedUserNames, isUserCreated = true)
                }
                dao.sweepOrphanTags()
            }
        }
    }

    /** Updates progress with automatic status transitions + honest live/catchup/correction ledger. */
    suspend fun updateProgress(
        itemId: String,
        targetProgress: Int,
        unlockPlusOne: Boolean = false
    ): MediaItemEntity? {
        val item = dao.getItemById(itemId) ?: return null
        val now = NovaTextUtils.utcNowMs()

        if (TrackingEngine.isUnreleased(item.airingStatus, item.isOngoing, item.airedCount, item.primaryTotal, releaseDate = item.releaseDate)) {
            val sanitized = item.copy(
                status = "watchlist",
                episode = 0,
                chapter = 0,
                watchCount = 0,
                holdReason = "",
                updatedAt = now
            )
            if (sanitized != item) {
                dao.updateItem(sanitized)
            }
            return sanitized
        }

        if (item.isMovie) {
            val totalRuntime = item.runtimeMin.takeIf { it > 0 }
            val prevMinutes = item.watchedMinutes
            val clampedMinutes = ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(targetProgress, totalRuntime)
            val deltaMin = clampedMinutes - prevMinutes
            val reachedEnd = totalRuntime != null && clampedMinutes >= totalRuntime
            val nextStatus = when {
                reachedEnd -> "completed"
                clampedMinutes > 0 -> if (item.status == "watchlist" || item.status == "completed") "watching" else item.status
                item.status == "watching" || item.status == "completed" -> "watchlist"
                else -> item.status
            }
            val nextWatchCount = when {
                reachedEnd -> item.watchCount.coerceAtLeast(1)
                clampedMinutes == 0 -> 0
                else -> item.watchCount
            }
            val updated = item.copy(
                episode = clampedMinutes,
                watchCount = nextWatchCount,
                status = nextStatus,
                holdReason = if (nextStatus == "watching") "" else item.holdReason,
                updatedAt = now,
                lastProgressAt = now
            )
            db.withTransaction {
                dao.updateItem(updated)
                if (deltaMin != 0) {
                    dao.insertProgressLog(
                        ProgressLogEntity(
                            id = UUID.randomUUID().toString(),
                            itemId = item.id,
                            mediaType = "movie",
                            delta = deltaMin,
                            runtimeMin = 1,
                            kind = if (deltaMin < 0) "correction" else "live",
                            atUtc = now
                        )
                    )
                }
            }
            return updated
        }

        val airedCap = TrackingEngine.effectiveProgressCap(
            mediaType = item.mediaType,
            airedCount = item.airedCount,
            nextAiringEp = item.nextAiringEp,
            total = item.primaryTotal,
            isOngoing = item.isOngoing,
            airingStatus = item.airingStatus
        )
        val result = TrackingEngine.step(
            currentStatus = item.status,
            currentProgress = item.primaryProgress,
            targetProgress = targetProgress,
            total = item.primaryTotal,
            isOngoing = item.isOngoing,
            unlockPlusOne = unlockPlusOne,
            airedCount = airedCap
        )

        val nextStatus = when {
            result.completedNow -> "completed"
            result.movedToWatchlist -> "watchlist"
            result.movedToWatching -> "watching"
            item.holdReason == "awaiting_season" && result.delta > 0 -> "watching"
            else -> item.status
        }
        val nextHoldReason = if (nextStatus == "watching" || nextStatus == "watchlist" || nextStatus == "completed") "" else item.holdReason

        val updated = when (item.mediaType.lowercase()) {
            "manga" -> item.copy(
                chapter = result.nextProgress,
                status = nextStatus,
                holdReason = nextHoldReason,
                updatedAt = now,
                lastProgressAt = now
            )
            else -> item.copy(
                episode = result.nextProgress,
                status = nextStatus,
                holdReason = nextHoldReason,
                updatedAt = now,
                lastProgressAt = now
            )
        }

        db.withTransaction {
            dao.updateItem(updated)
            if (result.delta != 0) {
                dao.insertProgressLog(
                    ProgressLogEntity(
                        id = UUID.randomUUID().toString(),
                        itemId = item.id,
                        mediaType = item.mediaType,
                        delta = result.delta,
                        runtimeMin = TodayWatchTimeEngine.safeRuntimeMinutes(item.mediaType, item.runtimeMin),
                        kind = if (result.delta < 0) "correction" else "live",
                        atUtc = now
                    )
                )
            }
        }
        return updated
    }

    suspend fun incrementVolume(itemId: String, delta: Int) {
        val item = dao.getItemById(itemId) ?: return
        val now = NovaTextUtils.utcNowMs()
        dao.updateItem(item.copy(volume = (item.volume + delta).coerceAtLeast(0), updatedAt = now, lastProgressAt = now))
    }

    suspend fun updateWatchlistOrder(orderedIds: List<String>) {
        val now = NovaTextUtils.utcNowMs()
        db.withTransaction {
            orderedIds.forEachIndexed { index, id ->
                dao.getItemById(id)?.let { item ->
                    dao.updateItem(item.copy(sortOrder = index, updatedAt = now))
                }
            }
        }
    }

    suspend fun setStatus(itemId: String, status: String, holdReason: String = ""): StatusUpdateOutcome {
        val now = NovaTextUtils.utcNowMs()
        var outcome: StatusUpdateOutcome = StatusUpdateOutcome.NotFound
        db.withTransaction {
            val item = dao.getItemById(itemId) ?: return@withTransaction
            val isUnreleased = TrackingEngine.isUnreleased(
                airingStatus = item.airingStatus,
                isOngoing = item.isOngoing,
                airedCount = item.airedCount,
                total = item.primaryTotal,
                releaseDate = item.releaseDate
            )
            val (effectiveStatus, blocked) = TrackingEngine.enforceStatusTransition(
                mediaType = item.mediaType,
                requestedStatus = status,
                isOngoing = item.isOngoing,
                isUnreleased = isUnreleased
            )
            if (blocked && isUnreleased) {
                dao.updateItem(
                    item.copy(
                        status = "watchlist",
                        episode = 0,
                        chapter = 0,
                        watchCount = 0,
                        holdReason = "",
                        updatedAt = now
                    )
                )
                outcome = StatusUpdateOutcome.BlockedUnreleased("watchlist", item.mediaType)
                return@withTransaction
            }
            if (blocked) {
                dao.updateItem(item.copy(status = effectiveStatus, holdReason = "", updatedAt = now))
                outcome = StatusUpdateOutcome.BlockedOngoing(effectiveStatus, item.mediaType)
                return@withTransaction
            }
            if (effectiveStatus.equals("completed", ignoreCase = true)) {
                if (item.isMovie) {
                    val targetMin = TodayWatchTimeEngine.safeRuntimeMinutes("movie", item.runtimeMin)
                    val finalMin = maxOf(item.watchedMinutes, targetMin)
                    val deltaMin = finalMin - item.watchedMinutes
                    val updated = item.copy(
                        status = effectiveStatus,
                        holdReason = holdReason,
                        episode = finalMin,
                        runtimeMin = if (item.runtimeMin > 0) item.runtimeMin else targetMin,
                        watchCount = item.watchCount.coerceAtLeast(1),
                        updatedAt = now,
                        lastProgressAt = if (deltaMin != 0) now else item.lastProgressAt
                    )
                    dao.updateItem(updated)
                    if (deltaMin > 0) {
                        dao.insertProgressLog(
                            ProgressLogEntity(
                                id = UUID.randomUUID().toString(),
                                itemId = item.id,
                                mediaType = "movie",
                                delta = deltaMin,
                                runtimeMin = 1,
                                kind = "live",
                                atUtc = now
                            )
                        )
                    }
                } else {
                    val prevProgress = item.primaryProgress
                    val cap = TrackingEngine.effectiveProgressCap(
                        mediaType = item.mediaType,
                        airedCount = item.airedCount,
                        nextAiringEp = item.nextAiringEp,
                        total = item.primaryTotal,
                        isOngoing = item.isOngoing,
                        airingStatus = item.airingStatus
                    )
                    val nextProgress = TrackingEngine.completedProgressFor(prevProgress, item.primaryTotal, cap)
                    val delta = nextProgress - prevProgress
                    val updated = when (item.mediaType.lowercase()) {
                        "manga" -> item.copy(
                            status = effectiveStatus,
                            holdReason = holdReason,
                            chapter = nextProgress,
                            updatedAt = now,
                            lastProgressAt = if (delta != 0) now else item.lastProgressAt
                        )
                        else -> item.copy(
                            status = effectiveStatus,
                            holdReason = holdReason,
                            episode = nextProgress,
                            updatedAt = now,
                            lastProgressAt = if (delta != 0) now else item.lastProgressAt
                        )
                    }
                    dao.updateItem(updated)
                    if (delta > 0) {
                        dao.insertProgressLog(
                            ProgressLogEntity(
                                id = UUID.randomUUID().toString(),
                                itemId = item.id,
                                mediaType = item.mediaType,
                                delta = delta,
                                runtimeMin = TodayWatchTimeEngine.safeRuntimeMinutes(item.mediaType, item.runtimeMin),
                                kind = "live",
                                atUtc = now
                            )
                        )
                    }
                }
            } else {
                val wasCompleted = item.status.equals("completed", ignoreCase = true)
                val toWatchlist = effectiveStatus.equals("watchlist", ignoreCase = true)
                if (item.isMovie && wasCompleted && toWatchlist) {
                    val prevMin = item.watchedMinutes
                    dao.updateItem(
                        item.copy(
                            status = effectiveStatus,
                            holdReason = holdReason,
                            episode = 0,
                            watchCount = 0,
                            updatedAt = now
                        )
                    )
                    if (prevMin > 0) {
                        dao.insertProgressLog(
                            ProgressLogEntity(
                                id = UUID.randomUUID().toString(),
                                itemId = item.id,
                                mediaType = "movie",
                                delta = -prevMin,
                                runtimeMin = 1,
                                kind = "correction",
                                atUtc = now
                            )
                        )
                    }
                } else if (item.isMovie && wasCompleted) {
                    dao.updateItem(
                        item.copy(
                            status = effectiveStatus,
                            holdReason = holdReason,
                            watchCount = 0,
                            updatedAt = now
                        )
                    )
                } else {
                    dao.updateItem(item.copy(status = effectiveStatus, holdReason = holdReason, updatedAt = now))
                }
            }
            outcome = StatusUpdateOutcome.Updated(effectiveStatus, item.mediaType)
        }
        return outcome
    }

    suspend fun togglePin(itemId: String) {
        val item = dao.getItemById(itemId) ?: return
        dao.updateItem(item.copy(pinned = !item.pinned, updatedAt = NovaTextUtils.utcNowMs()))
    }

    /** Soft delete -> 60-day Trash + Ghost Memory + link/radar cleanup (D-06, D-19, D-20). */
    suspend fun softDelete(itemId: String): MediaItemEntity? {
        val item = dao.getItemById(itemId) ?: return null
        val now = NovaTextUtils.utcNowMs()
        val trashed = item.copy(
            deletedAt = now,
            trashExpiresAt = now + StatusAutomationEngine.TRASH_EXPIRY_MS,
            updatedAt = now
        )
        db.withTransaction {
            dao.updateItem(trashed)
            if (item.providerId.isNotBlank()) {
                dao.upsertGhostMemory(
                    GhostMemoryEntity(
                        providerKey = "${item.source}:${item.providerId}",
                        status = item.status,
                        season = item.season,
                        episode = item.episode,
                        chapter = item.chapter,
                        volume = item.volume,
                        updatedAt = now
                    )
                )
            }
            dao.deleteRadarState(item.id)
        }
        return trashed
    }

    suspend fun restoreFromTrash(itemId: String): Boolean {
        val item = dao.getItemById(itemId) ?: return false
        val now = NovaTextUtils.utcNowMs()
        dao.updateItem(item.copy(deletedAt = null, trashExpiresAt = null, updatedAt = now))
        return true
    }

    suspend fun deleteForever(itemId: String) {
        db.withTransaction {
            val item = dao.getItemById(itemId)
            dao.deleteLinksForItem(itemId)
            dao.deleteNotesForItem(itemId)
            dao.deleteProgressLogsForItem(itemId)
            dao.clearTagsForItem(itemId)
            dao.deleteRadarState(itemId)
            dao.hardDeleteItem(itemId)
            dao.sweepOrphanTags()
            dao.deleteSettingByKey("radar_fp:$itemId")
            dao.getSettingsByPrefix("ongoing_alert:$itemId:").forEach { row ->
                dao.deleteSettingByKey(row.key)
            }
            if (item != null && item.providerId.isNotBlank() && !item.source.equals("custom", ignoreCase = true)) {
                val canonicalKey = CanonicalMediaMatcher.canonicalKey(item.source, item.providerId)
                val sharedByAnother = dao.getAllItemsIncludingDeleted().any { other ->
                    other.id != itemId &&
                        other.providerId.isNotBlank() &&
                        !other.source.equals("custom", ignoreCase = true) &&
                        CanonicalMediaMatcher.canonicalKey(other.source, other.providerId) == canonicalKey
                }
                if (!sharedByAnother) {
                    val rawReminders = dao.getSetting(KEY_REMIND_ME_KEYS)
                    if (!rawReminders.isNullOrBlank()) {
                        val current = parseJsonStringList(rawReminders)
                            .map { it.trim().lowercase() }
                            .filter { it.isNotBlank() }
                            .toMutableSet()
                        if (current.remove(canonicalKey)) {
                            val arr = JSONArray().apply { current.sorted().forEach { put(it) } }
                            dao.upsertSetting(SettingEntity(KEY_REMIND_ME_KEYS, arr.toString()))
                        }
                    }
                    val spoilerBase = com.example.domain.SpoilerTeaserEngine.cacheKeyFor(item.source, item.providerId)
                    dao.deleteMetaCacheByKey(spoilerBase)
                    dao.deleteMetaCacheByPrefix("$spoilerBase:s")
                    dao.deleteMetaCacheByKey(CastSyncEngine.cacheKeyFor(item.source, item.providerId))
                }
            }
        }
    }

    suspend fun linkItems(fromId: String, toId: String, relation: String) {
        if (fromId == toId) return
        dao.upsertLink(
            ItemLinkEntity(
                id = "${fromId}_${toId}_$relation",
                fromItemId = fromId,
                toItemId = toId,
                relation = relation,
                createdAt = NovaTextUtils.utcNowMs()
            )
        )
    }

    suspend fun getUserCreatedTagNamesLower(): Set<String> {
        val raw = dao.getSetting(KEY_USER_TAG_NAMES) ?: return emptySet()
        return parseJsonStringList(raw).map { it.trim().lowercase() }.toSet()
    }

    private suspend fun recordUserCreatedTagNames(names: Collection<String>) {
        if (names.isEmpty()) return
        val existing = getUserCreatedTagNamesLower().toMutableSet()
        var changed = false
        for (name in names) {
            val low = name.trim().lowercase()
            if (low.isNotEmpty() && existing.add(low)) changed = true
        }
        if (changed) {
            val arr = JSONArray()
            existing.sorted().forEach { arr.put(it) }
            dao.upsertSetting(SettingEntity(KEY_USER_TAG_NAMES, arr.toString()))
        }
    }

    private suspend fun removeUserCreatedTagNames(names: Collection<String>) {
        if (names.isEmpty()) return
        val existing = getUserCreatedTagNamesLower().toMutableSet()
        var changed = false
        for (name in names) {
            val low = name.trim().lowercase()
            if (low.isNotEmpty() && existing.remove(low)) changed = true
        }
        if (changed) {
            val arr = JSONArray()
            existing.sorted().forEach { arr.put(it) }
            dao.upsertSetting(SettingEntity(KEY_USER_TAG_NAMES, arr.toString()))
        }
    }

    suspend fun attachTagsByNames(itemId: String, rawNames: List<String>, isUserCreated: Boolean = true) {
        val now = NovaTextUtils.utcNowMs()
        val recordedUserNames = mutableListOf<String>()
        for (raw in rawNames) {
            val expanded = CanonicalGenreNormalizer.expandAndNormalizeTagName(
                NovaTextUtils.sanitizePlainText(raw),
                allowFormatNames = false
            )
            for (clean in expanded) {
                if (clean.isEmpty()) continue
                if (!isUserCreated && CanonicalGenreNormalizer.isLegacyNicknameTag(clean)) continue
                val visual = SmartIdentityEngine.resolveTagVisual(clean)
                if (!isUserCreated && visual.isFranchiseTag) continue
                val existing = dao.findTagByName(clean)
                val tag = existing ?: TagEntity(
                    id = UUID.randomUUID().toString(),
                    name = clean,
                    colorHex = if (visual.isFranchiseTag) visual.accentHex else ChameleonColor.tagColorHex(clean),
                    createdAt = now
                ).also { dao.upsertTag(it) }
                dao.attachTag(ItemTagEntity(itemId, tag.id))
                if (isUserCreated) recordedUserNames.add(clean)
            }
        }
        if (recordedUserNames.isNotEmpty()) recordUserCreatedTagNames(recordedUserNames)
    }

    suspend fun renameTag(tagId: String, newRawName: String): Boolean {
        val expanded = CanonicalGenreNormalizer.expandAndNormalizeTagName(
            NovaTextUtils.sanitizePlainText(newRawName),
            allowFormatNames = false
        ).map { it.trim() }.filter { it.isNotEmpty() }
        // Reject empty or compound multi-tag names so a rename never silently drops secondary genres
        if (expanded.size != 1) return false
        val clean = expanded.first()
        return db.withTransaction {
            val all = dao.getAllTags()
            val target = all.firstOrNull { it.id == tagId } ?: return@withTransaction false
            val oldNameLower = target.name.trim().lowercase()
            val collision = all.firstOrNull { it.id != tagId && it.name.equals(clean, ignoreCase = true) }
            if (collision != null) {
                // Safe merge into existing tag with same name
                val linkedItems = dao.getItemIdsForTag(tagId)
                linkedItems.forEach { itemId -> dao.attachTag(ItemTagEntity(itemId, collision.id)) }
                dao.deleteItemTagsByTagId(tagId)
                dao.deleteTagById(tagId)
            } else {
                dao.upsertTag(target.copy(name = clean))
            }
            if (oldNameLower != clean.lowercase()) {
                removeUserCreatedTagNames(listOf(oldNameLower))
            }
            recordUserCreatedTagNames(listOf(clean))
            true
        }
    }

    suspend fun deleteTagCompletely(tagId: String): Boolean {
        return db.withTransaction {
            val target = dao.getAllTags().firstOrNull { it.id == tagId }
            dao.deleteItemTagsByTagId(tagId)
            dao.deleteTagById(tagId)
            if (target != null) {
                removeUserCreatedTagNames(listOf(target.name))
            }
            true
        }
    }

    suspend fun mergeTagInto(sourceTagId: String, destinationTagId: String): Boolean {
        if (sourceTagId == destinationTagId) return false
        return db.withTransaction {
            val all = dao.getAllTags()
            val source = all.firstOrNull { it.id == sourceTagId }
            val dest = all.firstOrNull { it.id == destinationTagId }
            val sourceWasUser = source != null && source.name.trim().lowercase() in getUserCreatedTagNamesLower()
            val linkedItems = dao.getItemIdsForTag(sourceTagId)
            linkedItems.forEach { itemId -> dao.attachTag(ItemTagEntity(itemId, destinationTagId)) }
            dao.deleteItemTagsByTagId(sourceTagId)
            dao.deleteTagById(sourceTagId)
            if (source != null) {
                removeUserCreatedTagNames(listOf(source.name))
            }
            if (sourceWasUser && dest != null) {
                recordUserCreatedTagNames(listOf(dest.name))
            }
            true
        }
    }

    suspend fun detachTagFromItem(itemId: String, tagId: String) {
        dao.detachTag(itemId, tagId)
    }

    suspend fun saveNotePage(itemId: String, pageIndex: Int, text: String) {
        val safePageIndex = pageIndex.coerceAtLeast(0)
        val clean = NovaTextUtils.sanitizePlainText(text)
        dao.upsertNotePage(
            NotePageEntity(
                id = "${itemId}_p$safePageIndex",
                itemId = itemId,
                pageIndex = safePageIndex,
                text = clean,
                updatedAt = NovaTextUtils.utcNowMs(),
                isAutoGenerated = false
            )
        )
    }

    /**
     * Saves a single checkpointed AI recap arc chunk into Room without ever colliding with
     * or overwriting manual note pages (uses isolated negative pageIndex offsets per language).
     */
    suspend fun saveAiRecapChunk(
        itemId: String,
        language: com.example.ai.RecapPromptConfig.RecapLanguage,
        pageOffset: Int,
        coveredFromEp: Int,
        coveredToEp: Int,
        text: String,
        highlightsJson: String,
        isPartial: Boolean,
        spoilerMode: com.example.ai.RecapPromptConfig.SpoilerMode = com.example.ai.RecapPromptConfig.SpoilerMode.FULL
    ) {
        val pageIndex = com.example.ai.AiRecapEngine.aiPageIndexFor(language, pageOffset, spoilerMode)
        val id = com.example.ai.AiRecapEngine.aiNoteId(itemId, language, pageOffset, spoilerMode)
        val storageKey = com.example.ai.RecapPromptConfig.storageKeyFor(language, spoilerMode)
        dao.upsertNotePage(
            NotePageEntity(
                id = id,
                itemId = itemId,
                pageIndex = pageIndex,
                text = text,
                updatedAt = NovaTextUtils.utcNowMs(),
                isAutoGenerated = true,
                coveredFromEp = coveredFromEp,
                coveredToEp = coveredToEp,
                language = storageKey,
                isPartial = isPartial,
                highlightsJson = highlightsJson
            )
        )
    }

    suspend fun clearAiNotesForLanguage(
        itemId: String,
        language: com.example.ai.RecapPromptConfig.RecapLanguage,
        spoilerMode: com.example.ai.RecapPromptConfig.SpoilerMode = com.example.ai.RecapPromptConfig.SpoilerMode.FULL
    ) {
        val storageKey = com.example.ai.RecapPromptConfig.storageKeyFor(language, spoilerMode)
        dao.deleteAiNotesForItemAndLanguage(itemId, storageKey)
    }

    suspend fun forgetGhostMemory() = dao.clearAllGhostMemory()
    suspend fun clearMetaCache() = dao.clearAllMetaCache()

    /**
     * Strictly clears ONLY ephemeral Universe discovery cache entries (`universe_%`).
     * Never touches Vault items, Timelines, Tags, Progress Logs, Notes, Logos, Blueprints, Settings, or Backups.
     */
    suspend fun clearEphemeralUniverseCache() {
        dao.deleteMetaCacheByPrefix(com.example.domain.UniverseDiscoveryFeedEngine.EPHEMERAL_CACHE_PREFIX)
    }

    /** Caches Universe discovery lists in Room meta_cache for instant offline fallback. */
    suspend fun saveCachedSummaries(key: String, items: List<UnifiedMediaSummary>, ttlMs: Long = 6L * 3600_000L) {
        if (items.isEmpty()) return
        runCatching {
            val arr = JSONArray()
            for (item in items) {
                arr.put(
                    org.json.JSONObject().apply {
                        put("source", item.source)
                        put("providerId", item.providerId)
                        put("mediaType", item.mediaType)
                        put("title", item.title)
                        put("altTitles", JSONArray(item.altTitles))
                        put("posterUrl", PosterUrlUpgrader.upgradeForWidth(item.posterUrl, 780, isBackdrop = false) ?: org.json.JSONObject.NULL)
                        put("backdropUrl", PosterUrlUpgrader.upgradeForWidth(item.backdropUrl, 1280, isBackdrop = true) ?: org.json.JSONObject.NULL)
                        put("accentHex", item.accentHex ?: org.json.JSONObject.NULL)
                        if (item.publicRating != null) put("publicRating", item.publicRating.toDouble())
                        if (item.totalEpisodes != null) put("totalEpisodes", item.totalEpisodes)
                        if (item.totalChapters != null) put("totalChapters", item.totalChapters)
                        if (item.runtimeMin != null) put("runtimeMin", item.runtimeMin)
                        put("providerFormat", item.providerFormat ?: org.json.JSONObject.NULL)
                        put("originCountry", item.originCountry ?: org.json.JSONObject.NULL)
                        put("genres", JSONArray(item.genres))
                        put("airingStatus", item.airingStatus)
                        put("isOngoing", item.isOngoing)
                        put("releaseDate", item.releaseDate)
                        if (item.nextAiringAtUtcMs != null) put("nextAiringAtUtcMs", item.nextAiringAtUtcMs)
                        if (item.nextAiringEp != null) put("nextAiringEp", item.nextAiringEp)
                        put("synopsis", item.synopsis)
                        put("studio", item.studio)
                        if (item.seasonNumber != null) put("seasonNumber", item.seasonNumber)
                        if (item.seasonCount != null) put("seasonCount", item.seasonCount)
                        put("isMultiSeason", item.isMultiSeason)
                        put("franchiseKey", item.franchiseKey ?: org.json.JSONObject.NULL)
                        if (item.popularity != null) put("popularity", item.popularity)
                        if (item.voteCount != null) put("voteCount", item.voteCount)
                    }
                )
            }
            val now = NovaTextUtils.utcNowMs()
            dao.upsertMetaCache(MetaCacheEntity(key, arr.toString(), now, now + ttlMs))
        }
    }

    suspend fun getRecentSearches(): List<String> = runCatching {
        val raw = dao.getSetting(KEY_RECENT_SEARCHES) ?: return emptyList()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(this::add)
            }
        }
    }.getOrDefault(emptyList())

    suspend fun saveRecentSearches(items: List<String>) {
        val cleaned = items.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(MAX_RECENT_SEARCHES)
        dao.upsertSetting(SettingEntity(KEY_RECENT_SEARCHES, JSONArray(cleaned).toString()))
    }

    suspend fun loadCachedSearchPool(key: String, allowStale: Boolean = true): Pair<List<UnifiedMediaSummary>, Boolean>? {
        val entry = dao.getMetaCache(key) ?: return null
        val isFresh = NovaTextUtils.utcNowMs() <= entry.expiresAt
        if (!isFresh && !allowStale) return null
        val items = loadCachedSummaries(key)
        if (items.isEmpty()) return null
        return items to isFresh
    }

    suspend fun loadCachedSummaries(key: String): List<UnifiedMediaSummary> = runCatching {
        val entry = dao.getMetaCache(key) ?: return emptyList()
        val arr = JSONArray(entry.json)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val alts = mutableListOf<String>()
                o.optJSONArray("altTitles")?.let { a ->
                    for (j in 0 until a.length()) a.optString(j).takeIf { it.isNotBlank() }?.let(alts::add)
                }
                val genres = mutableListOf<String>()
                o.optJSONArray("genres")?.let { g ->
                    for (j in 0 until g.length()) g.optString(j).takeIf { it.isNotBlank() }?.let(genres::add)
                }
                add(
                    UnifiedMediaSummary(
                        source = o.optString("source", "anilist"),
                        providerId = o.optString("providerId", ""),
                        mediaType = o.optString("mediaType", "anime"),
                        title = o.optString("title", "Untitled"),
                        altTitles = alts,
                        posterUrl = PosterUrlUpgrader.upgradeForWidth(
                            o.optString("posterUrl").takeIf { it.isNotBlank() && it != "null" },
                            targetWidthPx = 780,
                            isBackdrop = false
                        ),
                        backdropUrl = PosterUrlUpgrader.upgradeForWidth(
                            o.optString("backdropUrl").takeIf { it.isNotBlank() && it != "null" },
                            targetWidthPx = 1280,
                            isBackdrop = true
                        ),
                        accentHex = o.optString("accentHex").takeIf { it.isNotBlank() && it != "null" },
                        publicRating = if (o.has("publicRating") && !o.isNull("publicRating")) o.optDouble("publicRating").toFloat() else null,
                        totalEpisodes = if (o.has("totalEpisodes") && !o.isNull("totalEpisodes")) o.optInt("totalEpisodes") else null,
                        totalChapters = if (o.has("totalChapters") && !o.isNull("totalChapters")) o.optInt("totalChapters") else null,
                        runtimeMin = if (o.has("runtimeMin") && !o.isNull("runtimeMin")) o.optInt("runtimeMin") else null,
                        providerFormat = o.optString("providerFormat").takeIf { it.isNotBlank() && it != "null" },
                        originCountry = o.optString("originCountry").takeIf { it.isNotBlank() && it != "null" },
                        genres = genres,
                        airingStatus = o.optString("airingStatus", "unknown"),
                        isOngoing = o.optBoolean("isOngoing", false),
                        releaseDate = o.optString("releaseDate", ""),
                        nextAiringAtUtcMs = if (o.has("nextAiringAtUtcMs") && !o.isNull("nextAiringAtUtcMs")) o.optLong("nextAiringAtUtcMs") else null,
                        nextAiringEp = if (o.has("nextAiringEp") && !o.isNull("nextAiringEp")) o.optInt("nextAiringEp") else null,
                        synopsis = o.optString("synopsis", ""),
                        studio = o.optString("studio", ""),
                        seasonNumber = if (o.has("seasonNumber") && !o.isNull("seasonNumber")) o.optInt("seasonNumber") else null,
                        seasonCount = if (o.has("seasonCount") && !o.isNull("seasonCount")) o.optInt("seasonCount") else null,
                        isMultiSeason = o.optBoolean("isMultiSeason", false),
                        franchiseKey = o.optString("franchiseKey").takeIf { it.isNotBlank() && it != "null" },
                        popularity = if (o.has("popularity") && !o.isNull("popularity")) o.optDouble("popularity").takeIf { it > 0.0 } else null,
                        voteCount = if (o.has("voteCount") && !o.isNull("voteCount")) o.optInt("voteCount").takeIf { it >= 0 } else null
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    /**
     * Resolves verified released-chapter & volume counts for ongoing Manga/Manhwa/Novels via MangaDex,
     * backed by persistent Room MetaCacheEntity (12h fresh TTL, stale fallback offline/429).
     */
    suspend fun resolveMangaReleasedInfo(
        title: String,
        altTitles: List<String> = emptyList()
    ): MangaDexReleaseInfo? {
        val normKey = NovaTextUtils.normalizeTitle(title).ifBlank { return null }
        val cacheKey = "md_rel_ch:$normKey"
        val now = NovaTextUtils.utcNowMs()
        val cachedEntry = dao.getMetaCache(cacheKey)
        val cachedParsed = cachedEntry?.let { entry ->
            runCatching {
                val obj = JSONObject(entry.json)
                val ch = if (obj.has("ch") && !obj.isNull("ch")) obj.optInt("ch").takeIf { it > 0 } else null
                val vol = if (obj.has("vol") && !obj.isNull("vol")) obj.optInt("vol").takeIf { it > 0 } else null
                if (ch == null && vol == null) null
                else MangaDexReleaseInfo(
                    releasedChapters = ch,
                    totalVolumes = vol,
                    matchedTitle = obj.optString("title", ""),
                    mangaDexId = obj.optString("id", "")
                )
            }.getOrNull()
        }
        if (cachedEntry != null && cachedEntry.expiresAt > now && cachedParsed != null) {
            return cachedParsed
        }

        val live = mangaDex.fetchReleasedChapterInfo(title, altTitles)
        if (live != null && (live.releasedChapters != null || live.totalVolumes != null)) {
            val payload = JSONObject().apply {
                if (live.releasedChapters != null) put("ch", live.releasedChapters)
                if (live.totalVolumes != null) put("vol", live.totalVolumes)
                put("title", live.matchedTitle)
                put("id", live.mangaDexId)
            }
            dao.upsertMetaCache(MetaCacheEntity(cacheKey, payload.toString(), now, now + MANGADEX_CACHE_TTL_MS))
            return live
        }
        return cachedParsed
    }

    /** System Health Inbox smart grouping (Blueprint 3.10): dedup by hash, 5-card visible cap. */
    suspend fun logSystemHealth(
        category: String,
        title: String,
        humanText: String,
        rawDetails: String = ""
    ) {
        val now = NovaTextUtils.utcNowMs()
        val hash = "${category}_${title}".lowercase().hashCode().toString()
        val existing = dao.findOpenLogByHash(hash)
        if (existing != null) {
            dao.upsertSystemLog(existing.copy(count = existing.count + 1, lastAt = now, readAt = null, rawJson = rawDetails))
        } else {
            dao.upsertSystemLog(
                SystemLogEntity(
                    id = UUID.randomUUID().toString(),
                    hash = hash,
                    category = category,
                    title = title,
                    humanText = humanText,
                    rawJson = rawDetails,
                    count = 1,
                    firstAt = now,
                    lastAt = now
                )
            )
        }
    }

    suspend fun markHealthLogsRead() = dao.markAllLogsRead(NovaTextUtils.utcNowMs())
    suspend fun clearHealthLogs() = dao.clearAllLogs()

    suspend fun dismissSystemLog(logId: String) {
        dao.resolveSystemLogById(logId, NovaTextUtils.utcNowMs())
    }

    suspend fun recordMetadataCheckOutcome(
        itemId: String,
        checkedAtMs: Long,
        markVerifiedFinal: Boolean
    ) {
        val current = dao.getItemById(itemId) ?: return
        dao.updateItem(
            current.copy(
                lastMetadataCheckAt = checkedAtMs,
                isMetadataVerifiedFinal = current.isMetadataVerifiedFinal || markVerifiedFinal
            )
        )
    }

    suspend fun queueVaultFixProposal(proposal: com.example.domain.VaultVerificationEngine.VaultFixProposal) {
        val now = NovaTextUtils.utcNowMs()
        val existing = dao.findOpenLogByHash(proposal.logHash)
        val raw = proposal.toJson()
        if (existing != null && existing.category == com.example.domain.VaultVerificationEngine.CATEGORY_FIX_PENDING) {
            dao.upsertSystemLog(
                existing.copy(
                    title = proposal.title,
                    humanText = proposal.message,
                    rawJson = raw,
                    count = existing.count + 1,
                    lastAt = now,
                    readAt = null
                )
            )
        } else {
            dao.upsertSystemLog(
                SystemLogEntity(
                    id = UUID.randomUUID().toString(),
                    hash = proposal.logHash,
                    category = com.example.domain.VaultVerificationEngine.CATEGORY_FIX_PENDING,
                    title = proposal.title,
                    humanText = proposal.message,
                    rawJson = raw,
                    count = 1,
                    firstAt = now,
                    lastAt = now
                )
            )
        }
    }

    /**
     * Atomically applies a verified metadata fix without touching manual progress,
     * manual notes, AI recaps, ratings, tags, or progress_log entries.
     * Also keeps RadarStateEntity and AI recap partial flags immediately in sync.
     */
    suspend fun applyVaultMetadataFix(
        proposal: com.example.domain.VaultVerificationEngine.VaultFixProposal,
        autoApplied: Boolean,
        logIdToResolve: String? = null
    ): MediaItemEntity? {
        val current = dao.getItemById(proposal.itemId) ?: run {
            if (logIdToResolve != null) dao.resolveSystemLogById(logIdToResolve, NovaTextUtils.utcNowMs())
            return null
        }
        val now = NovaTextUtils.utcNowMs()
        val updated = current.copy(
            status = proposal.proposedStatus,
            totalEpisodes = proposal.proposedTotalEpisodes,
            airedCount = proposal.proposedAiredCount,
            airingStatus = proposal.proposedAiringStatus,
            isOngoing = proposal.proposedIsOngoing,
            nextAiringAt = proposal.proposedNextAiringAt,
            nextAiringEp = proposal.proposedNextAiringEp,
            releaseDate = proposal.proposedReleaseDate,
            lastMetadataCheckAt = now,
            isMetadataVerifiedFinal = current.isMetadataVerifiedFinal || proposal.markVerifiedFinal,
            providerSyncedAt = now,
            updatedAt = now
        )
        dao.updateItem(updated)

        // Keep RadarStateEntity aligned with newly verified counts without generating fake progress_log deltas
        val prevRadar = dao.getRadarState(updated.id)
        val knownEp = updated.airedCount
            ?: updated.nextAiringEp?.takeIf { it > 1 }?.minus(1)
            ?: updated.totalEpisodes
            ?: prevRadar?.lastKnownEpisodeCount
            ?: 0
        dao.upsertRadarState(
            RadarStateEntity(
                itemId = updated.id,
                lastCheckedAt = now,
                lastKnownEpisodeCount = knownEp,
                lastKnownSeasonCount = prevRadar?.lastKnownSeasonCount ?: (updated.totalSeasons ?: 1),
                lastNotifiedAt = prevRadar?.lastNotifiedAt
            )
        )

        // Reconcile AI recap partial flags against the newly verified bounds
        syncAiRecapPartialFlags(updated)

        // Resolve any open pending fix card for this item
        if (logIdToResolve != null) {
            dao.resolveSystemLogById(logIdToResolve, now)
        }
        dao.resolveOpenLogsByHash(proposal.logHash, now)

        if (autoApplied) {
            val autoProposal = proposal.copy(autoApplied = true)
            dao.upsertSystemLog(
                SystemLogEntity(
                    id = UUID.randomUUID().toString(),
                    hash = "vault_auto_${updated.id}_$now",
                    category = com.example.domain.VaultVerificationEngine.CATEGORY_FIX_AUTO,
                    title = updated.title,
                    humanText = autoProposal.message,
                    rawJson = autoProposal.toJson(),
                    count = 1,
                    firstAt = now,
                    lastAt = now
                )
            )
        }
        return updated
    }

    /**
     * Updates isPartial flag on existing AI recap pages when verified episode/chapter bounds
     * or user progress changes — never deletes or rewrites recap text.
     */
    suspend fun syncAiRecapPartialFlags(item: MediaItemEntity) {
        val aiNotes = dao.getAllAiNotesForItem(item.id)
        if (aiNotes.isEmpty()) return
        val maxKnown = if (item.mediaType.equals("manga", ignoreCase = true)) {
            item.airedCount ?: item.totalChapters ?: item.chapter
        } else {
            item.airedCount ?: item.totalEpisodes ?: item.episode
        }
        for (note in aiNotes) {
            val coveredTo = note.coveredToEp ?: continue
            val isPartialNow = when {
                item.primaryProgress > 0 && coveredTo < item.primaryProgress -> true
                maxKnown > 0 && coveredTo < maxKnown -> true
                else -> false
            }
            if (isPartialNow != note.isPartial) {
                dao.updateAiNotePartialFlag(note.id, isPartialNow)
            }
        }
    }

    suspend fun getSystemLogById(logId: String): SystemLogEntity? = dao.getSystemLogById(logId)

    /** Export complete library as tamper-evident NOVA-VAULT-BACKUP-V2 JSON string. */
    suspend fun exportBackupJson(includeNotes: Boolean = true): String {
        return BackupEngine.serialize(
            items = dao.getAllItemsIncludingDeleted(),
            tags = dao.getAllTags(),
            itemTags = dao.getAllItemTags(),
            links = dao.getAllLinks(),
            notes = dao.getAllNotes(),
            progressLogs = dao.getAllProgressLogs(),
            ghostMemory = dao.getAllGhostMemory(),
            settings = dao.getAllSettings(),
            franchises = dao.getAllFranchises(),
            radarStates = dao.getAllRadarStates(),
            drafts = dao.getAllDrafts(),
            includeNotes = includeNotes
        )
    }

    /**
     * Atomic backup restore with pre-restore rollback snapshot saved internally in settings.
     * Enforces strict NOVA v2 signature + SHA-256 verification (with authentic legacy v1 support),
     * merges conflicts by id OR canonical source:providerId keeping newest progress, and remaps
     * child tags/notes/links/logs/radar states onto surviving IDs.
     */
    suspend fun restoreFromBackupJson(rawJson: String, replaceVault: Boolean = false): RestoreOutcome {
        val parsed = BackupEngine.parseAndValidate(rawJson)
        if (parsed is BackupParseResult.Invalid) {
            logSystemHealth(
                category = "import",
                title = "Backup Restore Skipped",
                humanText = "What happened: ${parsed.reason}. Your data is safe and unchanged. Next step: pick a genuine, unmodified NOVA backup file."
            )
            val userMsg = when (parsed.code) {
                "tampered" -> "Backup checksum failed — this file was modified or corrupted. Nothing was changed."
                "foreign" -> "This is not a genuine Anime Tracker Nova backup file. Nothing was changed."
                "unsupported_version" -> "This backup was created by a newer version of NOVA. Nothing was changed."
                else -> "This backup file is invalid or damaged. Nothing was changed."
            }
            return RestoreOutcome.Invalid(userMsg)
        }

        val payload = (parsed as BackupParseResult.Valid).payload
        // Prepare rollback snapshot before opening transaction; persist atomically inside the transaction
        val snapshotJson = exportBackupJson()

        var merged = 0
        var added = 0
        var settingsApplied = 0
        db.withTransaction {
            dao.upsertSetting(SettingEntity(KEY_PRE_RESTORE_SNAPSHOT, snapshotJson))
            val preservedLocalNotes = if (replaceVault && !payload.includesNotes) dao.getAllNotes() else emptyList()
            val preservedLocalItemsById = if (replaceVault && !payload.includesNotes) {
                dao.getAllItemsIncludingDeleted().associateBy { it.id }
            } else emptyMap()
            if (replaceVault) {
                dao.getAllItemsIncludingDeleted().forEach {
                    dao.clearTagsForItem(it.id)
                    dao.deleteNotesForItem(it.id)
                    dao.deleteLinksForItem(it.id)
                    dao.deleteRadarState(it.id)
                    dao.hardDeleteItem(it.id)
                }
                dao.getAllTags().forEach {
                    dao.deleteItemTagsByTagId(it.id)
                    dao.deleteTagById(it.id)
                }
                dao.clearAllProgressLogs()
                dao.clearAllFranchises()
                dao.clearAllDrafts()
                dao.clearAllGhostMemory()
                dao.clearAllSyncQueue()
                dao.getAllSettings().forEach { existingSetting ->
                    if (BackupEngine.isExportableSettingKey(existingSetting.key)) {
                        dao.deleteSettingByKey(existingSetting.key)
                    }
                }
            }
            val currentItems = if (replaceVault) emptyList() else dao.getAllItemsIncludingDeleted()
            val currentById = currentItems.associateBy { it.id }.toMutableMap()
            val currentByCanonical = mutableMapOf<String, MediaItemEntity>()
            val currentByCustom = mutableMapOf<String, MediaItemEntity>()
            currentItems.forEach { item ->
                BackupEngine.canonicalProviderKey(item.source, item.providerId)?.let { key ->
                    val prev = currentByCanonical[key]
                    if (prev == null || item.lastProgressAt > prev.lastProgressAt) {
                        currentByCanonical[key] = item
                    }
                }
                BackupEngine.canonicalCustomKey(item.source, item.titleNorm, item.mediaType)?.let { cKey ->
                    val prev = currentByCustom[cKey]
                    if (prev == null || item.lastProgressAt > prev.lastProgressAt) {
                        currentByCustom[cKey] = item
                    }
                }
            }

            val idRemap = mutableMapOf<String, String>()
            val mergedItems = payload.items.map { incoming ->
                val canonicalKey = BackupEngine.canonicalProviderKey(incoming.source, incoming.providerId)
                val customKey = BackupEngine.canonicalCustomKey(incoming.source, incoming.titleNorm, incoming.mediaType)
                val existing = currentById[incoming.id]
                    ?: canonicalKey?.let { currentByCanonical[it] }
                    ?: customKey?.let { currentByCustom[it] }
                if (existing != null) {
                    merged++
                    val winner = BackupEngine.mergeItem(existing, incoming).copy(id = existing.id)
                    idRemap[incoming.id] = existing.id
                    currentById[existing.id] = winner
                    canonicalKey?.let { currentByCanonical[it] = winner }
                    customKey?.let { currentByCustom[it] = winner }
                    winner
                } else {
                    added++
                    idRemap[incoming.id] = incoming.id
                    currentById[incoming.id] = incoming
                    canonicalKey?.let { currentByCanonical[it] = incoming }
                    customKey?.let { currentByCustom[it] = incoming }
                    incoming
                }
            }
            dao.upsertItems(mergedItems)

            // CRITICAL: Remap tags by case-insensitive name so UNIQUE(name) never deletes an existing tag row
            // and silently orphans existing item_tags pointing to its UUID.
            val existingTagsByLower = dao.getAllTags()
                .associateBy { it.name.trim().lowercase() }
                .toMutableMap()
            val tagIdRemap = mutableMapOf<String, String>()
            payload.tags.forEach { incomingTag ->
                val nameKey = incomingTag.name.trim().lowercase()
                val existingTag = existingTagsByLower[nameKey]
                if (existingTag != null) {
                    tagIdRemap[incomingTag.id] = existingTag.id
                } else {
                    dao.upsertTag(incomingTag)
                    existingTagsByLower[nameKey] = incomingTag
                    tagIdRemap[incomingTag.id] = incomingTag.id
                }
            }
            val validTagIds = existingTagsByLower.values.map { it.id }.toSet()
            payload.itemTags.forEach { link ->
                val mappedItemId = idRemap[link.itemId] ?: link.itemId
                val mappedTagId = tagIdRemap[link.tagId] ?: link.tagId
                if (mappedItemId in currentById && mappedTagId in validTagIds) {
                    dao.attachTag(ItemTagEntity(mappedItemId, mappedTagId))
                }
            }
            payload.links.forEach { link ->
                val mappedFrom = idRemap[link.fromItemId] ?: link.fromItemId
                val mappedTo = idRemap[link.toItemId] ?: link.toItemId
                if (mappedFrom in currentById && mappedTo in currentById && mappedFrom != mappedTo) {
                    dao.upsertLink(
                        link.copy(
                            id = "${mappedFrom}_${mappedTo}_${link.relation}",
                            fromItemId = mappedFrom,
                            toItemId = mappedTo
                        )
                    )
                }
            }

            if (payload.includesNotes) {
                val existingNotesByKey = dao.getAllNotes().associateBy { "${it.itemId}:${it.pageIndex}" }
                payload.notes.forEach { note ->
                    val mappedItemId = idRemap[note.itemId] ?: note.itemId
                    if (mappedItemId !in currentById) return@forEach
                    val key = "$mappedItemId:${note.pageIndex}"
                    val prev = existingNotesByKey[key]
                    if (prev == null || note.updatedAt >= prev.updatedAt) {
                        val targetId = prev?.id ?: note.id
                        dao.upsertNotePage(note.copy(id = targetId, itemId = mappedItemId))
                    }
                }
            } else if (replaceVault && preservedLocalNotes.isNotEmpty()) {
                val remappedNotes = mutableMapOf<String, NotePageEntity>()
                preservedLocalNotes.forEach { note ->
                    val oldItem = preservedLocalItemsById[note.itemId] ?: return@forEach
                    val canonicalKey = BackupEngine.canonicalProviderKey(oldItem.source, oldItem.providerId)
                    val customKey = BackupEngine.canonicalCustomKey(oldItem.source, oldItem.titleNorm, oldItem.mediaType)
                    val targetItem = currentById[oldItem.id]
                        ?: canonicalKey?.let { currentByCanonical[it] }
                        ?: customKey?.let { currentByCustom[it] }
                        ?: return@forEach
                    val key = "${targetItem.id}:${note.pageIndex}"
                    val prev = remappedNotes[key]
                    if (prev == null || note.updatedAt >= prev.updatedAt) {
                        remappedNotes[key] = note.copy(itemId = targetItem.id)
                    }
                }
                remappedNotes.values.forEach { dao.upsertNotePage(it) }
            }

            val remappedLogs = payload.progressLogs.mapNotNull { log ->
                val mappedItemId = idRemap[log.itemId] ?: log.itemId
                if (mappedItemId !in currentById) null else log.copy(itemId = mappedItemId)
            }
            dao.insertProgressLogs(remappedLogs)

            payload.ghostMemory.forEach { dao.upsertGhostMemory(it) }
            payload.franchises.forEach { dao.upsertFranchise(it) }

            val existingRadarByItem = dao.getAllRadarStates().associateBy { it.itemId }
            payload.radarStates.forEach { rs ->
                val mappedItemId = idRemap[rs.itemId] ?: rs.itemId
                if (mappedItemId !in currentById) return@forEach
                val prev = existingRadarByItem[mappedItemId]
                if (prev == null || rs.lastCheckedAt >= prev.lastCheckedAt) {
                    dao.upsertRadarState(rs.copy(itemId = mappedItemId))
                }
            }

            val existingDraftsByKey = dao.getAllDrafts().associateBy { it.key }
            payload.drafts.forEach { draft ->
                val prev = existingDraftsByKey[draft.key]
                if (prev == null || draft.updatedAt >= prev.updatedAt) {
                    dao.upsertDraft(draft)
                }
            }

            payload.settings.forEach { s ->
                if (!BackupEngine.isExportableSettingKey(s.key)) return@forEach
                when (s.key) {
                    KEY_LAST_BACKUP_AT -> {
                        val currentTs = dao.getSetting(KEY_LAST_BACKUP_AT)?.toLongOrNull() ?: 0L
                        val incomingTs = s.value.toLongOrNull() ?: 0L
                        if (incomingTs >= currentTs) {
                            dao.upsertSetting(s)
                            settingsApplied++
                        }
                    }
                    KEY_USER_TAG_NAMES -> {
                        val localNames = getUserCreatedTagNamesLower()
                        val incomingNames = parseJsonStringList(s.value).map { it.trim().lowercase() }.toSet()
                        val mergedNames = (localNames + incomingNames).filter { it.isNotEmpty() }.sorted()
                        val arr = JSONArray()
                        mergedNames.forEach { arr.put(it) }
                        dao.upsertSetting(SettingEntity(KEY_USER_TAG_NAMES, arr.toString()))
                        settingsApplied++
                    }
                    else -> {
                        dao.upsertSetting(s)
                        settingsApplied++
                    }
                }
            }
            dao.sweepOrphanTags()
        }
        return RestoreOutcome.Restored(
            mergedCount = merged,
            addedCount = added,
            isLegacyV1 = payload.isLegacyV1,
            settingsApplied = settingsApplied
        )
    }

    suspend fun hasPreRestoreSnapshot(): Boolean =
        !dao.getSetting(KEY_PRE_RESTORE_SNAPSHOT).isNullOrBlank()

    suspend fun undoLastRestore(): RestoreOutcome {
        val snapshot = dao.getSetting(KEY_PRE_RESTORE_SNAPSHOT)
            ?: return RestoreOutcome.Invalid("No previous restore snapshot available.")
        val parsed = BackupEngine.parseAndValidate(snapshot)
        if (parsed !is BackupParseResult.Valid) {
            return RestoreOutcome.Invalid("Previous snapshot is unavailable or invalid.")
        }
        val payload = parsed.payload
        db.withTransaction {
            val allCurrent = dao.getAllItemsIncludingDeleted()
            allCurrent.forEach {
                dao.clearTagsForItem(it.id)
                dao.deleteNotesForItem(it.id)
                dao.deleteLinksForItem(it.id)
                dao.deleteRadarState(it.id)
                dao.hardDeleteItem(it.id)
            }
            dao.getAllTags().forEach {
                dao.deleteItemTagsByTagId(it.id)
                dao.deleteTagById(it.id)
            }
            dao.clearAllProgressLogs()
            dao.clearAllFranchises()
            dao.clearAllDrafts()
            dao.clearAllGhostMemory()
            dao.clearAllSyncQueue()
            dao.clearAllLogs()
            dao.getAllSettings().forEach { existingSetting ->
                if (BackupEngine.isExportableSettingKey(existingSetting.key)) {
                    dao.deleteSettingByKey(existingSetting.key)
                }
            }
            dao.upsertItems(payload.items)
            payload.tags.forEach { dao.upsertTag(it) }
            payload.itemTags.forEach { dao.attachTag(it) }
            payload.links.forEach { dao.upsertLink(it) }
            payload.notes.forEach { dao.upsertNotePage(it) }
            dao.insertProgressLogs(payload.progressLogs)
            payload.ghostMemory.forEach { dao.upsertGhostMemory(it) }
            payload.franchises.forEach { dao.upsertFranchise(it) }
            payload.radarStates.forEach { dao.upsertRadarState(it) }
            payload.drafts.forEach { dao.upsertDraft(it) }
            payload.settings.forEach {
                if (BackupEngine.isExportableSettingKey(it.key)) dao.upsertSetting(it)
            }
            dao.upsertSetting(SettingEntity(KEY_PRE_RESTORE_SNAPSHOT, ""))
        }
        return RestoreOutcome.Restored(
            mergedCount = 0,
            addedCount = payload.items.size,
            isLegacyV1 = false,
            settingsApplied = payload.settings.size
        )
    }

    suspend fun loadBlueprintCatalog(loader: TimelineBlueprintLoader, allowRemoteSync: Boolean = true): StoryBlueprintCatalog {
        val now = NovaTextUtils.utcNowMs()
        val bundled = loader.loadBundled()
        val cachedRow = dao.getMetaCache(TimelineBlueprintLoader.CACHE_KEY_MANIFEST)
        val cachedCatalog = if (cachedRow != null && cachedRow.json.isNotBlank()) {
            BlueprintCatalogParser.parseCatalog(cachedRow.json)
        } else {
            StoryBlueprintCatalog()
        }
        val mergedLocal = StoryBlueprintCatalog.mergeCatalogs(bundled, cachedCatalog)
        loader.updateMemoryCache(mergedLocal)

        val cacheFresh = cachedRow != null && cachedRow.expiresAt > now && cachedCatalog.version >= bundled.version
        if (!allowRemoteSync || cacheFresh) {
            return mergedLocal
        }
        return singleFlight.run("blueprint_manifest_sync") {
            val cachedEtag = dao.getSetting(TimelineBlueprintLoader.CACHE_KEY_ETAG)
            val synced = loader.fetchRemoteManifestIfProxyConfigured(cachedEtag)
            if (synced != null) {
                val (json, etag) = synced
                val remoteCatalog = BlueprintCatalogParser.parseCatalog(json)
                val mergedRemote = StoryBlueprintCatalog.mergeCatalogs(bundled, remoteCatalog)
                dao.upsertMetaCache(
                    MetaCacheEntity(
                        key = TimelineBlueprintLoader.CACHE_KEY_MANIFEST,
                        json = json,
                        fetchedAt = now,
                        expiresAt = now + TimelineBlueprintLoader.MANIFEST_TTL_MS
                    )
                )
                if (!etag.isNullOrBlank()) {
                    dao.upsertSetting(SettingEntity(TimelineBlueprintLoader.CACHE_KEY_ETAG, etag))
                }
                loader.updateMemoryCache(mergedRemote)
                return@run mergedRemote
            }
            mergedLocal
        }
    }

    suspend fun loadTmdbCollectionCached(collectionId: String, posterWidth: Int = 780): List<UnifiedMediaSummary> {
        if (collectionId.isBlank()) return emptyList()
        val now = NovaTextUtils.utcNowMs()
        val cacheKey = "tmdb_collection:$collectionId"
        val cached = dao.getMetaCache(cacheKey)
        if (cached != null && cached.expiresAt > now && cached.json.isNotBlank()) {
            val parsed = loadCachedSummaries(cacheKey)
            if (parsed.isNotEmpty()) return parsed
        }
        return singleFlight.run(cacheKey) {
            when (val res = tmdb.fetchCollection(collectionId, posterWidth)) {
                is ProviderResult.Success -> {
                    val list = res.data.second
                    if (list.isNotEmpty()) {
                        saveCachedSummaries(cacheKey, list, TimelineBlueprintLoader.TMDB_COLLECTION_TTL_MS)
                    }
                    list
                }
                is ProviderResult.Error -> {
                    // Graceful stale-while-revalidate fallback
                    if (cached != null) loadCachedSummaries(cacheKey) else emptyList()
                }
            }
        }
    }

    suspend fun getTimelineSkipFiller(): Boolean {
        val raw = dao.getSetting(KEY_TIMELINE_SKIP_FILLER)
        return raw?.toBooleanStrictOrNull() ?: true
    }

    suspend fun setTimelineSkipFiller(skipFiller: Boolean) {
        dao.upsertSetting(SettingEntity(KEY_TIMELINE_SKIP_FILLER, skipFiller.toString()))
    }

    suspend fun getTimelineFillerOverrides(): Map<String, Boolean> = runCatching {
        val raw = dao.getSetting(KEY_TIMELINE_FILLER_OVERRIDES) ?: return emptyMap()
        val obj = org.json.JSONObject(raw)
        buildMap {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                put(k, obj.optBoolean(k, true))
            }
        }
    }.getOrDefault(emptyMap())

    suspend fun saveTimelineFillerOverrides(overrides: Map<String, Boolean>) {
        val obj = org.json.JSONObject()
        overrides.forEach { (k, v) -> obj.put(k, v) }
        dao.upsertSetting(SettingEntity(KEY_TIMELINE_FILLER_OVERRIDES, obj.toString()))
    }

    suspend fun getTimelineContentFilters(): Map<String, com.example.domain.TimelineContentFilter> {
        val storedRaw = dao.getSetting(KEY_TIMELINE_CONTENT_FILTERS)
        val decoded = com.example.domain.TimelineContentFilter.decodeMap(storedRaw).toMutableMap()
        // Auto-migrate any legacy filler-only overrides that haven't moved to the new schema yet
        val legacyOverrides = getTimelineFillerOverrides()
        var migrated = false
        legacyOverrides.forEach { (key, skipFiller) ->
            if (key !in decoded) {
                decoded[key] = com.example.domain.TimelineContentFilter(includeFillers = !skipFiller)
                migrated = true
            }
        }
        if (migrated) {
            saveTimelineContentFilters(decoded)
        }
        return decoded
    }

    suspend fun saveTimelineContentFilters(filters: Map<String, com.example.domain.TimelineContentFilter>) {
        val encoded = com.example.domain.TimelineContentFilter.encodeMap(filters)
        dao.upsertSetting(SettingEntity(KEY_TIMELINE_CONTENT_FILTERS, encoded))
    }

    suspend fun saveSpoilerTeaser(teaser: com.example.domain.SpoilerTeaserResult) {
        if (teaser.verifiedKey.isBlank() || teaser.hookText.isBlank()) return
        val now = NovaTextUtils.utcNowMs()
        dao.upsertMetaCache(
            MetaCacheEntity(
                key = teaser.verifiedKey,
                json = teaser.toJson(),
                fetchedAt = now,
                expiresAt = now + (30L * 24L * 3_600_000L)
            )
        )
    }

    suspend fun loadSpoilerTeaser(cacheKey: String): com.example.domain.SpoilerTeaserResult? {
        if (cacheKey.isBlank()) return null
        val row = dao.getMetaCache(cacheKey) ?: return null
        return com.example.domain.SpoilerTeaserResult.fromJson(row.json)
    }

    suspend fun getRemindMeKeys(): Set<String> = runCatching {
        val raw = dao.getSetting(KEY_REMIND_ME_KEYS) ?: return emptySet()
        parseJsonStringList(raw).map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
    }.getOrDefault(emptySet())

    suspend fun toggleRemindMeKey(canonicalKey: String): Pair<Boolean, Set<String>> {
        val norm = canonicalKey.trim().lowercase()
        if (norm.isBlank()) return false to getRemindMeKeys()
        val current = getRemindMeKeys().toMutableSet()
        val nowReminded = if (norm in current) {
            current.remove(norm)
            false
        } else {
            current.add(norm)
            true
        }
        val arr = JSONArray().apply { current.sorted().forEach { put(it) } }
        dao.upsertSetting(SettingEntity(KEY_REMIND_ME_KEYS, arr.toString()))
        return nowReminded to current.toSet()
    }

    suspend fun getCachedCast(source: String, providerId: String): List<UnifiedCastMember> {
        val key = CastSyncEngine.cacheKeyFor(source, providerId)
        val cached = dao.getMetaCache(key) ?: return emptyList()
        val castMediaType = if (source.equals("anilist", ignoreCase = true)) "anime" else "series"
        return com.example.domain.CastPortraitGate.verifyAndRankCast(
            CastSyncEngine.decodeFromJson(cached.json),
            castMediaType
        )
    }

    suspend fun syncCastWithCache(
        source: String,
        providerId: String,
        freshCast: List<UnifiedCastMember>,
        castComplete: Boolean
    ): CastDiffResult {
        val key = CastSyncEngine.cacheKeyFor(source, providerId)
        val castMediaType = if (source.equals("anilist", ignoreCase = true)) "anime" else "series"
        val existing = com.example.domain.CastPortraitGate.verifyAndRankCast(
            getCachedCast(source, providerId),
            castMediaType
        )
        val sanitizedFresh = com.example.domain.CastPortraitGate.verifyAndRankCast(
            freshCast,
            castMediaType
        )
        val diff = CastSyncEngine.diffAndMerge(
            cached = existing,
            fresh = sanitizedFresh,
            isComplete = castComplete
        )
        val verifiedMerged = com.example.domain.CastPortraitGate.verifyAndRankCast(
            diff.mergedCast,
            castMediaType
        )
        if (!diff.skippedDueToIncompleteResponse && verifiedMerged.isNotEmpty()) {
            val now = NovaTextUtils.utcNowMs()
            dao.upsertMetaCache(
                MetaCacheEntity(
                    key = key,
                    json = CastSyncEngine.encodeToJson(verifiedMerged),
                    fetchedAt = now,
                    expiresAt = now + CastSyncEngine.CAST_TTL_MS
                )
            )
        }
        return diff.copy(mergedCast = verifiedMerged)
    }

    suspend fun getDiscoveredUpcomingFor(universeKey: String): List<UnifiedMediaSummary> {
        val norm = universeKey.trim().lowercase()
        if (norm.isBlank()) return emptyList()
        val cached = dao.getMetaCache("$KEY_DISCOVERED_UPCOMING_PREFIX$norm") ?: return emptyList()
        return decodeUpcomingSummaries(cached.json)
    }

    suspend fun getAllDiscoveredUpcoming(universeKeys: Collection<String>): Map<String, List<UnifiedMediaSummary>> {
        if (universeKeys.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, List<UnifiedMediaSummary>>()
        universeKeys.distinct().forEach { key ->
            val items = getDiscoveredUpcomingFor(key)
            if (items.isNotEmpty()) result[key] = items
        }
        return result
    }

    /**
     * Dynamically discovers officially announced/scheduled upcoming entries for studio-gated
     * universes (e.g., Marvel Studios, DC Studios, Lucasfilm) via TMDB `/discover` and caches them
     * cleanly in `meta_cache` without touching the user's Vault or backup size.
     */
    suspend fun discoverUpcomingForFranchise(
        universeKey: String,
        blueprint: StoryOrderBlueprint?,
        forceRefresh: Boolean = false
    ): List<UnifiedMediaSummary> {
        val norm = universeKey.trim().lowercase()
        if (norm.isBlank()) return emptyList()
        val cacheKey = "$KEY_DISCOVERED_UPCOMING_PREFIX$norm"
        val now = NovaTextUtils.utcNowMs()
        val cached = dao.getMetaCache(cacheKey)
        if (!forceRefresh && cached != null && cached.expiresAt > now) {
            return decodeUpcomingSummaries(cached.json)
        }
        val companies = FranchiseCrossCheckGate.officialCompanyIdsFor(norm)
        if (companies.isEmpty() || !tmdb.isConfigured) {
            return cached?.let { decodeUpcomingSummaries(it.json) }.orEmpty()
        }
        return singleFlight.run("discover_up:$norm") {
            val todayIso = com.example.domain.MediaTerminology.todayIsoDate()
            val merged = LinkedHashMap<String, UnifiedMediaSummary>()
            var fetchedAny = false
            for (cid in companies.take(2)) {
                when (val mRes = tmdb.discoverUpcomingByCompany(cid, isMovie = true, minReleaseDateIso = todayIso, posterWidth = 780)) {
                    is ProviderResult.Success -> {
                        fetchedAny = true
                        mRes.data.forEach { s ->
                            val enriched = s.copy(productionCompanyIds = s.productionCompanyIds + cid)
                            if (FranchiseCrossCheckGate.isVerifiedForFranchise(
                                    candidate = enriched,
                                    targetUniverseKey = norm,
                                    targetBlueprint = blueprint,
                                    knownCollectionIds = blueprint?.matchCollectionIds.orEmpty()
                                )
                            ) {
                                merged.putIfAbsent(CanonicalMediaMatcher.canonicalKey(enriched.source, enriched.providerId), enriched)
                            }
                        }
                    }
                    is ProviderResult.Error -> Unit
                }
                when (val tRes = tmdb.discoverUpcomingByCompany(cid, isMovie = false, minReleaseDateIso = todayIso, posterWidth = 780)) {
                    is ProviderResult.Success -> {
                        fetchedAny = true
                        tRes.data.forEach { s ->
                            val enriched = s.copy(productionCompanyIds = s.productionCompanyIds + cid)
                            if (FranchiseCrossCheckGate.isVerifiedForFranchise(
                                    candidate = enriched,
                                    targetUniverseKey = norm,
                                    targetBlueprint = blueprint,
                                    knownCollectionIds = blueprint?.matchCollectionIds.orEmpty()
                                )
                            ) {
                                merged.putIfAbsent(CanonicalMediaMatcher.canonicalKey(enriched.source, enriched.providerId), enriched)
                            }
                        }
                    }
                    is ProviderResult.Error -> Unit
                }
            }
            if (fetchedAny) {
                val list = merged.values.sortedBy { it.releaseDate.ifBlank { "9999-99-99" } }
                dao.upsertMetaCache(
                    MetaCacheEntity(
                        key = cacheKey,
                        json = encodeUpcomingSummaries(list),
                        fetchedAt = now,
                        expiresAt = now + UPCOMING_DISCOVERY_TTL_MS
                    )
                )
                list
            } else {
                // Offline/error safety: preserve previous cached roadmap
                cached?.let { decodeUpcomingSummaries(it.json) }.orEmpty()
            }
        }
    }

    private fun encodeUpcomingSummaries(items: List<UnifiedMediaSummary>): String {
        val arr = JSONArray()
        items.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("src", s.source)
                    put("id", s.providerId)
                    put("mt", s.mediaType)
                    put("t", s.title)
                    if (!s.posterUrl.isNullOrBlank()) put("p", s.posterUrl)
                    if (!s.backdropUrl.isNullOrBlank()) put("b", s.backdropUrl)
                    if (!s.providerFormat.isNullOrBlank()) put("f", s.providerFormat)
                    put("as", s.airingStatus)
                    put("rd", s.releaseDate)
                    if (!s.releaseStatusLabel.isNullOrBlank()) put("sl", s.releaseStatusLabel)
                    if (s.productionCompanyIds.isNotEmpty()) {
                        put("co", JSONArray().apply { s.productionCompanyIds.forEach { put(it) } })
                    }
                }
            )
        }
        return arr.toString()
    }

    private fun decodeUpcomingSummaries(raw: String?): List<UnifiedMediaSummary> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "").trim()
                    val title = o.optString("t", "").trim()
                    if (id.isEmpty() || title.isEmpty()) continue
                    val coArr = o.optJSONArray("co")
                    val coList = if (coArr != null) {
                        List(coArr.length()) { coArr.optInt(it, 0) }.filter { it > 0 }.toSet()
                    } else emptySet()
                    add(
                        UnifiedMediaSummary(
                            source = o.optString("src", "tmdb"),
                            providerId = id,
                            mediaType = o.optString("mt", "movie"),
                            title = title,
                            posterUrl = o.optString("p", "").takeIf { it.isNotBlank() && it != "null" },
                            backdropUrl = o.optString("b", "").takeIf { it.isNotBlank() && it != "null" },
                            providerFormat = o.optString("f", "").takeIf { it.isNotBlank() && it != "null" },
                            airingStatus = o.optString("as", "upcoming"),
                            releaseDate = o.optString("rd", ""),
                            productionCompanyIds = coList,
                            releaseStatusLabel = o.optString("sl", "").takeIf { it.isNotBlank() && it != "null" }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun loadDetailsWithCache(
        source: String,
        providerId: String,
        mediaType: String,
        width: Int,
        seasonNumber: Int? = null
    ): ProviderResult<UnifiedMediaDetails> {
        val seasonSuffix = if (source == "tmdb" && seasonNumber != null && seasonNumber > 0) ":s$seasonNumber" else ""
        val cacheKey = "details:$source:$providerId$seasonSuffix"
        return singleFlight.run(cacheKey) {
            val rawResult = when (source) {
                "tmdb" -> tmdb.fetchDetails(providerId, mediaType, width, seasonNumber = seasonNumber)
                else -> aniList.fetchDetails(providerId)
            }
            if (rawResult is ProviderResult.Success) {
                var enriched = rawResult.data
                if (source == "tmdb" &&
                    !enriched.belongsToCollectionId.isNullOrBlank() &&
                    enriched.relations.isEmpty()
                ) {
                    val colParts = loadTmdbCollectionCached(enriched.belongsToCollectionId, width)
                    if (colParts.size > 1) {
                        val rels = colParts.map { UnifiedRelation(relationType = "MOVIE", summary = it) }
                        enriched = enriched.copy(relations = rels)
                    }
                }
                // Upgrade missing AniList landscape hero banners via verified TMDB backdrop
                if (source == "anilist" && tmdb.isConfigured) {
                    val curBackdrop = enriched.summary.backdropUrl
                    val lacksTrueLandscape = curBackdrop.isNullOrBlank() ||
                        curBackdrop == enriched.summary.posterUrl ||
                        curBackdrop.contains("/cover/", ignoreCase = true)
                    if (lacksTrueLandscape && !enriched.summary.mediaType.equals("manga", ignoreCase = true)) {
                        val isMovie = enriched.summary.mediaType.equals("movie", ignoreCase = true) ||
                            enriched.summary.providerFormat.equals("MOVIE", ignoreCase = true)
                        val tmdbArt = runCatching {
                            tmdb.fetchFallbackArtwork(
                                title = enriched.summary.title,
                                isMovie = isMovie,
                                expectedReleaseDate = enriched.summary.releaseDate
                            )
                        }.getOrNull()
                        val landscapeBackdrop = tmdbArt?.second?.takeIf { it.isNotBlank() }
                        if (landscapeBackdrop != null) {
                            enriched = enriched.copy(
                                summary = enriched.summary.copy(backdropUrl = landscapeBackdrop)
                            )
                        }
                    }
                }
                val diff = syncCastWithCache(
                    source = source,
                    providerId = providerId,
                    freshCast = enriched.cast,
                    castComplete = enriched.castFetchedComplete
                )
                return@run ProviderResult.Success(enriched.copy(cast = diff.mergedCast))
            }
            rawResult
        }.also { result ->
            // Suppress alarming Health Inbox entries for offline/network errors and expected paced api_limit cooldowns
            if (result is ProviderResult.Error && result.category != "network" && result.category != "api_limit") {
                logSystemHealth(
                    category = result.category,
                    title = "Details Sync Notice",
                    humanText = "What happened: ${result.message}. Your data is safe on this device. Next step: retry when online.",
                    rawDetails = "$cacheKey (${result.code})"
                )
            } else if (result is ProviderResult.Error && result.category == "api_limit") {
                Log.d("NOVA_LIMIT", "Quietly pacing $cacheKey: ${result.message}")
            }
        }
    }

    /**
     * Tier-1 cross-API artwork fallback: if an entry (typically AniList OVA/special) lacks a poster
     * or its cover fails to load, silently query TMDB for matching artwork and cache it in Room.
     */
    suspend fun resolveFallbackArtwork(item: MediaItemEntity): Boolean {
        if (!tmdb.isConfigured) return false
        val found = tmdb.fetchFallbackArtwork(
            title = item.title,
            isMovie = item.isMovie,
            expectedReleaseDate = item.releaseDate
        ) ?: return false
        val (poster, backdrop) = found
        if (poster.isNullOrBlank()) return false
        val now = NovaTextUtils.utcNowMs()
        dao.updateItemArtwork(
            id = item.id,
            posterUrl = poster,
            backdropUrl = backdrop?.takeIf { it.isNotBlank() } ?: item.backdropUrl?.takeIf { it.isNotBlank() && it != item.posterUrl },
            updatedAt = now
        )
        return true
    }

    /**
     * Hydrates missing poster/backdrop AND authoritative per-season counts directly from
     * the item's primary provider (AniList/TMDB), falling back to TMDB title artwork search.
     */
    suspend fun hydrateArtworkAndSeasons(item: MediaItemEntity, posterWidth: Int = 780): MediaItemEntity? {
        val cleanSource = item.source.lowercase().trim()
        val cleanProviderId = item.providerId.trim()
        if (cleanSource in setOf("tmdb", "anilist") && cleanProviderId.isNotBlank()) {
            when (val res = loadDetailsWithCache(cleanSource, cleanProviderId, item.mediaType, posterWidth, seasonNumber = item.season)) {
                is ProviderResult.Success -> {
                    val synced = syncItemFromProviderSummary(
                        itemId = item.id,
                        summary = res.data.summary,
                        explicitAiredCount = res.data.airedCount,
                        remoteDetails = res.data
                    )
                    // Silently distill & cache verified mystery spoiler teaser during add / Timeline Builder hydration
                    val synopsisForTeaser = res.data.fullSynopsis.ifBlank { res.data.summary.synopsis }
                    if (synopsisForTeaser.isNotBlank()) {
                        runCatching {
                            val teaser = com.example.domain.SpoilerTeaserEngine.distill(
                                title = res.data.summary.title.ifBlank { item.title },
                                mediaType = res.data.summary.mediaType.ifBlank { item.mediaType },
                                rawSynopsis = synopsisForTeaser,
                                source = cleanSource,
                                providerId = cleanProviderId,
                                explicitSeason = item.season,
                                genres = res.data.summary.genres,
                                verified = true
                            )
                            saveSpoilerTeaser(teaser)
                        }
                    }
                    if (synced != null && !synced.posterUrl.isNullOrBlank()) {
                        return synced
                    }
                    // If provider returned no poster, fall back to TMDB cross-API artwork lookup
                    if (resolveFallbackArtwork(synced ?: item)) {
                        return dao.getItemById(item.id)
                    }
                    return synced
                }
                is ProviderResult.Error -> {
                    if (item.posterUrl.isNullOrBlank() && resolveFallbackArtwork(item)) {
                        return dao.getItemById(item.id)
                    }
                }
            }
        } else if (item.posterUrl.isNullOrBlank()) {
            if (resolveFallbackArtwork(item)) {
                return dao.getItemById(item.id)
            }
        }
        return item
    }

    suspend fun isStatusNotifEnabled(status: String): Boolean {
        val key = notifKeyForStatus(status)
        val defaultOn = !status.equals("dropped", ignoreCase = true)
        return dao.getSetting(key)?.toBooleanStrictOrNull() ?: defaultOn
    }

    suspend fun setStatusNotifEnabled(status: String, enabled: Boolean) {
        dao.upsertSetting(SettingEntity(notifKeyForStatus(status), enabled.toString()))
    }

    suspend fun getAllStatusNotifPrefs(): Map<String, Boolean> {
        return ALL_VAULT_STATUSES.associateWith { isStatusNotifEnabled(it) }
    }

    suspend fun getTimelineSagaNotifEnabled(): Boolean {
        return dao.getSetting(KEY_NOTIF_TIMELINE_SAGAS)?.toBooleanStrictOrNull() ?: true
    }

    suspend fun setTimelineSagaNotifEnabled(enabled: Boolean) {
        dao.upsertSetting(SettingEntity(KEY_NOTIF_TIMELINE_SAGAS, enabled.toString()))
    }

    /**
     * Resolves and caches ONLY a verified franchise-level logo (Room meta_cache v2 for 30 days).
     * Never falls back to a single movie's or show's logo (e.g., Captain America for MCU).
     * Returns null when no verified franchise emblem exists so the UI shows a crisp monogram badge.
     */
    suspend fun loadFranchiseLogoCached(
        franchiseKey: String,
        blueprint: StoryOrderBlueprint?,
        sampleItem: MediaItemEntity?
    ): String? {
        val normKey = franchiseKey.lowercase().trim()
        if (normKey.isBlank()) return null

        blueprint?.logoUrl?.takeIf { it.isNotBlank() }?.let { return it }

        val cacheKey = "$FRANCHISE_LOGO_V2_PREFIX$normKey"
        val now = NovaTextUtils.utcNowMs()
        val cached = dao.getMetaCache(cacheKey)
        if (cached != null && cached.expiresAt > now) {
            return cached.json.takeIf { it.isNotBlank() && it != "NONE" && it != LOGO_SENTINEL_MONOGRAM }
        }

        val targetName = blueprint?.name ?: sampleItem?.franchiseId?.takeIf { it.isNotBlank() } ?: normKey
        val fetched: String? = singleFlight.run(cacheKey) {
            if (!tmdb.isConfigured || blueprint == null) return@run null
            val colIds = blueprint.matchCollectionIds.filter { it.isNotBlank() }
            for (colId in colIds) {
                val colName = tmdb.fetchCollectionName(colId)
                if (isVerifiedFranchiseCollectionMatch(colName, normKey, targetName)) {
                    val colLogo = tmdb.fetchFranchiseLogo("collection", colId)
                    if (!colLogo.isNullOrBlank()) return@run colLogo
                }
            }
            // Strictly refuse single-movie/episode logo fallbacks; UI renders a refined monogram badge instead.
            null
        }

        dao.upsertMetaCache(
            MetaCacheEntity(
                key = cacheKey,
                json = fetched.orEmpty().ifBlank { LOGO_SENTINEL_MONOGRAM },
                fetchedAt = now,
                expiresAt = now + TimelineBlueprintLoader.LOGO_CACHE_TTL_MS
            )
        )
        return fetched
    }

    /**
     * Silently appends newly discovered canon nodes (new phases, sagas, movies, arcs)
     * as `watchlist` (Plan) for every franchise Timeline the user already tracks.
     * Strictly skips items present in active Vault or Trash.
     */
    suspend fun syncSavedTimelinesFromCatalog(catalog: StoryBlueprintCatalog): List<TimelineAppendPlan> {
        if (catalog.blueprints.isEmpty()) return emptyList()
        val allRows = dao.getAllItemsIncludingDeleted()
        val active = allRows.filter { it.deletedAt == null }
        val trashed = allRows.filter { it.deletedAt != null }
        val plans = TimelineSyncEngine.computeAutoAppendPlans(
            catalog = catalog,
            activeItems = active,
            trashedItems = trashed
        )
        if (plans.isEmpty()) return emptyList()

        val appliedPlans = mutableListOf<TimelineAppendPlan>()
        for (plan in plans) {
            val actuallyAdded = mutableListOf<com.example.domain.BlueprintNode>()
            val chainIds = mutableListOf<String>()
            for (node in plan.newNodes) {
                val summary = UnifiedMediaSummary(
                    source = node.source,
                    providerId = node.providerId,
                    mediaType = node.mediaType,
                    title = node.title,
                    posterUrl = node.posterUrl,
                    totalEpisodes = node.totalEpisodes,
                    runtimeMin = node.runtimeMin,
                    providerFormat = node.format,
                    releaseDate = node.releaseDate,
                    franchiseKey = plan.blueprintKey
                )
                when (val outcome = addFromSummary(summary, status = "watchlist")) {
                    is AddItemOutcome.Added -> {
                        actuallyAdded.add(node)
                        chainIds.add(outcome.item.id)
                    }
                    is AddItemOutcome.Duplicate -> chainIds.add(outcome.existing.id)
                    is AddItemOutcome.InTrash -> Unit
                }
            }
            for (i in 0 until chainIds.size - 1) {
                linkItems(chainIds[i], chainIds[i + 1], "suggested_path")
            }
            if (actuallyAdded.isNotEmpty()) {
                val lead = actuallyAdded.first().title
                val body = if (actuallyAdded.size == 1) {
                    "$lead was added to your ${plan.franchiseName} Timeline as Plan."
                } else {
                    "$lead & ${actuallyAdded.size - 1} more new entries were added to Plan."
                }
                appliedPlans.add(
                    plan.copy(
                        newNodes = actuallyAdded,
                        notificationBody = body
                    )
                )
            }
        }
        return appliedPlans
    }

    /**
     * Global, idempotent background self-healing Timeline reconciler (phones & tablets).
     * 1. Applies every declared idCorrection (e.g., tmdb:213305 -> tmdb:213375 VisionQuest,
     *    tmdb:1228246 -> tmdb:1228710 The Mandalorian and Grogu): removes the wrong linked entry,
     *    migrates compatible user notes/tags/links, inserts the verified replacement node, and
     *    returns IDs needing silent poster/season hydration.
     * 2. Re-checks quarantined mismatches ONCE per catalog revision / 24h cooldown and blocks
     *    overwrites if still invalid.
     */
    suspend fun reconcileAndHealTimelinesFromCatalog(catalog: StoryBlueprintCatalog): List<String> {
        if (catalog.blueprints.isEmpty()) return emptyList()
        val now = NovaTextUtils.utcNowMs()
        val hydratedTargets = mutableListOf<String>()

        for (bp in catalog.blueprints) {
            if (bp.idCorrections.isEmpty()) continue
            val allRows = dao.getAllItemsIncludingDeleted()
            val active = allRows.filter { it.deletedAt == null }
            val trashedKeys = allRows
                .filter { it.deletedAt != null && it.providerId.isNotBlank() }
                .map { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
                .toSet()

            for (corr in bp.idCorrections) {
                val wrongItem = active.firstOrNull {
                    CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) == corr.normalizedWrongKey
                } ?: continue

                val rightNode = bp.nodes.firstOrNull { it.canonicalKey == corr.normalizedRightKey } ?: continue
                val existingRight = active.firstOrNull {
                    CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) == corr.normalizedRightKey
                }

                val existingLinks = dao.getAllLinks().filter {
                    it.fromItemId == wrongItem.id || it.toItemId == wrongItem.id
                }
                val oldTagIds = dao.getTagIdsForItem(wrongItem.id)
                val oldNotes = dao.getAllNotes().filter { it.itemId == wrongItem.id }

                val replacementId: String? = when {
                    existingRight != null -> {
                        // Migrate tags & notes only if destination is empty
                        oldTagIds.forEach { tid -> dao.attachTag(ItemTagEntity(existingRight.id, tid)) }
                        val rightHasNotes = dao.getAllNotes().any { it.itemId == existingRight.id }
                        if (!rightHasNotes && oldNotes.isNotEmpty()) {
                            oldNotes.forEach { n ->
                                dao.upsertNotePage(n.copy(id = "${existingRight.id}_p${n.pageIndex}", itemId = existingRight.id))
                            }
                        }
                        existingRight.id
                    }
                    corr.normalizedRightKey in trashedKeys -> null
                    else -> {
                        val summary = UnifiedMediaSummary(
                            source = rightNode.source,
                            providerId = rightNode.providerId,
                            mediaType = rightNode.mediaType,
                            title = rightNode.title,
                            posterUrl = rightNode.posterUrl,
                            totalEpisodes = rightNode.totalEpisodes,
                            runtimeMin = rightNode.runtimeMin,
                            providerFormat = rightNode.format,
                            releaseDate = rightNode.releaseDate,
                            franchiseKey = bp.key
                        )
                        val preservedStatus = if (wrongItem.title.equals(corr.wrongTitle, ignoreCase = true)) {
                            "watchlist" // Do not carry watch progress from an unrelated documentary
                        } else {
                            wrongItem.status
                        }
                        when (val outcome = addFromSummary(summary, status = preservedStatus)) {
                            is AddItemOutcome.Added -> {
                                val added = outcome.item
                                if (wrongItem.pinned) {
                                    dao.updateItem(added.copy(pinned = true, updatedAt = now))
                                }
                                oldTagIds.forEach { tid -> dao.attachTag(ItemTagEntity(added.id, tid)) }
                                oldNotes.forEach { n ->
                                    dao.upsertNotePage(n.copy(id = "${added.id}_p${n.pageIndex}", itemId = added.id))
                                }
                                added.id
                            }
                            is AddItemOutcome.Duplicate -> {
                                oldTagIds.forEach { tid -> dao.attachTag(ItemTagEntity(outcome.existing.id, tid)) }
                                val destHasNotes = dao.getAllNotes().any { it.itemId == outcome.existing.id }
                                if (!destHasNotes && oldNotes.isNotEmpty()) {
                                    oldNotes.forEach { n ->
                                        dao.upsertNotePage(n.copy(id = "${outcome.existing.id}_p${n.pageIndex}", itemId = outcome.existing.id))
                                    }
                                }
                                outcome.existing.id
                            }
                            is AddItemOutcome.InTrash -> null
                        }
                    }
                }

                // Vault protection: NEVER delete a Vault entry if no verified replacement exists in Room.
                val verifiedReplacement = replacementId?.let { dao.getItemById(it) }
                if (replacementId == null || verifiedReplacement == null) {
                    dao.upsertSetting(SettingEntity(com.example.domain.IdentityIntegrityGate.QUARANTINE_SETTING_PREFIX + corr.normalizedWrongKey, ""))
                    logSystemHealth(
                        category = "integrity",
                        title = "Kept Vault Entry Safe",
                        humanText = "Skipped auto-replacing '${wrongItem.title}' (${corr.normalizedWrongKey}) because verified '${rightNode.title}' isn't active in your Vault. Your item was kept untouched.",
                        rawDetails = corr.reason.ifBlank { "Catalog v${catalog.version} idCorrection deferred" }
                    )
                    continue
                }

                // Re-wire neighbors around the verified replacement node
                existingLinks.forEach { link ->
                    val nextFrom = if (link.fromItemId == wrongItem.id) replacementId else link.fromItemId
                    val nextTo = if (link.toItemId == wrongItem.id) replacementId else link.toItemId
                    if (nextFrom != nextTo) {
                        dao.upsertLink(
                            ItemLinkEntity(
                                id = "${nextFrom}_${nextTo}_${link.relation}",
                                fromItemId = nextFrom,
                                toItemId = nextTo,
                                relation = link.relation,
                                createdAt = link.createdAt
                            )
                        )
                    }
                }
                hydratedTargets.add(replacementId)

                // Cleanly unlink & remove the duplicate wrong stub ONLY after verified replacement is persisted
                dao.deleteLinksForItem(wrongItem.id)
                dao.clearTagsForItem(wrongItem.id)
                dao.deleteNotesForItem(wrongItem.id)
                dao.deleteProgressLogsForItem(wrongItem.id)
                dao.deleteRadarState(wrongItem.id)
                dao.hardDeleteItem(wrongItem.id)
                dao.upsertSetting(SettingEntity(com.example.domain.IdentityIntegrityGate.QUARANTINE_SETTING_PREFIX + corr.normalizedWrongKey, ""))

                logSystemHealth(
                    category = "integrity",
                    title = "Timeline Auto-Repaired",
                    humanText = "Replaced '${wrongItem.title}' (${corr.normalizedWrongKey}) with verified '${rightNode.title}' (${corr.normalizedRightKey}) in your ${bp.name} Timeline.",
                    rawDetails = corr.reason.ifBlank { "Catalog v${catalog.version} idCorrection" }
                )
            }
        }

        // Single-attempt background re-check for any quarantined items past cooldown or on new catalog revision
        val activeNow = dao.getAllActiveItems()
        var rechecksDone = 0
        for (item in activeNow) {
            if (rechecksDone >= 3) break // Gentle API budget per sync pass
            val cKey = CanonicalMediaMatcher.canonicalKey(item.source, item.providerId)
            val qKey = com.example.domain.IdentityIntegrityGate.QUARANTINE_SETTING_PREFIX + cKey
            val record = com.example.domain.QuarantineRecord.fromJson(dao.getSetting(qKey)) ?: continue
            if (!record.shouldRecheck(now, catalog.version)) continue
            rechecksDone++
            when (val res = loadDetailsWithCache(item.source, item.providerId, item.mediaType, width = 780)) {
                is ProviderResult.Success -> {
                    val check = com.example.domain.IdentityIntegrityGate.verifyProviderMatch(
                        expectedTitle = item.title,
                        expectedMediaType = item.mediaType,
                        expectedReleaseDate = item.releaseDate,
                        expectedAltTitles = parseJsonStringList(item.altTitlesJson),
                        candidate = res.data.summary
                    )
                    if (check.isVerified) {
                        dao.upsertSetting(SettingEntity(qKey, ""))
                        syncItemFromProviderSummary(item.id, res.data.summary, res.data.airedCount, res.data)
                        hydratedTargets.add(item.id)
                    } else {
                        val updated = record.copy(
                            catalogVersion = catalog.version,
                            recheckAttempts = record.recheckAttempts + 1,
                            lastRecheckAtMs = now
                        )
                        dao.upsertSetting(SettingEntity(qKey, updated.toJson()))
                    }
                }
                is ProviderResult.Error -> {
                    // Network error doesn't burn the recheck attempt
                }
            }
        }

        // Silently fix any saved unreleased title whose airingStatus was wrongly persisted as "finished"/"unknown"
        val todayIso = com.example.domain.MediaTerminology.todayIsoDate(now)
        val remainingActive = dao.getAllActiveItems()
        for (item in remainingActive) {
            val shouldBeUpcoming = com.example.domain.MediaTerminology.isFutureReleaseDate(item.releaseDate, todayIso)
            if (shouldBeUpcoming && !com.example.domain.MediaTerminology.isUnreleasedStatus(item.airingStatus)) {
                val untouched = item.watchCount == 0 && item.episode == 0 && item.chapter == 0
                val nextStatus = if (untouched) "watchlist" else item.status
                dao.updateItem(
                    item.copy(
                        airingStatus = "upcoming",
                        status = nextStatus,
                        updatedAt = now
                    )
                )
            }
        }

        dao.upsertSetting(SettingEntity(KEY_LAST_HEALED_CATALOG_VER, catalog.version.toString()))
        return hydratedTargets.distinct()
    }

    /**
     * Applies compact edge-cached delta updates from /nova/radar/digest.json directly into
     * matching Vault entries and returns canonical keys covered so background sync skips
     * redundant per-title API calls.
     */
    suspend fun applyRadarDigestPatches(patches: List<RadarDigestPatch>): Set<String> {
        if (patches.isEmpty()) return emptySet()
        val now = NovaTextUtils.utcNowMs()
        val todayIso = com.example.domain.MediaTerminology.todayIsoDate(now)
        val patchMap = patches.associateBy { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
        val active = dao.getAllActiveItems()
        val coveredKeys = mutableSetOf<String>()

        for (item in active) {
            val cKey = CanonicalMediaMatcher.canonicalKey(item.source, item.providerId)
            val patch = patchMap[cKey] ?: continue
            coveredKeys.add(cKey)
            val nextRelease = patch.releaseDate ?: item.releaseDate
            val rawStatus = patch.airingStatus ?: item.airingStatus
            val nextAiringStatus = if (com.example.domain.MediaTerminology.isFutureReleaseDate(nextRelease, todayIso)) {
                "upcoming"
            } else rawStatus
            val nextRuntime = patch.runtimeMin?.takeIf { it > 0 } ?: item.runtimeMin
            val nextRuntimeSource = if (patch.runtimeMin != null && patch.runtimeMin > 0 && item.runtimeSource != "user") {
                "provider"
            } else item.runtimeSource
            val nextTotalEp = patch.totalEpisodes ?: item.totalEpisodes
            val nextAiringAt = patch.nextAiringAt ?: item.nextAiringAt
            val nextAiringEp = patch.nextAiringEp ?: item.nextAiringEp

            val changed = nextRelease != item.releaseDate ||
                nextAiringStatus != item.airingStatus ||
                nextRuntime != item.runtimeMin ||
                nextRuntimeSource != item.runtimeSource ||
                nextTotalEp != item.totalEpisodes ||
                nextAiringAt != item.nextAiringAt ||
                nextAiringEp != item.nextAiringEp

            if (changed) {
                dao.updateItem(
                    item.copy(
                        releaseDate = nextRelease,
                        airingStatus = nextAiringStatus,
                        runtimeMin = nextRuntime,
                        runtimeSource = nextRuntimeSource,
                        totalEpisodes = nextTotalEp,
                        nextAiringAt = nextAiringAt,
                        nextAiringEp = nextAiringEp,
                        updatedAt = now
                    )
                )
            }
        }
        return coveredKeys
    }

    fun computeSmartNoteCapacity(mediaType: String, totalEpisodes: Int?, mode: String = "auto"): Int {
        val isMovie = mediaType.equals("movie", ignoreCase = true)
        return when (mode.lowercase()) {
            "light" -> if (isMovie) 2 else 3
            "detailed" -> when {
                isMovie -> 10
                totalEpisodes != null && totalEpisodes > 150 -> 35
                else -> 25
            }
            "hoarder" -> if (isMovie) 25 else 50
            else -> when {
                isMovie -> 2
                totalEpisodes == null || totalEpisodes <= 30 -> 5
                totalEpisodes <= 150 -> 20
                else -> 50
            }
        }
    }

    private fun parseJsonStringList(json: String): List<String> = runCatching {
        val arr = JSONArray(json)
        List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())

    companion object {
        const val KEY_FIRST_LAUNCH_DONE = "first_launch_done"
        const val KEY_TIER_PREF = "profile_pref"
        const val KEY_HAPTICS_ON = "haptics_on"
        const val KEY_TOAST_SPEED = "toast_speed"
        const val KEY_REMINDERS_ON = "reminders_on"
        const val KEY_AUTOPAUSE_ON = "autopause_on"
        const val KEY_NOTIF_ON = "notif_on"
        const val KEY_SHOW_BACKLOG = "show_backlog"
        const val KEY_NOTES_CAPACITY = "notes_capacity"
        const val KEY_DISPLAY_NAME = "display_name"
        const val KEY_LAST_BACKUP_AT = "last_backup_at"
        const val KEY_PRE_RESTORE_SNAPSHOT = "pre_restore_snapshot"
        const val KEY_REMINDER_DISMISSALS = "reminder_dismissals"
        const val KEY_RECENT_SEARCHES = "universe_recent_searches_json"
        const val KEY_TIMELINE_SKIP_FILLER = "timeline_skip_filler"
        const val KEY_TIMELINE_FILLER_OVERRIDES = "timeline_filler_overrides_json"
        const val KEY_TIMELINE_CONTENT_FILTERS = "timeline_content_filters_json"
        const val KEY_RADAR_LAST_RUN_AT = "radar_last_run_at"
        const val KEY_REVIEW_FIXES_BEFORE_APPLY = "review_fixes_before_apply"
        const val KEY_VERIFICATION_LAST_RUN_AT = "vault_verification_last_run_at"
        const val KEY_NOTIF_STATUS_WATCHING = "notif_status_watching"
        const val KEY_NOTIF_STATUS_WATCHLIST = "notif_status_watchlist"
        const val KEY_NOTIF_STATUS_ONHOLD = "notif_status_onhold"
        const val KEY_NOTIF_STATUS_COMPLETED = "notif_status_completed"
        const val KEY_NOTIF_STATUS_DROPPED = "notif_status_dropped"
        const val KEY_NOTIF_TIMELINE_SAGAS = "notif_timeline_sagas"
        const val KEY_LAST_HEALED_CATALOG_VER = "last_healed_catalog_ver"
        const val KEY_TAG_SCHEMA_VER = "tag_schema_ver"
        const val KEY_USER_TAG_NAMES = "user_created_tag_names_json"
        const val KEY_REMIND_ME_KEYS = "remind_me_keys"
        const val KEY_DISCOVERED_UPCOMING_PREFIX = "discovered_upcoming:"
        const val TARGET_TAG_SCHEMA_VER = 2
        val ALL_VAULT_STATUSES = listOf("watching", "watchlist", "onhold", "completed", "dropped")

        fun notifKeyForStatus(status: String): String = when (status.lowercase()) {
            "watching" -> KEY_NOTIF_STATUS_WATCHING
            "watchlist" -> KEY_NOTIF_STATUS_WATCHLIST
            "onhold" -> KEY_NOTIF_STATUS_ONHOLD
            "completed" -> KEY_NOTIF_STATUS_COMPLETED
            "dropped" -> KEY_NOTIF_STATUS_DROPPED
            else -> KEY_NOTIF_STATUS_WATCHING
        }

        const val MAX_RECENT_SEARCHES = 12
        const val SEARCH_CACHE_FRESH_MS = 24L * 60L * 60_000L
        const val MANGADEX_CACHE_TTL_MS = 12L * 60L * 60_000L
        const val UPCOMING_DISCOVERY_TTL_MS = 24L * 60L * 60_000L
        const val DAILY_FEED_TTL_MS = 24L * 60L * 60_000L
        const val DAILY_FEED_PREFIX = "daily_feed_v2:"
        const val FRANCHISE_LOGO_V2_PREFIX = "franchise_logo_v2:"
        const val LOGO_SENTINEL_MONOGRAM = "MONOGRAM"
        const val KEY_ONGOING_LAST_RUN_AT = "ongoing_tracker_last_run_at"
        const val KEY_LAST_AUTO_SWEEP_AT = "last_auto_sweep_at"
        const val KEY_SMART_TAG_BACKFILL_VER = "smart_tag_backfill_ver"
        const val TARGET_SMART_TAG_BACKFILL_VER = 2
        const val AUTO_SWEEP_DEDUP_MS = 5L * 60_000L

        /**
         * Ensures a TMDB collection name truly represents the whole franchise hub
         * (e.g., rejects "The Avengers Collection" as the logo for "Marvel Cinematic Universe").
         */
        fun isVerifiedFranchiseCollectionMatch(
            collectionName: String?,
            franchiseKey: String,
            franchiseName: String
        ): Boolean {
            val col = collectionName?.trim()?.lowercase().orEmpty()
                .replace("collection", "")
                .replace("the ", "")
                .trim()
            if (col.length < 3) return false
            val fName = franchiseName.trim().lowercase().replace("the ", "").trim()
            val fKey = franchiseKey.trim().lowercase()
            if (col == fName || col == fKey) return true
            if (fName.length >= 6 && (col.contains(fName) || fName.contains(col) && col.length >= fName.length * 0.7)) {
                return true
            }
            return false
        }
    }

    data class DailyFeedPage(
        val dayKey: String,
        val page: Int,
        val fetchedAtMs: Long,
        val items: List<UnifiedMediaSummary>,
        val hasMore: Boolean
    )

    suspend fun saveDailyFeedPage(
        category: String,
        dayKey: String,
        page: Int,
        items: List<UnifiedMediaSummary>,
        hasMore: Boolean,
        nowMs: Long = NovaTextUtils.utcNowMs()
    ) {
        val cat = category.lowercase().trim()
        val key = "$DAILY_FEED_PREFIX$cat:$dayKey:p$page"
        val arr = JSONArray()
        items.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("source", s.source)
                    put("providerId", s.providerId)
                    put("mediaType", s.mediaType)
                    put("title", s.title)
                    put("posterUrl", s.posterUrl ?: "")
                    put("backdropUrl", s.backdropUrl ?: "")
                    put("accentHex", s.accentHex ?: "")
                    s.publicRating?.let { put("publicRating", it.toDouble()) }
                    s.totalEpisodes?.let { put("totalEpisodes", it) }
                    s.totalChapters?.let { put("totalChapters", it) }
                    s.runtimeMin?.let { put("runtimeMin", it) }
                    put("originCountry", s.originCountry ?: "")
                    put("providerFormat", s.providerFormat ?: "")
                    put("airingStatus", s.airingStatus)
                    put("isOngoing", s.isOngoing)
                    put("releaseDate", s.releaseDate ?: "")
                    put("synopsis", s.synopsis.take(260))
                    put("studio", s.studio)
                    put("genres", JSONArray(s.genres))
                }
            )
        }
        val payload = JSONObject().apply {
            put("dayKey", dayKey)
            put("page", page)
            put("fetchedAtMs", nowMs)
            put("hasMore", hasMore)
            put("items", arr)
        }.toString()
        dao.upsertMetaCache(
            MetaCacheEntity(
                key = key,
                json = payload,
                fetchedAt = nowMs,
                expiresAt = nowMs + DAILY_FEED_TTL_MS * 3L // Keep up to 3 days for offline resilience
            )
        )
        // Store pointer to latest valid page-1 snapshot per category for seamless offline fallback
        if (page == 1 && items.isNotEmpty()) {
            dao.upsertMetaCache(
                MetaCacheEntity(
                    key = "${DAILY_FEED_PREFIX}latest:$cat",
                    json = payload,
                    fetchedAt = nowMs,
                    expiresAt = nowMs + DAILY_FEED_TTL_MS * 7L
                )
            )
        }
    }

    suspend fun loadDailyFeedPage(
        category: String,
        dayKey: String,
        page: Int,
        allowStaleFallback: Boolean = false
    ): DailyFeedPage? {
        val cat = category.lowercase().trim()
        val exact = dao.getMetaCache("$DAILY_FEED_PREFIX$cat:$dayKey:p$page")
        val row = exact ?: if (allowStaleFallback && page == 1) dao.getMetaCache("${DAILY_FEED_PREFIX}latest:$cat") else null
        if (row == null || row.json.isBlank()) return null
        return runCatching {
            val root = JSONObject(row.json)
            val arr = root.optJSONArray("items") ?: JSONArray()
            val list = mutableListOf<UnifiedMediaSummary>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val gArr = o.optJSONArray("genres") ?: JSONArray()
                val genres = List(gArr.length()) { idx -> gArr.optString(idx) }.filter { it.isNotBlank() }
                list.add(
                    UnifiedMediaSummary(
                        source = o.optString("source"),
                        providerId = o.optString("providerId"),
                        mediaType = o.optString("mediaType"),
                        title = o.optString("title"),
                        posterUrl = o.optString("posterUrl").takeIf { it.isNotBlank() },
                        backdropUrl = o.optString("backdropUrl").takeIf { it.isNotBlank() },
                        accentHex = o.optString("accentHex").takeIf { it.isNotBlank() },
                        publicRating = if (o.has("publicRating")) o.optDouble("publicRating").toFloat() else null,
                        totalEpisodes = if (o.has("totalEpisodes")) o.optInt("totalEpisodes") else null,
                        totalChapters = if (o.has("totalChapters")) o.optInt("totalChapters") else null,
                        runtimeMin = if (o.has("runtimeMin")) o.optInt("runtimeMin") else null,
                        originCountry = o.optString("originCountry").takeIf { it.isNotBlank() },
                        providerFormat = o.optString("providerFormat").takeIf { it.isNotBlank() },
                        airingStatus = o.optString("airingStatus", "unknown"),
                        isOngoing = o.optBoolean("isOngoing", false),
                        releaseDate = o.optString("releaseDate", ""),
                        synopsis = o.optString("synopsis"),
                        studio = o.optString("studio"),
                        genres = genres
                    )
                )
            }
            DailyFeedPage(
                dayKey = root.optString("dayKey", dayKey),
                page = root.optInt("page", page),
                fetchedAtMs = root.optLong("fetchedAtMs", row.fetchedAt),
                items = list,
                hasMore = root.optBoolean("hasMore", true)
            )
        }.getOrNull()
    }
}
