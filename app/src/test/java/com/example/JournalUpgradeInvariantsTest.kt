package com.example

import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.example.ai.RecapEntityCache
import com.example.ai.RecapEntityChip
import com.example.data.local.EpisodeRecapPageEntity
import com.example.data.local.FinalePersonalLog
import com.example.data.local.InternalJournalNotes
import com.example.data.local.NotePageEntity
import com.example.data.local.SeasonUnitEntity
import com.example.data.media.AdaptiveArtworkTint
import com.example.data.media.AdaptiveImagePolicy
import com.example.data.media.ArtworkPaletteExtractor
import com.example.data.media.AssetSlotKind
import com.example.data.media.EffectiveImageTier
import com.example.data.remote.AniListClient
import com.example.data.remote.UnifiedCastMember
import com.example.ui.components.resolveSafeCastMemberForEntity
import com.example.ui.components.shouldShowJournalLastPage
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
class JournalUpgradeInvariantsTest {

    @Test
    fun `EP_STILL TMDB sizing strictly uses w300 or original`() {
        val path = "/abc123.jpg"
        val saver = AdaptiveImagePolicy.buildTmdbImageUrlForSlot(path, EffectiveImageTier.SAVER, AssetSlotKind.EP_STILL)
        val hd = AdaptiveImagePolicy.buildTmdbImageUrlForSlot(path, EffectiveImageTier.BALANCED_HD, AssetSlotKind.EP_STILL)
        val fourK = AdaptiveImagePolicy.buildTmdbImageUrlForSlot(path, EffectiveImageTier.HIGH_4K, AssetSlotKind.EP_STILL)

        assertTrue("Expected w300 for SAVER, got $saver", saver!!.contains("/t/p/w300/abc123.jpg"))
        assertTrue("Expected w300 for BALANCED_HD, got $hd", hd!!.contains("/t/p/w300/abc123.jpg"))
        assertTrue("Expected original for HIGH_4K, got $fourK", fourK!!.contains("/t/p/original/abc123.jpg"))

        listOf(saver, hd, fourK).forEach { url ->
            assertFalse("Forbidden still size token in $url", url.contains("/w500/") || url.contains("/w780/") || url.contains("/w1280/"))
        }
    }

    @Test
    fun `AniList streamingEpisodes regex parses multi-digit episodes accurately`() {
        assertEquals(1 to "Beginning", AniListClient.parseStreamingEpisodeTitle("Episode 1 - Beginning"))
        assertEquals(10 to "Turning Point", AniListClient.parseStreamingEpisodeTitle("Episode 10 - Turning Point"))
        assertEquals(12 to "The Final Door", AniListClient.parseStreamingEpisodeTitle("Episode 12 - The Final Door"))
        assertEquals(3 to "Awakening", AniListClient.parseStreamingEpisodeTitle("Ep. 03 - Awakening"))
        assertEquals(104 to "Skyward", AniListClient.parseStreamingEpisodeTitle("104 - Skyward"))
    }

    @Test
    fun `RecapEntityCache decodes legacy v3 and additive rich fields safely`() {
        val legacyJson = """
            [
              {"name":"Frieren","statusLine":"Leaving the capital","entityType":"CHARACTER","roleBadge":"Lead","episodeRoleSummary":["Visits Himmel's statue"]}
            ]
        """.trimIndent()
        val legacy = RecapEntityCache.getOrDecode("work1|s01|en|1|100", legacyJson)
        assertEquals(1, legacy.size)
        assertEquals("Frieren", legacy[0].name)
        assertEquals("MAIN", legacy[0].importance)
        assertFalse(legacy[0].isNew)
        assertEquals(listOf("Visits Himmel's statue"), legacy[0].episodeRoleSummary)

        val richChip = RecapEntityChip(
            name = "Stark",
            statusLine = "Joining the party",
            roleBadge = "Support",
            episodeRoleSummary = listOf("Defeats the Solar Dragon"),
            importance = "KEY",
            isNew = true,
            archetype = "Vanguard",
            connections = listOf("Frieren", "Fern"),
            statusAfter = "Sworn companion",
            standout = "Stood his ground alone",
            actTags = listOf("Act II")
        )
        val encoded = RecapEntityCache.encodeArray(listOf(richChip))
        val decoded = RecapEntityCache.getOrDecode("work1|s01|en|6|200", encoded)
        assertEquals(1, decoded.size)
        assertEquals("KEY", decoded[0].importance)
        assertTrue(decoded[0].isNew)
        assertEquals("Vanguard", decoded[0].archetype)
        assertEquals(listOf("Frieren", "Fern"), decoded[0].connections)
        assertEquals("Sworn companion", decoded[0].statusAfter)
        assertEquals("Stood his ground alone", decoded[0].standout)
        assertEquals(listOf("Act II"), decoded[0].actTags)
        // Reusing episodeRoleSummary (no duplicate actions array)
        assertFalse(encoded.contains("\"actions\""))
    }

