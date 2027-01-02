package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.NovaRepository
import com.example.data.RestoreOutcome
import com.example.data.local.DraftEntity
import com.example.data.local.FranchiseGroupEntity
import com.example.data.local.NovaDatabase
import com.example.data.local.ProgressLogEntity
import com.example.data.local.SettingEntity
import com.example.data.local.VaultWorkView
import com.example.domain.BlueprintNode
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryOrderBlueprint
import com.example.domain.StoryTimelineEngine
import com.example.domain.TimelineOrderMode
import com.example.domain.TodayWatchTimeEngine
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class CrossSystemSyncUnitTest {

    private lateinit var db: NovaDatabase
    private lateinit var repo: NovaRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            NovaDatabase::class.java
        ).allowMainThreadQueries().build()
        repo = NovaRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun makeItem(
        id: String,
        source: String = "anilist",
        providerId: String = id,
        title: String = "Title $id",
        mediaType: String = "anime",
        status: String = "watching",
        season: Int = 1,
        episode: Int = 0,
        totalEpisodes: Int? = 12,
        chapter: Int = 0,
        totalChapters: Int? = null,
        runtimeMin: Int = 24,
        watchCount: Int = 0,
        airedCount: Int? = null,
        isOngoing: Boolean = false,
        airingStatus: String = "finished",
        releaseDate: String = "2023-01-01",
        createdAt: Long = 1_000L
    ) = VaultWorkView.create(
        id = id,
        source = source,
        providerId = providerId,
        mediaType = mediaType,
        title = title,
        titleNorm = title.trim().lowercase(),
        status = status,
        season = season,
        episode = episode,
        totalEpisodes = totalEpisodes,
        chapter = chapter,
        totalChapters = totalChapters,
        runtimeMin = runtimeMin,
        runtimeSource = "provider",
        watchCount = watchCount,
        airedCount = airedCount,
        isOngoing = isOngoing,
        airingStatus = airingStatus,
        releaseDate = releaseDate,
        createdAt = createdAt,
        updatedAt = createdAt,
        lastProgressAt = createdAt
    )

    @Test
    fun undoLastRestore_clearsPhantomLogsFranchisesDraftsAndSettings() = runBlocking {
        val dao = db.novaDao()
        val originalItem = makeItem(id = "orig", title = "Original Show", episode = 4)
        repo.addItem(originalItem)
        val initialLogs = dao.getAllProgressLogs()
        assertEquals(1, initialLogs.size)
        assertEquals(TodayWatchTimeEngine.INITIAL_IMPORT_KIND, initialLogs.first().kind)

        // Create a second backup containing extra item, franchise, draft, and setting
        val backupDb = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            NovaDatabase::class.java
        ).allowMainThreadQueries().build()
        val backupRepo = NovaRepository(backupDb)
        val backupDao = backupDb.novaDao()
        val extraItem = makeItem(id = "extra", title = "Extra Imported Show", episode = 6)
        backupDao.upsertWork(extraItem.work)
        extraItem.units.forEach { backupDao.upsertSeasonUnit(it) }
        backupDao.insertProgressLog(
            ProgressLogEntity("log_extra", "extra", "anime", 6, 24, "live", 2_000L)
        )
        backupDao.upsertFranchiseGroup(FranchiseGroupEntity("fr_extra", "fr_extra", "Extra Franchise", bannerUrl = null, createdAt = 2_000L))
        backupDao.upsertDraft(DraftEntity("draft_extra", "{}", imagePath = null, updatedAt = 2_000L))
        backupDao.upsertSetting(SettingEntity(NovaRepository.KEY_DISPLAY_NAME, "Restored Name"))
        val backupJson = backupRepo.exportBackupJson()
        backupDb.close()

        val restoreOutcome = repo.restoreFromBackupJson(backupJson)
        assertTrue(restoreOutcome is RestoreOutcome.Restored)
        assertTrue(dao.getAllWorksWithUnitsIncludingDeleted().any { it.work.workId == "extra" })
        assertTrue(dao.getAllFranchiseGroups().any { it.groupId == "fr_extra" })
        assertTrue(dao.getAllDrafts().any { it.key == "draft_extra" })
        assertEquals("Restored Name", dao.getSetting(NovaRepository.KEY_DISPLAY_NAME))

        // Undo should wipe phantom rows introduced by the restore
        val undoOutcome = repo.undoLastRestore()
        assertTrue(undoOutcome is RestoreOutcome.Restored)
        assertEquals(listOf("orig"), dao.getAllWorksWithUnitsIncludingDeleted().map { it.work.workId })
        assertTrue(dao.getAllFranchiseGroups().isEmpty())
        assertTrue(dao.getAllDrafts().isEmpty())
        assertEquals(null, dao.getSetting(NovaRepository.KEY_DISPLAY_NAME))
        assertEquals(1, dao.getAllProgressLogs().size)
        assertFalse(repo.hasPreRestoreSnapshot())
    }

    @Test
    fun deleteForever_removesItemProgressLogs() = runBlocking {
        val dao = db.novaDao()
        val item = makeItem(id = "m1", mediaType = "movie", title = "Imported Movie", episode = 120, totalEpisodes = 1, runtimeMin = 120, watchCount = 1, status = "completed")
        repo.addItem(item)
        assertEquals(1, dao.getAllProgressLogs().size)
        assertEquals(TodayWatchTimeEngine.INITIAL_IMPORT_KIND, dao.getAllProgressLogs().first().kind)

        repo.deleteForever("m1")
        assertTrue(dao.getAllProgressLogs().isEmpty())
    }

    @Test
    fun setStatus_demotingCompletedMovieToWatchlistResetsAndLogsCorrection() = runBlocking {
        val dao = db.novaDao()
        val movie = makeItem(
            id = "mov_demote",
            mediaType = "movie",
            title = "Inception",
            status = "completed",
            episode = 148,
            totalEpisodes = 1,
            runtimeMin = 148,
            watchCount = 1
        )
        repo.addItem(movie)
        repo.setStatus("mov_demote", "watchlist")
        val updatedRow = dao.getWorkWithUnitsById("mov_demote")!!
        val updated = VaultWorkView(updatedRow.work, updatedRow.units)
        assertEquals("watchlist", updated.status)
        assertEquals(0, updated.episode)
        assertEquals(0, updated.watchCount)
        assertTrue(dao.getAllProgressLogs().any { it.delta == -148 && it.kind == "correction" })
    }

    @Test
    fun updateItemAndTags_seasonSwitchDoesNotLogNegativeCorrectionAndCapsManga() = runBlocking {
        val dao = db.novaDao()
        val series = makeItem(id = "s1", mediaType = "series", title = "Show", season = 1, episode = 12, totalEpisodes = 12, status = "completed")
        repo.addItem(series)
        val logsBefore = dao.getAllProgressLogs().size

        repo.updateItemAndTags(series.withFields(season = 2, episode = 0, status = "watching"))
        val logsAfter = dao.getAllProgressLogs().size
        assertEquals("Switching S1->S2 should not emit negative correction log", logsBefore, logsAfter)

        val manga = makeItem(
            id = "mg1",
            mediaType = "manga",
            title = "Ongoing Manga",
            chapter = 10,
            totalChapters = null,
            airedCount = 50,
            isOngoing = true,
            airingStatus = "releasing",
            status = "watching"
        )
        repo.addItem(manga)
        repo.updateItemAndTags(manga.withFields(chapter = 99))
        val mgRow = dao.getWorkWithUnitsById("mg1")!!
        assertEquals(50, VaultWorkView(mgRow.work, mgRow.units).chapter)
    }

    @Test
    fun renameTag_rejectsCompoundNameAndSyncsUserCreatedTagNames() = runBlocking {
        val dao = db.novaDao()
        val item = makeItem(id = "t1_item", title = "Show Tag")
        repo.addItem(item)
        repo.attachTagsByNames("t1_item", listOf("Cyberpunk"), isUserCreated = true)
        val tag = dao.getAllTags().first { it.name.equals("Cyberpunk", ignoreCase = true) }

        assertFalse(repo.renameTag(tag.id, "Sci-Fi & Fantasy"))
        assertTrue(repo.renameTag(tag.id, "Solarpunk"))
        val userNames = repo.getUserCreatedTagNamesLower()
        assertFalse(userNames.contains("cyberpunk"))
        assertTrue(userNames.contains("solarpunk"))

        val renamed = dao.getAllTags().first { it.name.equals("Solarpunk", ignoreCase = true) }
        assertTrue(repo.deleteTagCompletely(renamed.id))
        assertFalse(repo.getUserCreatedTagNamesLower().contains("solarpunk"))
    }

    @Test
    fun storyTimelineEngine_tracksDroppedCountDeterministicLeadAndRespectsDemotion() {
        val bp = StoryOrderBlueprint(
            key = "test_saga",
            name = "Test Saga",
            providerScope = "tmdb",
            matchProviderKeys = setOf("tmdb:100", "tmdb:101"),
            nodes = listOf(
                BlueprintNode(source = "tmdb", providerId = "100", mediaType = "movie", title = "Movie 1", format = "MOVIE", releaseDate = "2020-01-01", runtimeMin = 120),
                BlueprintNode(source = "tmdb", providerId = "101", mediaType = "movie", title = "Movie 2", format = "MOVIE", releaseDate = "2022-01-01", runtimeMin = 110)
            )
        )
        val catalog = StoryBlueprintCatalog(version = 1, blueprints = listOf(bp))
        // Demoted movie still has leftover watchedMinutes/watchCount, MUST NOT show segmentCompleted
        val demotedMovie = makeItem(
            id = "m100",
            source = "tmdb",
            providerId = "100",
            mediaType = "movie",
            title = "Movie 1",
            status = "watching",
            episode = 120,
            totalEpisodes = 1,
            runtimeMin = 120,
            watchCount = 1,
            releaseDate = "2020-01-01"
        )
        val droppedMovie = makeItem(
            id = "m101",
            source = "tmdb",
            providerId = "101",
            mediaType = "movie",
            title = "Movie 2",
            status = "dropped",
            releaseDate = "2022-01-01"
        )

        val hubs = StoryTimelineEngine.groupVaultItemsForTimelines(
            allItems = listOf(demotedMovie, droppedMovie),
            catalog = catalog,
            orderMode = TimelineOrderMode.MY_ORDER,
            globalSkipFiller = true
        )
        assertEquals(1, hubs.size)
        val hub = hubs.first()
        assertEquals(1, hub.droppedCount)
        assertFalse(hub.timeline.nodes.first { it.providerId == "100" }.segmentCompleted)
        assertFalse(hub.isCompletedTimeline)

        // Deterministic lead selection across ordering of input items
        val late = makeItem(id = "u2", source = "anilist", providerId = "2", title = "Alpha S2", releaseDate = "2024-01-01", createdAt = 2_000L)
        val early = makeItem(id = "u1", source = "anilist", providerId = "1", title = "Alpha", releaseDate = "2021-01-01", createdAt = 1_000L)
        val hubsA = StoryTimelineEngine.groupVaultItemsForTimelines(listOf(late, early), StoryBlueprintCatalog(), TimelineOrderMode.MY_ORDER, true)
        val hubsB = StoryTimelineEngine.groupVaultItemsForTimelines(listOf(early, late), StoryBlueprintCatalog(), TimelineOrderMode.MY_ORDER, true)
        assertEquals(hubsA.map { it.franchiseName }, hubsB.map { it.franchiseName })
    }

    @Test
    fun computeSmartNoteCapacity_respectsAllModes() {
        assertEquals(2, repo.computeSmartNoteCapacity("movie", 1, "light"))
        assertEquals(3, repo.computeSmartNoteCapacity("anime", 24, "light"))
        assertEquals(10, repo.computeSmartNoteCapacity("movie", 1, "detailed"))
        assertEquals(35, repo.computeSmartNoteCapacity("anime", 200, "detailed"))
        assertEquals(25, repo.computeSmartNoteCapacity("movie", 1, "hoarder"))
        assertEquals(50, repo.computeSmartNoteCapacity("anime", 12, "hoarder"))
        assertEquals(5, repo.computeSmartNoteCapacity("anime", 12, "auto"))
        assertEquals(20, repo.computeSmartNoteCapacity("anime", 50, "auto"))
    }
}
