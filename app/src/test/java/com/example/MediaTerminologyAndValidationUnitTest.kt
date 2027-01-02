package com.example

import com.example.data.remote.MangaDexClient
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.FranchiseTimelineResolver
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

    @Test
    fun unreleasedLock_clampsProgressToZeroAndForcesPlanOnlyAcrossAllMediaTypes() {
        assertTrue(TrackingEngine.isUnreleased("upcoming"))
        assertTrue(TrackingEngine.isUnreleased("not_yet_released"))
        assertTrue(TrackingEngine.isUnreleased("unknown", isOngoing = true, airedCount = 0, total = null))
        assertFalse(TrackingEngine.isUnreleased("airing", isOngoing = true, airedCount = 8, total = null))
        assertFalse(TrackingEngine.isUnreleased("finished", isOngoing = false, airedCount = null, total = 12))

        // Cap is strictly 0 across anime, manga, series, and movies
        assertEquals(0, TrackingEngine.effectiveProgressCap("anime", airedCount = null, nextAiringEp = null, total = null, isOngoing = true, airingStatus = "upcoming"))
        assertEquals(0, TrackingEngine.effectiveProgressCap("manga", airedCount = null, nextAiringEp = null, total = null, isOngoing = false, airingStatus = "not_yet_released"))
        assertEquals(0, TrackingEngine.effectiveProgressCap("movie", airedCount = null, nextAiringEp = null, total = 1, isOngoing = false, airingStatus = "upcoming"))

        // Auto-sanitizes invalid saved progress (e.g. Watched: 31) back to 0
        assertEquals(0, TrackingEngine.sanitizeSavedProgress("anime", progress = 31, airedCount = null, nextAiringEp = null, total = null, runtimeMin = 24, isOngoing = false, airingStatus = "upcoming"))
        assertEquals(0, TrackingEngine.sanitizeSavedProgress("movie", progress = 45, airedCount = null, nextAiringEp = null, total = 1, runtimeMin = 120, isOngoing = false, airingStatus = "upcoming"))

        // Only Plan ("watchlist") is allowed
        for (req in listOf("watching", "completed", "onhold", "dropped")) {
            val (effective, blocked) = TrackingEngine.enforceStatusTransition("anime", req, isOngoing = false, isUnreleased = true)
            assertEquals("watchlist", effective)
            assertTrue(blocked)
        }
        val (planEffective, planBlocked) = TrackingEngine.enforceStatusTransition("anime", "watchlist", isOngoing = false, isUnreleased = true)
        assertEquals("watchlist", planEffective)
        assertFalse(planBlocked)

        // Accurate toast copy
        assertEquals("This season hasn't aired yet.", MediaTerminology.toastNotReleased("anime", isSeason = true))
        assertEquals("This title hasn't aired yet.", MediaTerminology.toastNotReleased("anime", isSeason = false))
        assertEquals("This title hasn't released yet.", MediaTerminology.toastNotReleased("manga", isSeason = false))
        assertEquals("This movie hasn't released yet.", MediaTerminology.toastNotReleased("movie", isSeason = false))
    }

    @Test
    fun franchiseTimelineResolver_neverEmitsOrphanPart2AfterSeason3() {
        val entries = listOf(
            UnifiedMediaSummary(
                source = "anilist", providerId = "1", mediaType = "anime",
                title = "Jujutsu Kaisen", providerFormat = "TV",
                totalEpisodes = 24, releaseDate = "2020-10-03", airingStatus = "finished"
            ),
            UnifiedMediaSummary(
                source = "anilist", providerId = "2", mediaType = "anime",
                title = "Jujutsu Kaisen 2nd Season", providerFormat = "TV",
                totalEpisodes = 23, releaseDate = "2023-07-06", airingStatus = "finished"
            ),
            UnifiedMediaSummary(
                source = "anilist", providerId = "3", mediaType = "anime",
                title = "Jujutsu Kaisen: Shimetsu Kaiyuu - Zenpen", providerFormat = "TV",
                totalEpisodes = 12, releaseDate = "2026-01-09", airingStatus = "finished"
            ),
            UnifiedMediaSummary(
                source = "anilist", providerId = "4", mediaType = "anime",
                title = "Jujutsu Kaisen: Shimetsu Kaiyuu - Kouhen", providerFormat = "TV",
                totalEpisodes = null, releaseDate = "2026-07-01", airingStatus = "upcoming"
            )
        )
        val graph = mapOf(
            "anilist:1" to com.example.domain.FranchiseGraphNode(
                summary = entries[0],
                edges = listOf(com.example.domain.FranchiseGraphEdge("SEQUEL", "anilist:2", entries[1]))
            ),
            "anilist:2" to com.example.domain.FranchiseGraphNode(
                summary = entries[1],
                edges = listOf(
                    com.example.domain.FranchiseGraphEdge("PREQUEL", "anilist:1", entries[0]),
                    com.example.domain.FranchiseGraphEdge("SEQUEL", "anilist:3", entries[2])
                )
            ),
            "anilist:3" to com.example.domain.FranchiseGraphNode(
                summary = entries[2],
                edges = listOf(
                    com.example.domain.FranchiseGraphEdge("PREQUEL", "anilist:2", entries[1]),
                    com.example.domain.FranchiseGraphEdge("SEQUEL", "anilist:4", entries[3])
                )
            ),
            "anilist:4" to com.example.domain.FranchiseGraphNode(
                summary = entries[3],
                edges = listOf(com.example.domain.FranchiseGraphEdge("PREQUEL", "anilist:3", entries[2]))
            )
        )
        val resolved = FranchiseTimelineResolver.resolve(
            currentSummary = entries[3],
            graph = graph
        )
        assertEquals(listOf("Season 1", "Season 2", "Season 3 · Part 1", "Season 3 · Part 2"), resolved.seasons.map { it.label })
        assertTrue(resolved.seasons.last().isUpcoming)

        // Even if a provider titles an upcoming entry "Season 4 Part 2" directly after S3 with no S4 P1
        val bogusUpcoming = UnifiedMediaSummary(
            source = "anilist", providerId = "5", mediaType = "anime",
            title = "Jujutsu Kaisen Season 4 Part 2", providerFormat = "TV",
            totalEpisodes = null, releaseDate = "2026-10-01", airingStatus = "upcoming"
        )
        val bogusGraph = mapOf(
            "anilist:1" to com.example.domain.FranchiseGraphNode(
                summary = entries[0],
                edges = listOf(com.example.domain.FranchiseGraphEdge("SEQUEL", "anilist:2", entries[1]))
            ),
            "anilist:2" to com.example.domain.FranchiseGraphNode(
                summary = entries[1],
                edges = listOf(
                    com.example.domain.FranchiseGraphEdge("PREQUEL", "anilist:1", entries[0]),
                    com.example.domain.FranchiseGraphEdge("SEQUEL", "anilist:3", entries[2])
                )
            ),
            "anilist:3" to com.example.domain.FranchiseGraphNode(
                summary = entries[2],
                edges = listOf(
                    com.example.domain.FranchiseGraphEdge("PREQUEL", "anilist:2", entries[1]),
                    com.example.domain.FranchiseGraphEdge("SEQUEL", "anilist:5", bogusUpcoming)
                )
            ),
            "anilist:5" to com.example.domain.FranchiseGraphNode(
                summary = bogusUpcoming,
                edges = listOf(com.example.domain.FranchiseGraphEdge("PREQUEL", "anilist:3", entries[2]))
            )
        )
        val resolvedBogus = FranchiseTimelineResolver.resolve(
            currentSummary = bogusUpcoming,
            graph = bogusGraph
        )
        assertFalse("Must never emit orphan S4 P2", resolvedBogus.seasons.any { it.label == "S4 P2" })
        assertEquals(listOf("Season 1", "Season 2", "Season 3 · Part 1", "Season 3 · Part 2"), resolvedBogus.seasons.map { it.label })
    }

    @Test
    fun frierenRegression_mainlineTvSpineOnlyExtrasBadgedAndEnglishInherited() {
        val s1 = UnifiedMediaSummary(
            source = "anilist", providerId = "154587", mediaType = "anime",
            title = "Frieren: Beyond Journey's End",
            englishTitle = "Frieren: Beyond Journey's End",
            romajiTitle = "Sousou no Frieren",
            altTitles = listOf("Sousou no Frieren"),
            providerFormat = "TV", totalEpisodes = 28,
            releaseDate = "2023-09-29", airingStatus = "finished"
        )
        val s2 = UnifiedMediaSummary(
            source = "anilist", providerId = "182255", mediaType = "anime",
            title = "Sousou no Frieren 2nd Season",
            englishTitle = null,
            romajiTitle = "Sousou no Frieren 2nd Season",
            providerFormat = "TV", totalEpisodes = 10,
            releaseDate = "2026-01-16", airingStatus = "finished"
        )
        val s3 = UnifiedMediaSummary(
            source = "anilist", providerId = "195182", mediaType = "anime",
            title = "Sousou no Frieren 3rd Season",
            englishTitle = null,
            romajiTitle = "Sousou no Frieren 3rd Season",
            providerFormat = "TV", totalEpisodes = null,
            releaseDate = "2027-10-01", airingStatus = "upcoming"
        )
        val onaPart2 = UnifiedMediaSummary(
            source = "anilist", providerId = "200001", mediaType = "anime",
            title = "Sousou no Frieren: Marumaru no Mahou Part 2",
            providerFormat = "ONA", totalEpisodes = 6,
            releaseDate = "2026-02-01", airingStatus = "finished"
        )
        val onaPart3 = UnifiedMediaSummary(
            source = "anilist", providerId = "200002", mediaType = "anime",
            title = "Sousou no Frieren: Marumaru no Mahou Part 3",
            providerFormat = "ONA", totalEpisodes = 5,
            releaseDate = "2026-03-15", airingStatus = "finished"
        )
        val recap = UnifiedMediaSummary(
            source = "anilist", providerId = "200003", mediaType = "anime",
            title = "Sousou no Frieren: Soushuuhen",
            providerFormat = "SPECIAL", totalEpisodes = 1,
            releaseDate = "2025-12-01", airingStatus = "finished"
        )
        val mangaAdaptation = com.example.data.remote.UnifiedRelation(
            relationType = "ADAPTATION",
            summary = UnifiedMediaSummary(
                source = "anilist", providerId = "118586", mediaType = "manga",
                title = "Sousou no Frieren", romajiTitle = "Sousou no Frieren",
                providerFormat = "MANGA", totalChapters = null, airingStatus = "airing"
            )
        )

        val graph = mapOf(
            "anilist:154587" to com.example.domain.FranchiseGraphNode(
                s1, listOf(
                    com.example.domain.FranchiseGraphEdge("SEQUEL", "anilist:182255", s2),
                    com.example.domain.FranchiseGraphEdge("SIDE_STORY", "anilist:200001", onaPart2),
                    com.example.domain.FranchiseGraphEdge("SUMMARY", "anilist:200003", recap)
                )
            ),
            "anilist:182255" to com.example.domain.FranchiseGraphNode(
                s2, listOf(
                    com.example.domain.FranchiseGraphEdge("PREQUEL", "anilist:154587", s1),
                    com.example.domain.FranchiseGraphEdge("SEQUEL", "anilist:195182", s3),
                    com.example.domain.FranchiseGraphEdge("SIDE_STORY", "anilist:200001", onaPart2)
                )
            ),
            "anilist:195182" to com.example.domain.FranchiseGraphNode(
                s3, listOf(com.example.domain.FranchiseGraphEdge("PREQUEL", "anilist:182255", s2))
            ),
            "anilist:200001" to com.example.domain.FranchiseGraphNode(
                onaPart2, listOf(
                    com.example.domain.FranchiseGraphEdge("SIDE_STORY", "anilist:182255", s2),
                    com.example.domain.FranchiseGraphEdge("SEQUEL", "anilist:200002", onaPart3)
                )
            ),
            "anilist:200002" to com.example.domain.FranchiseGraphNode(
                onaPart3, listOf(com.example.domain.FranchiseGraphEdge("PREQUEL", "anilist:200001", onaPart2))
            ),
            "anilist:200003" to com.example.domain.FranchiseGraphNode(
                recap, listOf(com.example.domain.FranchiseGraphEdge("PARENT", "anilist:154587", s1))
            )
        )

        val resolved = FranchiseTimelineResolver.resolve(
            currentSummary = s3,
            graph = graph,
            directOtherRelations = listOf(mangaAdaptation)
        )

        // 1. Clean mainline SEASONS row: S1 (28), S2 (10), S3 (null/TBA)
        assertEquals(listOf("Season 1", "Season 2", "Season 3"), resolved.seasons.map { it.label })
        assertEquals(listOf(28, 10, null), resolved.seasons.map { it.episodeCount })
        assertTrue(resolved.seasons.last().isUpcoming)

        // 2. Mini-anime ONAs & Recap separated into Extras with accurate badges
        val extraBadges = resolved.extras.associate {
            it.summary.providerId to FranchiseTimelineResolver.formatBadgeLabel(it.summary, it.relationType)
        }
        assertEquals("ONA", extraBadges["200001"])
        assertEquals("ONA", extraBadges["200002"])
        assertEquals("Recap", extraBadges["200003"])
        assertFalse(resolved.seasons.any { it.providerId in setOf("200001", "200002", "200003") })

        // 3. Official English title inherited onto anime sequels while keeping Romaji
        assertEquals("Frieren: Beyond Journey's End Season 2", resolved.seasons[1].title)
        assertEquals("Frieren: Beyond Journey's End Season 3", resolved.harmonizedCurrentSummary?.title)
        assertEquals("Sousou no Frieren 3rd Season", resolved.harmonizedCurrentSummary?.romajiTitle)
        assertTrue(resolved.harmonizedCurrentSummary?.altTitles.orEmpty().contains("Sousou no Frieren 3rd Season"))

        // 4. Manga adaptation title is NEVER overridden by anime English title
        val mangaExtra = resolved.extras.firstOrNull { it.summary.providerId == "118586" }
        assertNotNull(mangaExtra)
        assertEquals("Sousou no Frieren", mangaExtra?.summary?.title)
    }

    @Test
    fun standaloneOnaFranchise_remainsInMainlineSeasonsWhenNoTvExists() {
        val onaS1 = UnifiedMediaSummary(
            source = "anilist", providerId = "300001", mediaType = "anime",
            title = "Cyber Stream", englishTitle = "Cyber Stream",
            providerFormat = "ONA", totalEpisodes = 10,
            releaseDate = "2024-05-01", airingStatus = "finished"
        )
        val onaS2 = UnifiedMediaSummary(
            source = "anilist", providerId = "300002", mediaType = "anime",
            title = "Cyber Stream Season 2", englishTitle = "Cyber Stream Season 2",
            providerFormat = "ONA", totalEpisodes = 10,
            releaseDate = "2025-11-01", airingStatus = "finished"
        )
        val graph = mapOf(
            "anilist:300001" to com.example.domain.FranchiseGraphNode(
                onaS1, listOf(com.example.domain.FranchiseGraphEdge("SEQUEL", "anilist:300002", onaS2))
            ),
            "anilist:300002" to com.example.domain.FranchiseGraphNode(
                onaS2, listOf(com.example.domain.FranchiseGraphEdge("PREQUEL", "anilist:300001", onaS1))
            )
        )
        val resolved = FranchiseTimelineResolver.resolve(currentSummary = onaS1, graph = graph)
        assertEquals(listOf("Season 1", "Season 2"), resolved.seasons.map { it.label })
        assertTrue(resolved.extras.isEmpty())
    }

    @Test
    fun canonicalMediaMatcher_neverCrossMatchesDistinctSameProviderIds() {
        val s1Entity = com.example.data.local.VaultWorkView.create(
            id = "local-frieren-s1",
            source = "anilist",
            providerId = "154587",
            mediaType = "anime",
            title = "Frieren: Beyond Journey's End",
            titleNorm = "frieren: beyond journey's end",
            status = "completed",
            lastProgressAt = 1L,
            createdAt = 1L,
            updatedAt = 1L
        )
        val distinctShort = UnifiedMediaSummary(
            source = "anilist",
            providerId = "200001",
            mediaType = "anime",
            title = "Sousou no Frieren",
            altTitles = listOf("Frieren: Beyond Journey's End")
        )
        // Must NOT cross-match distinct AniList IDs
        assertNull(com.example.domain.CanonicalMediaMatcher.findMatch(listOf(s1Entity), distinctShort))

        // Exact ID match still succeeds
        val exactS1 = UnifiedMediaSummary(
            source = "anilist",
            providerId = "154587",
            mediaType = "anime",
            title = "Sousou no Frieren"
        )
        assertEquals(s1Entity.id, com.example.domain.CanonicalMediaMatcher.findMatch(listOf(s1Entity), exactS1)?.id)

        // Cross-provider title fallback (TMDB -> AniList) still succeeds
        val tmdbMatch = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "209867",
            mediaType = "series",
            title = "Frieren: Beyond Journey's End"
        )
        assertEquals(s1Entity.id, com.example.domain.CanonicalMediaMatcher.findMatch(listOf(s1Entity), tmdbMatch)?.id)
    }
}
