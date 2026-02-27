package com.example.myapplication.inference

object LlamaBridge {

    init {
        System.loadLibrary("llama-android")
    }

    external fun loadModel(modelPath: String, nCtx: Int, nThreads: Int): Boolean
    external fun prepareCompletion(prompt: String): Int
    external fun decodeBatch(): Int
    external fun completionLoop(): String?
    external fun stopGeneration()
    external fun release()
    external fun isModelLoaded(): Boolean
    external fun applyChatTemplate(roles: Array<String>, contents: Array<String>): String
    external fun updateSamplerParams(temperature: Float, topK: Int, topP: Float, minP: Float)
}
