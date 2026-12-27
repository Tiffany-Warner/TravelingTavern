package com.tiffles.travelingtavern.ui.chat

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.ui.memorybooks.memories.MakeMemoryBlock
import com.tiffles.travelingtavern.ui.navigation.Routes
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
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
class ChatPickViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = FakeMemoryBooksRepository()
    private val generating = MutableStateFlow(false)
    private val chat: ChatSessionRepository = mockk { every { generating } returns this@ChatPickViewModelTest.generating }

    private fun memory(number: Int, start: Int, end: Int) =
        MemoryEntry(number, MemoryKind.Memory, MemoryTitle("%03d - ".format(number), "M$number", "", number), "C", emptyList(), true, start, end, "Mara - 1")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository.book = MemoryBook("Harbor", false, 9, 20, false, false, false, "Main", listOf(memory(1, 0, 4), memory(2, 5, 9)))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.started(): Pair<ChatPickViewModel, MutableList<ChatPickEvent>> {
        val vm = ChatPickViewModel(SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to "Mara.png")), repository, chat)
        val events = mutableListOf<ChatPickEvent>()
        backgroundScope.launch(dispatcher) { vm.events.collect { events += it } }
        vm.start("Mara - 1", "First", "Last")
        return vm to events
    }

    private fun ChatPickViewModel.state() = checkNotNull(uiState.value)

    @Test
    fun `taps set the first, then the last in either order, then move the nearer end`() {
        assertEquals(12 to null, pickRange(null, null, 12))
        assertEquals(10 to 12, pickRange(12, null, 10))
        assertEquals(12 to 12, pickRange(12, null, 12))
        assertEquals(11 to 14, pickRange(10, 14, 11))
        assertEquals(10 to 16, pickRange(10, 14, 16))
        assertEquals(8 to 14, pickRange(10, 14, 8))
        assertEquals(12 to 14, pickRange(10, 14, 12))
    }

    @Test
    fun `starting marks the page, fades existing memories, and taps build the range`() = runTest(dispatcher) {
        val (vm, _) = started()
        assertEquals("First" to "Last", repository.pickingLabels)
        assertEquals(Triple(null, null, listOf(0..4, 5..9)), repository.shownPick)

        repository.pickedMessages.emit(14)
        repository.pickedMessages.emit(11)

        assertEquals(11, vm.state().first)
        assertEquals(14, vm.state().last)
        assertEquals(4, vm.state().count)
        assertTrue(vm.state().canMake)
        assertEquals(Triple(11, 14, listOf(0..4, 5..9)), repository.shownPick)
    }

    @Test
    fun `an overlapping range names the memory and can't be made, unless overlap is allowed`() = runTest(dispatcher) {
        val (vm, _) = started()
        repository.pickedMessages.emit(8)
        repository.pickedMessages.emit(12)
        assertEquals(PickOverlap(2), vm.state().overlap)
        assertFalse(vm.state().canMake)
        vm.makeMemory()
        assertTrue(repository.made.isEmpty())

        vm.stop()
        repository.book = repository.book!!.copy(overlapAllowed = true)
        vm.start("Mara - 1", "First", "Last")
        repository.pickedMessages.emit(8)
        repository.pickedMessages.emit(12)
        assertTrue(vm.state().canMake)
    }

    @Test
    fun `a running reply or memory turns Make memory off`() = runTest(dispatcher) {
        val (vm, _) = started()
        repository.pickedMessages.emit(11)
        repository.pickedMessages.emit(14)
        generating.value = true
        assertEquals(MakeMemoryBlock.ReplyRunning, vm.state().block)
        assertFalse(vm.state().canMake)
    }

    @Test
    fun `Make memory runs Memory Books' command for the range and ends picking`() = runTest(dispatcher) {
        val (vm, _) = started()
        repository.pickedMessages.emit(11)
        repository.pickedMessages.emit(14)

        vm.makeMemory()

        assertEquals(listOf<Pair<Int?, Int?>>(11 to 14), repository.made)
        assertNull(vm.uiState.value)
        assertEquals(1, repository.pickingStopped)
    }

    @Test
    fun `a refused Make memory keeps the range and says so`() = runTest(dispatcher) {
        val (vm, events) = started()
        repository.pickedMessages.emit(11)
        repository.pickedMessages.emit(14)
        repository.failure = MemoryBooksFailure.Failed

        vm.makeMemory()

        repository.failure = MemoryBooksFailure.ChatLoading
        vm.makeMemory()

        assertEquals(listOf(ChatPickEvent.MakeFailed, ChatPickEvent.ChatLoading), events)
        assertEquals(14, vm.state().last)
        assertFalse(vm.state().working)
    }

    @Test
    fun `Clear empties the range, stop removes the marks, a reload ends picking`() = runTest(dispatcher) {
        val (vm, _) = started()
        repository.pickedMessages.emit(11)
        vm.clear()
        assertNull(vm.state().first)

        repository.available.value = false
        assertNull(vm.uiState.value)

        repository.available.value = true
        vm.start("Mara - 1", "First", "Last")
        vm.stop()
        assertNull(repository.pickingLabels)
        repository.pickedMessages.emit(3)
        assertNull(vm.uiState.value)
    }

    @Test
    fun `a book that can't be read doesn't start picking`() = runTest(dispatcher) {
        repository.bookFailure = MemoryBooksFailure.Failed
        val (vm, events) = started()
        assertNull(vm.uiState.value)
        assertNull(repository.pickingLabels)
        assertEquals(listOf(ChatPickEvent.LoadFailed), events)
    }

    @Test
    fun `after a reload and a new start, one tap sets only the first message`() = runTest(dispatcher) {
        val (vm, _) = started()
        repository.available.value = false
        repository.available.value = true
        vm.start("Mara - 1", "First", "Last")

        repository.pickedMessages.emit(11)

        assertEquals(11, vm.state().first)
        assertNull(vm.state().last)
    }

    @Test
    fun `stop while the book is still loading starts nothing in the page, and a second start waits`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        repository.beforeBookRead = { gate.await() }
        val vm = ChatPickViewModel(SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to "Mara.png")), repository, chat)
        vm.start("Mara - 1", "First", "Last")
        vm.start("Mara - 1", "First", "Last")
        assertEquals(1, repository.bookReads)

        vm.stop()
        gate.complete(Unit)

        assertNull(vm.uiState.value)
        assertNull(repository.pickingLabels)
        assertEquals(1, repository.pickingStopped)
    }

    @Test
    fun `Memory Books making a memory directly turns Make memory off`() = runTest(dispatcher) {
        repository.book = repository.book!!.copy(processing = true)
        val (vm, _) = started()
        assertEquals(MakeMemoryBlock.MemoryRunning, vm.state().block)
    }
}
