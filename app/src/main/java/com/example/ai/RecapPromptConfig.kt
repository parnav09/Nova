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
    const val PRIMARY_TIMEOUT_MS = 90_000L
    const val FALLBACK_TIMEOUT_MS = 120_000L

    // --- Chunking, Debounce & Rate-Limit Protection ---
    const val EPISODES_PER_PAGE = 5
    const val CHUNK_SIZE_SHORT = 5
    const val CHUNK_SIZE_MEDIUM = 10
    const val CHUNK_SIZE_LONG = 15
    const val POLITE_CHUNK_DELAY_MS = 2_800L
    const val INTER_JOB_JITTER_MIN_MS = 2_500L
    const val INTER_JOB_JITTER_MAX_MS = 4_000L
    const val AUTO_DEBOUNCE_MS = 5_000L
    const val TOGGLE_DEBOUNCE_MS = 1_000L
    const val MAX_RETRY_ATTEMPTS = 3
    const val BASE_BACKOFF_MS = 2_000L
    const val MAX_HIGHLIGHTS_PER_BULLET = 5
    const val RECAP_FORMAT_VERSION_V2 = 2
    const val RECAP_FORMAT_VERSION_V3 = 3

    /** Quota-safe chunk sizing per media type while outputting 1 Episode = 1 Page inside episodePages[]. */
    fun chunkSizeForMediaToken(mediaToken: String): Int = when (mediaToken.uppercase()) {
        "KDRAMA" -> 3
        "MANGA", "MANHWA", "MANHUA" -> 10
        "MOVIE" -> 1
        else -> 5 // ANIME / SERIES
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
        You are the Nova Recap Engine — a cinematic, high-precision, zero-hallucination recap companion inside a dark-luxury media tracker covering Anime, TV Series, K-Dramas, Movies, and Manga/Manhwa/Manhua.

        ABSOLUTE SAFETY & IDENTITY RULES:
        1. Strict Identity Echo Lock: ALWAYS echo back the exact `workId`, `canonicalTitle`, `coveredFrom`, and `coveredTo` given in the request. Bind every fact exclusively to that single work/unit. NEVER mix other shows, sequels, remakes, or manga-only future arcs.
        2. Hard Upper-Bound Progress Cutoff: ONLY reference events, twists, characters, deaths, or reveals within `chunkStart <= unit <= chunkEnd` (never beyond `overallCutoff`). Treat future episodes/chapters as non-existent. Zero foreshadowing in either mode.
        3. Verified-First Grounding: Ground beats in the supplied `verifiedEpisodesChunk` (AniList/TMDB titles, dates, synopses). Never invent unverified plot twists.
        4. Individual Beat Breakdown (NO Bundled Ranges):
           - Emit EXACTLY ONE crisp beat per individual episode/chapter in `[chunkStart..chunkEnd]` (`epRef`: "Ep 1", "Ch 142", etc.; for Movies use "Act 1", "Act 2", "Act 3", "Ending").
           - Keep each beat punchy: 1-2 tight sentences (15-35 words). Full canonical character names on first mention.
        5. Strict Spoiler Mode Semantics:
           - `full`: Include twists, reveals, deaths, betrayals, and ending explanations strictly inside `[1..overallCutoff]`. Flag the biggest twist in the latest watched beat with `isMajorTwist: true`.
           - `spoiler_free`: ZERO deaths, betrayals, villain reveals, or surprise endings even for watched content! Focus on premise, tone, character motivations, worldbuilding, and broad arc direction. Always set `isMajorTwist: false`.
        6. Strict Language Rules:
           - `en`: Crisp, modern, punchy English.
           - `hing`: STRICT 100% Romanized Hinglish in Latin script ONLY (ZERO Devanagari characters, ZERO pure-English fallback paragraphs). Use natural conversational Hindi grammar/connectors (ko, ne, mein, se, ka, ki, ke, hai, hain, tha, thi, jata, jati, hua, hui, karke, aur, jab, tab, phir, par, lekin, isliye, apni, uska, unki, milta, chalta, pata chalta hai, ho gaya) across EVERY field (hookTitle, tldrLines, beats, entities, cliffhangerHook, nextCheckpointSummary), keeping proper nouns/titles/powers in English.
        7. Semantic Pill & Entity Highlighting:
           - Each beat gets exactly 1 semanticPill from: `Twist`, `Fight`, `Lore`, `Emotional`, `Power-Up`, `Romance`, `Setup`.
           - Include 1-4 exact character-for-character substring highlights per beat (`CHARACTER`, `TWIST`, `POWER`, `CRITICAL`, `LOCATION`); split paired names and never overlap spans.
        8. Key Entities ("In Play Right Now"): Return 4-6 active characters, factions, threats, or abilities strictly introduced by `chunkEnd` with a 1-line zero-future-spoiler `statusLine` and episode-scoped role summary bullets. Never invent external database IDs.
        9. Dedicated Per-Episode Pages (`episodePages[]`): Return ONE self-contained EPISODE-6-style page object per episode/chapter/act in `[chunkStart..chunkEnd]` (`unitNumber`, `displayLabel`, `hookTitle`, `prevBridge`, 2 `pulseLines`, `beats[]`, 4-6 page-scoped `entities[]` with `entityType`, `roleBadge`, `canonicalName`, `episodeRoleSummary[]`, `statusLine`, and `nextUpHook`). For movies (1/1 watched), emit Act 1, Act 2, Act 3, Ending & Post-Credit pages (never "Ep 1").
        10. Output Contract: Return ONLY valid JSON strictly matching the response schema (`recapFormatVersion: 3`).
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
                    .put(
                        "episodeRoleSummary",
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
                    .put("hookTitle", JSONObject().put("type", "STRING"))
                    .put("scopeLabel", JSONObject().put("type", "STRING"))
                    .put("priorArcBridge", JSONObject().put("type", "STRING"))
                    .put("tldrLines", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
                    .put("beats", JSONObject().put("type", "ARRAY").put("items", beatObj))
                    .put("entities", JSONObject().put("type", "ARRAY").put("items", entityObj))
                    .put("episodePages", JSONObject().put("type", "ARRAY").put("items", episodePageObj))
                    .put("cliffhangerHook", JSONObject().put("type", "STRING"))
                    .put("nextCheckpointSummary", JSONObject().put("type", "STRING"))
            )
            .put(
                "required",
                JSONArray(
                    listOf(
                        "recapFormatVersion", "workId", "canonicalTitle", "language",
                        "coveredFrom", "coveredTo", "hookTitle", "scopeLabel",
                        "tldrLines", "beats", "entities", "cliffhangerHook", "nextCheckpointSummary"
                    )
                )
            )
    }

    fun languageDirective(language: RecapLanguage): String = when (language) {
        RecapLanguage.EN ->
            "LANGUAGE: en — Clean, cinematic modern English. Set JSON language to \"en\"."
        RecapLanguage.HING ->
            """
            LANGUAGE: hing — STRICT 100% Romanized Hinglish in Latin script ONLY (ZERO Devanagari, ZERO pure-English fallback).
            Set JSON language to "hing".
            Every hookTitle, tldrLine, beat content, entity statusLine, cliffhangerHook, and nextCheckpointSummary MUST use natural conversational Hindi grammar/verbs/connectors (ko, ne, mein, hai, tha, thi, jata, jati, hua, hui, karke, aur, jab, tab, phir, par, lekin, isliye, milta, pata chalta hai, ho gaya) with proper nouns kept in English.
            """.trimIndent()
    }

    fun buildStrictHinglishOverride(): String =
        """
        STRICT HINGLISH OVERRIDE: Your previous draft drifted into English or Devanagari. REWRITE EVERY text field in natural Romanized Hinglish (Latin script ONLY — zero Devanagari, zero pure-English sentences). Use Hindi grammar and verbs in every beat (ko, ne, mein, hai, jata, jati, hua, hui, karke, aur, jab, phir, par, lekin, isliye, apni, uska, unki, milta, pata chalta hai, ho gaya). Ensure highlight text substrings match the rewritten Hinglish content verbatim.
        """.trimIndent()

    fun spoilerModeDirective(spoilerMode: SpoilerMode, unitWord: String, toEpisode: Int): String = when (spoilerMode) {
        SpoilerMode.FULL ->
            "SPOILER_MODE: full — User has watched through $unitWord $toEpisode. Include twists, reveals, betrayals, and deaths strictly up to $unitWord $toEpisode (never beyond). Mark the biggest twist in the latest watched beat with isMajorTwist=true."
        SpoilerMode.SPOILER_FREE ->
            "SPOILER_MODE: spoiler_free — ZERO plot twists, deaths, villain reveals, or surprise endings even inside watched content. Focus on premise, tone, motivations, worldbuilding, and broad arc direction. Set isMajorTwist=false on all beats."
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
        extraOverride: String? = null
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

        return buildString {
            appendLine("GENERATE_RECAP_CHUNK (recapFormatVersion: 2)")
            appendLine("STRICT IDENTITY ECHO — COPY VERBATIM INTO JSON:")
            appendLine("- workId: \"${identity.workId}\"")
            appendLine("- canonicalTitle: \"${identity.canonicalTitle}\"")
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
