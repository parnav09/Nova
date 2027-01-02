package com.example.domain

import java.text.Normalizer
import java.util.Locale

/**
 * Pure Kotlin parser for Bulk Import pasted lists and voice chips.
 *
 * Safety guarantees:
 * - Newline priority: multi-line pastes split strictly on newlines so subtitles with commas
 *   (e.g. "Re:Zero, Starting Life in Another World") stay intact. Single-line pastes fall back
 *   to smart comma splitting that ignores commas inside parentheses/brackets.
 * - Multi-season parenthetical & trailing hints: recognizes `(Season 1, 2)`, `(Season 1 & 2)`,
 *   `(S1, S2)`, `(S1–S3)`, `Season 1 to 2`, `1_2`, `[Anime]` / `[Manga]` / `[Movie]` etc.,
 *   stripping tags strictly from `searchQuery` while preserving display labels.
 * - Unicode & spacing normalization: maps `×` / `✕` / `✖` -> `x`, folds diacritics, strips
 *   punctuation for matching, and exposes `compactSpacingKey` so `Dandadan` matches `Dan Da Dan`.
 * - Trailing-only hint peeling: titles containing numbers/words like `Mob Psycho 100`, `86`,
 *   `Episode of Sabo`, or `Abandoned` are never corrupted.
 * - Case-insensitive deduplication keeping the entry with the richer inline hint.
 */
object BulkTitleParser {

    const val DEFAULT_SOFT_CAP = 400

    data class ParsedBulkEntry(
        val id: String,
        val rawLine: String,
        val cleanTitle: String,
        val normalizedKey: String,
        val hintSeasonStart: Int? = null,
        val hintSeasonEnd: Int? = null,
        val hintEpisode: Int? = null,
        val hintChapter: Int? = null,
        val hintVolume: Int? = null,
        val hintStatus: String? = null,     // "watchlist" | "watching" | "completed"
        val hintOngoing: Boolean = false,
        val fromVoiceChip: Boolean = false,
        val hintYear: String? = null,
        val searchQuery: String = cleanTitle,
        val requestedSeasons: List<Int> = emptyList(),
        val hintFormatTag: String? = null,  // "anime" | "manga" | "manhwa" | "movie" | "series" | "kdrama"
        val hintScore: Int? = null          // Optional 1..10 score imported from CSV / MAL XML / AniList JSON
    ) {
        val hintRichness: Int
            get() = listOfNotNull(
                hintSeasonStart,
                hintSeasonEnd,
                hintEpisode,
                hintChapter,
                hintVolume,
                hintStatus,
                hintFormatTag,
                hintScore
            ).size + requestedSeasons.size + if (hintOngoing) 1 else 0

        val effectiveSeasons: List<Int>
            get() = when {
                requestedSeasons.isNotEmpty() -> requestedSeasons.distinct().sorted()
                hintSeasonStart != null -> {
                    val end = hintSeasonEnd?.coerceAtLeast(hintSeasonStart) ?: hintSeasonStart
                    (hintSeasonStart..minOf(end, hintSeasonStart + 15)).toList()
                }
                else -> emptyList()
            }

        val hintBadgeLabel: String?
            get() {
                val parts = mutableListOf<String>()
                val seasons = effectiveSeasons
                if (seasons.size > 1) {
                    val contiguous = seasons.last() - seasons.first() + 1 == seasons.size
                    parts += if (contiguous) "S${seasons.first()}-S${seasons.last()}" else seasons.joinToString(",") { "S$it" }
                } else if (seasons.size == 1) {
                    parts += "S${seasons.first()}"
                }
                if (hintEpisode != null) parts += "Ep $hintEpisode"
                if (hintChapter != null) parts += "Ch $hintChapter"
                if (hintVolume != null) parts += "Vol $hintVolume"
                when (hintStatus) {
                    "completed" -> parts += "Done"
                    "watching" -> parts += if (hintChapter != null) "Reading" else "Watching"
                    "watchlist" -> parts += "Plan"
                }
                if (hintScore != null && hintScore in 1..10) parts += "★$hintScore"
                if (hintOngoing) parts += "Ongoing"
                return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
            }
    }

