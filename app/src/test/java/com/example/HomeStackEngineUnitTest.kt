package com.example

import com.example.data.local.VaultWorkView
import com.example.domain.ActiveStackKey
import com.example.domain.EmblemKind
import com.example.domain.HomeStackEngine
import com.example.domain.HomeStackEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeStackEngineUnitTest {

    private fun item(
        id: String,
        title: String,
        status: String,
        mediaType: String = "anime",
        episode: Int = 0,
        totalEpisodes: Int? = null,
        chapter: Int = 0,
        watchCount: Int = 0,
        runtimeMin: Int = 24,
        updatedAt: Long = 1000L,
        lastProgressAt: Long = updatedAt,
        createdAt: Long = 500L,
        sortOrder: Int = 0,
        pinned: Boolean = false
    ) = VaultWorkView.create(
        id = id,
        source = "anilist",
        providerId = id,
        mediaType = mediaType,
        title = title,
        titleNorm = title.lowercase(),
        status = status,
        episode = episode,
        totalEpisodes = totalEpisodes,
        chapter = chapter,
        watchCount = watchCount,
        runtimeMin = runtimeMin,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastProgressAt = lastProgressAt,
        sortOrder = sortOrder,
        pinned = pinned
    )

    @Test
    fun strictStatusIsolation_stacksIndependentlyAcrossAllFiveSections() {
        val vault = listOf(
            // Watching: 2 Naruto -> 1 Stacked card (2)
            item("w1", "Naruto", status = "watching", episode = 100, totalEpisodes = 220, lastProgressAt = 5000L, updatedAt = 5000L),
            item("w2", "Naruto Shippuden", status = "watching", episode = 10, totalEpisodes = 500, lastProgressAt = 9000L, updatedAt = 9000L),
            // Completed: 3 Naruto -> 1 Stacked card (3)
            item("c1", "Naruto the Movie: Ninja Clash", status = "completed", mediaType = "movie", watchCount = 1, runtimeMin = 82, updatedAt = 3000L),
            item("c2", "Road to Ninja: Naruto the Movie", status = "completed", mediaType = "movie", watchCount = 1, runtimeMin = 109, updatedAt = 8000L),
            item("c3", "Boruto: Naruto the Movie", status = "completed", mediaType = "movie", watchCount = 1, runtimeMin = 95, updatedAt = 6000L),
            // Watchlist: 1 Naruto -> regular Single card
            item("wl1", "The Last: Naruto the Movie", status = "watchlist", mediaType = "movie", runtimeMin = 112),
            // On Hold: 2 One Piece -> 1 Stacked card (2)
            item("oh1", "One Piece", status = "onhold", episode = 200, updatedAt = 2000L),
            item("oh2", "One Piece Film: Red", status = "onhold", mediaType = "movie", episode = 40, runtimeMin = 115, updatedAt = 4000L),
            // Dropped: 2 Bleach -> 1 Stacked card (2)
            item("d1", "Bleach", status = "dropped", episode = 30, updatedAt = 1000L),
            item("d2", "Bleach: Thousand-Year Blood War", status = "dropped", episode = 4, updatedAt = 2500L)
        )

        // Watching section
        val watching = HomeStackEngine.build(vault.filter { it.status == "watching" }, sortMode = "smart")
        assertEquals(1, watching.size)
        val wStack = watching.first() as HomeStackEntry.Stacked
        assertEquals("watching", wStack.status)
        assertEquals("naruto", wStack.franchiseKey)
        assertEquals(EmblemKind.LEAF_SWIRL, wStack.emblem)
        assertEquals(2, wStack.items.size)
        assertEquals(110, wStack.totalEpisodesWatched)
        assertEquals("w2", wStack.coverItem.id) // Most recently progressed active item on top

        // Completed section
        val completed = HomeStackEngine.build(vault.filter { it.status == "completed" }, sortMode = "smart")
        assertEquals(1, completed.size)
        val cStack = completed.first() as HomeStackEntry.Stacked
        assertEquals("completed", cStack.status)
        assertEquals(3, cStack.items.size)
        assertEquals("c2", cStack.coverItem.id) // Most recently finished on top
        assertEquals(286, cStack.totalMinutesWatched) // 82 + 109 + 95

        // Watchlist section (only 1 Naruto -> single card)
        val watchlist = HomeStackEngine.build(vault.filter { it.status == "watchlist" }, sortMode = "smart")
        assertEquals(1, watchlist.size)
        assertTrue(watchlist.first() is HomeStackEntry.Single)
        assertEquals("wl1", watchlist.first().coverItem.id)

        // On Hold section
        val onHold = HomeStackEngine.build(vault.filter { it.status == "onhold" }, sortMode = "smart")
        assertEquals(1, onHold.size)
        assertEquals(2, (onHold.first() as HomeStackEntry.Stacked).items.size)

        // Dropped section
        val dropped = HomeStackEngine.build(vault.filter { it.status == "dropped" }, sortMode = "smart")
        assertEquals(1, dropped.size)
        assertEquals(2, (dropped.first() as HomeStackEntry.Stacked).items.size)

        // Cross-status search MUST keep Naruto entries separated by status
        val crossSearch = HomeStackEngine.build(vault, sortMode = "smart")
        val narutoEntries = crossSearch.filter {
            (it is HomeStackEntry.Stacked && it.franchiseKey == "naruto") ||
                (it is HomeStackEntry.Single && it.item.id == "wl1")
        }
        assertEquals(3, narutoEntries.size) // watching stack, completed stack, watchlist single
    }

    @Test
    fun smartAutoSort_ordersByTotalEpisodesThenMinutesThenUpdatedAt() {
        val items = listOf(
            // Tie at 100 ep, lower minutes (100 * 12 = 1200)
            item("a", "Short Ep Show", status = "watching", episode = 100, runtimeMin = 12, updatedAt = 9999L),
            // Tie at 100 ep, higher minutes (100 * 24 = 2400)
            item("b", "Standard Ep Show", status = "watching", episode = 100, runtimeMin = 24, updatedAt = 1000L),
            // Highest summed episodes across stack (60 + 80 = 140)
            item("n1", "Naruto", status = "watching", episode = 60, runtimeMin = 24, updatedAt = 2000L),
            item("n2", "Naruto Shippuden", status = "watching", episode = 80, runtimeMin = 24, updatedAt = 3000L),
            // Tie on 100 ep + 2400 mins with "b", but newer updatedAt
            item("c", "Newer Standard Show", status = "watching", episode = 100, runtimeMin = 24, updatedAt = 5000L)
        )

        val sorted = HomeStackEngine.build(items, sortMode = "smart")
        assertEquals(4, sorted.size)
        assertEquals("stack_watching_naruto", sorted[0].entryKey) // 140 ep summed
        assertEquals("single_watching_c", sorted[1].entryKey)     // 100 ep, 2400m, updated 5000
        assertEquals("single_watching_b", sorted[2].entryKey)     // 100 ep, 2400m, updated 1000
        assertEquals("single_watching_a", sorted[3].entryKey)     // 100 ep, 1200m
    }

    @Test
    fun resolveStackItems_returnsOnlyItemsFromMatchingStatusAndFranchise() {
        val vault = listOf(
            item("n1", "Naruto", status = "watching", episode = 20, lastProgressAt = 2000L),
            item("n2", "Naruto Shippuden", status = "watching", episode = 5, lastProgressAt = 5000L),
            item("n3", "Naruto the Movie", status = "completed", mediaType = "movie", watchCount = 1),
            item("o1", "One Piece", status = "watching", episode = 500)
        )

        val resolved = HomeStackEngine.resolveStackItems(vault, ActiveStackKey("watching", "naruto"))
        assertEquals(listOf("n2", "n1"), resolved.map { it.id })
    }
}
