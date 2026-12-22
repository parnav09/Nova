package com.example.data.remote

import android.util.Log
import com.example.BuildConfig
import com.example.domain.CanonicalMediaMatcher
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.FranchiseGraphEdge
import com.example.domain.FranchiseGraphNode
import com.example.domain.FranchiseSeasonEngine
import com.example.domain.FranchiseTimelineResolver
import com.example.domain.NovaTextUtils
import com.example.domain.TmdbEndpoints
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Suspends until an OkHttp call completes, immediately cancelling the underlying socket
 * when the coroutine is cancelled (essential for continuous search typing).
 */
internal suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation {
        runCatching { cancel() }
    }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isCancelled) {
                response.close()
            } else {
                cont.resume(response)
            }
        }
    })
}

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
 * Powers anime & manga discovery, search, details, relations, multi-season chains, and airing schedules.
 */
class AniListClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    private val endpoint = "https://graphql.anilist.co"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val rateLimiter = ProviderRateLimiter(420L) // Respect ~90 req/min while keeping rails snappy
    private val franchiseNodeCache = ConcurrentHashMap<Int, FranchiseGraphNode>()
    private val etagBodyCache: MutableMap<String, Pair<String, String>> = java.util.Collections.synchronizedMap(
        object : java.util.LinkedHashMap<String, Pair<String, String>>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, String>>?): Boolean =
                size > 180
        }
    )
    private val negativeCache = ConcurrentHashMap<String, Long>() // cacheKey -> expiresAtMs
    private val proxyConsecutiveFailures = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile private var cooldownUntilMs: Long = 0L
    @Volatile private var proxyBypassUntilMs: Long = 0L

    fun isCoolingDown(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs < cooldownUntilMs

    fun cooldownRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Long =
        ((cooldownUntilMs - nowMs).coerceAtLeast(0L) + 999L) / 1000L

    fun clearCooldown() {
        cooldownUntilMs = 0L
    }

    suspend fun fetchDiscovery(
        mediaType: String, // "ANIME" or "MANGA"
        sort: String = "TRENDING_DESC",
        status: String? = null,
        formats: List<String>? = null,
        countryOfOrigin: String? = null,
        genres: List<String>? = null,
        page: Int = 1,
        perPage: Int = 20
    ): ProviderResult<List<UnifiedMediaSummary>> {
        val statusClause = if (status != null) ", status: $status" else ""
        val formatClause = if (!formats.isNullOrEmpty()) ", format_in: [${formats.joinToString(", ")}]" else ""
        val countryClause = if (!countryOfOrigin.isNullOrBlank()) ", countryOfOrigin: \"$countryOfOrigin\"" else ""
        val genreClause = if (!genres.isNullOrEmpty()) {
            ", genre_in: [${genres.joinToString(", ") { "\"$it\"" }}]"
        } else ""
        val query = """
            query (${"$"}page: Int, ${"$"}perPage: Int) {
              Page(page: ${"$"}page, perPage: ${"$"}perPage) {
                media(type: $mediaType, sort: [$sort], isAdult: false$statusClause$formatClause$countryClause$genreClause) {
                  id
                  type
                  format
                  title { romaji english native }
                  synonyms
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
            annotateMultiSeason(parseMediaList(media))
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
                  synonyms
                  coverImage { large extraLarge color }
                  bannerImage
                  averageScore
                  popularity
                  favourites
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
            annotateMultiSeason(parseMediaList(media))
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
                synonyms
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
                      image { large medium }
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
                      synonyms
                      coverImage { large extraLarge color }
                      bannerImage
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
        val baseParsed = executeGraphQl(query, variables) { data ->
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
                            imageUrl = node.optJSONObject("image")?.let { img ->
                                img.optString("large").takeIf { it.isNotBlank() && it != "null" }
                                    ?: img.optString("medium").takeIf { it.isNotBlank() && it != "null" }
                            }
                        )
                    )
                }
            }

            val directEdges = mutableListOf<FranchiseGraphEdge>()
            val nonFranchiseRelations = mutableListOf<UnifiedRelation>()
            val initialPriorityFrontier = mutableListOf<Int>()
            val initialSideFrontier = mutableListOf<Int>()
            val seenIds = mutableSetOf(idInt)

            m.optJSONObject("relations")?.optJSONArray("edges")?.let { edges ->
                for (i in 0 until edges.length()) {
                    val edge = edges.optJSONObject(i) ?: continue
                    val relType = edge.optString("relationType", "OTHER").uppercase().trim()
                    if (relType == "CHARACTER" || relType == "OTHER") continue
                    val node = edge.optJSONObject("node") ?: continue
                    val relSummary = parseMediaItem(node)
                    val targetId = relSummary.providerId.toIntOrNull()
                    val targetKey = CanonicalMediaMatcher.canonicalKey(relSummary.source, relSummary.providerId)

                    if (relType in FranchiseTimelineResolver.TRAVERSED_RELATIONS &&
                        FranchiseTimelineResolver.isValidTimelineEntry(relSummary)
                    ) {
                        directEdges.add(FranchiseGraphEdge(relType, targetKey, relSummary))
                        if (targetId != null && seenIds.add(targetId)) {
                            if (relType == "PREQUEL" || relType == "SEQUEL") {
                                initialPriorityFrontier.add(targetId)
                            } else {
                                initialSideFrontier.add(targetId)
                            }
                        }
                    } else if (relType in setOf("ADAPTATION", "PARENT", "SPIN_OFF")) {
                        nonFranchiseRelations.add(UnifiedRelation(relType, relSummary))
                    }
                }
            }
            val initialFrontier = initialPriorityFrontier + initialSideFrontier

            val rootNode = FranchiseGraphNode(summary = summary, edges = directEdges)
            BaseDetailPayload(
                summary = summary,
                fullSynopsis = fullSynopsis,
                airedCount = airedCount,
                cast = cast,
                rootNode = rootNode,
                initialFrontier = initialFrontier,
                nonFranchiseRelations = nonFranchiseRelations
            )
        }

        val payload = when (baseParsed) {
            is ProviderResult.Success -> baseParsed.data
            is ProviderResult.Error -> return baseParsed
        }

        // Cache root node and run suspend multi-hop BFS across PREQUEL/SEQUEL/SIDE_STORY links
        val rootKey = CanonicalMediaMatcher.canonicalKey(payload.summary.source, payload.summary.providerId)
        val graph = LinkedHashMap<String, FranchiseGraphNode>()
        franchiseNodeCache[idInt] = payload.rootNode
        graph[rootKey] = payload.rootNode

        if (payload.summary.mediaType == "anime" ||
            (payload.summary.mediaType == "movie" && payload.summary.source == "anilist")
        ) {
            val maxNodes = 36
            val maxDepth = 10
            val discoveredIds = mutableSetOf(idInt)
            val pendingBfsNodes = ArrayDeque<Pair<Int, Int>>()
            payload.initialFrontier.forEach { targetId ->
                if (discoveredIds.add(targetId)) pendingBfsNodes.addLast(targetId to 1)
            }

            while (pendingBfsNodes.isNotEmpty() && graph.size < maxNodes) {
                val batch = mutableListOf<Pair<Int, Int>>()
                val uncachedIds = mutableListOf<Int>()
                while (pendingBfsNodes.isNotEmpty() && batch.size < 6 && (graph.size + batch.size) <= maxNodes) {
                    val item = pendingBfsNodes.removeFirst()
                    batch.add(item)
                    if (!franchiseNodeCache.containsKey(item.first)) {
                        uncachedIds.add(item.first)
                    }
                }
                if (uncachedIds.isNotEmpty()) {
                    val fetched = fetchFranchiseGraphNodesBatch(uncachedIds)
                    fetched.forEach { (id, node) -> franchiseNodeCache[id] = node }
                }

                for ((nodeId, depth) in batch) {
                    val cachedNode = franchiseNodeCache[nodeId] ?: continue
                    val nodeKey = CanonicalMediaMatcher.canonicalKey(cachedNode.summary.source, cachedNode.summary.providerId)
                    graph[nodeKey] = cachedNode

                    if (depth >= maxDepth) continue
                    for (edge in cachedNode.edges) {
                        val target = edge.targetSummary ?: continue
                        val nextId = target.providerId.toIntOrNull() ?: continue
                        if (edge.relationType in FranchiseTimelineResolver.TRAVERSED_RELATIONS &&
                            FranchiseTimelineResolver.isValidTimelineEntry(target) &&
                            discoveredIds.add(nextId) &&
                            discoveredIds.size <= maxNodes
                        ) {
                            // Always traverse PREQUEL/SEQUEL spine first so S1 is never starved by side stories
                            if (edge.relationType == "PREQUEL" || edge.relationType == "SEQUEL") {
                                pendingBfsNodes.addFirst(nextId to (depth + 1))
                            } else {
                                pendingBfsNodes.addLast(nextId to (depth + 1))
                            }
                        }
                    }
                }
            }
        }

        val resolvedTimeline = FranchiseTimelineResolver.resolve(
            currentSummary = payload.summary,
            graph = graph,
            directOtherRelations = payload.nonFranchiseRelations
        )
        val seasons = resolvedTimeline.seasons
        val harmonizedBase = resolvedTimeline.harmonizedCurrentSummary ?: payload.summary
        val enrichedSummary = if (seasons.size > 1) {
            harmonizedBase.copy(
                seasonCount = seasons.size,
                isMultiSeason = true,
                seasonNumber = seasons.firstOrNull { it.isCurrent }?.seasonNumber ?: harmonizedBase.seasonNumber
            )
        } else harmonizedBase

        return ProviderResult.Success(
            UnifiedMediaDetails(
                summary = enrichedSummary,
                hook = NovaTextUtils.buildHook(payload.fullSynopsis),
                fullSynopsis = payload.fullSynopsis,
                totalSeasons = seasons.size.takeIf { it > 1 },
                airedCount = payload.airedCount,
                cast = payload.cast,
                relations = if (resolvedTimeline.timeline.size > 1) resolvedTimeline.timeline else payload.nonFranchiseRelations,
                seasons = seasons,
                extras = resolvedTimeline.extras
            )
        )
    }

    private data class BaseDetailPayload(
        val summary: UnifiedMediaSummary,
        val fullSynopsis: String,
        val airedCount: Int?,
        val cast: List<UnifiedCastMember>,
        val rootNode: FranchiseGraphNode,
        val initialFrontier: List<Int>,
        val nonFranchiseRelations: List<UnifiedRelation>
    )

    /** Batched GraphQL query using aliases (m0, m1, ...) to fetch up to 6 franchise nodes per request. */
    private suspend fun fetchFranchiseGraphNodesBatch(ids: List<Int>): Map<Int, FranchiseGraphNode> {
        val uniqueIds = ids.distinct().take(6)
        if (uniqueIds.isEmpty()) return emptyMap()
        if (uniqueIds.size == 1) {
            val single = fetchFranchiseGraphNode(uniqueIds[0])
            return if (single != null) mapOf(uniqueIds[0] to single) else emptyMap()
        }
        val fields = uniqueIds.mapIndexed { idx, id ->
            """
            m$idx: Media(id: $id) {
              id
              type
              format
              title { romaji english native }
              synonyms
              coverImage { large extraLarge color }
              bannerImage
              averageScore
              episodes
              chapters
              duration
              status
              countryOfOrigin
              genres
              startDate { year month day }
              relations {
                edges {
                  relationType(version: 2)
                  node {
                    id
                    type
                    format
                    title { romaji english native }
                    synonyms
                    coverImage { large extraLarge color }
                    bannerImage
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
            """.trimIndent()
        }.joinToString("\n")
        val query = "query {\n$fields\n}"
        return when (val res = executeGraphQl(query, JSONObject()) { data ->
            val out = LinkedHashMap<Int, FranchiseGraphNode>()
            uniqueIds.forEachIndexed { idx, id ->
                val m = data.optJSONObject("m$idx") ?: return@forEachIndexed
                parseFranchiseGraphNode(m)?.let { out[id] = it }
            }
            out
        }) {
            is ProviderResult.Success -> res.data
            is ProviderResult.Error -> emptyMap()
        }
    }

    private fun parseFranchiseGraphNode(m: JSONObject): FranchiseGraphNode? {
        val nodeSummary = parseMediaItem(m)
        val edges = mutableListOf<FranchiseGraphEdge>()
        m.optJSONObject("relations")?.optJSONArray("edges")?.let { arr ->
            for (i in 0 until arr.length()) {
                val edge = arr.optJSONObject(i) ?: continue
                val relType = edge.optString("relationType", "OTHER").uppercase().trim()
                if (relType !in FranchiseTimelineResolver.TRAVERSED_RELATIONS) continue
                val relNode = edge.optJSONObject("node") ?: continue
                val relSummary = parseMediaItem(relNode)
                if (!FranchiseTimelineResolver.isValidTimelineEntry(relSummary)) continue
                edges.add(
                    FranchiseGraphEdge(
                        relationType = relType,
                        targetCanonicalKey = CanonicalMediaMatcher.canonicalKey(relSummary.source, relSummary.providerId),
                        targetSummary = relSummary
                    )
                )
            }
        }
        return FranchiseGraphNode(summary = nodeSummary, edges = edges)
    }

    /** Lightweight GraphQL query for single-node fallback franchise traversal (cached in memory per session). */
    private suspend fun fetchFranchiseGraphNode(idInt: Int): FranchiseGraphNode? {
        val query = """
            query (${"$"}id: Int) {
              Media(id: ${"$"}id) {
                id
                type
                format
                title { romaji english native }
                synonyms
                coverImage { large extraLarge color }
                bannerImage
                averageScore
                episodes
                chapters
                duration
                status
                countryOfOrigin
                genres
                startDate { year month day }
                relations {
                  edges {
                    relationType(version: 2)
                    node {
                      id
                      type
                      format
                      title { romaji english native }
                      synonyms
                      coverImage { large extraLarge color }
                      bannerImage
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
        return when (val res = executeGraphQl(query, variables) { data ->
            val m = data.optJSONObject("Media") ?: return@executeGraphQl null
            parseFranchiseGraphNode(m)
        }) {
            is ProviderResult.Success -> res.data
            is ProviderResult.Error -> null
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

        val now = System.currentTimeMillis()
        val cacheKey = EdgeQueryNormalizer.hashGraphQl(query, variables)
        negativeCache[cacheKey]?.let { expires ->
            if (now < expires) {
                return@withContext ProviderResult.Error("not_found", "Cached empty AniList response", 404)
            } else {
                negativeCache.remove(cacheKey)
            }
        }

        if (isCoolingDown(now)) {
            return@withContext ProviderResult.Error(
                "api_limit",
                "AniList resting (${cooldownRemainingSeconds(now)}s)",
                429
            )
        }

        val proxyUrl = TmdbEndpoints.aniListProxyUrl?.takeIf { now >= proxyBypassUntilMs }
        val activeUrl = proxyUrl ?: endpoint
        val useProxy = proxyUrl != null

        val backoff = longArrayOf(0L, 900L, 2000L)
        var lastError: ProviderResult.Error? = null

        for (attempt in backoff.indices) {
            if (backoff[attempt] > 0) delay(backoff[attempt])
            rateLimiter.awaitSlot()
            try {
                val targetUrl = if (attempt == 0 && useProxy) activeUrl else if (!useProxy) endpoint else endpoint
                val cachedEntry = if (targetUrl == proxyUrl) etagBodyCache[cacheKey] else null
                val request = Request.Builder()
                    .url(targetUrl)
                    .post(payload.toRequestBody(jsonMediaType))
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .apply {
                        if (targetUrl == proxyUrl) {
                            header("X-Nova-Cache-Key", cacheKey)
                            if (cachedEntry != null) header("If-None-Match", cachedEntry.first)
                        }
                    }
                    .build()
                httpClient.newCall(request).awaitResponse().use { response ->
                    val code = response.code
                    if (code == 304 && cachedEntry != null) {
                        proxyConsecutiveFailures.set(0)
                        return@withContext ProviderResult.Success(parser(JSONObject(cachedEntry.second)))
                    }
                    if (targetUrl == proxyUrl && (code == 404 || code == 405 || code == 501 || code in 502..504)) {
                        // Require 2 consecutive proxy failures (or explicit 404/405/501) before a short 60s bypass
                        val hardMissing = code == 404 || code == 405 || code == 501
                        val strikes = proxyConsecutiveFailures.incrementAndGet()
                        if (hardMissing || strikes >= 2) {
                            proxyBypassUntilMs = System.currentTimeMillis() + if (hardMissing) 5L * 60_000L else 60_000L
                            proxyConsecutiveFailures.set(0)
                        }
                        Log.d("NOVA_ANILIST", "Worker AniList proxy unavailable ($code, strikes=$strikes); falling back directly")
                        return@use
                    }
                    if (code == 429) {
                        val retryAfter = response.header("Retry-After")?.toLongOrNull() ?: 4L
                        val cooldownMs = (retryAfter * 1000L).coerceIn(3000L, 30000L)
                        cooldownUntilMs = System.currentTimeMillis() + cooldownMs
                        return@withContext ProviderResult.Error("api_limit", "AniList rate limit reached", code)
                    }
                    if (code == 404) {
                        negativeCache[cacheKey] = System.currentTimeMillis() + 180_000L
                        return@withContext ProviderResult.Error("not_found", "AniList entry not found", code)
                    }
                    if (!response.isSuccessful) {
                        lastError = ProviderResult.Error("sync", "AniList HTTP $code", code)
                        return@use
                    }
                    val body = response.body?.string().orEmpty()
                    val root = JSONObject(body)
                    val data = root.optJSONObject("data")
                        ?: return@withContext ProviderResult.Error("anomaly", "Empty AniList response", code)
                    if (targetUrl == proxyUrl) {
                        proxyConsecutiveFailures.set(0)
                        response.header("ETag")?.takeIf { it.isNotBlank() }?.let { etag ->
                            etagBodyCache[cacheKey] = etag to data.toString()
                        }
                    }
                    return@withContext ProviderResult.Success(parser(data))
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (io: IOException) {
                if (useProxy && attempt == 0) {
                    proxyBypassUntilMs = System.currentTimeMillis() + 2L * 60_000L
                    lastError = ProviderResult.Error("network", "Proxy timeout; retrying direct")
                    continue
                }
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
        val rawDisplay = english ?: romaji ?: native ?: "Untitled"
        val displayTitle = NovaTextUtils.sanitizePlainText(rawDisplay)
        val synonyms = mutableListOf<String>()
        m.optJSONArray("synonyms")?.let { arr ->
            for (s in 0 until arr.length()) {
                arr.optString(s)?.takeIf { it.isNotBlank() && it != "null" }?.let { synonyms.add(NovaTextUtils.sanitizePlainText(it)) }
            }
        }
        val alts = (listOfNotNull(romaji, native, english) + synonyms)
            .filter { it.isNotBlank() && it != rawDisplay }
            .distinct()

        val typeStr = if (m.isNull("type")) "" else m.optString("type", "").takeIf { !it.equals("null", ignoreCase = true) }.orEmpty().trim().uppercase()
        val formatStr = if (m.isNull("format")) "" else m.optString("format", "").takeIf { !it.equals("null", ignoreCase = true) }.orEmpty().trim().uppercase()
        val duration = if (m.isNull("duration")) null else m.optInt("duration").takeIf { it > 0 }
        val mediaType = ContentClassifierAndRuntimeResolver.resolveMediaType(
            source = "anilist",
            rawType = typeStr,
            rawFormat = formatStr,
            durationMin = duration
        )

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

        val seasonNum = if (mediaType == "anime" || mediaType == "series") {
            FranchiseSeasonEngine.extractSeasonNumber(displayTitle)
                ?: romaji?.let { FranchiseSeasonEngine.extractSeasonNumber(it) }
        } else null
        val franchiseKey = if (mediaType == "anime" || mediaType == "series") {
            FranchiseSeasonEngine.franchiseKey(displayTitle)
        } else null

        return UnifiedMediaSummary(
            source = "anilist",
            providerId = m.optInt("id").toString(),
            mediaType = mediaType,
            title = displayTitle,
            altTitles = alts,
            posterUrl = posterUrl,
            backdropUrl = bannerUrl ?: posterUrl,
            accentHex = accentHex,
            publicRating = scoreRaw,
            totalEpisodes = if (mediaType == "movie") 1 else episodes,
            totalChapters = if (mediaType == "manga") chapters else null,
            runtimeMin = duration,
            providerFormat = formatStr.ifBlank { if (mediaType == "movie") "MOVIE" else null },
            originCountry = m.optString("countryOfOrigin", "").takeIf { it != "null" },
            genres = genres,
            airingStatus = airingStatus,
            isOngoing = airingStatus == "airing",
            releaseDate = releaseDate,
            nextAiringAtUtcMs = nextAtMs,
            nextAiringEp = nextEp,
            synopsis = NovaTextUtils.sanitizePlainText(m.optString("description", "")),
            studio = studio,
            seasonNumber = seasonNum,
            seasonCount = null,
            isMultiSeason = seasonNum != null && seasonNum > 1,
            franchiseKey = franchiseKey,
            englishTitle = english?.let(NovaTextUtils::sanitizePlainText),
            romajiTitle = romaji?.let(NovaTextUtils::sanitizePlainText),
            popularity = if (m.isNull("popularity")) null else m.optDouble("popularity", 0.0).takeIf { it > 0.0 },
            voteCount = if (m.isNull("favourites")) null else m.optInt("favourites", 0).takeIf { it >= 0 }
        )
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        /**
         * Groups anime/series summaries by canonical franchise key to expose accurate
         * multi-season badges and season counts across rails and search results.
         */
        fun annotateMultiSeason(items: List<UnifiedMediaSummary>): List<UnifiedMediaSummary> {
            val grouped = items
                .filter { (it.mediaType == "anime" || it.mediaType == "series") && !it.franchiseKey.isNullOrBlank() }
                .groupBy { it.franchiseKey!! }
            return items.map { item ->
                val fKey = item.franchiseKey
                if (fKey.isNullOrBlank() || (item.mediaType != "anime" && item.mediaType != "series")) {
                    item
                } else {
                    val siblings = grouped[fKey].orEmpty().distinctBy { "${it.source}:${it.providerId}" }
                    val maxSeasonNum = siblings.mapNotNull { it.seasonNumber }.maxOrNull()
                    val count = maxOf(siblings.size, maxSeasonNum ?: 1)
                    if (count > 1) {
                        item.copy(
                            seasonCount = maxOf(item.seasonCount ?: 1, count),
                            isMultiSeason = true
                        )
                    } else item
                }
            }
        }
    }
}

/**
 * Live TMDB REST client reading TMDB_API_KEY from BuildConfig (via Secrets panel / .env).
 * Seamlessly supports both TMDB v3 API Keys (?api_key=...) and v4 Read Access Bearer tokens
 * (Authorization: Bearer ...) with graceful retry/backoff and offline cache friendliness.
 */
class TmdbClient(
    private val httpClient: OkHttpClient = AniListClient.defaultHttpClient()
) {
    @Volatile private var cooldownUntilMs: Long = 0L
    private val listEtagCache = ConcurrentHashMap<String, Pair<String, List<UnifiedMediaSummary>>>()
    private val listNegativeCache = ConcurrentHashMap<String, Long>()

    fun isCoolingDown(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs < cooldownUntilMs

    fun cooldownRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Long =
        ((cooldownUntilMs - nowMs).coerceAtLeast(0L) + 999L) / 1000L

    fun clearCooldown() {
        cooldownUntilMs = 0L
    }

    private val rawCredential: String
        get() = runCatching {
            BuildConfig.TMDB_API_KEY
                .trim()
                .trim('"', '\'')
                .replace(Regex("\\s+"), "")
        }.getOrDefault("")

    private val isPlaceholder: Boolean
        get() {
            val upper = rawCredential.uppercase()
            return rawCredential.isEmpty() ||
                rawCredential.length < 16 ||
                upper == "NULL" ||
                upper == "UNDEFINED" ||
                upper.startsWith("MY_") ||
                upper.startsWith("YOUR_") ||
                upper.contains("PLACEHOLDER") ||
                upper.contains("CHANGEME") ||
                rawCredential.startsWith("<")
        }

    private val isBearerToken: Boolean
        get() = rawCredential.startsWith("eyJ") ||
            (rawCredential.count { it == '.' } == 2 && rawCredential.length > 60)

    val isConfigured: Boolean
        get() = !isPlaceholder

    private val baseUrl: String
        get() = TmdbEndpoints.apiBaseUrl
    private val imageBaseUrl: String
        get() = TmdbEndpoints.imageBaseUrl
    private val rateLimiter = ProviderRateLimiter(180L)
    private val logTag = "NOVA_TMDB"

    private fun logMisconfigured(endpoint: String) {
        Log.e(logTag, "TMDB NOT CONFIGURED for $endpoint (keyLen=${rawCredential.length}, isBearer=$isBearerToken). Set TMDB_API_KEY in Secrets / .env.")
    }

    private fun buildRequest(pathWithQuery: String): Request {
        val separator = if (pathWithQuery.contains('?')) "&" else "?"
        val finalUrl = if (isBearerToken) {
            "$baseUrl$pathWithQuery"
        } else {
            val encodedKey = URLEncoder.encode(rawCredential, "UTF-8")
            "$baseUrl$pathWithQuery${separator}api_key=$encodedKey"
        }
        return Request.Builder()
            .url(finalUrl)
            .header("Accept", "application/json")
            .apply {
                if (isBearerToken) header("Authorization", "Bearer $rawCredential")
            }
            .build()
    }

    private fun imageUrl(path: String?, width: Int, isBackdrop: Boolean = false): String? {
        if (path.isNullOrBlank() || path == "null") return null
        val normalizedPath = if (path.startsWith("/")) path else "/$path"
        val safeW = if (isBackdrop) {
            when {
                width >= 1400 -> "original"
                width >= 640 -> "w1280"
                else -> "w780"
            }
        } else {
            when {
                width >= 1200 -> "original"
                width >= 620 -> "w780"
                width >= 400 -> "w500"
                else -> "w342"
            }
        }
        return "$imageBaseUrl/$safeW$normalizedPath"
    }

    @Volatile
    private var startupLogged = false

    private fun logStartupConfigOnce() {
        if (!startupLogged) {
            startupLogged = true
            val mode = if (isBearerToken) "v4_bearer" else "v3_api_key"
            Log.i(logTag, "TMDB config status: configured=$isConfigured, mode=$mode, keyLen=${rawCredential.length}, proxy=${TmdbEndpoints.isUsingProxy}, apiBase=$baseUrl, imgBase=$imageBaseUrl")
        }
    }

    suspend fun fetchTrending(
        type: String,
        posterWidth: Int = 780,
        page: Int = 1,
        excludeJpAnimation: Boolean = (type != "movie")
    ): ProviderResult<List<UnifiedMediaSummary>> {
        logStartupConfigOnce()
        if (!isConfigured) {
            logMisconfigured("/trending/$type/week")
            return ProviderResult.Error("auth", "TMDB key not configured")
        }
        val endpoint = if (type == "movie") "/trending/movie/week" else "/trending/tv/week"
        return fetchList(
            "$endpoint?language=en-US&page=$page",
            type,
            posterWidth,
            excludeJpAnimatedTv = (type != "movie"),
            excludeJpAnimatedMovies = (type == "movie" && excludeJpAnimation)
        )
    }

    suspend fun fetchDiscoverMovies(
        sortBy: String = "popularity.desc",
        withGenres: String? = null,
        page: Int = 1,
        posterWidth: Int = 780,
        excludeJpAnimation: Boolean = true,
        minVotes: Int = 120
    ): ProviderResult<List<UnifiedMediaSummary>> {
        logStartupConfigOnce()
        if (!isConfigured) {
            logMisconfigured("/discover/movie")
            return ProviderResult.Error("auth", "TMDB key not configured")
        }
        val genreClause = if (!withGenres.isNullOrBlank()) "&with_genres=$withGenres" else ""
        return fetchList(
            "/discover/movie?language=en-US&include_adult=false&sort_by=$sortBy&vote_count.gte=$minVotes$genreClause&page=$page",
            "movie",
            posterWidth,
            excludeJpAnimatedTv = false,
            excludeJpAnimatedMovies = excludeJpAnimation
        )
    }

    suspend fun fetchDiscoverTv(
        sortBy: String = "popularity.desc",
        withGenres: String? = null,
        withOriginCountry: String? = null,
        page: Int = 1,
        posterWidth: Int = 780,
        excludeJpAnimation: Boolean = true,
        minVotes: Int = 60
    ): ProviderResult<List<UnifiedMediaSummary>> {
        logStartupConfigOnce()
        if (!isConfigured) {
            logMisconfigured("/discover/tv")
            return ProviderResult.Error("auth", "TMDB key not configured")
        }
        val genreClause = if (!withGenres.isNullOrBlank()) "&with_genres=$withGenres" else ""
        val originClause = if (!withOriginCountry.isNullOrBlank()) "&with_origin_country=$withOriginCountry" else ""
        return fetchList(
            "/discover/tv?language=en-US&include_adult=false&sort_by=$sortBy&vote_count.gte=$minVotes$genreClause$originClause&page=$page",
            "tv",
            posterWidth,
            excludeJpAnimatedTv = excludeJpAnimation,
            excludeJpAnimatedMovies = false
        )
    }

    suspend fun fetchUpcomingTv(page: Int = 1, posterWidth: Int = 780): ProviderResult<List<UnifiedMediaSummary>> {
        logStartupConfigOnce()
        if (!isConfigured) {
            logMisconfigured("/discover/tv?upcoming")
            return ProviderResult.Error("auth", "TMDB key not configured")
        }
        val today = NovaTextUtils.localDayKey(NovaTextUtils.utcNowMs())
        return fetchList(
            "/discover/tv?language=en-US&include_adult=false&sort_by=popularity.desc&first_air_date.gte=$today&page=$page",
            "tv",
            posterWidth,
            excludeJpAnimatedTv = true,
            excludeJpAnimatedMovies = false
        )
    }

    suspend fun fetchAnimeMovies(page: Int = 1, posterWidth: Int = 342): ProviderResult<List<UnifiedMediaSummary>> {
        if (!isConfigured) return ProviderResult.Error("auth", "TMDB key not configured")
        return fetchList(
            "/discover/movie?language=en-US&include_adult=false&with_original_language=ja&with_genres=16&sort_by=popularity.desc&page=$page",
            "movie",
            posterWidth,
            excludeJpAnimatedTv = false
        )
    }

    suspend fun fetchUpcomingMovies(page: Int = 1, posterWidth: Int = 342): ProviderResult<List<UnifiedMediaSummary>> {
        if (!isConfigured) {
            logMisconfigured("/movie/upcoming")
            return ProviderResult.Error("auth", "TMDB key not configured")
        }
        return fetchList(
            "/movie/upcoming?language=en-US&page=$page",
            "movie",
            posterWidth,
            excludeJpAnimatedTv = false
        )
    }

    /**
     * Fetches anticipated upcoming global releases beyond the 30-day theatrical window
     * (e.g. Avengers: Doomsday and major future blockbusters).
     */
    suspend fun fetchAnticipatedMovies(page: Int = 1, posterWidth: Int = 342): ProviderResult<List<UnifiedMediaSummary>> {
        if (!isConfigured) {
            logMisconfigured("/discover/movie?anticipated")
            return ProviderResult.Error("auth", "TMDB key not configured")
        }
        val today = NovaTextUtils.localDayKey(NovaTextUtils.utcNowMs())
        return fetchList(
            "/discover/movie?language=en-US&include_adult=false&sort_by=popularity.desc&primary_release_date.gte=$today&page=$page",
            "movie",
            posterWidth,
            excludeJpAnimatedTv = false
        )
    }

    /**
     * Cross-API poster/backdrop recovery lookup for AniList entries missing artwork.
     * Tries the exact title first, then the stripped franchise base title if needed.
     */
    suspend fun fetchFallbackArtwork(
        title: String,
        isMovie: Boolean,
        expectedReleaseDate: String = ""
    ): Pair<String?, String?>? {
        if (!isConfigured || title.isBlank()) return null
        val candidates = linkedSetOf(title.trim())
        val baseTitle = title.substringBefore(":").substringBefore(" - ").trim()
        if (baseTitle.length >= 3 && !baseTitle.equals(title.trim(), ignoreCase = true)) {
            candidates.add(baseTitle)
        }
        val expectedMediaType = if (isMovie) "movie" else "series"
        for (query in candidates) {
            val res = if (isMovie) {
                searchMovies(query, posterWidth = 780, page = 1)
            } else {
                searchTv(query, posterWidth = 780, page = 1)
            }
            if (res is ProviderResult.Success && res.data.isNotEmpty()) {
                val verifiedBest = res.data.firstOrNull { cand ->
                    !cand.posterUrl.isNullOrBlank() &&
                        com.example.domain.IdentityIntegrityGate.verifyFallbackArtwork(
                            expectedTitle = title,
                            expectedMediaType = expectedMediaType,
                            expectedReleaseDate = expectedReleaseDate,
                            candidate = cand
                        ).isVerified
                }
                if (verifiedBest != null && !verifiedBest.posterUrl.isNullOrBlank()) {
                    Log.d(logTag, "Verified artwork fallback '$title' -> '${verifiedBest.title}'")
                    return verifiedBest.posterUrl to verifiedBest.backdropUrl
                }
            }
        }
        return null
    }

    /**
     * Fetches the official transparent title/franchise logo from TMDB images endpoint
     * (`/collection/{id}/images`, `/tv/{id}/images`, or `/movie/{id}/images`).
     * Prefers English logos, then language-neutral, returning a w500 PNG URL.
     */
    suspend fun fetchFranchiseLogo(pathType: String, providerId: String): String? = withContext(Dispatchers.IO) {
        if (!isConfigured || providerId.isBlank()) return@withContext null
        val safeType = when (pathType.lowercase()) {
            "collection" -> "collection"
            "tv", "series", "show" -> "tv"
            "movie" -> "movie"
            else -> return@withContext null
        }
        val path = "/$safeType/$providerId/images?include_image_language=en,null"
        try {
            val req = buildRequest(path)
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val body = res.body?.string().orEmpty()
                if (body.isBlank()) return@withContext null
                val root = JSONObject(body)
                val logos = root.optJSONArray("logos") ?: return@withContext null
                if (logos.length() == 0) return@withContext null

                var bestPath: String? = null
                var bestScore = -1.0
                for (i in 0 until logos.length()) {
                    val o = logos.optJSONObject(i) ?: continue
                    val fp = o.optString("file_path", "").takeIf { it.isNotBlank() && it != "null" } ?: continue
                    val lang = o.optString("iso_639_1", "").takeIf { it != "null" }.orEmpty()
                    val voteAvg = o.optDouble("vote_average", 0.0)
                    val voteCnt = o.optInt("vote_count", 0)
                    val isPng = fp.endsWith(".png", ignoreCase = true)
                    val langBonus = when (lang) {
                        "en" -> 100.0
                        "" -> 40.0
                        else -> 0.0
                    }
                    val fmtBonus = if (isPng) 20.0 else 0.0
                    val score = langBonus + fmtBonus + voteAvg * 2.0 + voteCnt.coerceAtMost(20) * 0.25
                    if (score > bestScore) {
                        bestScore = score
                        bestPath = fp
                    }
                }
                val chosen = bestPath ?: return@withContext null
                val norm = if (chosen.startsWith("/")) chosen else "/$chosen"
                val pngPath = if (norm.endsWith(".svg", ignoreCase = true)) {
                    norm.substringBeforeLast('.') + ".png"
                } else norm
                "$imageBaseUrl/w500$pngPath"
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d(logTag, "TMDB logo fetch skipped for $safeType/$providerId: ${t.message}")
            null
        }
    }

    suspend fun fetchTopRatedMovies(page: Int = 1, posterWidth: Int = 780): ProviderResult<List<UnifiedMediaSummary>> {
        logStartupConfigOnce()
        if (!isConfigured) {
            logMisconfigured("/movie/top_rated")
            return ProviderResult.Error("auth", "TMDB key not configured")
        }
        return fetchList(
            "/movie/top_rated?language=en-US&page=$page",
            "movie",
            posterWidth,
            excludeJpAnimatedTv = false,
            excludeJpAnimatedMovies = true
        )
    }

    suspend fun fetchTopRatedTv(page: Int = 1, posterWidth: Int = 780): ProviderResult<List<UnifiedMediaSummary>> {
        logStartupConfigOnce()
        if (!isConfigured) {
            logMisconfigured("/tv/top_rated")
            return ProviderResult.Error("auth", "TMDB key not configured")
        }
        return fetchList(
            "/tv/top_rated?language=en-US&page=$page",
            "tv",
            posterWidth,
            excludeJpAnimatedTv = true,
            excludeJpAnimatedMovies = false
        )
    }

    suspend fun fetchKoreanDramas(
        page: Int = 1,
        posterWidth: Int = 780,
        sortBy: String = "popularity.desc",
        withGenres: String? = null,
        airingOnly: Boolean = false
    ): ProviderResult<List<UnifiedMediaSummary>> {
        logStartupConfigOnce()
        if (!isConfigured) {
            logMisconfigured("/discover/tv?origin=KR")
            return ProviderResult.Error("auth", "TMDB key not configured")
        }
        val genreParam = withGenres?.takeIf { it.isNotBlank() }?.let { "&with_genres=$it" }.orEmpty()
        val statusParam = if (airingOnly) "&with_status=0" else ""
        val voteFloor = if (sortBy == "vote_average.desc") "&vote_count.gte=60" else ""
        return fetchList(
            "/discover/tv?language=en-US&include_adult=false&with_origin_country=KR&without_genres=16&sort_by=$sortBy$genreParam$statusParam$voteFloor&page=$page",
            "tv",
            posterWidth,
            excludeJpAnimatedTv = true,
            excludeJpAnimatedMovies = true
        )
    }

    suspend fun search(query: String, posterWidth: Int = 342, page: Int = 1): ProviderResult<List<UnifiedMediaSummary>> {
        if (!isConfigured) {
            logMisconfigured("/search/multi?query=$query")
            return ProviderResult.Error("auth", "TMDB key not configured")
        }
        val encoded = withContext(Dispatchers.IO) { URLEncoder.encode(query.trim(), "UTF-8") }
        return fetchList(
            "/search/multi?language=en-US&include_adult=false&page=$page&query=$encoded",
            null,
            posterWidth,
            excludeJpAnimatedTv = true
        )
    }

    suspend fun searchMovies(
        query: String,
        posterWidth: Int = 780,
        page: Int = 1
    ): ProviderResult<List<UnifiedMediaSummary>> {
        if (!isConfigured) {
            logMisconfigured("/search/movie?query=$query")
            return ProviderResult.Error("auth", "TMDB key not configured")
        }
        val encoded = withContext(Dispatchers.IO) { URLEncoder.encode(query.trim(), "UTF-8") }
        return fetchList(
            "/search/movie?language=en-US&include_adult=false&page=$page&query=$encoded",
            "movie",
            posterWidth,
            excludeJpAnimatedTv = false,
            excludeJpAnimatedMovies = false
        )
    }

    suspend fun searchTv(
        query: String,
        posterWidth: Int = 780,
        page: Int = 1
    ): ProviderResult<List<UnifiedMediaSummary>> {
        if (!isConfigured) {
            logMisconfigured("/search/tv?query=$query")
            return ProviderResult.Error("auth", "TMDB key not configured")
        }
        val encoded = withContext(Dispatchers.IO) { URLEncoder.encode(query.trim(), "UTF-8") }
        return fetchList(
            "/search/tv?language=en-US&include_adult=false&page=$page&query=$encoded",
            "series",
            posterWidth,
            excludeJpAnimatedTv = false,
            excludeJpAnimatedMovies = false
        )
    }

    suspend fun fetchDetails(providerId: String, mediaType: String, posterWidth: Int = 500): ProviderResult<UnifiedMediaDetails> =
        withContext(Dispatchers.IO) {
            if (!isConfigured) return@withContext ProviderResult.Error("auth", "TMDB key not configured")
            if (isCoolingDown()) {
                return@withContext ProviderResult.Error("api_limit", "TMDB resting (${cooldownRemainingSeconds()}s)", 429)
            }
            val pathType = if (mediaType == "movie") "movie" else "tv"
            val backoff = longArrayOf(0L, 650L, 1600L)
            var lastError: ProviderResult.Error? = null

            for (attempt in backoff.indices) {
                if (backoff[attempt] > 0) delay(backoff[attempt])
                rateLimiter.awaitSlot()
                try {
                    val request = buildRequest("/$pathType/$providerId?language=en-US&append_to_response=credits")
                    httpClient.newCall(request).awaitResponse().use { res ->
                        if (res.code == 401 || res.code == 403) {
                            return@withContext ProviderResult.Error("auth", "TMDB rejected API key (${res.code})", res.code)
                        }
                        if (res.code == 429) {
                            val retryAfter = res.header("Retry-After")?.toLongOrNull() ?: 3L
                            cooldownUntilMs = System.currentTimeMillis() + (retryAfter * 1000L).coerceIn(2500L, 20000L)
                            return@withContext ProviderResult.Error("api_limit", "TMDB rate limit reached", res.code)
                        }
                        if (!res.isSuccessful) {
                            lastError = ProviderResult.Error("sync", "TMDB HTTP ${res.code}", res.code)
                            return@use
                        }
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
                                        imageUrl = imageUrl(c.optString("profile_path"), 780)
                                    )
                                )
                            }
                        }

                        val seasons = mutableListOf<UnifiedSeasonInfo>()
                        if (!isMovie) {
                            o.optJSONArray("seasons")?.let { arr ->
                                for (i in 0 until arr.length()) {
                                    val s = arr.optJSONObject(i) ?: continue
                                    val sNum = s.optInt("season_number", 0)
                                    val epCount = s.optInt("episode_count", 0).takeIf { it > 0 }
                                    val airDate = s.optString("air_date", "").takeIf { it != "null" }.orEmpty()
                                    val sName = s.optString("name", "Season $sNum").takeIf { it.isNotBlank() && it != "null" } ?: "Season $sNum"
                                    val isUpcoming = airDate.isBlank() || (airDate >= NovaTextUtils.formatBackupDate(NovaTextUtils.utcNowMs()).let { d ->
                                        "${d.substring(0, 4)}-${d.substring(4, 6)}-${d.substring(6, 8)}"
                                    })
                                    seasons.add(
                                        UnifiedSeasonInfo(
                                            seasonNumber = sNum,
                                            title = sName,
                                            episodeCount = epCount,
                                            providerId = "$providerId-s$sNum",
                                            source = "tmdb",
                                            airingStatus = if (isUpcoming) "upcoming" else "finished",
                                            posterUrl = imageUrl(s.optString("poster_path"), 780),
                                            year = airDate.take(4),
                                            isUpcoming = isUpcoming,
                                            isCurrent = sNum == 1
                                        )
                                    )
                                }
                            }
                        }
                        val rawRegularSeasons = seasons
                            .filter { it.seasonNumber > 0 }
                            .ifEmpty { seasons }
                            .sortedWith(
                                compareBy<UnifiedSeasonInfo>(
                                    { if (it.isUpcoming) 1 else 0 },
                                    { it.year.ifBlank { "9999" } },
                                    { it.seasonNumber }
                                )
                            )
                        val regularSeasons = com.example.domain.SeasonPartConsolidator.consolidateSeasons(rawRegularSeasons)
                        val specialSeasonsExtras = if (!isMovie) {
                            seasons.filter { it.seasonNumber == 0 }.map { sp ->
                                UnifiedRelation(
                                    relationType = "SPECIAL",
                                    summary = UnifiedMediaSummary(
                                        source = "tmdb",
                                        providerId = sp.providerId,
                                        mediaType = "series",
                                        title = sp.title,
                                        posterUrl = sp.posterUrl,
                                        totalEpisodes = sp.episodeCount,
                                        providerFormat = "SPECIAL",
                                        airingStatus = sp.airingStatus,
                                        isOngoing = false,
                                        releaseDate = sp.year
                                    )
                                )
                            }
                        } else emptyList()
                        val resolvedMediaType = ContentClassifierAndRuntimeResolver.resolveMediaType(
                            source = "tmdb",
                            rawType = pathType,
                            rawFormat = if (isMovie) "MOVIE" else "TV",
                            durationMin = runtime
                        )
                        val totalSeasons = if (isMovie) null else o.optInt("number_of_seasons", 0).takeIf { it > 0 } ?: regularSeasons.size.takeIf { it > 0 }
                        val summary = UnifiedMediaSummary(
                            source = "tmdb",
                            providerId = providerId,
                            mediaType = resolvedMediaType,
                            title = NovaTextUtils.sanitizePlainText(title),
                            posterUrl = imageUrl(o.optString("poster_path"), maxOf(posterWidth, 1200)),
                            backdropUrl = imageUrl(o.optString("backdrop_path"), 1400, isBackdrop = true),
                            publicRating = o.optDouble("vote_average", 0.0).toFloat().takeIf { it > 0f },
                            totalEpisodes = if (resolvedMediaType == "movie") 1 else o.optInt("number_of_episodes", 0).takeIf { it > 0 },
                            runtimeMin = runtime,
                            providerFormat = if (resolvedMediaType == "movie") "MOVIE" else "TV",
                            originCountry = country,
                            genres = genres,
                            airingStatus = if (o.optString("status") == "Returning Series") "airing" else "finished",
                            isOngoing = o.optString("status") == "Returning Series",
                            releaseDate = if (isMovie) o.optString("release_date") else o.optString("first_air_date"),
                            synopsis = fullSynopsis,
                            seasonCount = totalSeasons,
                            isMultiSeason = (totalSeasons ?: 1) > 1,
                            englishTitle = NovaTextUtils.sanitizePlainText(title).takeIf { it.isNotBlank() }
                        )
                        val belongsToCollectionId = if (isMovie) {
                            o.optJSONObject("belongs_to_collection")
                                ?.optInt("id", 0)
                                ?.takeIf { it > 0 }
                                ?.toString()
                        } else null
                        return@withContext ProviderResult.Success(
                            UnifiedMediaDetails(
                                summary = summary,
                                hook = NovaTextUtils.buildHook(fullSynopsis),
                                fullSynopsis = fullSynopsis,
                                network = network,
                                totalSeasons = totalSeasons,
                                cast = cast,
                                seasons = regularSeasons,
                                extras = specialSeasonsExtras,
                                belongsToCollectionId = belongsToCollectionId
                            )
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (io: IOException) {
                    lastError = ProviderResult.Error("network", "Offline or timeout reaching TMDB")
                    if (attempt >= 1) break
                } catch (t: Throwable) {
                    return@withContext ProviderResult.Error("anomaly", t.message ?: "TMDB error")
                }
            }
            lastError ?: ProviderResult.Error("network", "Unable to reach TMDB")
        }

    /**
     * Fetches a TMDB movie collection (`/collection/{id}`) so uncurated film franchises
     * automatically assemble a real chronological order via the Cloudflare Worker proxy.
     */
    suspend fun fetchCollection(
        collectionId: String,
        posterWidth: Int = 780
    ): ProviderResult<Pair<String, List<UnifiedMediaSummary>>> = withContext(Dispatchers.IO) {
        if (collectionId.isBlank()) return@withContext ProviderResult.Error("anomaly", "Missing collection id")
        if (isCoolingDown()) {
            return@withContext ProviderResult.Error("api_limit", "TMDB resting (${cooldownRemainingSeconds()}s)", 429)
        }
        val backoff = longArrayOf(0L, 650L)
        var lastError: ProviderResult.Error? = null
        for (attempt in backoff.indices) {
            if (backoff[attempt] > 0) delay(backoff[attempt])
            rateLimiter.awaitSlot()
            try {
                val request = buildRequest("/collection/$collectionId?language=en-US")
                httpClient.newCall(request).awaitResponse().use { res ->
                    if (res.code == 401 || res.code == 403) {
                        return@withContext ProviderResult.Error("auth", "TMDB rejected API key (${res.code})", res.code)
                    }
                    if (res.code == 429) {
                        val retryAfter = res.header("Retry-After")?.toLongOrNull() ?: 3L
                        cooldownUntilMs = System.currentTimeMillis() + (retryAfter * 1000L).coerceIn(2500L, 20000L)
                        return@withContext ProviderResult.Error("api_limit", "TMDB rate limit reached", res.code)
                    }
                    if (!res.isSuccessful) {
                        lastError = ProviderResult.Error("sync", "TMDB HTTP ${res.code}", res.code)
                        return@use
                    }
                    val root = JSONObject(res.body?.string().orEmpty())
                    val collectionName = NovaTextUtils.sanitizePlainText(root.optString("name", ""))
                    val parts = root.optJSONArray("parts") ?: JSONArray()
                    val summaries = buildList {
                        for (i in 0 until parts.length()) {
                            val p = parts.optJSONObject(i) ?: continue
                            val id = p.optInt("id", 0).takeIf { it > 0 }?.toString() ?: continue
                            val title = NovaTextUtils.sanitizePlainText(
                                p.optString("title").ifBlank { p.optString("original_title") }
                            )
                            if (title.isBlank()) continue
                            val releaseDate = p.optString("release_date", "").takeIf { !it.equals("null", true) }.orEmpty()
                            val airingStatus = if (releaseDate.isBlank() || releaseDate > java.time.LocalDate.now().toString()) {
                                "upcoming"
                            } else {
                                "finished"
                            }
                            add(
                                UnifiedMediaSummary(
                                    source = "tmdb",
                                    providerId = id,
                                    mediaType = "movie",
                                    title = title,
                                    englishTitle = title,
                                    posterUrl = imageUrl(p.optString("poster_path"), maxOf(posterWidth, 780)),
                                    backdropUrl = imageUrl(p.optString("backdrop_path"), 1280, isBackdrop = true),
                                    publicRating = p.optDouble("vote_average", 0.0).toFloat().takeIf { it > 0f },
                                    totalEpisodes = 1,
                                    providerFormat = "MOVIE",
                                    airingStatus = airingStatus,
                                    isOngoing = false,
                                    releaseDate = releaseDate,
                                    synopsis = NovaTextUtils.sanitizePlainText(p.optString("overview", ""))
                                )
                            )
                        }
                    }.sortedBy { it.releaseDate.ifBlank { "9999-99-99" } }
                    return@withContext ProviderResult.Success(collectionName to summaries)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (io: IOException) {
                lastError = ProviderResult.Error("network", "Offline or timeout reaching TMDB")
                if (attempt >= 1) break
            } catch (t: Throwable) {
                return@withContext ProviderResult.Error("anomaly", t.message ?: "TMDB collection error")
            }
        }
        lastError ?: ProviderResult.Error("network", "Unable to reach TMDB collection")
    }

    private suspend fun fetchList(
        pathWithQuery: String,
        forcedType: String?,
        posterWidth: Int,
        excludeJpAnimatedTv: Boolean = true,
        excludeJpAnimatedMovies: Boolean = false
    ): ProviderResult<List<UnifiedMediaSummary>> = withContext(Dispatchers.IO) {
        val cacheKey = "$pathWithQuery|${forcedType.orEmpty()}|$posterWidth|$excludeJpAnimatedTv|$excludeJpAnimatedMovies"
        val now = System.currentTimeMillis()
        listNegativeCache[cacheKey]?.let { expires ->
            if (now < expires) return@withContext ProviderResult.Success(emptyList())
            listNegativeCache.remove(cacheKey)
        }
        if (isCoolingDown(now)) {
            return@withContext ProviderResult.Error("api_limit", "TMDB resting (${cooldownRemainingSeconds(now)}s)", 429)
        }
        val backoff = longArrayOf(0L, 650L, 1600L)
        var lastError: ProviderResult.Error? = null

        for (attempt in backoff.indices) {
            if (backoff[attempt] > 0) delay(backoff[attempt])
            rateLimiter.awaitSlot()
            try {
                val cachedEntry = listEtagCache[cacheKey]
                val request = buildRequest(pathWithQuery).let { base ->
                    if (cachedEntry != null) base.newBuilder().header("If-None-Match", cachedEntry.first).build() else base
                }
                httpClient.newCall(request).awaitResponse().use { res ->
                    if (res.code == 304 && cachedEntry != null) {
                        return@withContext ProviderResult.Success(cachedEntry.second)
                    }
                    if (res.code == 401 || res.code == 403) {
                        val msg = "TMDB rejected API key (HTTP ${res.code}) on $pathWithQuery"
                        Log.e(logTag, msg)
                        return@withContext ProviderResult.Error("auth", "TMDB rejected API key (${res.code})", res.code)
                    }
                    if (res.code == 429) {
                        val retryAfter = res.header("Retry-After")?.toLongOrNull() ?: 3L
                        cooldownUntilMs = System.currentTimeMillis() + (retryAfter * 1000L).coerceIn(2500L, 20000L)
                        Log.w(logTag, "TMDB 429 rate limited on $pathWithQuery")
                        return@withContext ProviderResult.Error("api_limit", "TMDB rate limit reached", res.code)
                    }
                    if (res.code == 404) {
                        listNegativeCache[cacheKey] = System.currentTimeMillis() + 180_000L
                        return@withContext ProviderResult.Success(emptyList())
                    }
                    if (!res.isSuccessful) {
                        Log.e(logTag, "TMDB HTTP ${res.code} on $pathWithQuery")
                        lastError = ProviderResult.Error("sync", "TMDB HTTP ${res.code}", res.code)
                        return@use
                    }
                    val responseEtag = res.header("ETag")?.takeIf { it.isNotBlank() }
                    val root = JSONObject(res.body?.string().orEmpty())
                    val results = root.optJSONArray("results") ?: JSONArray()
                    val list = mutableListOf<UnifiedMediaSummary>()
                    for (i in 0 until results.length()) {
                        val o = results.optJSONObject(i) ?: continue
                        val rawType = (forcedType ?: o.optString("media_type", "").takeIf { !it.equals("null", ignoreCase = true) }.orEmpty())
                            .trim()
                            .lowercase()
                        if (rawType != "movie" && rawType != "tv" && rawType != "series") continue
                        val resolvedType = ContentClassifierAndRuntimeResolver.resolveMediaType(
                            source = "tmdb",
                            rawType = rawType
                        )
                        val isMovie = resolvedType == "movie"
                        val origin = o.optJSONArray("origin_country")?.optString(0).orEmpty()
                        val origLang = o.optString("original_language", "").takeIf { it != "null" }.orEmpty()
                        val genreIds = mutableListOf<Int>()
                        o.optJSONArray("genre_ids")?.let { g ->
                            for (j in 0 until g.length()) genreIds.add(g.optInt(j))
                        }
                        if (excludeJpAnimatedTv && !isMovie && (origin == "JP" || origLang == "ja") && 16 in genreIds) continue
                        if (excludeJpAnimatedMovies && isMovie && origLang == "ja" && 16 in genreIds) continue
                        val mappedGenres = genreIds.mapNotNull { tmdbGenreName(it) }.distinct().take(3)
                        val title = if (isMovie) o.optString("title") else o.optString("name")
                        if (title.isBlank()) continue
                        val origTitle = if (isMovie) o.optString("original_title") else o.optString("original_name")
                        val alts = listOfNotNull(origTitle.takeIf { it.isNotBlank() && it != title && it != "null" })
                        list.add(
                            UnifiedMediaSummary(
                                source = "tmdb",
                                providerId = o.optInt("id").toString(),
                                mediaType = resolvedType,
                                title = NovaTextUtils.sanitizePlainText(title),
                                altTitles = alts,
                                posterUrl = imageUrl(o.optString("poster_path"), maxOf(posterWidth, 780)),
                                backdropUrl = imageUrl(o.optString("backdrop_path"), 1280, isBackdrop = true),
                                publicRating = o.optDouble("vote_average", 0.0).toFloat().takeIf { it > 0f },
                                providerFormat = if (isMovie) "MOVIE" else "TV",
                                originCountry = origin.takeIf { it.isNotBlank() } ?: origLang.uppercase().takeIf { it.isNotBlank() },
                                genres = mappedGenres,
                                releaseDate = if (isMovie) o.optString("release_date") else o.optString("first_air_date"),
                                synopsis = NovaTextUtils.sanitizePlainText(o.optString("overview", "")),
                                seasonNumber = if (!isMovie) FranchiseSeasonEngine.extractSeasonNumber(title) else null,
                                franchiseKey = if (!isMovie) FranchiseSeasonEngine.franchiseKey(title) else null,
                                popularity = if (o.isNull("popularity")) null else o.optDouble("popularity", 0.0).takeIf { it > 0.0 },
                                voteCount = if (o.isNull("vote_count")) null else o.optInt("vote_count", 0).takeIf { it >= 0 }
                            )
                        )
                    }
                    if (responseEtag != null) {
                        if (listEtagCache.size > 120) listEtagCache.clear()
                        listEtagCache[cacheKey] = responseEtag to list
                    }
                    Log.d(logTag, "TMDB OK ${list.size} items from $pathWithQuery")
                    return@withContext ProviderResult.Success(list)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (io: IOException) {
                Log.e(logTag, "TMDB IO failure on $pathWithQuery (attempt=${attempt + 1}): ${io.message}")
                lastError = ProviderResult.Error("network", "Offline or timeout reaching TMDB")
                if (attempt >= 1) break
            } catch (t: Throwable) {
                Log.e(logTag, "TMDB parse/runtime error on $pathWithQuery: ${t.message}", t)
                return@withContext ProviderResult.Error("anomaly", t.message ?: "TMDB error")
            }
        }
        lastError ?: ProviderResult.Error("network", "Unable to reach TMDB")
    }

    private fun tmdbGenreName(id: Int): String? = when (id) {
        28 -> "Action"
        12 -> "Adventure"
        16 -> "Animation"
        35 -> "Comedy"
        80 -> "Crime"
        99 -> "Documentary"
        18 -> "Drama"
        10751 -> "Family"
        14 -> "Fantasy"
        36 -> "History"
        27 -> "Horror"
        10402 -> "Music"
        9648 -> "Mystery"
        10749 -> "Romance"
        878 -> "Sci-Fi"
        10770 -> "TV Movie"
        53 -> "Thriller"
        10752 -> "War"
        37 -> "Western"
        10759 -> "Action"
        10762 -> "Kids"
        10765 -> "Sci-Fi & Fantasy"
        10768 -> "War & Politics"
        else -> null
    }
}

/**
 * Canonical GraphQL & query normalizer so equivalent requests from different users
 * (e.g. "one piece", "One  Piece", reordered JSON keys) collapse into a single edge cache key.
 */
object EdgeQueryNormalizer {
    fun canonicalizeGraphQl(query: String, variables: JSONObject): String {
        val compactQuery = query.replace(Regex("\\s+"), " ").trim()
        val sortedVars = canonicalJson(variables)
        return "$compactQuery|$sortedVars"
    }

    fun hashGraphQl(query: String, variables: JSONObject): String {
        val input = canonicalizeGraphQl(query, variables)
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(32)
        for (i in 0 until 16) {
            sb.append(String.format("%02x", digest[i]))
        }
        return sb.toString()
    }

    private fun canonicalJson(obj: JSONObject): String {
        val keys = obj.keys().asSequence().toList().sorted()
        return buildString {
            append('{')
            keys.forEachIndexed { idx, key ->
                if (idx > 0) append(',')
                append('"').append(key).append('"').append(':')
                val v = obj.opt(key)
                when (v) {
                    is JSONObject -> append(canonicalJson(v))
                    is JSONArray -> append(canonicalArray(v))
                    is String -> append('"').append(v.trim().replace(Regex("\\s+"), " ").lowercase()).append('"')
                    null -> append("null")
                    else -> append(v.toString())
                }
            }
            append('}')
        }
    }

    private fun canonicalArray(arr: JSONArray): String {
        return buildString {
            append('[')
            for (i in 0 until arr.length()) {
                if (i > 0) append(',')
                val v = arr.opt(i)
                when (v) {
                    is JSONObject -> append(canonicalJson(v))
                    is JSONArray -> append(canonicalArray(v))
                    is String -> append('"').append(v.trim().replace(Regex("\\s+"), " ").lowercase()).append('"')
                    null -> append("null")
                    else -> append(v.toString())
                }
            }
            append(']')
        }
    }
}
