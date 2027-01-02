package com.example

import com.example.data.local.VaultWorkView
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.SearchTierGrouper
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.UniversalSearchEngine
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SearchRelevanceUnitTest {

    private fun item(
        source: String = "tmdb",
        id: String,
        mediaType: String = "series",
        title: String,
        englishTitle: String? = null,
        romajiTitle: String? = null,
        altTitles: List<String> = emptyList(),
        releaseDate: String = "2022-02-20",
        popularity: Double? = 50.0,
        voteCount: Int? = 1000,
        rating: Float? = 7.5f,
        providerFormat: String? = null,
        runtimeMin: Int? = null
    ) = UnifiedMediaSummary(
        source = source,
        providerId = id,
        mediaType = mediaType,
        title = title,
        englishTitle = englishTitle,
        romajiTitle = romajiTitle,
        altTitles = altTitles,
        releaseDate = releaseDate,
        popularity = popularity,
        voteCount = voteCount,
        publicRating = rating,
        providerFormat = providerFormat ?: when (mediaType) {
            "movie" -> "MOVIE"
            "manga" -> "MANGA"
            else -> "TV"
        },
        runtimeMin = runtimeMin
    )

    private fun vaultEntity(source: String, providerId: String, title: String, mediaType: String = "series") =
        VaultWorkView.create(
            id = "$source:$providerId",
            source = source,
            providerId = providerId,
            mediaType = mediaType,
            title = title,
            titleNorm = title.lowercase(),
            status = "watching",
            createdAt = 1L,
            updatedAt = 1L,
            lastProgressAt = 1L
        )

    @Test
    fun fromQuery_ranksTvSeriesInTopThreeUnderAllAndSeries() {
        val from2022 = item(
            source = "tmdb",
            id = "124364",
            mediaType = "series",
            title = "From",
            releaseDate = "2022-02-20",
            popularity = 420.0,
            voteCount = 2400,
            rating = 8.2f
        )
        val obscureExact = item(
            source = "tmdb",
            id = "999991",
            mediaType = "movie",
            title = "From",
            releaseDate = "2011-01-01",
            popularity = 0.6,
            voteCount = 0,
            rating = 5.0f
        )
        val fromDuskOld = item(
            source = "tmdb",
            id = "755",
            mediaType = "movie",
            title = "From Dusk Till Dawn",
            releaseDate = "1996-01-19",
            popularity = 70.0,
            voteCount = 5800,
            rating = 7.0f
        )
        val fromParis = item(
            source = "tmdb",
            id = "26389",
            mediaType = "movie",
            title = "From Paris with Love",
            releaseDate = "2010-02-05",
            popularity = 35.0,
            voteCount = 2100,
            rating = 6.3f
        )
        val fromHell = item(
            source = "tmdb",
            id = "768",
            mediaType = "movie",
            title = "From Hell",
            releaseDate = "2001-10-19",
            popularity = 40.0,
            voteCount = 2900,
            rating = 6.7f
        )
        val seriesPrefix = item(
            source = "tmdb",
            id = "8888",
            mediaType = "series",
            title = "From Scratch",
            releaseDate = "2022-10-21",
            popularity = 38.0,
            voteCount = 300,
            rating = 7.7f
        )
        val substringNoise = item(
            source = "tmdb",
            id = "7777",
            mediaType = "series",
            title = "Letters From Iwo Jima Chronicles",
            releaseDate = "1999-05-01",
            popularity = 120.0,
            voteCount = 1200,
            rating = 7.9f
        )

        val pool = listOf(substringNoise, fromDuskOld, fromParis, obscureExact, seriesPrefix, fromHell, from2022)

        val allRes = UniversalSearchEngine.processAndFilter(pool, "From", "all")
        val allGrouped = SearchTierGrouper.group("From", allRes.items, StoryBlueprintCatalog(), emptyList(), "all")
        val allTop3Ids = allGrouped.mainline.take(3).map { it.providerId }
        assertTrue("Expected From (2022) in All top 3, got ${allGrouped.mainline.map { "${it.title}(${it.providerId})" }}", "124364" in allTop3Ids)
        assertEquals("124364", allGrouped.mainline.first().providerId)

        val seriesRes = UniversalSearchEngine.processAndFilter(pool, "From", "series")
        val seriesGrouped = SearchTierGrouper.group("From", seriesRes.items, StoryBlueprintCatalog(), emptyList(), "series")
        val seriesTop3Ids = seriesGrouped.mainline.take(3).map { it.providerId }
        assertTrue("Expected From (2022) in Series top 3, got ${seriesGrouped.mainline.map { "${it.title}(${it.providerId})" }}", "124364" in seriesTop3Ids)
        assertEquals("124364", seriesGrouped.mainline.first().providerId)

        // Chip invariance: relative order of series items inside All must match Series chip exactly
        val seriesInsideAll = allRes.items.filter { it.mediaType == "series" }.map { it.providerId }
        assertEquals(seriesRes.items.map { it.providerId }, seriesInsideAll)

        // Debug score breakdown populated
        assertNotNull(allRes.debugSnapshot)
        assertTrue(allRes.debugSnapshot!!.topEntries.isNotEmpty())
        assertEquals("exact", allRes.debugSnapshot!!.topEntries.first().matchReason)
    }

    @Test
    fun shortAndCommonWords_neverDroppedAndRankExactFirst() {
        val queries = listOf("It", "Up", "Us", "You", "Her", "Dune")
        val noise = listOf(
            item(id = "n1", mediaType = "series", title = "Kitchen Confidential", popularity = 200.0, voteCount = 5000),
            item(id = "n2", mediaType = "movie", title = "Superbad Adventures", popularity = 300.0, voteCount = 9000),
            item(id = "n3", mediaType = "series", title = "House of Cards", popularity = 250.0, voteCount = 7000),
            item(id = "n4", mediaType = "movie", title = "Hereafter Beyond", popularity = 180.0, voteCount = 4000)
        )

        for (q in queries) {
            assertTrue("Expected $q to be flagged short/common", UniversalSearchEngine.isShortOrCommonQuery(q))
            val exact = item(id = "exact_$q", mediaType = "movie", title = q, popularity = 110.0, voteCount = 8000, rating = 7.6f)
            val prefix = item(id = "prefix_$q", mediaType = "movie", title = "$q Chapter Two", popularity = 150.0, voteCount = 9000, rating = 7.4f)
            val res = UniversalSearchEngine.processAndFilter(noise + listOf(prefix, exact), q, "all")
            val top3 = res.items.take(3).map { it.providerId }
            assertTrue("Expected exact '$q' in top 3, got ${res.items.map { it.title }}", "exact_$q" in top3)
            assertEquals("exact_$q", res.items.first().providerId)
        }
    }

    @Test
    fun intentHints_boostMatchingTypeOrYearWhileKeepingOtherMatchesBelow() {
        val dune2021 = item(id = "dune_2021", mediaType = "movie", title = "Dune", releaseDate = "2021-09-15", popularity = 180.0, voteCount = 12000, rating = 7.8f)
        val dune1984 = item(id = "dune_1984", mediaType = "movie", title = "Dune", releaseDate = "1984-12-14", popularity = 60.0, voteCount = 3000, rating = 6.2f)

        val duneIntent = UniversalSearchEngine.parseIntent("dune 2021")
        assertEquals("dune", duneIntent.cleanQuery.lowercase())
        assertEquals(2021, duneIntent.yearHint)
        val duneRes = UniversalSearchEngine.processAndFilter(listOf(dune1984, dune2021), "dune 2021", "all")
        assertEquals(listOf("dune_2021", "dune_1984"), duneRes.items.map { it.providerId })

        val fromTv = item(id = "from_tv", mediaType = "series", title = "From", releaseDate = "2022-02-20", popularity = 180.0, voteCount = 2200, rating = 8.1f)
        val fromMovie = item(id = "from_movie", mediaType = "movie", title = "From", releaseDate = "2022-01-01", popularity = 180.0, voteCount = 2200, rating = 8.1f)

        val tvRes = UniversalSearchEngine.processAndFilter(listOf(fromMovie, fromTv), "from tv", "all")
        assertEquals("from_tv", tvRes.items.first().providerId)
        assertTrue("Non-matching type must remain below", tvRes.items.any { it.providerId == "from_movie" })

        val movieRes = UniversalSearchEngine.processAndFilter(listOf(fromTv, fromMovie), "from movie", "all")
        assertEquals("from_movie", movieRes.items.first().providerId)
        assertTrue("Non-matching type must remain below", movieRes.items.any { it.providerId == "from_tv" })
    }

    @Test
    fun aliasesRomajiAndTypos_matchCorrectFranchises() {
        val pool = listOf(
            item(source = "anilist", id = "20", mediaType = "anime", title = "Naruto", popularity = 320.0, voteCount = 15000, rating = 8.0f),
            item(source = "anilist", id = "21", mediaType = "anime", title = "One Piece", popularity = 480.0, voteCount = 22000, rating = 8.7f),
            item(source = "anilist", id = "113415", mediaType = "anime", title = "JUJUTSU KAISEN", popularity = 500.0, voteCount = 20000, rating = 8.5f),
            item(
                source = "anilist",
                id = "16498",
                mediaType = "anime",
                title = "Attack on Titan",
                romajiTitle = "Shingeki no Kyojin",
                altTitles = listOf("Shingeki no Kyojin"),
                popularity = 600.0,
                voteCount = 25000,
                rating = 8.9f
            )
        )

        assertEquals("20", UniversalSearchEngine.processAndFilter(pool, "Naruto", "all").items.first().providerId)
        assertEquals("21", UniversalSearchEngine.processAndFilter(pool, "one peice", "all").items.first().providerId)
        assertEquals("113415", UniversalSearchEngine.processAndFilter(pool, "jujutsu", "all").items.first().providerId)
        assertEquals("16498", UniversalSearchEngine.processAndFilter(pool, "attack on titan", "all").items.first().providerId)
        assertEquals("16498", UniversalSearchEngine.processAndFilter(pool, "shingeki", "all").items.first().providerId)
    }

    @Test
    fun crossProviderDedupe_mergesAnimeAndTvButKeepsMangaSeparate() {
        val anilistAnime = item(
            source = "anilist",
            id = "113415",
            mediaType = "anime",
            title = "JUJUTSU KAISEN",
            altTitles = listOf("Sorcery Fight"),
            releaseDate = "2020-10-03",
            popularity = 100.0,
            voteCount = 1000
        )
        val tmdbTv = item(
            source = "tmdb",
            id = "95479",
            mediaType = "series",
            title = "Jujutsu Kaisen",
            altTitles = listOf("JJK"),
            releaseDate = "2020-10-03",
            popularity = 420.0,
            voteCount = 3500
        )
        val anilistManga = item(
            source = "anilist",
            id = "101517",
            mediaType = "manga",
            title = "Jujutsu Kaisen",
            releaseDate = "2018-03-05",
            popularity = 200.0,
            voteCount = 2000
        )

        val deduped = UniversalSearchEngine.dedupeAndMergeAcrossProviders(listOf(tmdbTv, anilistAnime, anilistManga))
        assertEquals(2, deduped.size)
        val mergedShow = deduped.single { it.mediaType == "anime" }
        assertEquals("anilist", mergedShow.source)
        assertEquals(420.0, mergedShow.popularity ?: 0.0, 0.01)
        assertEquals(3500, mergedShow.voteCount)
        assertTrue(mergedShow.altTitles.contains("JJK"))
        assertTrue(mergedShow.altTitles.contains("Sorcery Fight"))
        assertEquals(1, deduped.count { it.mediaType == "manga" })
    }

    @Test
    fun offlineTypoTolerantVaultSearch_andConstants() {
        assertEquals(500L, UniversalSearchEngine.DEBOUNCE_MS)
        assertEquals(20, UniversalSearchEngine.PAGE_SIZE)

        val offlinePool = listOf(
            item(source = "anilist", id = "21", mediaType = "anime", title = "One Piece", popularity = 200.0, voteCount = 8000),
            item(source = "tmdb", id = "124364", mediaType = "series", title = "From", popularity = 120.0, voteCount = 900)
        )
        val vault = listOf(vaultEntity("tmdb", "124364", "From"))

        val typoRes = UniversalSearchEngine.processAndFilter(offlinePool, "one peice", "all", vaultItems = vault)
        assertEquals("One Piece", typoRes.items.first().title)

        val fromRes = UniversalSearchEngine.processAndFilter(offlinePool, "from", "all", vaultItems = vault)
        assertEquals("From", fromRes.items.first().title)
        assertEquals(35, fromRes.debugSnapshot!!.topEntries.first().vaultBonus)
    }

    @Test
    fun smartAliasesAndRepeatedChars_rankIntendedTitlesFirst() {
        val pool = listOf(
            item(source = "anilist", id = "101280", mediaType = "anime", title = "That Time I Got Reincarnated as a Slime", popularity = 420.0, voteCount = 6500),
            item(source = "anilist", id = "113415", mediaType = "anime", title = "Jujutsu Kaisen", popularity = 600.0, voteCount = 12000),
            item(source = "anilist", id = "20", mediaType = "anime", title = "Naruto", popularity = 550.0, voteCount = 11000),
            item(source = "anilist", id = "999", mediaType = "anime", title = "Narusegawa Chronicles", popularity = 30.0, voteCount = 10),
            item(source = "tmdb", id = "66732", mediaType = "series", title = "Stranger Things", popularity = 500.0, voteCount = 18000),
            item(source = "tmdb", id = "8888", mediaType = "movie", title = "Stranger in Town", popularity = 12.0, voteCount = 20)
        )

        assertEquals(
            "That Time I Got Reincarnated as a Slime",
            UniversalSearchEngine.processAndFilter(pool, "tansura", "all").items.first().title
        )
        assertEquals(
            "Jujutsu Kaisen",
            UniversalSearchEngine.processAndFilter(pool, "jujtsu", "all").items.first().title
        )
        assertEquals(
            "Jujutsu Kaisen",
            UniversalSearchEngine.processAndFilter(pool, "jjk", "all").items.first().title
        )
        assertEquals(
            "Naruto",
            UniversalSearchEngine.processAndFilter(pool, "narutoo", "all").items.first().title
        )
        assertEquals(
            "Stranger Things",
            UniversalSearchEngine.processAndFilter(pool, "stranger", "all").items.first().title
        )
        assertEquals("naruto", UniversalSearchEngine.collapseRepeatedChars("narutoo"))
        assertFalse(UniversalSearchEngine.isMeaningfulQuery(""))
        assertFalse(UniversalSearchEngine.isMeaningfulQuery("a"))
        assertFalse(UniversalSearchEngine.isMeaningfulQuery("..."))
        assertFalse(UniversalSearchEngine.isMeaningfulQuery("??"))
        assertTrue(UniversalSearchEngine.isMeaningfulQuery("up"))
        assertTrue(UniversalSearchEngine.isMeaningfulQuery("jjk"))
    }

    @Test
    fun singleFlightCoalescer_sharesConcurrentCalls() = kotlinx.coroutines.runBlocking {
        val coalescer = com.example.data.remote.SingleFlightCoalescer<String>()
        val calls = java.util.concurrent.atomic.AtomicInteger(0)

        val results = kotlinx.coroutines.coroutineScope {
            val d1 = async {
                coalescer.run("anilist:jujutsu:1") {
                    calls.incrementAndGet()
                    kotlinx.coroutines.delay(60L)
                    "ok"
                }
            }
            val d2 = async {
                coalescer.run("anilist:jujutsu:1") {
                    calls.incrementAndGet()
                    kotlinx.coroutines.delay(60L)
                    "ok"
                }
            }
            listOf(d1.await(), d2.await())
        }

        assertEquals(1, calls.get())
        assertEquals(listOf("ok", "ok"), results)
    }
}
