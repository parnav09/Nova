package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.security.MessageDigest

/**
 * Canonical media asset kinds persisted inside [MediaAssetRefEntity] and V4 backup `mediaRefMap`.
 */
object MediaAssetKind {
    const val EP_STILL = "ep_still"
    const val BACKDROP = "backdrop"
    const val POSTER = "poster"
    const val VOLUME_COVER = "volume_cover"
    const val CAST_PROFILE = "cast_profile"
}

/**
 * States for the prioritized, rate-limit-safe artwork rehydration queue.
 */
object MediaRehydrationState {
    const val QUEUED = "QUEUED"
    const val PAUSED_OFFLINE = "PAUSED_OFFLINE"
    const val PAUSED_RATE_LIMIT = "PAUSED_RATE_LIMIT"
    const val FAILED_404 = "FAILED_404"
    const val DONE = "DONE"
}

/**
 * Deterministic ID and non-null sentinel builder preventing SQLite NULL-duplication
 * in `media_asset_refs`'s unique composite index.
 */
object MediaAssetRefKey {
    const val NO_SEASON: Int = -1
    const val NO_EPISODE: Int = -1
    const val NO_ENTITY: String = ""

    fun normalizeProvider(raw: String?): String = when (raw?.trim()?.lowercase()) {
        "tmdb" -> "tmdb"
        "tvmaze" -> "tvmaze"
        "mangadex" -> "mangadex"
        else -> "anilist"
    }

    fun normalizeEntityId(raw: String?): String =
        raw?.trim().orEmpty()

    fun buildRefId(
        provider: String,
        kind: String,
        providerWorkId: String,
        seasonNumber: Int = NO_SEASON,
        episodeNumber: Int = NO_EPISODE,
        entityId: String = NO_ENTITY
    ): String {
        val normProvider = normalizeProvider(provider)
        val normKind = kind.trim().lowercase()
        val normWork = providerWorkId.trim()
        val normSeason = if (seasonNumber >= 0) seasonNumber else NO_SEASON
        val normEp = if (episodeNumber >= 0) episodeNumber else NO_EPISODE
        val normEntity = normalizeEntityId(entityId)
        val raw = "$normProvider|$normKind|$normWork|$normSeason|$normEp|$normEntity"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = buildString(16) {
            for (i in 0 until 8) {
                val b = digest[i].toInt() and 0xFF
                append("0123456789abcdef"[b ushr 4])
                append("0123456789abcdef"[b and 0x0F])
            }
        }
        return "mr_$hex"
    }
}

/**
 * Additive Room v7 table: 1 Episode / Chapter / Movie Act = 1 dedicated personal recap page.
 * Keyed strictly by `(work_id, unit_id, page_unit_number, storage_key)` so seasons,
 * split-cours, specials, movies, manga, and the 4 AI text streams (`en`, `hing`, `en_sf`, `hing_sf`)
 * never collide.
 */
@Entity(
    tableName = "episode_recap_pages",
    primaryKeys = ["work_id", "unit_id", "page_unit_number", "storage_key"],
    indices = [
        Index(value = ["work_id", "unit_id", "storage_key", "page_unit_number"]),
        Index(value = ["unit_id", "storage_key"])
    ]
)
data class EpisodeRecapPageEntity(
    @ColumnInfo(name = "work_id") val workId: String,
    @ColumnInfo(name = "unit_id") val unitId: String,
    @ColumnInfo(name = "page_unit_number") val pageUnitNumber: Int,
    @ColumnInfo(name = "storage_key") val storageKey: String,
    @ColumnInfo(name = "display_label") val displayLabel: String,
    @ColumnInfo(name = "hook_title") val hookTitle: String,
    @ColumnInfo(name = "prev_bridge") val prevBridge: String = "",
    @ColumnInfo(name = "pulse_lines_json") val pulseLinesJson: String = "[]",
    @ColumnInfo(name = "beats_json") val beatsJson: String = "[]",
    @ColumnInfo(name = "entities_json") val entitiesJson: String = "[]",
    @ColumnInfo(name = "next_up_hook") val nextUpHook: String = "",
    @ColumnInfo(name = "media_ref_id") val mediaRefId: String? = null,
    @ColumnInfo(name = "is_major_twist", defaultValue = "0") val isMajorTwist: Boolean = false,
    @ColumnInfo(name = "generation_id", defaultValue = "1") val generationId: Long = 1L,
    @ColumnInfo(name = "recap_format_version", defaultValue = "3") val recapFormatVersion: Int = 3,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = 0L
)

