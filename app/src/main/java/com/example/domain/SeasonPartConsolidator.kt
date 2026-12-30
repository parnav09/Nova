package com.example.domain

import com.example.data.remote.UnifiedSeasonInfo

/**
 * Pure global season & split-cour consolidation rules across ALL anime, series, and movies.
 *
 * Prevents misleading standalone "Part 1" / "P1" labels on completed or solitary seasons while
 * keeping genuine split-cours crystal clear:
 * - A season only displays a "Part N" / "PN" label when it has at least one sibling part sharing
 *   the same parent season number OR when a subsequent part is explicitly upcoming/active.
 * - Completed standalone seasons carrying an orphaned "Part 1" / "Cour 1" title suffix are cleaned
 *   for display without destroying the underlying provider title.
 * - Non-numeric symbolic blueprint IDs (e.g., "upcoming_jjk_s4_culling_game_pt2") are recognized as
 *   announced placeholders so sync/API callers never send broken remote requests.
 */
object SeasonPartConsolidator {

    private val TRAILING_ORPHAN_PART_ONE = Regex(
        "(?i)\\s*(?:[:\\-–—]\\s*)?(?:part\\s*(?:1|one|i)|cour\\s*(?:1|one)|pt\\.?\\s*1)\\s*$"
    )

    /** True when a providerId is a curated symbolic placeholder (not yet assigned a live numeric ID). */
    fun isSymbolicPlaceholderId(providerId: String): Boolean {
        val clean = providerId.trim()
        if (clean.isEmpty()) return false
        return clean.startsWith("upcoming_", ignoreCase = true) ||
            clean.startsWith("tba_", ignoreCase = true)
    }

    /**
     * Normalizes a list of season/part entries globally:
     * - Groups entries by `seasonNumber`.
     * - If a season has ONLY 1 entry (no sibling part), strips any orphaned `partNumber == 1`
     *   and ensures label is `"S{seasonNumber}"` (never `"S{seasonNumber} P1"`).
     * - If a season has 2+ sibling entries (genuine split-cour):
     *   - Labels are cleanly `"S{N} P1"`, `"S{N} P2"`, etc.
     *   - Marks completed multi-part vs. active/upcoming split-cour accurately in display meta.
     */
    fun consolidateSeasons(seasons: List<UnifiedSeasonInfo>): List<UnifiedSeasonInfo> {
        if (seasons.isEmpty()) return emptyList()
        val countsBySeason = seasons.groupingBy { it.seasonNumber }.eachCount()
        val usedLabels = mutableSetOf<String>()

        return seasons.map { season ->
            val siblingCount = countsBySeason[season.seasonNumber] ?: 1
            if (siblingCount <= 1) {
                // Standalone season — never show a stray "P1" / "Part 1" badge
                val explicitCour = season.courNumber?.takeIf { it >= 1 }
                    ?: Regex("(?i)\\bcour\\s*(\\d{1,2})\\b").find(season.title)?.groupValues?.getOrNull(1)?.toIntOrNull()
                var cleanLabel = if (explicitCour != null && explicitCour >= 2) {
                    "Season ${season.seasonNumber} · Cour $explicitCour"
                } else {
                    "Season ${season.seasonNumber}"
                }
                if (cleanLabel in usedLabels) {
                    var dup = 2
                    while ("Season ${season.seasonNumber} · Part $dup" in usedLabels) dup++
                    cleanLabel = "Season ${season.seasonNumber} · Part $dup"
                }
                usedLabels.add(cleanLabel)
                val cleanedTitle = if (!season.isUpcoming && !season.airingStatus.equals("airing", ignoreCase = true)) {
                    cleanOrphanPartOneTitle(season.title)
                } else {
                    season.title
                }
                season.copy(
                    title = cleanedTitle,
                    partNumber = null,
                    label = cleanLabel
                )
            } else {
                // Genuine split-cour with 2+ siblings in the same parent season:
                val explicitCour = season.courNumber?.takeIf { it >= 1 }
                    ?: Regex("(?i)\\bcour\\s*(\\d{1,2})\\b").find(season.title)?.groupValues?.getOrNull(1)?.toIntOrNull()
                var part = season.partNumber?.takeIf { it >= 1 }
                    ?: FranchiseSeasonEngine.extractPartNumber(season.title)?.takeIf { it >= 1 }
                    ?: 1
                var label = if (explicitCour != null) {
                    "Season ${season.seasonNumber} · Cour $explicitCour"
                } else {
                    "Season ${season.seasonNumber} · Part $part"
                }
                while (label in usedLabels) {
                    part += 1
                    label = if (explicitCour != null) {
                        "Season ${season.seasonNumber} · Cour $part"
                    } else {
                        "Season ${season.seasonNumber} · Part $part"
                    }
                }
                usedLabels.add(label)
                season.copy(
                    partNumber = part,
                    label = label
                )
            }
        }
    }

