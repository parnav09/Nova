package com.example.data.remote

import android.util.Log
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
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
 * Per-provider sliding-window + minimum-interval rate limiter.
 * Keeps bursts safely below upstream ceilings (e.g., AniList ~26/min, TMDB ~32/10s)
 * and prevents overlapping concurrent calls from triggering HTTP 429 cooldown walls.
 */
class ProviderRateLimiter(
    private val minIntervalMs: Long,
    private val maxRequestsPerWindow: Int = Int.MAX_VALUE,
    private val windowMs: Long = 60_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val sleeper: suspend (Long) -> Unit = { delay(it) }
) {
    private val mutex = Mutex()
    private val timestamps = ArrayDeque<Long>()
    private var lastCallMs = 0L

    suspend fun awaitSlot() {
        mutex.withLock {
            while (true) {
                val now = clockMs()
                while (timestamps.isNotEmpty() && now - timestamps.first() >= windowMs) {
                    timestamps.removeFirst()
                }
                val intervalWait = if (lastCallMs == 0L) 0L else (minIntervalMs - (now - lastCallMs)).coerceAtLeast(0L)
                val windowWait = if (timestamps.size >= maxRequestsPerWindow && timestamps.isNotEmpty()) {
                    (windowMs - (now - timestamps.first()) + 25L).coerceAtLeast(0L)
                } else {
                    0L
                }
                val wait = maxOf(intervalWait, windowWait)
                if (wait <= 0L) {
                    val stamp = clockMs()
                    lastCallMs = stamp
                    if (maxRequestsPerWindow != Int.MAX_VALUE) {
                        timestamps.addLast(stamp)
                    }
                    return
                }
                sleeper(wait)
            }
        }
    }

    fun recentCount(nowMs: Long = clockMs()): Int =
        timestamps.count { nowMs - it < windowMs }
}

data class LightweightAiringSchedule(
    val nextAiringAtUtcMs: Long?,
    val nextAiringEp: Int?,
    val airedCount: Int?,
    val airingStatus: String,
    val isOngoing: Boolean,
    val totalEpisodes: Int?,
    val releaseDate: String = ""
)

data class VerifiedEpisodeInfo(
    val number: Int,
    val title: String,
    val overview: String = "",
    val season: Int = 1,
    val stillPath: String? = null
)

data class VerifiedRecapContext(
    val providerTitle: String,
    val seriesSynopsis: String,
    val episodes: List<VerifiedEpisodeInfo>,
    val seasonPosterPath: String? = null,
    val movieBackdrops: List<String> = emptyList()
)

/**
 * Coalesces identical concurrent in-flight network requests into a single HTTP call
 * while preserving instant socket cancellation when the last waiter cancels (e.g. fast typing).
 */
class SingleFlightCoalescer<T> {
    private class Flight<T>(val deferred: kotlinx.coroutines.CompletableDeferred<T> = kotlinx.coroutines.CompletableDeferred()) {
        val waiters = java.util.concurrent.atomic.AtomicInteger(1)
        @Volatile var ownerJob: kotlinx.coroutines.Job? = null
    }

