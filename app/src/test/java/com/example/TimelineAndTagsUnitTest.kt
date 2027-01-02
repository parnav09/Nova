package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.TimelineBlueprintLoader
import com.example.data.local.ItemTagEntity
import com.example.data.local.VaultWorkView
import com.example.data.local.TagEntity
import com.example.domain.BlueprintNode
import com.example.domain.SmartTagFilterEngine
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryCanonClass
import com.example.domain.StoryOrderBlueprint
import com.example.domain.TagFilterMode
import com.example.domain.TagSortOption
import com.example.domain.TimelineSyncEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TimelineAndTagsUnitTest {

    private fun fakeItem(
        id: String,
        source: String,
        providerId: String,
        title: String,
        mediaType: String = "movie",
        status: String = "watching",
        updatedAt: Long = 100L,
        progress: Int = 0,
        total: Int? = null,
        deletedAt: Long? = null
    ) = VaultWorkView.create(
        id = id,
        source = source,
        providerId = providerId,
        mediaType = mediaType,
        title = title,
        titleNorm = title.lowercase(),
        status = status,
        episode = progress,
        totalEpisodes = if (mediaType != "movie") total else null,
        updatedAt = updatedAt,
        createdAt = 1L,
        lastProgressAt = updatedAt,
        deletedAt = deletedAt
    )

    @Test
    fun timelineAutoAppend_detectsNewCanonNodesAndSkipsTrashAndFillers() {
        val mcu = StoryOrderBlueprint(
            key = "mcu",
            name = "Marvel Cinematic Universe",
            providerScope = "tmdb",
            version = 2,
            nodes = listOf(
                BlueprintNode("tmdb", "1726", "movie", "Iron Man", "MOVIE", releaseDate = "2008-05-02"),
                BlueprintNode("tmdb", "1003596", "movie", "Avengers: Doomsday", "MOVIE", releaseDate = "2026-12-18"),
                BlueprintNode("tmdb", "1003598", "movie", "Avengers: Secret Wars", "MOVIE", releaseDate = "2027-12-17"),
                BlueprintNode("tmdb", "999999", "movie", "Bonus Recap Special", "SPECIAL", canonClass = StoryCanonClass.FILLER)
            )
        )
        val catalog = StoryBlueprintCatalog(version = 2, blueprints = listOf(mcu))
        val active = listOf(fakeItem("i1", "tmdb", "1726", "Iron Man", status = "completed"))
        val trashed = listOf(fakeItem("i2", "tmdb", "1003598", "Avengers: Secret Wars", status = "watchlist", deletedAt = 500L))

        val plans = TimelineSyncEngine.computeAutoAppendPlans(
            catalog = catalog,
            activeItems = active,
            trashedItems = trashed,
            todayIsoDate = "2026-12-22"
        )

        assertEquals(1, plans.size)
        val plan = plans.first()
        assertEquals("mcu", plan.blueprintKey)
        assertTrue(plan.notificationTitle.contains("Marvel Cinematic Universe"))
        assertEquals(listOf("1003596"), plan.newNodes.map { it.providerId })
        assertFalse(plan.newNodes.any { it.providerId == "1003598" }) // Trashed respected
        assertFalse(plan.newNodes.any { it.providerId == "999999" })  // Pure filler skipped
    }

    @Test
    fun timelineReleaseBadge_formatsUpcomingTbaAndDates() {
        assertEquals("Upcoming · TBA", TimelineSyncEngine.formatReleaseBadge("", isUpcoming = true))
        assertEquals("Upcoming · Dec 18, 2026", TimelineSyncEngine.formatReleaseBadge("2026-12-18", isUpcoming = true))
        assertEquals("2023", TimelineSyncEngine.formatReleaseBadge("2023-10-05", isUpcoming = false))
    }

    @Test
    fun smartTagFilterEngine_supportsAndOrDynamicCountsAndSort() {
        val tags = listOf(
            TagEntity(id = "t_mcu", name = "MCU", colorHex = "#FF0000", createdAt = 1L),
            TagEntity(id = "t_scifi", name = "Sci-Fi", colorHex = "#00FFFF", createdAt = 1L),
            TagEntity(id = "t_anime", name = "Anime", colorHex = "#AA00FF", createdAt = 1L)
        )
        val items = listOf(
            fakeItem("loki", "tmdb", "84958", "Loki", mediaType = "series", updatedAt = 300L, progress = 6, total = 12),
            fakeItem("iron", "tmdb", "1726", "Iron Man", mediaType = "movie", updatedAt = 100L, progress = 1, total = 1),
            fakeItem("steins", "anilist", "9253", "Steins;Gate", mediaType = "anime", updatedAt = 200L, progress = 12, total = 24)
        )
        val links = listOf(
            ItemTagEntity("loki", "t_mcu"),
            ItemTagEntity("loki", "t_scifi"),
            ItemTagEntity("iron", "t_mcu"),
            ItemTagEntity("steins", "t_scifi"),
            ItemTagEntity("steins", "t_anime")
        )

        val andRes = SmartTagFilterEngine.filterAndSort(
            allItems = items,
            allTags = tags,
            itemTags = links,
            selectedTagIds = setOf("t_mcu", "t_scifi"),
            mode = TagFilterMode.AND,
            sort = TagSortOption.RECENT
        )
        assertEquals(listOf("loki"), andRes.matchingItems.map { it.id })
        assertEquals(0, andRes.dynamicCountsByTagId["t_anime"])

        val orRes = SmartTagFilterEngine.filterAndSort(
            allItems = items,
            allTags = tags,
            itemTags = links,
            selectedTagIds = setOf("t_mcu", "t_anime"),
            mode = TagFilterMode.OR,
            sort = TagSortOption.TITLE
        )
        assertEquals(listOf("iron", "loki", "steins"), orRes.matchingItems.map { it.id })
        assertEquals(1, orRes.countByMediaType["movie"])
        assertEquals(1, orRes.countByMediaType["series"])
        assertEquals(1, orRes.countByMediaType["anime"])
    }

    @Test
    fun bundledCatalog_includesMcuPhase5AndPhase6Entries() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val loader = TimelineBlueprintLoader(context)
        val catalog = loader.loadBundled()
        assertTrue(catalog.version >= 2)
        val mcu = catalog.blueprints.firstOrNull { it.key == "mcu" }
        assertTrue("MCU blueprint must exist in bundled catalog", mcu != null)
        val titles = mcu!!.nodes.map { it.title.lowercase() }
        assertTrue(titles.any { it.contains("deadpool") && it.contains("wolverine") })
        assertTrue(titles.any { it.contains("fantastic four") })
        assertTrue(titles.any { it.contains("doomsday") })
        assertTrue(titles.any { it.contains("secret wars") })
    }
}
