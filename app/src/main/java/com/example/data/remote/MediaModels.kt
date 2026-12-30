package com.example.data.remote

/**
 * Shared provider-agnostic models (Blueprint 4.7).
 * Screens never know whether data arrived from AniList or TMDB.
 */
data class UnifiedMediaSummary(
    val source: String, // "anilist", "tmdb"
    val providerId: String,
    val mediaType: String, // "anime", "manga", "series", "movie"
    val title: String,
    val altTitles: List<String> = emptyList(),
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val accentHex: String? = null,
    val publicRating: Float? = null, // 0..10 scale
    val totalEpisodes: Int? = null,
    val totalChapters: Int? = null,
    val totalVolumes: Int? = null,
    val runtimeMin: Int? = null,
    val providerFormat: String? = null,
    val originCountry: String? = null,
    val genres: List<String> = emptyList(),
    val airingStatus: String = "unknown", // "airing", "finished", "upcoming", "hiatus", "unknown"
    val isOngoing: Boolean = false,
    val releaseDate: String = "",
    val nextAiringAtUtcMs: Long? = null,
    val nextAiringEp: Int? = null,
    val synopsis: String = "",
    val studio: String = "",
    val seasonNumber: Int? = null,
    val seasonCount: Int? = null,
    val isMultiSeason: Boolean = false,
    val franchiseKey: String? = null,
    val englishTitle: String? = null,
    val romajiTitle: String? = null,
    val popularity: Double? = null,
    val voteCount: Int? = null,
    val belongsToCollectionId: String? = null,
    val collectionName: String? = null,
    val productionCompanyIds: Set<Int> = emptySet(),
    val releaseStatusLabel: String? = null, // e.g., "SCHEDULED", "IN PRODUCTION", "POST PRODUCTION", "ANNOUNCED", "RUMORED"
    val relationHints: List<UnifiedRelationHint> = emptyList()
)

/**
 * Lightweight franchise link captured directly inside Stage 1 search responses
 * (zero extra API calls; used by isolated Bulk Import stacking).
 */
data class UnifiedRelationHint(
    val relationType: String,
    val targetSource: String,
    val targetProviderId: String,
    val targetFormat: String? = null,
    val targetMediaType: String = "",
    val targetTitle: String = "",
    val targetStatus: String = "unknown"
)

data class UnifiedSeasonInfo(
    val seasonNumber: Int,
    val title: String,
    val episodeCount: Int? = null,
    val providerId: String = "",
    val source: String = "anilist",
    val airingStatus: String = "unknown",
    val posterUrl: String? = null,
    val year: String = "",
    val isUpcoming: Boolean = false,
    val isCurrent: Boolean = false,
    val summary: UnifiedMediaSummary? = null,
    val partNumber: Int? = null,
    val label: String = if (partNumber != null && partNumber >= 2) "S$seasonNumber P$partNumber" else "S$seasonNumber",
    val airDate: String = "",
    val nextAiringAtUtcMs: Long? = null,
    val courNumber: Int? = null,
    val announcedTotalCours: Int? = null,
    val plannedReleaseLabel: String? = null,
    val episodeCountStatus: String? = null,
    val verifiedAiredCount: Int? = null,
    val scheduledUpcomingCount: Int? = null,
    val releaseEligibilityState: String? = null,
    val partGroupLabel: String? = null // e.g., "Vol. 1 / Vol. 2" from lazy Stage 2 TMDB episode_groups
)

data class UnifiedSection(
    val id: String,
    val title: String,
    val meta: String,
    val items: List<UnifiedMediaSummary>
)

data class UnifiedCastMember(
    val name: String,
    val role: String,
    val imageUrl: String? = null,
    val id: String = "", // Stable provider person/character id when available
    val secondaryLabel: String = "", // e.g. Japanese voice actor name or episode count ("12 eps")
    val roleCategory: String = "CAST", // "MAIN", "SUPPORTING", "CAST"
    val order: Int = Int.MAX_VALUE
)

data class UnifiedRelation(
    val relationType: String, // "SEQUEL", "PREQUEL", "ADAPTATION", "SIDE_STORY", "PARENT", "OVA", "OAD", "ONA", "SPECIAL", "RECAP", "MOVIE", "SPIN_OFF", "ALTERNATIVE", etc.
    val summary: UnifiedMediaSummary
)

data class UnifiedMediaDetails(
    val summary: UnifiedMediaSummary,
    val hook: String,
    val fullSynopsis: String,
    val network: String = "",
    val totalSeasons: Int? = null,
    val airedCount: Int? = null,
    val cast: List<UnifiedCastMember> = emptyList(),
    val relations: List<UnifiedRelation> = emptyList(),
    val seasons: List<UnifiedSeasonInfo> = emptyList(),
    val extras: List<UnifiedRelation> = emptyList(),
    val belongsToCollectionId: String? = null,
    val productionCompanyIds: Set<Int> = emptySet(),
    val releaseStatusLabel: String? = null,
    val castFetchedComplete: Boolean = false
)

sealed class ProviderResult<out T> {
    data class Success<T>(val data: T, val fromCache: Boolean = false) : ProviderResult<T>()
    data class Error(val category: String, val message: String, val code: Int = 0) : ProviderResult<Nothing>()
}
