package com.example.domain

import com.example.data.local.MediaItemEntity
import com.example.data.remote.UnifiedMediaSummary
import java.util.Locale

/**
 * Tier 1 pinned Franchise / Universe Playlist card displayed at the top of Universal Search.
 */
data class FranchisePlaylistPreview(
    val universeKey: String,
    val universeName: String,
    val providerScope: String,
    val emblem: EmblemKind,
    val accentHex: String,
    val monogram: String,
    val mainlineCount: Int,
    val movieCount: Int,
    val totalCanonCount: Int,
    val inVaultCount: Int,
    val previewPosterUrls: List<String>,
    val canonSummaries: List<UnifiedMediaSummary>
) {
    val allTracked: Boolean get() = totalCanonCount > 0 && inVaultCount >= totalCanonCount
    val missingCount: Int get() = (totalCanonCount - inVaultCount).coerceAtLeast(0)
}

/**
 * Clean 4-tier watch-order hierarchy for Universal Search results:
 * Tier 1: Pinned Franchise / Universe Playlist card(s)
 * Tier 2: Mainline series in logical watch sequence
 * Tier 3: Key movies
 * Tier 4: Collapsed extras (OVA / ONA / Special / Recap / minor shorts)
 */
data class GroupedSearchResults(
    val playlistCards: List<FranchisePlaylistPreview> = emptyList(),
    val mainline: List<UnifiedMediaSummary> = emptyList(),
    val keyMovies: List<UnifiedMediaSummary> = emptyList(),
    val extras: List<UnifiedMediaSummary> = emptyList(),
    val isCuratedGrouping: Boolean = false
) {
    val hasAnyResults: Boolean
        get() = playlistCards.isNotEmpty() || mainline.isNotEmpty() || keyMovies.isNotEmpty() || extras.isNotEmpty()

    val flatItems: List<UnifiedMediaSummary>
        get() = mainline + keyMovies + extras
}

object SearchTierGrouper {

    private val EXTRA_FORMATS = setOf("OVA", "ONA", "SPECIAL", "TV_SHORT", "MUSIC", "PV", "CM")
    private val RECAP_REGEX = Regex("\\b(recap|summary|omnibus|digest|flashback|mini[- ]?anime|chibi|omake)\\b", RegexOption.IGNORE_CASE)

