package com.example

import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.UniverseMixer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UniverseMixerUnitTest {

    private fun fakeItem(
        source: String,
        id: String,
        mediaType: String,
        title: String
    ) = UnifiedMediaSummary(
        source = source,
        providerId = id,
        mediaType = mediaType,
        title = title,
        posterUrl = "https://example.com/$source-$id.jpg"
    )

    @Test
    fun allTab_exact35_30_25_10RatioOver20Items() {
        val movies = (1..20).map { fakeItem("tmdb", "m$it", "movie", "Movie $it") }
        val series = (1..20).map { fakeItem("tmdb", "s$it", "tv", "Series $it") }
        val anime = (1..20).map { fakeItem("anilist", "a$it", "anime", "Anime $it") }
        val manga = (1..20).map { fakeItem("anilist", "g$it", "manga", "Manga $it") }

        val mixed = UniverseMixer.mixAllTab(movies, series, anime, manga, targetCount = 20)

        assertEquals(20, mixed.size)
        assertEquals(7, mixed.count { it.mediaType == "movie" })
        assertEquals(6, mixed.count { it.mediaType == "tv" })
        assertEquals(5, mixed.count { it.mediaType == "anime" })
        assertEquals(2, mixed.count { it.mediaType == "manga" })
        // Verify smooth distribution (first 4 items span multiple categories, never clumped)
        assertTrue(mixed.take(4).map { it.mediaType }.toSet().size >= 3)
    }

    @Test
    fun moviesTab_exact70_30RatioOver20Items() {
        val live = (1..20).map { fakeItem("tmdb", "lm$it", "movie", "Live Film $it") }
        val anime = (1..20).map { fakeItem("anilist", "am$it", "movie", "Anime Film $it") }

        val mixed = UniverseMixer.mixMoviesTab(live, anime, targetCount = 20)

        assertEquals(20, mixed.size)
        assertEquals(14, mixed.count { it.source == "tmdb" })
        assertEquals(6, mixed.count { it.source == "anilist" })
    }

    @Test
    fun seriesTab_exact60_40RatioOver20Items() {
        val live = (1..20).map { fakeItem("tmdb", "lt$it", "tv", "Show $it") }
        val anime = (1..20).map { fakeItem("anilist", "at$it", "anime", "Anime Show $it") }

        val mixed = UniverseMixer.mixSeriesTab(live, anime, targetCount = 20)

        assertEquals(20, mixed.size)
        assertEquals(12, mixed.count { it.source == "tmdb" })
        assertEquals(8, mixed.count { it.source == "anilist" })
    }

    @Test
    fun crossApiDeduplication_removesMatchingNormalizedTitleWithinSameFormat() {
        val tmdbShow = fakeItem("tmdb", "37854", "tv", "One Piece")
        val aniShow = fakeItem("anilist", "21", "anime", "One Piece!")
        val movieSameTitle = fakeItem("tmdb", "999", "movie", "One Piece")

        val mixed = UniverseMixer.mixSeriesTab(
            liveActionSeries = listOf(tmdbShow, fakeItem("tmdb", "2", "tv", "Breaking Bad")),
            animeSeries = listOf(aniShow, fakeItem("anilist", "3", "anime", "Attack on Titan")),
            targetCount = 10
        )

        assertEquals(3, mixed.size)
        assertEquals(1, mixed.count { it.title.lowercase().contains("one piece") })
        assertEquals(listOf(tmdbShow, movieSameTitle).size, UniverseMixer.dedupe(listOf(tmdbShow, movieSameTitle)).size)
    }

    @Test
    fun strictlyAnimeAndManga_filterOutWrongSourcesAndTypes() {
        val sample = listOf(
            fakeItem("tmdb", "1", "movie", "Dune"),
            fakeItem("tmdb", "2", "tv", "Severance"),
            fakeItem("anilist", "3", "anime", "Frieren"),
            fakeItem("anilist", "4", "movie", "Suzume"),
            fakeItem("anilist", "5", "manga", "Berserk")
        )

        val animeOnly = UniverseMixer.strictlyAnime(sample)
        assertEquals(listOf("Frieren", "Suzume"), animeOnly.map { it.title })

        val mangaOnly = UniverseMixer.strictlyManga(sample)
        assertEquals(listOf("Berserk"), mangaOnly.map { it.title })
    }

    @Test
    fun emptyBucket_fillsGracefullyWithoutCrashing() {
        val movies = (1..10).map { fakeItem("tmdb", "m$it", "movie", "Movie $it") }
        val anime = (1..10).map { fakeItem("anilist", "a$it", "anime", "Anime $it") }

        val mixed = UniverseMixer.mixAllTab(movies, emptyList(), anime, emptyList(), targetCount = 12)
        assertEquals(12, mixed.size)
        assertTrue(mixed.all { it.mediaType == "movie" || it.mediaType == "anime" })
    }
}