    @Test
    fun `ArtworkPaletteExtractor clamps vivid colors and falls back on grayscale`() {
        val vividCyan = ArtworkPaletteExtractor.clampToObsidianTint(hueDeg = 190f, rawSaturation = 1.0f, rawLuminance = 0.5f)
        assertFalse(vividCyan.isMonochromeFallback)
        val accentHsl = FloatArray(3)
        ColorUtils.colorToHSL(vividCyan.accentHighlight.toArgb(), accentHsl)
        assertTrue("Accent sat out of range: ${accentHsl[1]}", accentHsl[1] in 0.27f..0.49f)
        assertTrue("Accent lum out of range: ${accentHsl[2]}", accentHsl[2] in 0.63f..0.75f)

        val grayPixels = IntArray(64 * 36) { AndroidColor.rgb(120, 120, 120) }
        val fallback = ArtworkPaletteExtractor.extractFromPixels(grayPixels)
        assertTrue(fallback.isMonochromeFallback)
        assertEquals(AdaptiveArtworkTint.DefaultObsidianGold.accentHighlight, fallback.accentHighlight)
    }

    @Test
    fun `InternalJournalNotes isolates reserved prefix and round-trips FinalePersonalLog`() {
        val manual = NotePageEntity(
            id = "m1", itemId = "w1", pageIndex = 0, text = "User note",
            updatedAt = 1L, isAutoGenerated = false, language = "en",
            coveredFromEp = null, coveredToEp = null, isPartial = false, highlightsJson = null
        )
        val log = FinalePersonalLog(
            overallRating10 = 9,
            moodTag = "Peak",
            favoriteMoment = "Ep 10 finale battle",
            finalReview = "Unforgettable pacing.",
            updatedAtMs = 42L
        )
        val finaleEntity = InternalJournalNotes.buildFinaleLogEntity("w1", "s01", log, nowMs = 42L)
        val aiEntity = InternalJournalNotes.buildFinaleAiSummaryEntity("w1", "s01", "en_sf", "Safe wrap.", nowMs = 50L)
        val deepDiveEntity = InternalJournalNotes.buildDeepDiveEntity("w1", "s01", 4, "en", "Fern", "Calm resolve.", nowMs = 60L)

        val visible = InternalJournalNotes.filterUserVisibleNotes(listOf(manual, finaleEntity, aiEntity, deepDiveEntity))
        assertEquals(listOf(manual), visible)
        assertTrue(finaleEntity.pageIndex <= -10_000)
        assertTrue(aiEntity.isAutoGenerated)
        assertTrue(deepDiveEntity.isAutoGenerated)

        val parsed = InternalJournalNotes.parseFinaleLog(finaleEntity)
        assertEquals(9, parsed.overallRating10)
        assertEquals("Peak", parsed.moodTag)
        assertEquals("Ep 10 finale battle", parsed.favoriteMoment)
        assertEquals("Unforgettable pacing.", parsed.finalReview)
    }

    @Test
    fun `resolveSafeCastMemberForEntity matches both AniList character and TMDB role`() {
        val tmdbCast = listOf(
            UnifiedCastMember(name = "Lee Jung-jae", role = "Seong Gi-hun", imageUrl = "/gi.jpg"),
            UnifiedCastMember(name = "Park Hae-soo", role = "Cho Sang-woo / Player 218", imageUrl = "/sw.jpg")
        )
        val chip = RecapEntityChip(name = "Seong Gi-hun", statusLine = "Enters the game")
        val matched = resolveSafeCastMemberForEntity(chip, tmdbCast)
        assertNotNull(matched)
        assertEquals("Lee Jung-jae", matched!!.name)

        val splitChip = RecapEntityChip(name = "Cho Sang-woo", statusLine = "Strategist")
        val splitMatched = resolveSafeCastMemberForEntity(splitChip, tmdbCast)
        assertNotNull(splitMatched)
        assertEquals("Park Hae-soo", splitMatched!!.name)

        assertNull(resolveSafeCastMemberForEntity(RecapEntityChip("Unknown", ""), tmdbCast))
    }

    @Test
    fun `shouldShowJournalLastPage soft-hides on progress rollback`() {
        val unit = SeasonUnitEntity(
            unitId = "u1", parentWorkId = "w1", providerId = "1",
            seasonNumber = 1, totalEpisodes = 12, unitStatus = "watching"
        )
        val dummyPage = EpisodeRecapPageEntity(
            workId = "w1", unitId = "u1", storageKey = "en",
            pageUnitNumber = 12, displayLabel = "Ep 12", generationId = 1, updatedAt = 1L,
            hookTitle = "Finale", prevBridge = "", pulseLinesJson = "[]",
            beatsJson = "[]", entitiesJson = "[]", nextUpHook = "",
            isMajorTwist = false, mediaRefId = null
        )
        assertTrue(shouldShowJournalLastPage("anime", unit, listOf(dummyPage), currentProgress = 12))
        assertFalse(shouldShowJournalLastPage("anime", unit, listOf(dummyPage), currentProgress = 11))
        assertTrue(shouldShowJournalLastPage("movie", unit.copy(unitStatus = "completed"), listOf(dummyPage), currentProgress = 1))
        assertFalse(shouldShowJournalLastPage("movie", unit.copy(unitStatus = "watchlist"), listOf(dummyPage), currentProgress = 0))
        assertTrue(shouldShowJournalLastPage("manga", unit, listOf(dummyPage), currentProgress = 5))
        assertFalse(shouldShowJournalLastPage("manga", unit, listOf(dummyPage), currentProgress = 0))
    }
}
