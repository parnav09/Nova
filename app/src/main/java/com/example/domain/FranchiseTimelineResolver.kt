package com.example.domain

import com.example.data.remote.UnifiedMediaSummary
import com.example.data.remote.UnifiedRelation
import com.example.data.remote.UnifiedSeasonInfo

data class FranchiseGraphEdge(
    val relationType: String,
    val targetCanonicalKey: String,
    val targetSummary: UnifiedMediaSummary? = null
)

data class FranchiseGraphNode(
    val summary: UnifiedMediaSummary,
    val edges: List<FranchiseGraphEdge> = emptyList()
)

data class ResolvedFranchiseTimeline(
    val seasons: List<UnifiedSeasonInfo>,
    val timeline: List<UnifiedRelation>,
    val extras: List<UnifiedRelation>
)

/**
 * Pure multi-hop franchise resolver:
 * Given ANY starting node in a connected anime franchise graph, traverses PREQUEL, SEQUEL,
 * and SIDE_STORY links across all hops, deduplicates by canonical ID, separates main TV seasons
 * from movies/OVAs/specials, and outputs the EXACT same chronological season count and timeline
 * regardless of which season is opened.
 */
object FranchiseTimelineResolver {
    val TRAVERSED_RELATIONS = setOf("PREQUEL", "SEQUEL", "SIDE_STORY")
    private val MAIN_SEASON_FORMATS = setOf("TV", "TV_SHORT", "ONA")
    private val EXTRA_FORMATS = setOf("MOVIE", "OVA", "SPECIAL")

    fun isMainSeason(summary: UnifiedMediaSummary): Boolean {
        val format = summary.providerFormat?.uppercase()?.trim().orEmpty()
        if (format in EXTRA_FORMATS) return false
        if (summary.mediaType.equals("movie", ignoreCase = true)) return false
        if (summary.mediaType.equals("manga", ignoreCase = true)) return false
        return format.isBlank() || format in MAIN_SEASON_FORMATS
    }

    fun isExtraEntry(summary: UnifiedMediaSummary): Boolean {
        val format = summary.providerFormat?.uppercase()?.trim().orEmpty()
        if (summary.mediaType.equals("manga", ignoreCase = true)) return false
        return format in EXTRA_FORMATS || summary.mediaType.equals("movie", ignoreCase = true)
    }

    fun isValidTimelineEntry(summary: UnifiedMediaSummary): Boolean {
        if (summary.mediaType.equals("manga", ignoreCase = true)) return false
        val format = summary.providerFormat?.uppercase()?.trim().orEmpty()
        if (format in setOf("MUSIC", "MANGA", "NOVEL", "ONE_SHOT")) return false
        return isMainSeason(summary) || isExtraEntry(summary)
    }

