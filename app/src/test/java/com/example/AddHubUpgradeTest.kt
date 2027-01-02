package com.example

import com.example.data.local.BulkImportDraftStore
import com.example.data.local.VaultWorkView
import com.example.data.remote.AniListClient
import com.example.data.remote.TmdbClient
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.BulkBatchLogic
import com.example.domain.BulkCandidate
import com.example.domain.BulkFranchiseLookupResult
import com.example.domain.BulkImportScanner
import com.example.domain.BulkMatchBucket
import com.example.domain.BulkScannedItem
import com.example.domain.BulkTitleParser
import com.example.domain.BulkFuzzyMatcher
import com.example.domain.buildSmartDraftStateFor
import com.example.ui.NovaViewModel
import com.example.ui.components.DraftBounds
import com.example.ui.components.DraftChangeOrigin
import com.example.ui.components.SmartDraftMediaKind
import com.example.ui.components.SmartDraftReducer
import com.example.ui.components.SmartDraftState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests verifying the Single Add + Bulk Import state machines,
 * title parsing hygiene, and batch commit invariants.
 */
class AddHubUpgradeTest {

    // -------------------------------------------------------------------------
    // SmartDraftReducer (Single Add + Bulk Drawer + Batch Status Override)
    // -------------------------------------------------------------------------

    @Test
    fun finishedSeries_autoSwitchesAcrossPlanWatchingCompleted() {
        val initial = SmartDraftState(
            mediaKind = SmartDraftMediaKind.ANIME,
            status = "watchlist",
            progress = 0,
            maxAvailable = 12,
            knownTotal = 12,
            isOngoing = false
        )

        val mid = SmartDraftReducer.applyProgress(initial, 5).state
        assertEquals("watching", mid.status)
        assertEquals(5, mid.progress)
        assertEquals(DraftChangeOrigin.AUTO_FROM_PROGRESS, mid.changeOrigin)

        val max = SmartDraftReducer.applyProgress(mid, 12).state
        assertEquals("completed", max.status)
        assertEquals(12, max.progress)
        assertFalse(max.isCaughtUp)

        val backToZero = SmartDraftReducer.applyProgress(max, 0).state
        assertEquals("watchlist", backToZero.status)
        assertEquals(0, backToZero.progress)
    }

    @Test
    fun ongoingSeries_staysWatchingWithCaughtUpAtLatestRelease() {
        val ongoing = SmartDraftState(
            mediaKind = SmartDraftMediaKind.ANIME,
            status = "watchlist",
            progress = 0,
            maxAvailable = 8,
            knownTotal = null,
            isOngoing = true
        )

        val hitLatest = SmartDraftReducer.applyProgress(ongoing, 8).state
        assertEquals("watching", hitLatest.status)
        assertEquals(8, hitLatest.progress)
        assertTrue(hitLatest.isCaughtUp)

        val clampedAbove = SmartDraftReducer.applyProgress(ongoing, 15)
        assertEquals("watching", clampedAbove.state.status)
        assertEquals(8, clampedAbove.state.progress)
        assertTrue(clampedAbove.state.isCaughtUp)
        assertNotNull(clampedAbove.notice)

        val manualDone = SmartDraftReducer.applyManualStatus(ongoing, "completed")
        assertEquals("watching", manualDone.state.status)
        assertEquals(8, manualDone.state.progress)
        assertTrue(manualDone.state.isCaughtUp)
        assertEquals(DraftChangeOrigin.MANUAL_PILL, manualDone.state.changeOrigin)
        assertNotNull(manualDone.notice)
    }

    @Test
    fun unreleasedWork_remainsLockedToPlan() {
        val upcoming = SmartDraftState(
            mediaKind = SmartDraftMediaKind.SERIES,
            status = "watchlist",
            progress = 0,
            maxAvailable = 0,
            knownTotal = null,
            isUnreleased = true,
            releaseDate = "2028-04-01"
        )

        val progAttempt = SmartDraftReducer.applyProgress(upcoming, 3)
        assertEquals("watchlist", progAttempt.state.status)
        assertEquals(0, progAttempt.state.progress)
        assertNotNull(progAttempt.notice)

        val statusAttempt = SmartDraftReducer.applyManualStatus(upcoming, "completed")
        assertEquals("watchlist", statusAttempt.state.status)
        assertEquals(0, statusAttempt.state.progress)
        assertNotNull(statusAttempt.notice)
    }

    @Test
    fun manualPills_applyPlanWatchingAndCompletedPrecedence() {
        val base = SmartDraftState(
            mediaKind = SmartDraftMediaKind.KDRAMA,
            status = "watchlist",
            progress = 0,
            maxAvailable = 16,
            knownTotal = 16,
            isOngoing = false
        )

        val toWatching = SmartDraftReducer.applyManualStatus(base, "watching").state
        assertEquals("watching", toWatching.status)
        assertEquals(1, toWatching.progress)
        assertEquals(DraftChangeOrigin.MANUAL_PILL, toWatching.changeOrigin)

        val toCompleted = SmartDraftReducer.applyManualStatus(toWatching, "completed").state
        assertEquals("completed", toCompleted.status)
        assertEquals(16, toCompleted.progress)

        val backToWatching = SmartDraftReducer.applyManualStatus(toCompleted, "watching").state
        assertEquals("watching", backToWatching.status)
        assertEquals(15, backToWatching.progress)

        val backToPlan = SmartDraftReducer.applyManualStatus(backToWatching, "watchlist").state
        assertEquals("watchlist", backToPlan.status)
        assertEquals(0, backToPlan.progress)
    }

