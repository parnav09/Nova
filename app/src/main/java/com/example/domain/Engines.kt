package com.example.domain

import java.text.BreakIterator
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure text, date & time utilities (Blueprint 4.3, 4.9, D-03, D-39, D-42, D-44).
 */
object NovaTextUtils {
    fun normalizeTitle(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    fun toTitleCaseTag(raw: String): String =
        raw.trim()
            .replace(Regex("\\s+"), " ")
            .split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.lowercase(Locale.ROOT).replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString()
                }
            }

    fun sanitizePlainText(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        return raw
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("<[^>]*>"), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]"), "")
            .trim()
    }

    /** Grapheme-cluster-safe truncation so emojis and Japanese characters are never cut in half (D-42). */
    fun graphemeSafeTruncate(text: String, maxClusters: Int): String {
        if (text.isEmpty() || maxClusters <= 0) return ""
        val boundary = BreakIterator.getCharacterInstance(Locale.US)
        boundary.setText(text)
        var count = 0
        var end = boundary.first()
        while (end != BreakIterator.DONE && count < maxClusters) {
            val next = boundary.next()
            if (next == BreakIterator.DONE) break
            end = next
            count++
        }
        return if (end in 1 until text.length) text.substring(0, end).trimEnd() + "…" else text
    }

    /** Generates a 1-2 sentence hook (~160 chars) from provider synopsis (F-5). */
    fun buildHook(fullSynopsis: String): String {
        val clean = sanitizePlainText(fullSynopsis)
        if (clean.isEmpty()) return ""
        val sentences = clean.split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }
        val combined = when {
            sentences.isEmpty() -> clean
            sentences.size == 1 -> sentences[0]
            (sentences[0].length + sentences[1].length) <= 170 -> "${sentences[0]} ${sentences[1]}"
            else -> sentences[0]
        }
        return graphemeSafeTruncate(combined, 160)
    }

    fun stripUtf8Bom(raw: String): String =
        if (raw.startsWith("\uFEFF")) raw.removePrefix("\uFEFF") else raw

    fun utcNowMs(): Long = System.currentTimeMillis()

    fun formatReadableDate(epochMs: Long): String {
        val fmt = SimpleDateFormat("MMM d, yyyy", Locale.US)
        fmt.timeZone = TimeZone.getDefault()
        return fmt.format(Date(epochMs))
    }

    fun formatBackupDate(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(epochMs))
    }

    fun formatRelativeCountdown(
        targetUtcMs: Long,
        nowUtcMs: Long = utcNowMs(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val diffMs = targetUtcMs - nowUtcMs
        val absMs = abs(diffMs)
        val mins = absMs / 60_000L
        val hours = mins / 60L
        val dayDelta = localCalendarDayDelta(nowUtcMs, targetUtcMs, timeZone)
        return when {
            diffMs in -3_600_000L..60_000L -> "Airing now"
            diffMs > 0 && hours < 1 -> "Drops in ${mins.coerceAtLeast(1)} min"
            diffMs > 0 && dayDelta == 0 -> "Drops in ${hours}h ${(mins % 60)}m"
            diffMs > 0 && dayDelta == 1 && hours < 18 -> "Drops tomorrow (${hours}h)"
            diffMs > 0 && dayDelta == 1 -> "Drops tomorrow"
            diffMs > 0 -> "Drops in $dayDelta days"
            hours < 24 && dayDelta == 0 -> "Aired ${hours.coerceAtLeast(1)}h ago"
            dayDelta == -1 -> "Aired yesterday"
            else -> "Aired ${abs(dayDelta).coerceAtLeast(2)} days ago"
        }
    }

    /**
     * Ongoing-episode status helper handling delayed broadcasts and stale offline snapshots honestly.
     */
    fun formatOngoingCountdownStatus(
        targetUtcMs: Long?,
        nowUtcMs: Long = utcNowMs(),
        lastCheckedAtMs: Long? = null,
        isOffline: Boolean = false,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        if (targetUtcMs == null) {
            return if (isOffline && lastCheckedAtMs != null) {
                val ageH = ((nowUtcMs - lastCheckedAtMs).coerceAtLeast(0L) / 3_600_000L)
                "Offline · checked ${ageH.coerceAtLeast(1)}h ago"
            } else {
                "Schedule TBA"
            }
        }
        val diffMs = targetUtcMs - nowUtcMs
        val staleOffline = isOffline && lastCheckedAtMs != null && (nowUtcMs - lastCheckedAtMs) > 12L * 3_600_000L
        if (diffMs < -2L * 3_600_000L) {
            return if (isOffline) "Delayed · check online" else "Delayed · checking"
        }
        val base = formatRelativeCountdown(targetUtcMs, nowUtcMs, timeZone)
        return if (staleOffline) "$base (offline)" else base
    }

    /**
     * Computes DST-safe calendar-day difference (`targetDay - nowDay`) in the supplied time zone.
     */
    fun localCalendarDayDelta(
        nowUtcMs: Long,
        targetUtcMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Int {
        val nowCal = java.util.Calendar.getInstance(timeZone).apply { timeInMillis = nowUtcMs }
        val tgtCal = java.util.Calendar.getInstance(timeZone).apply { timeInMillis = targetUtcMs }
        val nowUtcMidnight = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(nowCal.get(java.util.Calendar.YEAR), nowCal.get(java.util.Calendar.MONTH), nowCal.get(java.util.Calendar.DAY_OF_MONTH))
        }.timeInMillis
        val tgtUtcMidnight = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(tgtCal.get(java.util.Calendar.YEAR), tgtCal.get(java.util.Calendar.MONTH), tgtCal.get(java.util.Calendar.DAY_OF_MONTH))
        }.timeInMillis
        return ((tgtUtcMidnight - nowUtcMidnight) / 86_400_000L).toInt()
    }

    fun formatMinutes(totalMinutes: Int, isEstimated: Boolean = false): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val raw = when {
            safe == 0 -> "0 min"
            safe < 60 -> "$safe min"
            safe < 1_440 -> {
                val hours = safe / 60
                val mins = safe % 60
                if (mins == 0) "${hours}h" else "${hours}h ${mins}m"
            }
            safe < 525_600 -> {
                val totalHours = safe / 60
                val days = totalHours / 24
                val hours = totalHours % 24
                if (hours == 0) "${days}d" else "${days}d ${hours}h"
            }
            else -> {
                val totalDays = safe / 1_440
                val years = totalDays / 365
                val days = totalDays % 365
                if (days == 0) "${years}y" else "${years}y ${days}d"
            }
        }
        return if (isEstimated && safe > 0) "about $raw" else raw
    }

    /** Exact hours & minutes breakdown for tap-to-inspect tooltips and detail screens (e.g., "89h 39m"). */
    fun formatExactHours(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val hours = safe / 60
        val mins = safe % 60
        return when {
            safe == 0 -> "0 min"
            hours == 0 -> "$mins min"
            mins == 0 -> "${hours}h"
            else -> "${hours}h ${mins}m"
        }
    }

    /** Ultra-compact auto-scaled duration for tight pill badges (e.g., "14h 20m", "3d 17h", "1y 24d"). */
    fun formatMinutesCompact(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
        return when {
            safe == 0 -> "0m"
            safe < 60 -> "${safe}m"
            safe < 1_440 -> {
                val hours = safe / 60
                val mins = safe % 60
                if (mins == 0) "${hours}h" else "${hours}h ${mins}m"
            }
            safe < 525_600 -> {
                val totalHours = safe / 60
                val days = totalHours / 24
                val hours = totalHours % 24
                if (hours == 0) "${days}d" else "${days}d ${hours}h"
            }
            else -> {
                val totalDays = safe / 1_440
                val years = totalDays / 365
                val days = totalDays % 365
                if (days == 0) "${years}y" else "${years}y ${days}d"
            }
        }
    }

    fun localDayKey(utcMs: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        val cal = Calendar.getInstance(timeZone)
        cal.timeInMillis = utcMs
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
    }

    fun msUntilNextLocalMidnight(nowUtcMs: Long, timeZone: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(timeZone)
        cal.timeInMillis = nowUtcMs
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.DAY_OF_MONTH, 1)
        return (cal.timeInMillis - nowUtcMs).coerceAtLeast(1_000L)
    }

    fun isSameLocalDay(
        aUtcMs: Long,
        bUtcMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        return localDayKey(aUtcMs, timeZone) == localDayKey(bUtcMs, timeZone)
    }
}

/** Pure value object representing a progress ledger row for daily watch-time calculation. */
data class WatchTimeLogEntry(
    val mediaType: String,
    val delta: Int,
    val runtimeMin: Int,
    val kind: String,
    val atUtc: Long
)

/**
 * Pure daily watch-time engine computing "Today's Minutes" strictly by local YYYY-MM-DD bucket.
 * Includes every active delta (single +1, rapid binge, bulk jumps, movie watches/completions,
 * marking remaining episodes Completed, and negative decrement/undo corrections) while excluding
 * manga reading logs and pre-existing non-movie initial backlog imports.
 */
object TodayWatchTimeEngine {
    const val INITIAL_IMPORT_KIND = "initial_import"

    const val DEFAULT_ANIME_RUNTIME_MIN = 24
    const val DEFAULT_SERIES_RUNTIME_MIN = 45
    const val DEFAULT_MOVIE_RUNTIME_MIN = 105
    const val DEFAULT_MANGA_RUNTIME_MIN = 10

