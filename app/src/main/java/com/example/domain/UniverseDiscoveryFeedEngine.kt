package com.example.domain

import com.example.data.remote.UnifiedMediaSummary
import java.util.Locale

/**
 * Contextual sub-filter chip scoped strictly to one Universe tab.
 */
data class UniverseSubFilter(
    val key: String,
    val label: String,
    val tmdbGenreId: String? = null,
    val aniListGenre: String? = null,
    val sortBy: String = "popularity"
)

/**
 * Blueprint for one progressively loaded horizontal discovery rail inside Universe infinite scroll.
 */
data class DiscoveryWaveRail(
    val id: String,
    val title: String,
    val subtitle: String,
    val page: Int,
    val tmdbGenres: String? = null,
    val aniListGenres: List<String> = emptyList(),
    val sortBy: String = "popularity", // popularity, rating, release_desc
    val status: String? = null,
    val originCountry: String? = null,
    val formatFilter: List<String> = emptyList()
)

/**
 * Pure domain engine enforcing:
 * 1. Strict Universe tab isolation (K-Drama NEVER leaks anime/non-KR shows; Anime/Manga/Movies/Series stay pure).
 * 2. Contextual category-specific sub-filters.
 * 3. Bounded-memory infinite vertical discovery wave generation across every category.
 */
object UniverseDiscoveryFeedEngine {

    const val EPHEMERAL_CACHE_PREFIX = "universe_"

    val SUB_FILTERS_BY_CATEGORY: Map<String, List<UniverseSubFilter>> = mapOf(
        "kdrama" to listOf(
            UniverseSubFilter("on_air", "On Air", sortBy = "airing"),
            UniverseSubFilter("romance", "Romance", tmdbGenreId = "10749|18"),
            UniverseSubFilter("thriller", "Thriller", tmdbGenreId = "53|9648|80"),
            UniverseSubFilter("fantasy", "Fantasy", tmdbGenreId = "10765"),
            UniverseSubFilter("top_rated", "Top Rated", sortBy = "rating")
        ),
        "anime" to listOf(
            UniverseSubFilter("airing", "Airing Now", sortBy = "airing"),
            UniverseSubFilter("top_rated", "Top Rated", sortBy = "rating"),
            UniverseSubFilter("movies", "Movies"),
            UniverseSubFilter("action", "Action", aniListGenre = "Action"),
            UniverseSubFilter("fantasy", "Fantasy", aniListGenre = "Fantasy"),
            UniverseSubFilter("romance", "Romance", aniListGenre = "Romance")
        ),
        "manga" to listOf(
            UniverseSubFilter("publishing", "Publishing", sortBy = "airing"),
            UniverseSubFilter("top_rated", "Top Rated", sortBy = "rating"),
            UniverseSubFilter("manhwa", "Manhwa"),
            UniverseSubFilter("action", "Action", aniListGenre = "Action"),
            UniverseSubFilter("completed", "Completed")
        ),
        "movies" to listOf(
            UniverseSubFilter("upcoming", "Upcoming", sortBy = "upcoming"),
            UniverseSubFilter("top_rated", "Top Rated", sortBy = "rating"),
            UniverseSubFilter("action", "Action", tmdbGenreId = "28|12", aniListGenre = "Action"),
            UniverseSubFilter("scifi", "Sci-Fi", tmdbGenreId = "878", aniListGenre = "Sci-Fi"),
            UniverseSubFilter("thriller", "Thriller", tmdbGenreId = "53|9648", aniListGenre = "Thriller")
        ),
        "series" to listOf(
            UniverseSubFilter("airing", "Airing", sortBy = "airing"),
            UniverseSubFilter("top_rated", "Top Rated", sortBy = "rating"),
            UniverseSubFilter("drama", "Drama", tmdbGenreId = "18", aniListGenre = "Drama"),
            UniverseSubFilter("crime", "Crime", tmdbGenreId = "80", aniListGenre = "Mystery"),
            UniverseSubFilter("scifi", "Sci-Fi", tmdbGenreId = "10765", aniListGenre = "Sci-Fi")
        ),
        "all" to listOf(
            UniverseSubFilter("top_rated", "Top Rated", sortBy = "rating"),
            UniverseSubFilter("airing", "On Air", sortBy = "airing"),
            UniverseSubFilter("action", "Action", tmdbGenreId = "28|10759", aniListGenre = "Action"),
            UniverseSubFilter("scifi", "Sci-Fi", tmdbGenreId = "878|10765", aniListGenre = "Sci-Fi")
        )
    )

