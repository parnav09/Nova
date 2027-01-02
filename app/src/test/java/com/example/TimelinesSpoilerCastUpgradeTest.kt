package com.example

import com.example.data.local.BackupEngine
import com.example.data.remote.UnifiedCastMember
import com.example.domain.BlueprintNode
import com.example.domain.CanonMode
import com.example.domain.CastPortraitGate
import com.example.domain.IdentityIntegrityGate
import com.example.domain.SpoilerTeaserEngine
import com.example.domain.SpoilerTeaserResult
import com.example.domain.StoryCanonClass
import com.example.domain.StoryOrderBlueprint
import com.example.domain.StoryTimelineEngine
import com.example.domain.TimelineContentCategory
import com.example.domain.TimelineContentClassifier
import com.example.domain.TimelineContentFilter
import com.example.domain.TimelineMediaProfile
import com.example.domain.TimelineOrderMode
import com.example.ui.components.SpoilerShieldState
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
@Config(manifest = Config.NONE)
class TimelinesSpoilerCastUpgradeTest {

    @Test
    fun timelineContentFilter_defaultsAndJsonRoundTrip() {
        val def = TimelineContentFilter.DEFAULT
        assertTrue(def.includeSeries)
        assertTrue(def.includeMovies)
        assertTrue(def.includeMainStory)
        assertFalse(def.includeFillers)
        assertFalse(def.includeOva)
        assertFalse(def.includeOna)
        assertFalse(def.includeSpecials)
        assertFalse(def.includeShorts)
        assertFalse(def.includeOneShots)
        assertFalse(def.includeSideStories)
        assertFalse(def.includeSpinoffs)

        val custom = def
            .withToggle(TimelineContentCategory.OVA, true)
            .withToggle(TimelineContentCategory.SPECIALS, true)
            .withToggle(TimelineContentCategory.MOVIES, false)

        val encoded = TimelineContentFilter.encodeMap(mapOf("naruto" to custom))
        val decoded = TimelineContentFilter.decodeMap(encoded)
        assertEquals(custom, decoded["naruto"])
        assertTrue(decoded["naruto"]!!.isCustomizedFor(TimelineMediaProfile.ANIME))
        assertEquals(2, decoded["naruto"]!!.enabledOptionalCount(TimelineMediaProfile.ANIME))

        // Confirm BackupEngine v2 automatically includes the new settings key
        assertTrue(BackupEngine.isExportableSettingKey("timeline_content_filters_json"))
    }

    @Test
    fun timelineContentClassifier_mediaTypeAwareMenus() {
        val (animeCore, animeOpt) = TimelineContentClassifier.menuOptionsFor(TimelineMediaProfile.ANIME)
        assertEquals(listOf(TimelineContentCategory.SERIES, TimelineContentCategory.MOVIES), animeCore)
        assertEquals(
            listOf(
                TimelineContentCategory.FILLERS,
                TimelineContentCategory.OVA,
                TimelineContentCategory.ONA,
                TimelineContentCategory.SPECIALS,
                TimelineContentCategory.RECAPS
            ),
            animeOpt
        )

        val (kdramaCore, kdramaOpt) = TimelineContentClassifier.menuOptionsFor(TimelineMediaProfile.K_DRAMA)
        assertEquals(listOf(TimelineContentCategory.SERIES, TimelineContentCategory.MOVIES), kdramaCore)
        assertFalse(TimelineContentCategory.FILLERS in kdramaOpt)
        assertFalse(TimelineContentCategory.OVA in kdramaOpt)
        assertFalse(TimelineContentCategory.ONA in kdramaOpt)

        val (mangaCore, mangaOpt) = TimelineContentClassifier.menuOptionsFor(TimelineMediaProfile.MANGA)
        assertEquals(listOf(TimelineContentCategory.MAIN_STORY), mangaCore)
        assertEquals(
            listOf(
                TimelineContentCategory.ONE_SHOTS,
                TimelineContentCategory.SIDE_STORIES,
                TimelineContentCategory.SPINOFFS,
                TimelineContentCategory.LIGHT_NOVELS,
                TimelineContentCategory.FANBOOKS,
                TimelineContentCategory.BONUS_EXTRAS
            ),
            mangaOpt
        )
        assertFalse(TimelineContentCategory.FILLERS in mangaOpt)
        assertFalse(TimelineContentCategory.OVA in mangaOpt)
    }