    fun safeRuntimeMinutes(mediaType: String, runtimeMin: Int): Int {
        if (runtimeMin > 0) return runtimeMin
        return when (mediaType.lowercase(Locale.ROOT)) {
            "movie" -> DEFAULT_MOVIE_RUNTIME_MIN
            "series" -> DEFAULT_SERIES_RUNTIME_MIN
            "manga" -> DEFAULT_MANGA_RUNTIME_MIN
            else -> DEFAULT_ANIME_RUNTIME_MIN
        }
    }

    fun computeTodayWatchMinutes(
        logs: List<WatchTimeLogEntry>,
        todayDayKey: String,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Int {
        var total = 0
        for (log in logs) {
            if (log.mediaType.equals("manga", ignoreCase = true)) continue
            if (log.kind == INITIAL_IMPORT_KIND) continue
            if (NovaTextUtils.localDayKey(log.atUtc, timeZone) != todayDayKey) continue
            val effectiveRuntime = safeRuntimeMinutes(log.mediaType, log.runtimeMin)
            total += log.delta * effectiveRuntime
        }
        return total.coerceAtLeast(0)
    }

    fun computeDeltaMinutes(
        mediaType: String,
        previousProgress: Int,
        newProgress: Int,
        runtimeMin: Int
    ): Int {
        val delta = newProgress - previousProgress
        if (delta == 0) return 0
        return if (mediaType.equals("movie", ignoreCase = true)) {
            delta
        } else {
            delta * safeRuntimeMinutes(mediaType, runtimeMin)
        }
    }
}

/**
 * Pure Fuzzy Search Engine (Blueprint 3.3, 3.4):
 * - Built-in anime/media acronym & alias dictionary ("jjk" -> "Jujutsu Kaisen", "aot" -> "Attack on Titan", etc.)
 * - Generated initials/acronyms from multi-word titles (e.g. "Jujutsu Kaisen" -> "jk" / "jjk")
 * - Space-, hyphen-, colon-, punctuation-, accent-, and case-insensitive matching
 * - Typo tolerance (Levenshtein + transposition + token/prefix/sliding-window overlap)
 */
object FuzzySearchEngine {
    /** Built-in shortcuts mapped to canonical display titles (keys must be compact lowercase). */
    private val ALIAS_DICTIONARY: Map<String, List<String>> = mapOf(
        "jjk" to listOf("Jujutsu Kaisen"),
        "jk" to listOf("Jujutsu Kaisen"),
        "jjk0" to listOf("Jujutsu Kaisen 0"),
        "aot" to listOf("Attack on Titan"),
        "snk" to listOf("Attack on Titan", "Shingeki no Kyojin"),
        "op" to listOf("One Piece"),
        "ds" to listOf("Demon Slayer"),
        "kny" to listOf("Demon Slayer", "Kimetsu no Yaiba"),
        "mha" to listOf("My Hero Academia"),
        "bnha" to listOf("My Hero Academia", "Boku no Hero Academia"),
        "hxh" to listOf("Hunter x Hunter"),
        "fmab" to listOf("Fullmetal Alchemist: Brotherhood"),
        "fma" to listOf("Fullmetal Alchemist"),
        "opm" to listOf("One Punch Man"),
        "csm" to listOf("Chainsaw Man"),
        "sao" to listOf("Sword Art Online"),
        "jjba" to listOf("JoJo's Bizarre Adventure"),
        "jojo" to listOf("JoJo's Bizarre Adventure"),
        "sl" to listOf("Solo Leveling"),
        "orv" to listOf("Omniscient Reader's Viewpoint"),
        "tensura" to listOf("That Time I Got Reincarnated as a Slime"),
        "tansura" to listOf("That Time I Got Reincarnated as a Slime"),
        "slime" to listOf("That Time I Got Reincarnated as a Slime"),
        "jujtsu" to listOf("Jujutsu Kaisen"),
        "jujutso" to listOf("Jujutsu Kaisen"),
        "jujutsukaisen" to listOf("Jujutsu Kaisen"),
        "tg" to listOf("Tokyo Ghoul"),
        "bc" to listOf("Black Clover"),
        "drstone" to listOf("Dr. Stone"),
        "dbz" to listOf("Dragon Ball Z"),
        "dbs" to listOf("Dragon Ball Super"),
        "db" to listOf("Dragon Ball"),
        "mp100" to listOf("Mob Psycho 100"),
        "mob" to listOf("Mob Psycho 100"),
        "sxf" to listOf("Spy x Family"),
        "bl" to listOf("Blue Lock"),
        "rezero" to listOf("Re:ZERO -Starting Life in Another World-"),
        "sg" to listOf("Steins;Gate"),
        "steinsgate" to listOf("Steins;Gate"),
        "vs" to listOf("Vinland Saga"),
        "mt" to listOf("Mushoku Tensei"),
        "cg" to listOf("Code Geass"),
        "eva" to listOf("Neon Genesis Evangelion"),
        "nge" to listOf("Neon Genesis Evangelion"),
        "dn" to listOf("Death Note"),
        "tbate" to listOf("The Beginning After the End"),
        "lotm" to listOf("Lord of the Mysteries"),
        "tpn" to listOf("The Promised Neverland"),
        "ngnl" to listOf("No Game No Life"),
        "bsd" to listOf("Bungo Stray Dogs"),
        "tybw" to listOf("Bleach: Thousand-Year Blood War"),
        "sd" to listOf("Sakamoto Days"),
        "tr" to listOf("Tokyo Revengers"),
        "jj" to listOf("Jujutsu Kaisen"),
        "ttigraas" to listOf("That Time I Got Reincarnated as a Slime"),
        "kaguya" to listOf("Kaguya-sama: Love is War"),
        "danmachi" to listOf("Is It Wrong to Try to Pick Up Girls in a Dungeon?"),
        "oregairu" to listOf("My Teen Romantic Comedy SNAFU"),
        "konosuba" to listOf("KonoSuba"),
        "frieren" to listOf("Frieren: Beyond Journey's End"),
        "dandadan" to listOf("DAN DA DAN"),
        "ddd" to listOf("DAN DA DAN"),
        "gto" to listOf("Great Teacher Onizuka"),
        "yyh" to listOf("Yu Yu Hakusho"),
        "sbr" to listOf("Steel Ball Run", "JoJo's Bizarre Adventure"),
        "khr" to listOf("Reborn!"),
        "baki" to listOf("Baki"),
        "oshinoko" to listOf("Oshi no Ko"),
        "onk" to listOf("Oshi no Ko"),
        "ss" to listOf("Shangri-La Frontier"),
        "slf" to listOf("Shangri-La Frontier"),
        "tqq" to listOf("The Quintessential Quintuplets"),
        "aobuta" to listOf("Rascal Does Not Dream of Bunny Girl Senpai"),
        "bgs" to listOf("Rascal Does Not Dream of Bunny Girl Senpai"),
        "wistoria" to listOf("Wistoria: Wand and Sword"),
        "k8" to listOf("Kaiju No. 8"),
        "kn8" to listOf("Kaiju No. 8")
    )

    private val STOP_WORDS = setOf("the", "of", "on", "to", "a", "an", "in", "at", "for", "and", "no", "na", "ni")

    /** Normalizes multiplication/cross symbols (`×`, `✕`, `✖`, `*`), diacritics, punctuation, and whitespace. */
    private fun normalizeCrossSymbols(raw: String): String =
        raw.replace('×', 'x')
            .replace('✕', 'x')
            .replace('✖', 'x')
            .replace('*', 'x')

