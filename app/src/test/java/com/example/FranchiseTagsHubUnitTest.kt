package com.example

import com.example.data.local.ItemTagEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.TagEntity
import com.example.domain.CanonicalGenreNormalizer
import com.example.domain.EmblemKind
import com.example.domain.FranchiseTagHubBuilder
import com.example.domain.SmartIdentityEngine
import com.example.domain.SmartTagFilterEngine
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryOrderBlueprint
import com.example.domain.BlueprintNode
import com.example.domain.StoryCanonClass
import com.example.domain.TagFilterMode
import com.example.domain.TagSortOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class FranchiseTagsHubUnitTest {

    @Test
    fun canonicalGenreNormalizer_splitsCompoundsMergesSynonymsAndFiltersFormats() {
        assertEquals(listOf("Sci-Fi"), CanonicalGenreNormalizer.expandAndNormalizeTagName("Science Fiction"))
        assertEquals(listOf("Sci-Fi"), CanonicalGenreNormalizer.expandAndNormalizeTagName("Sci-fi"))
        assertEquals(listOf("Sci-Fi", "Fantasy"), CanonicalGenreNormalizer.expandAndNormalizeTagName("Sci-Fi & Fantasy"))
        assertEquals(listOf("Action", "Adventure"), CanonicalGenreNormalizer.expandAndNormalizeTagName("Action & Adventure"))
        assertEquals(listOf("War", "Politics"), CanonicalGenreNormalizer.expandAndNormalizeTagName("War & Politics"))
        assertTrue(CanonicalGenreNormalizer.expandAndNormalizeTagName("Cinema").isEmpty())
        assertTrue(CanonicalGenreNormalizer.expandAndNormalizeTagName("Series").isEmpty())

        val normalized = CanonicalGenreNormalizer.normalizeGenres(
            listOf("Sci-fi", "Science Fiction", "Sci-Fi & Fantasy", "Action & Adventure", "Action", "Cinema", "Series")
        )
        assertEquals(listOf("Sci-Fi", "Fantasy", "Action", "Adventure"), normalized)

        assertTrue(CanonicalGenreNormalizer.isFormatTagName("Cinema"))
        assertTrue(CanonicalGenreNormalizer.isFormatTagName("Series"))
        assertTrue(CanonicalGenreNormalizer.isLegacyNicknameTag("Multiverse"))
        assertTrue(CanonicalGenreNormalizer.isLegacyNicknameTag("Hidden Leaf"))
        assertFalse(CanonicalGenreNormalizer.isLegacyNicknameTag("Cyberpunk"))
        assertFalse(CanonicalGenreNormalizer.isFormatTagName("Thriller"))
    }

    @Test
    fun smartIdentityEngine_usesOfficialFranchiseNamesAndCanonicalGenres() {
        val mcuCatalog = StoryBlueprintCatalog(
            version = 3,
            blueprints = listOf(
                StoryOrderBlueprint(
                    key = "mcu",
                    name = "Marvel Cinematic Universe",
                    providerScope = "tmdb",
                    matchProviderKeys = setOf("tmdb:213375", "tmdb:299534"),
                    matchTitleKeywords = listOf("Avengers", "VisionQuest"),
                    nodes = listOf(
                        BlueprintNode(
                            source = "tmdb",
                            providerId = "213375",
                            mediaType = "series",
                            title = "VisionQuest",
                            format = "TV",
                            phase = "Phase 6",
                            canonClass = StoryCanonClass.CANON
                        )
                    )
                )
            )
        )

        val vq = SmartIdentityEngine.resolve(
            title = "VisionQuest",
            genres = listOf("Sci-Fi & Fantasy", "Action & Adventure", "Drama"),
            mediaType = "series",
            blueprintCatalog = mcuCatalog,
            source = "tmdb",
            providerId = "213375"
        )
        assertEquals("mcu", vq.franchiseKey)
        assertEquals("Marvel Cinematic Universe", vq.franchiseName)
        assertEquals("Marvel Cinematic Universe", vq.primaryTagName)
        assertEquals(EmblemKind.DELTA_SHIELD, vq.emblem)
        assertFalse("Must never emit legacy Multiverse nickname", vq.autoTagNames.contains("Multiverse"))
        assertEquals(listOf("Sci-Fi", "Fantasy", "Action", "Adventure"), vq.autoTagNames)

        val dc = SmartIdentityEngine.resolve(title = "The Batman", genres = listOf("Crime", "Mystery"))
        assertEquals("DC Universe", dc.franchiseName)

        val jw = SmartIdentityEngine.resolve(title = "John Wick: Chapter 4", genres = listOf("Action", "Thriller"))
        assertEquals("John Wick", jw.franchiseName)

        val hp = SmartIdentityEngine.resolve(title = "Harry Potter and the Chamber of Secrets", genres = listOf("Fantasy"))
        assertEquals("Wizarding World", hp.franchiseName)
    }

    @Test
    fun franchiseTagHubBuilder_separatesFranchisesFromPersonalVaultAndDeduplicatesCounts() {
        val catalog = StoryBlueprintCatalog(
            version = 3,
            blueprints = listOf(
                StoryOrderBlueprint(
                    key = "mcu",
                    name = "Marvel Cinematic Universe",
                    providerScope = "tmdb",
                    matchProviderKeys = setOf("tmdb:299534", "tmdb:213375"),
                    matchTitleKeywords = listOf("Avengers", "VisionQuest"),
                    nodes = emptyList()
                )
            )
        )

        val endgame = MediaItemEntity(
            id = "m1", source = "tmdb", providerId = "299534", mediaType = "movie",
            title = "Avengers: Endgame", titleNorm = "avengers endgame", status = "completed",
            genresJson = """["Action","Adventure","Science Fiction"]""",
            createdAt = 1L, updatedAt = 1L, lastProgressAt = 1L
        )
        val visionQuest = MediaItemEntity(
            id = "m2", source = "tmdb", providerId = "213375", mediaType = "series",
            title = "VisionQuest", titleNorm = "visionquest", status = "watchlist",
            genresJson = """["Sci-Fi & Fantasy","Action & Adventure"]""",
            createdAt = 2L, updatedAt = 2L, lastProgressAt = 2L
        )
        val soloMovie = MediaItemEntity(
            id = "p1", source = "tmdb", providerId = "157336", mediaType = "movie",
            title = "Interstellar", titleNorm = "interstellar", status = "completed",
            genresJson = """["Science Fiction","Drama"]""",
            createdAt = 3L, updatedAt = 3L, lastProgressAt = 3L
        )

        val tAction = TagEntity("t-act", "Action", "#4DE3FF", 1L)
        val tSciFi = TagEntity("t-sf", "Sci-Fi", "#8B6CFF", 1L)
        val tDrama = TagEntity("t-dr", "Drama", "#F5C451", 1L)
        val tCinema = TagEntity("t-cin", "Cinema", "#5FE3A1", 1L) // legacy format tag
        val tMulti = TagEntity("t-mul", "Multiverse", "#FF4252", 1L) // legacy nickname tag

        val itemTags = listOf(
            ItemTagEntity("m1", "t-act"),
            ItemTagEntity("m1", "t-sf"),
            ItemTagEntity("m1", "t-cin"),
            ItemTagEntity("m1", "t-mul"),
            ItemTagEntity("m2", "t-act"),
            ItemTagEntity("m2", "t-sf"),
            ItemTagEntity("p1", "t-sf"),
            ItemTagEntity("p1", "t-dr")
        )

        val model = FranchiseTagHubBuilder.build(
            allItems = listOf(endgame, visionQuest, soloMovie),
            allTags = listOf(tAction, tSciFi, tDrama, tCinema, tMulti),
            itemTags = itemTags,
            blueprintCatalog = catalog
        )

        // MCU promoted to hub with official name and exact unified counts
        assertEquals(1, model.franchiseHubs.size)
        val mcuHub = model.franchiseHubs.first()
        assertEquals("Marvel Cinematic Universe", mcuHub.franchiseName)
        assertEquals(2, mcuHub.totalCount)
        assertEquals(1, mcuHub.completedCount)
        assertEquals(mapOf("movie" to 1, "series" to 1), mcuHub.formatCounts)
        assertEquals(listOf("Action", "Sci-Fi"), mcuHub.subTags.map { it.first.name })

        // Standalone Interstellar stays in Personal Vault, never turned into a hub
        assertEquals(listOf("p1"), model.personalItems.map { it.id })

        // Global clean tag cloud excludes format labels & legacy nicknames
        val cloudNames = model.studioGenreCustomTags.map { it.first.name }.toSet()
        assertFalse("Cinema" in cloudNames)
        assertFalse("Multiverse" in cloudNames)
        assertEquals(setOf("Action", "Drama", "Sci-Fi"), cloudNames)

        // Format filter works cleanly inside MCU hub
        val mcuMoviesOnly = SmartTagFilterEngine.filterAndSort(
            allItems = mcuHub.items,
            allTags = mcuHub.subTags.map { it.first },
            itemTags = itemTags,
            selectedTagIds = setOf("t-sf"),
            mode = TagFilterMode.AND,
            sort = TagSortOption.TITLE,
            mediaTypeFilter = "movie"
        )
        assertEquals(listOf("m1"), mcuMoviesOnly.matchingItems.map { it.id })

        // Personal scope counts only standalone items (Sci-Fi = 1, Action = 0, Drama = 1)
        val personalCounts = SmartTagFilterEngine.filterAndSort(
            allItems = model.personalItems,
            allTags = model.studioGenreCustomTags.map { it.first },
            itemTags = itemTags,
            selectedTagIds = emptySet(),
            mode = TagFilterMode.AND,
            sort = TagSortOption.RECENT
        ).dynamicCountsByTagId
        assertEquals(1, personalCounts["t-sf"])
        assertEquals(1, personalCounts["t-dr"])
        assertEquals(0, personalCounts["t-act"])
    }
}
