package com.example.data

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
import com.example.data.remote.ProviderResult
import com.example.data.remote.TmdbClient
import com.example.data.remote.UnifiedMediaDetails
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.NovaTextUtils
import com.example.domain.StatusAutomationEngine
import com.example.domain.TrackingEngine
import com.example.ui.design.ChameleonColor
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import java.util.UUID
import kotlin.math.abs

sealed class AddItemOutcome {
    data class Added(val item: MediaItemEntity) : AddItemOutcome()
    data class Duplicate(val existing: MediaItemEntity) : AddItemOutcome()
    data class InTrash(val trashed: MediaItemEntity) : AddItemOutcome()
}

sealed class RestoreOutcome {
    data class Restored(val mergedCount: Int, val addedCount: Int) : RestoreOutcome()
    data class Invalid(val message: String) : RestoreOutcome()
}

/**
 * Unified local-first repository connecting Room, AniList, and optional TMDB.
 * Every UI action writes locally first so the Vault always works offline.
 */
class NovaRepository(
    private val db: NovaDatabase,
    private val dao: NovaDao = db.novaDao(),
    val aniList: AniListClient = AniListClient(),
    val tmdb: TmdbClient = TmdbClient()
) {
    val activeItems: Flow<List<MediaItemEntity>> = dao.observeActiveItems()
    val trashItems: Flow<List<MediaItemEntity>> = dao.observeTrashItems()
    val tags: Flow<List<TagEntity>> = dao.observeTags()
    val itemTags: Flow<List<ItemTagEntity>> = dao.observeItemTags()
    val links: Flow<List<ItemLinkEntity>> = dao.observeAllLinks()
    val progressLogs: Flow<List<ProgressLogEntity>> = dao.observeProgressLogs()
    val systemLogs: Flow<List<SystemLogEntity>> = dao.observeSystemLogs()
    val settings: Flow<List<SettingEntity>> = dao.observeSettings()

    fun observeItem(id: String): Flow<MediaItemEntity?> = dao.observeItemById(id)
    fun observeNotes(itemId: String): Flow<List<NotePageEntity>> = dao.observeNotesForItem(itemId)
    fun observeLinksForItem(itemId: String): Flow<List<ItemLinkEntity>> = dao.observeLinksForItem(itemId)

    /** Hidden startup janitor (Blueprint 3.2, D-22): purges expired Trash, meta cache, read logs, orphans. */
    suspend fun runStartupJanitor() {
        val now = NovaTextUtils.utcNowMs()
        dao.purgeExpiredTrash(now)
        dao.purgeExpiredMetaCache(now)
        dao.purgeOldReadLogs(now - 7L * 86_400_000L)
        dao.sweepOrphanTags()
        applyAutoPauseIfEnabled(now)
    }

    private suspend fun applyAutoPauseIfEnabled(now: Long) {
        val autoPauseOn = dao.getSetting(KEY_AUTOPAUSE_ON)?.toBooleanStrictOrNull() ?: true
        if (!autoPauseOn) return
        val items = dao.getAllActiveItems()
        for (item in items) {
            if (StatusAutomationEngine.shouldAutoPause(item.status, item.lastProgressAt, true, now)) {
                dao.updateItem(item.copy(status = "onhold", holdReason = "auto", updatedAt = now))
            }
        }
    }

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
        if (item.providerId.isNotBlank()) {
            dao.findActiveByProvider(item.source, item.providerId)?.let { return AddItemOutcome.Duplicate(it) }
            dao.findTrashedByProvider(item.source, item.providerId)?.let { return AddItemOutcome.InTrash(it) }
        }
        dao.findActiveByNormalizedTitle(item.titleNorm, item.mediaType)?.let { return AddItemOutcome.Duplicate(it) }

        val ghostKey = "${item.source}:${item.providerId}"
        val restoredItem = if (item.providerId.isNotBlank()) {
            val ghost = dao.getGhostMemory(ghostKey)
            if (ghost != null && item.primaryProgress == 0) {
                item.copy(
                    status = ghost.status,
                    season = ghost.season,
                    episode = ghost.episode,
                    chapter = ghost.chapter,
                    volume = ghost.volume
                )
            } else item
        } else item

        val resolved = ContentClassifierAndRuntimeResolver.resolve(
            mediaType = restoredItem.mediaType,
            originCountry = restoredItem.originCountry,
            network = restoredItem.network,
            genres = parseJsonStringList(restoredItem.genresJson),
            totalEpisodes = restoredItem.totalEpisodes,
            providerRuntimeMin = if (restoredItem.runtimeSource == "provider") restoredItem.runtimeMin else null,
            userOverrideMin = restoredItem.runtimeUserOverride
        )
        val noteCapacity = computeSmartNoteCapacity(restoredItem.mediaType, restoredItem.totalEpisodes)
        val finalItem = restoredItem.copy(
            subtype = resolved.subtype,
            runtimeMin = resolved.runtimeMin,
            runtimeSource = resolved.runtimeSource,
            notesPageLimit = noteCapacity
        )

        db.withTransaction {
            dao.upsertItem(finalItem)
            if (tagNames.isNotEmpty()) {
                attachTagsByNames(finalItem.id, tagNames)
            }
            if (finalItem.primaryProgress > 0) {
                dao.insertProgressLog(
                    ProgressLogEntity(
                        id = UUID.randomUUID().toString(),
                        itemId = finalItem.id,
                        mediaType = finalItem.mediaType,
                        delta = finalItem.primaryProgress,
                        runtimeMin = finalItem.runtimeMin,
                        kind = "catchup",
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
        val resolved = ContentClassifierAndRuntimeResolver.resolve(
            mediaType = summary.mediaType,
            providerFormat = summary.providerFormat,
            originCountry = summary.originCountry,
            genres = summary.genres,
            totalEpisodes = summary.totalEpisodes,
            providerRuntimeMin = summary.runtimeMin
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

        val item = MediaItemEntity(
            id = UUID.randomUUID().toString(),
            source = summary.source,
            providerId = summary.providerId,
            mediaType = summary.mediaType,
            title = summary.title,
            titleNorm = NovaTextUtils.normalizeTitle(summary.title),
            altTitlesJson = JSONArray(summary.altTitles).toString(),
            status = status,
            isOngoing = summary.isOngoing,
            episode = if (summary.mediaType == "manga" || summary.mediaType == "movie") 0 else initialProgress,
            totalEpisodes = summary.totalEpisodes,
            chapter = if (summary.mediaType == "manga") initialProgress else 0,
            totalChapters = summary.totalChapters,
            watchCount = if (summary.mediaType == "movie" && status == "completed") 1 else 0,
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
            backdropUrl = summary.backdropUrl ?: summary.posterUrl,
            posterKind = if (!summary.posterUrl.isNullOrBlank()) "provider" else "generated",
            accentA = accentA,
            accentB = accentB,
            nextAiringAt = summary.nextAiringAtUtcMs,
            nextAiringEp = summary.nextAiringEp,
            createdAt = now,
            updatedAt = now,
            lastProgressAt = now
        )
        return addItem(item)
    }

    suspend fun updateItemAndTags(item: MediaItemEntity, tagNames: List<String>? = null) {
        val now = NovaTextUtils.utcNowMs()
        db.withTransaction {
            dao.upsertItem(item.copy(updatedAt = now))
            if (tagNames != null) {
                dao.clearTagsForItem(item.id)
                attachTagsByNames(item.id, tagNames)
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

        val result = TrackingEngine.step(
            currentStatus = item.status,
            currentProgress = item.primaryProgress,
            targetProgress = targetProgress,
            total = item.primaryTotal,
            isOngoing = item.isOngoing,
            unlockPlusOne = unlockPlusOne
        )

        val nextStatus = when {
            result.completedNow -> "completed"
            result.movedToWatching -> "watching"
            item.holdReason == "awaiting_season" && result.delta > 0 -> "watching"
            else -> item.status
        }
        val nextHoldReason = if (nextStatus == "watching") "" else item.holdReason

        val updated = when (item.mediaType.lowercase()) {
            "manga" -> item.copy(
                chapter = result.nextProgress,
                status = nextStatus,
                holdReason = nextHoldReason,
                updatedAt = now,
                lastProgressAt = now
            )
            "movie" -> item.copy(
                watchCount = result.nextProgress,
                status = if (result.nextProgress >= 1) "completed" else "watchlist",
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
                        runtimeMin = item.runtimeMin,
                        kind = result.ledgerKind,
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

    suspend fun setStatus(itemId: String, status: String, holdReason: String = "") {
        val item = dao.getItemById(itemId) ?: return
        val now = NovaTextUtils.utcNowMs()
        dao.updateItem(item.copy(status = status, holdReason = holdReason, updatedAt = now))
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
            dao.deleteLinksForItem(itemId)
            dao.deleteNotesForItem(itemId)
            dao.clearTagsForItem(itemId)
            dao.deleteRadarState(itemId)
            dao.hardDeleteItem(itemId)
            dao.sweepOrphanTags()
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

    suspend fun attachTagsByNames(itemId: String, rawNames: List<String>) {
        val now = NovaTextUtils.utcNowMs()
        for (raw in rawNames) {
            val clean = NovaTextUtils.toTitleCaseTag(NovaTextUtils.sanitizePlainText(raw))
            if (clean.isEmpty()) continue
            val existing = dao.findTagByName(clean)
            val tag = existing ?: TagEntity(
                id = UUID.randomUUID().toString(),
                name = clean,
                colorHex = ChameleonColor.tagColorHex(clean),
                createdAt = now
            ).also { dao.upsertTag(it) }
            dao.attachTag(ItemTagEntity(itemId, tag.id))
        }
    }

    suspend fun saveNotePage(itemId: String, pageIndex: Int, text: String) {
        val clean = NovaTextUtils.sanitizePlainText(text)
        dao.upsertNotePage(
            NotePageEntity(
                id = "${itemId}_p$pageIndex",
                itemId = itemId,
                pageIndex = pageIndex,
                text = clean,
                updatedAt = NovaTextUtils.utcNowMs()
            )
        )
    }

    suspend fun forgetGhostMemory() = dao.clearAllGhostMemory()
    suspend fun clearMetaCache() = dao.clearAllMetaCache()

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

    /** Export complete library as NOVA-Backup-YYYYMMDD.json content string. */
    suspend fun exportBackupJson(): String {
        return BackupEngine.serialize(
            items = dao.getAllItemsIncludingDeleted(),
            tags = dao.getAllTags(),
            itemTags = dao.getAllItemTags(),
            links = dao.getAllLinks(),
            notes = dao.getAllNotes(),
            progressLogs = dao.getAllProgressLogs(),
            ghostMemory = dao.getAllGhostMemory(),
            settings = dao.getAllSettings()
        )
    }

    /** Atomic backup restore with pre-restore snapshot saved in settings. */
    suspend fun restoreFromBackupJson(rawJson: String): RestoreOutcome {
        val parsed = BackupEngine.parseAndValidate(rawJson)
        if (parsed is BackupParseResult.Invalid) {
            logSystemHealth(
                category = "import",
                title = "Backup Restore Skipped",
                humanText = "What happened: ${parsed.reason}. Your data is safe and unchanged. Next step: pick a valid NOVA backup file."
            )
            return RestoreOutcome.Invalid("This backup file is invalid or damaged. Nothing was changed.")
        }

        val payload = (parsed as BackupParseResult.Valid).payload
        // Save rollback snapshot timestamp in settings (Blueprint 3.9 step 6)
        val snapshotJson = exportBackupJson()
        setSetting(KEY_PRE_RESTORE_SNAPSHOT, snapshotJson)

        var merged = 0
        var added = 0
        db.withTransaction {
            val currentMap = dao.getAllItemsIncludingDeleted().associateBy { it.id }
            val mergedItems = payload.items.map { incoming ->
                val existing = currentMap[incoming.id]
                if (existing != null) {
                    merged++
                    BackupEngine.mergeItem(existing, incoming)
                } else {
                    added++
                    incoming
                }
            }
            dao.upsertItems(mergedItems)
            payload.tags.forEach { dao.upsertTag(it) }
            payload.itemTags.forEach { dao.attachTag(it) }
            payload.links.forEach { dao.upsertLink(it) }
            payload.notes.forEach { dao.upsertNotePage(it) }
            dao.insertProgressLogs(payload.progressLogs)
            payload.ghostMemory.forEach { dao.upsertGhostMemory(it) }
            payload.settings.forEach { dao.upsertSetting(it) }
            dao.sweepOrphanTags()
        }
        return RestoreOutcome.Restored(merged, added)
    }

    suspend fun loadDetailsWithCache(source: String, providerId: String, mediaType: String, width: Int): ProviderResult<UnifiedMediaDetails> {
        val cacheKey = "details:$source:$providerId"
        return when (source) {
            "tmdb" -> tmdb.fetchDetails(providerId, mediaType, width)
            else -> aniList.fetchDetails(providerId)
        }.also { result ->
            if (result is ProviderResult.Error && result.category != "network") {
                logSystemHealth(
                    category = result.category,
                    title = "Details Sync Notice",
                    humanText = "What happened: ${result.message}. Your data is safe on this device. Next step: retry when online.",
                    rawDetails = "$cacheKey (${result.code})"
                )
            }
        }
    }

    fun computeSmartNoteCapacity(mediaType: String, totalEpisodes: Int?): Int = when {
        mediaType.equals("movie", ignoreCase = true) -> 2
        totalEpisodes == null || totalEpisodes <= 30 -> 5
        totalEpisodes <= 150 -> 20
        else -> 50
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
    }
}