    @Test
    fun timelineContentClassifier_exactBadgesAndNeverMisTagsCanon() {
        // Canon mainline TV & Movie stay cleanly untagged
        assertNull(
            TimelineContentClassifier.verifiedExtraBadgeLabel(
                format = "TV",
                mediaType = "anime",
                canonClass = StoryCanonClass.CANON,
                title = "Attack on Titan Season 2"
            )
        )
        assertNull(
            TimelineContentClassifier.verifiedExtraBadgeLabel(
                format = "MOVIE",
                mediaType = "movie",
                canonClass = StoryCanonClass.CANON,
                title = "Avengers: Endgame"
            )
        )

        // Exact extra labels
        assertEquals(
            "FILLER",
            TimelineContentClassifier.verifiedExtraBadgeLabel("TV", "anime", StoryCanonClass.FILLER, "Naruto Filler Arc")
        )
        assertEquals(
            "ANIME CANON",
            TimelineContentClassifier.verifiedExtraBadgeLabel("TV", "anime", StoryCanonClass.ANIME_CANON, "Boruto Arc")
        )
        assertEquals(
            "OVA",
            TimelineContentClassifier.verifiedExtraBadgeLabel("OVA", "anime", StoryCanonClass.CANON, "Naruto OVA")
        )
        assertEquals(
            "ONA",
            TimelineContentClassifier.verifiedExtraBadgeLabel("ONA", "anime", StoryCanonClass.CANON, "Star Wars Visions")
        )
        assertEquals(
            "RECAP",
            TimelineContentClassifier.verifiedExtraBadgeLabel("SPECIAL", "anime", StoryCanonClass.CANON, "Episode 10 Recap")
        )
        assertEquals(
            "ONE-SHOT",
            TimelineContentClassifier.verifiedExtraBadgeLabel("ONE_SHOT", "manga", StoryCanonClass.CANON, "Pilot Chapter")
        )
        assertEquals(
            "SIDE STORY",
            TimelineContentClassifier.verifiedExtraBadgeLabel("MANGA", "manga", StoryCanonClass.CANON, "Gaiden Story", "SIDE_STORY")
        )
    }

    @Test
    fun identityIntegrityGate_verifiesTimelineExtrasStrictly() {
        assertTrue(
            IdentityIntegrityGate.verifyTimelineExtra(
                franchiseName = "Attack on Titan",
                expectedMediaFamily = "video",
                candidateTitle = "Attack on Titan: No Regrets OVA",
                candidateFormat = "OVA",
                candidateMediaType = "anime",
                candidateEpisodeCount = 2,
                explicitBlueprintMember = false
            ).isVerified
        )
        // Reject impossible OVA episode count
        assertFalse(
            IdentityIntegrityGate.verifyTimelineExtra(
                franchiseName = "Attack on Titan",
                expectedMediaFamily = "video",
                candidateTitle = "Attack on Titan Special",
                candidateFormat = "OVA",
                candidateMediaType = "anime",
                candidateEpisodeCount = 200,
                explicitBlueprintMember = false
            ).isVerified
        )
        // Reject manga↔video mix-up
        assertFalse(
            IdentityIntegrityGate.verifyTimelineExtra(
                franchiseName = "Bleach",
                expectedMediaFamily = "video",
                candidateTitle = "Bleach One-Shot",
                candidateFormat = "ONE_SHOT",
                candidateMediaType = "manga",
                candidateEpisodeCount = 1,
                explicitBlueprintMember = false
            ).isVerified
        )
        // Reject unrelated franchise on non-blueprint live graph
        assertFalse(
            IdentityIntegrityGate.verifyTimelineExtra(
                franchiseName = "Naruto",
                expectedMediaFamily = "video",
                candidateTitle = "One Piece: Episode of Nami",
                candidateFormat = "SPECIAL",
                candidateMediaType = "anime",
                candidateEpisodeCount = 1,
                explicitBlueprintMember = false
            ).isVerified
        )
    }

    @Test
    fun spoilerShieldState_requiresFixedTenTapsAndRecordsImpacts() {
        var state = SpoilerShieldState()
        assertEquals(10, state.requiredTaps)
        assertFalse(state.isShattered)
        repeat(9) { i ->
            state = state.registerTap(0.2f + i * 0.05f, 0.5f)
            assertFalse("Should remain locked at tap ${i + 1}", state.isShattered)
            assertEquals(i + 1, state.impactHistory.size)
        }
        state = state.registerTap(0.75f, 0.4f)
        assertTrue(state.isShattered)
        assertEquals(10, state.impactHistory.size)
        assertEquals(0, state.tapsRemaining)

        // Extra taps after shatter are ignored
        val afterExtra = state.registerTap(0.1f, 0.1f)
        assertEquals(10, afterExtra.tapCount)
        assertEquals(10, afterExtra.impactHistory.size)
    }

