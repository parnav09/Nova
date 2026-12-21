package com.example.domain

import com.example.data.local.MediaItemEntity
import com.example.data.remote.UnifiedMediaSummary
import java.util.Locale

data class SearchFilterResult(
    val items: List<UnifiedMediaSummary>,
    val hiddenCategoryCounts: Map<String, Int>,
    val didYouMeanSuggestions: List<String>,
    val matchedAltTitles: Map<String, String>
)

data class CachedSearchEntry(
    val items: List<UnifiedMediaSummary>,
    val fetchedAtMs: Long,
    val scope: String
)

/**
 * Thread-safe bounded in-memory LRU cache for instant 0ms search backspacing & repeat lookups.
 */
class SearchMemoryCache(
    private val maxEntries: Int = 60,
    val freshTtlMs: Long = 15L * 60_000L,
    val staleTtlMs: Long = 24L * 60L * 60_000L
) {
    private val map = object : LinkedHashMap<String, CachedSearchEntry>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSearchEntry>?): Boolean =
            size > maxEntries
    }

    @Synchronized
    fun getFresh(key: String, nowMs: Long = System.currentTimeMillis()): CachedSearchEntry? {
        val entry = map[key] ?: return null
        return if (nowMs - entry.fetchedAtMs <= freshTtlMs) entry else null
    }

    @Synchronized
    fun getStale(key: String, nowMs: Long = System.currentTimeMillis()): CachedSearchEntry? {
        val entry = map[key] ?: return null
        return if (nowMs - entry.fetchedAtMs <= staleTtlMs) entry else null
    }

    @Synchronized
    fun put(key: String, items: List<UnifiedMediaSummary>, scope: String, nowMs: Long = System.currentTimeMillis()) {
        map[key] = CachedSearchEntry(items = items, fetchedAtMs = nowMs, scope = scope)
    }

    @Synchronized
    fun clear() {
        map.clear()
    }
}

/**
 * Unified Search Intelligence, Strict Multi-Media Filtering & Ranking Engine.
 * Powers Anime, Manga, Movies, Series, and K-Dramas across AniList + TMDB.
 */
object UniversalSearchEngine {
    val CATEGORY_CHIPS: List<Pair<String, String>> = listOf(
        "all" to "All",
        "anime" to "Anime",
        "manga" to "Manga",
        "movies" to "Movies",
        "series" to "Series",
        "kdrama" to "K-Drama"
    )

    val GENRE_CHIPS: List<String> = listOf(
        "Action",
        "Fantasy",
        "Sci-Fi",
        "Thriller",
        "Drama",
        "Romance",
        "Mystery",
        "Comedy",
        "Horror"
    )

    val YEAR_CHIPS: List<Pair<String, String>> = listOf(
        "2026" to "2026",
        "2025" to "2025",
        "2024" to "2024",
        "2020s" to "2020s",
        "2010s" to "2010s",
        "classic" to "Classic"
    )

    val DISCOVERY_TAGS: List<Pair<String, String>> = listOf(
        "top_rated" to "Top Rated",
        "airing_now" to "Airing Now",
        "upcoming" to "Upcoming"
    )

    /** Extra shortcuts complementing FuzzySearchEngine (popular K-Dramas, movies, franchises). */
    private val EXTRA_ALIASES: Map<String, List<String>> = mapOf(
        "cloy" to listOf("Crash Landing on You"),
        "dots" to listOf("Descendants of the Sun"),
        "goblin" to listOf("Guardian: The Lonely and Great God"),
        "aouad" to listOf("All of Us Are Dead"),
        "sqg" to listOf("Squid Game"),
        "sg2" to listOf("Squid Game"),
        "qot" to listOf("Queen of Tears"),
        "tws" to listOf("The Glory"),
        "kda" to listOf("Vincenzo"),
        "lotr" to listOf("The Lord of the Rings"),
        "sw" to listOf("Star Wars"),
        "got" to listOf("Game of Thrones"),
        "hotd" to listOf("House of the Dragon"),
        "bb" to listOf("Breaking Bad"),
        "bcs" to listOf("Better Call Saul"),
        "tlou" to listOf("The Last of Us"),
        "hp" to listOf("Harry Potter"),
        "mcu" to listOf("Avengers"),
        "atsv" to listOf("Spider-Man: Across the Spider-Verse"),
        "itsv" to listOf("Spider-Man: Into the Spider-Verse"),
        "tdk" to listOf("The Dark Knight"),
        "st" to listOf("Stranger Things")
    )

