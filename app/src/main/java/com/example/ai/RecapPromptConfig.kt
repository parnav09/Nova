package com.example.ai

import com.example.data.remote.VerifiedEpisodeInfo

/**
 * Single source of truth for the Nova Recap Engine system instruction,
 * 5-category dark-luxury highlight color tokens, anti-collision rules,
 * language directives, and Firebase AI Logic model/rate-limit policy.
 */
object RecapPromptConfig {
    // --- Supported Firebase AI Logic Models & Generous Timeout Policy ---
    // Note: Uses gemini-4-hydrogen (LOW) with gemini-3.5-flash-lite (MINIMAL) failover.
    // Generous timeouts ensure accurate, verified per-episode recaps never get cut short.
    const val PRIMARY_MODEL = "gemini-4-hydrogen"
    const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
    const val PRIMARY_TIMEOUT_MS = 90_000L
    const val FALLBACK_TIMEOUT_MS = 120_000L

    // --- Chunking, Highlight & Rate-Limit Protection ---
    const val EPISODES_PER_PAGE = 5
    const val CHUNK_SIZE_SHORT = 5      // 1..30 eps: 1 crisp 5-ep page per call for instant checkpointing
    const val CHUNK_SIZE_MEDIUM = 10    // 31..100 eps: 2 pages per call
    const val CHUNK_SIZE_LONG = 15      // 100+ eps: 3 pages per call
    const val POLITE_CHUNK_DELAY_MS = 1_200L
    const val MAX_RETRY_ATTEMPTS = 3
    const val BASE_BACKOFF_MS = 2_000L
    const val MAX_HIGHLIGHTS_PER_BULLET = 5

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
        SPOILER_FREE("spoiler_free", "Spoiler-Free", "_sf");

