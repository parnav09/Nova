package com.example.data.local

import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.NovaTextUtils
import com.example.domain.SeasonMetadataCodec
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure read-only 3-Layer UI/domain projection combining a [VaultWorkEntity],
 * its child [SeasonUnitEntity] rows, and optional [FranchiseGroupEntity].
 *
 * NOT a Room @Entity — there is zero duplicate storage and zero dual-write state.
 */
data class VaultWorkView(
    val work: VaultWorkEntity,
    val units: List<SeasonUnitEntity> = emptyList(),
    val franchiseGroup: FranchiseGroupEntity? = null
) {
    val activeUnit: SeasonUnitEntity?
        get() = units.firstOrNull {
            it.seasonNumber == work.activeSeasonNumber && it.partNumber == work.activePartNumber
        } ?: units.firstOrNull { it.isActive }
            ?: units.sortedWith(compareBy({ it.sortOrder }, { it.seasonNumber }, { it.partNumber })).lastOrNull()

    val workId: String get() = work.workId
    val id: String get() = work.workId
    val source: String get() = work.primarySource
    val providerId: String
        get() = if (work.primarySource.equals("custom", ignoreCase = true) && work.primaryProviderId.startsWith("custom:")) {
            ""
        } else {
            work.primaryProviderId
        }
    val mediaType: String get() = work.mediaType
    val title: String get() = work.title
    val titleNorm: String get() = work.titleNorm
    val altTitlesJson: String get() = work.altTitlesJson
    val status: String get() = work.status
    val holdReason: String get() = work.holdReason
    val isOngoing: Boolean get() = activeUnit?.isOngoing ?: work.isOngoing
    val trackingMode: String get() = work.trackingMode
    val season: Int get() = activeUnit?.seasonNumber ?: work.activeSeasonNumber
    val partNumber: Int get() = activeUnit?.partNumber ?: work.activePartNumber
    val unitType: String get() = activeUnit?.unitType ?: SeasonUnitType.fromLegacy(work.mediaType, work.subtype, work.activePartNumber)
    val episodeOffset: Int get() = activeUnit?.episodeOffset ?: 0
    val episode: Int
        get() = when {
            isMovie -> activeUnit?.watchedCount ?: work.rolledProgress
            mediaType.equals("manga", ignoreCase = true) -> 0
            else -> activeUnit?.watchedCount ?: work.rolledProgress
        }
    val totalEpisodes: Int?
        get() = when {
            mediaType.equals("manga", ignoreCase = true) -> null
            else -> activeUnit?.totalEpisodes ?: work.rolledTotal
        }
    val airedCount: Int?
        get() = activeUnit?.airedCount ?: work.rolledAiredCount
    val totalSeasons: Int?
        get() {
            val unitSeasons = units.map { it.seasonNumber }.filter { it > 0 }.toSet().size
            return maxOf(work.totalSeasons ?: 0, unitSeasons).takeIf { it > 0 }
        }
    val seasonCountsJson: String get() = work.seasonCountsJson
    val chapter: Int
        get() = if (mediaType.equals("manga", ignoreCase = true)) {
            activeUnit?.watchedCount ?: work.rolledProgress
        } else 0
    val volume: Int
        get() = if (mediaType.equals("manga", ignoreCase = true)) {
            activeUnit?.volumesRead ?: 0
        } else 0
    val totalChapters: Int?
        get() = if (mediaType.equals("manga", ignoreCase = true)) {
            activeUnit?.totalEpisodes ?: work.rolledTotal
        } else null
    val totalVolumes: Int?
        get() = if (mediaType.equals("manga", ignoreCase = true)) {
            activeUnit?.totalVolumes
        } else null
    val watchCount: Int get() = activeUnit?.watchCount ?: work.watchCount
    val runtimeMin: Int get() = work.runtimeMin
    val runtimeSource: String get() = work.runtimeSource
    val runtimeUserOverride: Int? get() = work.runtimeUserOverride
    val subtype: String get() = work.subtype
    val originCountry: String get() = work.originCountry
    val network: String get() = work.network
    val genresJson: String get() = work.genresJson
    val studio: String get() = work.studio
    val releaseDate: String get() = activeUnit?.releaseDate?.ifBlank { work.releaseDate } ?: work.releaseDate
    val airingStatus: String get() = activeUnit?.airingStatus?.takeIf { it != "unknown" } ?: work.airingStatus
    val hook: String get() = work.hook
    val synopsis: String get() = work.synopsis
    val publicRating: Float? get() = work.publicRating
    val posterUrl: String? get() = work.posterUrl
    val backdropUrl: String? get() = work.backdropUrl
    val posterKind: String get() = work.posterKind
    val accentA: String? get() = work.accentA
    val accentB: String? get() = work.accentB
    val nextAiringAt: Long? get() = activeUnit?.nextAiringAt ?: work.nextAiringAt
    val nextAiringEp: Int? get() = activeUnit?.nextAiringEp ?: work.nextAiringEp
    val franchiseId: String? get() = work.franchiseGroupId
    val tmdbCollectionId: String? get() = work.tmdbCollectionId
    val pinned: Boolean get() = work.pinned
    val sortOrder: Int get() = work.sortOrder
    val userRating: Float? get() = work.userRating
    val notesPageLimit: Int get() = work.notesPageLimit
    val createdAt: Long get() = work.createdAt
    val updatedAt: Long get() = work.updatedAt
    val lastProgressAt: Long get() = work.lastProgressAt
    val deletedAt: Long? get() = work.deletedAt
    val trashExpiresAt: Long? get() = work.trashExpiresAt
    val providerSyncedAt: Long? get() = work.providerSyncedAt
    val providerMissing: Boolean get() = work.providerMissing
    val lastMetadataCheckAt: Long get() = work.lastMetadataCheckAt
    val isMetadataVerifiedFinal: Boolean get() = work.isMetadataVerifiedFinal
    val metadataLock: Boolean get() = work.metadataLock
    val schemaVer: Int get() = work.schemaVer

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

    /** Compact clutter-free card progress readout (e.g. "S02 · Ep 05 / 12", "Ch 142 / 210"). */
    val compactProgressBadge: String
        get() = when {
            isMovie -> "${watchedMinutes}m / ${runtimeMin}m"
            mediaType.equals("manga", ignoreCase = true) -> {
                val tot = totalChapters?.takeIf { it > 0 }?.toString() ?: "?"
                "Ch ${chapter.toString().padStart(2, '0')} / $tot"
            }
            else -> {
                val sPrefix = if (partNumber >= 2) {
                    "S${season.toString().padStart(2, '0')} P$partNumber"
                } else {
                    "S${season.toString().padStart(2, '0')}"
                }
                val dispEp = episode + episodeOffset
                val tot = totalEpisodes?.takeIf { it > 0 }?.let { (it + episodeOffset).toString() } ?: "?"
                "$sPrefix · Ep ${dispEp.toString().padStart(2, '0')} / $tot"
            }
        }

    /** Returns updated (work, activeUnit) pair without mutating Room directly — used solely as input to repository transactions. */
    fun withFields(
        title: String = this.title,
        titleNorm: String = this.titleNorm,
        altTitlesJson: String = this.altTitlesJson,
        status: String = this.status,
        holdReason: String = this.holdReason,
        isOngoing: Boolean = this.isOngoing,
        trackingMode: String = this.trackingMode,
        season: Int = this.season,
        partNumber: Int = this.partNumber,
        episode: Int = this.episode,
        totalEpisodes: Int? = this.totalEpisodes,
        airedCount: Int? = this.airedCount,
        totalSeasons: Int? = this.totalSeasons,
        seasonCountsJson: String = this.seasonCountsJson,
        chapter: Int = this.chapter,
        volume: Int = this.volume,
        totalChapters: Int? = this.totalChapters,
        totalVolumes: Int? = this.totalVolumes,
        watchCount: Int = this.watchCount,
        runtimeMin: Int = this.runtimeMin,
        runtimeSource: String = this.runtimeSource,
        runtimeUserOverride: Int? = this.runtimeUserOverride,
        mediaType: String = this.mediaType,
        subtype: String = this.subtype,
        originCountry: String = this.originCountry,
        network: String = this.network,
        genresJson: String = this.genresJson,
        studio: String = this.studio,
        releaseDate: String = this.releaseDate,
        airingStatus: String = this.airingStatus,
        hook: String = this.hook,
        synopsis: String = this.synopsis,
        publicRating: Float? = this.publicRating,
        posterUrl: String? = this.posterUrl,
        backdropUrl: String? = this.backdropUrl,
        posterKind: String = this.posterKind,
        accentA: String? = this.accentA,
        accentB: String? = this.accentB,
        nextAiringAt: Long? = this.nextAiringAt,
        nextAiringEp: Int? = this.nextAiringEp,
        franchiseId: String? = this.franchiseId,
        tmdbCollectionId: String? = this.tmdbCollectionId,
        pinned: Boolean = this.pinned,
        sortOrder: Int = this.sortOrder,
        userRating: Float? = this.userRating,
        notesPageLimit: Int = this.notesPageLimit,
        updatedAt: Long = this.updatedAt,
        lastProgressAt: Long = this.lastProgressAt,
        deletedAt: Long? = this.deletedAt,
        trashExpiresAt: Long? = this.trashExpiresAt,
        providerSyncedAt: Long? = this.providerSyncedAt,
        providerMissing: Boolean = this.providerMissing,
        lastMetadataCheckAt: Long = this.lastMetadataCheckAt,
        isMetadataVerifiedFinal: Boolean = this.isMetadataVerifiedFinal,
        metadataLock: Boolean = this.metadataLock,
        source: String = this.source,
        providerId: String = this.providerId,
        unitType: String = this.unitType,
        episodeOffset: Int = this.episodeOffset
    ): VaultWorkView {
        val normSrc = source.trim().lowercase()
        val storedProviderId = canonicalStoredProviderId(work.workId, normSrc, providerId)
        val isManga = mediaType.equals("manga", ignoreCase = true)
        val isMov = mediaType.equals("movie", ignoreCase = true)
        val nextWatched = when {
            isManga -> chapter.coerceAtLeast(0)
            isMov -> episode.coerceAtLeast(0)
            else -> episode.coerceAtLeast(0)
        }
        val nextTotal = if (isManga) totalChapters else if (isMov) 1 else totalEpisodes
        val safeAired = VaultRollupEngine.guardAiredCount(airedCount, nextTotal, isOngoing, airingStatus)

        val currentUnit = activeUnit ?: SeasonUnitEntity(
            unitId = VaultRollupEngine.unitIdFor(work.workId, storedProviderId, season, partNumber),
            parentWorkId = work.workId,
            providerId = storedProviderId,
            unitType = SeasonUnitType.fromLegacy(mediaType, subtype, partNumber),
            seasonNumber = season,
            partNumber = partNumber,
            title = if (isMov || isManga) title else "Season $season",
            updatedAt = updatedAt
        )

        val updatedUnit = currentUnit.copy(
            providerId = if (currentUnit.seasonNumber == season && currentUnit.partNumber == partNumber) currentUnit.providerId else storedProviderId,
            unitType = unitType,
            seasonNumber = season,
            partNumber = partNumber,
            episodeOffset = episodeOffset,
            watchedCount = nextWatched,
            totalEpisodes = nextTotal,
            airedCount = safeAired,
            volumesRead = if (isManga) volume.takeIf { it >= 0 } else null,
            totalVolumes = if (isManga) totalVolumes else null,
            runtimeMin = runtimeMin,
            airingStatus = airingStatus,
            isOngoing = isOngoing,
            nextAiringAt = nextAiringAt,
            nextAiringEp = nextAiringEp,
            releaseDate = releaseDate,
            unitStatus = status,
            watchCount = watchCount,
            isActive = true,
            updatedAt = updatedAt
        )

        val nextUnits = if (units.any { it.unitId == updatedUnit.unitId }) {
            units.map { if (it.unitId == updatedUnit.unitId) updatedUnit.copy(isActive = true) else it.copy(isActive = false) }
        } else {
            units.map { it.copy(isActive = false) } + updatedUnit
        }

        val updatedWork = work.copy(
            primarySource = normSrc,
            primaryProviderId = storedProviderId,
            mediaType = mediaType,
            title = title,
            titleNorm = titleNorm,
            altTitlesJson = altTitlesJson,
            status = status,
            holdReason = holdReason,
            isOngoing = isOngoing,
            trackingMode = trackingMode,
            activeSeasonNumber = season,
            activePartNumber = partNumber,
            rolledProgress = nextWatched,
            rolledTotal = if (isMov) runtimeMin.takeIf { it > 0 } else nextTotal,
            rolledAiredCount = safeAired,
            totalSeasons = totalSeasons,
            seasonCountsJson = seasonCountsJson,
            watchCount = watchCount,
            runtimeMin = runtimeMin,
            runtimeSource = runtimeSource,
            runtimeUserOverride = runtimeUserOverride,
            subtype = subtype,
            originCountry = originCountry,
            network = network,
            genresJson = genresJson,
            studio = studio,
            releaseDate = releaseDate,
            airingStatus = airingStatus,
            hook = hook,
            synopsis = synopsis,
            publicRating = publicRating,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            posterKind = posterKind,
            accentA = accentA,
            accentB = accentB,
            nextAiringAt = nextAiringAt,
            nextAiringEp = nextAiringEp,
            franchiseGroupId = franchiseId,
            tmdbCollectionId = tmdbCollectionId,
            pinned = pinned,
            sortOrder = sortOrder,
            userRating = userRating,
            notesPageLimit = notesPageLimit,
            updatedAt = updatedAt,
            lastProgressAt = lastProgressAt,
            deletedAt = deletedAt,
            trashExpiresAt = trashExpiresAt,
            providerSyncedAt = providerSyncedAt,
            providerMissing = providerMissing,
            lastMetadataCheckAt = lastMetadataCheckAt,
            isMetadataVerifiedFinal = isMetadataVerifiedFinal,
            metadataLock = metadataLock
        )

        return VaultWorkView(
            work = updatedWork,
            units = nextUnits,
            franchiseGroup = franchiseGroup
        )
    }

    companion object {
        fun canonicalStoredProviderId(workId: String, source: String, providerId: String): String {
            val clean = providerId.trim()
            if (clean.isNotEmpty()) return clean
            return if (source.equals("custom", ignoreCase = true)) "custom:$workId" else "local:$workId"
        }

        /** Constructs a fresh new 3-Layer [VaultWorkView] (1 Master Work + 1 initial SeasonUnit). */
        fun create(
            id: String,
            source: String,
            providerId: String = "",
            mediaType: String,
            title: String,
            titleNorm: String = NovaTextUtils.normalizeTitle(title),
            altTitlesJson: String = "[]",
            status: String = "watchlist",
            holdReason: String = "",
            isOngoing: Boolean = false,
            trackingMode: String = "absolute",
            season: Int = 1,
            partNumber: Int = 0,
            episode: Int = 0,
            totalEpisodes: Int? = null,
            airedCount: Int? = null,
            totalSeasons: Int? = null,
            seasonCountsJson: String = "{}",
            chapter: Int = 0,
            volume: Int = 0,
            totalChapters: Int? = null,
            totalVolumes: Int? = null,
            watchCount: Int = 0,
            runtimeMin: Int = 24,
            runtimeSource: String = "estimated",
            runtimeUserOverride: Int? = null,
            subtype: String = "anime_tv",
            originCountry: String = "",
            network: String = "",
            genresJson: String = "[]",
            studio: String = "",
            releaseDate: String = "",
            airingStatus: String = "unknown",
            hook: String = "",
            synopsis: String = "",
            publicRating: Float? = null,
            posterUrl: String? = null,
            backdropUrl: String? = null,
            posterKind: String = "generated",
            accentA: String? = null,
            accentB: String? = null,
            nextAiringAt: Long? = null,
            nextAiringEp: Int? = null,
            franchiseId: String? = null,
            tmdbCollectionId: String? = null,
            pinned: Boolean = false,
            sortOrder: Int = 0,
            userRating: Float? = null,
            notesPageLimit: Int = 5,
            createdAt: Long = NovaTextUtils.utcNowMs(),
            updatedAt: Long = createdAt,
            lastProgressAt: Long = createdAt,
            deletedAt: Long? = null,
            trashExpiresAt: Long? = null,
            providerSyncedAt: Long? = null,
            providerMissing: Boolean = false,
            lastMetadataCheckAt: Long = 0L,
            isMetadataVerifiedFinal: Boolean = false,
            metadataLock: Boolean = false,
            episodeOffset: Int = 0
        ): VaultWorkView {
            val normSrc = source.trim().lowercase()
            val normType = mediaType.trim().lowercase()
            val genres = runCatching {
                val arr = JSONArray(genresJson)
                List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
            }.getOrDefault(emptyList())
            val refinedSubtype = if (subtype.isBlank() || subtype == "drama_asian" || subtype == "manga") {
                ContentClassifierAndRuntimeResolver.classifySubtype(
                    mediaType = normType,
                    providerFormat = null,
                    originCountry = originCountry,
                    genres = genres,
                    totalEpisodes = totalEpisodes,
                    source = normSrc
                )
            } else subtype
            val storedPid = canonicalStoredProviderId(id, normSrc, providerId)
            val isManga = normType == "manga"
            val isMov = normType == "movie"
            val watched = if (isManga) chapter.coerceAtLeast(0) else episode.coerceAtLeast(0)
            val unitTotal = if (isManga) totalChapters else if (isMov) 1 else totalEpisodes
            val safeAired = VaultRollupEngine.guardAiredCount(airedCount, unitTotal, isOngoing, airingStatus)

            val work = VaultWorkEntity(
                workId = id,
                primarySource = normSrc,
                primaryProviderId = storedPid,
                mediaType = normType,
                title = title,
                titleNorm = titleNorm,
                altTitlesJson = altTitlesJson,
                status = status,
                holdReason = holdReason,
                isOngoing = isOngoing,
                trackingMode = trackingMode,
                activeSeasonNumber = season.coerceAtLeast(1),
                activePartNumber = partNumber.coerceAtLeast(0),
                rolledProgress = watched,
                rolledTotal = if (isMov) runtimeMin.takeIf { it > 0 } else unitTotal,
                rolledAiredCount = safeAired,
                totalSeasons = totalSeasons,
                seasonCountsJson = seasonCountsJson,
                watchCount = watchCount,
                runtimeMin = runtimeMin,
                runtimeSource = runtimeSource,
                runtimeUserOverride = runtimeUserOverride,
                subtype = refinedSubtype,
                originCountry = originCountry,
                network = network,
                genresJson = genresJson,
                studio = studio,
                releaseDate = releaseDate,
                airingStatus = airingStatus,
                hook = hook,
                synopsis = synopsis,
                publicRating = publicRating,
                posterUrl = posterUrl,
                backdropUrl = backdropUrl,
                posterKind = posterKind,
                accentA = accentA,
                accentB = accentB,
                nextAiringAt = nextAiringAt,
                nextAiringEp = nextAiringEp,
                franchiseGroupId = franchiseId,
                tmdbCollectionId = tmdbCollectionId,
                pinned = pinned,
                sortOrder = sortOrder,
                userRating = userRating,
                notesPageLimit = notesPageLimit,
                createdAt = createdAt,
                updatedAt = updatedAt,
                lastProgressAt = lastProgressAt,
                deletedAt = deletedAt,
                trashExpiresAt = trashExpiresAt,
                providerSyncedAt = providerSyncedAt,
                providerMissing = providerMissing,
                lastMetadataCheckAt = lastMetadataCheckAt,
                isMetadataVerifiedFinal = isMetadataVerifiedFinal,
                metadataLock = metadataLock
            )

            val unit = SeasonUnitEntity(
                unitId = VaultRollupEngine.unitIdFor(id, storedPid, season.coerceAtLeast(1), partNumber.coerceAtLeast(0)),
                parentWorkId = id,
                providerId = storedPid,
                unitType = SeasonUnitType.fromLegacy(normType, refinedSubtype, partNumber),
                seasonNumber = season.coerceAtLeast(1),
                partNumber = partNumber.coerceAtLeast(0),
                title = if (isMov || isManga) title else "Season ${season.coerceAtLeast(1)}",
                episodeOffset = episodeOffset.coerceAtLeast(0),
                watchedCount = watched,
                totalEpisodes = unitTotal,
                airedCount = safeAired,
                volumesRead = if (isManga) volume.takeIf { it >= 0 } else null,
                totalVolumes = if (isManga) totalVolumes else null,
                runtimeMin = runtimeMin,
                airingStatus = airingStatus,
                isOngoing = isOngoing,
                nextAiringAt = nextAiringAt,
                nextAiringEp = nextAiringEp,
                releaseDate = releaseDate,
                unitStatus = status,
                watchCount = watchCount,
                isActive = true,
                sortOrder = 0,
                updatedAt = updatedAt
            )

            return VaultWorkView(work = work, units = listOf(unit))
        }
    }
}

