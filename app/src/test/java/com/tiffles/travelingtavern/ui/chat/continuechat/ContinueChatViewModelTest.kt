package com.tiffles.travelingtavern.ui.chat.continuechat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeChatSessionRepository
import com.tiffles.travelingtavern.domain.FakeContinueChatRepository
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakePersonaRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.chats.NewChatFailure
import com.tiffles.travelingtavern.domain.model.chats.NewChatResult
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.lorebooks.ChatLorebook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksAvailability
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.domain.persona
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ContinueChatViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val newChats = FakeContinueChatRepository()
    private val memoryBooks = FakeMemoryBooksRepository()
    private val summaries = FakeSummariesRepository()
    private val lorebooks = FakeLorebookRepository()
    private val characters = FakeCharacterRepository()
    private val chat = FakeChatSessionRepository()
    private val personas = FakePersonaRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        characters.characters.value = listOf(character("Mara"))
        characters.card = CharacterCard(name = "Mara", firstMessage = "\"Late, {{user}},\" {{char}} says.", otherGreetings = listOf("", "A letter."))
        personas.personas.value = listOf(persona("kim.png", "Kim", isActive = true), persona("lee.png", "Lee"))
        chat.pageChat.value = OpenChat("Mara.png", "Mara - 1")
        memoryBooks.book = book(entries(MemoryKind.Memory, 3))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun handle() = SavedStateHandle(
        mapOf(Routes.FullScreen.ContinueChat.ARG_CHARACTER_ID to "Mara.png", Routes.FullScreen.ContinueChat.ARG_CHAT_FILE to "Mara - 1")
    )

    private fun viewModel(handle: SavedStateHandle = handle()) =
        ContinueChatViewModel(handle, newChats, memoryBooks, summaries, lorebooks, characters, chat, personas)

    private fun TestScope.eventsOf(vm: ContinueChatViewModel): List<ContinueChatEvent> =
        mutableListOf<ContinueChatEvent>().also { seen -> backgroundScope.launch(dispatcher) { vm.events.collect(seen::add) } }

    private fun entries(kind: MemoryKind, count: Int, enabled: Boolean = true) =
        List(count) { MemoryEntry(it, kind, MemoryTitle("", "T$it", "", it), "C", emptyList(), enabled) }

    private fun book(entries: List<MemoryEntry>, name: String? = "Harbor", boundary: Int? = 29, count: Int = 30, manual: Boolean = false) =
        MemoryBook(name, manual, boundary, count, processing = false, previews = false, overlapAllowed = false, profile = null, entries = entries)

    private fun card(vm: ContinueChatViewModel = viewModel()) = vm.uiState.value.card

    // The Memories card

    @Test
    fun `the card counts the memories, summaries, trackers and clips that are turned on`() = runTest(dispatcher) {
        memoryBooks.book = book(
            entries(MemoryKind.Memory, 25) + entries(MemoryKind.Memory, 4, enabled = false) + entries(MemoryKind.Summary, 2) +
                entries(MemoryKind.Tracker, 1) + entries(MemoryKind.Clip, 3),
            count = 44
        )
        val vm = viewModel()
        assertEquals(MemoriesCard.Book(memories = 25, summaries = 2, trackers = 1, clips = 3, uncovered = 14, noneCovered = false, first = MemoryFirst.Offer()), card(vm))
        assertTrue(vm.uiState.value.bringsMemories)
    }

    @Test
    fun `a book with every memory turned off brings nothing along`() = runTest(dispatcher) {
        memoryBooks.book = book(entries(MemoryKind.Memory, 2, enabled = false), boundary = null, count = 14)
        val vm = viewModel()
        assertEquals(MemoriesCard.Book(0, 0, 0, 0, uncovered = 14, noneCovered = true, first = MemoryFirst.Offer()), card(vm))
        assertFalse(vm.uiState.value.bringsMemories)
    }

    @Test
    fun `a chat without a Memory Book says so, in Automatic and in Manual mode`() = runTest(dispatcher) {
        memoryBooks.book = book(emptyList(), name = null)
        assertEquals(MemoriesCard.NoBook(manual = false), card())
        memoryBooks.book = book(emptyList(), name = null, manual = true)
        assertEquals(MemoriesCard.NoBook(manual = true), card())
    }

    @Test
    fun `without Memory Books the card names the chat's lorebook, or says that it couldn't be read`() = runTest(dispatcher) {
        memoryBooks.availability.value = MemoryBooksAvailability.Off
        assertEquals(MemoriesCard.Off(null), card())
        lorebooks.chatBook = ChatLorebook("Harbor Story", memoryBooksSavesHere = false)
        assertEquals(MemoriesCard.Off("Harbor Story"), card())
        lorebooks.chatLorebookFailure = LorebookFailure.Failed
        assertEquals(MemoriesCard.Failed, card())
    }

    @Test
    fun `20 seconds without an answer is a failed read, and Retry reads again`() = runTest(dispatcher) {
        memoryBooks.beforeBookRead = { awaitCancellation() }
        val vm = viewModel()
        vm.onTextChange("Hello.")
        advanceTimeBy(20.seconds - 1.milliseconds)
        runCurrent()
        assertEquals(MemoriesCard.Loading, card(vm))
        assertFalse(vm.uiState.value.canStart)
        advanceTimeBy(2.milliseconds)
        assertEquals(MemoriesCard.Failed, card(vm))
        assertTrue(vm.uiState.value.canStart)

        memoryBooks.beforeBookRead = {}
        vm.readMemories()
        assertTrue(card(vm) is MemoriesCard.Book)
    }

    // The first message

    @Test
    fun `Start is off while the field is blank`() = runTest(dispatcher) {
        val vm = viewModel()
        assertFalse(vm.uiState.value.canStart)
        vm.onTextChange("  \n")
        assertFalse(vm.uiState.value.canStart)
        vm.onStart()
        assertTrue(newChats.starts.isEmpty())
        vm.onTextChange("Hello.")
        assertTrue(vm.uiState.value.canStart)
    }

    @Test
    fun `the greetings have the names filled in and empty ones left out`() = runTest(dispatcher) {
        assertEquals(listOf(Greeting(null, "\"Late, Kim,\" Mara says."), Greeting(1, "A letter.")), viewModel().uiState.value.greetings)
    }

    @Test
    fun `no greetings are offered when there are none, or when the character couldn't be read`() = runTest(dispatcher) {
        characters.card = CharacterCard(name = "Mara", otherGreetings = null)
        assertEquals(emptyList<Greeting>(), viewModel().uiState.value.greetings)
        characters.card = null
        assertEquals(emptyList<Greeting>(), viewModel().uiState.value.greetings)
        characters.card = CharacterCard(firstMessage = "Hello.")
        characters.loadGate = CompletableDeferred()
        val slow = viewModel()
        advanceTimeBy(21.seconds)
        characters.loadGate!!.complete(Unit)
        assertEquals(emptyList<Greeting>(), slow.uiState.value.greetings)
    }

    @Test
    fun `a greeting over typed or changed text asks first`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onTextChange("Mine.")
        vm.onPickGreeting("A letter.")
        assertEquals(ContinueChatQuestion.Replace("A letter."), vm.uiState.value.question)
        assertEquals("Mine.", vm.uiState.value.text)

        vm.onCancelQuestion()
        assertEquals("Mine.", vm.uiState.value.text)
        assertNull(vm.uiState.value.question)

        vm.onPickGreeting("A letter.")
        vm.onConfirm()
        assertEquals("A letter.", vm.uiState.value.text)

        vm.onTextChange("A letter. Changed.")
        vm.onPickGreeting("Another.")
        assertEquals(ContinueChatQuestion.Replace("Another."), vm.uiState.value.question)
    }

    @Test
    fun `a greeting over an untouched greeting or an emptied field doesn't ask`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onPickGreeting("A letter.")
        // The field reports back the text it was given.
        vm.onTextChange("A letter.")
        vm.onPickGreeting("Another.")
        assertEquals("Another.", vm.uiState.value.text)
        vm.onTextChange("")
        vm.onPickGreeting("A letter.")
        assertEquals("A letter.", vm.uiState.value.text)
        assertNull(vm.uiState.value.question)
    }

    @Test
    fun `Back asks only when something is written`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = eventsOf(vm)
        vm.onTextChange("Hello.")
        vm.onBack()
        assertEquals(ContinueChatQuestion.Discard, vm.uiState.value.question)
        assertEquals(emptyList<ContinueChatEvent>(), events)
        vm.onConfirm()
        assertEquals(listOf<ContinueChatEvent>(ContinueChatEvent.Leave), events)

        val empty = viewModel()
        val others = eventsOf(empty)
        empty.onBack()
        assertEquals(listOf<ContinueChatEvent>(ContinueChatEvent.Leave), others)
    }

    // Starting

    private fun written(handle: SavedStateHandle = handle()) = viewModel(handle).also { it.onTextChange("Hello.") }

    @Test
    fun `Start hands over the message once and goes back to Chat`() = runTest(dispatcher) {
        val vm = written()
        val events = eventsOf(vm)
        vm.onStart()
        assertEquals(listOf(FakeContinueChatRepository.Start("Mara.png", "Mara - 1", "Hello.", withMemories = true)), newChats.starts)
        assertEquals(listOf<ContinueChatEvent>(ContinueChatEvent.Started), events)
        vm.onStart()
        assertEquals(1, newChats.starts.size)
    }

    @Test
    fun `two taps on Start start one chat, and the text can't be changed meanwhile`() = runTest(dispatcher) {
        newChats.gate = CompletableDeferred()
        val vm = written()
        vm.onStart()
        vm.onStart()
        vm.onTextChange("Other.")
        assertEquals(1, newChats.starts.size)
        assertTrue(vm.uiState.value.isStarting)
        assertEquals("Hello.", vm.uiState.value.text)
    }

    @Test
    fun `a new chat that was saved but not opened is opened by Chat`() = runTest(dispatcher) {
        newChats.result = NewChatResult.NotOpened("Mara - 2")
        val vm = written()
        val events = eventsOf(vm)
        vm.onStart()
        assertEquals(listOf<ContinueChatEvent>(ContinueChatEvent.OpenChat("Mara - 2")), events)
    }

    @Test
    fun `each failure shows with the message kept, and the next start clears it`() = runTest(dispatcher) {
        NewChatFailure.entries.minus(NewChatFailure.NotSent).forEach { failure ->
            newChats.result = NewChatResult.Failed(failure, "Harbor Part 2")
            val vm = written()
            vm.onStart()
            assertEquals(newChats.result, vm.uiState.value.failure)
            assertEquals("Hello.", vm.uiState.value.text)
            assertTrue(vm.uiState.value.canStart)
            newChats.gate = CompletableDeferred()
            vm.onStart()
            assertNull(vm.uiState.value.failure)
            newChats.gate = null
        }
    }

    @Test
    fun `a start refused by the session lease shows no failure here`() = runTest(dispatcher) {
        newChats.result = NewChatResult.Failed(NewChatFailure.NotSent)
        val vm = written()
        vm.onStart()
        assertNull(vm.uiState.value.failure)
        assertTrue(vm.uiState.value.canStart)
    }

    @Test
    fun `when the memories couldn't be read, Start asks before starting without them`() = runTest(dispatcher) {
        memoryBooks.bookFailure = MemoryBooksFailure.Failed
        val vm = written()
        vm.onStart()
        assertEquals(ContinueChatQuestion.StartWithout, vm.uiState.value.question)
        vm.onCancelQuestion()
        assertTrue(newChats.starts.isEmpty())
        vm.onStart()
        vm.onConfirm()
        assertEquals(listOf(false), newChats.starts.map { it.withMemories })
    }

    @Test
    fun `Back during a start cancels it and leaves at once`() = runTest(dispatcher) {
        newChats.gate = CompletableDeferred()
        val vm = written()
        val events = eventsOf(vm)
        vm.onStart()
        vm.onBack()
        assertEquals(1, newChats.cancelled)
        newChats.gate!!.complete(Unit)
        assertEquals(listOf<ContinueChatEvent>(ContinueChatEvent.Leave), events)
    }

    // The app closed by Android, and the page loaded again

    @Test
    fun `after Android closed the app during a start, the message is back and nothing starts by itself`() = runTest(dispatcher) {
        newChats.gate = CompletableDeferred()
        val handle = handle()
        val before = written(handle)
        before.onStart()
        before.viewModelScope.cancel()

        val vm = viewModel(handle)
        assertEquals("Hello.", vm.uiState.value.text)
        assertEquals("Mara", vm.uiState.value.name)
        assertFalse(vm.uiState.value.isStarting)
        assertNull(vm.uiState.value.failure)
        assertEquals(1, newChats.starts.size)
        // Still the user's own words.
        vm.onPickGreeting("A letter.")
        assertEquals(ContinueChatQuestion.Replace("A letter."), vm.uiState.value.question)
    }

    @Test
    fun `after Android closed the app, the old chat opens again and Chat learns of the new one`() = runTest(dispatcher) {
        val handle = handle()
        written(handle).viewModelScope.cancel()
        chat.pageChat.value = null
        val vm = viewModel(handle)
        val events = eventsOf(vm)
        assertEquals(emptyList<String?>(), characters.requestedChatFiles)

        chat.pageChat.value = OpenChat(null, null)
        assertEquals(listOf<String?>("Mara - 1"), characters.requestedChatFiles)
        chat.pageChat.value = OpenChat("Mara.png", "Mara - 1")
        assertTrue(card(vm) is MemoriesCard.Book)

        vm.onStart()
        assertEquals(listOf<ContinueChatEvent>(ContinueChatEvent.OpenChat("Mara - 2")), events)
    }

    @Test
    fun `a start waits for the chat to be open again`() = runTest(dispatcher) {
        val vm = written()
        characters.openGate = CompletableDeferred()
        chat.pageChat.value = null
        chat.pageChat.value = OpenChat(null, null)
        vm.onStart()
        assertTrue(newChats.starts.isEmpty())
        characters.openGate!!.complete(Unit)
        assertEquals(1, newChats.starts.size)
    }

    @Test
    fun `Start opens the chat first when the page turns out to have none open`() = runTest(dispatcher) {
        val vm = written()
        characters.openGate = CompletableDeferred()
        chat.pageChat.value = null
        vm.onStart()
        chat.pageChat.value = OpenChat(null, null)
        assertEquals(listOf<String?>("Mara - 1"), characters.requestedChatFiles)
        assertTrue(newChats.starts.isEmpty())
        characters.openGate!!.complete(Unit)
        assertEquals(1, newChats.starts.size)
    }

    @Test
    fun `after a failed start the chat is opened again if the page has none open`() = runTest(dispatcher) {
        newChats.gate = CompletableDeferred()
        newChats.result = NewChatResult.Failed(NewChatFailure.NoAnswer)
        val vm = written()
        vm.onStart()
        chat.pageChat.value = OpenChat(null, null)
        assertEquals(emptyList<String?>(), characters.requestedChatFiles)
        newChats.gate!!.complete(Unit)
        assertEquals(listOf<String?>("Mara - 1"), characters.requestedChatFiles)
        chat.pageChat.value = OpenChat("Mara.png", "Mara - 1")
        vm.onStart()
        assertEquals(listOf<String?>("Mara - 1"), characters.requestedChatFiles)
        assertEquals(2, newChats.starts.size)
    }

    @Test
    fun `a page that never comes back ends the start after 90 seconds`() = runTest(dispatcher) {
        val vm = written()
        chat.pageChat.value = null
        vm.onStart()
        advanceTimeBy(ContinueChatViewModel.START_LIMIT)
        runCurrent()
        assertEquals(NewChatFailure.NoAnswer, vm.uiState.value.failure?.failure)
        assertTrue(newChats.starts.isEmpty())
        assertEquals("Hello.", vm.uiState.value.text)
    }

    @Test
    fun `another character's chat in the page isn't closed or replaced`() = runTest(dispatcher) {
        viewModel()
        chat.pageChat.value = OpenChat("Pip.png", "Pip - 1")
        assertEquals(emptyList<String?>(), characters.requestedChatFiles)
    }
}
