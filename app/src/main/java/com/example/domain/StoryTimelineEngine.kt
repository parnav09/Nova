package com.example.domain

import com.example.data.local.VaultWorkView
import com.example.data.remote.UnifiedMediaDetails
import com.example.data.remote.UnifiedMediaSummary
import java.util.Locale

enum class TimelineStatusTab(val key: String, val label: String) {
    WATCHING("watching", "Watching"),
    COMPLETED("completed", "Completed"),
    ALL("all", "All");

    companion object {
        fun fromKey(key: String?): TimelineStatusTab = when (key?.lowercase(Locale.ROOT)) {
            "completed" -> COMPLETED
            "all" -> ALL
            else -> WATCHING
        }
    }
}

data class EnrichedTimelineHub(
    val franchiseKey: String,
    val franchiseName: String,
    val emblem: EmblemKind,
    val accentHex: String,
    val monogram: String,
    val timeline: ResolvedStoryTimeline,
    val vaultItems: List<VaultWorkView>,
    val nextAiringAt: Long? = null,
    val hasDropToday: Boolean = false,
    val watchingCount: Int = 0,
    val completedCount: Int = 0,
    val plannedCount: Int = 0,
    val droppedCount: Int = 0,
    val logoUrl: String? = null,
    val watchedMinutes: Int = 0,
    val remainingMinutes: Int = 0,
    val hasVerifiedRuntimeTotals: Boolean = false,
    val releasedNodeCount: Int = 0,
    val completedReleasedCount: Int = 0,
    val upcomingNodeCount: Int = 0,
    val hasUpcoming: Boolean = false,
    val isCompletedTimeline: Boolean = false,
    val releasedProgressFraction: Float = 0f,
    val exactDurationTooltip: String = ""
)

/**
 * Single source of truth for resolving BOTH:
 * - My Order (in-universe story sequence, episode-to-movie breakpoints, canon/filler filtering)
 * - Release Order (strict oldest-to-newest real-world air/release date)
 * across BOTH AniList (Anime) and TMDB (Movies, Series, K-Dramas & Cinematic Universes).
 */
object StoryTimelineEngine {

