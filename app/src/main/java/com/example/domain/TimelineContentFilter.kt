package com.example.domain

import org.json.JSONObject
import java.util.Locale

enum class TimelineMediaProfile(val key: String) {
    ANIME("anime"),
    K_DRAMA("kdrama"),
    LIVE_ACTION_SERIES("series"),
    MOVIE_FRANCHISE("movie_franchise"),
    MANGA("manga")
}

enum class TimelineContentCategory(
    val key: String,
    val label: String,
    val subtitle: String,
    val isCore: Boolean,
    val defaultEnabled: Boolean
) {
    SERIES("series", "Series", "Main TV seasons", true, true),
    MOVIES("movies", "Movies", "Feature films", true, true),
    MAIN_STORY("main_story", "Main Story", "Core serialization", true, true),
    FILLERS("fillers", "Fillers", "Non-canon episodes", false, false),
    OVA("ova", "OVA", "Original video releases", false, false),
    ONA("ona", "ONA", "Original net animations", false, false),
    SPECIALS("specials", "Specials", "TV specials & recaps", false, false),
    SHORTS("shorts", "Shorts", "Short-form tie-ins", false, false),
    ONE_SHOTS("one_shots", "One-Shots", "Standalone chapters", false, false),
    SIDE_STORIES("side_stories", "Side Stories", "Gaiden & bonus arcs", false, false),
    SPINOFFS("spinoffs", "Spin-offs", "Companion series", false, false)
}

/**
 * Per-franchise content visibility settings.
 * Core categories default ON; optional extras default OFF.
 * Hiding a category NEVER deletes any logged user progress.
 */
