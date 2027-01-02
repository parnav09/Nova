package com.example

import com.example.data.local.VaultWorkView
import com.example.data.remote.UnifiedMediaDetails
import com.example.data.remote.UnifiedMediaSummary
import com.example.data.remote.UnifiedRelation
import com.example.domain.BlueprintCatalogParser
import com.example.domain.CanonMode
import com.example.domain.FillerRangeMath
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryTimelineEngine
import com.example.domain.TimelineOrderMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class StoryTimelineUnitTest {

    private fun loadBundledCatalog(): StoryBlueprintCatalog {
        val candidates = listOf(
            File("src/main/assets/timeline_blueprints.json"),
            File("app/src/main/assets/timeline_blueprints.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate timeline_blueprints.json in test working directory")
        return BlueprintCatalogParser.parseCatalog(file.readText())
    }

    private fun sampleItem(
        id: String,
        source: String,
        providerId: String,
        title: String,
        mediaType: String = "anime",
        status: String = "watching",
        episode: Int = 0,
        totalEpisodes: Int? = null,
        releaseDate: String = "2002-10-03",
        airingStatus: String = "finished"
    ) = VaultWorkView.create(
        id = id,
        source = source,
        providerId = providerId,
        mediaType = mediaType,
        title = title,
        titleNorm = title.lowercase(),
        status = status,
        episode = episode,
        totalEpisodes = totalEpisodes,
        releaseDate = releaseDate,
        airingStatus = airingStatus,
        createdAt = 1L,
        updatedAt = 1L,
        lastProgressAt = 1L
    )

    @Test
    fun bundledCatalog_parsesAllAniListAndTmdbUniverses() {
        val catalog = loadBundledCatalog()
        val keys = catalog.blueprints.map { it.key }.toSet()
        assertTrue(keys.containsAll(setOf("naruto", "bleach", "onepiece", "dragonball", "fate", "mcu", "starwars")))
        catalog.blueprints.forEach { bp ->
            assertTrue("Blueprint ${bp.key} must have nodes", bp.nodes.isNotEmpty())
            bp.nodes.forEach { node ->
                assertTrue("Node in ${bp.key} missing id", node.providerId.isNotBlank())
                assertTrue("Node in ${bp.key} missing title", node.title.isNotBlank())
            }
        }
    }

    @Test
    fun naruto_myOrder_canonOnlySkipsFillerAndKeepsCanonBridgeMovie() {
        val catalog = loadBundledCatalog()
        val narutoBp = catalog.findForProvider("anilist", "20")
        assertNotNull(narutoBp)

        val canon = StoryTimelineEngine.resolveFromBlueprint(
            blueprint = narutoBp!!,
            liveByKey = emptyMap(),
            vaultItems = emptyList(),
            orderMode = TimelineOrderMode.MY_ORDER,
            canonMode = CanonMode.CANON_ONLY,
            currentDetailKey = "anilist:20"
        )
        assertTrue(canon.isCuratedBlueprint)
        assertTrue(canon.hasFillerOption)
        assertTrue("Canon-only must hide filler movies/arcs", canon.hiddenFillerNodeCount > 0)
        assertTrue("Canon-only must report skipped filler episodes", canon.totalSkippedFillerEpisodes > 0)
        assertTrue("The Last (canon bridge) must stay visible", canon.nodes.any { it.providerId == "16870" })
        assertFalse("Land of Snow (filler movie) must be hidden in Canon Only", canon.nodes.any { it.providerId == "442" })

        val withFiller = StoryTimelineEngine.resolveFromBlueprint(
            blueprint = narutoBp,
            liveByKey = emptyMap(),
            vaultItems = emptyList(),
            orderMode = TimelineOrderMode.MY_ORDER,
            canonMode = CanonMode.INCLUDE_FILLER,
            currentDetailKey = "anilist:20"
        )
        assertEquals(0, withFiller.hiddenFillerNodeCount)
        assertTrue("Land of Snow breakpoint must appear when Include Filler is enabled", withFiller.nodes.any { it.providerId == "442" && it.isBreakpoint })
        assertTrue(withFiller.nodes.size > canon.nodes.size)
        assertNotNull(withFiller.nextBreakpointCallout)
    }

    @Test
    fun naruto_releaseOrder_dedupesSeriesSegmentsAndSortsOldestToNewest() {
        val catalog = loadBundledCatalog()
        val narutoBp = catalog.findForProvider("anilist", "1735")!!

        val rel = StoryTimelineEngine.resolveFromBlueprint(
            blueprint = narutoBp,
            liveByKey = emptyMap(),
            vaultItems = emptyList(),
            orderMode = TimelineOrderMode.RELEASE_ORDER,
            canonMode = CanonMode.CANON_ONLY,
            currentDetailKey = null
        )
        assertFalse("Filler toggle hidden in Release Order", rel.hasFillerOption)
        // Each canonical title appears exactly once in Release Order (no duplicate Naruto/Shippuden segments)
        val canonicalKeys = rel.nodes.map { it.canonicalKey }
        assertEquals(canonicalKeys.size, canonicalKeys.distinct().size)
        // Strictly chronological oldest -> newest
        assertEquals("2002-10-03", rel.nodes.first().releaseDate)
        assertTrue(rel.nodes.first().title.equals("Naruto", ignoreCase = true))
        val dates = rel.nodes.map { it.releaseDate }.filter { it.isNotBlank() }
        assertEquals(dates.sorted(), dates)
    }

    @Test
    fun naruto_vaultProgressOverlay_marksCompletedSegmentsAndSetsUpNext() {
        val catalog = loadBundledCatalog()
        val narutoBp = catalog.findForProvider("anilist", "20")!!
        val localNaruto = sampleItem(
            id = "local_naruto",
            source = "anilist",
            providerId = "20",
            title = "Naruto",
            status = "watching",
            episode = 105,
            totalEpisodes = 220
        )

        val resolved = StoryTimelineEngine.resolveFromBlueprint(
            blueprint = narutoBp,
            liveByKey = emptyMap(),
            vaultItems = listOf(localNaruto),
            orderMode = TimelineOrderMode.MY_ORDER,
            canonMode = CanonMode.INCLUDE_FILLER,
            currentDetailKey = null
        )
        val ep1To101 = resolved.nodes.first { it.providerId == "20" && it.episodeEnd == 101 }
        val landOfSnow = resolved.nodes.first { it.providerId == "442" }
        assertTrue("Ep 1-101 must be completed when Vault progress is Ep 105", ep1To101.segmentCompleted)
        assertFalse("Land of Snow movie is not watched yet", landOfSnow.segmentCompleted)
        assertTrue("Land of Snow breakpoint should be UP NEXT right after Ep 1-101", landOfSnow.isUpNext)
    }

    @Test
    fun mcu_myOrder_mixesMoviesAndSeriesWithoutFillerToggle() {
        val catalog = loadBundledCatalog()
        val mcuBp = catalog.blueprints.first { it.key == "mcu" }
        val resolved = StoryTimelineEngine.resolveFromBlueprint(
            blueprint = mcuBp,
            liveByKey = emptyMap(),
            vaultItems = emptyList(),
            orderMode = TimelineOrderMode.MY_ORDER,
            canonMode = CanonMode.CANON_ONLY,
            currentDetailKey = null
        )
        assertTrue(resolved.isCuratedBlueprint)
        assertFalse("MCU has no anime filler content so filler toggle must stay hidden", resolved.hasFillerOption)
        assertTrue(resolved.nodes.any { it.mediaType == "movie" })
        assertTrue(resolved.nodes.any { it.mediaType == "series" })
    }

    @Test
    fun groupVaultItemsForTimelines_keepsCompletedAndOnHoldTitles() {
        val catalog = loadBundledCatalog()
        val completedPrequel = sampleItem(
            id = "n1",
            source = "anilist",
            providerId = "20",
            title = "Naruto",
            status = "completed",
            episode = 220,
            totalEpisodes = 220
        )
        val onHoldSequel = sampleItem(
            id = "n2",
            source = "anilist",
            providerId = "1735",
            title = "Naruto: Shippuden",
            status = "onhold",
            episode = 120,
            totalEpisodes = 500
        )
        val droppedItem = sampleItem(
            id = "d1",
            source = "anilist",
            providerId = "999999",
            title = "Dropped Show",
            status = "dropped"
        )

        val hubs = StoryTimelineEngine.groupVaultItemsForTimelines(
            allItems = listOf(completedPrequel, onHoldSequel, droppedItem),
            catalog = catalog,
            orderMode = TimelineOrderMode.MY_ORDER,
            globalSkipFiller = true
        )
        assertEquals(1, hubs.size)
        assertEquals("naruto", hubs.first().franchiseKey)
        assertEquals(2, hubs.first().vaultItems.size)
        assertTrue(hubs.first().completedCount == 1)
    }

    @Test
    fun uncuratedLiveGraph_staysHonestWithNoFillerOption() {
        val lead = UnifiedMediaSummary(
            source = "anilist",
            providerId = "777001",
            mediaType = "anime",
            title = "Frieren: Beyond Journey's End",
            releaseDate = "2023-09-29",
            totalEpisodes = 28
        )
        val seq = UnifiedMediaSummary(
            source = "anilist",
            providerId = "777002",
            mediaType = "anime",
            title = "Frieren: Beyond Journey's End Season 2",
            releaseDate = "2026-01-16",
            totalEpisodes = 10
        )
        val details = UnifiedMediaDetails(
            summary = lead,
            hook = "Hook",
            fullSynopsis = "Synopsis",
            relations = listOf(
                UnifiedRelation("SEQUEL", seq),
                UnifiedRelation("MAIN SERIES", lead)
            )
        )
        val resolved = StoryTimelineEngine.resolveForDetails(
            details = details,
            vaultItems = emptyList(),
            catalog = StoryBlueprintCatalog(),
            orderMode = TimelineOrderMode.MY_ORDER,
            canonMode = CanonMode.CANON_ONLY
        )
        assertFalse(resolved.isCuratedBlueprint)
        assertFalse(resolved.hasFillerOption)
        assertNull(resolved.nextBreakpointCallout)
        assertEquals(listOf("777001", "777002"), resolved.nodes.map { it.providerId })
    }

    @Test
    fun fillerRangeMath_computesCountsAndNextCanonEpisode() {
        val ranges = listOf(
            com.example.domain.EpisodeRange(5, 7),
            com.example.domain.EpisodeRange(10, 10)
        )
        assertEquals(4, FillerRangeMath.countFillersInRange(1, 10, ranges))
        assertEquals(6, FillerRangeMath.countCanonInRange(1, 10, ranges))
        assertEquals(8, FillerRangeMath.nextCanonEpisodeAfter(4, 12, ranges))
        assertEquals(11, FillerRangeMath.nextCanonEpisodeAfter(9, 12, ranges))
    }
}
