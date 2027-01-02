package com.example.domain

import com.example.data.local.SeasonUnitEntity
import com.example.data.local.SeasonUnitType
import com.example.data.local.VaultRollupEngine
import com.example.data.remote.UnifiedSeasonInfo

/**
 * Pure, deterministic SeasonUnit matcher and non-destructive self-heal merger.
 *
 * Prevents cross-season metadata mixing (e.g., Tokyo Revengers S1 title paired with
 * S2 episode counts or dates) by:
 * 1. Matching existing rows by stable provider identity (`providerId`) FIRST.
 * 2. Falling back to `(seasonNumber, partNumber)` only when a row lacks a conflicting provider ID.
 * 3. Updating `(title, releaseDate, totalEpisodes, airedCount, airingStatus)` atomically from the
 *    matched remote season record rather than blending stale fields from another season.
 * 4. Preserving user progress (`watchedCount`, `unitStatus`, `watchCount`) non-destructively,
 *    clamping only genuinely unreleased or actively ongoing/hiatus rows.
 */
object SeasonUnitMerger {

    private val PART_COUR_REGEX = Regex("(?i)\\b(?:part|cour)\\s*(\\d+)\\b")
    private val SPECIAL_LABEL_REGEX = Regex("(?i)\\b(specials?|ova|oad|ona|recap|bonus|extras?)\\b")

