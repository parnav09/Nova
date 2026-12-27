package com.example.domain

import com.example.data.remote.UnifiedMediaSummary
import java.util.Locale

/**
 * Resolves per-media-type candidates ("anime", "manga", "series", "movie") from a shared
 * multi-provider search pool inside Add to Vault (+ Sheet).
 *
 * Guarantees that switching tabs immediately displays that exact format's own metadata,
 * artwork, counts, and release info — or null when no matching entry exists for that tab —
 * without ever leaking another tab's metadata or Saved state.
 */
object PlusCrossTabResolver {

    val ALL_TABS = listOf("anime", "manga", "series", "movie")

    /**
     * Resolves the best distinct match for each tab matching the anchored franchise/title.
     */
    fun resolveTabCandidates(
        pool: List<UnifiedMediaSummary>,
        anchorTitle: String,
        anchorAltTitles: List<String> = emptyList(),
        anchorFranchiseKey: String? = null
    ): Map<String, UnifiedMediaSummary> {
        if (pool.isEmpty()) return emptyMap()
        val anchorKeys = buildAnchorKeys(anchorTitle, anchorAltTitles, anchorFranchiseKey)
        if (anchorKeys.isEmpty()) return emptyMap()

        val deduped = pool.distinctBy {
            "${it.mediaType.lowercase(Locale.ROOT)}|${CanonicalMediaMatcher.canonicalKey(it.source, it.providerId)}"
        }

        val matching = deduped.filter { summary -> matchesAnchor(summary, anchorKeys) }
        if (matching.isEmpty()) return emptyMap()

        val byResolvedType = matching.groupBy { summary ->
            ContentClassifierAndRuntimeResolver.resolveMediaType(
                source = summary.source,
                rawType = summary.mediaType,
                rawFormat = summary.providerFormat,
                durationMin = summary.runtimeMin,
                fallbackMediaType = summary.mediaType
            )
        }

        val result = linkedMapOf<String, UnifiedMediaSummary>()

        // 1. Anime tab
        byResolvedType["anime"]
            ?.sortedWith(candidateComparator(anchorTitle, preferTv = true))
            ?.firstOrNull()
            ?.let { result["anime"] = it }

        // 2. Manga tab
        byResolvedType["manga"]
            ?.sortedWith(candidateComparator(anchorTitle, preferTv = false))
            ?.firstOrNull()
            ?.let { result["manga"] = it }

        // 3. Series tab: prefer genuine TMDB/provider TV series match first;
        //    otherwise if AniList reports multiple seasons / announced sequels for this title,
        //    surface a clean Series-typed entry so users can track it under Series independently
        //    while keeping it accessible under Anime.
        val directSeries = byResolvedType["series"]
            ?.sortedWith(candidateComparator(anchorTitle, preferTv = true))
            ?.firstOrNull()
        if (directSeries != null) {
            result["series"] = directSeries
        } else {
            val animeMatches = byResolvedType["anime"].orEmpty()
            val distinctSeasons = animeMatches.mapNotNull { it.seasonNumber }.toSet()
            val hasMultiSeasonOrSequel = distinctSeasons.size >= 2 ||
                animeMatches.any { it.isOngoing || it.airingStatus.equals("upcoming", ignoreCase = true) } ||
                animeMatches.size >= 2 && animeMatches.any {
                    it.providerFormat.equals("TV", ignoreCase = true) || it.seasonNumber != null
                }
            if (hasMultiSeasonOrSequel) {
                val leadAnime = animeMatches
                    .sortedWith(candidateComparator(anchorTitle, preferTv = true))
                    .firstOrNull()
                if (leadAnime != null) {
                    result["series"] = leadAnime.copy(
                        mediaType = "series",
                        providerFormat = "TV"
                    )
                }
            }
        }

        // 4. Movie tab (covers both TMDB movies and AniList theatrical anime movies)
        byResolvedType["movie"]
            ?.sortedWith(candidateComparator(anchorTitle, preferTv = false))
            ?.firstOrNull()
            ?.let { result["movie"] = it }

        return result
    }

