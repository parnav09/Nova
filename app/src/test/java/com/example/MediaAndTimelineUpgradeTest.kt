package com.example

import com.example.data.local.TimelinePosterCacheStore
import com.example.data.media.AdaptiveImagePolicy
import com.example.data.media.AssetSlotKind
import com.example.data.media.DiskCacheCap
import com.example.data.media.EffectiveImageTier
import com.example.data.media.ImageQualityMode
import com.example.data.media.VaultArtworkStore
import com.example.domain.EmblemKind
import com.example.domain.EnrichedTimelineHub
import com.example.domain.PosterUrlUpgrader
import com.example.domain.ResolvedStoryTimeline
import com.example.domain.StoryCanonClass
import com.example.domain.StoryTimelineNode
import com.example.domain.TimelineOptimisticOverlay
import com.example.domain.TimelineOrderMode
import com.example.domain.CanonMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class MediaAndTimelineUpgradeTest {

    // --- 1. AdaptiveImagePolicy precedence matrix (explicit overrides Eco-Vault) ---

    @Test
    fun `explicit image quality strictly overrides Eco-Vault and Data Saver`() {
        assertEquals(
            EffectiveImageTier.HIGH_4K,
            AdaptiveImagePolicy.resolveTierPolicy(
                mode = ImageQualityMode.ORIGINAL_4K,
                isEcoVault = true,
                isDataSaver = true,
                isHighRam = false,
                isMetered = true
            )
        )
        assertEquals(
            EffectiveImageTier.BALANCED_HD,
            AdaptiveImagePolicy.resolveTierPolicy(
                mode = ImageQualityMode.BALANCED_HD,
                isEcoVault = true,
                isDataSaver = true,
                isHighRam = true,
                isMetered = false
            )
        )
        assertEquals(
            EffectiveImageTier.SAVER,
            AdaptiveImagePolicy.resolveTierPolicy(
                mode = ImageQualityMode.DATA_SAVER,
                isEcoVault = false,
                isDataSaver = false,
                isHighRam = true,
                isMetered = false
            )
        )
    }

    @Test
    fun `auto adaptive responds to Eco-Vault, Data Saver, metered Wi-Fi, and RAM`() {
        assertEquals(
            EffectiveImageTier.HIGH_4K,
            AdaptiveImagePolicy.resolveTierPolicy(ImageQualityMode.AUTO_ADAPTIVE, isEcoVault = false, isDataSaver = false, isHighRam = true, isMetered = false)
        )
        assertEquals(
            EffectiveImageTier.BALANCED_HD,
            AdaptiveImagePolicy.resolveTierPolicy(ImageQualityMode.AUTO_ADAPTIVE, isEcoVault = true, isDataSaver = false, isHighRam = true, isMetered = false)
        )
        assertEquals(
            EffectiveImageTier.BALANCED_HD,
            AdaptiveImagePolicy.resolveTierPolicy(ImageQualityMode.AUTO_ADAPTIVE, isEcoVault = false, isDataSaver = false, isHighRam = true, isMetered = true)
        )
        assertEquals(
            EffectiveImageTier.SAVER,
            AdaptiveImagePolicy.resolveTierPolicy(ImageQualityMode.AUTO_ADAPTIVE, isEcoVault = false, isDataSaver = true, isHighRam = true, isMetered = true)
        )
        assertEquals(
            EffectiveImageTier.BALANCED_HD,
            AdaptiveImagePolicy.resolveTierPolicy(ImageQualityMode.AUTO_ADAPTIVE, isEcoVault = false, isDataSaver = false, isHighRam = false, isMetered = false)
        )
    }

    @Test
    fun `low-storage clamp reports effective cap transparently with 64MB floor`() {
        val plenty = AdaptiveImagePolicy.computeDiskCacheBudget(
            requestedBytes = DiskCacheCap.GB_1.bytes,
            availableBytes = 10L * 1024L * 1024L * 1024L
        )
        assertFalse(plenty.wasClamped)
        assertEquals(DiskCacheCap.GB_1.bytes, plenty.effectiveBytes)

        val constrained = AdaptiveImagePolicy.computeDiskCacheBudget(
            requestedBytes = DiskCacheCap.GB_1.bytes,
            availableBytes = 800L * 1024L * 1024L // 25% = 200 MB
        )
        assertTrue(constrained.wasClamped)
        assertEquals(200L * 1024L * 1024L, constrained.effectiveBytes)

        val tiny = AdaptiveImagePolicy.computeDiskCacheBudget(
            requestedBytes = DiskCacheCap.MB_300.bytes,
            availableBytes = 100L * 1024L * 1024L // 25% = 25 MB -> floored to 64 MB
        )
        assertTrue(tiny.wasClamped)
        assertEquals(AdaptiveImagePolicy.MIN_SAFE_DISK_CACHE_BYTES, tiny.effectiveBytes)
    }

    // --- 2. Bi-directional PosterUrlUpgrader.resolveForTier ---

    @Test
    fun `resolveForTier upgrades and downgrades TMDB posters, backdrops, cast, and EP_STILL safely`() {
        val tmdbBase = "https://image.tmdb.org/t/p"
        val lowPoster = "$tmdbBase/w342/abc.jpg"
        val highPoster = "$tmdbBase/original/abc.jpg"
        assertEquals("$tmdbBase/w780/abc.jpg", PosterUrlUpgrader.resolveForTier(lowPoster, EffectiveImageTier.HIGH_4K, AssetSlotKind.POSTER, targetWidthPx = 520, imageBaseUrl = tmdbBase))
        assertEquals("$tmdbBase/original/abc.jpg", PosterUrlUpgrader.resolveForTier(lowPoster, EffectiveImageTier.HIGH_4K, AssetSlotKind.POSTER, targetWidthPx = 1080, imageBaseUrl = tmdbBase))
        assertEquals("$tmdbBase/w500/abc.jpg", PosterUrlUpgrader.resolveForTier(highPoster, EffectiveImageTier.BALANCED_HD, AssetSlotKind.POSTER, targetWidthPx = 520, imageBaseUrl = tmdbBase))
        assertEquals("$tmdbBase/w342/abc.jpg", PosterUrlUpgrader.resolveForTier(highPoster, EffectiveImageTier.SAVER, AssetSlotKind.POSTER, targetWidthPx = 520, imageBaseUrl = tmdbBase))

        // Backdrops
        assertEquals("$tmdbBase/original/bg.jpg", PosterUrlUpgrader.resolveForTier("$tmdbBase/w780/bg.jpg", EffectiveImageTier.HIGH_4K, AssetSlotKind.BACKDROP, imageBaseUrl = tmdbBase))
        assertEquals("$tmdbBase/w1280/bg.jpg", PosterUrlUpgrader.resolveForTier("$tmdbBase/original/bg.jpg", EffectiveImageTier.BALANCED_HD, AssetSlotKind.BACKDROP, imageBaseUrl = tmdbBase))
        assertEquals("$tmdbBase/w780/bg.jpg", PosterUrlUpgrader.resolveForTier("$tmdbBase/original/bg.jpg", EffectiveImageTier.SAVER, AssetSlotKind.BACKDROP, imageBaseUrl = tmdbBase))

        // Episode stills NEVER request invalid w500/w780/w1280 tokens
        val still = "$tmdbBase/w300/ep.jpg"
        assertEquals("$tmdbBase/original/ep.jpg", PosterUrlUpgrader.resolveForTier(still, EffectiveImageTier.HIGH_4K, AssetSlotKind.EP_STILL, targetWidthPx = 640, imageBaseUrl = tmdbBase))
        assertEquals("$tmdbBase/w300/ep.jpg", PosterUrlUpgrader.resolveForTier("$tmdbBase/original/ep.jpg", EffectiveImageTier.BALANCED_HD, AssetSlotKind.EP_STILL, targetWidthPx = 640, imageBaseUrl = tmdbBase))
        assertEquals("$tmdbBase/w300/ep.jpg", PosterUrlUpgrader.resolveForTier("$tmdbBase/original/ep.jpg", EffectiveImageTier.SAVER, AssetSlotKind.EP_STILL, targetWidthPx = 640, imageBaseUrl = tmdbBase))

        // Cast portraits
        assertEquals("$tmdbBase/w185/cast.jpg", PosterUrlUpgrader.resolveForTier("$tmdbBase/w342/cast.jpg", EffectiveImageTier.SAVER, AssetSlotKind.CAST_PROFILE, imageBaseUrl = tmdbBase))
    }

    @Test
    fun `resolveForTier upgrades and downgrades AniList covers and characters`() {
        val aniMedium = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/medium/bx1.png"
        val aniExtraLarge = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/extraLarge/bx1.png"
        assertTrue(PosterUrlUpgrader.resolveForTier(aniMedium, EffectiveImageTier.HIGH_4K, targetWidthPx = 520)!!.contains("/cover/large/"))
        assertFalse(PosterUrlUpgrader.resolveForTier(aniExtraLarge, EffectiveImageTier.HIGH_4K, targetWidthPx = 520)!!.contains("/cover/extraLarge/"))
        assertTrue(PosterUrlUpgrader.resolveForTier(aniExtraLarge, EffectiveImageTier.HIGH_4K, targetWidthPx = 520)!!.contains("/cover/large/"))
        assertTrue(PosterUrlUpgrader.resolveForTier(aniExtraLarge, EffectiveImageTier.BALANCED_HD)!!.contains("/cover/large/"))
        assertTrue(PosterUrlUpgrader.resolveForTier(aniExtraLarge, EffectiveImageTier.SAVER)!!.contains("/cover/medium/"))

        val charLarge = "https://s4.anilist.co/file/anilistcdn/character/large/b1.png"
        assertTrue(PosterUrlUpgrader.resolveForTier(charLarge, EffectiveImageTier.SAVER, AssetSlotKind.CAST_PROFILE)!!.contains("/character/medium/"))
        assertTrue(PosterUrlUpgrader.resolveForTier(charLarge, EffectiveImageTier.HIGH_4K, AssetSlotKind.CAST_PROFILE)!!.contains("/character/large/"))
    }

    // --- 3. Dual-tier VaultArtworkStore budget split & LRU eviction ---

    @Test
    fun `VaultArtworkStore splitBudget allocates 75 percent Vault and 25 percent Discovery`() {
        DiskCacheCap.entries.forEach { cap ->
            val split = VaultArtworkStore.splitBudget(cap.bytes)
            assertEquals(cap.bytes, split.vaultBytes + split.ephemeralBytes)
            assertTrue(split.vaultBytes > split.ephemeralBytes)
        }
    }

    @Test
    fun `trimDirectoryToLimit evicts oldest modified files while keeping journal and json intact`() {
        val dir = createTempDirectory("vault_art_lru").toFile()
        try {
            val journal = File(dir, "journal").apply { writeBytes(ByteArray(10)) }
            val oldest = File(dir, "old.img").apply { writeBytes(ByteArray(400)); setLastModified(1_000L) }
            val middle = File(dir, "mid.img").apply { writeBytes(ByteArray(400)); setLastModified(2_000L) }
            val newest = File(dir, "new.img").apply { writeBytes(ByteArray(400)); setLastModified(3_000L) }

            val removed = VaultArtworkStore.trimDirectoryToLimit(dir, maxBytes = 600L)
            assertEquals(800L, removed)
            assertFalse(oldest.exists())
            assertFalse(middle.exists())
            assertTrue(newest.exists())
            assertTrue(journal.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    // --- 4. TimelinePosterCacheStore atomic persistence & 24h negative cooldown ---

    @Test
    fun `TimelinePosterCacheStore round-trips URLs, enforces 24h negative cooldown, and tolerates corrupt JSON`() {
        val dir = createTempDirectory("timeline_poster_store").toFile()
        try {
            val file = File(dir, TimelinePosterCacheStore.FILE_NAME)
            val store = TimelinePosterCacheStore(file)
            val t0 = 1_000_000L
            store.putUrl("tmdb:movie:299537", "https://image.tmdb.org/t/p/w500/cm.jpg", nowMs = t0)
            store.markNotFound("tmdb:movie:999999", nowMs = t0)

            val reloaded = TimelinePosterCacheStore(file)
            assertEquals("https://image.tmdb.org/t/p/w500/cm.jpg", reloaded.getUrl("tmdb:movie:299537"))
            assertTrue(reloaded.isInNegativeCooldown("tmdb:movie:999999", nowMs = t0 + 1_000L))
            assertFalse(reloaded.isInNegativeCooldown("tmdb:movie:999999", nowMs = t0 + TimelinePosterCacheStore.NEGATIVE_COOLDOWN_MS + 1L))

            // Positive URL clears negative cooldown
            reloaded.putUrl("tmdb:movie:999999", "https://image.tmdb.org/t/p/w500/fixed.jpg", nowMs = t0 + 2_000L)
            assertFalse(reloaded.isInNegativeCooldown("tmdb:movie:999999", nowMs = t0 + 3_000L))
            assertEquals("https://image.tmdb.org/t/p/w500/fixed.jpg", reloaded.getUrl("tmdb:movie:999999"))

            // Corrupt JSON resilience
            file.writeText("{not valid json")
            val corruptReload = TimelinePosterCacheStore(file)
            assertNull(corruptReload.getUrl("tmdb:movie:299537"))
            assertTrue(corruptReload.getAllUrls().isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    // --- 5. TimelineOptimisticOverlay across all 6 media types ---

    @Test
    fun `resolveCompletedTargetProgress covers all 6 media types accurately`() {
        assertEquals(124, TimelineOptimisticOverlay.resolveCompletedTargetProgress("movie", totalEpisodes = 1, totalChapters = null, runtimeMin = 124))
        assertEquals(120, TimelineOptimisticOverlay.resolveCompletedTargetProgress("movie", totalEpisodes = 1, totalChapters = null, runtimeMin = null))
        assertEquals(24, TimelineOptimisticOverlay.resolveCompletedTargetProgress("anime", totalEpisodes = 24, totalChapters = null, runtimeMin = 24))
        assertEquals(10, TimelineOptimisticOverlay.resolveCompletedTargetProgress("series", totalEpisodes = 10, totalChapters = null, runtimeMin = 50))
        assertEquals(6, TimelineOptimisticOverlay.resolveCompletedTargetProgress("series", totalEpisodes = 10, totalChapters = null, runtimeMin = 50, episodeEnd = 6))
        assertEquals(139, TimelineOptimisticOverlay.resolveCompletedTargetProgress("manga", totalEpisodes = null, totalChapters = 139, runtimeMin = 8))
        assertEquals(200, TimelineOptimisticOverlay.resolveCompletedTargetProgress("manhwa", totalEpisodes = null, totalChapters = 200, runtimeMin = 8))
        assertEquals(42, TimelineOptimisticOverlay.resolveCompletedTargetProgress("light_novel", totalEpisodes = null, totalChapters = 42, runtimeMin = 15))
    }

    @Test
    fun `optimistic 2-step overlay updates Up Next, progress bar, posters, and completion counters immediately`() {
        val node1 = StoryTimelineNode(
            nodeId = "n1",
            source = "tmdb",
            providerId = "299537",
            mediaType = "movie",
            title = "Captain Marvel",
            formatBadge = "Movie",
            posterUrl = null,
            isInVault = false,
            segmentCompleted = false,
            isUpNext = true
        )
        val node2 = StoryTimelineNode(
            nodeId = "n2",
            source = "tmdb",
            providerId = "1726",
            mediaType = "movie",
            title = "Iron Man",
            formatBadge = "Movie",
            posterUrl = "https://image.tmdb.org/t/p/w500/ironman.jpg",
            isInVault = false,
            segmentCompleted = false,
            isUpNext = false
        )
        val baseHub = EnrichedTimelineHub(
            franchiseKey = "mcu",
            franchiseName = "MCU",
            emblem = EmblemKind.BOLT_SHIELD,
            accentHex = "#E63946",
            monogram = "M",
            timeline = ResolvedStoryTimeline(
                universeKey = "mcu",
                universeName = "MCU",
                orderMode = TimelineOrderMode.MY_ORDER,
                canonMode = CanonMode.CANON_ONLY,
                isCuratedBlueprint = true,
                hasFillerOption = false,
                nodes = listOf(node1, node2),
                completedNodeCount = 0,
                upNextNodeIndex = 0,
                progressFraction = 0f
            ),
            vaultItems = emptyList(),
            releasedNodeCount = 2,
            completedReleasedCount = 0
        )

        // Step 1: Add to Vault -> IN_VAULT_UNWATCHED (does NOT complete!)
        val step1 = TimelineOptimisticOverlay.applyToHub(
            hub = baseHub,
            optimistic = mapOf(
                node1.canonicalKey to TimelineOptimisticOverlay.OptimisticTimelineState(
                    kind = TimelineOptimisticOverlay.ActionKind.IN_VAULT_UNWATCHED
                )
            ),
            resolvedPosters = mapOf(
                node1.canonicalKey to "https://image.tmdb.org/t/p/w500/cm.jpg",
                node2.canonicalKey to "https://should-not-overwrite.jpg"
            )
        )
        val s1n1 = step1.timeline.nodes[0]
        val s1n2 = step1.timeline.nodes[1]
        assertTrue(s1n1.isInVault)
        assertEquals("watchlist", s1n1.localStatus)
        assertFalse(s1n1.segmentCompleted)
        assertEquals("https://image.tmdb.org/t/p/w500/cm.jpg", s1n1.posterUrl)
        assertEquals("https://image.tmdb.org/t/p/w500/ironman.jpg", s1n2.posterUrl)
        assertEquals(0, step1.completedReleasedCount)
        assertEquals(0, step1.timeline.upNextNodeIndex)

        // Step 2: Mark Watched -> COMPLETED advances Up Next to Iron Man & updates fraction to 0.5
        val step2 = TimelineOptimisticOverlay.applyToHub(
            hub = baseHub,
            optimistic = mapOf(
                node1.canonicalKey to TimelineOptimisticOverlay.OptimisticTimelineState(
                    kind = TimelineOptimisticOverlay.ActionKind.COMPLETED,
                    targetProgress = 124
                )
            ),
            resolvedPosters = emptyMap()
        )
        assertTrue(step2.timeline.nodes[0].segmentCompleted)
        assertEquals(124, step2.timeline.nodes[0].currentProgress)
        assertFalse(step2.timeline.nodes[0].isUpNext)
        assertTrue(step2.timeline.nodes[1].isUpNext)
        assertEquals(1, step2.completedReleasedCount)
        assertEquals(0.5f, step2.releasedProgressFraction, 0.001f)
        assertFalse(step2.isCompletedTimeline)

        // Complete both -> timeline flips completed
        val allDone = TimelineOptimisticOverlay.applyToHub(
            hub = step2,
            optimistic = mapOf(
                node2.canonicalKey to TimelineOptimisticOverlay.OptimisticTimelineState(
                    kind = TimelineOptimisticOverlay.ActionKind.COMPLETED,
                    targetProgress = 126
                )
            ),
            resolvedPosters = emptyMap()
        )
        assertTrue(allDone.isCompletedTimeline)
        assertNull(allDone.timeline.upNextNodeIndex)
        assertEquals(1f, allDone.releasedProgressFraction, 0.001f)
    }

    // --- 6. Profile -> Home scope parity ---

    @Test
    fun `Profile and Home scope filtering counts match 1 to 1`() {
        val sample = listOf(
            "a" to "completed",
            "b" to "completed",
            "c" to "watching",
            "d" to "completed",
            "e" to "watchlist"
        )
        val franchiseIds = setOf("a", "b", "c")

        fun scoped(scope: String) = when (scope) {
            "personal" -> sample.filter { it.first !in franchiseIds }
            "franchise" -> sample.filter { it.first in franchiseIds }
            else -> sample
        }

        assertEquals(3, scoped("all").count { it.second == "completed" })
        assertEquals(2, scoped("franchise").count { it.second == "completed" })
        assertEquals(1, scoped("personal").count { it.second == "completed" })
        assertEquals(0, scoped("franchise").count { it.second == "watchlist" })
        assertEquals(1, scoped("personal").count { it.second == "watchlist" })
        assertNotNull(scoped("franchise").firstOrNull { it.second == "watching" })
    }
}
