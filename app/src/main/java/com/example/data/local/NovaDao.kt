package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NovaDao {
    // --- Items ---
    @Query("SELECT * FROM items WHERE deleted_at IS NULL ORDER BY pinned DESC, updated_at DESC")
    fun observeActiveItems(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM items WHERE deleted_at IS NULL")
    suspend fun getAllActiveItems(): List<MediaItemEntity>

    @Query("SELECT * FROM items")
    suspend fun getAllItemsIncludingDeleted(): List<MediaItemEntity>

    @Query("SELECT * FROM items WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC")
    fun observeTrashItems(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM items WHERE id = :id LIMIT 1")
    suspend fun getItemById(id: String): MediaItemEntity?

    @Query("SELECT * FROM items WHERE id = :id LIMIT 1")
    fun observeItemById(id: String): Flow<MediaItemEntity?>

    @Query("SELECT * FROM items WHERE source = :source AND provider_id = :providerId AND deleted_at IS NULL LIMIT 1")
    suspend fun findActiveByProvider(source: String, providerId: String): MediaItemEntity?

    @Query("SELECT * FROM items WHERE source = :source AND provider_id = :providerId AND deleted_at IS NOT NULL LIMIT 1")
    suspend fun findTrashedByProvider(source: String, providerId: String): MediaItemEntity?

    @Query("SELECT * FROM items WHERE source = :source AND provider_id = :providerId AND LOWER(media_type) = LOWER(:mediaType) AND deleted_at IS NULL LIMIT 1")
    suspend fun findActiveByProviderAndType(source: String, providerId: String, mediaType: String): MediaItemEntity?

    @Query("SELECT * FROM items WHERE source = :source AND provider_id = :providerId AND LOWER(media_type) = LOWER(:mediaType) AND deleted_at IS NOT NULL LIMIT 1")
    suspend fun findTrashedByProviderAndType(source: String, providerId: String, mediaType: String): MediaItemEntity?

    @Query("SELECT * FROM items WHERE title_norm = :titleNorm AND media_type = :mediaType AND deleted_at IS NULL LIMIT 1")
    suspend fun findActiveByNormalizedTitle(titleNorm: String, mediaType: String): MediaItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItem(item: MediaItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(items: List<MediaItemEntity>)

    @Update
    suspend fun updateItem(item: MediaItemEntity)

    @Query("UPDATE items SET poster_url = :posterUrl, backdrop_url = :backdropUrl, poster_kind = 'provider', updated_at = :updatedAt WHERE id = :id")
    suspend fun updateItemArtwork(id: String, posterUrl: String?, backdropUrl: String?, updatedAt: Long)

    @Query("DELETE FROM items WHERE id = :id")
    suspend fun hardDeleteItem(id: String)

    @Query("DELETE FROM items WHERE deleted_at IS NOT NULL AND trash_expires_at IS NOT NULL AND trash_expires_at <= :nowUtc")
    suspend fun purgeExpiredTrash(nowUtc: Long)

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

    // --- Notes ---
    @Query("SELECT * FROM notes WHERE item_id = :itemId ORDER BY page_index ASC")
    fun observeNotesForItem(itemId: String): Flow<List<NotePageEntity>>

    @Query("SELECT * FROM notes WHERE item_id = :itemId AND is_auto_generated = 0 ORDER BY page_index ASC")
    fun observeManualNotesForItem(itemId: String): Flow<List<NotePageEntity>>

    @Query("SELECT * FROM notes WHERE item_id = :itemId AND is_auto_generated = 1 AND language = :language ORDER BY covered_from_ep ASC, page_index DESC")
    fun observeAiNotesForItemAndLanguage(itemId: String, language: String): Flow<List<NotePageEntity>>

    @Query("SELECT * FROM notes WHERE item_id = :itemId AND is_auto_generated = 1 AND language = :language ORDER BY covered_from_ep ASC, page_index DESC")
    suspend fun getAiNotesForItemAndLanguage(itemId: String, language: String): List<NotePageEntity>

    @Query("SELECT * FROM notes")
    suspend fun getAllNotes(): List<NotePageEntity>

    @Query("SELECT * FROM notes WHERE item_id = :itemId AND is_auto_generated = 1")
    suspend fun getAllAiNotesForItem(itemId: String): List<NotePageEntity>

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

    @Query("DELETE FROM progress_log WHERE item_id NOT IN (SELECT id FROM items)")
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

    // --- Franchises ---
    @Query("SELECT * FROM franchises")
    suspend fun getAllFranchises(): List<FranchiseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFranchise(franchise: FranchiseEntity)

    @Query("DELETE FROM franchises")
    suspend fun clearAllFranchises()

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
}