    @Test
    fun spoilerTeaserEngine_scopesSeasonAndFiltersTwists() {
        val raw = "A fragile alliance forms inside the walled district as buried clues surface. " +
            "In Season 3 the real villain is revealed to be the commander. " +
            "By the end the mentor dies during the final battle. " +
            "Every unspoken pact now carries a high price beneath the calm surface."

        val result = SpoilerTeaserEngine.distill(
            title = "Shadow Keep Season 2",
            mediaType = "anime",
            rawSynopsis = raw,
            source = "anilist",
            providerId = "9999",
            explicitSeason = 2,
            genres = listOf("Mystery", "Thriller")
        )

        assertEquals("Season 2", result.scopeLabel)
        assertFalse(result.hookText.contains("Season 3", ignoreCase = true))
        assertFalse(result.hookText.contains("dies", ignoreCase = true))
        assertFalse(result.hookText.contains("real villain", ignoreCase = true))
        assertTrue(result.highlightedPhrases.size in 1..2)
        result.highlightedPhrases.forEach { phrase ->
            assertTrue("Highlight '$phrase' must appear verbatim", result.hookText.contains(phrase, ignoreCase = true))
        }

        // JSON cache round-trip
        val restored = SpoilerTeaserResult.fromJson(result.toJson())
        assertNotNull(restored)
        assertEquals(result.hookText, restored!!.hookText)
        assertEquals(result.scopeLabel, restored.scopeLabel)
    }

    @Test
    fun castPortraitGate_rejectsPlaceholdersDeduplicatesAndOrders() {
        assertFalse(CastPortraitGate.isValidPortraitUrl("https://s4.anilist.co/file/anilistcdn/character/large/default.jpg"))
        assertFalse(CastPortraitGate.isValidPortraitUrl("https://example.com/no_image.png"))
        assertFalse(CastPortraitGate.isValidPortraitUrl(null))
        assertTrue(CastPortraitGate.isValidPortraitUrl("https://s4.anilist.co/file/anilistcdn/character/large/b1234-abc.png"))
        assertTrue(CastPortraitGate.isValidPortraitUrl("https://image.tmdb.org/t/p/w780/profile.jpg"))

        assertEquals("LL", CastPortraitGate.monogramInitials("Levi   Ackerman").take(1) + CastPortraitGate.monogramInitials("Luffy").take(1))
        assertEquals("NR", CastPortraitGate.monogramInitials("Naruto  Rasen"))
        assertEquals("L", CastPortraitGate.monogramInitials("L"))

        val raw = listOf(
            UnifiedCastMember("Minor Extra", "Guard", null, id = "c3", roleCategory = "CAST", order = 5),
            UnifiedCastMember("Naruto Uzumaki", "Protagonist", "https://s4.anilist.co/file/anilistcdn/character/medium/default.jpg", id = "c1", roleCategory = "MAIN", order = 1),
            UnifiedCastMember("Naruto Uzumaki", "Protagonist", "https://s4.anilist.co/file/anilistcdn/character/large/b1-xyz.png", id = "c1", secondaryLabel = "VA: Junko Takeuchi", roleCategory = "MAIN", order = 1),
            UnifiedCastMember("Sasuke Uchiha", "Rival", "https://s4.anilist.co/file/anilistcdn/character/large/b2-xyz.png", id = "c2", roleCategory = "SUPPORTING", order = 2)
        )

        val ranked = CastPortraitGate.verifyAndRankCast(raw, "anime")
        assertEquals(3, ranked.size)
        assertEquals("Naruto Uzumaki", ranked[0].name)
        assertEquals("https://s4.anilist.co/file/anilistcdn/character/large/b1-xyz.png", ranked[0].imageUrl)
        assertEquals("VA: Junko Takeuchi", ranked[0].secondaryLabel)
        assertEquals("Sasuke Uchiha", ranked[1].name)
        assertNull(ranked[2].imageUrl)
    }

