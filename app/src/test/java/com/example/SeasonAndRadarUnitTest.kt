package com.example

import com.example.data.local.VaultWorkView
import com.example.data.local.RadarStateEntity
import com.example.data.remote.UnifiedMediaDetails
import com.example.data.remote.UnifiedMediaSummary
import com.example.data.remote.UnifiedSeasonInfo
import com.example.domain.SeasonMetadataCodec
import com.example.platform.RadarUpdateKind
import com.example.platform.ReleaseRadarDiffEngine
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
class SeasonAndRadarUnitTest {

    private fun makeItem(
        id: String = "loki-1",
        source: String = "tmdb",
        providerId: String = "84958",
        mediaType: String = "series",
        title: String = "Loki",
        status: String = "watching",
        season: Int = 1,
        episode: Int = 0,
        totalEpisodes: Int? = 12,
        totalSeasons: Int? = 2,
        seasonCountsJson: String = "{}",
        airingStatus: String = "finished",
        isOngoing: Boolean = false,
        posterUrl: String? = "https://img/poster.jpg",
        providerSyncedAt: Long? = 1000L
    ) = VaultWorkView.create(
        id = id,
        source = source,
        providerId = providerId,
        mediaType = mediaType,
        title = title,
        titleNorm = title.lowercase(),
        status = status,
        isOngoing = isOngoing,
        season = season,
        episode = episode,
        totalEpisodes = totalEpisodes,
        totalSeasons = totalSeasons,
        seasonCountsJson = seasonCountsJson,
        airingStatus = airingStatus,
        posterUrl = posterUrl,
        createdAt = 1000L,
        updatedAt = 1000L,
        lastProgressAt = 1000L,
        providerSyncedAt = providerSyncedAt
    )

    @Test
    fun lokiMultiSeasonBounds_capsSeasonOneAtSixAndShowsTotalTwelve() {
        val seasons = listOf(
            UnifiedSeasonInfo(seasonNumber = 1, title = "Season 1", episodeCount = 6, airingStatus = "finished", year = "2021"),
            UnifiedSeasonInfo(seasonNumber = 2, title = "Season 2", episodeCount = 6, airingStatus = "finished", year = "2023")
        )
        val encoded = SeasonMetadataCodec.encode(seasons)
        val boundsS1 = SeasonMetadataCodec.resolveBounds(
            requestedSeason = 1,
            storedTotalSeasons = 2,
            storedSeasonCountsJson = encoded,
            storedTotalEpisodes = 12,
            storedAiringStatus = "finished"
        )
        assertEquals(2, boundsS1.seasonCount)
        assertEquals(6, boundsS1.selectedSeasonEpisodes)
        assertEquals(12, boundsS1.wholeSeriesTotalEpisodes)
        assertEquals("2 seasons · 12 ep total", boundsS1.totalContextLabel)

        val boundsClamped = SeasonMetadataCodec.resolveBounds(
            requestedSeason = 99,
            storedTotalSeasons = 2,
            storedSeasonCountsJson = encoded,
            storedTotalEpisodes = 12,
            storedAiringStatus = "finished"
        )
        assertEquals(2, boundsClamped.selectedSeason)
        assertEquals(6, boundsClamped.selectedSeasonEpisodes)
    }

    @Test
    fun legacySimpleSeasonMap_decodesCleanly() {
        val map = SeasonMetadataCodec.decode("""{"1":6,"2":8}""")
        assertEquals(2, map.size)
        assertEquals(6, map[1]?.episodeCount)
        assertEquals(8, map[2]?.episodeCount)
    }

    @Test
    fun multiSeasonWithoutPerSeasonCounts_neverLeaksTotalIntoSeasonOne() {
        val bounds = SeasonMetadataCodec.resolveBounds(
            requestedSeason = 1,
            storedTotalSeasons = 2,
            storedSeasonCountsJson = "{}",
            storedTotalEpisodes = 12,
            storedAiringStatus = "finished"
        )
        assertEquals(2, bounds.seasonCount)
        assertNull(bounds.selectedSeasonEpisodes)
        assertEquals(12, bounds.wholeSeriesTotalEpisodes)
    }

    @Test
    fun upcomingSeason_detectedProperly() {
        val seasons = listOf(
            UnifiedSeasonInfo(seasonNumber = 1, title = "Season 1", episodeCount = 10, airingStatus = "finished"),
            UnifiedSeasonInfo(seasonNumber = 2, title = "Season 2", episodeCount = null, airingStatus = "upcoming", isUpcoming = true)
        )
        val encoded = SeasonMetadataCodec.encode(seasons)
        val boundsS2 = SeasonMetadataCodec.resolveBounds(
            requestedSeason = 2,
            storedTotalSeasons = 2,
            storedSeasonCountsJson = encoded,
            storedTotalEpisodes = 10,
            storedAiringStatus = "finished"
        )
        assertTrue(boundsS2.selectedSeasonIsUpcoming)
        assertNull(boundsS2.selectedSeasonEpisodes)
    }

