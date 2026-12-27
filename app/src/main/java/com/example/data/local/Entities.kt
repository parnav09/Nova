package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Complete offline-first Room SQLite schema matching Blueprint 4.5 + 10.7.
 */
@Entity(
    tableName = "items",
    indices = [
        Index(value = ["status", "media_type", "updated_at"]),
        Index(value = ["title_norm"]),
        Index(value = ["deleted_at"])
    ]
)
data class MediaItemEntity(
    @PrimaryKey val id: String,
    val source: String, // "anilist", "tmdb", "custom"
    @ColumnInfo(name = "provider_id") val providerId: String = "",
    @ColumnInfo(name = "media_type") val mediaType: String, // "anime", "manga", "series", "movie"
    val title: String,
    @ColumnInfo(name = "title_norm") val titleNorm: String,
    @ColumnInfo(name = "alt_titles_json") val altTitlesJson: String = "[]",
    val status: String, // "watching", "watchlist", "completed", "onhold", "dropped"
    @ColumnInfo(name = "hold_reason") val holdReason: String = "", // "user", "auto", "awaiting_season", ""
    @ColumnInfo(name = "is_ongoing") val isOngoing: Boolean = false,
    @ColumnInfo(name = "tracking_mode") val trackingMode: String = "absolute", // "absolute", "seasonal"
    val season: Int = 1,
    val episode: Int = 0,
    @ColumnInfo(name = "total_episodes") val totalEpisodes: Int? = null,
    @ColumnInfo(name = "aired_count") val airedCount: Int? = null,
    @ColumnInfo(name = "total_seasons") val totalSeasons: Int? = null,
    @ColumnInfo(name = "season_counts_json") val seasonCountsJson: String = "{}",
    val chapter: Int = 0,
    val volume: Int = 0,
    @ColumnInfo(name = "total_chapters") val totalChapters: Int? = null,
    @ColumnInfo(name = "watch_count") val watchCount: Int = 0,
    @ColumnInfo(name = "runtime_min") val runtimeMin: Int = 24,
    @ColumnInfo(name = "runtime_source") val runtimeSource: String = "estimated", // "provider", "estimated", "user"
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
    @ColumnInfo(name = "poster_kind") val posterKind: String = "generated", // "provider", "custom", "generated"
    @ColumnInfo(name = "accent_a") val accentA: String? = null,
    @ColumnInfo(name = "accent_b") val accentB: String? = null,
    @ColumnInfo(name = "next_airing_at") val nextAiringAt: Long? = null,
    @ColumnInfo(name = "next_airing_ep") val nextAiringEp: Int? = null,
    @ColumnInfo(name = "franchise_id") val franchiseId: String? = null,
    val pinned: Boolean = false,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "user_rating") val userRating: Float? = null, // Reserved empty in v1 (D-18)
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
    @ColumnInfo(name = "schema_ver") val schemaVer: Int = 1
) {
    val isMovie: Boolean
        get() = mediaType.equals("movie", ignoreCase = true)

    val watchedMinutes: Int
        get() = if (!isMovie) 0 else {
            val cap = runtimeMin.takeIf { it > 0 }
            when {
                episode > 0 -> if (cap != null) episode.coerceIn(0, cap) else episode
                status.equals("completed", ignoreCase = true) || watchCount >= 1 -> cap ?: 0
                else -> 0
            }
        }

    val primaryProgress: Int
        get() = when (mediaType.lowercase()) {
            "manga" -> chapter
            "movie" -> watchedMinutes
            else -> episode
        }

    val primaryTotal: Int?
        get() = when (mediaType.lowercase()) {
            "manga" -> totalChapters
            "movie" -> runtimeMin.takeIf { it > 0 }
            else -> totalEpisodes
        }
}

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

@Entity(tableName = "franchises")
data class FranchiseEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "banner_url") val bannerUrl: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long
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
    val category: String, // "sync", "network", "api_limit", "anomaly", "storage", "import", "source"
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