    fun subFiltersFor(category: String): List<UniverseSubFilter> =
        SUB_FILTERS_BY_CATEGORY[category.lowercase(Locale.ROOT)].orEmpty()

    /**
     * Ironclad post-fetch guard ensuring zero cross-category leakage on ANY Universe tab.
     */
    fun strictlyFilterForCategory(
        category: String,
        items: List<UnifiedMediaSummary>
    ): List<UnifiedMediaSummary> {
        val cat = category.lowercase(Locale.ROOT)
        return when (cat) {
            "kdrama" -> items.filter { item ->
                val resolved = UniversalSearchEngine.resolveMediaType(item)
                if (resolved != "series") return@filter false
                if (item.source.equals("anilist", ignoreCase = true)) return@filter false
                val origin = item.originCountry?.trim()?.uppercase(Locale.ROOT).orEmpty()
                if (origin == "JP") return@filter false
                origin == "KR" || origin == "KO" ||
                    item.genres.any { it.equals("K-Drama", ignoreCase = true) || it.equals("Korean Drama", ignoreCase = true) }
            }
            "anime" -> items.filter { item ->
                UniversalSearchEngine.resolveMediaType(item) == "anime" ||
                    (item.source.equals("anilist", ignoreCase = true) && item.mediaType.equals("anime", ignoreCase = true))
            }
            "manga" -> items.filter { item ->
                UniversalSearchEngine.resolveMediaType(item) == "manga"
            }
            "movies", "movie" -> items.filter { item ->
                UniversalSearchEngine.resolveMediaType(item) == "movie"
            }
            "series", "tv" -> items.filter { item ->
                val resolved = UniversalSearchEngine.resolveMediaType(item)
                resolved == "series" || (item.source.equals("anilist", ignoreCase = true) && item.mediaType.equals("anime", ignoreCase = true) &&
                    !item.providerFormat.equals("MOVIE", ignoreCase = true))
            }
            else -> items
        }
    }

    /** Applies an active contextual sub-filter pill strictly within an already category-filtered list. */
    fun applySubFilter(
        category: String,
        subFilterKey: String?,
        items: List<UnifiedMediaSummary>
    ): List<UnifiedMediaSummary> {
        if (subFilterKey.isNullOrBlank()) return items
        val key = subFilterKey.lowercase(Locale.ROOT)
        return when (key) {
            "on_air", "airing", "publishing" -> items.filter {
                it.isOngoing || it.airingStatus.equals("airing", ignoreCase = true) ||
                    it.airingStatus.equals("releasing", ignoreCase = true)
            }
            "upcoming" -> items.filter {
                it.airingStatus.equals("upcoming", ignoreCase = true) ||
                    it.airingStatus.equals("not_yet_released", ignoreCase = true) ||
                    MediaTerminology.isFutureReleaseDate(it.releaseDate)
            }
            "top_rated" -> items.sortedByDescending { it.publicRating ?: 0f }
                .filter { (it.publicRating ?: 0f) >= 7.4f }
                .ifEmpty { items.sortedByDescending { it.publicRating ?: 0f } }
            "movies" -> items.filter {
                it.providerFormat.equals("MOVIE", ignoreCase = true) || it.mediaType.equals("movie", ignoreCase = true)
            }
            "manhwa" -> items.filter {
                it.originCountry.equals("KR", ignoreCase = true) ||
                    it.genres.any { g -> g.contains("manhwa", ignoreCase = true) }
            }
            "completed" -> items.filter {
                it.airingStatus.equals("finished", ignoreCase = true) || !it.isOngoing
            }
            "romance" -> items.filter { matchesGenreLoose(it, "romance") }
            "thriller" -> items.filter { matchesGenreLoose(it, "thriller") || matchesGenreLoose(it, "mystery") }
            "fantasy" -> items.filter { matchesGenreLoose(it, "fantasy") }
            "action" -> items.filter { matchesGenreLoose(it, "action") }
            "scifi" -> items.filter { matchesGenreLoose(it, "sci-fi") || matchesGenreLoose(it, "science fiction") }
            "drama" -> items.filter { matchesGenreLoose(it, "drama") }
            "crime" -> items.filter { matchesGenreLoose(it, "crime") || matchesGenreLoose(it, "mystery") }
            else -> items
        }
    }

