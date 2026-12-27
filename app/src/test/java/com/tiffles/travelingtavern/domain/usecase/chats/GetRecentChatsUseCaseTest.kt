package com.tiffles.travelingtavern.domain.usecase.chats

import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeHiddenChatsRepository
import com.tiffles.travelingtavern.domain.activity
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class GetRecentChatsUseCaseTest {

    private val repository = FakeCharacterRepository()
    private val hidden = FakeHiddenChatsRepository()
    private val useCase = GetRecentChatsUseCase(repository, hidden)

    @Test
    fun `null until both lists have arrived`() = runTest {
        assertNull(useCase().first())

        repository.characters.value = listOf(character("Bob"))
        assertNull(useCase().first())

        repository.chatActivity.value = emptyList()
        assertEquals(emptyList<Any>(), useCase().first()?.visible)
    }

    @Test
    fun `sorted by last message, newest first`() = runTest {
        repository.characters.value = listOf(character("Bob"), character("Oliver"), character("Seraphina"))
        repository.chatActivity.value = listOf(
            activity("Seraphina.png", "Hello", "2026-11-16T14:04:15Z"),
            activity("Oliver.png", "Hi", "2026-11-17T18:39:38Z"),
            activity("Bob.png", "Test?", "2026-11-17T14:19:57Z")
        )

        val chats = useCase().first()!!.visible

        assertEquals(listOf("Oliver", "Bob", "Seraphina"), chats.map { it.character.name })
        assertEquals("Hi", chats[0].lastMessage)
    }

    @Test
    fun `one row per chat, so a character with two chats has two rows`() = runTest {
        repository.characters.value = listOf(character("Bob"))
        repository.chatActivity.value = listOf(
            activity("Bob.png", "old chat", "2026-11-01T10:00:00Z"),
            activity("Bob.png", "new chat", "2026-11-17T10:00:00Z"),
            activity("Bob.png", "undated", null)
        )

        val chats = useCase().first()!!.visible

        assertEquals(listOf("new chat", "old chat", "undated"), chats.map { it.lastMessage })
        assertEquals(Instant.parse("2026-11-17T10:00:00Z"), chats[0].lastMessageAt)
    }

    @Test
    fun `characters without chats and chats of unknown characters are left out`() = runTest {
        repository.characters.value = listOf(character("Bob"), character("NoChats"))
        repository.chatActivity.value = listOf(
            activity("Bob.png", "Hi", "2026-11-17T10:00:00Z"),
            activity("Deleted.png", "Bye", "2026-11-17T11:00:00Z")
        )

        assertEquals(listOf("Bob"), useCase().first()!!.visible.map { it.character.name })
    }

    @Test
    fun `undated chats go last, then by name`() = runTest {
        repository.characters.value = listOf(character("Zed"), character("Amy"), character("Bob"))
        repository.chatActivity.value = listOf(
            activity("Zed.png", null, null),
            activity("Amy.png", null, null),
            activity("Bob.png", "Hi", "2026-11-17T10:00:00Z")
        )

        assertEquals(listOf("Bob", "Amy", "Zed"), useCase().first()!!.visible.map { it.character.name })
    }

    @Test
    fun `hidden chats are left out and counted`() = runTest {
        repository.characters.value = listOf(character("Bob"))
        repository.chatActivity.value = listOf(
            activity("Bob.png", "old chat", "2026-11-01T10:00:00Z", chatFile = "Bob - 1"),
            activity("Bob.png", "new chat", "2026-11-17T10:00:00Z", chatFile = "Bob - 2")
        )
        hidden.hiddenChats.value = setOf(ChatRef("Bob.png", "Bob - 1"))

        val list = useCase().first()!!

        assertEquals(listOf("new chat"), list.visible.map { it.lastMessage })
        assertEquals(1, list.hiddenCount)
    }

    @Test
    fun `hidden entries for chats that no longer exist hide nothing and don't count`() = runTest {
        repository.characters.value = listOf(character("Bob"))
        repository.chatActivity.value = listOf(activity("Bob.png", "Hi", "2026-11-17T10:00:00Z", chatFile = "Bob - 2"))
        hidden.hiddenChats.value = setOf(ChatRef("Bob.png", "Bob - deleted"), ChatRef("Gone.png", "Gone - 1"))

        val list = useCase().first()!!

        assertEquals(1, list.visible.size)
        assertEquals(0, list.hiddenCount)
    }

    @Test
    fun `untouched chats are left out, including the one open in the page`() = runTest {
        repository.characters.value = listOf(character("Bob", hasGreeting = true), character("Amy", hasGreeting = true))
        repository.chatActivity.value = listOf(
            // Amy was just opened and left without writing: still only her greeting.
            activity("Amy.png", "Hello, traveler", "2026-11-18T10:00:00Z", chatFile = "Amy - 1", messageCount = 1),
            activity("Bob.png", null, "2026-11-17T12:00:00Z", chatFile = "Bob - empty", messageCount = 0),
            activity("Bob.png", "See you", "2026-11-17T10:00:00Z", chatFile = "Bob - 1", messageCount = 2)
        )

        assertEquals(listOf("Bob - 1"), useCase().first()!!.visible.map { it.chatFile })
    }

    @Test
    fun `a one-message chat is kept when the character has no greeting or it's unknown`() = runTest {
        repository.characters.value = listOf(character("Bob", hasGreeting = false), character("Amy", hasGreeting = null))
        repository.chatActivity.value = listOf(
            activity("Bob.png", "My first line", "2026-11-17T10:00:00Z", chatFile = "Bob - 1", messageCount = 1),
            activity("Amy.png", "Hi", "2026-11-17T09:00:00Z", chatFile = "Amy - 1", messageCount = 1)
        )

        assertEquals(listOf("Bob - 1", "Amy - 1"), useCase().first()!!.visible.map { it.chatFile })
    }

    @Test
    fun `a one-message chat the user began is kept, an untouched greeting isn't`() = runTest {
        repository.characters.value = listOf(character("Bob", hasGreeting = true))
        val chat = activity("Bob.png", "Three weeks later.", "2026-11-17T10:00:00Z", chatFile = "Bob - 2", messageCount = 1)
        repository.chatActivity.value = listOf(chat.copy(isTouched = true), chat.copy(chatFile = "Bob - 1"))

        assertEquals(listOf("Bob - 2"), useCase().first()!!.visible.map { it.chatFile })
    }

    @Test
    fun `chats without a message count are kept`() = runTest {
        repository.characters.value = listOf(character("Bob", hasGreeting = true))
        repository.chatActivity.value = listOf(activity("Bob.png", "Hi", "2026-11-17T10:00:00Z", chatFile = "Bob - 1"))

        assertEquals(1, useCase().first()!!.visible.size)
    }

    @Test
    fun `untouched chats don't count as hidden`() = runTest {
        repository.characters.value = listOf(character("Bob", hasGreeting = true))
        repository.chatActivity.value = listOf(
            activity("Bob.png", "Hello", "2026-11-17T12:00:00Z", chatFile = "Bob - greeting", messageCount = 1),
            activity("Bob.png", "Bye", "2026-11-17T10:00:00Z", chatFile = "Bob - 1", messageCount = 4)
        )
        hidden.hiddenChats.value = setOf(ChatRef("Bob.png", "Bob - greeting"))

        val list = useCase().first()!!

        assertEquals(listOf("Bob - 1"), list.visible.map { it.chatFile })
        assertEquals(0, list.hiddenCount)
    }

    @Test
    fun `untouched chats among the newest files don't push real chats out of the limit`() = runTest {
        val characters = (1..30).map { character("C$it", hasGreeting = true) }
        repository.characters.value = characters
        // Server order (newest file first): 30 greeting-only chats mixed into 110 real ones.
        val real = (1..110).map { n ->
            activity("C${n % 30 + 1}.png", "real $n", "2026-11-17T10:00:00Z", chatFile = "real $n", messageCount = 5)
        }
        val untouched = characters.map { activity(it.id, "Hello", "2026-11-18T10:00:00Z", chatFile = "${it.name} - greeting", messageCount = 1) }
        repository.chatActivity.value = untouched.take(15) + real.take(50) + untouched.drop(15) + real.drop(50)

        val shown = useCase().first()!!.visible.map { it.chatFile }.toSet()

        assertEquals(RECENT_CHATS_LIMIT, shown.size)
        assertEquals((1..RECENT_CHATS_LIMIT).map { "real $it" }.toSet(), shown)
    }
}