    private fun sortableDate(raw: String): String {
        val cleaned = raw.trim()
        if (cleaned.isBlank()) return "9999-99-99"
        return when {
            cleaned.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) -> cleaned
            cleaned.matches(Regex("^\\d{4}-\\d{2}$")) -> "$cleaned-28"
            cleaned.matches(Regex("^\\d{4}$")) -> "$cleaned-12-31"
            else -> cleaned.take(10).ifBlank { "9999-99-99" }
        }
    }

    private fun isUpcoming(summary: UnifiedMediaSummary): Boolean =
        summary.airingStatus.equals("upcoming", ignoreCase = true)

    private val chronologicalComparator = compareBy<UnifiedMediaSummary>(
        { if (isUpcoming(it)) 1 else 0 },
        { sortableDate(it.releaseDate) },
        { if (isMainSeason(it)) 0 else 1 },
        { FranchiseSeasonEngine.extractSeasonNumberFromAny(it.title, it.altTitles) ?: it.seasonNumber ?: 99 },
        { FranchiseSeasonEngine.extractPartNumberFromAny(it.title, it.altTitles) ?: 0 },
        { it.providerId.toIntOrNull() ?: Int.MAX_VALUE }
    )

    private fun parseYearMonthDay(raw: String): Triple<Int, Int, Int>? {
        val clean = raw.trim()
        val full = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$").matchEntire(clean)
        if (full != null) {
            return Triple(
                full.groupValues[1].toInt(),
                full.groupValues[2].toInt(),
                full.groupValues[3].toInt()
            )
        }
        val ym = Regex("^(\\d{4})-(\\d{2})$").matchEntire(clean)
        if (ym != null) {
            return Triple(ym.groupValues[1].toInt(), ym.groupValues[2].toInt(), 1)
        }
        val y = Regex("^(\\d{4})$").matchEntire(clean)
        if (y != null) {
            return Triple(y.groupValues[1].toInt(), 6, 1)
        }
        return null
    }

    private fun approxMonthsBetween(earlierRaw: String, laterRaw: String): Int? {
        val a = parseYearMonthDay(earlierRaw) ?: return null
        val b = parseYearMonthDay(laterRaw) ?: return null
        return (b.first - a.first) * 12 + (b.second - a.second)
    }

    private fun normalizedArcWords(title: String): Set<String> {
        val subtitle = when {
            title.contains(':') -> title.substringAfter(':')
            title.contains(" - ") -> title.substringAfter(" - ")
            else -> return emptySet()
        }
        val stop = setOf("the", "of", "and", "in", "to", "a", "an", "part", "cour", "half", "season", "pt", "arc", "final")
        return subtitle.lowercase()
            .replace(Regex("[^a-z0-9\\s]+"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 3 && it !in stop && !it.all(Char::isDigit) }
            .toSet()
    }

    private fun isImplicitSplitCourContinuation(prev: UnifiedMediaSummary, next: UnifiedMediaSummary): Boolean {
        val prevArc = normalizedArcWords(prev.title)
        val nextArc = normalizedArcWords(next.title)
        if (prevArc.isNotEmpty() && nextArc.isNotEmpty()) {
            val shared = prevArc.intersect(nextArc).size
            val minSize = minOf(prevArc.size, nextArc.size)
            if (shared > 0 && shared.toFloat() / minSize >= 0.5f) return true
        }
        // Short gap (<= 9 months) immediately following a single-cour (<= 13 ep) season
        val prevIsSingleCour = prev.totalEpisodes != null && prev.totalEpisodes in 1..13
        val gapMonths = approxMonthsBetween(prev.releaseDate, next.releaseDate)
        if (prevIsSingleCour && gapMonths != null && gapMonths in 0..9) return true
        // Explicit "continuation" / "second half" / Japanese "kouhen" keyword in title or alt titles
        val allText = (listOf(next.title) + next.altTitles).joinToString(" ").lowercase()
        return allText.contains("second half") ||
            allText.contains("2nd half") ||
            allText.contains("cour 2") ||
            allText.contains("2nd cour") ||
            allText.contains("kouhen") ||
            allText.contains("kōhen") ||
            allText.contains("後編")
    }

    fun resolve(
        currentSummary: UnifiedMediaSummary,
        graph: Map<String, FranchiseGraphNode>,
        directOtherRelations: List<UnifiedRelation> = emptyList()
    ): ResolvedFranchiseTimeline {
        val currentKey = CanonicalMediaMatcher.canonicalKey(currentSummary.source, currentSummary.providerId)

        // Collect all reachable nodes inside the connected component (deduplicated by canonical key)
        val collected = LinkedHashMap<String, UnifiedMediaSummary>()
        val visited = HashSet<String>()
        val queue = ArrayDeque<String>()

        collected[currentKey] = currentSummary
        visited.add(currentKey)
        queue.add(currentKey)

        while (queue.isNotEmpty()) {
            val nodeKey = queue.removeFirst()
            val node = graph[nodeKey] ?: continue
            collected.putIfAbsent(nodeKey, node.summary)

            for (edge in node.edges) {
                val rel = edge.relationType.uppercase().trim()
                if (rel !in TRAVERSED_RELATIONS) continue
                val targetSummary = edge.targetSummary ?: graph[edge.targetCanonicalKey]?.summary ?: continue
                if (!isValidTimelineEntry(targetSummary)) continue

                val key = CanonicalMediaMatcher.canonicalKey(targetSummary.source, targetSummary.providerId)
                collected.putIfAbsent(key, targetSummary)
                if (visited.add(key)) {
                    queue.add(key)
                }
            }
        }

        val validEntries = collected.values
            .filter(::isValidTimelineEntry)
            .distinctBy { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
            .sortedWith(chronologicalComparator)

        val mainEntries = validEntries.filter(::isMainSeason)
        val extraEntries = validEntries.filter(::isExtraEntry)

        // Build unified main TV seasons list starting from S1 with unique split-cour labels (e.g. S3, S3 P2)
        val seasons = if (mainEntries.size > 1) {
            val distinctSeasonTotal = mutableSetOf<Int>()
            val usedLabels = mutableSetOf<String>()
            var currentSeason = 0
            var currentPart = 1
            var prevEntry: UnifiedMediaSummary? = null

            val labeledEntries = mainEntries.mapIndexed { idx, s ->
                val explicitSeason = FranchiseSeasonEngine.extractSeasonNumberFromAny(s.title, s.altTitles)
                val explicitPart = FranchiseSeasonEngine.extractPartNumberFromAny(s.title, s.altTitles)
                val prev = prevEntry

                val (assignedSeason, assignedPart) = when {
                    idx == 0 -> {
                        val base = explicitSeason ?: 1
                        val pt = explicitPart ?: 1
                        currentSeason = base
                        currentPart = pt
                        base to pt
                    }
                    // Explicit split-cour continuation of the previous season (e.g. "Part 2", "Cour 2", "2nd Half")
                    explicitPart != null && explicitPart >= 2 && (explicitSeason == null || explicitSeason == currentSeason) -> {
                        val resolvedPart = if (explicitPart > currentPart) explicitPart else currentPart + 1
                        currentPart = resolvedPart
                        currentSeason to resolvedPart
                    }
                    // Two entries explicitly share the same season number (e.g. two "Season 3" entries) -> next part!
                    explicitSeason != null && explicitSeason == currentSeason -> {
                        val nextPt = currentPart + 1
                        currentPart = nextPt
                        currentSeason to nextPt
                    }
                    // True new season with explicit higher season number (e.g. "Season 4")
                    explicitSeason != null && explicitSeason > currentSeason -> {
                        // Never jump straight to e.g. "S4 P2" when no S4 P1 exists!
                        if (explicitPart != null && explicitPart >= 2 && currentSeason > 0) {
                            val resolvedPart = if (explicitPart > currentPart) explicitPart else currentPart + 1
                            currentPart = resolvedPart
                            currentSeason to resolvedPart
                        } else {
                            currentSeason = explicitSeason
                            currentPart = 1
                            currentSeason to 1
                        }
                    }
                    // Implicit split-cour continuation (shared arc subtitle, Kouhen, or sequel airing shortly after a 1-cour season)
                    explicitSeason == null && prev != null && isImplicitSplitCourContinuation(prev, s) -> {
                        val nextPt = currentPart + 1
                        currentPart = nextPt
                        currentSeason to nextPt
                    }
                    // True new season without explicit number -> strictly increment (e.g. S3 -> S4)
                    else -> {
                        currentSeason += 1
                        currentPart = 1
                        currentSeason to 1
                    }
                }

                prevEntry = s
                Triple(s, Pair(assignedSeason, assignedPart), explicitPart)
            }

            // Post-pass invariant: NEVER emit S{N} P2+ when no S{N} (part 1) exists in the list.
            val partOneSeasons = labeledEntries
                .filter { it.second.second == 1 }
                .map { it.second.first }
                .toSet()
            val maxPartBySeason = mutableMapOf<Int, Int>()
            val normalizedEntries = labeledEntries.map { (s, seasonAndPart, explicitPart) ->
                var (assignedSeason, finalPart) = seasonAndPart
                if (finalPart >= 2 && assignedSeason !in partOneSeasons) {
                    val prevSeason = assignedSeason - 1
                    if ((explicitPart != null && explicitPart >= 2) && prevSeason in maxPartBySeason) {
                        assignedSeason = prevSeason
                        finalPart = (maxPartBySeason[prevSeason] ?: 1) + 1
                    } else {
                        finalPart = 1
                    }
                }
                val prevMax = maxPartBySeason[assignedSeason] ?: 0
                if (finalPart <= prevMax) {
                    finalPart = prevMax + 1
                }
                maxPartBySeason[assignedSeason] = finalPart
                var label = if (finalPart >= 2) "S$assignedSeason P$finalPart" else "S$assignedSeason"
                while (label in usedLabels) {
                    finalPart += 1
                    label = "S$assignedSeason P$finalPart"
                }
                maxPartBySeason[assignedSeason] = maxOf(maxPartBySeason[assignedSeason] ?: 0, finalPart)
                usedLabels.add(label)
                distinctSeasonTotal.add(assignedSeason)
                Triple(s, Pair(assignedSeason, finalPart), label)
            }
            val seasonCount = distinctSeasonTotal.size
            normalizedEntries.map { (s, seasonAndPart, label) ->
                val (assignedSeason, finalPart) = seasonAndPart
                val isCurrent = CanonicalMediaMatcher.canonicalKey(s.source, s.providerId) == currentKey
                val upcoming = isUpcoming(s)
                UnifiedSeasonInfo(
                    seasonNumber = assignedSeason,
                    title = s.title,
                    episodeCount = s.totalEpisodes,
                    providerId = s.providerId,
                    source = s.source,
                    airingStatus = s.airingStatus,
                    posterUrl = s.posterUrl,
                    year = s.releaseDate.take(4),
                    isUpcoming = upcoming,
                    isCurrent = isCurrent,
                    summary = s.copy(
                        seasonNumber = assignedSeason,
                        seasonCount = seasonCount,
                        isMultiSeason = true
                    ),
                    partNumber = finalPart.takeIf { it >= 2 },
                    label = label
                )
            }
        } else {
            emptyList()
        }

        val seasonInfoByKey = seasons.associateBy {
            CanonicalMediaMatcher.canonicalKey(it.source, it.providerId)
        }
        val distinctSeasonCount = seasons.map { it.seasonNumber }.toSet().size

        // Build unified chronological timeline with consistent role labels (never flips between PREQUEL/SEQUEL!)
        val timeline = validEntries.map { entry ->
            val key = CanonicalMediaMatcher.canonicalKey(entry.source, entry.providerId)
            val format = entry.providerFormat?.uppercase()?.trim().orEmpty()
            val seasonInfo = seasonInfoByKey[key]
            val label = when {
                isMainSeason(entry) && seasonInfo != null -> {
                    if (seasonInfo.partNumber != null && seasonInfo.partNumber >= 2) {
                        "SEASON ${seasonInfo.seasonNumber} P${seasonInfo.partNumber}"
                    } else {
                        "SEASON ${seasonInfo.seasonNumber}"
                    }
                }
                isMainSeason(entry) -> "MAIN SERIES"
                format == "MOVIE" || entry.mediaType.equals("movie", ignoreCase = true) -> "MOVIE"
                format == "OVA" -> "OVA"
                format == "SPECIAL" -> "SPECIAL"
                else -> "SIDE STORY"
            }
            val enrichedSummary = if (seasonInfo != null && seasons.size > 1) {
                entry.copy(seasonNumber = seasonInfo.seasonNumber, seasonCount = distinctSeasonCount, isMultiSeason = true)
            } else {
                entry
            }
            UnifiedRelation(relationType = label, summary = enrichedSummary)
        }

        val extraKeys = extraEntries.map { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }.toSet()
        val extras = timeline.filter {
            CanonicalMediaMatcher.canonicalKey(it.summary.source, it.summary.providerId) in extraKeys
        }

        // Preserve non-franchise direct relations (e.g. ADAPTATION manga) appended only if not already in timeline
        val timelineKeys = timeline.map { CanonicalMediaMatcher.canonicalKey(it.summary.source, it.summary.providerId) }.toSet()
        val mergedExtras = directOtherRelations.filter { rel ->
            val k = CanonicalMediaMatcher.canonicalKey(rel.summary.source, rel.summary.providerId)
            k !in timelineKeys && rel.relationType.uppercase() in setOf("ADAPTATION", "PARENT", "SPIN_OFF")
        }.distinctBy { CanonicalMediaMatcher.canonicalKey(it.summary.source, it.summary.providerId) }

        return ResolvedFranchiseTimeline(
            seasons = seasons,
            timeline = timeline,
            extras = extras + mergedExtras
        )
    }
}
