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
    val extras: List<UnifiedRelation>,
    val harmonizedCurrentSummary: UnifiedMediaSummary? = null
)

/**
 * Pure multi-hop franchise resolver:
 * - Builds the mainline SEASONS chain strictly along PREQUEL/SEQUEL TV links
 *   (or standalone ONA links only when a franchise has zero TV series).
 * - Routes mini-anime ONAs, TV_SHORTs, OVAs, Specials, Recaps/Summaries, and Movies
 *   cleanly into Extras with explicit format badges.
 * - Uses strict split-cour detection (never inventing fake P2/P3/P4 pills from release-date proximity).
 * - Harmonizes official English titles onto anime sequels lacking one (never touching reading formats).
 */
object FranchiseTimelineResolver {
    val SPINE_RELATIONS = setOf("PREQUEL", "SEQUEL")
    val TRAVERSED_RELATIONS = FranchiseCrossCheckGate.ALLOWED_ANILIST_RELATIONS
    private val EXTRA_FORMATS = setOf("MOVIE", "OVA", "OAD", "SPECIAL", "TV_SHORT")
    private val OAD_REGEX = Regex("(?i)\\bOAD\\b")
    private val RECAP_REGEX = Regex("(?i)\\b(recap|summary|digest|soushuuhen|sōshūhen)\\b|総集編")
    private val TRAILING_SEASON_PART_REGEX = Regex(
        "(?i)\\s*(?:[:\\-–—]\\s*)?(?:the\\s+)?(?:final\\s+season|season\\s*\\d+|\\d+(?:st|nd|rd|th)\\s+season|part\\s*\\d+|cour\\s*\\d+|pt\\.?\\s*\\d+|s\\d+)\\s*$"
    )

    fun isRecapEntry(summary: UnifiedMediaSummary, recapKeys: Set<String> = emptySet()): Boolean {
        val key = CanonicalMediaMatcher.canonicalKey(summary.source, summary.providerId)
        if (key in recapKeys) return true
        val candidates = listOfNotNull(summary.title, summary.romajiTitle, summary.englishTitle) + summary.altTitles
        return candidates.any { RECAP_REGEX.containsMatchIn(it) }
    }

    /** True if the entry can act as a mainline season in a graph (optionally allowing standalone ONAs). */
    fun isMainSeason(
        summary: UnifiedMediaSummary,
        allowStandaloneOna: Boolean = false,
        isRecap: Boolean = false
    ): Boolean {
        if (isRecap) return false
        val format = summary.providerFormat?.uppercase()?.trim().orEmpty()
        if (format in EXTRA_FORMATS || format == "MUSIC") return false
        if (summary.mediaType.equals("movie", ignoreCase = true)) return false
        if (summary.mediaType.equals("manga", ignoreCase = true)) return false
        return when (format) {
            "TV", "" -> true
            "ONA" -> allowStandaloneOna
            else -> false
        }
    }

    fun isExtraEntry(
        summary: UnifiedMediaSummary,
        allowStandaloneOna: Boolean = false,
        isRecap: Boolean = false
    ): Boolean {
        if (isRecap) return true
        val format = summary.providerFormat?.uppercase()?.trim().orEmpty()
        if (format == "MUSIC") return true
        if (summary.mediaType.equals("manga", ignoreCase = true)) return true
        if (format in EXTRA_FORMATS || summary.mediaType.equals("movie", ignoreCase = true)) return true
        if (format == "ONA" && !allowStandaloneOna) return true
        return false
    }

    fun isValidTimelineEntry(summary: UnifiedMediaSummary): Boolean {
        if (summary.mediaType.equals("manga", ignoreCase = true)) return false
        val format = summary.providerFormat?.uppercase()?.trim().orEmpty()
        if (format in setOf("MUSIC", "MANGA", "NOVEL", "ONE_SHOT")) return false
        return true
    }

