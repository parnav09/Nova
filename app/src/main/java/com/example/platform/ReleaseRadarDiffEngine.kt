package com.example.platform

import com.example.data.local.RadarStateEntity
import com.example.data.local.VaultWorkView
import com.example.data.remote.UnifiedMediaDetails
import com.example.domain.SeasonMetadataCodec

enum class RadarUpdateKind {
    NEW_SEASON,
    NEW_SEQUEL,
    NEW_EPISODE,
    NOW_AIRING,
    RELEASE_DATE_UPDATED
}

data class RadarDiffEvent(
    val itemId: String,
    val title: String,
    val status: String,
    val kind: RadarUpdateKind,
    val headline: String,
    val body: String,
    val fingerprint: String,
    val newSeasonCount: Int,
    val newEpisodeCount: Int
)

/**
 * Legacy Release Radar diffing, batching, and per-status notification filter engine.
 * Currently unused by runtime workers (superseded by VaultVerificationWorker + TimelineRecheckScheduler).
 * Retained temporarily so NotificationHelper.postRadarEvents and legacy SeasonAndRadarUnitTest keep compiling.
 */
@Deprecated("Superseded by VaultVerificationWorker + TimelineRecheckScheduler; retained for NotificationHelper/legacy tests.")
object ReleaseRadarDiffEngine {
    const val MIN_RECHECK_INTERVAL_MS = 10L * 60L * 60_000L // 10h guard against wasted calls
    const val DEFAULT_BATCH_LIMIT = 40

    private val STATUS_PRIORITY = mapOf(
        "watching" to 0,
        "watchlist" to 1,
        "onhold" to 2,
        "completed" to 3,
        "dropped" to 4
    )

    fun prioritizeItemsForSync(
        items: List<VaultWorkView>,
        radarByItemId: Map<String, RadarStateEntity>,
        nowMs: Long,
        forceCheckAll: Boolean = false,
        maxBatch: Int = DEFAULT_BATCH_LIMIT
    ): List<VaultWorkView> {
        return items
            .filter { item ->
                val src = item.source.lowercase().trim()
                src in setOf("tmdb", "anilist") && item.providerId.isNotBlank() && item.deletedAt == null
            }
            .filter { item ->
                if (forceCheckAll) true else {
                    val lastChecked = radarByItemId[item.id]?.lastCheckedAt ?: item.providerSyncedAt ?: 0L
                    (nowMs - lastChecked) >= MIN_RECHECK_INTERVAL_MS
                }
            }
            .sortedWith(
                compareBy<VaultWorkView>(
                    { if (it.posterUrl.isNullOrBlank()) 0 else 1 },
                    { STATUS_PRIORITY[it.status.lowercase()] ?: 5 },
                    { radarByItemId[it.id]?.lastCheckedAt ?: it.providerSyncedAt ?: 0L }
                )
            )
            .take(maxBatch)
    }

    fun shouldNotify(
        masterEnabled: Boolean,
        statusPrefs: Map<String, Boolean>,
        itemStatus: String
    ): Boolean {
        if (!masterEnabled) return false
        val norm = itemStatus.lowercase()
        val defaultOn = norm != "dropped"
        return statusPrefs[norm] ?: defaultOn
    }

