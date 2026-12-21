package com.example

import com.example.data.remote.MangaDexClient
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
}
