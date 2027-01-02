package com.example

import com.example.data.local.VaultWorkView
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.CanonicalMediaMatcher
import com.example.domain.FranchiseGraphEdge
import com.example.domain.FranchiseGraphNode
import com.example.domain.FranchiseTimelineResolver
import com.example.domain.FuzzySearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchVaultFranchiseUnitTest {

    // -------------------------------------------------------------------------
    // 1. Smart Search (Acronyms, Aliases, Synonyms, Initials, Fuzzy)
    // -------------------------------------------------------------------------
    @Test
    fun expandSearchQueries_resolvesCommonShortcutsFirst() {
        val cases = mapOf(
            "JJK" to "Jujutsu Kaisen",
            "aot" to "Attack on Titan",
            "snk" to "Attack on Titan",
            "op" to "One Piece",
            "ds" to "Demon Slayer",
            "kny" to "Demon Slayer",
            "mha" to "My Hero Academia",
            "bnha" to "My Hero Academia",
            "hxh" to "Hunter x Hunter",
            "fmab" to "Fullmetal Alchemist: Brotherhood",
            "opm" to "One Punch Man",
            "csm" to "Chainsaw Man",
            "sao" to "Sword Art Online",
            "jjba" to "JoJo's Bizarre Adventure",
            "sl" to "Solo Leveling",
            "orv" to "Omniscient Reader's Viewpoint",
            "tensura" to "That Time I Got Reincarnated as a Slime",
            "tg" to "Tokyo Ghoul",
            "bc" to "Black Clover",
            "drstone" to "Dr. Stone"
        )
        for ((shortcut, expected) in cases) {
            val expanded = FuzzySearchEngine.expandSearchQueries(shortcut)
            assertEquals("Expected $shortcut to expand first to $expected, got $expanded", expected, expanded.first())
        }
    }

    @Test
    fun score_matchesGeneratedAcronymsSynonymsAndTypos() {
        val jjkAcronyms = FuzzySearchEngine.generateAcronyms("Jujutsu Kaisen")
        assertTrue("Expected jk in $jjkAcronyms", "jk" in jjkAcronyms)
        assertTrue("Expected jjk in $jjkAcronyms", "jjk" in jjkAcronyms)

        assertTrue(FuzzySearchEngine.score("JJK", "Jujutsu Kaisen") >= 95)
        assertTrue(FuzzySearchEngine.score("jk", "Jujutsu Kaisen") >= 95)
        assertTrue(FuzzySearchEngine.score("jujutsu kaise", "Jujutsu Kaisen") >= 65)
        assertTrue(FuzzySearchEngine.score("snk", "Attack on Titan", altTitles = listOf("Shingeki no Kyojin")) >= 95)
        assertTrue(FuzzySearchEngine.matches("Ore dake Level Up na Ken", "Solo Leveling", altTitles = listOf("Ore dake Level Up na Ken")))
        assertTrue(FuzzySearchEngine.matches("Jujitsu", "Jujutsu Kaisen"))
        assertTrue(FuzzySearchEngine.score("AOT", "Attack on Titan") >= 95)
    }

    // -------------------------------------------------------------------------
    // 2. Canonical Vault Matching
    // -------------------------------------------------------------------------
    @Test
    fun canonicalMatcher_normalizesKeysAndMatchesReactively() {
        val tracked = VaultWorkView.create(
            id = "local-1",
            source = "AniList",
            providerId = " 113415 ",
            mediaType = "anime",
            title = "Jujutsu Kaisen",
            titleNorm = "jujutsu kaisen",
            status = "watching",
            createdAt = 1000L,
            updatedAt = 1000L,
            lastProgressAt = 1000L
        )
        val active = listOf(tracked)

        assertEquals("anilist:113415", CanonicalMediaMatcher.canonicalKey("AniList ", " 113415"))

        val exactSummary = UnifiedMediaSummary(
            source = "anilist",
            providerId = "113415",
            mediaType = "anime",
            title = "Jujutsu Kaisen"
        )
        assertEquals("local-1", CanonicalMediaMatcher.findMatch(active, exactSummary)?.id)

        // Fallback match via alt title + compatible episodic media family
        val altSummary = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "95479",
            mediaType = "series",
            title = "Sorcery Fight",
            altTitles = listOf("Jujutsu Kaisen")
        )
        assertEquals("local-1", CanonicalMediaMatcher.findMatch(active, altSummary)?.id)

        // Must NOT falsely match a manga entry to an anime Vault entry
        val mangaSummary = UnifiedMediaSummary(
            source = "anilist",
            providerId = "101517",
            mediaType = "manga",
            title = "Jujutsu Kaisen"
        )
        assertNull(CanonicalMediaMatcher.findMatch(active, mangaSummary))

        val vaultMap = CanonicalMediaMatcher.buildVaultMap(active)
        assertNotNull(vaultMap["anilist:113415"])
    }

    // -------------------------------------------------------------------------
    // 3. Multi-Hop Unified Franchise Season & Timeline Resolver (JJK Example)
    // -------------------------------------------------------------------------
    @Test
    fun franchiseTimelineResolver_returnsIdenticalSeasonsAndTimelineFromAnySeason() {
        val s1 = UnifiedMediaSummary(
            source = "anilist",
            providerId = "113415",
            mediaType = "anime",
            title = "JUJUTSU KAISEN",
            providerFormat = "TV",
            totalEpisodes = 24,
            releaseDate = "2020-10-03",
            seasonNumber = 1
        )
        val movie0 = UnifiedMediaSummary(
            source = "anilist",
            providerId = "131573",
            mediaType = "movie",
            title = "JUJUTSU KAISEN 0",
            providerFormat = "MOVIE",
            totalEpisodes = 1,
            releaseDate = "2021-12-24"
        )
        val s2 = UnifiedMediaSummary(
            source = "anilist",
            providerId = "145064",
            mediaType = "anime",
            title = "JUJUTSU KAISEN Season 2",
            providerFormat = "TV",
            totalEpisodes = 23,
            releaseDate = "2023-07-06",
            seasonNumber = 2
        )
        val s3 = UnifiedMediaSummary(
            source = "anilist",
            providerId = "172463",
            mediaType = "anime",
            title = "JUJUTSU KAISEN Season 3",
            providerFormat = "TV",
            airingStatus = "upcoming",
            releaseDate = "2026-01-08",
            seasonNumber = 3
        )
        val manga = UnifiedMediaSummary(
            source = "anilist",
            providerId = "101517",
            mediaType = "manga",
            title = "Jujutsu Kaisen",
            providerFormat = "MANGA"
        )

        // Mimic AniList's local 1-hop graph where S1 does NOT directly link to S3!
        val graph = mapOf(
            "anilist:113415" to FranchiseGraphNode(
                summary = s1,
                edges = listOf(
                    FranchiseGraphEdge("PREQUEL", "anilist:131573", movie0),
                    FranchiseGraphEdge("SEQUEL", "anilist:145064", s2),
                    FranchiseGraphEdge("ADAPTATION", "anilist:101517", manga)
                )
            ),
            "anilist:131573" to FranchiseGraphNode(
                summary = movie0,
                edges = listOf(
                    FranchiseGraphEdge("SEQUEL", "anilist:113415", s1)
                )
            ),
            "anilist:145064" to FranchiseGraphNode(
                summary = s2,
                edges = listOf(
                    FranchiseGraphEdge("PREQUEL", "anilist:113415", s1),
                    FranchiseGraphEdge("SEQUEL", "anilist:172463", s3),
                    FranchiseGraphEdge("SIDE_STORY", "anilist:131573", movie0)
                )
            ),
            "anilist:172463" to FranchiseGraphNode(
                summary = s3,
                edges = listOf(
                    FranchiseGraphEdge("PREQUEL", "anilist:145064", s2)
                )
            )
        )

        val fromS1 = FranchiseTimelineResolver.resolve(s1, graph)
        val fromS2 = FranchiseTimelineResolver.resolve(s2, graph)
        val fromS3 = FranchiseTimelineResolver.resolve(s3, graph)

        // Exact same season count (3) and timeline length (4) from S1, S2, and S3!
        assertEquals(3, fromS1.seasons.size)
        assertEquals(3, fromS2.seasons.size)
        assertEquals(3, fromS3.seasons.size)

        assertEquals(4, fromS1.timeline.size)
        assertEquals(4, fromS2.timeline.size)
        assertEquals(4, fromS3.timeline.size)

        // Exact same chronological order from every season!
        val expectedOrder = listOf("113415", "131573", "145064", "172463")
        assertEquals(expectedOrder, fromS1.timeline.map { it.summary.providerId })
        assertEquals(expectedOrder, fromS2.timeline.map { it.summary.providerId })
        assertEquals(expectedOrder, fromS3.timeline.map { it.summary.providerId })

        // Consistent role labels across perspectives (never flips PREQUEL vs SEQUEL)
        val expectedLabels = listOf("SEASON 1", "MOVIE", "SEASON 2", "SEASON 3")
        assertEquals(expectedLabels, fromS1.timeline.map { it.relationType })
        assertEquals(expectedLabels, fromS2.timeline.map { it.relationType })
        assertEquals(expectedLabels, fromS3.timeline.map { it.relationType })

        // Current season flag points strictly to the opened node
        assertEquals("113415", fromS1.seasons.single { it.isCurrent }.providerId)
        assertEquals("145064", fromS2.seasons.single { it.isCurrent }.providerId)
        assertEquals("172463", fromS3.seasons.single { it.isCurrent }.providerId)
    }

    @Test
    fun franchiseTimelineResolver_resolvesS1AndUniqueSplitCourLabels_jjkScenario() {
        val s1 = UnifiedMediaSummary(
            source = "anilist",
            providerId = "113415",
            mediaType = "anime",
            title = "JUJUTSU KAISEN",
            providerFormat = "TV",
            totalEpisodes = 24,
            releaseDate = "2020-10-03"
        )
        val s2 = UnifiedMediaSummary(
            source = "anilist",
            providerId = "145064",
            mediaType = "anime",
            title = "JUJUTSU KAISEN Season 2",
            providerFormat = "TV",
            totalEpisodes = 23,
            releaseDate = "2023-07-06"
        )
        val s3p1 = UnifiedMediaSummary(
            source = "anilist",
            providerId = "172463",
            mediaType = "anime",
            title = "JUJUTSU KAISEN Season 3: The Culling Game Part 1",
            providerFormat = "TV",
            totalEpisodes = 12,
            releaseDate = "2026-01-08"
        )
        val s3p2Upcoming = UnifiedMediaSummary(
            source = "anilist",
            providerId = "185000",
            mediaType = "anime",
            title = "JUJUTSU KAISEN Season 3: The Culling Game Part 2",
            providerFormat = "TV",
            airingStatus = "upcoming",
            releaseDate = ""
        )

        val graph = mapOf(
            "anilist:113415" to FranchiseGraphNode(s1, listOf(FranchiseGraphEdge("SEQUEL", "anilist:145064", s2))),
            "anilist:145064" to FranchiseGraphNode(
                s2,
                listOf(
                    FranchiseGraphEdge("PREQUEL", "anilist:113415", s1),
                    FranchiseGraphEdge("SEQUEL", "anilist:172463", s3p1)
                )
            ),
            "anilist:172463" to FranchiseGraphNode(
                s3p1,
                listOf(
                    FranchiseGraphEdge("PREQUEL", "anilist:145064", s2),
                    FranchiseGraphEdge("SEQUEL", "anilist:185000", s3p2Upcoming)
                )
            ),
            "anilist:185000" to FranchiseGraphNode(
                s3p2Upcoming,
                listOf(FranchiseGraphEdge("PREQUEL", "anilist:172463", s3p1))
            )
        )

        val expectedLabels = listOf("Season 1", "Season 2", "Season 3 · Part 1", "Season 3 · Part 2")
        val expectedIds = listOf("113415", "145064", "172463", "185000")

        for (opened in listOf(s1, s2, s3p1, s3p2Upcoming)) {
            val resolved = FranchiseTimelineResolver.resolve(opened, graph)
            assertEquals("Labels mismatch when opening ${opened.title}", expectedLabels, resolved.seasons.map { it.label })
            assertEquals("Order mismatch when opening ${opened.title}", expectedIds, resolved.seasons.map { it.providerId })
            assertEquals("Distinct labels required", expectedLabels.size, resolved.seasons.map { it.label }.toSet().size)
            assertEquals(opened.providerId, resolved.seasons.single { it.isCurrent }.providerId)
            assertTrue("Upcoming entry must be last", resolved.seasons.last().isUpcoming)
        }
    }

    @Test
    fun franchiseTimelineResolver_handlesPartWithoutSeasonNumberAndDuplicateSeasonHeaders() {
        val s1 = UnifiedMediaSummary("anilist", "1", "anime", "Show", providerFormat = "TV", releaseDate = "2020-01-01")
        val s2 = UnifiedMediaSummary("anilist", "2", "anime", "Show Season 2", providerFormat = "TV", releaseDate = "2021-01-01")
        val s3a = UnifiedMediaSummary("anilist", "3", "anime", "Show: Arc Name Part 1", providerFormat = "TV", releaseDate = "2022-01-01")
        val s3b = UnifiedMediaSummary("anilist", "4", "anime", "Show: Arc Name Part 2", providerFormat = "TV", airingStatus = "upcoming", releaseDate = "2026-07-01")

        val graph = mapOf(
            "anilist:1" to FranchiseGraphNode(s1, listOf(FranchiseGraphEdge("SEQUEL", "anilist:2", s2))),
            "anilist:2" to FranchiseGraphNode(s2, listOf(FranchiseGraphEdge("PREQUEL", "anilist:1", s1), FranchiseGraphEdge("SEQUEL", "anilist:3", s3a))),
            "anilist:3" to FranchiseGraphNode(s3a, listOf(FranchiseGraphEdge("PREQUEL", "anilist:2", s2), FranchiseGraphEdge("SEQUEL", "anilist:4", s3b))),
            "anilist:4" to FranchiseGraphNode(s3b, listOf(FranchiseGraphEdge("PREQUEL", "anilist:3", s3a)))
        )

        val resolved = FranchiseTimelineResolver.resolve(s3b, graph)
        assertEquals(listOf("Season 1", "Season 2", "Season 3 · Part 1", "Season 3 · Part 2"), resolved.seasons.map { it.label })

        // Verify Part N is NOT misparsed as Season N
        assertNull(com.example.domain.FranchiseSeasonEngine.extractSeasonNumber("Show: Arc Name Part 2"))
        assertEquals(2, com.example.domain.FranchiseSeasonEngine.extractPartNumber("Show: Arc Name Part 2"))
        assertEquals(3, com.example.domain.FranchiseSeasonEngine.extractSeasonNumber("JUJUTSU KAISEN Season 3: The Culling Game Part 2"))
        assertEquals(2, com.example.domain.FranchiseSeasonEngine.extractPartNumber("JUJUTSU KAISEN Season 3: The Culling Game Part 2"))

        // Two entries explicitly tagged Season 3 with NO "Part 2" must still get unique S3 & S3 P2 labels
        val dup3a = UnifiedMediaSummary("anilist", "30", "anime", "Show Season 3", providerFormat = "TV", releaseDate = "2024-01-01")
        val dup3b = UnifiedMediaSummary("anilist", "31", "anime", "Show Season 3", providerFormat = "TV", airingStatus = "upcoming", releaseDate = "")
        val dupGraph = mapOf(
            "anilist:1" to FranchiseGraphNode(s1, listOf(FranchiseGraphEdge("SEQUEL", "anilist:2", s2))),
            "anilist:2" to FranchiseGraphNode(s2, listOf(FranchiseGraphEdge("PREQUEL", "anilist:1", s1), FranchiseGraphEdge("SEQUEL", "anilist:30", dup3a))),
            "anilist:30" to FranchiseGraphNode(dup3a, listOf(FranchiseGraphEdge("PREQUEL", "anilist:2", s2), FranchiseGraphEdge("SEQUEL", "anilist:31", dup3b))),
            "anilist:31" to FranchiseGraphNode(dup3b, listOf(FranchiseGraphEdge("PREQUEL", "anilist:30", dup3a)))
        )
        assertEquals(listOf("Season 1", "Season 2", "Season 3 · Part 1", "Season 3 · Part 2"), FranchiseTimelineResolver.resolve(dup3a, dupGraph).seasons.map { it.label })
        assertEquals(
            listOf("SEASON 1", "SEASON 2", "SEASON 3", "SEASON 3 P2"),
            FranchiseTimelineResolver.resolve(dup3a, dupGraph).timeline.map { it.relationType }
        )
    }

    @Test
    fun franchiseTimelineResolver_detectsAltTitleShortGapAndBrandNewSeason4() {
        val s1 = UnifiedMediaSummary("anilist", "10", "anime", "Hero Show", providerFormat = "TV", totalEpisodes = 24, releaseDate = "2020-10-01")
        val s2 = UnifiedMediaSummary("anilist", "20", "anime", "Hero Show Season 2", providerFormat = "TV", totalEpisodes = 23, releaseDate = "2023-07-01")
        val s3 = UnifiedMediaSummary("anilist", "30", "anime", "Hero Show Season 3: Culling Arc", providerFormat = "TV", totalEpisodes = 12, releaseDate = "2026-01-08")

        // Case 1: Sequel omits "Part 2" in English title, but altTitles contains "2nd Cour"
        val s3AltPart2 = UnifiedMediaSummary(
            "anilist", "40", "anime", "Hero Show: Culling Arc",
            altTitles = listOf("Hero Show 3rd Season 2nd Cour"),
            providerFormat = "TV", airingStatus = "upcoming", releaseDate = ""
        )
        val altGraph = mapOf(
            "anilist:10" to FranchiseGraphNode(s1, listOf(FranchiseGraphEdge("SEQUEL", "anilist:20", s2))),
            "anilist:20" to FranchiseGraphNode(s2, listOf(FranchiseGraphEdge("PREQUEL", "anilist:10", s1), FranchiseGraphEdge("SEQUEL", "anilist:30", s3))),
            "anilist:30" to FranchiseGraphNode(s3, listOf(FranchiseGraphEdge("PREQUEL", "anilist:20", s2), FranchiseGraphEdge("SEQUEL", "anilist:40", s3AltPart2))),
            "anilist:40" to FranchiseGraphNode(s3AltPart2, listOf(FranchiseGraphEdge("PREQUEL", "anilist:30", s3)))
        )
        assertEquals(listOf("Season 1", "Season 2", "Season 3 · Part 1", "Season 3 · Part 2"), FranchiseTimelineResolver.resolve(s3, altGraph).seasons.map { it.label })

        // Case 2: Sequel airing 6 months after a 12-ep S3 cour without explicit Part/Cour/arc markers
        // must NOT invent a fake P2 label from release-date proximity alone.
        val s3ShortGap = UnifiedMediaSummary(
            "anilist", "41", "anime", "Hero Show Continuation",
            providerFormat = "TV", airingStatus = "upcoming", releaseDate = "2026-07-02"
        )
        val shortGapGraph = mapOf(
            "anilist:10" to FranchiseGraphNode(s1, listOf(FranchiseGraphEdge("SEQUEL", "anilist:20", s2))),
            "anilist:20" to FranchiseGraphNode(s2, listOf(FranchiseGraphEdge("PREQUEL", "anilist:10", s1), FranchiseGraphEdge("SEQUEL", "anilist:30", s3))),
            "anilist:30" to FranchiseGraphNode(s3, listOf(FranchiseGraphEdge("PREQUEL", "anilist:20", s2), FranchiseGraphEdge("SEQUEL", "anilist:41", s3ShortGap))),
            "anilist:41" to FranchiseGraphNode(s3ShortGap, listOf(FranchiseGraphEdge("PREQUEL", "anilist:30", s3)))
        )
        assertEquals(listOf("Season 1", "Season 2", "Season 3", "Season 4"), FranchiseTimelineResolver.resolve(s3, shortGapGraph).seasons.map { it.label })

        // Case 3: Brand-new upcoming season ("Season 4") strictly increments to S4
        val s4 = UnifiedMediaSummary(
            "anilist", "42", "anime", "Hero Show Season 4",
            providerFormat = "TV", airingStatus = "upcoming", releaseDate = "2027-04-01"
        )
        val s4Graph = mapOf(
            "anilist:10" to FranchiseGraphNode(s1, listOf(FranchiseGraphEdge("SEQUEL", "anilist:20", s2))),
            "anilist:20" to FranchiseGraphNode(s2, listOf(FranchiseGraphEdge("PREQUEL", "anilist:10", s1), FranchiseGraphEdge("SEQUEL", "anilist:30", s3))),
            "anilist:30" to FranchiseGraphNode(s3, listOf(FranchiseGraphEdge("PREQUEL", "anilist:20", s2), FranchiseGraphEdge("SEQUEL", "anilist:42", s4))),
            "anilist:42" to FranchiseGraphNode(s4, listOf(FranchiseGraphEdge("PREQUEL", "anilist:30", s3)))
        )
        assertEquals(listOf("Season 1", "Season 2", "Season 3", "Season 4"), FranchiseTimelineResolver.resolve(s3, s4Graph).seasons.map { it.label })

        // Verify word/hyphen part forms
        assertEquals(2, com.example.domain.FranchiseSeasonEngine.extractPartNumber("Show Part Two"))
        assertEquals(2, com.example.domain.FranchiseSeasonEngine.extractPartNumber("Show 2nd Half"))
        assertEquals(2, com.example.domain.FranchiseSeasonEngine.extractPartNumber("Show Second Cour"))
        assertEquals(2, com.example.domain.FranchiseSeasonEngine.extractPartNumber("Show Part-2"))
    }
}