    fun computeDiff(
        item: VaultWorkView,
        previousRadar: RadarStateEntity?,
        details: UnifiedMediaDetails,
        lastNotifiedFingerprint: String? = null
    ): RadarDiffEvent? {
        val seasonBounds = SeasonMetadataCodec.resolveBounds(
            requestedSeason = item.season,
            storedTotalSeasons = details.totalSeasons ?: details.seasons.count { it.seasonNumber > 0 }.takeIf { it > 0 } ?: item.totalSeasons,
            storedSeasonCountsJson = if (details.seasons.isNotEmpty()) SeasonMetadataCodec.encode(details.seasons) else item.seasonCountsJson,
            storedTotalEpisodes = details.summary.totalEpisodes ?: item.totalEpisodes,
            storedAiringStatus = details.summary.airingStatus.takeIf { it != "unknown" } ?: item.airingStatus,
            remoteSeasons = details.seasons
        )

        val knownSeasons = previousRadar?.lastKnownSeasonCount?.takeIf { it > 0 }
            ?: item.totalSeasons?.takeIf { it > 0 }
            ?: SeasonMetadataCodec.decode(item.seasonCountsJson).size.takeIf { it > 0 }
            ?: 1

        val currentSeasons = seasonBounds.seasonCount
        val newEpCount = details.airedCount
            ?: details.summary.nextAiringEp?.takeIf { it > 1 }?.minus(1)
            ?: seasonBounds.wholeSeriesTotalEpisodes
            ?: details.summary.totalEpisodes
            ?: item.airedCount
            ?: item.totalEpisodes
            ?: 0
        val knownEpCount = previousRadar?.lastKnownEpisodeCount?.takeIf { it >= 0 }
            ?: item.airedCount
            ?: item.totalEpisodes
            ?: 0

        val sequelCount = details.relations.count { rel ->
            rel.relationType.equals("SEQUEL", ignoreCase = true) &&
                rel.summary.mediaType in setOf("anime", "series", "movie")
        }

        // First baseline scan never spams existing library items
        if (previousRadar == null && item.providerSyncedAt == null) {
            return null
        }

        val candidate: RadarDiffEvent? = when {
            currentSeasons > knownSeasons && !item.isMovie -> {
                val fp = "${item.id}:season:$currentSeasons"
                RadarDiffEvent(
                    itemId = item.id,
                    title = item.title,
                    status = item.status,
                    kind = RadarUpdateKind.NEW_SEASON,
                    headline = "Season $currentSeasons unlocked for ${item.title}",
                    body = if (seasonBounds.seasonMap[currentSeasons]?.isUpcoming == true) {
                        "Season $currentSeasons is now listed as upcoming and ready on your tracker."
                    } else {
                        "Season $currentSeasons is available — tap to update your progress."
                    },
                    fingerprint = fp,
                    newSeasonCount = currentSeasons,
                    newEpisodeCount = newEpCount
                )
            }
            item.airingStatus.equals("upcoming", ignoreCase = true) &&
                details.summary.airingStatus.lowercase() in setOf("airing", "finished") -> {
                val fp = "${item.id}:airing:${details.summary.airingStatus.lowercase()}"
                RadarDiffEvent(
                    itemId = item.id,
                    title = item.title,
                    status = item.status,
                    kind = RadarUpdateKind.NOW_AIRING,
                    headline = "${item.title} has started airing",
                    body = "Episode tracking is now unlocked.",
                    fingerprint = fp,
                    newSeasonCount = currentSeasons,
                    newEpisodeCount = newEpCount
                )
            }
            details.summary.isOngoing && newEpCount > knownEpCount && newEpCount > 0 -> {
                val fp = "${item.id}:ep:$newEpCount"
                RadarDiffEvent(
                    itemId = item.id,
                    title = item.title,
                    status = item.status,
                    kind = RadarUpdateKind.NEW_EPISODE,
                    headline = "New episode of ${item.title}",
                    body = "Episode $newEpCount is out now.",
                    fingerprint = fp,
                    newSeasonCount = currentSeasons,
                    newEpisodeCount = newEpCount
                )
            }
            item.status.equals("completed", ignoreCase = true) &&
                sequelCount > 0 &&
                details.relations.any {
                    it.relationType.equals("SEQUEL", ignoreCase = true) &&
                        it.summary.airingStatus.equals("upcoming", ignoreCase = true)
                } &&
                lastNotifiedFingerprint != "${item.id}:sequel:$sequelCount" -> {
                val fp = "${item.id}:sequel:$sequelCount"
                RadarDiffEvent(
                    itemId = item.id,
                    title = item.title,
                    status = item.status,
                    kind = RadarUpdateKind.NEW_SEQUEL,
                    headline = "Sequel announced for ${item.title}",
                    body = "A new sequel entry was found for this franchise.",
                    fingerprint = fp,
                    newSeasonCount = currentSeasons,
                    newEpisodeCount = newEpCount
                )
            }
            item.nextAiringAt == null && details.summary.nextAiringAtUtcMs != null -> {
                val fp = "${item.id}:nextair:${details.summary.nextAiringAtUtcMs}"
                RadarDiffEvent(
                    itemId = item.id,
                    title = item.title,
                    status = item.status,
                    kind = RadarUpdateKind.RELEASE_DATE_UPDATED,
                    headline = "Countdown live for ${item.title}",
                    body = "Next release date is now scheduled.",
                    fingerprint = fp,
                    newSeasonCount = currentSeasons,
                    newEpisodeCount = newEpCount
                )
            }
            else -> null
        }

        return if (candidate != null && candidate.fingerprint != lastNotifiedFingerprint) {
            candidate
        } else null
    }
}
