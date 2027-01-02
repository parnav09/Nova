package com.example

import com.example.data.local.BulkImportDraftStore
import com.example.data.local.VaultWorkEntity
import com.example.data.local.VaultWorkView
import com.example.data.remote.AniListClient
import com.example.data.remote.TmdbClient
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.BulkBatchLogic
import com.example.domain.BulkCandidate
import com.example.domain.BulkFileImporter
import com.example.domain.BulkImportScanner
import com.example.domain.BulkMatchBucket
import com.example.domain.BulkScannedItem
import com.example.domain.BulkTitleParser
import com.example.domain.TimelineEnrichmentItem
import com.example.domain.TimelineEnrichmentQueue
import com.example.ui.components.SmartDraftMediaKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class BulkPolishAndImportTest {

    private fun vaultView(
        id: String,
        source: String,
        providerId: String,
        mediaType: String,
        title: String,
        titleNorm: String = BulkTitleParser.normalizeForSearch(title)
    ): VaultWorkView = VaultWorkView(
        work = VaultWorkEntity(
            workId = id,
            primarySource = source,
            primaryProviderId = providerId,
            mediaType = mediaType,
            title = title,
            titleNorm = titleNorm,
            status = "watching",
            createdAt = 1L,
            updatedAt = 1L,
            lastProgressAt = 1L
        )
    )

    private fun summary(
        id: String,
        title: String,
        mediaType: String = "anime",
        source: String = "anilist",
        format: String = "TV",
        releaseDate: String = "2022-04-09",
        airingStatus: String = "finished"
    ) = UnifiedMediaSummary(
        source = source,
        providerId = id,
        mediaType = mediaType,
        title = title,
        providerFormat = format,
        releaseDate = releaseDate,
        airingStatus = airingStatus,
        isOngoing = airingStatus == "airing"
    )

    // -------------------------------------------------------------------------
    // 1. Title Parsing & Connector "x" Roman-Numeral Fix
    // -------------------------------------------------------------------------

    @Test
    fun connectorXAndSpecialTitles_neverMisparseAsSeasonTen() {
        val titles = listOf(
            "Spy x Family",
            "Spy×Family",
            "Hunter x Hunter",
            "Hunter×Hunter",
            "High School DxD",
            "Re:Zero",
            "Steins;Gate 0",
            "2.5 Dimensional Seduction"
        )
        titles.forEach { t ->
            assertNull(
                "Expected no false explicit season for \"$t\"",
                BulkBatchLogic.extractExplicitSeasonNumber(summary(id = t, title = t))
            )
        }

        // Explicit seasons on connector-x titles still resolve accurately
        assertEquals(
            2,
            BulkBatchLogic.extractExplicitSeasonNumber(summary(id = "sxf2", title = "Spy x Family Season 2"))
        )
        assertEquals(
            3,
            BulkBatchLogic.extractExplicitSeasonNumber(summary(id = "hxh3", title = "Hunter x Hunter Season 3"))
        )
        assertEquals(
            2,
            BulkBatchLogic.extractExplicitSeasonNumber(summary(id = "sxf2u", title = "Spy×Family Season 2"))
        )
        assertNull(
            BulkBatchLogic.extractExplicitSeasonNumber(summary(id = "sxfp2", title = "Spy×Family Part 2"))
        )
    }

    @Test
    fun sanitizeConnectorX_neutralizesSpacedXAndMultiplicationSymbols() {
        assertFalse(BulkBatchLogic.sanitizeConnectorXForSeasonProbe("Spy x Family").contains(" x "))
        assertFalse(BulkBatchLogic.sanitizeConnectorXForSeasonProbe("Spy×Family").contains('×'))
        assertFalse(BulkBatchLogic.sanitizeConnectorXForSeasonProbe("Hunter ✕ Hunter").contains('✕'))
    }

    @Test
    fun compactTrailingRanges_parseCleanlyAndProtectNumbersAndYears() {
        val parsed = BulkTitleParser.parse(
            """
            Haikyuu 1_2
            Mob 1_3
            Naruto S1_2
            One Piece s1-2
            Bleach 1-2
            Chainsaw Man 1–3
            86
            Mob Psycho 100
            1984
            JoJo Part 2
            Blade Runner 2049
            """.trimIndent()
        )
        val byQuery = parsed.entries.associateBy { it.searchQuery }

        assertEquals(listOf(1, 2), byQuery["Haikyuu"]?.effectiveSeasons)
        assertEquals(listOf(1, 2, 3), byQuery["Mob"]?.effectiveSeasons)
        assertEquals(listOf(1, 2), byQuery["Naruto"]?.effectiveSeasons)
        assertEquals(listOf(1, 2), byQuery["One Piece"]?.effectiveSeasons)
        assertEquals(listOf(1, 2), byQuery["Bleach"]?.effectiveSeasons)
        assertEquals(listOf(1, 2, 3), byQuery["Chainsaw Man"]?.effectiveSeasons)

        assertTrue("86 should remain intact", "86" in byQuery)
        assertTrue("Mob Psycho 100 should remain intact", "Mob Psycho 100" in byQuery)
        assertTrue("1984 should remain intact", "1984" in byQuery)
        assertTrue("Blade Runner 2049 should remain intact", "Blade Runner 2049" in byQuery)
        assertEquals(emptyList<Int>(), byQuery["86"]?.effectiveSeasons)
        assertEquals(emptyList<Int>(), byQuery["Mob Psycho 100"]?.effectiveSeasons)
    }

    @Test
    fun trailingPunctuation_stripsCleanlyWhilePreservingProtectedAbbreviations() {
        val parsed = BulkTitleParser.parse(
            """
            Frieren.
            Dr. Stone
            Mr. Robot.
            St. Young Men,
            Steins;Gate:
            """.trimIndent()
        )
        val queries = parsed.entries.map { it.searchQuery }
        assertEquals(
            listOf("Frieren", "Dr. Stone", "Mr. Robot", "St. Young Men", "Steins;Gate"),
            queries
        )
    }

    @Test
    fun duplicateMerge_preservesRichestHintsAndScore() {
        val first = BulkTitleParser.ParsedBulkEntry(
            id = "e1",
            rawLine = "Frieren",
            cleanTitle = "Frieren",
            normalizedKey = "frieren",
            searchQuery = "Frieren"
        )
        val second = BulkTitleParser.ParsedBulkEntry(
            id = "e2",
            rawLine = "Frieren ep 12 watching",
            cleanTitle = "Frieren",
            normalizedKey = "frieren",
            searchQuery = "Frieren",
            hintStatus = "watching",
            hintEpisode = 12,
            hintScore = 9,
            hintFormatTag = "anime"
        )
        val merged = BulkTitleParser.parse(
            pastedText = "Frieren\nFrieren ep 12 watching"
        )
        assertEquals(1, merged.entries.size)
        assertEquals(1, merged.dedupedCount)
        assertEquals("watching", merged.entries.first().hintStatus)
        assertEquals(12, merged.entries.first().hintEpisode)
        assertTrue(second.hintScore == 9 && first.hintScore == null)
    }

    // -------------------------------------------------------------------------
    // 2. Zero-Permission File Import (TXT / CSV / MAL XML / AniList JSON)
    // -------------------------------------------------------------------------

    @Test
    fun fileImport_txt_stripsBomCommentsAndCountsVaultAndTrashDuplicates() {
        val txt = "\uFEFF# My watchlist\nSpy x Family\nFrieren ep 8 watching\nspy x family\nVagabond [manga]\n"
        val res = BulkFileImporter.parseContent(
            rawText = txt,
            fileName = "list.txt",
            activeVaultItems = listOf(vaultView("v1", "anilist", "1", "anime", "Spy x Family")),
            trashedVaultItems = listOf(vaultView("v2", "anilist", "2", "manga", "Vagabond"))
        )
        assertTrue(res is BulkFileImporter.ImportResult.Success)
        val ok = res as BulkFileImporter.ImportResult.Success
        assertEquals(BulkFileImporter.DetectedFormat.TXT, ok.format)
        assertEquals(3, ok.entries.size)
        assertEquals(1, ok.dedupedCount)
        assertEquals(1, ok.alreadyInVaultCount)
        assertEquals(1, ok.alreadyInTrashCount)
        assertEquals(8, ok.entries.first { it.searchQuery == "Frieren" }.hintEpisode)
    }

    @Test
    fun fileImport_csv_handlesQuotesHeaderAliasesDelimitersAndHeaderlessFallback() {
        val csv = listOf(
            "\"Name\",\"Media Status\",\"Episodes Watched\",\"Rating\",\"Year\",\"Type\"",
            "\"Kaguya-sama: Love is War, \"\"Ultra\"\"\",\"Completed\",12,9,2022,\"anime\"",
            "\"Monster\",\"Watching\",24,10,2004,\"anime\""
        ).joinToString("\n")
        val res = BulkFileImporter.parseContent(rawText = csv, fileName = "shows.csv")
        assertTrue(res is BulkFileImporter.ImportResult.Success)
        val ok = res as BulkFileImporter.ImportResult.Success
        assertEquals(BulkFileImporter.DetectedFormat.CSV, ok.format)
        assertEquals(2, ok.entries.size)
        assertEquals("completed", ok.entries[0].hintStatus)
        assertEquals(12, ok.entries[0].hintEpisode)
        assertEquals(9, ok.entries[0].hintScore)
        assertEquals("2022", ok.entries[0].hintYear)
        assertEquals("watching", ok.entries[1].hintStatus)
        assertEquals(24, ok.entries[1].hintEpisode)

        // Semicolon delimiter
        val semi = "title;status;chapter\nBerserk;reading;364\n"
        val semiOk = BulkFileImporter.parseContent(semi, fileName = "manga.csv") as BulkFileImporter.ImportResult.Success
        assertEquals(364, semiOk.entries.first().hintChapter)
        assertEquals("watching", semiOk.entries.first().hintStatus)

        // Headerless fallback
        val headerless = "Dune,completed,1\nInterstellar,plan\n"
        val hlOk = BulkFileImporter.parseContent(headerless, fileName = "plain.csv") as BulkFileImporter.ImportResult.Success
        assertEquals(2, hlOk.entries.size)
        assertEquals("Dune", hlOk.entries[0].searchQuery)
    }

    @Test
    fun fileImport_malXml_parsesAnimeAndMangaAndBlocksXxe() {
        val animeXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <myanimelist>
              <anime>
                <series_title>Fullmetal Alchemist: Brotherhood</series_title>
                <my_watched_episodes>64</my_watched_episodes>
                <my_score>10</my_score>
                <my_status>Completed</my_status>
              </anime>
              <anime>
                <series_title>Vinland Saga Season 2</series_title>
                <my_watched_episodes>10</my_watched_episodes>
                <my_score>9</my_score>
                <my_status>Watching</my_status>
              </anime>
            </myanimelist>
        """.trimIndent()
        val animeRes = BulkFileImporter.parseContent(animeXml, fileName = "mal_anime.xml")
        assertTrue(animeRes is BulkFileImporter.ImportResult.Success)
        val ok = animeRes as BulkFileImporter.ImportResult.Success
        assertEquals(BulkFileImporter.DetectedFormat.MAL_XML, ok.format)
        assertEquals(2, ok.entries.size)
        assertEquals(64, ok.entries[0].hintEpisode)
        assertEquals(10, ok.entries[0].hintScore)
        assertEquals("completed", ok.entries[0].hintStatus)
        assertEquals("watching", ok.entries[1].hintStatus)
        assertEquals(10, ok.entries[1].hintEpisode)

        val mangaXml = """
            <myanimelist>
              <manga>
                <manga_title>Vagabond</manga_title>
                <my_read_chapters>327</my_read_chapters>
                <my_read_volumes>37</my_read_volumes>
                <my_score>10</my_score>
                <my_status>On-Hold</my_status>
              </manga>
            </myanimelist>
        """.trimIndent()
        val mOk = BulkFileImporter.parseContent(mangaXml, fileName = "mal_manga.xml") as BulkFileImporter.ImportResult.Success
        assertEquals(327, mOk.entries[0].hintChapter)
        assertEquals(37, mOk.entries[0].hintVolume)
        assertEquals(10, mOk.entries[0].hintScore)
        assertEquals("manga", mOk.entries[0].hintFormatTag)

        // XXE rejection
        val xxe = """<!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><myanimelist><anime><series_title>&xxe;</series_title></anime></myanimelist>"""
        val xxeRes = BulkFileImporter.parseContent(xxe, fileName = "evil.xml")
        assertTrue(xxeRes is BulkFileImporter.ImportResult.Error)
    }

    @Test
    fun fileImport_aniListJson_supportsCollectionAndFlatArrayAndNormalizesScore() {
        val collectionJson = """
            {
              "data": {
                "MediaListCollection": {
                  "lists": [
                    {
                      "name": "Completed",
                      "entries": [
                        {
                          "status": "COMPLETED",
                          "progress": 12,
                          "score": 85,
                          "media": {
                            "type": "ANIME",
                            "format": "TV",
                            "title": { "english": "Bocchi the Rock!", "romaji": "Bocchi the Rock!" },
                            "seasonYear": 2022
                          }
                        }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val colRes = BulkFileImporter.parseContent(collectionJson, fileName = "anilist.json")
        assertTrue(colRes is BulkFileImporter.ImportResult.Success)
        val ok = colRes as BulkFileImporter.ImportResult.Success
        assertEquals(BulkFileImporter.DetectedFormat.ANILIST_JSON, ok.format)
        assertEquals(1, ok.entries.size)
        assertEquals("Bocchi the Rock!", ok.entries[0].searchQuery)
        assertEquals("completed", ok.entries[0].hintStatus)
        assertEquals(12, ok.entries[0].hintEpisode)
        assertEquals(9, ok.entries[0].hintScore) // 85 / 10 rounded -> 9
        assertEquals("2022", ok.entries[0].hintYear)

        val flatJson = """
            [
              { "title": "Solo Leveling", "status": "CURRENT", "progress": 7, "score": 8.0, "type": "MANHWA", "progressVolumes": 1 }
            ]
        """.trimIndent()
        val flatOk = BulkFileImporter.parseContent(flatJson, fileName = "flat.json") as BulkFileImporter.ImportResult.Success
        assertEquals("Solo Leveling", flatOk.entries[0].searchQuery)
        assertEquals("watching", flatOk.entries[0].hintStatus)
        assertEquals(8, flatOk.entries[0].hintScore)
    }

    @Test
    fun fileImport_rejectsEmptyUnsupportedMalformedAndOversizedAndSurfacesSoftCap() {
        assertTrue(BulkFileImporter.parseContent("   \n  ", "empty.txt") is BulkFileImporter.ImportResult.Error)
        assertTrue(BulkFileImporter.parseContent("{bad json", "broken.json") is BulkFileImporter.ImportResult.Error)
        assertTrue(
            BulkFileImporter.parseStream(
                ByteArrayInputStream(byteArrayOf(1, 2, 3)),
                fileName = "poster.png"
            ) is BulkFileImporter.ImportResult.Error
        )
        val oversized = ByteArray(BulkFileImporter.MAX_FILE_BYTES + 128) { 'a'.code.toByte() }
        assertTrue(
            BulkFileImporter.parseStream(
                ByteArrayInputStream(oversized),
                fileName = "huge.txt"
            ) is BulkFileImporter.ImportResult.Error
        )

        val sixHundred = (1..600).joinToString("\n") { "Unique Show Title $it" }
        val capped = BulkFileImporter.parseContent(sixHundred, fileName = "big.txt") as BulkFileImporter.ImportResult.Success
        assertEquals(400, capped.entries.size)
        assertEquals(600, capped.totalUniqueEntries)
        assertEquals(200, capped.cappedOutCount)
        assertTrue(capped.summaryMessage.contains("Loaded first 400 of 600 entries"))

        // Round-trip formatEntryLine
        val entry = BulkTitleParser.ParsedBulkEntry(
            id = "rt1",
            rawLine = "Frieren",
            cleanTitle = "Frieren",
            normalizedKey = "frieren",
            searchQuery = "Frieren",
            requestedSeasons = listOf(1, 2),
            hintStatus = "watching",
            hintEpisode = 14,
            hintFormatTag = "anime"
        )
        val line = BulkFileImporter.formatEntryLine(entry)
        val reparsed = BulkTitleParser.parse(line).entries.single()
        assertEquals("Frieren", reparsed.searchQuery)
        assertEquals(listOf(1, 2), reparsed.effectiveSeasons)
        assertEquals("watching", reparsed.hintStatus)
        assertEquals(14, reparsed.hintEpisode)
        assertEquals("anime", reparsed.hintFormatTag)
    }

    // -------------------------------------------------------------------------
    // 3. Draft Store hintScore Back-Compat & True-Rollback Queue Restoration
    // -------------------------------------------------------------------------

    @Test
    fun draftStore_roundTripsHintScoreAndLoadsLegacyJsonSafely() {
        val payload = BulkImportDraftStore.BulkDraftPayload(
            updatedAtMs = 1_000L,
            rawPastedText = "Frieren",
            voiceChips = emptyList(),
            items = listOf(
                BulkImportDraftStore.SlimDraftItemSnapshot(
                    id = "i1",
                    rawLine = "Frieren",
                    cleanTitle = "Frieren",
                    bucket = "AUTO_MATCHED",
                    selectedProviderKey = "anilist:154587",
                    mediaKindName = "ANIME",
                    status = "completed",
                    progress = 28,
                    volume = 0,
                    selectedSeasons = listOf(1),
                    hintBadge = "S1 · Completed · Ep 28 · 9/10",
                    candidates = emptyList(),
                    hintScore = 9
                )
            )
        )
        val json = BulkImportDraftStore.serializeJson(payload)
        val parsed = BulkImportDraftStore.parseJson(json)
        assertEquals(9, parsed?.items?.single()?.hintScore)

        // Legacy payload without hintScore parses safely with null
        val legacyJson = json.replace("\"hintScore\":9,", "").replace(",\"hintScore\":9", "")
        val legacyParsed = BulkImportDraftStore.parseJson(legacyJson)
        assertNull(legacyParsed?.items?.single()?.hintScore)
    }

    @Test
    fun scanner_applyImportedFileLines_and_restoreCommittedItems_preserveMatchesAndRetryCounts() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val scanner = BulkImportScanner(
            scope = scope,
            aniList = AniListClient(),
            tmdb = TmdbClient()
        )
        val entry1 = BulkTitleParser.ParsedBulkEntry(
            id = "f1",
            rawLine = "Frieren",
            cleanTitle = "Frieren",
            normalizedKey = "frieren",
            searchQuery = "Frieren",
            hintStatus = "completed",
            hintEpisode = 28,
            hintScore = 10
        )
        scanner.applyImportedFileLines(
            formattedLines = listOf("Frieren"),
            richEntries = listOf(entry1),
            replaceExisting = true,
            summaryMessage = "1 ready from MAL XML"
        )
        assertEquals("Frieren", scanner.state.value.rawPastedText)

        // Append & Dedupe leaves existing text intact and appends only new line
        val entry2 = BulkTitleParser.ParsedBulkEntry(
            id = "f2",
            rawLine = "Monster",
            cleanTitle = "Monster",
            normalizedKey = "monster",
            searchQuery = "Monster",
            hintScore = 9
        )
        scanner.applyImportedFileLines(
            formattedLines = listOf("Frieren", "Monster"),
            richEntries = listOf(entry1, entry2),
            replaceExisting = false,
            summaryMessage = "2 ready from CSV"
        )
        assertEquals("Frieren\nMonster", scanner.state.value.rawPastedText)

        // Restore committed items resets ALREADY_ADDED back to selectable AUTO_MATCHED (zero API calls)
        val frierenCandidate = BulkCandidate(
            summary = summary(id = "154587", title = "Frieren: Beyond Journey's End"),
            mediaKind = SmartDraftMediaKind.ANIME,
            confidence = 0.96f,
            year = "2023"
        )
        val monsterCandidate = BulkCandidate(
            summary = summary(id = "19", title = "Monster"),
            mediaKind = SmartDraftMediaKind.ANIME,
            confidence = 0.94f,
            year = "2004"
        )
        val committed = listOf(
            BulkScannedItem(
                id = "c1",
                rawLine = "Frieren",
                cleanTitle = "Frieren",
                bucket = BulkMatchBucket.ALREADY_ADDED,
                candidates = listOf(frierenCandidate),
                selectedCandidate = frierenCandidate,
                mediaKind = SmartDraftMediaKind.ANIME,
                status = "completed",
                progress = 28,
                volume = 0,
                selectedSeasons = listOf(1),
                hintBadge = null,
                hintScore = 10,
                alreadyInVaultItemId = "rolled_back_id_1",
                selected = false
            ),
            BulkScannedItem(
                id = "c2",
                rawLine = "Monster",
                cleanTitle = "Monster",
                bucket = BulkMatchBucket.ALREADY_ADDED,
                candidates = listOf(monsterCandidate),
                selectedCandidate = monsterCandidate,
                mediaKind = SmartDraftMediaKind.ANIME,
                status = "watching",
                progress = 12,
                volume = 0,
                selectedSeasons = listOf(1),
                hintBadge = null,
                alreadyInVaultItemId = "existing_vault_id",
                selected = false
            )
        )
        scanner.restoreCommittedItems(
            itemsToRestore = committed,
            activeItems = listOf(vaultView("existing_vault_id", "anilist", "19", "anime", "Monster"))
        )
        val restoredFrieren = scanner.state.value.items.first { it.id == "c1" }
        val restoredMonster = scanner.state.value.items.first { it.id == "c2" }
        assertEquals(BulkMatchBucket.AUTO_MATCHED, restoredFrieren.bucket)
        assertTrue(restoredFrieren.selected)
        assertNull(restoredFrieren.alreadyInVaultItemId)
        assertEquals(10, restoredFrieren.hintScore)
        assertEquals(BulkMatchBucket.ALREADY_ADDED, restoredMonster.bucket)
        assertFalse(restoredMonster.selected)

        // Restore draft containing a FAILED item verifies retryFailedCount reports accurately
        val draftWithFailed = BulkImportDraftStore.BulkDraftPayload(
            updatedAtMs = 2_000L,
            rawPastedText = "Frieren\nBadTitle",
            voiceChips = emptyList(),
            items = listOf(
                BulkImportDraftStore.SlimDraftItemSnapshot(
                    id = "ok1",
                    rawLine = "Frieren",
                    cleanTitle = "Frieren",
                    bucket = "AUTO_MATCHED",
                    selectedProviderKey = "anilist:154587",
                    mediaKindName = "ANIME",
                    status = "completed",
                    progress = 28,
                    volume = 0,
                    selectedSeasons = listOf(1),
                    hintBadge = null,
                    candidates = emptyList()
                ),
                BulkImportDraftStore.SlimDraftItemSnapshot(
                    id = "fail1",
                    rawLine = "BadTitle",
                    cleanTitle = "BadTitle",
                    bucket = "FAILED",
                    selectedProviderKey = null,
                    mediaKindName = "ANIME",
                    status = "watchlist",
                    progress = 0,
                    volume = 0,
                    selectedSeasons = listOf(1),
                    hintBadge = null,
                    candidates = emptyList()
                ),
                BulkImportDraftStore.SlimDraftItemSnapshot(
                    id = "miss1",
                    rawLine = "GhostTitle",
                    cleanTitle = "GhostTitle",
                    bucket = "NOT_FOUND",
                    selectedProviderKey = null,
                    mediaKindName = "ANIME",
                    status = "watchlist",
                    progress = 0,
                    volume = 0,
                    selectedSeasons = listOf(1),
                    hintBadge = null,
                    candidates = emptyList()
                )
            )
        )
        scanner.restoreDraftPayload(draftWithFailed, activeItems = emptyList())
        assertEquals(2, scanner.state.value.retryFailedCount)
    }

    @Test
    fun timelineEnrichmentQueue_stripsOnlyNewlyEnqueuedKeysOnRollback() {
        val preExisting = TimelineEnrichmentItem(
            franchiseKey = "anilist:1",
            source = "anilist",
            providerId = "1",
            mediaType = "anime",
            title = "Pre-Existing Show",
            enqueuedAtMs = 100L
        )
        val newlyAdded = TimelineEnrichmentItem(
            franchiseKey = "anilist:154587",
            source = "anilist",
            providerId = "154587",
            mediaType = "anime",
            title = "Frieren",
            enqueuedAtMs = 200L
        )
        val existingKeysBefore = setOf(preExisting.franchiseKey)
        val merged = TimelineEnrichmentQueue.enqueueDeduplicated(listOf(preExisting), listOf(preExisting, newlyAdded))
        val newlyEnqueuedKeys = merged.map { it.franchiseKey }.filter { it !in existingKeysBefore }.toSet()

        assertEquals(setOf("anilist:154587"), newlyEnqueuedKeys)
        val afterRollback = TimelineEnrichmentQueue.decodeQueue(TimelineEnrichmentQueue.encodeQueue(merged))
            .filterNot { it.franchiseKey in newlyEnqueuedKeys }
        assertEquals(listOf("anilist:1"), afterRollback.map { it.franchiseKey })
    }
}