    fun expandQueries(raw: String, catalog: StoryBlueprintCatalog = StoryBlueprintCatalog()): List<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val stripped = StoryBlueprintCatalog.stripRegionalSearchNoise(trimmed).ifBlank { trimmed }
        val key = FuzzySearchEngine.compactKey(stripped)
        val out = linkedSetOf<String>()
        // 1. Offline catalog aliases (instant 0ms, supports acronyms, native, Romaji, K-drama, Hindi-transliterated)
        catalog.findAliasMatches(trimmed).forEach { alias ->
            if (alias.query.isNotBlank()) out.add(alias.query)
            if (alias.displayTitle.isNotBlank()) out.add(alias.displayTitle)
        }
        // 2. Built-in fallback shortcuts
        EXTRA_ALIASES[key]?.forEach { out.add(it) }
        FuzzySearchEngine.expandSearchQueries(stripped).forEach { out.add(it) }
        if (!stripped.equals(trimmed, ignoreCase = true)) {
            out.add(stripped)
        }
        return out.toList()
    }

    /** Ensures official English title is always displayed as primary title when available. */
    fun preferOfficialEnglish(item: UnifiedMediaSummary): UnifiedMediaSummary {
        val eng = item.englishTitle?.trim()?.takeIf { it.isNotBlank() } ?: return item
        if (eng == item.title) return item
        val nextAlts = (listOf(item.title) + item.altTitles).distinct().filter { it.isNotBlank() && it != eng }
        return item.copy(title = eng, altTitles = nextAlts)
    }

    fun cacheKeyFor(query: String): String =
        "search_v2:" + FuzzySearchEngine.compactKey(query).ifBlank { query.trim().lowercase(Locale.ROOT) }

    fun normalizeScope(category: String): String = when (category.lowercase(Locale.ROOT)) {
        "manga" -> "anilist_manga"
        "anime" -> "anilist_anime"
        "movies" -> "movies"
        "kdrama" -> "tmdb_tv"
        "series" -> "series"
        else -> "all"
    }

    fun needsAniListAnime(category: String): Boolean = category.lowercase(Locale.ROOT) in setOf("all", "anime", "movies", "series")
    fun needsAniListManga(category: String): Boolean = category.lowercase(Locale.ROOT) in setOf("all", "manga")
    fun needsTmdb(category: String): Boolean = category.lowercase(Locale.ROOT) in setOf("all", "movies", "series", "kdrama")

    fun extractYear(releaseDate: String?): Int? {
        if (releaseDate.isNullOrBlank()) return null
        val m = Regex("(19|20)\\d{2}").find(releaseDate) ?: return null
        return m.value.toIntOrNull()
    }

    fun resolveMediaType(item: UnifiedMediaSummary): String =
        ContentClassifierAndRuntimeResolver.resolveMediaType(
            source = item.source,
            rawType = item.mediaType,
            rawFormat = item.providerFormat,
            durationMin = item.runtimeMin,
            fallbackMediaType = item.mediaType
        )

    /** True when an entry is a live-action Korean drama series (strictly excluding anime/manga/movies). */
    fun isKDrama(item: UnifiedMediaSummary): Boolean {
        val resolved = resolveMediaType(item)
        if (resolved != "series") return false
        val origin = item.originCountry?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (origin == "KR" || origin == "KO") return true
        return item.genres.any { it.equals("K-Drama", ignoreCase = true) || it.equals("Korean Drama", ignoreCase = true) }
    }

    fun matchesCategory(item: UnifiedMediaSummary, category: String): Boolean {
        val resolved = resolveMediaType(item)
        return when (category.lowercase(Locale.ROOT)) {
            "all" -> true
            "anime" -> resolved == "anime"
            "manga" -> resolved == "manga"
            "movies", "movie" -> resolved == "movie"
            "series", "tv" -> resolved == "series"
            "kdrama" -> isKDrama(item)
            else -> true
        }
    }

    fun matchesGenre(item: UnifiedMediaSummary, genre: String?): Boolean {
        if (genre.isNullOrBlank()) return true
        val target = genre.trim().lowercase(Locale.ROOT)
        return item.genres.any { g ->
            val gl = g.lowercase(Locale.ROOT)
            gl == target || gl.contains(target) || (target == "sci-fi" && gl.contains("science"))
        }
    }

    fun matchesYear(item: UnifiedMediaSummary, yearFilter: String?): Boolean {
        if (yearFilter.isNullOrBlank()) return true
        val year = extractYear(item.releaseDate) ?: return false
        return when (yearFilter.lowercase(Locale.ROOT)) {
            "2026" -> year == 2026
            "2025" -> year == 2025
            "2024" -> year == 2024
            "2020s" -> year in 2020..2029
            "2010s" -> year in 2010..2019
            "classic" -> year < 2010
            else -> year.toString() == yearFilter
        }
    }

    fun matchesDiscoveryTag(item: UnifiedMediaSummary, tag: String?): Boolean {
        if (tag.isNullOrBlank()) return true
        return when (tag.lowercase(Locale.ROOT)) {
            "top_rated" -> (item.publicRating ?: 0f) >= 7.8f
            "airing_now" -> item.isOngoing || item.airingStatus.equals("airing", ignoreCase = true) || item.airingStatus.equals("releasing", ignoreCase = true)
            "upcoming" -> item.airingStatus.equals("upcoming", ignoreCase = true) || item.airingStatus.equals("not_yet_released", ignoreCase = true) ||
                (extractYear(item.releaseDate) ?: 0) >= 2026 && item.publicRating == null
            else -> true
        }
    }

    fun categoryDisplayLabel(categoryKey: String): String =
        CATEGORY_CHIPS.firstOrNull { it.first.equals(categoryKey, ignoreCase = true) }?.second
            ?: categoryKey.replaceFirstChar { it.uppercase() }

    /**
     * Unified deduplication, relevance scoring, strict category/genre/year/tag filtering,
     * hidden-category rescue calculation, alternate-title hint extraction, and "Did you mean...?" suggestions.
     */
    fun processAndFilter(
        rawPool: List<UnifiedMediaSummary>,
        query: String,
        selectedCategory: String,
        selectedGenre: String? = null,
        selectedYear: String? = null,
        discoveryTag: String? = null,
        vaultItems: List<MediaItemEntity> = emptyList(),
        didYouMeanCorpus: List<UnifiedMediaSummary> = emptyList(),
        catalog: StoryBlueprintCatalog = StoryBlueprintCatalog()
    ): SearchFilterResult {
        val trimmed = query.trim()
        val variants = if (trimmed.isNotEmpty()) expandQueries(trimmed, catalog) else emptyList()
        val vaultKeys = vaultItems.map { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }.toSet()
        val vaultTitles = vaultItems.map { CanonicalMediaMatcher.titleKey(it.title) }.filter { it.isNotEmpty() }.toSet()

        // Cross-provider canonical deduplication + English-first primary title enforcement
        val deduped = rawPool
            .distinctBy { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
            .map { item -> preferOfficialEnglish(item.copy(mediaType = resolveMediaType(item))) }

        val scored = if (trimmed.isEmpty()) {
            deduped.map { item ->
                val baseScore = ((item.publicRating ?: 6.0f) * 8f).toInt()
                val vaultBoost = if (isVaultCompanion(item, vaultKeys, vaultTitles)) 4 else 0
                ScoredItem(item, baseScore + vaultBoost, null)
            }
        } else {
            val allScored = deduped.map { item ->
                val bestVariantScore = variants.maxOf { v -> FuzzySearchEngine.score(v, item.title, item.altTitles) }
                val directTitleScore = variants.maxOf { v -> FuzzySearchEngine.score(v, item.title, emptyList()) }
                val matchedAlt = if (directTitleScore < 72 && bestVariantScore >= 52) {
                    item.altTitles.firstOrNull { alt ->
                        variants.any { v -> FuzzySearchEngine.score(v, alt, emptyList()) >= 60 }
                    }
                } else null
                val ratingTie = ((item.publicRating ?: 0f) * 0.6f).toInt()
                val vaultTie = if (isVaultCompanion(item, vaultKeys, vaultTitles)) 5 else 0
                ScoredItem(item, bestVariantScore + ratingTie + vaultTie, matchedAlt, bestVariantScore)
            }
            val hasStrong = allScored.any { it.rawMatchScore >= 68 }
            allScored.filter { if (hasStrong) it.rawMatchScore >= 46 else it.rawMatchScore >= 38 }
        }

        // Apply Genre, Year & Discovery Tag first so hidden-category rescue counts respect active facets
        val facetMatched = scored.filter { entry ->
            matchesGenre(entry.item, selectedGenre) &&
                matchesYear(entry.item, selectedYear) &&
                matchesDiscoveryTag(entry.item, discoveryTag)
        }

        // Strict category filtering
        val catNorm = selectedCategory.lowercase(Locale.ROOT)
        val filtered = facetMatched.filter { matchesCategory(it.item, catNorm) }

        val hiddenCounts = linkedMapOf<String, Int>()
        if (catNorm != "all" && filtered.isEmpty() && facetMatched.isNotEmpty()) {
            listOf("anime", "manga", "movies", "series", "kdrama").forEach { candidateCat ->
                if (candidateCat != catNorm) {
                    val count = facetMatched.count { matchesCategory(it.item, candidateCat) }
                    if (count > 0) hiddenCounts[candidateCat] = count
                }
            }
        }

        val ranked = filtered.sortedWith(
            compareByDescending<ScoredItem> { it.totalScore }
                .thenByDescending { it.item.publicRating ?: 0f }
                .thenByDescending { extractYear(it.item.releaseDate) ?: 0 }
        )

        val altTitleHints = linkedMapOf<String, String>()
        ranked.forEach { entry ->
            if (!entry.matchedAlt.isNullOrBlank()) {
                altTitleHints[CanonicalMediaMatcher.canonicalKey(entry.item.source, entry.item.providerId)] = entry.matchedAlt
            }
        }

        val suggestions = if (ranked.isEmpty() && trimmed.length >= 2) {
            buildDidYouMeanSuggestions(trimmed, (rawPool + didYouMeanCorpus), catalog)
        } else {
            emptyList()
        }

        return SearchFilterResult(
            items = ranked.map { it.item },
            hiddenCategoryCounts = hiddenCounts,
            didYouMeanSuggestions = suggestions,
            matchedAltTitles = altTitleHints
        )
    }

    private fun isVaultCompanion(
        item: UnifiedMediaSummary,
        vaultKeys: Set<String>,
        vaultTitles: Set<String>
    ): Boolean {
        val cKey = CanonicalMediaMatcher.canonicalKey(item.source, item.providerId)
        if (cKey in vaultKeys) return true
        val tKey = CanonicalMediaMatcher.titleKey(item.title)
        return tKey.isNotEmpty() && tKey in vaultTitles
    }

    /** Generates up to 3 closest correction suggestions when a query yields zero results. */
    fun buildDidYouMeanSuggestions(
        query: String,
        pool: List<UnifiedMediaSummary>,
        catalog: StoryBlueprintCatalog = StoryBlueprintCatalog()
    ): List<String> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        val qCompact = FuzzySearchEngine.compactKey(trimmed)
        if (qCompact.isEmpty()) return emptyList()

        val candidates = linkedSetOf<String>()
        catalog.aliases.forEach { candidates.add(it.displayTitle) }
        EXTRA_ALIASES.values.flatten().forEach { candidates.add(it) }
        FuzzySearchEngine.resolveAliases(trimmed).forEach { candidates.add(it) }
        pool.forEach { candidates.add(it.title) }

        return candidates
            .asSequence()
            .filter { !it.equals(trimmed, ignoreCase = true) }
            .map { title -> title to FuzzySearchEngine.score(trimmed, title, emptyList()) }
            .filter { (_, score) -> score >= 34 }
            .sortedByDescending { (_, score) -> score }
            .map { (title, _) -> title }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .take(3)
            .toList()
    }

    /** Computes non-overlapping highlight ranges for inline champagne-gold match emphasis. */
    fun findMatchRanges(text: String, query: String): List<IntRange> {
        val trimmed = query.trim()
        if (text.isEmpty() || trimmed.isEmpty()) return emptyList()
        val tokens = expandQueries(trimmed)
            .flatMap { it.split(Regex("\\s+")) }
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .sortedByDescending { it.length }

        if (tokens.isEmpty()) return emptyList()
        val lowerText = text.lowercase(Locale.ROOT)
        val rawRanges = mutableListOf<IntRange>()
        for (tok in tokens) {
            val idx = lowerText.indexOf(tok.lowercase(Locale.ROOT))
            if (idx >= 0) {
                rawRanges.add(idx until (idx + tok.length).coerceAtMost(text.length))
            }
        }
        if (rawRanges.isEmpty()) return emptyList()
        // Merge overlapping ranges cleanly
        val sorted = rawRanges.sortedBy { it.first }
        val merged = mutableListOf<IntRange>()
        var current = sorted.first()
        for (i in 1 until sorted.size) {
            val next = sorted[i]
            if (next.first <= current.last + 1) {
                current = current.first..maxOf(current.last, next.last)
            } else {
                merged.add(current)
                current = next
            }
        }
        merged.add(current)
        return merged
    }

    private data class ScoredItem(
        val item: UnifiedMediaSummary,
        val totalScore: Int,
        val matchedAlt: String?,
        val rawMatchScore: Int = totalScore
    )
}