    /** Human-readable format badge label for Extras cards and chips. */
    fun formatBadgeLabel(summary: UnifiedMediaSummary, relationType: String = ""): String {
        val relUpper = relationType.uppercase().trim()
        if (relUpper == "RECAP" || relUpper == "SUMMARY" || isRecapEntry(summary)) return "Recap"
        val format = summary.providerFormat?.uppercase()?.trim().orEmpty()
        val isOad = format == "OAD" || relUpper == "OAD" ||
            OAD_REGEX.containsMatchIn(summary.title) ||
            summary.altTitles.any { OAD_REGEX.containsMatchIn(it) }
        return when {
            format == "MUSIC" || relUpper == "MUSIC" -> "Music"
            format == "NOVEL" || relUpper == "LIGHT_NOVEL" || relUpper == "NOVEL" -> "Light Novel"
            relUpper == "MOVIE" || format == "MOVIE" || summary.mediaType.equals("movie", ignoreCase = true) -> "Movie"
            isOad -> "OAD"
            relUpper == "OVA" || format == "OVA" -> "OVA"
            relUpper == "ONA" || format == "ONA" -> "ONA"
            relUpper == "SPECIAL" || format == "SPECIAL" || format == "TV_SHORT" -> "Special"
            relUpper == "SIDE_STORY" -> "Side Story"
            relUpper == "SPIN_OFF" -> "Spin-off"
            relUpper == "MANGA" || format == "MANGA" || format == "ONE_SHOT" || summary.mediaType.equals("manga", ignoreCase = true) -> "Manga"
            relUpper == "ADAPTATION" -> "Source"
            relUpper == "PARENT" -> "Parent"
            relUpper.startsWith("SEASON") -> relUpper
            else -> "Extra"
        }
    }

    /** Maps any extra relation into one of the 7 clean DetailsScreen EXTRAS groups. */
    fun extraCategoryGroup(summary: UnifiedMediaSummary, relationType: String = ""): String {
        val relUpper = relationType.uppercase().trim()
        val format = summary.providerFormat?.uppercase()?.trim().orEmpty()
        return when {
            relUpper == "RECAP" || relUpper == "SUMMARY" || isRecapEntry(summary) -> "Recaps"
            format == "MUSIC" || relUpper == "MUSIC" -> "Music"
            format == "NOVEL" || relUpper == "LIGHT_NOVEL" || relUpper == "NOVEL" -> "Light Novel"
            format == "MANGA" || format == "ONE_SHOT" || relUpper == "MANGA" ||
                (relUpper == "ADAPTATION" && summary.mediaType.equals("manga", ignoreCase = true)) -> "Manga"
            format == "OVA" || format == "OAD" || format == "ONA" ||
                relUpper == "OVA" || relUpper == "OAD" || relUpper == "ONA" -> "OVA / ONA"
            relUpper == "SIDE_STORY" || relUpper == "SPIN_OFF" || relUpper == "ALTERNATIVE" -> "Side Stories / Spin-offs"
            else -> "Specials / BTS"
        }
    }

    val EXTRA_GROUP_ORDER = listOf(
        "Manga",
        "Light Novel",
        "OVA / ONA",
        "Specials / BTS",
        "Side Stories / Spin-offs",
        "Recaps",
        "Music"
    )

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
        summary.airingStatus.equals("upcoming", ignoreCase = true) ||
            summary.airingStatus.equals("not_yet_released", ignoreCase = true)

    private val chronologicalComparator = compareBy<UnifiedMediaSummary>(
        { if (isUpcoming(it)) 1 else 0 },
        { sortableDate(it.releaseDate) },
        { if (it.providerFormat.equals("TV", ignoreCase = true)) 0 else 1 },
        { FranchiseSeasonEngine.extractSeasonNumberFromAny(it.title, it.altTitles) ?: it.seasonNumber ?: 99 },
        { FranchiseSeasonEngine.extractPartNumberFromAny(it.title, it.altTitles) ?: 0 },
        { it.providerId.toIntOrNull() ?: Int.MAX_VALUE }
    )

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

    /**
     * Strict split-cour detection between two consecutive mainline spine entries:
     * Only triggers on strong arc-subtitle overlap or explicit part/half/cour/kouhen markers.
     * Deliberately avoids grouping unrelated sequels just because they aired within 9 months.
     */
    private fun isImplicitSplitCourContinuation(prev: UnifiedMediaSummary, next: UnifiedMediaSummary): Boolean {
        val prevArc = normalizedArcWords(prev.title)
        val nextArc = normalizedArcWords(next.title)
        if (prevArc.isNotEmpty() && nextArc.isNotEmpty()) {
            val shared = prevArc.intersect(nextArc).size
            val minSize = minOf(prevArc.size, nextArc.size)
            if (shared > 0 && shared.toFloat() / minSize >= 0.5f) return true
        }
        val allText = (listOfNotNull(next.title, next.romajiTitle, next.englishTitle) + next.altTitles)
            .joinToString(" ")
            .lowercase()
        return allText.contains("second half") ||
            allText.contains("2nd half") ||
            allText.contains("cour 2") ||
            allText.contains("2nd cour") ||
            allText.contains("kouhen") ||
            allText.contains("kōhen") ||
            allText.contains("後編")
    }

