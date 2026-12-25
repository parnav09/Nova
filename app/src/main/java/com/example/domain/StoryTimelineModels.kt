package com.example.domain

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class TimelineOrderMode(val key: String, val label: String) {
    MY_ORDER("my", "My Order"),
    RELEASE_ORDER("release", "Release Order");

    companion object {
        fun fromKey(key: String?): TimelineOrderMode =
            if (key.equals("release", ignoreCase = true)) RELEASE_ORDER else MY_ORDER
    }
}

enum class CanonMode(val key: String, val label: String) {
    CANON_ONLY("canon", "Canon Only"),
    INCLUDE_FILLER("all", "Include Filler");

    companion object {
        fun fromSkipFiller(skipFiller: Boolean): CanonMode = if (skipFiller) CANON_ONLY else INCLUDE_FILLER
    }
}

enum class StoryCanonClass(val key: String, val badgeLabel: String) {
    CANON("canon", "CANON"),
    MIXED_CANON("mixed_canon", "MIXED CANON"),
    ANIME_CANON("anime_canon", "ANIME CANON"),
    FILLER("filler", "FILLER");

    val isPureFiller: Boolean get() = this == FILLER

    companion object {
        fun fromKey(raw: String?): StoryCanonClass = when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "filler" -> FILLER
            "mixed_canon", "mixed" -> MIXED_CANON
            "anime_canon" -> ANIME_CANON
            else -> CANON
        }
    }
}

data class EpisodeRange(val start: Int, val end: Int) {
    val count: Int get() = if (end >= start) (end - start + 1) else 0
    fun contains(ep: Int): Boolean = ep in start..end
}

data class BlueprintNode(
    val source: String, // "anilist" or "tmdb"
    val providerId: String,
    val mediaType: String, // "anime", "movie", "series"
    val title: String,
    val format: String = "", // "TV", "MOVIE", "OVA", "SPECIAL", "ONA"
    val phase: String? = null,
    val releaseDate: String = "",
    val episodeStart: Int? = null,
    val episodeEnd: Int? = null,
    val totalEpisodes: Int? = null,
    val runtimeMin: Int? = null,
    val canonClass: StoryCanonClass = StoryCanonClass.CANON,
    val isBreakpoint: Boolean = false,
    val breakpointNote: String? = null,
    val posterUrl: String? = null,
    val releaseStatusLabel: String? = null
) {
    val canonicalKey: String get() = CanonicalMediaMatcher.canonicalKey(source, providerId)
}

data class BlueprintIdCorrection(
    val wrongKey: String,
    val rightKey: String,
    val wrongTitle: String = "",
    val rightTitle: String = "",
    val reason: String = ""
) {
    val normalizedWrongKey: String get() = wrongKey.trim().lowercase(Locale.ROOT)
    val normalizedRightKey: String get() = rightKey.trim().lowercase(Locale.ROOT)
}

data class StoryOrderBlueprint(
    val key: String,
    val name: String,
    val providerScope: String, // "anilist", "tmdb", "hybrid"
    val version: Int = 1,
    val matchProviderKeys: Set<String> = emptySet(),
    val matchCollectionIds: Set<String> = emptySet(),
    val matchTitleKeywords: List<String> = emptyList(),
    val nodes: List<BlueprintNode> = emptyList(),
    val idCorrections: List<BlueprintIdCorrection> = emptyList(),
    /** Map of canonical key ("anilist:20") -> compact filler episode ranges. */
    val fillerRangesByKey: Map<String, List<EpisodeRange>> = emptyMap(),
    val fillerSummaryNote: String? = null,
    val logoUrl: String? = null,
    val accentHex: String? = null
) {
    val hasFillerContent: Boolean
        get() = fillerRangesByKey.values.any { it.isNotEmpty() } || nodes.any { it.canonClass.isPureFiller }

    fun matchesProviderKey(source: String, providerId: String): Boolean {
        val normKey = CanonicalMediaMatcher.canonicalKey(source, providerId)
        return normKey in matchProviderKeys || nodes.any { it.canonicalKey == normKey }
    }

    fun matchesCollectionId(collectionId: String?): Boolean {
        if (collectionId.isNullOrBlank()) return false
        return collectionId.trim() in matchCollectionIds
    }

    fun matchesFranchiseKeyOrTitle(franchiseKey: String?, title: String): Boolean {
        val normF = franchiseKey?.lowercase(Locale.ROOT)?.trim().orEmpty()
        if (normF.isNotEmpty() && normF == key.lowercase(Locale.ROOT)) return true
        val normTitle = FuzzySearchEngine.compactKey(title)
        if (normTitle.length < 3) return false
        val titleWords = title.lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }
        return matchTitleKeywords.any { kw ->
            val compactKw = FuzzySearchEngine.compactKey(kw)
            if (compactKw.length < 3) return@any false
            if (normTitle == compactKw || normTitle.startsWith(compactKw)) return@any true
            val kwWords = kw.lowercase(Locale.ROOT)
                .split(Regex("[^a-z0-9]+"))
                .filter { it.isNotBlank() }
            if (kwWords.isEmpty()) return@any false
            kwWords.size <= titleWords.size && (0..(titleWords.size - kwWords.size)).any { start ->
                titleWords.subList(start, start + kwWords.size) == kwWords
            }
        }
    }
}

