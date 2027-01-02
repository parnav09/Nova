package com.example

import com.example.data.local.BackupEngine
import com.example.data.local.BackupParseResult
import com.example.data.local.DraftEntity
import com.example.data.local.FranchiseGroupEntity
import com.example.data.local.GhostMemoryEntity
import com.example.data.local.RadarStateEntity
import com.example.data.local.SettingEntity
import com.example.data.local.VaultWorkView
import com.example.platform.PhantomProfiler
import com.example.ui.theme.NovaTierConfig
import com.example.ui.theme.PerformanceTier
import org.json.JSONArray
import org.json.JSONObject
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
class PerformanceAndBackupV2UnitTest {

    @Test
    fun phantomProfiler_recommendTier_handlesRefreshRateRamAndBattery() {
        // 144Hz flagship with 4GB RAM -> Apex Mode
        assertEquals(
            PerformanceTier.APEX,
            PhantomProfiler.recommendTier(
                memoryGb = 4.0f,
                isLowRam = false,
                isPowerSaveMode = false,
                batteryPercent = 85,
                isCharging = false,
                maxRefreshHz = 144
            )
        )
        // 60Hz mid-range with 4GB RAM -> Adaptive Mode
        assertEquals(
            PerformanceTier.ADAPTIVE,
            PhantomProfiler.recommendTier(
                memoryGb = 4.0f,
                isLowRam = false,
                isPowerSaveMode = false,
                batteryPercent = 70,
                isCharging = false,
                maxRefreshHz = 60
            )
        )
        // 60Hz 6GB stays ADAPTIVE (tightened threshold avoids thermal strain on mid-range SoCs)
        assertEquals(
            PerformanceTier.ADAPTIVE,
            PhantomProfiler.recommendTier(
                memoryGb = 6.0f,
                isLowRam = false,
                isPowerSaveMode = false,
                batteryPercent = 75,
                isCharging = false,
                maxRefreshHz = 60
            )
        )
        // 60Hz high-RAM (>=7.5GB) -> Apex Mode
        assertEquals(
            PerformanceTier.APEX,
            PhantomProfiler.recommendTier(
                memoryGb = 8.0f,
                isLowRam = false,
                isPowerSaveMode = false,
                batteryPercent = 75,
                isCharging = false,
                maxRefreshHz = 60
            )
        )
        // Battery Saver overrides 144Hz -> Eco-Vault
        assertEquals(
            PerformanceTier.ECO_VAULT,
            PhantomProfiler.recommendTier(
                memoryGb = 12.0f,
                isLowRam = false,
                isPowerSaveMode = true,
                batteryPercent = 90,
                isCharging = false,
                maxRefreshHz = 144
            )
        )
        // Low battery unplugged -> Eco-Vault
        assertEquals(
            PerformanceTier.ECO_VAULT,
            PhantomProfiler.recommendTier(
                memoryGb = 8.0f,
                isLowRam = false,
                isPowerSaveMode = false,
                batteryPercent = 15,
                isCharging = false,
                maxRefreshHz = 120
            )
        )
        // Low battery while charging stays Apex on 120Hz device
        assertEquals(
            PerformanceTier.APEX,
            PhantomProfiler.recommendTier(
                memoryGb = 8.0f,
                isLowRam = false,
                isPowerSaveMode = false,
                batteryPercent = 15,
                isCharging = true,
                maxRefreshHz = 120
            )
        )
        // Low RAM device -> Eco-Vault
        assertEquals(
            PerformanceTier.ECO_VAULT,
            PhantomProfiler.recommendTier(
                memoryGb = 2.0f,
                isLowRam = true,
                isPowerSaveMode = false,
                batteryPercent = 100,
                isCharging = true,
                maxRefreshHz = 60
            )
        )
    }

    @Test
    fun novaTierConfig_enforcesDistinctFourModeBehavior() {
        val apex = NovaTierConfig(activeTier = PerformanceTier.APEX, maxRefreshHz = 144)
        assertTrue(apex.allowModalBackdropBlur)
        assertTrue(apex.allowIdleBackfill)
        assertTrue(apex.allowPrefetch)
        assertTrue(apex.allowTabSlide)
        assertFalse(apex.trimMemoryOnTabSwitch)
        assertEquals(140, apex.posterCrossfadeMs)
        assertEquals(780, apex.posterCardWidth)

        val adaptive = NovaTierConfig(activeTier = PerformanceTier.ADAPTIVE, maxRefreshHz = 60)
        assertFalse(adaptive.allowModalBackdropBlur)
        assertTrue(adaptive.allowIdleBackfill)
        assertFalse(adaptive.allowPrefetch)
        assertTrue(adaptive.allowTabSlide)
        assertFalse(adaptive.trimMemoryOnTabSwitch)
        assertEquals(90, adaptive.posterCrossfadeMs)
        assertEquals(500, adaptive.posterCardWidth)

        val eco = NovaTierConfig(activeTier = PerformanceTier.ECO_VAULT, maxRefreshHz = 60)
        assertFalse(eco.allowModalBackdropBlur)
        assertFalse(eco.allowIdleBackfill)
        assertFalse(eco.allowPrefetch)
        assertFalse(eco.allowTabSlide)
        assertTrue(eco.trimMemoryOnTabSwitch)
        assertEquals(0, eco.posterCrossfadeMs)
        assertEquals(342, eco.posterCardWidth)

        // Reduced motion disables blur & crossfade even in Apex Mode
        val apexReduced = NovaTierConfig(activeTier = PerformanceTier.APEX, reducedMotion = true)
        assertFalse(apexReduced.allowModalBackdropBlur)
        assertEquals(0, apexReduced.posterCrossfadeMs)
    }

