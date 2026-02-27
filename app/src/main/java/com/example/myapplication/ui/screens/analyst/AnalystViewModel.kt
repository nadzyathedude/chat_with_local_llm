package com.example.myapplication.ui.screens.analyst

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.analyst.ContextBuilder
import com.example.myapplication.analyst.FileMetadata
import com.example.myapplication.analyst.ParsedDocument
import com.example.myapplication.data.repository.DocumentRepository
import com.example.myapplication.data.repository.LlmInferenceRepository
import com.example.myapplication.data.repository.SettingsRepository
import com.example.myapplication.inference.ModelFileManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class AnalystUiState(
    val isLoadingFile: Boolean = false,
    val isLoadingModel: Boolean = false,
    val isGenerating: Boolean = false,
    val fileMetadata: FileMetadata? = null,
    val response: String = "",
    val error: String? = null,
    val estimatedTokens: Int = 0,
    val decodeProgress: String? = null
)

@HiltViewModel
class AnalystViewModel @Inject constructor(
    private val documentRepository: DocumentRepository,
    private val llmRepository: LlmInferenceRepository,
    private val settingsRepository: SettingsRepository,
    private val modelFileManager: ModelFileManager,
    private val contextBuilder: ContextBuilder
) : ViewModel() {

    private val _uiState = MutableStateFlow(AnalystUiState())
    val uiState: StateFlow<AnalystUiState> = _uiState.asStateFlow()

    private var currentDocument: ParsedDocument? = null
    private var generationJob: Job? = null

    init {
        // Observe decode progress from the inference layer
        viewModelScope.launch {
            llmRepository.decodeProgress.collect { progress ->
                if (_uiState.value.isGenerating) {
                    _uiState.update {
                        it.copy(
                            decodeProgress = if (progress != null) {
                                "Processing prompt: ${progress.decoded}/${progress.total} tokens..."
                            } else {
                                null
                            }
                        )
                    }
                }
            }
        }
    }

    fun onFilePicked(uri: Uri, fileName: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingFile = true,
                    error = null,
                    response = "",
                    fileMetadata = null
                )
            }

            try {
                val doc = documentRepository.loadDocument(uri, fileName)
                currentDocument = doc
                _uiState.update {
                    it.copy(
                        isLoadingFile = false,
                        fileMetadata = doc.metadata,
                        estimatedTokens = contextBuilder.estimateTokens(doc.content)
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingFile = false,
                        error = e.message ?: "Failed to load file"
                    )
                }
            }
        }
    }

    fun askQuestion(question: String) {
        val doc = currentDocument
        if (doc == null || question.isBlank() || _uiState.value.isGenerating) return

        generationJob = viewModelScope.launch {
            try {
                if (!ensureModelLoaded()) return@launch

                _uiState.update {
                    it.copy(isGenerating = true, error = null, response = "", decodeProgress = null)
                }

                val settings = settingsRepository.getSettings().first()
                val contentBuilder = StringBuilder()
                var hasTokens = false

                documentRepository.queryDocument(
                    document = doc,
                    question = question.trim(),
                    maxContextTokens = settings.contextSize,
                    temperature = settings.temperature
                ).collect { token ->
                    if (token.isNotEmpty()) {
                        hasTokens = true
                        contentBuilder.append(token)
                        _uiState.update { it.copy(response = contentBuilder.toString()) }
                    }
                }

                if (!hasTokens) {
                    _uiState.update {
                        it.copy(error = "Model did not generate a response. Try a shorter document or a simpler question.")
                    }
                }

            } catch (e: Exception) {
                val errorMsg = when {
                    e.message?.contains("canceled", ignoreCase = true) == true -> null
                    else -> e.message ?: "Unknown error occurred"
                }
                _uiState.update { it.copy(error = errorMsg) }
            } finally {
                _uiState.update { it.copy(isGenerating = false, decodeProgress = null) }
            }
        }
    }

    fun stopGeneration() {
        llmRepository.stopGeneration()
        generationJob?.cancel()
        generationJob = null
    }

    fun clearSession() {
        generationJob?.cancel()
        currentDocument = null
        _uiState.value = AnalystUiState()
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    private suspend fun ensureModelLoaded(): Boolean {
        if (llmRepository.isModelLoaded()) return true

        val settings = settingsRepository.getSettings().first()
        val modelPath = modelFileManager.getModelPath(settings.modelFileName)
        if (modelPath == null) {
            _uiState.update { it.copy(error = "No model file found. Please select a model in Settings.") }
            return false
        }

        _uiState.update { it.copy(isLoadingModel = true) }
        val loaded = withContext(Dispatchers.IO) {
            llmRepository.loadModel(
                modelPath = modelPath,
                contextSize = settings.contextSize,
                threadCount = settings.threadCount.coerceAtMost(4)
            )
        }
        _uiState.update { it.copy(isLoadingModel = false) }

        if (!loaded) {
            _uiState.update { it.copy(error = "Failed to load model. Check Settings.") }
        }
        return loaded
    }

    override fun onCleared() {
        super.onCleared()
        llmRepository.stopGeneration()
        generationJob?.cancel()
    }
}
