package com.example.data.search

import kotlin.math.ln
import kotlin.math.sqrt

data class TextChunk(
    val index: Int,
    val heading: String,
    val text: String,
    val keywords: List<String>,
    val startOffset: Int,
    val endOffset: Int
)

/**
 * Pure-Kotlin offline lexical + TF-IDF cosine semantic search engine supporting Dutch and English.
 * Runs 100% locally without network access or large external model downloads.
 */
object HybridSearchEngine {
    private val TOKEN_REGEX = Regex("[\\p{L}\\p{N}]{2,}")
    private val WIKILINK_REGEX = Regex("""\[\[([^\]|#]+)(?:[|#][^\]]*)?]]""")
    private val HASHTAG_REGEX = Regex("""(?<!\w)#([\p{L}\p{N}_/-]{2,40})""")

    private val STOPWORDS = setOf(
        // Dutch
        "de", "het", "een", "en", "van", "in", "op", "te", "dat", "die", "voor", "met",
        "zijn", "was", "aan", "ook", "als", "maar", "om", "dan", "niet", "nog", "bij",
        "uit", "tot", "over", "wat", "hoe", "wie", "waar", "deze", "dit", "zij", "wij",
        "ik", "je", "jij", "u", "mij", "ons", "hun", "haar", "hem", "kan", "zal", "wordt",
        "heeft", "hebben", "meer", "wel", "al", "er", "geen", "zo", "naar", "door",
        // English
        "the", "and", "for", "that", "this", "with", "are", "from", "was", "were", "have",
        "has", "had", "not", "but", "you", "your", "can", "will", "just", "into", "over",
        "about", "what", "how", "who", "where", "when", "why", "which", "their", "they",
        "our", "his", "her", "its", "all", "any", "been", "being", "than", "then", "also",
        "more", "some", "such", "only", "very", "here", "there"
    )

    fun tokenize(text: String): List<String> =
        TOKEN_REGEX.findAll(text.lowercase())
            .map { it.value }
            .filter { it !in STOPWORDS && it.length >= 2 }
            .toList()

    /** Light bilingual suffix normalization for better Dutch/English recall */
    fun stemLight(token: String): String {
        val t = token.lowercase()
        return when {
            t.length > 6 && t.endsWith("ing") -> t.dropLast(3)
            t.length > 6 && t.endsWith("heden") -> t.dropLast(5)
            t.length > 5 && t.endsWith("en") -> t.dropLast(2)
            t.length > 5 && t.endsWith("ed") -> t.dropLast(2)
            t.length > 5 && t.endsWith("er") -> t.dropLast(2)
            t.length > 4 && t.endsWith("s") && !t.endsWith("ss") -> t.dropLast(1)
            else -> t
        }
    }

    fun extractWikiLinks(content: String): List<String> =
        WIKILINK_REGEX.findAll(content)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .toList()

    fun extractHashtags(content: String): List<String> =
        HASHTAG_REGEX.findAll(content)
            .map { it.groupValues[1].trim().lowercase() }
            .filter { it.isNotBlank() && !it.all { ch -> ch.isDigit() } }
            .distinct()
            .toList()

    fun extractTopKeywords(text: String, limit: Int = 8): List<String> {
        val freq = mutableMapOf<String, Int>()
        for (token in tokenize(text)) {
            if (token.length >= 3) {
                freq[token] = (freq[token] ?: 0) + 1
            }
        }
        return freq.entries
            .sortedByDescending { it.value * 10 + it.key.length }
            .take(limit)
            .map { it.key }
    }

    fun buildFtsQuery(rawQuery: String): String {
        val terms = tokenize(rawQuery)
            .take(8)
            .map { it.replace(Regex("[^\\p{L}\\p{N}]"), "") }
            .filter { it.length >= 2 }
        if (terms.isEmpty()) return ""
        return terms.joinToString(" OR ") { "${it}*" }
    }

