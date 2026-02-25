package com.example.myapplication.data.repository

import com.example.myapplication.database.dao.ChatDao
import com.example.myapplication.database.dao.MessageDao
import com.example.myapplication.database.entity.ChatEntity
import com.example.myapplication.database.entity.MessageEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test

class ChatRepositoryTest {

    private lateinit var chatDao: ChatDao
    private lateinit var messageDao: MessageDao
    private lateinit var repository: ChatRepositoryImpl

    @Before
    fun setup() {
        chatDao = mockk(relaxed = true)
        messageDao = mockk(relaxed = true)
        repository = ChatRepositoryImpl(chatDao, messageDao)
    }

    @Test
    fun `getAllChats returns flow of chats`() = runTest {
        val chats = listOf(
            ChatEntity(id = 1, title = "Chat 1", modelName = "mistral"),
            ChatEntity(id = 2, title = "Chat 2", modelName = "llama2")
        )
        coEvery { chatDao.getAllChats() } returns flowOf(chats)

        val result = repository.getAllChats().first()

        assertEquals(2, result.size)
        assertEquals("Chat 1", result[0].title)
        assertEquals("Chat 2", result[1].title)
    }

    @Test
    fun `createChat inserts and returns id`() = runTest {
        coEvery { chatDao.insertChat(any()) } returns 42L

        val id = repository.createChat("Test Chat", "mistral")

        assertEquals(42L, id)
        coVerify { chatDao.insertChat(match { it.title == "Test Chat" && it.modelName == "mistral" }) }
    }

    @Test
    fun `getMessagesForChat returns flow of messages`() = runTest {
        val messages = listOf(
            MessageEntity(id = 1, chatId = 1, role = "user", content = "Hello"),
            MessageEntity(id = 2, chatId = 1, role = "assistant", content = "Hi there!")
        )
        coEvery { messageDao.getMessagesForChat(1) } returns flowOf(messages)

        val result = repository.getMessagesForChat(1).first()

        assertEquals(2, result.size)
        assertEquals("user", result[0].role)
        assertEquals("assistant", result[1].role)
    }

    @Test
    fun `insertMessage creates message entity`() = runTest {
        coEvery { messageDao.insertMessage(any()) } returns 10L

        val id = repository.insertMessage(1, "user", "Hello", true)

        assertEquals(10L, id)
        coVerify {
            messageDao.insertMessage(match {
                it.chatId == 1L && it.role == "user" && it.content == "Hello" && it.isComplete
            })
        }
    }

    @Test
    fun `updateMessageContent delegates to dao`() = runTest {
        repository.updateMessageContent(5, "Updated content", true)

        coVerify { messageDao.updateMessageContent(5, "Updated content", true) }
    }

    @Test
    fun `deleteChat delegates to dao`() = runTest {
        repository.deleteChat(1)

        coVerify { chatDao.deleteChatById(1) }
    }

    @Test
    fun `getChatById returns chat`() = runTest {
        val chat = ChatEntity(id = 1, title = "Test", modelName = "mistral")
        coEvery { chatDao.getChatById(1) } returns chat

        val result = repository.getChatById(1)

        assertNotNull(result)
        assertEquals("Test", result?.title)
    }
}
