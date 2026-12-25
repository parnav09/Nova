package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.NovaRepository
import com.example.data.local.MediaItemEntity
import com.example.data.local.NovaDatabase
import com.example.data.remote.ProviderRateLimiter
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.NovaTextUtils
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryTimelineNode
import com.example.platform.OngoingEpisodeTrackerWorker
import com.example.platform.ReleaseRadarWorker
import com.example.ui.components.SpoilerShieldState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NinePillarStabilityTest {

    // --- Pillar 6: Sliding-window + min-interval rate limiter ---

    @Test
    fun `rate limiter enforces min interval and sliding window ceiling`() = runTest {
        var fakeNow = 10_000L
        val sleeps = mutableListOf<Long>()
        val limiter = ProviderRateLimiter(
            minIntervalMs = 1_000L,
            maxRequestsPerWindow = 3,
            windowMs = 10_000L,
            clockMs = { fakeNow },
            sleeper = { waitMs ->
                sleeps.add(waitMs)
                fakeNow += waitMs
            }
        )

        repeat(4) { limiter.awaitSlot() }

        assertEquals(3, limiter.recentCount(fakeNow))
        // 4th request must wait for the oldest of the 3 requests to expire from the 10s window
        assertTrue("Expected sliding-window wait > 5000ms, got $sleeps", sleeps.last() >= 7_000L)
    }

    // --- Pillar 9: Verified franchise collection matching ---

    @Test
    fun `franchise logo matcher rejects single-series collections for umbrella universes`() {
        assertFalse(
            NovaRepository.isVerifiedFranchiseCollectionMatch(
                collectionName = "The Avengers Collection",
                franchiseKey = "mcu",
                franchiseName = "Marvel Cinematic Universe"
            )
        )
        assertFalse(
            NovaRepository.isVerifiedFranchiseCollectionMatch(
                collectionName = "Captain America Collection",
                franchiseKey = "mcu",
                franchiseName = "Marvel Cinematic Universe"
            )
        )
        assertTrue(
            NovaRepository.isVerifiedFranchiseCollectionMatch(
                collectionName = "Harry Potter Collection",
                franchiseKey = "harry_potter",
                franchiseName = "Harry Potter"
            )
        )
        assertTrue(
            NovaRepository.isVerifiedFranchiseCollectionMatch(
                collectionName = "The Lord of the Rings Collection",
                franchiseKey = "lotr",
                franchiseName = "Lord of the Rings"
            )
        )
        assertFalse(
            NovaRepository.isVerifiedFranchiseCollectionMatch(
                collectionName = null,
                franchiseKey = "mcu",
                franchiseName = "Marvel Cinematic Universe"
            )
        )
    }

    // --- Pillar 8: DST-safe countdowns, delayed/offline honesty, and worker decoupling ---

    @Test
    fun `calendar day delta handles DST spring-forward cleanly`() {
        val nyTz = TimeZone.getTimeZone("America/New_York")
        // 2026-03-07 23:00 EST -> 2026-03-08 04:00 EDT (only 4 real hours apart, still next local day)
        val beforeMidnight = Calendar.getInstance(nyTz).apply {
            clear()
            set(2026, Calendar.MARCH, 7, 23, 0, 0)
        }.timeInMillis
        val afterDstJump = Calendar.getInstance(nyTz).apply {
            clear()
            set(2026, Calendar.MARCH, 8, 4, 0, 0)
        }.timeInMillis

        assertEquals(1, NovaTextUtils.localCalendarDayDelta(beforeMidnight, afterDstJump, nyTz))
        assertTrue(
            NovaTextUtils.formatRelativeCountdown(afterDstJump, beforeMidnight, nyTz)
                .startsWith("Drops tomorrow")
        )
    }

    @Test
    fun `ongoing countdown reports delayed and stale offline states honestly`() {
        val now = 1_750_000_000_000L
        val overdueMs = now - 3L * 3_600_000L
        assertEquals(
            "Delayed · checking",
            NovaTextUtils.formatOngoingCountdownStatus(overdueMs, nowUtcMs = now, isOffline = false)
        )
        assertEquals(
            "Delayed · check online",
            NovaTextUtils.formatOngoingCountdownStatus(overdueMs, nowUtcMs = now, isOffline = true)
        )

        val upcomingMs = now + 5L * 3_600_000L
        val staleCheckMs = now - 15L * 3_600_000L
        val offlineText = NovaTextUtils.formatOngoingCountdownStatus(
            targetUtcMs = upcomingMs,
            nowUtcMs = now,
            lastCheckedAtMs = staleCheckMs,
            isOffline = true
        )
        assertTrue("Expected '(offline)' suffix, got: $offlineText", offlineText.endsWith("(offline)"))
    }

    @Test
    fun `ongoing episode tracker is decoupled from franchise release radar`() {
        assertNotEquals(
            ReleaseRadarWorker.UNIQUE_PERIODIC_NAME,
            OngoingEpisodeTrackerWorker.UNIQUE_PERIODIC_NAME
        )
        assertEquals(6L, OngoingEpisodeTrackerWorker.INTERVAL_HOURS)

        val now = 1_750_000_000_000L
        val items = listOf(
            testItem(id = "a1", providerId = "101", isOngoing = true, airingStatus = "airing"),
            testItem(id = "a2", providerId = "102", status = "dropped", isOngoing = true, airingStatus = "airing"),
            testItem(id = "a3", providerId = "103", isOngoing = false, airingStatus = "finished"),
            testItem(id = "a4", providerId = "", isOngoing = true, airingStatus = "airing"),
            testItem(id = "a5", providerId = "105", source = "custom", isOngoing = true, airingStatus = "airing"),
            testItem(id = "a6", providerId = "106", isOngoing = false, airingStatus = "finished", deletedAt = now)
        )
        val candidates = OngoingEpisodeTrackerWorker.selectOngoingCandidates(items, now)
        assertEquals(listOf("a1"), candidates.map { it.id })

        val keyUtc = OngoingEpisodeTrackerWorker.buildEpisodeDedupKey("a1", 5, now, TimeZone.getTimeZone("UTC"))
        val keyRepeat = OngoingEpisodeTrackerWorker.buildEpisodeDedupKey("a1", 5, now, TimeZone.getTimeZone("UTC"))
        assertEquals(keyUtc, keyRepeat)
        assertTrue(keyUtc.startsWith("ongoing_alert:a1:e5:"))
    }

    // --- Pillar 4: One Piece live episode bounds ---

    @Test
    fun `open-ended timeline node rangeLabel uses live upper bound instead of static From Ep`() {
        val node = StoryTimelineNode(
            nodeId = "one_piece_final",
            source = "anilist",
            providerId = "21",
            mediaType = "anime",
            title = "One Piece: Egghead Arc",
            formatBadge = "Series",
            episodeStart = 1031,
            episodeEnd = null,
            totalEpisodes = 1122,
            nextAiringEp = 1123
        )
        assertEquals("Ep 1031–1122+", node.rangeLabel)

        val liveNoTotal = node.copy(totalEpisodes = null, wholeSeriesTotalEpisodes = null, nextAiringEp = 1123)
        assertEquals("Ep 1031–1122+", liveNoTotal.rangeLabel)

        val liveUnknown = node.copy(totalEpisodes = null, wholeSeriesTotalEpisodes = null, nextAiringEp = 1031)
        assertEquals("Ep 1031+ · Live", liveUnknown.rangeLabel)
    }

    // --- Pillar 5: 10-tap shatterable Spoiler Shield state machine ---

    @Test
    fun `spoiler shield stays sealed for first nine taps and shatters on tenth`() {
        var state = SpoilerShieldState()
        assertFalse(state.isShattered)
        assertEquals(10, state.tapsRemaining)
        assertEquals(0, state.crackLevel)

        state = state.registerTap(normX = 0.2f, normY = 0.3f)
        assertFalse(state.isShattered)
        assertEquals(1, state.crackLevel)
        assertEquals(9, state.tapsRemaining)

        state = state.registerTap(normX = 1.5f, normY = -0.2f)
        assertFalse(state.isShattered)
        assertEquals(2, state.crackLevel)
        assertEquals(8, state.tapsRemaining)
        assertEquals(0.92f, state.impactNormX, 0.001f)
        assertEquals(0.16f, state.impactNormY, 0.001f)

        repeat(7) {
            state = state.registerTap(normX = 0.5f, normY = 0.5f)
            assertFalse(state.isShattered)
        }
        assertEquals(9, state.crackLevel)
        assertEquals(1, state.tapsRemaining)

        val shattered = state.registerTap(normX = 0.5f, normY = 0.5f)
        assertTrue(shattered.isShattered)
        assertEquals(10, shattered.crackLevel)
        assertEquals(0, shattered.tapsRemaining)
        assertEquals(10, shattered.impactHistory.size)

        // Idempotent after shatter
        assertEquals(shattered, shattered.registerTap(0.9f, 0.9f))
    }

    // --- Pillars 1 & 7: Persistent daily feed cache & Vault non-deletion guard ---

    @Test
    fun `daily feed page round-trips through Room and supports offline stale fallback`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NovaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = NovaRepository(db, db.novaDao())
            val sample = listOf(
                UnifiedMediaSummary(
                    source = "tmdb",
                    providerId = "9991",
                    mediaType = "series",
                    title = "Daily Trending Test",
                    posterUrl = "https://image.tmdb.org/t/p/w500/abc.jpg",
                    releaseDate = "2026-12-01",
                    isOngoing = true,
                    airingStatus = "airing",
                    genres = listOf("Drama")
                )
            )
            repo.saveDailyFeedPage("all", "2026-12-23", page = 1, items = sample, hasMore = true, nowMs = 5_000L)

            val exact = repo.loadDailyFeedPage("all", "2026-12-23", page = 1, allowStaleFallback = false)
            assertNotNull(exact)
            assertEquals("Daily Trending Test", exact!!.items.single().title)
            assertEquals("2026-12-01", exact.items.single().releaseDate)
            assertTrue(exact.hasMore)

            assertNull(repo.loadDailyFeedPage("all", "2026-12-24", page = 1, allowStaleFallback = false))
            val fallback = repo.loadDailyFeedPage("all", "2026-12-24", page = 1, allowStaleFallback = true)
            assertNotNull(fallback)
            assertEquals("Daily Trending Test", fallback!!.items.single().title)
        } finally {
            db.close()
        }
    }

    @Test
    fun `reconcileAndHealTimelinesFromCatalog never deletes an active Vault item without verified replacement`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NovaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.novaDao()
            val repo = NovaRepository(db, dao)
            val activeItem = testItem(
                id = "vault_item_1",
                source = "tmdb",
                providerId = "12345",
                title = "Precious Vault Item",
                franchiseId = "test_franchise"
            )
            dao.upsertItem(activeItem)

            repo.reconcileAndHealTimelinesFromCatalog(StoryBlueprintCatalog(version = 1, blueprints = emptyList(), aliases = emptyList()))

            val stillThere = dao.getItemById("vault_item_1")
            assertNotNull("Vault item must never be silently deleted", stillThere)
            assertNull(stillThere?.deletedAt)
        } finally {
            db.close()
        }
    }

    private fun testItem(
        id: String,
        source: String = "anilist",
        providerId: String = "1",
        title: String = "Test Show",
        status: String = "watching",
        isOngoing: Boolean = false,
        airingStatus: String = "unknown",
        franchiseId: String? = null,
        deletedAt: Long? = null
    ) = MediaItemEntity(
        id = id,
        source = source,
        providerId = providerId,
        mediaType = "anime",
        title = title,
        titleNorm = title.lowercase(),
        status = status,
        isOngoing = isOngoing,
        airingStatus = airingStatus,
        franchiseId = franchiseId,
        createdAt = 1_000L,
        updatedAt = 1_000L,
        lastProgressAt = 1_000L,
        deletedAt = deletedAt
    )
}
