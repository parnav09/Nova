package com.example

import com.example.data.local.BackupEngine
import com.example.data.local.BackupParseResult
import com.example.data.local.SettingEntity
import com.example.data.local.VaultWorkView
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.TrackingEngine
import com.example.domain.TrendingLoopBuffer
import com.example.domain.UniverseDiscoveryFeedEngine
import com.example.domain.UniversalSearchEngine
import com.example.ui.UniverseState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class V2AuditFixesTest {

    @Test
    fun backupEngine_excludesTransientAndDedupSettingKeys() {
        assertFalse(BackupEngine.isExportableSettingKey("radar_fp:abc"))
        assertFalse(BackupEngine.isExportableSettingKey("timeline_recheck:mcu"))
        assertFalse(BackupEngine.isExportableSettingKey("pending_offline_sync_flag"))
        assertFalse(BackupEngine.isExportableSettingKey("last_auto_sweep_at"))
        assertFalse(BackupEngine.isExportableSettingKey("smart_tag_backfill_ver"))
        assertTrue(BackupEngine.isExportableSettingKey("display_name"))
        assertTrue(BackupEngine.isExportableSettingKey("remind_me_keys"))
    }

    @Test
    fun backupEngine_exposesExportTimeUtcAndRejectsForeignJson() {
        val sampleItem = VaultWorkView.create(
            id = "id_1",
            source = "anilist",
            providerId = "21",
            mediaType = "anime",
            title = "One Piece",
            titleNorm = "one piece",
            status = "watching",
            createdAt = 1000L,
            updatedAt = 2000L,
            lastProgressAt = 2000L
        )
        val ts = 1_766_500_000_000L
        val json = BackupEngine.serialize(
            vaultWorks = listOf(sampleItem.work),
            seasonUnits = sampleItem.units,
            franchiseGroups = emptyList(),
            tags = emptyList(),
            itemTags = emptyList(),
            links = emptyList(),
            notes = emptyList(),
            progressLogs = emptyList(),
            ghostMemory = emptyList(),
            settings = listOf(
                SettingEntity("display_name", "Captain"),
                SettingEntity("radar_fp:id_1", "abc"),
                SettingEntity("pending_offline_sync_flag", "true")
            ),
            nowUtcMs = ts
        )
        val parsed = BackupEngine.parseAndValidate(json)
        assertTrue(parsed is BackupParseResult.Valid)
        val payload = (parsed as BackupParseResult.Valid).payload
        assertEquals(ts, payload.exportTimeUtc)
        assertEquals(1, payload.settings.size)
        assertEquals("display_name", payload.settings.first().key)

        val foreign = BackupEngine.parseAndValidate("""{"hello":"world"}""")
        assertTrue(foreign is BackupParseResult.Invalid)
        assertEquals("foreign", (foreign as BackupParseResult.Invalid).code)
    }

    @Test
    fun universalSearchEngine_supportsDynamicYearsAndUpcomingRollover() {
        val chips = UniversalSearchEngine.YEAR_CHIPS
        val expectedYear = UniversalSearchEngine.currentYear()
        assertEquals(expectedYear.toString(), chips.first().first)
        assertTrue(chips.any { it.first == "classic" })

        val item2027 = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "999",
            mediaType = "movie",
            title = "Future Film",
            releaseDate = "2027-06-15",
            airingStatus = "unknown",
            publicRating = null
        )
        assertTrue(UniversalSearchEngine.matchesYear(item2027, "2027"))
        assertTrue(UniversalSearchEngine.matchesYear(item2027, "2020s"))
        assertFalse(UniversalSearchEngine.matchesYear(item2027, "2025"))
        assertTrue(UniversalSearchEngine.matchesDiscoveryTag(item2027, "upcoming"))
    }

    @Test
    fun trackingEngine_isUnreleasedRespectsReleaseDateWhenStatusUnknown() {
        assertTrue(
            TrackingEngine.isUnreleased(
                airingStatus = "unknown",
                isOngoing = false,
                airedCount = null,
                total = 1,
                releaseDate = "2099-05-01"
            )
        )
        assertFalse(
            TrackingEngine.isUnreleased(
                airingStatus = "unknown",
                isOngoing = false,
                airedCount = null,
                total = 1,
                releaseDate = "2020-05-01"
            )
        )
    }

    @Test
    fun universeState_defaultsToNotLoadingSoDeferredColdStartNeverStalls() {
        val state = UniverseState()
        assertFalse(state.isLoading)
    }

    @Test
    fun trendingLoopBuffer_placesSeamDividerAndGatesWrapHapticForEcoVaultAndToggle() {
        val poolSize = 48
        val start = TrendingLoopBuffer.startIndex(poolSize)
        assertTrue(TrendingLoopBuffer.isLoopSeamAfter(poolSize - 1, poolSize))
        assertFalse(TrendingLoopBuffer.isLoopSeamAfter(0, poolSize))
        assertFalse(TrendingLoopBuffer.isLoopSeamAfter(20, poolSize))
        assertFalse(TrendingLoopBuffer.isLoopSeamAfter(1, 2))

        // Normal adjacent card swipe -> NEVER triggers haptic
        assertFalse(
            TrendingLoopBuffer.shouldTriggerWrapHaptic(
                previousVirtualIdx = start + 10,
                currentVirtualIdx = start + 11,
                itemCount = poolSize,
                hapticsEnabled = true,
                isEcoVault = false
            )
        )
        // Crossing loop seam divider -> triggers once when enabled & not Eco-Vault
        assertTrue(
            TrendingLoopBuffer.shouldTriggerWrapHaptic(
                previousVirtualIdx = start + poolSize - 1,
                currentVirtualIdx = start + poolSize,
                itemCount = poolSize,
                hapticsEnabled = true,
                isEcoVault = false
            )
        )
        // Backward seam wrap -> triggers when enabled & not Eco-Vault
        assertTrue(
            TrendingLoopBuffer.shouldTriggerWrapHaptic(
                previousVirtualIdx = start,
                currentVirtualIdx = start - 1,
                itemCount = poolSize,
                hapticsEnabled = true,
                isEcoVault = false
            )
        )
        // Haptics disabled -> never triggers
        assertFalse(
            TrendingLoopBuffer.shouldTriggerWrapHaptic(
                previousVirtualIdx = start + poolSize - 1,
                currentVirtualIdx = start + poolSize,
                itemCount = poolSize,
                hapticsEnabled = false,
                isEcoVault = false
            )
        )
        // Eco-Vault active -> never triggers
        assertFalse(
            TrendingLoopBuffer.shouldTriggerWrapHaptic(
                previousVirtualIdx = start + poolSize - 1,
                currentVirtualIdx = start + poolSize,
                itemCount = poolSize,
                hapticsEnabled = true,
                isEcoVault = true
            )
        )
    }

    @Test
    fun universeDiscoveryFeedEngine_buildHeroPoolDeduplicatesPrioritizesPostersAndCapsAt50() {
        fun item(id: String, poster: String? = "https://img/$id.jpg") = UnifiedMediaSummary(
            source = "tmdb",
            providerId = id,
            mediaType = "movie",
            title = "Title $id",
            posterUrl = poster,
            publicRating = 8.0f
        )

        val primary = listOf(
            item("no_poster", poster = null),
            item("1"),
            item("2"),
            item("1") // duplicate
        )
        val overflow = (2..60).map { item(it.toString()) }

        val pool = UniverseDiscoveryFeedEngine.buildHeroPool(primary = primary, overflow = overflow)
        assertEquals(TrendingLoopBuffer.MAX_TRENDING_POOL, pool.size)
        assertEquals("1", pool.first().providerId)
        assertEquals(pool.size, pool.map { "${it.source}:${it.providerId}" }.toSet().size)
        assertTrue(pool.all { !it.posterUrl.isNullOrBlank() })
    }
}
