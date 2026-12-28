package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * Canonical unit types supported by [SeasonUnitEntity].
 */
object SeasonUnitType {
    const val SEASON = "SEASON"
    const val COUR_PART = "COUR_PART"
    const val CANON_MOVIE = "CANON_MOVIE"
    const val OVA_SPECIAL = "OVA_SPECIAL"
    const val MANGA_MAIN = "MANGA_MAIN"

    val all: Set<String> = setOf(SEASON, COUR_PART, CANON_MOVIE, OVA_SPECIAL, MANGA_MAIN)

    fun normalize(raw: String?): String =
        raw?.trim()?.uppercase()?.takeIf { it in all } ?: SEASON

    fun fromLegacy(mediaType: String, subtype: String?, partNumber: Int = 0): String {
        val mt = mediaType.trim().lowercase()
        val sub = subtype.orEmpty().trim().lowercase()
        return when {
            mt == "movie" || sub == "anime_movie" -> CANON_MOVIE
            mt == "manga" || sub in setOf("manga", "manhwa", "manhua") -> MANGA_MAIN
            sub.contains("ova") || sub.contains("special") -> OVA_SPECIAL
            partNumber >= 2 -> COUR_PART
            else -> SEASON
        }
    }
}

/**
 * Layer 1 — Macro franchise grouping entity uniting related works, movie collections, and timelines.
 */
@Entity(
    tableName = "franchise_groups",
    indices = [
        Index(value = ["group_key"], unique = true)
    ]
)
data class FranchiseGroupEntity(
    @PrimaryKey @ColumnInfo(name = "group_id") val groupId: String,
    @ColumnInfo(name = "group_key") val groupKey: String,
    val name: String,
    @ColumnInfo(name = "banner_url") val bannerUrl: String? = null,
    @ColumnInfo(name = "tmdb_collection_id") val tmdbCollectionId: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = createdAt
)

/**
 * Layer 2 — Master Work entity (1 Master Card per tracked title in Home, Vault, and Universal).
 * Enforces strict composite uniqueness on (media_type, primary_source, primary_provider_id).
 */
@Entity(
    tableName = "vault_works",
    indices = [
        Index(value = ["media_type", "primary_source", "primary_provider_id"], unique = true),
        Index(value = ["status", "media_type", "updated_at"]),
        Index(value = ["title_norm"]),
        Index(value = ["deleted_at"]),
        Index(value = ["franchise_group_id"])
    ]
)
data class VaultWorkEntity(
    @PrimaryKey @ColumnInfo(name = "work_id") val workId: String,
    @ColumnInfo(name = "primary_source") val primarySource: String, // "anilist", "tmdb", "custom"
    @ColumnInfo(name = "primary_provider_id") val primaryProviderId: String,
    @ColumnInfo(name = "media_type") val mediaType: String, // "anime", "manga", "series", "movie"
    val title: String,
    @ColumnInfo(name = "title_norm") val titleNorm: String,
    @ColumnInfo(name = "alt_titles_json") val altTitlesJson: String = "[]",
    val status: String, // "watching", "watchlist", "completed", "onhold", "dropped"
    @ColumnInfo(name = "hold_reason") val holdReason: String = "",
    @ColumnInfo(name = "is_ongoing") val isOngoing: Boolean = false,
    @ColumnInfo(name = "tracking_mode") val trackingMode: String = "absolute",
    @ColumnInfo(name = "active_season_number") val activeSeasonNumber: Int = 1,
    @ColumnInfo(name = "active_part_number") val activePartNumber: Int = 0,
    @ColumnInfo(name = "rolled_progress") val rolledProgress: Int = 0,
    @ColumnInfo(name = "rolled_total") val rolledTotal: Int? = null,
    @ColumnInfo(name = "rolled_aired_count") val rolledAiredCount: Int? = null,
    @ColumnInfo(name = "total_seasons") val totalSeasons: Int? = null,
    @ColumnInfo(name = "season_counts_json") val seasonCountsJson: String = "{}",
    @ColumnInfo(name = "watch_count") val watchCount: Int = 0,
    @ColumnInfo(name = "runtime_min") val runtimeMin: Int = 24,
    @ColumnInfo(name = "runtime_source") val runtimeSource: String = "estimated",
    @ColumnInfo(name = "runtime_user_override") val runtimeUserOverride: Int? = null,
    val subtype: String = "anime_tv",
    @ColumnInfo(name = "origin_country") val originCountry: String = "",
    val network: String = "",
    @ColumnInfo(name = "genres_json") val genresJson: String = "[]",
    val studio: String = "",
    @ColumnInfo(name = "release_date") val releaseDate: String = "",
    @ColumnInfo(name = "airing_status") val airingStatus: String = "unknown",
    val hook: String = "",
    val synopsis: String = "",
    @ColumnInfo(name = "public_rating") val publicRating: Float? = null,
    @ColumnInfo(name = "poster_url") val posterUrl: String? = null,
    @ColumnInfo(name = "backdrop_url") val backdropUrl: String? = null,
    @ColumnInfo(name = "poster_kind") val posterKind: String = "generated",
    @ColumnInfo(name = "accent_a") val accentA: String? = null,
    @ColumnInfo(name = "accent_b") val accentB: String? = null,
    @ColumnInfo(name = "next_airing_at") val nextAiringAt: Long? = null,
    @ColumnInfo(name = "next_airing_ep") val nextAiringEp: Int? = null,
    @ColumnInfo(name = "franchise_group_id") val franchiseGroupId: String? = null,
    @ColumnInfo(name = "tmdb_collection_id") val tmdbCollectionId: String? = null,
    val pinned: Boolean = false,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "user_rating") val userRating: Float? = null,
    @ColumnInfo(name = "notes_page_limit") val notesPageLimit: Int = 5,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "last_progress_at") val lastProgressAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    @ColumnInfo(name = "trash_expires_at") val trashExpiresAt: Long? = null,
    @ColumnInfo(name = "provider_synced_at") val providerSyncedAt: Long? = null,
    @ColumnInfo(name = "provider_missing") val providerMissing: Boolean = false,
    @ColumnInfo(name = "last_metadata_check_at", defaultValue = "0") val lastMetadataCheckAt: Long = 0L,
    @ColumnInfo(name = "is_metadata_verified_final", defaultValue = "0") val isMetadataVerifiedFinal: Boolean = false,
    @ColumnInfo(name = "metadata_lock", defaultValue = "0") val metadataLock: Boolean = false,
    @ColumnInfo(name = "schema_ver") val schemaVer: Int = 3
)