    @Test
    fun spoilerTeaser_wordBoundariesAllSpoilerFallbackAndMangaScope() {
        val noFalseHighlight = SpoilerTeaserEngine.extractHighlights(
            hookText = "A fateful impact echoes between two silent rivals.",
            title = "Rivals"
        )
        assertFalse("Should not match 'bet' inside 'between'", noFalseHighlight.any { it.equals("bet", true) })
        assertFalse("Should not match 'pact' inside 'impact'", noFalseHighlight.any { it.equals("pact", true) })
        assertFalse("Should not match 'fate' inside 'fateful'", noFalseHighlight.any { it.equals("fate", true) })

        val allSpoilerRaw = "The hero dies in the final battle. The mentor betrays everyone in the end."
        val safeResult = SpoilerTeaserEngine.distill(
            title = "Blade Chronicle",
            mediaType = "manga",
            rawSynopsis = allSpoilerRaw,
            genres = listOf("Action", "Drama")
        )
        assertEquals("Manga", safeResult.scopeLabel)
        assertFalse("Must never leak twist sentence", safeResult.hookText.contains("dies", ignoreCase = true))
        assertFalse("Must never leak betrayal sentence", safeResult.hookText.contains("betrays", ignoreCase = true))
        assertTrue(safeResult.hookText.isNotBlank())

        assertEquals("Story", SpoilerTeaserEngine.scopeLabelFor("light_novel", "Arc One"))
    }

    @Test
    fun timelineContentFilter_optionalOverrideAndOptionalEmptyStates() {
        val (_, animeFilteredOpt) = TimelineContentClassifier.menuOptionsFor(
            profile = TimelineMediaProfile.ANIME,
            optionalOverride = setOf(TimelineContentCategory.FILLERS, TimelineContentCategory.OVA)
        )
        assertEquals(
            listOf(
                TimelineContentCategory.FILLERS,
                TimelineContentCategory.OVA,
                TimelineContentCategory.ONA,
                TimelineContentCategory.SPECIALS,
                TimelineContentCategory.RECAPS
            ),
            animeFilteredOpt
        )

        assertEquals(
            "No ova in this timeline",
            TimelineContentClassifier.emptyStateMessage(
                TimelineContentFilter(includeSeries = false, includeMovies = false, includeOva = true),
                TimelineMediaProfile.ANIME
            )
        )
        assertEquals(
            "No specials in this timeline",
            TimelineContentClassifier.emptyStateMessage(
                TimelineContentFilter(includeSeries = false, includeMovies = false, includeSpecials = true),
                TimelineMediaProfile.LIVE_ACTION_SERIES
            )
        )
        assertEquals(
            "All categories are hidden",
            TimelineContentClassifier.emptyStateMessage(
                TimelineContentFilter(includeSeries = false, includeMovies = true),
                TimelineMediaProfile.LIVE_ACTION_SERIES
            )
        )
    }

    @Test
    fun releaseOrder_appliesContentFilterOnBlueprint() {
        val blueprint = StoryOrderBlueprint(
            key = "release_filter_test",
            name = "Filter Test",
            providerScope = "anilist",
            nodes = listOf(
                BlueprintNode(
                    source = "anilist",
                    providerId = "1",
                    mediaType = "anime",
                    title = "Main TV",
                    format = "TV",
                    releaseDate = "2020-01-01",
                    canonClass = StoryCanonClass.CANON
                ),
                BlueprintNode(
                    source = "anilist",
                    providerId = "2",
                    mediaType = "movie",
                    title = "Test Movie",
                    format = "MOVIE",
                    releaseDate = "2021-01-01",
                    canonClass = StoryCanonClass.CANON
                ),
                BlueprintNode(
                    source = "anilist",
                    providerId = "3",
                    mediaType = "anime",
                    title = "Test OVA",
                    format = "OVA",
                    releaseDate = "2022-01-01",
                    canonClass = StoryCanonClass.CANON
                )
            )
        )
        val moviesHidden = StoryTimelineEngine.resolveFromBlueprint(
            blueprint = blueprint,
            liveByKey = emptyMap(),
            vaultItems = emptyList(),
            orderMode = TimelineOrderMode.RELEASE_ORDER,
            canonMode = CanonMode.CANON_ONLY,
            currentDetailKey = null,
            contentFilter = TimelineContentFilter(includeSeries = true, includeMovies = false, includeOva = true)
        )
        val titles = moviesHidden.nodes.map { it.title }
        assertTrue(titles.contains("Main TV"))
        assertTrue(titles.contains("Test OVA"))
        assertFalse("Movies must be filtered out in RELEASE_ORDER too", titles.contains("Test Movie"))
    }
}
