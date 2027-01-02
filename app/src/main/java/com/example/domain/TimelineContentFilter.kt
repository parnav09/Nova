package com.example.domain

import org.json.JSONObject
import java.util.Locale

enum class TimelineMediaProfile(val key: String) {
    ANIME("anime"),
    K_DRAMA("kdrama"),
    LIVE_ACTION_SERIES("series"),
    MOVIE_FRANCHISE("movie_franchise"),
    MANGA("manga"),
    MANHWA("manhwa")
}

enum class TimelineContentCategory(
    val key: String,
    val label: String,
    val subtitle: String,
    val isCore: Boolean,
    val defaultEnabled: Boolean
) {
    SERIES("series", "Series", "Main TV seasons & cours", true, true),
    MOVIES("movies", "Movies", "Main feature films", true, true),
    MAIN_STORY("main_story", "Main Story", "Core serialization & arcs", true, true),
    FILLERS("fillers", "Fillers", "Curated guide · non-canon eps", false, false),
    OVA("ova", "OVA", "Original video releases", false, false),
    ONA("ona", "ONA", "Original net animations", false, false),
    SPECIALS("specials", "Specials", "Special episodes & broadcasts", false, false),
    RECAPS("recaps", "Recaps", "Recap & compilation releases", false, false),
    SHORTS("shorts", "Shorts", "Webisodes, TV shorts & minis", false, false),
    MUSIC("music", "Music", "Music videos & concerts", false, false),
    DOCUMENTARIES("documentaries", "Documentaries", "Companion documentaries", false, false),
    BEHIND_THE_SCENES("bts", "Making-of", "Behind-the-scenes featurettes", false, false),
    INTERVIEWS("interviews", "Interviews", "Talk shows & cast panels", false, false),
    VARIETY("variety", "Variety", "Variety shows & reunions", false, false),
    ONE_SHOTS("one_shots", "One-Shots", "Standalone pilot chapters", false, false),
    SIDE_STORIES("side_stories", "Side Stories", "Gaiden & companion arcs", false, false),
    SPINOFFS("spinoffs", "Spin-offs", "Related spin-off series", false, false),
    LIGHT_NOVELS("light_novels", "Light Novels", "Companion prose volumes", false, false),
    FANBOOKS("fanbooks", "Fanbooks", "Guidebooks & artbooks", false, false),
    PROMOS("promos", "Promos", "Trailers & promo chapters", false, false),
    BONUS_EXTRAS("bonus_extras", "Bonus Extras", "Omake & bonus chapters", false, false);

    val isMainLineup: Boolean get() = isCore
}

