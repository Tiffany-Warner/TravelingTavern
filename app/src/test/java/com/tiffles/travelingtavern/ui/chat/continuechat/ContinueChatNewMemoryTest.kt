package com.tiffles.travelingtavern.ui.chat.continuechat

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeChatSessionRepository
import com.tiffles.travelingtavern.domain.FakeContinueChatRepository
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakePersonaRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.memoryJob
import com.tiffles.travelingtavern.domain.memoryPreview
import com.tiffles.travelingtavern.domain.model.chats.NewChatFailure
import com.tiffles.travelingtavern.domain.model.chats.NewChatResult
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryCommand
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.ui.memorybooks.memories.MakeMemoryBlock
import com.tiffles.travelingtavern.ui.memorybooks.memories.MemoryMaker
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Continue in a new chat: Make a memory first, and Start while a memory is on its way. */
@OptIn(ExperimentalCoroutinesApi::class)
class ContinueChatNewMemoryTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val newChats = FakeContinueChatRepository()
    private val memoryBooks = FakeMemoryBooksRepository()
    private val characters = FakeCharacterRepository()
    private val chat = FakeChatSessionRepository()

    private val otherChat = MemoryChat(characterId = "Mara.png", chatFile = "Mara - 7", characterName = "Mara")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        characters.characters.value = listOf(character("Mara"))
        chat.pageChat.value = OpenChat("Mara.png", "Mara - 1")
        memoryBooks.book = book()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = ContinueChatViewModel(
        SavedStateHandle(mapOf(Routes.FullScreen.ContinueChat.ARG_CHARACTER_ID to "Mara.png", Routes.FullScreen.ContinueChat.ARG_CHAT_FILE to "Mara - 1")),
        newChats, memoryBooks, FakeSummariesRepository(), FakeLorebookRepository(), characters, chat, FakePersonaRepository()
    ).also { it.onTextChange("Hello.") }

    private fun book(boundary: Int? = 9, count: Int = 24, previews: Boolean = false, name: String? = "Harbor", processing: Boolean = false) =
        MemoryBook(name, manual = false, boundary, count, processing, previews, overlapAllowed = false, profile = null, entries = emptyList())

    private fun first(vm: ContinueChatViewModel) = (vm.uiState.value.card as MemoriesCard.Book).first

    private fun making(vm: ContinueChatViewModel) = first(vm) as MemoryFirst.Making

    private fun question(vm: ContinueChatViewModel) = vm.uiState.value.question

    /** The user taps Make a memory first, and Memory Books' job shows. */
    private fun viewModelMaking() = viewModel().also {
        it.makeMemoryFirst()
        memoryBooks.jobs.value = listOf(memoryJob())
        memoryBooks.memoryCommand.value = null
    }

    // Make a memory first

    @Test
    fun `Make a memory first is offered while messages are in no memory, and never runs by itself`() = runTest(dispatcher) {
        val vm = viewModel()
        assertEquals(MemoryFirst.Offer(), first(vm))
        memoryBooks.book = book(boundary = 23)
        vm.readMemories()
        assertNull(first(vm))
        vm.makeMemoryFirst()
        vm.onStart()
        assertEquals(1, newChats.starts.size)
        assertTrue(memoryBooks.made.isEmpty())
    }

    @Test
    fun `Make a memory first is off for the same reasons as on the Memories page`() = runTest(dispatcher) {
        val vm = viewModel()
        chat.generating.value = true
        assertEquals(MemoryFirst.Offer(MakeMemoryBlock.ReplyRunning), first(vm))
        vm.makeMemoryFirst()
        chat.generating.value = false
        memoryBooks.popupWaiting.value = true
        assertEquals(MemoryFirst.Offer(MakeMemoryBlock.PopupWaiting), first(vm))
        memoryBooks.popupWaiting.value = false
        memoryBooks.jobs.value = listOf(memoryJob(kind = MemoryJobKind.Other))
        assertEquals(MemoryFirst.Offer(MakeMemoryBlock.OtherRunning), first(vm))
        vm.makeMemoryFirst()
        assertTrue(memoryBooks.made.isEmpty())
    }

    @Test
    fun `two taps make one memory, and the number of messages shown stays the one from the start`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.makeMemoryFirst()
        vm.makeMemoryFirst()
        assertEquals(listOf<Pair<Int?, Int?>>(null to null), memoryBooks.made)
        assertEquals(MemoryFirst.Making(lastMessages = 14, messages = null, isReviewed = false), first(vm))
        // Another device wrote three messages meanwhile.
        memoryBooks.book = book(count = 27)
        memoryBooks.bookChanged.tryEmit("Harbor")
        assertEquals(17, (vm.uiState.value.card as MemoriesCard.Book).uncovered)
        assertEquals(14, making(vm).lastMessages)
    }

    @Test
    fun `the messages of the running job show as a range when they aren't the newest ones`() = runTest(dispatcher) {
        memoryBooks.book = book(count = 16, previews = true)
        memoryBooks.jobs.value = listOf(memoryJob())
        val vm = viewModel()
        assertEquals(MemoryFirst.Making(lastMessages = 2, messages = null, isReviewed = true, hasJob = true), first(vm))
        memoryBooks.book = book(count = 24)
        vm.readMemories()
        assertEquals(MemoryFirst.Making(lastMessages = null, messages = 14..15, isReviewed = false, hasJob = true), first(vm))
    }

    @Test
    fun `a memory that was started elsewhere before the screen opened shows as being made`() = runTest(dispatcher) {
        memoryBooks.memoryCommand.value = MemoryCommand(OpenChat("Mara.png", "Mara - 1"), 3..5)
        assertEquals(MemoryFirst.Making(lastMessages = null, messages = 3..5, isReviewed = false), first(viewModel()))
        memoryBooks.memoryCommand.value = null
        memoryBooks.book = book(processing = true)
        assertEquals(MemoryFirst.Making(lastMessages = 14, messages = null, isReviewed = false), first(viewModel()))
    }

    @Test
    fun `another chat's memory job or review doesn't show here`() = runTest(dispatcher) {
        memoryBooks.jobs.value = listOf(memoryJob(chat = otherChat))
        memoryBooks.preview.value = memoryPreview(chat = otherChat)
        val vm = viewModel()
        assertEquals(MemoryFirst.Offer(), first(vm))
        memoryBooks.jobs.value = listOf(memoryJob(chat = otherChat, state = MemoryJobState.Failed))
        assertEquals(MemoryFirst.Offer(), first(vm))
        memoryBooks.book = book(processing = true)
        memoryBooks.memoryCommand.value = MemoryCommand(OpenChat("Mara.png", "Mara - 7"), null)
        vm.readMemories()
        assertEquals(MemoryFirst.Offer(MakeMemoryBlock.OtherRunning), first(vm))
    }

    @Test
    fun `when the memory is saved, the memories are read again`() = runTest(dispatcher) {
        val vm = viewModelMaking()
        memoryBooks.book = book(boundary = 23)
        memoryBooks.jobs.value = emptyList()
        assertNull(first(vm))
        assertEquals(0, (vm.uiState.value.card as MemoriesCard.Book).uncovered)
    }

    @Test
    fun `a memory saved without a job also has the memories read again`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.makeMemoryFirst()
        memoryBooks.book = book(boundary = 23)
        memoryBooks.memoryCommand.value = null
        assertNull(first(vm))
    }

    @Test
    fun `a failed memory job shows as failed, and the next try clears that`() = runTest(dispatcher) {
        val vm = viewModelMaking()
        memoryBooks.jobs.value = listOf(memoryJob(state = MemoryJobState.Failed))
        assertEquals(MemoryFirst.Offer(hasFailed = true), first(vm))
        assertEquals("Hello.", vm.uiState.value.text)
        vm.makeMemoryFirst()
        assertEquals(2, memoryBooks.made.size)
        memoryBooks.jobs.value = listOf(memoryJob(state = MemoryJobState.Failed), memoryJob(id = "job-2"))
        assertTrue(first(vm) is MemoryFirst.Making)
        memoryBooks.memoryCommand.value = null
        memoryBooks.jobs.value = listOf(memoryJob(state = MemoryJobState.Failed))
        assertEquals(MemoryFirst.Offer(), first(vm))
    }

    @Test
    fun `a job tried again from Memory jobs that fails again shows as failed again`() = runTest(dispatcher) {
        val vm = viewModelMaking()
        memoryBooks.jobs.value = listOf(memoryJob(state = MemoryJobState.Failed))
        memoryBooks.jobs.value = listOf(memoryJob())
        assertTrue(first(vm) is MemoryFirst.Making)
        memoryBooks.jobs.value = listOf(memoryJob(state = MemoryJobState.Failed))
        assertEquals(MemoryFirst.Offer(hasFailed = true), first(vm))
    }

    @Test
    fun `a job that failed before the screen opened doesn't show as failed here`() = runTest(dispatcher) {
        memoryBooks.jobs.value = listOf(memoryJob(state = MemoryJobState.Failed))
        assertEquals(MemoryFirst.Offer(), first(viewModel()))
    }

    @Test
    fun `a memory that Memory Books refuses, or that ends unsaved, shows as failed`() = runTest(dispatcher) {
        memoryBooks.failure = MemoryBooksFailure.Failed
        val refused = viewModel()
        refused.makeMemoryFirst()
        assertEquals(MemoryFirst.Offer(hasFailed = true), first(refused))
        memoryBooks.failure = MemoryBooksFailure.ChatLoading
        refused.makeMemoryFirst()
        assertEquals(MemoryFirst.Offer(hasFailed = true, isChatLoading = true), first(refused))
        memoryBooks.failure = null
        val nothing = viewModel()
        nothing.makeMemoryFirst()
        memoryBooks.memoryCommand.value = null
        assertEquals(MemoryFirst.Offer(hasFailed = true), first(nothing))
    }

    @Test
    fun `canceling the job or the review brings the button back without a failure`() = runTest(dispatcher) {
        val job = viewModelMaking()
        memoryBooks.jobs.value = emptyList()
        assertEquals(MemoryFirst.Offer(), first(job))

        val review = viewModel()
        review.makeMemoryFirst()
        memoryBooks.preview.value = memoryPreview()
        assertEquals(MemoryFirst.InReview, first(review))
        memoryBooks.preview.value = null
        memoryBooks.memoryCommand.value = null
        assertEquals(MemoryFirst.Offer(), first(review))
    }

    @Test
    fun `after Discard in the review the button is back, even if Memory Books stays busy a moment`() = runTest(dispatcher) {
        val failedBefore = memoryJob(id = "job-0", state = MemoryJobState.Failed)
        memoryBooks.jobs.value = listOf(failedBefore)
        val vm = viewModel()
        vm.makeMemoryFirst()
        memoryBooks.jobs.value = listOf(failedBefore, memoryJob())
        memoryBooks.memoryCommand.value = null
        memoryBooks.book = book(processing = true)
        memoryBooks.preview.value = memoryPreview()
        memoryBooks.jobs.value = listOf(failedBefore)
        assertEquals(MemoryFirst.InReview, first(vm))
        memoryBooks.preview.value = null
        assertTrue(first(vm) is MemoryFirst.Making)
        memoryBooks.book = book()
        advanceTimeBy(MemoryMaker.CHECK_AFTER + 1.milliseconds)
        assertEquals(MemoryFirst.Offer(), first(vm))
        val reads = memoryBooks.bookReads
        advanceTimeBy(60.seconds)
        assertEquals("nothing more to wait for", reads, memoryBooks.bookReads)
    }

    @Test
    fun `when it can't be read whether the memory was saved, no failure shows`() = runTest(dispatcher) {
        val unread = viewModel()
        unread.makeMemoryFirst()
        memoryBooks.bookFailure = MemoryBooksFailure.Failed
        memoryBooks.memoryCommand.value = null
        assertEquals(MemoryFirst.Offer(), first(unread))
        memoryBooks.bookFailure = null

        val parked = viewModel()
        parked.makeMemoryFirst()
        // No answer from a parked page; the card keeps what it had.
        memoryBooks.beforeBookRead = { awaitCancellation() }
        memoryBooks.memoryCommand.value = null
        assertFalse((first(parked) as? MemoryFirst.Offer)?.hasFailed == true)
        advanceTimeBy(MemoriesToBring.READ_LIMIT + 1.seconds)
        assertEquals(MemoryFirst.Offer(), first(parked))
    }

    @Test
    fun `while Memory Books stays busy it is asked a few times, and a tap on Start asks again`() = runTest(dispatcher) {
        memoryBooks.book = book(processing = true)
        val vm = viewModel()
        advanceTimeBy(1.hours)
        assertEquals(1 + MemoryMaker.CHECKS, memoryBooks.bookReads)
        memoryBooks.book = book()
        vm.onStart()
        assertEquals(MemoryFirst.Offer(), first(vm))
    }

    @Test
    fun `Discard on a slow connection doesn't show as a failure`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.makeMemoryFirst()
        memoryBooks.preview.value = memoryPreview()
        memoryBooks.beforeBookRead = { delay(9.seconds) }
        memoryBooks.preview.value = null
        advanceTimeBy(5.seconds)
        memoryBooks.memoryCommand.value = null
        advanceTimeBy(15.seconds)
        assertEquals(MemoryFirst.Offer(), first(vm))
    }

    @Test
    fun `a memory that fails after its pop-up was answered shows as failed`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.makeMemoryFirst()
        memoryBooks.popupWaiting.value = true
        memoryBooks.popupWaiting.value = false
        advanceTimeBy(MemoryMaker.ANSWER_LIMIT + 1.milliseconds)
        memoryBooks.memoryCommand.value = null
        assertEquals(MemoryFirst.Offer(hasFailed = true), first(vm))
    }

    @Test
    fun `a memory that waits for its review can be opened from here`() = runTest(dispatcher) {
        memoryBooks.preview.value = memoryPreview(id = 4)
        val vm = viewModel()
        val events = mutableListOf<ContinueChatEvent>()
        backgroundScope.launch(dispatcher) { vm.events.collect(events::add) }
        vm.openReview()
        assertEquals(listOf<ContinueChatEvent>(ContinueChatEvent.OpenReview(memoryPreview(id = 4))), events)
        memoryBooks.preview.value = memoryPreview(id = 5, titleLocked = true)
        assertEquals(MemoryFirst.Offer(), first(vm))
    }

    @Test
    fun `a memory that waits behind a SillyTavern pop-up says so`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.makeMemoryFirst()
        memoryBooks.popupWaiting.value = true
        assertTrue(making(vm).isAsking)
        vm.onStart()
        assertEquals(ContinueChatQuestion.WithoutNewMemory(canStart = false, isAsking = true), question(vm))
        memoryBooks.popupWaiting.value = false
        memoryBooks.memoryCommand.value = null
        // The answer was the user's own.
        assertEquals(MemoryFirst.Offer(), first(vm))
    }

    @Test
    fun `after a page reload the memories are read again, and the old ones don't show meanwhile`() = runTest(dispatcher) {
        memoryBooks.book = book(boundary = 23)
        val vm = viewModel()
        assertNull(first(vm))
        characters.openGate = CompletableDeferred()
        chat.pageChat.value = null
        assertEquals(MemoriesCard.Rereading, vm.uiState.value.card)
        assertTrue(vm.uiState.value.canStart)
        chat.pageChat.value = OpenChat(null, null)
        assertEquals(listOf<String?>("Mara - 1"), characters.requestedChatFiles)
        memoryBooks.book = book(boundary = 9)
        assertEquals(MemoriesCard.Rereading, vm.uiState.value.card)
        chat.pageChat.value = OpenChat("Mara.png", "Mara - 1")
        assertEquals(MemoryFirst.Offer(), first(vm))
    }

    @Test
    fun `a page reload during a failed start has the chat opened and the memories read again`() = runTest(dispatcher) {
        newChats.gate = CompletableDeferred()
        newChats.result = NewChatResult.Failed(NewChatFailure.NoAnswer)
        val vm = viewModel()
        vm.onStart()
        chat.pageChat.value = null
        assertTrue(vm.uiState.value.card is MemoriesCard.Book)
        newChats.gate!!.complete(Unit)
        // Nothing to open it in yet.
        assertEquals(emptyList<String?>(), characters.requestedChatFiles)
        assertEquals(MemoriesCard.Rereading, vm.uiState.value.card)
        chat.pageChat.value = OpenChat(null, null)
        assertEquals(listOf<String?>("Mara - 1"), characters.requestedChatFiles)
    }

    @Test
    fun `back from full SillyTavern with another chat open, this screen's chat is opened again`() = runTest(dispatcher) {
        listOf(OpenChat("Pip.png", "Pip - 1"), OpenChat("Mara.png", "Mara - 7")).forEach { other ->
            characters.requestedChatFiles.clear()
            chat.pageChat.value = OpenChat("Mara.png", "Mara - 1")
            val vm = viewModel()
            vm.onShown()
            assertEquals(emptyList<String?>(), characters.requestedChatFiles)
            chat.pageChat.value = other
            vm.onShown()
            assertEquals(listOf<String?>("Mara - 1"), characters.requestedChatFiles)
            assertEquals(MemoriesCard.Rereading, vm.uiState.value.card)
            chat.pageChat.value = OpenChat("Mara.png", "Mara - 1")
            assertEquals(MemoryFirst.Offer(), first(vm))
        }
    }

    @Test
    fun `a chat closed in full SillyTavern is opened again only once this screen is back`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onHidden()
        chat.pageChat.value = OpenChat(null, null)
        assertEquals(emptyList<String?>(), characters.requestedChatFiles)
        vm.onShown()
        assertEquals(listOf<String?>("Mara - 1"), characters.requestedChatFiles)
    }

    @Test
    fun `no memory is made of another chat, and Retry and Start open the right chat first`() = runTest(dispatcher) {
        val vm = viewModel()
        chat.pageChat.value = OpenChat("Pip.png", "Pip - 1")
        vm.makeMemoryFirst()
        assertTrue(memoryBooks.made.isEmpty())
        // It couldn't be opened: a reply is still being written there.
        advanceTimeBy(MemoriesToBring.READ_LIMIT + 1.seconds)
        assertEquals(MemoriesCard.Failed, vm.uiState.value.card)
        vm.readMemories()
        assertEquals(2, characters.requestedChatFiles.size)
        vm.onStart()
        assertEquals(3, characters.requestedChatFiles.size)
        assertEquals(1, newChats.starts.size)
    }

    @Test
    fun `a lorebook picked in the sheet shows after the sheet closes`() = runTest(dispatcher) {
        memoryBooks.book = book(name = null)
        val vm = viewModel()
        assertEquals(MemoriesCard.NoBook(manual = false), vm.uiState.value.card)
        memoryBooks.book = book()
        vm.refreshMemories()
        assertEquals(MemoryFirst.Offer(), first(vm))
    }

    // Start while a memory is on its way

    @Test
    fun `Start while a memory is made asks first, Wait stays and Start anyway starts one chat`() = runTest(dispatcher) {
        val vm = viewModelMaking()
        vm.onStart()
        assertEquals(ContinueChatQuestion.WithoutNewMemory(inReview = false, canStart = true), question(vm))
        vm.onCancelQuestion()
        assertNull(question(vm))
        assertTrue(newChats.starts.isEmpty())
        vm.onStart()
        vm.onConfirm()
        vm.onConfirm()
        assertEquals(listOf(true), newChats.starts.map { it.withMemories })
        assertEquals(1, memoryBooks.made.size)
    }

    @Test
    fun `Start while a memory waits for its review asks first too`() = runTest(dispatcher) {
        memoryBooks.preview.value = memoryPreview()
        val vm = viewModel()
        vm.onStart()
        assertEquals(ContinueChatQuestion.WithoutNewMemory(inReview = true, canStart = true), question(vm))
    }

    @Test
    fun `Start anyway isn't offered while the running memory has no job yet`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.makeMemoryFirst()
        vm.onStart()
        assertEquals(ContinueChatQuestion.WithoutNewMemory(inReview = false, canStart = false), question(vm))
        vm.onConfirm()
        assertTrue(newChats.starts.isEmpty())
        vm.onStart()
        // Its job shows after all.
        memoryBooks.jobs.value = listOf(memoryJob())
        assertEquals(ContinueChatQuestion.WithoutNewMemory(inReview = false, canStart = true), question(vm))
    }

    @Test
    fun `Start anyway isn't offered for a memory without a job when the memories couldn't be read`() = runTest(dispatcher) {
        memoryBooks.memoryCommand.value = MemoryCommand(OpenChat("Mara.png", "Mara - 1"), null)
        memoryBooks.bookFailure = MemoryBooksFailure.Failed
        val vm = viewModel()
        assertEquals(MemoriesCard.Failed, vm.uiState.value.card)
        vm.onStart()
        assertEquals(ContinueChatQuestion.WithoutNewMemory(canStart = false), question(vm))
        memoryBooks.memoryCommand.value = null
        assertNull(question(vm))
        vm.onStart()
        assertEquals(ContinueChatQuestion.StartWithout, question(vm))
    }

    @Test
    fun `Start reads the memories again when a memory without a job may have ended`() = runTest(dispatcher) {
        memoryBooks.book = book(processing = true)
        val vm = viewModel()
        memoryBooks.book = book(boundary = 23)
        vm.onStart()
        assertNull(question(vm))
        assertNull(first(vm))
        assertTrue(newChats.starts.isEmpty())
    }

    @Test
    fun `the question closes when the memory is saved or ready to review, and nothing starts`() = runTest(dispatcher) {
        val saved = viewModelMaking()
        saved.onStart()
        memoryBooks.book = book(boundary = 23)
        memoryBooks.jobs.value = emptyList()
        assertNull(question(saved))
        assertNull(first(saved))

        memoryBooks.book = book()
        val ready = viewModelMaking()
        ready.onStart()
        memoryBooks.preview.value = memoryPreview()
        assertNull(question(ready))
        ready.onConfirm()
        assertTrue(newChats.starts.isEmpty())
    }

    @Test
    fun `while the new chat starts, no memory can be made and no review opened`() = runTest(dispatcher) {
        newChats.gate = CompletableDeferred()
        val vm = viewModel()
        vm.onStart()
        assertTrue(vm.uiState.value.isStarting)
        vm.makeMemoryFirst()
        assertTrue(memoryBooks.made.isEmpty())
        assertFalse(first(vm) is MemoryFirst.Making)
    }
}