data class UniverseAliasEntry(
    val keys: List<String>,
    val query: String,
    val displayTitle: String,
    val universeKey: String? = null,
    val scope: String = "all" // "all", "anime", "manga", "movies", "series", "kdrama"
)

data class StoryBlueprintCatalog(
    val version: Int = 1,
    val blueprints: List<StoryOrderBlueprint> = emptyList(),
    val aliases: List<UniverseAliasEntry> = emptyList()
) {
    fun findForProvider(
        source: String,
        providerId: String,
        collectionId: String? = null,
        franchiseKey: String? = null,
        title: String = ""
    ): StoryOrderBlueprint? {
        if (providerId.isNotBlank()) {
            blueprints.firstOrNull { it.matchesProviderKey(source, providerId) }?.let { return it }
        }
        if (!collectionId.isNullOrBlank()) {
            blueprints.firstOrNull { it.matchesCollectionId(collectionId) }?.let { return it }
        }
        if (title.isNotBlank() || !franchiseKey.isNullOrBlank()) {
            blueprints.firstOrNull { it.matchesFranchiseKeyOrTitle(franchiseKey, title) }?.let { return it }
        }
        return null
    }

    /** Matches an acronym, native/Romaji name, or Hindi-transliterated phrase against the catalog alias packs. */
    fun findAliasMatches(rawQuery: String): List<UniverseAliasEntry> {
        val compact = FuzzySearchEngine.compactKey(rawQuery)
        if (compact.length < 2) return emptyList()
        val strippedRegional = stripRegionalSearchNoise(rawQuery)
        val strippedCompact = FuzzySearchEngine.compactKey(strippedRegional)

        return aliases.filter { entry ->
            entry.keys.any { k ->
                val kc = FuzzySearchEngine.compactKey(k)
                if (kc.isEmpty()) return@any false
                kc == compact ||
                    (strippedCompact.length >= 2 && kc == strippedCompact) ||
                    (compact.length >= 4 && kc.startsWith(compact)) ||
                    (strippedCompact.length >= 4 && kc.startsWith(strippedCompact))
            } || (strippedCompact.length >= 3 && FuzzySearchEngine.compactKey(entry.displayTitle) == strippedCompact)
        }.distinctBy { "${it.universeKey.orEmpty()}_${it.query.lowercase(Locale.ROOT)}" }
    }

    /** Resolves matching curated universe blueprints for a search query (exact alias, keyword, or node title). */
    fun findMatchingBlueprints(rawQuery: String): List<StoryOrderBlueprint> {
        val trimmed = rawQuery.trim()
        val compact = FuzzySearchEngine.compactKey(trimmed)
        if (compact.length < 2) return emptyList()
        val strippedCompact = FuzzySearchEngine.compactKey(stripRegionalSearchNoise(trimmed))
        val effective = strippedCompact.ifEmpty { compact }

        val aliasUniverseKeys = findAliasMatches(trimmed)
            .mapNotNull { it.universeKey }
            .toSet()

        val matched = LinkedHashMap<String, StoryOrderBlueprint>()
        // 1. Direct alias -> universe key (highest precision: MCU, DC, SW, JJK, etc.)
        aliasUniverseKeys.forEach { uKey ->
            blueprints.firstOrNull { it.key.equals(uKey, ignoreCase = true) }?.let { matched[it.key] = it }
        }
        // 2. Blueprint key / name / keyword match
        blueprints.forEach { bp ->
            if (bp.key in matched) return@forEach
            val keyCompact = FuzzySearchEngine.compactKey(bp.key)
            val nameCompact = FuzzySearchEngine.compactKey(bp.name)
            val kwHit = bp.matchTitleKeywords.any { kw ->
                val kc = FuzzySearchEngine.compactKey(kw)
                kc.length >= 3 && (effective == kc || (effective.length >= 4 && (kc.contains(effective) || effective.contains(kc))))
            }
            val nodeHit = effective.length >= 4 && bp.nodes.any { n ->
                val nc = FuzzySearchEngine.compactKey(n.title)
                nc == effective || nc.startsWith(effective)
            }
            if (effective == keyCompact || effective == nameCompact || (effective.length >= 4 && nameCompact.contains(effective)) || kwHit || nodeHit) {
                matched[bp.key] = bp
            }
        }
        return matched.values.toList()
    }

    companion object {
        private val REGIONAL_NOISE_REGEX = Regex(
            "\\b(in\\s+hindi|hindi\\s+dub(bed)?|hindi|dub(bed)?|sub(bed)?|eng\\s+sub|english\\s+dub|dual\\s+audio|full\\s+movie|watch\\s+online|all\\s+seasons?|all\\s+movies?|timeline|watch\\s+order|order)\\b",
            RegexOption.IGNORE_CASE
        )

        fun stripRegionalSearchNoise(raw: String): String =
            raw.replace(REGIONAL_NOISE_REGEX, " ").replace(Regex("\\s+"), " ").trim()

        /**
         * Version-merges the bundled catalog with a cached or remote Worker manifest so that:
         * - An older cached manifest NEVER hides newer bundled phases or ID fixes (e.g., MCU Phase 6).
         * - A newer remote Worker manifest seamlessly upgrades individual franchises & aliases.
         * - Known idCorrections from both sources are always preserved.
         */
        fun mergeCatalogs(
            bundled: StoryBlueprintCatalog,
            other: StoryBlueprintCatalog
        ): StoryBlueprintCatalog {
            if (other.blueprints.isEmpty() && other.aliases.isEmpty()) return bundled
            if (bundled.blueprints.isEmpty() && bundled.aliases.isEmpty()) return other

            val bundledByKey = bundled.blueprints.associateBy { it.key.lowercase(Locale.ROOT) }
            val otherByKey = other.blueprints.associateBy { it.key.lowercase(Locale.ROOT) }
            val allKeys = (bundledByKey.keys + otherByKey.keys).toSet()

            val mergedBlueprints = allKeys.mapNotNull { k ->
                val b = bundledByKey[k]
                val o = otherByKey[k]
                when {
                    b == null -> o
                    o == null -> b
                    else -> {
                        val useOther = o.nodes.isNotEmpty() && (o.version > b.version || (o.version == b.version && other.version > bundled.version))
                        val winner = if (useOther) o else b
                        val loser = if (useOther) b else o
                        val mergedCorrections = (winner.idCorrections + loser.idCorrections)
                            .distinctBy { "${it.normalizedWrongKey}->${it.normalizedRightKey}" }
                        // Never allow a superseded wrong key back in via stale loser nodes
                        val wrongKeys = mergedCorrections.map { it.normalizedWrongKey }.toSet()
                        val cleanNodes = winner.nodes.filter { it.canonicalKey !in wrongKeys }
                        val cleanMatchKeys = winner.matchProviderKeys.filter { it.lowercase(Locale.ROOT) !in wrongKeys }.toSet()
                        winner.copy(
                            nodes = cleanNodes,
                            matchProviderKeys = cleanMatchKeys,
                            idCorrections = mergedCorrections,
                            logoUrl = winner.logoUrl ?: loser.logoUrl,
                            accentHex = winner.accentHex ?: loser.accentHex
                        )
                    }
                }
            }

            val mergedAliases = (bundled.aliases + other.aliases)
                .distinctBy { "${it.universeKey.orEmpty().lowercase(Locale.ROOT)}_${it.query.lowercase(Locale.ROOT)}" }

            return StoryBlueprintCatalog(
                version = maxOf(bundled.version, other.version),
                blueprints = mergedBlueprints,
                aliases = mergedAliases
            )
        }
    }
}