    /** Strips accents, spaces, hyphens, colons, apostrophes, and punctuation for exact compound matching. */
    fun compactKey(raw: String): String {
        val sym = normalizeCrossSymbols(raw.lowercase(Locale.ROOT))
        val decomposed = Normalizer.normalize(sym, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        return decomposed.replace(Regex("[\\s\\-_:'\".,!?/&()\\[\\]{};·•]+"), "")
    }

    /** Canonical alias titles for API 33+ SpeechRecognizer biasing and multi-hypothesis transcript scoring. */
    fun allKnownDictionaryTitles(): List<String> =
        ALIAS_DICTIONARY.values.flatten().distinct()

    /**
     * Picks the best spoken transcript out of SpeechRecognizer's `RESULTS_RECOGNITION` alternatives
     * by checking alias dictionary hits, Vault titles, and popular media titles.
     */
    fun pickBestTranscript(alternatives: List<String>, knownTitles: List<String> = emptyList()): String {
        val cleaned = alternatives.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return ""
        if (cleaned.size == 1) return cleaned.first()
        val corpus = (knownTitles + allKnownDictionaryTitles())
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinctBy { compactKey(it) }
        var bestText = cleaned.first()
        var bestScore = -1
        cleaned.forEachIndexed { idx, cand ->
            val aliasHit = if (resolveAliases(cand).isNotEmpty()) 100 else 0
            val corpusBest = if (aliasHit == 100) 100 else corpus.maxOfOrNull { score(cand, it) } ?: 0
            // Gentle tie-breaker favoring SpeechRecognizer's own higher-ranked hypothesis
            val weighted = corpusBest - (idx * 2)
            if (weighted > bestScore && (corpusBest >= 76 || idx == 0)) {
                bestScore = weighted
                bestText = cand
            }
        }
        return bestText
    }

    /** Resolves known acronym/alias shortcuts to canonical titles (empty if none). */
    fun resolveAliases(query: String): List<String> {
        val key = compactKey(query)
        if (key.isEmpty()) return emptyList()
        ALIAS_DICTIONARY[key]?.let { return it }
        // Support trailing season digits on shortcuts like "jjk2" -> "Jujutsu Kaisen 2" or "aot s4"
        val match = Regex("^([a-z]+)(\\d{1,2})$").matchEntire(key)
        if (match != null) {
            val base = match.groupValues[1]
            val num = match.groupValues[2]
            ALIAS_DICTIONARY[base]?.let { bases ->
                return bases.map { "$it $num" }
            }
        }
        return emptyList()
    }

    /**
     * Generates acronyms/initials from a multi-word title:
     * - Standard word initials ("Attack on Titan" -> "aot", "One Piece" -> "op")
     * - Without stop words ("Shingeki no Kyojin" -> "snk" & "sk")
     * - Syllable/doubled initials for iconic 2-word titles ("Jujutsu Kaisen" -> "jk" & "jjk")
     */
    fun generateAcronyms(title: String): Set<String> {
        val cleaned = Normalizer.normalize(normalizeCrossSymbols(title.lowercase(Locale.ROOT)), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("['\".,!?():;\\[\\]{}·•]+"), " ")
            .replace(Regex("[\\-_/:]+"), " ")
        val words = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size < 2) return emptySet()

        val result = linkedSetOf<String>()
        // All word initials (skip trailing numeric season markers separately)
        val fullInitials = words.joinToString("") { it.first().toString() }
        if (fullInitials.length in 2..10) result.add(fullInitials)

        val coreWords = words.filter { it !in STOP_WORDS }
        if (coreWords.size >= 2) {
            val coreInitials = coreWords.joinToString("") { it.first().toString() }
            if (coreInitials.length in 2..10) result.add(coreInitials)
        }

        // Preserve leading words before colon/subtitle (e.g. "Fullmetal Alchemist: Brotherhood" -> "fa", "fab")
        val beforeColon = title.substringBefore(':').trim()
        if (beforeColon != title && beforeColon.isNotBlank()) {
            val subWords = normalizeCrossSymbols(beforeColon.lowercase(Locale.ROOT))
                .replace(Regex("[^a-z0-9\\s]+"), " ")
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }
            if (subWords.size >= 2) {
                val subInit = subWords.joinToString("") { it.first().toString() }
                if (subInit.length in 2..8) result.add(subInit)
            }
        }

        // Handle repeated-consonant anime titles like "Jujutsu Kaisen" -> "jjk"
        val firstWord = words[0]
        if (words.size == 2 && firstWord.length >= 4 && firstWord[0] == firstWord[2]) {
            result.add("${firstWord[0]}${firstWord[2]}${words[1][0]}")
        }
        return result
    }

    /**
     * Generates expanded search strings for API calls and local matching:
     * - Known alias/acronym expansions are placed FIRST so API queries for "JJK" hit "Jujutsu Kaisen".
     * - CamelCase/punctuation splits and compound suffixes follow as secondary variants.
     */
    fun expandSearchQueries(query: String): List<String> {
        val trimmed = normalizeCrossSymbols(query.trim())
        if (trimmed.isEmpty()) return emptyList()
        val variants = linkedSetOf<String>()

        // 1. Dictionary aliases come FIRST so TMDB/AniList receive the canonical title immediately
        resolveAliases(trimmed).forEach { variants.add(it) }

        // 2. Always keep the user's original query
        variants.add(trimmed)

        // 3. CamelCase / PascalCase split: "BlueLock" -> "Blue Lock", "AttackOnTitan" -> "Attack On Titan"
        val camelSplit = trimmed
            .replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
            .replace(Regex("([A-Z]+)([A-Z][a-z])"), "$1 $2")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (camelSplit.isNotEmpty()) variants.add(camelSplit)

        // 4. Replace hyphens/underscores/colons with spaces
        val punctSplit = trimmed.replace(Regex("[\\-_.:]+"), " ").replace(Regex("\\s+"), " ").trim()
        if (punctSplit.isNotEmpty()) variants.add(punctSplit)

        // 5. Lowercase compound fallback for popular glued anime words
        if (!trimmed.contains(' ') && trimmed.length >= 6) {
            val lower = trimmed.lowercase(Locale.ROOT)
            val knownSuffixes = listOf(
                "kaisen", "piece", "lock", "slayer", "titan", "ball", "note", "punch",
                "ghoul", "hero", "clover", "saga", "gate", "zero", "shippuden", "art",
                "online", "family", "bizarre", "adventure", "academia", "exorcist",
                "alchemist", "hunter", "bleach", "chainsaw", "man", "leveling", "frieren",
                "dandadan", "mob", "psycho", "vinland", "berserk", "kingdom", "haikyuu",
                "gintama", "monster", "naruto", "boruto", "stone", "punchman", "revengers",
                "neverland", "geass", "evangelion"
            )
            for (suffix in knownSuffixes) {
                if (lower.endsWith(suffix) && lower.length > suffix.length + 1) {
                    val prefix = lower.removeSuffix(suffix).trim()
                    if (prefix.length >= 2) {
                        variants.add("$prefix $suffix")
                        break
                    }
                }
            }
        }
        return variants.toList()
    }

    /**
     * Hybrid fuzzy match scorer (0..100) combining exact/alias/acronym rules with:
     * - Damerau-Levenshtein (optimal string alignment — transpositions cost 1)
     * - Jaro-Winkler prefix-weighted similarity
     * - Symmetric Token-Set / Jaccard overlap (order-invariant)
     * - Conservative anime/romanized phonetic key (capped at 72 so homophones never hijack lookalikes)
     */
    fun score(query: String, title: String, altTitles: List<String> = emptyList()): Int {
        val normQueryInput = normalizeCrossSymbols(query)
        val q = NovaTextUtils.normalizeTitle(normQueryInput)
        val qCompact = compactKey(normQueryInput)
        if (q.isEmpty() || qCompact.isEmpty()) return 100
        val qTokens = q.split(Regex("[\\s\\-_:'\".,!?/&()]+")).filter { it.length >= 2 }.toSet()
        val qPhonetic = phoneticKey(qCompact)
        val aliasKeys = resolveAliases(normQueryInput).map(::compactKey).filter { it.isNotEmpty() }.toSet()

        val candidates = (listOf(title) + altTitles).filter { it.isNotBlank() }
        var best = 0
        for (rawCandidate in candidates) {
            val normCandInput = normalizeCrossSymbols(rawCandidate)
            val candidate = NovaTextUtils.normalizeTitle(normCandInput)
            val cCompact = compactKey(normCandInput)
            if (candidate.isEmpty() || cCompact.isEmpty()) continue

            val acronyms = generateAcronyms(normCandInput)
            val candidateScore = when {
                cCompact == qCompact || candidate == q -> 100
                aliasKeys.any { cCompact == it } -> 99
                qCompact in acronyms -> 96
                aliasKeys.any { cCompact.startsWith(it) || (it.length >= 5 && cCompact.contains(it)) } -> 93
                cCompact.startsWith(qCompact) -> 94
                candidate.startsWith(q) -> 92
                cCompact.contains(qCompact) -> 86
                candidate.contains(q) -> 82
                else -> {
                    val cWords = candidate.split(Regex("[\\s\\-_:'\".,!?/&()]+")).filter { it.isNotBlank() }
                    val cTokens = cWords.filter { it.length >= 2 }.toSet()

                    // 1. Symmetric Token-Set / Jaccard overlap
                    val tokenOverlapScore = if (qTokens.isNotEmpty() && cTokens.isNotEmpty()) {
                        val fuzzyMatched = qTokens.count { qt ->
                            cTokens.any { ct -> ct == qt || ct.startsWith(qt) || damerauLevenshtein(qt, ct) <= 1 }
                        }
                        val coverage = fuzzyMatched.toFloat() / qTokens.size.toFloat()
                        val jaccard = fuzzyMatched.toFloat() / qTokens.union(cTokens).size.toFloat()
                        when {
                            qTokens.size >= 2 && fuzzyMatched == qTokens.size -> (80 + (jaccard * 10f).roundToInt()).coerceAtMost(90)
                            qTokens.size >= 2 -> ((coverage * 0.55f + jaccard * 0.45f) * 78f).roundToInt()
                            else -> 0
                        }
                    } else 0

                    // 2. Damerau-Levenshtein compact similarity
                    val compactDist = damerauLevenshtein(qCompact, cCompact)
                    val compactMax = max(qCompact.length, cCompact.length).coerceAtLeast(1)
                    val compactSim = ((1f - compactDist.toFloat() / compactMax) * 82f).roundToInt()

                    // 3. Jaro-Winkler similarity (conservative ceiling 86)
                    val jwScore = if (qCompact.length >= 3 && cCompact.length >= 3) {
                        val jw = jaroWinkler(qCompact, cCompact)
                        if (jw >= 0.80f) (jw * 86f).roundToInt() else (jw * 62f).roundToInt()
                    } else 0

                    // 4. Prefix fuzzy match
                    val prefixSlice = cCompact.take((qCompact.length + 2).coerceAtMost(cCompact.length))
                    val prefixDist = damerauLevenshtein(qCompact, prefixSlice)
                    val prefixMax = max(qCompact.length, prefixSlice.length).coerceAtLeast(1)
                    val prefixSim = ((1f - prefixDist.toFloat() / prefixMax) * 78f).roundToInt()

                    // 5. Best individual word match
                    val wordBest = cWords.maxOfOrNull { word ->
                        val wKey = compactKey(word)
                        val wd = damerauLevenshtein(qCompact, wKey)
                        val wMax = max(qCompact.length, wKey.length).coerceAtLeast(1)
                        ((1f - wd.toFloat() / wMax) * 75f).roundToInt()
                    } ?: 0

                    // 6. Sliding window compact match for compound typos ("jujitsukaisen")
                    val windowBest = if (qCompact.length >= 4 && cCompact.length > qCompact.length) {
                        val winLen = qCompact.length
                        var localMax = 0
                        val maxStart = (cCompact.length - winLen).coerceAtMost(24)
                        for (start in 0..maxStart) {
                            val sub = cCompact.substring(start, start + winLen)
                            val d = damerauLevenshtein(qCompact, sub)
                            val sim = ((1f - d.toFloat() / winLen) * 78f).roundToInt()
                            if (sim > localMax) localMax = sim
                        }
                        localMax
                    } else 0

                    // 7. Conservative Phonetic key similarity (capped at 72 — never auto-matches unrelated homophones)
                    val phoneticScore = if (qPhonetic.length >= 4) {
                        val cPhonetic = phoneticKey(cCompact)
                        if (cPhonetic.length >= 4) {
                            when {
                                qPhonetic == cPhonetic -> 72
                                cPhonetic.startsWith(qPhonetic) -> 66
                                else -> {
                                    val pDist = damerauLevenshtein(qPhonetic, cPhonetic)
                                    val pMax = max(qPhonetic.length, cPhonetic.length).coerceAtLeast(1)
                                    val pSim = 1f - pDist.toFloat() / pMax
                                    if (pSim >= 0.78f) (pSim * 68f).roundToInt() else 0
                                }
                            }
                        } else 0
                    } else 0

                    val transpositionsMatch = if (isOneTranspositionAway(qCompact, cCompact) ||
                        cWords.any { isOneTranspositionAway(qCompact, compactKey(it)) }
                    ) 76 else 0

                    maxOf(
                        tokenOverlapScore,
                        compactSim,
                        jwScore,
                        prefixSim,
                        wordBest,
                        windowBest,
                        phoneticScore,
                        transpositionsMatch
                    )
                }
            }
            if (candidateScore > best) best = candidateScore
        }
        return best
    }

