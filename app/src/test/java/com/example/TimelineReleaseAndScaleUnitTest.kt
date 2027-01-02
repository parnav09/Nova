package com.example

import com.example.data.TimelineBlueprintLoader
import com.example.data.local.VaultWorkView
import com.example.data.remote.EdgeQueryNormalizer
import com.example.domain.BlueprintNode
import com.example.domain.CanonMode
import com.example.domain.MediaTerminology
import com.example.domain.StoryCanonClass
import com.example.domain.StoryOrderBlueprint
import com.example.domain.StoryTimelineEngine
import com.example.domain.TimelineOrderMode
import com.example.domain.TimelineSyncEngine
import com.example.domain.TodayWatchTimeEngine
import com.example.domain.TrackingEngine
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class TimelineReleaseAndScaleUnitTest {

    @Test
    fun futureReleaseDate_forcesUnreleasedEvenWhenStatusFinished() {
        val today = "2026-12-22"
        assertTrue(MediaTerminology.isFutureReleaseDate("2027-12-17", today))
        assertTrue(MediaTerminology.isFutureReleaseDate("2027-12", today))
        assertTrue(MediaTerminology.isFutureReleaseDate("2027", today))
        assertFalse(MediaTerminology.isFutureReleaseDate("2024-05-03", today))
        assertFalse(MediaTerminology.isFutureReleaseDate("2026-12-22", today))

        // Even if provider or local Vault mistakenly says "finished", future releaseDate wins
        assertTrue(
            TrackingEngine.isUnreleased(
                airingStatus = "finished",
                isOngoing = false,
                airedCount = null,
                total = null,
                releaseDate = "2027-12-17",
                todayIso = today
            )
        )
        assertEquals(
            0,
            TrackingEngine.effectiveProgressCap(
                mediaType = "movie",
                airedCount = null,
                nextAiringEp = null,
                total = null,
                isOngoing = false,
                airingStatus = "finished",
                releaseDate = "2027-12-17",
                todayIso = today
            )
        )
    }

    @Test
    fun formatReleaseBadge_usesHumanReadableUpcomingDates() {
        assertEquals("Upcoming · Dec 17, 2027", TimelineSyncEngine.formatReleaseBadge("2027-12-17", true))
        assertEquals("Upcoming · Dec 2027", TimelineSyncEngine.formatReleaseBadge("2027-12", true))
        assertEquals("Upcoming · 2027", TimelineSyncEngine.formatReleaseBadge("2027", true))
        assertEquals("Upcoming · TBA", TimelineSyncEngine.formatReleaseBadge("", true))
        assertEquals("2024", TimelineSyncEngine.formatReleaseBadge("2024-07-26", false))
    }

    @Test
    fun storyTimeline_suppressesEstimatedAndUpcomingMovieRuntimes() {
        val blueprint = StoryOrderBlueprint(
            key = "mcu",
            name = "Marvel Cinematic Universe",
            providerScope = "tmdb",
            nodes = listOf(
                BlueprintNode(
                    source = "tmdb",
                    providerId = "1003596",
                    mediaType = "movie",
                    title = "Avengers: Secret Wars",
                    format = "MOVIE",
                    releaseDate = "2027-12-17",
                    runtimeMin = null,
                    canonClass = StoryCanonClass.CANON
                ),
                BlueprintNode(
                    source = "tmdb",
                    providerId = "999001",
                    mediaType = "movie",
                    title = "Released Without Verified Runtime",
                    format = "MOVIE",
                    releaseDate = "2023-05-05",
                    runtimeMin = null,
                    canonClass = StoryCanonClass.CANON
                ),
                BlueprintNode(
                    source = "tmdb",
                    providerId = "999002",
                    mediaType = "movie",
                    title = "Released With Verified Runtime",
                    format = "MOVIE",
                    releaseDate = "2023-05-05",
                    runtimeMin = null,
                    canonClass = StoryCanonClass.CANON
                )
            )
        )

        val now = 1_766_400_000_000L
        val vault = listOf(
            VaultWorkView.create(
                id = "v1",
                source = "tmdb",
                providerId = "1003596",
                mediaType = "movie",
                title = "Avengers: Secret Wars",
                titleNorm = "avengers secret wars",
                airingStatus = "finished", // stale/wrong status
                releaseDate = "2027-12-17",
                runtimeMin = TodayWatchTimeEngine.DEFAULT_MOVIE_RUNTIME_MIN,
                runtimeSource = "estimated",
                status = "watchlist",
                createdAt = now,
                updatedAt = now,
                lastProgressAt = now
            ),
            VaultWorkView.create(
                id = "v2",
                source = "tmdb",
                providerId = "999001",
                mediaType = "movie",
                title = "Released Without Verified Runtime",
                titleNorm = "released without verified runtime",
                airingStatus = "finished",
                releaseDate = "2023-05-05",
                runtimeMin = TodayWatchTimeEngine.DEFAULT_MOVIE_RUNTIME_MIN,
                runtimeSource = "estimated",
                status = "completed",
                createdAt = now,
                updatedAt = now,
                lastProgressAt = now
            ),
            VaultWorkView.create(
                id = "v3",
                source = "tmdb",
                providerId = "999002",
                mediaType = "movie",
                title = "Released With Verified Runtime",
                titleNorm = "released with verified runtime",
                airingStatus = "finished",
                releaseDate = "2023-05-05",
                runtimeMin = 150,
                runtimeSource = "provider",
                status = "completed",
                createdAt = now,
                updatedAt = now,
                lastProgressAt = now
            )
        )

        val timeline = StoryTimelineEngine.resolveFromBlueprint(
            blueprint = blueprint,
            liveByKey = emptyMap(),
            vaultItems = vault,
            orderMode = TimelineOrderMode.RELEASE_ORDER,
            canonMode = CanonMode.INCLUDE_FILLER,
            currentDetailKey = null
        )

        val secretWars = timeline.nodes.first { it.providerId == "1003596" }
        assertTrue("Avengers: Secret Wars must be marked upcoming", secretWars.isUpcoming)
        assertNull("Unreleased movie must never leak placeholder runtime", secretWars.runtimeMin)
        assertFalse("Unreleased movie must never be marked completed", secretWars.segmentCompleted)

        val unverified = timeline.nodes.first { it.providerId == "999001" }
        assertFalse(unverified.isUpcoming)
        assertNull("Estimated runtime must stay hidden until verified", unverified.runtimeMin)

        val verified = timeline.nodes.first { it.providerId == "999002" }
        assertEquals(150, verified.runtimeMin)
    }

    @Test
    fun edgeQueryNormalizer_collapsesWhitespaceCaseAndKeyOrder() {
        val q1 = "query (\$page: Int, \$search: String) {\n  Page(page: \$page) { media(search: \$search) { id } }\n}"
        val q2 = "query (\$page: Int, \$search: String) { Page(page: \$page) { media(search: \$search) { id } } }"
        val v1 = JSONObject().put("search", "One  Piece ").put("page", 1)
        val v2 = JSONObject().put("page", 1).put("search", "one piece")
        assertEquals(EdgeQueryNormalizer.hashGraphQl(q1, v1), EdgeQueryNormalizer.hashGraphQl(q2, v2))
    }

    @Test
    fun radarDigestParser_readsDeltaUpdatesSafely() {
        val json = """
            {
              "version": 4,
              "updatedItems": [
                {
                  "source": "tmdb",
                  "providerId": "1003596",
                  "airingStatus": "upcoming",
                  "releaseDate": "2027-12-17",
                  "runtimeMin": -1
                },
                {
                  "source": "anilist",
                  "providerId": "21",
                  "airingStatus": "releasing",
                  "totalEpisodes": 1125,
                  "nextAiringEp": 1123,
                  "nextAiringAt": 1766500000000
                }
              ]
            }
        """.trimIndent()
        val patches = TimelineBlueprintLoader.parseRadarDigestPatches(json)
        assertEquals(2, patches.size)
        assertEquals("2027-12-17", patches[0].releaseDate)
        assertNull(patches[0].runtimeMin)
        assertEquals(1125, patches[1].totalEpisodes)
        assertEquals(1123, patches[1].nextAiringEp)
    }
}