data class StoryTimelineNode(
    val nodeId: String,
    val source: String,
    val providerId: String,
    val mediaType: String,
    val title: String,
    val formatBadge: String,
    val phase: String? = null,
    val releaseDate: String = "",
    val posterUrl: String? = null,
    val accentHex: String? = null,
    val episodeStart: Int? = null,
    val episodeEnd: Int? = null,
    val totalEpisodes: Int? = null,
    val runtimeMin: Int? = null,
    val canonClass: StoryCanonClass = StoryCanonClass.CANON,
    val isBreakpoint: Boolean = false,
    val breakpointNote: String? = null,
    val isUpcoming: Boolean = false,
    val isInVault: Boolean = false,
    val localItemId: String? = null,
    val localStatus: String? = null,
    val currentProgress: Int = 0,
    val segmentCompleted: Boolean = false,
    val isUpNext: Boolean = false,
    val canonEpisodesInSegment: Int? = null,
    val skippedFillerCount: Int = 0,
    val nextAiringAt: Long? = null,
    val nextAiringEp: Int? = null,
    val isCurrentDetail: Boolean = false,
    val totalSeasons: Int? = null,
    val wholeSeriesTotalEpisodes: Int? = null,
    val releaseStatusLabel: String? = null,
    val contentCategory: TimelineContentCategory = TimelineContentCategory.SERIES,
    val extraBadgeLabel: String? = null
) {
    val canonicalKey: String get() = CanonicalMediaMatcher.canonicalKey(source, providerId)
    val isLockedUpcoming: Boolean get() = isUpcoming
    val isMovieOrSpecial: Boolean
        get() = mediaType.equals("movie", ignoreCase = true) ||
            formatBadge.equals("Movie", ignoreCase = true) ||
            formatBadge.equals("OVA", ignoreCase = true) ||
            formatBadge.equals("OAD", ignoreCase = true) ||
            formatBadge.equals("Special", ignoreCase = true)

    val rangeLabel: String?
        get() {
            val liveUpper = totalEpisodes?.takeIf { it > (episodeStart ?: 0) }
                ?: wholeSeriesTotalEpisodes?.takeIf { it > (episodeStart ?: 0) }
                ?: nextAiringEp?.takeIf { it > (episodeStart ?: 0) + 1 }?.minus(1)
            return when {
                episodeStart != null && episodeEnd != null ->
                    if (episodeStart == episodeEnd) "Ep $episodeStart" else "Ep $episodeStart–$episodeEnd"
                episodeStart != null && liveUpper != null ->
                    if (nextAiringEp != null) "Ep $episodeStart–$liveUpper+" else "Ep $episodeStart–$liveUpper"
                episodeStart != null ->
                    if (nextAiringEp != null) "Ep $episodeStart+ · Live" else "Ep $episodeStart+"
                episodeEnd != null -> "Up to Ep $episodeEnd"
                else -> null
            }
        }
}