    fun matches(query: String, title: String, altTitles: List<String> = emptyList()): Boolean {
        if (query.isBlank()) return true
        return score(query, title, altTitles) >= 46
    }

    /**
     * Conservative Soundex / Double-Metaphone-inspired phonetic skeleton tuned for Romanized
     * Japanese/Korean/English media titles (e.g. "frieren" ~ "freeren", "jujutsu" ~ "jujutso").
     */
    internal fun phoneticKey(compact: String): String {
        if (compact.isEmpty()) return ""
        val s = compact.lowercase(Locale.ROOT)
            .replace("ph", "f")
            .replace("sh", "x")
            .replace("ch", "x")
            .replace("ck", "k")
            .replace("qu", "k")
            .replace("ts", "s")
            .replace("dz", "s")
            .replace("oo", "u")
            .replace("ee", "i")
            .replace("ou", "u")
            .replace("ei", "i")
        val out = StringBuilder()
        var prev = '\u0000'
        for (i in s.indices) {
            val raw = s[i]
            val mapped = when (raw) {
                'a', 'e', 'i', 'o', 'u', 'y', 'h', 'w' -> if (i == 0) 'a' else '\u0000'
                'c', 'q', 'k' -> 'k'
                'g', 'j' -> 'j'
                's', 'z' -> 's'
                'v', 'f' -> 'f'
                'b', 'p' -> 'b'
                'd', 't' -> 'd'
                else -> raw
            }
            if (mapped != '\u0000' && mapped != prev) {
                out.append(mapped)
                prev = mapped
            }
        }
        return out.toString()
    }

    /** Jaro-Winkler similarity in `[0f, 1f]`. */
    internal fun jaroWinkler(s1: String, s2: String): Float {
        if (s1 == s2) return 1f
        val len1 = s1.length
        val len2 = s2.length
        if (len1 == 0 || len2 == 0) return 0f
        val matchDist = (max(len1, len2) / 2) - 1
        val s1Matches = BooleanArray(len1)
        val s2Matches = BooleanArray(len2)
        var matches = 0
        for (i in 0 until len1) {
            val start = max(0, i - matchDist)
            val end = min(i + matchDist + 1, len2)
            for (j in start until end) {
                if (s2Matches[j]) continue
                if (s1[i] != s2[j]) continue
                s1Matches[i] = true
                s2Matches[j] = true
                matches++
                break
            }
        }
        if (matches == 0) return 0f
        var t = 0
        var k = 0
        for (i in 0 until len1) {
            if (!s1Matches[i]) continue
            while (!s2Matches[k]) k++
            if (s1[i] != s2[k]) t++
            k++
        }
        val m = matches.toFloat()
        val jaro = (m / len1 + m / len2 + (m - t / 2f) / m) / 3f
        var prefix = 0
        val maxPrefix = min(4, min(len1, len2))
        while (prefix < maxPrefix && s1[prefix] == s2[prefix]) prefix++
        return (jaro + prefix * 0.1f * (1f - jaro)).coerceIn(0f, 1f)
    }

    /** Optimal String Alignment Damerau-Levenshtein distance (adjacent transposition = cost 1). */
    internal fun damerauLevenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val rows = a.length + 1
        val cols = b.length + 1
        val d = Array(rows) { IntArray(cols) }
        for (i in 0 until rows) d[i][0] = i
        for (j in 0 until cols) d[0][j] = j
        for (i in 1 until rows) {
            for (j in 1 until cols) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = min(min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = min(best, d[i - 2][j - 2] + 1)
                }
                d[i][j] = best
            }
        }
        return d[a.length][b.length]
    }

    private fun isOneTranspositionAway(a: String, b: String): Boolean {
        if (a.length != b.length || a.length < 3) return false
        val diffs = a.indices.filter { a[it] != b[it] }
        return diffs.size == 2 &&
            diffs[1] == diffs[0] + 1 &&
            a[diffs[0]] == b[diffs[1]] &&
            a[diffs[1]] == b[diffs[0]]
    }
}

/**
 * Pure Multi-Season & Franchise Grouping Engine:
 * Extracts season numbers from anime/series titles and produces canonical franchise keys
 * so multi-season titles (JoJo's, Jujutsu Kaisen, Demon Slayer, Blue Lock, etc.)
 * display accurate season numbers, season counts, and upcoming season indicators.
 */
object FranchiseSeasonEngine {
    // Strictly match explicit SEASON markers only (do NOT treat "Part 2" or "Cour 2" as a separate season!)
    private val seasonRegexes = listOf(
        Regex("(?i)\\bseason\\s*(\\d{1,2})\\b"),
        Regex("(?i)\\b(\\d{1,2})(?:st|nd|rd|th)\\s+season\\b"),
        Regex("(?i)\\bs(\\d{1,2})(?:\\b|\\s)")
    )

    private val partRegexes = listOf(
        Regex("(?i)\\b(?:part|pt\\.?)\\s*[\\-:]?\\s*(\\d{1,2})\\b"),
        Regex("(?i)\\bcour\\s*[\\-:]?\\s*(\\d{1,2})\\b"),
        Regex("(?i)\\b(\\d{1,2})(?:st|nd|rd|th)\\s+(?:part|cour|half)\\b")
    )

    private val wordPartRegexes: List<Pair<Regex, Int>> = listOf(
        Regex("(?i)\\b(?:part|pt\\.?|cour|half)\\s+(?:two|second)\\b|\\bsecond\\s+(?:part|cour|half)\\b|\\b(?:kouhen|kōhen)\\b|後編") to 2,
        Regex("(?i)\\b(?:part|pt\\.?|cour)\\s+(?:three|third)\\b|\\bthird\\s+(?:part|cour)\\b") to 3,
        Regex("(?i)\\b(?:part|pt\\.?|cour)\\s+(?:four|fourth)\\b|\\bfourth\\s+(?:part|cour)\\b") to 4,
        Regex("(?i)\\b(?:part|pt\\.?|cour)\\s+(?:one|first)\\b|\\bfirst\\s+(?:part|cour|half)\\b|\\b(?:zenpen|zēnpen)\\b|前編") to 1
    )

    private val romanPartRegex = Regex("(?i)\\b(?:part|pt\\.?)\\s*[\\-:]?\\s*(II|III|IV|V|VI)\\b")
    private val romanSeasonRegex = Regex("(?i)(?:^|[\\s:\\-])(II|III|IV|V|VI|VII|VIII|IX|X)(?:$|\\s|:|\\-)")

    private val stripSeasonSuffixRegex = Regex(
        "(?i)(?:\\s*[:\\-–]\\s*)?(?:the\\s+)?(?:final\\s+season|season\\s*\\d+|\\d+(?:st|nd|rd|th)\\s+season|part\\s*\\d+|cour\\s*\\d+|s\\d+|\\b(?:ii|iii|iv|v|vi)\\b).*$"
    )

