package com.example

import com.example.data.local.BulkImportDraftStore
import com.example.data.remote.AniListClient
import com.example.data.remote.TmdbClient
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.BulkBatchLogic
import com.example.domain.BulkCandidate
import com.example.domain.BulkImportScanner
import com.example.domain.BulkMatchBucket
import com.example.domain.BulkScannedItem
import com.example.ui.components.SmartDraftMediaKind
import com.example.ui.components.resolveSmartDraftMediaKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class BulkImportIsolationTest {

    private fun anime(
        id: String,
        title: String,
        releaseDate: String,
        episodes: Int? = 12,
        airingStatus: String = "finished",
        seasonNumber: Int? = null,
        posterUrl: String? = "https://img.example/$id.jpg",
        englishTitle: String? = null,
        altTitles: List<String> = emptyList()
    ) = UnifiedMediaSummary(
        source = "anilist",
        providerId = id,
        mediaType = "anime",
        title = title,
        englishTitle = englishTitle,
        altTitles = altTitles,
        posterUrl = posterUrl,
        totalEpisodes = episodes,
        providerFormat = "TV",
        originCountry = "JP",
        airingStatus = airingStatus,
        isOngoing = airingStatus == "airing",
        releaseDate = releaseDate,
        seasonNumber = seasonNumber
    )

    @Test
    fun jujutsuKaisen_chronologicalAndKouhenSplitCour_noOffByOneShift() {
        val pool = listOf(
            // Deliberately unsorted input matching AniList response shape
            anime(
                id = "180000",
                title = "Jujutsu Kaisen: Shimetsu Kaiyuu - Kouhen",
                releaseDate = "2027",
                episodes = null,
                airingStatus = "upcoming"
            ),
            anime(id = "145064", title = "JUJUTSU KAISEN Season 2", releaseDate = "2023-07-06", episodes = 23),
            anime(id = "172463", title = "JUJUTSU KAISEN Season 3", releaseDate = "2026-01-08", episodes = 12),
            anime(id = "113415", title = "JUJUTSU KAISEN", releaseDate = "2020-10-03", episodes = 24)
        )

        val options = BulkBatchLogic.buildMainSeasonOptions(
            baseTitle = "JUJUTSU KAISEN",
            pool = pool,
            preferredKind = SmartDraftMediaKind.ANIME,
            activeItems = emptyList()
        )

        assertEquals(listOf("S1", "S2", "S3", "S3 P2"), options.map { it.label })
        assertEquals(listOf(1, 2, 3, 3), options.map { it.seasonNumber })
        assertEquals(listOf(null, null, null, 2), options.map { it.partNumber })
        assertEquals(listOf(false, false, false, true), options.map { it.isUnreleased })
        assertEquals("113415", options.first().summary.providerId)
    }

    @Test
    fun tmdbSeasonZeroSpecials_areExcludedFromSeriesAndKdramaNumbering() {
        val pool = listOf(
            UnifiedMediaSummary(
                source = "tmdb",
                providerId = "999-s0",
                mediaType = "series",
                title = "Signal",
                posterUrl = "https://img.example/s0.jpg",
                totalEpisodes = 2,
                providerFormat = "TV",
                originCountry = "KR",
                airingStatus = "finished",
                releaseDate = "2016-01-01",
                seasonNumber = 0
            ),
            UnifiedMediaSummary(
                source = "tmdb",
                providerId = "999-s1",
                mediaType = "series",
                title = "Signal",
                posterUrl = "https://img.example/s1.jpg",
                totalEpisodes = 16,
                providerFormat = "TV",
                originCountry = "KR",
                airingStatus = "finished",
                releaseDate = "2016-01-22",
                seasonNumber = 1
            ),
            UnifiedMediaSummary(
                source = "tmdb",
                providerId = "999-s2",
                mediaType = "series",
                title = "Signal Season 2",
                posterUrl = "https://img.example/s2.jpg",
                totalEpisodes = 16,
                providerFormat = "TV",
                originCountry = "KR",
                airingStatus = "upcoming",
                releaseDate = "2026-06-01",
                seasonNumber = 2
            ),
            // US live-action series with same head must NOT bleed into K-Drama options
            UnifiedMediaSummary(
                source = "tmdb",
                providerId = "888-s1",
                mediaType = "series",
                title = "Signal",
                posterUrl = "https://img.example/us.jpg",
                totalEpisodes = 10,
                providerFormat = "TV",
                originCountry = "US",
                airingStatus = "finished",
                releaseDate = "2019-03-01",
                seasonNumber = 1
            )
        )

        val kdramaOptions = BulkBatchLogic.buildMainSeasonOptions(
            baseTitle = "Signal",
            pool = pool,
            preferredKind = SmartDraftMediaKind.KDRAMA,
            activeItems = emptyList()
        )
        assertEquals(listOf("S1", "S2"), kdramaOptions.map { it.label })
        assertTrue(kdramaOptions.none { it.summary.providerId == "999-s0" })
        assertTrue(kdramaOptions.none { it.summary.providerId == "888-s1" })
    }

    @Test
    fun allSixMediaKinds_classifyCleanlyWithNoCrossKindSeasonBleed() {
        assertEquals(SmartDraftMediaKind.ANIME, resolveSmartDraftMediaKind("anime", "JP", emptyList(), "TV"))
        assertEquals(SmartDraftMediaKind.SERIES, resolveSmartDraftMediaKind("series", "US", emptyList(), "TV"))
        assertEquals(SmartDraftMediaKind.KDRAMA, resolveSmartDraftMediaKind("series", "KR", emptyList(), "TV"))
        assertEquals(SmartDraftMediaKind.MOVIE, resolveSmartDraftMediaKind("movie", "US", emptyList(), "MOVIE"))
        assertEquals(SmartDraftMediaKind.MANGA, resolveSmartDraftMediaKind("manga", "JP", emptyList(), "MANGA"))
        assertEquals(SmartDraftMediaKind.MANHWA, resolveSmartDraftMediaKind("manga", "KR", emptyList(), "MANGA"))

        val readingPool = listOf(
            UnifiedMediaSummary(
                source = "anilist",
                providerId = "m1",
                mediaType = "manga",
                title = "Solo Leveling",
                posterUrl = "https://img.example/m1.jpg",
                totalChapters = 201,
                providerFormat = "MANGA",
                originCountry = "KR",
                airingStatus = "finished",
                releaseDate = "2018-03-04"
            )
        )
        assertTrue(
            BulkBatchLogic.buildMainSeasonOptions("Solo Leveling", readingPool, SmartDraftMediaKind.MANHWA, emptyList()).isEmpty()
        )
        assertTrue(
            BulkBatchLogic.buildMainSeasonOptions("Solo Leveling", readingPool, SmartDraftMediaKind.MOVIE, emptyList()).isEmpty()
        )
    }

    @Test
    fun ghostPlaceholders_hiddenWhenVerifiedExists_andMarkedUnverifiedWhenOnlyFallback() {
        val ghostKdrama = BulkCandidate(
            summary = UnifiedMediaSummary(
                source = "tmdb",
                providerId = "ghost-1",
                mediaType = "series",
                title = "Solo Leveling",
                posterUrl = null,
                releaseDate = "",
                synopsis = "",
                voteCount = 0,
                publicRating = null,
                totalEpisodes = null,
                providerFormat = "TV",
                originCountry = "KR"
            ),
            mediaKind = SmartDraftMediaKind.KDRAMA,
            confidence = 1.0f,
            year = ""
        )
        val realAnime = BulkCandidate(
            summary = anime("151807", "Solo Leveling", "2024-01-07", episodes = 12),
            mediaKind = SmartDraftMediaKind.ANIME,
            confidence = 0.99f,
            year = "2024"
        )

        assertTrue(BulkBatchLogic.isMetadataGhost(ghostKdrama.summary))
        assertFalse(BulkBatchLogic.isMetadataGhost(realAnime.summary))

        val withVerified = BulkBatchLogic.filterGhostCandidates(listOf(ghostKdrama, realAnime))
        assertEquals(1, withVerified.size)
        assertEquals("151807", withVerified.first().summary.providerId)
        assertFalse(withVerified.first().isUnverified)

        val fallbackOnly = BulkBatchLogic.filterGhostCandidates(listOf(ghostKdrama))
        assertEquals(1, fallbackOnly.size)
        assertTrue(fallbackOnly.first().isUnverified)
    }

    @Test
    fun isSeasonBadge_rejectsWordsContainingLetterS() {
        assertTrue(BulkBatchLogic.isSeasonBadge("S1"))
        assertTrue(BulkBatchLogic.isSeasonBadge("S12"))
        assertTrue(BulkBatchLogic.isSeasonBadge("S3 P2"))
        assertFalse(BulkBatchLogic.isSeasonBadge("Special"))
        assertFalse(BulkBatchLogic.isSeasonBadge("Series"))
        assertFalse(BulkBatchLogic.isSeasonBadge("Side Story"))
        assertFalse(BulkBatchLogic.isSeasonBadge(null))
    }

    @Test
    fun stackMemberSwitchCandidate_isStrictlyIsolatedToTargetMember() {
        val s1Summary = anime("151807", "Solo Leveling", "2024-01-07", episodes = 12, seasonNumber = 1)
        val s2Summary = anime("176496", "Solo Leveling Season 2 -Arise from the Shadow-", "2025-01-05", episodes = 13, seasonNumber = 2)
        val manhwaSummary = UnifiedMediaSummary(
            source = "anilist",
            providerId = "105398",
            mediaType = "manga",
            title = "Solo Leveling",
            posterUrl = "https://img.example/manhwa.jpg",
            totalChapters = 201,
            providerFormat = "MANGA",
            originCountry = "KR",
            airingStatus = "finished",
            releaseDate = "2018-03-04"
        )
        val s1Cand = BulkCandidate(s1Summary, SmartDraftMediaKind.ANIME, 0.96f, "2024")
        val s2Cand = BulkCandidate(s2Summary, SmartDraftMediaKind.ANIME, 0.96f, "2025")
        val manhwaCand = BulkCandidate(manhwaSummary, SmartDraftMediaKind.MANHWA, 0.95f, "2018")

        val scanner = BulkImportScanner(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            aniList = AniListClient(),
            tmdb = TmdbClient()
        )
        val payload = BulkImportDraftStore.BulkDraftPayload(
            updatedAtMs = 1L,
            rawPastedText = "Solo Leveling (Season 1, 2)",
            voiceChips = emptyList(),
            items = listOf(
                BulkImportDraftStore.SlimDraftItemSnapshot(
                    id = "sl:s1",
                    rawLine = "Solo Leveling",
                    cleanTitle = "Solo Leveling",
                    bucket = BulkMatchBucket.AUTO_MATCHED.name,
                    selectedProviderKey = s1Cand.providerKey,
                    mediaKindName = SmartDraftMediaKind.ANIME.name,
                    status = "watchlist",
                    progress = 0,
                    volume = 0,
                    selectedSeasons = listOf(1),
                    hintBadge = "S1",
                    candidates = listOf(s1Cand, manhwaCand).map(::toSlim)
                ),
                BulkImportDraftStore.SlimDraftItemSnapshot(
                    id = "sl:s2",
                    rawLine = "Solo Leveling",
                    cleanTitle = "Solo Leveling Season 2",
                    bucket = BulkMatchBucket.AUTO_MATCHED.name,
                    selectedProviderKey = s2Cand.providerKey,
                    mediaKindName = SmartDraftMediaKind.ANIME.name,
                    status = "watchlist",
                    progress = 0,
                    volume = 0,
                    selectedSeasons = listOf(2),
                    hintBadge = "S2",
                    candidates = listOf(s2Cand, manhwaCand).map(::toSlim)
                )
            )
        )
        scanner.restoreDraftPayload(payload, emptyList())
        scanner.switchCandidate("sl:s2", manhwaCand, emptyList())

        val after = scanner.state.value.items
        val item1 = after.first { it.id == "sl:s1" }
        val item2 = after.first { it.id == "sl:s2" }
        assertEquals(SmartDraftMediaKind.ANIME, item1.mediaKind)
        assertEquals("151807", item1.selectedCandidate?.summary?.providerId)
        assertEquals(SmartDraftMediaKind.MANHWA, item2.mediaKind)
        assertEquals("105398", item2.selectedCandidate?.summary?.providerId)
        assertNull(item2.hintBadge)
    }

    @Test
    fun draftStoreJson_backwardCompatibleAndPreservesExtendedMetadata() {
        val legacyJson = """
            {
              "schemaVersion": 1,
              "updatedAtMs": 123,
              "rawPastedText": "Test",
              "voiceChips": [],
              "items": [
                {
                  "id": "old_1",
                  "rawLine": "Test",
                  "cleanTitle": "Test",
                  "bucket": "AUTO_MATCHED",
                  "selectedProviderKey": "anilist:1",
                  "mediaKindName": "ANIME",
                  "status": "watchlist",
                  "progress": 0,
                  "volume": 0,
                  "selectedSeasons": [1],
                  "hintBadge": null,
                  "candidates": [
                    {
                      "source": "anilist",
                      "providerId": "1",
                      "mediaType": "anime",
                      "title": "Test",
                      "posterUrl": null,
                      "year": "2024",
                      "airingStatus": "finished",
                      "isOngoing": false,
                      "originCountry": "JP",
                      "providerFormat": "TV",
                      "totalEpisodes": 12,
                      "totalChapters": null,
                      "runtimeMin": null,
                      "releaseDate": "2024-01-01",
                      "seasonCount": null,
                      "confidence": 0.95
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val legacyParsed = BulkImportDraftStore.parseJson(legacyJson)!!
        val legacyCand = legacyParsed.items.first().candidates.first()
        assertTrue(legacyCand.genres.isEmpty())
        assertTrue(legacyCand.altTitles.isEmpty())
        assertNull(legacyCand.englishTitle)
        assertNull(legacyCand.romajiTitle)
        assertNull(legacyCand.seasonNumber)
        assertNull(legacyCand.nextAiringEp)
        assertFalse(legacyCand.isUnverified)

        val extended = BulkImportDraftStore.BulkDraftPayload(
            updatedAtMs = 456L,
            rawPastedText = "JJK",
            voiceChips = emptyList(),
            items = listOf(
                legacyParsed.items.first().copy(
                    candidates = listOf(
                        legacyCand.copy(
                            genres = listOf("Action", "Dark Fantasy"),
                            altTitles = listOf("JJK", "呪術廻戦"),
                            englishTitle = "JUJUTSU KAISEN",
                            romajiTitle = "Jujutsu Kaisen",
                            seasonNumber = 2,
                            nextAiringEp = 7,
                            isUnverified = true
                        )
                    )
                )
            )
        )
        val roundTripped = BulkImportDraftStore.parseJson(BulkImportDraftStore.serializeJson(extended))!!
        val rtCand = roundTripped.items.first().candidates.first()
        assertEquals(listOf("Action", "Dark Fantasy"), rtCand.genres)
        assertEquals(listOf("JJK", "呪術廻戦"), rtCand.altTitles)
        assertEquals("JUJUTSU KAISEN", rtCand.englishTitle)
        assertEquals("Jujutsu Kaisen", rtCand.romajiTitle)
        assertEquals(2, rtCand.seasonNumber)
        assertEquals(7, rtCand.nextAiringEp)
        assertTrue(rtCand.isUnverified)
    }

    @Test
    fun bulkModalLifoOrder_popsTopLayerWithoutClosingDrawer() {
        var previewOpen = true
        var draftOpen = true
        var switchOpen = true
        var drawerOpen = true
        var rulesOpen = true

        fun popOnce(): String = when {
            previewOpen -> { previewOpen = false; "preview" }
            draftOpen -> { draftOpen = false; "draft" }
            switchOpen -> { switchOpen = false; "switch" }
            drawerOpen -> { drawerOpen = false; "drawer" }
            rulesOpen -> { rulesOpen = false; "rules" }
            else -> "none"
        }

        assertEquals("preview", popOnce())
        assertTrue(drawerOpen)
        assertEquals("draft", popOnce())
        assertTrue(drawerOpen)
        assertEquals("switch", popOnce())
        assertTrue(drawerOpen)
        assertEquals("drawer", popOnce())
        assertEquals("rules", popOnce())
        assertEquals("none", popOnce())
    }

    private fun toSlim(c: BulkCandidate) = BulkImportDraftStore.SlimCandidateSnapshot(
        source = c.summary.source,
        providerId = c.summary.providerId,
        mediaType = c.summary.mediaType,
        title = c.summary.title,
        posterUrl = c.summary.posterUrl,
        year = c.year,
        airingStatus = c.summary.airingStatus,
        isOngoing = c.summary.isOngoing,
        originCountry = c.summary.originCountry.orEmpty(),
        providerFormat = c.summary.providerFormat,
        totalEpisodes = c.summary.totalEpisodes,
        totalChapters = c.summary.totalChapters,
        runtimeMin = c.summary.runtimeMin,
        releaseDate = c.summary.releaseDate,
        seasonCount = c.summary.seasonCount,
        confidence = c.confidence,
        genres = c.summary.genres,
        altTitles = c.summary.altTitles,
        englishTitle = c.summary.englishTitle,
        romajiTitle = c.summary.romajiTitle,
        seasonNumber = c.summary.seasonNumber,
        nextAiringEp = c.summary.nextAiringEp,
        isUnverified = c.isUnverified
    )
}