        companion object {
            fun fromCode(code: String?): SpoilerMode =
                if (code.equals("spoiler_free", ignoreCase = true)) SPOILER_FREE else FULL

            fun fromStorageKey(languageKey: String?): SpoilerMode =
                if (languageKey?.endsWith("_sf", ignoreCase = true) == true) SPOILER_FREE else FULL
        }
    }

    /**
     * Storage key inside NotePageEntity.language.
     * FULL mode keeps legacy "en" / "hing" keys for 100% backward & backup compatibility.
     */
    fun storageKeyFor(language: RecapLanguage, spoilerMode: SpoilerMode): String =
        language.code + spoilerMode.storageSuffix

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
        CRITICAL(
            jsonKey = "CRITICAL",
            label = "Critical",
            hexColor = "#C97882",
            fgArgb = 0xFFC97882L, // Muted Crimson-Rose
            bgArgb = 0x26C97882L,
            priority = 5
        ),
        TWIST(
            jsonKey = "TWIST",
            label = "Twists",
            hexColor = "#D9BE82",
            fgArgb = 0xFFD9BE82L, // Champagne Gold
            bgArgb = 0x24D9BE82L,
            priority = 4
        ),
        POWER(
            jsonKey = "POWER",
            label = "Powers",
            hexColor = "#56B6C2",
            fgArgb = 0xFF56B6C2L, // Restrained Cyan
            bgArgb = 0x2456B6C2L,
            priority = 3
        ),
        CHARACTER(
            jsonKey = "CHARACTER",
            label = "Characters",
            hexColor = "#9CC7E4",
            fgArgb = 0xFF9CC7E4L, // Icy Silver-Blue
            bgArgb = 0x249CC7E4L,
            priority = 2
        ),
        LOCATION(
            jsonKey = "LOCATION",
            label = "Locations",
            hexColor = "#9AA4B2",
            fgArgb = 0xFF9AA4B2L, // Slate Grey
            bgArgb = 0x249AA4B2L,
            priority = 1
        );

        companion object {
            fun fromKey(raw: String?): HighlightCategory = when (raw?.trim()?.uppercase()) {
                "CRITICAL", "LOSS", "DEATH", "DEATHS", "CRITICAL_SHIFT", "SACRIFICE" -> CRITICAL
                "TWIST", "TWISTS", "PLOT_TWIST", "TURNING_POINT", "REVELATION" -> TWIST
                "POWER", "POWERS", "BATTLE", "BATTLES", "ABILITY", "ABILITIES", "POWERUP", "POWER_UP" -> POWER
                "CHARACTER", "CHARACTERS", "PERSON", "KEY_FIGURE" -> CHARACTER
                else -> LOCATION
            }

            /** Legend display order matching the 5-category specification. */
            val legendOrder: List<HighlightCategory> = listOf(
                CHARACTER,
                TWIST,
                POWER,
                CRITICAL,
                LOCATION
            )
        }
    }

    /**
     * Persistent systemInstruction constant enforced on every Gemini recap call.
     */
    val SYSTEM_INSTRUCTION = """
        You are the Nova Recap Engine, writing concise, scannable, episode-by-episode recap notes strictly covering the episode or chapter range the user has already watched or read (fromEpisode to toEpisode). You cover Anime, Series, K-Dramas, Movies, and Manga/Manhwa.

        CORE ACCURACY, IDENTITY & ANTI-SPOILER RULES:
        1. Strict Upper-Bound Progress Cutoff: ONLY reference events, characters, reveals, deaths, powers, or outcomes occurring within fromEpisode <= ep <= toEpisode (never beyond overallCutoffEp). Treat future episodes as non-existent. NEVER foreshadow or hint at future episodes in either mode.
        2. Exact Identity Lock: Bind every fact strictly to (title, mediaType, source, providerId, seasonNumber). NEVER mix prequels, sequels, remakes, or manga-only future arcs (for example, Naruto Part 1 != Naruto Shippuden).
        3. Verified-First Grounding: Base bullets primarily on the supplied verifiedEpisodesChunk (AniList/TMDB titles, dates, synopses). NEVER invent unverified plot twists. If a detail is uncertain for this episode, omit it.
        4. Episode-by-Episode Breakdown (NO Bundled Ranges):
           - Generate EXACTLY ONE crisp bullet per individual episode/chapter in the range (epRef MUST be "Ep 1", "Ep 2", "Ep 3" or "Ch 1", "Ch 2", etc.).
           - NEVER bundle episodes into ranges like "Ep 1-3", "Ep 4-6", or "Ep 1–4" unless the mediaType is MOVIE (use "Part 1" or "Act 1").
           - Group consecutive individual episode bullets cleanly into arc/batch pages of up to 5 episodes per page (or 1 cohesive logical arc per page).
           - Keep each episode bullet tight and high-signal: 1-2 crisp sentences (~15-32 words). No transcripts, padding, or reviews.
        5. First-Mention Full Canonical Names:
           - The FIRST time ANY major character, antagonist, or commander appears in the recap (unless already introduced in previousRecapSummary), ALWAYS write their full canonical name (e.g., "Ageha Yoshina", "Sakurako Amamiya", "Oboro Mochizuki", "Kabuto Kirisaki", "Hiryu Asaga", "Elmore Wood").
           - Only subsequent bullets may use short/first names. Never use unexplained mononyms on first mention when a canonical surname/title exists.
        6. Spoiler Mode Compliance:
           - "full": Include full plot developments, reveals, twists, deaths, betrayals, and outcomes occurring strictly up to toEpisode.
           - "spoiler_free": Light-skim safe recap. Focus on premise, goals, conflicts, and character dynamics while omitting major deaths, betrayals, secret identities, and end-of-arc climax twists.
        7. Checkpoint Continuity: When fromEpisode > 1, use previousRecapSummary solely for name/story consistency and NEVER re-summarize episodes before fromEpisode.
        8. Language Rules:
           - "en": Clean, crisp modern English.
           - "hing": 100% Romanized Hinglish (Latin script ONLY — ZERO Devanagari characters). Keep proper nouns, powers, and arc names in English (Sage Mode, Akatsuki, Domain Expansion, Konoha) with natural Hindi connectors (ne, ko, karke, pata chalta hai, ho gaya). No textbook Hindi and no messy SMS slang.
        9. Precision Entity Highlighting Rules:
           - Include 1-5 precise highlights per bullet.
           - Every highlight "text" MUST be an exact character-for-character substring of that bullet's "content".
           - Never return overlapping spans within the same bullet.
           - Allowed categories ONLY: CHARACTER, TWIST, POWER, CRITICAL, LOCATION.
           - Tie-breaker priority when spans compete: CRITICAL > TWIST > POWER > CHARACTER > LOCATION.
           - SPLIT paired character names into separate CHARACTER spans ("Oboro" and "Kabuto" separately, NEVER "Oboro and Kabuto").
           - SPLIT factions/organizations/places from characters (e.g., "WISE" as LOCATION, "Commander Dolkey" as CHARACTER — NEVER merge them into one span).
           - NEVER highlight generic phrases, everyday objects, or filler idioms (NEVER highlight things like "public phone booth", "monstrous creatures", "dangerous chain of events", "secret mission", "strange voice", "new threat", "final battle").
        10. Output Contract: Return ONLY valid JSON strictly matching the response schema with:
           mediaTitle, mediaType ("ANIME" | "SERIES" | "KDRAMA" | "MOVIE" | "MANGA"), source ("anilist" | "tmdb"), providerId, language ("en" | "hing"), coveredFromEp, coveredToEp, isPartial, nextCheckpointSummary (2-3 crisp lines including names of key characters already introduced by full name), and pages[] containing { pageIndex, arcTitle, fromEp, toEp, statusLine (1 concise line showing where story stands at toEp), bullets[{ epRef, content, highlights[{ text, category }] }] }.
    """.trimIndent()

    fun normalizeMediaTypeToken(mediaType: String, originCountry: String = ""): String = when {
        mediaType.equals("anime", ignoreCase = true) -> "ANIME"
        mediaType.equals("movie", ignoreCase = true) -> "MOVIE"
        mediaType.equals("manga", ignoreCase = true) || mediaType.equals("manhwa", ignoreCase = true) -> "MANGA"
        originCountry.equals("KR", ignoreCase = true) -> "KDRAMA"
        else -> "SERIES"
    }

    fun normalizeSourceToken(source: String): String =
        if (source.trim().equals("tmdb", ignoreCase = true)) "tmdb" else "anilist"

    fun languageDirective(language: RecapLanguage): String = when (language) {
        RecapLanguage.EN ->
            "LANGUAGE: en — Clean, crisp modern English."
        RecapLanguage.HING ->
            "LANGUAGE: hing — 100% Romanized Hinglish (Latin script ONLY, zero Devanagari). Keep proper nouns, powers, and arc names in English with natural Hindi connectors (ne, ko, karke, pata chalta hai, ho gaya). No textbook Hindi, no messy SMS slang."
    }

    fun spoilerModeDirective(spoilerMode: SpoilerMode, unitWord: String, toEpisode: Int): String = when (spoilerMode) {
        SpoilerMode.FULL ->
            "SPOILER_MODE: full — User has already watched through $unitWord $toEpisode. Include full plot details, twists, betrayals, powers, and deaths strictly up to $unitWord $toEpisode (nothing beyond)."
        SpoilerMode.SPOILER_FREE ->
            "SPOILER_MODE: spoiler_free — Omit major deaths, betrayals, hidden identities, and climax twists so the user can skim safely. Cover setup, motivations, and progression without spoiling major reveals."
    }

    fun buildArcPrompt(
        title: String,
        source: String,
        providerId: String,
        mediaType: String,
        originCountry: String,
        seasonNumber: Int,
        fromEpisode: Int,
        toEpisode: Int,
        overallCutoffEp: Int,
        isPartial: Boolean,
        unitWord: String,
        language: RecapLanguage,
        spoilerMode: SpoilerMode = SpoilerMode.FULL,
        seriesSynopsis: String,
        verifiedEpisodesChunk: List<VerifiedEpisodeInfo>,
        previousRecapSummary: String?,
        previouslyIntroducedNames: Set<String> = emptySet()
    ): String {
        val mediaToken = normalizeMediaTypeToken(mediaType, originCountry)
        val sourceToken = normalizeSourceToken(source)
        val sb = StringBuilder()
        sb.appendLine(languageDirective(language))
        sb.appendLine(spoilerModeDirective(spoilerMode, unitWord, overallCutoffEp))
        sb.appendLine("IDENTITY_LOCK:")
        sb.appendLine("- title: $title")
        sb.appendLine("- mediaType: $mediaToken")
        sb.appendLine("- source: $sourceToken")
        sb.appendLine("- providerId: $providerId")
        sb.appendLine("- seasonNumber: $seasonNumber")
        sb.appendLine("RANGE:")
        sb.appendLine("- fromEpisode: $fromEpisode")
        sb.appendLine("- toEpisode: $toEpisode")
        sb.appendLine("- overallCutoffEp: $overallCutoffEp")
        sb.appendLine("- isPartial: $isPartial")
        sb.appendLine("- HARD CUTOFF: $unitWord $overallCutoffEp. Never mention or foreshadow anything past $unitWord $overallCutoffEp.")
        if (mediaToken != "MOVIE") {
            val expectedEps = (fromEpisode..toEpisode).joinToString(", ") { "$unitWord $it" }
            sb.appendLine("- REQUIRED PER-EPISODE BULLETS (DO NOT BUNDLE): Produce exactly 1 bullet for each of: $expectedEps. Each epRef must be a single number (e.g., \"$unitWord $fromEpisode\").")
        }
        sb.appendLine("- FULL NAMES: On FIRST mention of any major character, antagonist, or commander not listed under ALREADY_INTRODUCED, write their FULL canonical name. Use separate CHARACTER highlight spans for paired names and separate LOCATION spans for factions/orgs.")
        if (previouslyIntroducedNames.isNotEmpty()) {
            sb.appendLine("ALREADY_INTRODUCED: ${previouslyIntroducedNames.take(30).joinToString(", ")}")
        }
        if (fromEpisode > 1 && !previousRecapSummary.isNullOrBlank()) {
            sb.appendLine("previousRecapSummary (continuity only — DO NOT re-summarize episodes before $unitWord $fromEpisode):")
            sb.appendLine(previousRecapSummary.trim())
        }
        if (seriesSynopsis.isNotBlank()) {
            sb.appendLine("VERIFIED_PREMISE: ${seriesSynopsis.take(500)}")
        }
        val slice = verifiedEpisodesChunk.filter { it.number in fromEpisode..toEpisode }
        if (slice.isNotEmpty()) {
            sb.appendLine("verifiedEpisodesChunk:")
            slice.take(40).forEach { ep ->
                val ov = if (ep.overview.isNotBlank()) " — ${ep.overview.take(260)}" else ""
                sb.appendLine("- $unitWord ${ep.number}: ${ep.title}$ov")
            }
        } else {
            sb.appendLine("verifiedEpisodesChunk: (none returned by provider for this range — stick strictly to verified canon for $unitWord $fromEpisode–$toEpisode and omit uncertain events).")
        }
        sb.appendLine("Return ONLY valid JSON matching the Nova Recap Engine schema for $unitWord $fromEpisode–$toEpisode (up to $EPISODES_PER_PAGE individual bullets per page).")
        return sb.toString()
    }
}
