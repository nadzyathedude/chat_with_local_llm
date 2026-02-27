package com.example.myapplication.ui.screens.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.repository.LlmInferenceRepository
import com.example.myapplication.data.repository.SettingsRepository
import com.example.myapplication.inference.ModelFileManager
import com.example.myapplication.model.AppSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class SettingsUiState(
    val isCopyingModel: Boolean = false,
    val modelTestStatus: ModelTestStatus = ModelTestStatus.Unknown,
    val isSaving: Boolean = false,
    val saveSuccess: Boolean = false,
    val copyError: String? = null
)

enum class ModelTestStatus {
    Unknown, Loading, Success, Failed
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val llmRepository: LlmInferenceRepository,
    private val modelFileManager: ModelFileManager
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.getSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    fun onModelFilePicked(uri: Uri, fileName: String, currentSettings: AppSettings) {
        viewModelScope.launch {
            _uiState.update { it.copy(isCopyingModel = true, copyError = null) }
            try {
                val path = withContext(Dispatchers.IO) {
                    modelFileManager.copyModelFromUri(uri, fileName)
                }
                settingsRepository.updateSettings(
                    currentSettings.copy(
                        modelFilePath = path,
                        modelFileName = fileName
                    )
                )
                // Release old model so it reloads with new file
                withContext(Dispatchers.IO) { llmRepository.release() }
                _uiState.update { it.copy(isCopyingModel = false) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isCopyingModel = false, copyError = e.message ?: "Failed to copy model")
                }
            }
        }
    }

    fun testModelLoad(settings: AppSettings) {
        viewModelScope.launch {
            _uiState.update { it.copy(modelTestStatus = ModelTestStatus.Loading) }

            val modelPath = modelFileManager.getModelPath(settings.modelFileName)
            if (modelPath == null) {
                _uiState.update { it.copy(modelTestStatus = ModelTestStatus.Failed) }
                return@launch
            }

            val loaded = withContext(Dispatchers.IO) {
                llmRepository.loadModel(
                    modelPath = modelPath,
                    contextSize = settings.contextSize,
                    threadCount = settings.threadCount.coerceAtMost(4)
                )
            }

            _uiState.update {
                it.copy(
                    modelTestStatus = if (loaded) ModelTestStatus.Success else ModelTestStatus.Failed
                )
            }
        }
    }

    fun saveSettings(settings: AppSettings) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            settingsRepository.updateSettings(settings)
            _uiState.update { it.copy(isSaving = false, saveSuccess = true) }
        }
    }

    fun clearSaveSuccess() {
        _uiState.update { it.copy(saveSuccess = false) }
    }
}