    fun extractSeasonNumber(title: String): Int? {
        for (regex in seasonRegexes) {
            val match = regex.find(title)
            val num = match?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (num != null && num in 1..30) return num
        }
        // Special anime convention: JoJo's Bizarre Adventure uses "Part N" for main seasons/parts
        if (title.contains("jojo", ignoreCase = true)) {
            extractPartNumber(title)?.let { return it }
        }
        // Avoid interpreting "... Part II" as Season 2
        if (romanPartRegex.containsMatchIn(title)) return null
        val roman = romanSeasonRegex.find(title)?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT)
        return when (roman) {
            "II" -> 2
            "III" -> 3
            "IV" -> 4
            "V" -> 5
            "VI" -> 6
            "VII" -> 7
            "VIII" -> 8
            "IX" -> 9
            "X" -> 10
            else -> null
        }
    }

    /** Extracts split-cour / part number (e.g., "Part 2", "Pt.2", "Cour 2", "2nd Cour", "2nd Half", "Part Two", "Part II"). */
    fun extractPartNumber(title: String): Int? {
        for (regex in partRegexes) {
            val match = regex.find(title)
            val num = match?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (num != null && num in 1..12) return num
        }
        for ((regex, num) in wordPartRegexes) {
            if (regex.containsMatchIn(title)) return num
        }
        val roman = romanPartRegex.find(title)?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT)
        return when (roman) {
            "II" -> 2
            "III" -> 3
            "IV" -> 4
            "V" -> 5
            "VI" -> 6
            else -> null
        }
    }

    /** Checks primary title first, then altTitles/synonyms for explicit season numbers. */
    fun extractSeasonNumberFromAny(title: String, altTitles: List<String> = emptyList()): Int? {
        extractSeasonNumber(title)?.let { return it }
        for (alt in altTitles) {
            extractSeasonNumber(alt)?.let { return it }
        }
        return null
    }

    /** Checks primary title first, then altTitles/synonyms for split-cour/part numbers. */
    fun extractPartNumberFromAny(title: String, altTitles: List<String> = emptyList()): Int? {
        extractPartNumber(title)?.let { return it }
        for (alt in altTitles) {
            extractPartNumber(alt)?.let { return it }
        }
        return null
    }

    fun isUpcomingSeasonTitle(title: String, airingStatus: String): Boolean {
        return airingStatus.equals("upcoming", ignoreCase = true) ||
            title.contains("final season", ignoreCase = true)
    }

    fun franchiseKey(title: String): String {
        val beforeColon = title.substringBefore(":").substringBefore(" – ").substringBefore(" - ")
        val stripped = beforeColon.replace(stripSeasonSuffixRegex, "").trim()
        val base = if (stripped.length >= 3) stripped else title.replace(stripSeasonSuffixRegex, "").trim()
        return FuzzySearchEngine.compactKey(base.ifBlank { title })
    }
}

/**
 * Pure Search Result Ranker enforcing strict media-type priority ordering:
 * - Default / General: (1) Exact/Primary Anime -> (2) Related Manga/Manhwa -> (3) Movies / Series
 * - Context-aware Movies exception: (1) Movies -> (2) Series / Anime -> (3) Manga
 */
object SearchRanker {
    private val movieIntentRegex = Regex("(?i)\\b(movie|film|the movie|gekijouban|ova)\\b")

    fun shouldPrioritizeMovies(query: String, categoryContext: String, hasAnimeMatch: Boolean, hasMovieMatch: Boolean): Boolean {
        if (categoryContext.equals("movies", ignoreCase = true)) return true
        if (movieIntentRegex.containsMatchIn(query)) return true
        return hasMovieMatch && !hasAnimeMatch
    }

    fun bucketFor(mediaType: String, prioritizeMovies: Boolean): Int {
        val type = mediaType.lowercase(Locale.ROOT)
        return if (prioritizeMovies) {
            when (type) {
                "movie" -> 0
                "series", "anime" -> 1
                else -> 2
            }
        } else {
            when (type) {
                "anime" -> 0
                "manga" -> 1
                "movie", "series" -> 2
                else -> 3
            }
        }
    }
}

/**
 * Pure modulo ring-buffer engine for seamless infinite-loop Bento Grid rails:
 * - Double-buffered centered start index (identical forward & backward momentum)
 * - Guaranteed unique composite keys across loop cycles
 * - Wrap boundary detection (last item -> #1 and reverse #1 -> last item)
 * - Warm initial pre-cache window (~14 cards) for instant first paint without decode jank
 */
object TrendingLoopBuffer {
    const val VIRTUAL_COUNT = 10_000
    const val MIN_LOOP_SIZE = 4
    const val DEFAULT_WARM_BUFFER = 14
    const val MAX_TRENDING_POOL = 50

    fun isLoopEnabled(itemCount: Int): Boolean = itemCount >= MIN_LOOP_SIZE

    fun virtualCount(itemCount: Int): Int =
        if (isLoopEnabled(itemCount)) VIRTUAL_COUNT else itemCount.coerceAtLeast(0)

    fun startIndex(itemCount: Int): Int {
        if (!isLoopEnabled(itemCount)) return 0
        val mid = VIRTUAL_COUNT / 2
        return mid - (mid % itemCount)
    }

    fun realIndex(virtualIdx: Int, itemCount: Int): Int {
        if (itemCount <= 0) return 0
        val mod = virtualIdx % itemCount
        return if (mod < 0) mod + itemCount else mod
    }

    fun didWrapBoundary(previousVirtualIdx: Int, currentVirtualIdx: Int, itemCount: Int): Boolean {
        if (!isLoopEnabled(itemCount) || previousVirtualIdx == currentVirtualIdx) return false
        val prevReal = realIndex(previousVirtualIdx, itemCount)
        val currReal = realIndex(currentVirtualIdx, itemCount)
        val forwardWrap = prevReal == itemCount - 1 && currReal == 0
        val backwardWrap = prevReal == 0 && currReal == itemCount - 1
        return forwardWrap || backwardWrap
    }

    /** True only on the last real card when infinite looping is active (places loop seam divider). */
    fun isLoopSeamAfter(realIdx: Int, itemCount: Int): Boolean =
        isLoopEnabled(itemCount) && realIdx == itemCount - 1

    /**
     * Wrap-only haptic gate: fires strictly when crossing the loop seam divider,
     * never on ordinary card snaps, and respects both haptics toggle and Eco-Vault.
     */
    fun shouldTriggerWrapHaptic(
        previousVirtualIdx: Int,
        currentVirtualIdx: Int,
        itemCount: Int,
        hapticsEnabled: Boolean,
        isEcoVault: Boolean
    ): Boolean {
        if (!hapticsEnabled || isEcoVault) return false
        return didWrapBoundary(previousVirtualIdx, currentVirtualIdx, itemCount)
    }

    fun isInWarmBuffer(realIdx: Int, warmCount: Int = DEFAULT_WARM_BUFFER): Boolean =
        realIdx in 0 until warmCount

    fun progressFraction(realIdx: Int, itemCount: Int): Float {
        if (itemCount <= 1) return 1f
        return ((realIdx.coerceIn(0, itemCount - 1) + 1).toFloat() / itemCount.toFloat()).coerceIn(0f, 1f)
    }

    fun compositeKey(sectionId: String, virtualIdx: Int, source: String, providerId: String): String =
        "${sectionId}_loop${virtualIdx}_${source}:$providerId"
}

/**
 * Pure Content Classifier & Runtime Resolver (Blueprint Section 10.5).
 */
data class RuntimeResolution(
    val subtype: String,
    val runtimeMin: Int,
    val runtimeSource: String // "provider", "estimated", "user"
)

object ContentClassifierAndRuntimeResolver {
    private val defaultMinutesBySubtype = mapOf(
        "anime_tv" to 24,
        "anime_short" to 10,
        "anime_ona" to 20,
        "anime_ova_special" to 30,
        "anime_movie" to 100,
        "drama_asian" to 60,
        "drama_western" to 45,
        "sitcom_comedy" to 22,
        "animation_western" to 22,
        "documentary" to 50,
        "reality_talk" to 45,
        "miniseries" to 50,
        "movie" to TodayWatchTimeEngine.DEFAULT_MOVIE_RUNTIME_MIN,
        "manga" to 10
    )

    private val asianCountries = setOf("KR", "CN", "JP", "TW", "TH", "HK")

