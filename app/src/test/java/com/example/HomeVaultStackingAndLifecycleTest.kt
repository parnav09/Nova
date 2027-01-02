package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.NovaRepository
import com.example.data.local.VaultWorkView
import com.example.data.local.NovaDatabase
import com.example.domain.ActiveStackKey
import com.example.domain.HomeStackEngine
import com.example.domain.HomeStackEntry
import com.example.domain.StatusAutomationEngine
import com.example.domain.BlueprintNode
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryOrderBlueprint
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeVaultStackingAndLifecycleTest {

    private val dayMs = 86_400_000L

    private fun mcuCatalog() = StoryBlueprintCatalog(
        version = 1,
        blueprints = listOf(
            StoryOrderBlueprint(
                key = "mcu",
                name = "Marvel Cinematic Universe",
                providerScope = "tmdb",
                matchProviderKeys = setOf("tmdb:24428", "tmdb:497698", "tmdb:122226", "tmdb:114472", "tmdb:88396", "tmdb:822119", "tmdb:202555"),
                nodes = listOf(
                    BlueprintNode(source = "tmdb", providerId = "497698", mediaType = "movie", title = "Black Widow", format = "MOVIE", runtimeMin = 134),
                    BlueprintNode(source = "tmdb", providerId = "822119", mediaType = "movie", title = "Captain America: Brave New World", format = "MOVIE", runtimeMin = 119),
                    BlueprintNode(source = "tmdb", providerId = "202555", mediaType = "series", title = "Daredevil: Born Again", format = "TV", totalEpisodes = 9)
                )
            )
        ),
        aliases = emptyList()
    )

    @Test
    fun `mcu stack unifies Black Widow, legacy marvel key, and series with exact modal parity`() {
        val catalog = mcuCatalog()
        val items = listOf(
            item("m1", source = "tmdb", providerId = "24428", mediaType = "movie", title = "The Avengers", status = "watchlist", runtimeMin = 143, franchiseId = "marvel"),
            item("m2", source = "tmdb", providerId = "497698", mediaType = "movie", title = "Black Widow", status = "watchlist", runtimeMin = 134),
            item("m3", source = "tmdb", providerId = "122226", mediaType = "series", title = "Echo", status = "watchlist", totalEpisodes = 5, runtimeMin = 42),
            item("m4", source = "tmdb", providerId = "114472", mediaType = "series", title = "Secret Invasion", status = "watchlist", totalEpisodes = 6, runtimeMin = 45),
            item("m5", source = "tmdb", providerId = "88396", mediaType = "series", title = "The Falcon and the Winter Soldier", status = "watchlist", totalEpisodes = 6, runtimeMin = 50),
            item("m6", source = "tmdb", providerId = "822119", mediaType = "movie", title = "Captain America: Brave New World", status = "watchlist", runtimeMin = 119),
            item("m7", source = "tmdb", providerId = "202555", mediaType = "series", title = "Daredevil: Born Again", status = "watchlist", totalEpisodes = 9, runtimeMin = 45)
        )

        val entries = HomeStackEngine.build(items, stackingEnabled = true, blueprintCatalog = catalog)
        assertEquals("Expected strictly ONE unified MCU stack, got: ${entries.map { it.entryKey }}", 1, entries.size)
        val stack = entries.single() as HomeStackEntry.Stacked
        assertEquals("mcu", stack.franchiseKey)
        assertEquals(7, stack.items.size)

        val modalEntry = HomeStackEngine.resolveStackEntry(items, ActiveStackKey("watchlist", "mcu"), blueprintCatalog = catalog)
        assertNotNull(modalEntry)
        assertEquals(stack.items.size, modalEntry!!.items.size)
        assertEquals(stack.metrics, modalEntry.metrics)
        assertEquals(26, modalEntry.metrics.episodesLeft)
        assertTrue(modalEntry.metrics.minutesLeft > 0)
        assertEquals("3 Movies · 4 Series", modalEntry.metrics.breakdownLabel)
    }

    @Test
    fun `watching stays unstacked while secondary tabs stack at 2+ and keep 1 item single`() {
        val mcuWatching = listOf(
            item("w1", mediaType = "movie", title = "Iron Man", status = "watching", runtimeMin = 126),
            item("w2", mediaType = "movie", title = "Thor", status = "watching", runtimeMin = 115),
            item("w3", mediaType = "series", title = "Loki", status = "watching", totalEpisodes = 12, runtimeMin = 48)
        )
        // Mirrors HomeScreen rule: stackingEnabled = false for Watching
        val watchingEntries = HomeStackEngine.build(mcuWatching, stackingEnabled = false)
        assertEquals(3, watchingEntries.size)
        assertTrue(watchingEntries.all { it is HomeStackEntry.Single })

        val singleWatchlist = listOf(
            item("s1", mediaType = "movie", title = "Black Widow", status = "watchlist", runtimeMin = 134)
        )
        val wlEntries = HomeStackEngine.build(singleWatchlist, stackingEnabled = true)
        assertEquals(1, wlEntries.size)
        assertTrue(wlEntries.single() is HomeStackEntry.Single)
    }

    @Test
    fun `mcu watchlist computes non-zero movie and series time left accurately`() {
        val items = listOf(
            item("m1", source = "tmdb", providerId = "822119", mediaType = "movie", title = "Captain America: Brave New World", status = "watchlist", runtimeMin = 119),
            item("m2", source = "tmdb", providerId = "202555", mediaType = "series", title = "Daredevil: Born Again", status = "watchlist", totalEpisodes = 9, runtimeMin = 45),
            item("m3", source = "tmdb", providerId = "986056", mediaType = "movie", title = "Thunderbolts*", status = "watchlist", runtimeMin = 0) // zero -> fallback 105m
        )
        val metrics = HomeStackEngine.computeMetrics("watchlist", items)
        assertEquals(9, metrics.episodesLeft)
        assertEquals(119 + 9 * 45 + 105, metrics.minutesLeft)
        assertEquals("EST. LEFT", metrics.primaryTimeLabel)
        assertEquals("EP LEFT", metrics.secondaryCountLabel)
        assertEquals("9 ep", metrics.secondaryCountValue)
        assertEquals("CONTENTS", metrics.contentsLabel)
        assertEquals("2 Movies · 1 Series", metrics.breakdownLabel)
    }

    @Test
    fun `naruto watchlist uses remaining boruto episodes and movie runtime instead of watched 83`() {
        val items = listOf(
            item("n1", source = "anilist", providerId = "21220", mediaType = "movie", title = "Boruto: Naruto the Movie", status = "watchlist", runtimeMin = 95),
            item("n2", source = "anilist", providerId = "97938", mediaType = "anime", title = "Boruto: Naruto Next Generations", status = "watchlist", episode = 83, totalEpisodes = 293, runtimeMin = 24)
        )
        val metrics = HomeStackEngine.computeMetrics("watchlist", items)
        assertEquals(210, metrics.episodesLeft)
        assertEquals(210 * 24 + 95, metrics.minutesLeft) // 5135 min (~3d 13h)
        assertEquals(83, metrics.episodesWatched)
        assertEquals("210 ep", metrics.secondaryCountValue)
        assertEquals("1 Movie · 1 Anime", metrics.breakdownLabel)
        assertTrue(metrics.primaryTimeValue.contains("3d 13h"))
    }

    @Test
    fun `mixed anime and manga stack shows ep and ch separately and completed hides 0 left`() {
        val mixed = listOf(
            item("a1", mediaType = "anime", title = "Naruto", status = "watchlist", episode = 0, totalEpisodes = 220, runtimeMin = 24),
            item("mg1", mediaType = "manga", title = "Naruto Manga", status = "watchlist", chapter = 10, totalChapters = 50, runtimeMin = 10)
        )
        val wlMetrics = HomeStackEngine.computeMetrics("watchlist", mixed)
        assertEquals("EP · CH LEFT", wlMetrics.secondaryCountLabel)
        assertEquals("220 ep · 40 ch", wlMetrics.secondaryCountValue)
        assertEquals("1 Anime · 1 Manga", wlMetrics.breakdownLabel)

        val completed = listOf(
            item("c1", mediaType = "movie", title = "The Avengers", status = "completed", runtimeMin = 143, watchCount = 1),
            item("c2", mediaType = "series", title = "Loki", status = "completed", episode = 12, totalEpisodes = 12, runtimeMin = 48)
        )
        val doneMetrics = HomeStackEngine.computeMetrics("completed", completed)
        assertEquals("EST. WATCHED", doneMetrics.primaryTimeLabel)
        assertEquals("EP WATCHED", doneMetrics.secondaryCountLabel)
        assertEquals("COMPLETED", doneMetrics.contentsLabel)
        assertEquals("1 Movie · 1 Series", doneMetrics.breakdownLabel)
        assertEquals(143 + 12 * 48, doneMetrics.minutesWatched)
        assertFalse("Completed header must never mention 'left'", doneMetrics.primaryTimeValue.contains("left", ignoreCase = true))
        assertFalse("Completed footer must never mention '0 left'", doneMetrics.outerFooterMetric.contains("0 left", ignoreCase = true))

        val dropped = HomeStackEngine.computeMetrics("dropped", listOf(
            item("d1", mediaType = "series", title = "Secret Invasion", status = "dropped", episode = 2, totalEpisodes = 6, runtimeMin = 45)
        ))
        assertEquals("EST. WATCHED", dropped.primaryTimeLabel)
        assertEquals("DROPPED", dropped.contentsLabel)
        assertEquals(90, dropped.minutesWatched)
    }

    @Test
    fun `inactivity lifecycle exempts ongoing items and applies 90d On Hold and 150d Dropped`() {
        val now = 1_800_000_000_000L

        // Ongoing anime/series/manga are EXEMPT even after 365 days
        assertNull(
            StatusAutomationEngine.evaluateLifecycleTransition(
                status = "watchlist", holdReason = "", mediaType = "anime",
                isOngoing = true, airingStatus = "airing",
                lastProgressAtUtc = now - 365L * dayMs, createdAtUtc = now - 365L * dayMs,
                autoPauseEnabled = true, nowUtcMs = now
            )
        )
        assertNull(
            StatusAutomationEngine.evaluateLifecycleTransition(
                status = "watching", holdReason = "", mediaType = "manga",
                isOngoing = false, airingStatus = "releasing",
                lastProgressAtUtc = now - 200L * dayMs, createdAtUtc = now - 200L * dayMs,
                autoPauseEnabled = true, nowUtcMs = now
            )
        )

        // Finished movie/series: 89d stays in watchlist, 90d -> On Hold, 150d -> Dropped
        assertNull(
            StatusAutomationEngine.evaluateLifecycleTransition(
                status = "watchlist", holdReason = "", mediaType = "movie",
                isOngoing = false, airingStatus = "finished",
                lastProgressAtUtc = now - 89L * dayMs, createdAtUtc = now - 89L * dayMs,
                autoPauseEnabled = true, nowUtcMs = now
            )
        )
        val at90 = StatusAutomationEngine.evaluateLifecycleTransition(
            status = "watchlist", holdReason = "", mediaType = "movie",
            isOngoing = false, airingStatus = "finished",
            lastProgressAtUtc = now - 90L * dayMs, createdAtUtc = now - 90L * dayMs,
            autoPauseEnabled = true, nowUtcMs = now
        )
        assertEquals("onhold", at90?.nextStatus)
        assertEquals("auto", at90?.holdReason)

        val at150 = StatusAutomationEngine.evaluateLifecycleTransition(
            status = "watchlist", holdReason = "", mediaType = "series",
            isOngoing = false, airingStatus = "finished",
            lastProgressAtUtc = now - 150L * dayMs, createdAtUtc = now - 150L * dayMs,
            autoPauseEnabled = true, nowUtcMs = now
        )
        assertEquals("dropped", at150?.nextStatus)
        assertEquals("auto_dropped", at150?.holdReason)

        val onHoldAt150 = StatusAutomationEngine.evaluateLifecycleTransition(
            status = "onhold", holdReason = "auto", mediaType = "anime",
            isOngoing = false, airingStatus = "finished",
            lastProgressAtUtc = now - 150L * dayMs, createdAtUtc = now - 150L * dayMs,
            autoPauseEnabled = true, nowUtcMs = now
        )
        assertEquals("dropped", onHoldAt150?.nextStatus)
    }

    @Test
    fun `repository sweep transitions only finished idle items and backfill stamps franchiseId safely`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NovaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.novaDao()
            val repo = NovaRepository(db, dao)
            val now = 1_800_000_000_000L

            val ongoing = item("ongoing_keep", source = "tmdb", providerId = "202555", mediaType = "series", title = "Daredevil: Born Again",
                status = "watchlist", isOngoing = true, airingStatus = "airing", createdAt = now - 180L * dayMs, lastProgressAt = now - 180L * dayMs)
            val movieHold = item("movie_hold", source = "tmdb", providerId = "497698", mediaType = "movie", title = "Black Widow",
                status = "watchlist", isOngoing = false, airingStatus = "finished", runtimeMin = 134, createdAt = now - 95L * dayMs, lastProgressAt = now - 95L * dayMs)
            val movieDrop = item("movie_drop", source = "tmdb", providerId = "822119", mediaType = "movie", title = "Captain America: Brave New World",
                status = "watchlist", isOngoing = false, airingStatus = "finished", runtimeMin = 119, createdAt = now - 155L * dayMs, lastProgressAt = now - 155L * dayMs)
            listOf(ongoing, movieHold, movieDrop).forEach {
                dao.upsertWork(it.work)
                it.units.forEach { u -> dao.upsertSeasonUnit(u) }
            }

            val stamped = repo.backfillMissingFranchiseIds(mcuCatalog())
            assertEquals(3, stamped)
            val stampedGroupId = dao.getWorkById("movie_hold")?.franchiseGroupId
            assertNotNull(stampedGroupId)
            assertEquals("mcu", dao.getFranchiseGroupById(stampedGroupId!!)?.groupKey)

            val moved = repo.runInactivityLifecycleSweep(now)
            assertEquals(2, moved)
            assertEquals("watchlist", dao.getWorkById("ongoing_keep")?.status)
            assertEquals("onhold", dao.getWorkById("movie_hold")?.status)
            assertEquals("dropped", dao.getWorkById("movie_drop")?.status)
        } finally {
            db.close()
        }
    }

    private fun item(
        id: String,
        source: String = "tmdb",
        providerId: String = id,
        mediaType: String = "series",
        title: String,
        status: String = "watchlist",
        isOngoing: Boolean = false,
        airingStatus: String = "finished",
        episode: Int = 0,
        totalEpisodes: Int? = null,
        chapter: Int = 0,
        totalChapters: Int? = null,
        watchCount: Int = 0,
        runtimeMin: Int = 45,
        franchiseId: String? = null,
        createdAt: Long = 1_000L,
        lastProgressAt: Long = 1_000L
    ) = VaultWorkView.create(
        id = id,
        source = source,
        providerId = providerId,
        mediaType = mediaType,
        title = title,
        titleNorm = title.lowercase(),
        status = status,
        isOngoing = isOngoing,
        airingStatus = airingStatus,
        episode = episode,
        totalEpisodes = totalEpisodes,
        chapter = chapter,
        totalChapters = totalChapters,
        watchCount = watchCount,
        runtimeMin = runtimeMin,
        franchiseId = franchiseId,
        createdAt = createdAt,
        updatedAt = lastProgressAt,
        lastProgressAt = lastProgressAt
    )
}