/**
 * Per-franchise (or global default) content visibility settings.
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
    val includeRecaps: Boolean = false,
    val includeShorts: Boolean = false,
    val includeMusic: Boolean = false,
    val includeDocumentaries: Boolean = false,
    val includeBehindTheScenes: Boolean = false,
    val includeInterviews: Boolean = false,
    val includeVariety: Boolean = false,
    val includeOneShots: Boolean = false,
    val includeSideStories: Boolean = false,
    val includeSpinoffs: Boolean = false,
    val includeLightNovels: Boolean = false,
    val includeFanbooks: Boolean = false,
    val includePromos: Boolean = false,
    val includeBonusExtras: Boolean = false
) {
    fun isEnabled(category: TimelineContentCategory): Boolean = when (category) {
        TimelineContentCategory.SERIES -> includeSeries
        TimelineContentCategory.MOVIES -> includeMovies
        TimelineContentCategory.MAIN_STORY -> includeMainStory
        TimelineContentCategory.FILLERS -> includeFillers
        TimelineContentCategory.OVA -> includeOva
        TimelineContentCategory.ONA -> includeOna
        TimelineContentCategory.SPECIALS -> includeSpecials
        TimelineContentCategory.RECAPS -> includeRecaps
        TimelineContentCategory.SHORTS -> includeShorts
        TimelineContentCategory.MUSIC -> includeMusic
        TimelineContentCategory.DOCUMENTARIES -> includeDocumentaries
        TimelineContentCategory.BEHIND_THE_SCENES -> includeBehindTheScenes
        TimelineContentCategory.INTERVIEWS -> includeInterviews
        TimelineContentCategory.VARIETY -> includeVariety
        TimelineContentCategory.ONE_SHOTS -> includeOneShots
        TimelineContentCategory.SIDE_STORIES -> includeSideStories
        TimelineContentCategory.SPINOFFS -> includeSpinoffs
        TimelineContentCategory.LIGHT_NOVELS -> includeLightNovels
        TimelineContentCategory.FANBOOKS -> includeFanbooks
        TimelineContentCategory.PROMOS -> includePromos
        TimelineContentCategory.BONUS_EXTRAS -> includeBonusExtras
    }

    fun withToggle(category: TimelineContentCategory, enabled: Boolean): TimelineContentFilter = when (category) {
        TimelineContentCategory.SERIES -> copy(includeSeries = enabled)
        TimelineContentCategory.MOVIES -> copy(includeMovies = enabled)
        TimelineContentCategory.MAIN_STORY -> copy(includeMainStory = enabled)
        TimelineContentCategory.FILLERS -> copy(includeFillers = enabled)
        TimelineContentCategory.OVA -> copy(includeOva = enabled)
        TimelineContentCategory.ONA -> copy(includeOna = enabled)
        TimelineContentCategory.SPECIALS -> copy(includeSpecials = enabled)
        TimelineContentCategory.RECAPS -> copy(includeRecaps = enabled)
        TimelineContentCategory.SHORTS -> copy(includeShorts = enabled)
        TimelineContentCategory.MUSIC -> copy(includeMusic = enabled)
        TimelineContentCategory.DOCUMENTARIES -> copy(includeDocumentaries = enabled)
        TimelineContentCategory.BEHIND_THE_SCENES -> copy(includeBehindTheScenes = enabled)
        TimelineContentCategory.INTERVIEWS -> copy(includeInterviews = enabled)
        TimelineContentCategory.VARIETY -> copy(includeVariety = enabled)
        TimelineContentCategory.ONE_SHOTS -> copy(includeOneShots = enabled)
        TimelineContentCategory.SIDE_STORIES -> copy(includeSideStories = enabled)
        TimelineContentCategory.SPINOFFS -> copy(includeSpinoffs = enabled)
        TimelineContentCategory.LIGHT_NOVELS -> copy(includeLightNovels = enabled)
        TimelineContentCategory.FANBOOKS -> copy(includeFanbooks = enabled)
        TimelineContentCategory.PROMOS -> copy(includePromos = enabled)
        TimelineContentCategory.BONUS_EXTRAS -> copy(includeBonusExtras = enabled)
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
        put("recaps", includeRecaps)
        put("shorts", includeShorts)
        put("music", includeMusic)
        put("documentaries", includeDocumentaries)
        put("bts", includeBehindTheScenes)
        put("interviews", includeInterviews)
        put("variety", includeVariety)
        put("oneShots", includeOneShots)
        put("sideStories", includeSideStories)
        put("spinoffs", includeSpinoffs)
        put("lightNovels", includeLightNovels)
        put("fanbooks", includeFanbooks)
        put("promos", includePromos)
        put("bonusExtras", includeBonusExtras)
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
                includeRecaps = obj.optBoolean("recaps", false),
                includeShorts = obj.optBoolean("shorts", false),
                includeMusic = obj.optBoolean("music", false),
                includeDocumentaries = obj.optBoolean("documentaries", false),
                includeBehindTheScenes = obj.optBoolean("bts", false),
                includeInterviews = obj.optBoolean("interviews", false),
                includeVariety = obj.optBoolean("variety", false),
                includeOneShots = obj.optBoolean("oneShots", false),
                includeSideStories = obj.optBoolean("sideStories", false),
                includeSpinoffs = obj.optBoolean("spinoffs", false),
                includeLightNovels = obj.optBoolean("lightNovels", false),
                includeFanbooks = obj.optBoolean("fanbooks", false),
                includePromos = obj.optBoolean("promos", false),
                includeBonusExtras = obj.optBoolean("bonusExtras", false)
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
 * Single source of truth for 6-media-type-aware Timelines menus,
 * node classification, dynamic toggle discovery, calm empty toasts, and verified badges.
 */
object TimelineContentClassifier {