    /**
     * Builds a deduplicated Hero carousel pool capped at [maxCount] (~40-50 cards),
     * preserving primary trending order while prioritizing items with real poster URLs.
     */
    fun buildHeroPool(
        primary: List<UnifiedMediaSummary>,
        overflow: List<UnifiedMediaSummary> = emptyList(),
        maxCount: Int = TrendingLoopBuffer.MAX_TRENDING_POOL
    ): List<UnifiedMediaSummary> {
        if (maxCount <= 0) return emptyList()
        val seen = HashSet<String>((primary.size + overflow.size).coerceAtLeast(16))
        val withPoster = ArrayList<UnifiedMediaSummary>(maxCount)
        val withoutPoster = ArrayList<UnifiedMediaSummary>(8)
        fun offer(item: UnifiedMediaSummary) {
            if (withPoster.size >= maxCount) return
            val key = "${item.source.lowercase(Locale.ROOT)}:${item.providerId}"
            if (!seen.add(key)) return
            if (!item.posterUrl.isNullOrBlank()) {
                withPoster.add(item)
            } else if (withPoster.size + withoutPoster.size < maxCount) {
                withoutPoster.add(item)
            }
        }
        primary.forEach(::offer)
        overflow.forEach(::offer)
        val remaining = (maxCount - withPoster.size).coerceAtLeast(0)
        return if (remaining == 0 || withoutPoster.isEmpty()) {
            withPoster
        } else {
            withPoster + withoutPoster.take(remaining)
        }
    }

    private fun matchesGenreLoose(item: UnifiedMediaSummary, token: String): Boolean =
        item.genres.any { it.lowercase(Locale.ROOT).contains(token) }

    /**
     * Progressive infinite vertical discovery wave planner.
     * Wave 1 = initial screen rails (loaded on tab open); Wave 2+ = appended seamlessly as the user scrolls.
     * Cycles cleanly through fresh genres/pages with distinct IDs up to 8 waves per session to bound memory.
     */
    const val MAX_INFINITE_WAVES = 8