    /**
     * Strips an orphaned trailing "Part 1" / "Cour 1" suffix from a completed standalone title
     * (e.g., "Some Anime Season 3: Arc Name - Part 1" -> "Some Anime Season 3: Arc Name").
     * Only trims if a meaningful base title remains.
     */
    fun cleanOrphanPartOneTitle(rawTitle: String): String {
        val trimmed = rawTitle.trim()
        val stripped = trimmed.replace(TRAILING_ORPHAN_PART_ONE, "").trim().trimEnd(':', '-', '–', '—').trim()
        return if (stripped.length >= 4) stripped else trimmed
    }

    /**
     * Returns display title for a Story Timeline node, suppressing misleading "Part 1" ONLY when
     * the node is completed and no sibling part shares the same base season/arc in this timeline.
     */
    fun displayTitleForNode(
        node: StoryTimelineNode,
        allNodesInTimeline: List<StoryTimelineNode>
    ): String {
        if (node.isUpcoming || !node.segmentCompleted) return node.title
        if (!TRAILING_ORPHAN_PART_ONE.containsMatchIn(node.title)) return node.title

        val stripped = cleanOrphanPartOneTitle(node.title)
        val strippedCompact = FuzzySearchEngine.compactKey(stripped)
        val hasSiblingPart = allNodesInTimeline.any { other ->
            other.nodeId != node.nodeId &&
                (other.title.contains("part 2", ignoreCase = true) ||
                    other.title.contains("cour 2", ignoreCase = true) ||
                    other.title.contains("pt. 2", ignoreCase = true) ||
                    other.title.contains("part two", ignoreCase = true)) &&
                (other.phase != null && other.phase == node.phase ||
                    FuzzySearchEngine.compactKey(cleanOrphanPartOneTitle(other.title)).contains(strippedCompact.take(12)))
        }
        return if (hasSiblingPart) node.title else stripped
    }

    /**
     * Builds a concise, explicit season meta label showing count + release state + optional Volume group.
     * Examples: "12 ep · Finished", "13 ep · Airing", "Vol. 1–2 · 9 ep · Finished", "Upcoming · 2027".
     */
    fun formatSeasonChipMeta(
        season: UnifiedSeasonInfo,
        allSeasons: List<UnifiedSeasonInfo>
    ): String {
        val statusLabel = when {
            season.isUpcoming || season.airingStatus.equals("upcoming", ignoreCase = true) -> "Upcoming"
            season.airingStatus.equals("airing", ignoreCase = true) -> "Airing"
            season.airingStatus.equals("hiatus", ignoreCase = true) -> "Hiatus"
            season.airingStatus.equals("finished", ignoreCase = true) -> "Finished"
            else -> ""
        }
        val parts = mutableListOf<String>()
        season.partGroupLabel?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        if (season.episodeCount != null && season.episodeCount > 0 && !season.isUpcoming) {
            parts.add("${season.episodeCount} ep")
        }
        if (statusLabel.isNotBlank()) {
            parts.add(statusLabel)
        } else if (season.year.isNotBlank() && parts.isEmpty()) {
            parts.add(season.year)
        }
        if (season.isUpcoming && season.year.isNotBlank()) {
            parts.add(season.year)
        }
        return parts.joinToString(" · ").ifBlank {
            val hasSiblings = allSeasons.count { it.seasonNumber == season.seasonNumber } > 1
            if (hasSiblings && season.partNumber != null) "Part ${season.partNumber}" else "Season ${season.seasonNumber}"
        }
    }
}
