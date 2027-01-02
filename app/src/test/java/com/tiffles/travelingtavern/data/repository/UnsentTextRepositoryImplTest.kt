package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Test

class UnsentTextRepositoryImplTest {

    private val home: ServerConfig = mockk { every { baseUrl } returns "http://192.0.2.1:8000" }
    private val other: ServerConfig = mockk { every { baseUrl } returns "http://192.0.2.2:8000" }
    private val server = MutableStateFlow<ServerConfig?>(home)
    private val servers: ServerConfigRepository = mockk { every { observe() } returns server }
    private val repository = UnsentTextRepositoryImpl(servers, CoroutineScope(Dispatchers.Unconfined))
    private val first = ChatRef("Bob.png", "Bob - 1")
    private val second = ChatRef("Bob.png", "Bob - 2")

    @Test
    fun `each chat has its own text until it is cleared`() {
        repository.keep(first, "Hey")
        assertEquals("Hey", repository.textOf(first))
        assertEquals("", repository.textOf(second))
        assertEquals("", repository.textOf(ChatRef("Ash.png", "Bob - 1")))
        repository.keep(first, "")
        assertEquals("", repository.textOf(first))
    }

    @Test
    fun `unsent text isn't shown in the same chat on another server`() {
        repository.keep(first, "Hey")
        server.value = other
        assertEquals("", repository.textOf(first))
        repository.forgetCharacter("Bob.png")
        server.value = home
        assertEquals("Hey", repository.textOf(first))
    }

    @Test
    fun `a deleted character's texts are gone, others' stay`() {
        val ash = ChatRef("Ash.png", "Ash - 1")
        listOf(first, second, ash).forEach { repository.keep(it, "Hey") }
        repository.forgetCharacter("Bob.png")
        assertEquals(listOf("", "", "Hey"), listOf(first, second, ash).map(repository::textOf))
    }
}
