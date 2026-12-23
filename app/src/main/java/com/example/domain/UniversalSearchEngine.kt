package com.example.domain

import com.example.data.local.MediaItemEntity
import com.example.data.remote.UnifiedMediaSummary
import java.text.Normalizer
import java.util.Locale
import kotlin.math.ln
import kotlin.math.min

data class SearchIntentHint(
    val rawQuery: String,
    val cleanQuery: String,
    val mediaTypeHint: String? = null, // "movie", "series", "anime", "manga", "kdrama"
    val yearHint: Int? = null
)

data class ScoreBreakdown(
    val canonicalKey: String,
    val title: String,
    val mediaType: String,
    val year: Int?,
    val total: Int,
    val textMatchScore: Int,
    val matchReason: String,
    val popularityBonus: Int,
    val voteBonus: Int,
    val ratingBonus: Int,
    val recencyBonus: Int,
    val intentBonus: Int,
    val vaultBonus: Int
)

data class SearchDebugSnapshot(
    val rawQuery: String,
    val cleanQuery: String,
    val mediaTypeHint: String?,
    val yearHint: Int?,
    val activeCategory: String,
    val fetchedPoolSize: Int,
    val mergedPoolSize: Int,
    val topEntries: List<ScoreBreakdown>
)

data class SearchFilterResult(
    val items: List<UnifiedMediaSummary>,
    val hiddenCategoryCounts: Map<String, Int>,
    val didYouMeanSuggestions: List<String>,
    val matchedAltTitles: Map<String, String>,
    val debugSnapshot: SearchDebugSnapshot? = null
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
 * Unified Client-Side Search Relevance Engine (Elasticsearch-inspired, offline-capable).
 * Powers Anime, Manga, Movies, Series, and K-Dramas across AniList + TMDB with:
 * - Accent/punctuation-safe normalization that NEVER drops short/common words
 * - Soft intent parsing ("from tv", "dune 2021", "from movie")
 * - Cross-provider deduplication & metadata merge (ID + normalized title & year)
 * - Single chip-invariant global additive relevance score
 * - Per-result ScoreBreakdown for hidden Developer Logs debugging
 */
object UniversalSearchEngine {
    const val PAGE_SIZE = 20
    const val DEBOUNCE_MS = 500L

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

    fun currentYear(todayIso: String = MediaTerminology.todayIsoDate()): Int =
        todayIso.take(4).toIntOrNull()?.coerceIn(2024, 2100) ?: java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)

    val YEAR_CHIPS: List<Pair<String, String>>
        get() {
            val y = currentYear()
            val decadeStart = (y / 10) * 10
            val prevDecadeStart = decadeStart - 10
            return listOf(
                y.toString() to y.toString(),
                (y - 1).toString() to (y - 1).toString(),
                (y - 2).toString() to (y - 2).toString(),
                "${decadeStart}s" to "${decadeStart}s",
                "${prevDecadeStart}s" to "${prevDecadeStart}s",
                "classic" to "Classic"
            )
        }

    val DISCOVERY_TAGS: List<Pair<String, String>> = listOf(
        "top_rated" to "Top Rated",
        "airing_now" to "Airing Now",
        "upcoming" to "Upcoming"
    )

    private val COMMON_SHORT_WORDS = setOf(
        "from", "it", "up", "us", "her", "you", "the", "dark", "lost", "home",
        "love", "life", "time", "dead", "star", "fire", "blue", "red", "black",
        "white", "man", "girl", "boy", "war", "one", "two", "run", "out", "see",
        "way", "day", "all", "new", "old", "bad", "big", "god", "king", "cars"
    )

    private val TYPE_INTENT_TOKENS: Map<String, String> = mapOf(
        "movie" to "movie",
        "movies" to "movie",
        "film" to "movie",
        "films" to "movie",
        "tv" to "series",
        "series" to "series",
        "show" to "series",
        "shows" to "series",
        "anime" to "anime",
        "manga" to "manga",
        "manhwa" to "manga",
        "manhua" to "manga",
        "drama" to "kdrama",
        "kdrama" to "kdrama",
        "k-drama" to "kdrama"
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
        "st" to listOf("Stranger Things"),
        "tansura" to listOf("That Time I Got Reincarnated as a Slime"),
        "jujtsu" to listOf("Jujutsu Kaisen"),
        "jujutso" to listOf("Jujutsu Kaisen"),
        "narutoo" to listOf("Naruto")
    )

    /**
     * Normalizes text for relevance scoring: trim, collapse spaces, lowercase, strip accents
     * and punctuation. NEVER drops short or common words (From, It, Up, Us, Her, You, Dune, Cars).
     */
    fun normalizeForMatch(raw: String): String {
        if (raw.isBlank()) return ""
        val decomposed = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        return decomposed
            .replace(Regex("[\\-_:'\".,!?/&()\\[\\]{};·•]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Extracts soft media-type and 4-digit year hints (e.g., "from tv" -> clean="from", type="series";
     * "dune 2021" -> clean="dune", year=2021). Falls back to keeping original query if stripping
     * would empty it.
     */
    fun parseIntent(rawQuery: String): SearchIntentHint {
        val trimmed = rawQuery.trim().replace(Regex("\\s+"), " ")
        if (trimmed.isEmpty()) return SearchIntentHint("", "")
        val tokens = trimmed.split(" ")
        if (tokens.size < 2) {
            return SearchIntentHint(rawQuery = trimmed, cleanQuery = trimmed)
        }

        var typeHint: String? = null
        var yearHint: Int? = null
        val kept = mutableListOf<String>()

        for ((idx, tok) in tokens.withIndex()) {
            val low = tok.lowercase(Locale.ROOT).trim { !it.isLetterOrDigit() && it != '-' }
            val mappedType = TYPE_INTENT_TOKENS[low]
            val parsedYear = if (low.matches(Regex("(19\\d{2}|20[0-3]\\d)"))) low.toIntOrNull() else null

            val isEdgeOrTrailing = idx == tokens.lastIndex || idx == tokens.size - 2 || idx == 0
            when {
                typeHint == null && mappedType != null && isEdgeOrTrailing -> {
                    typeHint = mappedType
                }
                yearHint == null && parsedYear != null && isEdgeOrTrailing -> {
                    yearHint = parsedYear
                }
                else -> kept.add(tok)
            }
        }

        val cleaned = kept.joinToString(" ").trim()
        return if (cleaned.isEmpty()) {
            SearchIntentHint(rawQuery = trimmed, cleanQuery = trimmed)
        } else {
            SearchIntentHint(
                rawQuery = trimmed,
                cleanQuery = cleaned,
                mediaTypeHint = typeHint,
                yearHint = yearHint
            )
        }
    }

    /** True when a query is short (<= 5 chars) or a common English word that warrants fetching page 2. */
    fun isShortOrCommonQuery(rawQuery: String): Boolean {
        val clean = normalizeForMatch(parseIntent(rawQuery).cleanQuery)
        if (clean.isEmpty()) return false
        return clean.length <= 5 || clean in COMMON_SHORT_WORDS
    }

    /** Collapses stretched repeated letters (e.g., "narutoo" -> "naruto", "jujutssu" -> "jujutsu"). */
    fun collapseRepeatedChars(raw: String): String {
        if (raw.length < 3) return raw
        val sb = StringBuilder(raw.length)
        var prev = '\u0000'
        for (ch in raw) {
            val low = ch.lowercaseChar()
            if (low == prev && ch.isLetter()) {
                continue
            }
            sb.append(ch)
            prev = if (ch.isLetter()) low else '\u0000'
        }
        return sb.toString()
    }

    /** True when the trimmed query contains meaningful alphanumeric search content (not just punctuation/1 char). */
    fun isMeaningfulQuery(raw: String): Boolean {
        val clean = raw.trim()
        if (clean.length < 2) return false
        return clean.any { it.isLetterOrDigit() } && clean.count { it.isLetterOrDigit() } >= 2
    }

    fun expandQueries(raw: String, catalog: StoryBlueprintCatalog = StoryBlueprintCatalog()): List<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val intent = parseIntent(trimmed)
        val effective = intent.cleanQuery
        val stripped = StoryBlueprintCatalog.stripRegionalSearchNoise(effective).ifBlank { effective }
        val key = FuzzySearchEngine.compactKey(stripped)
        val collapsed = collapseRepeatedChars(stripped)
        val collapsedKey = FuzzySearchEngine.compactKey(collapsed)
        val out = linkedSetOf<String>()
        // 1. Offline catalog aliases (instant 0ms, supports acronyms, native, Romaji, K-drama, Hindi-transliterated)
        catalog.findAliasMatches(effective).forEach { alias ->
            if (alias.query.isNotBlank()) out.add(alias.query)
            if (alias.displayTitle.isNotBlank()) out.add(alias.displayTitle)
        }
        if (!collapsed.equals(effective, ignoreCase = true)) {
            catalog.findAliasMatches(collapsed).forEach { alias ->
                if (alias.query.isNotBlank()) out.add(alias.query)
                if (alias.displayTitle.isNotBlank()) out.add(alias.displayTitle)
            }
        }
        // 2. Built-in fallback shortcuts (check both raw compact key and collapsed duplicate-letter key)
        EXTRA_ALIASES[key]?.forEach { out.add(it) }
        if (collapsedKey != key) {
            EXTRA_ALIASES[collapsedKey]?.forEach { out.add(it) }
        }
        FuzzySearchEngine.expandSearchQueries(stripped).forEach { out.add(it) }
        if (!collapsed.equals(stripped, ignoreCase = true) && collapsed.length >= 2) {
            FuzzySearchEngine.expandSearchQueries(collapsed).forEach { out.add(it) }
            out.add(collapsed)
        }
        if (!stripped.equals(effective, ignoreCase = true)) {
            out.add(stripped)
        }
        out.add(effective)
        return out.toList()
    }

    /** Ensures official English title is always displayed as primary title when available. */
    fun preferOfficialEnglish(item: UnifiedMediaSummary): UnifiedMediaSummary {
        val eng = item.englishTitle?.trim()?.takeIf { it.isNotBlank() } ?: return item
        if (eng == item.title) return item
        val nextAlts = (listOf(item.title) + item.altTitles).distinct().filter { it.isNotBlank() && it != eng }
        return item.copy(title = eng, altTitles = nextAlts)
    }

    fun cacheKeyFor(query: String): String {
        val clean = parseIntent(query).cleanQuery
        return "search_v3:" + FuzzySearchEngine.compactKey(clean).ifBlank { clean.trim().lowercase(Locale.ROOT) }
    }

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
    fun needsTmdbMovies(category: String): Boolean = category.lowercase(Locale.ROOT) in setOf("all", "movies")
    fun needsTmdbTv(category: String): Boolean = category.lowercase(Locale.ROOT) in setOf("all", "series", "kdrama")
    fun needsTmdb(category: String): Boolean = needsTmdbMovies(category) || needsTmdbTv(category)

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
        val norm = yearFilter.trim().lowercase(Locale.ROOT)
        return when {
            norm == "classic" -> year < 2010
            norm.endsWith("s") && norm.length == 5 -> {
                val start = norm.dropLast(1).toIntOrNull() ?: return false
                year in start..(start + 9)
            }
            else -> norm.toIntOrNull()?.let { year == it } ?: false
        }
    }

    fun matchesDiscoveryTag(item: UnifiedMediaSummary, tag: String?): Boolean {
        if (tag.isNullOrBlank()) return true
        val todayIso = MediaTerminology.todayIsoDate()
        val yearNow = currentYear(todayIso)
        return when (tag.lowercase(Locale.ROOT)) {
            "top_rated" -> (item.publicRating ?: 0f) >= 7.8f
            "airing_now" -> item.isOngoing || item.airingStatus.equals("airing", ignoreCase = true) || item.airingStatus.equals("releasing", ignoreCase = true)
            "upcoming" -> MediaTerminology.isUnreleased(item.airingStatus, item.releaseDate, todayIso) ||
                ((extractYear(item.releaseDate) ?: 0) >= yearNow && item.publicRating == null)
            else -> true
        }
    }

    fun categoryDisplayLabel(categoryKey: String): String =
        CATEGORY_CHIPS.firstOrNull { it.first.equals(categoryKey, ignoreCase = true) }?.second
            ?: categoryKey.replaceFirstChar { it.uppercase() }

    /**
     * Merges duplicates first by provider ID, then across providers sharing the same
     * normalized title + broad medium + release year (±1 yr when AniList ↔ TMDB).
     * Never collapses distinct mediums (e.g., Manga vs Anime).
     */
    fun dedupeAndMergeAcrossProviders(rawPool: List<UnifiedMediaSummary>): List<UnifiedMediaSummary> {
        val byId = LinkedHashMap<String, UnifiedMediaSummary>()
        for (raw in rawPool) {
            val normalized = preferOfficialEnglish(raw.copy(mediaType = resolveMediaType(raw)))
            val cKey = CanonicalMediaMatcher.canonicalKey(normalized.source, normalized.providerId)
            val existing = byId[cKey]
            byId[cKey] = if (existing == null) normalized else mergeTwoSummaries(existing, normalized)
        }

        val merged = mutableListOf<UnifiedMediaSummary>()
        for (candidate in byId.values) {
            val candTitle = FuzzySearchEngine.compactKey(candidate.title)
            val candYear = extractYear(candidate.releaseDate)
            val candBroad = broadMedium(candidate.mediaType)

            val matchIdx = if (candTitle.length < 2) -1 else merged.indexOfFirst { existing ->
                val exBroad = broadMedium(existing.mediaType)
                if (exBroad != candBroad) return@indexOfFirst false
                val exTitle = FuzzySearchEngine.compactKey(existing.title)
                if (exTitle != candTitle) return@indexOfFirst false
                val exYear = extractYear(existing.releaseDate)
                when {
                    candYear == null || exYear == null -> existing.source == candidate.source && exBroad == candBroad
                    existing.source != candidate.source && candTitle.length >= 4 -> kotlin.math.abs(exYear - candYear) <= 1
                    else -> exYear == candYear
                }
            }
            if (matchIdx >= 0) {
                merged[matchIdx] = mergeTwoSummaries(merged[matchIdx], candidate)
            } else {
                merged.add(candidate)
            }
        }
        return merged
    }

    private fun broadMedium(mediaType: String): String = when (mediaType.lowercase(Locale.ROOT)) {
        "movie" -> "movie"
        "manga" -> "manga"
        else -> "show" // anime & series unify across AniList ↔ TMDB
    }

    private fun mergeTwoSummaries(a: UnifiedMediaSummary, b: UnifiedMediaSummary): UnifiedMediaSummary {
        // Prefer AniList for anime/manga identity, TMDB for live-action movie/series
        val primary = when {
            a.source == "anilist" && (a.mediaType == "anime" || a.mediaType == "manga") -> a
            b.source == "anilist" && (b.mediaType == "anime" || b.mediaType == "manga") -> b
            a.source == "tmdb" && (a.mediaType == "series" || a.mediaType == "movie") -> a
            b.source == "tmdb" && (b.mediaType == "series" || b.mediaType == "movie") -> b
            else -> a
        }
        val secondary = if (primary === a) b else a
        val combinedAlts = (primary.altTitles + secondary.altTitles + listOfNotNull(secondary.title.takeIf { it != primary.title }))
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals(primary.title, ignoreCase = true) }
            .distinct()
        val maxPop = listOfNotNull(primary.popularity, secondary.popularity).maxOrNull()
        val maxVotes = listOfNotNull(primary.voteCount, secondary.voteCount).maxOrNull()
        val bestRating = when {
            primary.publicRating != null && secondary.publicRating != null ->
                if ((secondary.voteCount ?: 0) > (primary.voteCount ?: 0) * 3) secondary.publicRating else primary.publicRating
            else -> primary.publicRating ?: secondary.publicRating
        }
        return primary.copy(
            altTitles = combinedAlts,
            posterUrl = primary.posterUrl ?: secondary.posterUrl,
            backdropUrl = primary.backdropUrl ?: secondary.backdropUrl,
            accentHex = primary.accentHex ?: secondary.accentHex,
            publicRating = bestRating,
            totalEpisodes = primary.totalEpisodes ?: secondary.totalEpisodes,
            totalChapters = primary.totalChapters ?: secondary.totalChapters,
            runtimeMin = primary.runtimeMin ?: secondary.runtimeMin,
            genres = if (primary.genres.isNotEmpty()) primary.genres else secondary.genres,
            releaseDate = primary.releaseDate.ifBlank { secondary.releaseDate },
            synopsis = primary.synopsis.ifBlank { secondary.synopsis },
            studio = primary.studio.ifBlank { secondary.studio },
            englishTitle = primary.englishTitle ?: secondary.englishTitle,
            romajiTitle = primary.romajiTitle ?: secondary.romajiTitle,
            popularity = maxPop,
            voteCount = maxVotes
        )
    }

    /**
     * Unified deduplication, global additive relevance scoring (chip-invariant!),
     * soft intent boosting, strict category/genre/year/tag filtering, hidden-category rescue,
     * alternate-title hint extraction, "Did you mean...?" suggestions, and debug score snapshot.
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
        val intent = parseIntent(query)
        val cleanQuery = intent.cleanQuery
        val variants = if (cleanQuery.isNotEmpty()) expandQueries(cleanQuery, catalog) else emptyList()
        val vaultKeys = vaultItems.map { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }.toSet()
        val vaultTitles = vaultItems.map { CanonicalMediaMatcher.titleKey(it.title) }.filter { it.isNotEmpty() }.toSet()

        val deduped = dedupeAndMergeAcrossProviders(rawPool)

        val scored = if (cleanQuery.isEmpty()) {
            deduped.map { item ->
                val popBonus = popularityBonus(item.popularity)
                val voteBonus = voteBonus(item.voteCount)
                val ratingBonus = ratingBonus(item.publicRating, item.voteCount)
                val recencyBonus = recencyBonus(extractYear(item.releaseDate))
                val vaultBonus = if (isVaultCompanion(item, vaultKeys, vaultTitles)) 35 else 0
                val total = popBonus + voteBonus + ratingBonus * 2 + recencyBonus + vaultBonus
                ScoredItem(
                    item = item,
                    totalScore = total,
                    matchedAlt = null,
                    breakdown = ScoreBreakdown(
                        canonicalKey = CanonicalMediaMatcher.canonicalKey(item.source, item.providerId),
                        title = item.title,
                        mediaType = item.mediaType,
                        year = extractYear(item.releaseDate),
                        total = total,
                        textMatchScore = 0,
                        matchReason = "browse",
                        popularityBonus = popBonus,
                        voteBonus = voteBonus,
                        ratingBonus = ratingBonus * 2,
                        recencyBonus = recencyBonus,
                        intentBonus = 0,
                        vaultBonus = vaultBonus
                    )
                )
            }
        } else {
            val allScored = deduped.mapNotNull { item ->
                scoreItem(item, variants, intent, vaultKeys, vaultTitles)
            }
            allScored
        }

        // Apply Genre, Year & Discovery Tag first so hidden-category rescue counts respect active facets
        val facetMatched = scored.filter { entry ->
            matchesGenre(entry.item, selectedGenre) &&
                matchesYear(entry.item, selectedYear) &&
                matchesDiscoveryTag(entry.item, discoveryTag)
        }

        // Strict category filtering (NEVER changes the relative global score!)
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
                .thenByDescending { it.breakdown.textMatchScore }
                .thenByDescending { it.item.voteCount ?: 0 }
                .thenByDescending { it.item.popularity ?: 0.0 }
                .thenByDescending { it.item.publicRating ?: 0f }
                .thenByDescending { extractYear(it.item.releaseDate) ?: 0 }
        )

        val altTitleHints = linkedMapOf<String, String>()
        ranked.forEach { entry ->
            if (!entry.matchedAlt.isNullOrBlank()) {
                altTitleHints[CanonicalMediaMatcher.canonicalKey(entry.item.source, entry.item.providerId)] = entry.matchedAlt
            }
        }

        val suggestions = if (ranked.isEmpty() && cleanQuery.length >= 2) {
            buildDidYouMeanSuggestions(cleanQuery, (rawPool + didYouMeanCorpus), catalog)
        } else {
            emptyList()
        }

        val debug = SearchDebugSnapshot(
            rawQuery = intent.rawQuery,
            cleanQuery = cleanQuery,
            mediaTypeHint = intent.mediaTypeHint,
            yearHint = intent.yearHint,
            activeCategory = catNorm,
            fetchedPoolSize = rawPool.size,
            mergedPoolSize = deduped.size,
            topEntries = ranked.take(25).map { it.breakdown }
        )

        return SearchFilterResult(
            items = ranked.map { it.item },
            hiddenCategoryCounts = hiddenCounts,
            didYouMeanSuggestions = suggestions,
            matchedAltTitles = altTitleHints,
            debugSnapshot = debug
        )
    }

    private fun scoreItem(
        item: UnifiedMediaSummary,
        variants: List<String>,
        intent: SearchIntentHint,
        vaultKeys: Set<String>,
        vaultTitles: Set<String>
    ): ScoredItem? {
        val primaryCandidates = listOfNotNull(item.title, item.englishTitle, item.romajiTitle)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        val altCandidates = item.altTitles
            .map { it.trim() }
            .filter { it.isNotBlank() && it !in primaryCandidates }
            .distinct()

        var bestTextScore = 0
        var bestReason = "none"
        var bestPrimaryScore = 0
        var matchedAlt: String? = null

        for (v in variants) {
            val vNorm = normalizeForMatch(v)
            val vCompact = FuzzySearchEngine.compactKey(v)
            if (vNorm.isEmpty() || vCompact.isEmpty()) continue
            val isAliasVariant = !vNorm.equals(normalizeForMatch(intent.cleanQuery), ignoreCase = true)

            for (cand in primaryCandidates) {
                val (s, reason) = computeTextMatchScore(v, vNorm, vCompact, cand, isAliasVariant)
                if (s > bestPrimaryScore) bestPrimaryScore = s
                if (s > bestTextScore) {
                    bestTextScore = s
                    bestReason = reason
                    matchedAlt = null
                }
            }
            for (alt in altCandidates) {
                val (s, reason) = computeTextMatchScore(v, vNorm, vCompact, alt, isAliasVariant)
                if (s > bestTextScore) {
                    bestTextScore = s
                    bestReason = "$reason(alt)"
                    if (bestPrimaryScore < 480) matchedAlt = alt
                }
            }
        }

        // Strict relevance gate so unrelated noise never pollutes results
        if (bestTextScore < 180) return null

        val year = extractYear(item.releaseDate)
        val popBonus = popularityBonus(item.popularity)
        val voteBonus = voteBonus(item.voteCount)
        val ratingBonus = ratingBonus(item.publicRating, item.voteCount)
        val recencyBonus = recencyBonus(year)
        val typeHintBonus = if (intent.mediaTypeHint != null && matchesCategory(item, intent.mediaTypeHint)) 120 else 0
        val yearHintBonus = if (intent.yearHint != null && year == intent.yearHint) 150 else 0
        val intentBonus = typeHintBonus + yearHintBonus
        val vaultBonus = if (isVaultCompanion(item, vaultKeys, vaultTitles)) 35 else 0

        val total = bestTextScore + popBonus + voteBonus + ratingBonus + recencyBonus + intentBonus + vaultBonus

        return ScoredItem(
            item = item,
            totalScore = total,
            matchedAlt = matchedAlt,
            breakdown = ScoreBreakdown(
                canonicalKey = CanonicalMediaMatcher.canonicalKey(item.source, item.providerId),
                title = item.title,
                mediaType = item.mediaType,
                year = year,
                total = total,
                textMatchScore = bestTextScore,
                matchReason = bestReason,
                popularityBonus = popBonus,
                voteBonus = voteBonus,
                ratingBonus = ratingBonus,
                recencyBonus = recencyBonus,
                intentBonus = intentBonus,
                vaultBonus = vaultBonus
            )
        )
    }

    private fun computeTextMatchScore(
        rawQuery: String,
        qNorm: String,
        qCompact: String,
        rawCandidate: String,
        isAliasVariant: Boolean
    ): Pair<Int, String> {
        val cNorm = normalizeForMatch(rawCandidate)
        val cCompact = FuzzySearchEngine.compactKey(rawCandidate)
        if (cNorm.isEmpty() || cCompact.isEmpty()) return 0 to "none"

        // 1. Exact full-title match (preserves short/common words like "from", "it", "up", "us", "her", "you")
        if (cNorm == qNorm || cCompact == qCompact) {
            return if (isAliasVariant) 960 to "alias_exact" else 1000 to "exact"
        }

        // 1b. Collapsed repeated-character exact match (e.g., "narutoo" -> "Naruto", "frierenn" -> "Frieren")
        if (qCompact.length >= 4) {
            val qCollapsed = collapseRepeatedChars(qCompact)
            val cCollapsed = collapseRepeatedChars(cCompact)
            if (qCollapsed.length >= 4 && qCollapsed == cCollapsed) {
                return (if (isAliasVariant) 910 else 940) to "collapsed_exact"
            }
        }

        // 2. Acronym exact match (e.g., "jjk", "aot", "snk")
        val acronyms = FuzzySearchEngine.generateAcronyms(rawCandidate)
        if (qCompact in acronyms) {
            return 920 to "acronym"
        }

        val cWords = cNorm.split(" ").filter { it.isNotBlank() }
        val qWords = qNorm.split(" ").filter { it.isNotBlank() }

        // 3. Title starts with query (prefer clean word boundary & tighter length match)
        val startsWord = cNorm.startsWith("$qNorm ")
        val startsCompact = qCompact.length >= 3 && cCompact.startsWith(qCompact)
        if (startsWord || startsCompact) {
            val lenGap = (cCompact.length - qCompact.length).coerceAtLeast(0)
            val closenessBonus = (40 - lenGap).coerceIn(0, 40)
            val base = if (startsWord) 650 else 610
            val finalScore = if (isAliasVariant) base - 20 else base
            return (finalScore + closenessBonus) to "prefix"
        }

        // 4. All query words appear as whole words
        if (qWords.isNotEmpty() && qWords.all { qw -> qw in cWords }) {
            val consecutive = cNorm.contains(" $qNorm ") || cNorm.endsWith(" $qNorm") || cNorm.startsWith("$qNorm ")
            val score = if (consecutive) 540 else 480
            return (if (isAliasVariant) score - 15 else score) to "whole_word"
        }

        // 5. Typo tolerance: edit distance 1 (length >= 5) or 2 (length >= 8)
        val maxDist = when {
            qCompact.length >= 8 -> 2
            qCompact.length >= 5 -> 1
            else -> 0
        }
        if (maxDist > 0) {
            val fullDist = boundedLevenshtein(qCompact, cCompact, maxDist)
            if (fullDist in 1..maxDist) {
                return (if (fullDist == 1) 360 else 260) to "fuzzy_full_$fullDist"
            }
            // Check sliding prefix/word window so "one peice" hits "One Piece" and "jujutsu kaise" hits "Jujutsu Kaisen"
            val qLen = qCompact.length
            if (cCompact.length > qLen) {
                val maxStart = (cCompact.length - qLen).coerceAtMost(24)
                var bestDist = maxDist + 1
                for (start in 0..maxStart) {
                    val sub = cCompact.substring(start, start + qLen)
                    val d = boundedLevenshtein(qCompact, sub, maxDist)
                    if (d < bestDist) bestDist = d
                    if (bestDist == 1) break
                }
                if (bestDist in 1..maxDist) {
                    return (if (bestDist == 1) 320 else 220) to "fuzzy_win_$bestDist"
                }
            }
            if (qWords.size == 1) {
                var bestWordDist = maxDist + 1
                for (cw in cWords) {
                    if (kotlin.math.abs(cw.length - qCompact.length) <= maxDist) {
                        val d = boundedLevenshtein(qCompact, cw, maxDist)
                        if (d < bestWordDist) bestWordDist = d
                    }
                }
                if (bestWordDist in 1..maxDist) {
                    return (if (bestWordDist == 1) 320 else 220) to "fuzzy_word_$bestWordDist"
                }
            }
            // Multi-word token fuzzy match (e.g., "one peice" against ["one", "piece"])
            if (qWords.size >= 2) {
                val allMatchFuzzy = qWords.all { qw ->
                    val tol = if (qw.length >= 8) 2 else if (qw.length >= 4) 1 else 0
                    cWords.any { cw -> cw == qw || (tol > 0 && boundedLevenshtein(qw, cw, tol) <= tol) }
                }
                if (allMatchFuzzy) {
                    return 320 to "fuzzy_tokens"
                }
            }
        }

        // 6. Substring partial match (only for len >= 3 so 2-letter queries don't drown in noise)
        if (qCompact.length >= 3 && (cCompact.contains(qCompact) || cNorm.contains(qNorm))) {
            return 180 to "partial"
        }

        // Check existing FuzzySearchEngine as fallback for transpositions on 3-4 letter titles
        val fallbackScore = FuzzySearchEngine.score(rawQuery, rawCandidate, emptyList())
        return if (fallbackScore >= 74 && qCompact.length >= 4) {
            210 to "transposition"
        } else {
            0 to "none"
        }
    }

    private fun popularityBonus(popularity: Double?): Int {
        if (popularity == null || popularity <= 0.0) return 0
        return (ln(1.0 + popularity) * 24.0).toInt().coerceIn(0, 210)
    }

    private fun voteBonus(voteCount: Int?): Int {
        if (voteCount == null || voteCount <= 0) return 0
        return (ln(1.0 + voteCount.toDouble()) * 18.0).toInt().coerceIn(0, 180)
    }

    private fun ratingBonus(rating: Float?, voteCount: Int?): Int {
        if (rating == null || rating <= 0f) return 0
        val base = (rating * 3f).toInt().coerceIn(0, 30)
        return if (voteCount != null && voteCount in 0..5) base / 3 else base
    }

    private fun recencyBonus(year: Int?): Int {
        if (year == null) return 0
        return ((year - 1990).coerceIn(0, 36) * 24) / 36
    }

    /** Bounded Optimal String Alignment (Damerau-Levenshtein) distance so adjacent swaps ("ie"<->"ei") count as 1 edit. */
    private fun boundedLevenshtein(a: String, b: String, maxDist: Int): Int {
        if (a == b) return 0
        if (kotlin.math.abs(a.length - b.length) > maxDist) return maxDist + 1
        var prev2 = IntArray(b.length + 1)
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            var rowMin = curr[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    v = min(v, prev2[j - 2] + 1)
                }
                curr[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > maxDist) return maxDist + 1
            val tmp = prev2
            prev2 = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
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
        val trimmed = parseIntent(query).cleanQuery.trim()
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
        val breakdown: ScoreBreakdown
    )
}