    /** Extracts a canonical part/cour number (0 when not a split cour/part). */
    fun extractPartNumber(season: UnifiedSeasonInfo): Int {
        season.partNumber?.takeIf { it > 0 }?.let { return it }
        return PART_COUR_REGEX.find(season.title)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    /** True when a remote season represents TMDB season 0 / non-main special entry. */
    fun isSpecialSeason(season: UnifiedSeasonInfo): Boolean {
        if (season.seasonNumber <= 0) return true
        val lowerTitle = season.title.trim().lowercase()
        val labelLow = season.label.trim().lowercase()
        return lowerTitle == "specials" || labelLow == "s0" || labelLow == "specials"
    }

    /** True when a stored providerId is a real external identity (not blank or synthetic placeholder). */
    private fun hasStableProviderId(providerId: String): Boolean {
        val clean = providerId.trim()
        if (clean.isBlank()) return false
        val low = clean.lowercase()
        return !low.startsWith("manual") && !low.startsWith("local") && low != "unknown"
    }

    private fun normalizedProviderKey(source: String, providerId: String): String {
        val src = source.trim().lowercase().ifBlank { "default" }
        return "$src:${providerId.trim().lowercase()}"
    }

    /**
     * Merges [remoteSeasons] into [existingUnits] safely and returns the healed, ordered list.
     *
     * @param parentWorkId Owning VaultWork ID.
     * @param existingUnits Current persisted units for the work.
     * @param primaryProviderId Parent work's primary provider ID (fallback when a season lacks one).
     * @param primarySource Parent work's provider source (`"anilist"` or `"tmdb"`).
     * @param remoteSeasons Fresh season metadata returned by the provider.
     * @param mediaType Work media type (`"anime"`, `"series"`, `"movie"`, `"manga"`, etc.).
     * @param subtype Work subtype (e.g., `"kdrama"`).
     * @param defaultRuntimeMin Fallback runtime in minutes for new units.
     * @param nowMs Current UTC epoch millis.
     */
    fun merge(
        parentWorkId: String,
        existingUnits: List<SeasonUnitEntity>,
        primaryProviderId: String,
        primarySource: String = "anilist",
        remoteSeasons: List<UnifiedSeasonInfo>,
        mediaType: String,
        subtype: String,
        defaultRuntimeMin: Int,
        nowMs: Long
    ): List<SeasonUnitEntity> {
        // Strictly keep numbered main seasons (excludes TMDB season_number == 0 Specials).
        val valid = remoteSeasons
            .filter { !isSpecialSeason(it) }
            .sortedWith(
                compareBy<UnifiedSeasonInfo>(
                    { it.seasonNumber },
                    { extractPartNumber(it) },
                    { it.airDate.ifBlank { "9999-99-99" } }
                )
            )
        if (valid.isEmpty()) return existingUnits

        val remainingByUnitId = existingUnits.associateBy { it.unitId }.toMutableMap()
        val hasActive = existingUnits.any { it.isActive }
        var runningOffset = 0
        val out = mutableListOf<SeasonUnitEntity>()

        fun popMatch(
            season: UnifiedSeasonInfo,
            partNum: Int,
            effectiveSeasonPid: String
        ): Pair<SeasonUnitEntity?, Boolean> {
            // 1. Primary: match by exact stable provider ID (prevents cross-season collisions).
            if (hasStableProviderId(season.providerId)) {
                val targetPid = season.providerId.trim()
                val exactPidMatch = remainingByUnitId.values.firstOrNull { unit ->
                    unit.unitType != SeasonUnitType.OVA_SPECIAL &&
                        hasStableProviderId(unit.providerId) &&
                        unit.providerId.trim().equals(targetPid, ignoreCase = true) &&
                        // For TMDB multi-season shows, all seasons share the parent show ID,
                        // so also require matching seasonNumber:partNumber to avoid collapsing S1 & S2.
                        (!targetPid.equals(primaryProviderId.trim(), ignoreCase = true) ||
                            existingUnits.count { it.providerId.trim().equals(targetPid, ignoreCase = true) } <= 1 ||
                            (unit.seasonNumber == season.seasonNumber && unit.partNumber == partNum))
                }
                if (exactPidMatch != null) {
                    remainingByUnitId.remove(exactPidMatch.unitId)
                    return exactPidMatch to false
                }
            }

            // 2. Fallback: match by (seasonNumber, partNumber) ONLY if the existing row does not
            // carry a different, conflicting stable provider ID (unless it's the shared show ID).
            val fallbackMatch = remainingByUnitId.values.firstOrNull { unit ->
                if (unit.unitType == SeasonUnitType.OVA_SPECIAL) return@firstOrNull false
                if (unit.seasonNumber != season.seasonNumber || unit.partNumber != partNum) return@firstOrNull false
                val existingPid = unit.providerId.trim()
                val remotePid = season.providerId.trim()
                val conflictingDistinctPid = hasStableProviderId(existingPid) &&
                    hasStableProviderId(remotePid) &&
                    !existingPid.equals(remotePid, ignoreCase = true) &&
                    !existingPid.equals(primaryProviderId.trim(), ignoreCase = true)
                !conflictingDistinctPid
            }
            if (fallbackMatch != null) {
                remainingByUnitId.remove(fallbackMatch.unitId)
                val pidReassigned = hasStableProviderId(effectiveSeasonPid) &&
                    hasStableProviderId(fallbackMatch.providerId) &&
                    !fallbackMatch.providerId.equals(effectiveSeasonPid, ignoreCase = true)
                return fallbackMatch to pidReassigned
            }

            return null to false
        }

        // Track used composite keys so two rows never violate Room's unique index:
        // (parent_work_id, provider_id, season_number, part_number)
        val usedCompositeKeys = mutableSetOf<String>()

        valid.forEachIndexed { idx, s ->
            val partNum = extractPartNumber(s)
            val isCour = partNum >= 2
            val unitType = if (isCour) {
                SeasonUnitType.COUR_PART
            } else {
                SeasonUnitType.fromLegacy(mediaType, subtype, partNum)
            }
            val epOffset = if (isCour) runningOffset else 0
            val effectiveSeasonPid = s.providerId.trim().takeIf { hasStableProviderId(it) }
                ?: primaryProviderId.trim()

            val (prev, pidReassigned) = popMatch(s, partNum, effectiveSeasonPid)

            val seasonStatusLow = s.airingStatus.trim().lowercase()
            val seasonIsOngoing = s.summary?.isOngoing == true ||
                seasonStatusLow in setOf("airing", "releasing", "ongoing")
            val resolved = ReleaseEligibilityResolver.resolveFromProvider(
                mediaType = mediaType,
                seasonNumber = s.seasonNumber,
                title = s.title,
                rawEpisodeCount = s.episodeCount,
                rawAiredCount = s.verifiedAiredCount,
                airingStatus = if (s.isUpcoming) "upcoming" else s.airingStatus,
                isOngoing = seasonIsOngoing,
                airDateIso = s.airDate.ifBlank { s.summary?.releaseDate }.orEmpty().ifBlank { null },
                nextAiringAtUtcMs = s.nextAiringAtUtcMs ?: s.summary?.nextAiringAtUtcMs,
                releaseStatusLabel = s.summary?.releaseStatusLabel,
                synopsis = s.summary?.synopsis.orEmpty(),
                nowUtcMs = nowMs
            )

            val epCount = resolved.safeTotalEpisodes
            val nextAiringStatus = when {
                resolved.isUpcoming -> "upcoming"
                s.airingStatus != "unknown" -> s.airingStatus
                !pidReassigned && prev != null && prev.airingStatus != "unknown" -> prev.airingStatus
                else -> "unknown"
            }
            val nextIsOngoing = !resolved.isUpcoming && (seasonIsOngoing || nextAiringStatus.equals("airing", true))
            val nextIsHiatus = !resolved.isUpcoming && nextAiringStatus.equals("hiatus", true)
            val effectiveCountStatus = EpisodeCountStatus.normalizeWire(s.episodeCountStatus)
                ?: resolved.episodeCountStatus.wireValue
            val effectiveEligState = ReleaseEligibilityState.normalizeWire(s.releaseEligibilityState)
                ?: resolved.releaseEligibilityState.wireValue
            val normalizedTitle = s.title.trim().ifBlank {
                if (partNum >= 2) "Season ${s.seasonNumber} Part $partNum" else "Season ${s.seasonNumber}"
            }
            val normalizedReleaseDate = s.airDate.trim().ifBlank { s.summary?.releaseDate?.trim().orEmpty() }

            val unit = if (prev != null) {
                val confirmedUnreleased = resolved.isUpcoming &&
                    (resolved.verifiedAiredCount == null || resolved.verifiedAiredCount == 0)

                // Check if the previous row had a materially different season identity/title
                // (e.g., Tokyo Revengers S1 row previously patched with S2's episode count/date).
                val identityShifted = pidReassigned ||
                    prev.seasonNumber != s.seasonNumber ||
                    prev.partNumber != partNum

                // Atomic metadata update: when identity shifted or confirmed unreleased, NEVER
                // carry over stale totalEpisodes / releaseDate / airedCount from the previous row.
                val safeTotalEp = when {
                    confirmedUnreleased -> null
                    identityShifted -> epCount
                    else -> epCount ?: prev.totalEpisodes
                }
                val nextAired = when {
                    confirmedUnreleased -> 0
                    identityShifted -> resolved.verifiedAiredCount
                    else -> resolved.verifiedAiredCount ?: prev.verifiedAiredCount
                }
                val nextReleaseDate = when {
                    identityShifted -> normalizedReleaseDate
                    else -> normalizedReleaseDate.ifBlank { prev.releaseDate }
                }
                val nextNextAiringAt = when {
                    confirmedUnreleased -> s.nextAiringAtUtcMs ?: s.summary?.nextAiringAtUtcMs
                    identityShifted -> s.nextAiringAtUtcMs
                    else -> s.nextAiringAtUtcMs ?: prev.nextAiringAt
                }

                // Non-destructive progress self-heal: preserve legitimate finished progress.
                // Clamp watchedCount ONLY if confirmed unreleased (0) or actively ongoing/hiatus
                // where watchedCount strictly exceeds verified airedCount.
                val isFinishedStatus = prev.unitStatus.equals("completed", true) &&
                    !nextIsOngoing && !nextIsHiatus && !confirmedUnreleased
                val healedWatched = when {
                    confirmedUnreleased -> 0
                    isFinishedStatus -> prev.watchedCount
                    (nextIsOngoing || nextIsHiatus) && nextAired != null && nextAired >= 0 && prev.watchedCount > nextAired -> nextAired
                    else -> prev.watchedCount
                }
                val healedUnitStatus = when {
                    confirmedUnreleased -> "watchlist"
                    (nextIsOngoing || nextIsHiatus) && prev.unitStatus.equals("completed", true) -> "watching"
                    else -> prev.unitStatus
                }
                val resolvedPid = if (hasStableProviderId(effectiveSeasonPid)) effectiveSeasonPid else prev.providerId
                val compositeKey = "${resolvedPid.lowercase()}:${s.seasonNumber}:$partNum"
                val finalPid = if (compositeKey in usedCompositeKeys) prev.providerId else resolvedPid
                usedCompositeKeys.add("${finalPid.lowercase()}:${s.seasonNumber}:$partNum")

                prev.copy(
                    providerId = finalPid,
                    seasonNumber = s.seasonNumber,
                    partNumber = partNum,
                    unitType = unitType,
                    title = if (s.title.isNotBlank() || identityShifted) normalizedTitle else prev.title,
                    episodeOffset = if (prev.episodeOffset > 0 && !identityShifted) prev.episodeOffset else epOffset,
                    watchedCount = healedWatched,
                    totalEpisodes = safeTotalEp,
                    airedCount = VaultRollupEngine.guardAiredCount(nextAired, safeTotalEp, nextIsOngoing, nextAiringStatus),
                    airingStatus = nextAiringStatus,
                    isOngoing = nextIsOngoing,
                    unitStatus = healedUnitStatus,
                    watchCount = if (confirmedUnreleased) 0 else prev.watchCount,
                    releaseDate = nextReleaseDate,
                    nextAiringAt = nextNextAiringAt,
                    sortOrder = idx,
                    updatedAt = nowMs,
                    courNumber = s.courNumber ?: resolved.courNumber ?: if (identityShifted) null else prev.courNumber,
                    episodeCountStatus = if (confirmedUnreleased) {
                        EpisodeCountStatus.TBA_UNKNOWN.wireValue
                    } else effectiveCountStatus,
                    announcedTotalCours = s.announcedTotalCours ?: resolved.announcedTotalCours ?: if (identityShifted) null else prev.announcedTotalCours,
                    plannedReleaseLabel = if (resolved.isUpcoming) {
                        s.plannedReleaseLabel ?: resolved.plannedReleaseLabel ?: if (identityShifted) null else prev.plannedReleaseLabel ?: "Announced · TBA"
                    } else null,
                    verifiedAiredCount = nextAired,
                    scheduledUpcomingCount = s.scheduledUpcomingCount ?: resolved.scheduledUpcomingCount,
                    releaseEligibilityState = if (confirmedUnreleased) {
                        ReleaseEligibilityState.UPCOMING_UNRELEASED.wireValue
                    } else effectiveEligState
                )
            } else {
                val resolvedPid = effectiveSeasonPid.ifBlank { primaryProviderId }
                usedCompositeKeys.add("${resolvedPid.lowercase()}:${s.seasonNumber}:$partNum")
                SeasonUnitEntity(
                    unitId = VaultRollupEngine.unitIdFor(parentWorkId, resolvedPid, s.seasonNumber, partNum),
                    parentWorkId = parentWorkId,
                    providerId = resolvedPid,
                    unitType = unitType,
                    seasonNumber = s.seasonNumber,
                    partNumber = partNum,
                    title = normalizedTitle,
                    episodeOffset = epOffset,
                    watchedCount = 0,
                    totalEpisodes = epCount,
                    airedCount = VaultRollupEngine.guardAiredCount(resolved.verifiedAiredCount, epCount, nextIsOngoing, nextAiringStatus),
                    runtimeMin = defaultRuntimeMin,
                    airingStatus = nextAiringStatus,
                    isOngoing = nextIsOngoing,
                    nextAiringAt = s.nextAiringAtUtcMs,
                    releaseDate = normalizedReleaseDate,
                    unitStatus = "watchlist",
                    watchCount = 0,
                    isActive = !hasActive && !resolved.isUpcoming && idx == 0,
                    sortOrder = idx,
                    updatedAt = nowMs,
                    courNumber = s.courNumber ?: resolved.courNumber,
                    episodeCountStatus = effectiveCountStatus,
                    announcedTotalCours = s.announcedTotalCours ?: resolved.announcedTotalCours,
                    plannedReleaseLabel = s.plannedReleaseLabel ?: resolved.plannedReleaseLabel,
                    verifiedAiredCount = resolved.verifiedAiredCount,
                    scheduledUpcomingCount = s.scheduledUpcomingCount ?: resolved.scheduledUpcomingCount,
                    releaseEligibilityState = effectiveEligState
                )
            }
            out.add(unit)
            if (epCount != null && epCount > 0) runningOffset = epCount
        }

        // Preserve any unmatched existing user-tracked units (including user-added Specials / OVAs)
        // while avoiding composite key collisions.
        remainingByUnitId.values.forEach { leftover ->
            val key = "${leftover.providerId.lowercase()}:${leftover.seasonNumber}:${leftover.partNumber}"
            if (key !in usedCompositeKeys) {
                usedCompositeKeys.add(key)
                out.add(leftover)
            }
        }

        val hasAnyActive = out.any { it.isActive }
        val finalOut = if (!hasAnyActive) {
            val firstEligibleIdx = out.indexOfFirst {
                ReleaseEligibilityResolver.isUnitActiveForSwitcher(it, nowMs)
            }.takeIf { it >= 0 } ?: 0
            out.mapIndexed { idx, u -> if (idx == firstEligibleIdx) u.copy(isActive = true) else u }
        } else out

        // Keep Specials sorted after main seasons, and order main seasons cleanly by seasonNumber/partNumber/date.
        return finalOut.sortedWith(
            compareBy<SeasonUnitEntity>(
                { if (it.unitType == SeasonUnitType.OVA_SPECIAL || it.seasonNumber <= 0) 1 else 0 },
                { it.seasonNumber },
                { it.partNumber },
                { it.sortOrder }
            )
        )
    }

    /**
     * Quick helper for unit callers: detects if a unit's metadata looks corrupted or mismatched
     * relative to a verified remote season list (e.g., wrong title/year/totalEpisodes on same ID)
     * and returns healed units only when repair is needed.
     */
    fun healIfMismatched(
        parentWorkId: String,
        existingUnits: List<SeasonUnitEntity>,
        primaryProviderId: String,
        remoteSeasons: List<UnifiedSeasonInfo>,
        mediaType: String,
        subtype: String,
        defaultRuntimeMin: Int,
        nowMs: Long
    ): Pair<List<SeasonUnitEntity>, Boolean> {
        val merged = merge(
            parentWorkId = parentWorkId,
            existingUnits = existingUnits,
            primaryProviderId = primaryProviderId,
            remoteSeasons = remoteSeasons,
            mediaType = mediaType,
            subtype = subtype,
            defaultRuntimeMin = defaultRuntimeMin,
            nowMs = nowMs
        )
        if (merged.size != existingUnits.size) return merged to true
        val oldById = existingUnits.associateBy { it.unitId }
        val changed = merged.any { m ->
            val old = oldById[m.unitId] ?: return@any true
            old.title != m.title ||
                old.releaseDate != m.releaseDate ||
                old.totalEpisodes != m.totalEpisodes ||
                old.seasonNumber != m.seasonNumber ||
                old.partNumber != m.partNumber ||
                old.airedCount != m.airedCount ||
                old.airingStatus != m.airingStatus ||
                old.providerId != m.providerId
        }
        return merged to changed
    }
}
