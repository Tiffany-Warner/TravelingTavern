package com.tiffles.travelingtavern.ui.chat

import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
class ChatDisplayViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeMemoryBooksRepository()
    private val generating = MutableStateFlow(false)
    private val chat: ChatSessionRepository = mockk(relaxed = true) { every { generating } returns this@ChatDisplayViewModelTest.generating }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository.display = MemoryBooksDisplay(line = true, jumpButton = false, clipButton = false)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun opened(): ChatDisplayViewModel = ChatDisplayViewModel(repository, chat).also { it.open() }

    @Test
    fun `opening reads Memory Books' settings`() = runTest(dispatcher) {
        val vm = opened()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.open)
        assertEquals(repository.display, vm.uiState.value.display)
    }

    @Test
    fun `a boundary change saves at once, then re-opens the chat once`() = runTest(dispatcher) {
        val vm = opened()
        advanceUntilIdle()

        vm.set(DisplaySwitch.JumpButton, true)
        runCurrent()
        vm.set(DisplaySwitch.Line, false)
        advanceUntilIdle()

        assertEquals(
            listOf(MemoryBooksDisplay(line = true, jumpButton = true, clipButton = false), MemoryBooksDisplay(line = false, jumpButton = true, clipButton = false)),
            repository.savedDisplays
        )
        coVerify(exactly = 1) { chat.reloadChat() }
    }

    @Test
    fun `during a reply the switch says it shows when the reply finishes, and the chat re-opens after`() = runTest(dispatcher) {
        val vm = opened()
        advanceUntilIdle()
        generating.value = true

        vm.set(DisplaySwitch.Line, false)
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(DisplaySwitch.Line, vm.uiState.value.waiting)
        coVerify(exactly = 0) { chat.reloadChat() }

        generating.value = false
        advanceUntilIdle()
        assertNull(vm.uiState.value.waiting)
        coVerify(exactly = 1) { chat.reloadChat() }
    }

    @Test
    fun `turning the Clip button on says it shows after a reload, and doesn't re-open the chat`() = runTest(dispatcher) {
        val vm = opened()
        advanceUntilIdle()

        vm.set(DisplaySwitch.ClipButton, true)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.clipTurnedOn)

        vm.set(DisplaySwitch.ClipButton, false)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.clipTurnedOn)
        coVerify(exactly = 0) { chat.reloadChat() }
    }

    @Test
    fun `a change that isn't saved goes back and says so`() = runTest(dispatcher) {
        val vm = opened()
        advanceUntilIdle()
        repository.failure = MemoryBooksFailure.Failed

        vm.set(DisplaySwitch.Line, false)
        advanceUntilIdle()

        assertTrue(vm.uiState.value.display!!.line)
        assertTrue(vm.uiState.value.saveFailed)
        coVerify(exactly = 0) { chat.reloadChat() }
    }

    @Test
    fun `settings that can't be read say so`() = runTest(dispatcher) {
        repository.failure = MemoryBooksFailure.Failed
        val vm = opened()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.loadFailed)
    }
}