data class TimelineContentFilter(
    val includeSeries: Boolean = true,
    val includeMovies: Boolean = true,
    val includeMainStory: Boolean = true,
    val includeFillers: Boolean = false,
    val includeOva: Boolean = false,
    val includeOna: Boolean = false,
    val includeSpecials: Boolean = false,
    val includeShorts: Boolean = false,
    val includeOneShots: Boolean = false,
    val includeSideStories: Boolean = false,
    val includeSpinoffs: Boolean = false
) {
    fun isEnabled(category: TimelineContentCategory): Boolean = when (category) {
        TimelineContentCategory.SERIES -> includeSeries
        TimelineContentCategory.MOVIES -> includeMovies
        TimelineContentCategory.MAIN_STORY -> includeMainStory
        TimelineContentCategory.FILLERS -> includeFillers
        TimelineContentCategory.OVA -> includeOva
        TimelineContentCategory.ONA -> includeOna
        TimelineContentCategory.SPECIALS -> includeSpecials
        TimelineContentCategory.SHORTS -> includeShorts
        TimelineContentCategory.ONE_SHOTS -> includeOneShots
        TimelineContentCategory.SIDE_STORIES -> includeSideStories
        TimelineContentCategory.SPINOFFS -> includeSpinoffs
    }

    fun withToggle(category: TimelineContentCategory, enabled: Boolean): TimelineContentFilter = when (category) {
        TimelineContentCategory.SERIES -> copy(includeSeries = enabled)
        TimelineContentCategory.MOVIES -> copy(includeMovies = enabled)
        TimelineContentCategory.MAIN_STORY -> copy(includeMainStory = enabled)
        TimelineContentCategory.FILLERS -> copy(includeFillers = enabled)
        TimelineContentCategory.OVA -> copy(includeOva = enabled)
        TimelineContentCategory.ONA -> copy(includeOna = enabled)
        TimelineContentCategory.SPECIALS -> copy(includeSpecials = enabled)
        TimelineContentCategory.SHORTS -> copy(includeShorts = enabled)
        TimelineContentCategory.ONE_SHOTS -> copy(includeOneShots = enabled)
        TimelineContentCategory.SIDE_STORIES -> copy(includeSideStories = enabled)
        TimelineContentCategory.SPINOFFS -> copy(includeSpinoffs = enabled)
    }

    fun isCustomizedFor(
        profile: TimelineMediaProfile,
        hasSeriesEntries: Boolean = true,
        hasMovieEntries: Boolean = true
    ): Boolean {
        val (core, optional) = TimelineContentClassifier.menuOptionsFor(
            profile = profile,
            optionalOverride = null,
            hasSeriesEntries = hasSeriesEntries,
            hasMovieEntries = hasMovieEntries
        )
        return core.any { !isEnabled(it) } || optional.any { isEnabled(it) }
    }

    fun enabledOptionalCount(
        profile: TimelineMediaProfile,
        hasSeriesEntries: Boolean = true,
        hasMovieEntries: Boolean = true
    ): Int {
        val (_, optional) = TimelineContentClassifier.menuOptionsFor(
            profile = profile,
            optionalOverride = null,
            hasSeriesEntries = hasSeriesEntries,
            hasMovieEntries = hasMovieEntries
        )
        return optional.count { isEnabled(it) }
    }

    fun resetCoreDefaults(): TimelineContentFilter = TimelineContentFilter()

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("series", includeSeries)
        put("movies", includeMovies)
        put("mainStory", includeMainStory)
        put("fillers", includeFillers)
        put("ova", includeOva)
        put("ona", includeOna)
        put("specials", includeSpecials)
        put("shorts", includeShorts)
        put("oneShots", includeOneShots)
        put("sideStories", includeSideStories)
        put("spinoffs", includeSpinoffs)
    }

    companion object {
        val DEFAULT = TimelineContentFilter()

        fun fromJsonObject(obj: JSONObject?): TimelineContentFilter {
            if (obj == null) return DEFAULT
            return TimelineContentFilter(
                includeSeries = obj.optBoolean("series", true),
                includeMovies = obj.optBoolean("movies", true),
                includeMainStory = obj.optBoolean("mainStory", true),
                includeFillers = obj.optBoolean("fillers", false),
                includeOva = obj.optBoolean("ova", false),
                includeOna = obj.optBoolean("ona", false),
                includeSpecials = obj.optBoolean("specials", false),
                includeShorts = obj.optBoolean("shorts", false),
                includeOneShots = obj.optBoolean("oneShots", false),
                includeSideStories = obj.optBoolean("sideStories", false),
                includeSpinoffs = obj.optBoolean("spinoffs", false)
            )
        }

        fun encodeMap(map: Map<String, TimelineContentFilter>): String {
            val root = JSONObject()
            map.forEach { (key, filter) ->
                if (key.isNotBlank()) root.put(key, filter.toJsonObject())
            }
            return root.toString()
        }

        fun decodeMap(raw: String?): Map<String, TimelineContentFilter> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val root = JSONObject(raw)
                val out = LinkedHashMap<String, TimelineContentFilter>()
                val keys = root.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val obj = root.optJSONObject(k) ?: continue
                    out[k] = fromJsonObject(obj)
                }
                out
            }.getOrDefault(emptyMap())
        }
    }
}

/**
 * Single source of truth for media-type-aware Timelines menus,
 * node classification, and verified per-item badges.
 */
object TimelineContentClassifier {

    private val RECAP_REGEX = Regex("(?i)\\b(recap|summary|digest|soushuuhen|sōshūhen)\\b|総集編")
    private val SHORT_REGEX = Regex("(?i)\\b(short|shorts|one[- ]shot|mini[- ]episode|chibi|special presentation)\\b")
    private val ONE_SHOT_REGEX = Regex("(?i)\\b(one[- ]?shot|pilot chapter)\\b")
    private val SIDE_STORY_REGEX = Regex("(?i)\\b(gaiden|side story|side[- ]story|extra chapter|bonus chapter|special chapter|omake)\\b")
    private val SPINOFF_REGEX = Regex("(?i)\\b(spin[- ]?off|spinoff)\\b")
    private val OVA_REGEX = Regex("(?i)\\b(ova|oad|original video animation)\\b")
    private val ONA_REGEX = Regex("(?i)\\b(ona|original net animation)\\b")

