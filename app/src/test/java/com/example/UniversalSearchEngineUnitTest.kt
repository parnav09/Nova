package com.example

import com.example.data.local.VaultWorkView
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.SearchMemoryCache
import com.example.domain.UniversalSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalSearchEngineUnitTest {

    private fun summary(
        source: String = "anilist",
        id: String,
        mediaType: String = "anime",
        title: String,
        altTitles: List<String> = emptyList(),
        originCountry: String? = null,
        genres: List<String> = emptyList(),
        rating: Float? = 8.0f,
        releaseDate: String = "2024-01-01",
        airingStatus: String = "finished",
        isOngoing: Boolean = false,
        providerFormat: String? = null,
        runtimeMin: Int? = 24
    ) = UnifiedMediaSummary(
        source = source,
        providerId = id,
        mediaType = mediaType,
        title = title,
        altTitles = altTitles,
        originCountry = originCountry,
        genres = genres,
        publicRating = rating,
        releaseDate = releaseDate,
        airingStatus = airingStatus,
        isOngoing = isOngoing,
        providerFormat = providerFormat,
        runtimeMin = runtimeMin
    )

    private fun vaultEntity(
        source: String,
        providerId: String,
        title: String,
        mediaType: String = "anime"
    ) = VaultWorkView.create(
        id = "$source:$providerId",
        source = source,
        providerId = providerId,
        mediaType = mediaType,
        title = title,
        titleNorm = title.lowercase(),
        status = "watching",
        createdAt = 1_000L,
        updatedAt = 1_000L,
        lastProgressAt = 1_000L
    )

    @Test
    fun memoryCache_freshStaleEvictionAndClear() {
        val cache = SearchMemoryCache(maxEntries = 2, freshTtlMs = 1_000L, staleTtlMs = 5_000L)
        val a = listOf(summary(id = "1", title = "Frieren"))
        val b = listOf(summary(id = "2", title = "Solo Leveling"))
        val c = listOf(summary(id = "3", title = "Attack on Titan"))

        cache.put("a", a, "all", nowMs = 1_000L)
        assertNotNull(cache.getFresh("a", nowMs = 1_500L))
        assertNull(cache.getFresh("a", nowMs = 2_500L))
        assertNotNull(cache.getStale("a", nowMs = 2_500L))
        assertNull(cache.getStale("a", nowMs = 7_000L))

        // LRU eviction: touch "a", insert "b" and "c" -> "b" is oldest unused and should be evicted
        cache.put("b", b, "all", nowMs = 1_000L)
        assertNotNull(cache.getStale("a", nowMs = 1_100L))
        cache.put("c", c, "all", nowMs = 1_200L)
        assertNotNull(cache.getStale("a", nowMs = 1_300L))
        assertNull(cache.getStale("b", nowMs = 1_300L))
        assertNotNull(cache.getStale("c", nowMs = 1_300L))

        cache.clear()
        assertNull(cache.getStale("a", nowMs = 1_300L))
        assertNull(cache.getStale("c", nowMs = 1_300L))
    }

    @Test
    fun isKDrama_classifiesStrictly() {
        val krSeries = summary(source = "tmdb", id = "10", mediaType = "series", title = "Crash Landing on You", originCountry = "KR", providerFormat = "TV")
        val krSeriesByGenre = summary(source = "tmdb", id = "11", mediaType = "series", title = "Vincenzo", genres = listOf("K-Drama", "Crime"), providerFormat = "TV")
        val jpAnime = summary(source = "anilist", id = "12", mediaType = "anime", title = "Jujutsu Kaisen", originCountry = "JP", providerFormat = "TV")
        val krMovie = summary(source = "tmdb", id = "13", mediaType = "movie", title = "Parasite", originCountry = "KR", providerFormat = "MOVIE", runtimeMin = 132)
        val usSeries = summary(source = "tmdb", id = "14", mediaType = "series", title = "Breaking Bad", originCountry = "US", providerFormat = "TV")

        assertTrue(UniversalSearchEngine.isKDrama(krSeries))
        assertTrue(UniversalSearchEngine.isKDrama(krSeriesByGenre))
        assertFalse(UniversalSearchEngine.isKDrama(jpAnime))
        assertFalse(UniversalSearchEngine.isKDrama(krMovie))
        assertFalse(UniversalSearchEngine.isKDrama(usSeries))
    }

    @Test
    fun strictCategoryFiltering_andHiddenCategoryRescue() {
        val pool = listOf(
            summary(source = "anilist", id = "154587", mediaType = "anime", title = "Frieren: Beyond Journey's End", providerFormat = "TV"),
            summary(source = "anilist", id = "118586", mediaType = "manga", title = "Frieren: Beyond Journey's End", providerFormat = "MANGA", runtimeMin = null),
            summary(source = "tmdb", id = "999", mediaType = "series", title = "Squid Game", originCountry = "KR", providerFormat = "TV"),
            summary(source = "tmdb", id = "555", mediaType = "movie", title = "Dune: Part Two", runtimeMin = 166, providerFormat = "MOVIE")
        )

        val movieStrict = UniversalSearchEngine.processAndFilter(
            rawPool = pool,
            query = "Frieren",
            selectedCategory = "movies"
        )
        assertTrue(movieStrict.items.isEmpty())
        assertEquals(1, movieStrict.hiddenCategoryCounts["anime"])
        assertEquals(1, movieStrict.hiddenCategoryCounts["manga"])

        val kdramaOnly = UniversalSearchEngine.processAndFilter(
            rawPool = pool,
            query = "",
            selectedCategory = "kdrama"
        )
        assertEquals(1, kdramaOnly.items.size)
        assertEquals("Squid Game", kdramaOnly.items.first().title)
    }

    @Test
    fun facetFilters_genreYearAndDiscoveryTag() {
        val pool = listOf(
            summary(id = "1", title = "New Sci-Fi Hit", genres = listOf("Science Fiction", "Action"), rating = 8.9f, releaseDate = "2026-03-10", airingStatus = "airing", isOngoing = true),
            summary(id = "2", title = "Recent Fantasy", genres = listOf("Fantasy"), rating = 7.4f, releaseDate = "2024-05-01", airingStatus = "finished"),
            summary(id = "3", title = "Classic Thriller", genres = listOf("Thriller"), rating = 9.1f, releaseDate = "2006-10-04", airingStatus = "finished"),
            summary(id = "4", title = "2010s Drama", genres = listOf("Drama"), rating = 8.2f, releaseDate = "2016-08-26", airingStatus = "finished"),
            summary(id = "5", title = "Future Saga", genres = listOf("Action"), rating = null, releaseDate = "2026-10-01", airingStatus = "upcoming")
        )

        assertEquals(listOf("New Sci-Fi Hit"), UniversalSearchEngine.processAndFilter(pool, "", "all", selectedGenre = "Sci-Fi").items.map { it.title })
        assertEquals(setOf("New Sci-Fi Hit", "Future Saga"), UniversalSearchEngine.processAndFilter(pool, "", "all", selectedYear = "2026").items.map { it.title }.toSet())
        assertEquals(setOf("New Sci-Fi Hit", "Recent Fantasy", "Future Saga"), UniversalSearchEngine.processAndFilter(pool, "", "all", selectedYear = "2020s").items.map { it.title }.toSet())
        assertEquals(listOf("2010s Drama"), UniversalSearchEngine.processAndFilter(pool, "", "all", selectedYear = "2010s").items.map { it.title })
        assertEquals(listOf("Classic Thriller"), UniversalSearchEngine.processAndFilter(pool, "", "all", selectedYear = "classic").items.map { it.title })

        assertEquals(setOf("New Sci-Fi Hit", "Classic Thriller", "2010s Drama"), UniversalSearchEngine.processAndFilter(pool, "", "all", discoveryTag = "top_rated").items.map { it.title }.toSet())
        assertEquals(listOf("New Sci-Fi Hit"), UniversalSearchEngine.processAndFilter(pool, "", "all", discoveryTag = "airing_now").items.map { it.title })
        assertEquals(listOf("Future Saga"), UniversalSearchEngine.processAndFilter(pool, "", "all", discoveryTag = "upcoming").items.map { it.title })
    }

    @Test
    fun ranking_andAltTitleHints_andVaultTieBreaker() {
        val exact = summary(id = "1", title = "Monster", rating = 8.7f)
        val fuzzy = summary(id = "2", title = "Monstrous Legacy", rating = 9.0f)
        val altMatched = summary(id = "3", title = "Shingeki no Kyojin", altTitles = listOf("Attack on Titan"), rating = 8.8f)

        val exactRes = UniversalSearchEngine.processAndFilter(listOf(fuzzy, exact), "Monster", "all")
        assertEquals("Monster", exactRes.items.first().title)

        val altRes = UniversalSearchEngine.processAndFilter(listOf(altMatched), "Attack on Titan", "all")
        assertEquals(1, altRes.items.size)
        assertEquals("Attack on Titan", altRes.matchedAltTitles["anilist:3"])

        val vA = summary(id = "20", title = "Nova Tales", rating = 8.0f)
        val vB = summary(id = "21", title = "Nova World", rating = 8.0f)
        val resWithVault = UniversalSearchEngine.processAndFilter(
            rawPool = listOf(vA, vB),
            query = "Nova",
            selectedCategory = "all",
            vaultItems = listOf(vaultEntity("anilist", "21", "Nova World"))
        )
        assertEquals("Nova World", resWithVault.items.first().title)
    }

    @Test
    fun expandQueries_andDidYouMeanSuggestions() {
        assertTrue(UniversalSearchEngine.expandQueries("cloy").any { it.contains("Crash Landing on You", ignoreCase = true) })
        assertTrue(UniversalSearchEngine.expandQueries("got").any { it.contains("Game of Thrones", ignoreCase = true) })
        assertTrue(UniversalSearchEngine.expandQueries("tlou").any { it.contains("The Last of Us", ignoreCase = true) })
        assertTrue(UniversalSearchEngine.expandQueries("jjk").any { it.contains("Jujutsu Kaisen", ignoreCase = true) })
        assertTrue(UniversalSearchEngine.expandQueries("orv").any { it.contains("Omniscient Reader", ignoreCase = true) })
        assertTrue(UniversalSearchEngine.expandQueries("sl").any { it.contains("Solo Leveling", ignoreCase = true) })

        val corpus = listOf(
            summary(id = "1", title = "Frieren: Beyond Journey's End"),
            summary(id = "2", title = "Jujutsu Kaisen"),
            summary(id = "3", title = "Solo Leveling")
        )
        val suggestions = UniversalSearchEngine.buildDidYouMeanSuggestions("Frieran", corpus)
        assertTrue(suggestions.any { it.contains("Frieren", ignoreCase = true) })
    }

    @Test
    fun findMatchRanges_returnsNonOverlappingSpans() {
        val ranges = UniversalSearchEngine.findMatchRanges("Jujutsu Kaisen Season 2", "jjk")
        assertTrue(ranges.isNotEmpty())
        for (i in 0 until ranges.size - 1) {
            assertTrue(ranges[i].last < ranges[i + 1].first)
        }
        val joined = ranges.joinToString(" ") { "Jujutsu Kaisen Season 2".substring(it) }
        assertTrue(joined.contains("Jujutsu", ignoreCase = true))
        assertTrue(joined.contains("Kaisen", ignoreCase = true))
    }
}