data class ResolvedStoryTimeline(
    val universeKey: String,
    val universeName: String,
    val orderMode: TimelineOrderMode,
    val canonMode: CanonMode,
    val isCuratedBlueprint: Boolean,
    val hasFillerOption: Boolean,
    val nodes: List<StoryTimelineNode>,
    val hiddenFillerNodeCount: Int = 0,
    val totalCanonEpisodes: Int = 0,
    val totalSkippedFillerEpisodes: Int = 0,
    val completedNodeCount: Int = 0,
    val upNextNodeIndex: Int? = null,
    val nextBreakpointCallout: String? = null,
    val progressFraction: Float = 0f,
    val sourceLabel: String = "Live Graph", // "Curated Order", "TMDB Collection", "Live Graph", "Release Date"
    val logoUrl: String? = null,
    val mediaProfile: TimelineMediaProfile = TimelineMediaProfile.ANIME,
    val contentFilter: TimelineContentFilter = TimelineContentFilter.DEFAULT,
    val availableOptionalCategories: Set<TimelineContentCategory> = emptySet(),
    val hasSeriesEntries: Boolean = true,
    val hasMovieEntries: Boolean = true,
    val hiddenExtraNodeCount: Int = 0
)

/**
 * Pure filler-episode range math helpers.
 */