    fun chunkDocument(content: String, maxChunkChars: Int = 550): List<TextChunk> {
        if (content.isBlank()) return emptyList()
        val lines = content.lines()
        val chunks = mutableListOf<TextChunk>()
        var currentHeading = ""
        val buffer = StringBuilder()
        var chunkStart = 0
        var runningOffset = 0
        var index = 0

        fun flush() {
            val text = buffer.toString().trim()
            if (text.isNotEmpty()) {
                chunks.add(
                    TextChunk(
                        index = index++,
                        heading = currentHeading,
                        text = text,
                        keywords = extractTopKeywords("$currentHeading $text", 10),
                        startOffset = chunkStart,
                        endOffset = (chunkStart + text.length).coerceAtMost(content.length)
                    )
                )
            }
            buffer.clear()
        }

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("#")) {
                if (buffer.isNotBlank()) flush()
                currentHeading = trimmed.trimStart('#', ' ')
                chunkStart = runningOffset
            }
            if (buffer.length + line.length + 1 > maxChunkChars && buffer.isNotBlank()) {
                flush()
                chunkStart = runningOffset
            }
            if (buffer.isNotEmpty()) buffer.append('\n')
            buffer.append(line)
            runningOffset += line.length + 1
        }
        if (buffer.isNotBlank()) flush()
        return chunks
    }

    /**
     * Computes TF-IDF cosine similarity between a query and each candidate text document.
     */
    fun computeSemanticScores(query: String, documents: Map<Long, String>): Map<Long, Float> {
        val queryStems = tokenize(query).map(::stemLight)
        if (queryStems.isEmpty() || documents.isEmpty()) return emptyMap()

        val docStems = documents.mapValues { tokenize(it.value).map(::stemLight) }
        val totalDocs = documents.size.toDouble()
        val df = mutableMapOf<String, Int>()
        for (stems in docStems.values) {
            for (term in stems.toSet()) {
                df[term] = (df[term] ?: 0) + 1
            }
        }

        fun idf(term: String): Double = ln((totalDocs + 1.0) / ((df[term] ?: 0) + 1.0)) + 1.0

        val qTf = queryStems.groupingBy { it }.eachCount()
        val qVec = qTf.mapValues { (term, count) -> (1.0 + ln(count.toDouble())) * idf(term) }
        val qNorm = sqrt(qVec.values.sumOf { it * it }).coerceAtLeast(1e-6)

        val scores = mutableMapOf<Long, Float>()
        for ((docId, stems) in docStems) {
            if (stems.isEmpty()) {
                scores[docId] = 0f
                continue
            }
            val dTf = stems.groupingBy { it }.eachCount()
            var dot = 0.0
            var dNormSq = 0.0
            for ((term, count) in dTf) {
                val weight = (1.0 + ln(count.toDouble())) * idf(term)
                dNormSq += weight * weight
                qVec[term]?.let { qWeight -> dot += qWeight * weight }
            }
            val denom = qNorm * sqrt(dNormSq).coerceAtLeast(1e-6)
            val sim = (dot / denom).toFloat().coerceIn(0f, 1f)
            scores[docId] = sim
        }
        return scores
    }

    /** Computes lightweight lexical overlap score [0..1] for title/body/tags */
    fun computeLexicalScore(query: String, title: String, body: String, tags: List<String>): Float {
        val terms = tokenize(query)
        if (terms.isEmpty()) return 0f
        val titleLower = title.lowercase()
        val bodyLower = body.lowercase()
        val tagsLower = tags.joinToString(" ").lowercase()
        var score = 0f
        for (term in terms) {
            if (titleLower.contains(term)) score += 0.50f
            if (tagsLower.contains(term)) score += 0.30f
            if (bodyLower.contains(term)) score += 0.25f
        }
        return (score / terms.size.coerceAtLeast(1)).coerceIn(0f, 1f)
    }

    /** Builds a concise snippet centered around the first matching query term */
    fun extractBestSnippet(content: String, query: String, maxLength: Int = 180): String {
        val clean = content.replace(Regex("\\s+"), " ").trim()
        if (clean.length <= maxLength) return clean
        val terms = tokenize(query)
        val lower = clean.lowercase()
        val hitIndex = terms.mapNotNull { term ->
            val idx = lower.indexOf(term)
            if (idx >= 0) idx else null
        }.minOrNull() ?: 0

        val start = (hitIndex - 50).coerceAtLeast(0)
        val end = (start + maxLength).coerceAtMost(clean.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < clean.length) "…" else ""
        return prefix + clean.substring(start, end).trim() + suffix
    }
}
