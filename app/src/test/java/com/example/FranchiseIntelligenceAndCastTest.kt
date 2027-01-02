package com.example

import com.example.data.local.BackupEngine
import com.example.data.local.VaultWorkView
import com.example.data.remote.UnifiedCastMember
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.CastChangeKind
import com.example.domain.CastSyncEngine
import com.example.domain.FranchiseCrossCheckGate
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryOrderBlueprint
import com.example.domain.StoryTimelineEngine
import com.example.domain.StoryTimelineNode
import com.example.domain.TimelineOrderMode
import com.example.domain.TimelineRecheckRecord
import com.example.domain.TimelineRecheckScheduler
import com.example.domain.EnrichedTimelineHub
import com.example.domain.EmblemKind
import com.example.domain.ResolvedStoryTimeline
import com.example.domain.CanonMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FranchiseIntelligenceAndCastTest {

    private fun sampleItem(
        id: String,
        source: String,
        providerId: String,
        mediaType: String,
        title: String,
        status: String = "watching",
        releaseDate: String = "2020-01-01",
        franchiseId: String? = null
    ) = VaultWorkView.create(
        id = id,
        source = source,
        providerId = providerId,
        mediaType = mediaType,
        title = title,
        titleNorm = title.lowercase(),
        status = status,
        releaseDate = releaseDate,
        franchiseId = franchiseId,
        createdAt = 1000L,
        updatedAt = 1000L,
        lastProgressAt = 1000L
    )

    @Test
    fun tensuraMultiPartEntriesMergeIntoSingleUnifiedHub() {
        val items = listOf(
            sampleItem("1", "anilist", "101280", "anime", "That Time I Got Reincarnated as a Slime", releaseDate = "2018-10-02"),
            sampleItem("2", "anilist", "140998", "movie", "That Time I Got Reincarnated as a Slime the Movie: Scarlet Bond", releaseDate = "2022-11-25"),
            sampleItem("3", "anilist", "161802", "anime", "Tensura: Visions of Coleus", releaseDate = "2023-11-01"),
            sampleItem("4", "anilist", "116741", "anime", "The Slime Diaries: That Time I Got Reincarnated as a Slime", releaseDate = "2021-04-06"),
            sampleItem("5", "anilist", "86399", "manga", "Tensei Shitara Slime Datta Ken", releaseDate = "2015-03-26")
        )
        val hubs = StoryTimelineEngine.groupVaultItemsForTimelines(
            allItems = items,
            catalog = StoryBlueprintCatalog(),
            orderMode = TimelineOrderMode.MY_ORDER,
            globalSkipFiller = true
        )
        assertEquals("All Tensura TV/Movie/OVA/Spin-off/Manga entries must unify into 1 hub", 1, hubs.size)
        assertEquals("tensura", hubs.first().franchiseKey)
        assertEquals(5, hubs.first().timeline.nodes.size)
        assertTrue(hubs.first().timeline.nodes.any { it.formatBadge == "Movie" })
        assertTrue(hubs.first().timeline.nodes.any { it.formatBadge == "Manga" })
    }

    @Test
    fun tmdbUpcomingStatusesNeverMisclassifyAsFinished() {
        val today = "2026-06-01"
        val (inProdStatus, inProdLabel) = FranchiseCrossCheckGate.normalizeTmdbStatus("In Production", "2027-05-07", today)
        assertEquals("upcoming", inProdStatus)
        assertEquals("IN PRODUCTION", inProdLabel)

        val (postStatus, postLabel) = FranchiseCrossCheckGate.normalizeTmdbStatus("Post Production", "2026-12-18", today)
        assertEquals("upcoming", postStatus)
        assertEquals("POST PRODUCTION", postLabel)

        val (plannedFuture, plannedFutureLabel) = FranchiseCrossCheckGate.normalizeTmdbStatus("Planned", "2027-12-17", today)
        assertEquals("upcoming", plannedFuture)
        assertEquals("SCHEDULED", plannedFutureLabel)

        val (plannedNoDate, plannedNoDateLabel) = FranchiseCrossCheckGate.normalizeTmdbStatus("Planned", "", today)
        assertEquals("upcoming", plannedNoDate)
        assertEquals("ANNOUNCED", plannedNoDateLabel)

        val (rumoredStatus, rumoredLabel) = FranchiseCrossCheckGate.normalizeTmdbStatus("Rumored", "", today)
        assertEquals("upcoming", rumoredStatus)
        assertEquals("ANNOUNCED", rumoredLabel)

        val (releasedPast, releasedLabel) = FranchiseCrossCheckGate.normalizeTmdbStatus("Released", "2019-04-26", today)
        assertEquals("finished", releasedPast)
        assertNull(releasedLabel)
    }

    @Test
    fun castSyncEngineDetectsAddUpdateRemoveAndProtectsCacheOnEmptyOrPartial() {
        val cached = listOf(
            UnifiedCastMember(name = "Rimuru Tempest", role = "Main", imageUrl = "https://img/r1.jpg", id = "al_c:1", secondaryLabel = "Miho Okasaki", roleCategory = "MAIN", order = 0),
            UnifiedCastMember(name = "Benimaru", role = "Supporting", imageUrl = null, id = "al_c:2", secondaryLabel = "", roleCategory = "SUPPORTING", order = 1),
            UnifiedCastMember(name = "Legacy Character", role = "Supporting", imageUrl = null, id = "al_c:3", secondaryLabel = "", roleCategory = "SUPPORTING", order = 2)
        )
        // Safety guard: empty response must NOT wipe cache
        val emptyDiff = CastSyncEngine.diffAndMerge(cached, emptyList(), isComplete = true)
        assertTrue(emptyDiff.skippedDueToIncompleteResponse)
        assertEquals(3, emptyDiff.mergedCast.size)
        assertFalse(emptyDiff.hasChanges)

        // Safety guard: incomplete response must NOT wipe cache
        val partialDiff = CastSyncEngine.diffAndMerge(cached, listOf(cached.first()), isComplete = false)
        assertTrue(partialDiff.skippedDueToIncompleteResponse)
        assertEquals(3, partialDiff.mergedCast.size)

        // Full fresh sync: add Veldora, update Benimaru portrait + VA, remove Legacy Character, dedupe Rimuru
        val fresh = listOf(
            cached.first(),
            cached.first(), // duplicate
            UnifiedCastMember(name = "Benimaru", role = "Supporting", imageUrl = "https://img/b2.jpg", id = "al_c:2", secondaryLabel = "Makoto Furukawa", roleCategory = "SUPPORTING", order = 1),
            UnifiedCastMember(name = "Veldora Tempest", role = "Supporting", imageUrl = "https://img/v1.jpg", id = "al_c:4", secondaryLabel = "Tomoaki Maeno", roleCategory = "SUPPORTING", order = 2)
        )
        val diff = CastSyncEngine.diffAndMerge(cached, fresh, isComplete = true)
        assertFalse(diff.skippedDueToIncompleteResponse)
        assertEquals(3, diff.mergedCast.size)
        assertEquals(1, diff.added.size)
        assertEquals("Veldora Tempest", diff.added.first().name)
        assertEquals(CastChangeKind.ADDED, diff.changeKindByKey["id:al_c:4"])
        assertEquals(1, diff.updated.size)
        assertEquals("Benimaru", diff.updated.first().name)
        assertEquals(CastChangeKind.UPDATED, diff.changeKindByKey["id:al_c:2"])
        assertEquals(1, diff.removed.size)
        assertEquals("Legacy Character", diff.removed.first().name)

        // JSON cache round-trip
        val encoded = CastSyncEngine.encodeToJson(diff.mergedCast)
        val decoded = CastSyncEngine.decodeFromJson(encoded)
        assertEquals(3, decoded.size)
        assertEquals("Makoto Furukawa", decoded.first { it.id == "al_c:2" }.secondaryLabel)
    }

    @Test
    fun franchiseCrossCheckGateBlocksFoxPre2008FanNoiseAndAniListMusic() {
        val mcuBp = StoryOrderBlueprint(key = "mcu", name = "MCU", providerScope = "tmdb")

        val validMcu = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "1003596",
            mediaType = "movie",
            title = "Avengers: Doomsday",
            releaseDate = "2026-12-18",
            productionCompanyIds = setOf(FranchiseCrossCheckGate.TMDB_COMPANY_MARVEL_STUDIOS)
        )
        assertTrue(FranchiseCrossCheckGate.isVerifiedForFranchise(validMcu, "mcu", mcuBp))

        val legacyFox = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "36657",
            mediaType = "movie",
            title = "X-Men",
            releaseDate = "2000-07-13",
            productionCompanyIds = setOf(25, 7505)
        )
        assertFalse(FranchiseCrossCheckGate.isVerifiedForFranchise(legacyFox, "mcu", mcuBp))

        val fanMade = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "999999",
            mediaType = "movie",
            title = "Avengers: Phase 7 Fan Made Trailer",
            releaseDate = "2028-05-05",
            productionCompanyIds = setOf(FranchiseCrossCheckGate.TMDB_COMPANY_MARVEL_STUDIOS)
        )
        assertFalse(FranchiseCrossCheckGate.isVerifiedForFranchise(fanMade, "mcu", mcuBp))

        val missingCompanies = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "888888",
            mediaType = "movie",
            title = "Mystery Unverified Project",
            releaseDate = "2028-05-05",
            productionCompanyIds = emptySet()
        )
        assertFalse(FranchiseCrossCheckGate.isVerifiedForFranchise(missingCompanies, "mcu", mcuBp))

        val musicVideo = UnifiedMediaSummary(
            source = "anilist",
            providerId = "55555",
            mediaType = "anime",
            title = "Opening PV",
            providerFormat = "MUSIC"
        )
        assertFalse(FranchiseCrossCheckGate.isVerifiedForFranchise(musicVideo, "tensura", relationType = "OTHER"))
    }

    @Test
    fun timelineRecheckSchedulerLimitsBatchToTwoStalestAndDeduplicatesAlerts() {
        fun hub(key: String, completed: Boolean, nodes: List<StoryTimelineNode>) = EnrichedTimelineHub(
            franchiseKey = key,
            franchiseName = key.uppercase(),
            emblem = EmblemKind.STAR_FIVE,
            accentHex = "#6CE5FF",
            monogram = key.take(2).uppercase(),
            timeline = ResolvedStoryTimeline(
                universeKey = key,
                universeName = key.uppercase(),
                orderMode = TimelineOrderMode.MY_ORDER,
                canonMode = CanonMode.CANON_ONLY,
                isCuratedBlueprint = true,
                hasFillerOption = false,
                nodes = nodes
            ),
            vaultItems = emptyList(),
            isCompletedTimeline = completed
        )

        val now = 10_000_000_000L
        val hubs = listOf(
            hub("a", false, emptyList()),
            hub("b", false, emptyList()),
            hub("c", false, emptyList()),
            hub("d", true, emptyList())
        )
        val records = mapOf(
            "a" to TimelineRecheckRecord("a", lastCheckedAtMs = now - 300_000_000L, lastKnownStatus = "watching", nextDueAtMs = now - 10_000L),
            "b" to TimelineRecheckRecord("b", lastCheckedAtMs = now - 500_000_000L, lastKnownStatus = "watching", nextDueAtMs = now - 20_000L),
            "c" to TimelineRecheckRecord("c", lastCheckedAtMs = now - 400_000_000L, lastKnownStatus = "watching", nextDueAtMs = now - 15_000L),
            "d" to TimelineRecheckRecord("d", lastCheckedAtMs = now - 100_000L, lastKnownStatus = "completed", nextDueAtMs = now + 500_000_000L)
        )
        val batch = TimelineRecheckScheduler.pickStaggeredBatch(hubs, records, nowMs = now, maxBatch = 2)
        assertEquals(2, batch.size)
        assertEquals(listOf("b", "c"), batch.map { it.franchiseKey })

        // Alert dedupe + Remind Me priority
        val upcomingNode = StoryTimelineNode(
            nodeId = "u1",
            source = "tmdb",
            providerId = "1003596",
            mediaType = "movie",
            title = "Avengers: Doomsday",
            formatBadge = "Movie",
            releaseDate = "2026-12-18",
            isUpcoming = true,
            releaseStatusLabel = "SCHEDULED"
        )
        val h1 = hub("mcu", false, listOf(upcomingNode))
        val (rec1, firstAlert) = TimelineRecheckScheduler.evaluateTimelineChangeAlert(h1, previous = null, nowMs = now)
        assertNull("First baseline scan must not spam an alert", firstAlert)

        val updatedNode = upcomingNode.copy(releaseDate = "2026-12-20")
        val h2 = hub("mcu", false, listOf(updatedNode))
        val (rec2, remindAlert) = TimelineRecheckScheduler.evaluateTimelineChangeAlert(
            h2,
            previous = rec1,
            nowMs = now + 1000L,
            remindedKeys = setOf("tmdb:1003596")
        )
        assertNotNull(remindAlert)
        assertTrue(remindAlert!!.notificationTitle.contains("Reminder"))

        val (_, duplicateAlert) = TimelineRecheckScheduler.evaluateTimelineChangeAlert(
            h2,
            previous = rec2,
            nowMs = now + 2000L,
            remindedKeys = setOf("tmdb:1003596")
        )
        assertNull("Duplicate unchanged fingerprint must never notify twice", duplicateAlert)
    }

    @Test
    fun remindMeKeyIsExportedInBackupV2AndDiscoveredCacheIsNot() {
        assertTrue(BackupEngine.isExportableSettingKey("remind_me_keys"))
        assertFalse(BackupEngine.isExportableSettingKey("timeline_recheck:mcu"))
        assertFalse(BackupEngine.isExportableSettingKey("cache_details:tmdb:123"))
    }
}