object FillerRangeMath {
    fun isFiller(ep: Int, ranges: List<EpisodeRange>): Boolean =
        ranges.any { it.contains(ep) }

    fun countFillersInRange(start: Int, end: Int, ranges: List<EpisodeRange>): Int {
        if (end < start || ranges.isEmpty()) return 0
        var count = 0
        for (ep in start..end) {
            if (isFiller(ep, ranges)) count++
        }
        return count
    }

    fun countCanonInRange(start: Int, end: Int, ranges: List<EpisodeRange>): Int {
        if (end < start) return 0
        return (end - start + 1 - countFillersInRange(start, end, ranges)).coerceAtLeast(0)
    }

    fun nextCanonEpisodeAfter(currentEp: Int, maxEp: Int, ranges: List<EpisodeRange>): Int? {
        if (currentEp >= maxEp) return null
        var candidate = (currentEp + 1).coerceAtLeast(1)
        while (candidate <= maxEp && isFiller(candidate, ranges)) {
            candidate++
        }
        return candidate.takeIf { it <= maxEp }
    }

    fun parseRangeList(rawArray: JSONArray?): List<EpisodeRange> {
        if (rawArray == null) return emptyList()
        val result = mutableListOf<EpisodeRange>()
        for (i in 0 until rawArray.length()) {
            val pair = rawArray.optJSONArray(i) ?: continue
            val s = pair.optInt(0, -1)
            val e = pair.optInt(1, s)
            if (s > 0 && e >= s) result.add(EpisodeRange(s, e))
        }
        return result
    }
}

