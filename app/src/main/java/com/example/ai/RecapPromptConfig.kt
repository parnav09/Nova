package com.example.ai

import com.example.data.remote.ApiConfigRegistry
import com.example.data.remote.VerifiedEpisodeInfo
import org.json.JSONArray
import org.json.JSONObject

/**
 * Single source of truth for the Nova Recap Engine:
 * - v2 structured JSON schema with mandatory RecapIdentityKey echo fields
 * - 5-category dark-luxury highlight palette (backward compatible with v1)
 * - 3-Layer media-aware directives (Anime, TV Series w/ S0 Specials isolation, K-Drama, Movies, Manga/Manhwa/Manhua)
 * - Strict EN | HING lock + Full | Spoiler-Free semantics + Tone presets
 */
object RecapPromptConfig {
    // Model IDs resolved dynamically through ApiConfigProvider (one place to update later).
    val PRIMARY_MODEL: String get() = ApiConfigRegistry.current.geminiPrimaryModel
    val FALLBACK_MODEL: String get() = ApiConfigRegistry.current.geminiFallbackModel
    const val PRIMARY_TIMEOUT_MS = 50_000L
    const val FALLBACK_TIMEOUT_MS = 65_000L

    // --- Chunking, Debounce & Rate-Limit Protection ---
    const val EPISODES_PER_PAGE = 5
    const val CHUNK_SIZE_SHORT = 5
    const val CHUNK_SIZE_MEDIUM = 10
    const val CHUNK_SIZE_LONG = 15
    const val POLITE_CHUNK_DELAY_MS = 1_200L
    const val INTER_JOB_JITTER_MIN_MS = 1_200L
    const val INTER_JOB_JITTER_MAX_MS = 2_200L
    const val AUTO_DEBOUNCE_MS = 2_000L
    const val TOGGLE_DEBOUNCE_MS = 1_000L
    const val MAX_RETRY_ATTEMPTS = 3
    const val BASE_BACKOFF_MS = 2_000L
    const val MAX_HIGHLIGHTS_PER_BULLET = 4
    const val RECAP_FORMAT_VERSION_V2 = 2
    const val RECAP_FORMAT_VERSION_V3 = 3

    /** Dynamic output token cap sized to actual chunk width (raised for Movies + rich character fields). */
    fun maxOutputTokensForChunk(episodeCount: Int, isMovie: Boolean): Int = when {
        isMovie -> 4_800
        episodeCount <= 1 -> 2_400
        episodeCount <= 4 -> 4_608
        else -> 5_600
    }

    /** Chunk-scaled HTTP read timeout with safe headroom (avoids old unwired 120s stalls). */
    fun readTimeoutMsForChunk(episodeCount: Int, isFallback: Boolean): Long {
        val base = if (isFallback) FALLBACK_TIMEOUT_MS else PRIMARY_TIMEOUT_MS
        return if (episodeCount >= 6) base + 10_000L else base
    }

    /** Quota-safe chunk sizing per media type while outputting 1 Episode = 1 Page inside episodePages[]. */
    fun chunkSizeForMediaToken(mediaToken: String, isHinglish: Boolean = false): Int = when (mediaToken.uppercase()) {
        "KDRAMA" -> if (isHinglish) 2 else 3
        "MANGA", "MANHWA", "MANHUA" -> if (isHinglish) 6 else 8
        "MOVIE" -> 1
        else -> if (isHinglish) 3 else 4 // ANIME / SERIES
    }

    enum class RecapLanguage(val code: String, val badge: String, val displayName: String) {
        EN("en", "EN", "English"),
        HING("hing", "HING", "Hinglish");

        companion object {
            fun fromCode(code: String?): RecapLanguage =
                if (code.equals("hing", ignoreCase = true) || code.equals("hing_sf", ignoreCase = true)) HING else EN
        }
    }

    enum class SpoilerMode(val code: String, val label: String, val storageSuffix: String) {
        FULL("full", "Full", ""),
        SPOILER_FREE("spoiler_free", "Safe", "_sf");