/**
 * Additive Room v7 table: stream-shared personal memory per episode/chapter/movie unit.
 * Strictly independent of `storage_key` (`en`, `hing`, `en_sf`, `hing_sf`) and separate from
 * global Manual notes (`notes.page_index >= 0`).
 *
 * For `1/1` movies, `page_unit_number = 0` holds the unit-level movie memory (rating, mood, note),
 * while optional `1..4` holds per-Act reflections.
 */
@Entity(
    tableName = "episode_memories",
    primaryKeys = ["work_id", "unit_id", "page_unit_number"],
    indices = [
        Index(value = ["work_id", "unit_id"])
    ]
)
data class EpisodeMemoryEntity(
    @ColumnInfo(name = "work_id") val workId: String,
    @ColumnInfo(name = "unit_id") val unitId: String,
    @ColumnInfo(name = "page_unit_number") val pageUnitNumber: Int,
    @ColumnInfo(name = "rating_10") val rating10: Int? = null,
    @ColumnInfo(name = "reaction_tag") val reactionTag: String? = null,
    @ColumnInfo(name = "note_text") val noteText: String = "",
    @ColumnInfo(name = "updated_at") val updatedAt: Long = 0L
)

/**
 * Additive Room v7 table: deduplicated, zero-binary metadata reference for artwork shared across
 * all 4 AI streams, recurring cast portraits, and V4 backups (`mediaRefMap`).
 *
 * Uses non-null sentinels (`season_number = -1`, `episode_number = -1`, `entity_id = ""`) inside
 * the UNIQUE composite index because SQLite treats NULLs as distinct.
 */
@Entity(
    tableName = "media_asset_refs",
    indices = [
        Index(
            value = ["provider", "kind", "provider_work_id", "season_number", "episode_number", "entity_id"],
            unique = true
        ),
        Index(value = ["provider", "provider_work_id"])
    ]
)
data class MediaAssetRefEntity(
    @PrimaryKey @ColumnInfo(name = "ref_id") val refId: String,
    val provider: String, // "tmdb" | "anilist"
    val kind: String,     // ep_still | backdrop | poster | volume_cover | cast_profile
    @ColumnInfo(name = "provider_work_id") val providerWorkId: String,
    @ColumnInfo(name = "season_number", defaultValue = "-1") val seasonNumber: Int = MediaAssetRefKey.NO_SEASON,
    @ColumnInfo(name = "episode_number", defaultValue = "-1") val episodeNumber: Int = MediaAssetRefKey.NO_EPISODE,
    @ColumnInfo(name = "entity_id", defaultValue = "") val entityId: String = MediaAssetRefKey.NO_ENTITY,
    @ColumnInfo(name = "remote_path") val remotePath: String? = null,
    @ColumnInfo(name = "aspect_hint") val aspectHint: String? = null,
    @ColumnInfo(name = "preferred_quality_hint") val preferredQualityHint: String? = null,
    @ColumnInfo(name = "checksum_or_updated_at") val checksumOrUpdatedAt: Long = 0L,
    @ColumnInfo(name = "local_resolved_url") val localResolvedUrl: String? = null,
    @ColumnInfo(name = "last_verified_at") val lastVerifiedAt: Long = 0L
)

/**
 * Additive Room v7 table: prioritized, resumable background artwork rehydration queue.
 * Pauses aggregate into ONE single grouped System Health Inbox card (never spamming 50+ cards).
 */
@Entity(
    tableName = "media_rehydration_queue",
    indices = [
        Index(value = ["state", "priority", "next_run_at_ms"]),
        Index(value = ["work_id"])
    ]
)
data class MediaRehydrationJobEntity(
    @PrimaryKey @ColumnInfo(name = "ref_id") val refId: String,
    @ColumnInfo(name = "work_id") val workId: String,
    @ColumnInfo(name = "unit_id") val unitId: String = "",
    val priority: Int = 10,
    val state: String = MediaRehydrationState.QUEUED,
    @ColumnInfo(name = "attempt_count", defaultValue = "0") val attemptCount: Int = 0,
    @ColumnInfo(name = "next_run_at_ms", defaultValue = "0") val nextRunAtMs: Long = 0L,
    @ColumnInfo(name = "last_error") val lastError: String? = null,
    @ColumnInfo(name = "updated_at_ms", defaultValue = "0") val updatedAtMs: Long = 0L
)
