package com.example.myapplication.data.repository

import com.example.myapplication.inference.LlamaInference
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

data class ChatMessage(
    val role: String,
    val content: String
)

interface LlmInferenceRepository {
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

    override fun streamChat(
        messages: List<ChatMessage>,
        temperature: Float
    ): Flow<String> {
        llamaInference.updateSamplerParams(temperature)

        val roles = messages.map { it.role }
        val contents = messages.map { it.content }
        val prompt = llamaInference.applyChatTemplate(roles, contents)

        return llamaInference.streamCompletion(prompt)
    }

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