        companion object {
            fun fromCode(code: String?): SpoilerMode =
                if (code.equals("spoiler_free", ignoreCase = true) || code.equals("safe", ignoreCase = true)) SPOILER_FREE else FULL

            fun fromStorageKey(languageKey: String?): SpoilerMode =
                if (languageKey?.endsWith("_sf", ignoreCase = true) == true) SPOILER_FREE else FULL
        }
    }

    /**
     * Storage key inside `notes.language` and `recap_job_queue.storage_key`.
     * FULL mode keeps legacy "en" / "hing" keys for 100% backward & backup compatibility.
     */
    fun storageKeyFor(language: RecapLanguage, spoilerMode: SpoilerMode): String =
        language.code + spoilerMode.storageSuffix

    fun toggleBadgeLabel(storageKey: String): String {
        val lang = RecapLanguage.fromCode(storageKey).badge
        val sp = if (SpoilerMode.fromStorageKey(storageKey) == SpoilerMode.SPOILER_FREE) "Safe" else "Full"
        return "$lang · $sp"
    }

    /**
     * Exact 5-category dark-luxury highlight palette for obsidian/carbon black surfaces.
     * Tie-breaker priority: CRITICAL > TWIST > POWER > CHARACTER > LOCATION.
     */
    enum class HighlightCategory(
        val jsonKey: String,
        val label: String,
        val hexColor: String,
        val fgArgb: Long,
        val bgArgb: Long,
        val priority: Int
    ) {
        CRITICAL("CRITICAL", "Critical", "#D8A4AA", 0xFFD8A4AAL, 0xFF1E1A1CL, 5),
        TWIST("TWIST", "Twists", "#D9BE82", 0xFFD9BE82L, 0xFF1F1C16L, 4),
        POWER("POWER", "Powers", "#9DC0C9", 0xFF9DC0C9L, 0xFF171D20L, 3),
        CHARACTER("CHARACTER", "Characters", "#B7C4D4", 0xFFB7C4D4L, 0xFF191D22L, 2),
        LOCATION("LOCATION", "Locations", "#A8B0BC", 0xFFA8B0BCL, 0xFF191B1FL, 1);

        companion object {
            fun fromKey(raw: String?): HighlightCategory = when (raw?.trim()?.uppercase()) {
                "CRITICAL", "LOSS", "DEATH", "DEATHS", "CRITICAL_SHIFT", "SACRIFICE" -> CRITICAL
                "TWIST", "TWISTS", "PLOT_TWIST", "TURNING_POINT", "REVELATION" -> TWIST
                "POWER", "POWERS", "BATTLE", "BATTLES", "ABILITY", "ABILITIES", "POWERUP", "POWER_UP" -> POWER
                "CHARACTER", "CHARACTERS", "PERSON", "KEY_FIGURE" -> CHARACTER
                else -> LOCATION
            }

            val legendOrder: List<HighlightCategory> = listOf(CHARACTER, TWIST, POWER, CRITICAL, LOCATION)
        }
    }

