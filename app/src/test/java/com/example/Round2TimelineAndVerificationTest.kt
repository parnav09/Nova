package com.example

import com.example.data.local.SeasonUnitEntity
import com.example.data.local.SeasonUnitType
import com.example.data.local.VaultWorkView
import com.example.data.remote.LightweightAiringSchedule
import com.example.data.remote.UnifiedSeasonInfo
import com.example.domain.EnrichedTimelineHub
import com.example.domain.ResolvedStoryTimeline
import com.example.domain.SeasonUnitMerger
import com.example.domain.StoryCanonClass
import com.example.domain.StoryTimelineNode
import com.example.domain.TimelineContentCategory
import com.example.domain.TimelineContentClassifier
import com.example.domain.TimelineContentFilter
import com.example.domain.TimelineEnrichmentItem
import com.example.domain.TimelineEnrichmentQueue
import com.example.domain.TimelineMediaProfile
import com.example.domain.TimelineOrderMode
import com.example.domain.TimelineRecheckRecord
import com.example.domain.TimelineRecheckScheduler
import com.example.domain.VaultVerificationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Focused Round 2 unit tests covering:
 * 1. SeasonUnitMerger providerId-first matching, atomic updates, TMDB S0/Part guards, non-destructive self-heal.
 * 2. TimelineRecheckScheduler main-lineup-only alerts, trashedKeys guard, and persisted notified-ID dedup.
 * 3. VaultVerificationEngine support for movies (release dates) and manga/manhwa (chapters/status).
 * 4. TimelineContentClassifier 6-media toggle matrix, dynamic discovery, and empty-category toast copy.
 * 5. TimelineEnrichmentQueue deduplication, persistence round-trip, and disk-backed cooldown expiry.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class Round2TimelineAndVerificationTest {

    @Test
    fun seasonUnitMerger_matchesByProviderIdFirst_andPreventsCrossSeasonBlend() {
        val nowMs = 1_767_225_600_000L // 2026-01-01
        val existing = listOf(
            SeasonUnitEntity(
                unitId = "w1_120120_s1_p0",
                parentWorkId = "w1",
                providerId = "120120", // Tokyo Revengers S1
                unitType = SeasonUnitType.SEASON,
                seasonNumber = 2, // corrupted stale seasonNumber
                partNumber = 0,
                title = "Wrong S2 Title",
                watchedCount = 24,
                totalEpisodes = 13, // corrupted S2 ep count
                airedCount = 13,
                releaseDate = "2023-01-08",
                unitStatus = "completed",
                isActive = true,
                sortOrder = 0
            ),
            SeasonUnitEntity(
                unitId = "w1_142853_s2_p0",
                parentWorkId = "w1",
                providerId = "142853", // Tokyo Revengers S2
                unitType = SeasonUnitType.SEASON,
                seasonNumber = 1, // corrupted stale seasonNumber
                partNumber = 0,
                title = "Wrong S1 Title",
                watchedCount = 5,
                totalEpisodes = 24,
                airedCount = 24,
                releaseDate = "2021-04-11",
                unitStatus = "watching",
                isActive = false,
                sortOrder = 1
            )
        )
        val remote = listOf(
            UnifiedSeasonInfo(
                seasonNumber = 1,
                title = "Tokyo Revengers",
                episodeCount = 24,
                providerId = "120120",
                source = "anilist",
                airingStatus = "finished",
                airDate = "2021-04-11",
                verifiedAiredCount = 24
            ),
            UnifiedSeasonInfo(
                seasonNumber = 2,
                title = "Tokyo Revengers: Christmas Showdown",
                episodeCount = 13,
                providerId = "142853",
                source = "anilist",
                airingStatus = "finished",
                airDate = "2023-01-08",
                verifiedAiredCount = 13
            ),
            // TMDB season 0 Special must never collide with main seasons
            UnifiedSeasonInfo(
                seasonNumber = 0,
                title = "Specials",
                episodeCount = 6,
                providerId = "99999",
                source = "tmdb",
                airingStatus = "finished",
                airDate = "2021-05-01"
            )
        )

        val merged = SeasonUnitMerger.merge(
            parentWorkId = "w1",
            existingUnits = existing,
            primaryProviderId = "120120",
            remoteSeasons = remote,
            mediaType = "anime",
            subtype = "anime",
            defaultRuntimeMin = 24,
            nowMs = nowMs
        )

        assertEquals(2, merged.size)
        val s1 = merged.first { it.providerId == "120120" }
        val s2 = merged.first { it.providerId == "142853" }
        assertEquals(1, s1.seasonNumber)
        assertEquals("Tokyo Revengers", s1.title)
        assertEquals(24, s1.totalEpisodes)
        assertEquals("2021-04-11", s1.releaseDate)
        // Legitimate finished user progress is preserved non-destructively
        assertEquals(24, s1.watchedCount)
        assertEquals("completed", s1.unitStatus)

        assertEquals(2, s2.seasonNumber)
        assertEquals("Tokyo Revengers: Christmas Showdown", s2.title)
        assertEquals(13, s2.totalEpisodes)
        assertEquals("2023-01-08", s2.releaseDate)
        assertEquals(5, s2.watchedCount)
        assertEquals("watching", s2.unitStatus)
    }

    @Test
    fun timelineRecheckScheduler_ignoresExtrasAndTrashedAndDedups() {
        val nowMs = 1_767_225_600_000L
        val mainNode = StoryTimelineNode(
            nodeId = "n1",
            source = "anilist",
            providerId = "100",
            mediaType = "anime",
            title = "Main Season 1",
            formatBadge = "TV",
            phase = null,
            releaseDate = "2021-04-11",
            posterUrl = null,
            accentHex = null,
            totalEpisodes = 12,
            runtimeMin = 24,
            canonClass = StoryCanonClass.CANON,
            isBreakpoint = false,
            isUpcoming = false,
            isInVault = true,
            localItemId = "i1",
            localStatus = "completed",
            currentProgress = 12,
            segmentCompleted = true,
            contentCategory = TimelineContentCategory.SERIES
        )
        val ovaNode = mainNode.copy(
            nodeId = "n2",
            providerId = "101",
            title = "Extra OVA",
            formatBadge = "OVA",
            contentCategory = TimelineContentCategory.OVA,
            extraBadgeLabel = "OVA"
        )
        val trashedMainNode = mainNode.copy(
            nodeId = "n3",
            providerId = "102",
            title = "Trashed Movie",
            formatBadge = "MOVIE",
            mediaType = "movie",
            contentCategory = TimelineContentCategory.MOVIES
        )
        val newMainUpcoming = mainNode.copy(
            nodeId = "n4",
            providerId = "103",
            title = "Main Season 2",
            releaseDate = "2027-01-10",
            isUpcoming = true,
            segmentCompleted = false,
            contentCategory = TimelineContentCategory.SERIES
        )

        assertTrue(TimelineRecheckScheduler.isMainLineupNode(mainNode))
        assertFalse(TimelineRecheckScheduler.isMainLineupNode(ovaNode))

        val baseSig = TimelineRecheckScheduler.computeNodeSignature(listOf(mainNode))
        // Adding an OVA or trashed movie MUST NOT alter the signature
        val sigWithExtraAndTrashed = TimelineRecheckScheduler.computeNodeSignature(
            nodes = listOf(mainNode, ovaNode, trashedMainNode),
            trashedKeys = setOf("anilist:102")
        )
        assertEquals(baseSig, sigWithExtraAndTrashed)

        val hubWithNewMain = EnrichedTimelineHub(
            franchiseKey = "test_show",
            franchiseName = "Test Show",
            emblem = com.example.domain.EmblemKind.WINGS,
            accentHex = "#4AE8E8",
            monogram = "TS",
            timeline = ResolvedStoryTimeline(
                universeKey = "test_show",
                universeName = "Test Show",
                orderMode = TimelineOrderMode.MY_ORDER,
                canonMode = com.example.domain.CanonMode.CANON_ONLY,
                isCuratedBlueprint = false,
                hasFillerOption = false,
                nodes = listOf(mainNode, newMainUpcoming),
                hiddenFillerNodeCount = 0,
                completedNodeCount = 1,
                upNextNodeIndex = null,
                nextBreakpointCallout = null,
                progressFraction = 1f,
                sourceLabel = "Release Date"
            ),
            vaultItems = emptyList(),
            nextAiringAt = null,
            hasDropToday = false,
            watchingCount = 0,
            completedCount = 1,
            plannedCount = 0,
            droppedCount = 0
        )
        val prev = TimelineRecheckRecord(
            franchiseKey = "test_show",
            lastCheckedAtMs = nowMs - 10_000L,
            lastKnownStatus = "completed",
            lastNodeSignature = baseSig,
            lastNotifiedFingerprint = ""
        )

        val (updated, alert) = TimelineRecheckScheduler.evaluateTimelineChangeAlert(
            hub = hubWithNewMain,
            previous = prev,
            nowMs = nowMs
        )
        assertNotNull(alert)

        // Calling again with the persisted notified-ID dedup set suppresses duplicate spam
        val encoded = TimelineRecheckScheduler.encodeNotifiedIds(setOf(updated.lastNotifiedFingerprint))
        val parsed = TimelineRecheckScheduler.parseNotifiedIds(encoded)
        val (_, repeatAlert) = TimelineRecheckScheduler.evaluateTimelineChangeAlert(
            hub = hubWithNewMain,
            previous = prev,
            nowMs = nowMs,
            notifiedIds = parsed
        )
        assertNull(repeatAlert)
    }

    @Test
    fun vaultVerificationEngine_supportsMoviesAndMangaManhwa() {
        val nowMs = 1_767_225_600_000L
        val upcomingMovie = VaultWorkView.create(
            id = "m1",
            source = "tmdb",
            providerId = "555",
            mediaType = "movie",
            title = "Future Film",
            titleNorm = "future film",
            status = "watchlist",
            isOngoing = false,
            airingStatus = "upcoming",
            releaseDate = "2027-05-01",
            createdAt = nowMs,
            updatedAt = nowMs,
            lastProgressAt = nowMs
        )
        assertTrue(VaultVerificationEngine.isSupportedProviderItem(upcomingMovie))
        assertEquals(
            VaultVerificationEngine.VerificationTier.ONGOING_DAILY,
            VaultVerificationEngine.classifyTier(upcomingMovie, nowMs)
        )
        val movieEval = VaultVerificationEngine.evaluateFix(
            item = upcomingMovie,
            sched = LightweightAiringSchedule(
                nextAiringAtUtcMs = null,
                nextAiringEp = null,
                airedCount = 0,
                airingStatus = "upcoming",
                isOngoing = false,
                totalEpisodes = 1,
                releaseDate = "2027-06-15"
            ),
            nowMs = nowMs,
            autoApplied = false
        )
        assertNotNull(movieEval.proposal)
        assertTrue(movieEval.proposal!!.diffs.any { it.field == "Release" && it.after == "2027-06-15" })

        val manhwa = VaultWorkView.create(
            id = "r1",
            source = "anilist",
            providerId = "105398",
            mediaType = "manhwa",
            title = "Solo Leveling",
            titleNorm = "solo leveling",
            status = "watching",
            isOngoing = true,
            airingStatus = "airing",
            totalEpisodes = 150,
            airedCount = 150,
            createdAt = nowMs,
            updatedAt = nowMs,
            lastProgressAt = nowMs
        )
        assertTrue(VaultVerificationEngine.isSupportedProviderItem(manhwa))
        val manhwaEval = VaultVerificationEngine.evaluateFix(
            item = manhwa,
            sched = LightweightAiringSchedule(
                nextAiringAtUtcMs = null,
                nextAiringEp = null,
                airedCount = 179,
                airingStatus = "finished",
                isOngoing = false,
                totalEpisodes = 179,
                releaseDate = "2018-03-04"
            ),
            nowMs = nowMs,
            autoApplied = false
        )
        assertNotNull(manhwaEval.proposal)
        assertTrue(manhwaEval.proposal!!.diffs.any { it.field == "Chapters" && it.after == "179" })
    }

    @Test
    fun timelineContentClassifier_coversAllSixMediaProfilesAndDynamicDiscovery() {
        val (animeCore, animeOpt) = TimelineContentClassifier.menuOptionsFor(
            TimelineMediaProfile.ANIME,
            discoveredCategories = setOf(TimelineContentCategory.MUSIC, TimelineContentCategory.SHORTS)
        )
        assertEquals(listOf(TimelineContentCategory.SERIES, TimelineContentCategory.MOVIES), animeCore)
        assertTrue(TimelineContentCategory.FILLERS in animeOpt)
        assertTrue(TimelineContentCategory.OVA in animeOpt)
        assertTrue(TimelineContentCategory.ONA in animeOpt)
        assertTrue(TimelineContentCategory.MUSIC in animeOpt)
        assertTrue(TimelineContentCategory.SHORTS in animeOpt)

        val (tvCore, tvOpt) = TimelineContentClassifier.menuOptionsFor(TimelineMediaProfile.LIVE_ACTION_SERIES)
        assertEquals(listOf(TimelineContentCategory.SERIES), tvCore)
        assertTrue(TimelineContentCategory.BEHIND_THE_SCENES in tvOpt)
        assertTrue(TimelineContentCategory.INTERVIEWS in tvOpt)
        assertFalse(TimelineContentCategory.OVA in tvOpt)

        val (kdCore, kdOpt) = TimelineContentClassifier.menuOptionsFor(TimelineMediaProfile.K_DRAMA)
        assertEquals(listOf(TimelineContentCategory.SERIES, TimelineContentCategory.MOVIES), kdCore)
        assertTrue(TimelineContentCategory.VARIETY in kdOpt)

        val (mvCore, mvOpt) = TimelineContentClassifier.menuOptionsFor(TimelineMediaProfile.MOVIE_FRANCHISE, hasSeriesEntries = false)
        assertEquals(listOf(TimelineContentCategory.MOVIES), mvCore)
        assertTrue(TimelineContentCategory.DOCUMENTARIES in mvOpt)
        assertTrue(TimelineContentCategory.RECAPS in mvOpt)

        val (mgCore, mgOpt) = TimelineContentClassifier.menuOptionsFor(TimelineMediaProfile.MANGA)
        assertEquals(listOf(TimelineContentCategory.MAIN_STORY), mgCore)
        assertTrue(TimelineContentCategory.LIGHT_NOVELS in mgOpt)
        assertTrue(TimelineContentCategory.FANBOOKS in mgOpt)
        assertTrue(TimelineContentCategory.BONUS_EXTRAS in mgOpt)

        val (mhCore, mhOpt) = TimelineContentClassifier.menuOptionsFor(TimelineMediaProfile.MANHWA)
        assertEquals(listOf(TimelineContentCategory.MAIN_STORY), mhCore)
        assertTrue(TimelineContentCategory.PROMOS in mhOpt)
        assertTrue(TimelineContentCategory.BONUS_EXTRAS in mhOpt)

        assertEquals(
            TimelineMediaProfile.MANHWA,
            TimelineContentClassifier.resolveProfile(listOf("manhwa"))
        )
        assertEquals(
            "No OVAs available for Tokyo Revengers",
            TimelineContentClassifier.emptyCategoryToast("Tokyo Revengers", TimelineContentCategory.OVA)
        )
        assertEquals(
            "No mapped fillers found for Jujutsu Kaisen",
            TimelineContentClassifier.emptyCategoryToast("Jujutsu Kaisen", TimelineContentCategory.FILLERS)
        )
    }

    @Test
    fun timelineEnrichmentQueue_deduplicatesAndRoundTripsWithCooldowns() {
        val t0 = 1_000_000L
        val q1 = TimelineEnrichmentQueue.enqueueDeduplicated(
            existing = listOf(TimelineEnrichmentItem("aot", "anilist", "16498", "anime", "Attack on Titan", t0)),
            incoming = listOf(
                TimelineEnrichmentItem("AOT", "anilist", "20958", "anime", "Attack on Titan S2", t0 + 1),
                TimelineEnrichmentItem("jjk", "anilist", "113415", "anime", "Jujutsu Kaisen", t0 + 2)
            )
        )
        assertEquals(2, q1.size)
        assertEquals(q1, TimelineEnrichmentQueue.decodeQueue(TimelineEnrichmentQueue.encodeQueue(q1)))

        val cd = TimelineEnrichmentQueue.recordFailure(emptyMap(), "item_1", t0, cooldownMs = 5_000L)
        assertTrue(TimelineEnrichmentQueue.isInCooldown(cd, "item_1", t0 + 4_999L))
        assertFalse(TimelineEnrichmentQueue.isInCooldown(cd, "item_1", t0 + 5_001L))
        assertEquals(cd, TimelineEnrichmentQueue.decodeCooldowns(TimelineEnrichmentQueue.encodeCooldowns(cd)))
    }
}
