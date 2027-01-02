package com.tiffles.travelingtavern.ui.chat

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.memoryPreview
import com.tiffles.travelingtavern.domain.summaryPreview
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatMemoryReviewViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = FakeMemoryBooksRepository()
    private val pageChat = MutableStateFlow<OpenChat?>(OpenChat("Mara.png", "Mara - 1"))
    private val chat: ChatSessionRepository = mockk { every { pageChat } returns this@ChatMemoryReviewViewModelTest.pageChat }

    private val pip = MemoryChat(characterId = "Pip.png", chatFile = "Pip - 1", characterName = "Pip")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** Chat for Mara, showing its chat; collects what it would open and the banner's chat. */
    private fun TestScope.chatFor(characterId: String = "Mara.png"): Triple<ChatMemoryReviewViewModel, List<Long>, () -> WaitingReview?> {
        val vm = ChatMemoryReviewViewModel(SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to characterId)), repository, chat)
        val opened = mutableListOf<Long>()
        backgroundScope.launch(dispatcher) { vm.previews.collect { opened += it.id } }
        backgroundScope.launch(dispatcher) { vm.waiting.collect {} }
        vm.onChatShown(true)
        return Triple(vm, opened, { vm.waiting.value })
    }

    @Test
    fun `a preview can be opened only once`() = runTest(dispatcher) {
        val (vm, _, _) = chatFor()
        repository.preview.value = memoryPreview(id = 7)

        assertTrue(vm.claim(7))
        assertFalse(vm.claim(7))
    }

    @Test
    fun `a preview for the open chat opens without a banner`() = runTest(dispatcher) {
        val (_, opened, waiting) = chatFor()

        repository.preview.value = memoryPreview(id = 1)

        assertEquals(listOf(1L), opened)
        assertNull(waiting())
    }

    @Test
    fun `a preview for another character's chat shows a banner and doesn't open`() = runTest(dispatcher) {
        val (_, opened, waiting) = chatFor(characterId = "Pip.png")
        pageChat.value = OpenChat("Pip.png", "Pip - 1")

        repository.preview.value = memoryPreview(id = 1)

        assertEquals(emptyList<Long>(), opened)
        assertEquals("Mara", waiting()?.chat?.characterName)
        assertEquals(false, waiting()?.summaries)
    }

    @Test
    fun `a preview for another chat of the same character shows the banner without the name`() = runTest(dispatcher) {
        val (_, opened, waiting) = chatFor()
        pageChat.value = OpenChat("Mara.png", "Mara - 2")

        repository.preview.value = memoryPreview(id = 1)

        assertEquals(emptyList<Long>(), opened)
        assertEquals("Mara - 1", waiting()?.chat?.chatFile)
        assertEquals("", waiting()?.chat?.characterName)
    }

    @Test
    fun `a summary review opens in its own chat, and shows a banner in another`() = runTest(dispatcher) {
        val (_, opened, waiting) = chatFor()
        repository.preview.value = summaryPreview(id = 1)
        assertEquals(listOf(1L), opened)
        assertNull(waiting())

        repository.preview.value = summaryPreview(id = 2, chat = pip)

        assertEquals(listOf(1L), opened)
        assertEquals(WaitingReview(pip, summaries = true), waiting())
    }

    @Test
    fun `a preview waits until the chat is on screen, then opens`() = runTest(dispatcher) {
        val (vm, opened, waiting) = chatFor()
        vm.onChatShown(false)

        repository.preview.value = memoryPreview(id = 1)
        assertEquals(emptyList<Long>(), opened)
        assertNull(waiting())

        vm.onChatShown(true)
        assertEquals(listOf(1L), opened)
    }

    @Test
    fun `open that chat gives the chat and lets its preview open there again`() = runTest(dispatcher) {
        val (vm, _, _) = chatFor()
        repository.preview.value = memoryPreview(id = 4, chat = pip)
        assertTrue(vm.claim(4))

        assertEquals(pip, vm.openWaiting())

        assertTrue(vm.claim(4))
    }

    @Test
    fun `Open that chat does nothing when no preview is waiting`() = runTest(dispatcher) {
        val (vm, _, _) = chatFor()

        assertNull(vm.openWaiting())
    }

    @Test
    fun `the banner goes when the preview closes`() = runTest(dispatcher) {
        val (_, _, waiting) = chatFor()
        repository.preview.value = memoryPreview(id = 1, chat = pip)
        assertEquals(WaitingReview(pip, summaries = false), waiting())

        repository.preview.value = null

        assertNull(waiting())
    }
}