    private fun sortableReleaseDate(raw: String): String {
        val cleaned = raw.trim()
        if (cleaned.isBlank()) return "9999-99-99"
        return when {
            cleaned.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) -> cleaned
            cleaned.matches(Regex("^\\d{4}-\\d{2}$")) -> "$cleaned-28"
            cleaned.matches(Regex("^\\d{4}$")) -> "$cleaned-12-31"
            else -> cleaned.take(10).ifBlank { "9999-99-99" }
        }
    }

    private fun isUpcomingNode(status: String?, releaseDate: String?): Boolean =
        MediaTerminology.isUnreleased(status, releaseDate)

    private fun verifiedRuntimeOrNull(
        isUpcoming: Boolean,
        liveRuntime: Int?,
        localItem: VaultWorkView?,
        blueprintRuntime: Int? = null
    ): Int? {
        if (isUpcoming) return null
        val liveOk = liveRuntime?.takeIf { it > 0 }
        if (liveOk != null) return liveOk
        val localOk = localItem?.takeIf {
            it.runtimeSource.equals("provider", ignoreCase = true) ||
                it.runtimeSource.equals("user", ignoreCase = true)
        }?.runtimeMin?.takeIf { it > 0 }
        if (localOk != null) return localOk
        return blueprintRuntime?.takeIf { it > 0 }
    }

    private fun formatBadgeFor(format: String, mediaType: String): String {
        val fmt = format.uppercase(Locale.ROOT).trim()
        return when {
            fmt == "ONE_SHOT" -> "One-Shot"
            fmt == "LIGHT_NOVEL" || fmt == "NOVEL" -> "Novel"
            mediaType.equals("manga", ignoreCase = true) || fmt == "MANGA" -> "Manga"
            fmt == "MOVIE" || mediaType.equals("movie", ignoreCase = true) -> "Movie"
            fmt == "OAD" -> "OAD"
            fmt == "OVA" -> "OVA"
            fmt == "ONA" -> "ONA"
            fmt == "RECAP" -> "Recap"
            fmt == "TV_SHORT" -> "Short"
            fmt == "SPECIAL" -> "Special"
            mediaType.equals("series", ignoreCase = true) -> "Series"
            else -> "Anime"
        }
    }

    private fun resolveEffectiveFilter(
        groupKey: String,
        globalSkipFiller: Boolean,
        perFranchiseSkipFiller: Map<String, Boolean>,
        perFranchiseContentFilters: Map<String, TimelineContentFilter>
    ): TimelineContentFilter {
        perFranchiseContentFilters[groupKey]?.let { return it }
        val legacySkipFiller = perFranchiseSkipFiller[groupKey] ?: globalSkipFiller
        return TimelineContentFilter(includeFillers = !legacySkipFiller)
    }

    private fun isVerifiedExtraCandidate(
        franchiseName: String,
        franchiseMediaTypes: List<String>,
        title: String,
        mediaType: String,
        format: String,
        totalEpisodes: Int?,
        isBlueprintVerified: Boolean
    ): Boolean {
        val category = TimelineContentClassifier.classifyNodeCategory(
            format = format,
            mediaType = mediaType,
            canonClass = StoryCanonClass.CANON,
            title = title
        )
        if (category.isCore) return true
        val expectedFamily = when {
            franchiseMediaTypes.any { it.lowercase(Locale.ROOT) in setOf("manga", "manhwa", "manhua", "comic", "novel") } &&
                franchiseMediaTypes.none { it.lowercase(Locale.ROOT) in setOf("anime", "series", "movie", "tv") } -> "manga"
            else -> "video"
        }
        return IdentityIntegrityGate.verifyTimelineExtra(
            franchiseName = franchiseName,
            expectedMediaFamily = expectedFamily,
            candidateTitle = title,
            candidateFormat = format,
            candidateMediaType = mediaType,
            candidateEpisodeCount = totalEpisodes,
            explicitBlueprintMember = isBlueprintVerified
        ).isVerified
    }

    /**
     * Resolves a full timeline for the Details Page (mixing curated blueprints, live remote graph, and Vault progress).
     */
    fun resolveForDetails(
        details: UnifiedMediaDetails,
        vaultItems: List<VaultWorkView>,
        catalog: StoryBlueprintCatalog,
        orderMode: TimelineOrderMode,
        canonMode: CanonMode,
        collectionId: String? = null,
        contentFilter: TimelineContentFilter? = null
    ): ResolvedStoryTimeline {
        val currentSummary = details.summary
        val currentKey = CanonicalMediaMatcher.canonicalKey(currentSummary.source, currentSummary.providerId)

        val liveMap = LinkedHashMap<String, UnifiedMediaSummary>()
        liveMap[currentKey] = currentSummary
        details.relations.forEach { rel ->
            liveMap.putIfAbsent(CanonicalMediaMatcher.canonicalKey(rel.summary.source, rel.summary.providerId), rel.summary)
        }
        details.extras.forEach { ex ->
            liveMap.putIfAbsent(CanonicalMediaMatcher.canonicalKey(ex.summary.source, ex.summary.providerId), ex.summary)
        }
        details.seasons.forEach { s ->
            s.summary?.let { sum ->
                liveMap.putIfAbsent(CanonicalMediaMatcher.canonicalKey(sum.source, sum.providerId), sum)
            }
        }

        val blueprint = catalog.findForProvider(
            source = currentSummary.source,
            providerId = currentSummary.providerId,
            collectionId = collectionId,
            franchiseKey = currentSummary.franchiseKey,
            title = currentSummary.title
        )

        val effectiveFilter = contentFilter ?: TimelineContentFilter(
            includeFillers = canonMode == CanonMode.INCLUDE_FILLER
        )

        if (blueprint != null) {
            return resolveFromBlueprint(
                blueprint = blueprint,
                liveByKey = liveMap,
                vaultItems = vaultItems,
                orderMode = orderMode,
                canonMode = CanonMode.fromSkipFiller(!effectiveFilter.includeFillers),
                currentDetailKey = currentKey,
                contentFilter = effectiveFilter
            )
        }

        // Tier 2 / Tier 3 fallback: build cleanly from live AniList graph or TMDB collection/relations
        val combined = LinkedHashMap<String, Pair<UnifiedMediaSummary, String>>()
        details.relations.forEach { rel ->
            val k = CanonicalMediaMatcher.canonicalKey(rel.summary.source, rel.summary.providerId)
            combined.putIfAbsent(k, rel.summary to rel.relationType)
        }
        details.extras.forEach { ex ->
            val k = CanonicalMediaMatcher.canonicalKey(ex.summary.source, ex.summary.providerId)
            combined.putIfAbsent(k, ex.summary to ex.relationType)
        }
        if (combined.isEmpty() && details.seasons.size > 1) {
            details.seasons.forEach { s ->
                val sum = s.summary ?: return@forEach
                val k = CanonicalMediaMatcher.canonicalKey(sum.source, sum.providerId)
                combined.putIfAbsent(k, sum to s.label)
            }
        }
        combined.putIfAbsent(currentKey, currentSummary to formatBadgeFor(currentSummary.providerFormat.orEmpty(), currentSummary.mediaType))

        val sourceLabel = if (currentSummary.source == "tmdb" && !collectionId.isNullOrBlank()) {
            "TMDB Collection"
        } else {
            "Live Graph"
        }
        return resolveFromLiveSummaries(
            universeKey = currentSummary.franchiseKey ?: currentKey,
            universeName = currentSummary.title.substringBefore(":").substringBefore(" - ").trim().ifBlank { currentSummary.title },
            entries = combined.values.toList(),
            vaultItems = vaultItems,
            orderMode = orderMode,
            currentDetailKey = currentKey,
            sourceLabel = sourceLabel,
            contentFilter = effectiveFilter
        )
    }

    /**
     * Groups ALL active Vault entries (watching, watchlist, completed, onhold) into rich Franchise Hubs
     * for the Timelines & Tags tab, anchoring completed prequels & movies inside the story rail.
     */
    fun groupVaultItemsForTimelines(
        allItems: List<VaultWorkView>,
        catalog: StoryBlueprintCatalog,
        orderMode: TimelineOrderMode,
        globalSkipFiller: Boolean,
        perFranchiseSkipFiller: Map<String, Boolean> = emptyMap(),
        nowUtcMs: Long = NovaTextUtils.utcNowMs(),
        extraDiscoveredByUniverse: Map<String, List<UnifiedMediaSummary>> = emptyMap(),
        perFranchiseContentFilters: Map<String, TimelineContentFilter> = emptyMap()
    ): List<EnrichedTimelineHub> {
        val eligible = allItems.filter { it.status != "dropped" }
        if (eligible.isEmpty()) return emptyList()

        fun rawGroupKeyFor(item: VaultWorkView): String {
            val identity = SmartIdentityEngine.resolveForItem(item, catalog)
            val bp = catalog.findForProvider(
                source = item.source,
                providerId = item.providerId,
                franchiseKey = identity.franchiseKey,
                title = item.title
            )
            return bp?.key ?: identity.franchiseKey
        }

        // Union-find across curated blueprint keys, SmartIdentityEngine keys, and persisted franchiseId
        // so movies, OVAs, OADs, spin-offs, seasons, and manga never scatter into separate cards.
        val allKeys = mutableSetOf<String>()
        val edges = mutableListOf<Pair<String, String>>()
        val rawKeyByItemId = HashMap<String, String>(allItems.size)
        for (item in allItems) {
            val rk = rawGroupKeyFor(item)
            rawKeyByItemId[item.id] = rk
            allKeys.add(rk)
            val fid = item.franchiseId?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (fid.isNotEmpty() && fid != rk.lowercase(Locale.ROOT)) {
                val bpByFid = catalog.blueprints.firstOrNull { it.key.equals(fid, ignoreCase = true) }?.key
                val target = bpByFid ?: fid
                allKeys.add(target)
                edges.add(rk to target)
            }
        }
        val unifiedMap = FranchiseCrossCheckGate.unifyKeys(allKeys, edges)
        fun groupKeyFor(item: VaultWorkView): String {
            val rk = rawKeyByItemId[item.id] ?: rawGroupKeyFor(item)
            val root = unifiedMap[rk] ?: rk
            // Prefer curated blueprint key if any member maps to a blueprint
            return if (catalog.blueprints.any { it.key == root }) root else rk
        }

        val droppedCountByGroup = allItems
            .filter { it.status == "dropped" }
            .groupingBy { groupKeyFor(it) }
            .eachCount()

        val grouped = eligible.groupBy { groupKeyFor(it) }

        val hubs = grouped.map { (groupKey, items) ->
            val lead = items.minWithOrNull(
                compareBy<VaultWorkView>(
                    { sortableReleaseDate(it.releaseDate) },
                    { it.createdAt },
                    { it.title.lowercase(Locale.ROOT) }
                )
            ) ?: items.first()
            val identity = SmartIdentityEngine.resolveForItem(lead, catalog)
            val blueprint = catalog.blueprints.firstOrNull { it.key == groupKey }
            val contentFilter = resolveEffectiveFilter(
                groupKey = groupKey,
                globalSkipFiller = globalSkipFiller,
                perFranchiseSkipFiller = perFranchiseSkipFiller,
                perFranchiseContentFilters = perFranchiseContentFilters
            )
            val canonMode = CanonMode.fromSkipFiller(!contentFilter.includeFillers)

            val franchiseMediaTypes = items.map { it.mediaType }
            val franchiseNameForGate = blueprint?.name ?: identity.franchiseName
            val discoveredExtras = extraDiscoveredByUniverse[groupKey].orEmpty()
                .filter { cand ->
                    FranchiseCrossCheckGate.isVerifiedForFranchise(
                        candidate = cand,
                        targetUniverseKey = groupKey,
                        targetBlueprint = blueprint,
                        knownCollectionIds = blueprint?.matchCollectionIds.orEmpty()
                    ) && isVerifiedExtraCandidate(
                        franchiseName = franchiseNameForGate,
                        franchiseMediaTypes = franchiseMediaTypes,
                        title = cand.title,
                        mediaType = cand.mediaType,
                        format = cand.providerFormat.orEmpty(),
                        totalEpisodes = cand.totalEpisodes,
                        isBlueprintVerified = false
                    )
                }

            val timeline = if (blueprint != null) {
                val extraLiveMap = discoveredExtras.associateBy {
                    CanonicalMediaMatcher.canonicalKey(it.source, it.providerId)
                }
                val mergedNodes = if (discoveredExtras.isEmpty()) {
                    blueprint.nodes
                } else {
                    val existingKeys = blueprint.nodes.map { it.canonicalKey }.toSet()
                    val appended = discoveredExtras
                        .filter { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) !in existingKeys }
                        .map { d ->
                            BlueprintNode(
                                source = d.source,
                                providerId = d.providerId,
                                mediaType = d.mediaType,
                                title = d.title,
                                format = d.providerFormat.orEmpty(),
                                phase = "Upcoming",
                                releaseDate = d.releaseDate,
                                totalEpisodes = d.totalEpisodes,
                                runtimeMin = d.runtimeMin,
                                canonClass = StoryCanonClass.CANON,
                                posterUrl = d.posterUrl,
                                releaseStatusLabel = d.releaseStatusLabel ?: "UPCOMING"
                            )
                        }
                    blueprint.nodes + appended
                }
                resolveFromBlueprint(
                    blueprint = if (mergedNodes === blueprint.nodes) blueprint else blueprint.copy(nodes = mergedNodes),
                    liveByKey = extraLiveMap,
                    vaultItems = items,
                    orderMode = orderMode,
                    canonMode = canonMode,
                    currentDetailKey = null,
                    contentFilter = contentFilter
                )
            } else {
                val itemEntries = items.map { item ->
                    val inferredFmt = when {
                        item.isMovie -> "MOVIE"
                        item.mediaType.equals("manga", true) -> "MANGA"
                        else -> "TV"
                    }
                    val sum = UnifiedMediaSummary(
                        source = item.source,
                        providerId = item.providerId.ifBlank { item.id },
                        mediaType = item.mediaType,
                        title = item.title,
                        posterUrl = item.posterUrl,
                        accentHex = item.accentA,
                        totalEpisodes = item.totalEpisodes,
                        runtimeMin = item.runtimeMin.takeIf {
                            item.runtimeSource.equals("provider", ignoreCase = true) ||
                                item.runtimeSource.equals("user", ignoreCase = true)
                        },
                        providerFormat = inferredFmt,
                        originCountry = item.originCountry.takeIf { it.isNotBlank() },
                        airingStatus = item.airingStatus,
                        releaseDate = item.releaseDate,
                        nextAiringAtUtcMs = item.nextAiringAt,
                        nextAiringEp = item.nextAiringEp,
                        seasonNumber = item.season
                    )
                    sum to formatBadgeFor(sum.providerFormat.orEmpty(), sum.mediaType)
                }
                val extraEntries = discoveredExtras.map { d ->
                    d to formatBadgeFor(d.providerFormat.orEmpty(), d.mediaType)
                }
                resolveFromLiveSummaries(
                    universeKey = groupKey,
                    universeName = identity.franchiseName,
                    entries = itemEntries + extraEntries,
                    vaultItems = items,
                    orderMode = orderMode,
                    currentDetailKey = null,
                    sourceLabel = "Release Date",
                    contentFilter = contentFilter
                )
            }

            val nextDrop = items.mapNotNull { it.nextAiringAt }.filter { it >= nowUtcMs - 3_600_000L }.minOrNull()
                ?: items.mapNotNull { it.nextAiringAt }.minOrNull()
            val hasToday = items.any { item ->
                item.nextAiringAt?.let { NovaTextUtils.isSameLocalDay(it, nowUtcMs) } == true
            }

            val metrics = computeHubMetrics(timeline, items)

            EnrichedTimelineHub(
                franchiseKey = groupKey,
                franchiseName = blueprint?.name ?: identity.franchiseName,
                emblem = identity.emblem,
                accentHex = identity.accentHex,
                monogram = identity.monogram,
                timeline = timeline,
                vaultItems = items,
                nextAiringAt = nextDrop,
                hasDropToday = hasToday,
                watchingCount = items.count { it.status == "watching" },
                completedCount = items.count { it.status == "completed" },
                plannedCount = items.count { it.status == "watchlist" },
                droppedCount = droppedCountByGroup[groupKey] ?: 0,
                logoUrl = blueprint?.logoUrl ?: timeline.logoUrl,
                watchedMinutes = metrics.watchedMinutes,
                remainingMinutes = metrics.remainingMinutes,
                hasVerifiedRuntimeTotals = metrics.hasVerifiedTotals,
                releasedNodeCount = metrics.releasedNodeCount,
                completedReleasedCount = metrics.completedReleasedCount,
                upcomingNodeCount = metrics.upcomingNodeCount,
                hasUpcoming = metrics.upcomingNodeCount > 0,
                isCompletedTimeline = metrics.isCompletedTimeline,
                releasedProgressFraction = metrics.releasedProgressFraction,
                exactDurationTooltip = metrics.exactDurationTooltip
            )
        }

        return if (orderMode == TimelineOrderMode.RELEASE_ORDER) {
            hubs.sortedWith(
                compareByDescending<EnrichedTimelineHub> { it.hasDropToday }
                    .thenBy { it.timeline.nodes.firstOrNull { n -> n.releaseDate.isNotBlank() }?.releaseDate ?: "9999" }
                    .thenBy { it.franchiseName.lowercase(Locale.ROOT) }
            )
        } else {
            hubs.sortedWith(
                compareByDescending<EnrichedTimelineHub> { it.watchingCount > 0 }
                    .thenByDescending { it.hasDropToday }
                    .thenByDescending { it.timeline.isCuratedBlueprint }
                    .thenByDescending { it.vaultItems.size }
                    .thenBy { it.franchiseName.lowercase(Locale.ROOT) }
            )
        }
    }

    internal fun resolveFromBlueprint(
        blueprint: StoryOrderBlueprint,
        liveByKey: Map<String, UnifiedMediaSummary>,
        vaultItems: List<VaultWorkView>,
        orderMode: TimelineOrderMode,
        canonMode: CanonMode,
        currentDetailKey: String?,
        contentFilter: TimelineContentFilter = TimelineContentFilter(includeFillers = canonMode == CanonMode.INCLUDE_FILLER)
    ): ResolvedStoryTimeline {
        val vaultByKey = CanonicalMediaMatcher.buildVaultMap(vaultItems)
        val profile = TimelineContentClassifier.resolveProfile(
            mediaTypes = blueprint.nodes.map { it.mediaType },
            sources = blueprint.nodes.map { it.source }
        )
        var hiddenFillerCount = 0
        var hiddenExtraCount = 0
        var totalCanonEps = 0
        var totalSkippedFillers = 0
        val availableOptional = mutableSetOf<TimelineContentCategory>()
        var hasSeries = false
        var hasMovies = false

        blueprint.nodes.forEach { bn ->
            val live = liveByKey[bn.canonicalKey]
            val effectiveFormat = bn.format.ifBlank { live?.providerFormat.orEmpty() }
            val cat = TimelineContentClassifier.classifyNodeCategory(
                format = effectiveFormat,
                mediaType = bn.mediaType,
                canonClass = bn.canonClass,
                title = live?.title?.takeIf { it.isNotBlank() } ?: bn.title,
                runtimeMin = live?.runtimeMin ?: bn.runtimeMin
            )
            if (cat == TimelineContentCategory.SERIES) hasSeries = true
            if (cat == TimelineContentCategory.MOVIES) hasMovies = true
            if (!cat.isCore) availableOptional.add(cat)
        }
        if (blueprint.hasFillerContent) availableOptional.add(TimelineContentCategory.FILLERS)

        val effectiveCanonMode = CanonMode.fromSkipFiller(!contentFilter.includeFillers)

        val rawBuilt: List<StoryTimelineNode> = if (orderMode == TimelineOrderMode.RELEASE_ORDER) {
            // Strictly one card per unique canonical entry, sorted oldest -> newest by real-world release date
            val distinctNodes = blueprint.nodes
                .distinctBy { it.canonicalKey }
                .sortedWith(
                    compareBy<BlueprintNode>(
                        {
                            val live = liveByKey[it.canonicalKey]
                            val rel = live?.releaseDate?.takeIf { d -> d.isNotBlank() } ?: it.releaseDate
                            if (isUpcomingNode(live?.airingStatus, rel)) 1 else 0
                        },
                        {
                            val live = liveByKey[it.canonicalKey]
                            sortableReleaseDate(live?.releaseDate?.takeIf { d -> d.isNotBlank() } ?: it.releaseDate)
                        },
                        { it.title.lowercase(Locale.ROOT) }
                    )
                )
            val filteredRelease = mutableListOf<StoryTimelineNode>()
            distinctNodes.forEachIndexed { idx, bn ->
                val live = liveByKey[bn.canonicalKey]
                val effectiveFormat = bn.format.ifBlank { live?.providerFormat.orEmpty() }
                val effectiveTitle = live?.title?.takeIf { it.isNotBlank() } ?: bn.title
                val category = TimelineContentClassifier.classifyNodeCategory(
                    format = effectiveFormat,
                    mediaType = bn.mediaType,
                    canonClass = bn.canonClass,
                    title = effectiveTitle,
                    runtimeMin = live?.runtimeMin ?: bn.runtimeMin
                )
                val visible = TimelineContentClassifier.isNodeVisible(category, contentFilter, profile)
                if (!visible) {
                    if (bn.canonClass.isPureFiller || category == TimelineContentCategory.FILLERS) {
                        hiddenFillerCount++
                        if (bn.episodeStart != null && bn.episodeEnd != null) {
                            totalSkippedFillers += (bn.episodeEnd - bn.episodeStart + 1).coerceAtLeast(0)
                        }
                    }
                    if (!category.isCore) {
                        hiddenExtraCount++
                    }
                    return@forEachIndexed
                }
                val node = buildNode(
                    nodeId = "rel_${idx}_${bn.canonicalKey}",
                    bn = bn,
                    live = live,
                    local = vaultByKey[bn.canonicalKey] ?: findFallbackVaultItem(vaultItems, bn),
                    fillerRanges = blueprint.fillerRangesByKey[bn.canonicalKey].orEmpty(),
                    canonMode = effectiveCanonMode,
                    useFullSeriesBounds = true,
                    currentDetailKey = currentDetailKey
                )
                node.canonEpisodesInSegment?.let { totalCanonEps += it }
                if (effectiveCanonMode == CanonMode.CANON_ONLY) {
                    totalSkippedFillers += node.skippedFillerCount
                }
                filteredRelease.add(node)
            }
            filteredRelease
        } else {
            val filtered = mutableListOf<StoryTimelineNode>()
            blueprint.nodes.forEachIndexed { idx, bn ->
                val live = liveByKey[bn.canonicalKey]
                val effectiveFormat = bn.format.ifBlank { live?.providerFormat.orEmpty() }
                val effectiveTitle = live?.title?.takeIf { it.isNotBlank() } ?: bn.title
                val category = TimelineContentClassifier.classifyNodeCategory(
                    format = effectiveFormat,
                    mediaType = bn.mediaType,
                    canonClass = bn.canonClass,
                    title = effectiveTitle,
                    runtimeMin = live?.runtimeMin ?: bn.runtimeMin
                )
                val visible = TimelineContentClassifier.isNodeVisible(category, contentFilter, profile)
                if (!visible) {
                    if (bn.canonClass.isPureFiller || category == TimelineContentCategory.FILLERS) {
                        hiddenFillerCount++
                        if (bn.episodeStart != null && bn.episodeEnd != null) {
                            totalSkippedFillers += (bn.episodeEnd - bn.episodeStart + 1).coerceAtLeast(0)
                        }
                    }
                    if (!category.isCore) {
                        hiddenExtraCount++
                    }
                    return@forEachIndexed
                }
                val ranges = blueprint.fillerRangesByKey[bn.canonicalKey].orEmpty()
                val node = buildNode(
                    nodeId = "my_${idx}_${bn.canonicalKey}_${bn.episodeStart ?: 0}",
                    bn = bn,
                    live = live,
                    local = vaultByKey[bn.canonicalKey] ?: findFallbackVaultItem(vaultItems, bn),
                    fillerRanges = ranges,
                    canonMode = effectiveCanonMode,
                    useFullSeriesBounds = false,
                    currentDetailKey = currentDetailKey
                )
                node.canonEpisodesInSegment?.let { totalCanonEps += it }
                if (effectiveCanonMode == CanonMode.CANON_ONLY) {
                    totalSkippedFillers += node.skippedFillerCount
                }
                filtered.add(node)
            }
            filtered
        }

        val withUpNext = annotateUpNextAndProgress(rawBuilt)
        val releasedNodes = withUpNext.filterNot { it.isUpcoming }
        val completedCount = releasedNodes.count { it.segmentCompleted }
        val upNextIdx = withUpNext.indexOfFirst { it.isUpNext }.takeIf { it >= 0 }
        val nextBp = findNextBreakpointCallout(withUpNext, upNextIdx)
        val frac = if (releasedNodes.isNotEmpty()) completedCount.toFloat() / releasedNodes.size.toFloat() else 0f

        return ResolvedStoryTimeline(
            universeKey = blueprint.key,
            universeName = blueprint.name,
            orderMode = orderMode,
            canonMode = effectiveCanonMode,
            isCuratedBlueprint = true,
            hasFillerOption = blueprint.hasFillerContent && orderMode == TimelineOrderMode.MY_ORDER,
            nodes = withUpNext,
            hiddenFillerNodeCount = hiddenFillerCount,
            totalCanonEpisodes = totalCanonEps,
            totalSkippedFillerEpisodes = totalSkippedFillers,
            completedNodeCount = completedCount,
            upNextNodeIndex = upNextIdx,
            nextBreakpointCallout = nextBp,
            progressFraction = frac.coerceIn(0f, 1f),
            sourceLabel = "Curated Order",
            logoUrl = blueprint.logoUrl,
            mediaProfile = profile,
            contentFilter = contentFilter,
            availableOptionalCategories = availableOptional,
            hasSeriesEntries = hasSeries,
            hasMovieEntries = hasMovies,
            hiddenExtraNodeCount = hiddenExtraCount
        )
    }

    private fun buildNode(
        nodeId: String,
        bn: BlueprintNode,
        live: UnifiedMediaSummary?,
        local: VaultWorkView?,
        fillerRanges: List<EpisodeRange>,
        canonMode: CanonMode,
        useFullSeriesBounds: Boolean,
        currentDetailKey: String?
    ): StoryTimelineNode {
        val resolvedTitle = live?.title?.takeIf { it.isNotBlank() } ?: local?.title?.takeIf { it.isNotBlank() } ?: bn.title
        val resolvedRelease = live?.releaseDate?.takeIf { it.isNotBlank() }
            ?: local?.releaseDate?.takeIf { it.isNotBlank() }
            ?: bn.releaseDate
        val resolvedStatus = live?.airingStatus?.takeIf { it != "unknown" }
            ?: local?.airingStatus?.takeIf { it != "unknown" }
            ?: if (MediaTerminology.isFutureReleaseDate(resolvedRelease)) "upcoming" else "finished"
        val upcoming = isUpcomingNode(resolvedStatus, resolvedRelease)
        val totalEp = live?.totalEpisodes ?: local?.totalEpisodes ?: bn.totalEpisodes
        val epStart = if (useFullSeriesBounds) null else bn.episodeStart
        val epEnd = if (useFullSeriesBounds) null else bn.episodeEnd

        val isMovieLike = bn.mediaType.equals("movie", ignoreCase = true) ||
            bn.format.equals("MOVIE", ignoreCase = true)
        val effectiveStart = epStart ?: 1
        val effectiveEnd = epEnd ?: totalEp
        val (canonCount, skippedCount) = if (!isMovieLike && effectiveEnd != null && effectiveEnd >= effectiveStart) {
            val fillers = FillerRangeMath.countFillersInRange(effectiveStart, effectiveEnd, fillerRanges)
            val canon = (effectiveEnd - effectiveStart + 1 - fillers).coerceAtLeast(0)
            if (canonMode == CanonMode.CANON_ONLY) canon to fillers else (effectiveEnd - effectiveStart + 1) to fillers
        } else {
            null to 0
        }

        val currentProgress = local?.primaryProgress ?: 0
        val localTotalEp = local?.totalEpisodes
        val segCompleted = when {
            upcoming || local == null -> false
            isMovieLike -> local.status.equals("completed", ignoreCase = true)
            epEnd != null -> local.status.equals("completed", ignoreCase = true) ||
                (local.episode >= epEnd && (localTotalEp == null || epEnd < localTotalEp))
            else -> local.status.equals("completed", ignoreCase = true)
        }

        val fmtBadge = if (bn.format.isNotBlank()) {
            formatBadgeFor(bn.format, bn.mediaType)
        } else {
            formatBadgeFor(live?.providerFormat.orEmpty(), bn.mediaType)
        }

        val effectiveFormat = bn.format.ifBlank { live?.providerFormat.orEmpty() }
        val resolvedRt = verifiedRuntimeOrNull(upcoming, live?.runtimeMin, local, bn.runtimeMin)
        val contentCategory = TimelineContentClassifier.classifyNodeCategory(
            format = effectiveFormat,
            mediaType = bn.mediaType,
            canonClass = bn.canonClass,
            title = resolvedTitle,
            runtimeMin = resolvedRt
        )
        val extraBadge = TimelineContentClassifier.verifiedExtraBadgeLabel(
            format = effectiveFormat,
            mediaType = bn.mediaType,
            canonClass = bn.canonClass,
            title = resolvedTitle,
            runtimeMin = resolvedRt
        )

        return StoryTimelineNode(
            nodeId = nodeId,
            source = bn.source,
            providerId = bn.providerId,
            mediaType = bn.mediaType,
            title = resolvedTitle,
            formatBadge = fmtBadge,
            phase = bn.phase,
            releaseDate = resolvedRelease,
            posterUrl = live?.posterUrl ?: local?.posterUrl ?: bn.posterUrl,
            accentHex = live?.accentHex ?: local?.accentA,
            episodeStart = epStart,
            episodeEnd = epEnd,
            totalEpisodes = totalEp,
            runtimeMin = resolvedRt,
            canonClass = bn.canonClass,
            isBreakpoint = if (useFullSeriesBounds) false else bn.isBreakpoint,
            breakpointNote = if (useFullSeriesBounds) null else bn.breakpointNote,
            isUpcoming = upcoming,
            isInVault = local != null,
            localItemId = local?.id,
            localStatus = local?.status,
            currentProgress = currentProgress,
            segmentCompleted = segCompleted,
            canonEpisodesInSegment = canonCount,
            skippedFillerCount = skippedCount,
            nextAiringAt = live?.nextAiringAtUtcMs ?: local?.nextAiringAt,
            nextAiringEp = live?.nextAiringEp ?: local?.nextAiringEp,
            isCurrentDetail = currentDetailKey != null && bn.canonicalKey == currentDetailKey,
            totalSeasons = local?.totalSeasons,
            wholeSeriesTotalEpisodes = if (local != null && (local.totalSeasons ?: 0) > 1) {
                SeasonMetadataCodec.decode(local.seasonCountsJson).values.sumOf { it.episodeCount ?: 0 }.takeIf { it > 0 }
                    ?: local.totalEpisodes
            } else {
                null
            },
            releaseStatusLabel = when {
                !upcoming -> null
                !live?.releaseStatusLabel.isNullOrBlank() -> live?.releaseStatusLabel
                !bn.releaseStatusLabel.isNullOrBlank() -> bn.releaseStatusLabel
                resolvedRelease.isNotBlank() && MediaTerminology.isFutureReleaseDate(resolvedRelease) -> "SCHEDULED"
                else -> "UPCOMING"
            },
            contentCategory = contentCategory,
            extraBadgeLabel = extraBadge
        )
    }

    private fun resolveFromLiveSummaries(
        universeKey: String,
        universeName: String,
        entries: List<Pair<UnifiedMediaSummary, String>>,
        vaultItems: List<VaultWorkView>,
        orderMode: TimelineOrderMode,
        currentDetailKey: String?,
        sourceLabel: String,
        contentFilter: TimelineContentFilter = TimelineContentFilter.DEFAULT
    ): ResolvedStoryTimeline {
        val vaultByKey = CanonicalMediaMatcher.buildVaultMap(vaultItems)
        val distinct = entries.distinctBy { CanonicalMediaMatcher.canonicalKey(it.first.source, it.first.providerId) }
        val franchiseMediaTypes = distinct.map { it.first.mediaType }
        val profile = TimelineContentClassifier.resolveProfile(
            mediaTypes = franchiseMediaTypes,
            sources = distinct.map { it.first.source },
            originCountries = distinct.mapNotNull { it.first.originCountry?.takeIf { c -> c.isNotBlank() } }
        )

        // Verify live-graph extras through IdentityIntegrityGate so unrelated entries are silently skipped
        val verifiedDistinct = distinct.filter { (s, relHint) ->
            val cat = TimelineContentClassifier.classifyNodeCategory(
                format = s.providerFormat.orEmpty(),
                mediaType = s.mediaType,
                canonClass = StoryCanonClass.CANON,
                title = s.title,
                relationHint = relHint,
                runtimeMin = s.runtimeMin
            )
            if (cat.isCore || CanonicalMediaMatcher.canonicalKey(s.source, s.providerId) == currentDetailKey) {
                true
            } else {
                val expectedFamily = when {
                    franchiseMediaTypes.any { it.lowercase(Locale.ROOT) in setOf("manga", "manhwa", "manhua", "comic", "novel") } &&
                        franchiseMediaTypes.none { it.lowercase(Locale.ROOT) in setOf("anime", "series", "movie", "tv") } -> "manga"
                    else -> "video"
                }
                IdentityIntegrityGate.verifyTimelineExtra(
                    franchiseName = universeName,
                    expectedMediaFamily = expectedFamily,
                    candidateTitle = s.title,
                    candidateFormat = s.providerFormat.orEmpty(),
                    candidateMediaType = s.mediaType,
                    candidateEpisodeCount = s.totalEpisodes,
                    explicitBlueprintMember = false
                ).isVerified
            }
        }

        val sorted = if (orderMode == TimelineOrderMode.RELEASE_ORDER) {
            verifiedDistinct.sortedWith(
                compareBy<Pair<UnifiedMediaSummary, String>>(
                    { if (isUpcomingNode(it.first.airingStatus, it.first.releaseDate)) 1 else 0 },
                    { sortableReleaseDate(it.first.releaseDate) },
                    { it.first.title.lowercase(Locale.ROOT) }
                )
            )
        } else {
            // My Order fallback for uncurated titles: mainline spine first chronologically, side entries placed chronologically alongside
            verifiedDistinct.sortedWith(
                compareBy<Pair<UnifiedMediaSummary, String>>(
                    { if (isUpcomingNode(it.first.airingStatus, it.first.releaseDate)) 1 else 0 },
                    { sortableReleaseDate(it.first.releaseDate) },
                    { it.first.seasonNumber ?: 99 },
                    { it.first.title.lowercase(Locale.ROOT) }
                )
            )
        }

        val availableOptional = mutableSetOf<TimelineContentCategory>()
        var hasSeries = false
        var hasMovies = false
        var hiddenExtraCount = 0
        var hiddenFillerCount = 0

        val nodes = mutableListOf<StoryTimelineNode>()
        sorted.forEachIndexed { idx, (s, relHint) ->
            val key = CanonicalMediaMatcher.canonicalKey(s.source, s.providerId)
            val local = vaultByKey[key]
            val upcoming = isUpcomingNode(s.airingStatus, s.releaseDate)
            val resolvedRt = verifiedRuntimeOrNull(upcoming, s.runtimeMin, local)
            val category = TimelineContentClassifier.classifyNodeCategory(
                format = s.providerFormat.orEmpty(),
                mediaType = s.mediaType,
                canonClass = StoryCanonClass.CANON,
                title = s.title,
                relationHint = relHint,
                runtimeMin = resolvedRt
            )
            if (category == TimelineContentCategory.SERIES) hasSeries = true
            if (category == TimelineContentCategory.MOVIES) hasMovies = true
            if (!category.isCore) availableOptional.add(category)

            if (!TimelineContentClassifier.isNodeVisible(category, contentFilter, profile)) {
                if (!category.isCore) hiddenExtraCount++
                if (category == TimelineContentCategory.FILLERS) hiddenFillerCount++
                return@forEachIndexed
            }

            val isMovie = s.mediaType.equals("movie", ignoreCase = true) || s.providerFormat.equals("MOVIE", ignoreCase = true)
            val completed = when {
                upcoming || local == null -> false
                isMovie -> local.status.equals("completed", ignoreCase = true)
                else -> local.status.equals("completed", ignoreCase = true)
            }
            val badge = FranchiseTimelineResolver.formatBadgeLabel(s, relHint)
                .takeUnless { it == "Extra" || it.startsWith("SEASON") }
                ?: formatBadgeFor(s.providerFormat.orEmpty(), s.mediaType)
            val extraBadge = TimelineContentClassifier.verifiedExtraBadgeLabel(
                format = s.providerFormat.orEmpty(),
                mediaType = s.mediaType,
                canonClass = StoryCanonClass.CANON,
                title = s.title,
                relationHint = relHint,
                runtimeMin = resolvedRt
            )
            nodes.add(
                StoryTimelineNode(
                    nodeId = "${orderMode.key}_${idx}_$key",
                    source = s.source,
                    providerId = s.providerId,
                    mediaType = s.mediaType,
                    title = s.title,
                    formatBadge = badge,
                    phase = null,
                    releaseDate = s.releaseDate,
                    posterUrl = s.posterUrl ?: local?.posterUrl,
                    accentHex = s.accentHex ?: local?.accentA,
                    totalEpisodes = s.totalEpisodes ?: local?.totalEpisodes,
                    runtimeMin = resolvedRt,
                    canonClass = StoryCanonClass.CANON,
                    isBreakpoint = false,
                    isUpcoming = upcoming,
                    isInVault = local != null,
                    localItemId = local?.id,
                    localStatus = local?.status,
                    currentProgress = local?.primaryProgress ?: 0,
                    segmentCompleted = completed,
                    nextAiringAt = s.nextAiringAtUtcMs ?: local?.nextAiringAt,
                    nextAiringEp = s.nextAiringEp ?: local?.nextAiringEp,
                    isCurrentDetail = currentDetailKey != null && key == currentDetailKey,
                    releaseStatusLabel = when {
                        !upcoming -> null
                        !s.releaseStatusLabel.isNullOrBlank() -> s.releaseStatusLabel
                        s.releaseDate.isNotBlank() && MediaTerminology.isFutureReleaseDate(s.releaseDate) -> "SCHEDULED"
                        else -> "UPCOMING"
                    },
                    contentCategory = category,
                    extraBadgeLabel = extraBadge
                )
            )
        }

        val withUpNext = annotateUpNextAndProgress(nodes)
        val releasedNodes = withUpNext.filterNot { it.isUpcoming }
        val completedCount = releasedNodes.count { it.segmentCompleted }
        val upNextIdx = withUpNext.indexOfFirst { it.isUpNext }.takeIf { it >= 0 }
        val frac = if (releasedNodes.isNotEmpty()) completedCount.toFloat() / releasedNodes.size.toFloat() else 0f

        return ResolvedStoryTimeline(
            universeKey = universeKey,
            universeName = universeName,
            orderMode = orderMode,
            canonMode = CanonMode.fromSkipFiller(!contentFilter.includeFillers),
            isCuratedBlueprint = false,
            hasFillerOption = (TimelineContentCategory.FILLERS in availableOptional) && orderMode == TimelineOrderMode.MY_ORDER,
            nodes = withUpNext,
            hiddenFillerNodeCount = hiddenFillerCount,
            completedNodeCount = completedCount,
            upNextNodeIndex = upNextIdx,
            nextBreakpointCallout = null,
            progressFraction = frac.coerceIn(0f, 1f),
            sourceLabel = if (orderMode == TimelineOrderMode.RELEASE_ORDER) "Release Date" else sourceLabel,
            mediaProfile = profile,
            contentFilter = contentFilter,
            availableOptionalCategories = availableOptional,
            hasSeriesEntries = hasSeries,
            hasMovieEntries = hasMovies,
            hiddenExtraNodeCount = hiddenExtraCount
        )
    }

    private fun annotateUpNextAndProgress(nodes: List<StoryTimelineNode>): List<StoryTimelineNode> {
        if (nodes.isEmpty()) return emptyList()
        val upNextIdx = nodes.indexOfFirst { !it.segmentCompleted && !it.isUpcoming }
        return nodes.mapIndexed { idx, node ->
            node.copy(isUpNext = idx == upNextIdx)
        }
    }

    private fun findNextBreakpointCallout(nodes: List<StoryTimelineNode>, upNextIdx: Int?): String? {
        if (nodes.isEmpty()) return null
        val start = (upNextIdx ?: 0).coerceAtLeast(0)
        val bp = nodes.drop(start).firstOrNull { it.isBreakpoint && !it.segmentCompleted } ?: return null
        val note = bp.breakpointNote?.takeIf { it.isNotBlank() }
        return if (note != null) "$note · ${bp.title}" else bp.title
    }

    private data class HubMetrics(
        val watchedMinutes: Int,
        val remainingMinutes: Int,
        val hasVerifiedTotals: Boolean,
        val releasedNodeCount: Int,
        val completedReleasedCount: Int,
        val upcomingNodeCount: Int,
        val isCompletedTimeline: Boolean,
        val releasedProgressFraction: Float,
        val exactDurationTooltip: String
    )

    /**
     * Pure calculator for verified Timeline watch time, time left, and completion lifecycle.
     * Strictly uses verified runtimes only — never invents fake numbers when runtime is missing.
     */
    private fun computeHubMetrics(
        timeline: ResolvedStoryTimeline,
        vaultItems: List<VaultWorkView>
    ): HubMetrics {
        val vaultById = vaultItems.associateBy { it.id }
        var watchedMin = 0
        var remainingMin = 0
        var sawVerified = false
        var releasedCount = 0
        var completedReleased = 0
        var upcomingCount = 0

        for (node in timeline.nodes) {
            if (node.isUpcoming) {
                upcomingCount++
                continue
            }
            releasedCount++
            if (node.segmentCompleted) {
                completedReleased++
            }
            val rt = node.runtimeMin?.takeIf { it > 0 } ?: continue
            val local = node.localItemId?.let { vaultById[it] }
            if (node.isMovieOrSpecial) {
                sawVerified = true
                if (node.segmentCompleted) {
                    watchedMin += rt
                } else {
                    val partial = (local?.watchedMinutes ?: 0).coerceIn(0, rt)
                    watchedMin += partial
                    remainingMin += (rt - partial)
                }
            } else {
                val start = (node.episodeStart ?: 1).coerceAtLeast(1)
                val end = node.episodeEnd ?: node.totalEpisodes ?: 0
                if (end >= start) {
                    sawVerified = true
                    val span = (end - start + 1).coerceAtLeast(1)
                    val done = if (node.segmentCompleted) {
                        span
                    } else {
                        ((node.currentProgress - start + 1).coerceIn(0, span))
                    }
                    watchedMin += done * rt
                    remainingMin += (span - done) * rt
                }
            }
        }

        val isCompleted = releasedCount > 0 && completedReleased >= releasedCount
        val frac = if (releasedCount > 0) (completedReleased.toFloat() / releasedCount.toFloat()).coerceIn(0f, 1f) else 0f
        val tooltip = buildList {
            if (watchedMin > 0) add("${NovaTextUtils.formatExactHours(watchedMin)} watched")
            if (remainingMin > 0) add("${NovaTextUtils.formatExactHours(remainingMin)} left")
        }.joinToString(" · ")

        return HubMetrics(
            watchedMinutes = watchedMin,
            remainingMinutes = remainingMin,
            hasVerifiedTotals = sawVerified && (watchedMin > 0 || remainingMin > 0),
            releasedNodeCount = releasedCount,
            completedReleasedCount = completedReleased,
            upcomingNodeCount = upcomingCount,
            isCompletedTimeline = isCompleted,
            releasedProgressFraction = frac,
            exactDurationTooltip = tooltip
        )
    }

    private fun findFallbackVaultItem(items: List<VaultWorkView>, bn: BlueprintNode): VaultWorkView? {
        return CanonicalMediaMatcher.findMatch(
            activeItems = items,
            source = bn.source,
            providerId = bn.providerId,
            title = bn.title,
            mediaType = bn.mediaType
        )
    }
}