    private val RECAP_REGEX = Regex("(?i)\\b(recap|summary|digest|compilation|soushuuhen|sōshūhen)\\b|総集編")
    private val SHORT_REGEX = Regex("(?i)\\b(short|shorts|mini[- ]episode|webisode|chibi|special presentation)\\b")
    private val MUSIC_REGEX = Regex("(?i)\\b(music video|mv|concert|live performance|soundtrack|opening theme|ending theme)\\b")
    private val DOCUMENTARY_REGEX = Regex("(?i)\\b(documentary|docuseries|the story of)\\b")
    private val BTS_REGEX = Regex("(?i)\\b(behind[- ]the[- ]scenes|making[- ]of|bts|featurette|blooper|gag reel|production diary)\\b")
    private val INTERVIEW_REGEX = Regex("(?i)\\b(interview|talk show|roundtable|cast panel|q&a|press conference)\\b")
    private val VARIETY_REGEX = Regex("(?i)\\b(variety|reunion|special broadcast|after[- ]show|cast trip)\\b")
    private val ONE_SHOT_REGEX = Regex("(?i)\\b(one[- ]?shot|pilot chapter)\\b")
    private val SIDE_STORY_REGEX = Regex("(?i)\\b(gaiden|side story|side[- ]story)\\b")
    private val BONUS_EXTRA_REGEX = Regex("(?i)\\b(extra chapter|bonus chapter|special chapter|omake|epilogue extra)\\b")
    private val LIGHT_NOVEL_REGEX = Regex("(?i)\\b(light novel|novelization|novel)\\b")
    private val FANBOOK_REGEX = Regex("(?i)\\b(fanbook|artbook|art book|guidebook|databook|data book|character book)\\b")
    private val PROMO_REGEX = Regex("(?i)\\b(promo|trailer|teaser|pv|prologue promo)\\b")
    private val SPINOFF_REGEX = Regex("(?i)\\b(spin[- ]?off|spinoff)\\b")
    private val OVA_REGEX = Regex("(?i)\\b(ova|oad|original video animation)\\b")
    private val ONA_REGEX = Regex("(?i)\\b(ona|original net animation)\\b")