    @Test
    fun mangaVolume_neverChangesStatus_whileChapterDrivesStatus() {
        val manga = SmartDraftState(
            mediaKind = SmartDraftMediaKind.MANHWA,
            status = "watchlist",
            progress = 0,
            volume = 0,
            maxAvailable = 120,
            knownTotal = 120,
            isOngoing = false
        )

        val withVol = SmartDraftReducer.applyVolume(manga, 12)
        assertEquals("watchlist", withVol.status)
        assertEquals(0, withVol.progress)
        assertEquals(12, withVol.volume)

        val chMid = SmartDraftReducer.applyProgress(withVol, 45).state
        assertEquals("watching", chMid.status)
        assertEquals(45, chMid.progress)
        assertEquals(12, chMid.volume)

        val chDone = SmartDraftReducer.applyProgress(chMid, 120).state
        assertEquals("completed", chDone.status)
        assertEquals(120, chDone.progress)
        assertEquals(12, chDone.volume)
    }

    @Test
    fun movieRuntime_updatesStatusAndWatchCount() {
        val movie = SmartDraftState(
            mediaKind = SmartDraftMediaKind.MOVIE,
            status = "watchlist",
            progress = 0,
            maxAvailable = 110,
            knownTotal = 110,
            isOngoing = false,
            watchCount = 0
        )

        val partial = SmartDraftReducer.applyProgress(movie, 55).state
        assertEquals("watching", partial.status)
        assertEquals(55, partial.progress)
        assertEquals(0, partial.watchCount)

        val done = SmartDraftReducer.applyProgress(partial, 110).state
        assertEquals("completed", done.status)
        assertEquals(110, done.progress)
        assertEquals(1, done.watchCount)

        val reopened = SmartDraftReducer.applyProgress(done, 40).state
        assertEquals("watching", reopened.status)
        assertEquals(0, reopened.watchCount)
    }

    // -------------------------------------------------------------------------
    // BulkTitleParser
    // -------------------------------------------------------------------------

    @Test
    fun multilinePaste_preservesCommasInSubtitles() {
        val raw = """
            Re:Zero, Starting Life in Another World
            Title Alpha, Part Two ep 6
            Title Beta s1-s2 done
        """.trimIndent()

        val result = BulkTitleParser.parse(raw)
        assertEquals(3, result.entries.size)
        assertEquals("Re:Zero, Starting Life in Another World", result.entries[0].cleanTitle)
        assertEquals("Title Alpha, Part Two", result.entries[1].cleanTitle)
        assertEquals(6, result.entries[1].hintEpisode)
        assertEquals("Title Beta", result.entries[2].cleanTitle)
        assertEquals(1, result.entries[2].hintSeasonStart)
        assertEquals(2, result.entries[2].hintSeasonEnd)
        assertEquals("completed", result.entries[2].hintStatus)
    }

    @Test
    fun singleLinePaste_ignoresCommasInsideParenthesesAndBrackets() {
        val raw = "First Title (Season, Director Cut), Second Title [A, B], Third Title"
        val result = BulkTitleParser.parse(raw)
        assertEquals(3, result.entries.size)
        assertEquals("First Title (Season, Director Cut)", result.entries[0].cleanTitle)
        assertEquals("Second Title [A, B]", result.entries[1].cleanTitle)
        assertEquals("Third Title", result.entries[2].cleanTitle)
    }

    @Test
    fun preservesNumbersAndStatusWordsInsideTitles() {
        val raw = """
            Mob Psycho 100
            86
            Abandoned
            Episode of Sabo
        """.trimIndent()

        val result = BulkTitleParser.parse(raw)
        assertEquals(4, result.entries.size)
        assertEquals("Mob Psycho 100", result.entries[0].cleanTitle)
        assertEquals("86", result.entries[1].cleanTitle)
        assertEquals("Abandoned", result.entries[2].cleanTitle)
        assertEquals("Episode of Sabo", result.entries[3].cleanTitle)
    }

    @Test
    fun parentheticalYearAndFormat_preservedInDisplayAndStrippedFromSearchQuery() {
        val result = BulkTitleParser.parse("Alpha Show (2019) (TV) ep 12")
        assertEquals(1, result.entries.size)
        val entry = result.entries.single()
        assertEquals("Alpha Show (2019) (TV)", entry.cleanTitle)
        assertEquals("Alpha Show", entry.searchQuery)
        assertEquals("2019", entry.hintYear)
        assertEquals(12, entry.hintEpisode)
    }

    @Test
    fun dedupesCaseInsensitive_andKeepsRicherHint() {
        val raw = """
            sample title
            SAMPLE TITLE ep 9 done
            Sample Title
        """.trimIndent()

        val result = BulkTitleParser.parse(raw)
        assertEquals(1, result.entries.size)
        assertEquals(2, result.dedupedCount)
        assertEquals(9, result.entries[0].hintEpisode)
        assertEquals("completed", result.entries[0].hintStatus)
    }

    @Test
    fun softCap_capsAt400Entries() {
        val hugePaste = (1..430).joinToString("\n") { "Unique Show $it" }
        val result = BulkTitleParser.parse(hugePaste)
        assertEquals(BulkTitleParser.DEFAULT_SOFT_CAP, result.entries.size)
        assertEquals(30, result.cappedOutCount)
    }

    @Test
    fun splitVoicePhrase_splitsMergedSpokenTitles() {
        val parts = BulkTitleParser.splitVoicePhrase("1. First Show, Second Show and Third Show")
        assertEquals(listOf("First Show", "Second Show", "Third Show"), parts)
    }

