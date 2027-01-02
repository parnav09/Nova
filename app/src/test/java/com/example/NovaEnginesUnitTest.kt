package com.example

import androidx.compose.ui.graphics.Color
import com.example.data.local.BackupEngine
import com.example.data.local.BackupParseResult
import com.example.data.local.VaultWorkView
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.FranchiseSeasonEngine
import com.example.domain.FuzzySearchEngine
import com.example.domain.NovaTextUtils
import com.example.domain.SearchRanker
import com.example.domain.StatusAutomationEngine
import com.example.domain.TrackingEngine
import com.example.domain.TrendingLoopBuffer
import com.example.ui.design.ChameleonColor
import com.example.ui.design.NovaHaptics
import com.example.ui.theme.Onyx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Exhaustive unit tests verifying Blueprint v1.0 / v1.1 domain engines & bug-prevention ledger.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NovaEnginesUnitTest {

    @Test
    fun trackingEngine_boundsAndAutomationWork() {
        // Watchlist 0 -> 1 promotes to Watching
        val promote = TrackingEngine.step("watchlist", 0, 1, 12, isOngoing = false)
        assertTrue(promote.movedToWatching)
        assertEquals("live", promote.ledgerKind)
        assertEquals(1, promote.nextProgress)

        // Reaching final episode on finished show marks Completed
        val complete = TrackingEngine.step("watching", 11, 12, 12, isOngoing = false)
        assertTrue(complete.completedNow)
        assertEquals(12, complete.nextProgress)

        // Trying to exceed finished total rubber-bands cleanly
        val over = TrackingEngine.step("watching", 12, 15, 12, isOngoing = false)
        assertEquals(12, over.nextProgress)
        assertTrue(over.rubberBandedAtLimit)

        // Ongoing +1 unlock allows strictly +1 beyond known count
        val unlock = TrackingEngine.step("watching", 12, 15, 12, isOngoing = true, unlockPlusOne = true)
        assertEquals(13, unlock.nextProgress)

        // Big jump (> 3) logs as catchup so Today watch time stays honest (D-47)
        val jump = TrackingEngine.step("watching", 3, 20, 24, isOngoing = false)
        assertEquals("catchup", jump.ledgerKind)
        assertEquals(17, jump.delta)

        // Lowering logs as correction
        val down = TrackingEngine.step("watching", 10, 8, 24, isOngoing = false)
        assertEquals("correction", down.ledgerKind)
        assertEquals(-2, down.delta)
    }

    @Test
    fun contentClassifierAndRuntimeResolver_matchesBlueprintTable() {
        val anime = ContentClassifierAndRuntimeResolver.resolve("anime", providerFormat = "TV")
        assertEquals("anime_tv", anime.subtype)
        assertEquals(24, anime.runtimeMin)
        assertEquals("estimated", anime.runtimeSource)

        val kdrama = ContentClassifierAndRuntimeResolver.resolve("series", originCountry = "KR")
        assertEquals("kdrama", kdrama.subtype)
        assertEquals(60, kdrama.runtimeMin)

        val western = ContentClassifierAndRuntimeResolver.resolve("series", originCountry = "US", totalEpisodes = 10)
        assertEquals("drama_western", western.subtype)
        assertEquals(45, western.runtimeMin)

        val overridden = ContentClassifierAndRuntimeResolver.resolve("anime", providerRuntimeMin = 24, userOverrideMin = 42)
        assertEquals(42, overridden.runtimeMin)
        assertEquals("user", overridden.runtimeSource)
    }

    @Test
    fun fuzzySearch_findsTypoOnePeice() {
        assertTrue(FuzzySearchEngine.matches("One Peice", "One Piece"))
        assertTrue(FuzzySearchEngine.matches("frieren", "Frieren: Beyond Journey's End"))
        assertFalse(FuzzySearchEngine.matches("zzzzzzzz", "Naruto"))
    }

    @Test
    fun textAndTagNormalization_handlesDuplicatesAndBomAndHtml() {
        assertEquals("one piece", NovaTextUtils.normalizeTitle("  One   Piece  "))
        assertEquals("Marvel", NovaTextUtils.toTitleCaseTag("mArVeL"))
        assertEquals("Marvel", NovaTextUtils.toTitleCaseTag("MARVEL"))
        assertEquals("Clean text", NovaTextUtils.sanitizePlainText("<b>Clean</b> text<br/>"))
        assertEquals("{}", NovaTextUtils.stripUtf8Bom("\uFEFF{}"))
    }

    @Test
    fun statusAutomation_inactivityAndAutoPauseRules() {
        val now = 1_700_000_000_000L
        val eightDaysAgo = now - 8L * 86_400_000L
        val fiftyDaysAgo = now - 50L * 86_400_000L

        assertTrue(StatusAutomationEngine.shouldShowInactivityReminder("watching", eightDaysAgo, null, true, now))
        assertFalse(StatusAutomationEngine.shouldShowInactivityReminder("watching", eightDaysAgo, now + 1000L, true, now))
        assertFalse(StatusAutomationEngine.shouldShowInactivityReminder("completed", eightDaysAgo, null, true, now))
        assertTrue(StatusAutomationEngine.shouldAutoPause("watching", fiftyDaysAgo, true, now))
        assertFalse(StatusAutomationEngine.shouldAutoPause("onhold", fiftyDaysAgo, true, now))
    }

    @Test
    fun chameleonColor_enforcesWcagContrast() {
        val darkBlue = Color(0xFF0A1025)
        val corrected = ChameleonColor.ensureReadableText(darkBlue, Onyx)
        val ratio = ChameleonColor.contrastRatio(corrected, Onyx)
        assertTrue("Expected contrast >= 4.5 but got $ratio", ratio >= 4.5f)
    }

    @Test
    fun backupEngine_roundTripBomAndMergeProtectNewerProgress() {
        val item = VaultWorkView.create(
            id = "id-1",
            source = "anilist",
            providerId = "21",
            mediaType = "anime",
            title = "One Piece",
            titleNorm = "one piece",
            status = "watching",
            episode = 100,
            createdAt = 1000L,
            updatedAt = 2000L,
            lastProgressAt = 2000L
        )
        val jsonWithBom = "\uFEFF" + BackupEngine.serialize(
            vaultWorks = listOf(item.work),
            seasonUnits = item.units,
            franchiseGroups = emptyList(),
            tags = emptyList(),
            itemTags = emptyList(),
            links = emptyList(),
            notes = emptyList(),
            progressLogs = emptyList(),
            ghostMemory = emptyList(),
            settings = emptyList()
        )
        val parsed = BackupEngine.parseAndValidate(jsonWithBom)
        assertTrue(parsed is BackupParseResult.Valid)
        val valid = parsed as BackupParseResult.Valid
        assertEquals(1, valid.payload.vaultWorks.size)
        assertEquals(100, valid.payload.vaultWorks.first().rolledProgress)

        // Merge keeps newer UTC progress
        val older = item.withFields(episode = 50, lastProgressAt = 1500L)
        assertEquals(100, BackupEngine.mergeWork(older.work, item.work).rolledProgress)
        assertEquals(100, BackupEngine.mergeWork(item.work, older.work).rolledProgress)

        // Corrupt JSON rejected gracefully
        val bad = BackupEngine.parseAndValidate("not valid json {{{")
        assertTrue(bad is BackupParseResult.Invalid)
    }

    @Test
    fun novaHaptics_throttlesAndFailsSilently() {
        var now = 0L
        val haptics = NovaHaptics(context = null, clockMs = { now })

        // First call at epoch 0 succeeds
        assertTrue(haptics.tryConsumeMicroSlot(NovaHaptics.TICK_COOLDOWN_MS))
        // Rapid burst within cooldown is throttled
        now = 20L
        assertFalse(haptics.tryConsumeMicroSlot(NovaHaptics.TICK_COOLDOWN_MS))
        // After cooldown elapses it fires again
        now = NovaHaptics.TICK_COOLDOWN_MS
        assertTrue(haptics.tryConsumeMicroSlot(NovaHaptics.TICK_COOLDOWN_MS))

        // Null view/context never throws on any preset
        haptics.tick(view = null, enabled = true)
        haptics.decrementTick(view = null, enabled = true)
        haptics.selection(view = null, enabled = true)
        haptics.success(view = null, enabled = true)
        haptics.warning(view = null, enabled = true)
        haptics.tick(view = null, enabled = false)
    }

    @Test
    fun mediaClassificationAndMovieTracking_areStrictAndClamped() {
        // Jujutsu Kaisen 0 style AniList movie: ANIME + MOVIE + 105 min
        val jjk0Type = ContentClassifierAndRuntimeResolver.resolveMediaType(
            source = "anilist",
            rawType = "ANIME",
            rawFormat = "MOVIE",
            durationMin = 105
        )
        assertEquals("movie", jjk0Type)
        val jjk0Resolved = ContentClassifierAndRuntimeResolver.resolve(
            mediaType = jjk0Type,
            providerFormat = "MOVIE",
            providerRuntimeMin = 105,
            source = "anilist"
        )
        assertEquals("anime_movie", jjk0Resolved.subtype)
        assertEquals(105, jjk0Resolved.runtimeMin)
        assertEquals("provider", jjk0Resolved.runtimeSource)
        assertEquals("Anime Movie", ContentClassifierAndRuntimeResolver.formatMediaTypeBadge(jjk0Type, "MOVIE", jjk0Resolved.subtype))

        // Defensive guards: never misclassify unknown or movie-runtime entries as manga
        assertEquals(
            "movie",
            ContentClassifierAndRuntimeResolver.resolveMediaType("anilist", rawType = "MANGA", rawFormat = "MANGA", durationMin = 105)
        )
        assertEquals(
            "movie",
            ContentClassifierAndRuntimeResolver.resolveMediaType("anilist", rawType = "ANIME", rawFormat = "", durationMin = 98)
        )
        assertEquals(
            "anime",
            ContentClassifierAndRuntimeResolver.resolveMediaType("anilist", rawType = "", rawFormat = "null", durationMin = null)
        )
        assertEquals(
            "anime",
            ContentClassifierAndRuntimeResolver.resolveMediaType("anilist", rawType = "ANIME", rawFormat = "TV", durationMin = 24)
        )
        assertEquals(
            "manga",
            ContentClassifierAndRuntimeResolver.resolveMediaType("anilist", rawType = "MANGA", rawFormat = "MANGA", durationMin = null)
        )
        assertEquals(
            "movie",
            ContentClassifierAndRuntimeResolver.resolveMediaType("tmdb", rawType = "movie", rawFormat = "MOVIE", durationMin = 120)
        )
        assertEquals(
            "series",
            ContentClassifierAndRuntimeResolver.resolveMediaType("tmdb", rawType = "tv", rawFormat = null, durationMin = null)
        )

        // Clamp movie watched minutes strictly between 0 and runtimeMin
        assertEquals(0, ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(-12, 105))
        assertEquals(45, ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(45, 105))
        assertEquals(105, ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(180, 105))

        // Movie card counter and time-left line use minutes cleanly
        assertEquals(
            "Not watched",
            TrackingEngine.formatCardCounter("movie", 1, 0, 1, 0, 0, null, 0, "watchlist", watchedMinutes = 0, runtimeMin = 105)
        )
        assertEquals(
            "45 / 105 min",
            TrackingEngine.formatCardCounter("movie", 1, 45, 1, 0, 0, null, 0, "watching", watchedMinutes = 45, runtimeMin = 105)
        )
        assertEquals(
            "Watched",
            TrackingEngine.formatCardCounter("movie", 1, 105, 1, 0, 0, null, 1, "completed", watchedMinutes = 105, runtimeMin = 105)
        )
        assertEquals(
            "1h left · 1h 45m",
            TrackingEngine.formatTimeLeftLine("movie", 45, 105, null, false, 105, "provider", "watching")
        )
        assertEquals(
            "Finished · 1h 45m",
            TrackingEngine.formatTimeLeftLine("movie", 105, 105, null, false, 105, "provider", "completed")
        )
    }

    @Test
    fun spaceInsensitiveFuzzySearch_seasonsAndRanker_workAccurately() {
        // Space/hyphen/punctuation-insensitive matching
        assertEquals(FuzzySearchEngine.compactKey("BlueLock"), FuzzySearchEngine.compactKey("Blue Lock"))
        assertEquals(FuzzySearchEngine.compactKey("blue-lock"), FuzzySearchEngine.compactKey("Blue Lock"))
        assertEquals(100, FuzzySearchEngine.score("BlueLock", "Blue Lock"))
        assertEquals(100, FuzzySearchEngine.score("blue-lock", "Blue Lock"))
        assertTrue(FuzzySearchEngine.expandSearchQueries("BlueLock").any { it.equals("Blue Lock", ignoreCase = true) })

        // Typo tolerance
        assertTrue(FuzzySearchEngine.matches("Jujitsu Kaisen", "Jujutsu Kaisen"))
        assertTrue(FuzzySearchEngine.matches("Bluelok", "Blue Lock"))
        assertTrue(FuzzySearchEngine.matches("Attak on Titan", "Attack on Titan"))

        // Multi-season extraction & canonical franchise grouping
        assertEquals(2, FranchiseSeasonEngine.extractSeasonNumber("Jujutsu Kaisen Season 2"))
        assertEquals(2, FranchiseSeasonEngine.extractSeasonNumber("Blue Lock S2"))
        assertEquals(4, FranchiseSeasonEngine.extractSeasonNumber("JoJo's Bizarre Adventure Part 4"))
        assertEquals(
            FranchiseSeasonEngine.franchiseKey("Jujutsu Kaisen"),
            FranchiseSeasonEngine.franchiseKey("Jujutsu Kaisen Season 2")
        )
        assertEquals(
            FranchiseSeasonEngine.franchiseKey("Attack on Titan"),
            FranchiseSeasonEngine.franchiseKey("Attack on Titan Final Season")
        )

        // Strict search ranking: default (Anime -> Manga -> Movies/Series)
        assertFalse(SearchRanker.shouldPrioritizeMovies("Blue Lock", "all", hasAnimeMatch = true, hasMovieMatch = true))
        assertTrue(SearchRanker.bucketFor("anime", prioritizeMovies = false) < SearchRanker.bucketFor("manga", prioritizeMovies = false))
        assertTrue(SearchRanker.bucketFor("manga", prioritizeMovies = false) < SearchRanker.bucketFor("movie", prioritizeMovies = false))
        assertTrue(SearchRanker.bucketFor("manga", prioritizeMovies = false) < SearchRanker.bucketFor("series", prioritizeMovies = false))

        // Movies context / explicit movie intent exception (Movies -> Series/Anime -> Manga)
        assertTrue(SearchRanker.shouldPrioritizeMovies("Jujutsu Kaisen", "movies", hasAnimeMatch = true, hasMovieMatch = true))
        assertTrue(SearchRanker.shouldPrioritizeMovies("Jujutsu Kaisen movie", "all", hasAnimeMatch = true, hasMovieMatch = true))
        assertTrue(SearchRanker.bucketFor("movie", prioritizeMovies = true) < SearchRanker.bucketFor("anime", prioritizeMovies = true))
        assertTrue(SearchRanker.bucketFor("anime", prioritizeMovies = true) < SearchRanker.bucketFor("manga", prioritizeMovies = true))
    }

    @Test
    fun trendingLoopBuffer_handlesWrapKeysAndWarmWindow() {
        val poolSize = 48
        assertTrue(TrendingLoopBuffer.isLoopEnabled(poolSize))
        assertFalse(TrendingLoopBuffer.isLoopEnabled(2))

        // Start index is strictly aligned to real item #0 near the middle of the ring buffer
        val start = TrendingLoopBuffer.startIndex(poolSize)
        assertEquals(0, TrendingLoopBuffer.realIndex(start, poolSize))
        assertTrue(start > 4000 && start < 6000)

        // Wrapping 47 -> 0 (forward) and 0 -> 47 (backward) trigger loop indicator; normal steps do not
        assertTrue(TrendingLoopBuffer.didWrapBoundary(start + 47, start + 48, poolSize))
        assertTrue(TrendingLoopBuffer.didWrapBoundary(start, start - 1, poolSize))
        assertFalse(TrendingLoopBuffer.didWrapBoundary(start + 5, start + 6, poolSize))
        assertFalse(TrendingLoopBuffer.didWrapBoundary(start, start, poolSize))

        // Unique composite keys across consecutive loop cycles
        val k1 = TrendingLoopBuffer.compositeKey("all_trending_mix", start, "anilist", "21")
        val k2 = TrendingLoopBuffer.compositeKey("all_trending_mix", start + poolSize, "anilist", "21")
        assertTrue(k1 != k2)

        // Warm pre-cache buffer covers only the first ~14 cards
        assertTrue(TrendingLoopBuffer.isInWarmBuffer(0))
        assertTrue(TrendingLoopBuffer.isInWarmBuffer(13))
        assertFalse(TrendingLoopBuffer.isInWarmBuffer(14))

        // Progress fraction cleanly reaches 1f at item #48 and resets smoothly at #1
        assertEquals(1f, TrendingLoopBuffer.progressFraction(poolSize - 1, poolSize), 0.001f)
        assertTrue(TrendingLoopBuffer.progressFraction(0, poolSize) < 0.05f)
    }
}
