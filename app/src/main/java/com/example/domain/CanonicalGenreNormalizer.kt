package com.example.domain

import java.util.Locale

/**
 * Pure, deterministic genre normalization & compound-tag splitter shared across
 * TMDB (Movies + TV Series), AniList (Anime + Manga), and local Vault tag migrations.
 *
 * Eliminates split counts like:
 * - "Sci-fi" / "Science Fiction" / "Sci-Fi & Fantasy" -> "Sci-Fi", "Fantasy"
 * - "Action" / "Action & Adventure" -> "Action", "Adventure"
 * - "Cinema" / "Series" -> removed from tag cloud (moved to dedicated Format row)
 */
object CanonicalGenreNormalizer {

    val formatOrder: List<String> = listOf("movie", "series", "anime", "manga")

    fun formatLabelFor(mediaType: String): String = when (mediaType.lowercase(Locale.ROOT)) {
        "movie" -> "Cinema"
        "series" -> "Series"
        "anime" -> "Anime"
        "manga" -> "Manga"
        else -> mediaType.replaceFirstChar { it.uppercase(Locale.ROOT) }
    }

    /** Format labels that belong in the dedicated Format row rather than the genres cloud. */
    private val formatTagNamesLower: Set<String> = setOf(
        "cinema", "movie", "movies", "film", "films",
        "series", "tv", "tv series", "tv show", "show",
        "anime", "manga"
    )

    /** Legacy hardcoded auto-nickname tags replaced by official blueprint/franchise names. */
    private val legacyAutoNicknameTagsLower: Set<String> = setOf(
        "multiverse",
        "galactic",
        "one ring",
        "hidden leaf",
        "straw hat",
        "scout wings",
        "cursed energy",
        "demon corps",
        "dragon star",
        "soul reaper",
        "plus ultra",
        "hunter crest",
        "shinigami",
        "alchemy circle",
        "joestar star",
        "public safety",
        "shadow monarch",
        "mage crest",
        "eden star",
        "anteiku",
        "five-leaf clover",
        "egoist",
        "karasuno",
        "vinland",
        "brand",
        "nerv",
        "geass",
        "future gadget",
        "esper 100%",
        "hero assoc.",
        "bebop",
        "aincrad",
        "command seal",
        "return",
        "yorozuya",
        "science kingdom",
        "turbo",
        "defense force",
        "star eye",
        "student council",
        "kessoku",
        "sakamoto",
        "edgerunner",
        "piltover",
        "four elements",
        "upside down",
        "heisenberg",
        "arrakis"
    )

    /** Synonym map (normalized lowercase -> canonical display label). */
    private val synonymMap: Map<String, String> = mapOf(
        "sci-fi" to "Sci-Fi",
        "sci fi" to "Sci-Fi",
        "scifi" to "Sci-Fi",
        "science fiction" to "Sci-Fi",
        "speculative fiction" to "Sci-Fi",
        "sci-fi/fantasy" to "Sci-Fi",
        "action" to "Action",
        "adventure" to "Adventure",
        "fantasy" to "Fantasy",
        "drama" to "Drama",
        "comedy" to "Comedy",
        "thriller" to "Thriller",
        "mystery" to "Mystery",
        "crime" to "Crime",
        "horror" to "Horror",
        "romance" to "Romance",
        "animation" to "Animation",
        "anime" to "Anime",
        "family" to "Family",
        "kids" to "Kids",
        "war" to "War",
        "politics" to "Politics",
        "history" to "History",
        "historical" to "History",
        "documentary" to "Documentary",
        "music" to "Music",
        "musical" to "Music",
        "western" to "Western",
        "supernatural" to "Supernatural",
        "psychological" to "Psychological",
        "slice of life" to "Slice of Life",
        "slice-of-life" to "Slice of Life",
        "mecha" to "Mecha",
        "sports" to "Sports",
        "martial arts" to "Martial Arts",
        "martial-arts" to "Martial Arts",
        "superhero" to "Superhero",
        "super hero" to "Superhero",
        "tv movie" to "TV Movie",
        "soap" to "Soap",
        "reality" to "Reality",
        "talk" to "Talk",
        "news" to "News",
        "mahou shoujo" to "Magical Girl",
        "magical girl" to "Magical Girl",
        "ecchi" to "Ecchi",
        "isekai" to "Isekai",
        "suspense" to "Thriller",
        "noir" to "Crime"
    )

