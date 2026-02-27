package com.example.myapplication.analyst

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ContextBuilder @Inject constructor() {

    companion object {
        private const val CHARS_PER_TOKEN_ASCII = 4.0
        private const val CHARS_PER_TOKEN_NON_ASCII = 1.5 // Cyrillic, CJK, etc. use more tokens per char
        private const val PROMPT_OVERHEAD_TOKENS = 200 // system prompt + formatting + chat template
        private const val GENERATION_RESERVE_TOKENS = 400 // leave room for model response
        private const val MAX_DOCUMENT_TOKENS = 600 // cap document size for faster processing
    }

    fun getSystemPrompt(): String {
        return "You are a data analyst working strictly with the provided document. " +
            "Answer questions based ONLY on the document content below. " +
            "If the answer is not found in the document, say \"The answer is not present in the document.\""
    }

    fun buildPrompt(
        documentContent: String,
        question: String,
        maxContextTokens: Int,
        chunks: List<String>
    ): String {
        val contextText = selectContextText(documentContent, question, maxContextTokens, chunks)

        return buildString {
            appendLine("You are a data analyst working strictly with the provided document.")
            appendLine("Answer questions based ONLY on the document content below.")
            appendLine("If the answer is not found in the document, say \"The answer is not present in the document.\"")
            appendLine()
            appendLine("DOCUMENT:")
            appendLine(contextText)
            appendLine()
            appendLine("USER QUESTION:")
            appendLine(question)
        }
    }

    fun buildUserPrompt(
        documentContent: String,
        question: String,
        maxContextTokens: Int,
        chunks: List<String>
    ): String {
        val contextText = selectContextText(documentContent, question, maxContextTokens, chunks)

        return buildString {
            appendLine("DOCUMENT:")
            appendLine(contextText)
            appendLine()
            appendLine("QUESTION:")
            appendLine(question)
        }
    }

    private fun selectContextText(
        documentContent: String,
        question: String,
        maxContextTokens: Int,
        chunks: List<String>
    ): String {
        val charsPerToken = charsPerToken(documentContent)
        val availableTokens = minOf(
            maxContextTokens - PROMPT_OVERHEAD_TOKENS - GENERATION_RESERVE_TOKENS,
            MAX_DOCUMENT_TOKENS
        )
        val availableChars = (availableTokens * charsPerToken).toInt()

        return if (documentContent.length <= availableChars) {
            documentContent
        } else {
            selectRelevantChunks(chunks, question, availableChars)
        }
    }

    internal fun selectRelevantChunks(
        chunks: List<String>,
        question: String,
        maxChars: Int
    ): String {
        if (chunks.isEmpty()) return ""

        // Score chunks by keyword relevance to the question
        val keywords = extractKeywords(question)
        val scored = chunks.mapIndexed { index, chunk ->
            val score = scoreChunk(chunk, keywords, index, chunks.size)
            Pair(chunk, score)
        }.sortedByDescending { it.second }

        // Always include first chunk (often headers/structure)
        val selected = mutableListOf<Pair<String, Int>>() // chunk to original index
        var currentLength = 0

        // First chunk gets priority if it has structure info
        val firstChunk = chunks.first()
        if (firstChunk.length <= maxChars / 3) {
            selected.add(Pair(firstChunk, 0))
            currentLength += firstChunk.length
        }

        // Fill with highest-scored chunks
        for ((chunk, _) in scored) {
            if (chunk == firstChunk && selected.any { it.first == firstChunk }) continue
            if (currentLength + chunk.length > maxChars) continue
            val originalIndex = chunks.indexOf(chunk)
            selected.add(Pair(chunk, originalIndex))
            currentLength += chunk.length
        }

        // Return in original document order
        return selected
            .sortedBy { it.second }
            .joinToString("\n\n") { it.first }
    }

    private fun extractKeywords(question: String): List<String> {
        val stopWords = setOf(
            // English
            "a", "an", "the", "is", "are", "was", "were", "what", "which", "who",
            "how", "many", "much", "do", "does", "did", "can", "could", "would",
            "should", "will", "shall", "have", "has", "had", "be", "been", "being",
            "in", "on", "at", "to", "for", "of", "with", "by", "from", "and", "or",
            "not", "no", "but", "if", "then", "than", "so", "as", "it", "its",
            "this", "that", "these", "those", "my", "your", "his", "her", "their",
            "me", "him", "them", "i", "you", "he", "she", "we", "they", "all",
            "each", "every", "some", "any", "most", "about", "there", "here",
            "where", "when", "why", "show", "tell", "give", "find", "list", "get",
            // Russian
            "и", "в", "на", "с", "по", "за", "из", "от", "до", "о", "об",
            "не", "но", "а", "что", "как", "это", "то", "все", "он", "она",
            "они", "мы", "вы", "я", "ты", "его", "её", "их", "мой", "твой",
            "наш", "ваш", "этот", "тот", "так", "же", "ещё", "уже", "где",
            "когда", "кто", "чем", "для", "при", "без", "под", "над", "между",
            "какой", "какая", "какие", "какое", "сколько", "есть", "быть", "был",
            "была", "были", "будет", "можно", "нужно", "надо"
        )
        return question.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length > 1 && it !in stopWords }
    }

    private fun scoreChunk(
        chunk: String,
        keywords: List<String>,
        index: Int,
        totalChunks: Int
    ): Double {
        val lowerChunk = chunk.lowercase()
        var score = 0.0

        // Keyword match scoring (use indexOf for Unicode compatibility)
        for (keyword in keywords) {
            var startIndex = 0
            var count = 0
            while (true) {
                val pos = lowerChunk.indexOf(keyword, startIndex)
                if (pos < 0) break
                count++
                startIndex = pos + keyword.length
            }
            score += count * 10.0
        }

        // Position bonus: first and last chunks often have important info
        if (index == 0) score += 5.0
        if (index == totalChunks - 1) score += 2.0

        return score
    }

    fun estimateTokens(text: String): Int {
        return (text.length / charsPerToken(text)).toInt()
    }

    internal fun charsPerToken(text: String): Double {
        if (text.isEmpty()) return CHARS_PER_TOKEN_ASCII
        val nonAsciiCount = text.count { it.code > 127 }
        val ratio = nonAsciiCount.toDouble() / text.length
        // Blend between ASCII and non-ASCII estimates based on content
        return CHARS_PER_TOKEN_ASCII * (1.0 - ratio) + CHARS_PER_TOKEN_NON_ASCII * ratio
    }
}