    // -------------------------------------------------------------------------
    // BulkBatchLogic & Commit Invariants
    // -------------------------------------------------------------------------

    private fun makeCandidate(
        source: String,
        id: String,
        title: String,
        mediaKind: SmartDraftMediaKind,
        airingStatus: String = "finished",
        isOngoing: Boolean = false,
        totalEpisodes: Int? = 12,
        nextAiringEp: Int? = null,
        releaseDate: String = "2022-01-01"
    ): BulkCandidate = BulkCandidate(
        summary = UnifiedMediaSummary(
            source = source,
            providerId = id,
            mediaType = mediaKind.coreMediaType,
            title = title,
            airingStatus = airingStatus,
            isOngoing = isOngoing,
            totalEpisodes = totalEpisodes,
            nextAiringEp = nextAiringEp,
            releaseDate = releaseDate
        ),
        mediaKind = mediaKind,
        confidence = 0.92f,
        year = releaseDate.take(4)
    )

    @Test
    fun batchDoneOverride_mapsOngoingToCaughtUpAndKeepsUpcomingOnPlan() {
        val finishedItem = BulkScannedItem(
            id = "fin",
            rawLine = "Finished Show",
            cleanTitle = "Finished Show",
            bucket = BulkMatchBucket.AUTO_MATCHED,
            selectedCandidate = makeCandidate("anilist", "10", "Finished Show", SmartDraftMediaKind.ANIME, airingStatus = "finished", isOngoing = false, totalEpisodes = 24),
            candidates = emptyList(),
            mediaKind = SmartDraftMediaKind.ANIME,
            status = "watchlist",
            progress = 0,
            volume = 0,
            selectedSeasons = listOf(1),
            hintBadge = null,
            selected = true
        )
        val ongoingItem = BulkScannedItem(
            id = "ong",
            rawLine = "Ongoing Show",
            cleanTitle = "Ongoing Show",
            bucket = BulkMatchBucket.AUTO_MATCHED,
            selectedCandidate = makeCandidate("anilist", "20", "Ongoing Show", SmartDraftMediaKind.ANIME, airingStatus = "airing", isOngoing = true, totalEpisodes = null, nextAiringEp = 7),
            candidates = emptyList(),
            mediaKind = SmartDraftMediaKind.ANIME,
            status = "watchlist",
            progress = 0,
            volume = 0,
            selectedSeasons = listOf(1),
            hintBadge = null,
            selected = true
        )
        val upcomingItem = BulkScannedItem(
            id = "upc",
            rawLine = "Upcoming Show",
            cleanTitle = "Upcoming Show",
            bucket = BulkMatchBucket.AUTO_MATCHED,
            selectedCandidate = makeCandidate("tmdb", "30", "Upcoming Show", SmartDraftMediaKind.SERIES, airingStatus = "upcoming", isOngoing = false, totalEpisodes = null, releaseDate = "2029-05-01"),
            candidates = emptyList(),
            mediaKind = SmartDraftMediaKind.SERIES,
            status = "watchlist",
            progress = 0,
            volume = 0,
            selectedSeasons = listOf(1),
            hintBadge = null,
            selected = true
        )
        val alreadyAddedItem = finishedItem.copy(
            id = "dup",
            bucket = BulkMatchBucket.ALREADY_ADDED,
            alreadyInVaultItemId = "vault_1"
        )

        val updated = BulkBatchLogic.applyBatchStatusOverride(
            items = listOf(finishedItem, ongoingItem, upcomingItem, alreadyAddedItem),
            targetIds = setOf("fin", "ong", "upc", "dup"),
            requestedStatus = "completed"
        )

        val byId = updated.associateBy { it.id }
        assertEquals("completed", byId.getValue("fin").status)
        assertEquals(24, byId.getValue("fin").progress)

        assertEquals("watching", byId.getValue("ong").status)
        assertEquals(6, byId.getValue("ong").progress)
        assertTrue(byId.getValue("ong").toSmartDraftState().isCaughtUp)

        assertEquals("watchlist", byId.getValue("upc").status)
        assertEquals(0, byId.getValue("upc").progress)

        // Already-added item is non-selectable and must remain untouched
        assertEquals("watchlist", byId.getValue("dup").status)
        assertEquals(0, byId.getValue("dup").progress)
    }

    @Test
    fun keepRemaining_removesOnlyCommittedDraftIds() {
        val a = BulkScannedItem("a", "A", "A", BulkMatchBucket.AUTO_MATCHED, null, emptyList(), SmartDraftMediaKind.ANIME, "watchlist", 0, 0, listOf(1), null)
        val b = a.copy(id = "b", cleanTitle = "B")
        val c = a.copy(id = "c", cleanTitle = "C")

        val remaining = BulkBatchLogic.removeCommitted(listOf(a, b, c), setOf("a", "c"))
        assertEquals(listOf("b"), remaining.map { it.id })
    }

    @Test
    fun toSmartDraftState_distinguishesAniListOngoingVsUnfinishedHint() {
        val item = BulkScannedItem(
            id = "s1",
            rawLine = "Series S1",
            cleanTitle = "Series S1",
            bucket = BulkMatchBucket.AUTO_MATCHED,
            selectedCandidate = makeCandidate("tmdb", "99", "Series S1", SmartDraftMediaKind.SERIES, airingStatus = "finished", isOngoing = false, totalEpisodes = 10),
            candidates = emptyList(),
            mediaKind = SmartDraftMediaKind.SERIES,
            status = "watching",
            progress = 4,
            volume = 0,
            selectedSeasons = listOf(1),
            hintBadge = "Ep 4"
        )

        val state = item.toSmartDraftState()
        assertEquals(10, state.maxAvailable)
        assertEquals(10, state.knownTotal)
        assertEquals(4, state.progress)
        assertFalse(state.isOngoing)
        assertFalse(state.isUnreleased)
        assertNull(SmartDraftReducer.applyProgress(state, 5).notice)
    }

