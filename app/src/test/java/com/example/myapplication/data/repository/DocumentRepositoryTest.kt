package com.example.myapplication.data.repository

import com.example.myapplication.analyst.ContextBuilder
import com.example.myapplication.analyst.DocumentParser
import com.example.myapplication.analyst.FileMetadata
import com.example.myapplication.analyst.FileType
import com.example.myapplication.analyst.ParsedDocument
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class DocumentRepositoryTest {

    private lateinit var documentParser: DocumentParser
    private lateinit var contextBuilder: ContextBuilder
    private lateinit var llmRepository: LlmInferenceRepository
    private lateinit var repository: DocumentRepositoryImpl

    @Before
    fun setup() {
        documentParser = mockk()
        contextBuilder = mockk()
        llmRepository = mockk(relaxed = true)
        repository = DocumentRepositoryImpl(documentParser, contextBuilder, llmRepository)
    }

    @Test
    fun `queryDocument builds prompt and streams response`() = runTest {
        val document = ParsedDocument(
            metadata = FileMetadata(
                fileName = "test.txt",
                fileSize = 100,
                fileType = FileType.TXT,
                rowCount = 5,
                preview = "Hello world"
            ),
            content = "Alice is 30 years old.",
            chunks = listOf("Alice is 30 years old.")
        )

        every { contextBuilder.getSystemPrompt() } returns "You are a data analyst."

        every {
            contextBuilder.buildUserPrompt(
                documentContent = "Alice is 30 years old.",
                question = "How old is Alice?",
                maxContextTokens = 2048,
                chunks = listOf("Alice is 30 years old.")
            )
        } returns "DOCUMENT:\nAlice is 30 years old.\n\nQUESTION:\nHow old is Alice?"

        every {
            llmRepository.streamChat(any(), any())
        } returns flowOf("Alice", " is", " 30", " years", " old.")

        val result = repository.queryDocument(
            document = document,
            question = "How old is Alice?",
            maxContextTokens = 2048,
            temperature = 0.7f
        ).toList()

        assertEquals(5, result.size)
        assertEquals("Alice", result[0])
        assertEquals(" old.", result[4])

        verify {
            llmRepository.streamChat(
                messages = match {
                    it.size == 2 && it[0].role == "system" && it[1].role == "user"
                },
                temperature = 0.7f
            )
        }
    }

    @Test
    fun `stopGeneration delegates to llm repository`() {
        repository.stopGeneration()
        verify { llmRepository.stopGeneration() }
    }
}
