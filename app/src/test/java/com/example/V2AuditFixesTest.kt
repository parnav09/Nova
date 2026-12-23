package com.example

import com.example.data.local.BackupEngine
import com.example.data.local.BackupParseResult
import com.example.data.local.MediaItemEntity
import com.example.data.local.SettingEntity
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.TrackingEngine
import com.example.domain.UniversalSearchEngine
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
        assertFalse(BackupEngine.isExportableSettingKey("ongoing_alert:abc:e5:2026-12-20"))
        assertFalse(BackupEngine.isExportableSettingKey("ongoing_tracker_last_run_at"))
        assertFalse(BackupEngine.isExportableSettingKey("pending_offline_sync_flag"))
        assertFalse(BackupEngine.isExportableSettingKey("last_auto_sweep_at"))
        assertFalse(BackupEngine.isExportableSettingKey("smart_tag_backfill_ver"))
        assertTrue(BackupEngine.isExportableSettingKey("display_name"))
        assertTrue(BackupEngine.isExportableSettingKey("remind_me_keys"))
    }

    @Test
    fun backupEngine_exposesExportTimeUtcAndRejectsForeignJson() {
        val sampleItem = MediaItemEntity(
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
            items = listOf(sampleItem),
            tags = emptyList(),
            itemTags = emptyList(),
            links = emptyList(),
            notes = emptyList(),
            progressLogs = emptyList(),
            ghostMemory = emptyList(),
            settings = listOf(
                SettingEntity("display_name", "Captain"),
                SettingEntity("ongoing_alert:id_1:e1000:2026-12-01", "1"),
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
}