/**
 * Single pure Rollup & Guard Engine computing parent [VaultWorkEntity] headline values
 * strictly from its child [SeasonUnitEntity] rows.
 */
object VaultRollupEngine {

    fun unitIdFor(workId: String, providerId: String, seasonNumber: Int, partNumber: Int): String =
        "${workId}_s${seasonNumber.coerceAtLeast(1)}_p${partNumber.coerceAtLeast(0)}_${providerId.hashCode().toUInt().toString(16)}"

    /**
     * Strict airing safety guard: never allow ongoing/airing titles to persist
     * airedCount >= totalEpisodes from stale fallbacks.
     */
    fun guardAiredCount(
        rawAired: Int?,
        totalEpisodes: Int?,
        isOngoing: Boolean,
        airingStatus: String
    ): Int? {
        val statusLow = airingStatus.trim().lowercase()
        val active = isOngoing || statusLow in setOf("airing", "releasing", "ongoing")
        if (rawAired == null) return null
        if (active && totalEpisodes != null && totalEpisodes > 0) {
            return rawAired.coerceAtMost((totalEpisodes - 1).coerceAtLeast(0))
        }
        return rawAired.coerceAtLeast(0)
    }

    /**
     * Computes the authoritative parent [VaultWorkEntity] rollup from [units].
     * Respects intentional user overrides ("onhold", "dropped") and never creates split-brain status.
     */
    fun recomputeWorkRollup(
        work: VaultWorkEntity,
        units: List<SeasonUnitEntity>,
        nowMs: Long = NovaTextUtils.utcNowMs(),
        preferredActiveUnitId: String? = null
    ): VaultWorkEntity {
        if (units.isEmpty()) return work
        val sorted = units.sortedWith(compareBy({ it.seasonNumber }, { it.partNumber }, { it.sortOrder }))
        val active = preferredActiveUnitId?.let { target -> sorted.firstOrNull { it.unitId == target } }
            ?: sorted.firstOrNull { it.isActive }
            ?: sorted.firstOrNull { it.seasonNumber == work.activeSeasonNumber && it.partNumber == work.activePartNumber }
            ?: sorted.last()

        val isMov = work.mediaType.equals("movie", ignoreCase = true)
        val isManga = work.mediaType.equals("manga", ignoreCase = true)
        val rolledProgress = active.watchedCount.coerceAtLeast(0)
        val rolledTotal = if (isMov) work.runtimeMin.takeIf { it > 0 } else active.totalEpisodes
        val anyOngoing = sorted.any {
            it.isOngoing || it.airingStatus.lowercase() in setOf("airing", "releasing", "ongoing")
        }
        val upcomingUnitDrop = sorted
            .filter { it.nextAiringAt != null && it.nextAiringAt >= nowMs - 2L * 3_600_000L }
            .minByOrNull { it.nextAiringAt ?: Long.MAX_VALUE }

        val currentStatusLow = work.status.lowercase()
        val computedStatus = when {
            currentStatusLow == "onhold" || currentStatusLow == "dropped" -> currentStatusLow
            active.unitStatus.lowercase() == "completed" && !anyOngoing && sorted.all { it.unitStatus.equals("completed", true) } -> "completed"
            isMov && (active.unitStatus.equals("completed", true) || (work.runtimeMin > 0 && rolledProgress >= work.runtimeMin)) -> "completed"
            sorted.any { it.watchedCount > 0 || it.unitStatus.equals("watching", true) } -> {
                if (sorted.all { it.unitStatus.equals("completed", true) } && !anyOngoing) "completed" else "watching"
            }
            else -> "watchlist"
        }

        val seasonCountsObj = JSONObject()
        val bySeason = sorted.groupBy { it.seasonNumber.coerceAtLeast(1) }
        if (!isMov && !isManga && !com.example.domain.ReleaseEligibilityResolver.isPrintMedia(work.mediaType)) {
            bySeason.forEach { (sNum, list) ->
                val isUp = list.all {
                    it.airingStatus.equals("upcoming", true) ||
                        com.example.domain.ReleaseEligibilityState.normalize(it.releaseEligibilityState) ==
                        com.example.domain.ReleaseEligibilityState.UPCOMING_UNRELEASED
                }
                val epSum = if (isUp) null else list.mapNotNull { it.totalEpisodes?.takeIf { e -> e > 0 } }.takeIf { it.isNotEmpty() }?.sum()
                val st = list.firstOrNull { it.isOngoing }?.airingStatus
                    ?: list.firstOrNull { it.airingStatus != "unknown" }?.airingStatus
                    ?: "unknown"
                val obj = JSONObject().apply {
                    if (epSum != null) put("ep", epSum)
                    put("up", isUp)
                    put("st", st)
                    val title = list.firstOrNull()?.title.orEmpty()
                    if (title.isNotBlank()) put("t", title)
                    val planned = list.firstOrNull { !it.plannedReleaseLabel.isNullOrBlank() }?.plannedReleaseLabel
                    if (!planned.isNullOrBlank()) put("plan", planned)
                }
                seasonCountsObj.put(sNum.toString(), obj)
            }
        }

        val distinctSeasons = bySeason.keys.size.coerceAtLeast(1)
        return work.copy(
            status = computedStatus,
            isOngoing = active.isOngoing || (anyOngoing && computedStatus != "completed"),
            activeSeasonNumber = active.seasonNumber,
            activePartNumber = active.partNumber,
            rolledProgress = rolledProgress,
            rolledTotal = rolledTotal,
            rolledAiredCount = guardAiredCount(active.airedCount, active.totalEpisodes, active.isOngoing, active.airingStatus),
            totalSeasons = maxOf(work.totalSeasons ?: 0, distinctSeasons).takeIf {
                !isMov && !isManga && !com.example.domain.ReleaseEligibilityResolver.isPrintMedia(work.mediaType)
            },
            seasonCountsJson = if (seasonCountsObj.length() > 0) seasonCountsObj.toString() else work.seasonCountsJson,
            nextAiringAt = upcomingUnitDrop?.nextAiringAt ?: active.nextAiringAt,
            nextAiringEp = upcomingUnitDrop?.nextAiringEp ?: active.nextAiringEp,
            airingStatus = active.airingStatus.takeIf { it != "unknown" } ?: work.airingStatus,
            watchCount = maxOf(work.watchCount, active.watchCount),
            updatedAt = nowMs
        )
    }

    /** Formats a short chip label for Details' Season / Split-Cour switcher. */
    fun formatUnitChipLabel(unit: SeasonUnitEntity): String {
        val courNum = unit.courNumber ?: unit.partNumber.takeIf { it >= 2 }
        return when (unit.unitType) {
            SeasonUnitType.CANON_MOVIE -> unit.title.ifBlank { "Movie" }
            SeasonUnitType.MANGA_MAIN -> "Main"
            SeasonUnitType.OVA_SPECIAL -> if (unit.title.isNotBlank()) unit.title else "OVA"
            SeasonUnitType.COUR_PART -> if (unit.announcedTotalCours != null && unit.announcedTotalCours >= 2 && courNum != null) {
                "S${unit.seasonNumber} · Cour $courNum/${unit.announcedTotalCours}"
            } else "S${unit.seasonNumber} P${unit.partNumber.coerceAtLeast(2)}"
            else -> if (unit.partNumber >= 2) "S${unit.seasonNumber} P${unit.partNumber}" else "S${unit.seasonNumber}"
        }
    }
}
