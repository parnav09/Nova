package com.example.domain

import com.example.data.local.VaultWorkView
import org.json.JSONArray
import org.json.JSONObject
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.StringReader
import java.util.Locale
import javax.xml.parsers.SAXParserFactory

/**
 * Pure, zero-permission file importer scoped exclusively to Bulk Import.
 *
 * Supported formats:
 * - Plain `.txt` (one title per line, parsed via [BulkTitleParser])
 * - `.csv` (RFC quoted-field parser with flexible header aliases + headerless fallback)
 * - MyAnimeList `.xml` (`<anime>` and `<manga>` via XXE-safe JDK SAXParser — works identically on
 *   Android and plain local JVM unit tests with zero `android.util.Xml` mocking!)
 * - AniList `.json` (`MediaListCollection`, `lists[].entries[]`, `entries[]`, or flat array)
 *
 * Safety guards:
 * - Bounded stream read (`MAX_FILE_BYTES = 5 MB`) prevents OOM crashes on huge files.
 * - Soft cap (`MAX_ENTRIES = 400`) matches Bulk's cap and NEVER drops extras silently — returns
 *   exact `totalUniqueEntries` and `cappedOutCount` so the UI displays `"Loaded first 400 of N entries"`.
 * - Rejects DOCTYPE/ENTITY declarations and disables external entities for XXE protection.
 */
object BulkFileImporter {

    const val MAX_FILE_BYTES: Int = 5 * 1024 * 1024
    const val MAX_ENTRIES: Int = BulkTitleParser.DEFAULT_SOFT_CAP

    enum class DetectedFormat(val label: String) {
        TXT("TXT"),
        CSV("CSV"),
        MAL_XML("MAL XML"),
        ANILIST_JSON("AniList JSON")
    }

    sealed class ImportResult {
        data class Success(
            val format: DetectedFormat,
            val entries: List<BulkTitleParser.ParsedBulkEntry>,
            val formattedLines: List<String>,
            val totalRawEntries: Int,
            val totalUniqueEntries: Int,
            val dedupedCount: Int,
            val cappedOutCount: Int,
            val alreadyInVaultCount: Int,
            val alreadyInTrashCount: Int
        ) : ImportResult() {
            val summaryMessage: String
                get() = buildString {
                    if (cappedOutCount > 0) {
                        append("Loaded first ${entries.size} of $totalUniqueEntries entries")
                    } else {
                        append("${entries.size} ready from ${format.label}")
                    }
                    if (dedupedCount > 0) append(" · $dedupedCount merged")
                    if (alreadyInVaultCount > 0) append(" · $alreadyInVaultCount in Vault")
                    if (alreadyInTrashCount > 0) append(" · $alreadyInTrashCount in Trash")
                }
        }

        data class Error(val message: String) : ImportResult()
    }

    private data class RawImportedRecord(
        val title: String,
        val status: String? = null,          // "watchlist" | "watching" | "completed"
        val episode: Int? = null,
        val chapter: Int? = null,
        val volume: Int? = null,
        val score: Int? = null,              // normalized 1..10
        val seasons: List<Int> = emptyList(),
        val formatTag: String? = null,       // "anime" | "manga" | "manhwa" | "movie" | "series" | "kdrama"
        val year: String? = null,
        val isReadingHint: Boolean = false
    )

