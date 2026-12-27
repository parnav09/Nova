package com.example.domain

import com.example.data.remote.UnifiedSeasonInfo
import org.json.JSONObject

/**
 * Compact per-season snapshot serialized inside `MediaItemEntity.seasonCountsJson`.
 * Backward-compatible with simple `{"1":6,"2":6}` integer maps.
 */
data class SeasonEntrySnapshot(
    val seasonNumber: Int,
    val episodeCount: Int? = null,
    val isUpcoming: Boolean = false,
    val airingStatus: String = "unknown",
    val year: String = "",
    val title: String = "",
    val posterUrl: String? = null
)

/**
 * Authoritative season & episode bounds for Edit modals, Details views, and Timelines.
 * Guarantees multi-season series (e.g., Loki S1=6, S2=6, total=12) strictly cap the Episode
 * wheel to the selected season while still surfacing whole-series context.
 */
data class SeasonTrackingBounds(
    val seasonCount: Int,
    val selectedSeason: Int,
    val selectedSeasonEpisodes: Int?,
    val selectedSeasonIsUpcoming: Boolean,
    val selectedSeasonAiringStatus: String,
    val selectedSeasonTitle: String,
    val selectedSeasonPosterUrl: String?,
    val selectedSeasonYear: String,
    val wholeSeriesTotalEpisodes: Int?,
    val seasonMap: Map<Int, SeasonEntrySnapshot>
) {
    val hasMultipleSeasons: Boolean get() = seasonCount > 1

    val totalContextLabel: String?
        get() = when {
            seasonCount > 1 && wholeSeriesTotalEpisodes != null && wholeSeriesTotalEpisodes > 0 ->
                "$seasonCount seasons · $wholeSeriesTotalEpisodes ep total"
            seasonCount > 1 -> "$seasonCount seasons"
            else -> null
        }

    val seasonAvailabilityLabel: String
        get() = if (seasonCount <= 1) {
            "Only 1 season available"
        } else {
            "$seasonCount seasons available"
        }
}

object SeasonMetadataCodec {

    fun encode(seasons: List<UnifiedSeasonInfo>): String {
        val regular = seasons
            .filter { it.seasonNumber > 0 }
            .sortedBy { it.seasonNumber }
        if (regular.isEmpty()) return "{}"
        val root = JSONObject()
        for (s in regular) {
            val existing = root.optJSONObject(s.seasonNumber.toString())
            val obj = JSONObject()
            val mergedEp = when {
                existing != null && s.episodeCount != null -> (existing.optInt("ep", 0) + s.episodeCount).takeIf { it > 0 }
                else -> s.episodeCount?.takeIf { it > 0 }
            }
            if (mergedEp != null) obj.put("ep", mergedEp)
            obj.put("up", s.isUpcoming)
            obj.put("st", s.airingStatus.ifBlank { if (s.isUpcoming) "upcoming" else "finished" })
            if (s.year.isNotBlank()) obj.put("y", s.year)
            if (s.title.isNotBlank()) obj.put("t", s.title)
            if (!s.posterUrl.isNullOrBlank()) obj.put("p", s.posterUrl)
            root.put(s.seasonNumber.toString(), obj)
        }
        return root.toString()
    }