    fun waveFor(category: String, waveIndex: Int): List<DiscoveryWaveRail> {
        if (waveIndex < 2 || waveIndex > MAX_INFINITE_WAVES) return emptyList()
        val p = waveIndex
        return when (category.lowercase(Locale.ROOT)) {
            "kdrama" -> when (waveIndex) {
                2 -> listOf(
                    DiscoveryWaveRail("kdrama_w2_mystery", "Mystery & Crime K-Dramas", "Twists & investigations", page = 1, tmdbGenres = "9648|80", originCountry = "KR"),
                    DiscoveryWaveRail("kdrama_w2_comedy", "Heartwarming & Comedy", "Feel-good Korean TV", page = 1, tmdbGenres = "35|10751", originCountry = "KR")
                )
                3 -> listOf(
                    DiscoveryWaveRail("kdrama_w3_top", "All-Time Best K-Dramas", "Highest rated", page = 2, sortBy = "rating", originCountry = "KR"),
                    DiscoveryWaveRail("kdrama_w3_fresh", "More Trending K-Dramas", "Popular right now", page = 2, originCountry = "KR")
                )
                else -> listOf(
                    DiscoveryWaveRail("kdrama_w${p}_gems", "Discover More K-Dramas · Wave $p", "Hidden Korean gems", page = p, sortBy = "popularity", originCountry = "KR"),
                    DiscoveryWaveRail("kdrama_w${p}_drama", "Deep Emotional Dramas · $p", "Critically loved", page = (p - 1).coerceAtLeast(1), tmdbGenres = "18", sortBy = "rating", originCountry = "KR")
                )
            }
            "anime" -> when (waveIndex) {
                2 -> listOf(
                    DiscoveryWaveRail("anime_w2_fantasy", "Fantasy & Isekai Worlds", "Grand adventures", page = 1, aniListGenres = listOf("Fantasy")),
                    DiscoveryWaveRail("anime_w2_romance", "Romance & Slice of Life", "Comfort watches", page = 1, aniListGenres = listOf("Romance", "Slice of Life"))
                )
                3 -> listOf(
                    DiscoveryWaveRail("anime_w3_scifi", "Sci-Fi & Mecha", "Futuristic classics", page = 1, aniListGenres = listOf("Sci-Fi")),
                    DiscoveryWaveRail("anime_w3_mystery", "Psychological & Thriller", "Edge-of-seat anime", page = 1, aniListGenres = listOf("Mystery", "Thriller"))
                )
                else -> listOf(
                    DiscoveryWaveRail("anime_w${p}_trend", "More Trending Anime · Wave $p", "Community favorites", page = p, sortBy = "popularity"),
                    DiscoveryWaveRail("anime_w${p}_score", "Acclaimed Anime · Page $p", "Top scored picks", page = p, sortBy = "rating")
                )
            }
            "manga" -> when (waveIndex) {
                2 -> listOf(
                    DiscoveryWaveRail("manga_w2_fantasy", "Fantasy & Adventure", "Sprawling epics", page = 1, aniListGenres = listOf("Fantasy", "Adventure")),
                    DiscoveryWaveRail("manga_w2_romance", "Romance & Drama", "Character-driven reads", page = 1, aniListGenres = listOf("Romance", "Drama"))
                )
                3 -> listOf(
                    DiscoveryWaveRail("manga_w3_manhwa", "Korean Manhwa Hits", "Full-color webtoons", page = 1, originCountry = "KR"),
                    DiscoveryWaveRail("manga_w3_psych", "Mystery & Psychological", "Dark page-turners", page = 1, aniListGenres = listOf("Mystery", "Psychological"))
                )
                else -> listOf(
                    DiscoveryWaveRail("manga_w${p}_trend", "More Popular Manga · Wave $p", "Reader favorites", page = p, sortBy = "popularity"),
                    DiscoveryWaveRail("manga_w${p}_top", "Top Rated Manga · Page $p", "Timeless reads", page = p, sortBy = "rating")
                )
            }
            "movies" -> when (waveIndex) {
                2 -> listOf(
                    DiscoveryWaveRail("movies_w2_drama", "Award-Caliber Dramas", "Unforgettable stories", page = 1, tmdbGenres = "18", aniListGenres = listOf("Drama")),
                    DiscoveryWaveRail("movies_w2_horror", "Horror & Mystery", "Late-night cinema", page = 1, tmdbGenres = "27|9648", aniListGenres = listOf("Horror", "Mystery"))
                )
                3 -> listOf(
                    DiscoveryWaveRail("movies_w3_comedy", "Comedy & Feel-Good", "Crowd pleasers", page = 1, tmdbGenres = "35", aniListGenres = listOf("Comedy")),
                    DiscoveryWaveRail("movies_w3_top", "More Acclaimed Cinema", "Critic favorites", page = 2, sortBy = "rating")
                )
                else -> listOf(
                    DiscoveryWaveRail("movies_w${p}_pop", "Discover More Films · Wave $p", "Popular worldwide", page = p, sortBy = "popularity"),
                    DiscoveryWaveRail("movies_w${p}_top", "Hidden Cinema Gems · $p", "High viewer scores", page = p, sortBy = "rating")
                )
            }
            "series" -> when (waveIndex) {
                2 -> listOf(
                    DiscoveryWaveRail("series_w2_crime", "Crime & Thrillers", "Gripping television", page = 1, tmdbGenres = "80|53", aniListGenres = listOf("Thriller")),
                    DiscoveryWaveRail("series_w2_comedy", "Comedy & Comfort TV", "Easy binges", page = 1, tmdbGenres = "35", aniListGenres = listOf("Comedy"))
                )
                3 -> listOf(
                    DiscoveryWaveRail("series_w3_fantasy", "Fantasy Epics", "World-building shows", page = 1, tmdbGenres = "10765", aniListGenres = listOf("Fantasy")),
                    DiscoveryWaveRail("series_w3_top", "More Top Rated Series", "All-time classics", page = 2, sortBy = "rating")
                )
                else -> listOf(
                    DiscoveryWaveRail("series_w${p}_pop", "More Trending Series · Wave $p", "Global hits", page = p, sortBy = "popularity"),
                    DiscoveryWaveRail("series_w${p}_top", "Critically Acclaimed · $p", "Highest rated TV", page = p, sortBy = "rating")
                )
            }
            else -> when (waveIndex) {
                2 -> listOf(
                    DiscoveryWaveRail("all_w2_kdramas", "Spotlight: K-Dramas", "Pure Korean hits", page = 1, originCountry = "KR"),
                    DiscoveryWaveRail("all_w2_romance", "Romance & Drama", "Across all formats", page = 1, tmdbGenres = "10749|18", aniListGenres = listOf("Romance", "Drama"))
                )
                3 -> listOf(
                    DiscoveryWaveRail("all_w3_horror", "Dark, Mystery & Horror", "Thrilling picks", page = 1, tmdbGenres = "27|9648", aniListGenres = listOf("Mystery", "Horror")),
                    DiscoveryWaveRail("all_w3_comedy", "Comedy & Feel-Good", "Lighter watches", page = 1, tmdbGenres = "35", aniListGenres = listOf("Comedy"))
                )
                else -> listOf(
                    DiscoveryWaveRail("all_w${p}_global", "More To Explore · Wave $p", "Curated mix", page = p, sortBy = "popularity"),
                    DiscoveryWaveRail("all_w${p}_top", "Top Rated Picks · Page $p", "Highest acclaimed", page = p, sortBy = "rating")
                )
            }
        }
    }
}
