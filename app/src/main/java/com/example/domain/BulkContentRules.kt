package com.example.domain

import java.util.Locale

enum class BulkShowsSubChip(val label: String) {
    ALL("All"),
    LIVE_ACTION("Live-Action"),
    ANIME("Anime"),
    KDRAMA("K-Drama")
}

/**
 * Context-aware content rule categories strictly for Bulk Import's dynamic toggle sheet.
 * (Separate from DetailsScreen's EXTRAS design.)
 */
enum class BulkContentCategory(
    val label: String,
    val subtitle: String,
    val defaultEnabled: Boolean,
    val requiresDeltaFetch: Boolean = false,
    val caveat: String? = null
) {
    MAIN_SERIES("Main Series / Seasons", "Primary numbered seasons, parts & cours", true),
    MAIN_MOVIES("Main Movies", "Theatrical & feature films", true),

    // Anime extras
    TV_SHORT("TV Shorts", "Short-form companion broadcasts", false, true),
    OVA("OVA", "Original video animations", false, true),
    ONA("ONA", "Web animation specials & mini-series", false, true),
    SPECIAL("Specials", "Bonus episodes & season 0 specials", false, true),
    RECAP("Recaps / Compilations", "Summary episodes & recap films", false, true),
    SIDE_STORY("Side Stories / Spin-offs", "Optional arcs & alternate entries", false, true),
    MUSIC("Music", "Music videos & concerts", false, true),
    FILLERS(
        "Fillers",
        "Non-canon episodes from curated guides",
        false,
        true,
        caveat = "Curated guide only — unavailable for unmapped titles."
    ),

    // Live-Action / K-Drama extras
    BTS_MAKING_OF("Behind-the-Scenes / Making-of", "Production featurettes & diaries", false, true),
    INTERVIEWS_TALK("Interviews / Talk Shows", "Cast conversations & press specials", false, true),
    WEBISODES_SHORTS("Webisodes / Shorts", "Online mini-episodes & tie-ins", false, true),
    VARIETY_REUNIONS("Making-of / Variety / Reunions", "Cast specials & reunion episodes", false, true),

    // Movies extras
    DOCUMENTARIES("Documentaries", "Companion non-fiction films", false, true),
    SHORTS("Shorts", "Short films & preludes", false, true),
    COMPILATION_FILMS("Compilation / Recap Films", "Theatrical summary cuts", false, true),
    BONUS_EXTRAS("Bonus Extras", "Deleted scenes & bonus features", false, true),

    // Manga / Manhwa extras
    ONE_SHOT("One-Shots", "Standalone single-chapter releases", false, true),
    FANBOOKS_ARTBOOKS("Fanbooks / Artbooks", "Guidebooks & illustration volumes", false, true),
    LIGHT_NOVEL("Light Novels", "Prose novel source entries", false, true),
    PROMOS_TRAILERS("Promos / Trailers", "Promotional webtoon teasers", false, true)
}

data class BulkContentRuleState(
    val overrides: Map<BulkContentCategory, Boolean> = emptyMap(),
    val checkedCategoriesByItemId: Map<String, Set<BulkContentCategory>> = emptyMap()
) {
    fun isEnabled(category: BulkContentCategory): Boolean =
        overrides[category] ?: category.defaultEnabled

    fun withToggle(category: BulkContentCategory, enabled: Boolean): BulkContentRuleState =
        copy(overrides = overrides + (category to enabled))

    fun resetFor(categories: List<BulkContentCategory>): BulkContentRuleState =
        copy(overrides = overrides - categories.toSet())

    fun resetAll(): BulkContentRuleState = copy(overrides = emptyMap())

    fun activeCount(categories: List<BulkContentCategory>): Int =
        categories.count { isEnabled(it) }

    fun buttonLabel(tab: BulkReviewTab, showsSubChip: BulkShowsSubChip): String {
        val opts = BulkContentRules.optionsFor(tab, showsSubChip)
        val extraOn = opts.count { !it.defaultEnabled && isEnabled(it) }
        val mainOff = opts.count { it.defaultEnabled && !isEnabled(it) }
        return when {
            tab == BulkReviewTab.MANGA && extraOn == 0 && mainOff == 0 -> "Main Manga ▾"
            tab == BulkReviewTab.MANHWA && extraOn == 0 && mainOff == 0 -> "Main Manhwa ▾"
            tab == BulkReviewTab.MOVIES && extraOn == 0 && mainOff == 0 -> "Main Movies ▾"
            tab == BulkReviewTab.SHOWS && showsSubChip == BulkShowsSubChip.LIVE_ACTION && extraOn == 0 && mainOff == 0 -> "Main Seasons ▾"
            extraOn == 0 && mainOff == 0 -> "Main + Movies ▾"
            else -> "Rules (${opts.count { isEnabled(it) }}) ▾"
        }
    }
}

