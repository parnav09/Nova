package com.example.domain

import java.text.Normalizer
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Bulk Import–only fuzzy matcher & voice transcript selector.
 *
 * Kept strictly isolated from the shared [FuzzySearchEngine] so Universal Search,
 * Vault filtering, and provider clients retain their original pre-Bulk scoring.
 */
object BulkFuzzyMatcher {
    private val ALIAS_TITLES: List<String> = listOf(
        "Jujutsu Kaisen",
        "Jujutsu Kaisen 0",
        "Attack on Titan",
        "Shingeki no Kyojin",
        "One Piece",
        "Demon Slayer",
        "Kimetsu no Yaiba",
        "My Hero Academia",
        "Boku no Hero Academia",
        "Hunter x Hunter",
        "Fullmetal Alchemist: Brotherhood",
        "Fullmetal Alchemist",
        "One Punch Man",
        "Chainsaw Man",
        "Sword Art Online",
        "JoJo's Bizarre Adventure",
        "Solo Leveling",
        "Omniscient Reader's Viewpoint",
        "That Time I Got Reincarnated as a Slime",
        "Tokyo Ghoul",
        "Black Clover",
        "Dr. Stone",
        "Dragon Ball Z",
        "Dragon Ball Super",
        "Dragon Ball",
        "Mob Psycho 100",
        "Spy x Family",
        "Blue Lock",
        "Re:ZERO -Starting Life in Another World-",
        "Steins;Gate",
        "Vinland Saga",
        "Mushoku Tensei",
        "Code Geass",
        "Neon Genesis Evangelion",
        "Death Note",
        "The Beginning After the End",
        "Lord of the Mysteries",
        "The Promised Neverland",
        "No Game No Life",
        "Bungo Stray Dogs",
        "Bleach: Thousand-Year Blood War",
        "Sakamoto Days",
        "Tokyo Revengers",
        "Kaguya-sama: Love is War",
        "Is It Wrong to Try to Pick Up Girls in a Dungeon?",
        "My Teen Romantic Comedy SNAFU",
        "KonoSuba",
        "Frieren: Beyond Journey's End",
        "DAN DA DAN",
        "Great Teacher Onizuka",
        "Yu Yu Hakusho",
        "Steel Ball Run",
        "Reborn!",
        "Baki",
        "Oshi no Ko",
        "Shangri-La Frontier",
        "The Quintessential Quintuplets",
        "Rascal Does Not Dream of Bunny Girl Senpai",
        "Wistoria: Wand and Sword",
        "Kaiju No. 8"
    )

    /** Normalizes multiplication/cross symbols (`×`, `✕`, `✖`, `*`) to ASCII `x`. */
    internal fun normalizeCrossSymbols(raw: String): String =
        raw.replace('×', 'x')
            .replace('✕', 'x')
            .replace('✖', 'x')
            .replace('*', 'x')

    /** Strips accents, cross symbols, punctuation, and whitespace for compound matching. */
    fun compactKey(raw: String): String {
        val sym = normalizeCrossSymbols(raw.lowercase(Locale.ROOT))
        val decomposed = Normalizer.normalize(sym, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        return decomposed.replace(Regex("[\\s\\-_:'\".,!?/&()\\[\\]{};·•]+"), "")
    }

    /** Canonical alias titles for API 33+ SpeechRecognizer biasing in Bulk Voice Chips. */
    fun allKnownDictionaryTitles(): List<String> = ALIAS_TITLES

    /**
     * Picks the best spoken transcript out of SpeechRecognizer's `RESULTS_RECOGNITION` alternatives
     * by checking alias dictionary hits, Vault titles, and popular media titles.
     */
    fun pickBestTranscript(alternatives: List<String>, knownTitles: List<String> = emptyList()): String {
        val cleaned = alternatives.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return ""
        if (cleaned.size == 1) return cleaned.first()
        val corpus = (knownTitles + ALIAS_TITLES)
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinctBy { compactKey(it) }
        var bestText = cleaned.first()
        var bestScore = -1
        cleaned.forEachIndexed { idx, cand ->
            val aliasHit = if (FuzzySearchEngine.resolveAliases(cand).isNotEmpty()) 100 else 0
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

    /**
     * Hybrid fuzzy match scorer (0..100) used strictly by Bulk Import:
     * - Cross-symbol equivalence (`×`/`✕`/`✖`/`*` -> `x`)
     * - Damerau-Levenshtein (adjacent transpositions cost 1)
     * - Jaro-Winkler prefix-weighted similarity
     * - Symmetric Token-Set / Jaccard overlap (order-invariant)
     * - Conservative anime/romanized phonetic key (capped at 72)
     */
    fun score(query: String, title: String, altTitles: List<String> = emptyList()): Int {
        val normQueryInput = normalizeCrossSymbols(query)
        val q = NovaTextUtils.normalizeTitle(normQueryInput)
        val qCompact = compactKey(normQueryInput)
        if (q.isEmpty() || qCompact.isEmpty()) return 100
        val qTokens = q.split(Regex("[\\s\\-_:'\".,!?/&()]+")).filter { it.length >= 2 }.toSet()
        val qPhonetic = phoneticKey(qCompact)
        val aliasKeys = FuzzySearchEngine.resolveAliases(normQueryInput)
            .map(::compactKey)
            .filter { it.isNotEmpty() }
            .toSet()

        val candidates = (listOf(title) + altTitles).filter { it.isNotBlank() }
        var best = 0
        for (rawCandidate in candidates) {
            val normCandInput = normalizeCrossSymbols(rawCandidate)
            val candidate = NovaTextUtils.normalizeTitle(normCandInput)
            val cCompact = compactKey(normCandInput)
            if (candidate.isEmpty() || cCompact.isEmpty()) continue

            val acronyms = FuzzySearchEngine.generateAcronyms(normCandInput)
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

                    val compactDist = damerauLevenshtein(qCompact, cCompact)
                    val compactMax = max(qCompact.length, cCompact.length).coerceAtLeast(1)
                    val compactSim = ((1f - compactDist.toFloat() / compactMax) * 82f).roundToInt()

                    val jwScore = if (qCompact.length >= 3 && cCompact.length >= 3) {
                        val jw = jaroWinkler(qCompact, cCompact)
                        if (jw >= 0.80f) (jw * 86f).roundToInt() else (jw * 62f).roundToInt()
                    } else 0

                    val prefixSlice = cCompact.take((qCompact.length + 2).coerceAtMost(cCompact.length))
                    val prefixDist = damerauLevenshtein(qCompact, prefixSlice)
                    val prefixMax = max(qCompact.length, prefixSlice.length).coerceAtLeast(1)
                    val prefixSim = ((1f - prefixDist.toFloat() / prefixMax) * 78f).roundToInt()

                    val wordBest = cWords.maxOfOrNull { word ->
                        val wKey = compactKey(word)
                        val wd = damerauLevenshtein(qCompact, wKey)
                        val wMax = max(qCompact.length, wKey.length).coerceAtLeast(1)
                        ((1f - wd.toFloat() / wMax) * 75f).roundToInt()
                    } ?: 0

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

    /** Conservative Soundex/Metaphone-inspired skeleton tuned for romanized media titles. */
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