    @Test
    fun statusAutoRevert_completedDropsToWatchingOrWatchlist() {
        assertEquals(
            "watching",
            SeasonMetadataCodec.statusAfterManualProgressChange(
                currentStatus = "completed",
                previousProgress = 6,
                newProgress = 5,
                seasonOrEntryTotal = 6,
                isMovie = false,
                isUnreleased = false
            )
        )
        assertEquals(
            "watchlist",
            SeasonMetadataCodec.statusAfterManualProgressChange(
                currentStatus = "completed",
                previousProgress = 6,
                newProgress = 0,
                seasonOrEntryTotal = 6,
                isMovie = false,
                isUnreleased = false
            )
        )
        assertEquals(
            "completed",
            SeasonMetadataCodec.statusAfterManualProgressChange(
                currentStatus = "completed",
                previousProgress = 6,
                newProgress = 6,
                seasonOrEntryTotal = 6,
                isMovie = false,
                isUnreleased = false
            )
        )
    }

    @Test
    fun radarDiff_detectsNewSeasonAndDeduplicates() {
        val item = makeItem(status = "completed", totalSeasons = 2, totalEpisodes = 6)
        val prevRadar = RadarStateEntity(
            itemId = item.id,
            lastCheckedAt = 1000L,
            lastKnownEpisodeCount = 12,
            lastKnownSeasonCount = 2
        )
        val detailsWithS3 = UnifiedMediaDetails(
            summary = UnifiedMediaSummary(
                source = "tmdb",
                providerId = "84958",
                mediaType = "series",
                title = "Loki",
                totalEpisodes = 18,
                seasonCount = 3,
                airingStatus = "airing",
                isOngoing = true
            ),
            hook = "",
            fullSynopsis = "",
            totalSeasons = 3,
            seasons = listOf(
                UnifiedSeasonInfo(1, "Season 1", 6, airingStatus = "finished"),
                UnifiedSeasonInfo(2, "Season 2", 6, airingStatus = "finished"),
                UnifiedSeasonInfo(3, "Season 3", 6, airingStatus = "upcoming", isUpcoming = true)
            )
        )

        val firstDiff = ReleaseRadarDiffEngine.computeDiff(item, prevRadar, detailsWithS3, lastNotifiedFingerprint = null)
        assertNotNull(firstDiff)
        assertEquals(RadarUpdateKind.NEW_SEASON, firstDiff?.kind)
        assertEquals(3, firstDiff?.newSeasonCount)

        val duplicateDiff = ReleaseRadarDiffEngine.computeDiff(item, prevRadar, detailsWithS3, lastNotifiedFingerprint = firstDiff?.fingerprint)
        assertNull(duplicateDiff)
    }

    @Test
    fun radarNotificationPrefs_supportsAllFiveVaultLists() {
        val defaultPrefs = mapOf(
            "watching" to true,
            "watchlist" to true,
            "onhold" to true,
            "completed" to true,
            "dropped" to false
        )
        assertTrue(ReleaseRadarDiffEngine.shouldNotify(true, defaultPrefs, "watching"))
        assertTrue(ReleaseRadarDiffEngine.shouldNotify(true, defaultPrefs, "watchlist"))
        assertTrue(ReleaseRadarDiffEngine.shouldNotify(true, defaultPrefs, "onhold"))
        assertTrue(ReleaseRadarDiffEngine.shouldNotify(true, defaultPrefs, "completed"))
        assertFalse(ReleaseRadarDiffEngine.shouldNotify(true, defaultPrefs, "dropped"))
        assertFalse(ReleaseRadarDiffEngine.shouldNotify(false, defaultPrefs, "watching"))

        val withDroppedOn = defaultPrefs + ("dropped" to true)
        assertTrue(ReleaseRadarDiffEngine.shouldNotify(true, withDroppedOn, "dropped"))
    }

    @Test
    fun radarPriority_putsMissingPostersAndWatchingFirst() {
        val now = 20L * 60L * 60_000L
        val dropped = makeItem(id = "d", status = "dropped", posterUrl = "https://ok", providerSyncedAt = 1L)
        val watching = makeItem(id = "w", status = "watching", posterUrl = "https://ok", providerSyncedAt = 1L)
        val missingPoster = makeItem(id = "m", status = "watchlist", posterUrl = null, providerSyncedAt = 1L)
        val fresh = makeItem(id = "f", status = "watching", posterUrl = "https://ok", providerSyncedAt = now - 60_000L)

        val ordered = ReleaseRadarDiffEngine.prioritizeItemsForSync(
            items = listOf(dropped, fresh, watching, missingPoster),
            radarByItemId = emptyMap(),
            nowMs = now
        )
        assertEquals(listOf("m", "w", "d"), ordered.map { it.id })
    }
}
