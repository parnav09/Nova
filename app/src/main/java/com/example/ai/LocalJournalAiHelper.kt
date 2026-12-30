package com.example.ai

import com.example.ai.RecapPromptConfig.RecapLanguage
import com.example.ai.RecapPromptConfig.SpoilerMode
import com.example.data.remote.ApiConfigRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Strictly local, explicit-tap-only Gemini helpers for:
 * 1. `Deep Dive (This Ep)` single-character profile analysis.
 * 2. Optional `Last Page` Season / Volume / Movie Finale AI summary.
 *
 * Guardrails:
 * - Never auto-run during normal recap generation.
 * - Strictly honors active `Full` / `Safe` and `EN` / `HING` stream isolation.
 * - Outputs are stored strictly on-device in [com.example.data.local.InternalJournalNotes]
 *   and are NEVER uploaded to Supabase or GitHub.
 */
object LocalJournalAiHelper {

    suspend fun generateCharacterDeepDive(
        workTitle: String,
        displayLabel: String,
        episodeNumber: Int,
        entity: RecapEntityChip,
        episodeContext: String,
        language: RecapLanguage,
        spoilerMode: SpoilerMode,
        restClient: GeminiRestClient = GeminiRestClient()
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val langRule = if (language == RecapLanguage.HING) {
                "LANGUAGE: STRICT Romanized Hinglish in Latin script ONLY (zero Devanagari)."
            } else {
                "LANGUAGE: Crisp, insightful modern English."
            }
            val spoilerRule = if (spoilerMode == SpoilerMode.SPOILER_FREE) {
                "SPOILER MODE: SAFE — ZERO deaths, betrayals, secret identities, villain reveals, or surprise endings. Discuss premise, demeanor, and tone strictly safe for first-time viewers."
            } else {
                "SPOILER MODE: FULL (LOCKED STRICTLY <= $episodeNumber) — NEVER reference future episodes, future arcs, or future twists."
            }
            val sys = """
                You are an observant dark-luxury media journal companion writing a concise character deep dive for a single episode.
                $langRule
                $spoilerRule
                Output JSON matching {"analysis": "string"} (2 short paragraphs, ~80-130 words total, calm editorial voice, no hype).
            """.trimIndent()
            val prompt = buildString {
                appendLine("WORK: $workTitle")
                appendLine("SCOPE: $displayLabel (STRICT CUTOFF: $episodeNumber)")
                appendLine("CHARACTER: ${entity.name} (${entity.roleBadge}, ${entity.importance})")
                if (entity.statusLine.isNotBlank()) appendLine("STATUS: ${entity.statusLine}")
                if (entity.episodeRoleSummary.isNotEmpty()) {
                    appendLine("THIS EPISODE: ${entity.episodeRoleSummary.joinToString(" | ")}")
                }
                if (episodeContext.isNotBlank()) appendLine("EP CONTEXT: ${episodeContext.take(450)}")
            }
            val schema = JSONObject()
                .put("type", "OBJECT")
                .put("properties", JSONObject().put("analysis", JSONObject().put("type", "STRING")))
                .put("required", JSONArray(listOf("analysis")))
            val cfg = ApiConfigRegistry.current
            val res = restClient.generateStructuredJson(
                model = cfg.geminiPrimaryModel,
                systemInstruction = sys,
                userPrompt = prompt,
                responseSchemaJson = schema,
                maxOutputTokens = 768,
                readTimeoutMs = 30_000L
            )
            JSONObject(res.rawJson).optString("analysis", "").trim()
                .ifBlank { error("Empty deep dive response.") }
        }
    }

    suspend fun generateFinaleSummary(
        workTitle: String,
        mediaLabel: String,
        scopeTitle: String,
        episodeHooks: List<String>,
        averageRating: Float?,
        topMood: String?,
        language: RecapLanguage,
        spoilerMode: SpoilerMode,
        restClient: GeminiRestClient = GeminiRestClient()
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val langRule = if (language == RecapLanguage.HING) {
                "LANGUAGE: STRICT Romanized Hinglish in Latin script ONLY (zero Devanagari)."
            } else {
                "LANGUAGE: Crisp, reflective dark-luxury English."
            }
            val spoilerRule = if (spoilerMode == SpoilerMode.SPOILER_FREE) {
                "SPOILER MODE: SAFE — ZERO twists, deaths, villain reveals, or endings. Write a spoiler-free vibe & arc retrospective."
            } else {
                "SPOILER MODE: FULL — Summarize the emotional & narrative arc across the covered episodes cleanly."
            }
            val sys = """
                You are an editorial media journal writing a calm, reflective wrap-up summary for the final page of a watched season/volume/movie.
                $langRule
                $spoilerRule
                Output JSON matching {"summary": "string"} (1 tight paragraph, 65-110 words, zero fluff).
            """.trimIndent()
            val prompt = buildString {
                appendLine("WORK: $workTitle ($mediaLabel)")
                appendLine("FINALE HEADER: $scopeTitle")
                if (averageRating != null) appendLine("USER AVG RATING: ${"%.1f".format(averageRating)} / 10")
                if (!topMood.isNullOrBlank()) appendLine("DOMINANT MOOD: $topMood")
                if (episodeHooks.isNotEmpty()) {
                    appendLine("COVERED BEATS:")
                    episodeHooks.take(18).forEach { appendLine("- ${it.take(120)}") }
                }
            }
            val schema = JSONObject()
                .put("type", "OBJECT")
                .put("properties", JSONObject().put("summary", JSONObject().put("type", "STRING")))
                .put("required", JSONArray(listOf("summary")))
            val cfg = ApiConfigRegistry.current
            val res = restClient.generateStructuredJson(
                model = cfg.geminiPrimaryModel,
                systemInstruction = sys,
                userPrompt = prompt,
                responseSchemaJson = schema,
                maxOutputTokens = 768,
                readTimeoutMs = 30_000L
            )
            JSONObject(res.rawJson).optString("summary", "").trim()
                .ifBlank { error("Empty summary response.") }
        }
    }
}