    private val DOCTYPE_OR_ENTITY_REGEX = Regex("""(?is)<!\s*(?:DOCTYPE|ENTITY)\b""")
    private val UNSAFE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "pdf", "zip", "mp4", "mp3", "apk", "exe")

    /** Reads at most [maxBytes] from [inputStream] on a background thread and delegates to [parseContent]. */
    fun parseStream(
        inputStream: InputStream,
        fileName: String? = null,
        mimeType: String? = null,
        activeVaultItems: List<VaultWorkView> = emptyList(),
        trashedVaultItems: List<VaultWorkView> = emptyList(),
        maxBytes: Int = MAX_FILE_BYTES,
        softCap: Int = MAX_ENTRIES
    ): ImportResult {
        val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
        if (ext.isNotBlank() && ext in UNSAFE_EXTENSIONS) {
            return ImportResult.Error("Unsupported file type (.$ext). Choose a TXT, CSV, MAL XML, or AniList JSON file.")
        }
        val bytes = try {
            val buffer = ByteArray(8192)
            val out = ByteArrayOutputStream()
            var total = 0
            while (true) {
                val read = inputStream.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    return ImportResult.Error("File is too large (max ${maxBytes / (1024 * 1024)} MB). Split your list and try again.")
                }
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        } catch (_: Exception) {
            return ImportResult.Error("Couldn't read that file. Please try another TXT, CSV, XML, or JSON file.")
        }

        val text = bytes.toString(Charsets.UTF_8)
        return parseContent(
            rawText = text,
            fileName = fileName,
            mimeType = mimeType,
            activeVaultItems = activeVaultItems,
            trashedVaultItems = trashedVaultItems,
            softCap = softCap
        )
    }

    /** Pure string entry point ideal for fast local JVM unit tests. */
    fun parseContent(
        rawText: String,
        fileName: String? = null,
        mimeType: String? = null,
        activeVaultItems: List<VaultWorkView> = emptyList(),
        trashedVaultItems: List<VaultWorkView> = emptyList(),
        softCap: Int = MAX_ENTRIES
    ): ImportResult {
        if (rawText.toByteArray(Charsets.UTF_8).size > MAX_FILE_BYTES) {
            return ImportResult.Error("File is too large (max ${MAX_FILE_BYTES / (1024 * 1024)} MB). Split your list and try again.")
        }
        val cleaned = rawText.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) {
            return ImportResult.Error("This file appears to be empty.")
        }

        val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
        if (ext.isNotBlank() && ext in UNSAFE_EXTENSIONS) {
            return ImportResult.Error("Unsupported file type (.$ext). Choose a TXT, CSV, MAL XML, or AniList JSON file.")
        }

        val format = detectFormat(cleaned, ext, mimeType.orEmpty().lowercase(Locale.ROOT))
        val rawRecords = try {
            when (format) {
                DetectedFormat.MAL_XML -> parseMalXml(cleaned)
                DetectedFormat.ANILIST_JSON -> parseAniListJson(cleaned)
                DetectedFormat.CSV -> parseCsv(cleaned)
                DetectedFormat.TXT -> parseTxt(cleaned)
            }
        } catch (ex: MalformedImportException) {
            return ImportResult.Error(ex.message ?: "Couldn't parse this ${format.label} file.")
        } catch (_: Exception) {
            return ImportResult.Error("This ${format.label} file looks malformed or unreadable.")
        }

        if (rawRecords.isEmpty()) {
            return ImportResult.Error("No valid titles were found in this ${format.label} file.")
        }

        return finalizeRecords(
            format = format,
            records = rawRecords,
            activeVaultItems = activeVaultItems,
            trashedVaultItems = trashedVaultItems,
            softCap = softCap
        )
    }

    private fun detectFormat(content: String, ext: String, mime: String): DetectedFormat = when {
        ext == "xml" || mime.contains("xml") || content.startsWith("<?xml") ||
            content.startsWith("<myanimelist") || content.startsWith("<anime") || content.startsWith("<manga") ->
            DetectedFormat.MAL_XML
        ext == "json" || mime.contains("json") || content.startsWith("{") || content.startsWith("[") ->
            DetectedFormat.ANILIST_JSON
        ext == "csv" || mime.contains("csv") || looksLikeCsv(content) ->
            DetectedFormat.CSV
        else -> DetectedFormat.TXT
    }

    private fun looksLikeCsv(content: String): Boolean {
        val firstLine = content.lineSequence().firstOrNull { it.isNotBlank() }?.lowercase(Locale.ROOT).orEmpty()
        if (!firstLine.contains(',') && !firstLine.contains('\t')) return false
        val headerTokens = listOf("title", "name", "series_title", "manga_title", "status", "episodes", "chapters", "progress", "score", "rating", "season")
        return headerTokens.any { firstLine.contains(it) }
    }

    private class MalformedImportException(message: String) : Exception(message)

    // --- Plain TXT ---

    private fun parseTxt(content: String): List<RawImportedRecord> {
        val out = mutableListOf<RawImportedRecord>()
        content.replace("\r\n", "\n").replace('\r', '\n').lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("//")) return@forEach
            val parsed = BulkTitleParser.parseSingleLine(trimmed, "txt_${out.size}") ?: return@forEach
            out += RawImportedRecord(
                title = parsed.cleanTitle,
                status = parsed.hintStatus,
                episode = parsed.hintEpisode,
                chapter = parsed.hintChapter,
                volume = parsed.hintVolume,
                score = parsed.hintScore,
                seasons = parsed.effectiveSeasons,
                formatTag = parsed.hintFormatTag,
                year = parsed.hintYear,
                isReadingHint = parsed.hintChapter != null || parsed.hintVolume != null
            )
        }
        return out
    }

    // --- RFC Quote-Aware CSV ---

    private fun parseCsv(content: String): List<RawImportedRecord> {
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n')
        val firstNonBlank = normalized.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val delimiter = when {
            firstNonBlank.count { it == '\t' } > firstNonBlank.count { it == ',' } -> '\t'
            firstNonBlank.count { it == ';' } > firstNonBlank.count { it == ',' } -> ';'
            else -> ','
        }

        val rows = parseCsvRows(normalized, delimiter).filter { row -> row.any { it.isNotBlank() } }
        if (rows.isEmpty()) return emptyList()

        val headerRow = rows.first().map { it.trim().lowercase(Locale.ROOT).replace(Regex("""[^a-z0-9_]+"""), "_") }
        val titleAliases = setOf("title", "name", "series_title", "manga_title", "media_title", "show", "anime", "manga", "work")
        val statusAliases = setOf("status", "my_status", "watch_status", "read_status", "media_status", "state", "list")
        val episodeAliases = setOf("episodes", "episode", "ep", "eps", "progress", "my_watched_episodes", "watched_episodes", "episodes_watched", "watched")
        val chapterAliases = setOf("chapters", "chapter", "ch", "my_read_chapters", "read_chapters", "chapters_read")
        val volumeAliases = setOf("volumes", "volume", "vol", "my_read_volumes", "read_volumes", "volumes_read")
        val scoreAliases = setOf("score", "rating", "my_score", "stars", "user_score")
        val seasonAliases = setOf("season", "seasons", "season_number")
        val formatAliases = setOf("format", "type", "media_type", "media", "category", "kind")
        val yearAliases = setOf("year", "release_year")

        val titleIdx = headerRow.indexOfFirst { it in titleAliases }
        val hasHeader = titleIdx >= 0

        if (!hasHeader) {
            // Headerless single-column or title-first CSV fallback
            return rows.mapNotNull { row ->
                val rawTitle = row.firstOrNull()?.trim().orEmpty()
                if (rawTitle.isBlank()) return@mapNotNull null
                val parsed = BulkTitleParser.parseSingleLine(rawTitle, "csv_${rawTitle.hashCode()}") ?: return@mapNotNull null
                RawImportedRecord(
                    title = parsed.cleanTitle,
                    status = parsed.hintStatus,
                    episode = parsed.hintEpisode,
                    chapter = parsed.hintChapter,
                    volume = parsed.hintVolume,
                    score = parsed.hintScore,
                    seasons = parsed.effectiveSeasons,
                    formatTag = parsed.hintFormatTag,
                    year = parsed.hintYear,
                    isReadingHint = parsed.hintChapter != null || parsed.hintVolume != null
                )
            }
        }

        val statusIdx = headerRow.indexOfFirst { it in statusAliases }
        val epIdx = headerRow.indexOfFirst { it in episodeAliases }
        val chIdx = headerRow.indexOfFirst { it in chapterAliases }
        val volIdx = headerRow.indexOfFirst { it in volumeAliases }
        val scoreIdx = headerRow.indexOfFirst { it in scoreAliases }
        val seasonIdx = headerRow.indexOfFirst { it in seasonAliases }
        val formatIdx = headerRow.indexOfFirst { it in formatAliases }
        val yearIdx = headerRow.indexOfFirst { it in yearAliases }

        return rows.drop(1).mapNotNull { row ->
            val rawTitle = row.getOrNull(titleIdx)?.trim().orEmpty()
            if (rawTitle.isBlank()) return@mapNotNull null
            val fmt = formatIdx.takeIf { it >= 0 }?.let { normalizeFormat(row.getOrNull(it), null) }
            val isReading = fmt == "manga" || fmt == "manhwa" || (chIdx >= 0 && !row.getOrNull(chIdx).isNullOrBlank())
            val epVal = epIdx.takeIf { it >= 0 }?.let { row.getOrNull(it)?.trim()?.toIntOrNull()?.takeIf { n -> n > 0 } }
            val chVal = chIdx.takeIf { it >= 0 }?.let { row.getOrNull(it)?.trim()?.toIntOrNull()?.takeIf { n -> n > 0 } }
            val volVal = volIdx.takeIf { it >= 0 }?.let { row.getOrNull(it)?.trim()?.toIntOrNull()?.takeIf { n -> n > 0 } }
            val seasons = seasonIdx.takeIf { it >= 0 }?.let { parseSeasonField(row.getOrNull(it)) }.orEmpty()
            val status = statusIdx.takeIf { it >= 0 }?.let { normalizeStatus(row.getOrNull(it)) }
            val score = scoreIdx.takeIf { it >= 0 }?.let { normalizeScore(row.getOrNull(it)?.toDoubleOrNull()) }
            val yr = yearIdx.takeIf { it >= 0 }?.let { row.getOrNull(it)?.trim()?.take(4)?.takeIf { y -> y.length == 4 && y.all(Char::isDigit) } }

            RawImportedRecord(
                title = rawTitle,
                status = status,
                episode = if (isReading && chVal == null) null else epVal,
                chapter = if (isReading) (chVal ?: epVal) else chVal,
                volume = volVal,
                score = score,
                seasons = seasons,
                formatTag = fmt,
                year = yr,
                isReadingHint = isReading
            )
        }
    }

    private fun parseCsvRows(input: String, delimiter: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < input.length) {
            val c = input[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < input.length && input[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(c)
                    }
                }
                c == '"' && field.isEmpty() -> inQuotes = true
                c == delimiter -> {
                    currentRow += field.toString()
                    field.setLength(0)
                }
                c == '\n' -> {
                    currentRow += field.toString()
                    field.setLength(0)
                    rows += currentRow
                    currentRow = mutableListOf()
                }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += field.toString()
            rows += currentRow
        }
        return rows
    }

    // --- XXE-Safe MyAnimeList XML (JDK SAXParser — works in Android AND plain local JVM tests!) ---

    private fun parseMalXml(content: String): List<RawImportedRecord> {
        if (DOCTYPE_OR_ENTITY_REGEX.containsMatchIn(content)) {
            throw MalformedImportException("XML files containing DOCTYPE or ENTITY declarations aren't supported.")
        }

        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING, true) }
        }
        val parser = factory.newSAXParser()
        val records = mutableListOf<RawImportedRecord>()

        val handler = object : DefaultHandler() {
            private var inEntryType: String? = null // "anime" | "manga"
            private var activeTag: String = ""
            private val textBuf = StringBuilder()

            private var title = ""
            private var status: String? = null
            private var episodes: Int? = null
            private var chapters: Int? = null
            private var volumes: Int? = null
            private var score: Int? = null
            private var rawType: String? = null

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                val tag = (qName ?: localName).orEmpty().lowercase(Locale.ROOT)
                if (tag == "anime" || tag == "manga") {
                    inEntryType = tag
                    title = ""
                    status = null
                    episodes = null
                    chapters = null
                    volumes = null
                    score = null
                    rawType = null
                }
                activeTag = tag
                textBuf.setLength(0)
            }

            override fun characters(ch: CharArray?, start: Int, length: Int) {
                if (ch != null && length > 0 && inEntryType != null) {
                    textBuf.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val tag = (qName ?: localName).orEmpty().lowercase(Locale.ROOT)
                val value = textBuf.toString().trim()
                if (inEntryType != null) {
                    when (tag) {
                        "series_title", "manga_title" -> if (value.isNotBlank()) title = value
                        "my_status" -> status = normalizeStatus(value)
                        "my_watched_episodes" -> episodes = value.toIntOrNull()?.takeIf { it > 0 }
                        "my_read_chapters" -> chapters = value.toIntOrNull()?.takeIf { it > 0 }
                        "my_read_volumes" -> volumes = value.toIntOrNull()?.takeIf { it > 0 }
                        "my_score" -> score = normalizeScore(value.toDoubleOrNull())
                        "series_type", "manga_type" -> rawType = value
                        "anime", "manga" -> {
                            if (title.isNotBlank()) {
                                val isManga = tag == "manga"
                                val fmt = normalizeFormat(rawType, if (isManga) "manga" else "anime")
                                records += RawImportedRecord(
                                    title = title,
                                    status = status,
                                    episode = if (isManga) null else episodes,
                                    chapter = if (isManga) chapters else null,
                                    volume = if (isManga) volumes else null,
                                    score = score,
                                    formatTag = fmt,
                                    isReadingHint = isManga
                                )
                            }
                            inEntryType = null
                        }
                    }
                }
                activeTag = ""
                textBuf.setLength(0)
            }
        }

        try {
            parser.parse(InputSource(StringReader(content)), handler)
        } catch (_: Exception) {
            throw MalformedImportException("This MAL XML file looks malformed or incomplete.")
        }
        return records
    }

    // --- AniList JSON (`lists[].entries[]`, `MediaListCollection`, `entries[]`, or flat array) ---

    private fun parseAniListJson(content: String): List<RawImportedRecord> {
        val rawEntries = mutableListOf<JSONObject>()
        try {
            if (content.startsWith("[")) {
                val arr = JSONArray(content)
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let(rawEntries::add)
                }
            } else {
                val root = JSONObject(content)
                val collection = root.optJSONObject("data")?.optJSONObject("MediaListCollection")
                    ?: root.optJSONObject("MediaListCollection")
                    ?: root
                val lists = collection.optJSONArray("lists")
                if (lists != null) {
                    for (i in 0 until lists.length()) {
                        val listObj = lists.optJSONObject(i) ?: continue
                        val listStatusFallback = listObj.optString("name", "").takeIf { it.isNotBlank() }
                        val entries = listObj.optJSONArray("entries") ?: continue
                        for (j in 0 until entries.length()) {
                            val entryObj = entries.optJSONObject(j) ?: continue
                            if (entryObj.optString("status").isBlank() && listStatusFallback != null) {
                                entryObj.put("_fallbackStatus", listStatusFallback)
                            }
                            rawEntries += entryObj
                        }
                    }
                } else {
                    val flatEntries = collection.optJSONArray("entries") ?: collection.optJSONArray("items")
                    if (flatEntries != null) {
                        for (i in 0 until flatEntries.length()) {
                            flatEntries.optJSONObject(i)?.let(rawEntries::add)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            throw MalformedImportException("This AniList JSON file looks malformed or unreadable.")
        }

        return rawEntries.mapNotNull { obj ->
            val media = obj.optJSONObject("media")
            val title = extractAniListTitle(media ?: obj) ?: return@mapNotNull null
            val rawStatus = obj.optString("status").ifBlank { obj.optString("_fallbackStatus") }
            val status = normalizeStatus(rawStatus)
            val rawMediaType = media?.optString("type").orEmpty().ifBlank { obj.optString("type") }
            val rawFormat = media?.optString("format").orEmpty().ifBlank { obj.optString("format") }
            val country = media?.optString("countryOfOrigin").orEmpty().ifBlank { obj.optString("countryOfOrigin") }
            val fmt = normalizeFormat(rawFormat.ifBlank { rawMediaType }, rawMediaType, country)
            val isReading = fmt == "manga" || fmt == "manhwa" || rawMediaType.equals("MANGA", ignoreCase = true)
            val prog = obj.optInt("progress", -1).takeIf { it > 0 }
                ?: obj.optInt("episodes", -1).takeIf { it > 0 }
            val progCh = if (isReading) (prog ?: obj.optInt("chapters", -1).takeIf { it > 0 }) else obj.optInt("chapters", -1).takeIf { it > 0 }
            val progVol = obj.optInt("progressVolumes", -1).takeIf { it > 0 }
                ?: obj.optInt("volumes", -1).takeIf { it > 0 }
            val scoreVal = obj.optDouble("score", 0.0).takeIf { it > 0.0 }
                ?: obj.optDouble("rating", 0.0).takeIf { it > 0.0 }
            val seasonNum = obj.optInt("season", -1).takeIf { it in 1..40 }
            val yr = media?.optInt("seasonYear", -1)?.takeIf { it in 1900..2100 }?.toString()
                ?: media?.optJSONObject("startDate")?.optInt("year", -1)?.takeIf { it in 1900..2100 }?.toString()

            RawImportedRecord(
                title = title,
                status = status,
                episode = if (isReading) null else prog,
                chapter = progCh,
                volume = progVol,
                score = normalizeScore(scoreVal),
                seasons = if (seasonNum != null) listOf(seasonNum) else emptyList(),
                formatTag = fmt,
                year = yr,
                isReadingHint = isReading
            )
        }
    }

    private fun extractAniListTitle(obj: JSONObject): String? {
        val titleObj = obj.optJSONObject("title")
        if (titleObj != null) {
            listOf("english", "userPreferred", "romaji", "native").forEach { key ->
                val candidate = titleObj.optString(key).trim()
                if (candidate.isNotBlank() && !candidate.equals("null", ignoreCase = true)) {
                    return candidate
                }
            }
        }
        val flat = obj.optString("title").trim().ifBlank { obj.optString("name").trim() }
        return flat.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    }

    // --- Normalization & Finalization ---

    private fun normalizeStatus(raw: String?): String? {
        val s = raw?.trim()?.lowercase(Locale.ROOT)?.replace('_', ' ')?.replace('-', ' ') ?: return null
        if (s.isBlank()) return null
        return when {
            s in setOf("completed", "complete", "done", "watched", "finished", "read") -> "completed"
            s in setOf("watching", "reading", "current", "repeating", "rewatching", "rereading", "in progress", "on hold", "paused", "ongoing") -> "watching"
            s in setOf("plan to watch", "plan to read", "planning", "plan", "watchlist", "ptw", "ptr") -> "watchlist"
            else -> null
        }
    }

    private fun normalizeScore(raw: Double?): Int? {
        if (raw == null || raw.isNaN() || raw <= 0.0) return null
        val normalized = when {
            raw > 10.0 -> (raw / 10.0)
            else -> raw
        }
        return kotlin.math.floor(normalized + 0.5).toInt().coerceIn(1, 10)
    }

    private fun normalizeFormat(raw: String?, fallbackType: String?, country: String = ""): String? {
        val f = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val fb = fallbackType?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val cc = country.trim().uppercase(Locale.ROOT)
        return when {
            f == "manhwa" || f == "manhua" -> "manhwa"
            f == "manga" || f == "one_shot" || f == "oneshot" || f == "novel" ->
                if (cc == "KR" || cc == "CN") "manhwa" else "manga"
            f == "movie" || f == "film" -> "movie"
            f == "kdrama" || f == "k-drama" -> "kdrama"
            f == "tv" || f == "tv_short" || f == "ova" || f == "ona" || f == "special" || f == "anime" ->
                if (fb == "series") (if (cc == "KR") "kdrama" else "series") else "anime"
            f == "series" -> if (cc == "KR") "kdrama" else "series"
            fb == "manga" -> if (cc == "KR" || cc == "CN") "manhwa" else "manga"
            fb == "anime" -> "anime"
            else -> null
        }
    }

    private fun parseSeasonField(raw: String?): List<Int> {
        val s = raw?.trim().orEmpty()
        if (s.isBlank()) return emptyList()
        val single = s.toIntOrNull()
        if (single != null && single in 1..40) return listOf(single)
        val parsed = BulkTitleParser.parseSingleLine("Title S$s", "s")
        return parsed?.effectiveSeasons.orEmpty()
    }

    private fun finalizeRecords(
        format: DetectedFormat,
        records: List<RawImportedRecord>,
        activeVaultItems: List<VaultWorkView>,
        trashedVaultItems: List<VaultWorkView>,
        softCap: Int
    ): ImportResult.Success {
        val deduped = LinkedHashMap<String, BulkTitleParser.ParsedBulkEntry>()
        var dupCount = 0

        records.forEachIndexed { idx, rec ->
            val baseParsed = BulkTitleParser.parseSingleLine(rec.title, "imp_${idx}_${rec.title.hashCode().toUInt()}")
                ?: return@forEachIndexed
            val mergedSeasons = (baseParsed.effectiveSeasons + rec.seasons).distinct().sorted()
            val entry = baseParsed.copy(
                hintSeasonStart = mergedSeasons.firstOrNull() ?: baseParsed.hintSeasonStart,
                hintSeasonEnd = mergedSeasons.lastOrNull()?.takeIf { it > (mergedSeasons.firstOrNull() ?: 0) }
                    ?: baseParsed.hintSeasonEnd,
                requestedSeasons = mergedSeasons,
                hintEpisode = rec.episode ?: baseParsed.hintEpisode,
                hintChapter = rec.chapter ?: baseParsed.hintChapter,
                hintVolume = rec.volume ?: baseParsed.hintVolume,
                hintStatus = rec.status ?: baseParsed.hintStatus,
                hintFormatTag = rec.formatTag ?: baseParsed.hintFormatTag,
                hintYear = rec.year ?: baseParsed.hintYear,
                hintScore = rec.score ?: baseParsed.hintScore
            )
            val existing = deduped[entry.normalizedKey]
            if (existing == null) {
                deduped[entry.normalizedKey] = entry
            } else {
                dupCount++
                val unionSeasons = (existing.effectiveSeasons + entry.effectiveSeasons).distinct().sorted()
                val winner = if (entry.hintRichness > existing.hintRichness) entry else existing
                val other = if (winner === entry) existing else entry
                deduped[entry.normalizedKey] = winner.copy(
                    id = existing.id,
                    requestedSeasons = unionSeasons,
                    hintSeasonStart = unionSeasons.firstOrNull() ?: winner.hintSeasonStart,
                    hintSeasonEnd = unionSeasons.lastOrNull()?.takeIf { it > (unionSeasons.firstOrNull() ?: 0) }
                        ?: winner.hintSeasonEnd,
                    hintEpisode = winner.hintEpisode ?: other.hintEpisode,
                    hintChapter = winner.hintChapter ?: other.hintChapter,
                    hintVolume = winner.hintVolume ?: other.hintVolume,
                    hintStatus = winner.hintStatus ?: other.hintStatus,
                    hintFormatTag = winner.hintFormatTag ?: other.hintFormatTag,
                    hintYear = winner.hintYear ?: other.hintYear,
                    hintScore = winner.hintScore ?: other.hintScore
                )
            }
        }

        val allUnique = deduped.values.toList()
        val capped = allUnique.take(softCap)
        val cappedOut = (allUnique.size - capped.size).coerceAtLeast(0)

        val vaultKeys = activeVaultItems.map { BulkTitleParser.compactSpacingKey(BulkTitleParser.extractCoreFranchiseHead(it.title)) }.toSet() +
            activeVaultItems.map { BulkTitleParser.compactSpacingKey(it.title) }.toSet()
        val trashKeys = trashedVaultItems.map { BulkTitleParser.compactSpacingKey(BulkTitleParser.extractCoreFranchiseHead(it.title)) }.toSet() +
            trashedVaultItems.map { BulkTitleParser.compactSpacingKey(it.title) }.toSet()

        var inVault = 0
        var inTrash = 0
        capped.forEach { entry ->
            val key = BulkTitleParser.compactSpacingKey(entry.searchQuery)
            if (key.isNotBlank() && key in vaultKeys) inVault++
            else if (key.isNotBlank() && key in trashKeys) inTrash++
        }

        val formattedLines = capped.map(::formatEntryLine)
        return ImportResult.Success(
            format = format,
            entries = capped,
            formattedLines = formattedLines,
            totalRawEntries = records.size,
            totalUniqueEntries = allUnique.size,
            dedupedCount = dupCount,
            cappedOutCount = cappedOut,
            alreadyInVaultCount = inVault,
            alreadyInTrashCount = inTrash
        )
    }

    /** Formats a clean, human-readable Bulk line preserving seasons, progress, status, and format. */
    fun formatEntryLine(entry: BulkTitleParser.ParsedBulkEntry): String = buildString {
        append(entry.searchQuery.ifBlank { entry.cleanTitle })
        val seasons = entry.effectiveSeasons
        if (seasons.size > 1) {
            val contiguous = seasons.last() - seasons.first() + 1 == seasons.size
            append(" ")
            append(if (contiguous) "S${seasons.first()}-S${seasons.last()}" else "(Season ${seasons.joinToString(", ")})")
        } else if (seasons.size == 1 && seasons.first() > 1) {
            append(" S${seasons.first()}")
        }
        entry.hintYear?.takeIf { it.length == 4 }?.let { yr ->
            if (!toString().contains("($yr)")) append(" ($yr)")
        }
        entry.hintFormatTag?.let { fmt ->
            val label = when (fmt) {
                "anime" -> "Anime"
                "manga" -> "Manga"
                "manhwa" -> "Manhwa"
                "movie" -> "Movie"
                "series" -> "Series"
                "kdrama" -> "K-Drama"
                else -> null
            }
            if (label != null && !toString().contains("[$label]", ignoreCase = true)) {
                append(" [$label]")
            }
        }
        entry.hintChapter?.takeIf { it > 0 }?.let { append(" ch $it") }
            ?: entry.hintEpisode?.takeIf { it > 0 }?.let { append(" ep $it") }
        entry.hintVolume?.takeIf { it > 0 }?.let { append(" vol $it") }
        when (entry.hintStatus) {
            "completed" -> append(" done")
            "watching" -> append(if (entry.hintChapter != null) " reading" else " watching")
            "watchlist" -> Unit
        }
    }.trim()
}
