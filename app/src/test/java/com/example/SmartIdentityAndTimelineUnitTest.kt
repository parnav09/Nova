package com.example

import com.example.data.local.VaultWorkView
import com.example.domain.EmblemKind
import com.example.domain.PosterUrlUpgrader
import com.example.domain.SmartIdentityEngine
import com.example.domain.TimelineGroupEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartIdentityAndTimelineUnitTest {

    private fun sampleItem(
        id: String,
        title: String,
        mediaType: String = "anime",
        status: String = "watching",
        nextAiringAt: Long? = null,
        studio: String = "",
        genresJson: String = "[]"
    ) = VaultWorkView.create(
        id = id,
        source = "anilist",
        providerId = id,
        mediaType = mediaType,
        title = title,
        titleNorm = title.lowercase(),
        status = status,
        studio = studio,
        genresJson = genresJson,
        nextAiringAt = nextAiringAt,
        createdAt = 1000L,
        updatedAt = 2000L,
        lastProgressAt = 2000L
    )

    @Test
    fun smartIdentity_detectsIconicFranchiseEmblems() {
        val naruto = SmartIdentityEngine.resolve(title = "Naruto Shippuden", studio = "Studio Pierrot", genres = listOf("Action"))
        assertEquals("naruto", naruto.franchiseKey)
        assertEquals("Naruto", naruto.primaryTagName)
        assertEquals(EmblemKind.LEAF_SWIRL, naruto.emblem)
        assertTrue(naruto.isCuratedFranchise)
        assertTrue(naruto.autoTagNames.contains("Action"))
        assertFalse(naruto.autoTagNames.contains("Hidden Leaf"))

        val onePiece = SmartIdentityEngine.resolve(title = "One Piece Film: Red", genres = listOf("Adventure"))
        assertEquals("onepiece", onePiece.franchiseKey)
        assertEquals("One Piece", onePiece.primaryTagName)
        assertEquals(EmblemKind.STRAW_HAT, onePiece.emblem)

        val aot = SmartIdentityEngine.resolve(title = "Shingeki no Kyojin", studio = "MAPPA")
        assertEquals("attackontitan", aot.franchiseKey)
        assertEquals("Attack on Titan", aot.emblemTagNameCompat())
        assertEquals(EmblemKind.WINGS, aot.emblem)

        val jjk = SmartIdentityEngine.resolve(title = "Jujutsu Kaisen 0", mediaType = "movie")
        assertEquals("jujutsukaisen", jjk.franchiseKey)
        assertEquals(EmblemKind.CURSED_SPIRAL, jjk.emblem)
    }

    @Test
    fun smartIdentity_unknownTitleUsesCleanMonogramAndMetadataFallback() {
        val indie = SmartIdentityEngine.resolve(
            title = "Quiet Harbor Chronicles: Season 2",
            studio = "Madhouse",
            genres = listOf("Mystery", "Drama"),
            mediaType = "anime"
        )
        assertFalse(indie.isCuratedFranchise)
        assertEquals(EmblemKind.MONOGRAM, indie.emblem)
        assertEquals("QH", indie.monogram)
        assertTrue(indie.autoTagNames.isNotEmpty())
        assertTrue(indie.autoTagNames.contains("Madhouse"))
        assertTrue(indie.autoTagNames.contains("Mystery"))
    }

    @Test
    fun resolveTagVisual_returnsIconicEmblemForCuratedTags() {
        val leaf = SmartIdentityEngine.resolveTagVisual("Hidden Leaf")
        assertTrue(leaf.isFranchiseTag)
        assertEquals(EmblemKind.LEAF_SWIRL, leaf.emblem)

        val hat = SmartIdentityEngine.resolveTagVisual("Straw Hat")
        assertTrue(hat.isFranchiseTag)
        assertEquals(EmblemKind.STRAW_HAT, hat.emblem)

        val action = SmartIdentityEngine.resolveTagVisual("Action")
        assertFalse(action.isFranchiseTag)
        assertEquals(EmblemKind.BLADE_CRESCENT, action.emblem)
    }

    @Test
    fun timelineGroupEngine_separatesNarutoAndOnePieceIntoCleanHubs() {
        val now = 1_700_000_000_000L
        val items = listOf(
            sampleItem("1", "Naruto", status = "watching"),
            sampleItem("2", "One Piece", status = "watching", nextAiringAt = now + 1000L),
            sampleItem("3", "Naruto Shippuden", status = "watchlist"),
            sampleItem("4", "One Piece Film: Red", mediaType = "movie", status = "watchlist"),
            sampleItem("5", "Bleach", status = "completed") // completed excluded from active timeline
        )

        val groups = TimelineGroupEngine.group(items, matrixOrder = "release", nowUtcMs = now)
        assertEquals(2, groups.size)

        // One Piece has a drop today so its hub surfaces first
        assertEquals("onepiece", groups[0].franchiseKey)
        assertEquals(2, groups[0].items.size)
        assertTrue(groups[0].hasDropToday)
        assertEquals(EmblemKind.STRAW_HAT, groups[0].emblem)

        assertEquals("naruto", groups[1].franchiseKey)
        assertEquals(2, groups[1].items.size)
        assertEquals(EmblemKind.LEAF_SWIRL, groups[1].emblem)
    }

    @Test
    fun posterUrlUpgrader_upgradesTmdbAndAniListWithoutDowngrading() {
        val lowPoster = "https://image.tmdb.org/t/p/w185/abc.jpg"
        assertEquals("https://image.tmdb.org/t/p/w342/abc.jpg", PosterUrlUpgrader.upgradeForWidth(lowPoster, 342, isBackdrop = false))
        assertEquals("https://image.tmdb.org/t/p/w500/abc.jpg", PosterUrlUpgrader.upgradeForWidth(lowPoster, 500, isBackdrop = false))
        assertEquals("https://image.tmdb.org/t/p/w780/abc.jpg", PosterUrlUpgrader.upgradeForWidth(lowPoster, 780, isBackdrop = false))
        assertEquals("https://image.tmdb.org/t/p/original/abc.jpg", PosterUrlUpgrader.upgradeForWidth(lowPoster, 1080, isBackdrop = false))

        val lowBackdrop = "https://image.tmdb.org/t/p/w342/bg.jpg"
        assertEquals("https://image.tmdb.org/t/p/w1280/bg.jpg", PosterUrlUpgrader.upgradeForWidth(lowBackdrop, 780, isBackdrop = true))
        assertEquals("https://image.tmdb.org/t/p/original/bg.jpg", PosterUrlUpgrader.upgradeForWidth(lowBackdrop, 1080, isBackdrop = true))

        val highPoster = "https://image.tmdb.org/t/p/w780/abc.jpg"
        assertEquals(highPoster, PosterUrlUpgrader.upgradeForWidth(highPoster, 342, isBackdrop = false))

        val original = "https://image.tmdb.org/t/p/original/abc.jpg"
        assertEquals(original, PosterUrlUpgrader.upgradeForWidth(original, 500, isBackdrop = false))

        val anilistMedCover = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/medium/bx21.jpg"
        assertEquals(
            "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx21.jpg",
            PosterUrlUpgrader.upgradeForWidth(anilistMedCover, 500, isBackdrop = false)
        )
        val anilistMedChar = "https://s4.anilist.co/file/anilistcdn/character/medium/b40.jpg"
        assertEquals(
            "https://s4.anilist.co/file/anilistcdn/character/large/b40.jpg",
            PosterUrlUpgrader.upgradeForWidth(anilistMedChar, 300, isBackdrop = false)
        )

        assertEquals("sm", PosterUrlUpgrader.cacheSizeBucket(160))
        assertEquals("md", PosterUrlUpgrader.cacheSizeBucket(520))
        assertEquals("lg", PosterUrlUpgrader.cacheSizeBucket(1080))
    }

    @Test
    fun posterUrlUpgrader_rewritesTmdbUrlsToConfiguredProxy() {
        val proxyBase = "https://tmdb-proxy.example.workers.dev/t/p/"
        val raw = "https://image.tmdb.org/t/p/w342/poster.jpg"
        assertEquals(
            "https://tmdb-proxy.example.workers.dev/t/p/w780/poster.jpg",
            PosterUrlUpgrader.upgradeForWidth(raw, 780, isBackdrop = false, imageBaseUrl = proxyBase)
        )
        assertEquals(
            "https://tmdb-proxy.example.workers.dev/t/p/original/poster.jpg",
            PosterUrlUpgrader.upgradeForWidth(
                "https://tmdb-proxy.example.workers.dev/t/p/w780/poster.jpg",
                1080,
                isBackdrop = true,
                imageBaseUrl = proxyBase
            )
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w780/poster.jpg",
            PosterUrlUpgrader.upgradeForWidth(raw, 780, isBackdrop = false, imageBaseUrl = "MY_PROXY_URL")
        )
    }

    private fun com.example.domain.SmartIdentity.emblemTagNameCompat(): String = primaryTagName
}