    /** Explicit compound splits preserving multi-genre accuracy. */
    private val compoundRegex = Regex("""\s*(?:&|/|\band\b)\s*""", RegexOption.IGNORE_CASE)

    private val knownCompoundKeys: Set<String> = setOf(
        "action & adventure",
        "sci-fi & fantasy",
        "science fiction & fantasy",
        "war & politics",
        "mystery & thriller",
        "crime & drama",
        "comedy & drama",
        "drama & romance",
        "action/adventure",
        "sci-fi/fantasy"
    )

    fun isFormatTagName(name: String): Boolean {
        val clean = name.trim().lowercase(Locale.ROOT)
        return clean in formatTagNamesLower
    }

    fun isLegacyNicknameTag(name: String): Boolean {
        val clean = name.trim().lowercase(Locale.ROOT)
        return clean in legacyAutoNicknameTagsLower
    }

    /**
     * Expands and canonicalizes a single raw genre or tag string.
     * - Splits known compound genre pairs (e.g., "Action & Adventure" -> ["Action", "Adventure"])
     * - Maps synonyms (e.g., "Science Fiction" / "Sci-fi" -> ["Sci-Fi"])
     * - Preserves unknown studio/custom user tag names verbatim (cleanly title-cased)
     */
    fun expandAndNormalizeTagName(raw: String, allowFormatNames: Boolean = false): List<String> {
        val cleaned = raw.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) return emptyList()
        val lower = cleaned.lowercase(Locale.ROOT)

        if (!allowFormatNames && lower in formatTagNamesLower) return emptyList()

        // Direct synonym match before splitting
        synonymMap[lower]?.let { canonical ->
            return if (!allowFormatNames && isFormatTagName(canonical)) emptyList() else listOf(canonical)
        }

        // Only split if it's a recognized compound genre pair OR every token maps to a known genre synonym
        val shouldSplit = lower in knownCompoundKeys || (
            compoundRegex.containsMatchIn(cleaned) &&
                cleaned.split(compoundRegex)
                    .map { it.trim().lowercase(Locale.ROOT) }
                    .filter { it.isNotEmpty() }
                    .let { parts -> parts.size >= 2 && parts.all { it in synonymMap } }
            )

        if (shouldSplit) {
            return cleaned.split(compoundRegex)
                .mapNotNull { token ->
                    val tClean = token.trim()
                    if (tClean.isEmpty()) return@mapNotNull null
                    val mapped = synonymMap[tClean.lowercase(Locale.ROOT)] ?: NovaTextUtils.toTitleCaseTag(tClean)
                    if (!allowFormatNames && isFormatTagName(mapped)) null else mapped
                }
                .distinctBy { it.lowercase(Locale.ROOT) }
        }

        return listOf(NovaTextUtils.toTitleCaseTag(cleaned))
    }

    /** Normalizes a full list of provider genre strings with zero duplicates and no format noise. */
    fun normalizeGenres(rawGenres: List<String>, maxCount: Int = 6): List<String> {
        val out = LinkedHashMap<String, String>()
        for (raw in rawGenres) {
            for (canonical in expandAndNormalizeTagName(raw, allowFormatNames = false)) {
                val key = canonical.lowercase(Locale.ROOT)
                if (key.isNotEmpty() && key !in out && !isFormatTagName(canonical)) {
                    out[key] = canonical
                }
                if (out.size >= maxCount) return out.values.toList()
            }
        }
        return out.values.toList()
    }
}
