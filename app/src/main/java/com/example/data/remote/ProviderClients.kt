package com.example.data.remote

import com.example.BuildConfig
import com.example.domain.NovaTextUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Gentle client-side rate limiter (Blueprint 4.7, D-13).
 */
class ProviderRateLimiter(private val minIntervalMs: Long) {
    private val mutex = Mutex()
    private var lastCallMs = 0L

    suspend fun awaitSlot() {
        mutex.withLock {
            val now = System.currentTimeMillis()
            val wait = minIntervalMs - (now - lastCallMs)
            if (wait > 0) delay(wait)
            lastCallMs = System.currentTimeMillis()
        }
    }
}

/**
 * Live AniList GraphQL client (public, NO API key needed!).
 * Powers anime & manga discovery, search, details, relations, and airing schedules.
 */
class AniListClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    private val endpoint = "https://graphql.anilist.co"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val rateLimiter = ProviderRateLimiter(680L) // Respect ~90 req/min softly

    suspend fun fetchDiscovery(
        mediaType: String, // "ANIME" or "MANGA"
        sort: String = "TRENDING_DESC",
        status: String? = null,
        page: Int = 1,
        perPage: Int = 20
    ): ProviderResult<List<UnifiedMediaSummary>> {
        val statusClause = if (status != null) ", status: $status" else ""
        val query = """
            query (${"$"}page: Int, ${"$"}perPage: Int) {
              Page(page: ${"$"}page, perPage: ${"$"}perPage) {
                media(type: $mediaType, sort: [$sort], isAdult: false$statusClause) {
                  id
                  type
                  format
                  title { romaji english native }
                  coverImage { large extraLarge color }
                  bannerImage
                  averageScore
                  episodes
                  chapters
                  duration
                  status
                  countryOfOrigin
                  genres
                  description(asHtml: false)
                  startDate { year month day }
                  nextAiringEpisode { airingAt episode }
                  studios(isMain: true) { nodes { name } }
                }
              }
            }
        """.trimIndent()
        val variables = JSONObject().apply {
            put("page", page)
            put("perPage", perPage)
        }
        return executeGraphQl(query, variables) { data ->
            val media = data.optJSONObject("Page")?.optJSONArray("media") ?: JSONArray()
            parseMediaList(media)
        }
    }

    suspend fun search(
        queryText: String,
        mediaType: String? = null, // null searches both anime & manga
        page: Int = 1,
        perPage: Int = 20
    ): ProviderResult<List<UnifiedMediaSummary>> {
        val typeFilter = if (mediaType != null) ", type: $mediaType" else ""
        val query = """
            query (${"$"}search: String, ${"$"}page: Int, ${"$"}perPage: Int) {
              Page(page: ${"$"}page, perPage: ${"$"}perPage) {
                media(search: ${"$"}search, sort: [SEARCH_MATCH, POPULARITY_DESC], isAdult: false$typeFilter) {
                  id
                  type
                  format
                  title { romaji english native }
                  coverImage { large extraLarge color }
                  bannerImage
                  averageScore
                  episodes
                  chapters
                  duration
                  status
                  countryOfOrigin
                  genres
                  description(asHtml: false)
                  startDate { year month day }
                  nextAiringEpisode { airingAt episode }
                  studios(isMain: true) { nodes { name } }
                }
              }
            }
        """.trimIndent()
        val variables = JSONObject().apply {
            put("search", queryText.trim())
            put("page", page)
            put("perPage", perPage)
        }
        return executeGraphQl(query, variables) { data ->
            val media = data.optJSONObject("Page")?.optJSONArray("media") ?: JSONArray()
            parseMediaList(media)
        }
    }

    suspend fun fetchDetails(providerId: String): ProviderResult<UnifiedMediaDetails> {
        val idInt = providerId.toIntOrNull()
            ?: return ProviderResult.Error("anomaly", "Invalid AniList ID")
        val query = """
            query (${"$"}id: Int) {
              Media(id: ${"$"}id) {
                id
                type
                format
                title { romaji english native }
                coverImage { large extraLarge color }
                bannerImage
                averageScore
                episodes
                chapters
                duration
                status
                countryOfOrigin
                genres
                description(asHtml: false)
                startDate { year month day }
                nextAiringEpisode { airingAt episode }
                studios(isMain: true) { nodes { name } }
                characters(sort: [ROLE, FAVOURITES_DESC], perPage: 10) {
                  edges {
                    role
                    node {
                      name { full }
                      image { medium }
                    }
                  }
                }
                relations {
                  edges {
                    relationType(version: 2)
                    node {
                      id
                      type
                      format
                      title { romaji english native }
                      coverImage { large extraLarge color }
                      averageScore
                      episodes
                      chapters
                      duration
                      status
                      countryOfOrigin
                      genres
                      startDate { year month day }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val variables = JSONObject().apply { put("id", idInt) }
        return executeGraphQl(query, variables) { data ->
            val m = data.optJSONObject("Media")
                ?: throw IllegalStateException("Media not found")
            val summary = parseMediaItem(m)
            val fullSynopsis = NovaTextUtils.sanitizePlainText(m.optString("description", ""))
            val airedCount = m.optJSONObject("nextAiringEpisode")
                ?.optInt("episode", 0)
                ?.takeIf { it > 1 }
                ?.minus(1)
                ?: if (summary.airingStatus == "finished") summary.totalEpisodes else null

            val cast = mutableListOf<UnifiedCastMember>()
            m.optJSONObject("characters")?.optJSONArray("edges")?.let { edges ->
                for (i in 0 until edges.length()) {
                    val edge = edges.optJSONObject(i) ?: continue
                    val node = edge.optJSONObject("node") ?: continue
                    val name = node.optJSONObject("name")?.optString("full", "").orEmpty()
                    if (name.isBlank()) continue
                    cast.add(
                        UnifiedCastMember(
                            name = name,
                            role = edge.optString("role", "CAST").lowercase().replaceFirstChar { it.uppercase() },
                            imageUrl = node.optJSONObject("image")?.optString("medium")?.takeIf { it.isNotBlank() }
                        )
                    )
                }
            }

            val relations = mutableListOf<UnifiedRelation>()
            m.optJSONObject("relations")?.optJSONArray("edges")?.let { edges ->
                for (i in 0 until edges.length()) {
                    val edge = edges.optJSONObject(i) ?: continue
                    val relType = edge.optString("relationType", "OTHER")
                    if (relType == "CHARACTER" || relType == "OTHER") continue
                    val node = edge.optJSONObject("node") ?: continue
                    relations.add(UnifiedRelation(relType, parseMediaItem(node)))
                }
            }

            UnifiedMediaDetails(
                summary = summary,
                hook = NovaTextUtils.buildHook(fullSynopsis),
                fullSynopsis = fullSynopsis,
                airedCount = airedCount,
                cast = cast,
                relations = relations
            )
        }
    }

    private suspend fun <T> executeGraphQl(
        query: String,
        variables: JSONObject,
        parser: (JSONObject) -> T
    ): ProviderResult<T> = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("query", query)
            put("variables", variables)
        }.toString()

        val backoff = longArrayOf(0L, 1000L, 2000L, 4000L)
        var lastError: ProviderResult.Error? = null

        for (attempt in backoff.indices) {
            if (backoff[attempt] > 0) delay(backoff[attempt])
            rateLimiter.awaitSlot()
            try {
                val request = Request.Builder()
                    .url(endpoint)
                    .post(payload.toRequestBody(jsonMediaType))
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    val code = response.code
                    if (code == 429) {
                        val retryAfter = response.header("Retry-After")?.toLongOrNull() ?: 2L
                        lastError = ProviderResult.Error("api_limit", "AniList rate limit reached", code)
                        delay((retryAfter * 1000L).coerceAtMost(5000L))
                        return@use
                    }
                    if (!response.isSuccessful) {
                        lastError = ProviderResult.Error("sync", "AniList HTTP $code", code)
                        return@use
                    }
                    val body = response.body?.string().orEmpty()
                    val root = JSONObject(body)
                    val data = root.optJSONObject("data")
                        ?: return@withContext ProviderResult.Error("anomaly", "Empty AniList response", code)
                    return@withContext ProviderResult.Success(parser(data))
                }
            } catch (io: IOException) {
                lastError = ProviderResult.Error("network", "Offline or timeout reaching AniList")
                if (attempt >= 1) break // Fast fail on real offline for 3s first-paint rule
            } catch (t: Throwable) {
                return@withContext ProviderResult.Error("anomaly", t.message ?: "Parse error")
            }
        }
        lastError ?: ProviderResult.Error("network", "Unable to reach AniList")
    }

    private fun parseMediaList(array: JSONArray): List<UnifiedMediaSummary> {
        val list = mutableListOf<UnifiedMediaSummary>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            list.add(parseMediaItem(obj))
        }
        return list
    }

    private fun parseMediaItem(m: JSONObject): UnifiedMediaSummary {
        val titleObj = m.optJSONObject("title")
        val english = titleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }
        val romaji = titleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }
        val native = titleObj?.optString("native")?.takeIf { it.isNotBlank() && it != "null" }
        val displayTitle = english ?: romaji ?: native ?: "Untitled"
        val alts = listOfNotNull(romaji, native, english).filter { it != displayTitle }.distinct()

        val typeStr = m.optString("type", "ANIME").uppercase()
        val formatStr = m.optString("format", "").uppercase()
        val mediaType = when {
            typeStr == "MANGA" -> "manga"
            formatStr == "MOVIE" -> "movie"
            else -> "anime"
        }

        val statusRaw = m.optString("status", "UNKNOWN").uppercase()
        val airingStatus = when (statusRaw) {
            "RELEASING" -> "airing"
            "FINISHED" -> "finished"
            "NOT_YET_RELEASED" -> "upcoming"
            "HIATUS" -> "hiatus"
            else -> "unknown"
        }

        val coverObj = m.optJSONObject("coverImage")
        val posterUrl = coverObj?.optString("extraLarge")?.takeIf { it.isNotBlank() && it != "null" }
            ?: coverObj?.optString("large")?.takeIf { it.isNotBlank() && it != "null" }
        val accentHex = coverObj?.optString("color")?.takeIf { it.isNotBlank() && it != "null" }
        val bannerUrl = m.optString("bannerImage").takeIf { it.isNotBlank() && it != "null" }

        val scoreRaw = if (m.isNull("averageScore")) null else m.optInt("averageScore") / 10f
        val episodes = if (m.isNull("episodes")) null else m.optInt("episodes").takeIf { it > 0 }
        val chapters = if (m.isNull("chapters")) null else m.optInt("chapters").takeIf { it > 0 }
        val duration = if (m.isNull("duration")) null else m.optInt("duration").takeIf { it > 0 }

        val genres = mutableListOf<String>()
        m.optJSONArray("genres")?.let { arr ->
            for (g in 0 until arr.length()) arr.optString(g).takeIf { it.isNotBlank() }?.let(genres::add)
        }

        val startObj = m.optJSONObject("startDate")
        val releaseDate = if (startObj != null && !startObj.isNull("year")) {
            val y = startObj.optInt("year")
            val mo = startObj.optInt("month", 0)
            val d = startObj.optInt("day", 0)
            if (mo > 0 && d > 0) String.format("%04d-%02d-%02d", y, mo, d) else y.toString()
        } else ""

        val nextObj = m.optJSONObject("nextAiringEpisode")
        val nextAtMs = if (nextObj != null && !nextObj.isNull("airingAt")) nextObj.optLong("airingAt") * 1000L else null
        val nextEp = if (nextObj != null && !nextObj.isNull("episode")) nextObj.optInt("episode") else null

        val studio = m.optJSONObject("studios")
            ?.optJSONArray("nodes")
            ?.optJSONObject(0)
            ?.optString("name")
            ?.takeIf { it.isNotBlank() && it != "null" }
            .orEmpty()

        return UnifiedMediaSummary(
            source = "anilist",
            providerId = m.optInt("id").toString(),
            mediaType = mediaType,
            title = NovaTextUtils.sanitizePlainText(displayTitle),
            altTitles = alts,
            posterUrl = posterUrl,
            backdropUrl = bannerUrl ?: posterUrl,
            accentHex = accentHex,
            publicRating = scoreRaw,
            totalEpisodes = episodes,
            totalChapters = chapters,
            runtimeMin = duration,
            providerFormat = formatStr,
            originCountry = m.optString("countryOfOrigin", "").takeIf { it != "null" },
            genres = genres,
            airingStatus = airingStatus,
            isOngoing = airingStatus == "airing",
            releaseDate = releaseDate,
            nextAiringAtUtcMs = nextAtMs,
            nextAiringEp = nextEp,
            synopsis = NovaTextUtils.sanitizePlainText(m.optString("description", "")),
            studio = studio
        )
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .build()
    }
}

/**
 * Optional TMDB REST v3 client reading TMDB_API_KEY from BuildConfig (via Secrets panel / .env).
 * Gracefully reports isConfigured = false when absent (zero crash, zero fake stubs).
 */
class TmdbClient(
    private val httpClient: OkHttpClient = AniListClient.defaultHttpClient()
) {
    private val apiKey: String
        get() = runCatching { BuildConfig.TMDB_API_KEY.trim() }.getOrDefault("")

    val isConfigured: Boolean
        get() = apiKey.isNotEmpty() && !apiKey.startsWith("MY_")

    private val baseUrl = "https://api.themoviedb.org/3"
    private val rateLimiter = ProviderRateLimiter(300L)

    private fun imageUrl(path: String?, width: Int): String? {
        if (path.isNullOrBlank() || path == "null") return null
        val safeW = when {
            width <= 185 -> "w185"
            width <= 342 -> "w342"
            width <= 500 -> "w500"
            else -> "w780"
        }
        return "https://image.tmdb.org/t/p/$safeW$path"
    }

    suspend fun fetchTrending(type: String, posterWidth: Int = 342): ProviderResult<List<UnifiedMediaSummary>> {
        if (!isConfigured) return ProviderResult.Success(emptyList())
        val endpoint = if (type == "movie") "/trending/movie/week" else "/trending/tv/week"
        return fetchList("$baseUrl$endpoint?api_key=$apiKey&language=en-US", type, posterWidth)
    }

    suspend fun search(query: String, posterWidth: Int = 342): ProviderResult<List<UnifiedMediaSummary>> {
        if (!isConfigured) return ProviderResult.Success(emptyList())
        val encoded = withContext(Dispatchers.IO) { URLEncoder.encode(query.trim(), "UTF-8") }
        return fetchList("$baseUrl/search/multi?api_key=$apiKey&language=en-US&include_adult=false&query=$encoded", null, posterWidth)
    }

    suspend fun fetchDetails(providerId: String, mediaType: String, posterWidth: Int = 500): ProviderResult<UnifiedMediaDetails> =
        withContext(Dispatchers.IO) {
            if (!isConfigured) return@withContext ProviderResult.Error("source", "TMDB key not configured")
            val pathType = if (mediaType == "movie") "movie" else "tv"
            rateLimiter.awaitSlot()
            try {
                val request = Request.Builder()
                    .url("$baseUrl/$pathType/$providerId?api_key=$apiKey&language=en-US&append_to_response=credits")
                    .build()
                httpClient.newCall(request).execute().use { res ->
                    if (!res.isSuccessful) return@withContext ProviderResult.Error("sync", "TMDB HTTP ${res.code}", res.code)
                    val o = JSONObject(res.body?.string().orEmpty())
                    val isMovie = pathType == "movie"
                    val title = if (isMovie) o.optString("title") else o.optString("name")
                    val fullSynopsis = NovaTextUtils.sanitizePlainText(o.optString("overview", ""))
                    val runtime = if (isMovie) {
                        o.optInt("runtime", 0).takeIf { it > 0 }
                    } else {
                        o.optJSONArray("episode_run_time")?.optInt(0)?.takeIf { it > 0 }
                    }
                    val country = if (isMovie) {
                        o.optJSONArray("production_countries")?.optJSONObject(0)?.optString("iso_3166_1")
                    } else {
                        o.optJSONArray("origin_country")?.optString(0)
                    }
                    val network = o.optJSONArray("networks")?.optJSONObject(0)?.optString("name").orEmpty()
                    val genres = mutableListOf<String>()
                    o.optJSONArray("genres")?.let { arr ->
                        for (i in 0 until arr.length()) arr.optJSONObject(i)?.optString("name")?.let(genres::add)
                    }
                    val cast = mutableListOf<UnifiedCastMember>()
                    o.optJSONObject("credits")?.optJSONArray("cast")?.let { arr ->
                        for (i in 0 until arr.length().coerceAtMost(10)) {
                            val c = arr.optJSONObject(i) ?: continue
                            cast.add(
                                UnifiedCastMember(
                                    name = c.optString("name", ""),
                                    role = c.optString("character", ""),
                                    imageUrl = imageUrl(c.optString("profile_path"), 185)
                                )
                            )
                        }
                    }
                    val summary = UnifiedMediaSummary(
                        source = "tmdb",
                        providerId = providerId,
                        mediaType = if (isMovie) "movie" else "series",
                        title = NovaTextUtils.sanitizePlainText(title),
                        posterUrl = imageUrl(o.optString("poster_path"), posterWidth),
                        backdropUrl = imageUrl(o.optString("backdrop_path"), 780),
                        publicRating = o.optDouble("vote_average", 0.0).toFloat().takeIf { it > 0f },
                        totalEpisodes = if (isMovie) 1 else o.optInt("number_of_episodes", 0).takeIf { it > 0 },
                        runtimeMin = runtime,
                        originCountry = country,
                        genres = genres,
                        airingStatus = if (o.optString("status") == "Returning Series") "airing" else "finished",
                        isOngoing = o.optString("status") == "Returning Series",
                        releaseDate = if (isMovie) o.optString("release_date") else o.optString("first_air_date"),
                        synopsis = fullSynopsis
                    )
                    ProviderResult.Success(
                        UnifiedMediaDetails(
                            summary = summary,
                            hook = NovaTextUtils.buildHook(fullSynopsis),
                            fullSynopsis = fullSynopsis,
                            network = network,
                            totalSeasons = if (isMovie) null else o.optInt("number_of_seasons", 0).takeIf { it > 0 },
                            cast = cast
                        )
                    )
                }
            } catch (io: IOException) {
                ProviderResult.Error("network", "Offline or timeout reaching TMDB")
            } catch (t: Throwable) {
                ProviderResult.Error("anomaly", t.message ?: "TMDB error")
            }
        }

    private suspend fun fetchList(url: String, forcedType: String?, posterWidth: Int): ProviderResult<List<UnifiedMediaSummary>> =
        withContext(Dispatchers.IO) {
            rateLimiter.awaitSlot()
            try {
                val request = Request.Builder().url(url).build()
                httpClient.newCall(request).execute().use { res ->
                    if (!res.isSuccessful) return@withContext ProviderResult.Error("sync", "TMDB HTTP ${res.code}", res.code)
                    val root = JSONObject(res.body?.string().orEmpty())
                    val results = root.optJSONArray("results") ?: JSONArray()
                    val list = mutableListOf<UnifiedMediaSummary>()
                    for (i in 0 until results.length()) {
                        val o = results.optJSONObject(i) ?: continue
                        val rawType = forcedType ?: o.optString("media_type", "movie")
                        if (rawType != "movie" && rawType != "tv" && rawType != "series") continue
                        val isMovie = rawType == "movie"
                        val origin = o.optJSONArray("origin_country")?.optString(0).orEmpty()
                        val genreIds = mutableListOf<Int>()
                        o.optJSONArray("genre_ids")?.let { g ->
                            for (j in 0 until g.length()) genreIds.add(g.optInt(j))
                        }
                        // Blueprint 10.5: anime-origin TV titles routed to AniList so no duplicates exist
                        if (!isMovie && origin == "JP" && 16 in genreIds) continue
                        val title = if (isMovie) o.optString("title") else o.optString("name")
                        if (title.isBlank()) continue
                        list.add(
                            UnifiedMediaSummary(
                                source = "tmdb",
                                providerId = o.optInt("id").toString(),
                                mediaType = if (isMovie) "movie" else "series",
                                title = NovaTextUtils.sanitizePlainText(title),
                                posterUrl = imageUrl(o.optString("poster_path"), posterWidth),
                                backdropUrl = imageUrl(o.optString("backdrop_path"), 780),
                                publicRating = o.optDouble("vote_average", 0.0).toFloat().takeIf { it > 0f },
                                originCountry = origin.takeIf { it.isNotBlank() },
                                releaseDate = if (isMovie) o.optString("release_date") else o.optString("first_air_date"),
                                synopsis = NovaTextUtils.sanitizePlainText(o.optString("overview", ""))
                            )
                        )
                    }
                    ProviderResult.Success(list)
                }
            } catch (io: IOException) {
                ProviderResult.Error("network", "Offline or timeout reaching TMDB")
            } catch (t: Throwable) {
                ProviderResult.Error("anomaly", t.message ?: "TMDB error")
            }
        }
}