object BlueprintCatalogParser {
    fun parseCatalog(rawJson: String): StoryBlueprintCatalog {
        if (rawJson.isBlank()) return StoryBlueprintCatalog()
        return runCatching {
            val root = JSONObject(rawJson)
            val version = root.optInt("version", 1)
            val arr = root.optJSONArray("blueprints") ?: JSONArray()
            val list = mutableListOf<StoryOrderBlueprint>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val key = obj.optString("key").trim()
                val name = obj.optString("name").trim()
                if (key.isEmpty() || name.isEmpty()) continue

                val matchKeys = obj.optJSONArray("matchKeys")?.toStringSet().orEmpty()
                val matchCols = obj.optJSONArray("matchCollections")?.toStringSet().orEmpty()
                val matchTitles = obj.optJSONArray("matchTitles")?.toStringList().orEmpty()

                val nodesArr = obj.optJSONArray("nodes") ?: JSONArray()
                val nodes = mutableListOf<BlueprintNode>()
                for (n in 0 until nodesArr.length()) {
                    val no = nodesArr.optJSONObject(n) ?: continue
                    val src = no.optString("source", "anilist").trim().lowercase(Locale.ROOT)
                    val pid = no.optString("id").trim()
                    val title = no.optString("title").trim()
                    if (pid.isEmpty() || title.isEmpty()) continue
                    nodes.add(
                        BlueprintNode(
                            source = src,
                            providerId = pid,
                            mediaType = no.optString("mediaType", if (src == "tmdb") "movie" else "anime").lowercase(Locale.ROOT),
                            title = title,
                            format = no.optString("format", "").uppercase(Locale.ROOT),
                            phase = no.optString("phase", "").takeIf { it.isNotBlank() && it != "null" },
                            releaseDate = no.optString("releaseDate", "").takeIf { it != "null" }.orEmpty(),
                            episodeStart = no.optInt("epStart", -1).takeIf { it > 0 },
                            episodeEnd = no.optInt("epEnd", -1).takeIf { it > 0 },
                            totalEpisodes = no.optInt("totalEp", -1).takeIf { it > 0 },
                            runtimeMin = no.optInt("runtimeMin", -1).takeIf { it > 0 },
                            canonClass = StoryCanonClass.fromKey(no.optString("canon", "canon")),
                            isBreakpoint = no.optBoolean("breakpoint", false),
                            breakpointNote = no.optString("note", "").takeIf { it.isNotBlank() && it != "null" },
                            posterUrl = no.optString("posterUrl", "").takeIf { it.isNotBlank() && it != "null" },
                            releaseStatusLabel = no.optString("statusLabel", "").takeIf { it.isNotBlank() && it != "null" }
                        )
                    )
                }

                val fillerMap = LinkedHashMap<String, List<EpisodeRange>>()
                obj.optJSONObject("fillerRanges")?.let { fo ->
                    val keys = fo.keys()
                    while (keys.hasNext()) {
                        val fk = keys.next()
                        val ranges = FillerRangeMath.parseRangeList(fo.optJSONArray(fk))
                        if (ranges.isNotEmpty()) fillerMap[fk.lowercase(Locale.ROOT)] = ranges
                    }
                }

                val correctionsArr = obj.optJSONArray("idCorrections") ?: JSONArray()
                val corrections = mutableListOf<BlueprintIdCorrection>()
                for (c in 0 until correctionsArr.length()) {
                    val co = correctionsArr.optJSONObject(c) ?: continue
                    val wrongKey = co.optString("wrongKey").trim().lowercase(Locale.ROOT)
                    val rightKey = co.optString("rightKey").trim().lowercase(Locale.ROOT)
                    if (wrongKey.isEmpty() || rightKey.isEmpty() || wrongKey == rightKey) continue
                    corrections.add(
                        BlueprintIdCorrection(
                            wrongKey = wrongKey,
                            rightKey = rightKey,
                            wrongTitle = co.optString("wrongTitle", "").trim(),
                            rightTitle = co.optString("rightTitle", "").trim(),
                            reason = co.optString("reason", "").trim()
                        )
                    )
                }

                list.add(
                    StoryOrderBlueprint(
                        key = key,
                        name = name,
                        providerScope = obj.optString("scope", "anilist"),
                        version = obj.optInt("version", 1),
                        matchProviderKeys = matchKeys.map { it.lowercase(Locale.ROOT) }.toSet(),
                        matchCollectionIds = matchCols,
                        matchTitleKeywords = matchTitles,
                        nodes = nodes,
                        idCorrections = corrections,
                        fillerRangesByKey = fillerMap,
                        fillerSummaryNote = obj.optString("fillerNote", "").takeIf { it.isNotBlank() && it != "null" },
                        logoUrl = obj.optString("logoUrl", "").takeIf { it.isNotBlank() && it != "null" },
                        accentHex = obj.optString("accentHex", "").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
            val aliasesArr = root.optJSONArray("aliases") ?: JSONArray()
            val aliases = mutableListOf<UniverseAliasEntry>()
            for (i in 0 until aliasesArr.length()) {
                val ao = aliasesArr.optJSONObject(i) ?: continue
                val query = ao.optString("query").trim()
                val display = ao.optString("display").trim().ifBlank { query }
                val keys = ao.optJSONArray("keys")?.toStringList().orEmpty()
                if (query.isEmpty() || keys.isEmpty()) continue
                aliases.add(
                    UniverseAliasEntry(
                        keys = keys,
                        query = query,
                        displayTitle = display,
                        universeKey = ao.optString("universe").takeIf { it.isNotBlank() && it != "null" },
                        scope = ao.optString("scope", "all").lowercase(Locale.ROOT)
                    )
                )
            }
            StoryBlueprintCatalog(version = version, blueprints = list, aliases = aliases)
        }.getOrDefault(StoryBlueprintCatalog())
    }

    private fun JSONArray.toStringList(): List<String> =
        List(length()) { optString(it).trim() }.filter { it.isNotBlank() && it != "null" }

    private fun JSONArray.toStringSet(): Set<String> = toStringList().toSet()
}