    val SYSTEM_INSTRUCTION = """
        You are the Nova Recap Engine — a concise, cinematic, zero-hallucination recap companion covering Anime, TV Series, K-Dramas, Movies, and Manga/Manhwa/Manhua.

        CORE RULES:
        1. Identity Echo Lock: Copy exact `workId`, `canonicalTitle`, `coveredFrom`, and `coveredTo` verbatim. Never mix sequels, remakes, or manga-only future arcs.
        2. Progress Cutoff: Reference events, characters, deaths, or reveals ONLY inside `[chunkStart..chunkEnd]` (never beyond `overallCutoff`). Zero foreshadowing in any mode.
        3. Grounding: Base beats strictly on supplied `verifiedEpisodesChunk`. Do not invent unverified twists.
        4. Single-Source `episodePages[]` (1 Episode/Chapter/Act = 1 Page):
           - Emit ONLY top-level echo fields + `scopeLabel` + `episodePages[]` (do NOT duplicate top-level beats, entities, or tldr).
           - For each unit in `[coveredFrom..coveredTo]`, emit one page object with: `unitNumber`, `displayLabel` (e.g. "EPISODE 06", "CHAPTER 12", "ACT I"), `hookTitle`, `prevBridge` (short 1-line bridge), `pulseLines` (2 crisp lines), `beats` (1 crisp beat, 15-30 words, `epRef` like "Ep 6"/"Ch 12"/"Act 1"), `entities` (3-6 in-play items STRICTLY present or directly consequential in this episode only — never absent/future characters! Include `name`, `statusLine`, `entityType`, `roleBadge`, `importance` (`MAIN`|`KEY`|`MINOR`), `isNew`, `archetype`, 1-2 short `episodeRoleSummary` bullets for what they do in this episode, concise `connections`, `statusAfter`, `standout`, and optional `actTags` for Movies), `nextUpHook` (1 sharp hook line), and `isMajorTwist`.
           - Movies (1/1 watched): emit 2-3 breathable Act beats (`Act I`, `Act II`, `Act III`) inside `episodePages[]` (with `actTags` on each character), never "Ep 1".
        5. Spoiler Modes:
           - `full`: Include watched twists/deaths/reveals strictly <= `overallCutoff`; mark biggest twist with `isMajorTwist: true`.
           - `spoiler_free`: ZERO deaths, betrayals, villain reveals, or surprise endings even for watched units; focus on premise, tone, motivations, worldbuilding. Always `isMajorTwist: false`.
        6. Language Lock:
           - `en`: Crisp, modern English.
           - `hing`: STRICT 100% Romanized Hinglish in Latin script ONLY (ZERO Devanagari, ZERO pure-English sentences). Use natural Hindi grammar/verbs (ko, ne, mein, se, ka, ki, ke, hai, hain, tha, thi, jata, jati, hua, hui, karke, aur, jab, tab, phir, par, lekin, isliye, apni, uska, unki, milta, chalta, pata chalta hai, ho gaya) across every field; keep proper nouns/titles/powers in English.
        7. Pills & Highlights: Each beat gets 1 `semanticPill` (`Twist`, `Fight`, `Lore`, `Emotional`, `Power-Up`, `Romance`, `Setup`) and 1-3 exact character-for-character non-overlapping substring `highlights` (`CHARACTER`, `TWIST`, `POWER`, `CRITICAL`, `LOCATION`). Split paired names.
        8. Output: Valid JSON strictly matching the response schema (`recapFormatVersion: 3`).
    """.trimIndent()

    fun normalizeMediaTypeToken(mediaType: String, subtype: String = "", originCountry: String = ""): String {
        val mt = mediaType.trim().lowercase()
        val sub = subtype.trim().lowercase()
        val oc = originCountry.trim().uppercase()
        return when {
            mt == "anime" -> "ANIME"
            mt == "movie" || sub == "anime_movie" -> "MOVIE"
            sub == "manhwa" -> "MANHWA"
            sub == "manhua" -> "MANHUA"
            mt == "manga" -> when (oc) {
                "KR" -> "MANHWA"
                "CN", "TW", "HK" -> "MANHUA"
                else -> "MANGA"
            }
            sub == "kdrama" || oc == "KR" -> "KDRAMA"
            else -> "SERIES"
        }
    }

    fun normalizeSourceToken(source: String): String =
        if (source.trim().equals("tmdb", ignoreCase = true)) "tmdb" else "anilist"

    fun buildResponseSchemaJson(): JSONObject {
        val highlightObj = JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject()
                    .put("text", JSONObject().put("type", "STRING"))
                    .put("category", JSONObject().put("type", "STRING"))
            )
            .put("required", JSONArray(listOf("text", "category")))

