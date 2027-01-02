package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.NovaRepository
import com.example.data.local.ItemLinkEntity
import com.example.data.local.VaultWorkView
import com.example.data.local.NovaDatabase
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.BlueprintCatalogParser
import com.example.domain.BlueprintNode
import com.example.domain.IdentityIntegrityGate
import com.example.domain.IdentityRejectReason
import com.example.domain.QuarantineRecord
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryOrderBlueprint
import kotlinx.coroutines.runBlocking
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FranchiseIntegrityUnitTest {

    private fun loadBundledCatalog(): StoryBlueprintCatalog {
        val candidates = listOf(
            File("src/main/assets/timeline_blueprints.json"),
            File("app/src/main/assets/timeline_blueprints.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate timeline_blueprints.json")
        return BlueprintCatalogParser.parseCatalog(file.readText())
    }

    @Test
    fun identityGate_blocksLibbyAndFnafAndMediaTypeOrYearMismatches() {
        val libby = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "213305",
            mediaType = "series",
            title = "Libby, Are You Home Yet?",
            releaseDate = "2022-11-17"
        )
        val libbyCheck = IdentityIntegrityGate.verifyProviderMatch(
            expectedTitle = "VisionQuest",
            expectedMediaType = "series",
            expectedReleaseDate = "2026-10-13",
            candidate = libby
        )
        assertFalse(libbyCheck.isVerified)
        assertEquals(IdentityRejectReason.TITLE_MISMATCH, libbyCheck.reason)

        val fnaf2 = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "1228246",
            mediaType = "movie",
            title = "Five Nights at Freddy's 2",
            releaseDate = "2025-12-05"
        )
        val fnafCheck = IdentityIntegrityGate.verifyProviderMatch(
            expectedTitle = "The Mandalorian and Grogu",
            expectedMediaType = "movie",
            expectedReleaseDate = "2026-05-22",
            candidate = fnaf2
        )
        assertFalse(fnafCheck.isVerified)
        assertEquals(IdentityRejectReason.TITLE_MISMATCH, fnafCheck.reason)

        // Genuine spaced/unspaced match passes cleanly
        val visionQuest = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "213375",
            mediaType = "series",
            title = "Vision Quest",
            releaseDate = "2026-10-13"
        )
        assertTrue(
            IdentityIntegrityGate.verifyProviderMatch(
                expectedTitle = "VisionQuest",
                expectedMediaType = "series",
                expectedReleaseDate = "2026-10-13",
                candidate = visionQuest
            ).isVerified
        )

        // Media-type mismatch rejected even with identical title
        val movieNotSeries = UnifiedMediaSummary(
            source = "tmdb",
            providerId = "555",
            mediaType = "movie",
            title = "Loki",
            releaseDate = "2021-06-09"
        )
        assertEquals(
            IdentityRejectReason.MEDIA_TYPE_MISMATCH,
            IdentityIntegrityGate.verifyProviderMatch("Loki", "series", "2021-06-09", candidate = movieNotSeries).reason
        )

        // Romaji alias passes via altTitles
        val aot = UnifiedMediaSummary(
            source = "anilist",
            providerId = "16498",
            mediaType = "anime",
            title = "Shingeki no Kyojin",
            englishTitle = "Attack on Titan",
            releaseDate = "2013-04-07"
        )
        assertTrue(
            IdentityIntegrityGate.verifyProviderMatch("Attack on Titan", "anime", "2013-04-07", candidate = aot).isVerified
        )

        // Fallback artwork rejects weak/unrelated match
        assertFalse(
            IdentityIntegrityGate.verifyFallbackArtwork("VisionQuest", "series", "2026-10-13", candidate = libby).isVerified
        )
    }

    @Test
    fun bundledCatalog_allFranchisesPassGlobalIntegrityAuditAndPhase6Present() {
        val catalog = loadBundledCatalog()
        assertTrue("Expected catalog v3+, got ${catalog.version}", catalog.version >= 3)
        assertTrue(catalog.blueprints.size >= 14)

        // MCU Phase 6 verification
        val mcu = catalog.blueprints.first { it.key == "mcu" }
        assertTrue(mcu.nodes.any { it.canonicalKey == "tmdb:213375" && it.title == "VisionQuest" && it.totalEpisodes == 8 })
        assertTrue(mcu.nodes.any { it.canonicalKey == "tmdb:1003596" && it.title == "Avengers: Doomsday" && it.releaseDate == "2026-12-18" })
        assertTrue(mcu.nodes.any { it.canonicalKey == "tmdb:1003598" && it.title == "Avengers: Secret Wars" && it.releaseDate == "2027-12-17" })
        assertFalse("Wrong Libby ID must never appear in MCU nodes", mcu.nodes.any { it.canonicalKey == "tmdb:213305" })
        assertFalse("Wrong Libby ID must never appear in MCU matchKeys", "tmdb:213305" in mcu.matchProviderKeys)

        // Star Wars verification
        val sw = catalog.blueprints.first { it.key == "starwars" }
        assertTrue(sw.nodes.any { it.canonicalKey == "tmdb:1228710" && it.title == "The Mandalorian and Grogu" })
        assertFalse("Wrong FNaF 2 ID must never appear in Star Wars nodes", sw.nodes.any { it.canonicalKey == "tmdb:1228246" })

        // Global invariant across EVERY bundled franchise
        val idToTitles = mutableMapOf<String, MutableSet<String>>()
        for (bp in catalog.blueprints) {
            val wrongKeys = bp.idCorrections.map { it.normalizedWrongKey }.toSet()
            for (node in bp.nodes) {
                val validId = node.providerId.all { it.isDigit() } ||
                    com.example.domain.SeasonPartConsolidator.isSymbolicPlaceholderId(node.providerId)
                assertTrue("ID must be numeric (or symbolic upcoming placeholder) for ${node.title}: ${node.providerId}", validId)
                assertFalse("Superseded wrongKey ${node.canonicalKey} leaked into ${bp.key}", node.canonicalKey in wrongKeys)
                idToTitles.getOrPut(node.canonicalKey) { mutableSetOf() }.add(node.title.lowercase())
            }
            for (mk in bp.matchProviderKeys) {
                assertFalse("Superseded wrongKey $mk leaked into ${bp.key} matchKeys", mk.lowercase() in wrongKeys)
            }
        }
        // Any shared canonical key across nodes must refer to the exact same title
        idToTitles.forEach { (key, titles) ->
            assertEquals("Conflicting titles share $key: $titles", 1, titles.size)
        }
    }

    @Test
    fun mergeCatalogs_newerBundledSupersedesStaleCacheAndNewerRemoteUpgrades() {
        val bundled = loadBundledCatalog()
        val staleCachedMcu = StoryOrderBlueprint(
            key = "mcu",
            name = "Marvel Cinematic Universe",
            providerScope = "tmdb",
            version = 1,
            nodes = listOf(
                BlueprintNode("tmdb", "213305", "series", "Vision Quest", "TV"),
                BlueprintNode("tmdb", "1726", "movie", "Iron Man", "MOVIE")
            )
        )
        val staleCache = StoryBlueprintCatalog(version = 1, blueprints = listOf(staleCachedMcu))

        val mergedWithStale = StoryBlueprintCatalog.mergeCatalogs(bundled, staleCache)
        val mcuAfterStale = mergedWithStale.blueprints.first { it.key == "mcu" }
        assertTrue(mcuAfterStale.nodes.any { it.canonicalKey == "tmdb:213375" })
        assertTrue(mcuAfterStale.nodes.any { it.canonicalKey == "tmdb:1003596" })
        assertFalse(mcuAfterStale.nodes.any { it.canonicalKey == "tmdb:213305" })

        val newerRemoteMcu = mcuAfterStale.copy(
            version = 4,
            nodes = mcuAfterStale.nodes + BlueprintNode("tmdb", "213305", "series", "Bad Stale Entry", "TV")
        )
        val remote = StoryBlueprintCatalog(version = 4, blueprints = listOf(newerRemoteMcu))
        val mergedWithRemote = StoryBlueprintCatalog.mergeCatalogs(bundled, remote)
        val mcuAfterRemote = mergedWithRemote.blueprints.first { it.key == "mcu" }
        assertEquals(4, mcuAfterRemote.version)
        assertFalse("idCorrections must strip superseded wrong keys even in newer remote manifests", mcuAfterRemote.nodes.any { it.canonicalKey == "tmdb:213305" })
    }

    @Test
    fun quarantineRecord_respectsSingleRecheckCooldownAndCatalogVersionBump() {
        val t0 = 1_000_000L
        val record = QuarantineRecord(
            canonicalKey = "tmdb:213305",
            expectedTitle = "VisionQuest",
            receivedTitle = "Libby, Are You Home Yet?",
            reason = "TITLE_MISMATCH",
            detectedAtMs = t0,
            catalogVersion = 3,
            recheckAttempts = 0
        )
        assertFalse(record.shouldRecheck(t0 + 60_000L, currentCatalogVersion = 3))
        assertTrue(record.shouldRecheck(t0 + IdentityIntegrityGate.RECHECK_COOLDOWN_MS + 1L, currentCatalogVersion = 3))
        assertTrue(record.shouldRecheck(t0 + 10_000L, currentCatalogVersion = 4))
        assertFalse(record.copy(recheckAttempts = 1).shouldRecheck(t0 + IdentityIntegrityGate.RECHECK_COOLDOWN_MS * 5, currentCatalogVersion = 3))
    }

    @Test
    fun reconcileAndHeal_replacesWrongLibbyNodeRelinksChainAndBlocksMismatchOverwrite() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val db = Room.inMemoryDatabaseBuilder(context, NovaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.novaDao()
            val repo = NovaRepository(db, dao)
            val catalog = loadBundledCatalog()

            val prev = VaultWorkView.create(
                id = "item_bnd", source = "tmdb", providerId = "969681", mediaType = "movie",
                title = "Spider-Man: Brand New Day", titleNorm = "spider man brand new day",
                status = "watchlist", franchiseId = "mcu", releaseDate = "2026-07-31",
                createdAt = 1L, updatedAt = 1L, lastProgressAt = 1L
            )
            val wrongLibby = VaultWorkView.create(
                id = "item_libby", source = "tmdb", providerId = "213305", mediaType = "series",
                title = "Libby, Are You Home Yet?", titleNorm = "libby are you home yet",
                status = "watching", episode = 2, franchiseId = "mcu", releaseDate = "2022-11-17",
                createdAt = 2L, updatedAt = 2L, lastProgressAt = 2L
            )
            val next = VaultWorkView.create(
                id = "item_doomsday", source = "tmdb", providerId = "1003596", mediaType = "movie",
                title = "Avengers: Doomsday", titleNorm = "avengers doomsday",
                status = "watchlist", franchiseId = "mcu", releaseDate = "2026-12-18",
                createdAt = 3L, updatedAt = 3L, lastProgressAt = 3L
            )
            dao.upsertWorks(listOf(prev.work, wrongLibby.work, next.work))
            (prev.units + wrongLibby.units + next.units).forEach { dao.upsertSeasonUnit(it) }
            dao.upsertLink(ItemLinkEntity(id = "l1", fromItemId = prev.id, toItemId = wrongLibby.id, relation = "suggested_path", createdAt = 1L))
            dao.upsertLink(ItemLinkEntity(id = "l2", fromItemId = wrongLibby.id, toItemId = next.id, relation = "suggested_path", createdAt = 2L))

            // First heal replaces Libby -> VisionQuest and re-links chain
            val healedIds = repo.reconcileAndHealTimelinesFromCatalog(catalog)
            assertEquals(1, healedIds.size)
            assertNull(dao.findActiveWorkByProvider("tmdb", "213305"))
            val visionQuestRow = dao.findActiveWorkByProvider("tmdb", "213375")
            assertNotNull(visionQuestRow)
            val visionQuest = VaultWorkView(visionQuestRow!!.work, visionQuestRow.units)
            assertEquals("VisionQuest", visionQuest.title)
            assertEquals("watchlist", visionQuest.status)

            val links = dao.getAllLinks()
            assertTrue(links.any { it.fromItemId == prev.id && it.toItemId == visionQuest.id })
            assertTrue(links.any { it.fromItemId == visionQuest.id && it.toItemId == next.id })
            assertFalse(links.any { it.fromItemId == wrongLibby.id || it.toItemId == wrongLibby.id })

            // Idempotent on second pass
            assertTrue(repo.reconcileAndHealTimelinesFromCatalog(catalog).isEmpty())

            // Overwrite protection: syncing VisionQuest with Libby payload must be blocked & quarantined
            val badSummary = UnifiedMediaSummary(
                source = "tmdb",
                providerId = "213375",
                mediaType = "series",
                title = "Libby, Are You Home Yet?",
                posterUrl = "https://bad.example/libby.jpg",
                releaseDate = "2022-11-17"
            )
            val afterBadSync = repo.syncItemFromProviderSummary(visionQuest.id, badSummary)
            assertEquals("VisionQuest", afterBadSync!!.title)
            assertNull(afterBadSync.posterUrl)
            val qRaw = dao.getSetting("${IdentityIntegrityGate.QUARANTINE_SETTING_PREFIX}tmdb:213375")
            assertNotNull(QuarantineRecord.fromJson(qRaw))
        } finally {
            db.close()
        }
    }
}