    data class BulkParseResult(
        val entries: List<ParsedBulkEntry>,
        val totalRawEntries: Int,
        val dedupedCount: Int,
        val cappedOutCount: Int,
        val softCap: Int
    )

    private val LEADING_BULLET_OR_INDEX = Regex(
        """^\s*(?:[-*•–—·+]|\d{1,4}[.):\]]|\[\d{1,4}\]|#\d{1,4})\s+"""
    )

    private val TRAILING_PAREN_BLOCK = Regex(
        """\s*[\(\[]([^\)\]]{1,64})[\)\]]\s*$"""
    )

    private val TRAILING_SEPARATOR = Regex("""[\s,;:\-|–—/]+$""")
    private val COMBINING_MARKS = Regex("""\p{InCombiningDiacriticalMarks}+""")

    private val TRAILING_EP = Regex("""(?i)(?:^|[\s,;\-|–—/]+)(?:ep(?:isode)?\.?\s*(\d{1,4}))\s*$""")
    private val TRAILING_CH = Regex("""(?i)(?:^|[\s,;\-|–—/]+)(?:ch(?:apter)?\.?\s*(\d{1,5}))\s*$""")
    private val TRAILING_VOL = Regex("""(?i)(?:^|[\s,;\-|–—/]+)(?:vol(?:ume)?\.?\s*(\d{1,4}))\s*$""")
    private val TRAILING_SEASON_RANGE = Regex(
        """(?i)(?:^|[\s,;\-|–—/]+)(?:s(?:easons?)?\.?\s*(\d{1,2})\s*(?:[-–—_]|to|&|\+)\s*s?(?:easons?)?\.?\s*(\d{1,2}))\s*$"""
    )
    private val TRAILING_SEASON_LIST = Regex(
        """(?i)(?:^|[\s,;\-|–—/]+)(?:seasons?|s\.?)\s*(\d{1,2}(?:\s*(?:,|&|and|_|[-–—]|to)\s*s?(?:eason)?\.?\s*\d{1,2})+)\s*$"""
    )
    private val TRAILING_BARE_COMPACT_RANGE = Regex(
        """(?i)(?:[\s,;]+)(\d{1,2})\s*(?:[-–—_])\s*(\d{1,2})\s*$"""
    )
    private val TRAILING_SEASON_SINGLE = Regex(
        """(?i)(?:^|[\s,;\-|–—/]+)(?:s(?:eason)?\.?\s*(\d{1,2}))\s*$"""
    )
    private val TRAILING_STATUS = Regex(
        """(?i)(?:^|[\s,;\-|–—/]+)(done|watched|finished|completed|complete|plan(?:\s+to\s+(?:watch|read))?|watchlist|ptw|ptr|watching|reading|ongoing|airing)\s*$"""
    )
    private val TRAILING_PROTECTED_ABBREV = Regex("""(?i)\b(?:vol|ch|ep|st|mr|mrs|ms|dr|jr|sr|no|vs)\.$""")
    private val TRAILING_RANGE_FORBIDDEN_HEAD = Regex("""(?i)\b(?:part|cour|ep|episode|ch|chapter|vol|volume)\s*$""")

    private val PAREN_FORMAT_TAG = Regex(
        """(?i)^(anime|manga|manhwa|manhua|movie|film|series|tv|k-?drama|kdrama|ova|ona|special|dub|sub|jp|kr|cn|en|remake)$"""
    )
    private val PAREN_YEAR_TAG = Regex("""^(19\d{2}|20\d{2})$""")
    private val PAREN_COMPACT_NUM_RANGE = Regex("""^(\d{1,2})\s*(?:[-–—_]|to)\s*(\d{1,2})$""", RegexOption.IGNORE_CASE)
    private val PAREN_COMPACT_NUM_LIST = Regex("""^(\d{1,2})(?:\s*(?:,|&|and|_)\s*(\d{1,2}))+$""", RegexOption.IGNORE_CASE)

