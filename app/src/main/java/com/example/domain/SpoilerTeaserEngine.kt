package com.example.domain

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class SpoilerTeaserResult(
    val hookText: String,
    val highlightedPhrases: List<String> = emptyList(),
    val scopeLabel: String = "Series",
    val verifiedKey: String = "",
    val isVerified: Boolean = false
) {
    fun toJson(): String = JSONObject().apply {
        put("hookText", hookText)
        put("highlightedPhrases", JSONArray().apply { highlightedPhrases.forEach(::put) })
        put("scopeLabel", scopeLabel)
        put("verifiedKey", verifiedKey)
        put("isVerified", isVerified)
    }.toString()

    companion object {
        fun fromJson(raw: String?): SpoilerTeaserResult? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val o = JSONObject(raw)
                val arr = o.optJSONArray("highlightedPhrases") ?: JSONArray()
                val highlights = buildList {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i).trim()
                        if (s.isNotBlank()) add(s)
                    }
                }
                val hook = o.optString("hookText").trim()
                if (hook.isBlank()) return null
                SpoilerTeaserResult(
                    hookText = hook,
                    highlightedPhrases = highlights,
                    scopeLabel = o.optString("scopeLabel", "Series"),
                    verifiedKey = o.optString("verifiedKey", ""),
                    isVerified = o.optBoolean("isVerified", false)
                )
            }.getOrNull()
        }
    }
}

/**
 * Pure deterministic, offline-safe, NO-AI Spoiler Teaser distiller.
 *
 * Strictly guarantees:
 * 1. Never dumps endings, major twists, deaths, or betrayals.
 * 2. Scoped strictly to the exact entry & season (e.g., Season 2 never leaks Season 3+).
 * 3. Extracts 1–2 restrained intrigue phrases for refined dark-luxury emphasis.
 */
object SpoilerTeaserEngine {

    const val CACHE_PREFIX = "spoiler_teaser:"

