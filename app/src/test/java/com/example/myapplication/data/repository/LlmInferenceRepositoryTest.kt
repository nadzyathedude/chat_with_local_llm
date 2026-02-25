package com.example.myapplication.data.repository

import com.example.myapplication.inference.LlamaInference
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LlmInferenceRepositoryTest {

    private lateinit var llamaInference: LlamaInference
    private lateinit var repository: LlmInferenceRepositoryImpl

    @Before
    fun setup() {
        llamaInference = mockk(relaxed = true)
        repository = LlmInferenceRepositoryImpl(llamaInference)
    }

    @Test
    fun `streamChat applies template and streams tokens`() = runTest {
        val messages = listOf(
            ChatMessage("system", "You are helpful."),
            ChatMessage("user", "Hello")
        )

        every {
            llamaInference.applyChatTemplate(
                listOf("system", "user"),
                listOf("You are helpful.", "Hello")
            )
        } returns "<|im_start|>system\nYou are helpful.<|im_end|>\n<|im_start|>user\nHello<|im_end|>\n<|im_start|>assistant\n"

        every {
            llamaInference.streamCompletion(any())
        } returns flowOf("Hi", " there", "!")

        val result = repository.streamChat(
            messages = messages,
            temperature = 0.7f
        ).toList()

        assertEquals(3, result.size)
        assertEquals("Hi", result[0])
        assertEquals(" there", result[1])
        assertEquals("!", result[2])

        verify { llamaInference.updateSamplerParams(0.7f) }
    }

    @Test
    fun `loadModel delegates to inference`() {
        every { llamaInference.loadModel("/path/model.gguf", 2048, 4) } returns true

        val result = repository.loadModel("/path/model.gguf", 2048, 4)

        assertTrue(result)
    }

    @Test
    fun `isModelLoaded returns false when no model`() {
        every { llamaInference.isModelLoaded() } returns false

        assertFalse(repository.isModelLoaded())
    }

    @Test
    fun `stopGeneration delegates to inference`() {
        repository.stopGeneration()

        verify { llamaInference.stopGeneration() }
    }
}
