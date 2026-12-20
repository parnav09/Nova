package com.example.domain

import com.example.data.remote.UnifiedMediaSummary
import java.util.Locale

/**
 * Deterministic weighted carousel mixer & cross-API deduplicator for Universal Discovery.
 * Uses smooth weighted round-robin selection so mixed rows evenly honor target percentages
 * across every sliding window without clumping a single category together.
 */
object UniverseMixer {

    data class WeightedBucket(
        val key: String,
        val weight: Int,
        val items: List<UnifiedMediaSummary>
    )

    const val ALL_MOVIES_WEIGHT = 35
    const val ALL_SERIES_WEIGHT = 30
    const val ALL_ANIME_WEIGHT = 25
    const val ALL_MANGA_WEIGHT = 10

    const val MOVIES_LIVE_WEIGHT = 70
    const val MOVIES_ANIME_WEIGHT = 30

    const val SERIES_LIVE_WEIGHT = 60
    const val SERIES_ANIME_WEIGHT = 40

    const val DEFAULT_ROW_SIZE = 20

    /**
     * Exact `All` tab mix: 35% Movies · 30% Series · 25% Anime · 10% Manga.
     */
    fun mixAllTab(
        movies: List<UnifiedMediaSummary>,
        series: List<UnifiedMediaSummary>,
        anime: List<UnifiedMediaSummary>,
        manga: List<UnifiedMediaSummary>,
        targetCount: Int = DEFAULT_ROW_SIZE
    ): List<UnifiedMediaSummary> = mixByWeights(
        buckets = listOf(
            WeightedBucket("movies", ALL_MOVIES_WEIGHT, movies),
            WeightedBucket("series", ALL_SERIES_WEIGHT, series),
            WeightedBucket("anime", ALL_ANIME_WEIGHT, anime),
            WeightedBucket("manga", ALL_MANGA_WEIGHT, manga)
        ),
        targetCount = targetCount
    )

    /**
     * Exact `Movies` tab mix: 70% Live-Action / Global Movies (TMDB) · 30% Anime Movies.
     */
    fun mixMoviesTab(
        liveActionMovies: List<UnifiedMediaSummary>,
        animeMovies: List<UnifiedMediaSummary>,
        targetCount: Int = DEFAULT_ROW_SIZE
    ): List<UnifiedMediaSummary> = mixByWeights(
        buckets = listOf(
            WeightedBucket("live_movies", MOVIES_LIVE_WEIGHT, liveActionMovies),
            WeightedBucket("anime_movies", MOVIES_ANIME_WEIGHT, animeMovies)
        ),
        targetCount = targetCount
    )

    /**
     * Exact `Series` tab mix: 60% Live-Action TV & K-Dramas (TMDB) · 40% Anime Series.
     */
    fun mixSeriesTab(
        liveActionSeries: List<UnifiedMediaSummary>,
        animeSeries: List<UnifiedMediaSummary>,
        targetCount: Int = DEFAULT_ROW_SIZE
    ): List<UnifiedMediaSummary> = mixByWeights(
        buckets = listOf(
            WeightedBucket("live_series", SERIES_LIVE_WEIGHT, liveActionSeries),
            WeightedBucket("anime_series", SERIES_ANIME_WEIGHT, animeSeries)
        ),
        targetCount = targetCount
    )

    /**
     * Strict 100% Anime deduplicated list (excludes live-action TMDB movies & TV series).
     */
    fun strictlyAnime(items: List<UnifiedMediaSummary>, maxCount: Int = 24): List<UnifiedMediaSummary> {
        return dedupe(items.filter { item ->
            item.source.equals("anilist", ignoreCase = true) && !item.mediaType.equals("manga", ignoreCase = true)
        }).take(maxCount)
    }

    /**
     * Strict 100% Manga deduplicated list.
     */
    fun strictlyManga(items: List<UnifiedMediaSummary>, maxCount: Int = 24): List<UnifiedMediaSummary> {
        return dedupe(items.filter { it.mediaType.equals("manga", ignoreCase = true) }).take(maxCount)
    }