object BulkContentRules {

    private val ANIME_OPTIONS = listOf(
        BulkContentCategory.MAIN_SERIES,
        BulkContentCategory.MAIN_MOVIES,
        BulkContentCategory.TV_SHORT,
        BulkContentCategory.OVA,
        BulkContentCategory.ONA,
        BulkContentCategory.SPECIAL,
        BulkContentCategory.RECAP,
        BulkContentCategory.SIDE_STORY,
        BulkContentCategory.MUSIC,
        BulkContentCategory.FILLERS
    )

    private val LIVE_ACTION_OPTIONS = listOf(
        BulkContentCategory.MAIN_SERIES,
        BulkContentCategory.SPECIAL,
        BulkContentCategory.BTS_MAKING_OF,
        BulkContentCategory.INTERVIEWS_TALK,
        BulkContentCategory.WEBISODES_SHORTS,
        BulkContentCategory.RECAP
    )

    private val KDRAMA_OPTIONS = listOf(
        BulkContentCategory.MAIN_SERIES,
        BulkContentCategory.MAIN_MOVIES,
        BulkContentCategory.SPECIAL,
        BulkContentCategory.VARIETY_REUNIONS,
        BulkContentCategory.SIDE_STORY
    )

    private val MOVIES_OPTIONS = listOf(
        BulkContentCategory.MAIN_MOVIES,
        BulkContentCategory.DOCUMENTARIES,
        BulkContentCategory.SHORTS,
        BulkContentCategory.COMPILATION_FILMS,
        BulkContentCategory.BTS_MAKING_OF,
        BulkContentCategory.BONUS_EXTRAS
    )

    private val MANGA_OPTIONS = listOf(
        BulkContentCategory.MAIN_SERIES,
        BulkContentCategory.ONE_SHOT,
        BulkContentCategory.SIDE_STORY,
        BulkContentCategory.FANBOOKS_ARTBOOKS,
        BulkContentCategory.LIGHT_NOVEL,
        BulkContentCategory.BONUS_EXTRAS
    )

    private val MANHWA_OPTIONS = listOf(
        BulkContentCategory.MAIN_SERIES,
        BulkContentCategory.SIDE_STORY,
        BulkContentCategory.PROMOS_TRAILERS,
        BulkContentCategory.BONUS_EXTRAS
    )

    private val ALL_OPTIONS = (
        listOf(
            BulkContentCategory.MAIN_SERIES,
            BulkContentCategory.MAIN_MOVIES
        ) + ANIME_OPTIONS + LIVE_ACTION_OPTIONS + KDRAMA_OPTIONS + MOVIES_OPTIONS + MANGA_OPTIONS + MANHWA_OPTIONS
    ).distinct()

    fun contextLabel(tab: BulkReviewTab, showsSubChip: BulkShowsSubChip): String = when (tab) {
        BulkReviewTab.SHOWS -> when (showsSubChip) {
            BulkShowsSubChip.ANIME -> "Anime Rules"
            BulkShowsSubChip.LIVE_ACTION -> "Live-Action Rules"
            BulkShowsSubChip.KDRAMA -> "K-Drama Rules"
            BulkShowsSubChip.ALL -> "Shows Rules"
        }
        BulkReviewTab.MOVIES -> "Movies Rules"
        BulkReviewTab.MANGA -> "Manga Rules"
        BulkReviewTab.MANHWA -> "Manhwa Rules"
        BulkReviewTab.ALL -> "All Content Rules"
        BulkReviewTab.NEEDS_CHECK -> "Needs Check Rules"
        BulkReviewTab.ALREADY_ADDED -> "Added Rules"
    }

    /** Returns ONLY rules relevant to the active tab and Shows sub-chip. */
    fun optionsFor(tab: BulkReviewTab, showsSubChip: BulkShowsSubChip): List<BulkContentCategory> = when (tab) {
        BulkReviewTab.SHOWS -> when (showsSubChip) {
            BulkShowsSubChip.ANIME -> ANIME_OPTIONS
            BulkShowsSubChip.LIVE_ACTION -> LIVE_ACTION_OPTIONS
            BulkShowsSubChip.KDRAMA -> KDRAMA_OPTIONS
            BulkShowsSubChip.ALL -> (ANIME_OPTIONS + LIVE_ACTION_OPTIONS + KDRAMA_OPTIONS).distinct()
        }
        BulkReviewTab.MOVIES -> MOVIES_OPTIONS
        BulkReviewTab.MANGA -> MANGA_OPTIONS
        BulkReviewTab.MANHWA -> MANHWA_OPTIONS
        BulkReviewTab.ALL,
        BulkReviewTab.NEEDS_CHECK,
        BulkReviewTab.ALREADY_ADDED -> ALL_OPTIONS
    }