    @Test
    fun backupV2_roundTripsAllFieldsTablesAndPrettyPrintedChecksum() {
        val item = VaultWorkView.create(
            id = "u-1",
            source = "tmdb",
            providerId = "213375",
            mediaType = "series",
            title = "VisionQuest",
            titleNorm = "visionquest",
            status = "watchlist",
            episode = 0,
            userRating = 9.5f,
            providerSyncedAt = 1734000000000L,
            providerMissing = true,
            createdAt = 1000L,
            updatedAt = 2000L,
            lastProgressAt = 2000L
        )
        val franchise = FranchiseGroupEntity(
            groupId = "mcu",
            groupKey = "mcu",
            name = "Marvel Cinematic Universe",
            bannerUrl = "https://image.tmdb.org/t/p/w780/mcu.jpg",
            createdAt = 500L
        )
        val radar = RadarStateEntity(
            itemId = "u-1",
            lastCheckedAt = 3000L,
            lastKnownEpisodeCount = 8,
            lastKnownSeasonCount = 1,
            lastNotifiedAt = 2900L
        )
        val draft = DraftEntity(
            key = "add_custom",
            fieldsJson = "{\"title\":\"Blade\",\"mediaType\":\"movie\"}",
            imagePath = null,
            updatedAt = 4000L
        )
        val jsonOverrides = """{"mcu":true,"naruto":[26,97]}"""
        val settings = listOf(
            SettingEntity("tier_pref", "apex"),
            SettingEntity("timeline_content_filters_json", jsonOverrides),
            // Volatile/bloat/legacy keys must be excluded from export!
            SettingEntity("pre_restore_snapshot", "{\"huge\":true}"),
            SettingEntity("last_healed_catalog_ver", "3"),
            SettingEntity("quarantine_213305", "true"),
            SettingEntity("radar_fp:u-1", "abc"),
            SettingEntity("timeline_blueprints_etag", "W/\"123\""),
            SettingEntity("radar_last_run_at", "1734000000000"),
            SettingEntity("tag_schema_ver", "2"),
            SettingEntity("first_launch_done", "true"),
            SettingEntity("reminder_dismissals", "{}"),
            SettingEntity("last_backup_at", "1734000000000"),
            SettingEntity("timeline_skip_filler", "true"),
            SettingEntity("timeline_filler_overrides_json", jsonOverrides)
        )

        val serialized = BackupEngine.serialize(
            vaultWorks = listOf(item.work),
            seasonUnits = item.units,
            franchiseGroups = listOf(franchise),
            tags = emptyList(),
            itemTags = emptyList(),
            links = emptyList(),
            notes = emptyList(),
            progressLogs = emptyList(),
            ghostMemory = listOf(GhostMemoryEntity("tmdb:100", "completed", 1, 10, 0, 0, 999L)),
            settings = settings,
            radarStates = listOf(radar),
            drafts = listOf(draft)
        )

        val root = JSONObject(serialized)
        assertEquals(BackupEngine.FORMAT_SIGNATURE, root.getString("formatSignature"))
        assertEquals(BackupEngine.APP_IDENTITY, root.getString("appIdentity"))
        assertEquals(BackupEngine.APP_PACKAGE_ID, root.getString("appPackageId"))
        assertEquals(BackupEngine.CURRENT_SCHEMA_VERSION, root.getInt("schemaVersion"))
        assertEquals("SHA-256", root.getString("integrityAlgo"))
        assertEquals(64, root.getString("checksum").length)
        assertTrue(root.getString("backupId").isNotBlank())

        // Pretty-printing must keep canonical SHA-256 valid
        val pretty = root.toString(2)
        val parsed = BackupEngine.parseAndValidate(pretty)
        assertTrue("Expected valid parsed v4 backup, got $parsed", parsed is BackupParseResult.Valid)
        val payload = (parsed as BackupParseResult.Valid).payload
        assertFalse(payload.isLegacyV1)
        assertEquals(BackupEngine.CURRENT_SCHEMA_VERSION, payload.schemaVersion)
        assertEquals(1, payload.vaultWorks.size)
        val restoredWork = payload.vaultWorks.first()
        assertEquals(9.5f, restoredWork.userRating)
        assertEquals(1734000000000L, restoredWork.providerSyncedAt)
        assertTrue(restoredWork.providerMissing)
        assertEquals(BackupEngine.CURRENT_SCHEMA_VERSION, restoredWork.schemaVer)
        assertEquals(1, payload.seasonUnits.size)
        assertEquals(1, payload.franchiseGroups.size)
        assertEquals("Marvel Cinematic Universe", payload.franchiseGroups.first().name)
        assertEquals(1, payload.radarStates.size)
        assertEquals(8, payload.radarStates.first().lastKnownEpisodeCount)
        assertEquals(1, payload.drafts.size)
        assertEquals("{\"title\":\"Blade\",\"mediaType\":\"movie\"}", payload.drafts.first().fieldsJson)

        // Bloat/volatile settings excluded & JSON-encoded setting preserved verbatim
        val keys = payload.settings.map { it.key }.toSet()
        assertTrue("tier_pref" in keys)
        assertTrue("timeline_content_filters_json" in keys)
        assertFalse("pre_restore_snapshot" in keys)
        assertFalse("last_healed_catalog_ver" in keys)
        assertFalse("quarantine_213305" in keys)
        assertFalse("radar_fp:u-1" in keys)
        assertFalse("timeline_blueprints_etag" in keys)
        assertFalse("tag_schema_ver" in keys)
        assertFalse("first_launch_done" in keys)
        assertFalse("reminder_dismissals" in keys)
        assertFalse("last_backup_at" in keys)
        assertFalse("timeline_skip_filler" in keys)
        assertFalse("timeline_filler_overrides_json" in keys)
        assertEquals(
            jsonOverrides,
            payload.settings.first { it.key == "timeline_content_filters_json" }.value
        )
    }