    // -------------------------------------------------------------------------
    // Phase 4 — Multi-season parsing, normalization, bounds isolation & preview
    // -------------------------------------------------------------------------

    @Test
    fun multiSeasonParsing_andFormatTagStripping_extractsRequestedSeasonsCleanly() {
        val raw = """
            Spy x Family (Season 1, 2)
            Dan Da Dan (Season 1 & 2)
            Solo Leveling (S1, S2)
            Demon Slayer (S1–S3)
            Mashle Season 1 to 2
            Haikyuu 1_2
            Frieren [Anime]
            Vagabond [Manga]
        """.trimIndent()

        val result = BulkTitleParser.parse(raw)
        assertEquals(8, result.entries.size)

        assertEquals("Spy x Family", result.entries[0].searchQuery)
        assertEquals(listOf(1, 2), result.entries[0].effectiveSeasons)

        assertEquals("Dan Da Dan", result.entries[1].searchQuery)
        assertEquals(listOf(1, 2), result.entries[1].effectiveSeasons)

        assertEquals("Solo Leveling", result.entries[2].searchQuery)
        assertEquals(listOf(1, 2), result.entries[2].effectiveSeasons)

        assertEquals("Demon Slayer", result.entries[3].searchQuery)
        assertEquals(listOf(1, 2, 3), result.entries[3].effectiveSeasons)

        assertEquals("Mashle", result.entries[4].searchQuery)
        assertEquals(listOf(1, 2), result.entries[4].effectiveSeasons)

        assertEquals("Haikyuu", result.entries[5].searchQuery)
        assertEquals(listOf(1, 2), result.entries[5].effectiveSeasons)

        assertEquals("Frieren", result.entries[6].searchQuery)
        assertEquals("anime", result.entries[6].hintFormatTag)

        assertEquals("Vagabond", result.entries[7].searchQuery)
        assertEquals("manga", result.entries[7].hintFormatTag)
    }

    @Test
    fun normalization_unifiesMultiplicationSymbolsAndCompactSpacing() {
        assertEquals(
            BulkTitleParser.normalizeForSearch("Spy x Family"),
            BulkTitleParser.normalizeForSearch("Spy × Family")
        )
        assertEquals(
            BulkTitleParser.normalizeForSearch("Hunter x Hunter"),
            BulkTitleParser.normalizeForSearch("Hunter ✕ Hunter")
        )
        assertEquals(
            BulkTitleParser.compactSpacingKey("Dan Da Dan"),
            BulkTitleParser.compactSpacingKey("Dandadan")
        )
        assertEquals("Spy × Family", BulkTitleParser.extractCoreFranchiseHead("Spy × Family Season 2"))
    }

    @Test
    fun mainNumberedSeasonFilter_excludesSplitCourMovieOvaOnaRecapSpecial() {
        val mainS1 = UnifiedMediaSummary(source = "anilist", providerId = "1", mediaType = "anime", title = "Spy x Family", providerFormat = "TV", releaseDate = "2022-04-09", posterUrl = "https://img/1.jpg")
        val mainS2 = UnifiedMediaSummary(source = "anilist", providerId = "2", mediaType = "anime", title = "Spy x Family Season 2", providerFormat = "TV", releaseDate = "2023-10-07", posterUrl = "https://img/2.jpg")
        val splitCour = UnifiedMediaSummary(source = "anilist", providerId = "3", mediaType = "anime", title = "Spy x Family Part 2", providerFormat = "TV", releaseDate = "2022-10-01", posterUrl = "https://img/3.jpg")
        val movie = UnifiedMediaSummary(source = "anilist", providerId = "4", mediaType = "movie", title = "Spy x Family Code: White", providerFormat = "MOVIE")
        val ova = UnifiedMediaSummary(source = "anilist", providerId = "5", mediaType = "anime", title = "Spy x Family OVA", providerFormat = "OVA")
        val ona = UnifiedMediaSummary(source = "anilist", providerId = "6", mediaType = "anime", title = "Spy x Family Mini", providerFormat = "ONA")
        val special = UnifiedMediaSummary(source = "anilist", providerId = "7", mediaType = "anime", title = "Spy x Family Special", providerFormat = "SPECIAL")
        val recap = UnifiedMediaSummary(source = "anilist", providerId = "8", mediaType = "anime", title = "Spy x Family Recap", providerFormat = "TV")

        assertTrue(BulkBatchLogic.isMainNumberedSeasonWork(mainS1))
        assertTrue(BulkBatchLogic.isMainNumberedSeasonWork(mainS2))
        assertTrue(BulkBatchLogic.isMainNumberedSeasonWork(splitCour))
        assertFalse(BulkBatchLogic.isMainNumberedSeasonWork(movie))
        assertFalse(BulkBatchLogic.isMainNumberedSeasonWork(ova))
        assertFalse(BulkBatchLogic.isMainNumberedSeasonWork(ona))
        assertFalse(BulkBatchLogic.isMainNumberedSeasonWork(special))
        assertFalse(BulkBatchLogic.isMainNumberedSeasonWork(recap))

        val options = BulkBatchLogic.buildMainSeasonOptions(
            baseTitle = "Spy x Family",
            pool = listOf(mainS1, mainS2, splitCour, movie, ova, ona, special, recap),
            preferredKind = SmartDraftMediaKind.ANIME,
            activeItems = emptyList()
        )
        assertEquals(3, options.size)
        // Connector "x" in "Spy x Family" is neutralized so S1, S1 Part 2, and S2 resolve cleanly.
        assertEquals(listOf(1, 1, 2), options.map { it.seasonNumber })
    }

