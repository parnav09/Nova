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
    val studio: String = ""
)

data class UnifiedCastMember(
    val name: String,
    val role: String,
    val imageUrl: String? = null
)

data class UnifiedRelation(
    val relationType: String, // "SEQUEL", "PREQUEL", "ADAPTATION", "SIDE_STORY", "PARENT", etc.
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
    val relations: List<UnifiedRelation> = emptyList()
)

sealed class ProviderResult<out T> {
    data class Success<T>(val data: T, val fromCache: Boolean = false) : ProviderResult<T>()
    data class Error(val category: String, val message: String, val code: Int = 0) : ProviderResult<Nothing>()
}