    private val supervisor = kotlinx.coroutines.SupervisorJob()
    private val scope = kotlinx.coroutines.CoroutineScope(supervisor + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap<String, Flight<T>>()

    fun activeCount(): Int = inFlight.size

    fun cancelAll() {
        val snapshot = inFlight.values.toList()
        inFlight.clear()
        snapshot.forEach { flight ->
            flight.ownerJob?.cancel()
            flight.deferred.cancel()
        }
    }

    fun close() {
        cancelAll()
        supervisor.cancel()
    }

    suspend fun run(key: String, block: suspend () -> T): T {
        while (true) {
            val existing = inFlight[key]
            if (existing != null) {
                val count = existing.waiters.incrementAndGet()
                if (count <= 1) {
                    existing.waiters.decrementAndGet()
                    continue
                }
                return try {
                    existing.deferred.await()
                } catch (ce: CancellationException) {
                    if (existing.waiters.decrementAndGet() == 0) {
                        inFlight.remove(key, existing)
                        existing.ownerJob?.cancel()
                    }
                    throw ce
                }
            }
            val created = Flight<T>()
            if (inFlight.putIfAbsent(key, created) == null) {
                val job = scope.launch {
                    try {
                        val result = block()
                        created.deferred.complete(result)
                    } catch (t: Throwable) {
                        created.deferred.completeExceptionally(t)
                    } finally {
                        inFlight.remove(key, created)
                    }
                }
                created.ownerJob = job
                return try {
                    created.deferred.await()
                } catch (ce: CancellationException) {
                    if (created.waiters.decrementAndGet() == 0) {
                        inFlight.remove(key, created)
                        job.cancel()
                    }
                    throw ce
                }
            }
        }
    }
}

/**
 * Live AniList GraphQL client (public, NO API key needed!).
 * Powers anime & manga discovery, search, details, relations, multi-season chains, and airing schedules.
 */
class AniListClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val apiConfig: ApiConfigProvider = ApiConfigRegistry.current
) {
    private val endpoint: String
        get() = apiConfig.aniListGraphQlUrl
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    // Comfortably under AniList's strict public ceiling (30 req/min) to prevent 30s 429 walls during multi-step builds
    private val rateLimiter = ProviderRateLimiter(minIntervalMs = 1_350L, maxRequestsPerWindow = 26, windowMs = 60_000L)
    private val franchiseNodeCache = ConcurrentHashMap<Int, FranchiseGraphNode>()
    private val etagBodyCache: MutableMap<String, Pair<String, String>> = java.util.Collections.synchronizedMap(
        object : java.util.LinkedHashMap<String, Pair<String, String>>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, String>>?): Boolean =
                size > 180
        }
    )
    private val negativeCache = ConcurrentHashMap<String, Long>() // cacheKey -> expiresAtMs
    private val searchCoalescer = SingleFlightCoalescer<ProviderResult<List<UnifiedMediaSummary>>>()
    private val proxyConsecutiveFailures = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile private var cooldownUntilMs: Long = 0L
    @Volatile private var proxyBypassUntilMs: Long = 0L

    fun isCoolingDown(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs < cooldownUntilMs

    fun cooldownRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Long =
        ((cooldownUntilMs - nowMs).coerceAtLeast(0L) + 999L) / 1000L

    fun clearCooldown() {
        cooldownUntilMs = 0L
    }

    fun cancelInFlight() {
        searchCoalescer.cancelAll()
    }

    fun close() {
        searchCoalescer.close()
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
                  relations {
                    edges {
                      relationType
                      node {
                        id
                        type
                        format
                        status
                        title { romaji english }
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val variables = JSONObject().apply {
            put("search", queryText.trim())
            put("page", page)
            put("perPage", perPage)
        }
        val flightKey = "${queryText.trim().lowercase()}|${mediaType.orEmpty()}|$page|$perPage"
        return searchCoalescer.run(flightKey) {
            executeGraphQl(query, variables) { data ->
                val media = data.optJSONObject("Page")?.optJSONArray("media") ?: JSONArray()
                annotateMultiSeason(parseMediaList(media))
            }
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
                characters(sort: [ROLE, FAVOURITES_DESC], perPage: 50) {
                  edges {
                    role
                    voiceActors(language: JAPANESE, sort: [RELEVANCE, ID]) {
                      id
                      name { full }
                    }
                    node {
                      id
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
            val charEdges = m.optJSONObject("characters")?.optJSONArray("edges")
            charEdges?.let { edges ->
                for (i in 0 until edges.length()) {
                    val edge = edges.optJSONObject(i) ?: continue
                    val node = edge.optJSONObject("node") ?: continue
                    val name = node.optJSONObject("name")?.optString("full", "").orEmpty()
                    if (name.isBlank()) continue
                    val charId = node.optInt("id", 0).takeIf { it > 0 }?.let { "al_c:$it" }.orEmpty()
                    val rawRole = edge.optString("role", "CAST").uppercase().trim()
                    val roleLabel = rawRole.lowercase().replaceFirstChar { it.uppercase() }
                    val vaName = edge.optJSONArray("voiceActors")
                        ?.optJSONObject(0)
                        ?.optJSONObject("name")
                        ?.optString("full", "")
                        ?.takeIf { it.isNotBlank() && it != "null" }
                        .orEmpty()
                    cast.add(
                        UnifiedCastMember(
                            name = name,
                            role = roleLabel,
                            imageUrl = node.optJSONObject("image")?.let { img ->
                                img.optString("large").takeIf { it.isNotBlank() && it != "null" }
                                    ?: img.optString("medium").takeIf { it.isNotBlank() && it != "null" }
                            },
                            id = charId,
                            secondaryLabel = if (vaName.isNotBlank()) "VA: $vaName" else "",
                            roleCategory = rawRole,
                            order = i
                        )
                    )
                }
            }
            val castComplete = charEdges != null
            val verifiedCast = com.example.domain.CastPortraitGate.verifyAndRankCast(cast, summary.mediaType)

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
                    } else if (relType in setOf("ADAPTATION", "PARENT", "SPIN_OFF", "ALTERNATIVE")) {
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
                cast = verifiedCast,
                castComplete = castComplete,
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
            // Preserve the entire main PREQUEL/SEQUEL spine (never dropping main seasons, parts,
            // or Upcoming entries for Naruto / JJK / AoT / Tokyo Revengers), while capping
            // secondary non-spine branches to direct neighbors so cold-open stays fast.
            val maxSpineNodes = 32
            val maxSpineDepth = 16
            val maxBranchNodes = 6
            val maxTotalNodes = maxSpineNodes + maxBranchNodes
            val spineIds = mutableSetOf(idInt)
            val branchIds = mutableSetOf<Int>()
            val discoveredIds = mutableSetOf(idInt)
            val directSpineIds = payload.rootNode.edges
                .filter { it.relationType == "PREQUEL" || it.relationType == "SEQUEL" }
                .mapNotNull { it.targetSummary?.providerId?.toIntOrNull() }
                .toSet()

            // Pair<nodeId, Pair<depth, isSpine>>
            val pendingBfsNodes = ArrayDeque<Pair<Int, Pair<Int, Boolean>>>()
            payload.initialFrontier.forEach { targetId ->
                if (discoveredIds.add(targetId)) {
                    val isSpine = targetId in directSpineIds
                    if (isSpine) {
                        spineIds.add(targetId)
                        pendingBfsNodes.addFirst(targetId to (1 to true))
                    } else if (branchIds.size < maxBranchNodes) {
                        branchIds.add(targetId)
                        pendingBfsNodes.addLast(targetId to (1 to false))
                    }
                }
            }

            while (pendingBfsNodes.isNotEmpty() && graph.size < maxTotalNodes) {
                val batch = mutableListOf<Pair<Int, Pair<Int, Boolean>>>()
                val uncachedIds = mutableListOf<Int>()
                while (pendingBfsNodes.isNotEmpty() && batch.size < 6 && (graph.size + batch.size) <= maxTotalNodes) {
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

                for ((nodeId, meta) in batch) {
                    val (depth, isSpine) = meta
                    val cachedNode = franchiseNodeCache[nodeId] ?: continue
                    val nodeKey = CanonicalMediaMatcher.canonicalKey(cachedNode.summary.source, cachedNode.summary.providerId)
                    graph[nodeKey] = cachedNode

                    for (edge in cachedNode.edges) {
                        val target = edge.targetSummary ?: continue
                        val nextId = target.providerId.toIntOrNull() ?: continue
                        if (edge.relationType !in FranchiseTimelineResolver.TRAVERSED_RELATIONS ||
                            !FranchiseTimelineResolver.isValidTimelineEntry(target)
                        ) {
                            continue
                        }
                        val nextIsSpine = edge.relationType == "PREQUEL" || edge.relationType == "SEQUEL"
                        if (nextIsSpine) {
                            if (depth >= maxSpineDepth || spineIds.size >= maxSpineNodes) continue
                            if (discoveredIds.add(nextId)) {
                                spineIds.add(nextId)
                                pendingBfsNodes.addFirst(nextId to ((depth + 1) to true))
                            }
                        } else if (isSpine && branchIds.size < maxBranchNodes) {
                            // Only follow direct 1-hop secondary branches off the main spine during cold open.
                            if (discoveredIds.add(nextId)) {
                                branchIds.add(nextId)
                                pendingBfsNodes.addLast(nextId to (1 to false))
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
                extras = resolvedTimeline.extras,
                castFetchedComplete = payload.castComplete
            )
        )
    }

    /**
     * Lightweight radar-only GraphQL query: fetches only airing schedule & status fields
     * (no cast, images, relations, or synopsis) to protect AniList rate limits.
     */
    suspend fun fetchScheduleLight(
        providerId: String,
        mediaType: String
    ): ProviderResult<LightweightAiringSchedule> {
        val idInt = providerId.toIntOrNull()
            ?: return ProviderResult.Error("anomaly", "Invalid AniList ID: $providerId")
        val type = if (mediaType.lowercase() in setOf("manga", "manhwa", "manhua", "webtoon", "comic", "novel", "light_novel")) "MANGA" else "ANIME"
        val query = """
            query (${'$'}id: Int, ${'$'}type: MediaType) {
              Media(id: ${'$'}id, type: ${'$'}type) {
                id
                status
                episodes
                chapters
                startDate { year month day }
                nextAiringEpisode { airingAt episode }
              }
            }
        """.trimIndent()
        val vars = JSONObject().put("id", idInt).put("type", type)
        return executeGraphQl(query, vars) { data ->
            val media = data.optJSONObject("Media") ?: throw IllegalStateException("Missing Media")
            val rawStatus = media.optString("status", "")
            val status = when (rawStatus.uppercase()) {
                "RELEASING" -> "airing"
                "NOT_YET_RELEASED" -> "upcoming"
                "FINISHED" -> "finished"
                "CANCELLED" -> "cancelled"
                "HIATUS" -> "hiatus"
                else -> "unknown"
            }
            val nextAir = media.optJSONObject("nextAiringEpisode")
            val nextAt = nextAir?.optLong("airingAt", -1L)?.takeIf { it > 0L }?.times(1000L)
            val nextEp = nextAir?.optInt("episode", 0)?.takeIf { it > 0 }
            val total = if (type == "MANGA") {
                media.optInt("chapters", 0).takeIf { it > 0 }
            } else {
                media.optInt("episodes", 0).takeIf { it > 0 }
            }
            val aired = when {
                nextEp != null && nextEp > 1 -> nextEp - 1
                status == "finished" -> total
                status == "upcoming" -> 0
                else -> null
            }
            val sd = media.optJSONObject("startDate")
            val releaseDate = sd?.optInt("year", 0)?.takeIf { it > 0 }?.let { y ->
                val m = sd.optInt("month", 0)
                val d = sd.optInt("day", 0)
                when {
                    m > 0 && d > 0 -> "%04d-%02d-%02d".format(y, m, d)
                    m > 0 -> "%04d-%02d".format(y, m)
                    else -> "%04d".format(y)
                }
            }.orEmpty()
            LightweightAiringSchedule(
                nextAiringAtUtcMs = nextAt,
                nextAiringEp = nextEp,
                airedCount = aired,
                airingStatus = status,
                isOngoing = status == "airing",
                totalEpisodes = total,
                releaseDate = releaseDate
            )
        }
    }

    /**
     * Fetches verified AniList metadata and streaming episode titles strictly capped at [maxEp]
     * so recap prompts never receive titles/info past the user's logged progress.
     */
    suspend fun fetchVerifiedEpisodesUpTo(
        providerId: String,
        mediaType: String,
        maxEp: Int
    ): ProviderResult<VerifiedRecapContext> {
        val idInt = providerId.toIntOrNull()
            ?: return ProviderResult.Error("anomaly", "Invalid AniList ID: $providerId")
        val type = if (mediaType.equals("manga", ignoreCase = true)) "MANGA" else "ANIME"
        val safeMax = maxEp.coerceAtLeast(1)
        val query = """
            query (${'$'}id: Int, ${'$'}type: MediaType) {
              Media(id: ${'$'}id, type: ${'$'}type) {
                title { english romaji }
                description(asHtml: false)
                streamingEpisodes { title thumbnail }
              }
            }
        """.trimIndent()
        val vars = JSONObject().put("id", idInt).put("type", type)
        return executeGraphQl(query, vars) { data ->
            val media = data.optJSONObject("Media") ?: throw IllegalStateException("Missing Media")
            val tObj = media.optJSONObject("title")
            val title = tObj?.optString("english", "")?.takeIf { it.isNotBlank() && !it.equals("null", true) }
                ?: tObj?.optString("romaji", "")?.takeIf { it.isNotBlank() && !it.equals("null", true) }
                ?: ""
            val rawDesc = media.optString("description", "").takeIf { !it.equals("null", true) }.orEmpty()
            val cleanSynopsis = NovaTextUtils.sanitizePlainText(rawDesc).take(900)
            val parsedEps = mutableListOf<VerifiedEpisodeInfo>()
            val arr = media.optJSONArray("streamingEpisodes")
            if (arr != null && type != "MANGA") {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val rawTitle = item.optString("title", "").trim()
                    if (rawTitle.isBlank()) continue
                    val parsed = parseStreamingEpisodeTitle(rawTitle) ?: continue
                    val (epNum, cleanTitle) = parsed
                    if (epNum in 1..safeMax) {
                        val thumb = item.optString("thumbnail", "")
                            .trim()
                            .takeIf { it.startsWith("https://") || it.startsWith("http://") }
                            ?.replaceFirst("http://", "https://")
                        parsedEps.add(
                            VerifiedEpisodeInfo(
                                number = epNum,
                                title = cleanTitle.ifBlank { rawTitle },
                                stillPath = thumb
                            )
                        )
                    }
                }
            }
            VerifiedRecapContext(
                providerTitle = title,
                seriesSynopsis = cleanSynopsis,
                episodes = parsedEps.distinctBy { it.number }.sortedBy { it.number }
            )
        }
    }

    private data class BaseDetailPayload(
        val summary: UnifiedMediaSummary,
        val fullSynopsis: String,
        val airedCount: Int?,
        val cast: List<UnifiedCastMember>,
        val castComplete: Boolean,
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

        val proxyUrl = apiConfig.aniListProxyUrl?.takeIf { now >= proxyBypassUntilMs }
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
                        val retryAfter = response.header("Retry-After")?.toLongOrNull() ?: 8L
                        val jitterMs = (Math.random() * 700.0).toLong()
                        val cooldownMs = (retryAfter * 1000L + jitterMs).coerceIn(4_000L, 60_000L)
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

        val relationHints = buildList {
            m.optJSONObject("relations")?.optJSONArray("edges")?.let { edges ->
                for (i in 0 until edges.length().coerceAtMost(24)) {
                    val edge = edges.optJSONObject(i) ?: continue
                    val relType = edge.optString("relationType", "").trim().uppercase()
                    val node = edge.optJSONObject("node") ?: continue
                    val targetId = node.optInt("id", 0).takeIf { it > 0 }?.toString() ?: continue
                    val nodeTitleObj = node.optJSONObject("title")
                    val nodeTitle = nodeTitleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }
                        ?: nodeTitleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }
                        ?: ""
                    val nodeStatus = when (node.optString("status", "").uppercase()) {
                        "RELEASING" -> "airing"
                        "FINISHED" -> "finished"
                        "NOT_YET_RELEASED" -> "upcoming"
                        "HIATUS" -> "hiatus"
                        else -> "unknown"
                    }
                    add(
                        UnifiedRelationHint(
                            relationType = relType,
                            targetSource = "anilist",
                            targetProviderId = targetId,
                            targetFormat = node.optString("format", "").takeIf { it.isNotBlank() && it != "null" }?.uppercase(),
                            targetMediaType = node.optString("type", "").lowercase(),
                            targetTitle = NovaTextUtils.sanitizePlainText(nodeTitle),
                            targetStatus = nodeStatus
                        )
                    )
                }
            }
        }

        return UnifiedMediaSummary(
            source = "anilist",
            providerId = m.optInt("id").toString(),
            mediaType = mediaType,
            title = displayTitle,
            altTitles = alts,
            posterUrl = posterUrl,
            backdropUrl = bannerUrl,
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
            voteCount = if (m.isNull("favourites")) null else m.optInt("favourites", 0).takeIf { it >= 0 },
            relationHints = relationHints
        )
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = NovaHttpPool.derive(
            connectTimeoutSec = 8L,
            readTimeoutSec = 10L,
            writeTimeoutSec = 8L,
            retryOnConnectionFailure = true
        )

        private val EXPLICIT_EP_LABEL_REGEX = Regex(
            """\b(?:episode|ep\.?)\s*(?<!\d)(\d+)(?!\d)(?:\s*[-–:.]\s*(.*))?$""",
            RegexOption.IGNORE_CASE
        )
        private val FALLBACK_LEADING_EP_REGEX = Regex(
            """^\s*(?<!\d)(\d{1,4})(?!\d)\s*[-–:.]\s*(.+)$"""
        )

        /**
         * Strictly parses AniList `streamingEpisodes` titles without digit backtracking:
         * - `"Episode 1"` -> `(1, "")`
         * - `"Episode 10"` -> `(10, "")` (never `0` or `1`)
         * - `"Episode 12 - The Turn"` -> `(12, "The Turn")`
         * - `"Ep. 03 - Title"` -> `(3, "Title")`
         */
        internal fun parseStreamingEpisodeTitle(rawTitle: String): Pair<Int, String>? {
            val trimmed = rawTitle.trim()
            if (trimmed.isEmpty()) return null
            EXPLICIT_EP_LABEL_REGEX.find(trimmed)?.let { m ->
                val num = m.groupValues.getOrNull(1)?.toIntOrNull()
                if (num != null && num in 1..9999) {
                    val rest = m.groupValues.getOrNull(2)?.trim().orEmpty()
                    return num to rest
                }
            }
            // Conservative fallback ONLY for leading "03 - Title" patterns (skips years like 2024 in prose)
            FALLBACK_LEADING_EP_REGEX.find(trimmed)?.let { m ->
                val num = m.groupValues.getOrNull(1)?.toIntOrNull()
                if (num != null && num in 1..1900) {
                    val rest = m.groupValues.getOrNull(2)?.trim().orEmpty()
                    return num to rest
                }
            }
            return null
        }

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
    private val httpClient: OkHttpClient = AniListClient.defaultHttpClient(),
    private val apiConfig: ApiConfigProvider = ApiConfigRegistry.current
) {
    @Volatile private var cooldownUntilMs: Long = 0L
    private val listEtagCache = java.util.Collections.synchronizedMap(
        object : java.util.LinkedHashMap<String, Pair<String, List<UnifiedMediaSummary>>>(128, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Pair<String, List<UnifiedMediaSummary>>>?
            ): Boolean = size > 120
        }
    )
    private val listNegativeCache = ConcurrentHashMap<String, Long>()
    private val listCoalescer = SingleFlightCoalescer<ProviderResult<List<UnifiedMediaSummary>>>()

    fun isCoolingDown(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs < cooldownUntilMs

    fun cooldownRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Long =
        ((cooldownUntilMs - nowMs).coerceAtLeast(0L) + 999L) / 1000L

    fun clearCooldown() {
        cooldownUntilMs = 0L
    }

    fun cancelInFlight() {
        listCoalescer.cancelAll()
    }

    fun close() {
        listCoalescer.close()
    }

    private val rawCredential: String
        get() = runCatching {
            apiConfig.tmdbApiKey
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
        get() = apiConfig.tmdbBaseUrl
    private val imageBaseUrl: String
        get() = apiConfig.tmdbImageBaseUrl
    private val rateLimiter = ProviderRateLimiter(minIntervalMs = 220L, maxRequestsPerWindow = 32, windowMs = 10_000L)
    private val logTag = "NOVA_TMDB"

    private fun logMisconfigured(endpoint: String) {
        Log.e(logTag, "TMDB NOT CONFIGURED for $endpoint (keyLen=${rawCredential.length}, isBearer=$isBearerToken). Configure key via ApiConfigProvider / Secrets.")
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
            Log.i(logTag, "TMDB config status: configured=$isConfigured, mode=$mode, keyLen=${rawCredential.length}, proxy=${apiConfig.isUsingProxy}, apiBase=$baseUrl, imgBase=$imageBaseUrl")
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
     * Fetches the official collection title so franchise-logo resolution can confirm a collection
     * truly represents the whole franchise rather than one sub-series (e.g., Avengers vs MCU).
     */
    suspend fun fetchCollectionName(collectionId: String): String? = withContext(Dispatchers.IO) {
        if (!isConfigured || collectionId.isBlank() || isCoolingDown()) return@withContext null
        rateLimiter.awaitSlot()
        try {
            val req = buildRequest("/collection/$collectionId?language=en-US")
            httpClient.newCall(req).awaitResponse().use { res ->
                if (res.code == 429) {
                    val retryAfter = res.header("Retry-After")?.toLongOrNull() ?: 3L
                    cooldownUntilMs = System.currentTimeMillis() + (retryAfter * 1000L).coerceIn(2_500L, 30_000L)
                    return@withContext null
                }
                if (!res.isSuccessful) return@withContext null
                val body = res.body?.string().orEmpty()
                if (body.isBlank()) return@withContext null
                JSONObject(body).optString("name", "").takeIf { it.isNotBlank() && it != "null" }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.d(logTag, "TMDB collection name check skipped for $collectionId: ${t.message}")
            null
        }
    }

    /**
     * Lightweight radar-only TMDB fetch: omits credits/images/videos/recommendations
     * to keep payload tiny and minimize rate-limit pressure.
     */
    suspend fun fetchScheduleLight(
        providerId: String,
        mediaType: String,
        seasonNumber: Int? = null
    ): ProviderResult<LightweightAiringSchedule> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext ProviderResult.Error("auth", "TMDB not configured")
        if (isCoolingDown()) {
            return@withContext ProviderResult.Error("api_limit", "TMDB resting (${cooldownRemainingSeconds()}s)", 429)
        }
        val isMovie = mediaType.equals("movie", ignoreCase = true)
        val path = if (isMovie) "/movie/$providerId?language=en-US" else "/tv/$providerId?language=en-US"
        rateLimiter.awaitSlot()
        try {
            val req = buildRequest(path)
            httpClient.newCall(req).awaitResponse().use { res ->
                if (res.code == 429) {
                    val retryAfter = res.header("Retry-After")?.toLongOrNull() ?: 5L
                    val jitterMs = (Math.random() * 600.0).toLong()
                    cooldownUntilMs = System.currentTimeMillis() + (retryAfter * 1000L + jitterMs).coerceIn(3_000L, 60_000L)
                    return@withContext ProviderResult.Error("api_limit", "TMDB rate limit reached", 429)
                }
                if (res.code == 404) {
                    return@withContext ProviderResult.Error("not_found", "TMDB entry not found", 404)
                }
                if (!res.isSuccessful) {
                    return@withContext ProviderResult.Error("sync", "TMDB HTTP ${res.code}", res.code)
                }
                val root = JSONObject(res.body?.string().orEmpty())
                if (isMovie) {
                    val relDate = root.optString("release_date", "").takeIf { !it.equals("null", true) }.orEmpty()
                    val rawStatus = root.optString("status", "").lowercase()
                    val isUpcoming = rawStatus in setOf("planned", "in production", "post production", "rumored") ||
                        com.example.domain.MediaTerminology.isFutureReleaseDate(relDate)
                    return@withContext ProviderResult.Success(
                        LightweightAiringSchedule(
                            nextAiringAtUtcMs = null,
                            nextAiringEp = null,
                            airedCount = if (isUpcoming) 0 else 1,
                            airingStatus = if (isUpcoming) "upcoming" else "finished",
                            isOngoing = false,
                            totalEpisodes = 1,
                            releaseDate = relDate
                        )
                    )
                }
                val rawStatus = root.optString("status", "").lowercase()
                val nextObj = root.optJSONObject("next_episode_to_air")
                val lastObj = root.optJSONObject("last_episode_to_air")
                val nextAirDate = nextObj?.optString("air_date", "")?.takeIf { !it.equals("null", true) }.orEmpty()
                val nextEpNum = nextObj?.optInt("episode_number", 0)?.takeIf { it > 0 }
                val nextAirUtcMs = nextAirDate.takeIf { it.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) }?.let { d ->
                    runCatching {
                        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                            timeZone = java.util.TimeZone.getTimeZone("UTC")
                        }
                        // Default midday UTC so date-only TV schedules align cleanly across timezones
                        (fmt.parse(d)?.time ?: return@runCatching null) + 12L * 3_600_000L
                    }.getOrNull()
                }
                val totalEps = root.optInt("number_of_episodes", 0).takeIf { it > 0 }
                val totalSeasons = root.optInt("number_of_seasons", 1).coerceAtLeast(1)
                val targetSeason = seasonNumber?.coerceAtLeast(1)
                val lastSeason = lastObj?.optInt("season_number", 1) ?: 1
                val lastEp = lastObj?.optInt("episode_number", 0) ?: 0
                val airedCount = when {
                    lastEp > 0 && targetSeason != null && lastSeason == targetSeason -> lastEp
                    lastEp > 0 && targetSeason == null && totalSeasons == 1 && lastSeason == 1 -> lastEp
                    lastEp > 0 && targetSeason == null && lastSeason >= 1 -> lastEp
                    else -> null
                }
                val airingStatus = when {
                    rawStatus.contains("returning") || nextObj != null -> "airing"
                    rawStatus.contains("hiatus") -> "hiatus"
                    rawStatus.contains("ended") || rawStatus.contains("canceled") -> "finished"
                    rawStatus.contains("in production") || rawStatus.contains("planned") -> "upcoming"
                    else -> "unknown"
                }
                val firstAir = root.optString("first_air_date", "").takeIf { !it.equals("null", true) }.orEmpty()
                ProviderResult.Success(
                    LightweightAiringSchedule(
                        nextAiringAtUtcMs = nextAirUtcMs,
                        nextAiringEp = nextEpNum,
                        airedCount = airedCount,
                        airingStatus = airingStatus,
                        isOngoing = airingStatus == "airing",
                        totalEpisodes = totalEps,
                        releaseDate = firstAir
                    )
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (io: IOException) {
            ProviderResult.Error("network", "Offline or timeout reaching TMDB")
        } catch (t: Throwable) {
            ProviderResult.Error("anomaly", t.message ?: "TMDB schedule error")
        }
    }

    /**
     * Fetches verified TMDB season episode titles/overviews (or movie overview) strictly capped
     * at [maxEp] so recap generation never sees episodes beyond the user's current progress.
     */
    suspend fun fetchVerifiedEpisodesUpTo(
        providerId: String,
        mediaType: String,
        seasonNumber: Int,
        maxEp: Int
    ): ProviderResult<VerifiedRecapContext> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext ProviderResult.Error("auth", "TMDB not configured")
        if (isCoolingDown()) {
            return@withContext ProviderResult.Error("api_limit", "TMDB resting (${cooldownRemainingSeconds()}s)", 429)
        }
        val isMovie = mediaType.equals("movie", ignoreCase = true)
        val safeSeason = seasonNumber.coerceAtLeast(1)
        val safeMax = maxEp.coerceAtLeast(1)
        val path = if (isMovie) {
            "/movie/$providerId?language=en-US"
        } else {
            "/tv/$providerId/season/$safeSeason?language=en-US"
        }
        rateLimiter.awaitSlot()
        try {
            val req = buildRequest(path)
            httpClient.newCall(req).awaitResponse().use { res ->
                if (res.code == 429) {
                    val retryAfter = res.header("Retry-After")?.toLongOrNull() ?: 5L
                    val jitterMs = (Math.random() * 600.0).toLong()
                    cooldownUntilMs = System.currentTimeMillis() + (retryAfter * 1000L + jitterMs).coerceIn(3_000L, 60_000L)
                    return@withContext ProviderResult.Error("api_limit", "TMDB rate limit reached", 429)
                }
                if (!res.isSuccessful) {
                    return@withContext ProviderResult.Error("sync", "TMDB HTTP ${res.code}", res.code)
                }
                val root = JSONObject(res.body?.string().orEmpty())
                if (isMovie) {
                    val title = root.optString("title", "").takeIf { !it.equals("null", true) }.orEmpty()
                    val overview = NovaTextUtils.sanitizePlainText(
                        root.optString("overview", "").takeIf { !it.equals("null", true) }.orEmpty()
                    ).take(1200)
                    return@withContext ProviderResult.Success(
                        VerifiedRecapContext(
                            providerTitle = title,
                            seriesSynopsis = overview,
                            episodes = emptyList()
                        )
                    )
                }
                val seasonName = root.optString("name", "").takeIf { !it.equals("null", true) }.orEmpty()
                val seasonPosterPath = root.optString("poster_path", "").takeIf { it.isNotBlank() && !it.equals("null", true) }
                val overview = NovaTextUtils.sanitizePlainText(
                    root.optString("overview", "").takeIf { !it.equals("null", true) }.orEmpty()
                ).take(900)
                val eps = mutableListOf<VerifiedEpisodeInfo>()
                val arr = root.optJSONArray("episodes")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val epObj = arr.optJSONObject(i) ?: continue
                        val epNum = epObj.optInt("episode_number", 0)
                        if (epNum !in 1..safeMax) continue
                        val epName = epObj.optString("name", "").takeIf { !it.equals("null", true) }.orEmpty()
                        val epOv = NovaTextUtils.sanitizePlainText(
                            epObj.optString("overview", "").takeIf { !it.equals("null", true) }.orEmpty()
                        ).take(320)
                        val stillPath = epObj.optString("still_path", "")
                            .takeIf { it.isNotBlank() && !it.equals("null", true) }
                        eps.add(
                            VerifiedEpisodeInfo(
                                number = epNum,
                                title = epName.ifBlank { "Episode $epNum" },
                                overview = epOv,
                                season = safeSeason,
                                stillPath = stillPath
                            )
                        )
                    }
                }
                ProviderResult.Success(
                    VerifiedRecapContext(
                        providerTitle = seasonName,
                        seriesSynopsis = overview,
                        episodes = eps.sortedBy { it.number },
                        seasonPosterPath = seasonPosterPath
                    )
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (io: IOException) {
            ProviderResult.Error("network", "Offline or timeout reaching TMDB")
        } catch (t: Throwable) {
            ProviderResult.Error("anomaly", t.message ?: "TMDB episode fetch error")
        }
    }

    /** Self-healing single-episode still lookup used by MediaRehydrationCoordinator on 404/restore. */
    suspend fun fetchEpisodeStillPath(
        tvProviderId: String,
        seasonNumber: Int,
        episodeNumber: Int
    ): ProviderResult<String?> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext ProviderResult.Error("source", "TMDB unavailable")
        if (isCoolingDown()) {
            return@withContext ProviderResult.Error("api_limit", "Cooling down (${cooldownRemainingSeconds()}s)", 429)
        }
        try {
            rateLimiter.awaitSlot()
            val req = buildRequest("/tv/$tvProviderId/season/${seasonNumber.coerceAtLeast(0)}/episode/$episodeNumber/images")
            httpClient.newCall(req).awaitResponse().use { res ->
                if (res.code == 429) {
                    val waitSec = res.header("Retry-After")?.toLongOrNull()?.coerceIn(2L, 45L) ?: 8L
                    cooldownUntilMs = System.currentTimeMillis() + waitSec * 1000L
                    return@withContext ProviderResult.Error("api_limit", "TMDB 429", 429)
                }
                if (res.code == 404) return@withContext ProviderResult.Error("not_found", "TMDB 404", 404)
                if (!res.isSuccessful) return@withContext ProviderResult.Error("sync", "TMDB HTTP ${res.code}", res.code)
                val root = JSONObject(res.body?.string().orEmpty())
                val stills = root.optJSONArray("stills")
                var bestPath: String? = null
                var bestWidth = -1
                if (stills != null) {
                    for (i in 0 until stills.length()) {
                        val s = stills.optJSONObject(i) ?: continue
                        val fp = s.optString("file_path", "").takeIf { it.isNotBlank() && !it.equals("null", true) } ?: continue
                        val w = s.optInt("width", 0)
                        if (w > bestWidth) {
                            bestWidth = w
                            bestPath = fp
                        }
                    }
                }
                ProviderResult.Success(bestPath)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (io: IOException) {
            ProviderResult.Error("network", "Offline")
        } catch (t: Throwable) {
            ProviderResult.Error("anomaly", t.message ?: "TMDB still error")
        }
    }

    /** Fetches high-res movie backdrop/still paths for Act 1..3/Ending pages. */
    suspend fun fetchMovieBackdropPaths(movieProviderId: String, maxCount: Int = 6): ProviderResult<List<String>> =
        withContext(Dispatchers.IO) {
            if (!isConfigured) return@withContext ProviderResult.Error("source", "TMDB unavailable")
            if (isCoolingDown()) {
                return@withContext ProviderResult.Error("api_limit", "Cooling down (${cooldownRemainingSeconds()}s)", 429)
            }
            try {
                rateLimiter.awaitSlot()
                val req = buildRequest("/movie/$movieProviderId/images?include_image_language=en,null")
                httpClient.newCall(req).awaitResponse().use { res ->
                    if (res.code == 429) {
                        val waitSec = res.header("Retry-After")?.toLongOrNull()?.coerceIn(2L, 45L) ?: 8L
                        cooldownUntilMs = System.currentTimeMillis() + waitSec * 1000L
                        return@withContext ProviderResult.Error("api_limit", "TMDB 429", 429)
                    }
                    if (res.code == 404) return@withContext ProviderResult.Error("not_found", "TMDB 404", 404)
                    if (!res.isSuccessful) return@withContext ProviderResult.Error("sync", "TMDB HTTP ${res.code}", res.code)
                    val root = JSONObject(res.body?.string().orEmpty())
                    val backdrops = root.optJSONArray("backdrops")
                    val scored = mutableListOf<Pair<Double, String>>()
                    if (backdrops != null) {
                        for (i in 0 until backdrops.length()) {
                            val b = backdrops.optJSONObject(i) ?: continue
                            val fp = b.optString("file_path", "").takeIf { it.isNotBlank() && !it.equals("null", true) } ?: continue
                            val w = b.optInt("width", 0)
                            val lang = b.optString("iso_639_1", "")
                            val score = (if (lang.isBlank() || lang == "null") 1000.0 else 0.0) +
                                w.toDouble() + (b.optDouble("vote_average", 0.0) * 50.0)
                            scored.add(score to fp)
                        }
                    }
                    val top = scored.sortedByDescending { it.first }
                        .map { it.second }
                        .distinct()
                        .take(maxCount.coerceIn(1, 10))
                    ProviderResult.Success(top)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (io: IOException) {
                ProviderResult.Error("network", "Offline")
            } catch (t: Throwable) {
                ProviderResult.Error("anomaly", t.message ?: "TMDB images error")
            }
        }

    /**
     * Fetches the official transparent title/franchise logo from TMDB images endpoint
     * (`/collection/{id}/images`, `/tv/{id}/images`, or `/movie/{id}/images`).
     * Routed through the shared rate limiter and cooldown gate.
     */
    suspend fun fetchFranchiseLogo(pathType: String, providerId: String): String? = withContext(Dispatchers.IO) {
        if (!isConfigured || providerId.isBlank() || isCoolingDown()) return@withContext null
        val safeType = when (pathType.lowercase()) {
            "collection" -> "collection"
            "tv", "series", "show" -> "tv"
            "movie" -> "movie"
            else -> return@withContext null
        }
        val path = "/$safeType/$providerId/images?include_image_language=en,null"
        rateLimiter.awaitSlot()
        try {
            val req = buildRequest(path)
            httpClient.newCall(req).awaitResponse().use { res ->
                if (res.code == 429) {
                    val retryAfter = res.header("Retry-After")?.toLongOrNull() ?: 3L
                    cooldownUntilMs = System.currentTimeMillis() + (retryAfter * 1000L).coerceIn(2_500L, 30_000L)
                    return@withContext null
                }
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
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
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
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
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
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return fetchList(
            "/search/tv?language=en-US&include_adult=false&page=$page&query=$encoded",
            "series",
            posterWidth,
            excludeJpAnimatedTv = false,
            excludeJpAnimatedMovies = false
        )
    }

    suspend fun fetchDetails(
        providerId: String,
        mediaType: String,
        posterWidth: Int = 500,
        seasonNumber: Int? = null
    ): ProviderResult<UnifiedMediaDetails> =
        withContext(Dispatchers.IO) {
            if (!isConfigured) return@withContext ProviderResult.Error("auth", "TMDB key not configured")
            if (isCoolingDown()) {
                return@withContext ProviderResult.Error("api_limit", "TMDB resting (${cooldownRemainingSeconds()}s)", 429)
            }
            val pathType = if (mediaType == "movie") "movie" else "tv"
            val baseProviderId = if (!pathType.equals("movie")) providerId.substringBefore("-s") else providerId
            val effectiveSeasonNumber = seasonNumber ?: if (!pathType.equals("movie") && providerId.contains("-s")) {
                providerId.substringAfter("-s", "").toIntOrNull()
            } else null
            val backoff = longArrayOf(0L, 650L, 1600L)
            var lastError: ProviderResult.Error? = null

            for (attempt in backoff.indices) {
                if (backoff[attempt] > 0) delay(backoff[attempt])
                rateLimiter.awaitSlot()
                try {
                    val appendParam = if (pathType == "movie") "credits,alternative_titles" else "credits,aggregate_credits,alternative_titles,episode_groups"
                    val request = buildRequest("/$pathType/$baseProviderId?language=en-US&append_to_response=$appendParam")
                    val rawBody = httpClient.newCall(request).awaitResponse().use { res ->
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
                            return@use null
                        }
                        res.body?.string().orEmpty()
                    } ?: continue
                    run {
                        val o = JSONObject(rawBody)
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
                        val productionCompanyIds = mutableSetOf<Int>()
                        o.optJSONArray("production_companies")?.let { arr ->
                            for (i in 0 until arr.length()) {
                                val cid = arr.optJSONObject(i)?.optInt("id", 0) ?: 0
                                if (cid > 0) productionCompanyIds.add(cid)
                            }
                        }

                        // Parse full cast (up to 80 members); prefer aggregate_credits for multi-season TV shows
                        val cast = mutableListOf<UnifiedCastMember>()
                        val aggArr = if (!isMovie) o.optJSONObject("aggregate_credits")?.optJSONArray("cast") else null
                        val stdArr = o.optJSONObject("credits")?.optJSONArray("cast")
                        val castComplete = aggArr != null || stdArr != null
                        if (aggArr != null && aggArr.length() > 0) {
                            for (i in 0 until aggArr.length().coerceAtMost(80)) {
                                val c = aggArr.optJSONObject(i) ?: continue
                                val name = c.optString("name", "").trim()
                                if (name.isBlank()) continue
                                val pid = c.optInt("id", 0).takeIf { it > 0 }?.let { "tmdb_p:$it" }.orEmpty()
                                val firstRole = c.optJSONArray("roles")?.optJSONObject(0)?.optString("character", "").orEmpty()
                                val epCount = c.optInt("total_episode_count", 0)
                                val sec = if (epCount > 0) "$epCount ${if (epCount == 1) "ep" else "eps"}" else ""
                                cast.add(
                                    UnifiedCastMember(
                                        name = name,
                                        role = firstRole,
                                        imageUrl = imageUrl(c.optString("profile_path"), 780),
                                        id = pid,
                                        secondaryLabel = sec,
                                        roleCategory = if (i < 6) "MAIN" else "CAST",
                                        order = c.optInt("order", i)
                                    )
                                )
                            }
                        } else {
                            stdArr?.let { arr ->
                                for (i in 0 until arr.length().coerceAtMost(80)) {
                                    val c = arr.optJSONObject(i) ?: continue
                                    val name = c.optString("name", "").trim()
                                    if (name.isBlank()) continue
                                    val pid = c.optInt("id", 0).takeIf { it > 0 }?.let { "tmdb_p:$it" }.orEmpty()
                                    cast.add(
                                        UnifiedCastMember(
                                            name = name,
                                            role = c.optString("character", ""),
                                            imageUrl = imageUrl(c.optString("profile_path"), 780),
                                            id = pid,
                                            roleCategory = if (i < 6) "MAIN" else "CAST",
                                            order = c.optInt("order", i)
                                        )
                                    )
                                }
                            }
                        }
                        val verifiedCast = run {
                            val resolvedCast = if (!isMovie && effectiveSeasonNumber != null && effectiveSeasonNumber > 0) {
                                val epLabelsById = cast
                                    .filter { it.id.isNotBlank() && it.secondaryLabel.isNotBlank() }
                                    .associate { it.id to it.secondaryLabel }
                                val seasonCast = fetchSeasonCreditsOrEmpty(baseProviderId, effectiveSeasonNumber, epLabelsById)
                                if (seasonCast.isNotEmpty()) seasonCast else cast
                            } else {
                                cast
                            }
                            com.example.domain.CastPortraitGate.verifyAndRankCast(
                                resolvedCast,
                                if (isMovie) "movie" else if (country.equals("KR", true)) "kdrama" else "series"
                            )
                        }

                        val altTitles = mutableListOf<String>()
                        val altRoot = o.optJSONObject("alternative_titles")
                        val altArr = if (isMovie) altRoot?.optJSONArray("titles") else altRoot?.optJSONArray("results")
                        altArr?.let { arr ->
                            for (i in 0 until arr.length().coerceAtMost(24)) {
                                val entry = arr.optJSONObject(i) ?: continue
                                val altName = NovaTextUtils.sanitizePlainText(entry.optString("title", "")).trim()
                                if (altName.length >= 2 && !altName.equals(title, ignoreCase = true)) {
                                    altTitles.add(altName)
                                }
                            }
                        }
                        val distinctAltTitles = altTitles.distinct()

                        val rawStatusForSeasons = o.optString("status", "").lowercase()
                        val nextEpObj = o.optJSONObject("next_episode_to_air")
                        val lastEpObj = o.optJSONObject("last_episode_to_air")
                        val nextEpSeason = nextEpObj?.optInt("season_number", 0)?.takeIf { it > 0 }
                        val lastEpSeason = lastEpObj?.optInt("season_number", 0)?.takeIf { it > 0 }
                        val lastEpNumber = lastEpObj?.optInt("episode_number", 0)?.takeIf { it > 0 }
                        val isShowReturning = rawStatusForSeasons.contains("returning") || nextEpObj != null
                        val todayUtcIso = com.example.domain.ReleaseEligibilityResolver.formatUtcIsoDate()

                        val volumeHintBySeason = mutableMapOf<Int, String>()
                        if (!isMovie) {
                            o.optJSONObject("episode_groups")?.optJSONArray("results")?.let { groups ->
                                for (gi in 0 until groups.length()) {
                                    val grp = groups.optJSONObject(gi) ?: continue
                                    val grpName = grp.optString("name", "").trim()
                                    val grpCount = grp.optInt("group_count", 0)
                                    val volMatch = Regex("(?i)\\bseason\\s*(\\d{1,2})\\b").find(grpName)
                                    if (volMatch != null && grpCount >= 2 &&
                                        (grpName.contains("vol", ignoreCase = true) || grpName.contains("part", ignoreCase = true))
                                    ) {
                                        val targetSn = volMatch.groupValues[1].toIntOrNull()
                                        if (targetSn != null) {
                                            volumeHintBySeason.putIfAbsent(targetSn, "Vol. 1–$grpCount")
                                        }
                                    }
                                }
                            }
                        }

                        val seasons = mutableListOf<UnifiedSeasonInfo>()
                        val seasonOverviewByNum = mutableMapOf<Int, String>()
                        val seasonAiredByNum = mutableMapOf<Int, Int>()
                        val showMediaType = if (country.equals("KR", true)) "kdrama" else "series"
                        if (!isMovie) {
                            val rawArr = o.optJSONArray("seasons")
                            val lastRegularSeasonNum = buildList {
                                rawArr?.let { arr ->
                                    for (i in 0 until arr.length()) {
                                        val s = arr.optJSONObject(i) ?: continue
                                        val sn = s.optInt("season_number", 0)
                                        if (sn > 0) add(sn)
                                    }
                                }
                            }.maxOrNull() ?: 1
                            val seasonsToVerify = mutableListOf<Int>()
                            rawArr?.let { arr ->
                                for (i in 0 until arr.length()) {
                                    val s = arr.optJSONObject(i) ?: continue
                                    val sNum = s.optInt("season_number", 0)
                                    val airDate = s.optString("air_date", "").takeIf { it != "null" }.orEmpty()
                                    val releasedByClock = com.example.domain.ReleaseEligibilityResolver.isReleasedUtc(
                                        airingAtUtcMs = null,
                                        airDateIso = airDate.ifBlank { null }
                                    )
                                    val shouldVerifySeason = sNum > 0 && releasedByClock != false && (
                                        (isShowReturning && sNum == lastRegularSeasonNum) ||
                                            sNum == nextEpSeason ||
                                            sNum == lastEpSeason ||
                                            sNum == effectiveSeasonNumber
                                        )
                                    if (shouldVerifySeason) seasonsToVerify.add(sNum)
                                }
                            }
                            val prefetchedStats: Map<Int, Pair<Int, Int>> = if (seasonsToVerify.isNotEmpty()) {
                                val sem = Semaphore(4)
                                coroutineScope {
                                    seasonsToVerify.distinct().map { sn ->
                                        async {
                                            sem.withPermit {
                                                fetchSeasonAiredStats(baseProviderId, sn, todayUtcIso)?.let { sn to it }
                                            }
                                        }
                                    }.awaitAll().filterNotNull().toMap()
                                }
                            } else emptyMap()
                            rawArr?.let { arr ->
                                for (i in 0 until arr.length()) {
                                    val s = arr.optJSONObject(i) ?: continue
                                    val sNum = s.optInt("season_number", 0)
                                    val rawEpCount = s.optInt("episode_count", 0).takeIf { it > 0 }
                                    val airDate = s.optString("air_date", "").takeIf { it != "null" }.orEmpty()
                                    val sName = s.optString("name", "Season $sNum").takeIf { it.isNotBlank() && it != "null" } ?: "Season $sNum"
                                    val sOverview = s.optString("overview", "").takeIf { it != "null" }.orEmpty()
                                    val releasedByClock = com.example.domain.ReleaseEligibilityResolver.isReleasedUtc(
                                        airingAtUtcMs = null,
                                        airDateIso = airDate.ifBlank { null }
                                    )
                                    val verifiedStats = prefetchedStats[sNum]
                                    val effectiveAnnouncedTotal = verifiedStats?.second?.takeIf { it > 0 } ?: rawEpCount
                                    val verifiedAiredForSeason = when {
                                        verifiedStats != null -> verifiedStats.first
                                        sNum == lastEpSeason && lastEpNumber != null -> lastEpNumber
                                        releasedByClock == false -> 0
                                        else -> null
                                    }
                                    if (sOverview.isNotBlank()) seasonOverviewByNum[sNum] = NovaTextUtils.sanitizePlainText(sOverview)
                                    if (verifiedAiredForSeason != null) seasonAiredByNum[sNum] = verifiedAiredForSeason
                                    val seasonIsOngoing = when {
                                        verifiedAiredForSeason == 0 -> false
                                        sNum == nextEpSeason -> true
                                        isShowReturning && sNum == lastRegularSeasonNum &&
                                            (effectiveAnnouncedTotal == null || verifiedAiredForSeason == null || verifiedAiredForSeason < effectiveAnnouncedTotal) -> true
                                        verifiedAiredForSeason != null && effectiveAnnouncedTotal != null &&
                                            verifiedAiredForSeason in 1 until effectiveAnnouncedTotal -> true
                                        else -> false
                                    }
                                    val isUpcomingRaw = when {
                                        verifiedAiredForSeason == 0 -> true
                                        releasedByClock != true -> true
                                        else -> false
                                    }
                                    val rawSeasonStatus = when {
                                        isUpcomingRaw -> "upcoming"
                                        seasonIsOngoing -> "airing"
                                        rawStatusForSeasons.contains("hiatus") && sNum == lastRegularSeasonNum -> "hiatus"
                                        else -> "finished"
                                    }
                                    val resolved = com.example.domain.ReleaseEligibilityResolver.resolveFromProvider(
                                        mediaType = showMediaType,
                                        seasonNumber = sNum,
                                        title = sName,
                                        rawEpisodeCount = effectiveAnnouncedTotal,
                                        rawAiredCount = verifiedAiredForSeason,
                                        airingStatus = rawSeasonStatus,
                                        isOngoing = seasonIsOngoing,
                                        airDateIso = airDate.ifBlank { null },
                                        nextAiringAtUtcMs = null,
                                        synopsis = sOverview
                                    )
                                    val finalSeasonStatus = when {
                                        resolved.isUpcoming -> "upcoming"
                                        seasonIsOngoing -> "airing"
                                        rawSeasonStatus == "hiatus" -> "hiatus"
                                        else -> "finished"
                                    }
                                    val seasonPosterUrl = imageUrl(s.optString("poster_path"), 780)
                                    val seasonScopedId = "$baseProviderId-s$sNum"
                                    val seasonSummary = if (sNum > 0) {
                                        UnifiedMediaSummary(
                                            source = "tmdb",
                                            providerId = seasonScopedId,
                                            mediaType = showMediaType,
                                            title = if (sName.equals("Season $sNum", ignoreCase = true)) {
                                                "${NovaTextUtils.sanitizePlainText(title)} · Season $sNum"
                                            } else {
                                                "${NovaTextUtils.sanitizePlainText(title)} · $sName"
                                            },
                                            posterUrl = seasonPosterUrl ?: imageUrl(o.optString("poster_path"), posterWidth),
                                            backdropUrl = imageUrl(o.optString("backdrop_path"), 1280, isBackdrop = true),
                                            totalEpisodes = resolved.safeTotalEpisodes,
                                            runtimeMin = runtime,
                                            providerFormat = "TV",
                                            originCountry = country,
                                            genres = genres,
                                            airingStatus = finalSeasonStatus,
                                            isOngoing = seasonIsOngoing,
                                            releaseDate = airDate,
                                            synopsis = NovaTextUtils.sanitizePlainText(sOverview),
                                            seasonNumber = sNum,
                                            seasonCount = lastRegularSeasonNum.takeIf { it > 1 },
                                            isMultiSeason = lastRegularSeasonNum > 1,
                                            englishTitle = NovaTextUtils.sanitizePlainText(title).takeIf { it.isNotBlank() }
                                        )
                                    } else null
                                    seasons.add(
                                        UnifiedSeasonInfo(
                                            seasonNumber = sNum,
                                            title = sName,
                                            episodeCount = resolved.safeTotalEpisodes,
                                            providerId = seasonScopedId,
                                            source = "tmdb",
                                            airingStatus = finalSeasonStatus,
                                            posterUrl = seasonPosterUrl,
                                            year = airDate.take(4),
                                            isUpcoming = resolved.isUpcoming,
                                            isCurrent = if (effectiveSeasonNumber != null) {
                                                sNum == effectiveSeasonNumber
                                            } else if (lastEpSeason != null) {
                                                sNum == lastEpSeason
                                            } else {
                                                sNum == 1
                                            },
                                            summary = seasonSummary,
                                            airDate = airDate,
                                            courNumber = resolved.courNumber,
                                            announcedTotalCours = resolved.announcedTotalCours,
                                            plannedReleaseLabel = resolved.plannedReleaseLabel,
                                            episodeCountStatus = resolved.episodeCountStatus.wireValue,
                                            verifiedAiredCount = resolved.verifiedAiredCount,
                                            scheduledUpcomingCount = resolved.scheduledUpcomingCount,
                                            releaseEligibilityState = resolved.releaseEligibilityState.wireValue,
                                            partGroupLabel = volumeHintBySeason[sNum]
                                        )
                                    )
                                }
                            }
                        }
                        val rawRegularSeasons = seasons
                            .filter {
                                it.seasonNumber > 0 &&
                                    it.releaseEligibilityState != com.example.domain.ReleaseEligibilityState.SPECIALS_ONLY.wireValue
                            }
                            .ifEmpty { seasons.filter { it.seasonNumber > 0 } }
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
                            seasons.filter {
                                it.seasonNumber == 0 ||
                                    it.releaseEligibilityState == com.example.domain.ReleaseEligibilityState.SPECIALS_ONLY.wireValue
                            }.map { sp ->
                                UnifiedRelation(
                                    relationType = "SPECIAL",
                                    summary = UnifiedMediaSummary(
                                        source = "tmdb",
                                        providerId = sp.providerId,
                                        mediaType = showMediaType,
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
                        val rawReleaseDate = if (isMovie) o.optString("release_date") else o.optString("first_air_date")
                        val rawStatusStr = o.optString("status", "")
                        val (normStatus, normStatusLabel) = com.example.domain.FranchiseCrossCheckGate.normalizeTmdbStatus(
                            rawStatus = rawStatusStr,
                            releaseDate = rawReleaseDate
                        )
                        val collectionObj = if (isMovie) o.optJSONObject("belongs_to_collection") else null
                        val belongsToCollectionId = collectionObj
                            ?.optInt("id", 0)
                            ?.takeIf { it > 0 }
                            ?.toString()
                        val collectionName = collectionObj
                            ?.optString("name", "")
                            ?.takeIf { it.isNotBlank() && it != "null" }
                        val totalSeasons = if (isMovie) null else o.optInt("number_of_seasons", 0).takeIf { it > 0 } ?: regularSeasons.size.takeIf { it > 0 }
                        val activeSeasonInfo = if (!isMovie && effectiveSeasonNumber != null && effectiveSeasonNumber > 0) {
                            regularSeasons.firstOrNull { it.seasonNumber == effectiveSeasonNumber }
                        } else null
                        val activeSeasonOverview = activeSeasonInfo?.let { seasonOverviewByNum[it.seasonNumber] }?.takeIf { it.isNotBlank() }
                        val effectiveSynopsis = activeSeasonOverview ?: fullSynopsis
                        val effectiveTitle = if (activeSeasonInfo != null && activeSeasonInfo.title.isNotBlank()) {
                            if (activeSeasonInfo.title.equals("Season ${activeSeasonInfo.seasonNumber}", ignoreCase = true)) {
                                "${NovaTextUtils.sanitizePlainText(title)} · ${activeSeasonInfo.label}"
                            } else {
                                "${NovaTextUtils.sanitizePlainText(title)} · ${activeSeasonInfo.title}"
                            }
                        } else {
                            NovaTextUtils.sanitizePlainText(title)
                        }
                        val summary = UnifiedMediaSummary(
                            source = "tmdb",
                            providerId = if (activeSeasonInfo != null) "$baseProviderId-s${activeSeasonInfo.seasonNumber}" else baseProviderId,
                            mediaType = resolvedMediaType,
                            title = effectiveTitle,
                            altTitles = distinctAltTitles,
                            posterUrl = activeSeasonInfo?.posterUrl ?: imageUrl(o.optString("poster_path"), posterWidth),
                            backdropUrl = imageUrl(o.optString("backdrop_path"), 1400, isBackdrop = true),
                            publicRating = o.optDouble("vote_average", 0.0).toFloat().takeIf { it > 0f },
                            totalEpisodes = when {
                                resolvedMediaType == "movie" -> 1
                                activeSeasonInfo != null -> activeSeasonInfo.episodeCount
                                else -> o.optInt("number_of_episodes", 0).takeIf { it > 0 }
                            },
                            runtimeMin = runtime,
                            providerFormat = if (resolvedMediaType == "movie") "MOVIE" else "TV",
                            originCountry = country,
                            genres = genres,
                            airingStatus = activeSeasonInfo?.airingStatus ?: normStatus,
                            isOngoing = if (activeSeasonInfo != null) activeSeasonInfo.airingStatus == "airing" else normStatus == "airing",
                            releaseDate = activeSeasonInfo?.airDate?.ifBlank { rawReleaseDate }.orEmpty().ifBlank { rawReleaseDate }.takeIf { !it.equals("null", true) }.orEmpty(),
                            synopsis = effectiveSynopsis,
                            seasonNumber = activeSeasonInfo?.seasonNumber,
                            seasonCount = totalSeasons,
                            isMultiSeason = (totalSeasons ?: 1) > 1,
                            englishTitle = NovaTextUtils.sanitizePlainText(title).takeIf { it.isNotBlank() },
                            belongsToCollectionId = belongsToCollectionId,
                            collectionName = collectionName,
                            productionCompanyIds = productionCompanyIds,
                            releaseStatusLabel = if (activeSeasonInfo?.isUpcoming == true) "UPCOMING" else normStatusLabel
                        )
                        return@withContext ProviderResult.Success(
                            UnifiedMediaDetails(
                                summary = summary,
                                hook = NovaTextUtils.buildHook(effectiveSynopsis),
                                fullSynopsis = effectiveSynopsis,
                                network = network,
                                totalSeasons = totalSeasons,
                                airedCount = activeSeasonInfo?.let { seasonAiredByNum[it.seasonNumber] ?: it.verifiedAiredCount },
                                cast = verifiedCast,
                                seasons = if (isMovie) emptyList() else regularSeasons,
                                extras = specialSeasonsExtras,
                                belongsToCollectionId = belongsToCollectionId,
                                productionCompanyIds = productionCompanyIds,
                                releaseStatusLabel = summary.releaseStatusLabel,
                                castFetchedComplete = castComplete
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
     * Fetches lightweight TMDB season episode air dates to compute exact `(airedCount, announcedTotal)`.
     * Never throws; returns `null` when unavailable so caller falls back safely.
     */
    private suspend fun fetchSeasonAiredStats(
        providerId: String,
        seasonNumber: Int,
        todayUtcIso: String
    ): Pair<Int, Int>? = withContext(Dispatchers.IO) {
        if (!isConfigured || isCoolingDown()) return@withContext null
        runCatching {
            rateLimiter.awaitSlot()
            val req = buildRequest("/tv/$providerId/season/$seasonNumber?language=en-US")
            httpClient.newCall(req).awaitResponse().use { res ->
                if (!res.isSuccessful) return@use null
                val root = JSONObject(res.body?.string().orEmpty())
                val eps = root.optJSONArray("episodes") ?: return@use null
                val total = eps.length()
                if (total <= 0) return@use (0 to 0)
                var aired = 0
                for (i in 0 until total) {
                    val ep = eps.optJSONObject(i) ?: continue
                    val epAir = ep.optString("air_date", "").takeIf { !it.equals("null", true) }.orEmpty()
                    if (epAir.length >= 10 && epAir.take(10) <= todayUtcIso) {
                        aired++
                    }
                }
                aired to total
            }
        }.getOrNull()
    }

    /**
     * Fetches season-scoped TMDB credits (`/tv/{id}/season/{s}/credits`) so K-Dramas and
     * multi-season live-action series show the exact actors for the active season.
     * Falls back silently to an empty list when unavailable.
     */
    private suspend fun fetchSeasonCreditsOrEmpty(
        providerId: String,
        seasonNumber: Int,
        fallbackSecondaryByPersonId: Map<String, String> = emptyMap()
    ): List<UnifiedCastMember> =
        runCatching {
            rateLimiter.awaitSlot()
            val req = buildRequest("/tv/$providerId/season/$seasonNumber/credits?language=en-US")
            httpClient.newCall(req).awaitResponse().use { res ->
                if (!res.isSuccessful) return@runCatching emptyList()
                val obj = JSONObject(res.body?.string().orEmpty())
                val arr = obj.optJSONArray("cast") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until arr.length().coerceAtMost(80)) {
                        val c = arr.optJSONObject(i) ?: continue
                        val name = c.optString("name", "").trim()
                        if (name.isBlank()) continue
                        val pid = c.optInt("id", 0).takeIf { it > 0 }?.let { "tmdb_p:$it" }.orEmpty()
                        val epCount = c.optInt("total_episode_count", 0)
                        val secondaryLabel = if (epCount > 0) {
                            "$epCount ${if (epCount == 1) "ep" else "eps"}"
                        } else {
                            fallbackSecondaryByPersonId[pid].orEmpty()
                        }
                        add(
                            UnifiedCastMember(
                                name = name,
                                role = c.optString("character", ""),
                                imageUrl = imageUrl(c.optString("profile_path"), 780),
                                id = pid,
                                secondaryLabel = secondaryLabel,
                                roleCategory = if (i < 6) "MAIN" else "CAST",
                                order = c.optInt("order", i)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())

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
                            val airingStatus = if (releaseDate.isBlank() || releaseDate > com.example.domain.MediaTerminology.todayIsoDate()) {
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
                                    posterUrl = imageUrl(p.optString("poster_path"), posterWidth),
                                    backdropUrl = imageUrl(p.optString("backdrop_path"), 1280, isBackdrop = true),
                                    publicRating = p.optDouble("vote_average", 0.0).toFloat().takeIf { it > 0f },
                                    totalEpisodes = 1,
                                    providerFormat = "MOVIE",
                                    airingStatus = airingStatus,
                                    isOngoing = false,
                                    releaseDate = releaseDate,
                                    synopsis = NovaTextUtils.sanitizePlainText(p.optString("overview", "")),
                                    belongsToCollectionId = collectionId,
                                    releaseStatusLabel = if (airingStatus == "upcoming") {
                                        if (releaseDate.isNotBlank()) "SCHEDULED" else "ANNOUNCED"
                                    } else null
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

    /**
     * Dynamically discovers officially registered upcoming movies or TV series for authoritative
     * production studios (e.g., Marvel Studios 420, DC Studios 184898, Lucasfilm 1).
     * Uses paced HTTP requests with 429 Retry-After backoff so slates never drop entries.
     */
    suspend fun discoverUpcomingByCompany(
        companyId: Int,
        isMovie: Boolean,
        minReleaseDateIso: String = com.example.domain.MediaTerminology.todayIsoDate(),
        posterWidth: Int = 780
    ): ProviderResult<List<UnifiedMediaSummary>> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext ProviderResult.Error("auth", "TMDB not configured")
        if (isCoolingDown()) {
            return@withContext ProviderResult.Error("api_limit", "TMDB resting (${cooldownRemainingSeconds()}s)", 429)
        }
        val path = if (isMovie) {
            "/discover/movie?language=en-US&with_companies=$companyId&primary_release_date.gte=$minReleaseDateIso&sort_by=primary_release_date.asc&include_adult=false&page=1"
        } else {
            "/discover/tv?language=en-US&with_companies=$companyId&first_air_date.gte=$minReleaseDateIso&sort_by=first_air_date.asc&include_adult=false&page=1"
        }
        val backoff = longArrayOf(0L, 900L, 2200L)
        var lastError: ProviderResult.Error? = null
        for (attempt in backoff.indices) {
            if (backoff[attempt] > 0) delay(backoff[attempt])
            rateLimiter.awaitSlot()
            try {
                val request = buildRequest(path)
                httpClient.newCall(request).awaitResponse().use { res ->
                    if (res.code == 429) {
                        val retryAfter = res.header("Retry-After")?.toLongOrNull() ?: 3L
                        val waitMs = (retryAfter * 1000L).coerceIn(2500L, 20000L)
                        cooldownUntilMs = System.currentTimeMillis() + waitMs
                        if (attempt == backoff.lastIndex) {
                            return@withContext ProviderResult.Error("api_limit", "TMDB rate limit reached", 429)
                        }
                        lastError = ProviderResult.Error("api_limit", "TMDB rate limit reached", 429)
                        return@use
                    }
                    if (!res.isSuccessful) {
                        lastError = ProviderResult.Error("sync", "TMDB HTTP ${res.code}", res.code)
                        return@use
                    }
                    val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("results") ?: JSONArray()
                    val items = buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val id = o.optInt("id", 0).takeIf { it > 0 }?.toString() ?: continue
                            val title = NovaTextUtils.sanitizePlainText(
                                if (isMovie) o.optString("title").ifBlank { o.optString("original_title") }
                                else o.optString("name").ifBlank { o.optString("original_name") }
                            )
                            if (title.isBlank()) continue
                            val rel = (if (isMovie) o.optString("release_date") else o.optString("first_air_date"))
                                .takeIf { !it.equals("null", true) }
                                .orEmpty()
                            val (status, statusLabel) = com.example.domain.FranchiseCrossCheckGate.normalizeTmdbStatus(
                                rawStatus = if (rel.isBlank()) "Planned" else "Planned",
                                releaseDate = rel
                            )
                            add(
                                UnifiedMediaSummary(
                                    source = "tmdb",
                                    providerId = id,
                                    mediaType = if (isMovie) "movie" else "series",
                                    title = title,
                                    englishTitle = title,
                                    posterUrl = imageUrl(o.optString("poster_path"), posterWidth),
                                    backdropUrl = imageUrl(o.optString("backdrop_path"), 1280, isBackdrop = true),
                                    publicRating = o.optDouble("vote_average", 0.0).toFloat().takeIf { it > 0f },
                                    totalEpisodes = if (isMovie) 1 else null,
                                    providerFormat = if (isMovie) "MOVIE" else "TV",
                                    airingStatus = status,
                                    isOngoing = false,
                                    releaseDate = rel,
                                    synopsis = NovaTextUtils.sanitizePlainText(o.optString("overview", "")),
                                    productionCompanyIds = setOf(companyId),
                                    releaseStatusLabel = statusLabel
                                )
                            )
                        }
                    }
                    return@withContext ProviderResult.Success(items)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (io: IOException) {
                lastError = ProviderResult.Error("network", "Offline or timeout reaching TMDB")
                if (attempt >= 1) break
            } catch (t: Throwable) {
                return@withContext ProviderResult.Error("anomaly", t.message ?: "TMDB discover error")
            }
        }
        lastError ?: ProviderResult.Error("network", "Unable to reach TMDB discover")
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
        listCoalescer.run(cacheKey) {
            fetchListNetwork(cacheKey, pathWithQuery, forcedType, posterWidth, excludeJpAnimatedTv, excludeJpAnimatedMovies)
        }
    }

    private suspend fun fetchListNetwork(
        cacheKey: String,
        pathWithQuery: String,
        forcedType: String?,
        posterWidth: Int,
        excludeJpAnimatedTv: Boolean,
        excludeJpAnimatedMovies: Boolean
    ): ProviderResult<List<UnifiedMediaSummary>> = withContext(Dispatchers.IO) {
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
                                posterUrl = imageUrl(o.optString("poster_path"), posterWidth),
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
