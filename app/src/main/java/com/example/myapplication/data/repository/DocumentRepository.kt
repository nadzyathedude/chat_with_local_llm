package com.example.myapplication.data.repository

import android.net.Uri
import com.example.myapplication.analyst.ContextBuilder
import com.example.myapplication.analyst.DocumentParser
import com.example.myapplication.analyst.ParsedDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject

interface DocumentRepository {
    suspend fun loadDocument(uri: Uri, fileName: String): ParsedDocument
    fun queryDocument(
        document: ParsedDocument,
        question: String,
        maxContextTokens: Int,
        temperature: Float
    ): Flow<String>
    fun stopGeneration()
}

class DocumentRepositoryImpl @Inject constructor(
    private val documentParser: DocumentParser,
    private val contextBuilder: ContextBuilder,
    private val llmRepository: LlmInferenceRepository
) : DocumentRepository {

    override suspend fun loadDocument(uri: Uri, fileName: String): ParsedDocument {
        return documentParser.parse(uri, fileName)
    }

    override fun queryDocument(
        document: ParsedDocument,
        question: String,
        maxContextTokens: Int,
        temperature: Float
    ): Flow<String> {
        val systemPrompt = contextBuilder.getSystemPrompt()
        val userPrompt = contextBuilder.buildUserPrompt(
            documentContent = document.content,
            question = question,
            maxContextTokens = maxContextTokens,
            chunks = document.chunks
        )

        val messages = listOf(
            ChatMessage(role = "system", content = systemPrompt),
            ChatMessage(role = "user", content = userPrompt)
        )

        return llmRepository.streamChat(messages, temperature)
    }

    override fun stopGeneration() {
        llmRepository.stopGeneration()
    }
}