    fun group(
        query: String,
        rankedItems: List<UnifiedMediaSummary>,
        catalog: StoryBlueprintCatalog,
        vaultItems: List<MediaItemEntity>,
        selectedCategory: String
    ): GroupedSearchResults {
        val trimmed = query.trim()
        val cat = selectedCategory.lowercase(Locale.ROOT)
        val liveByKey = rankedItems.associateBy { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
        val vaultByKey = CanonicalMediaMatcher.buildVaultMap(vaultItems)

        val matchedBlueprints = if (trimmed.length >= 2 && cat !in setOf("kdrama")) {
            val direct = catalog.findMatchingBlueprints(trimmed)
            if (direct.isNotEmpty()) {
                direct
            } else {
                // Also recognize when top ranked result belongs to a curated universe (e.g., searching "Iron Man")
                rankedItems.take(3).mapNotNull { item ->
                    catalog.findForProvider(
                        source = item.source,
                        providerId = item.providerId,
                        franchiseKey = item.franchiseKey,
                        title = item.title
                    )
                }.distinctBy { it.key }.take(1)
            }
        } else {
            emptyList()
        }.filter { bp ->
            when (cat) {
                "manga" -> false
                "movies" -> bp.nodes.any { it.mediaType.equals("movie", ignoreCase = true) }
                "anime" -> bp.providerScope != "tmdb"
                "series" -> bp.nodes.any { it.mediaType.equals("series", ignoreCase = true) || it.mediaType.equals("anime", ignoreCase = true) }
                else -> true
            }
        }.take(2)

        val playlistCards = matchedBlueprints.map { bp ->
            buildPlaylistPreview(bp, liveByKey, vaultByKey, vaultItems)
        }

        val primaryBp = matchedBlueprints.firstOrNull()
        val blueprintOrderIndex = if (primaryBp != null) {
            val map = LinkedHashMap<String, Int>()
            primaryBp.nodes.forEachIndexed { idx, node ->
                map.putIfAbsent(node.canonicalKey, idx)
            }
            map
        } else emptyMap()

        // Ensure curated canon mainline & key movie entries appear in Tiers 2/3 even during instant offline alias hits
        val combinedPool = LinkedHashMap<String, UnifiedMediaSummary>()
        rankedItems.forEach { item ->
            combinedPool.putIfAbsent(CanonicalMediaMatcher.canonicalKey(item.source, item.providerId), item)
        }
        if (primaryBp != null && (cat == "all" || cat == "anime" || cat == "movies" || cat == "series")) {
            primaryBp.nodes
                .distinctBy { it.canonicalKey }
                .filter { !it.canonClass.isPureFiller }
                .forEach { node ->
                    val summary = nodeToSummary(node, liveByKey[node.canonicalKey])
                    if (UniversalSearchEngine.matchesCategory(summary, cat)) {
                        combinedPool.putIfAbsent(node.canonicalKey, summary)
                    }
                }
        }

        val allCandidates = combinedPool.values.toList()
        val mainlineList = mutableListOf<UnifiedMediaSummary>()
        val keyMoviesList = mutableListOf<UnifiedMediaSummary>()
        val extrasList = mutableListOf<UnifiedMediaSummary>()

        allCandidates.forEach { item ->
            val fmt = item.providerFormat?.uppercase(Locale.ROOT).orEmpty()
            val isMovie = item.mediaType.equals("movie", ignoreCase = true) || fmt == "MOVIE"
            val isRecapOrExtra = fmt in EXTRA_FORMATS || RECAP_REGEX.containsMatchIn(item.title)
            val isInPrimaryBp = CanonicalMediaMatcher.canonicalKey(item.source, item.providerId) in blueprintOrderIndex
            val isStandaloneOna = fmt == "ONA" && (item.totalEpisodes ?: 0) >= 6 && !RECAP_REGEX.containsMatchIn(item.title)

            when {
                isRecapOrExtra && !isStandaloneOna && !isInPrimaryBp -> extrasList.add(item)
                isMovie -> {
                    val bpNode = primaryBp?.nodes?.firstOrNull {
                        it.canonicalKey == CanonicalMediaMatcher.canonicalKey(item.source, item.providerId)
                    }
                    if (bpNode != null && bpNode.canonClass.isPureFiller) {
                        extrasList.add(item)
                    } else {
                        keyMoviesList.add(item)
                    }
                }
                else -> mainlineList.add(item)
            }
        }

        val sortedMainline = if (primaryBp != null) {
            mainlineList.sortedWith(
                compareBy<UnifiedMediaSummary>(
                    { blueprintOrderIndex[CanonicalMediaMatcher.canonicalKey(it.source, it.providerId)] ?: 999 },
                    { it.releaseDate.ifBlank { "9999-99-99" } },
                    { it.seasonNumber ?: 99 }
                )
            )
        } else {
            mainlineList.sortedWith(
                compareByDescending<UnifiedMediaSummary> {
                    if (trimmed.isNotEmpty()) FuzzySearchEngine.score(trimmed, it.title, it.altTitles) >= 70 else false
                }.thenBy { it.releaseDate.ifBlank { "9999-99-99" } }
                    .thenBy { it.seasonNumber ?: 99 }
            )
        }

        val sortedMovies = if (primaryBp != null) {
            keyMoviesList.sortedWith(
                compareBy<UnifiedMediaSummary>(
                    { blueprintOrderIndex[CanonicalMediaMatcher.canonicalKey(it.source, it.providerId)] ?: 999 },
                    { it.releaseDate.ifBlank { "9999-99-99" } }
                )
            )
        } else {
            keyMoviesList.sortedBy { it.releaseDate.ifBlank { "9999-99-99" } }
        }

        val sortedExtras = extrasList.sortedBy { it.releaseDate.ifBlank { "9999-99-99" } }

        return GroupedSearchResults(
            playlistCards = playlistCards,
            mainline = sortedMainline,
            keyMovies = sortedMovies,
            extras = sortedExtras,
            isCuratedGrouping = primaryBp != null
        )
    }

    private fun buildPlaylistPreview(
        bp: StoryOrderBlueprint,
        liveByKey: Map<String, UnifiedMediaSummary>,
        vaultByKey: Map<String, MediaItemEntity>,
        vaultItems: List<MediaItemEntity>
    ): FranchisePlaylistPreview {
        val identity = SmartIdentityEngine.resolve(title = bp.name)
        // Confirmed rule: Add to Timeline includes mainline canon & key canon movies only (no pure filler)
        val canonNodes = bp.nodes
            .distinctBy { it.canonicalKey }
            .filter { !it.canonClass.isPureFiller }

        val canonSummaries = canonNodes.map { node ->
            nodeToSummary(node, liveByKey[node.canonicalKey])
        }
        val mainlineCount = canonNodes.count { !it.mediaType.equals("movie", ignoreCase = true) && !it.format.equals("MOVIE", ignoreCase = true) }
        val movieCount = canonNodes.size - mainlineCount

        val inVaultCount = canonNodes.count { node ->
            vaultByKey[node.canonicalKey] != null ||
                CanonicalMediaMatcher.findMatch(
                    activeItems = vaultItems,
                    source = node.source,
                    providerId = node.providerId,
                    title = node.title,
                    mediaType = node.mediaType
                ) != null
        }

        val posters = canonSummaries
            .mapNotNull { it.posterUrl?.takeIf { url -> url.isNotBlank() } }
            .distinct()
            .take(3)

        return FranchisePlaylistPreview(
            universeKey = bp.key,
            universeName = bp.name,
            providerScope = bp.providerScope,
            emblem = identity.emblem,
            accentHex = identity.accentHex,
            monogram = identity.monogram,
            mainlineCount = mainlineCount,
            movieCount = movieCount,
            totalCanonCount = canonNodes.size,
            inVaultCount = inVaultCount,
            previewPosterUrls = posters,
            canonSummaries = canonSummaries
        )
    }

    private fun nodeToSummary(node: BlueprintNode, live: UnifiedMediaSummary?): UnifiedMediaSummary {
        if (live != null) {
            return UniversalSearchEngine.preferOfficialEnglish(
                live.copy(
                    releaseDate = live.releaseDate.ifBlank { node.releaseDate },
                    totalEpisodes = live.totalEpisodes ?: node.totalEpisodes,
                    runtimeMin = live.runtimeMin ?: node.runtimeMin,
                    providerFormat = live.providerFormat ?: node.format.takeIf { it.isNotBlank() }
                )
            )
        }
        val airingStatus = when {
            node.releaseDate.isBlank() -> "finished"
            node.releaseDate > "2026-12-31" -> "upcoming"
            else -> "finished"
        }
        return UnifiedMediaSummary(
            source = node.source,
            providerId = node.providerId,
            mediaType = node.mediaType,
            title = node.title,
            englishTitle = node.title,
            totalEpisodes = node.totalEpisodes ?: if (node.mediaType == "movie") 1 else null,
            runtimeMin = node.runtimeMin,
            providerFormat = node.format.takeIf { it.isNotBlank() },
            airingStatus = airingStatus,
            isOngoing = false,
            releaseDate = node.releaseDate
        )
    }
}
