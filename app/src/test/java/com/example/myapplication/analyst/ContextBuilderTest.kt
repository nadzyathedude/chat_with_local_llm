package com.example.myapplication.analyst

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ContextBuilderTest {

    private lateinit var contextBuilder: ContextBuilder

    @Before
    fun setup() {
        contextBuilder = ContextBuilder()
    }

    @Test
    fun `buildPrompt includes document content and question`() {
        val prompt = contextBuilder.buildPrompt(
            documentContent = "Alice is 30 years old.",
            question = "How old is Alice?",
            maxContextTokens = 2048,
            chunks = listOf("Alice is 30 years old.")
        )

        assertTrue(prompt.contains("Alice is 30 years old."))
        assertTrue(prompt.contains("How old is Alice?"))
        assertTrue(prompt.contains("DOCUMENT:"))
        assertTrue(prompt.contains("USER QUESTION:"))
    }

    @Test
    fun `buildPrompt includes system instruction`() {
        val prompt = contextBuilder.buildPrompt(
            documentContent = "test content",
            question = "test question",
            maxContextTokens = 2048,
            chunks = listOf("test content")
        )

        assertTrue(prompt.contains("data analyst"))
        assertTrue(prompt.contains("not present in the document"))
    }

    @Test
    fun `buildPrompt truncates when content exceeds token limit`() {
        val longContent = "x".repeat(50000)
        val chunks = DocumentParser.chunkText(longContent, 3000)
        val prompt = contextBuilder.buildPrompt(
            documentContent = longContent,
            question = "What is this?",
            maxContextTokens = 512, // small limit
            chunks = chunks
        )

        // Prompt should be smaller than the full content
        assertTrue(prompt.length < longContent.length)
    }

    @Test
    fun `selectRelevantChunks returns matching chunks`() {
        val chunks = listOf(
            "Revenue data for Q1 2024: $1.5M",
            "Employee headcount: 50 people in engineering",
            "Revenue data for Q2 2024: $2.1M",
            "Office locations in NYC and SF"
        )

        val result = contextBuilder.selectRelevantChunks(
            chunks = chunks,
            question = "What was the revenue?",
            maxChars = 500
        )

        assertTrue(result.contains("Revenue"))
    }

    @Test
    fun `selectRelevantChunks respects maxChars limit`() {
        val chunks = (1..20).map { "Chunk $it: " + "x".repeat(200) }

        val result = contextBuilder.selectRelevantChunks(
            chunks = chunks,
            question = "test",
            maxChars = 500
        )

        assertTrue(result.length <= 600) // some slack for joining
    }

    @Test
    fun `selectRelevantChunks handles empty chunks`() {
        val result = contextBuilder.selectRelevantChunks(
            chunks = emptyList(),
            question = "test",
            maxChars = 500
        )

        assertTrue(result.isEmpty())
    }

    @Test
    fun `selectRelevantChunks prioritizes first chunk`() {
        val chunks = listOf(
            "HEADER: name, age, city",
            "Unrelated data about weather",
            "Name data: Alice is in the records"
        )

        val result = contextBuilder.selectRelevantChunks(
            chunks = chunks,
            question = "Who is in the list?",
            maxChars = 500
        )

        // First chunk should always be included (structural info)
        assertTrue(result.contains("HEADER"))
    }

    @Test
    fun `estimateTokens gives reasonable estimates for English`() {
        // ~4 chars per token for ASCII
        val tokens = contextBuilder.estimateTokens("Hello world") // 11 chars
        assertTrue(tokens in 1..5) // should be around 2-3

        val longerTokens = contextBuilder.estimateTokens("x".repeat(4000))
        assertTrue(longerTokens in 900..1100) // should be around 1000
    }

    @Test
    fun `estimateTokens gives higher estimates for non-ASCII text`() {
        // Cyrillic text should estimate more tokens per character
        val russianText = "\u041f\u0440\u0438\u0432\u0435\u0442 \u043c\u0438\u0440" // "Привет мир" = 10 chars
        val tokens = contextBuilder.estimateTokens(russianText)
        // ~1.5 chars per token for Cyrillic, so ~6-7 tokens
        assertTrue("Russian text should estimate more tokens, got $tokens", tokens >= 5)

        val englishText = "Hello worl" // 10 chars
        val englishTokens = contextBuilder.estimateTokens(englishText)
        assertTrue(
            "Russian ($tokens) should estimate more tokens than English ($englishTokens)",
            tokens > englishTokens
        )
    }

    @Test
    fun `charsPerToken blends ASCII and non-ASCII`() {
        val pureAscii = contextBuilder.charsPerToken("Hello world")
        assertTrue(pureAscii > 3.5)

        val pureCyrillic = contextBuilder.charsPerToken("\u041f\u0440\u0438\u0432\u0435\u0442")
        assertTrue(pureCyrillic < 2.0)

        val mixed = contextBuilder.charsPerToken("Hello \u041f\u0440\u0438\u0432\u0435\u0442")
        assertTrue(mixed > pureCyrillic && mixed < pureAscii)
    }

    @Test
    fun `buildPrompt works with multiline content`() {
        val content = """
            Name: Alice
            Age: 30
            City: New York
        """.trimIndent()

        val prompt = contextBuilder.buildPrompt(
            documentContent = content,
            question = "Where does Alice live?",
            maxContextTokens = 2048,
            chunks = listOf(content)
        )

        assertTrue(prompt.contains("Alice"))
        assertTrue(prompt.contains("New York"))
        assertFalse(prompt.isEmpty())
    }
}