    private val SEARCH_STRIP_PAREN_TAG = Regex(
        """(?i)\s*[\(\[]\s*(?:(19\d{2}|20\d{2})|tv|anime|manga|manhwa|manhua|ova|ona|movie|film|special|dub|sub|jp|kr|cn|en|remake|series|k-?drama|kdrama|(?:seasons?|s\.?)\s*[\d,\s\-–—_&toand]+)\s*[\)\]]"""
    )
    private val EXTRACT_YEAR_PAREN = Regex("""[\(\[]\s*(19\d{2}|20\d{2})\s*[\)\]]""")

    // Core franchise head cleanup for Tier 3 progressive fallback
    private val TRAILING_SEASON_PART_HEAD = Regex(
        """(?i)\s*(?:[:\-–—]\s*(?:season|part|cour|chapter|arc|the\s+final|final\s+season|special|movie).*$|(?:season|s\.?|part|cour)\s*\d+.*$|\d+(?:st|nd|rd|th)\s+season.*$|\b(?:ii|iii|iv|v|vi)\s*$)"""
    )

    /** Unicode-safe normalization for fuzzy title comparison (`×` -> `x`, strip diacritics/punct). */
    fun normalizeForSearch(raw: String): String {
        val pre = raw
            .replace('×', 'x')
            .replace('✕', 'x')
            .replace('✖', 'x')
            .replace('’', '\'')
            .replace('‘', '\'')
            .replace('–', '-')
            .replace('—', '-')
            .replace(':', ' ')
        val decomposed = Normalizer.normalize(pre, Normalizer.Form.NFD)
        return decomposed
            .replace(COMBINING_MARKS, "")
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9\s]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    /** Space-insensitive compact key so `Dandadan` == `Dan Da Dan` and `SpyxFamily` == `Spy x Family`. */
    fun compactSpacingKey(raw: String): String =
        normalizeForSearch(raw).replace(" ", "")

    /** Extract core franchise head by stripping subtitles, trailing season/part tags, and Roman numerals. */
    fun extractCoreFranchiseHead(raw: String): String {
        val noParens = raw.replace(Regex("""\s*[\(\[][^\)\]]{1,48}[\)\]]"""), " ").trim()
        val beforeColon = noParens.substringBefore(":").substringBefore(" - ").trim()
        val base = if (beforeColon.length >= 3) beforeColon else noParens
        val stripped = base.replace(TRAILING_SEASON_PART_HEAD, "").replace(TRAILING_SEPARATOR, "").trim()
        return stripped.ifBlank { noParens.ifBlank { raw.trim() } }
    }

