package com.example

import com.example.data.remote.MangaDexClient
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.MediaTerminology
import com.example.domain.TrackingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MediaTerminologyAndValidationUnitTest {

    @Test
    fun terminology_distinguishesReadingVideoAndMovieFormats() {
        assertEquals("ONGOING", MediaTerminology.statusBadge("manga", "airing"))
        assertEquals("ONGOING", MediaTerminology.statusBadge("manhwa", "releasing"))
        assertEquals("AIRING", MediaTerminology.statusBadge("anime", "airing"))
        assertEquals("AIRING", MediaTerminology.statusBadge("series", "airing"))

        assertEquals("Read", MediaTerminology.progressStatLabel("manga"))
        assertEquals("Released", MediaTerminology.releasedStatLabel("manga"))
        assertEquals("Remaining", MediaTerminology.fourthStatLabel("manga", hasRemaining = true))
        assertEquals("Volumes", MediaTerminology.fourthStatLabel("manga", hasRemaining = false, hasVolumeFallback = true))

        assertEquals("Watched", MediaTerminology.progressStatLabel("anime"))
        assertEquals("Aired", MediaTerminology.releasedStatLabel("anime"))
        assertEquals("Time Left", MediaTerminology.fourthStatLabel("anime", hasRemaining = true))
        assertEquals("Time Left", MediaTerminology.fourthStatLabel("movie", hasRemaining = true))

        assertEquals("Caught up · Ch 245 (245 released)", MediaTerminology.caughtUpPill("manga", 245, 245))
        assertEquals("Caught up · Ep 8 (8 aired)", MediaTerminology.caughtUpPill("anime", 8, 8))
        assertEquals("All caught up. Next chapter hasn't released yet.", MediaTerminology.toastCaughtUp("manga"))
        assertEquals("Only 245 chapters have been released so far.", MediaTerminology.toastOverCap("manga", 245))
        assertEquals("Only 8 episodes have aired so far.", MediaTerminology.toastOverCap("anime", 8))
    }

    @Test
    fun unifiedProgressCap_coversOngoingVideoOngoingReadingAndFinished() {
        // Ongoing manga with MangaDex released chapter count
        assertEquals(245, TrackingEngine.effectiveProgressCap("manga", airedCount = 245, nextAiringEp = null, total = null, isOngoing = true))
        // Ongoing manga with neither AniList total nor MangaDex fallback
        assertNull(TrackingEngine.effectiveProgressCap("manga", airedCount = null, nextAiringEp = null, total = null, isOngoing = true))
        // Finished manga with totalChapters
        assertEquals(200, TrackingEngine.effectiveProgressCap("manga", airedCount = null, nextAiringEp = null, total = 200, isOngoing = false))

        // Ongoing anime preferring explicit airedCount, falling back to nextAiringEp - 1
        assertEquals(8, TrackingEngine.effectiveProgressCap("anime", airedCount = 8, nextAiringEp = 10, total = null, isOngoing = true))
        assertEquals(9, TrackingEngine.effectiveProgressCap("anime", airedCount = null, nextAiringEp = 10, total = null, isOngoing = true))
        // Finished series capped at totalEpisodes
        assertEquals(12, TrackingEngine.effectiveProgressCap("series", airedCount = null, nextAiringEp = null, total = 12, isOngoing = false))
    }

    @Test
    fun extremeJumpGate_blocksUnknownEntriesAbove1500Only() {
        assertTrue(TrackingEngine.requiresExtremeJumpConfirm(targetProgress = 5000, currentProgress = 10, knownCap = null))
        assertFalse(TrackingEngine.requiresExtremeJumpConfirm(targetProgress = 500, currentProgress = 10, knownCap = null))
        assertFalse(TrackingEngine.requiresExtremeJumpConfirm(targetProgress = 1500, currentProgress = 10, knownCap = null))
        assertFalse(TrackingEngine.requiresExtremeJumpConfirm(targetProgress = 5000, currentProgress = 10, knownCap = 245))
        assertFalse(TrackingEngine.requiresExtremeJumpConfirm(targetProgress = 1600, currentProgress = 1650, knownCap = null))
    }

    @Test
    fun sanitizeSavedProgress_clampsInvalidRecords() {
        assertEquals(8, TrackingEngine.sanitizeSavedProgress("anime", progress = 12, airedCount = 8, nextAiringEp = null, total = null, runtimeMin = 24, isOngoing = true))
        assertEquals(245, TrackingEngine.sanitizeSavedProgress("manga", progress = 5000, airedCount = 245, nextAiringEp = null, total = null, runtimeMin = 0, isOngoing = true))
        assertEquals(100, TrackingEngine.sanitizeSavedProgress("manga", progress = 150, airedCount = null, nextAiringEp = null, total = 100, runtimeMin = 0, isOngoing = false))
        assertEquals(120, TrackingEngine.sanitizeSavedProgress("movie", progress = 200, airedCount = null, nextAiringEp = null, total = 1, runtimeMin = 120, isOngoing = false))
    }

    @Test
    fun mangaDexParsers_verifyTitleSimilarityAndAggregateSafely() {
        val searchJson = """
            {
              "data": [
                {
                  "id": "uuid-wrong",
                  "attributes": {
                    "title": { "en": "Random Cooking Diary" },
                    "altTitles": [],
                    "lastChapter": "999"
                  }
                },
                {
                  "id": "uuid-orv",
                  "attributes": {
                    "title": { "en": "Omniscient Reader's Viewpoint" },
                    "altTitles": [{ "en": "Omniscient Reader" }],
                    "lastChapter": "248"
                  }
                }
              ]
            }
        """.trimIndent()
        val matched = MangaDexClient.parseBestCandidateJson(searchJson, "Omniscient Reader")
        assertNotNull(matched)
        assertEquals("uuid-orv", matched?.id)
        assertEquals(248, matched?.lastChapter)

        val rejected = MangaDexClient.parseBestCandidateJson(searchJson, "Chainsaw Man")
        assertNull(rejected)

        val aggJson = """
            {
              "volumes": {
                "1": { "chapters": { "1": {}, "2.5": {}, "10": {} } },
                "14": { "chapters": { "240": {}, "245.5": {}, "none": {} } },
                "none": { "chapters": { "251": {}, "9999": {} } }
              }
            }
        """.trimIndent()
        val agg = MangaDexClient.parseAggregateJson(aggJson)
        assertNotNull(agg)
        assertEquals(251, agg?.first)
        assertEquals(14, agg?.second)
    }

    @Test
    fun ongoingStatusGuard_blocksCompletedAndReturnsMediumAwareToast() {
        val (animeStatus, animeBlocked) = TrackingEngine.enforceStatusTransition("anime", "completed", isOngoing = true)
        assertEquals("watching", animeStatus)
        assertTrue(animeBlocked)
        assertEquals("This title is still ongoing. Kept in Watching.", MediaTerminology.toastOngoingCannotComplete("anime"))

        val (seriesStatus, seriesBlocked) = TrackingEngine.enforceStatusTransition("series", "completed", isOngoing = true)
        assertEquals("watching", seriesStatus)
        assertTrue(seriesBlocked)

        val (mangaStatus, mangaBlocked) = TrackingEngine.enforceStatusTransition("manga", "completed", isOngoing = true)
        assertEquals("watching", mangaStatus)
        assertTrue(mangaBlocked)
        assertEquals("This title is still ongoing. Kept in Reading.", MediaTerminology.toastOngoingCannotComplete("manga"))

        // Finished titles and movies are allowed to complete
        val (finishedStatus, finishedBlocked) = TrackingEngine.enforceStatusTransition("anime", "completed", isOngoing = false)
        assertEquals("completed", finishedStatus)
        assertFalse(finishedBlocked)

        val (movieStatus, movieBlocked) = TrackingEngine.enforceStatusTransition("movie", "completed", isOngoing = true)
        assertEquals("completed", movieStatus)
        assertFalse(movieBlocked)
    }

    @Test
    fun completedProgressFor_autoFillsFullTotalsForFinishedMedia() {
        assertEquals(220, TrackingEngine.completedProgressFor(currentProgress = 0, total = 220))
        assertEquals(12, TrackingEngine.completedProgressFor(currentProgress = 4, total = 12))
        assertEquals(150, TrackingEngine.completedProgressFor(currentProgress = 0, total = 150, effectiveCap = 150))
        assertEquals(18, TrackingEngine.completedProgressFor(currentProgress = 18, total = null))
    }

    @Test
    fun movieClassification_distinguishesLiveActionTmdbFromAnimeMovie() {
        // Live-action TMDB movie with raw providerFormat = "MOVIE"
        assertEquals(
            "movie",
            ContentClassifierAndRuntimeResolver.classifySubtype(
                mediaType = "movie",
                providerFormat = "MOVIE",
                originCountry = "US",
                genres = listOf("Action", "Sci-Fi"),
                totalEpisodes = 1,
                source = "tmdb"
            )
        )
        assertEquals(
            "Movie",
            ContentClassifierAndRuntimeResolver.formatMediaTypeBadge(
                mediaType = "movie",
                providerFormat = "MOVIE",
                source = "tmdb",
                originCountry = "US",
                genres = listOf("Action", "Sci-Fi")
            )
        )
        // Stale subtype="anime_movie" from a previous TMDB fetch still renders as Movie when source="tmdb"
        assertEquals(
            "Movie",
            ContentClassifierAndRuntimeResolver.formatMediaTypeBadge(
                mediaType = "movie",
                providerFormat = "MOVIE",
                subtype = "anime_movie",
                source = "tmdb",
                originCountry = "US",
                genres = listOf("Action", "Adventure")
            )
        )
        // Genuine AniList anime movie
        assertEquals(
            "anime_movie",
            ContentClassifierAndRuntimeResolver.classifySubtype(
                mediaType = "movie",
                providerFormat = "MOVIE",
                originCountry = "JP",
                genres = listOf("Animation", "Fantasy"),
                totalEpisodes = 1,
                source = "anilist"
            )
        )
        assertEquals(
            "Anime Movie",
            ContentClassifierAndRuntimeResolver.formatMediaTypeBadge(
                mediaType = "movie",
                providerFormat = "MOVIE",
                source = "anilist",
                originCountry = "JP",
                genres = listOf("Animation", "Fantasy")
            )
        )
        // Japanese animated movie fetched via TMDB
        assertEquals(
            "Anime Movie",
            ContentClassifierAndRuntimeResolver.formatMediaTypeBadge(
                mediaType = "movie",
                providerFormat = "MOVIE",
                source = "tmdb",
                originCountry = "JP",
                genres = listOf("Animation", "Drama")
            )
        )
    }
}