    private fun stripSeasonPartSuffix(rawEnglish: String): String {
        var result = rawEnglish.trim()
        repeat(2) {
            val next = result.replace(TRAILING_SEASON_PART_REGEX, "").trim().trimEnd(':', '-', '–', '—').trim()
            if (next.length >= 2) result = next
        }
        return result.ifBlank { rawEnglish.trim() }
    }

    private fun deriveEnglishRootTitle(mainEntries: List<UnifiedMediaSummary>): String? {
        for (entry in mainEntries) {
            if (!entry.mediaType.equals("anime", ignoreCase = true)) continue
            val candidate = entry.englishTitle?.takeIf { it.isNotBlank() } ?: continue
            return stripSeasonPartSuffix(candidate)
        }
        return null
    }

    private fun harmonizeAnimeTitle(
        entry: UnifiedMediaSummary,
        englishBase: String?,
        assignedSeason: Int?,
        assignedPart: Int?
    ): UnifiedMediaSummary {
        if (englishBase.isNullOrBlank()) return entry
        if (!entry.mediaType.equals("anime", ignoreCase = true)) return entry
        if (!entry.englishTitle.isNullOrBlank()) return entry
        if (assignedSeason == null) return entry

        val synthesized = buildString {
            append(englishBase)
            if (assignedSeason >= 2) {
                append(" Season ")
                append(assignedSeason)
            }
            if (assignedPart != null && assignedPart >= 2) {
                append(" Part ")
                append(assignedPart)
            }
        }.trim()
        if (synthesized.equals(entry.title, ignoreCase = true)) return entry

        val preservedRomaji = entry.romajiTitle?.takeIf { it.isNotBlank() } ?: entry.title
        val updatedAlts = (listOf(entry.title, preservedRomaji) + entry.altTitles)
            .filter { it.isNotBlank() && !it.equals(synthesized, ignoreCase = true) }
            .distinct()
        return entry.copy(
            title = synthesized,
            romajiTitle = preservedRomaji,
            altTitles = updatedAlts
        )
    }