    @Test
    fun backupV2_rejectsTamperedChecksumAndFabricatedForeignJson() {
        val sample = VaultWorkView.create(
            id = "i-1",
            source = "anilist",
            providerId = "21",
            mediaType = "anime",
            title = "One Piece",
            titleNorm = "one piece",
            status = "watching",
            episode = 1000,
            createdAt = 1000L,
            updatedAt = 2000L,
            lastProgressAt = 2000L
        )
        val validJson = BackupEngine.serialize(
            vaultWorks = listOf(sample.work),
            seasonUnits = sample.units,
            franchiseGroups = emptyList(),
            tags = emptyList(),
            itemTags = emptyList(),
            links = emptyList(),
            notes = emptyList(),
            progressLogs = emptyList(),
            ghostMemory = emptyList(),
            settings = emptyList()
        )

        // Tamper with rolledProgress without updating SHA-256
        val tamperedRoot = JSONObject(validJson)
        tamperedRoot.getJSONObject("payload").getJSONArray("vaultWorks").getJSONObject(0).put("rolledProgress", 1122)
        val tamperedRes = BackupEngine.parseAndValidate(tamperedRoot.toString())
        assertTrue(tamperedRes is BackupParseResult.Invalid)
        assertEquals("tampered", (tamperedRes as BackupParseResult.Invalid).code)

        // Arbitrary JSON resembling backup items without NOVA identity must be rejected
        val foreignJson = JSONObject().apply {
            put(
                "items",
                JSONArray().put(
                    JSONObject().apply {
                        put("title", "Random Show")
                        put("mediaType", "anime")
                        put("status", "watching")
                    }
                )
            )
        }.toString()
        val foreignRes = BackupEngine.parseAndValidate(foreignJson)
        assertTrue(foreignRes is BackupParseResult.Invalid)
        assertEquals("foreign", (foreignRes as BackupParseResult.Invalid).code)
    }

    @Test
    fun backupV2_acceptsAuthenticLegacyV1AndComputesCanonicalProviderKey() {
        val legacyV1 = JSONObject().apply {
            put("appIdentity", BackupEngine.APP_IDENTITY)
            put("schemaVersion", 1)
            put(
                "items",
                JSONArray().put(
                    JSONObject().apply {
                        put("id", "old-1")
                        put("source", "anilist")
                        put("providerId", "16498")
                        put("mediaType", "anime")
                        put("title", "Attack on Titan")
                        put("status", "completed")
                        put("episode", 89)
                    }
                )
            )
            put(
                "settings",
                JSONArray()
                    .put(JSONObject().put("key", "pre_restore_snapshot").put("value", "huge-blob"))
                    .put(JSONObject().put("key", "display_name").put("value", "Eren"))
            )
        }.toString()

        val parsed = BackupEngine.parseAndValidate(legacyV1)
        assertTrue(parsed is BackupParseResult.Valid)
        val payload = (parsed as BackupParseResult.Valid).payload
        assertTrue(payload.isLegacyV1)
        assertEquals(BackupEngine.CURRENT_SCHEMA_VERSION, payload.schemaVersion)
        assertEquals("Attack on Titan", payload.vaultWorks.first().title)
        assertEquals(listOf("display_name"), payload.settings.map { it.key })

        assertNotNull(BackupEngine.canonicalProviderKey("tmdb", "213375"))
        assertEquals("tmdb:213375", BackupEngine.canonicalProviderKey("TMDB", " 213375 "))
        assertNull(BackupEngine.canonicalProviderKey("custom", "123"))
        assertNull(BackupEngine.canonicalProviderKey("tmdb", ""))
    }
}
