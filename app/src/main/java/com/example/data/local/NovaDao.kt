package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NovaDao {
    // --- Unified 3-Layer Vault Works & Season Units ---
    @Transaction
    @Query("SELECT * FROM vault_works WHERE deleted_at IS NULL ORDER BY pinned DESC, updated_at DESC")
    fun observeActiveWorksWithUnits(): Flow<List<WorkWithUnits>>

    @Transaction
    @Query("SELECT * FROM vault_works WHERE deleted_at IS NULL")
    suspend fun getAllActiveWorksWithUnits(): List<WorkWithUnits>

    @Transaction
    @Query("SELECT * FROM vault_works")
    suspend fun getAllWorksWithUnitsIncludingDeleted(): List<WorkWithUnits>

    @Transaction
    @Query("SELECT * FROM vault_works WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC")
    fun observeTrashWorksWithUnits(): Flow<List<WorkWithUnits>>

    @Transaction
    @Query("SELECT * FROM vault_works WHERE work_id = :workId LIMIT 1")
    suspend fun getWorkWithUnitsById(workId: String): WorkWithUnits?

    @Transaction
    @Query("SELECT * FROM vault_works WHERE work_id = :workId LIMIT 1")
    fun observeWorkWithUnitsById(workId: String): Flow<WorkWithUnits?>

    @Query("SELECT * FROM vault_works WHERE work_id = :workId LIMIT 1")
    suspend fun getWorkById(workId: String): VaultWorkEntity?

    @Query("SELECT * FROM vault_works")
    suspend fun getAllRawWorks(): List<VaultWorkEntity>

    @Query("SELECT * FROM vault_works WHERE deleted_at IS NULL")
    suspend fun getAllActiveRawWorks(): List<VaultWorkEntity>

    @Query("SELECT * FROM season_units")
    suspend fun getAllRawSeasonUnits(): List<SeasonUnitEntity>

    @Transaction
    @Query("SELECT * FROM vault_works WHERE primary_source = :source AND primary_provider_id = :providerId AND deleted_at IS NULL LIMIT 1")
    suspend fun findActiveWorkByProvider(source: String, providerId: String): WorkWithUnits?

    @Transaction
    @Query("SELECT * FROM vault_works WHERE primary_source = :source AND primary_provider_id = :providerId AND deleted_at IS NOT NULL LIMIT 1")
    suspend fun findTrashedWorkByProvider(source: String, providerId: String): WorkWithUnits?

    @Transaction
    @Query("SELECT * FROM vault_works WHERE primary_source = :source AND primary_provider_id = :providerId AND LOWER(media_type) = LOWER(:mediaType) AND deleted_at IS NULL LIMIT 1")
    suspend fun findActiveWorkByProviderAndType(source: String, providerId: String, mediaType: String): WorkWithUnits?

    @Transaction
    @Query("SELECT * FROM vault_works WHERE primary_source = :source AND primary_provider_id = :providerId AND LOWER(media_type) = LOWER(:mediaType) AND deleted_at IS NOT NULL LIMIT 1")
    suspend fun findTrashedWorkByProviderAndType(source: String, providerId: String, mediaType: String): WorkWithUnits?

    @Transaction
    @Query("SELECT * FROM vault_works WHERE title_norm = :titleNorm AND LOWER(media_type) = LOWER(:mediaType) AND deleted_at IS NULL LIMIT 1")
    suspend fun findActiveWorkByNormalizedTitle(titleNorm: String, mediaType: String): WorkWithUnits?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWork(work: VaultWorkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorks(works: List<VaultWorkEntity>)

    @Update
    suspend fun updateWork(work: VaultWorkEntity)

    @Query("UPDATE vault_works SET poster_url = :posterUrl, backdrop_url = :backdropUrl, poster_kind = 'provider', updated_at = :updatedAt WHERE work_id = :workId")
    suspend fun updateWorkArtwork(workId: String, posterUrl: String?, backdropUrl: String?, updatedAt: Long)

    @Query("DELETE FROM vault_works WHERE work_id = :workId")
    suspend fun hardDeleteWork(workId: String)

    @Query("DELETE FROM vault_works WHERE deleted_at IS NOT NULL AND trash_expires_at IS NOT NULL AND trash_expires_at <= :nowUtc")
    suspend fun purgeExpiredTrash(nowUtc: Long)

    // --- Season Units ---
    @Query("SELECT * FROM season_units WHERE parent_work_id = :workId ORDER BY sort_order ASC, season_number ASC, part_number ASC")
    suspend fun getUnitsForWork(workId: String): List<SeasonUnitEntity>

    @Query("SELECT * FROM season_units WHERE unit_id = :unitId LIMIT 1")
    suspend fun getSeasonUnitById(unitId: String): SeasonUnitEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSeasonUnit(unit: SeasonUnitEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSeasonUnits(units: List<SeasonUnitEntity>)

    @Update
    suspend fun updateSeasonUnit(unit: SeasonUnitEntity)

    @Query("DELETE FROM season_units WHERE parent_work_id = :workId")
    suspend fun deleteUnitsForWork(workId: String)

    @Query("UPDATE season_units SET is_active = CASE WHEN unit_id = :unitId THEN 1 ELSE 0 END WHERE parent_work_id = :workId")
    suspend fun setActiveUnitForWork(workId: String, unitId: String)

    // --- Franchise Groups ---
    @Query("SELECT * FROM franchise_groups ORDER BY name ASC")
    fun observeFranchiseGroups(): Flow<List<FranchiseGroupEntity>>

    @Query("SELECT * FROM franchise_groups ORDER BY name ASC")
    suspend fun getAllFranchiseGroups(): List<FranchiseGroupEntity>

    @Query("SELECT * FROM franchise_groups WHERE group_id = :groupId LIMIT 1")
    suspend fun getFranchiseGroupById(groupId: String): FranchiseGroupEntity?

    @Query("SELECT * FROM franchise_groups WHERE group_key = :groupKey LIMIT 1")
    suspend fun findFranchiseGroupByKey(groupKey: String): FranchiseGroupEntity?

    @Query("SELECT * FROM franchise_groups WHERE tmdb_collection_id = :collectionId LIMIT 1")
    suspend fun findFranchiseGroupByCollectionId(collectionId: String): FranchiseGroupEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFranchiseGroup(group: FranchiseGroupEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFranchiseGroups(groups: List<FranchiseGroupEntity>)

    @Query("DELETE FROM franchise_groups")
    suspend fun clearAllFranchiseGroups()

    // --- Tags ---
    @Query("SELECT * FROM tags ORDER BY name ASC")
    fun observeTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags ORDER BY name ASC")
    suspend fun getAllTags(): List<TagEntity>

    @Query("SELECT * FROM tags WHERE name = :name LIMIT 1")
    suspend fun findTagByName(name: String): TagEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTag(tag: TagEntity)

    @Query("SELECT * FROM item_tags")
    fun observeItemTags(): Flow<List<ItemTagEntity>>

    @Query("SELECT * FROM item_tags")
    suspend fun getAllItemTags(): List<ItemTagEntity>

    @Query("SELECT tag_id FROM item_tags WHERE item_id = :itemId")
    suspend fun getTagIdsForItem(itemId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun attachTag(link: ItemTagEntity)

    @Query("DELETE FROM item_tags WHERE item_id = :itemId")
    suspend fun clearTagsForItem(itemId: String)

    @Query("DELETE FROM item_tags WHERE item_id = :itemId AND tag_id = :tagId")
    suspend fun detachTag(itemId: String, tagId: String)

    @Query("SELECT item_id FROM item_tags WHERE tag_id = :tagId")
    suspend fun getItemIdsForTag(tagId: String): List<String>

    @Query("DELETE FROM item_tags WHERE tag_id = :tagId")
    suspend fun deleteItemTagsByTagId(tagId: String)

    @Query("DELETE FROM tags WHERE id = :tagId")
    suspend fun deleteTagById(tagId: String)

    @Query("DELETE FROM tags WHERE id NOT IN (SELECT DISTINCT tag_id FROM item_tags)")
    suspend fun sweepOrphanTags()

    // --- Item Links ---
    @Query("SELECT * FROM item_links")
    fun observeAllLinks(): Flow<List<ItemLinkEntity>>

    @Query("SELECT * FROM item_links WHERE from_item_id = :itemId OR to_item_id = :itemId")
    fun observeLinksForItem(itemId: String): Flow<List<ItemLinkEntity>>

    @Query("SELECT * FROM item_links")
    suspend fun getAllLinks(): List<ItemLinkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLink(link: ItemLinkEntity)

    @Query("DELETE FROM item_links WHERE from_item_id = :itemId OR to_item_id = :itemId")
    suspend fun deleteLinksForItem(itemId: String)

    // --- Notes (anchored to workId via item_id) ---
    @Query("SELECT * FROM notes WHERE item_id = :itemId AND (language IS NULL OR language NOT LIKE '__nova_%') ORDER BY page_index ASC")
    fun observeNotesForItem(itemId: String): Flow<List<NotePageEntity>>

    @Query("SELECT * FROM notes WHERE item_id = :itemId AND is_auto_generated = 0 ORDER BY page_index ASC")
    fun observeManualNotesForItem(itemId: String): Flow<List<NotePageEntity>>

    @Query(
        "SELECT MAX(page_index) FROM notes " +
            "WHERE item_id = :itemId AND is_auto_generated = 0 AND page_index >= 0 " +
            "AND (language IS NULL OR language NOT LIKE '__nova_%')"
    )
    fun observeMaxManualNotePageIndex(itemId: String): Flow<Int?>

    @Query("SELECT * FROM notes WHERE item_id = :itemId AND is_auto_generated = 1 AND language = :language ORDER BY covered_from_ep ASC, page_index DESC")
    fun observeAiNotesForItemAndLanguage(itemId: String, language: String): Flow<List<NotePageEntity>>

    @Query("SELECT * FROM notes WHERE item_id = :itemId AND is_auto_generated = 1 AND language = :language ORDER BY covered_from_ep ASC, page_index DESC")
    suspend fun getAiNotesForItemAndLanguage(itemId: String, language: String): List<NotePageEntity>

    @Query("SELECT * FROM notes")
    suspend fun getAllNotes(): List<NotePageEntity>

    @Query("SELECT * FROM notes WHERE item_id = :itemId AND is_auto_generated = 1 AND (language IS NULL OR language NOT LIKE '__nova_%')")
    suspend fun getAllAiNotesForItem(itemId: String): List<NotePageEntity>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getNoteById(id: String): NotePageEntity?

    @Query("SELECT * FROM notes WHERE item_id = :itemId AND language LIKE '__nova_%'")
    fun observeInternalNotesForItem(itemId: String): Flow<List<NotePageEntity>>

    @Query("UPDATE notes SET is_partial = :isPartial WHERE id = :id AND is_auto_generated = 1")
    suspend fun updateAiNotePartialFlag(id: String, isPartial: Boolean)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotePage(note: NotePageEntity)

    @Query("DELETE FROM notes WHERE item_id = :itemId")
    suspend fun deleteNotesForItem(itemId: String)

    @Query("DELETE FROM notes WHERE item_id = :itemId AND is_auto_generated = 1 AND language = :language")
    suspend fun deleteAiNotesForItemAndLanguage(itemId: String, language: String)

    @Query("DELETE FROM notes WHERE item_id = :itemId AND is_auto_generated = 0")
    suspend fun deleteManualNotesForItem(itemId: String)

    // --- Progress Log ---
    @Query("SELECT * FROM progress_log ORDER BY at_utc DESC")
    fun observeProgressLogs(): Flow<List<ProgressLogEntity>>

    @Query("SELECT * FROM progress_log")
    suspend fun getAllProgressLogs(): List<ProgressLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProgressLog(log: ProgressLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProgressLogs(logs: List<ProgressLogEntity>)

    @Query("DELETE FROM progress_log WHERE item_id = :itemId")
    suspend fun deleteProgressLogsForItem(itemId: String)

    @Query("DELETE FROM progress_log WHERE item_id NOT IN (SELECT work_id FROM vault_works)")
    suspend fun deleteOrphanProgressLogs()

    @Query("DELETE FROM progress_log")
    suspend fun clearAllProgressLogs()

    // --- Ghost Memory ---
    @Query("SELECT * FROM ghost_memory WHERE provider_key = :providerKey LIMIT 1")
    suspend fun getGhostMemory(providerKey: String): GhostMemoryEntity?

    @Query("SELECT * FROM ghost_memory")
    suspend fun getAllGhostMemory(): List<GhostMemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGhostMemory(ghost: GhostMemoryEntity)

    @Query("DELETE FROM ghost_memory")
    suspend fun clearAllGhostMemory()

    // --- Drafts ---
    @Query("SELECT * FROM drafts")
    suspend fun getAllDrafts(): List<DraftEntity>

    @Query("SELECT * FROM drafts WHERE key = :key LIMIT 1")
    suspend fun getDraft(key: String): DraftEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDraft(draft: DraftEntity)

    @Query("DELETE FROM drafts WHERE key = :key")
    suspend fun deleteDraft(key: String)

    @Query("DELETE FROM drafts")
    suspend fun clearAllDrafts()

    // --- Meta Cache ---
    @Query("SELECT * FROM meta_cache WHERE key = :key LIMIT 1")
    suspend fun getMetaCache(key: String): MetaCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMetaCache(entry: MetaCacheEntity)

    @Query("DELETE FROM meta_cache WHERE expires_at <= :nowUtc")
    suspend fun purgeExpiredMetaCache(nowUtc: Long)

    @Query("DELETE FROM meta_cache WHERE key = :key")
    suspend fun deleteMetaCacheByKey(key: String)

    @Query("DELETE FROM meta_cache WHERE key LIKE :prefix || '%'")
    suspend fun deleteMetaCacheByPrefix(prefix: String)

    @Query("DELETE FROM meta_cache")
    suspend fun clearAllMetaCache()

    // --- System Logs (NOVA Inbox) ---
    @Query("SELECT * FROM system_logs WHERE resolved_at IS NULL ORDER BY last_at DESC")
    fun observeSystemLogs(): Flow<List<SystemLogEntity>>

    @Query("SELECT * FROM system_logs WHERE hash = :hash AND resolved_at IS NULL LIMIT 1")
    suspend fun findOpenLogByHash(hash: String): SystemLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSystemLog(log: SystemLogEntity)

    @Query("UPDATE system_logs SET read_at = :readAt WHERE read_at IS NULL")
    suspend fun markAllLogsRead(readAt: Long)

    @Query("DELETE FROM system_logs WHERE read_at IS NOT NULL AND read_at <= :cutoffUtc AND category != 'vault_fix_pending'")
    suspend fun purgeOldReadLogs(cutoffUtc: Long)

    @Query("SELECT * FROM system_logs WHERE id = :id LIMIT 1")
    suspend fun getSystemLogById(id: String): SystemLogEntity?

    @Query("UPDATE system_logs SET resolved_at = :resolvedAt, read_at = COALESCE(read_at, :resolvedAt) WHERE id = :id")
    suspend fun resolveSystemLogById(id: String, resolvedAt: Long)

    @Query("UPDATE system_logs SET resolved_at = :resolvedAt, read_at = COALESCE(read_at, :resolvedAt) WHERE hash = :hash AND resolved_at IS NULL")
    suspend fun resolveOpenLogsByHash(hash: String, resolvedAt: Long)

    @Query("SELECT COUNT(*) FROM system_logs WHERE category = :category AND resolved_at IS NULL")
    suspend fun countOpenLogsByCategory(category: String): Int

    @Query("DELETE FROM system_logs")
    suspend fun clearAllLogs()

    // --- Radar ---
    @Query("SELECT * FROM radar_state")
    suspend fun getAllRadarStates(): List<RadarStateEntity>

    @Query("SELECT * FROM radar_state WHERE item_id = :itemId LIMIT 1")
    suspend fun getRadarState(itemId: String): RadarStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRadarState(state: RadarStateEntity)

    @Query("DELETE FROM radar_state WHERE item_id = :itemId")
    suspend fun deleteRadarState(itemId: String)

    // --- Settings ---
    @Query("SELECT * FROM settings")
    fun observeSettings(): Flow<List<SettingEntity>>

    @Query("SELECT * FROM settings")
    suspend fun getAllSettings(): List<SettingEntity>

    @Query("SELECT value FROM settings WHERE key = :key LIMIT 1")
    suspend fun getSetting(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSetting(setting: SettingEntity)

    @Query("SELECT * FROM settings WHERE key LIKE :prefix || '%'")
    suspend fun getSettingsByPrefix(prefix: String): List<SettingEntity>

    @Query("DELETE FROM settings WHERE key = :key")
    suspend fun deleteSettingByKey(key: String)

    // --- Sync Queue ---
    @Query("SELECT * FROM sync_queue ORDER BY created_at ASC")
    suspend fun getSyncQueue(): List<SyncQueueEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueSync(entry: SyncQueueEntity)

    @Query("DELETE FROM sync_queue WHERE id = :id")
    suspend fun removeSync(id: String)

    @Query("DELETE FROM sync_queue")
    suspend fun clearAllSyncQueue()

    // --- Recap Job Queue (Persistent, Identity-Locked) ---
    @Query("SELECT * FROM recap_job_queue ORDER BY priority ASC, next_run_at_ms ASC, updated_at_ms ASC")
    fun observeAllRecapJobs(): Flow<List<RecapJobEntity>>

    @Query("SELECT * FROM recap_job_queue WHERE work_id = :workId")
    fun observeRecapJobsForWork(workId: String): Flow<List<RecapJobEntity>>

    @Query("SELECT * FROM recap_job_queue WHERE work_id = :workId AND storage_key = :storageKey LIMIT 1")
    suspend fun getRecapJob(workId: String, storageKey: String): RecapJobEntity?

    @Query("SELECT * FROM recap_job_queue WHERE job_id = :jobId LIMIT 1")
    suspend fun getRecapJobById(jobId: String): RecapJobEntity?

    @Query("SELECT * FROM recap_job_queue WHERE state = 'QUEUED' AND next_run_at_ms <= :nowMs AND debounce_until_ms <= :nowMs ORDER BY priority ASC, next_run_at_ms ASC, updated_at_ms ASC LIMIT 1")
    suspend fun getNextRunnableRecapJob(nowMs: Long): RecapJobEntity?

    @Query("SELECT * FROM recap_job_queue WHERE state IN ('QUEUED', 'RUNNING', 'PAUSED_RATE_LIMIT', 'PAUSED_QUOTA', 'PAUSED_OFFLINE', 'PAUSED_AUTH', 'PAUSED_FORMAT_ERROR') ORDER BY priority ASC, next_run_at_ms ASC")
    suspend fun getActiveRecapJobs(): List<RecapJobEntity>

    @Query("SELECT * FROM recap_job_queue WHERE state IN ('PAUSED_RATE_LIMIT', 'PAUSED_QUOTA', 'PAUSED_OFFLINE', 'PAUSED_AUTH', 'PAUSED_FORMAT_ERROR') ORDER BY updated_at_ms DESC")
    suspend fun getPausedRecapJobs(): List<RecapJobEntity>

    @Query("SELECT * FROM recap_job_queue WHERE state = 'QUEUED' ORDER BY next_run_at_ms ASC LIMIT 1")
    suspend fun getEarliestQueuedRecapJob(): RecapJobEntity?

    @Query("SELECT * FROM recap_job_queue WHERE state = 'PAUSED_RATE_LIMIT' ORDER BY next_run_at_ms ASC LIMIT 1")
    suspend fun getEarliestRateLimitedRecapJob(): RecapJobEntity?

    @Query("SELECT * FROM recap_job_queue WHERE work_id = :workId")
    suspend fun getRecapJobsForWork(workId: String): List<RecapJobEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecapJob(job: RecapJobEntity)

    @Query("UPDATE recap_job_queue SET state = 'CANCELLED', generation_id = generation_id + 1, updated_at_ms = :nowMs WHERE work_id = :workId AND state IN ('QUEUED', 'RUNNING', 'PAUSED_RATE_LIMIT', 'PAUSED_QUOTA', 'PAUSED_OFFLINE', 'PAUSED_AUTH', 'PAUSED_FORMAT_ERROR')")
    suspend fun cancelAllActiveRecapJobsForWork(workId: String, nowMs: Long)

    @Query("UPDATE recap_job_queue SET state = 'CANCELLED', generation_id = generation_id + 1, updated_at_ms = :nowMs WHERE work_id = :workId AND target_count > :maxAllowedCount AND state IN ('QUEUED', 'RUNNING', 'PAUSED_RATE_LIMIT', 'PAUSED_QUOTA', 'PAUSED_OFFLINE', 'PAUSED_AUTH', 'PAUSED_FORMAT_ERROR')")
    suspend fun cancelRecapJobsAboveTarget(workId: String, maxAllowedCount: Int, nowMs: Long)

    @Query("UPDATE recap_job_queue SET state = 'QUEUED', next_run_at_ms = :nowMs, debounce_until_ms = :nowMs, attempt_count = 0, last_error_code = NULL, last_error_human = NULL, updated_at_ms = :nowMs WHERE state = 'PAUSED_AUTH'")
    suspend fun resumeAllAuthPausedRecapJobs(nowMs: Long)

    @Query("UPDATE recap_job_queue SET state = 'QUEUED', next_run_at_ms = :nowMs, debounce_until_ms = :nowMs, updated_at_ms = :nowMs WHERE state = 'PAUSED_OFFLINE'")
    suspend fun resumeAllOfflinePausedRecapJobs(nowMs: Long)

    @Query("UPDATE recap_job_queue SET state = 'QUEUED', next_run_at_ms = :nowMs, debounce_until_ms = :nowMs, updated_at_ms = :nowMs WHERE state = 'RUNNING'")
    suspend fun recoverStuckRunningRecapJobs(nowMs: Long)

    @Query("UPDATE recap_job_queue SET priority = CASE WHEN work_id = :workId THEN 0 ELSE priority + 10 END WHERE state = 'QUEUED'")
    suspend fun promoteWorkPriority(workId: String)

    // --- Recap Stream Cursors ---
    @Query("SELECT * FROM recap_stream_cursors WHERE work_id = :workId")
    fun observeRecapCursorsForWork(workId: String): Flow<List<RecapStreamCursorEntity>>

    @Query("SELECT * FROM recap_stream_cursors WHERE work_id = :workId AND storage_key = :storageKey LIMIT 1")
    suspend fun getRecapCursor(workId: String, storageKey: String): RecapStreamCursorEntity?

    @Query("SELECT * FROM recap_stream_cursors WHERE work_id = :workId")
    suspend fun getRecapCursorsForWork(workId: String): List<RecapStreamCursorEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecapCursor(cursor: RecapStreamCursorEntity)

    @Query("DELETE FROM recap_stream_cursors WHERE work_id = :workId AND storage_key = :storageKey")
    suspend fun deleteRecapCursor(workId: String, storageKey: String)

    @Query("DELETE FROM recap_stream_cursors WHERE work_id = :workId")
    suspend fun deleteAllRecapCursorsForWork(workId: String)

    @Query("SELECT MAX(at_utc) FROM progress_log WHERE item_id = :workId")
    suspend fun getLatestProgressTimestampForWork(workId: String): Long?

    @Query("DELETE FROM notes WHERE item_id = :itemId AND is_auto_generated = 1 AND language = :language AND covered_from_ep > :maxAllowedCount")
    suspend fun deleteAiNotesAboveCount(itemId: String, language: String, maxAllowedCount: Int)

    // --- Episode Recap Pages (1 Episode = 1 Personal Page, Room v7) ---
    @Query("SELECT * FROM episode_recap_pages WHERE work_id = :workId AND unit_id = :unitId AND storage_key = :storageKey ORDER BY page_unit_number ASC")
    fun observeEpisodeRecapPages(workId: String, unitId: String, storageKey: String): Flow<List<EpisodeRecapPageEntity>>

    @Query("SELECT * FROM episode_recap_pages WHERE work_id = :workId AND storage_key = :storageKey ORDER BY unit_id ASC, page_unit_number ASC")
    suspend fun getEpisodeRecapPagesForWorkStream(workId: String, storageKey: String): List<EpisodeRecapPageEntity>

    @Query("SELECT * FROM episode_recap_pages WHERE work_id = :workId AND unit_id = :unitId AND storage_key = :storageKey ORDER BY page_unit_number ASC")
    suspend fun getEpisodeRecapPagesForUnitStream(workId: String, unitId: String, storageKey: String): List<EpisodeRecapPageEntity>

    @Query("SELECT * FROM episode_recap_pages ORDER BY work_id ASC, unit_id ASC, storage_key ASC, page_unit_number ASC")
    suspend fun getAllEpisodeRecapPages(): List<EpisodeRecapPageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisodeRecapPages(pages: List<EpisodeRecapPageEntity>)

    @Query("DELETE FROM episode_recap_pages WHERE work_id = :workId AND unit_id = :unitId AND storage_key = :storageKey AND page_unit_number > :maxAllowedCount")
    suspend fun deleteEpisodeRecapPagesAboveCount(workId: String, unitId: String, storageKey: String, maxAllowedCount: Int)

    @Query("DELETE FROM episode_recap_pages WHERE work_id = :workId AND unit_id = :unitId AND storage_key = :storageKey AND generation_id < :generationId")
    suspend fun deleteOlderGenerationEpisodePages(workId: String, unitId: String, storageKey: String, generationId: Long)

    @Query("DELETE FROM episode_recap_pages WHERE work_id = :workId")
    suspend fun deleteAllEpisodeRecapPagesForWork(workId: String)

    @Query("DELETE FROM episode_recap_pages")
    suspend fun clearAllEpisodeRecapPages()

    @Query("SELECT COUNT(*) FROM episode_recap_pages WHERE work_id = :workId AND unit_id = :unitId")
    suspend fun countEpisodeRecapPagesForUnit(workId: String, unitId: String): Int

    @Query("SELECT COUNT(*) FROM notes WHERE item_id = :itemId AND (language IS NULL OR language NOT LIKE '__nova_%')")
    suspend fun countNotesForItem(itemId: String): Int

    // --- Episode Memories (Stream-Shared per SeasonUnit + Episode, Room v7) ---
    @Query("SELECT * FROM episode_memories WHERE work_id = :workId AND unit_id = :unitId ORDER BY page_unit_number ASC")
    fun observeEpisodeMemoriesForUnit(workId: String, unitId: String): Flow<List<EpisodeMemoryEntity>>

    @Query("SELECT * FROM episode_memories WHERE work_id = :workId ORDER BY unit_id ASC, page_unit_number ASC")
    suspend fun getEpisodeMemoriesForWork(workId: String): List<EpisodeMemoryEntity>

    @Query("SELECT * FROM episode_memories ORDER BY work_id ASC, unit_id ASC, page_unit_number ASC")
    suspend fun getAllEpisodeMemories(): List<EpisodeMemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisodeMemory(memory: EpisodeMemoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisodeMemories(memories: List<EpisodeMemoryEntity>)

    @Query("DELETE FROM episode_memories WHERE work_id = :workId AND unit_id = :unitId AND page_unit_number = :pageUnitNumber")
    suspend fun deleteEpisodeMemory(workId: String, unitId: String, pageUnitNumber: Int)

    @Query("DELETE FROM episode_memories WHERE work_id = :workId")
    suspend fun deleteAllEpisodeMemoriesForWork(workId: String)

    @Query("DELETE FROM episode_memories")
    suspend fun clearAllEpisodeMemories()

    // --- Media Asset Refs (Normalized Deduplicated Metadata, Room v7) ---
    @Query("SELECT * FROM media_asset_refs")
    fun observeAllMediaAssetRefs(): Flow<List<MediaAssetRefEntity>>

    @Query(
        "SELECT * FROM media_asset_refs " +
            "WHERE ref_id IN (" +
            "  SELECT DISTINCT media_ref_id FROM episode_recap_pages " +
            "  WHERE work_id = :workId AND media_ref_id IS NOT NULL" +
            ") OR (" +
            "  :provider != '' AND :providerWorkId != '' " +
            "  AND provider = :provider AND provider_work_id = :providerWorkId" +
            ")"
    )
    fun observeMediaAssetRefsForWork(
        workId: String,
        provider: String,
        providerWorkId: String
    ): Flow<List<MediaAssetRefEntity>>

    @Query("SELECT * FROM media_asset_refs")
    suspend fun getAllMediaAssetRefs(): List<MediaAssetRefEntity>

    @Query("SELECT * FROM media_asset_refs WHERE ref_id = :refId LIMIT 1")
    suspend fun getMediaAssetRef(refId: String): MediaAssetRefEntity?

    @Query("SELECT * FROM media_asset_refs WHERE provider = :provider AND provider_work_id = :providerWorkId")
    suspend fun getMediaAssetRefsForProviderWork(provider: String, providerWorkId: String): List<MediaAssetRefEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMediaAssetRef(ref: MediaAssetRefEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMediaAssetRefs(refs: List<MediaAssetRefEntity>)

    @Query("DELETE FROM media_asset_refs")
    suspend fun clearAllMediaAssetRefs()

    // --- Media Rehydration Queue (Grouped Paused Reporting, Room v7) ---
    @Query("SELECT * FROM media_rehydration_queue ORDER BY priority ASC, next_run_at_ms ASC")
    fun observeAllMediaRehydrationJobs(): Flow<List<MediaRehydrationJobEntity>>

    @Query("SELECT * FROM media_rehydration_queue WHERE state = 'QUEUED' AND next_run_at_ms <= :nowMs ORDER BY priority ASC, next_run_at_ms ASC, updated_at_ms ASC LIMIT :limit")
    suspend fun getNextRunnableMediaRehydrationJobs(nowMs: Long, limit: Int = 1): List<MediaRehydrationJobEntity>

    @Query("SELECT * FROM media_rehydration_queue")
    suspend fun getAllMediaRehydrationJobs(): List<MediaRehydrationJobEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMediaRehydrationJob(job: MediaRehydrationJobEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMediaRehydrationJobs(jobs: List<MediaRehydrationJobEntity>)

    @Query("UPDATE media_rehydration_queue SET priority = CASE WHEN work_id = :workId THEN 0 ELSE priority + 5 END WHERE state = 'QUEUED'")
    suspend fun promoteMediaRehydrationForWork(workId: String)

    @Query("UPDATE media_rehydration_queue SET state = 'QUEUED', next_run_at_ms = :nowMs, attempt_count = 0, last_error = NULL, updated_at_ms = :nowMs WHERE state IN ('PAUSED_OFFLINE', 'PAUSED_RATE_LIMIT')")
    suspend fun resumeAllPausedMediaRehydrationJobs(nowMs: Long)

    @Query("DELETE FROM media_rehydration_queue WHERE state IN ('PAUSED_OFFLINE', 'PAUSED_RATE_LIMIT', 'FAILED_404', 'DONE')")
    suspend fun clearDismissedOrDoneMediaRehydrationJobs()

    @Query("DELETE FROM media_rehydration_queue WHERE work_id = :workId")
    suspend fun deleteMediaRehydrationJobsForWork(workId: String)

    @Query("DELETE FROM media_rehydration_queue")
    suspend fun clearAllMediaRehydrationJobs()

    // --- Progress Log Lookup for My Ep Memory Timestamps ---
    @Query("SELECT * FROM progress_log WHERE item_id = :workId ORDER BY at_utc DESC")
    fun observeProgressLogsForWork(workId: String): Flow<List<ProgressLogEntity>>

    @Query("DELETE FROM recap_job_queue")
    suspend fun clearAllRecapJobs()

    @Query("DELETE FROM recap_stream_cursors")
    suspend fun clearAllRecapCursors()

    @Query("SELECT * FROM recap_stream_cursors")
    suspend fun getAllRecapCursors(): List<RecapStreamCursorEntity>
}
