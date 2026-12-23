package com.example.domain

import com.example.data.remote.UnifiedMediaSummary
import java.util.Locale

/**
 * Strict canonical cross-verification gate for merging live-discovered sequels, spin-offs,
 * movies, OVAs, and upcoming announced entries into a Franchise Timeline Hub.
 *
 * Prevents:
 * - Unrelated legacy Fox/Sony/fan-made movies from leaking into MCU or DC Hubs.
 * - Music videos, commercials, or unrelated crossovers polluting AniList timelines.
 * - Unverified rumors or duplicate entries fracturing a unified universe.
 */
object FranchiseCrossCheckGate {

    // Authoritative TMDB production_company IDs for major studio-gated cinematic universes
    const val TMDB_COMPANY_MARVEL_STUDIOS = 420
    const val TMDB_COMPANY_MARVEL_TELEVISION = 38679
    const val TMDB_COMPANY_MARVEL_ANIMATION = 13252
    const val TMDB_COMPANY_DC_STUDIOS = 184898
    const val TMDB_COMPANY_DC_FILMS = 128064
    const val TMDB_COMPANY_LUCASFILM = 1

    // Known legacy non-MCU Marvel studio IDs (blocked when verifying MCU entries unless explicitly curated)
    private val LEGACY_NON_MCU_COMPANY_IDS = setOf(
        25,    // 20th Century Fox (pre-acquisition standalone X-Men/F4)
        11106, // Fox Filmed Entertainment
        7505,  // Marvel Entertainment (generic non-Studios legacy banner)
        5      // Columbia Pictures (unless matched by curated MCU Sony Spider-Man blueprint ID)
    )

    private val OFFICIAL_COMPANIES_BY_UNIVERSE: Map<String, Set<Int>> = mapOf(
        "mcu" to setOf(TMDB_COMPANY_MARVEL_STUDIOS, TMDB_COMPANY_MARVEL_TELEVISION, TMDB_COMPANY_MARVEL_ANIMATION),
        "marvel" to setOf(TMDB_COMPANY_MARVEL_STUDIOS, TMDB_COMPANY_MARVEL_TELEVISION, TMDB_COMPANY_MARVEL_ANIMATION),
        "dc" to setOf(TMDB_COMPANY_DC_STUDIOS, TMDB_COMPANY_DC_FILMS),
        "starwars" to setOf(TMDB_COMPANY_LUCASFILM)
    )

    // Allowed AniList relation edge types for unified Franchise Hubs (now includes PARENT, SPIN_OFF, ALTERNATIVE)
    val ALLOWED_ANILIST_RELATIONS = setOf(
        "PREQUEL",
        "SEQUEL",
        "SIDE_STORY",
        "SUMMARY",
        "PARENT",
        "SPIN_OFF",
        "ALTERNATIVE"
    )

    private val BLOCKED_ANILIST_FORMATS = setOf("MUSIC", "CM", "PV")
    private val FAN_NOISE_REGEX = Regex(
        "(?i)\\b(fan\\s*made|fan\\s*film|parody|tribute|behind\\s+the\\s+scenes|making\\s+of|featurette|documentary|assembled:|legends:|trailer|teaser)\\b"
    )

    /** Returns authoritative TMDB production company IDs for a curated universe key (if studio-gated). */
    fun officialCompanyIdsFor(universeKey: String): Set<Int> =
        OFFICIAL_COMPANIES_BY_UNIVERSE[universeKey.trim().lowercase(Locale.ROOT)].orEmpty()

