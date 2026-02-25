package com.example.myapplication.data.repository

import com.example.myapplication.database.dao.ChatDao
import com.example.myapplication.database.dao.MessageDao
import com.example.myapplication.database.entity.ChatEntity
import com.example.myapplication.database.entity.MessageEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

interface ChatRepository {
    fun getAllChats(): Flow<List<ChatEntity>>
    suspend fun getChatById(chatId: Long): ChatEntity?
    suspend fun createChat(title: String, modelName: String): Long
    suspend fun updateChatTitle(chatId: Long, title: String)
    suspend fun deleteChat(chatId: Long)
    fun getMessagesForChat(chatId: Long): Flow<List<MessageEntity>>
    suspend fun getMessagesForChatSync(chatId: Long): List<MessageEntity>
    suspend fun insertMessage(chatId: Long, role: String, content: String, isComplete: Boolean = true): Long
    suspend fun updateMessageContent(messageId: Long, content: String, isComplete: Boolean)
    suspend fun touchChat(chatId: Long)
}

class ChatRepositoryImpl @Inject constructor(
    private val chatDao: ChatDao,
    private val messageDao: MessageDao
) : ChatRepository {

    override fun getAllChats(): Flow<List<ChatEntity>> {
        return chatDao.getAllChats()
    }

    override suspend fun getChatById(chatId: Long): ChatEntity? {
        return chatDao.getChatById(chatId)
    }

    override suspend fun createChat(title: String, modelName: String): Long {
        val chat = ChatEntity(title = title, modelName = modelName)
        return chatDao.insertChat(chat)
    }

    override suspend fun updateChatTitle(chatId: Long, title: String) {
        chatDao.updateChatTitle(chatId, title)
    }

    override suspend fun deleteChat(chatId: Long) {
        chatDao.deleteChatById(chatId)
    }

    override fun getMessagesForChat(chatId: Long): Flow<List<MessageEntity>> {
        return messageDao.getMessagesForChat(chatId)
    }

    override suspend fun getMessagesForChatSync(chatId: Long): List<MessageEntity> {
        return messageDao.getMessagesForChatSync(chatId)
    }

    override suspend fun insertMessage(
        chatId: Long,
        role: String,
        content: String,
        isComplete: Boolean
    ): Long {
        val message = MessageEntity(
            chatId = chatId,
            role = role,
            content = content,
            isComplete = isComplete
        )
        return messageDao.insertMessage(message)
    }

    override suspend fun updateMessageContent(messageId: Long, content: String, isComplete: Boolean) {
        messageDao.updateMessageContent(messageId, content, isComplete)
    }

    override suspend fun touchChat(chatId: Long) {
        chatDao.touchChat(chatId)
    }
}
