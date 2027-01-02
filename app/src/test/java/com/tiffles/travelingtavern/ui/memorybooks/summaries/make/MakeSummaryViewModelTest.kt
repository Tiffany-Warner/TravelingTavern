package com.tiffles.travelingtavern.ui.memorybooks.summaries.make

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.memoryJob
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRun
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.summarySource
import com.tiffles.travelingtavern.domain.summarySources
import com.tiffles.travelingtavern.ui.navigation.Routes
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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
class MakeSummaryViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val summaries = FakeSummariesRepository()
    private val memoryBooks = FakeMemoryBooksRepository()
    private val settings = FakeMemoryBooksSettingsRepository()
    private val generating = MutableStateFlow(false)
    private val pageChat = MutableStateFlow<OpenChat?>(OpenChat("Mara.png", "Mara - 1"))
    private val characters = FakeCharacterRepository()
    private val chat: ChatSessionRepository = mockk {
        every { generating } returns this@MakeSummaryViewModelTest.generating
        every { pageChat } returns this@MakeSummaryViewModelTest.pageChat
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(kind: String? = null) = MakeSummaryViewModel(
        SavedStateHandle(
            mapOf(
                Routes.FullScreen.MakeSummary.ARG_CHARACTER_ID to "Mara.png",
                Routes.FullScreen.MakeSummary.ARG_CHAT_FILE to "Mara - 1",
                Routes.FullScreen.MakeSummary.ARG_KIND to kind
            )
        ),
        summaries, memoryBooks, settings, characters, chat
    )

    private fun MakeSummaryViewModel.ready() = uiState.value as MakeSummaryUiState.Ready

    @Test
    fun `a page that was loaded again has its chat opened once, and the sources are read then`() = runTest(dispatcher) {
        pageChat.value = null
        summaries.sources = null
        val vm = viewModel()
        assertEquals(MakeSummaryUiState.Failed, vm.uiState.value)

        summaries.sources = summarySources(emptyList())
        pageChat.value = OpenChat(null, null)

        assertEquals(listOf<String?>("Mara - 1"), characters.requestedChatFiles)
        assertEquals(SummaryKind.Arc, vm.ready().selected)
    }

    @Test
    fun `Arc and Chapter always show as kinds, and Arc is picked first`() = runTest(dispatcher) {
        summaries.sources = summarySources(emptyList())
        val state = viewModel().ready()
        assertEquals(listOf(SummaryKind.Arc, SummaryKind.Chapter), state.kinds)
        assertEquals(SummaryKind.Arc, state.selected)
        assertEquals(MakeSummaryBlock.NoSources, state.block)
    }

    @Test
    fun `each kind of summary is made from the entries of the kind below it`() = runTest(dispatcher) {
        for (kind in SummaryKind.entries) {
            val other = summarySource(1, kind)
            summaries.sources = summarySources(listOf(other, summarySource(2, kind.source), summarySource(3, kind.source)))
            summaries.made.clear()
            val vm = viewModel()
            assertTrue("$kind has a chip", kind in vm.ready().kinds)

            vm.selectKind(kind)
            assertEquals(kind, vm.ready().selected)
            assertNull(vm.ready().block)
            vm.make()

            val request = summaries.made.single()
            assertEquals(kind, request.kind)
            assertEquals(listOf(2, 3), request.entries.map { it.uid })
        }
    }

    @Test
    fun `the screen opens on the kind it was asked for, or else on Arc`() = runTest(dispatcher) {
        summaries.sources = summarySources(listOf(summarySource(1), summarySource(2, SummaryKind.Arc)))
        assertEquals(SummaryKind.Chapter, viewModel(kind = "Chapter").ready().selected)
        assertEquals(SummaryKind.Arc, viewModel().ready().selected)
        assertEquals(SummaryKind.Arc, viewModel(kind = "Unheard of").ready().selected)
    }

    @Test
    fun `a kind above Chapter shows only when there are entries to make it from`() = runTest(dispatcher) {
        summaries.sources = summarySources(listOf(summarySource(1), summarySource(2, SummaryKind.Arc), summarySource(3, SummaryKind.Chapter)))
        assertEquals(listOf(SummaryKind.Arc, SummaryKind.Chapter, SummaryKind.Book), viewModel().ready().kinds)
    }

    @Test
    fun `this chat's memories are ticked, and other chats' memories are listed apart and unticked`() = runTest(dispatcher) {
        summaries.sources = summarySources(listOf(summarySource(1), summarySource(2, chatFile = "Mara - 2"), summarySource(3, chatFile = null)), otherChats = true)
        val state = viewModel().ready()
        assertEquals(listOf(1, 3), state.own.map { it.uid })
        assertEquals(listOf(2), state.others.map { it.uid })
        assertEquals(setOf(1, 3), state.ticked)
        assertFalse(state.mayBeOtherChats)
    }

    @Test
    fun `all summaries of the kind are ticked, with a note when the book holds other chats' memories`() = runTest(dispatcher) {
        val arcs = listOf(summarySource(4, SummaryKind.Arc), summarySource(5, SummaryKind.Arc))
        for (otherChats in listOf(true, false)) {
            summaries.sources = summarySources(arcs, otherChats = otherChats)
            val vm = viewModel()
            vm.selectKind(SummaryKind.Chapter)
            assertEquals(setOf(4, 5), vm.ready().ticked)
            assertEquals(otherChats, vm.ready().mayBeOtherChats)
        }
    }

    @Test
    fun `Select all ticks every entry, a second tap unticks them, and then Make is off`() = runTest(dispatcher) {
        summaries.sources = summarySources(listOf(summarySource(1), summarySource(2, chatFile = "Mara - 2")))
        val vm = viewModel()
        vm.toggleAll()
        assertEquals(setOf(1, 2), vm.ready().ticked)
        assertTrue(vm.ready().allTicked)
        vm.toggleAll()
        assertEquals(emptySet<Int>(), vm.ready().ticked)
        assertEquals(MakeSummaryBlock.NothingTicked, vm.ready().block)
        vm.make()
        assertTrue(summaries.made.isEmpty())
    }

    @Test
    fun `the minimum is compared with the entries in the book, not with the ticked ones`() = runTest(dispatcher) {
        summaries.sources = summarySources(minimum = 5)
        val vm = viewModel()
        assertEquals(MakeSummaryBlock.BelowMinimum(missing = 3), vm.ready().block)

        summaries.sources = summarySources(minimum = 2)
        vm.retry()
        vm.setTicked(2, false)
        assertNull(vm.ready().block)
    }

    @Test
    fun `Lower the minimum saves the number of entries the book has, and reads the list again`() = runTest(dispatcher) {
        summaries.sources = summarySources(minimum = 5)
        val vm = viewModel()
        val reads = summaries.reads
        summaries.sources = summarySources(minimum = 2)
        vm.lowerMinimum()
        assertEquals(listOf(SummaryKind.Arc to 2), settings.minimums)
        assertEquals(reads + 1, summaries.reads)
        assertNull(vm.ready().block)
        assertTrue(summaries.made.isEmpty())
    }

    @Test
    fun `Review before saving is saved at once, and goes back when that fails`() = runTest(dispatcher) {
        val vm = viewModel()
        settings.failNext = MemoryBooksFailure.Failed
        vm.setReview(true)
        assertEquals(MakeSummaryEvent.NotSaved, vm.events.first())
        assertFalse(vm.ready().review)

        summaries.sources = summarySources(review = true)
        vm.setReview(true)
        assertTrue(vm.ready().review)
        assertTrue(vm.ready().canMake)
    }

    @Test
    fun `Make is off with a reason, and a waiting pop-up is named before the others`() = runTest(dispatcher) {
        val vm = viewModel()
        memoryBooks.jobs.value = listOf(memoryJob())
        assertEquals(MakeSummaryBlock.Working, vm.ready().block)
        generating.value = true
        assertEquals(MakeSummaryBlock.ReplyRunning, vm.ready().block)
        memoryBooks.popupWaiting.value = true
        assertEquals(MakeSummaryBlock.PopupWaiting, vm.ready().block)
        vm.make()
        assertTrue(summaries.made.isEmpty())
    }

    @Test
    fun `Make is off for this chat's running job, not for another chat's job or a failed one`() = runTest(dispatcher) {
        val vm = viewModel()
        memoryBooks.jobs.value = listOf(memoryJob(state = MemoryJobState.Failed), memoryJob(id = "job-2", chat = MemoryChat("Pip.png", "Pip - 1", "Pip")))
        assertNull(vm.ready().block)
        summaries.run.value = SummaryRun("Mara.png", "Mara - 1", SummaryKind.Arc, SummaryRunState.Running)
        assertEquals(MakeSummaryBlock.Working, vm.ready().block)
        summaries.run.value = null
        summaries.sources = summarySources(busy = true)
        vm.retry()
        assertEquals(MakeSummaryBlock.Working, vm.ready().block)
    }

    @Test
    fun `Make sends exactly what is shown, once, and goes back`() = runTest(dispatcher) {
        summaries.sources = summarySources(listOf(summarySource(1), summarySource(2), summarySource(3, chatFile = "Mara - 2")), review = true)
        summaries.gate = CompletableDeferred()
        val vm = viewModel()
        vm.setTicked(2, false)
        vm.setTicked(3, true)
        vm.setOriginalsOff(false)
        vm.make()
        vm.make()
        summaries.gate?.complete(Unit)

        val request = summaries.made.single()
        assertEquals("Harbor", request.book)
        assertEquals("Mara - 1", request.chatFile)
        assertEquals(listOf(1, 3), request.entries.map { it.uid })
        assertTrue(request.review)
        assertFalse(request.originalsOff)
        assertEquals(MakeSummaryEvent.Started, vm.events.first())
    }

    @Test
    fun `a refusal says why, reads the list again and never starts by itself`() = runTest(dispatcher) {
        val events = mapOf(
            MemoryBooksFailure.Changed to MakeSummaryEvent.Changed,
            MemoryBooksFailure.Busy to MakeSummaryEvent.Busy,
            MemoryBooksFailure.ChatLoading to MakeSummaryEvent.ChatLoading,
            MemoryBooksFailure.NotOpen to MakeSummaryEvent.NotOpen,
            MemoryBooksFailure.Failed to MakeSummaryEvent.Failed
        )
        for ((failure, event) in events) {
            summaries.made.clear()
            summaries.failure = failure
            val vm = viewModel()
            vm.setTicked(1, false)
            val reads = summaries.reads
            vm.make()
            assertEquals(event, vm.events.first())
            assertEquals(1, summaries.made.size)
            assertEquals(reads + 1, summaries.reads)
            assertEquals("the user's ticks stay", setOf(2), vm.ready().ticked)
            assertTrue(vm.ready().canMake)
        }
    }

    @Test
    fun `a failed read offers Retry, a failed re-read keeps the list`() = runTest(dispatcher) {
        summaries.sources = null
        val vm = viewModel()
        assertEquals(MakeSummaryUiState.Failed, vm.uiState.value)
        summaries.sources = summarySources()
        vm.retry()
        assertEquals(2, vm.ready().available)
        summaries.sources = null
        memoryBooks.bookChanged.tryEmit("Harbor")
        assertEquals(2, vm.ready().available)
    }

    @Test
    fun `a version the app can't start a summary in shows no form`() = runTest(dispatcher) {
        summaries.sources = summarySources(canMake = false)
        assertEquals(MakeSummaryUiState.Failed, viewModel().uiState.value)
    }

    @Test
    fun `when a job fails the sources are read again, so Make works again`() = runTest(dispatcher) {
        summaries.sources = summarySources(busy = true)
        memoryBooks.jobs.value = listOf(memoryJob())
        val vm = viewModel()
        assertEquals(MakeSummaryBlock.Working, vm.ready().block)
        summaries.sources = summarySources()
        memoryBooks.jobs.value = listOf(memoryJob(state = MemoryJobState.Failed))
        assertNull(vm.ready().block)
    }

    @Test
    fun `the Review switch keeps its new state when the read after saving it fails`() = runTest(dispatcher) {
        val vm = viewModel()
        summaries.sources = null
        vm.setReview(true)
        assertTrue(vm.ready().review)
        summaries.sources = summarySources(review = false)
        memoryBooks.bookChanged.tryEmit("Harbor")
        assertFalse("what SillyTavern has wins once it is read", vm.ready().review)
    }
}
