package com.example

import com.example.data.local.VaultWorkView
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.BlueprintCatalogParser
import com.example.domain.SearchTierGrouper
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.UniversalSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class SearchTierAndAliasUnitTest {

    private fun loadBundledCatalog(): StoryBlueprintCatalog {
        val candidates = listOf(
            File("src/main/assets/timeline_blueprints.json"),
            File("app/src/main/assets/timeline_blueprints.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate timeline_blueprints.json")
        return BlueprintCatalogParser.parseCatalog(file.readText())
    }

    private fun sampleVaultItem(source: String, providerId: String, title: String) = VaultWorkView.create(
        id = "${source}_$providerId",
        source = source,
        providerId = providerId,
        mediaType = "anime",
        title = title,
        titleNorm = title.lowercase(),
        status = "watching",
        createdAt = 1L,
        updatedAt = 1L,
        lastProgressAt = 1L
    )

    @Test
    fun aliasExpansion_resolvesAcronymsNativeAndHindiTransliteratedQueries() {
        val catalog = loadBundledCatalog()
        assertTrue(catalog.aliases.isNotEmpty())

        assertTrue(UniversalSearchEngine.expandQueries("MCU", catalog).any { it.contains("Avengers", ignoreCase = true) })
        assertTrue(UniversalSearchEngine.expandQueries("DC", catalog).any { it.contains("Justice League", ignoreCase = true) })
        assertTrue(UniversalSearchEngine.expandQueries("ORV", catalog).any { it.contains("Omniscient Reader", ignoreCase = true) })
        assertTrue(UniversalSearchEngine.expandQueries("JJK", catalog).any { it.contains("Jujutsu Kaisen", ignoreCase = true) })
        assertTrue(UniversalSearchEngine.expandQueries("AOT", catalog).any { it.contains("Attack on Titan", ignoreCase = true) })
        assertTrue(UniversalSearchEngine.expandQueries("CLOY", catalog).any { it.contains("Crash Landing on You", ignoreCase = true) })
        assertTrue(UniversalSearchEngine.expandQueries("naruto hindi", catalog).any { it.equals("Naruto", ignoreCase = true) })
        assertTrue(UniversalSearchEngine.expandQueries("avengers hindi", catalog).any { it.contains("Avengers", ignoreCase = true) })
        assertTrue(UniversalSearchEngine.expandQueries("shingeki no kyojin", catalog).any { it.contains("Attack on Titan", ignoreCase = true) })
    }

    @Test
    fun preferOfficialEnglish_usesEnglishPrimaryAndPreservesNativeFallback() {
        val animeWithEng = UnifiedMediaSummary(
            source = "anilist",
            providerId = "154587",
            mediaType = "anime",
            title = "Sousou no Frieren",
            englishTitle = "Frieren: Beyond Journey's End",
            altTitles = listOf("葬送のフリーレン")
        )
        val normalized = UniversalSearchEngine.preferOfficialEnglish(animeWithEng)
        assertEquals("Frieren: Beyond Journey's End", normalized.title)
        assertTrue(normalized.altTitles.contains("Sousou no Frieren"))

        val animeWithoutEng = UnifiedMediaSummary(
            source = "anilist",
            providerId = "999999",
            mediaType = "anime",
            title = "Original Romaji Title",
            englishTitle = null
        )
        assertEquals("Original Romaji Title", UniversalSearchEngine.preferOfficialEnglish(animeWithoutEng).title)
    }

    @Test
    fun narutoSearch_groupsIntoFourTiersWithCanonOnlyPlaylistCard() {
        val catalog = loadBundledCatalog()
        val raw = listOf(
            UnifiedMediaSummary(source = "anilist", providerId = "1735", mediaType = "anime", title = "Naruto: Shippuden", providerFormat = "TV", releaseDate = "2007-02-15"),
            UnifiedMediaSummary(source = "anilist", providerId = "20", mediaType = "anime", title = "Naruto", providerFormat = "TV", releaseDate = "2002-10-03"),
            UnifiedMediaSummary(source = "anilist", providerId = "999901", mediaType = "anime", title = "Naruto OVA Special", providerFormat = "OVA", releaseDate = "2004-01-01"),
            UnifiedMediaSummary(source = "anilist", providerId = "999902", mediaType = "anime", title = "Naruto Recap Digest", providerFormat = "SPECIAL", releaseDate = "2005-01-01")
        )
        val tracked = listOf(sampleVaultItem("anilist", "20", "Naruto"))

        val grouped = SearchTierGrouper.group(
            query = "naruto",
            rankedItems = raw,
            catalog = catalog,
            vaultItems = tracked,
            selectedCategory = "all"
        )

        assertFalse(grouped.isCuratedGrouping)
        assertEquals(1, grouped.playlistCards.size)
        val card = grouped.playlistCards.first()
        assertEquals("naruto", card.universeKey)
        assertEquals(1, card.inVaultCount)
        // Confirmed rule: Add to Timeline holds canon mainline + key canon movies ONLY (no filler Land of Snow id=442)
        assertTrue(card.canonSummaries.any { it.providerId == "16870" }) // The Last (canon bridge)
        assertFalse(card.canonSummaries.any { it.providerId == "442" }) // Filler movie excluded
        // Flat global order preserves incoming rankedItems order and keeps keyMovies/extras empty
        assertEquals(raw.map { it.providerId }, grouped.mainline.take(raw.size).map { it.providerId })
        assertTrue(grouped.keyMovies.isEmpty())
        assertTrue(grouped.extras.isEmpty())
    }

    @Test
    fun mcuAndDcQueries_pinDedicatedUniversePlaylistCards() {
        val catalog = loadBundledCatalog()

        val mcuGrouped = SearchTierGrouper.group(
            query = "MCU",
            rankedItems = emptyList(),
            catalog = catalog,
            vaultItems = emptyList(),
            selectedCategory = "all"
        )
        assertNotNull(mcuGrouped.playlistCards.firstOrNull { it.universeKey == "mcu" })
        assertTrue(mcuGrouped.mainline.isNotEmpty())
        assertTrue(mcuGrouped.keyMovies.isEmpty())

        val dcGrouped = SearchTierGrouper.group(
            query = "DC",
            rankedItems = emptyList(),
            catalog = catalog,
            vaultItems = emptyList(),
            selectedCategory = "all"
        )
        assertNotNull(dcGrouped.playlistCards.firstOrNull { it.universeKey == "dc" })
        assertTrue(dcGrouped.mainline.any { it.title == "Peacemaker" || it.title == "The Penguin" })
        assertTrue(dcGrouped.mainline.any { it.title == "Man of Steel" })
        assertTrue(dcGrouped.keyMovies.isEmpty())
    }

    @Test
    fun kdramaCategory_skipsAnimePlaylistCardsAndKeepsResultsClean() {
        val catalog = loadBundledCatalog()
        val kdrama = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "94796",
            mediaType = "series",
            title = "Crash Landing on You",
            originCountry = "KR",
            providerFormat = "TV",
            releaseDate = "2019-12-14"
        )
        val grouped = SearchTierGrouper.group(
            query = "cloy",
            rankedItems = listOf(kdrama),
            catalog = catalog,
            vaultItems = emptyList(),
            selectedCategory = "kdrama"
        )
        assertTrue(grouped.playlistCards.isEmpty())
        assertEquals(1, grouped.mainline.size)
        assertEquals("Crash Landing on You", grouped.mainline.first().title)
    }
}
