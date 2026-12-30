package com.example.domain

import java.util.Locale

/**
 * Pure Kotlin parser for Bulk Import pasted lists and voice chips.
 *
 * Safety guarantees:
 * - Newline priority: multi-line pastes split strictly on newlines so subtitles with commas
 *   (e.g. "Re:Zero, Starting Life in Another World") stay intact. Single-line pastes fall back
 *   to smart comma splitting that ignores commas inside parentheses/brackets.
 * - Trailing-only hint peeling: peels optional hints from the END of each line so titles
 *   containing numbers or words like "Mob Psycho 100", "86", "Episode of Sabo", or "Abandoned"
 *   are never corrupted.
 * - Case-insensitive deduplication keeping the entry with the richer inline hint.
 * - Soft cap prevents accidental mega-pastes from blowing up memory/UI.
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
        val searchQuery: String = cleanTitle
    ) {
        val hintRichness: Int
            get() = listOfNotNull(
                hintSeasonStart,
                hintSeasonEnd,
                hintEpisode,
                hintChapter,
                hintVolume,
                hintStatus
            ).size + if (hintOngoing) 1 else 0

        val hintBadgeLabel: String?
            get() {
                val parts = mutableListOf<String>()
                if (hintSeasonStart != null) {
                    if (hintSeasonEnd != null && hintSeasonEnd > hintSeasonStart) {
                        parts += "S$hintSeasonStart-S$hintSeasonEnd"
                    } else {
                        parts += "S$hintSeasonStart"
                    }
                }
                if (hintEpisode != null) parts += "Ep $hintEpisode"
                if (hintChapter != null) parts += "Ch $hintChapter"
                if (hintVolume != null) parts += "Vol $hintVolume"
                when (hintStatus) {
                    "completed" -> parts += "Done"
                    "watching" -> parts += if (hintChapter != null) "Reading" else "Watching"
                    "watchlist" -> parts += "Plan"
                }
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

    // Trailing parenthesized wrapper, e.g. "(ep 12)", "[done]", "(S1-S2)"
    private val TRAILING_PAREN_HINT = Regex(
        """\s*[\(\[]([^\)\]]{1,48})[\)\]]\s*$"""
    )

    // Trailing word-bounded separator + hint token(s)
    private val TRAILING_SEPARATOR = Regex("""[\s,;:\-|–—/]+$""")

    private val TRAILING_EP = Regex("""(?i)(?:^|[\s,;\-|–—/]+)(?:ep(?:isode)?\.?\s*(\d{1,4}))\s*$""")
    private val TRAILING_CH = Regex("""(?i)(?:^|[\s,;\-|–—/]+)(?:ch(?:apter)?\.?\s*(\d{1,5}))\s*$""")
    private val TRAILING_VOL = Regex("""(?i)(?:^|[\s,;\-|–—/]+)(?:vol(?:ume)?\.?\s*(\d{1,4}))\s*$""")
    private val TRAILING_SEASON_RANGE = Regex(
        """(?i)(?:^|[\s,;\-|–—/]+)(?:s(?:eason)?\.?\s*(\d{1,2})\s*[-–—to]+\s*s?(?:eason)?\.?\s*(\d{1,2}))\s*$"""
    )
    private val TRAILING_SEASON_SINGLE = Regex(
        """(?i)(?:^|[\s,;\-|–—/]+)(?:s(?:eason)?\.?\s*(\d{1,2}))\s*$"""
    )
    private val TRAILING_STATUS = Regex(
        """(?i)(?:^|[\s,;\-|–—/]+)(done|watched|finished|completed|complete|plan(?:\s+to\s+(?:watch|read))?|watchlist|ptw|ptr|watching|reading|ongoing|airing)\s*$"""
    )

    // Used purely inside a trailing parenthesized block to ensure we don't strip e.g. "(2019)" or "(TV)"
    private val PAREN_FULL_HINT = Regex(
        """(?i)^(?:(?:ep(?:isode)?\.?\s*\d{1,4}|ch(?:apter)?\.?\s*\d{1,5}|vol(?:ume)?\.?\s*\d{1,4}|s(?:eason)?\.?\s*\d{1,2}(?:\s*[-–—to]+\s*s?(?:eason)?\.?\s*\d{1,2})?|done|watched|finished|completed|complete|plan(?:\s+to\s+(?:watch|read))?|watchlist|ptw|ptr|watching|reading|ongoing|airing)[\s,;\-|/]*)+$"""
    )

    // Non-hint tags stripped strictly from outbound API search strings (never from display cleanTitle!)
    private val SEARCH_STRIP_PAREN_TAG = Regex(
        """(?i)\s*[\(\[]\s*(?:(19\d{2}|20\d{2})|tv|ova|ona|movie|film|special|dub|sub|jp|kr|cn|en|remake|series)\s*[\)\]]"""
    )
    private val EXTRACT_YEAR_PAREN = Regex("""[\(\[]\s*(19\d{2}|20\d{2})\s*[\)\]]""")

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
                // Multi-line paste: STRICTLY split on newlines to protect titles containing commas!
                lines.forEach { rawSegments += it to false }
            } else if (lines.size == 1) {
                // Single-line paste: smart comma split ignoring commas inside parentheses/brackets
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
                if (entry.hintRichness > existing.hintRichness) {
                    deduped[entry.normalizedKey] = entry.copy(
                        id = existing.id,
                        fromVoiceChip = existing.fromVoiceChip || entry.fromVoiceChip
                    )
                }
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
        var hintEpisode: Int? = null
        var hintChapter: Int? = null
        var hintVolume: Int? = null
        var hintStatus: String? = null
        var hintOngoing = false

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
                val sr = TRAILING_SEASON_RANGE.find(remaining)
                if (sr != null && sr.range.last == remaining.lastIndex) {
                    val a = sr.groupValues[1].toIntOrNull()
                    val b = sr.groupValues[2].toIntOrNull()
                    if (a != null && b != null && a in 1..40 && b in 1..40 && hintSeasonStart == null) {
                        val candidateBase = remaining.substring(0, sr.range.first).trim()
                        if (candidateBase.isNotEmpty()) {
                            hintSeasonStart = minOf(a, b)
                            hintSeasonEnd = maxOf(a, b)
                            remaining = candidateBase
                            changedAny = true
                            continue
                        }
                    }
                }
                val ss = TRAILING_SEASON_SINGLE.find(remaining)
                if (ss != null && ss.range.last == remaining.lastIndex) {
                    val a = ss.groupValues[1].toIntOrNull()
                    if (a != null && a in 1..40 && hintSeasonStart == null) {
                        val candidateBase = remaining.substring(0, ss.range.first).trim()
                        if (candidateBase.isNotEmpty()) {
                            hintSeasonStart = a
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

        // Iteratively peel trailing parenthesized hint blocks & trailing inline hints
        var peeled = true
        var guard = 0
        while (peeled && guard++ < 8) {
            peeled = false
            val paren = TRAILING_PAREN_HINT.find(working)
            if (paren != null) {
                val inner = paren.groupValues[1].trim()
                val withoutParen = working.substring(0, paren.range.first).trim()
                if (withoutParen.isNotEmpty() && PAREN_FULL_HINT.matches(inner)) {
                    // Extract hints strictly from inner block using a sentinel prefix
                    val savedWorking = working
                    working = "__SENTINEL__ $inner"
                    val parsedInner = applyHintToken(working)
                    if (parsedInner) {
                        working = withoutParen
                        peeled = true
                        continue
                    } else {
                        working = savedWorking
                    }
                }
            }
            if (applyHintToken(working)) {
                peeled = true
            }
        }

        val cleanTitle = working
            .replace(TRAILING_SEPARATOR, "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleanTitle.isEmpty()) return null

        val normalizedKey = buildString {
            append(NovaTextUtils.normalizeTitle(cleanTitle).ifBlank { cleanTitle.lowercase(Locale.ROOT) })
        }
        val hintYear = EXTRACT_YEAR_PAREN.find(cleanTitle)?.groupValues?.getOrNull(1)
        val searchQuery = cleanTitle
            .replace(SEARCH_STRIP_PAREN_TAG, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { cleanTitle }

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
            searchQuery = searchQuery
        )
    }
}