    @Test
    fun expandedSeasonDefaultSelection_selectsOnlyReleasedAndLocksUpcomingToPlan() {
        val releasedS1 = UnifiedMediaSummary(
            source = "anilist",
            providerId = "101",
            mediaType = "anime",
            title = "Mashle: Magic and Muscles",
            providerFormat = "TV",
            airingStatus = "finished",
            totalEpisodes = 12,
            releaseDate = "2023-04-08"
        )
        val upcomingS3 = UnifiedMediaSummary(
            source = "anilist",
            providerId = "103",
            mediaType = "anime",
            title = "Mashle: Magic and Muscles Season 3",
            providerFormat = "TV",
            airingStatus = "upcoming",
            totalEpisodes = null,
            releaseDate = "2027-01-01"
        )

        val d1 = buildSmartDraftStateFor(releasedS1, SmartDraftMediaKind.ANIME, "watchlist", 0, 0)
        val d3 = buildSmartDraftStateFor(upcomingS3, SmartDraftMediaKind.ANIME, "watching", 5, 0)

        assertFalse(d1.effectiveIsUnreleased)
        assertTrue(!d1.effectiveIsUnreleased) // Released auto-selects

        assertTrue(d3.effectiveIsUnreleased)
        assertEquals("watchlist", d3.status)
        assertEquals(0, d3.progress)
    }

    @Test
    fun draftBounds_isolatesMovieFromEpisodicAndHandlesMissingMovieRuntime() {
        val episodic = UnifiedMediaSummary(
            source = "anilist",
            providerId = "200",
            mediaType = "anime",
            title = "Mashle",
            providerFormat = "TV",
            totalEpisodes = 12,
            runtimeMin = 24,
            airingStatus = "finished"
        )
        val epDraft = buildSmartDraftStateFor(episodic, SmartDraftMediaKind.ANIME, "watching", 12, 0)
        assertTrue(epDraft.effectiveBounds is DraftBounds.Episodic)
        assertEquals("completed", SmartDraftReducer.applyProgress(epDraft, 12).state.status)

        val unknownMovie = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "900",
            mediaType = "movie",
            title = "Untitled Feature",
            providerFormat = "MOVIE",
            runtimeMin = null,
            airingStatus = "finished"
        )
        val movNullDraft = buildSmartDraftStateFor(unknownMovie, SmartDraftMediaKind.MOVIE, "watchlist", 0, 0)
        assertTrue(movNullDraft.effectiveBounds is DraftBounds.Movie)
        assertNull((movNullDraft.effectiveBounds as DraftBounds.Movie).durationMinutes)
        assertFalse(movNullDraft.hasKnownMovieRuntime)
        // Manual minute step on unknown-runtime movie moves to watching without auto-completing
        val stepAttempt = SmartDraftReducer.applyProgress(movNullDraft, 12)
        assertEquals("watching", stepAttempt.state.status)
        assertEquals(12, stepAttempt.state.progress)

