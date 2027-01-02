package com.tiffles.travelingtavern.ui.memorybooks.memories

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryCommand
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRun
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import com.tiffles.travelingtavern.domain.memoryJob
import com.tiffles.travelingtavern.domain.memoryPreview
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.Dispatchers
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebooksUseCase

@OptIn(ExperimentalCoroutinesApi::class)
class MemoriesViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = FakeMemoryBooksRepository()
    private val summaries = FakeSummariesRepository()
    private val generating = MutableStateFlow(false)
    private val pageChat = MutableStateFlow<OpenChat?>(OpenChat("Mara.png", "Mara - 1"))
    private val characters = FakeCharacterRepository()
    private val lorebooks = FakeLorebookRepository()
    private val chat: ChatSessionRepository = mockk {
        every { generating } returns this@MemoriesViewModelTest.generating
        every { pageChat } returns this@MemoriesViewModelTest.pageChat
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = MemoriesViewModel(
        SavedStateHandle(mapOf(Routes.FullScreen.Memories.ARG_CHARACTER_ID to "Mara.png", Routes.FullScreen.Memories.ARG_CHAT_FILE to "Mara - 1")),
        repository,
        summaries,
        GetLorebooksUseCase(lorebooks, characters),
        characters,
        chat
    )

    private fun memory(uid: Int, number: Int, chat: String? = "Mara - 1", start: Int = 0, end: Int = 5) =
        MemoryEntry(uid, MemoryKind.Memory, MemoryTitle("%03d - ".format(number), "M$number", "", number), "C", emptyList(), true, start, end, chat)

    private fun entry(uid: Int, kind: MemoryKind) = MemoryEntry(uid, kind, MemoryTitle("", "E$uid", "", null), "C", emptyList(), true)

    private fun book(entries: List<MemoryEntry>, name: String? = "Harbor", boundary: Int? = 29, count: Int = 32, manual: Boolean = false) =
        MemoryBook(name, manual, boundary, count, processing = false, previews = false, overlapAllowed = false, profile = "Main", entries = entries)

    @Test
    fun `this chat's memories show newest first, apart from other chats' memories`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1, start = 0), memory(2, 3, start = 10), memory(3, 2, chat = "Pip - 1", start = 6)))

        val state = viewModel().uiState.value as MemoriesUiState.Ready

        assertEquals(listOf(2, 1), state.cards.map { it.uid })
        assertEquals(listOf(3), state.fromOtherChats.map { it.uid })
        assertEquals(listOf(MemoryKind.Memory), state.kinds)
        assertEquals(MemoryCoverage(first = 0, last = 29, newSince = 2), state.coverage)
    }

    @Test
    fun `memories brought along from another chat show newest first and don't count as this chat's`() = runTest(dispatcher) {
        val brought = listOf(memory(1, 1, chat = "Mara - 0"), memory(2, 3, chat = "Mara - 0"), memory(3, 2, chat = "Pip - 1")).map { it.copy(firstMessage = null, lastMessage = null) }
        repository.book = book(brought + entry(9, MemoryKind.Summary), boundary = null, count = 4)
        val vm = viewModel()

        val state = vm.uiState.value as MemoriesUiState.Ready
        assertEquals(emptyList<MemoryEntry>(), state.cards)
        assertEquals(listOf(2, 3, 1), state.fromOtherChats.map { it.uid })
        assertNull(state.coverage)
        assertEquals(0, state.make.from)

        vm.selectKind(MemoryKind.Summary)
        val summaries = vm.uiState.value as MemoriesUiState.Ready
        assertEquals(listOf(9), summaries.cards.map { it.uid })
        assertEquals(emptyList<MemoryEntry>(), summaries.fromOtherChats)
    }

    @Test
    fun `the first covered message comes from this chat's memories, not another chat's`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1, chat = "Mara - 0", start = 0), memory(2, 2, start = 11, end = 29)))

        assertEquals(MemoryCoverage(first = 11, last = 29, newSince = 2), (viewModel().uiState.value as MemoriesUiState.Ready).coverage)
    }

    @Test
    fun `the kinds show as chips in a fixed order, and picking one filters the list`() = runTest(dispatcher) {
        repository.book = book(listOf(entry(9, MemoryKind.Clip), memory(1, 1), entry(8, MemoryKind.Summary)))
        val vm = viewModel()

        val state = vm.uiState.value as MemoriesUiState.Ready
        assertEquals(listOf(MemoryKind.Memory, MemoryKind.Summary, MemoryKind.Clip), state.kinds)
        assertEquals(MemoryKind.Memory, state.selected)

        vm.selectKind(MemoryKind.Clip)
        assertEquals(listOf(9), (vm.uiState.value as MemoriesUiState.Ready).cards.map { it.uid })
    }

    @Test
    fun `a page that was loaded again has its chat opened once, and the memories are read then`() = runTest(dispatcher) {
        repository.bookFailure = MemoryBooksFailure.Failed
        pageChat.value = null
        val vm = viewModel()
        assertEquals(MemoriesUiState.Failed, vm.uiState.value)

        repository.bookFailure = null
        repository.book = book(listOf(memory(1, 1)))
        pageChat.value = OpenChat(null, null)

        assertEquals(listOf<String?>("Mara - 1"), characters.requestedChatFiles)
        assertEquals("Harbor", (vm.uiState.value as MemoriesUiState.Ready).bookName)
    }

    @Test
    fun `the chat isn't reopened while another screen covers this one, only when it shows again`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1)))
        val vm = viewModel()
        vm.onHidden()
        pageChat.value = OpenChat("Pip.png", "Pip - 1")
        pageChat.value = OpenChat(null, null)
        assertEquals(emptyList<String?>(), characters.requestedChatFiles)

        vm.onShown()
        assertEquals(listOf<String?>("Mara - 1"), characters.requestedChatFiles)
    }

    @Test
    fun `Make a memory without the chat open makes nothing and opens the chat`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1)))
        characters.openGate = CompletableDeferred()
        val vm = viewModel()
        pageChat.value = OpenChat(null, null)

        vm.makeMemory()

        assertEquals(emptyList<Pair<Int?, Int?>>(), repository.made)
        assertEquals(MemoriesEvent.ChatLoading, vm.events.first())
        assertEquals(listOf<String?>("Mara - 1"), characters.requestedChatFiles)
    }

    @Test
    fun `a memory whose job fails is told until dismissed, or until the next one starts`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1)))
        val here = MemoryChat("Mara.png", "Mara - 1", "Mara")
        repository.jobs.value = listOf(memoryJob(id = "old", state = MemoryJobState.Failed, chat = here))
        val vm = viewModel()
        fun isTold() = (vm.uiState.value as MemoriesUiState.Ready).memoryFailed
        assertFalse("one that failed before", isTold())
        repository.jobs.value = listOf(memoryJob(id = "arc", kind = MemoryJobKind.Other, state = MemoryJobState.Failed, chat = here))
        assertFalse("a failed summary", isTold())

        vm.makeMemory()
        repository.jobs.value = listOf(memoryJob(id = "new", state = MemoryJobState.Making, chat = here))
        assertFalse(isTold())
        repository.jobs.value = listOf(memoryJob(id = "new", state = MemoryJobState.Failed, chat = here))
        assertTrue(isTold())
        vm.dismissMemoryFailure()
        assertFalse(isTold())

        repository.jobs.value = listOf(memoryJob(id = "again", state = MemoryJobState.Failed, chat = here))
        assertTrue(isTold())
        repository.jobs.value = listOf(memoryJob(id = "again", state = MemoryJobState.Making, chat = here))
        assertFalse(isTold())
    }

    @Test
    fun `a memory that ended without being saved shows as failed, a saved one doesn't`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1)))
        val vm = viewModel()
        vm.makeMemory()
        repository.memoryCommand.value = null
        assertTrue((vm.uiState.value as MemoriesUiState.Ready).memoryFailed)

        advanceTimeBy(11.seconds)
        vm.makeMemory()
        assertFalse((vm.uiState.value as MemoriesUiState.Ready).memoryFailed)
        repository.book = book(listOf(memory(1, 1), memory(2, 2)), boundary = 31)
        repository.memoryCommand.value = null
        assertFalse((vm.uiState.value as MemoriesUiState.Ready).memoryFailed)
    }

    @Test
    fun `a chat without memories shows no range of covered messages`() = runTest(dispatcher) {
        repository.book = book(emptyList(), boundary = null)

        val state = viewModel().uiState.value as MemoriesUiState.Ready
        assertNull(state.coverage)
        assertTrue(state.cards.isEmpty())
    }

    @Test
    fun `the chat's lorebook shows, with a separate book for memories only in Manual mode`() = runTest(dispatcher) {
        characters.characters.value = emptyList()
        lorebooks.lorebooks.value = listOf(Lorebook("Harbor", 3, false, emptyList(), emptyList()), Lorebook("City", 24, false, emptyList(), emptyList()))
        repository.book = book(emptyList()).copy(chatLorebook = "Harbor")
        val automatic = viewModel().uiState.value as MemoriesUiState.Ready
        assertEquals(3, automatic.lorebook?.lorebook?.entryCount)
        assertNull(automatic.separateBook)

        repository.book = book(emptyList(), manual = true).copy(chatLorebook = "City")
        val manual = viewModel().uiState.value as MemoriesUiState.Ready
        assertEquals("City", manual.lorebook?.lorebook?.name)
        assertEquals("Harbor", manual.separateBook?.lorebook?.name)

        // One the list doesn't have still shows, by its name.
        repository.book = book(emptyList(), name = null, manual = true).copy(chatLorebook = "Gone")
        assertEquals("Gone", (viewModel().uiState.value as MemoriesUiState.NoBook).lorebook?.lorebook?.name)
    }

    @Test
    fun `a chat without a lorebook says so, in Automatic and in Manual mode`() = runTest(dispatcher) {
        repository.book = book(emptyList(), name = null)
        assertEquals(MemoriesUiState.NoBook(manual = false), viewModel().uiState.value)

        repository.book = book(emptyList(), name = null, manual = true)
        assertEquals(MemoriesUiState.NoBook(manual = true), viewModel().uiState.value)
    }

    @Test
    fun `a failed first read offers Retry, and a later failed read keeps the list`() = runTest(dispatcher) {
        repository.bookFailure = MemoryBooksFailure.NotOpen
        val vm = viewModel()
        assertEquals(MemoriesUiState.Failed, vm.uiState.value)

        repository.bookFailure = null
        repository.book = book(listOf(memory(1, 1)))
        vm.retry()
        assertTrue(vm.uiState.value is MemoriesUiState.Ready)

        repository.bookFailure = MemoryBooksFailure.Failed
        vm.refresh()
        assertTrue(vm.uiState.value is MemoriesUiState.Ready)
    }

    @Test
    fun `reads again when its book is saved or a job ends, not for other books`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1)))
        viewModel()
        val reads = repository.bookReads

        repository.bookChanged.emit("Other book")
        assertEquals(reads, repository.bookReads)
        repository.bookChanged.emit("Harbor")
        assertEquals(reads + 1, repository.bookReads)

        repository.jobs.value = listOf(memoryJob(id = "a"))
        repository.jobs.value = emptyList()
        assertEquals(reads + 3, repository.bookReads)
    }

    @Test
    fun `after Discard the memory being made message goes once Memory Books is done`() = runTest(dispatcher) {
        repository.book = book(emptyList()).copy(processing = true)
        repository.preview.value = memoryPreview(chat = MemoryChat("Mara.png", "Mara - 1", "Mara"))
        val vm = viewModel()
        assertEquals(MakeMemoryBlock.MemoryRunning, vm.make().block)
        repository.preview.value = null // Discard, while Memory Books is still finishing
        assertEquals(MakeMemoryBlock.MemoryRunning, vm.make().block)
        repository.book = book(emptyList())
        advanceTimeBy(MemoryMaker.CHECK_AFTER + 1.milliseconds)
        assertEquals(null, vm.make().block)
        val reads = repository.bookReads
        advanceTimeBy(1.hours)
        assertEquals(reads, repository.bookReads)
    }

    @Test
    fun `the memory being made message goes when the command ends without a job or a memory`() = runTest(dispatcher) {
        repository.book = book(emptyList()).copy(processing = true)
        repository.memoryCommand.value = MemoryCommand(OpenChat("Mara.png", "Mara - 1"), null)
        val vm = viewModel()
        advanceTimeBy(1.hours)
        assertEquals(MakeMemoryBlock.MemoryRunning, vm.make().block)
        repository.book = book(emptyList())
        repository.memoryCommand.value = null
        advanceTimeBy(1.milliseconds)
        assertEquals(null, vm.make().block)
    }

    @Test
    fun `while Memory Books stays busy it is asked a few more times, then no more`() = runTest(dispatcher) {
        repository.book = book(emptyList()).copy(processing = true)
        viewModel()
        advanceTimeBy(2.hours)
        assertEquals(1 + MemoryMaker.CHECKS, repository.bookReads)
        repository.jobs.value = listOf(memoryJob())
        val reads = repository.bookReads
        advanceTimeBy(2.hours)
        assertEquals(reads, repository.bookReads)
    }

    private fun TestScope.events(vm: MemoriesViewModel): MutableList<MemoriesEvent> {
        val events = mutableListOf<MemoriesEvent>()
        backgroundScope.launch(dispatcher) { vm.events.collect { events += it } }
        return events
    }

    private fun MemoriesViewModel.make() = (uiState.value as MemoriesUiState.Ready).make

    @Test
    fun `Make a memory covers from after the boundary, and is off with a reason`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1)))
        val vm = viewModel()
        assertEquals(MakeMemoryState(block = null, from = 30, profile = "Main"), vm.make())

        generating.value = true
        assertEquals(MakeMemoryBlock.ReplyRunning, vm.make().block)
        generating.value = false

        repository.jobs.value = listOf(memoryJob(chat = MemoryChat("Mara.png", "Mara - 1", "Mara")))
        assertEquals(MakeMemoryBlock.MemoryRunning, vm.make().block)
        repository.jobs.value = emptyList()

        repository.book = book(listOf(memory(1, 1)), boundary = 31, count = 32)
        vm.refresh()
        assertEquals(MakeMemoryBlock.NothingNew, vm.make().block)
        assertFalse(vm.make().enabled)
        vm.makeMemory()
        assertTrue(repository.made.isEmpty())
    }

    @Test
    fun `Make a memory with previews off says Memory saved once the new memory is in the book`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1)))
        val vm = viewModel()
        val events = events(vm)

        vm.makeMemory()
        assertEquals(listOf<Pair<Int?, Int?>>(null to null), repository.made)
        repository.bookChanged.emit("Harbor")
        assertTrue(events.isEmpty())

        repository.book = book(listOf(memory(1, 1), memory(2, 2)), boundary = 31)
        repository.bookChanged.emit("Harbor")
        assertEquals(listOf(MemoriesEvent.MemorySaved), events)
    }

    @Test
    fun `Make a memory that Memory Books didn't take says so`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1)))
        val vm = viewModel()
        val events = events(vm)
        repository.failure = MemoryBooksFailure.Failed

        vm.makeMemory()

        repository.failure = MemoryBooksFailure.ChatLoading
        vm.makeMemory()

        assertEquals(listOf(MemoriesEvent.MakeFailed, MemoriesEvent.ChatLoading), events)
        assertTrue(vm.make().enabled)
    }

    @Test
    fun `Make a memory stays off until Memory Books' job shows`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1)))
        val vm = viewModel()

        vm.makeMemory()
        assertTrue(vm.make().working)
        vm.makeMemory()
        assertEquals(1, repository.made.size)

        repository.jobs.value = listOf(memoryJob(chat = MemoryChat("Mara.png", "Mara - 1", "Mara")))
        assertFalse(vm.make().working)
    }

    @Test
    fun `a failed job already listed doesn't end the wait after Make a memory`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1)))
        repository.jobs.value = listOf(memoryJob(id = "old", state = MemoryJobState.Failed, chat = MemoryChat("Mara.png", "Mara - 1", "Mara")))
        val vm = viewModel()

        vm.makeMemory()
        repository.jobs.value = repository.jobs.value.toList()
        assertTrue(vm.make().working)

        repository.jobs.value = repository.jobs.value + memoryJob(id = "new", chat = MemoryChat("Mara.png", "Mara - 1", "Mara"))
        assertFalse(vm.make().working)
    }

    @Test
    fun `a waiting pop-up is the reason, not a memory being made`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1))).copy(processing = true)
        val vm = viewModel()
        fun block() = (vm.uiState.value as MemoriesUiState.Ready).make.block
        assertEquals(MakeMemoryBlock.MemoryRunning, block())

        val reads = repository.bookReads
        repository.popupWaiting.value = true
        assertEquals(MakeMemoryBlock.PopupWaiting, block())
        repository.popupWaiting.value = false
        assertEquals("read again once it is answered", reads + 2, repository.bookReads)
    }

    @Test
    fun `a summary being made blocks Make a memory with its own reason`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1)))
        val vm = viewModel()
        fun block() = (vm.uiState.value as MemoriesUiState.Ready).make.block
        summaries.run.value = SummaryRun("Mara.png", "Mara - 1", SummaryKind.Arc, SummaryRunState.Running)
        assertEquals(MakeMemoryBlock.OtherRunning, block())
        summaries.run.value = null
        repository.jobs.value = listOf(memoryJob(kind = MemoryJobKind.Other, title = "Arc"))
        assertEquals(MakeMemoryBlock.OtherRunning, block())
        repository.jobs.value = listOf(memoryJob())
        assertEquals(MakeMemoryBlock.MemoryRunning, block())
    }

    @Test
    fun `the end of a summary shows only in its own chat, and a saved one shows once`() = runTest(dispatcher) {
        repository.book = book(listOf(memory(1, 1)))
        val vm = viewModel()
        fun shown() = (vm.uiState.value as MemoriesUiState.Ready).summaryRun
        summaries.run.value = SummaryRun("Pip.png", "Pip - 1", SummaryKind.Arc, SummaryRunState.Failed)
        assertNull(shown())

        val failed = SummaryRun("Mara.png", "Mara - 1", SummaryKind.Arc, SummaryRunState.Failed)
        summaries.run.value = failed
        assertEquals(failed, shown())
        vm.dismissSummaryRun()
        assertNull(shown())

        summaries.run.value = failed.copy(kind = SummaryKind.Chapter, state = SummaryRunState.Saved)
        assertEquals(MemoriesEvent.SummarySaved(SummaryKind.Chapter), vm.events.first())
        assertNull(summaries.run.value)
    }
}