    /**
     * Authoritative media-type resolver used across API parsers, Repository, ViewModel, and UI.
     * Strictly prioritizes explicit API type/format fields and never defaults unknown/movie entries to "manga".
     */
    fun resolveMediaType(
        source: String? = null,
        rawType: String? = null,
        rawFormat: String? = null,
        durationMin: Int? = null,
        fallbackMediaType: String? = null
    ): String {
        val src = source?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val type = rawType?.takeIf { !it.equals("null", ignoreCase = true) }?.trim()?.uppercase(Locale.ROOT).orEmpty()
        val fmt = rawFormat?.takeIf { !it.equals("null", ignoreCase = true) }?.trim()?.uppercase(Locale.ROOT).orEmpty()
        val fb = fallbackMediaType?.takeIf { !it.equals("null", ignoreCase = true) }?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val hasMovieRuntime = durationMin != null && durationMin > 0

        if (src == "tmdb") {
            return when {
                fmt == "MOVIE" || type == "MOVIE" -> "movie"
                fmt == "TV" || fmt == "SERIES" || type == "TV" || type == "SERIES" -> "series"
                fb == "movie" || fb == "series" -> fb
                else -> "series"
            }
        }

        // 1. Explicit AniList/provider format takes highest precedence when it unambiguously names the medium
        if (fmt == "MOVIE") return "movie"
        if (fmt in setOf("TV", "TV_SHORT", "OVA", "ONA", "SPECIAL", "MUSIC")) return "anime"
        if (fmt in setOf("MANGA", "NOVEL", "ONE_SHOT")) {
            // Defensive guard: a manga/novel entry should never carry a movie runtime in minutes
            return if (hasMovieRuntime) "movie" else "manga"
        }

        // 2. Explicit API type field
        when (type) {
            "MOVIE" -> return "movie"
            "TV", "SERIES" -> return "series"
            "ANIME" -> {
                // Missing format + movie-length runtime => treat strictly as Movie
                return if (durationMin != null && durationMin >= 45) "movie" else "anime"
            }
            "MANGA" -> {
                return if (hasMovieRuntime) "movie" else "manga"
            }
        }

        // 3. Fallback — NEVER default unknown or movie-runtime entries to "manga"
        if (durationMin != null && durationMin >= 45 && (fb.isEmpty() || fb == "movie" || fb == "anime" || fb == "manga")) {
            return "movie"
        }
        return when (fb) {
            "movie", "anime", "series", "manga" -> fb
            else -> "anime"
        }
    }

    const val TMDB_ANIMATION_GENRE_ID = 16

