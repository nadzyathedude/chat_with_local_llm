package com.example.myapplication.ui.screens.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.repository.ChatMessage
import com.example.myapplication.data.repository.ChatRepository
import com.example.myapplication.data.repository.LlmInferenceRepository
import com.example.myapplication.data.repository.SettingsRepository
import com.example.myapplication.database.entity.MessageEntity
import com.example.myapplication.inference.ModelFileManager
import com.example.myapplication.model.AppSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class ChatUiState(
    val chatTitle: String = "New Chat",
    val isGenerating: Boolean = false,
    val isLoadingModel: Boolean = false,
    val error: String? = null,
    val streamingContent: String = ""
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val chatRepository: ChatRepository,
    private val llmRepository: LlmInferenceRepository,
    private val settingsRepository: SettingsRepository,
    private val modelFileManager: ModelFileManager
) : ViewModel() {

    val chatId: Long = savedStateHandle.get<Long>("chatId") ?: -1L

    val messages: StateFlow<List<MessageEntity>> = chatRepository.getMessagesForChat(chatId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var generationJob: Job? = null
    private var currentAssistantMessageId: Long? = null

    init {
        viewModelScope.launch {
            val chat = chatRepository.getChatById(chatId)
            chat?.let {
                _uiState.update { state -> state.copy(chatTitle = it.title) }
            }
        }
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
            _uiState.update { it.copy(error = "Failed to load model. The file may be corrupted.") }
        }
        return loaded
    }

    fun sendMessage(userInput: String) {
        if (userInput.isBlank() || _uiState.value.isGenerating) return

        generationJob = viewModelScope.launch {
            try {
                if (!ensureModelLoaded()) return@launch

                // Save user message
                chatRepository.insertMessage(chatId, "user", userInput.trim())

                // Update chat title from first message
                val messageCount = messages.value.size
                if (messageCount == 0) {
                    val title = userInput.trim().take(40).let {
                        if (userInput.trim().length > 40) "$it..." else it
                    }
                    chatRepository.updateChatTitle(chatId, title)
                    _uiState.update { it.copy(chatTitle = title) }
                }

                chatRepository.touchChat(chatId)

                // Create placeholder assistant message
                val assistantMsgId = chatRepository.insertMessage(
                    chatId = chatId,
                    role = "assistant",
                    content = "",
                    isComplete = false
                )
                currentAssistantMessageId = assistantMsgId

                _uiState.update { it.copy(isGenerating = true, error = null, streamingContent = "") }

                // Build message history for context
                val settings = settingsRepository.getSettings().first()
                val historyMessages = buildMessageHistory(settings)

                val contentBuilder = StringBuilder()
                var tokenCount = 0

                llmRepository.streamChat(
                    messages = historyMessages,
                    temperature = settings.temperature
                ).collect { token ->
                    contentBuilder.append(token)
                    tokenCount++
                    val currentContent = contentBuilder.toString()

                    _uiState.update { it.copy(streamingContent = currentContent) }

                    // Periodically save to DB
                    if (tokenCount % 20 == 0) {
                        chatRepository.updateMessageContent(
                            messageId = assistantMsgId,
                            content = currentContent,
                            isComplete = false
                        )
                    }
                }

                // Final save
                val finalContent = contentBuilder.toString()
                chatRepository.updateMessageContent(
                    messageId = assistantMsgId,
                    content = finalContent,
                    isComplete = true
                )

                _uiState.update { it.copy(isGenerating = false, streamingContent = "") }

            } catch (e: Exception) {
                val errorMsg = when {
                    e.message?.contains("canceled", ignoreCase = true) == true -> null
                    else -> e.message ?: "Unknown error occurred"
                }

                // If we had a partial response, mark it complete
                currentAssistantMessageId?.let { msgId ->
                    val content = _uiState.value.streamingContent
                    if (content.isNotEmpty()) {
                        chatRepository.updateMessageContent(msgId, content, true)
                    } else {
                        chatRepository.updateMessageContent(
                            msgId,
                            "[Error: ${errorMsg ?: "Generation cancelled"}]",
                            true
                        )
                    }
                }

                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        error = errorMsg,
                        streamingContent = ""
                    )
                }
            } finally {
                currentAssistantMessageId = null
            }
        }
    }

    fun stopGeneration() {
        llmRepository.stopGeneration()
        generationJob?.cancel()
        generationJob = null
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    fun retryLastMessage() {
        viewModelScope.launch {
            val allMessages = chatRepository.getMessagesForChatSync(chatId)
            val lastAssistant = allMessages.lastOrNull { it.role == "assistant" }
            val lastUser = allMessages.lastOrNull { it.role == "user" }
            if (lastAssistant != null && lastUser != null) {
                chatRepository.updateMessageContent(lastAssistant.id, "", true)
                sendMessage(lastUser.content)
            }
        }
    }

    private suspend fun buildMessageHistory(settings: AppSettings): List<ChatMessage> {
        val messages = mutableListOf<ChatMessage>()

        // Add system prompt
        if (settings.systemPrompt.isNotBlank()) {
            messages.add(ChatMessage(role = "system", content = settings.systemPrompt))
        }

        // Get stored messages and build context (limit to last 20 messages)
        val storedMessages = chatRepository.getMessagesForChatSync(chatId)
        val recentMessages = storedMessages.takeLast(20)

        for (msg in recentMessages) {
            if (msg.content.isNotBlank() && !msg.content.startsWith("[Error:")) {
                messages.add(ChatMessage(role = msg.role, content = msg.content))
            }
        }

        return messages
    }

    override fun onCleared() {
        super.onCleared()
        llmRepository.stopGeneration()
        generationJob?.cancel()
    }
}
