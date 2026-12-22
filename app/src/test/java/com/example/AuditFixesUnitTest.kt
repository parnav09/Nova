package com.example

import com.example.data.local.BackupEngine
import com.example.data.local.BackupParseResult
import com.example.data.local.ItemTagEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.SettingEntity
import com.example.data.local.TagEntity
import com.example.domain.CanonicalGenreNormalizer
import com.example.domain.CanonMode
import com.example.domain.EmblemKind
import com.example.domain.EnrichedTimelineHub
import com.example.domain.FranchiseTagHubBuilder
import com.example.domain.PosterUrlUpgrader
import com.example.domain.ResolvedStoryTimeline
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryOrderBlueprint
import com.example.domain.StoryTimelineNode
import com.example.domain.TimelineOrderMode
import com.example.domain.TimelineRecheckRecord
import com.example.domain.TimelineRecheckScheduler
import com.example.platform.PhantomProfiler
import com.example.ui.theme.PerformanceTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class AuditFixesUnitTest {

    private fun makeItem(
        id: String,
        source: String = "anilist",
        providerId: String = id,
        title: String,
        mediaType: String = "anime",
        status: String = "watching",
        publicRating: Float? = null,
        userRating: Float? = null
    ) = MediaItemEntity(
        id = id,
        source = source,
        providerId = providerId,
        mediaType = mediaType,
        title = title,
        titleNorm = title.trim().lowercase(),
        status = status,
        publicRating = publicRating,
        userRating = userRating,
        createdAt = 1000L,
        updatedAt = 2000L,
        lastProgressAt = 2000L
    )

    @Test
    fun canonicalGenreNormalizer_splitsSciFiSlashFantasyIntoBothCanonicalGenres() {
        assertEquals(
            listOf("Sci-Fi", "Fantasy"),
            CanonicalGenreNormalizer.expandAndNormalizeTagName("Sci-Fi/Fantasy")
        )
        assertEquals(
            listOf("Sci-Fi", "Fantasy"),
            CanonicalGenreNormalizer.expandAndNormalizeTagName("Sci-Fi & Fantasy")
        )
        assertEquals(
            listOf("Action", "Adventure"),
            CanonicalGenreNormalizer.expandAndNormalizeTagName("Action & Adventure")
        )
    }

    @Test
    fun franchiseTagHubBuilder_excludesDroppedFranchiseItemFromPersonalAndPreservesUserTags() {
        val mcuBp = StoryOrderBlueprint(
            key = "mcu",
            name = "Marvel Cinematic Universe",
            providerScope = "tmdb",
            matchProviderKeys = setOf("tmdb:299534", "tmdb:299536"),
            accentHex = "#E23636"
        )
        val catalog = StoryBlueprintCatalog(version = 1, blueprints = listOf(mcuBp))

        val activeMcu = makeItem(id = "i1", source = "tmdb", providerId = "299534", title = "Avengers: Endgame", mediaType = "movie", status = "completed")
        val droppedMcu = makeItem(id = "i2", source = "tmdb", providerId = "299536", title = "Avengers: Infinity War", mediaType = "movie", status = "dropped")
        val personal = makeItem(id = "i3", source = "anilist", providerId = "5114", title = "Fullmetal Alchemist: Brotherhood", status = "watching")

        val userLegacyNameTag = TagEntity(id = "t_user", name = "Multiverse", colorHex = "#00D1FF", createdAt = 1L)
        val autoLegacyNameTag = TagEntity(id = "t_legacy", name = "Galactic", colorHex = "#00D1FF", createdAt = 1L)
        val actionTag = TagEntity(id = "t_action", name = "Action", colorHex = "#FF6B6B", createdAt = 1L)

        val itemTags = listOf(
            ItemTagEntity("i1", "t_action"),
            ItemTagEntity("i3", "t_action"),
            ItemTagEntity("i3", "t_user"),
            ItemTagEntity("i3", "t_legacy")
        )

        val model = FranchiseTagHubBuilder.build(
            allItems = listOf(activeMcu, droppedMcu, personal),
            allTags = listOf(userLegacyNameTag, autoLegacyNameTag, actionTag),
            itemTags = itemTags,
            blueprintCatalog = catalog,
            userCreatedTagNamesLower = setOf("multiverse")
        )

        // Dropped franchise item MUST NOT leak into Personal Vault items
        assertEquals(listOf("i3"), model.personalItems.map { it.id })
        assertTrue(model.franchiseItemIds.contains("i1"))
        assertTrue(model.franchiseItemIds.contains("i2"))

        // Sub-tag counts populated on Franchise Hub
        val mcuHub = model.franchiseHubs.first { it.franchiseKey == "mcu" }
        assertEquals(1, mcuHub.subTagCounts["t_action"])

        // User-created tag matching a legacy nickname name is preserved; unflagged legacy nickname is hidden
        val globalNames = model.studioGenreCustomTags.map { it.first.name }
        assertTrue("User-created 'Multiverse' tag must survive", globalNames.contains("Multiverse"))
        assertFalse("Auto legacy nickname 'Galactic' must stay hidden", globalNames.contains("Galactic"))
    }

    @Test
    fun backupEngine_excludesTimelineRecheckRoundsFloatsAndNormalizesCustomKey() {
        assertFalse(BackupEngine.isExportableSettingKey("timeline_recheck:mcu"))
        assertFalse(BackupEngine.isExportableSettingKey("timeline_recheck:jujutsukaisen"))
        assertTrue(BackupEngine.isExportableSettingKey("perf_tier"))

        assertEquals(
            "custom:anime:my custom show",
            BackupEngine.canonicalCustomKey("custom", "  My Custom Show  ", "ANIME")
        )
        assertNull(BackupEngine.canonicalCustomKey("anilist", "Naruto", "anime"))

        val item = makeItem(
            id = "c1",
            source = "custom",
            providerId = "custom_1",
            title = "My Custom Show",
            publicRating = 8.7f,
            userRating = 9.35f
        )
        val json = BackupEngine.serialize(
            items = listOf(item),
            tags = emptyList(),
            itemTags = emptyList(),
            links = emptyList(),
            notes = emptyList(),
            progressLogs = emptyList(),
            ghostMemory = emptyList(),
            settings = listOf(
                SettingEntity("perf_tier", "auto"),
                SettingEntity("timeline_recheck:mcu", "{}")
            )
        )
        assertFalse("Serialized backup must not include float noise like 8.6999998", json.contains("8.6999"))
        val parsed = BackupEngine.parseAndValidate(json)
        assertTrue(parsed is BackupParseResult.Valid)
        val payload = (parsed as BackupParseResult.Valid).payload
        assertEquals(listOf("perf_tier"), payload.settings.map { it.key })
        assertEquals(8.7f, payload.items.first().publicRating)
        assertEquals(9.35f, payload.items.first().userRating)
    }

    @Test
    fun timelineRecheckScheduler_usesDeviceJitterSeedAndIgnoresManualUncheckReopen() {
        val node = StoryTimelineNode(
            nodeId = "n1",
            source = "anilist",
            providerId = "113415",
            mediaType = "anime",
            title = "Jujutsu Kaisen",
            formatBadge = "TV",
            releaseDate = "2020-10-03",
            isUpcoming = false,
            segmentCompleted = false
        )
        val hub = EnrichedTimelineHub(
            franchiseKey = "jujutsukaisen",
            franchiseName = "Jujutsu Kaisen",
            emblem = EmblemKind.CURSED_SPIRAL,
            accentHex = "#6C5CE7",
            monogram = "JK",
            timeline = ResolvedStoryTimeline(
                universeKey = "jujutsukaisen",
                universeName = "Jujutsu Kaisen",
                orderMode = TimelineOrderMode.MY_ORDER,
                canonMode = CanonMode.CANON_ONLY,
                isCuratedBlueprint = true,
                hasFillerOption = false,
                nodes = listOf(node)
            ),
            vaultItems = emptyList(),
            isCompletedTimeline = false
        )

        val sameSig = TimelineRecheckScheduler.computeNodeSignature(listOf(node))
        val prevCompleted = TimelineRecheckRecord(
            franchiseKey = "jujutsukaisen",
            lastCheckedAtMs = 1_000L,
            lastKnownStatus = "completed",
            lastNodeSignature = sameSig,
            lastNotifiedFingerprint = "",
            nextDueAtMs = 2_000L
        )

        // User manually unchecked an episode -> status became "watching", but node signature is identical -> NO fake alert!
        val (recA, alertA) = TimelineRecheckScheduler.evaluateTimelineChangeAlert(hub, prevCompleted, nowMs = 10_000L, deviceJitterSeed = "device_alpha")
        assertNull("Manual episode uncheck must not trigger a fake reopen notification", alertA)

        // Different device seeds produce different jittered next-due times
        val (recB, _) = TimelineRecheckScheduler.evaluateTimelineChangeAlert(hub, prevCompleted, nowMs = 10_000L, deviceJitterSeed = "device_beta_99")
        assertNotEquals("Device jitter seeds should spread recheck times across users", recA.nextDueAtMs, recB.nextDueAtMs)
    }

    @Test
    fun phantomProfiler_tightens60HzApexAutoPromotionRamThreshold() {
        assertEquals(
            PerformanceTier.ADAPTIVE,
            PhantomProfiler.recommendTier(
                memoryGb = 6.0f,
                isLowRam = false,
                isPowerSaveMode = false,
                batteryPercent = 80,
                isCharging = false,
                maxRefreshHz = 60
            )
        )
        assertEquals(
            PerformanceTier.APEX,
            PhantomProfiler.recommendTier(
                memoryGb = 8.0f,
                isLowRam = false,
                isPowerSaveMode = false,
                batteryPercent = 80,
                isCharging = false,
                maxRefreshHz = 60
            )
        )
    }

    @Test
    fun posterUrlUpgrader_respectsAllWidthBucketsForPostersAndBackdrops() {
        val raw = "https://image.tmdb.org/t/p/w185/p.jpg"
        assertEquals("https://image.tmdb.org/t/p/w342/p.jpg", PosterUrlUpgrader.upgradeForWidth(raw, 342, isBackdrop = false))
        assertEquals("https://image.tmdb.org/t/p/w500/p.jpg", PosterUrlUpgrader.upgradeForWidth(raw, 480, isBackdrop = false))
        assertEquals("https://image.tmdb.org/t/p/w780/p.jpg", PosterUrlUpgrader.upgradeForWidth(raw, 720, isBackdrop = false))
        assertEquals("https://image.tmdb.org/t/p/original/p.jpg", PosterUrlUpgrader.upgradeForWidth(raw, 1080, isBackdrop = false))

        val bg = "https://image.tmdb.org/t/p/w300/b.jpg"
        assertEquals("https://image.tmdb.org/t/p/w780/b.jpg", PosterUrlUpgrader.upgradeForWidth(bg, 500, isBackdrop = true))
        assertEquals("https://image.tmdb.org/t/p/w1280/b.jpg", PosterUrlUpgrader.upgradeForWidth(bg, 720, isBackdrop = true))
        assertEquals("https://image.tmdb.org/t/p/original/b.jpg", PosterUrlUpgrader.upgradeForWidth(bg, 1200, isBackdrop = true))
    }
}
