package com.example.myapplication.ui.screens.chatlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.repository.ChatRepository
import com.example.myapplication.data.repository.SettingsRepository
import com.example.myapplication.database.entity.ChatEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ChatListViewModel @Inject constructor(
    private val chatRepository: ChatRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val chats: StateFlow<List<ChatEntity>> = chatRepository.getAllChats()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _newChatId = MutableStateFlow<Long?>(null)
    val newChatId: StateFlow<Long?> = _newChatId.asStateFlow()

    fun createNewChat() {
        viewModelScope.launch {
            val settings = settingsRepository.getSettings().first()
            val chatId = chatRepository.createChat(
                title = "New Chat",
                modelName = settings.modelFileName.ifEmpty { "No model" }
            )
            _newChatId.value = chatId
        }
    }

    fun onNewChatNavigated() {
        _newChatId.value = null
    }

    fun deleteChat(chatId: Long) {
        viewModelScope.launch {
            chatRepository.deleteChat(chatId)
        }
    }
}