        val beatObj = JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject()
                    .put("epRef", JSONObject().put("type", "STRING"))
                    .put("title", JSONObject().put("type", "STRING"))
                    .put("semanticPill", JSONObject().put("type", "STRING"))
                    .put("content", JSONObject().put("type", "STRING"))
                    .put("isMajorTwist", JSONObject().put("type", "BOOLEAN"))
                    .put("highlights", JSONObject().put("type", "ARRAY").put("items", highlightObj))
            )
            .put("required", JSONArray(listOf("epRef", "semanticPill", "content", "isMajorTwist", "highlights")))

        val entityObj = JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject()
                    .put("name", JSONObject().put("type", "STRING"))
                    .put("statusLine", JSONObject().put("type", "STRING"))
                    .put("entityType", JSONObject().put("type", "STRING"))
                    .put("roleBadge", JSONObject().put("type", "STRING"))
                    .put("importance", JSONObject().put("type", "STRING").put("enum", JSONArray(listOf("MAIN", "KEY", "MINOR"))))
                    .put("isNew", JSONObject().put("type", "BOOLEAN"))
                    .put("archetype", JSONObject().put("type", "STRING"))
                    .put(
                        "episodeRoleSummary",
                        JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING"))
                    )
                    .put(
                        "connections",
                        JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING"))
                    )
                    .put("statusAfter", JSONObject().put("type", "STRING"))
                    .put("standout", JSONObject().put("type", "STRING"))
                    .put(
                        "actTags",
                        JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING"))
                    )
            )
            .put("required", JSONArray(listOf("name", "statusLine")))

        val episodePageObj = JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject()
                    .put("unitNumber", JSONObject().put("type", "INTEGER"))
                    .put("displayLabel", JSONObject().put("type", "STRING"))
                    .put("hookTitle", JSONObject().put("type", "STRING"))
                    .put("prevBridge", JSONObject().put("type", "STRING"))
                    .put("pulseLines", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
                    .put("beats", JSONObject().put("type", "ARRAY").put("items", beatObj))
                    .put("entities", JSONObject().put("type", "ARRAY").put("items", entityObj))
                    .put("nextUpHook", JSONObject().put("type", "STRING"))
                    .put("isMajorTwist", JSONObject().put("type", "BOOLEAN"))
            )
            .put(
                "required",
                JSONArray(
                    listOf(
                        "unitNumber", "displayLabel", "hookTitle", "pulseLines",
                        "beats", "entities", "nextUpHook", "isMajorTwist"
                    )
                )
            )

        return JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                JSONObject()
                    .put("recapFormatVersion", JSONObject().put("type", "INTEGER"))
                    .put("workId", JSONObject().put("type", "STRING"))
                    .put("canonicalTitle", JSONObject().put("type", "STRING"))
                    .put("language", JSONObject().put("type", "STRING"))
                    .put("coveredFrom", JSONObject().put("type", "INTEGER"))
                    .put("coveredTo", JSONObject().put("type", "INTEGER"))
                    .put("scopeLabel", JSONObject().put("type", "STRING"))
                    .put("episodePages", JSONObject().put("type", "ARRAY").put("items", episodePageObj))
            )
            .put(
                "required",
                JSONArray(
                    listOf(
                        "recapFormatVersion", "workId", "canonicalTitle", "language",
                        "coveredFrom", "coveredTo", "scopeLabel", "episodePages"
                    )
                )
            )
    }

    fun languageDirective(language: RecapLanguage): String = when (language) {
        RecapLanguage.EN -> "LANGUAGE: en"
        RecapLanguage.HING -> "LANGUAGE: hing (strict Romanized Latin Hinglish only; zero Devanagari)"
    }

    fun buildStrictHinglishOverride(): String =
        "STRICT HINGLISH OVERRIDE: Rewrite EVERY text field inside episodePages[] (hookTitle, prevBridge, pulseLines, beats.content, entities.statusLine, episodeRoleSummary, statusAfter, standout, nextUpHook) in natural Romanized Hinglish (Latin script only, zero Devanagari). Keep highlights[] substrings exact verbatim matches to rewritten content."

    fun spoilerModeDirective(spoilerMode: SpoilerMode, unitWord: String, toEpisode: Int): String = when (spoilerMode) {
        SpoilerMode.FULL -> "SPOILER_MODE: full (cutoff=$unitWord $toEpisode)"
        SpoilerMode.SPOILER_FREE -> "SPOILER_MODE: spoiler_free (zero twists/deaths/reveals; isMajorTwist=false)"
    }

    fun toneDirective(tone: RecapTone): String = when (tone) {
        RecapTone.CRISP ->
            "TONE: Crisp — Ultra-tight, bullet-fast, minimal flourish (15-22 words per beat)."
        RecapTone.CINEMATIC ->
            "TONE: Cinematic — Atmospheric, tension-forward dark-luxury voice with sharp hooks (20-32 words per beat)."
        RecapTone.DEEP_LORE ->
            "TONE: Deep Lore — Highlight subtle worldbuilding, power systems, factions, and thematic callbacks strictly within covered range."
    }

    fun mediaSpecificDirective(
        mediaToken: String,
        seasonNumber: Int,
        partNumber: Int,
        episodeOffset: Int,
        isMovieWatched: Boolean,
        franchisePriorTitles: List<String>,
        crossesSeasonBoundary: Boolean
    ): String = when (mediaToken) {
        "ANIME" -> buildString {
            append("MEDIA_STYLE: ANIME — Honor Season $seasonNumber")
            if (partNumber >= 2) append(" Part $partNumber (continuous epOffset=+$episodeOffset; label e.g. 'S0$seasonNumber · Ep X (Part $partNumber Ep Y)').")
            else append(".")
            if (crossesSeasonBoundary) append(" Include a crisp 2-line priorArcBridge connecting from the previous season/canon movie.")
            append(" Keep OVA/Special context cleanly separated.")
        }
        "SERIES" -> buildString {
            append("MEDIA_STYLE: TV SERIES — ")
            if (seasonNumber == 0) {
                append("This unit is Season 0 (Specials) — isolate cleanly as bonus/special entries separate from main season arcs. ")
            } else {
                append("Season $seasonNumber main arc. ")
            }
            append("Frame beats around A/B plotlines, shifting alliances/motives, investigations/mysteries, and sharp episode-ending hooks.")
        }
        "KDRAMA" ->
            "MEDIA_STYLE: K-DRAMA — Dense 60-70 min episodes: spotlight relationship turns, hidden secrets/identities, antagonist moves, emotional peaks, and classic ending-scene cliffhangers."
        "MOVIE" -> if (!isMovieWatched) {
            val prior = if (franchisePriorTitles.isNotEmpty()) {
                "Prior franchise entries: ${franchisePriorTitles.joinToString(", ")}. "
            } else "Standalone film. "
            "MEDIA_STYLE: MOVIE (0/1 UNWATCHED PRE-WATCH BRIEFING) — Never say 'Ep 1'. $prior Provide a spoiler-free pre-watch briefing covering tone, premise, and what carries into this movie."
        } else {
            "MEDIA_STYLE: MOVIE (1/1 WATCHED BREAKDOWN) — Never say 'Ep 1'. Structure beats strictly as: Act 1 Setup, Act 2 Turning Point, Act 3 Climax, Ending Explained & Post-Credit/Sequel Hook."
        }
        "MANHWA" ->
            "MEDIA_STYLE: MANHWA (KR) — NEVER mention empty Volume numbers. Focus on level-ups, regressions, skill/status windows, dungeon/boss turns, and chapter hooks."
        "MANHUA" ->
            "MEDIA_STYLE: MANHUA (CN/TW/HK) — NEVER mention empty Volume numbers. Focus on cultivation/realm breakthroughs, sect rivalries, artifacts, and power escalations."
        else ->
            "MEDIA_STYLE: MANGA (JP) — Include Chapter + Volume context when volume info is available, highlighting Tankobon arc turns."
    }

    fun buildChunkPrompt(
        identity: RecapIdentityKey,
        mediaType: String,
        subtype: String,
        originCountry: String,
        overallCutoffEp: Int,
        isMovieWatched: Boolean,
        franchisePriorTitles: List<String>,
        crossesSeasonBoundary: Boolean,
        tone: RecapTone,
        unitWord: String,
        seriesSynopsis: String,
        verifiedEpisodes: List<VerifiedEpisodeInfo>,
        previousDigestJson: String?,
        previouslyIntroducedNames: Set<String>,
        extraOverride: String? = null,
        releaseYear: Int? = null,
        verifiedCastNames: List<String> = emptyList(),
        exactSeasonOrPartLabel: String? = null
    ): String {
        val mediaToken = normalizeMediaTypeToken(mediaType, subtype, originCountry)
        val sourceToken = normalizeSourceToken(identity.primarySource)
        val episodesJson = JSONArray().apply {
            verifiedEpisodes
                .filter { it.number in identity.chunkStart..identity.chunkEnd }
                .sortedBy { it.number }
                .forEach { ep ->
                    put(
                        JSONObject().apply {
                            put("number", ep.number + identity.episodeOffset)
                            put("rawNumber", ep.number)
                            put("title", ep.title)
                            put("season", ep.season)
                            if (ep.overview.isNotBlank()) put("overview", ep.overview.take(360))
                        }
                    )
                }
        }
        val introList = previouslyIntroducedNames.take(30).joinToString(", ")
        val castAnchor = verifiedCastNames
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(10)
            .joinToString(", ")
        val cleanSeasonPart = exactSeasonOrPartLabel?.trim().orEmpty()

        return buildString {
            appendLine("GENERATE_RECAP_CHUNK (recapFormatVersion: $RECAP_FORMAT_VERSION_V3)")
            appendLine("IDENTITY_ECHO (copy verbatim):")
            appendLine("- workId: \"${identity.workId}\"")
            appendLine("- canonicalTitle: \"${identity.canonicalTitle}\"")
            if (cleanSeasonPart.isNotEmpty()) {
                appendLine("- seasonOrPart: \"$cleanSeasonPart\"")
            }
            if (releaseYear != null && releaseYear in 1900..2100) {
                appendLine("- releaseYear: $releaseYear")
            }
            appendLine("- source: \"$sourceToken\"")
            appendLine("- providerId: \"${identity.primaryProviderId}\"")
            appendLine("- mediaType: \"$mediaToken\"")
            appendLine("- unitId: \"${identity.unitId}\"")
            appendLine("- seasonNumber: ${identity.seasonNumber}, partNumber: ${identity.partNumber}, episodeOffset: ${identity.episodeOffset}")
            appendLine("- coveredFrom: ${identity.chunkStart}, coveredTo: ${identity.chunkEnd}")
            appendLine("- overallCutoff: $overallCutoffEp")
            appendLine(languageDirective(identity.language))
            appendLine(spoilerModeDirective(identity.spoilerMode, unitWord, overallCutoffEp))
            appendLine(toneDirective(tone))
            appendLine(
                mediaSpecificDirective(
                    mediaToken = mediaToken,
                    seasonNumber = identity.seasonNumber,
                    partNumber = identity.partNumber,
                    episodeOffset = identity.episodeOffset,
                    isMovieWatched = isMovieWatched,
                    franchisePriorTitles = franchisePriorTitles,
                    crossesSeasonBoundary = crossesSeasonBoundary
                )
            )
            if (castAnchor.isNotBlank()) {
                appendLine("VERIFIED_CAST_SPELLING_REF (use ONLY those actually appearing in chunk; never leak future characters): $castAnchor")
            }
            if (seriesSynopsis.isNotBlank()) {
                appendLine("SERIES_SYNOPSIS (context only — never spoil beyond coveredTo): ${seriesSynopsis.take(550)}")
            }
            if (!previousDigestJson.isNullOrBlank()) {
                appendLine("PREVIOUS_CHUNK_DIGEST (for continuity ONLY — do NOT re-summarize prior beats): ${previousDigestJson.take(900)}")
            }
            if (introList.isNotBlank()) {
                appendLine("ALREADY_INTRODUCED_FULL_NAMES: $introList")
            }
            appendLine("VERIFIED_EPISODES_CHUNK (${episodesJson.length()} rows):")
            appendLine(episodesJson.toString())
            if (!extraOverride.isNullOrBlank()) {
                appendLine()
                appendLine(extraOverride)
            }
        }
    }
}