    private val RECAP_REGEX = Regex("(?i)\\b(recap|summary|digest|compilation|soushuuhen|sōshūhen)\\b|総集編")
    private val BTS_REGEX = Regex("(?i)\\b(behind the scenes|making of|featurette|making-of|production diary)\\b")
    private val INTERVIEW_REGEX = Regex("(?i)\\b(interview|talk show|press conference|roundtable)\\b")
    private val VARIETY_REGEX = Regex("(?i)\\b(variety|reunion|cast special|after talk)\\b")
    private val DOC_REGEX = Regex("(?i)\\b(documentary|docuseries)\\b")
    private val PROMO_REGEX = Regex("(?i)\\b(promo|trailer|teaser|pv)\\b")
    private val FANBOOK_REGEX = Regex("(?i)\\b(fanbook|artbook|databook|guidebook|character book)\\b")
    private val SHORT_REGEX = Regex("(?i)\\b(webisode|short film|mini-episode|chibi|mini)\\b")

    /** Classifies any BulkScannedItem into its honest content-rule bucket without mutating the item. */
    fun classify(item: BulkScannedItem): BulkContentCategory {
        // Explicit rule tag set by delta fetches takes precedence
        item.contentRuleTag?.let { raw ->
            BulkContentCategory.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }?.let { return it }
        }
        val summary = item.selectedCandidate?.summary
        val fmt = summary?.providerFormat?.uppercase(Locale.ROOT).orEmpty()
        val title = (summary?.title ?: item.cleanTitle)
        val mediaKind = item.mediaKind

        return when {
            RECAP_REGEX.containsMatchIn(title) -> {
                if (mediaKind == com.example.ui.components.SmartDraftMediaKind.MOVIE) {
                    BulkContentCategory.COMPILATION_FILMS
                } else BulkContentCategory.RECAP
            }
            fmt == "MUSIC" -> BulkContentCategory.MUSIC
            fmt == "TV_SHORT" -> BulkContentCategory.TV_SHORT
            fmt == "OVA" || fmt == "OAD" -> BulkContentCategory.OVA
            fmt == "ONA" -> BulkContentCategory.ONA
            fmt == "SPECIAL" -> BulkContentCategory.SPECIAL
            fmt == "ONE_SHOT" -> BulkContentCategory.ONE_SHOT
            fmt == "NOVEL" -> BulkContentCategory.LIGHT_NOVEL
            FANBOOK_REGEX.containsMatchIn(title) -> BulkContentCategory.FANBOOKS_ARTBOOKS
            PROMO_REGEX.containsMatchIn(title) && mediaKind.isReading -> BulkContentCategory.PROMOS_TRAILERS
            DOC_REGEX.containsMatchIn(title) -> BulkContentCategory.DOCUMENTARIES
            BTS_REGEX.containsMatchIn(title) -> BulkContentCategory.BTS_MAKING_OF
            INTERVIEW_REGEX.containsMatchIn(title) -> BulkContentCategory.INTERVIEWS_TALK
            VARIETY_REGEX.containsMatchIn(title) -> BulkContentCategory.VARIETY_REUNIONS
            SHORT_REGEX.containsMatchIn(title) -> {
                if (mediaKind == com.example.ui.components.SmartDraftMediaKind.MOVIE) {
                    BulkContentCategory.SHORTS
                } else BulkContentCategory.WEBISODES_SHORTS
            }
            mediaKind == com.example.ui.components.SmartDraftMediaKind.MOVIE || fmt == "MOVIE" -> BulkContentCategory.MAIN_MOVIES
            else -> BulkContentCategory.MAIN_SERIES
        }
    }

    /** Returns true when an item should be visible under active content rules (never drops unresolved/Already Added items). */
    fun matchesRules(item: BulkScannedItem, state: BulkContentRuleState): Boolean {
        if (item.bucket == BulkMatchBucket.ALREADY_ADDED ||
            item.bucket == BulkMatchBucket.NOT_FOUND ||
            item.bucket == BulkMatchBucket.FAILED
        ) {
            return true
        }
        val cat = classify(item)
        return state.isEnabled(cat)
    }

    /**
     * Ultra-minimal bottom toast copy reporting series/franchise count (NEVER total episode spam).
     */
    fun formatDeltaToast(category: BulkContentCategory, updatedSeriesCount: Int): String = when {
        updatedSeriesCount <= 0 && category == BulkContentCategory.FILLERS ->
            "No mapped fillers found in current list"
        updatedSeriesCount <= 0 ->
            "No ${category.label.lowercase(Locale.ROOT)} found in current list"
        updatedSeriesCount == 1 ->
            "${category.label} added · 1 series"
        else ->
            "${category.label} added · $updatedSeriesCount series"
    }
}
