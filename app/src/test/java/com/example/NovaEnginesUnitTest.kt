package com.example

import androidx.compose.ui.graphics.Color
import com.example.data.local.BackupEngine
import com.example.data.local.BackupParseResult
import com.example.data.local.MediaItemEntity
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.FuzzySearchEngine
import com.example.domain.NovaTextUtils
import com.example.domain.StatusAutomationEngine
import com.example.domain.TrackingEngine
import com.example.ui.design.ChameleonColor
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
        assertEquals("drama_asian", kdrama.subtype)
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
        val item = MediaItemEntity(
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
            items = listOf(item),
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
        assertEquals(1, valid.payload.items.size)
        assertEquals(100, valid.payload.items.first().episode)

        // Merge keeps newer UTC progress
        val older = item.copy(episode = 50, lastProgressAt = 1500L)
        assertEquals(100, BackupEngine.mergeItem(older, item).episode)
        assertEquals(100, BackupEngine.mergeItem(item, older).episode)

        // Corrupt JSON rejected gracefully
        val bad = BackupEngine.parseAndValidate("not valid json {{{")
        assertTrue(bad is BackupParseResult.Invalid)
    }
}