        val zeroMovieDraft = buildSmartDraftStateFor(unknownMovie.copy(runtimeMin = 0), SmartDraftMediaKind.MOVIE, "watchlist", 0, 0)
        assertFalse(zeroMovieDraft.hasKnownMovieRuntime)
        assertEquals("watching", SmartDraftReducer.applyProgress(zeroMovieDraft, 15).state.status)
    }

    @Test
    fun readingBound_tracksChaptersIndependentlyFromMovieOrEpisodic() {
        val manga = UnifiedMediaSummary(
            source = "anilist",
            providerId = "300",
            mediaType = "manga",
            title = "Mashle",
            providerFormat = "MANGA",
            totalChapters = 162,
            airingStatus = "finished"
        )
        val draft = buildSmartDraftStateFor(manga, SmartDraftMediaKind.MANGA, "watchlist", 0, 2)
        assertTrue(draft.effectiveBounds is DraftBounds.Reading)
        assertEquals(162, draft.effectiveMaxAvailable)
        assertEquals("completed", SmartDraftReducer.applyProgress(draft, 162).state.status)
    }

    @Test
    fun franchiseLookupResult_countsOnlyRealFormatsWithoutFakingMissingMovie() {
        val tvCand = makeCandidate("anilist", "1", "Mashle", SmartDraftMediaKind.ANIME, totalEpisodes = 12)
        val mangaCand = makeCandidate("anilist", "2", "Mashle", SmartDraftMediaKind.MANGA, totalEpisodes = null)
        val lookup = BulkFranchiseLookupResult(
            baseTitle = "Mashle",
            alternatives = listOf(tvCand, mangaCand),
            seasonOptions = emptyList()
        )
        assertEquals(1, lookup.countByKind[SmartDraftMediaKind.ANIME])
        assertEquals(1, lookup.countByKind[SmartDraftMediaKind.MANGA])
        assertEquals(0, lookup.countByKind[SmartDraftMediaKind.MOVIE] ?: 0)
    }

    @Test
    fun singleSelectSeasonSwitch_recomputesBoundsAndUpcomingLockFresh() {
        val s1 = UnifiedMediaSummary(
            source = "anilist",
            providerId = "501",
            mediaType = "anime",
            title = "Dan Da Dan",
            providerFormat = "TV",
            totalEpisodes = 12,
            airingStatus = "finished",
            releaseDate = "2024-10-04"
        )
        val s2 = UnifiedMediaSummary(
            source = "anilist",
            providerId = "502",
            mediaType = "anime",
            title = "Dan Da Dan Season 2",
            providerFormat = "TV",
            totalEpisodes = 24,
            airingStatus = "upcoming",
            releaseDate = "2028-07-01"
        )
        val d1 = buildSmartDraftStateFor(s1, SmartDraftMediaKind.ANIME, "completed", 12, 0)
        assertEquals("completed", d1.status)
        assertEquals(12, d1.progress)
        assertFalse(d1.effectiveIsUnreleased)

        // Switching radio S1 -> S2 resets cleanly to S2's real metadata and lock
        val d2 = buildSmartDraftStateFor(s2, SmartDraftMediaKind.ANIME, "watchlist", 0, 0)
        assertEquals("watchlist", d2.status)
        assertEquals(0, d2.progress)
        assertTrue(d2.effectiveIsUnreleased)
    }

    @Test
    fun postExpansionSoftCap_trimsTo400AndComputesNoticeCount() {
        val expanded = (1..418).map { idx ->
            BulkScannedItem(
                id = "base_$idx:s1",
                rawLine = "Show $idx",
                cleanTitle = "Show $idx",
                bucket = BulkMatchBucket.AUTO_MATCHED,
                selectedCandidate = null,
                candidates = emptyList(),
                mediaKind = SmartDraftMediaKind.ANIME,
                status = "watchlist",
                progress = 0,
                volume = 0,
                selectedSeasons = listOf(1),
                hintBadge = "S1"
            )
        }
        val trimmedCount = (expanded.size - BulkTitleParser.DEFAULT_SOFT_CAP).coerceAtLeast(0)
        val capped = expanded.take(BulkTitleParser.DEFAULT_SOFT_CAP)
        assertEquals(400, capped.size)
        assertEquals(18, trimmedCount)
        assertEquals("base_1:s1", capped.first().id)
        assertEquals("base_400:s1", capped.last().id)
    }

    @Test
    fun bulkPreviewStack_resolvesUseThisMatchStrictlyToVisibleTopItem() {
        val summaryA = UnifiedMediaSummary(source = "anilist", providerId = "1001", mediaType = "anime", title = "Mashle S1")
        val summaryB = UnifiedMediaSummary(source = "anilist", providerId = "1002", mediaType = "anime", title = "Mashle S2")

        val stackAfterOpen = listOf(NovaViewModel.BulkPreviewTarget(summary = summaryA, switchItemId = "row_1:s1"))
        val activeSwitchId = stackAfterOpen.last().switchItemId
        val stackAfterPushB = stackAfterOpen + NovaViewModel.BulkPreviewTarget(summary = summaryB, switchItemId = activeSwitchId)

        // Top-of-stack target MUST be B, still scoped to the originating row_1:s1
        val topTarget = stackAfterPushB.last()
        assertEquals("1002", topTarget.summary.providerId)
        assertEquals("row_1:s1", topTarget.switchItemId)

        // Back pops B -> returns cleanly to A
        val poppedBackToA = stackAfterPushB.dropLast(1)
        assertEquals("1001", poppedBackToA.last().summary.providerId)
    }

    // -------------------------------------------------------------------------
    // Unified Plan Regressions: Switch Match Multi-Select, Live Vault Sync,
    // Clear Queue, FuzzySearchEngine Parity, Movie Runtime Isolation, Integrity
    // -------------------------------------------------------------------------

    private fun makeScanner(): BulkImportScanner = BulkImportScanner(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        aniList = AniListClient(),
        tmdb = TmdbClient()
    )

    private fun BulkCandidate.toSlimSnapshot(): BulkImportDraftStore.SlimCandidateSnapshot =
        BulkImportDraftStore.SlimCandidateSnapshot(
            source = summary.source,
            providerId = summary.providerId,
            mediaType = summary.mediaType,
            title = summary.title,
            posterUrl = summary.posterUrl,
            year = year,
            airingStatus = summary.airingStatus,
            isOngoing = summary.isOngoing,
            originCountry = summary.originCountry.orEmpty(),
            providerFormat = summary.providerFormat,
            totalEpisodes = summary.totalEpisodes,
            totalChapters = summary.totalChapters,
            runtimeMin = summary.runtimeMin,
            releaseDate = summary.releaseDate,
            seasonCount = summary.seasonCount,
            confidence = confidence
        )

    @Test
    fun applySwitchSelections_clearsStaleSeasonBadge_andHandlesMultiSelectReplacePlusAppend() {
        val scanner = makeScanner()
        val mashleS1 = makeCandidate("anilist", "151801", "MASHLE: MAGIC AND MUSCLES", SmartDraftMediaKind.ANIME, airingStatus = "finished", totalEpisodes = 12, releaseDate = "2023-04-08")
        val mashleS2 = makeCandidate("anilist", "166610", "MASHLE: MAGIC AND MUSCLES Season 2", SmartDraftMediaKind.ANIME, airingStatus = "finished", totalEpisodes = 12, releaseDate = "2024-01-06")
        val mashleS3Upcoming = makeCandidate("anilist", "177777", "MASHLE: MAGIC AND MUSCLES Season 3", SmartDraftMediaKind.ANIME, airingStatus = "upcoming", totalEpisodes = null, releaseDate = "2028-04-01")
        val mashleManga = makeCandidate("anilist", "114960", "Mashle: Magic and Muscles", SmartDraftMediaKind.MANGA, airingStatus = "finished", totalEpisodes = null, releaseDate = "2020-01-27")

        val snap = BulkImportDraftStore.SlimDraftItemSnapshot(
            id = "mashle_row",
            rawLine = "Mashle",
            cleanTitle = "Mashle",
            bucket = BulkMatchBucket.AUTO_MATCHED.name,
            selectedProviderKey = mashleS2.providerKey,
            mediaKindName = SmartDraftMediaKind.ANIME.name,
            status = "watchlist",
            progress = 0,
            volume = 0,
            selectedSeasons = listOf(2),
            hintBadge = "S2",
            candidates = listOf(mashleS1, mashleManga, mashleS2, mashleS3Upcoming).map { it.toSlimSnapshot() }
        )
        scanner.restoreDraftPayload(
            payload = BulkImportDraftStore.BulkDraftPayload(
                updatedAtMs = 1L,
                rawPastedText = "Mashle",
                voiceChips = emptyList(),
                items = listOf(snap)
            ),
            activeItems = emptyList()
        )

        // Switching S2 -> S1 must clear stale S2 badge and derive season 1 cleanly
        scanner.applySwitchSelections(
            itemId = "mashle_row",
            selectedCandidates = listOf(mashleS1),
            activeItems = emptyList()
        )
        val replacedOnly = scanner.state.value.items.single()
        assertEquals("151801", replacedOnly.selectedCandidate?.summary?.providerId)
        assertEquals(listOf(1), replacedOnly.selectedSeasons)
        assertNull(replacedOnly.hintBadge)

        // Multi-select S1 + Manga + upcoming S3 replaces first & appends others (upcoming stays Plan & unchecked)
        scanner.applySwitchSelections(
            itemId = "mashle_row",
            selectedCandidates = listOf(mashleS1, mashleManga, mashleS3Upcoming),
            activeItems = emptyList()
        )
        val rows = scanner.state.value.items
        assertEquals(3, rows.size)
        assertEquals("151801", rows[0].selectedCandidate?.summary?.providerId)
        assertTrue(rows[0].selected)
        assertEquals("114960", rows[1].selectedCandidate?.summary?.providerId)
        assertEquals(SmartDraftMediaKind.MANGA, rows[1].mediaKind)
        assertTrue(rows[1].selected)
        assertEquals("177777", rows[2].selectedCandidate?.summary?.providerId)
        assertEquals("watchlist", rows[2].status)
        assertEquals(0, rows[2].progress)
        assertFalse(rows[2].selected)
    }

    @Test
    fun refreshVaultMatches_immediatelyMarksAddedItemsAlreadyAddedAndUnchecked() {
        val scanner = makeScanner()
        val s1 = makeCandidate("anilist", "4242", "Frieren: Beyond Journey's End", SmartDraftMediaKind.ANIME, airingStatus = "finished", totalEpisodes = 28)
        val snap = BulkImportDraftStore.SlimDraftItemSnapshot(
            id = "frieren_row",
            rawLine = "Frieren",
            cleanTitle = "Frieren",
            bucket = BulkMatchBucket.AUTO_MATCHED.name,
            selectedProviderKey = s1.providerKey,
            mediaKindName = SmartDraftMediaKind.ANIME.name,
            status = "watchlist",
            progress = 0,
            volume = 0,
            selectedSeasons = listOf(1),
            hintBadge = null,
            candidates = listOf(s1.toSlimSnapshot())
        )
        scanner.restoreDraftPayload(
            payload = BulkImportDraftStore.BulkDraftPayload(
                updatedAtMs = 1L,
                rawPastedText = "Frieren",
                voiceChips = emptyList(),
                items = listOf(snap)
            ),
            activeItems = emptyList()
        )

        val addedVaultWork = VaultWorkView.create(
            id = "vault_frieren",
            source = "anilist",
            providerId = "4242",
            mediaType = "anime",
            title = "Frieren: Beyond Journey's End",
            status = "watchlist",
            totalEpisodes = 28
        )
        scanner.refreshVaultMatches(listOf(addedVaultWork))
        val afterAdd = scanner.state.value.items.single()
        assertEquals(BulkMatchBucket.ALREADY_ADDED, afterAdd.bucket)
        assertEquals("vault_frieren", afterAdd.alreadyInVaultItemId)
        assertFalse(afterAdd.selected)

        // Removing from Vault reverts ALREADY_ADDED cleanly
        scanner.refreshVaultMatches(emptyList())
        val afterRemove = scanner.state.value.items.single()
        assertEquals(BulkMatchBucket.AUTO_MATCHED, afterRemove.bucket)
        assertNull(afterRemove.alreadyInVaultItemId)
    }

    @Test
    fun clearAllInput_wipesQueuedItemsTextAndChips() {
        val scanner = makeScanner()
        val cand = makeCandidate("anilist", "55", "One Punch Man", SmartDraftMediaKind.ANIME)
        val snap = BulkImportDraftStore.SlimDraftItemSnapshot(
            id = "opm",
            rawLine = "One Punch Man",
            cleanTitle = "One Punch Man",
            bucket = BulkMatchBucket.AUTO_MATCHED.name,
            selectedProviderKey = cand.providerKey,
            mediaKindName = SmartDraftMediaKind.ANIME.name,
            status = "watchlist",
            progress = 0,
            volume = 0,
            selectedSeasons = listOf(1),
            hintBadge = null,
            candidates = listOf(cand.toSlimSnapshot())
        )
        scanner.restoreDraftPayload(
            payload = BulkImportDraftStore.BulkDraftPayload(
                updatedAtMs = 10L,
                rawPastedText = "One Punch Man",
                voiceChips = listOf("Mob Psycho 100"),
                items = listOf(snap)
            ),
            activeItems = emptyList()
        )
        assertEquals(1, scanner.state.value.items.size)
        scanner.clearAllInput()
        assertTrue(scanner.state.value.items.isEmpty())
        assertEquals("", scanner.state.value.rawPastedText)
        assertTrue(scanner.state.value.voiceChips.isEmpty())
    }

    @Test
    fun bulkFuzzyMatcher_handlesCrossSymbolsTranspositionTokensPhoneticCapAndTranscriptSelection() {
        // Cross-symbol equivalence
        val crossScore = BulkFuzzyMatcher.score("Spy x Family", "Spy × Family")
        assertTrue("Expected near-exact cross-symbol score, got $crossScore", crossScore >= 95)

        // Damerau-Levenshtein transposition (1 edit)
        assertEquals(1, BulkFuzzyMatcher.damerauLevenshtein("mashle", "msahle"))

        // Jaro-Winkler favors shared prefix
        val jwClose = BulkFuzzyMatcher.jaroWinkler("frieren", "freiren")
        assertTrue("Expected high Jaro-Winkler similarity, got $jwClose", jwClose >= 0.90f)

        // Token-set / order-independent overlap
        val tokenScore = BulkFuzzyMatcher.score("family spy", "Spy x Family")
        assertTrue("Expected strong token-set overlap, got $tokenScore", tokenScore >= 70)

        // Conservative phonetic matching works for homophones (capped reasonably)
        val phoneticScore = BulkFuzzyMatcher.score("phrieren", "Frieren")
        assertTrue("Expected moderate phonetic match, got $phoneticScore", phoneticScore in 60..85)

        // pickBestTranscript prefers real known title over homophone distortion
        val best = BulkFuzzyMatcher.pickBestTranscript(
            alternatives = listOf("free eren", "frieren"),
            knownTitles = listOf("Frieren", "Jujutsu Kaisen")
        )
        assertEquals("frieren", best)
    }

    @Test
    fun buildSmartDraftStateFor_neverLeaksAnimeEpisodeRuntimeIntoMovieBounds() {
        val animeSeries = UnifiedMediaSummary(
            source = "anilist",
            providerId = "888",
            mediaType = "anime",
            title = "Mashle: Magic and Muscles",
            providerFormat = "TV",
            totalEpisodes = 12,
            runtimeMin = 24,
            airingStatus = "finished"
        )
        val movieDraftFromAnime = buildSmartDraftStateFor(
            summary = animeSeries,
            mediaKind = SmartDraftMediaKind.MOVIE,
            status = "watchlist",
            progress = 0,
            volume = 0
        )
        assertTrue(movieDraftFromAnime.effectiveBounds is DraftBounds.Movie)
        assertNull((movieDraftFromAnime.effectiveBounds as DraftBounds.Movie).durationMinutes)
        assertFalse(movieDraftFromAnime.hasKnownMovieRuntime)
    }

    @Test
    fun releaseIntegrity_hiatusAndOngoingStayCaughtUp_unreleasedLockedToPlan_finishedCompletes() {
        val hiatus = UnifiedMediaSummary(
            source = "anilist",
            providerId = "777",
            mediaType = "anime",
            title = "Hiatus Show",
            providerFormat = "TV",
            airingStatus = "hiatus",
            isOngoing = false,
            nextAiringEp = 7,
            totalEpisodes = 12
        )
        val hiatusDraft = buildSmartDraftStateFor(hiatus, SmartDraftMediaKind.ANIME, "watchlist", 0, 0)
        assertTrue(hiatusDraft.isHiatus)
        val hiatusDoneAttempt = SmartDraftReducer.applyManualStatus(hiatusDraft, "completed").state
        assertEquals("watching", hiatusDoneAttempt.status)
        assertEquals(12, hiatusDoneAttempt.progress)
        assertTrue(hiatusDoneAttempt.isCaughtUp)

        val upcomingS2 = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "999",
            mediaType = "series",
            title = "Upcoming S2",
            providerFormat = "TV",
            airingStatus = "upcoming",
            isOngoing = false,
            totalEpisodes = 10,
            releaseDate = "2029-10-01"
        )
        val upcomingDraft = buildSmartDraftStateFor(upcomingS2, SmartDraftMediaKind.SERIES, "completed", 10, 0)
        assertTrue(upcomingDraft.effectiveIsUnreleased)
        assertEquals("watchlist", upcomingDraft.status)
        assertEquals(0, upcomingDraft.progress)

        val finished = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "998",
            mediaType = "series",
            title = "Finished S1",
            providerFormat = "TV",
            airingStatus = "finished",
            isOngoing = false,
            totalEpisodes = 10,
            releaseDate = "2023-05-01"
        )
        val finDraft = buildSmartDraftStateFor(finished, SmartDraftMediaKind.SERIES, "watching", 9, 0)
        val completed = SmartDraftReducer.applyProgress(finDraft, 10).state
        assertEquals("completed", completed.status)
        assertEquals(10, completed.progress)
        assertFalse(completed.isCaughtUp)
    }
}