    /**
     * Smooth weighted round-robin interleaving (Nginx-style deterministic deficit scheduling)
     * with cross-API deduplication. When a bucket runs dry, remaining non-empty buckets keep
     * filling smoothly up to [targetCount] while honoring their relative ratios.
     */
    fun mixByWeights(
        buckets: List<WeightedBucket>,
        targetCount: Int = DEFAULT_ROW_SIZE
    ): List<UnifiedMediaSummary> {
        if (targetCount <= 0) return emptyList()

        val seenProviders = HashSet<String>()
        val seenTitles = HashSet<String>()

        class MutableBucket(
            val weight: Int,
            val queue: ArrayDeque<UnifiedMediaSummary>,
            var current: Int = 0
        )

        val active = buckets
            .filter { it.weight > 0 && it.items.isNotEmpty() }
            .map { b ->
                // Pre-clean internal duplicates within each bucket while preserving API ordering
                val localSeen = HashSet<String>()
                val q = ArrayDeque<UnifiedMediaSummary>()
                b.items.forEach { item ->
                    val pk = providerKey(item)
                    if (localSeen.add(pk)) q.addLast(item)
                }
                MutableBucket(weight = b.weight, queue = q, current = 0)
            }
            .toMutableList()

        val out = ArrayList<UnifiedMediaSummary>(targetCount)

        while (out.size < targetCount && active.isNotEmpty()) {
            // Advance deficit weights for all remaining buckets
            var totalWeight = 0
            var best: MutableBucket? = null
            for (b in active) {
                if (b.queue.isEmpty()) continue
                b.current += b.weight
                totalWeight += b.weight
                if (best == null || b.current > best.current) {
                    best = b
                }
            }
            if (best == null) break

            // Pull next non-duplicate item from the winning bucket
            var picked: UnifiedMediaSummary? = null
            while (best.queue.isNotEmpty()) {
                val candidate = best.queue.removeFirst()
                val pk = providerKey(candidate)
                val tk = crossApiTitleKey(candidate)
                if (pk !in seenProviders && tk !in seenTitles) {
                    seenProviders.add(pk)
                    seenTitles.add(tk)
                    picked = candidate
                    break
                }
            }

            if (picked != null) {
                out.add(picked)
                best.current -= totalWeight
            }

            if (best.queue.isEmpty()) {
                active.remove(best)
            }
        }

        return out
    }

    /** Deduplicates items across both exact provider ID and normalized cross-API title. */
    fun dedupe(items: List<UnifiedMediaSummary>): List<UnifiedMediaSummary> {
        val seenProviders = HashSet<String>()
        val seenTitles = HashSet<String>()
        val out = ArrayList<UnifiedMediaSummary>(items.size)
        for (item in items) {
            val pk = providerKey(item)
            val tk = crossApiTitleKey(item)
            if (seenProviders.add(pk) && seenTitles.add(tk)) {
                out.add(item)
            }
        }
        return out
    }

    private fun providerKey(item: UnifiedMediaSummary): String =
        "${item.source.lowercase(Locale.ROOT)}:${item.providerId}"

    /**
     * Cross-API identity key combining normalized title and broad format bucket so identical
     * entries appearing in both TMDB and AniList (e.g. "One Piece" TV, "Suzume" movie)
     * never duplicate inside the same carousel row.
     */
    internal fun crossApiTitleKey(item: UnifiedMediaSummary): String {
        val normalizedTitle = item.title
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s*\\((?:tv|movie|film|ova|ona|special|manga|\\d{4})\\)\\s*$"), "")
            .replace(Regex("[^a-z0-9]+"), "")
        val family = when (item.mediaType.lowercase(Locale.ROOT)) {
            "movie" -> "movie"
            "manga" -> "manga"
            else -> "episodic"
        }
        return "$family:$normalizedTitle"
    }
}