    fun isPureKDrama(
        originCountry: String?,
        genres: List<String> = emptyList(),
        genreIds: Set<Int> = emptySet()
    ): Boolean {
        val countryTokens = originCountry.orEmpty()
            .uppercase(Locale.ROOT)
            .split(',', '/', ';', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if ("KR" !in countryTokens) return false
        if (TMDB_ANIMATION_GENRE_ID in genreIds) return false
        if (genres.any { it.contains("animat", ignoreCase = true) }) return false
        return true
    }

    fun classifyReadingSubtype(originCountry: String?): String {
        val tokens = originCountry.orEmpty()
            .uppercase(Locale.ROOT)
            .split(',', '/', ';', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return when {
            "KR" in tokens -> "manhwa"
            tokens.any { it == "CN" || it == "TW" || it == "HK" } -> "manhua"
            else -> "manga"
        }
    }

    fun formatReadingBadge(originCountry: String?, subtype: String? = null): String = when {
        subtype.equals("manhwa", ignoreCase = true) -> "Manhwa"
        subtype.equals("manhua", ignoreCase = true) -> "Manhua"
        else -> when (classifyReadingSubtype(originCountry)) {
            "manhwa" -> "Manhwa"
            "manhua" -> "Manhua"
            else -> "Manga"
        }
    }

    fun formatMediaTypeBadge(
        mediaType: String,
        providerFormat: String? = null,
        subtype: String? = null,
        source: String? = null,
        originCountry: String? = null,
        genres: List<String> = emptyList()
    ): String {
        val type = mediaType.lowercase(Locale.ROOT)
        val sub = subtype?.lowercase(Locale.ROOT).orEmpty()
        val src = source?.lowercase(Locale.ROOT).orEmpty()
        val country = originCountry?.uppercase(Locale.ROOT).orEmpty()
        val lowerGenres = genres.map { it.lowercase(Locale.ROOT) }
        return when (type) {
            "movie" -> {
                val isAnimeMovie = when {
                    src == "anilist" -> true
                    src == "tmdb" -> country == "JP" && lowerGenres.any { it.contains("animat") }
                    sub == "anime_movie" -> true
                    else -> country == "JP" && lowerGenres.any { it.contains("animat") }
                }
                if (isAnimeMovie) "Anime Movie" else "Movie"
            }
            "manga" -> formatReadingBadge(originCountry, subtype)
            "series" -> if (sub == "kdrama" || isPureKDrama(originCountry, genres)) "K-Drama" else "Series"
            else -> "Anime"
        }
    }

    fun clampMovieWatchedMinutes(minutes: Int, runtimeMin: Int?): Int {
        val safeMin = minutes.coerceAtLeast(0)
        return if (runtimeMin != null && runtimeMin > 0) {
            safeMin.coerceAtMost(runtimeMin)
        } else {
            safeMin
        }
    }

    fun classifySubtype(
        mediaType: String,
        providerFormat: String?,
        originCountry: String?,
        genres: List<String>,
        totalEpisodes: Int?,
        source: String? = null,
        genreIds: Set<Int> = emptySet()
    ): String {
        val type = mediaType.lowercase(Locale.ROOT)
        val fmt = providerFormat?.uppercase(Locale.ROOT).orEmpty()
        val country = originCountry?.uppercase(Locale.ROOT).orEmpty()
        val src = source?.lowercase(Locale.ROOT).orEmpty()
        val lowerGenres = genres.map { it.lowercase(Locale.ROOT) }

        return when (type) {
            "manga" -> classifyReadingSubtype(originCountry)
            "movie" -> if (
                src == "anilist" ||
                (country == "JP" && lowerGenres.any { it.contains("animat") })
            ) "anime_movie" else "movie"
            "anime" -> when (fmt) {
                "MOVIE" -> "anime_movie"
                "ONA" -> "anime_ona"
                "OVA", "SPECIAL" -> "anime_ova_special"
                "TV_SHORT" -> "anime_short"
                else -> "anime_tv"
            }
            else -> when {
                isPureKDrama(originCountry, genres, genreIds) -> "kdrama"
                lowerGenres.any { it.contains("documentary") } -> "documentary"
                lowerGenres.any { it.contains("reality") || it.contains("talk") } -> "reality_talk"
                lowerGenres.any { it.contains("animation") || it.contains("kids") } || TMDB_ANIMATION_GENRE_ID in genreIds ->
                    if (country.contains("KR")) "animation_korean" else "animation_western"
                lowerGenres.any { it.contains("comedy") || it.contains("sitcom") } &&
                    country !in asianCountries -> "sitcom_comedy"
                country in asianCountries -> "drama_asian"
                totalEpisodes != null && totalEpisodes in 2..8 -> "miniseries"
                else -> "drama_western"
            }
        }
    }

    fun resolve(
        mediaType: String,
        providerFormat: String? = null,
        originCountry: String? = null,
        network: String? = null,
        genres: List<String> = emptyList(),
        totalEpisodes: Int? = null,
        providerRuntimeMin: Int? = null,
        userOverrideMin: Int? = null,
        source: String? = null
    ): RuntimeResolution {
        val subtype = classifySubtype(mediaType, providerFormat, originCountry, genres, totalEpisodes, source)
        // Priority 1: User override
        if (userOverrideMin != null && userOverrideMin > 0) {
            return RuntimeResolution(subtype, userOverrideMin.coerceIn(1, 600), "user")
        }
        // Priority 2/3: Provider length
        if (providerRuntimeMin != null && providerRuntimeMin > 0) {
            return RuntimeResolution(subtype, providerRuntimeMin.coerceIn(1, 600), "provider")
        }
        // Priority 4/5: Subtype default + optional network hint (<= 15 min)
        val base = defaultMinutesBySubtype[subtype] ?: 30
        val networkHint = when {
            network.isNullOrBlank() -> 0
            network.contains("tvN", ignoreCase = true) ||
                network.contains("JTBC", ignoreCase = true) ||
                network.contains("Netflix", ignoreCase = true) && subtype == "drama_asian" -> 5
            network.contains("HBO", ignoreCase = true) && subtype == "drama_western" -> 10
            network.contains("Disney", ignoreCase = true) && subtype == "drama_western" -> -5
            else -> 0
        }.coerceIn(-15, 15)
        return RuntimeResolution(subtype, (base + networkHint).coerceAtLeast(5), "estimated")
    }
}

/**
 * Pure Tracking Engine (Blueprint 3.3, 3.5, 10.4, 10.5, D-24..D-26, D-45..D-47).
 */
data class ProgressStepResult(
    val nextProgress: Int,
    val delta: Int,
    val completedNow: Boolean,
    val movedToWatching: Boolean,
    val ledgerKind: String, // "live", "catchup", "correction"
    val rubberBandedAtLimit: Boolean,
    val revertedFromCompleted: Boolean = false,
    val movedToWatchlist: Boolean = false
)

object TrackingEngine {
    const val ONGOING_MAX = 9999
    const val SEASON_MAX = 99
    const val CATCHUP_THRESHOLD = 3
    const val UNKNOWN_ONGOING_CONFIRM_THRESHOLD = MediaTerminology.EXTREME_JUMP_THRESHOLD
    const val TOAST_CAUGHT_UP = "All caught up. Next episode hasn't aired yet."

    fun toastAiredLimit(aired: Int): String = MediaTerminology.toastOverCap("anime", aired)

    fun toastCaughtUpFor(mediaType: String): String = MediaTerminology.toastCaughtUp(mediaType)

    fun toastOverCapFor(mediaType: String, cap: Int, isOngoing: Boolean): String =
        if (isOngoing) MediaTerminology.toastOverCap(mediaType, cap)
        else MediaTerminology.toastFinishedCap(mediaType, cap)

    /**
     * Resolves the authoritative aired-episode ceiling for an ongoing TV/anime title.
     * Falls back to `nextAiringEp - 1` when explicit `airedCount` has not been synced yet.
     */
    fun effectiveAiredCount(
        airedCount: Int?,
        nextAiringEp: Int?,
        isOngoing: Boolean
    ): Int? {
        if (!isOngoing) return null
        airedCount?.takeIf { it > 0 }?.let { return it }
        return nextAiringEp?.takeIf { it > 1 }?.minus(1)
    }

    /** True when a title or season has not started airing/releasing yet. */
    fun isUnreleased(
        airingStatus: String?,
        isOngoing: Boolean = false,
        airedCount: Int? = null,
        total: Int? = null,
        releaseDate: String? = null,
        todayIso: String = MediaTerminology.todayIsoDate()
    ): Boolean {
        if (MediaTerminology.isUnreleased(airingStatus, releaseDate, todayIso)) return true
        return isOngoing && airedCount != null && airedCount == 0 && (total == null || total == 0)
    }

    /**
     * Single unified progress cap across ALL media types:
     *   - Unreleased/Upcoming (ALL media types including movies): strictly 0
     *   - Ongoing video (anime/series/K-Drama): airedCount OR (nextAiringEp - 1) OR total
     *   - Ongoing reading (manga/manhwa/novel): airedCount (released chapters) OR total
     *   - Finished non-movie: finite total if known
     * Returns null when neither an aired/released count nor finite total is known
     * (in which case manual entries > 1500 trigger the confirmation gate).
     */
    fun effectiveProgressCap(
        mediaType: String,
        airedCount: Int?,
        nextAiringEp: Int?,
        total: Int?,
        isOngoing: Boolean,
        airingStatus: String? = null,
        releaseDate: String? = null,
        todayIso: String = MediaTerminology.todayIsoDate()
    ): Int? {
        if (isUnreleased(airingStatus, isOngoing, airedCount, total, releaseDate, todayIso)) return 0
        if (MediaTerminology.isMovie(mediaType)) return null
        if (isOngoing) {
            if (MediaTerminology.isReading(mediaType)) {
                return airedCount?.takeIf { it > 0 } ?: total?.takeIf { it > 0 }
            }
            return effectiveAiredCount(airedCount, nextAiringEp, true) ?: total?.takeIf { it > 0 }
        }
        return total?.takeIf { it > 0 }
    }

    /** True when no authoritative cap exists and a manual entry jumps above 1500. */
    fun requiresExtremeJumpConfirm(
        targetProgress: Int,
        currentProgress: Int,
        knownCap: Int?
    ): Boolean {
        return knownCap == null &&
            targetProgress > UNKNOWN_ONGOING_CONFIRM_THRESHOLD &&
            targetProgress > currentProgress
    }

    /** Clamps persisted progress against known ceilings (unreleased -> 0, movie runtime, ongoing aired/released, or finished total). */
    fun sanitizeSavedProgress(
        mediaType: String,
        progress: Int,
        airedCount: Int?,
        nextAiringEp: Int?,
        total: Int?,
        runtimeMin: Int?,
        isOngoing: Boolean,
        airingStatus: String? = null,
        releaseDate: String? = null
    ): Int {
        if (isUnreleased(airingStatus, isOngoing, airedCount, total, releaseDate = releaseDate)) return 0
        if (MediaTerminology.isMovie(mediaType)) {
            return ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(progress, runtimeMin)
        }
        val cap = effectiveProgressCap(mediaType, airedCount, nextAiringEp, total, isOngoing, airingStatus, releaseDate = releaseDate)
        return if (cap != null) progress.coerceIn(0, cap) else progress.coerceIn(0, ONGOING_MAX)
    }

    /** True when an ongoing show has a known aired count and progress has reached or exceeded it. */
    fun isAtAiredLimit(
        progress: Int,
        airedCount: Int?,
        nextAiringEp: Int?,
        isOngoing: Boolean
    ): Boolean {
        val cap = effectiveAiredCount(airedCount, nextAiringEp, isOngoing) ?: return false
        return progress >= cap
    }

    /** True when ANY non-movie title (video OR reading) has reached its known released/aired/total cap. */
    fun isAtProgressCap(
        mediaType: String,
        progress: Int,
        airedCount: Int?,
        nextAiringEp: Int?,
        total: Int?,
        isOngoing: Boolean,
        airingStatus: String? = null,
        releaseDate: String? = null
    ): Boolean {
        if (isUnreleased(airingStatus, isOngoing, airedCount, total, releaseDate = releaseDate)) return true
        val cap = effectiveProgressCap(mediaType, airedCount, nextAiringEp, total, isOngoing, airingStatus, releaseDate = releaseDate) ?: return false
        return progress >= cap
    }

    fun maxAllowed(
        total: Int?,
        isOngoing: Boolean,
        unlockPlusOne: Boolean = false,
        airedCount: Int? = null
    ): Int {
        if (isOngoing && airedCount != null && airedCount > 0) {
            return airedCount
        }
        return when {
            total != null && total > 0 && isOngoing && unlockPlusOne -> (total + 1).coerceAtMost(ONGOING_MAX)
            total != null && total > 0 -> total
            isOngoing -> ONGOING_MAX
            else -> ONGOING_MAX
        }
    }

    /** True when the entry is Completed or has reached its finite total episode/chapter count. */
    fun isAtCompletionCap(
        status: String,
        progress: Int,
        total: Int?,
        isOngoing: Boolean
    ): Boolean {
        if (status.equals("completed", ignoreCase = true)) return true
        return !isOngoing && total != null && total > 0 && progress >= total
    }

    /**
     * Authoritative guard:
     * - Unreleased/Upcoming titles (ALL media types) only allow "watchlist" (Plan).
     * - Ongoing non-movie titles can never be marked "completed".
     * Returns (effectiveStatus, wasBlocked).
     */
    fun enforceStatusTransition(
        mediaType: String,
        requestedStatus: String,
        isOngoing: Boolean,
        isUnreleased: Boolean = false
    ): Pair<String, Boolean> {
        val normType = mediaType.lowercase(Locale.ROOT)
        val normStatus = requestedStatus.lowercase(Locale.ROOT)
        if (isUnreleased) {
            return "watchlist" to (normStatus != "watchlist")
        }
        return if (normType != "movie" && isOngoing && normStatus == "completed") {
            "watching" to true
        } else {
            requestedStatus to false
        }
    }

    /**
     * Returns auto-filled progress when a finished non-movie title is marked "completed".
     * Always fills to the full known total (or preserves current progress if total is unknown),
     * while honoring any finite cap.
     */
    fun completedProgressFor(
        currentProgress: Int,
        total: Int?,
        effectiveCap: Int? = null
    ): Int {
        val filled = if (total != null && total > 0) maxOf(currentProgress, total) else currentProgress
        return if (effectiveCap != null && effectiveCap > 0) filled.coerceIn(0, effectiveCap) else filled.coerceAtLeast(0)
    }

    fun step(
        currentStatus: String,
        currentProgress: Int,
        targetProgress: Int,
        total: Int?,
        isOngoing: Boolean,
        unlockPlusOne: Boolean = false,
        airedCount: Int? = null
    ): ProgressStepResult {
        val statusLower = currentStatus.lowercase(Locale.ROOT)
        val safeCurrent = currentProgress.coerceAtLeast(0)
        val upper = maxAllowed(total, isOngoing, unlockPlusOne, airedCount)
        val clamped = targetProgress.coerceIn(0, upper)
        val cappedByAired = isOngoing && airedCount != null && airedCount > 0
        val rubberBanded = targetProgress > upper && (!isOngoing || cappedByAired)
        val delta = clamped - safeCurrent
        val ledgerKind = when {
            delta < 0 -> "correction"
            delta > CATCHUP_THRESHOLD -> "catchup"
            else -> "live"
        }

        val hasFiniteTotal = total != null && total > 0
        val completedNow = !isOngoing && hasFiniteTotal && clamped >= total && (safeCurrent < total || statusLower != "completed")
        val isCompletedAndDroppedBelow = statusLower == "completed" && clamped > 0 && (
            (hasFiniteTotal && clamped < total) || (!hasFiniteTotal && delta < 0)
            )
        val movedToWatchlist = clamped == 0 && (statusLower == "watching" || statusLower == "completed")
        val movedToWatching = (statusLower == "watchlist" && clamped > 0 && delta > 0 && !completedNow) ||
            isCompletedAndDroppedBelow

        return ProgressStepResult(
            nextProgress = clamped,
            delta = delta,
            completedNow = completedNow,
            movedToWatching = movedToWatching,
            ledgerKind = ledgerKind,
            rubberBandedAtLimit = rubberBanded,
            revertedFromCompleted = isCompletedAndDroppedBelow,
            movedToWatchlist = movedToWatchlist
        )
    }

    fun remainingCount(progress: Int, total: Int?, airedCount: Int?, isOngoing: Boolean): Int? {
        val referenceTotal = when {
            isOngoing && airedCount != null && airedCount > 0 -> airedCount
            total != null && total > 0 -> total
            else -> null
        } ?: return null
        return (referenceTotal - progress).coerceAtLeast(0)
    }

    fun newAiredEpisodes(progress: Int, airedCount: Int?, isOngoing: Boolean): Int {
        if (!isOngoing || airedCount == null || airedCount <= 0) return 0
        return (airedCount - progress).coerceAtLeast(0)
    }

    fun isCaughtUp(progress: Int, airedCount: Int?, total: Int?, isOngoing: Boolean): Boolean {
        if (!isOngoing) return false
        val ref = airedCount ?: total ?: return false
        return ref > 0 && progress >= ref
    }

    fun formatCardCounter(
        mediaType: String,
        season: Int,
        episode: Int,
        totalEpisodes: Int?,
        chapter: Int,
        volume: Int,
        totalChapters: Int?,
        watchCount: Int,
        status: String,
        watchedMinutes: Int = 0,
        runtimeMin: Int = 0
    ): String = when (mediaType.lowercase(Locale.ROOT)) {
        "manga" -> buildString {
            append("Ch $chapter")
            if (totalChapters != null && totalChapters > 0) append(" / $totalChapters")
            if (volume > 0) append(" · Vol $volume")
        }
        "movie" -> when {
            watchCount >= 2 -> "Watched x$watchCount"
            status.equals("completed", ignoreCase = true) ||
                (runtimeMin > 0 && watchedMinutes >= runtimeMin) -> "Watched"
            watchedMinutes > 0 && runtimeMin > 0 -> "$watchedMinutes / $runtimeMin min"
            watchedMinutes > 0 -> "$watchedMinutes min"
            watchCount == 1 -> "Watched"
            else -> "Not watched"
        }
        "series" -> buildString {
            append("S${season.toString().padStart(2, '0')} · Ep $episode")
            if (totalEpisodes != null && totalEpisodes > 0) append(" / $totalEpisodes")
        }
        else -> buildString {
            append("Ep $episode")
            if (totalEpisodes != null && totalEpisodes > 0) append(" / $totalEpisodes")
        }
    }

    fun formatTimeLeftLine(
        mediaType: String,
        progress: Int,
        total: Int?,
        airedCount: Int?,
        isOngoing: Boolean,
        runtimeMin: Int,
        runtimeSource: String,
        status: String
    ): String {
        val isEst = runtimeSource == "estimated"
        if (mediaType.equals("movie", ignoreCase = true)) {
            return when {
                status.equals("completed", ignoreCase = true) || (runtimeMin > 0 && progress >= runtimeMin) ->
                    "Finished · ${NovaTextUtils.formatMinutes(runtimeMin, isEst)}"
                progress > 0 && runtimeMin > 0 ->
                    "${NovaTextUtils.formatMinutes((runtimeMin - progress).coerceAtLeast(0), isEst)} left · ${NovaTextUtils.formatMinutes(runtimeMin, isEst)}"
                else -> NovaTextUtils.formatMinutes(runtimeMin, isEst)
            }
        }
        if (isOngoing && isCaughtUp(progress, airedCount, total, true)) {
            return "Caught up"
        }
        val newEps = newAiredEpisodes(progress, airedCount, isOngoing)
        if (isOngoing && newEps > 0) {
            val mins = newEps * runtimeMin
            return "$newEps to catch up · ${NovaTextUtils.formatMinutes(mins, isEst)}"
        }
        val left = remainingCount(progress, total, airedCount, isOngoing)
        return when {
            left == null -> if (isOngoing) "Ongoing" else "Total TBA"
            left == 0 -> "Completed"
            else -> {
                val mins = left * runtimeMin
                val unit = if (mediaType.equals("manga", ignoreCase = true)) "ch" else "left"
                "$left $unit · ${NovaTextUtils.formatMinutes(mins, isEst)}"
            }
        }
    }

    /** Estimates finish date using user's last 14 days of activity (needs >= 3 entries). */
    fun estimateFinishLabel(
        remainingUnits: Int?,
        recentEntriesLast14Days: Int,
        totalUnitsLast14Days: Int,
        nowUtcMs: Long = NovaTextUtils.utcNowMs()
    ): String? {
        if (remainingUnits == null || remainingUnits <= 0) return null
        if (recentEntriesLast14Days < 3 || totalUnitsLast14Days <= 0) return null
        val pacePerDay = totalUnitsLast14Days / 14.0
        if (pacePerDay <= 0.05) return null
        val daysNeeded = (remainingUnits / pacePerDay).coerceAtMost(3650.0)
        val finishMs = nowUtcMs + (daysNeeded * 86_400_000.0).toLong()
        return "Finish by ${NovaTextUtils.formatReadableDate(finishMs)} at your recent pace"
    }
}

/**
 * Pure Status Automation Engine (Blueprint 3.3, 3.12, D-13, D-27, D-35).
 */
object StatusAutomationEngine {
    const val INACTIVITY_REMINDER_MS = 7L * 86_400_000L
    const val AUTO_PAUSE_MS = 45L * 86_400_000L
    const val WATCHLIST_AUTO_HOLD_MS = 90L * 86_400_000L
    const val AUTO_DROP_MS = 150L * 86_400_000L
    const val TRASH_EXPIRY_MS = 60L * 86_400_000L

    data class LifecycleDecision(
        val nextStatus: String,
        val holdReason: String
    )

    fun isExemptFromAutoLifecycle(
        mediaType: String,
        isOngoing: Boolean,
        airingStatus: String,
        airedCount: Int? = null,
        total: Int? = null,
        releaseDate: String = ""
    ): Boolean {
        val statusLower = airingStatus.trim().lowercase(Locale.ROOT)
        if (!mediaType.equals("movie", ignoreCase = true) && isOngoing) return true
        if (statusLower in setOf("airing", "releasing", "ongoing", "upcoming", "not_yet_released", "tba")) {
            return true
        }
        return TrackingEngine.isUnreleased(
            airingStatus = airingStatus,
            isOngoing = isOngoing,
            airedCount = airedCount,
            total = total,
            releaseDate = releaseDate
        )
    }

    /**
     * Exact per-entry inactivity lifecycle rules across Anime, Manga, Movies, Series, and K-Dramas:
     * 1. Ongoing / currently airing / unreleased entries are strictly EXEMPT (never auto-paused/dropped).
     * 2. Finished / fixed-total entries (including movies):
     *    - Watchlist -> On Hold after 90 days idle; Dropped after 150 days idle.
     *    - Watching  -> On Hold after 45 days idle; Dropped after 150 days idle.
     *    - On Hold   -> Dropped after 150 days idle (skipping "awaiting_season").
     */
    fun evaluateLifecycleTransition(
        status: String,
        holdReason: String,
        mediaType: String,
        isOngoing: Boolean,
        airingStatus: String,
        lastProgressAtUtc: Long,
        createdAtUtc: Long,
        autoPauseEnabled: Boolean,
        airedCount: Int? = null,
        total: Int? = null,
        releaseDate: String = "",
        nowUtcMs: Long = NovaTextUtils.utcNowMs()
    ): LifecycleDecision? {
        if (!autoPauseEnabled) return null
        val normStatus = status.trim().lowercase(Locale.ROOT)
        if (normStatus == "completed" || normStatus == "dropped") return null
        if (holdReason.equals("awaiting_season", ignoreCase = true)) return null
        if (isExemptFromAutoLifecycle(mediaType, isOngoing, airingStatus, airedCount, total, releaseDate)) {
            return null
        }
        val anchorMs = maxOf(lastProgressAtUtc, createdAtUtc)
        val idleMs = (nowUtcMs - anchorMs).coerceAtLeast(0L)
        return when (normStatus) {
            "watchlist" -> when {
                idleMs >= AUTO_DROP_MS -> LifecycleDecision("dropped", "auto_dropped")
                idleMs >= WATCHLIST_AUTO_HOLD_MS -> LifecycleDecision("onhold", "auto")
                else -> null
            }
            "onhold" -> when {
                idleMs >= AUTO_DROP_MS -> LifecycleDecision("dropped", "auto_dropped")
                else -> null
            }
            "watching" -> when {
                idleMs >= AUTO_DROP_MS -> LifecycleDecision("dropped", "auto_dropped")
                idleMs >= AUTO_PAUSE_MS -> LifecycleDecision("onhold", "auto")
                else -> null
            }
            else -> null
        }
    }

    fun shouldShowInactivityReminder(
        status: String,
        lastProgressAtUtc: Long,
        dismissedUntilUtc: Long?,
        remindersEnabled: Boolean,
        nowUtcMs: Long = NovaTextUtils.utcNowMs()
    ): Boolean {
        if (!remindersEnabled) return false
        if (!status.equals("watching", ignoreCase = true)) return false
        if (dismissedUntilUtc != null && nowUtcMs < dismissedUntilUtc) return false
        val elapsed = nowUtcMs - lastProgressAtUtc
        return elapsed >= INACTIVITY_REMINDER_MS && elapsed < AUTO_PAUSE_MS
    }

    fun shouldAutoPause(
        status: String,
        lastProgressAtUtc: Long,
        autoPauseEnabled: Boolean,
        nowUtcMs: Long = NovaTextUtils.utcNowMs()
    ): Boolean {
        if (!autoPauseEnabled) return false
        if (!status.equals("watching", ignoreCase = true)) return false
        return (nowUtcMs - lastProgressAtUtc) >= AUTO_PAUSE_MS
    }

    fun shouldResurrectNewSeason(
        status: String,
        lastKnownTotalOrSeason: Int,
        newTotalOrSeason: Int
    ): Boolean {
        return status.equals("completed", ignoreCase = true) && newTotalOrSeason > lastKnownTotalOrSeason
    }
}