/**
 * Layer 3 — Granular Season / Split-Cour / Movie / OVA / Manga tracking unit.
 * Enforces strict composite uniqueness on (parent_work_id, provider_id, season_number, part_number).
 */
@Entity(
    tableName = "season_units",
    foreignKeys = [
        ForeignKey(
            entity = VaultWorkEntity::class,
            parentColumns = ["work_id"],
            childColumns = ["parent_work_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["parent_work_id", "provider_id", "season_number", "part_number"], unique = true),
        Index(value = ["parent_work_id"])
    ]
)
data class SeasonUnitEntity(
    @PrimaryKey @ColumnInfo(name = "unit_id") val unitId: String,
    @ColumnInfo(name = "parent_work_id") val parentWorkId: String,
    @ColumnInfo(name = "provider_id") val providerId: String,
    @ColumnInfo(name = "unit_type") val unitType: String = SeasonUnitType.SEASON,
    @ColumnInfo(name = "season_number") val seasonNumber: Int = 1,
    @ColumnInfo(name = "part_number") val partNumber: Int = 0,
    val title: String = "",
    @ColumnInfo(name = "episode_offset") val episodeOffset: Int = 0,
    @ColumnInfo(name = "watched_count") val watchedCount: Int = 0,
    @ColumnInfo(name = "total_episodes") val totalEpisodes: Int? = null,
    @ColumnInfo(name = "aired_count") val airedCount: Int? = null,
    @ColumnInfo(name = "volumes_read") val volumesRead: Int? = null,
    @ColumnInfo(name = "total_volumes") val totalVolumes: Int? = null,
    @ColumnInfo(name = "runtime_min") val runtimeMin: Int = 24,
    @ColumnInfo(name = "airing_status") val airingStatus: String = "unknown",
    @ColumnInfo(name = "is_ongoing") val isOngoing: Boolean = false,
    @ColumnInfo(name = "next_airing_at") val nextAiringAt: Long? = null,
    @ColumnInfo(name = "next_airing_ep") val nextAiringEp: Int? = null,
    @ColumnInfo(name = "release_date") val releaseDate: String = "",
    @ColumnInfo(name = "unit_status") val unitStatus: String = "watchlist",
    @ColumnInfo(name = "watch_count") val watchCount: Int = 0,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = 0L,
    @ColumnInfo(name = "cour_number") val courNumber: Int? = null,
    @ColumnInfo(name = "episode_count_status") val episodeCountStatus: String? = null,
    @ColumnInfo(name = "announced_total_cours") val announcedTotalCours: Int? = null,
    @ColumnInfo(name = "planned_release_label") val plannedReleaseLabel: String? = null,
    @ColumnInfo(name = "verified_aired_count") val verifiedAiredCount: Int? = null,
    @ColumnInfo(name = "scheduled_upcoming_count") val scheduledUpcomingCount: Int? = null,
    @ColumnInfo(name = "release_eligibility_state") val releaseEligibilityState: String? = null
)

/**
 * Room relation projection binding one Master Work to all of its child SeasonUnits.
 */
data class WorkWithUnits(
    @Embedded val work: VaultWorkEntity,
    @Relation(
        parentColumn = "work_id",
        entityColumn = "parent_work_id"
    )
    val units: List<SeasonUnitEntity>
)

@Entity(tableName = "item_links")
data class ItemLinkEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "from_item_id") val fromItemId: String,
    @ColumnInfo(name = "to_item_id") val toItemId: String,
    val relation: String,
    @ColumnInfo(name = "created_at") val createdAt: Long
)

