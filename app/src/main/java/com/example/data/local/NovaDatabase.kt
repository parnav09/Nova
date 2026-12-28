package com.example.data.local

import android.content.Context
import android.database.Cursor
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.NovaTextUtils
import org.json.JSONArray

@Database(
    entities = [
        FranchiseGroupEntity::class,
        VaultWorkEntity::class,
        SeasonUnitEntity::class,
        ItemLinkEntity::class,
        TagEntity::class,
        ItemTagEntity::class,
        NotePageEntity::class,
        ProgressLogEntity::class,
        MetaCacheEntity::class,
        GhostMemoryEntity::class,
        DraftEntity::class,
        SystemLogEntity::class,
        RadarStateEntity::class,
        SyncQueueEntity::class,
        SettingEntity::class,
        RecapJobEntity::class,
        RecapStreamCursorEntity::class,
        EpisodeRecapPageEntity::class,
        EpisodeMemoryEntity::class,
        MediaAssetRefEntity::class,
        MediaRehydrationJobEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class NovaDatabase : RoomDatabase() {
    abstract fun novaDao(): NovaDao

    companion object {
        const val DB_NAME = "nova_vault.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_progress_log_item_id_at_utc` ON `progress_log` (`item_id`, `at_utc`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `is_auto_generated` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `covered_from_ep` INTEGER")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `covered_to_ep` INTEGER")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `language` TEXT")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `is_partial` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `highlights_json` TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `items` ADD COLUMN `last_metadata_check_at` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `items` ADD COLUMN `is_metadata_verified_final` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `items` ADD COLUMN `metadata_lock` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * Atomic 3-Layer cutover migration (`v4 -> v5`):
         * 1. Creates `franchise_groups`, `vault_works`, and `season_units` with strict unique indices & FK cascade.
         * 2. Migrates legacy `franchises` -> `franchise_groups`.
         * 3. Reads & deterministically deduplicates legacy `items` (newest progress/updatedAt wins),
         *    remapping child Notes/Tags/Links/Logs/RadarState onto the surviving `workId`.
         * 4. Inserts 1 `vault_works` + 1 `season_units` per unique entry (zero network calls on launch).
         * 5. Drops legacy `items` and `franchises` tables and clears stale pre-cutover `meta_cache`.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Create new 3-Layer tables
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `franchise_groups` (
                        `group_id` TEXT NOT NULL,
                        `group_key` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `banner_url` TEXT,
                        `tmdb_collection_id` TEXT,
                        `created_at` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`group_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_franchise_groups_group_key` ON `franchise_groups` (`group_key`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_works` (
                        `work_id` TEXT NOT NULL,
                        `primary_source` TEXT NOT NULL,
                        `primary_provider_id` TEXT NOT NULL,
                        `media_type` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `title_norm` TEXT NOT NULL,
                        `alt_titles_json` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `hold_reason` TEXT NOT NULL,
                        `is_ongoing` INTEGER NOT NULL,
                        `tracking_mode` TEXT NOT NULL,
                        `active_season_number` INTEGER NOT NULL,
                        `active_part_number` INTEGER NOT NULL,
                        `rolled_progress` INTEGER NOT NULL,
                        `rolled_total` INTEGER,
                        `rolled_aired_count` INTEGER,
                        `total_seasons` INTEGER,
                        `season_counts_json` TEXT NOT NULL,
                        `watch_count` INTEGER NOT NULL,
                        `runtime_min` INTEGER NOT NULL,
                        `runtime_source` TEXT NOT NULL,
                        `runtime_user_override` INTEGER,
                        `subtype` TEXT NOT NULL,
                        `origin_country` TEXT NOT NULL,
                        `network` TEXT NOT NULL,
                        `genres_json` TEXT NOT NULL,
                        `studio` TEXT NOT NULL,
                        `release_date` TEXT NOT NULL,
                        `airing_status` TEXT NOT NULL,
                        `hook` TEXT NOT NULL,
                        `synopsis` TEXT NOT NULL,
                        `public_rating` REAL,
                        `poster_url` TEXT,
                        `backdrop_url` TEXT,
                        `poster_kind` TEXT NOT NULL,
                        `accent_a` TEXT,
                        `accent_b` TEXT,
                        `next_airing_at` INTEGER,
                        `next_airing_ep` INTEGER,
                        `franchise_group_id` TEXT,
                        `tmdb_collection_id` TEXT,
                        `pinned` INTEGER NOT NULL,
                        `sort_order` INTEGER NOT NULL,
                        `user_rating` REAL,
                        `notes_page_limit` INTEGER NOT NULL,
                        `created_at` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        `last_progress_at` INTEGER NOT NULL,
                        `deleted_at` INTEGER,
                        `trash_expires_at` INTEGER,
                        `provider_synced_at` INTEGER,
                        `provider_missing` INTEGER NOT NULL,
                        `last_metadata_check_at` INTEGER NOT NULL DEFAULT 0,
                        `is_metadata_verified_final` INTEGER NOT NULL DEFAULT 0,
                        `metadata_lock` INTEGER NOT NULL DEFAULT 0,
                        `schema_ver` INTEGER NOT NULL,
                        PRIMARY KEY(`work_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_vault_works_media_type_primary_source_primary_provider_id` ON `vault_works` (`media_type`, `primary_source`, `primary_provider_id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_vault_works_status_media_type_updated_at` ON `vault_works` (`status`, `media_type`, `updated_at`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_vault_works_title_norm` ON `vault_works` (`title_norm`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_vault_works_deleted_at` ON `vault_works` (`deleted_at`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_vault_works_franchise_group_id` ON `vault_works` (`franchise_group_id`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `season_units` (
                        `unit_id` TEXT NOT NULL,
                        `parent_work_id` TEXT NOT NULL,
                        `provider_id` TEXT NOT NULL,
                        `unit_type` TEXT NOT NULL,
                        `season_number` INTEGER NOT NULL,
                        `part_number` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `episode_offset` INTEGER NOT NULL,
                        `watched_count` INTEGER NOT NULL,
                        `total_episodes` INTEGER,
                        `aired_count` INTEGER,
                        `volumes_read` INTEGER,
                        `total_volumes` INTEGER,
                        `runtime_min` INTEGER NOT NULL,
                        `airing_status` TEXT NOT NULL,
                        `is_ongoing` INTEGER NOT NULL,
                        `next_airing_at` INTEGER,
                        `next_airing_ep` INTEGER,
                        `release_date` TEXT NOT NULL,
                        `unit_status` TEXT NOT NULL,
                        `watch_count` INTEGER NOT NULL,
                        `is_active` INTEGER NOT NULL,
                        `sort_order` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`unit_id`),
                        FOREIGN KEY(`parent_work_id`) REFERENCES `vault_works`(`work_id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_season_units_parent_work_id_provider_id_season_number_part_number` ON `season_units` (`parent_work_id`, `provider_id`, `season_number`, `part_number`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_season_units_parent_work_id` ON `season_units` (`parent_work_id`)"
                )

                // 2. Migrate legacy franchises -> franchise_groups
                val seenGroupKeys = mutableSetOf<String>()
                if (tableExists(db, "franchises")) {
                    db.query("SELECT id, name, banner_url, created_at FROM franchises ORDER BY created_at ASC").use { c ->
                        while (c.moveToNext()) {
                            val id = c.getString(0).orEmpty()
                            val name = c.getString(1).orEmpty().ifBlank { "Franchise" }
                            val bannerUrl = c.getStringOrNull(2)
                            val createdAt = c.getLong(3)
                            var key = NovaTextUtils.normalizeTitle(name).ifBlank { id }
                            if (!seenGroupKeys.add(key)) {
                                key = "${key}_${id.take(8)}"
                                seenGroupKeys.add(key)
                            }
                            db.execSQL(
                                """
                                INSERT OR IGNORE INTO `franchise_groups`
                                (`group_id`, `group_key`, `name`, `banner_url`, `tmdb_collection_id`, `created_at`, `updated_at`)
                                VALUES (?, ?, ?, ?, NULL, ?, ?)
                                """.trimIndent(),
                                arrayOf<Any?>(id, key, name, bannerUrl, createdAt, createdAt)
                            )
                        }
                    }
                }

                // 3. Migrate & deterministically deduplicate legacy items -> vault_works + season_units
                val survivorByComposite = mutableMapOf<String, String>()
                if (tableExists(db, "items")) {
                    db.query(
                        """
                        SELECT
                            id, source, provider_id, media_type, title, title_norm, alt_titles_json,
                            status, hold_reason, is_ongoing, tracking_mode, season, episode,
                            total_episodes, aired_count, total_seasons, season_counts_json,
                            chapter, volume, total_chapters, watch_count, runtime_min,
                            runtime_source, runtime_user_override, subtype, origin_country,
                            network, genres_json, studio, release_date, airing_status, hook,
                            synopsis, public_rating, poster_url, backdrop_url, poster_kind,
                            accent_a, accent_b, next_airing_at, next_airing_ep, franchise_id,
                            pinned, sort_order, user_rating, notes_page_limit, created_at,
                            updated_at, last_progress_at, deleted_at, trash_expires_at,
                            provider_synced_at, provider_missing, last_metadata_check_at,
                            is_metadata_verified_final, metadata_lock
                        FROM items
                        ORDER BY
                            CASE WHEN deleted_at IS NULL THEN 0 ELSE 1 END ASC,
                            last_progress_at DESC,
                            updated_at DESC,
                            (episode + chapter) DESC
                        """.trimIndent()
                    ).use { c ->
                        while (c.moveToNext()) {
                            val id = c.getString(0)
                            val source = c.getString(1).orEmpty().trim().lowercase()
                            val rawProviderId = c.getString(2).orEmpty().trim()
                            val mediaType = c.getString(3).orEmpty().trim().lowercase()
                            val title = c.getString(4).orEmpty()
                            val titleNorm = c.getString(5).orEmpty().ifBlank { NovaTextUtils.normalizeTitle(title) }
                            val altTitlesJson = c.getString(6).orEmpty().ifBlank { "[]" }
                            val status = c.getString(7).orEmpty().ifBlank { "watchlist" }
                            val holdReason = c.getString(8).orEmpty()
                            val isOngoing = c.getInt(9) != 0
                            val trackingMode = c.getString(10).orEmpty().ifBlank { "absolute" }
                            val season = c.getInt(11).coerceAtLeast(1)
                            val episode = c.getInt(12).coerceAtLeast(0)
                            val totalEpisodes = c.getIntOrNull(13)
                            val rawAiredCount = c.getIntOrNull(14)
                            val totalSeasons = c.getIntOrNull(15)
                            val seasonCountsJson = c.getString(16).orEmpty().ifBlank { "{}" }
                            val chapter = c.getInt(17).coerceAtLeast(0)
                            val volume = c.getInt(18).coerceAtLeast(0)
                            val totalChapters = c.getIntOrNull(19)
                            val watchCount = c.getInt(20).coerceAtLeast(0)
                            val runtimeMin = c.getInt(21).coerceAtLeast(1)
                            val runtimeSource = c.getString(22).orEmpty().ifBlank { "estimated" }
                            val runtimeUserOverride = c.getIntOrNull(23)
                            val rawSubtype = c.getString(24).orEmpty()
                            val originCountry = c.getString(25).orEmpty()
                            val network = c.getString(26).orEmpty()
                            val genresJson = c.getString(27).orEmpty().ifBlank { "[]" }
                            val studio = c.getString(28).orEmpty()
                            val releaseDate = c.getString(29).orEmpty()
                            val airingStatus = c.getString(30).orEmpty().ifBlank { "unknown" }
                            val hook = c.getString(31).orEmpty()
                            val synopsis = c.getString(32).orEmpty()
                            val publicRating = c.getFloatOrNull(33)
                            val posterUrl = c.getStringOrNull(34)
                            val backdropUrl = c.getStringOrNull(35)
                            val posterKind = c.getString(36).orEmpty().ifBlank { "generated" }
                            val accentA = c.getStringOrNull(37)
                            val accentB = c.getStringOrNull(38)
                            val nextAiringAt = c.getLongOrNull(39)
                            val nextAiringEp = c.getIntOrNull(40)
                            val franchiseId = c.getStringOrNull(41)
                            val pinned = c.getInt(42)
                            val sortOrder = c.getInt(43)
                            val userRating = c.getFloatOrNull(44)
                            val notesPageLimit = c.getInt(45).coerceAtLeast(2)
                            val createdAt = c.getLong(46)
                            val updatedAt = c.getLong(47)
                            val lastProgressAt = c.getLong(48)
                            val deletedAt = c.getLongOrNull(49)
                            val trashExpiresAt = c.getLongOrNull(50)
                            val providerSyncedAt = c.getLongOrNull(51)
                            val providerMissing = c.getInt(52)
                            val lastMetadataCheckAt = c.getLong(53)
                            val isMetadataVerifiedFinal = c.getInt(54)
                            val metadataLock = c.getInt(55)

                            val storedPid = VaultWorkView.canonicalStoredProviderId(id, source, rawProviderId)
                            val compositeKey = "$mediaType|$source|$storedPid"
                            val existingSurvivor = survivorByComposite[compositeKey]
                            if (existingSurvivor != null) {
                                // Remap child rows from duplicate onto surviving workId cleanly
                                remapChildRows(db, fromWorkId = id, toWorkId = existingSurvivor)
                                continue
                            }
                            survivorByComposite[compositeKey] = id

                            val genres = runCatching {
                                val arr = JSONArray(genresJson)
                                List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
                            }.getOrDefault(emptyList())
                            val refinedSubtype = ContentClassifierAndRuntimeResolver.classifySubtype(
                                mediaType = mediaType,
                                providerFormat = if (rawSubtype == "anime_movie") "MOVIE" else null,
                                originCountry = originCountry,
                                genres = genres,
                                totalEpisodes = totalEpisodes,
                                source = source
                            )
                            val isManga = mediaType == "manga"
                            val isMov = mediaType == "movie"
                            val watched = if (isManga) chapter else episode
                            val unitTotal = if (isManga) totalChapters else if (isMov) 1 else totalEpisodes
                            val safeAired = VaultRollupEngine.guardAiredCount(
                                rawAired = rawAiredCount,
                                totalEpisodes = unitTotal,
                                isOngoing = isOngoing,
                                airingStatus = airingStatus
                            )

                            db.execSQL(
                                """
                                INSERT OR IGNORE INTO `vault_works` (
                                    `work_id`, `primary_source`, `primary_provider_id`, `media_type`, `title`, `title_norm`,
                                    `alt_titles_json`, `status`, `hold_reason`, `is_ongoing`, `tracking_mode`,
                                    `active_season_number`, `active_part_number`, `rolled_progress`, `rolled_total`,
                                    `rolled_aired_count`, `total_seasons`, `season_counts_json`, `watch_count`,
                                    `runtime_min`, `runtime_source`, `runtime_user_override`, `subtype`,
                                    `origin_country`, `network`, `genres_json`, `studio`, `release_date`,
                                    `airing_status`, `hook`, `synopsis`, `public_rating`, `poster_url`,
                                    `backdrop_url`, `poster_kind`, `accent_a`, `accent_b`, `next_airing_at`,
                                    `next_airing_ep`, `franchise_group_id`, `tmdb_collection_id`, `pinned`,
                                    `sort_order`, `user_rating`, `notes_page_limit`, `created_at`, `updated_at`,
                                    `last_progress_at`, `deleted_at`, `trash_expires_at`, `provider_synced_at`,
                                    `provider_missing`, `last_metadata_check_at`, `is_metadata_verified_final`,
                                    `metadata_lock`, `schema_ver`
                                ) VALUES (
                                    ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
                                    ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 3
                                )
                                """.trimIndent(),
                                arrayOf<Any?>(
                                    id, source, storedPid, mediaType, title, titleNorm,
                                    altTitlesJson, status, holdReason, if (isOngoing) 1 else 0, trackingMode,
                                    season, 0, watched, if (isMov) runtimeMin else unitTotal,
                                    safeAired, totalSeasons, seasonCountsJson, watchCount,
                                    runtimeMin, runtimeSource, runtimeUserOverride, refinedSubtype,
                                    originCountry, network, genresJson, studio, releaseDate,
                                    airingStatus, hook, synopsis, publicRating, posterUrl,
                                    backdropUrl, posterKind, accentA, accentB, nextAiringAt,
                                    nextAiringEp, franchiseId, pinned,
                                    sortOrder, userRating, notesPageLimit, createdAt, updatedAt,
                                    lastProgressAt, deletedAt, trashExpiresAt, providerSyncedAt,
                                    providerMissing, lastMetadataCheckAt, isMetadataVerifiedFinal,
                                    metadataLock
                                )
                            )

                            val unitId = VaultRollupEngine.unitIdFor(id, storedPid, season, 0)
                            val unitType = SeasonUnitType.fromLegacy(mediaType, refinedSubtype, 0)
                            val unitTitle = if (isMov || isManga) title else "Season $season"
                            db.execSQL(
                                """
                                INSERT OR IGNORE INTO `season_units` (
                                    `unit_id`, `parent_work_id`, `provider_id`, `unit_type`,
                                    `season_number`, `part_number`, `title`, `episode_offset`,
                                    `watched_count`, `total_episodes`, `aired_count`,
                                    `volumes_read`, `total_volumes`, `runtime_min`,
                                    `airing_status`, `is_ongoing`, `next_airing_at`, `next_airing_ep`,
                                    `release_date`, `unit_status`, `watch_count`, `is_active`,
                                    `sort_order`, `updated_at`
                                ) VALUES (?, ?, ?, ?, ?, 0, ?, 0, ?, ?, ?, ?, NULL, ?, ?, ?, ?, ?, ?, ?, ?, 1, 0, ?)
                                """.trimIndent(),
                                arrayOf<Any?>(
                                    unitId, id, storedPid, unitType,
                                    season, unitTitle,
                                    watched, unitTotal, safeAired,
                                    if (isManga) volume else null, runtimeMin,
                                    airingStatus, if (isOngoing) 1 else 0, nextAiringAt, nextAiringEp,
                                    releaseDate, status, watchCount,
                                    updatedAt
                                )
                            )
                        }
                    }
                }

                // 4. Clean up orphan references & DROP legacy tables
                db.execSQL("DELETE FROM `progress_log` WHERE `item_id` NOT IN (SELECT `work_id` FROM `vault_works`)")
                db.execSQL("DELETE FROM `item_tags` WHERE `item_id` NOT IN (SELECT `work_id` FROM `vault_works`)")
                db.execSQL("DELETE FROM `radar_state` WHERE `item_id` NOT IN (SELECT `work_id` FROM `vault_works`)")
                db.execSQL("DROP TABLE IF EXISTS `items`")
                db.execSQL("DROP TABLE IF EXISTS `franchises`")
                // 5. Clear stale pre-migration transient caches so old flat JSON never leaks
                db.execSQL("DELETE FROM `meta_cache`")
                db.execSQL(
                    "INSERT OR REPLACE INTO `settings` (`key`, `value`) VALUES ('backend_schema_version', '5')"
                )
            }

            private fun remapChildRows(db: SupportSQLiteDatabase, fromWorkId: String, toWorkId: String) {
                db.execSQL("UPDATE OR IGNORE `item_tags` SET `item_id` = ? WHERE `item_id` = ?", arrayOf(toWorkId, fromWorkId))
                db.execSQL("DELETE FROM `item_tags` WHERE `item_id` = ?", arrayOf(fromWorkId))
                db.execSQL("UPDATE OR IGNORE `notes` SET `item_id` = ? WHERE `item_id` = ?", arrayOf(toWorkId, fromWorkId))
                db.execSQL("DELETE FROM `notes` WHERE `item_id` = ?", arrayOf(fromWorkId))
                db.execSQL("UPDATE `progress_log` SET `item_id` = ? WHERE `item_id` = ?", arrayOf(toWorkId, fromWorkId))
                db.execSQL("UPDATE `item_links` SET `from_item_id` = ? WHERE `from_item_id` = ?", arrayOf(toWorkId, fromWorkId))
                db.execSQL("UPDATE `item_links` SET `to_item_id` = ? WHERE `to_item_id` = ?", arrayOf(toWorkId, fromWorkId))
                db.execSQL("DELETE FROM `radar_state` WHERE `item_id` = ?", arrayOf(fromWorkId))
            }

            private fun tableExists(db: SupportSQLiteDatabase, tableName: String): Boolean {
                db.query("SELECT name FROM sqlite_master WHERE type='table' AND name=?", arrayOf(tableName)).use { c ->
                    return c.moveToFirst()
                }
            }

            private fun Cursor.getStringOrNull(idx: Int): String? = if (isNull(idx)) null else getString(idx)
            private fun Cursor.getIntOrNull(idx: Int): Int? = if (isNull(idx)) null else getInt(idx)
            private fun Cursor.getLongOrNull(idx: Int): Long? = if (isNull(idx)) null else getLong(idx)
            private fun Cursor.getFloatOrNull(idx: Int): Float? = if (isNull(idx)) null else getFloat(idx)
        }

        /**
         * Additive, non-destructive migration (`v5 -> v6`):
         * Adds `recap_job_queue` and `recap_stream_cursors` for the Toggle-Strict Chunked Auto-Recap Engine.
         * Leaves all 3-Layer tables, manual notes, AI recaps, and progress logs untouched.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `recap_job_queue` (
                        `job_id` TEXT NOT NULL,
                        `work_id` TEXT NOT NULL,
                        `primary_source` TEXT NOT NULL,
                        `primary_provider_id` TEXT NOT NULL,
                        `canonical_title` TEXT NOT NULL,
                        `storage_key` TEXT NOT NULL,
                        `unit_id` TEXT NOT NULL,
                        `season_number` INTEGER NOT NULL,
                        `part_number` INTEGER NOT NULL,
                        `episode_offset` INTEGER NOT NULL,
                        `generation_id` INTEGER NOT NULL,
                        `is_rebuild` INTEGER NOT NULL,
                        `priority` INTEGER NOT NULL,
                        `tone` TEXT NOT NULL,
                        `start_count` INTEGER NOT NULL,
                        `completed_up_to_count` INTEGER NOT NULL,
                        `target_count` INTEGER NOT NULL,
                        `compact_digest_json` TEXT NOT NULL,
                        `state` TEXT NOT NULL,
                        `dismissed_for_target_count` INTEGER,
                        `attempt_count` INTEGER NOT NULL,
                        `last_error_code` TEXT,
                        `last_error_human` TEXT,
                        `next_run_at_ms` INTEGER NOT NULL,
                        `debounce_until_ms` INTEGER NOT NULL,
                        `updated_at_ms` INTEGER NOT NULL,
                        PRIMARY KEY(`job_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_recap_job_queue_work_id_storage_key` ON `recap_job_queue` (`work_id`, `storage_key`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_recap_job_queue_state_priority_next_run_at_ms` ON `recap_job_queue` (`state`, `priority`, `next_run_at_ms`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `recap_stream_cursors` (
                        `work_id` TEXT NOT NULL,
                        `storage_key` TEXT NOT NULL,
                        `last_covered_count` INTEGER NOT NULL,
                        `target_count_snapshot` INTEGER NOT NULL,
                        `is_complete` INTEGER NOT NULL,
                        `last_updated_at` INTEGER NOT NULL,
                        `recap_format_version` INTEGER NOT NULL,
                        `last_arc_title` TEXT NOT NULL,
                        `last_cliffhanger` TEXT NOT NULL,
                        `active_entities_json` TEXT NOT NULL,
                        `wrapped_unit_ids_json` TEXT NOT NULL,
                        PRIMARY KEY(`work_id`, `storage_key`)
                    )
                    """.trimIndent()
                )

                // Safe, unambiguous local backfill from existing auto-generated AI notes (zero API calls).
                // Legacy rows without an unambiguous covered_to_ep stay recap_format_version = 1 with cursor = 0.
                db.query(
                    """
                    SELECT `item_id`, `language`, `covered_to_ep`, `is_partial`, `updated_at`
                    FROM `notes`
                    WHERE `is_auto_generated` = 1 AND `language` IS NOT NULL AND `language` != ''
                    ORDER BY `item_id` ASC, `language` ASC, `updated_at` ASC
                    """.trimIndent()
                ).use { c ->
                    val maxCovered = mutableMapOf<Pair<String, String>, Int>()
                    val latestUpdated = mutableMapOf<Pair<String, String>, Long>()
                    val anyPartial = mutableMapOf<Pair<String, String>, Boolean>()
                    while (c.moveToNext()) {
                        val workId = c.getString(0) ?: continue
                        val lang = c.getString(1)?.trim()?.lowercase() ?: continue
                        if (lang !in setOf("en", "hing", "en_sf", "hing_sf")) continue
                        val key = workId to lang
                        val cov = if (c.isNull(2)) 0 else c.getInt(2).coerceAtLeast(0)
                        val partial = !c.isNull(3) && c.getInt(3) != 0
                        val upd = if (c.isNull(4)) 0L else c.getLong(4)
                        val prevCov = maxCovered[key] ?: 0
                        if (cov > prevCov) maxCovered[key] = cov
                        if (upd >= (latestUpdated[key] ?: 0L)) {
                            latestUpdated[key] = upd
                            anyPartial[key] = partial
                        }
                    }
                    maxCovered.forEach { (key, cov) ->
                        val (workId, lang) = key
                        val upd = latestUpdated[key] ?: 0L
                        val complete = cov > 0 && !(anyPartial[key] ?: false)
                        db.execSQL(
                            """
                            INSERT OR IGNORE INTO `recap_stream_cursors` (
                                `work_id`, `storage_key`, `last_covered_count`, `target_count_snapshot`,
                                `is_complete`, `last_updated_at`, `recap_format_version`,
                                `last_arc_title`, `last_cliffhanger`, `active_entities_json`, `wrapped_unit_ids_json`
                            ) VALUES (?, ?, ?, ?, ?, ?, 1, '', '', '[]', '[]')
                            """.trimIndent(),
                            arrayOf<Any>(workId, lang, cov, cov, if (complete) 1 else 0, upd)
                        )
                    }
                }
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `episode_recap_pages` (
                        `work_id` TEXT NOT NULL,
                        `unit_id` TEXT NOT NULL,
                        `page_unit_number` INTEGER NOT NULL,
                        `storage_key` TEXT NOT NULL,
                        `display_label` TEXT NOT NULL,
                        `hook_title` TEXT NOT NULL,
                        `prev_bridge` TEXT NOT NULL,
                        `pulse_lines_json` TEXT NOT NULL,
                        `beats_json` TEXT NOT NULL,
                        `entities_json` TEXT NOT NULL,
                        `next_up_hook` TEXT NOT NULL,
                        `media_ref_id` TEXT,
                        `is_major_twist` INTEGER NOT NULL DEFAULT 0,
                        `generation_id` INTEGER NOT NULL DEFAULT 1,
                        `recap_format_version` INTEGER NOT NULL DEFAULT 3,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`work_id`, `unit_id`, `page_unit_number`, `storage_key`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_episode_recap_pages_work_id_unit_id_storage_key_page_unit_number` ON `episode_recap_pages` (`work_id`, `unit_id`, `storage_key`, `page_unit_number`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_episode_recap_pages_unit_id_storage_key` ON `episode_recap_pages` (`unit_id`, `storage_key`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `episode_memories` (
                        `work_id` TEXT NOT NULL,
                        `unit_id` TEXT NOT NULL,
                        `page_unit_number` INTEGER NOT NULL,
                        `rating_10` INTEGER,
                        `reaction_tag` TEXT,
                        `note_text` TEXT NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`work_id`, `unit_id`, `page_unit_number`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_episode_memories_work_id_unit_id` ON `episode_memories` (`work_id`, `unit_id`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `media_asset_refs` (
                        `ref_id` TEXT NOT NULL,
                        `provider` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `provider_work_id` TEXT NOT NULL,
                        `season_number` INTEGER NOT NULL DEFAULT -1,
                        `episode_number` INTEGER NOT NULL DEFAULT -1,
                        `entity_id` TEXT NOT NULL DEFAULT '',
                        `remote_path` TEXT,
                        `aspect_hint` TEXT,
                        `preferred_quality_hint` TEXT,
                        `checksum_or_updated_at` INTEGER NOT NULL,
                        `local_resolved_url` TEXT,
                        `last_verified_at` INTEGER NOT NULL,
                        PRIMARY KEY(`ref_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_media_asset_refs_provider_kind_provider_work_id_season_number_episode_number_entity_id` ON `media_asset_refs` (`provider`, `kind`, `provider_work_id`, `season_number`, `episode_number`, `entity_id`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_media_asset_refs_provider_provider_work_id` ON `media_asset_refs` (`provider`, `provider_work_id`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `media_rehydration_queue` (
                        `ref_id` TEXT NOT NULL,
                        `work_id` TEXT NOT NULL,
                        `unit_id` TEXT NOT NULL,
                        `priority` INTEGER NOT NULL,
                        `state` TEXT NOT NULL,
                        `attempt_count` INTEGER NOT NULL DEFAULT 0,
                        `next_run_at_ms` INTEGER NOT NULL DEFAULT 0,
                        `last_error` TEXT,
                        `updated_at_ms` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`ref_id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_media_rehydration_queue_state_priority_next_run_at_ms` ON `media_rehydration_queue` (`state`, `priority`, `next_run_at_ms`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_media_rehydration_queue_work_id` ON `media_rehydration_queue` (`work_id`)"
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `season_units` ADD COLUMN `cour_number` INTEGER")
                db.execSQL("ALTER TABLE `season_units` ADD COLUMN `episode_count_status` TEXT")
                db.execSQL("ALTER TABLE `season_units` ADD COLUMN `announced_total_cours` INTEGER")
                db.execSQL("ALTER TABLE `season_units` ADD COLUMN `planned_release_label` TEXT")
                db.execSQL("ALTER TABLE `season_units` ADD COLUMN `verified_aired_count` INTEGER")
                db.execSQL("ALTER TABLE `season_units` ADD COLUMN `scheduled_upcoming_count` INTEGER")
                db.execSQL("ALTER TABLE `season_units` ADD COLUMN `release_eligibility_state` TEXT")
            }
        }

        @Volatile
        private var INSTANCE: NovaDatabase? = null

        fun getInstance(context: Context): NovaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NovaDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