    /**
     * Strictly verifies whether a live-discovered TMDB or AniList candidate belongs inside
     * the target franchise hub.
     */
    fun isVerifiedForFranchise(
        candidate: UnifiedMediaSummary,
        targetUniverseKey: String,
        targetBlueprint: StoryOrderBlueprint? = null,
        relationType: String? = null,
        rootFranchiseKey: String? = null,
        knownCollectionIds: Set<String> = emptySet()
    ): Boolean {
        val cleanTitle = candidate.title.trim()
        if (cleanTitle.isBlank()) return false
        if (FAN_NOISE_REGEX.containsMatchIn(cleanTitle)) return false

        // 1. Always trust explicit blueprint match (after excluding known wrong/superseded IDs)
        val cKey = CanonicalMediaMatcher.canonicalKey(candidate.source, candidate.providerId)
        if (targetBlueprint != null) {
            val wrongKeys = targetBlueprint.idCorrections.map { it.normalizedWrongKey }.toSet()
            if (cKey in wrongKeys) return false
            if (targetBlueprint.matchesProviderKey(candidate.source, candidate.providerId)) return true
        }

        // 2. AniList strict relation + format validation
        if (candidate.source.equals("anilist", ignoreCase = true)) {
            val fmt = candidate.providerFormat?.uppercase(Locale.ROOT)?.trim().orEmpty()
            if (fmt in BLOCKED_ANILIST_FORMATS) return false
            if (!relationType.isNullOrBlank()) {
                val relUpper = relationType.uppercase(Locale.ROOT).trim()
                if (relUpper !in ALLOWED_ANILIST_RELATIONS && relUpper != "ADAPTATION") return false
            }
            return true
        }

        // 3. TMDB cross-verification (collection match OR official studio company match)
        if (candidate.source.equals("tmdb", ignoreCase = true)) {
            val colId = candidate.belongsToCollectionId?.trim().orEmpty()
            if (colId.isNotEmpty()) {
                if (colId in knownCollectionIds || targetBlueprint?.matchesCollectionId(colId) == true) {
                    return true
                }
            }
            val officialCompanies = officialCompanyIdsFor(targetUniverseKey)
            if (officialCompanies.isNotEmpty()) {
                val candCompanies = candidate.productionCompanyIds
                if (candCompanies.isEmpty()) {
                    // Fail closed for studio-gated universes when company metadata is missing
                    // (unless already matched by blueprint or collection above)
                    return false
                }
                val hasOfficial = candCompanies.any { it in officialCompanies }
                if (!hasOfficial) return false
                // Reject legacy standalone Fox pre-2024 X-Men/F4 movies unless produced by Marvel Studios
                if (TMDB_COMPANY_MARVEL_STUDIOS !in candCompanies &&
                    TMDB_COMPANY_MARVEL_TELEVISION !in candCompanies &&
                    TMDB_COMPANY_MARVEL_ANIMATION !in candCompanies &&
                    candCompanies.any { it in LEGACY_NON_MCU_COMPANY_IDS }
                ) {
                    return false
                }
                // For MCU: reject non-MCU Marvel projects released before Iron Man (2008-05-02)
                if (targetUniverseKey.lowercase(Locale.ROOT) in setOf("mcu", "marvel")) {
                    val rel = candidate.releaseDate.trim()
                    if (rel.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) && rel < "2008-05-02") {
                        return false
                    }
                }
                return true
            }
            // Non-studio-gated TMDB franchise: accept if it shares franchise key or keyword
            if (!rootFranchiseKey.isNullOrBlank() &&
                candidate.franchiseKey?.equals(rootFranchiseKey, ignoreCase = true) == true
            ) {
                return true
            }
            return targetBlueprint?.matchesFranchiseKeyOrTitle(targetUniverseKey, cleanTitle) ?: true
        }

        return true
    }

    /**
     * Maps raw TMDB movie/TV status strings accurately so announced, planned, in-production,
     * and post-production movies are NEVER misclassified as "finished".
     * Returns `(airingStatus, releaseStatusLabel)`.
     */
    fun normalizeTmdbStatus(
        rawStatus: String?,
        releaseDate: String?,
        todayIsoDate: String = java.time.LocalDate.now().toString()
    ): Pair<String, String?> {
        val statusLower = rawStatus?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val cleanDate = releaseDate?.trim()?.takeIf { !it.equals("null", true) }.orEmpty()
        val isFutureDate = cleanDate.isNotBlank() && when {
            cleanDate.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$")) -> cleanDate > todayIsoDate
            cleanDate.matches(Regex("^\\d{4}-\\d{2}$")) -> cleanDate > todayIsoDate.take(7)
            cleanDate.matches(Regex("^\\d{4}$")) -> cleanDate > todayIsoDate.take(4)
            else -> false
        }

        return when (statusLower) {
            "returning series" -> "airing" to "AIRING"
            "in production" -> "upcoming" to "IN PRODUCTION"
            "post production" -> "upcoming" to "POST PRODUCTION"
            "planned" -> "upcoming" to if (isFutureDate) "SCHEDULED" else "ANNOUNCED"
            "rumored" -> "upcoming" to "ANNOUNCED"
            "pilot" -> "upcoming" to "ANNOUNCED"
            "canceled", "cancelled" -> "finished" to "CANCELED"
            "ended" -> if (isFutureDate) "upcoming" to "SCHEDULED" else "finished" to "ENDED"
            "released" -> if (isFutureDate) "upcoming" to "SCHEDULED" else "finished" to null
            else -> if (isFutureDate || cleanDate.isBlank()) {
                "upcoming" to if (isFutureDate) "SCHEDULED" else "ANNOUNCED"
            } else {
                "finished" to null
            }
        }
    }

    /**
     * Union-find helper to collapse all transitively connected franchise items (via explicit
     * relation pairs, shared `franchiseId`, or shared blueprint key) into ONE unified hub root key.
     */
    fun unifyKeys(keys: Set<String>, edges: List<Pair<String, String>>): Map<String, String> {
        val parent = LinkedHashMap<String, String>()
        fun find(x: String): String {
            var cur = x
            while (parent.getOrDefault(cur, cur) != cur) {
                cur = parent.getOrDefault(cur, cur)
            }
            var compress = x
            while (compress != cur) {
                val next = parent.getOrDefault(compress, compress)
                parent[compress] = cur
                compress = next
            }
            return cur
        }
        fun union(a: String, b: String) {
            val ra = find(a)
            val rb = find(b)
            if (ra == rb) return
            // Prefer shorter canonical root key (e.g. "tensura" or "mcu") for determinism
            val winner = if (ra.length < rb.length || (ra.length == rb.length && ra < rb)) ra else rb
            val loser = if (winner == ra) rb else ra
            parent[loser] = winner
        }
        keys.forEach { parent.putIfAbsent(it, it) }
        edges.forEach { (a, b) ->
            if (a.isNotBlank() && b.isNotBlank()) {
                parent.putIfAbsent(a, a)
                parent.putIfAbsent(b, b)
                union(a, b)
            }
        }
        return parent.keys.associateWith { find(it) }
    }
}
