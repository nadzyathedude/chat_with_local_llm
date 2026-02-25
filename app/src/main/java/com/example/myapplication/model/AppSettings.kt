package com.example.myapplication.model

data class AppSettings(
    val modelFilePath: String = "",
    val modelFileName: String = "",
    val temperature: Float = 0.7f,
    val maxTokens: Int = 2048,
    val systemPrompt: String = "You are a helpful assistant.",
    val contextSize: Int = 2048,
    val threadCount: Int = 4
)
