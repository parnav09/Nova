package com.example

import com.example.data.local.VaultWorkView
import com.example.data.remote.UnifiedMediaSummary
import com.example.data.remote.UnifiedSeasonInfo
import com.example.domain.BlueprintNode
import com.example.domain.NovaTextUtils
import com.example.domain.SeasonPartConsolidator
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryOrderBlueprint
import com.example.domain.StoryTimelineEngine
import com.example.domain.StoryTimelineNode
import com.example.domain.TimelineOrderMode
import com.example.domain.TimelineRecheckRecord
import com.example.domain.TimelineRecheckScheduler
import com.example.domain.TimelineSyncEngine
import com.example.domain.UniverseDiscoveryFeedEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineAndUniverseUpgradeUnitTest {

    private fun makeItem(
        id: String,
        source: String,
        providerId: String,
        mediaType: String,
        title: String,
        status: String = "completed",
        runtimeMin: Int = 0,
        runtimeSource: String = "provider",
        totalEpisodes: Int? = null,
        episode: Int = 0,
        franchiseId: String? = null,
        releaseDate: String = "2023-07-06"
    ) = VaultWorkView.create(
        id = id,
        source = source,
        providerId = providerId,
        mediaType = mediaType,
        title = title,
        titleNorm = title.lowercase(),
        status = status,
        runtimeMin = runtimeMin,
        runtimeSource = runtimeSource,
        totalEpisodes = totalEpisodes,
        episode = episode,
        franchiseId = franchiseId,
        releaseDate = releaseDate,
        createdAt = 1_700_000_000_000L,
        updatedAt = 1_700_000_000_000L,
        lastProgressAt = 1_700_000_000_000L
    )

    @Test
    fun formatMinutes_autoScalesHoursToDaysToYears() {
        assertEquals("0 min", NovaTextUtils.formatMinutes(0))
        assertEquals("45 min", NovaTextUtils.formatMinutes(45))
        assertEquals("6h", NovaTextUtils.formatMinutes(360))
        assertEquals("14h 20m", NovaTextUtils.formatMinutes(14 * 60 + 20))
        assertEquals("23h 59m", NovaTextUtils.formatMinutes(23 * 60 + 59))
        assertEquals("1d", NovaTextUtils.formatMinutes(24 * 60))
        assertEquals("3d 17h", NovaTextUtils.formatMinutes((3 * 24 + 17) * 60 + 39))
        assertEquals("1y", NovaTextUtils.formatMinutes(365 * 24 * 60))
        assertEquals("1y 24d", NovaTextUtils.formatMinutes((365 + 24) * 24 * 60))
        assertEquals("about 3d 5h", NovaTextUtils.formatMinutes((3 * 24 + 5) * 60, isEstimated = true))
        assertEquals("89h 39m", NovaTextUtils.formatExactHours(89 * 60 + 39))
        assertEquals("3d 17h", NovaTextUtils.formatMinutesCompact((3 * 24 + 17) * 60))
    }

    @Test
    fun seasonPartConsolidator_removesOrphanPartOneAndPreservesSplitCours() {
        val standaloneCompleted = listOf(
            UnifiedSeasonInfo(seasonNumber = 1, title = "Show Season 1 - Part 1", episodeCount = 12, airingStatus = "finished", partNumber = 1, label = "S1 P1"),
            UnifiedSeasonInfo(seasonNumber = 2, title = "Show Season 2", episodeCount = 12, airingStatus = "finished", partNumber = null, label = "S2")
        )
        val consolidated = SeasonPartConsolidator.consolidateSeasons(standaloneCompleted)
        assertEquals("Season 1", consolidated[0].label)
        assertNull(consolidated[0].partNumber)
        assertEquals("Show Season 1", consolidated[0].title)
        assertEquals("Season 2", consolidated[1].label)

        val trueSplitCour = listOf(
            UnifiedSeasonInfo(seasonNumber = 3, title = "Arc Name Part 1", episodeCount = 12, airingStatus = "finished", partNumber = 1, label = "S3 P1"),
            UnifiedSeasonInfo(seasonNumber = 3, title = "Arc Name Part 2", episodeCount = 12, airingStatus = "upcoming", isUpcoming = true, partNumber = 2, label = "S3 P2")
        )
        val splitResult = SeasonPartConsolidator.consolidateSeasons(trueSplitCour)
        assertEquals("Season 3 · Part 1", splitResult[0].label)
        assertEquals("Season 3 · Part 2", splitResult[1].label)
        assertEquals(1, splitResult[0].partNumber)
        assertEquals(2, splitResult[1].partNumber)
        assertTrue(SeasonPartConsolidator.isSymbolicPlaceholderId("upcoming_jjk_s4_culling_game_pt2"))
        assertFalse(SeasonPartConsolidator.isSymbolicPlaceholderId("172463"))
    }

    @Test
    fun jjkTimeline_completedReleasedWithUpcomingShowsCompletedAndUpcomingBadge() {
        val jjkCatalog = StoryBlueprintCatalog(
            version = 4,
            blueprints = listOf(
                StoryOrderBlueprint(
                    key = "jjk",
                    name = "Jujutsu Kaisen",
                    providerScope = "anilist",
                    matchProviderKeys = setOf("anilist:113415", "anilist:131573", "anilist:145064", "anilist:172463"),
                    matchTitleKeywords = listOf("Jujutsu Kaisen"),
                    nodes = listOf(
                        BlueprintNode(source = "anilist", providerId = "131573", mediaType = "movie", title = "Jujutsu Kaisen 0", format = "MOVIE", releaseDate = "2021-12-24", runtimeMin = 105),
                        BlueprintNode(source = "anilist", providerId = "113415", mediaType = "anime", title = "Jujutsu Kaisen", format = "TV", releaseDate = "2020-10-03", totalEpisodes = 24),
                        BlueprintNode(source = "anilist", providerId = "145064", mediaType = "anime", title = "Jujutsu Kaisen Season 2", format = "TV", releaseDate = "2023-07-06", totalEpisodes = 23),
                        BlueprintNode(source = "anilist", providerId = "172463", mediaType = "anime", title = "Jujutsu Kaisen Season 3: The Culling Game – Part 1", format = "TV", releaseDate = "2026-01-09", totalEpisodes = 12),
                        BlueprintNode(source = "anilist", providerId = "upcoming_jjk_s4_culling_game_pt2", mediaType = "anime", title = "Jujutsu Kaisen Season 4: The Culling Game – Part 2", format = "TV", releaseDate = "2027-10-01")
                    )
                )
            )
        )

        val userItems = listOf(
            makeItem("i0", "anilist", "131573", "movie", "Jujutsu Kaisen 0", status = "completed", runtimeMin = 105, franchiseId = "jjk", releaseDate = "2021-12-24"),
            makeItem("i1", "anilist", "113415", "anime", "Jujutsu Kaisen", status = "completed", runtimeMin = 24, totalEpisodes = 24, episode = 24, franchiseId = "jjk", releaseDate = "2020-10-03"),
            makeItem("i2", "anilist", "145064", "anime", "Jujutsu Kaisen Season 2", status = "completed", runtimeMin = 24, totalEpisodes = 23, episode = 23, franchiseId = "jjk", releaseDate = "2023-07-06"),
            makeItem("i3", "anilist", "172463", "anime", "Jujutsu Kaisen Season 3: The Culling Game – Part 1", status = "completed", runtimeMin = 24, totalEpisodes = 12, episode = 12, franchiseId = "jjk", releaseDate = "2026-01-09")
        )

        val hubs = StoryTimelineEngine.groupVaultItemsForTimelines(
            allItems = userItems,
            catalog = jjkCatalog,
            orderMode = TimelineOrderMode.MY_ORDER,
            globalSkipFiller = true
        )
        assertEquals(1, hubs.size)
        val hub = hubs.first()
        assertTrue("Expected completed timeline when all released entries are done", hub.isCompletedTimeline)
        assertTrue("Expected Upcoming badge for announced S4", hub.hasUpcoming)
        assertEquals(1, hub.upcomingNodeCount)
        assertEquals(4, hub.releasedNodeCount)
        assertEquals(4, hub.completedReleasedCount)
        assertEquals(1.0f, hub.releasedProgressFraction, 0.001f)
        assertTrue(hub.hasVerifiedRuntimeTotals)
        assertEquals(105 + (24 + 23 + 12) * 24, hub.watchedMinutes)
        assertEquals(0, hub.remainingMinutes)

        // Ensure TimelineSyncEngine NEVER tries to auto-insert symbolic upcoming placeholder IDs
        val plans = TimelineSyncEngine.computeAutoAppendPlans(jjkCatalog, userItems)
        assertTrue("Symbolic upcoming placeholder must not be auto-inserted into Vault", plans.isEmpty())
    }

    @Test
    fun timelineRecheckScheduler_enforces2DayActiveAnd5DayCompletedAndAlertsOnReopen() {
        val now = 1_700_000_000_000L
        val activeRec = TimelineRecheckRecord(
            franchiseKey = "mcu",
            lastCheckedAtMs = now,
            lastKnownStatus = "watching",
            lastNodeSignature = "old_sig",
            nextDueAtMs = now + TimelineRecheckScheduler.ACTIVE_INTERVAL_MS
        )
        assertFalse(TimelineRecheckScheduler.isDueForRecheck(activeRec, isCompletedTimeline = false, nowMs = now + 24 * 3_600_000L))
        assertTrue(TimelineRecheckScheduler.isDueForRecheck(activeRec, isCompletedTimeline = false, nowMs = now + TimelineRecheckScheduler.ACTIVE_INTERVAL_MS))

        val completedRec = TimelineRecheckRecord(
            franchiseKey = "jjk",
            lastCheckedAtMs = now,
            lastKnownStatus = "completed",
            lastNodeSignature = "old_sig",
            nextDueAtMs = now + TimelineRecheckScheduler.COMPLETED_INTERVAL_MS
        )
        assertFalse(TimelineRecheckScheduler.isDueForRecheck(completedRec, isCompletedTimeline = true, nowMs = now + 3 * 24 * 3_600_000L))
        assertTrue(TimelineRecheckScheduler.isDueForRecheck(completedRec, isCompletedTimeline = true, nowMs = now + TimelineRecheckScheduler.COMPLETED_INTERVAL_MS))

        val dummyCatalog = StoryBlueprintCatalog(
            blueprints = listOf(
                StoryOrderBlueprint(
                    key = "jjk",
                    name = "Jujutsu Kaisen",
                    providerScope = "anilist",
                    matchProviderKeys = setOf("anilist:113415"),
                    nodes = listOf(
                        BlueprintNode(source = "anilist", providerId = "113415", mediaType = "anime", title = "JJK S1", format = "TV", releaseDate = "2020-10-03", totalEpisodes = 24),
                        BlueprintNode(source = "anilist", providerId = "172463", mediaType = "anime", title = "JJK S3", format = "TV", releaseDate = "2026-01-09", totalEpisodes = 12)
                    )
                )
            )
        )
        val reopenedItems = listOf(
            makeItem("1", "anilist", "113415", "anime", "JJK S1", status = "completed", episode = 24, totalEpisodes = 24, franchiseId = "jjk")
        )
        val reopenedHub = StoryTimelineEngine.groupVaultItemsForTimelines(reopenedItems, dummyCatalog, TimelineOrderMode.MY_ORDER, true).first()
        val (updatedRec, alert) = TimelineRecheckScheduler.evaluateTimelineChangeAlert(reopenedHub, completedRec, now)
        assertNotNull(alert)
        assertTrue(alert!!.notificationTitle.contains("moved back to Watching"))

        // Second evaluation with same signature MUST be deduplicated
        val (_, dupAlert) = TimelineRecheckScheduler.evaluateTimelineChangeAlert(reopenedHub, updatedRec, now + 1000L)
        assertNull(dupAlert)
    }

    @Test
    fun universeDiscoveryFeedEngine_strictlyIsolatesKDramaAndGeneratesInfiniteWaves() {
        val onePiece = UnifiedMediaSummary(
            source = "anilist", providerId = "21", mediaType = "anime", title = "ONE PIECE",
            providerFormat = "TV", originCountry = "JP", genres = listOf("Action", "Adventure")
        )
        val usDrama = UnifiedMediaSummary(
            source = "tmdb", providerId = "1396", mediaType = "series", title = "Breaking Bad",
            providerFormat = "TV", originCountry = "US", genres = listOf("Drama", "Crime")
        )
        val krAnime = UnifiedMediaSummary(
            source = "anilist", providerId = "99999", mediaType = "anime", title = "Solo Leveling",
            providerFormat = "TV", originCountry = "KR", genres = listOf("Action", "Fantasy")
        )
        val trueKDrama = UnifiedMediaSummary(
            source = "tmdb", providerId = "93405", mediaType = "series", title = "Squid Game",
            providerFormat = "TV", originCountry = "KR", genres = listOf("Thriller", "Drama"), isOngoing = false, publicRating = 8.4f
        )

        val pureKdrama = UniverseDiscoveryFeedEngine.strictlyFilterForCategory(
            "kdrama",
            listOf(onePiece, usDrama, krAnime, trueKDrama)
        )
        assertEquals(1, pureKdrama.size)
        assertEquals("Squid Game", pureKdrama.first().title)

        val subFilters = UniverseDiscoveryFeedEngine.subFiltersFor("kdrama")
        assertTrue(subFilters.isNotEmpty())
        assertTrue(subFilters.any { it.key == "romance" })

        val wave2 = UniverseDiscoveryFeedEngine.waveFor("kdrama", 2)
        val wave3 = UniverseDiscoveryFeedEngine.waveFor("kdrama", 3)
        assertTrue(wave2.isNotEmpty() && wave3.isNotEmpty())
        assertTrue((wave2.map { it.id } + wave3.map { it.id }).distinct().size == wave2.size + wave3.size)
        assertTrue(UniverseDiscoveryFeedEngine.waveFor("kdrama", 99).isEmpty())
    }
}
