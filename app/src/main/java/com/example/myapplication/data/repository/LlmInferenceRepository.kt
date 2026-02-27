package com.example.myapplication.data.repository

import com.example.myapplication.inference.DecodeProgress
import com.example.myapplication.inference.LlamaInference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject

data class ChatMessage(
    val role: String,
    val content: String
)

interface LlmInferenceRepository {
    val decodeProgress: StateFlow<DecodeProgress?>

    fun streamChat(
        messages: List<ChatMessage>,
        temperature: Float
    ): Flow<String>

    fun loadModel(modelPath: String, contextSize: Int, threadCount: Int): Boolean
    fun isModelLoaded(): Boolean
    fun stopGeneration()
    fun release()
}

class LlmInferenceRepositoryImpl @Inject constructor(
    private val llamaInference: LlamaInference
) : LlmInferenceRepository {

    override val decodeProgress: StateFlow<DecodeProgress?> = llamaInference.decodeProgress

    override fun streamChat(
        messages: List<ChatMessage>,
        temperature: Float
    ): Flow<String> = flow {
        llamaInference.updateSamplerParams(temperature)

        val roles = messages.map { it.role }
        val contents = messages.map { it.content }
        val prompt = llamaInference.applyChatTemplate(roles, contents)

        if (prompt.isEmpty()) {
            throw RuntimeException("Failed to build prompt: chat template returned empty result")
        }

        emitAll(llamaInference.streamCompletion(prompt))
    }.flowOn(Dispatchers.IO)

    override fun loadModel(modelPath: String, contextSize: Int, threadCount: Int): Boolean {
        return llamaInference.loadModel(modelPath, contextSize, threadCount)
    }

    override fun isModelLoaded(): Boolean = llamaInference.isModelLoaded()

    override fun stopGeneration() {
        llamaInference.stopGeneration()
    }

    override fun release() {
        llamaInference.release()
    }
}