    fun decode(rawJson: String?): Map<Int, SeasonEntrySnapshot> {
        if (rawJson.isNullOrBlank() || rawJson == "{}") return emptyMap()
        return runCatching {
            val root = JSONObject(rawJson)
            val result = sortedMapOf<Int, SeasonEntrySnapshot>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val sNum = k.toIntOrNull()?.takeIf { it > 0 } ?: continue
                val obj = root.optJSONObject(k)
                if (obj != null) {
                    val ep = obj.optInt("ep", 0).takeIf { it > 0 }
                    val up = obj.optBoolean("up", false)
                    val st = obj.optString("st", if (up) "upcoming" else "finished")
                    val y = obj.optString("y", "")
                    val t = obj.optString("t", "Season $sNum")
                    val p = obj.optString("p", "").takeIf { it.isNotBlank() && it != "null" }
                    result[sNum] = SeasonEntrySnapshot(
                        seasonNumber = sNum,
                        episodeCount = ep,
                        isUpcoming = up,
                        airingStatus = st,
                        year = y,
                        title = t,
                        posterUrl = p
                    )
                } else {
                    val ep = root.optInt(k, 0).takeIf { it > 0 }
                    result[sNum] = SeasonEntrySnapshot(
                        seasonNumber = sNum,
                        episodeCount = ep,
                        isUpcoming = false,
                        airingStatus = "finished",
                        title = "Season $sNum"
                    )
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun fromRemoteSeasons(seasons: List<UnifiedSeasonInfo>): Map<Int, SeasonEntrySnapshot> {
        val regular = seasons.filter { it.seasonNumber > 0 }.sortedBy { it.seasonNumber }
        if (regular.isEmpty()) return emptyMap()
        val result = sortedMapOf<Int, SeasonEntrySnapshot>()
        for (s in regular) {
            val prev = result[s.seasonNumber]
            val mergedEp = when {
                prev != null && s.episodeCount != null -> (prev.episodeCount ?: 0) + s.episodeCount
                else -> s.episodeCount ?: prev?.episodeCount
            }?.takeIf { it > 0 }
            result[s.seasonNumber] = SeasonEntrySnapshot(
                seasonNumber = s.seasonNumber,
                episodeCount = mergedEp,
                isUpcoming = if (prev != null) prev.isUpcoming && s.isUpcoming else s.isUpcoming,
                airingStatus = prev?.airingStatus?.takeIf { it != "upcoming" } ?: s.airingStatus,
                year = prev?.year?.ifBlank { s.year } ?: s.year,
                title = prev?.title?.ifBlank { s.title } ?: s.title,
                posterUrl = prev?.posterUrl ?: s.posterUrl
            )
        }
        return result
    }

    fun resolveBounds(
        requestedSeason: Int,
        storedTotalSeasons: Int?,
        storedSeasonCountsJson: String?,
        storedTotalEpisodes: Int?,
        storedAiringStatus: String,
        storedPosterUrl: String? = null,
        storedYear: String = "",
        remoteSeasons: List<UnifiedSeasonInfo> = emptyList()
    ): SeasonTrackingBounds {
        val remoteMap = fromRemoteSeasons(remoteSeasons)
        val storedMap = decode(storedSeasonCountsJson)
        val seasonMap = if (remoteMap.isNotEmpty()) remoteMap else storedMap

        val maxKeySeason = seasonMap.keys.maxOrNull() ?: 0
        val effectiveSeasonCount = maxOf(
            1,
            maxKeySeason,
            storedTotalSeasons ?: 0,
            if (seasonMap.isNotEmpty()) seasonMap.size else 0
        )
        val clampedSeason = requestedSeason.coerceIn(1, effectiveSeasonCount)
        val snapshot = seasonMap[clampedSeason]

        val sumOfKnownSeasons = seasonMap.values
            .mapNotNull { it.episodeCount }
            .takeIf { it.isNotEmpty() }
            ?.sum()

        // Multi-season rule: NEVER leak whole-series total into a single season's cap!
        val selectedEp: Int? = when {
            snapshot?.episodeCount != null && snapshot.episodeCount > 0 -> snapshot.episodeCount
            snapshot?.isUpcoming == true -> null
            effectiveSeasonCount == 1 -> storedTotalEpisodes?.takeIf { it > 0 }
            storedTotalEpisodes != null && sumOfKnownSeasons != null && storedTotalEpisodes == sumOfKnownSeasons -> null
            storedTotalEpisodes != null && storedTotalEpisodes > 0 && seasonMap.isEmpty() -> {
                // Unknown per-season breakdown on a multi-season show: don't blindly claim all episodes belong to S1
                null
            }
            else -> storedTotalEpisodes?.takeIf { it > 0 }
        }

        val wholeTotal: Int? = when {
            sumOfKnownSeasons != null && sumOfKnownSeasons > 0 -> sumOfKnownSeasons
            storedTotalEpisodes != null && storedTotalEpisodes > 0 -> storedTotalEpisodes
            else -> null
        }

        val isUpcoming = snapshot?.isUpcoming ?: (effectiveSeasonCount == 1 && storedAiringStatus.equals("upcoming", ignoreCase = true))
        val airingStatus = snapshot?.airingStatus?.takeIf { it != "unknown" }
            ?: if (isUpcoming) "upcoming" else storedAiringStatus

        return SeasonTrackingBounds(
            seasonCount = effectiveSeasonCount,
            selectedSeason = clampedSeason,
            selectedSeasonEpisodes = selectedEp,
            selectedSeasonIsUpcoming = isUpcoming,
            selectedSeasonAiringStatus = airingStatus,
            selectedSeasonTitle = snapshot?.title?.ifBlank { "Season $clampedSeason" } ?: "Season $clampedSeason",
            selectedSeasonPosterUrl = snapshot?.posterUrl ?: storedPosterUrl,
            selectedSeasonYear = snapshot?.year?.ifBlank { storedYear } ?: storedYear,
            wholeSeriesTotalEpisodes = wholeTotal,
            seasonMap = seasonMap
        )
    }

    /**
     * Reactive status transition when the user adjusts progress inside the Edit / + modal:
     * - Plan ("watchlist") -> Watch ("watching") when progress moves from 0 to >= 1.
     * - Watch ("watching") -> Plan ("watchlist") when progress moves back down to 0.
     * - Intentional overrides ("onhold", "dropped", and "completed" when respectExplicitCompleted is true)
     *   are never silently clobbered.
     * - When respectExplicitCompleted is false (legacy default), lowering Episode/Chapter below total
     *   while "completed" reverts to "watching" (or "watchlist" at 0).
     */
    fun statusAfterManualProgressChange(
        currentStatus: String,
        previousProgress: Int,
        newProgress: Int,
        seasonOrEntryTotal: Int?,
        isMovie: Boolean,
        isUnreleased: Boolean,
        respectExplicitCompleted: Boolean = false
    ): String {
        if (isUnreleased) return "watchlist"
        if (isMovie) return currentStatus
        val normalized = currentStatus.lowercase()
        return when (normalized) {
            "onhold", "dropped" -> currentStatus
            "watchlist" -> if (previousProgress <= 0 && newProgress >= 1) "watching" else currentStatus
            "watching" -> if (previousProgress >= 1 && newProgress <= 0) "watchlist" else currentStatus
            "completed" -> {
                if (respectExplicitCompleted) return currentStatus
                val droppedBelowTotal = seasonOrEntryTotal != null && seasonOrEntryTotal > 0 && newProgress < seasonOrEntryTotal
                val droppedFromPrevious = newProgress < previousProgress
                when {
                    newProgress <= 0 -> "watchlist"
                    droppedBelowTotal || droppedFromPrevious -> "watching"
                    else -> currentStatus
                }
            }
            else -> currentStatus
        }
    }
}