    fun parse(
        pastedText: String,
        voiceChips: List<String> = emptyList(),
        softCap: Int = DEFAULT_SOFT_CAP
    ): BulkParseResult {
        val rawSegments = mutableListOf<Pair<String, Boolean>>()
        val trimmedPaste = pastedText.trim()
        if (trimmedPaste.isNotEmpty()) {
            val lines = trimmedPaste
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .split('\n')
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            if (lines.size >= 2) {
                lines.forEach { rawSegments += it to false }
            } else if (lines.size == 1) {
                splitSingleLineSmart(lines.first()).forEach { seg ->
                    val clean = seg.trim()
                    if (clean.isNotEmpty()) rawSegments += clean to false
                }
            }
        }
        voiceChips.forEach { chip ->
            val clean = chip.trim()
            if (clean.isNotEmpty()) rawSegments += clean to true
        }

        val totalRaw = rawSegments.size
        val deduped = LinkedHashMap<String, ParsedBulkEntry>()
        var dupCount = 0

        rawSegments.forEachIndexed { idx, (raw, isVoice) ->
            val entry = parseSingleLine(
                rawLine = raw,
                id = "bulk_${idx}_${raw.hashCode().toUInt()}",
                fromVoiceChip = isVoice
            ) ?: return@forEachIndexed
            val existing = deduped[entry.normalizedKey]
            if (existing == null) {
                deduped[entry.normalizedKey] = entry
            } else {
                dupCount++
                val mergedSeasons = (existing.effectiveSeasons + entry.effectiveSeasons).distinct().sorted()
                val winner = if (entry.hintRichness > existing.hintRichness) entry else existing
                val other = if (winner === entry) existing else entry
                deduped[entry.normalizedKey] = winner.copy(
                    id = existing.id,
                    fromVoiceChip = existing.fromVoiceChip || entry.fromVoiceChip,
                    requestedSeasons = if (mergedSeasons.size > 1) mergedSeasons else winner.requestedSeasons,
                    hintSeasonStart = mergedSeasons.firstOrNull() ?: winner.hintSeasonStart,
                    hintSeasonEnd = mergedSeasons.lastOrNull()?.takeIf { it > (mergedSeasons.firstOrNull() ?: 0) }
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

        val allEntries = deduped.values.toList()
        val capped = allEntries.take(softCap)
        return BulkParseResult(
            entries = capped,
            totalRawEntries = totalRaw,
            dedupedCount = dupCount,
            cappedOutCount = (allEntries.size - capped.size).coerceAtLeast(0),
            softCap = softCap
        )
    }

    /** Smartly split a single-line comma/semicolon list while ignoring commas inside () or []. */
    fun splitSingleLineSmart(line: String): List<String> {
        val out = mutableListOf<String>()
        val buf = StringBuilder()
        var depth = 0
        for (ch in line) {
            when (ch) {
                '(', '[' -> {
                    depth++
                    buf.append(ch)
                }
                ')', ']' -> {
                    depth = (depth - 1).coerceAtLeast(0)
                    buf.append(ch)
                }
                ',', ';' -> {
                    if (depth == 0) {
                        val part = buf.toString().trim()
                        if (part.isNotEmpty()) out += part
                        buf.setLength(0)
                    } else {
                        buf.append(ch)
                    }
                }
                else -> buf.append(ch)
            }
        }
        val tail = buf.toString().trim()
        if (tail.isNotEmpty()) out += tail
        return out
    }

    /** Split a merged voice phrase into individual candidate title chips. */
    fun splitVoicePhrase(phrase: String): List<String> {
        val cleaned = phrase.trim()
        if (cleaned.isEmpty()) return emptyList()
        val byDelim = cleaned
            .replace("\r\n", "\n")
            .split(Regex("""[\n,;]+|\s+\band\b\s+""", RegexOption.IGNORE_CASE))
            .map { stripLeadingMarker(it).trim() }
            .filter { it.isNotEmpty() }
        return if (byDelim.size >= 2) byDelim else listOf(stripLeadingMarker(cleaned).trim())
    }

    fun stripLeadingMarker(raw: String): String {
        var s = raw.trim()
        repeat(2) {
            val next = s.replaceFirst(LEADING_BULLET_OR_INDEX, "").trim()
            if (next == s) return@repeat
            s = next
        }
        return s
    }

    private fun parseSeasonListNumbers(spec: String): List<Int> {
        val out = linkedSetOf<Int>()
        val normalized = spec
            .replace(Regex("""(?i)\b(?:seasons?|s\.?)\s*"""), "")
            .replace(Regex("""(?i)\band\b"""), ",")
            .replace("&", ",")
            .replace("_", "-")
            .replace("–", "-")
            .replace("—", "-")
            .replace(Regex("""(?i)\bto\b"""), "-")
        normalized.split(',').forEach { chunk ->
            val part = chunk.trim()
            if (part.isEmpty()) return@forEach
            if ('-' in part) {
                val bounds = part.split('-').mapNotNull { it.trim().toIntOrNull() }
                if (bounds.size == 2) {
                    val a = minOf(bounds[0], bounds[1]).coerceIn(1, 40)
                    val b = maxOf(bounds[0], bounds[1]).coerceIn(1, 40)
                    val cappedEnd = minOf(b, a + 15)
                    for (n in a..cappedEnd) out += n
                    return@forEach
                }
            }
            val single = part.toIntOrNull()
            if (single != null && single in 1..40) out += single
        }
        return out.toList().sorted()
    }

    private fun parseFormatTag(raw: String): String? = when (raw.trim().lowercase(Locale.ROOT)) {
        "anime" -> "anime"
        "manga" -> "manga"
        "manhwa", "manhua" -> "manhwa"
        "movie", "film" -> "movie"
        "series", "tv" -> "series"
        "kdrama", "k-drama" -> "kdrama"
        else -> null
    }

    fun parseSingleLine(
        rawLine: String,
        id: String,
        fromVoiceChip: Boolean = false
    ): ParsedBulkEntry? {
        var working = stripLeadingMarker(rawLine)
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (working.isEmpty()) return null

        var hintSeasonStart: Int? = null
        var hintSeasonEnd: Int? = null
        val requestedSeasons = linkedSetOf<Int>()
        var hintEpisode: Int? = null
        var hintChapter: Int? = null
        var hintVolume: Int? = null
        var hintStatus: String? = null
        var hintOngoing = false
        var hintYear: String? = null
        var hintFormatTag: String? = null

        fun recordSeasons(list: List<Int>) {
            if (list.isEmpty()) return
            requestedSeasons.addAll(list)
            val sorted = requestedSeasons.sorted()
            hintSeasonStart = sorted.first()
            hintSeasonEnd = sorted.last().takeIf { it > sorted.first() }
        }

        fun applyHintToken(text: String): Boolean {
            var remaining = text.trim()
            var changedAny = false
            while (remaining.isNotEmpty()) {
                val ep = TRAILING_EP.find(remaining)
                if (ep != null && ep.range.last == remaining.lastIndex) {
                    val v = ep.groupValues[1].toIntOrNull()
                    if (v != null && hintEpisode == null) {
                        val candidateBase = remaining.substring(0, ep.range.first).trim()
                        if (candidateBase.isNotEmpty()) {
                            hintEpisode = v
                            remaining = candidateBase
                            changedAny = true
                            continue
                        }
                    }
                }
                val ch = TRAILING_CH.find(remaining)
                if (ch != null && ch.range.last == remaining.lastIndex) {
                    val v = ch.groupValues[1].toIntOrNull()
                    if (v != null && hintChapter == null) {
                        val candidateBase = remaining.substring(0, ch.range.first).trim()
                        if (candidateBase.isNotEmpty()) {
                            hintChapter = v
                            remaining = candidateBase
                            changedAny = true
                            continue
                        }
                    }
                }
                val vol = TRAILING_VOL.find(remaining)
                if (vol != null && vol.range.last == remaining.lastIndex) {
                    val v = vol.groupValues[1].toIntOrNull()
                    if (v != null && hintVolume == null) {
                        val candidateBase = remaining.substring(0, vol.range.first).trim()
                        if (candidateBase.isNotEmpty()) {
                            hintVolume = v
                            remaining = candidateBase
                            changedAny = true
                            continue
                        }
                    }
                }
                val sList = TRAILING_SEASON_LIST.find(remaining)
                if (sList != null && sList.range.last == remaining.lastIndex) {
                    val nums = parseSeasonListNumbers(sList.groupValues[1])
                    if (nums.isNotEmpty()) {
                        val candidateBase = remaining.substring(0, sList.range.first).trim()
                        if (candidateBase.isNotEmpty()) {
                            recordSeasons(nums)
                            remaining = candidateBase
                            changedAny = true
                            continue
                        }
                    }
                }
                val sr = TRAILING_SEASON_RANGE.find(remaining)
                if (sr != null && sr.range.last == remaining.lastIndex) {
                    val a = sr.groupValues[1].toIntOrNull()
                    val b = sr.groupValues[2].toIntOrNull()
                    if (a != null && b != null && a in 1..40 && b in 1..40) {
                        val candidateBase = remaining.substring(0, sr.range.first).trim()
                        if (candidateBase.isNotEmpty()) {
                            val lo = minOf(a, b)
                            val hi = minOf(maxOf(a, b), lo + 15)
                            recordSeasons((lo..hi).toList())
                            remaining = candidateBase
                            changedAny = true
                            continue
                        }
                    }
                }
                val bareRange = TRAILING_BARE_COMPACT_RANGE.find(remaining)
                if (bareRange != null && bareRange.range.last == remaining.lastIndex && requestedSeasons.isEmpty()) {
                    val a = bareRange.groupValues[1].toIntOrNull()
                    val b = bareRange.groupValues[2].toIntOrNull()
                    val candidateBase = remaining.substring(0, bareRange.range.first).trim()
                    val hasLetter = candidateBase.any { it.isLetter() }
                    val notForbiddenHead = !TRAILING_RANGE_FORBIDDEN_HEAD.containsMatchIn(candidateBase)
                    if (a != null && b != null && a in 1..15 && b in 1..20 && a != b &&
                        maxOf(a, b) - minOf(a, b) <= 15 && hasLetter && notForbiddenHead
                    ) {
                        val lo = minOf(a, b)
                        val hi = maxOf(a, b)
                        recordSeasons((lo..hi).toList())
                        remaining = candidateBase
                        changedAny = true
                        continue
                    }
                }
                val ss = TRAILING_SEASON_SINGLE.find(remaining)
                if (ss != null && ss.range.last == remaining.lastIndex) {
                    val a = ss.groupValues[1].toIntOrNull()
                    if (a != null && a in 1..40 && requestedSeasons.isEmpty()) {
                        val candidateBase = remaining.substring(0, ss.range.first).trim()
                        if (candidateBase.isNotEmpty()) {
                            recordSeasons(listOf(a))
                            remaining = candidateBase
                            changedAny = true
                            continue
                        }
                    }
                }
                val st = TRAILING_STATUS.find(remaining)
                if (st != null && st.range.last == remaining.lastIndex) {
                    val kw = st.groupValues[1].lowercase(Locale.ROOT)
                    val candidateBase = remaining.substring(0, st.range.first).trim()
                    if (candidateBase.isNotEmpty()) {
                        when {
                            kw in setOf("done", "watched", "finished", "completed", "complete") ->
                                if (hintStatus == null) hintStatus = "completed"
                            kw in setOf("watchlist", "ptw", "ptr") || kw.startsWith("plan") ->
                                if (hintStatus == null) hintStatus = "watchlist"
                            kw in setOf("watching", "reading") ->
                                if (hintStatus == null) hintStatus = "watching"
                            kw in setOf("ongoing", "airing") ->
                                hintOngoing = true
                        }
                        remaining = candidateBase
                        changedAny = true
                        continue
                    }
                }
                break
            }
            if (changedAny) working = remaining
            return changedAny
        }

        // Iteratively peel trailing parenthesized/bracketed blocks (seasons, hints, [Anime]/[Manga], years)
        var peeled = true
        var guard = 0
        val preservedDisplaySuffixes = mutableListOf<String>()
        while (peeled && guard++ < 10) {
            peeled = false
            val paren = TRAILING_PAREN_BLOCK.find(working)
            if (paren != null) {
                val rawParen = paren.value.trim()
                val inner = paren.groupValues[1].trim()
                val withoutParen = working.substring(0, paren.range.first).trim()
                if (withoutParen.isNotEmpty()) {
                    // Year tag e.g. (2019): keep in display label, capture hintYear, strip from searchQuery
                    val yr = PAREN_YEAR_TAG.matchEntire(inner)?.groupValues?.getOrNull(1)
                    if (yr != null) {
                        if (hintYear == null) hintYear = yr
                        preservedDisplaySuffixes.add(0, rawParen)
                        working = withoutParen
                        peeled = true
                        continue
                    }
                    // Format tag e.g. [Anime] / [Manga] / (TV)
                    if (PAREN_FORMAT_TAG.matches(inner)) {
                        val fmt = parseFormatTag(inner)
                        if (fmt != null && hintFormatTag == null) hintFormatTag = fmt
                        preservedDisplaySuffixes.add(0, rawParen)
                        working = withoutParen
                        peeled = true
                        continue
                    }
                    // Compact numeric range/list inside parens e.g. "(1_2)", "(1, 2)", "(1-3)"
                    if (PAREN_COMPACT_NUM_RANGE.matches(inner) || PAREN_COMPACT_NUM_LIST.matches(inner)) {
                        val nums = parseSeasonListNumbers(inner)
                        if (nums.isNotEmpty() && nums.all { it in 1..25 }) {
                            recordSeasons(nums)
                            working = withoutParen
                            peeled = true
                            continue
                        }
                    }
                    // Mixed comma/slash hint blocks inside parens e.g. "(Season 1, 2)", "(S1 & S2, done)"
                    val subSegments = inner.split(Regex("""[;/]+""")).map { it.trim() }.filter { it.isNotEmpty() }
                    var innerMatchedAll = subSegments.isNotEmpty()
                    val tempSeasons = mutableListOf<Int>()
                    var matchedHintHere = false
                    for (seg in subSegments) {
                        val saved = working
                        working = "__SENTINEL__ $seg"
                        val prevS = requestedSeasons.toList()
                        val didParse = applyHintToken(working)
                        if (didParse && working.trim() == "__SENTINEL__") {
                            matchedHintHere = true
                        } else if (PAREN_FORMAT_TAG.matches(seg)) {
                            parseFormatTag(seg)?.let { if (hintFormatTag == null) hintFormatTag = it }
                            matchedHintHere = true
                        } else if (PAREN_YEAR_TAG.matches(seg)) {
                            if (hintYear == null) hintYear = seg
                            matchedHintHere = true
                        } else {
                            // Restore seasons if partial parse failed
                            requestedSeasons.clear()
                            requestedSeasons.addAll(prevS)
                            innerMatchedAll = false
                        }
                        working = saved
                        tempSeasons.addAll(requestedSeasons)
                    }
                    if (innerMatchedAll && matchedHintHere) {
                        recordSeasons(tempSeasons)
                        working = withoutParen
                        peeled = true
                        continue
                    }
                }
            }
            if (applyHintToken(working)) {
                peeled = true
            }
        }

        val strippedTail = working
            .replace(TRAILING_SEPARATOR, "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val cleanBase = if (strippedTail.endsWith(".") &&
            !strippedTail.endsWith("...") &&
            !TRAILING_PROTECTED_ABBREV.containsMatchIn(strippedTail)
        ) {
            strippedTail.trimEnd('.', ' ')
        } else {
            strippedTail
        }.replace(TRAILING_SEPARATOR, "").trim()
        if (cleanBase.isEmpty()) return null

        val cleanTitle = buildString {
            append(cleanBase)
            if (preservedDisplaySuffixes.isNotEmpty()) {
                append(" ")
                append(preservedDisplaySuffixes.joinToString(" "))
            }
        }.trim()

        val searchQuery = cleanBase
            .replace(SEARCH_STRIP_PAREN_TAG, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { cleanBase }

        if (hintYear == null) {
            hintYear = EXTRACT_YEAR_PAREN.find(cleanTitle)?.groupValues?.getOrNull(1)
        }

        val normalizedKey = normalizeForSearch(searchQuery).ifBlank {
            NovaTextUtils.normalizeTitle(cleanTitle).ifBlank { cleanTitle.lowercase(Locale.ROOT) }
        }

        return ParsedBulkEntry(
            id = id,
            rawLine = rawLine,
            cleanTitle = cleanTitle,
            normalizedKey = normalizedKey,
            hintSeasonStart = hintSeasonStart,
            hintSeasonEnd = hintSeasonEnd,
            hintEpisode = hintEpisode,
            hintChapter = hintChapter,
            hintVolume = hintVolume,
            hintStatus = hintStatus,
            hintOngoing = hintOngoing,
            fromVoiceChip = fromVoiceChip,
            hintYear = hintYear,
            searchQuery = searchQuery,
            requestedSeasons = requestedSeasons.toList().sorted(),
            hintFormatTag = hintFormatTag
        )
    }
}
