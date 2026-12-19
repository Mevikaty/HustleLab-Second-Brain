package com.example.ai

import android.content.Context
import android.content.pm.PackageManager
import com.example.data.model.Citation
import com.example.data.model.NoteRecord
import com.example.data.search.HybridSearchEngine
import kotlin.math.ln

data class LocalRagAnswer(
    val answerText: String,
    val citations: List<Citation>,
    val missingEvidence: Boolean,
    val engineLabel: String = "Local Offline RAG"
)

data class NoteSuggestions(
    val summary: String,
    val suggestedTags: List<String>,
    val suggestedLinks: List<NoteRecord>,
    val engineLabel: String
)

data class AiCapabilityStatus(
    val offlineEngineReady: Boolean = true,
    val aiCorePackagePresent: Boolean = false,
    val cloudGeminiConfigured: Boolean = true
)

/**
 * Deterministic, 100% offline extractive summarization, tag/link suggestion, and local RAG QA.
 * Requires zero network access, zero downloaded weights, and never fabricates unsupported facts.
 */
object LocalRagEngine {

    fun detectCapabilities(context: Context): AiCapabilityStatus {
        val aiCorePresent = try {
            context.packageManager.getPackageInfo("com.google.android.aicore", 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
        return AiCapabilityStatus(
            offlineEngineReady = true,
            aiCorePackagePresent = aiCorePresent,
            cloudGeminiConfigured = true
        )
    }

    fun summarizeNote(content: String, maxSentences: Int = 3, isDutch: Boolean = false): String {
        val clean = content
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("#+\\s*"), "")
            .replace(Regex("\\[\\[([^\\]|]+)(?:\\|([^\\]]+))?]]")) { it.groupValues[2].ifBlank { it.groupValues[1] } }
            .replace(Regex("[*_`>]"), "")
            .trim()
        if (clean.isBlank()) {
            return if (isDutch) "Geen inhoud beschikbaar om samen te vatten." else "No content available to summarize."
        }

        val sentences = clean.split(Regex("(?<=[.!?])\\s+|\n+"))
            .map { it.trim() }
            .filter { it.length >= 25 }
        if (sentences.isEmpty()) return clean.take(260)
        if (sentences.size <= maxSentences) return sentences.joinToString(" ")

        val freq = mutableMapOf<String, Int>()
        sentences.forEach { sentence ->
            HybridSearchEngine.tokenize(sentence).forEach { token ->
                freq[token] = (freq[token] ?: 0) + 1
            }
        }

        val scored = sentences.mapIndexed { idx, sentence ->
            val tokens = HybridSearchEngine.tokenize(sentence)
            val baseScore = if (tokens.isEmpty()) 0.0 else tokens.sumOf { (freq[it] ?: 0).toDouble() } / ln(tokens.size + 2.5)
            val positionBoost = if (idx == 0) 1.25 else if (idx < 3) 1.1 else 1.0
            Triple(idx, sentence, baseScore * positionBoost)
        }

        return scored
            .sortedByDescending { it.third }
            .take(maxSentences)
            .sortedBy { it.first }
            .joinToString(" ") { it.second }
    }

    fun suggestTags(title: String, content: String, existingTags: List<String>, limit: Int = 6): List<String> {
        val existingSet = existingTags.map { it.lowercase() }.toSet()
        return HybridSearchEngine.extractTopKeywords("$title $title $content", limit + existingSet.size)
            .map { it.lowercase() }
            .filter { it !in existingSet && it.length >= 3 && !it.all(Char::isDigit) }
            .distinct()
            .take(limit)
    }

    fun suggestRelatedNotes(currentNoteId: Long, title: String, content: String, tags: List<String>, allNotes: List<NoteRecord>, limit: Int = 4): List<NoteRecord> {
        val candidates = allNotes.filter { it.id != currentNoteId }
        if (candidates.isEmpty()) return emptyList()
        val query = "$title ${tags.joinToString(" ")} ${HybridSearchEngine.extractTopKeywords(content, 8).joinToString(" ")}"
        val docs = candidates.associate { it.id to "${it.title} ${it.tags.joinToString(" ")} ${it.content}" }
        val sims = HybridSearchEngine.computeSemanticScores(query, docs)
        return candidates
            .map { note ->
                val shared = note.tags.intersect(tags.toSet()).size
                val score = (sims[note.id] ?: 0f) + shared * 0.12f
                note to score
            }
            .filter { it.second >= 0.18f }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    /**
     * Generates a grounded extractive answer strictly from retrieved local passages.
     * Explicitly states when evidence is missing or weak instead of hallucinating.
     */
    fun answerLocally(query: String, citations: List<Citation>, isDutch: Boolean): LocalRagAnswer {
        if (citations.isEmpty()) {
            val message = if (isDutch) {
                "Ik kon geen betrouwbare bronpassages in je lokale kluis vinden om deze vraag te beantwoorden.\n\nVoeg eerst relevante notities of PDF/Markdown-documenten toe, of formuleer je vraag met andere trefwoorden."
            } else {
                "I could not find reliable source passages in your local vault to answer this question.\n\nAdd relevant notes or import PDF/Markdown documents, or try rephrasing with different keywords."
            }
            return LocalRagAnswer(
                answerText = message,
                citations = emptyList(),
                missingEvidence = true
            )
        }

        val strongEvidence = citations.filter { it.score >= 0.22f }
        val usedCitations = if (strongEvidence.isNotEmpty()) strongEvidence else citations.take(2)
        val isWeak = strongEvidence.isEmpty()

        val body = buildString {
            if (isWeak) {
                if (isDutch) {
                    appendLine("⚠️ Beperkt bewijs gevonden in je lokale kluis. Hier zijn de meest verwante passages die ik kon vinden:")
                } else {
                    appendLine("⚠️ Limited evidence found in your local vault. Here are the closest matching passages:")
                }
                appendLine()
            } else {
                if (isDutch) {
                    appendLine("Op basis van ${usedCitations.size} lokale bronpassage(s) in je kluis:")
                } else {
                    appendLine("Based on ${usedCitations.size} local source passage(s) in your vault:")
                }
                appendLine()
            }

            usedCitations.forEachIndexed { i, citation ->
                appendLine("[${i + 1}] **${citation.noteTitle}** (${(citation.score * 100).toInt()}%)")
                appendLine("> ${citation.snippet}")
                appendLine()
            }

            if (isDutch) {
                append("_Tip: Tik op een bronchip hieronder om het volledige document te openen, of schakel optioneel Gemini Deep Thinking in voor een diepere synthese._")
            } else {
                append("_Tip: Tap a source chip below to inspect the full document, or optionally enable Gemini Deep Thinking for deeper synthesis._")
            }
        }

        return LocalRagAnswer(
            answerText = body.trim(),
            citations = usedCitations,
            missingEvidence = isWeak
        )
    }
}