    /** Resolves a franchise's strict 6-media profile from its verified entries. */
    fun resolveProfile(
        mediaTypes: List<String>,
        sources: List<String> = emptyList(),
        originCountries: List<String> = emptyList()
    ): TimelineMediaProfile {
        val types = mediaTypes.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }
        val src = sources.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }
        val origins = originCountries.map { it.trim().uppercase(Locale.ROOT) }.filter { it.isNotBlank() }

        val manhwaCount = types.count { it in setOf("manhwa", "webtoon") }
        val mangaCount = types.count { it in setOf("manga", "manhua", "comic", "novel", "light_novel") }
        val animeCount = types.count { it == "anime" }
        val movieCount = types.count { it == "movie" }
        val seriesCount = types.count { it == "series" || it == "tv" }
        val isKorean = origins.any { it == "KR" || it == "KO" }

        return when {
            manhwaCount > 0 && manhwaCount >= (mangaCount + animeCount + movieCount + seriesCount) ->
                TimelineMediaProfile.MANHWA
            mangaCount > 0 && mangaCount >= (animeCount + movieCount + seriesCount) ->
                if (isKorean) TimelineMediaProfile.MANHWA else TimelineMediaProfile.MANGA
            animeCount > 0 || (src.isNotEmpty() && src.all { it == "anilist" } && mangaCount == 0 && manhwaCount == 0) ->
                TimelineMediaProfile.ANIME
            isKorean && seriesCount > 0 -> TimelineMediaProfile.K_DRAMA
            movieCount > 0 && movieCount > seriesCount -> TimelineMediaProfile.MOVIE_FRANCHISE
            else -> TimelineMediaProfile.LIVE_ACTION_SERIES
        }
    }

    /**
     * Returns strictly 6-media-appropriate `(core, optional)` toggles with dynamic discovery:
     * - Anime: Core [SERIES, MOVIES] | Optional [FILLERS, OVA, ONA, SPECIALS, RECAPS] (+ SHORTS, SIDE_STORIES, SPINOFFS, MUSIC when present)
     * - Live-Action Series: Core [SERIES] | Optional [SPECIALS, BEHIND_THE_SCENES, INTERVIEWS, SHORTS, RECAPS, SPINOFFS]
     * - K-Drama: Core [SERIES, MOVIES] | Optional [SPECIALS, VARIETY, BEHIND_THE_SCENES, SPINOFFS]
     * - Movies: Core [MOVIES] | Optional [SHORTS, DOCUMENTARIES, RECAPS, BEHIND_THE_SCENES, SPINOFFS]
     * - Manga: Core [MAIN_STORY] | Optional [ONE_SHOTS, SIDE_STORIES, SPINOFFS, LIGHT_NOVELS, FANBOOKS, BONUS_EXTRAS]
     * - Manhwa/Webtoon: Core [MAIN_STORY] | Optional [SIDE_STORIES, SPINOFFS, PROMOS, BONUS_EXTRAS]
     *
     * Any extra category present in [discoveredCategories] (or [optionalOverride]) is surfaced
     * automatically so no franchise item is ever silently hidden behind an unavailable toggle.
     */
    fun menuOptionsFor(
        profile: TimelineMediaProfile,
        optionalOverride: Set<TimelineContentCategory>? = null,
        hasSeriesEntries: Boolean = true,
        hasMovieEntries: Boolean = true,
        discoveredCategories: Set<TimelineContentCategory> = emptySet()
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
                    TimelineContentCategory.SPECIALS,
                    TimelineContentCategory.RECAPS
                )
            }
            TimelineMediaProfile.LIVE_ACTION_SERIES -> {
                core = if (hasMovieEntries && !hasSeriesEntries) {
                    listOf(TimelineContentCategory.MOVIES)
                } else {
                    listOf(TimelineContentCategory.SERIES)
                }
                defaultOptional = listOf(
                    TimelineContentCategory.SPECIALS,
                    TimelineContentCategory.BEHIND_THE_SCENES,
                    TimelineContentCategory.INTERVIEWS,
                    TimelineContentCategory.SHORTS,
                    TimelineContentCategory.RECAPS,
                    TimelineContentCategory.SPINOFFS
                )
            }
            TimelineMediaProfile.K_DRAMA -> {
                core = listOf(TimelineContentCategory.SERIES, TimelineContentCategory.MOVIES)
                defaultOptional = listOf(
                    TimelineContentCategory.SPECIALS,
                    TimelineContentCategory.VARIETY,
                    TimelineContentCategory.BEHIND_THE_SCENES,
                    TimelineContentCategory.SPINOFFS
                )
            }
            TimelineMediaProfile.MOVIE_FRANCHISE -> {
                core = if (hasSeriesEntries) {
                    listOf(TimelineContentCategory.MOVIES, TimelineContentCategory.SERIES)
                } else {
                    listOf(TimelineContentCategory.MOVIES)
                }
                defaultOptional = listOf(
                    TimelineContentCategory.SHORTS,
                    TimelineContentCategory.DOCUMENTARIES,
                    TimelineContentCategory.RECAPS,
                    TimelineContentCategory.BEHIND_THE_SCENES,
                    TimelineContentCategory.SPINOFFS
                )
            }
            TimelineMediaProfile.MANGA -> {
                core = listOf(TimelineContentCategory.MAIN_STORY)
                defaultOptional = listOf(
                    TimelineContentCategory.ONE_SHOTS,
                    TimelineContentCategory.SIDE_STORIES,
                    TimelineContentCategory.SPINOFFS,
                    TimelineContentCategory.LIGHT_NOVELS,
                    TimelineContentCategory.FANBOOKS,
                    TimelineContentCategory.BONUS_EXTRAS
                )
            }
            TimelineMediaProfile.MANHWA -> {
                core = listOf(TimelineContentCategory.MAIN_STORY)
                defaultOptional = listOf(
                    TimelineContentCategory.SIDE_STORIES,
                    TimelineContentCategory.SPINOFFS,
                    TimelineContentCategory.PROMOS,
                    TimelineContentCategory.BONUS_EXTRAS
                )
            }
        }

        // Dynamic toggle discovery: surface any valid non-core category returned by this franchise
        // even if it isn't in the baseline list (e.g., MUSIC or TV_SHORT on an anime hub).
        val baseOptionalSet = LinkedHashSet<TimelineContentCategory>(defaultOptional)
        if (optionalOverride != null && optionalOverride.isNotEmpty()) {
            optionalOverride.filter { !it.isCore }.forEach { baseOptionalSet.add(it) }
        }
        discoveredCategories.filter { !it.isCore }.forEach { baseOptionalSet.add(it) }

        // Keep baseline ordering first, followed by dynamically discovered categories.
        val orderedOptional = if (optionalOverride != null && optionalOverride.isNotEmpty()) {
            val present = optionalOverride + discoveredCategories
            baseOptionalSet.filter { it in present || it in defaultOptional }
        } else {
            baseOptionalSet.toList()
        }
        return core to orderedOptional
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

        // 1. Manga / Manhwa / Webtoon / Novels family
        if (mt in setOf("manga", "manhwa", "manhua", "webtoon", "comic", "novel", "light_novel") ||
            fmt in setOf("MANGA", "ONE_SHOT", "NOVEL", "LIGHT_NOVEL", "MANHWA", "WEBTOON")
        ) {
            return when {
                fmt == "ONE_SHOT" || rel == "ONE_SHOT" || ONE_SHOT_REGEX.containsMatchIn(title) -> TimelineContentCategory.ONE_SHOTS
                fmt in setOf("NOVEL", "LIGHT_NOVEL") || rel == "LIGHT_NOVEL" || LIGHT_NOVEL_REGEX.containsMatchIn(title) -> TimelineContentCategory.LIGHT_NOVELS
                rel == "FANBOOK" || FANBOOK_REGEX.containsMatchIn(title) -> TimelineContentCategory.FANBOOKS
                rel == "PROMO" || PROMO_REGEX.containsMatchIn(title) -> TimelineContentCategory.PROMOS
                rel == "SPIN_OFF" || SPINOFF_REGEX.containsMatchIn(title) -> TimelineContentCategory.SPINOFFS
                rel == "SIDE_STORY" || SIDE_STORY_REGEX.containsMatchIn(title) -> TimelineContentCategory.SIDE_STORIES
                BONUS_EXTRA_REGEX.containsMatchIn(title) -> TimelineContentCategory.BONUS_EXTRAS
                else -> TimelineContentCategory.MAIN_STORY
            }
        }

        // 2. Explicit pure filler classification
        if (canonClass == StoryCanonClass.FILLER) return TimelineContentCategory.FILLERS

        // 3. Explicit cross-media extra formats
        if (fmt == "MUSIC" || rel == "MUSIC" || MUSIC_REGEX.containsMatchIn(title)) return TimelineContentCategory.MUSIC
        if (fmt == "DOCUMENTARY" || rel == "DOCUMENTARY" || DOCUMENTARY_REGEX.containsMatchIn(title)) return TimelineContentCategory.DOCUMENTARIES
        if (rel == "BTS" || rel == "MAKING_OF" || BTS_REGEX.containsMatchIn(title)) return TimelineContentCategory.BEHIND_THE_SCENES
        if (rel == "INTERVIEW" || INTERVIEW_REGEX.containsMatchIn(title)) return TimelineContentCategory.INTERVIEWS
        if (rel == "VARIETY" || VARIETY_REGEX.containsMatchIn(title)) return TimelineContentCategory.VARIETY
        if (rel == "PROMO" || PROMO_REGEX.containsMatchIn(title)) return TimelineContentCategory.PROMOS
        if (fmt == "RECAP" || rel == "RECAP" || rel == "SUMMARY" || RECAP_REGEX.containsMatchIn(title)) {
            return TimelineContentCategory.RECAPS
        }

        // 4. Verified movie / film entries
        val isExplicitMovie = fmt == "MOVIE" || (mt == "movie" && fmt !in setOf("OVA", "OAD", "ONA", "SPECIAL", "TV_SHORT"))
        if (isExplicitMovie) {
            if (runtimeMin != null && runtimeMin in 1..25 && SHORT_REGEX.containsMatchIn(title)) {
                return TimelineContentCategory.SHORTS
            }
            return TimelineContentCategory.MOVIES
        }

        if (fmt == "OVA" || fmt == "OAD" || rel == "OVA" || rel == "OAD") return TimelineContentCategory.OVA
        if (fmt == "ONA" || rel == "ONA") return TimelineContentCategory.ONA
        if (rel == "SPIN_OFF" || SPINOFF_REGEX.containsMatchIn(title)) return TimelineContentCategory.SPINOFFS
        if (rel == "SIDE_STORY" || SIDE_STORY_REGEX.containsMatchIn(title)) return TimelineContentCategory.SIDE_STORIES
        if (fmt == "TV_SHORT") return TimelineContentCategory.SHORTS
        if (fmt == "SPECIAL" || rel == "SPECIAL") {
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
            fmt == "MUSIC" || rel == "MUSIC" || MUSIC_REGEX.containsMatchIn(title) -> "MUSIC"
            fmt == "DOCUMENTARY" || rel == "DOCUMENTARY" || DOCUMENTARY_REGEX.containsMatchIn(title) -> "DOC"
            rel == "BTS" || rel == "MAKING_OF" || BTS_REGEX.containsMatchIn(title) -> "MAKING-OF"
            rel == "INTERVIEW" || INTERVIEW_REGEX.containsMatchIn(title) -> "INTERVIEW"
            rel == "VARIETY" || VARIETY_REGEX.containsMatchIn(title) -> "VARIETY"
            fmt == "RECAP" || rel == "RECAP" || rel == "SUMMARY" || RECAP_REGEX.containsMatchIn(title) -> "RECAP"
            fmt == "OAD" || rel == "OAD" -> "OAD"
            fmt == "OVA" || rel == "OVA" -> "OVA"
            fmt == "ONA" || rel == "ONA" -> "ONA"
            fmt == "ONE_SHOT" || rel == "ONE_SHOT" || ONE_SHOT_REGEX.containsMatchIn(title) -> "ONE-SHOT"
            fmt in setOf("NOVEL", "LIGHT_NOVEL") || rel == "LIGHT_NOVEL" || LIGHT_NOVEL_REGEX.containsMatchIn(title) -> "LIGHT NOVEL"
            rel == "FANBOOK" || FANBOOK_REGEX.containsMatchIn(title) -> "FANBOOK"
            rel == "PROMO" || PROMO_REGEX.containsMatchIn(title) -> "PROMO"
            rel == "SIDE_STORY" || SIDE_STORY_REGEX.containsMatchIn(title) -> "SIDE STORY"
            rel == "SPIN_OFF" || SPINOFF_REGEX.containsMatchIn(title) -> "SPIN-OFF"
            BONUS_EXTRA_REGEX.containsMatchIn(title) -> "BONUS"
            fmt == "TV_SHORT" || (mediaType.equals("series", true) && SHORT_REGEX.containsMatchIn(title) && (runtimeMin == null || runtimeMin <= 20)) -> "SHORT"
            fmt == "SPECIAL" || rel == "SPECIAL" -> "SPECIAL"
            else -> null
        }
    }

    /** Calm bottom obsidian toast message when a user toggles ON a category with zero available entries. */
    fun emptyCategoryToast(franchiseName: String, category: TimelineContentCategory): String {
        val cleanName = franchiseName.trim().ifBlank { "this title" }
        return when (category) {
            TimelineContentCategory.FILLERS -> "No mapped fillers found for $cleanName"
            TimelineContentCategory.OVA -> "No OVAs available for $cleanName"
            TimelineContentCategory.ONA -> "No ONAs available for $cleanName"
            TimelineContentCategory.SPECIALS -> "No specials available for $cleanName"
            TimelineContentCategory.RECAPS -> "No recaps available for $cleanName"
            TimelineContentCategory.SHORTS -> "No shorts available for $cleanName"
            TimelineContentCategory.MUSIC -> "No music entries available for $cleanName"
            TimelineContentCategory.DOCUMENTARIES -> "No documentaries available for $cleanName"
            TimelineContentCategory.BEHIND_THE_SCENES -> "No making-of extras available for $cleanName"
            TimelineContentCategory.INTERVIEWS -> "No interviews available for $cleanName"
            TimelineContentCategory.VARIETY -> "No variety specials available for $cleanName"
            TimelineContentCategory.ONE_SHOTS -> "No one-shots available for $cleanName"
            TimelineContentCategory.SIDE_STORIES -> "No side stories available for $cleanName"
            TimelineContentCategory.SPINOFFS -> "No spin-offs available for $cleanName"
            TimelineContentCategory.LIGHT_NOVELS -> "No light novels available for $cleanName"
            TimelineContentCategory.FANBOOKS -> "No fanbooks available for $cleanName"
            TimelineContentCategory.PROMOS -> "No promos available for $cleanName"
            TimelineContentCategory.BONUS_EXTRAS -> "No bonus extras available for $cleanName"
            TimelineContentCategory.MOVIES -> "No movies available for $cleanName"
            TimelineContentCategory.SERIES -> "No series seasons available for $cleanName"
            TimelineContentCategory.MAIN_STORY -> "No main story entries available for $cleanName"
        }
    }

    /** Human-readable category label for empty states. */
    fun emptyStateMessage(
        filter: TimelineContentFilter,
        profile: TimelineMediaProfile
    ): String {
        val enabledCategories = TimelineContentCategory.entries.filter { filter.isEnabled(it) }
        val activeForProfile = menuOptionsFor(profile).let { (c, o) -> (c + o).toSet() }
        val activeEnabled = enabledCategories.filter { it in activeForProfile }
        return when {
            activeEnabled.isEmpty() -> "All categories are hidden"
            activeEnabled.size == 1 -> "No ${activeEnabled.first().label.lowercase(Locale.ROOT)} in this timeline"
            (profile == TimelineMediaProfile.MANGA || profile == TimelineMediaProfile.MANHWA) && !filter.includeMainStory ->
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
        return if (category in core || category in optional) {
            filter.isEnabled(category)
        } else {
            filter.isEnabled(category)
        }
    }
}