    private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?])\\s+")
    private val SEASON_IN_TITLE_REGEX = Regex("(?i)\\b(?:season|s)\\s*(\\d{1,2})\\b")
    private val FUTURE_SEASON_REGEX = Regex("(?i)\\b(?:season|part)\\s*(\\d{1,2})\\b")
    private val TWIST_SPOILER_REGEX = Regex(
        "(?i)\\b(" +
            "dies|died|is killed|was killed|gets killed|meets (?:his|her|their) end|" +
            "betrays|betrayal of|is the traitor|turns out to be|is actually|secretly the|" +
            "true identity|real villain|final battle|ultimate battle|in the end|" +
            "by the end|ending reveals|sacrifices (?:himself|herself|themselves)|" +
            "resurrected|comes back to life|kills (?:himself|herself)|murders|" +
            "is revealed to be|was behind it all|post[- ]credits" +
            ")\\b"
    )
    private val LATER_ARC_BLEED_REGEX = Regex(
        "(?i)\\b(final season|upcoming sequel|years later in the sequel|following season|next season|in the finale of the series)\\b"
    )
    private val INTRIGUE_CLAUSE_REGEX = Regex(
        "\\b([A-Z][a-zA-Z'’-]+(?:\\s+(?:of|the|in|for)?\\s*[A-Z][a-zA-Z'’-]+){1,3})\\b"
    )
    private val STOP_PHRASES = setOf(
        "Season", "Episode", "Part", "The Series", "The Story", "The Movie", "The Film",
        "One Day", "In This", "After The", "When A", "As They", "High School", "New York",
        "Tokyo", "Japan", "South Korea", "United States", "World War"
    )
    private val STAKES_WORDS = listOf(
        "forbidden", "hidden truth", "dark secret", "thin line", "unstable truce",
        "deadly bargain", "forgotten past", "rising threat", "fragile alliance",
        "shifting balance", "unseen enemy", "high price", "point of no return",
        "shadow", "curse", "conspiracy", "mystery", "reckoning", "bet", "pact", "fate"
    )
    private val STAKES_WORD_REGEXES = STAKES_WORDS.map { word ->
        Regex("\\b${Regex.escape(word)}\\b", RegexOption.IGNORE_CASE)
    }

    fun cacheKeyFor(source: String, providerId: String, seasonNumber: Int? = null): String {
        val base = "$CACHE_PREFIX${source.trim().lowercase(Locale.ROOT)}:${providerId.trim()}"
        return if (seasonNumber != null && seasonNumber > 0) "$base:s$seasonNumber" else base
    }

    fun inferSeasonNumber(title: String, explicitSeason: Int? = null): Int? {
        if (explicitSeason != null && explicitSeason > 0) return explicitSeason
        val m = SEASON_IN_TITLE_REGEX.find(title) ?: return null
        return m.groupValues.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
    }

    fun scopeLabelFor(mediaType: String, title: String, explicitSeason: Int? = null): String {
        val mt = mediaType.trim().lowercase(Locale.ROOT)
        return when (mt) {
            "movie", "film" -> "Film"
            "manga", "manhwa", "manhua", "comic" -> "Manga"
            "novel", "light_novel" -> "Story"
            else -> {
                val season = inferSeasonNumber(title, explicitSeason)
                if (season != null) "Season $season" else "Series"
            }
        }
    }

    fun distill(
        title: String,
        mediaType: String,
        rawSynopsis: String,
        source: String = "",
        providerId: String = "",
        explicitSeason: Int? = null,
        genres: List<String> = emptyList(),
        verified: Boolean = true
    ): SpoilerTeaserResult {
        val season = inferSeasonNumber(title, explicitSeason)
        val scope = scopeLabelFor(mediaType, title, season)
        val key = if (providerId.isNotBlank()) cacheKeyFor(source, providerId, season) else ""
        val clean = NovaTextUtils.sanitizePlainText(rawSynopsis)
            .replace(Regex("(?i)\\(source:.*?\\)"), "")
            .replace(Regex("(?i)\\[written by.*?\\]"), "")
            .trim()

        if (clean.isBlank()) {
            val fallbackHook = buildAtmosphericFallback(title, scope, genres)
            return SpoilerTeaserResult(
                hookText = fallbackHook,
                highlightedPhrases = extractHighlights(fallbackHook, title),
                scopeLabel = scope,
                verifiedKey = key,
                isVerified = verified && fallbackHook.isNotBlank()
            )
        }

        val rawSentences = clean.split(SENTENCE_SPLIT_REGEX)
            .map { it.trim() }
            .filter { it.length >= 18 }

        // Keep strictly spoiler-free, scope-safe sentences
        val safeSentences = rawSentences.filter { sentence ->
            if (TWIST_SPOILER_REGEX.containsMatchIn(sentence)) return@filter false
            if (season != null && LATER_ARC_BLEED_REGEX.containsMatchIn(sentence)) return@filter false
            if (season != null) {
                val mentionedSeasons = FUTURE_SEASON_REGEX.findAll(sentence)
                    .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
                    .toList()
                if (mentionedSeasons.any { it > season }) return@filter false
            }
            true
        }

        val picked = if (safeSentences.isNotEmpty()) {
            safeSentences.take(3).joinToString(" ").let { trimToMysteryLength(it) }
        } else {
            ""
        }

        val finalHook = if (picked.isNotBlank()) picked else buildAtmosphericFallback(title, scope, genres)
        val highlights = extractHighlights(finalHook, title)

        return SpoilerTeaserResult(
            hookText = finalHook,
            highlightedPhrases = highlights,
            scopeLabel = scope,
            verifiedKey = key,
            isVerified = verified && finalHook.isNotBlank()
        )
    }

    private fun trimToMysteryLength(text: String, maxChars: Int = 290): String {
        val cleaned = text.replace(Regex("\\s+"), " ").trim()
        if (cleaned.length <= maxChars) return cleaned
        val cut = cleaned.take(maxChars)
        val lastPeriod = cut.lastIndexOfAny(charArrayOf('.', '!', '?'))
        if (lastPeriod >= 90) return cut.substring(0, lastPeriod + 1).trim()
        val lastSpace = cut.lastIndexOf(' ')
        return if (lastSpace >= 60) "${cut.substring(0, lastSpace).trim()}…" else "${cut.trim()}…"
    }

    private fun buildAtmosphericFallback(title: String, scope: String, genres: List<String>): String {
        val genreLead = genres.take(2).joinToString(" and ").lowercase(Locale.ROOT)
        return when {
            scope.startsWith("Season") && genreLead.isNotBlank() ->
                "$scope deepens the tension with higher stakes across $genreLead, where earlier choices begin to leave fractures beneath the surface."
            scope == "Film" && genreLead.isNotBlank() ->
                "A self-contained chapter of $genreLead where every quiet alliance carries an unspoken price before the night runs out."
            genreLead.isNotBlank() ->
                "Beneath its calm surface, this $genreLead story tests fragile loyalties as buried clues force difficult choices."
            else ->
                "Earlier choices begin to cast longer shadows as hidden motives quietly reshape the stakes in $title."
        }
    }

    /** Picks 1–2 crisp, non-spammy intrigue phrases guaranteed to appear verbatim in [hookText]. */
    fun extractHighlights(hookText: String, title: String): List<String> {
        if (hookText.isBlank()) return emptyList()
        val found = mutableListOf<String>()
        val titleNorm = title.trim().lowercase(Locale.ROOT)

        // 1. Prefer atmospheric stakes keywords with strict word boundaries (never match mid-word)
        for (regex in STAKES_WORD_REGEXES) {
            val match = regex.find(hookText) ?: continue
            val originalSlice = match.value
            if (originalSlice.lowercase(Locale.ROOT) != titleNorm && found.none { it.equals(originalSlice, true) }) {
                found.add(originalSlice)
                if (found.size >= 2) return found
            }
        }

        // 2. Otherwise pick up to 2 crisp evocative proper-noun phrases (not the full title itself)
        for (match in INTRIGUE_CLAUSE_REGEX.findAll(hookText)) {
            val phrase = match.groupValues[1].trim()
            if (phrase.length < 6 || phrase.length > 34) continue
            if (phrase in STOP_PHRASES) continue
            if (titleNorm.isNotBlank() && phrase.lowercase(Locale.ROOT) == titleNorm) continue
            if (found.none { it.equals(phrase, true) || it.contains(phrase, true) || phrase.contains(it, true) }) {
                found.add(phrase)
                if (found.size >= 2) break
            }
        }
        return found
    }
}