    /**
     * Merges a newly tapped/prefilled seed directly into its resolved tab slot while preserving
     * sibling matches from the full search pool.
     */
    fun buildCandidatesFromSeed(
        seed: UnifiedMediaSummary,
        pool: List<UnifiedMediaSummary>
    ): Map<String, UnifiedMediaSummary> {
        val seedType = ContentClassifierAndRuntimeResolver.resolveMediaType(
            source = seed.source,
            rawType = seed.mediaType,
            rawFormat = seed.providerFormat,
            durationMin = seed.runtimeMin,
            fallbackMediaType = seed.mediaType
        )
        val mergedPool = (listOf(seed) + pool).distinctBy {
            "${it.mediaType.lowercase(Locale.ROOT)}|${CanonicalMediaMatcher.canonicalKey(it.source, it.providerId)}"
        }
        val resolved = resolveTabCandidates(
            pool = mergedPool,
            anchorTitle = seed.title,
            anchorAltTitles = seed.altTitles,
            anchorFranchiseKey = seed.franchiseKey
        ).toMutableMap()
        // Always pin the exact entry the user just tapped/selected in its own tab slot
        resolved[seedType] = seed.copy(mediaType = seedType)
        return resolved
    }

    private fun buildAnchorKeys(
        anchorTitle: String,
        anchorAltTitles: List<String>,
        anchorFranchiseKey: String?
    ): Set<String> {
        val keys = linkedSetOf<String>()
        fun addKey(raw: String?) {
            if (raw.isNullOrBlank()) return
            val full = FuzzySearchEngine.compactKey(raw)
            if (full.length >= 2) keys.add(full)
            val franchise = FranchiseSeasonEngine.franchiseKey(raw)
            if (!franchise.isNullOrBlank()) {
                val fKey = FuzzySearchEngine.compactKey(franchise)
                if (fKey.length >= 2) keys.add(fKey)
            }
            val base = raw.substringBefore(":").substringBefore(" - ").trim()
            if (base.length >= 3) {
                val bKey = FuzzySearchEngine.compactKey(base)
                if (bKey.length >= 3) keys.add(bKey)
            }
        }
        addKey(anchorTitle)
        anchorAltTitles.forEach { addKey(it) }
        addKey(anchorFranchiseKey)
        return keys
    }

    private fun matchesAnchor(summary: UnifiedMediaSummary, anchorKeys: Set<String>): Boolean {
        val candidateRaw = buildList {
            add(summary.title)
            addAll(summary.altTitles)
            summary.romajiTitle?.let(::add)
            summary.franchiseKey?.let(::add)
        }
        return candidateRaw.any { raw ->
            val compact = FuzzySearchEngine.compactKey(raw)
            val fCompact = FranchiseSeasonEngine.franchiseKey(raw)?.let { FuzzySearchEngine.compactKey(it) }.orEmpty()
            val base = raw.substringBefore(":").substringBefore(" - ").trim()
            val bCompact = FuzzySearchEngine.compactKey(base)
            anchorKeys.any { anchor ->
                (compact.isNotEmpty() && (compact == anchor || (anchor.length >= 4 && compact.contains(anchor)) || (compact.length >= 4 && anchor.contains(compact)))) ||
                    (fCompact.isNotEmpty() && (fCompact == anchor || (anchor.length >= 4 && fCompact.contains(anchor)) || (fCompact.length >= 4 && anchor.contains(fCompact)))) ||
                    (bCompact.length >= 4 && bCompact == anchor)
            }
        }
    }

    private fun candidateComparator(
        anchorTitle: String,
        preferTv: Boolean
    ): Comparator<UnifiedMediaSummary> {
        val anchorKey = FuzzySearchEngine.compactKey(anchorTitle)
        return compareBy<UnifiedMediaSummary> { cand ->
            val exactTitle = FuzzySearchEngine.compactKey(cand.title) == anchorKey
            val exactAlt = cand.altTitles.any { FuzzySearchEngine.compactKey(it) == anchorKey }
            when {
                exactTitle -> 0
                exactAlt -> 1
                else -> 2
            }
        }.thenBy { cand ->
            if (!preferTv) 0
            else when (cand.providerFormat?.uppercase(Locale.ROOT)) {
                "TV" -> 0
                "TV_SHORT", "ONA" -> 1
                "OVA" -> 2
                "SPECIAL" -> 3
                else -> 1
            }
        }.thenByDescending { cand ->
            cand.publicRating ?: 0f
        }.thenBy { cand ->
            cand.seasonNumber ?: 99
        }
    }
}
