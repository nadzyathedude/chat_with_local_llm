package com.example.myapplication.inference

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

data class DecodeProgress(val decoded: Int, val total: Int)

@Singleton
class LlamaInference @Inject constructor() {

    private val _decodeProgress = MutableStateFlow<DecodeProgress?>(null)
    val decodeProgress: StateFlow<DecodeProgress?> = _decodeProgress.asStateFlow()

    fun loadModel(modelPath: String, contextSize: Int, threadCount: Int): Boolean {
        return LlamaBridge.loadModel(modelPath, contextSize, threadCount)
    }

    fun isModelLoaded(): Boolean = LlamaBridge.isModelLoaded()

    fun applyChatTemplate(roles: List<String>, contents: List<String>): String {
        return LlamaBridge.applyChatTemplate(roles.toTypedArray(), contents.toTypedArray())
    }

    fun updateSamplerParams(temperature: Float) {
        LlamaBridge.updateSamplerParams(temperature, 40, 0.95f, 0.05f)
    }

    /**
     * Stream tokens from the model. Runs entirely on the caller's dispatcher.
     * Caller should use flowOn(Dispatchers.IO).
     *
     * Updates [decodeProgress] during prompt decoding so observers can show progress.
     */
    fun streamCompletion(prompt: String): Flow<String> = flow {
        // Phase 1: tokenize prompt (fast)
        val nTokens = LlamaBridge.prepareCompletion(prompt)
        if (nTokens < 0) {
            _decodeProgress.value = null
            throw RuntimeException(
                "Failed to start completion. The prompt (${prompt.length} chars) may exceed the model's context window."
            )
        }

        // Phase 2: decode prompt batch by batch with progress
        _decodeProgress.value = DecodeProgress(0, nTokens)
        var batchesDone = 0

        while (coroutineContext.isActive) {
            val remaining = LlamaBridge.decodeBatch()
            if (remaining < 0) {
                _decodeProgress.value = null
                throw RuntimeException("Prompt decoding failed or was cancelled.")
            }
            batchesDone++
            if (remaining == 0) {
                _decodeProgress.value = DecodeProgress(nTokens, nTokens)
                break
            }
            val totalBatches = batchesDone + remaining
            val decoded = (batchesDone.toFloat() / totalBatches * nTokens).toInt()
            _decodeProgress.value = DecodeProgress(decoded, nTokens)
        }

        // Phase 3: generate tokens (keep progress visible until first token arrives)
        while (coroutineContext.isActive) {
            val token = LlamaBridge.completionLoop() ?: break
            if (token.isNotEmpty()) {
                _decodeProgress.value = null
                emit(token)
            }
        }
    }

    fun stopGeneration() {
        LlamaBridge.stopGeneration()
    }

    fun release() {
        LlamaBridge.release()
    }
}