@Entity(tableName = "tags", indices = [Index(value = ["name"], unique = true)])
data class TagEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "color_hex") val colorHex: String,
    @ColumnInfo(name = "created_at") val createdAt: Long
)

@Entity(tableName = "item_tags", primaryKeys = ["item_id", "tag_id"])
data class ItemTagEntity(
    @ColumnInfo(name = "item_id") val itemId: String,
    @ColumnInfo(name = "tag_id") val tagId: String
)

@Entity(tableName = "notes", indices = [Index(value = ["item_id", "page_index"], unique = true)])
data class NotePageEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "item_id") val itemId: String,
    @ColumnInfo(name = "page_index") val pageIndex: Int,
    val text: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "is_auto_generated", defaultValue = "0") val isAutoGenerated: Boolean = false,
    @ColumnInfo(name = "covered_from_ep") val coveredFromEp: Int? = null,
    @ColumnInfo(name = "covered_to_ep") val coveredToEp: Int? = null,
    val language: String? = null,
    @ColumnInfo(name = "is_partial", defaultValue = "0") val isPartial: Boolean = false,
    @ColumnInfo(name = "highlights_json") val highlightsJson: String? = null
)

@Entity(
    tableName = "progress_log",
    indices = [Index(name = "index_progress_log_item_id_at_utc", value = ["item_id", "at_utc"])]
)
data class ProgressLogEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "item_id") val itemId: String,
    @ColumnInfo(name = "media_type") val mediaType: String,
    val delta: Int,
    @ColumnInfo(name = "runtime_min") val runtimeMin: Int,
    val kind: String, // "live", "catchup", "correction"
    @ColumnInfo(name = "at_utc") val atUtc: Long
)

@Entity(tableName = "meta_cache")
data class MetaCacheEntity(
    @PrimaryKey val key: String,
    val json: String,
    @ColumnInfo(name = "fetched_at") val fetchedAt: Long,
    @ColumnInfo(name = "expires_at") val expiresAt: Long
)

