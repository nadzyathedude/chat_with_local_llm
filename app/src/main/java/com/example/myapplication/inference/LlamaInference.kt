package com.example.myapplication.inference

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

@Singleton
class LlamaInference @Inject constructor() {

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

    fun streamCompletion(prompt: String): Flow<String> = flow {
        val nTokens = LlamaBridge.startCompletion(prompt)
        if (nTokens < 0) {
            throw RuntimeException("Failed to start completion")
        }

        while (coroutineContext.isActive) {
            val token = LlamaBridge.completionLoop() ?: break
            emit(token)
        }
    }.flowOn(Dispatchers.IO)

    fun stopGeneration() {
        LlamaBridge.stopGeneration()
    }

    fun release() {
        LlamaBridge.release()
    }
}