    fun resolve(
        currentSummary: UnifiedMediaSummary,
        graph: Map<String, FranchiseGraphNode>,
        directOtherRelations: List<UnifiedRelation> = emptyList()
    ): ResolvedFranchiseTimeline {
        val currentKey = CanonicalMediaMatcher.canonicalKey(currentSummary.source, currentSummary.providerId)

        // 1. Collect all reachable entries (mainline + extras) and identify SUMMARY/RECAP targets
        val collected = LinkedHashMap<String, UnifiedMediaSummary>()
        val recapKeys = HashSet<String>()
        val spineAdj = HashMap<String, MutableSet<String>>()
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

                val targetKey = CanonicalMediaMatcher.canonicalKey(targetSummary.source, targetSummary.providerId)
                collected.putIfAbsent(targetKey, targetSummary)
                if (rel == "SUMMARY" || rel == "RECAP") {
                    recapKeys.add(targetKey)
                }
                if (rel in SPINE_RELATIONS) {
                    spineAdj.getOrPut(nodeKey) { mutableSetOf() }.add(targetKey)
                    spineAdj.getOrPut(targetKey) { mutableSetOf() }.add(nodeKey)
                }
                if (visited.add(targetKey)) {
                    queue.add(targetKey)
                }
            }
        }

        val validEntries = collected.values
            .filter(::isValidTimelineEntry)
            .distinctBy { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
            .sortedWith(chronologicalComparator)

        // 2. Determine whether this franchise has mainline TV entries (controls standalone ONA rule)
        val hasMainTvSeries = validEntries.any {
            val fmt = it.providerFormat?.uppercase()?.trim().orEmpty()
            !isRecapEntry(it, recapKeys) &&
                !it.mediaType.equals("movie", ignoreCase = true) &&
                !it.mediaType.equals("manga", ignoreCase = true) &&
                fmt == "TV"
        }
        val allowStandaloneOna = !hasMainTvSeries

        // 3. Build candidate mainline entries and select the connected PREQUEL/SEQUEL spine component
        val mainCandidatesByKey = validEntries
            .filter { isMainSeason(it, allowStandaloneOna = allowStandaloneOna, isRecap = isRecapEntry(it, recapKeys)) }
            .associateBy { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }

        val mainEntries: List<UnifiedMediaSummary> = if (mainCandidatesByKey.size <= 1) {
            mainCandidatesByKey.values.toList()
        } else {
            val compVisited = HashSet<String>()
            val components = mutableListOf<List<UnifiedMediaSummary>>()
            for (seedKey in mainCandidatesByKey.keys) {
                if (!compVisited.add(seedKey)) continue
                val comp = mutableListOf<UnifiedMediaSummary>()
                val cq = ArrayDeque<String>()
                cq.add(seedKey)
                while (cq.isNotEmpty()) {
                    val k = cq.removeFirst()
                    mainCandidatesByKey[k]?.let { comp.add(it) }
                    for (neighbor in spineAdj[k].orEmpty()) {
                        if (neighbor in mainCandidatesByKey && compVisited.add(neighbor)) {
                            cq.add(neighbor)
                        }
                    }
                }
                components.add(comp.sortedWith(chronologicalComparator))
            }
            val currentComponent = components.firstOrNull { comp ->
                comp.any { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) == currentKey }
            }
            currentComponent ?: components.maxWithOrNull(
                compareBy<List<UnifiedMediaSummary>>({ it.size }, {
                    -(sortableDate(it.firstOrNull()?.releaseDate.orEmpty()).replace("-", "").toLongOrNull() ?: 99999999L)
                })
            ).orEmpty()
        }

        val mainKeys = mainEntries.map { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }.toSet()
        val extraEntries = validEntries.filter {
            val k = CanonicalMediaMatcher.canonicalKey(it.source, it.providerId)
            k !in mainKeys && (isExtraEntry(it, allowStandaloneOna = allowStandaloneOna, isRecap = isRecapEntry(it, recapKeys)) || k in mainCandidatesByKey)
        }

        // 4. Derive official English franchise root title (anime-only) for sequels lacking English titles
        val englishRootBase = deriveEnglishRootTitle(mainEntries)

        // 5. Build unified main seasons list with unique split-cour labels (e.g. S3, S3 P2) and orphan guard
        val harmonizedByKey = HashMap<String, UnifiedMediaSummary>()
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
                    explicitPart != null && explicitPart >= 2 && (explicitSeason == null || explicitSeason == currentSeason) -> {
                        val resolvedPart = if (explicitPart > currentPart) explicitPart else currentPart + 1
                        currentPart = resolvedPart
                        currentSeason to resolvedPart
                    }
                    explicitSeason != null && explicitSeason == currentSeason -> {
                        val nextPt = currentPart + 1
                        currentPart = nextPt
                        currentSeason to nextPt
                    }
                    explicitSeason != null && explicitSeason > currentSeason -> {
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
                    explicitSeason == null && prev != null && isImplicitSplitCourContinuation(prev, s) -> {
                        val nextPt = currentPart + 1
                        currentPart = nextPt
                        currentSeason to nextPt
                    }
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
                val key = CanonicalMediaMatcher.canonicalKey(s.source, s.providerId)
                val isCurrent = key == currentKey
                val upcoming = isUpcoming(s)
                val harmonized = harmonizeAnimeTitle(
                    entry = s,
                    englishBase = englishRootBase,
                    assignedSeason = assignedSeason,
                    assignedPart = finalPart.takeIf { it >= 2 }
                ).copy(
                    seasonNumber = assignedSeason,
                    seasonCount = seasonCount,
                    isMultiSeason = true
                )
                val rawAiredForEntry = harmonized.nextAiringEp?.let { (it - 1).coerceAtLeast(0) }
                val resolvedElig = ReleaseEligibilityResolver.resolveFromProvider(
                    mediaType = harmonized.mediaType,
                    seasonNumber = assignedSeason,
                    title = harmonized.title,
                    rawEpisodeCount = harmonized.totalEpisodes,
                    rawAiredCount = rawAiredForEntry,
                    airingStatus = if (upcoming) "upcoming" else harmonized.airingStatus,
                    isOngoing = harmonized.isOngoing,
                    airDateIso = harmonized.releaseDate.ifBlank { null },
                    nextAiringAtUtcMs = harmonized.nextAiringAtUtcMs,
                    releaseStatusLabel = harmonized.releaseStatusLabel,
                    synopsis = harmonized.synopsis
                )
                harmonizedByKey[key] = harmonized
                UnifiedSeasonInfo(
                    seasonNumber = assignedSeason,
                    title = harmonized.title,
                    episodeCount = resolvedElig.safeTotalEpisodes,
                    providerId = harmonized.providerId,
                    source = harmonized.source,
                    airingStatus = if (resolvedElig.isUpcoming) "upcoming" else harmonized.airingStatus,
                    posterUrl = harmonized.posterUrl,
                    year = harmonized.releaseDate.take(4),
                    isUpcoming = resolvedElig.isUpcoming,
                    isCurrent = isCurrent,
                    summary = harmonized,
                    partNumber = finalPart.takeIf { it >= 2 },
                    label = label,
                    airDate = harmonized.releaseDate,
                    nextAiringAtUtcMs = harmonized.nextAiringAtUtcMs,
                    courNumber = resolvedElig.courNumber,
                    announcedTotalCours = resolvedElig.announcedTotalCours,
                    plannedReleaseLabel = resolvedElig.plannedReleaseLabel,
                    episodeCountStatus = resolvedElig.episodeCountStatus.wireValue,
                    verifiedAiredCount = resolvedElig.verifiedAiredCount,
                    scheduledUpcomingCount = resolvedElig.scheduledUpcomingCount,
                    releaseEligibilityState = resolvedElig.releaseEligibilityState.wireValue
                )
            }.let { SeasonPartConsolidator.consolidateSeasons(it) }
        } else {
            emptyList()
        }

        val seasonInfoByKey = seasons.associateBy {
            CanonicalMediaMatcher.canonicalKey(it.source, it.providerId)
        }
        val distinctSeasonCount = seasons.map { it.seasonNumber }.toSet().size

        // 6. Build unified chronological timeline with clean format badges
        val timeline = validEntries.map { entry ->
            val key = CanonicalMediaMatcher.canonicalKey(entry.source, entry.providerId)
            val isMain = key in mainKeys
            val isRecap = isRecapEntry(entry, recapKeys)
            val seasonInfo = seasonInfoByKey[key]
            val label = when {
                isMain && seasonInfo != null -> {
                    if (seasonInfo.partNumber != null && seasonInfo.partNumber >= 2) {
                        "SEASON ${seasonInfo.seasonNumber} P${seasonInfo.partNumber}"
                    } else {
                        "SEASON ${seasonInfo.seasonNumber}"
                    }
                }
                isMain -> "MAIN SERIES"
                isRecap -> "RECAP"
                else -> formatBadgeLabel(entry).uppercase()
            }
            val harmonized = harmonizedByKey[key] ?: if (isMain && seasons.size > 1 && seasonInfo != null) {
                entry.copy(seasonNumber = seasonInfo.seasonNumber, seasonCount = distinctSeasonCount, isMultiSeason = true)
            } else {
                entry
            }
            UnifiedRelation(relationType = label, summary = harmonized)
        }

        val extraKeys = extraEntries.map { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }.toSet()
        val resolvedExtras = timeline.filter {
            CanonicalMediaMatcher.canonicalKey(it.summary.source, it.summary.providerId) in extraKeys
        }

        // Preserve non-franchise direct relations (e.g. ADAPTATION manga, SPIN_OFF) appended cleanly without mixing into SEASONS
        val timelineKeys = timeline.map { CanonicalMediaMatcher.canonicalKey(it.summary.source, it.summary.providerId) }.toSet()
        val mergedOtherExtras = directOtherRelations.filter { rel ->
            val k = CanonicalMediaMatcher.canonicalKey(rel.summary.source, rel.summary.providerId)
            k !in timelineKeys && rel.relationType.uppercase() in setOf("ADAPTATION", "PARENT", "SPIN_OFF", "SUMMARY", "ALTERNATIVE")
        }.distinctBy { CanonicalMediaMatcher.canonicalKey(it.summary.source, it.summary.providerId) }

        val harmonizedCurrent = harmonizedByKey[currentKey]

        return ResolvedFranchiseTimeline(
            seasons = seasons,
            timeline = timeline,
            extras = resolvedExtras + mergedOtherExtras,
            harmonizedCurrentSummary = harmonizedCurrent
        )
    }
}