@Entity(tableName = "ghost_memory")
data class GhostMemoryEntity(
    @PrimaryKey @ColumnInfo(name = "provider_key") val providerKey: String,
    val status: String,
    val season: Int,
    val episode: Int,
    val chapter: Int,
    val volume: Int,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

@Entity(tableName = "drafts")
data class DraftEntity(
    @PrimaryKey val key: String,
    @ColumnInfo(name = "fields_json") val fieldsJson: String,
    @ColumnInfo(name = "image_path") val imagePath: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

@Entity(tableName = "system_logs")
data class SystemLogEntity(
    @PrimaryKey val id: String,
    val hash: String,
    val category: String, // "sync", "network", "api_limit", "anomaly", "storage", "import", "source", "vault_fix_pending", "vault_fix_auto"
    val title: String,
    @ColumnInfo(name = "human_text") val humanText: String,
    @ColumnInfo(name = "raw_json") val rawJson: String = "",
    val count: Int = 1,
    @ColumnInfo(name = "first_at") val firstAt: Long,
    @ColumnInfo(name = "last_at") val lastAt: Long,
    @ColumnInfo(name = "read_at") val readAt: Long? = null,
    @ColumnInfo(name = "resolved_at") val resolvedAt: Long? = null
)

@Entity(tableName = "radar_state")
data class RadarStateEntity(
    @PrimaryKey @ColumnInfo(name = "item_id") val itemId: String,
    @ColumnInfo(name = "last_checked_at") val lastCheckedAt: Long,
    @ColumnInfo(name = "last_known_episode_count") val lastKnownEpisodeCount: Int,
    @ColumnInfo(name = "last_known_season_count") val lastKnownSeasonCount: Int,
    @ColumnInfo(name = "last_notified_at") val lastNotifiedAt: Long? = null
)

@Entity(tableName = "sync_queue")
data class SyncQueueEntity(
    @PrimaryKey val id: String,
    val op: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    val attempts: Int = 0
)

@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey val key: String,
    val value: String
)

/**
 * Room-persisted job queue row for the Toggle-Strict, Identity-Locked Chunked Auto-Recap Engine.
 * Enforces uniqueness per (work_id, storage_key) so rapid binge tapping or toggle flipping
 * never spawns duplicate overlapping requests.
 */
@Entity(
    tableName = "recap_job_queue",
    indices = [
        Index(value = ["work_id", "storage_key"], unique = true),
        Index(value = ["state", "priority", "next_run_at_ms"])
    ]
)
data class RecapJobEntity(
    @PrimaryKey @ColumnInfo(name = "job_id") val jobId: String,
    @ColumnInfo(name = "work_id") val workId: String,
    @ColumnInfo(name = "primary_source") val primarySource: String,
    @ColumnInfo(name = "primary_provider_id") val primaryProviderId: String,
    @ColumnInfo(name = "canonical_title") val canonicalTitle: String,
    @ColumnInfo(name = "storage_key") val storageKey: String,
    @ColumnInfo(name = "unit_id") val unitId: String,
    @ColumnInfo(name = "season_number") val seasonNumber: Int = 1,
    @ColumnInfo(name = "part_number") val partNumber: Int = 0,
    @ColumnInfo(name = "episode_offset") val episodeOffset: Int = 0,
    @ColumnInfo(name = "generation_id") val generationId: Long = 1L,
    @ColumnInfo(name = "is_rebuild") val isRebuild: Boolean = false,
    val priority: Int = 10,
    val tone: String = "cinematic",
    @ColumnInfo(name = "start_count") val startCount: Int = 1,
    @ColumnInfo(name = "completed_up_to_count") val completedUpToCount: Int = 0,
    @ColumnInfo(name = "target_count") val targetCount: Int = 0,
    @ColumnInfo(name = "compact_digest_json") val compactDigestJson: String = "",
    val state: String = "QUEUED",
    @ColumnInfo(name = "dismissed_for_target_count") val dismissedForTargetCount: Int? = null,
    @ColumnInfo(name = "attempt_count") val attemptCount: Int = 0,
    @ColumnInfo(name = "last_error_code") val lastErrorCode: String? = null,
    @ColumnInfo(name = "last_error_human") val lastErrorHuman: String? = null,
    @ColumnInfo(name = "next_run_at_ms") val nextRunAtMs: Long = 0L,
    @ColumnInfo(name = "debounce_until_ms") val debounceUntilMs: Long = 0L,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long = 0L
)

/**
 * Independent per-stream cursor metadata for `(work_id, storage_key)`.
 * Preserves legacy plain-text recaps cleanly with `recap_format_version = 1`.
 */
@Entity(
    tableName = "recap_stream_cursors",
    primaryKeys = ["work_id", "storage_key"]
)
data class RecapStreamCursorEntity(
    @ColumnInfo(name = "work_id") val workId: String,
    @ColumnInfo(name = "storage_key") val storageKey: String,
    @ColumnInfo(name = "last_covered_count") val lastCoveredCount: Int = 0,
    @ColumnInfo(name = "target_count_snapshot") val targetCountSnapshot: Int = 0,
    @ColumnInfo(name = "is_complete") val isComplete: Boolean = false,
    @ColumnInfo(name = "last_updated_at") val lastUpdatedAt: Long = 0L,
    @ColumnInfo(name = "recap_format_version") val recapFormatVersion: Int = 1,
    @ColumnInfo(name = "last_arc_title") val lastArcTitle: String = "",
    @ColumnInfo(name = "last_cliffhanger") val lastCliffhanger: String = "",
    @ColumnInfo(name = "active_entities_json") val activeEntitiesJson: String = "[]",
    @ColumnInfo(name = "wrapped_unit_ids_json") val wrappedUnitIdsJson: String = "[]"
)