    /** Resolves a franchise's strict media profile from its verified entries. */
    fun resolveProfile(
        mediaTypes: List<String>,
        sources: List<String> = emptyList(),
        originCountries: List<String> = emptyList()
    ): TimelineMediaProfile {
        val types = mediaTypes.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }
        val src = sources.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }
        val origins = originCountries.map { it.trim().uppercase(Locale.ROOT) }.filter { it.isNotBlank() }

        val mangaCount = types.count { it in setOf("manga", "manhwa", "manhua", "comic", "novel", "light_novel") }
        val animeCount = types.count { it == "anime" }
        val movieCount = types.count { it == "movie" }
        val seriesCount = types.count { it == "series" || it == "tv" }

        return when {
            mangaCount > 0 && mangaCount >= (animeCount + movieCount + seriesCount) -> TimelineMediaProfile.MANGA
            animeCount > 0 || (src.isNotEmpty() && src.all { it == "anilist" } && mangaCount == 0) -> TimelineMediaProfile.ANIME
            origins.any { it == "KR" || it == "KO" } && seriesCount > 0 -> TimelineMediaProfile.K_DRAMA
            movieCount > 0 && movieCount > seriesCount -> TimelineMediaProfile.MOVIE_FRANCHISE
            else -> TimelineMediaProfile.LIVE_ACTION_SERIES
        }
    }

    /**
     * Returns strictly media-type-appropriate (core, optional) toggles.
     * - Anime: Series (ON), Movies (ON) | Fillers, OVA, ONA, Specials (OFF)
     * - Live-Action / K-Drama: Series (ON), Movies (ON) | contextual Specials, Shorts (OFF)
     * - Movie Franchises: Movies (ON), optional contextual Series (ON when present) | Specials, Shorts (OFF)
     * - Manga / Manhwa: Main Story (ON) | One-Shots, Side Stories, Spin-offs (OFF)
     */
    fun menuOptionsFor(
        profile: TimelineMediaProfile,
        optionalOverride: Set<TimelineContentCategory>? = null,
        hasSeriesEntries: Boolean = true,
        hasMovieEntries: Boolean = true
    ): Pair<List<TimelineContentCategory>, List<TimelineContentCategory>> {
        val core: List<TimelineContentCategory>
        val defaultOptional: List<TimelineContentCategory>
        when (profile) {
            TimelineMediaProfile.ANIME -> {
                core = listOf(TimelineContentCategory.SERIES, TimelineContentCategory.MOVIES)
                defaultOptional = listOf(
                    TimelineContentCategory.FILLERS,
                    TimelineContentCategory.OVA,
                    TimelineContentCategory.ONA,
                    TimelineContentCategory.SPECIALS
                )
            }
            TimelineMediaProfile.K_DRAMA,
            TimelineMediaProfile.LIVE_ACTION_SERIES -> {
                core = listOf(TimelineContentCategory.SERIES, TimelineContentCategory.MOVIES)
                defaultOptional = listOf(
                    TimelineContentCategory.SPECIALS,
                    TimelineContentCategory.SHORTS
                )
            }
            TimelineMediaProfile.MOVIE_FRANCHISE -> {
                core = if (hasSeriesEntries) {
                    listOf(TimelineContentCategory.MOVIES, TimelineContentCategory.SERIES)
                } else {
                    listOf(TimelineContentCategory.MOVIES)
                }
                defaultOptional = listOf(
                    TimelineContentCategory.SPECIALS,
                    TimelineContentCategory.SHORTS
                )
            }
            TimelineMediaProfile.MANGA -> {
                core = listOf(TimelineContentCategory.MAIN_STORY)
                defaultOptional = listOf(
                    TimelineContentCategory.ONE_SHOTS,
                    TimelineContentCategory.SIDE_STORIES,
                    TimelineContentCategory.SPINOFFS
                )
            }
        }
        val filteredOptional = if (optionalOverride != null && optionalOverride.isNotEmpty()) {
            defaultOptional.filter { it in optionalOverride }
        } else {
            defaultOptional
        }
        return core to filteredOptional
    }

    /**
     * Classifies a timeline node strictly into its exact content category.
     * Never mis-tags mainline canon TV seasons or movies as extras.
     */
    fun classifyNodeCategory(
        format: String,
        mediaType: String,
        canonClass: StoryCanonClass,
        title: String,
        relationHint: String = "",
        runtimeMin: Int? = null
    ): TimelineContentCategory {
        val fmt = format.trim().uppercase(Locale.ROOT)
        val mt = mediaType.trim().lowercase(Locale.ROOT)
        val rel = relationHint.trim().uppercase(Locale.ROOT)

        // 1. Manga / Manhwa / Comics family
        if (mt in setOf("manga", "manhwa", "manhua", "comic", "novel", "light_novel") ||
            fmt in setOf("MANGA", "ONE_SHOT", "NOVEL", "LIGHT_NOVEL")
        ) {
            return when {
                fmt == "ONE_SHOT" || rel == "ONE_SHOT" || ONE_SHOT_REGEX.containsMatchIn(title) -> TimelineContentCategory.ONE_SHOTS
                rel == "SPIN_OFF" || SPINOFF_REGEX.containsMatchIn(title) -> TimelineContentCategory.SPINOFFS
                rel == "SIDE_STORY" || SIDE_STORY_REGEX.containsMatchIn(title) -> TimelineContentCategory.SIDE_STORIES
                else -> TimelineContentCategory.MAIN_STORY
            }
        }

        // 2. Explicit pure filler classification
        if (canonClass == StoryCanonClass.FILLER) return TimelineContentCategory.FILLERS

        // 3. Explicit verified video extra formats (never override real TV/MOVIE mainline seasons!)
        val isExplicitMovie = fmt == "MOVIE" || (mt == "movie" && fmt !in setOf("OVA", "OAD", "ONA", "SPECIAL", "TV_SHORT"))
        if (isExplicitMovie) {
            if (runtimeMin != null && runtimeMin in 1..25 && SHORT_REGEX.containsMatchIn(title)) {
                return TimelineContentCategory.SHORTS
            }
            return TimelineContentCategory.MOVIES
        }

        if (fmt == "OVA" || fmt == "OAD" || rel == "OVA" || rel == "OAD") return TimelineContentCategory.OVA
        if (fmt == "ONA" || rel == "ONA") return TimelineContentCategory.ONA
        if (fmt == "RECAP" || rel == "RECAP" || rel == "SUMMARY" || RECAP_REGEX.containsMatchIn(title)) {
            return TimelineContentCategory.SPECIALS
        }
        if (fmt == "SPECIAL" || fmt == "TV_SHORT" || rel == "SPECIAL") {
            return if (mt == "series" && runtimeMin != null && runtimeMin in 1..15) {
                TimelineContentCategory.SHORTS
            } else {
                TimelineContentCategory.SPECIALS
            }
        }
        if (mt == "series" && SHORT_REGEX.containsMatchIn(title) && (runtimeMin == null || runtimeMin <= 20)) {
            return TimelineContentCategory.SHORTS
        }

        // Fallback title-hint check only when format is missing/ambiguous
        if (fmt.isBlank() || fmt == "UNKNOWN" || fmt == "EXTRA") {
            if (OVA_REGEX.containsMatchIn(title)) return TimelineContentCategory.OVA
            if (ONA_REGEX.containsMatchIn(title)) return TimelineContentCategory.ONA
        }

        return TimelineContentCategory.SERIES
    }

    /**
     * Exact verified per-item tag pill label (uppercase display string).
     * Returns null for clean canon main TV seasons / main movies / main manga so they are never mis-tagged.
     */
    fun verifiedExtraBadgeLabel(
        format: String,
        mediaType: String,
        canonClass: StoryCanonClass,
        title: String,
        relationHint: String = "",
        runtimeMin: Int? = null
    ): String? {
        val fmt = format.trim().uppercase(Locale.ROOT)
        val rel = relationHint.trim().uppercase(Locale.ROOT)
        return when {
            canonClass == StoryCanonClass.FILLER -> "FILLER"
            canonClass == StoryCanonClass.ANIME_CANON -> "ANIME CANON"
            fmt == "RECAP" || rel == "RECAP" || rel == "SUMMARY" || RECAP_REGEX.containsMatchIn(title) -> "RECAP"
            fmt == "OAD" || rel == "OAD" -> "OAD"
            fmt == "OVA" || rel == "OVA" -> "OVA"
            fmt == "ONA" || rel == "ONA" -> "ONA"
            fmt == "ONE_SHOT" || rel == "ONE_SHOT" || ONE_SHOT_REGEX.containsMatchIn(title) -> "ONE-SHOT"
            rel == "SIDE_STORY" || SIDE_STORY_REGEX.containsMatchIn(title) -> "SIDE STORY"
            rel == "SPIN_OFF" || SPINOFF_REGEX.containsMatchIn(title) -> "SPIN-OFF"
            fmt == "TV_SHORT" || (mediaType.equals("series", true) && SHORT_REGEX.containsMatchIn(title) && (runtimeMin == null || runtimeMin <= 20)) -> "SHORT"
            fmt == "SPECIAL" || rel == "SPECIAL" -> "SPECIAL"
            else -> null
        }
    }

    /** Human-readable category label for empty states. */
    fun emptyStateMessage(
        filter: TimelineContentFilter,
        profile: TimelineMediaProfile
    ): String {
        val enabledCategories = TimelineContentCategory.entries.filter { filter.isEnabled(it) }
        val activeForProfile = TimelineContentClassifier.menuOptionsFor(profile).let { (c, o) -> (c + o).toSet() }
        val activeEnabled = enabledCategories.filter { it in activeForProfile }
        return when {
            activeEnabled.isEmpty() -> "All categories are hidden"
            activeEnabled.size == 1 -> when (activeEnabled.first()) {
                TimelineContentCategory.MOVIES -> "No movies in this timeline"
                TimelineContentCategory.SERIES -> "No series in this timeline"
                TimelineContentCategory.MAIN_STORY -> "No main story entries in this timeline"
                TimelineContentCategory.FILLERS -> "No filler episodes in this timeline"
                TimelineContentCategory.OVA -> "No OVAs in this timeline"
                TimelineContentCategory.ONA -> "No ONAs in this timeline"
                TimelineContentCategory.SPECIALS -> "No specials in this timeline"
                TimelineContentCategory.SHORTS -> "No shorts in this timeline"
                TimelineContentCategory.ONE_SHOTS -> "No one-shots in this timeline"
                TimelineContentCategory.SIDE_STORIES -> "No side stories in this timeline"
                TimelineContentCategory.SPINOFFS -> "No spin-offs in this timeline"
            }
            profile == TimelineMediaProfile.MANGA && !filter.includeMainStory ->
                "Main story is hidden in this timeline"
            !filter.includeSeries && !filter.includeMovies && !filter.includeMainStory ->
                "No extras match your active filters"
            else -> "No items match your active filters"
        }
    }

    /** True when a node should be visible under the active [filter] and [profile]. */
    fun isNodeVisible(
        category: TimelineContentCategory,
        filter: TimelineContentFilter,
        profile: TimelineMediaProfile
    ): Boolean {
        val (core, optional) = menuOptionsFor(profile, optionalOverride = null)
        // Always allow entries belonging to a core category toggled on, or an optional category toggled on
        return if (category in core || category in optional) {
            filter.isEnabled(category)
        } else {
            // Unexpected cross-type entry (e.g., an OVA inside a movie hub): honor its own flag safely
            when (category) {
                TimelineContentCategory.SERIES -> filter.includeSeries
                TimelineContentCategory.MOVIES -> filter.includeMovies
                TimelineContentCategory.MAIN_STORY -> filter.includeMainStory
                else -> filter.isEnabled(category)
            }
        }
    }
}
