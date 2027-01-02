package com.tiffles.travelingtavern.ui.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeChatSessionRepository
import com.tiffles.travelingtavern.domain.FakeLeaseRepository
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.FakePersonaRepository
import com.tiffles.travelingtavern.domain.FakeUnsentTextRepository
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.model.chats.ChatPlace
import com.tiffles.travelingtavern.domain.model.chats.StuckPage
import com.tiffles.travelingtavern.domain.persona
import com.tiffles.travelingtavern.domain.model.chats.ChatActionResult
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.LatestActionTap
import com.tiffles.travelingtavern.domain.model.chats.MessageAction
import com.tiffles.travelingtavern.domain.model.apiconnections.ModelBanner
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.lorebooks.DeletableLorebook
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.chats.SceneAction
import com.tiffles.travelingtavern.domain.model.chats.WrittenForMe
import com.tiffles.travelingtavern.domain.tappedMessage
import com.tiffles.travelingtavern.domain.usecase.chats.GetMessageActionsUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.cancel
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class ChatViewModelTest {

    private val repository = FakeCharacterRepository()
    private var chat = FakeChatSessionRepository()
    private val personas = FakePersonaRepository()
    private val lease = FakeLeaseRepository()
    private lateinit var savedState: SavedStateHandle
    private lateinit var viewModel: ChatViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val unsentTexts = FakeUnsentTextRepository()
    private val lorebooks = FakeLorebookRepository()

    private fun createViewModel(chatFile: String? = null, saved: Map<String, Any?> = emptyMap()) {
        savedState = SavedStateHandle(
            mapOf(
                Routes.FullScreen.Chat.ARG_CHARACTER_ID to "Tide Pods.png",
                Routes.FullScreen.Chat.ARG_CHAT_FILE to chatFile
            ) + saved
        )
        viewModel = ChatViewModel(savedState, repository, chat, GetMessageActionsUseCase(), personas, lease, unsentTexts, lorebooks)
    }

    private fun TestScope.collectState() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }

    private fun TestScope.collectEvents(): List<ChatEvent> {
        val events = mutableListOf<ChatEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.collect { events += it } }
        return events
    }

    /** A chat that's open and ready, with the state collected. */
    private fun TestScope.openReadyChat(chatFile: String? = null) {
        repository.characters.value = listOf(character("Tide Pods"))
        createViewModel(chatFile)
        collectState()
    }

    private fun ready() = viewModel.uiState.value as ChatUiState.Ready

    // -- Opening and following the chat

    @Test
    fun `opens the route's chat file in SillyTavern on entry and says Chat is showing`() {
        createViewModel(chatFile = "Tide Pods - 2026-11-19")
        assertEquals(listOf("Tide Pods.png"), repository.openedChats)
        assertEquals(listOf<String?>("Tide Pods - 2026-11-19"), repository.requestedChatFiles)
        assertTrue(repository.visibleNow)
    }

    // -- Never stuck: a page that never gets ready, and the page leaving this character

    private val ownChat = OpenChat("Tide Pods.png", "current")

    @Test
    fun `a page that never gets ready shows couldn't open, and Retry reloads the page and opens again`() = runTest {
        repository.pageGetsReady = false
        repository.characters.value = listOf(character("Tide Pods"))
        createViewModel()
        collectState()
        assertEquals(ChatUiState.OpenFailed(character("Tide Pods")), viewModel.uiState.value)

        repository.pageGetsReady = true
        viewModel.onRetryOpen()

        assertEquals(1, repository.retryCalls)
        assertEquals(2, repository.openedChats.size)
        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
    }

    @Test
    fun `when the page moves away from this chat, the chat is covered and opened again once`() = runTest {
        openReadyChat()
        chat.pageChat.value = ownChat
        viewModel.onScreenVisible(true)
        assertEquals(1, repository.openedChats.size)

        val gate = CompletableDeferred<Unit>()
        repository.openGate = gate
        chat.pageChat.value = OpenChat(null, null)
        assertTrue(viewModel.uiState.value is ChatUiState.Loading)
        chat.pageChat.value = OpenChat("Bob.png", "Bob - 1") // a second change while reopening: still one open
        assertEquals(2, repository.openedChats.size)

        chat.pageChat.value = ownChat // the reopen lands on this character
        gate.complete(Unit)
        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
        assertEquals(listOf<String?>(null, "current"), repository.requestedChatFiles)
    }

    // -- Another chat's reply generating: SillyTavern ignores the switch

    /** The page still shows Bob's chat, whose reply is generating, and won't confirm the switch. */
    private fun TestScope.openWhileBobsReplyGenerates() {
        repository.characters.value = listOf(character("Tide Pods"))
        chat.pageChat.value = OpenChat("Bob.png", "Bob - 1")
        chat.generating.value = true
        repository.openUnconfirmed = true
        createViewModel()
        collectState()
        viewModel.onScreenVisible(true)
    }

    @Test
    fun `an open ignored while another chat's reply generates keeps the page covered, and opens once the reply ends`() = runTest {
        openWhileBobsReplyGenerates()

        assertEquals(ChatUiState.WaitingForReply(character("Tide Pods")), viewModel.uiState.value)
        assertEquals(1, repository.openedChats.size)

        repository.openUnconfirmed = false
        chat.generating.value = false

        assertEquals(2, repository.openedChats.size)
        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
    }

    @Test
    fun `a reply that ends while the screen is away reopens once it's back`() = runTest {
        openWhileBobsReplyGenerates()
        viewModel.onScreenVisible(false)
        repository.openUnconfirmed = false

        chat.generating.value = false
        assertEquals(1, repository.openedChats.size)

        viewModel.onScreenVisible(true)
        assertEquals(2, repository.openedChats.size)
        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
    }

    @Test
    fun `a reply that ends during an open the page ignored is checked again when the open ends`() = runTest {
        openReadyChat()
        chat.pageChat.value = ownChat
        viewModel.onScreenVisible(true)

        val gate = CompletableDeferred<Unit>()
        repository.openGate = gate
        repository.openUnconfirmed = true
        chat.generating.value = true
        chat.pageChat.value = OpenChat("Bob.png", "Bob - 1") // the page moves away: a reopen starts
        assertEquals(2, repository.openedChats.size)

        chat.generating.value = false // the reply ends while the open still runs
        gate.complete(Unit)

        assertEquals(3, repository.openedChats.size)
    }

    @Test
    fun `a page reload while waiting reopens`() = runTest {
        openWhileBobsReplyGenerates()
        repository.openUnconfirmed = false

        chat.pageChat.value = null // the reload: no chat, and the page's generation state resets
        chat.generating.value = false

        assertEquals(2, repository.openedChats.size)
        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
    }

    @Test
    fun `while waiting for another chat's reply, Stop stops it`() = runTest {
        openWhileBobsReplyGenerates()

        viewModel.onStop()

        assertEquals(1, chat.stopCalls)
    }

    @Test
    fun `an open of another chat of this character while its reply generates covers the page, and opens once the reply ends`() = runTest {
        repository.characters.value = listOf(character("Tide Pods"))
        chat.pageChat.value = OpenChat("Tide Pods.png", "Tide Pods - A")
        chat.generating.value = true
        repository.openUnconfirmed = true
        createViewModel(chatFile = "Tide Pods - B")
        collectState()
        viewModel.onScreenVisible(true)

        assertEquals(ChatUiState.WaitingForReply(character("Tide Pods")), viewModel.uiState.value)
        assertEquals(1, repository.openedChats.size)

        repository.openUnconfirmed = false
        chat.generating.value = false

        assertEquals(listOf<String?>("Tide Pods - B", "Tide Pods - B"), repository.requestedChatFiles)
        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
    }

    @Test
    fun `while waiting on another chat of this character, the page reaching this chat reopens`() = runTest {
        repository.characters.value = listOf(character("Tide Pods"))
        chat.pageChat.value = OpenChat("Tide Pods.png", "Tide Pods - A")
        chat.generating.value = true
        repository.openUnconfirmed = true
        createViewModel(chatFile = "Tide Pods - B")
        collectState()
        viewModel.onScreenVisible(true)
        repository.openUnconfirmed = false

        chat.pageChat.value = OpenChat("Tide Pods.png", "Tide Pods - B")

        assertEquals(2, repository.openedChats.size)
        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
    }

    @Test
    fun `while waiting on another chat of this character, the page moving to a third chat of it keeps the cover`() = runTest {
        repository.characters.value = listOf(character("Tide Pods"))
        chat.pageChat.value = OpenChat("Tide Pods.png", "Tide Pods - A")
        chat.generating.value = true
        repository.openUnconfirmed = true
        createViewModel(chatFile = "Tide Pods - B")
        collectState()
        viewModel.onScreenVisible(true)

        chat.pageChat.value = OpenChat("Tide Pods.png", "Tide Pods - C")

        assertEquals(1, repository.openedChats.size)
        assertEquals(ChatUiState.WaitingForReply(character("Tide Pods")), viewModel.uiState.value)
    }

    @Test
    fun `an unconfirmed open of another chat of this character with no reply generating shows the page's chat`() = runTest {
        repository.characters.value = listOf(character("Tide Pods"))
        chat.pageChat.value = OpenChat("Tide Pods.png", "Tide Pods - A")
        repository.openUnconfirmed = true
        unsentTexts.keep(ChatRef("Tide Pods.png", "Tide Pods - A"), "For A")
        unsentTexts.keep(ChatRef("Tide Pods.png", "Tide Pods - B"), "For B")
        createViewModel(chatFile = "Tide Pods - B")
        collectState()

        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
        assertEquals("For A", viewModel.input) // Send goes to A
        chat.pageChat.value = OpenChat("Tide Pods.png", "Tide Pods - B")
        assertEquals("For B", viewModel.input)
    }

    @Test
    fun `an unconfirmed open shows the chat when the page already shows this character`() = runTest {
        repository.characters.value = listOf(character("Tide Pods"))
        chat.pageChat.value = ownChat
        repository.openUnconfirmed = true
        createViewModel()
        collectState()

        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
    }

    @Test
    fun `Retry first opens the chat again, and loads the page again only when that failed too`() = runTest {
        repository.characters.value = listOf(character("Tide Pods"))
        chat.pageChat.value = OpenChat("Bob.png", "Bob - 1")
        repository.openUnconfirmed = true
        createViewModel()
        collectState()

        viewModel.onRetryOpen()
        assertEquals(0, repository.retryCalls)
        assertEquals(2, repository.openedChats.size)
        viewModel.onRetryOpen()
        assertEquals(1, repository.retryCalls)
    }

    @Test
    fun `a chat before this one that can't be saved is only left when the user says so`() = runTest {
        repository.characters.value = listOf(character("Tide Pods"))
        chat.pageChat.value = OpenChat("Bob.png", "Bob - 1")
        repository.isOtherUnsaved = true
        createViewModel()
        collectState()
        val unsaved = ChatUiState.OpenFailed(character("Tide Pods"), isOtherUnsaved = true)
        assertEquals(unsaved, viewModel.uiState.value)

        viewModel.onScreenVisible(true)
        assertEquals("nothing opens by itself", 1, repository.openedChats.size)
        viewModel.onRetryOpen()
        assertEquals(unsaved, viewModel.uiState.value)
        assertEquals("the page, which has the messages, stays", 0, repository.retryCalls)

        viewModel.onOpenAnyway()
        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
    }

    @Test
    fun `a message SillyTavern never took goes back into the message box`() = runTest {
        openReadyChat("current")
        val events = collectEvents()
        viewModel.onInputChange("Hello?")
        viewModel.onSend()
        assertEquals("", viewModel.input)

        val own = ChatRef("Tide Pods.png", "current")
        unsentTexts.keep(own, "Hello?")
        chat.untakenMessages.emit(own)

        assertEquals("Hello?", viewModel.input)
        assertEquals(listOf<ChatEvent>(ChatEvent.NotSent), events)
    }

    @Test
    fun `when a new chat would lose unsaved messages, it isn't started and a message says so`() = runTest {
        openReadyChat("current")
        val events = collectEvents()
        chat.newChatResult = ChatActionResult.Unsaved
        viewModel.onStartNewChat()
        assertEquals(listOf<ChatEvent>(ChatEvent.NewChatUnsaved), events)
    }

    @Test
    fun `when a restart couldn't delete the old chat, a message says so`() = runTest {
        openReadyChat("current")
        val events = collectEvents()
        chat.newChatResult = ChatActionResult.OldChatLeft
        viewModel.onRestartChat()
        viewModel.onConfirm()
        assertEquals(listOf<ChatEvent>(ChatEvent.OldChatLeft), events)
    }

    @Test
    fun `an unconfirmed open with no reply generating shows couldn't open`() = runTest {
        repository.characters.value = listOf(character("Tide Pods"))
        chat.pageChat.value = OpenChat("Bob.png", "Bob - 1")
        repository.openUnconfirmed = true
        createViewModel()
        collectState()

        assertEquals(ChatUiState.OpenFailed(character("Tide Pods")), viewModel.uiState.value)
    }

    @Test
    fun `a failed open for a character SillyTavern doesn't have says it no longer exists`() = runTest {
        repository.characters.value = listOf(character("Bob"))
        repository.openUnconfirmed = true
        createViewModel()
        collectState()

        assertEquals(ChatUiState.NotFound, viewModel.uiState.value)
    }

    @Test
    fun `a failed open before the library is known isn't called not found`() = runTest {
        repository.openUnconfirmed = true
        createViewModel()
        collectState()
        assertEquals(ChatUiState.OpenFailed(null), viewModel.uiState.value)

        repository.characters.value = listOf(character("Tide Pods"))
        assertEquals(ChatUiState.OpenFailed(character("Tide Pods")), viewModel.uiState.value)
    }

    @Test
    fun `a character deleted while its chat is open says it no longer exists once the page moves`() = runTest {
        openReadyChat()
        chat.pageChat.value = ownChat
        viewModel.onScreenVisible(true)
        assertTrue(viewModel.uiState.value is ChatUiState.Ready)

        repository.characters.value = listOf(character("Bob"))
        repository.openUnconfirmed = true
        chat.pageChat.value = OpenChat(null, null)

        assertEquals(ChatUiState.NotFound, viewModel.uiState.value)
    }

    @Test
    fun `an opened chat whose character isn't listed yet keeps loading, never not found`() = runTest {
        repository.characters.value = listOf(character("Bob"))
        createViewModel()
        collectState()

        assertTrue(viewModel.uiState.value is ChatUiState.Loading)
    }

    @Test
    fun `sends, regenerates, message actions and new chats name this screen's character`() = runTest {
        openReadyChat()

        viewModel.onInputChange("Hi")
        viewModel.onSend()
        viewModel.onRegenerateReply()
        chat.messageTaps.tryEmit(tappedMessage())
        viewModel.onMessageAction(MessageAction.Hide)
        viewModel.onRestartChat()
        viewModel.onConfirm()

        assertEquals(List(4) { "Tide Pods.png" }, chat.actedFor)
    }

    @Test
    fun `restart deletes the chosen lorebook of this chat once the new chat started, and not after a failure`() = runTest {
        lorebooks.deletable = DeletableLorebook.Unused("Harbor", memories = 9, otherEntries = 0)
        openReadyChat(chatFile = "Tide Pods - 1")
        val events = collectEvents()

        chat.newChatResult = ChatActionResult.Failed
        viewModel.onRestartChat()
        viewModel.onDeleteLorebookChange(true)
        viewModel.onConfirm()
        assertTrue(lorebooks.deleted.isEmpty())

        chat.newChatResult = ChatActionResult.Done()
        viewModel.onRestartChat()
        viewModel.onConfirm()
        assertTrue(lorebooks.deleted.isEmpty())

        viewModel.onRestartChat()
        viewModel.onDeleteLorebookChange(true)
        viewModel.onConfirm()
        assertEquals(listOf("Harbor"), lorebooks.deleted)
        assertEquals(ChatRef("Tide Pods.png", "Tide Pods - 1"), lorebooks.deletableReads.last())
        assertEquals(listOf<ChatEvent>(ChatEvent.ActionFailed), events)
    }

    @Test
    fun `a send refused because the page shows another character puts the text back and says it didn't work`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.sendResult = ChatActionResult.Stale

        viewModel.onInputChange("Good morning!")
        viewModel.onSend()

        assertEquals("Good morning!", viewModel.input)
        assertEquals(listOf<ChatEvent>(ChatEvent.ActionFailed), events)
        assertTrue(chat.sent.isEmpty())
    }

    @Test
    fun `a page reload during an open is checked again when the open ends`() = runTest {
        openReadyChat()
        chat.pageChat.value = ownChat
        viewModel.onScreenVisible(true)

        val gate = CompletableDeferred<Unit>()
        repository.openGate = gate
        chat.pageChat.value = OpenChat(null, null)
        chat.pageChat.value = null // reloads while the open waits, so its request is lost
        chat.pageChat.value = OpenChat(null, null)
        assertEquals(2, repository.openedChats.size)

        repository.openGate = null
        gate.complete(Unit)

        assertEquals(3, repository.openedChats.size)
        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
    }

    @Test
    fun `a failed open reopens when the page later reports this character`() = runTest {
        repository.pageGetsReady = false
        repository.characters.value = listOf(character("Tide Pods"))
        createViewModel()
        collectState()
        viewModel.onScreenVisible(true)

        repository.pageGetsReady = true
        chat.pageChat.value = ownChat

        assertEquals(2, repository.openedChats.size)
        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
    }

    @Test
    fun `a page reload while on screen reopens the followed chat`() = runTest {
        openReadyChat(chatFile = "Tide Pods - 1")
        chat.pageChat.value = OpenChat("Tide Pods.png", "Tide Pods - 1")
        viewModel.onScreenVisible(true)

        chat.pageChat.value = null

        assertEquals(listOf<String?>("Tide Pods - 1", "Tide Pods - 1"), repository.requestedChatFiles)
    }

    @Test
    fun `the page staying on this character doesn't reopen`() = runTest {
        openReadyChat()
        chat.pageChat.value = ownChat
        viewModel.onScreenVisible(true)
        chat.pageChat.value = OpenChat("Tide Pods.png", "Tide Pods - new")

        assertEquals(1, repository.openedChats.size)
    }

    @Test
    fun `off screen nothing reopens, and coming back on screen checks the page`() = runTest {
        openReadyChat()
        chat.pageChat.value = ownChat
        viewModel.onScreenVisible(true)
        viewModel.onScreenVisible(false)

        chat.pageChat.value = OpenChat(null, null)
        assertEquals(1, repository.openedChats.size)

        viewModel.onScreenVisible(true)
        assertEquals(2, repository.openedChats.size)
    }

    @Test
    fun `a failed open waits while the page loads, then reopens once it reports another chat`() = runTest {
        repository.pageGetsReady = false
        repository.characters.value = listOf(character("Tide Pods"))
        createViewModel()
        collectState()
        viewModel.onScreenVisible(true)
        assertEquals(1, repository.openedChats.size)

        repository.pageGetsReady = true
        chat.pageChat.value = OpenChat(null, null)

        assertEquals(2, repository.openedChats.size)
        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
    }

    @Test
    fun `the chip follows the active persona`() = runTest {
        openReadyChat()
        assertNull(ready().persona)

        val mira = persona("1-Mira.png", isActive = true)
        personas.personas.value = listOf(persona("2-Rowan.png"), mira)
        assertEquals(mira, ready().persona)

        val rowan = persona("2-Rowan.png", isActive = true)
        personas.personas.value = listOf(rowan, persona("1-Mira.png"))
        assertEquals(rowan, ready().persona)
    }

    @Test
    fun `loading until SillyTavern has drawn the chat, then ready`() = runTest {
        val gate = CompletableDeferred<Unit>()
        repository.openGate = gate
        repository.characters.value = listOf(character("Bob"), character("Tide Pods"))
        createViewModel()
        collectState()

        assertEquals(ChatUiState.Loading(character("Tide Pods")), viewModel.uiState.value)

        gate.complete(Unit)
        assertEquals(ChatUiState.Ready(character("Tide Pods")), viewModel.uiState.value)
    }

    @Test
    fun `loading until the character is known, error when the page fails`() = runTest {
        createViewModel()
        collectState()
        assertEquals(ChatUiState.Loading(null), viewModel.uiState.value)

        repository.characters.value = listOf(character("Tide Pods"))
        assertEquals(ChatUiState.Ready(character("Tide Pods")), viewModel.uiState.value)

        repository.pageState.value = PageState.Error(PageError.Unreachable)
        assertEquals(ChatUiState.Error(PageError.Unreachable), viewModel.uiState.value)
    }

    @Test
    fun `follows the chat the page switches to, so a restore reopens it`() = runTest {
        openReadyChat(chatFile = "Tide Pods - original")

        chat.chatChanges.emit(OpenChat("Tide Pods.png", "Tide Pods - branch"))
        chat.chatChanges.emit(OpenChat("Bob.png", "Bob - other")) // another character: ignored

        assertEquals("Tide Pods - branch", viewModel.followedChatFile)
        assertEquals("Tide Pods - branch", savedState.get<String>(ChatViewModel.KEY_FOLLOWED_CHAT_FILE))
    }

    // -- The place in the chat

    private val currentChat = ChatRef("Tide Pods.png", "current")

    @Test
    fun `a chat opened from a list isn't scrolled to an earlier place`() = runTest {
        openReadyChat()

        assertEquals(listOf(ChatPlace(currentChat, null)), chat.followed)
    }

    @Test
    fun `after a page reload the chat goes back to the message that was read`() = runTest {
        openReadyChat()
        viewModel.onScreenVisible(true)
        chat.pageChat.value = ownChat
        chat.places.emit(ChatPlace(currentChat, "place 1"))
        chat.places.emit(ChatPlace(currentChat, "place 2"))
        chat.followed.clear()

        chat.pageChat.value = null

        assertEquals(listOf(ChatPlace(currentChat, "place 2")), chat.followed)
    }

    @Test
    fun `after process death the place is still known, but not in another chat`() = runTest {
        openReadyChat()
        chat.places.emit(ChatPlace(currentChat, "place 1"))
        val saved = savedState.keys().associateWith { savedState.get<Any?>(it) }

        chat = FakeChatSessionRepository()
        createViewModel(saved = saved)
        assertEquals(listOf(ChatPlace(currentChat, "place 1")), chat.followed)

        chat = FakeChatSessionRepository()
        createViewModel(saved = saved + ("followedChatFile" to "other"))
        assertEquals(listOf(ChatPlace(ChatRef("Tide Pods.png", "other"), null)), chat.followed)
    }

    @Test
    fun `the page isn't scrolled back to the end of the chat or to a place in another chat`() = runTest {
        openReadyChat()
        viewModel.onScreenVisible(true)
        chat.pageChat.value = ownChat
        chat.places.emit(ChatPlace(currentChat, "place 1"))
        chat.places.emit(ChatPlace(currentChat, null))
        chat.places.emit(ChatPlace(ChatRef("Tide Pods.png", "other"), "place 2"))
        chat.followed.clear()

        chat.pageChat.value = null

        assertEquals(listOf(ChatPlace(currentChat, null)), chat.followed)
    }

    @Test
    fun `after Android closed the app, the chat that was open last opens, not the one from the list`() {
        createViewModel(
            chatFile = "Tide Pods - original",
            saved = mapOf(ChatViewModel.KEY_FOLLOWED_CHAT_FILE to "Tide Pods - branch")
        )
        assertEquals(listOf<String?>("Tide Pods - branch"), repository.requestedChatFiles)
    }

    @Test
    fun `without a chat file the screen follows the chat SillyTavern opens`() {
        repository.currentChatFile = "Tide Pods - current"
        createViewModel()
        assertEquals("Tide Pods - current", viewModel.followedChatFile)
    }

    // -- Message actions

    @Test
    fun `a tap on the latest message opens the sheet without Regenerate or Continue`() = runTest {
        openReadyChat()

        chat.messageTaps.emit(tappedMessage())

        val sheet = ready().sheet!!
        assertEquals(
            listOf(MessageAction.Copy, MessageAction.Edit, MessageAction.Branch, MessageAction.Hide, MessageAction.Delete),
            sheet.actions
        )
        assertEquals(sheet.actions.toSet(), sheet.enabled)

        chat.messageTaps.emit(tappedMessage(isUser = true))
        assertFalse(MessageAction.Regenerate in ready().sheet!!.actions)
        assertFalse(MessageAction.Continue in ready().sheet!!.actions)
    }

    @Test
    fun `while generating only Copy is enabled and other actions don't run`() = runTest {
        openReadyChat()
        chat.generating.value = true

        chat.messageTaps.emit(tappedMessage())
        assertEquals(setOf(MessageAction.Copy), ready().sheet!!.enabled)

        viewModel.onMessageAction(MessageAction.Edit)
        assertTrue(chat.actions.isEmpty())
    }

    @Test
    fun `an action runs on the tapped message and closes the sheet`() = runTest {
        openReadyChat()
        chat.messageTaps.emit(tappedMessage(id = 5))

        viewModel.onMessageAction(MessageAction.Branch)

        assertEquals(listOf(Triple(5, tappedMessage(id = 5).sendDate, MessageAction.Branch)), chat.actions)
        assertNull(ready().sheet)
    }

    @Test
    fun `Delete asks first, then deletes`() = runTest {
        openReadyChat()
        chat.messageTaps.emit(tappedMessage())

        viewModel.onMessageAction(MessageAction.Delete)
        assertEquals(ChatConfirmation.DeleteMessage(tappedMessage()), ready().confirmation)
        assertTrue(chat.actions.isEmpty())

        viewModel.onConfirm()
        assertEquals(listOf(Triple(3, tappedMessage().sendDate, MessageAction.Delete)), chat.actions)
        assertNull(ready().confirmation)
    }

    @Test
    fun `Copy hands the text to the screen`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.actionResult = ChatActionResult.Done("Hello there")
        chat.messageTaps.emit(tappedMessage())

        viewModel.onMessageAction(MessageAction.Copy)

        assertEquals(listOf<ChatEvent>(ChatEvent.CopyText("Hello there")), events)
    }

    @Test
    fun `a stale message says so and re-reads the chat`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.actionResult = ChatActionResult.Stale
        chat.messageTaps.emit(tappedMessage())

        viewModel.onMessageAction(MessageAction.Hide)

        assertEquals(listOf<ChatEvent>(ChatEvent.MessageChanged), events)
        assertEquals(1, chat.reloadCalls)
    }

    // -- ⋮ menu

    @Test
    fun `Start new chat calls SillyTavern at once, Restart chat asks first`() = runTest {
        openReadyChat()

        viewModel.onStartNewChat()
        assertNull(ready().confirmation)
        assertEquals(listOf(false), chat.newChats)

        viewModel.onRestartChat()
        assertEquals(ChatConfirmation.RestartChat, ready().confirmation)
        viewModel.onConfirmationDismissed()
        assertTrue(chat.newChats == listOf(false))

        viewModel.onRestartChat()
        viewModel.onConfirm()
        assertEquals(listOf(false, true), chat.newChats)
    }

    @Test
    fun `the menu is disabled while generating`() = runTest {
        openReadyChat()
        chat.generating.value = true

        assertFalse(ready().menuEnabled)
        viewModel.onRestartChat()
        assertNull(ready().confirmation)
    }

    // -- Input bar

    @Test
    fun `Send is disabled while empty, sends the text and clears the field`() = runTest {
        openReadyChat()
        assertFalse(ready().canSend(viewModel.input))

        viewModel.onInputChange("Good morning!")
        assertTrue(ready().canSend(viewModel.input))

        viewModel.onSend()
        assertEquals(listOf("Good morning!"), chat.sent)
        assertEquals("", viewModel.input)
    }

    @Test
    fun `a send refused by the session lease puts the text back`() = runTest {
        openReadyChat()
        chat.sendResult = ChatActionResult.Failed

        viewModel.onInputChange("Good morning!")
        viewModel.onSend()

        assertEquals(emptyList<String>(), chat.sent)
        assertEquals("Good morning!", viewModel.input)
        // Nothing was sent, so there is nothing to put back later either.
        assertEquals(ReplyNotStartedNotice.TryAgain, noticeShown())
    }

    @Test
    fun `a send with no answer in time leaves the field empty and shows nothing`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.sendResult = ChatActionResult.TimedOut

        viewModel.onInputChange("Good morning!")
        viewModel.onSend()

        assertEquals("", viewModel.input)
        assertTrue(events.isEmpty())
        assertEquals(1, chat.sendCalls)
        // It may have been sent: a notice afterwards still treats the message as saved.
        assertEquals(ReplyNotStartedNotice.MessageSaved("Good morning!"), noticeShown())
    }

    @Test
    fun `a send with no model connected keeps the text, says so and never sends it again`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.sendResult = ChatActionResult.NotConnected

        viewModel.onInputChange("Good morning!")
        viewModel.onSend()

        assertEquals("Good morning!", viewModel.input)
        assertEquals(listOf<ChatEvent>(ChatEvent.NotConnected), events)
        assertEquals(1, chat.sendCalls)
        assertTrue(chat.sent.isEmpty())
        assertEquals(ReplyNotStartedNotice.TryAgain, noticeShown())
    }

    @Test
    fun `Send while SillyTavern is still finishing a reply keeps the text and says so`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.sendResult = ChatActionResult.Busy

        viewModel.onInputChange("Good morning!")
        viewModel.onSend()

        assertEquals("Good morning!", viewModel.input)
        assertEquals(listOf<ChatEvent>(ChatEvent.SendBusy), events)
        assertEquals(1, chat.sendCalls)
        assertTrue(chat.sent.isEmpty())
    }

    @Test
    fun `Send, Write for me and Start new chat while the chat is still loading say so, and the text stays`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.sendResult = ChatActionResult.Loading
        chat.impersonateResult = ChatActionResult.Loading
        chat.newChatResult = ChatActionResult.Loading

        viewModel.onInputChange("Good morning!")
        viewModel.onSend()
        viewModel.onWriteForMe()
        viewModel.onStartNewChat()

        assertEquals("Good morning!", viewModel.input)
        assertEquals(listOf<ChatEvent>(ChatEvent.SendLoading, ChatEvent.ChatLoading, ChatEvent.ChatLoading), events)
        assertTrue(chat.sent.isEmpty())
    }

    @Test
    fun `Send and Write for me in a chat that couldn't be loaded say so, and the text stays`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.sendResult = ChatActionResult.NotLoaded
        chat.impersonateResult = ChatActionResult.NotLoaded

        viewModel.onInputChange("Good morning!")
        viewModel.onSend()
        viewModel.onWriteForMe()

        assertEquals("Good morning!", viewModel.input)
        assertEquals(listOf<ChatEvent>(ChatEvent.SendNotLoaded, ChatEvent.ChatNotLoaded), events)
    }

    private val here = ChatRef("Tide Pods.png", "Tide Pods - 1")
    private val there = ChatRef("Tide Pods.png", "Tide Pods - 2")

    @Test
    fun `unsent text comes back in its own chat only, until it is sent or cleared`() = runTest {
        openReadyChat(here.chatFile)
        viewModel.onInputChange("Good morn")
        openReadyChat(there.chatFile)
        assertEquals("", viewModel.input)
        viewModel.onInputChange("Other")
        openReadyChat(here.chatFile)
        assertEquals("Good morn", viewModel.input)

        viewModel.onSend()
        assertEquals("", viewModel.input)
        assertEquals(mapOf(there to "Other"), unsentTexts.texts)
        openReadyChat(there.chatFile)
        viewModel.onInputChange("")
        assertTrue(unsentTexts.texts.isEmpty())
    }

    @Test
    fun `switching to another chat of the character swaps the unsent text, and a new chat starts empty`() = runTest {
        openReadyChat(here.chatFile)
        viewModel.onInputChange("Good morn")
        chat.chatChanges.emit(OpenChat(there.characterId, there.chatFile))
        assertEquals("", viewModel.input)
        chat.chatChanges.emit(OpenChat(here.characterId, here.chatFile))
        assertEquals("Good morn", viewModel.input)
    }

    @Test
    fun `a chat opened without a file name gets its unsent text once the page names the file`() = runTest {
        unsentTexts.keep(here, "Good morn")
        repository.currentChatFile = null
        openReadyChat()
        assertEquals("", viewModel.input)
        chat.pageChat.value = OpenChat(here.characterId, here.chatFile)
        assertEquals("Good morn", viewModel.input)
    }

    @Test
    fun `what is typed while a chat opens goes on from its kept text, and is kept too`() = runTest {
        unsentTexts.keep(here, "Good morn")
        repository.openGate = CompletableDeferred()
        openReadyChat(here.chatFile)
        assertEquals("Good morn", viewModel.input)
        viewModel.onInputChange("Good morning")
        assertEquals(mapOf(here to "Good morning"), unsentTexts.texts)
        repository.openGate!!.complete(Unit)
        assertEquals("Good morning", viewModel.input)
    }

    @Test
    fun `what is typed before the chat's file is known comes after the kept text`() = runTest {
        unsentTexts.keep(here, "Good morn")
        repository.currentChatFile = null
        openReadyChat()
        viewModel.onInputChange("Hi")
        chat.pageChat.value = OpenChat(here.characterId, here.chatFile)
        assertEquals("Good morn\nHi", viewModel.input)
        assertEquals(mapOf(here to "Good morn\nHi"), unsentTexts.texts)
    }

    @Test
    fun `Write for me's text from the previous chat isn't put into the chat that waits to open`() = runTest {
        unsentTexts.keep(here, "Good morn")
        repository.characters.value = listOf(character("Tide Pods"))
        chat.pageChat.value = OpenChat("Bob.png", "Bob - 1")
        chat.generating.value = true
        repository.openUnconfirmed = true
        createViewModel(here.chatFile)
        collectState()
        viewModel.onScreenVisible(true)
        assertEquals(ChatUiState.WaitingForReply(character("Tide Pods")), viewModel.uiState.value)

        chat.impersonations.emit(WrittenForMe(ChatRef("Bob.png", "Bob - 1"), "Bob's text"))
        repository.openUnconfirmed = false
        chat.generating.value = false

        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
        assertEquals("Good morn", viewModel.input)
        assertEquals(mapOf(here to "Good morn", ChatRef("Bob.png", "Bob - 1") to "Bob's text"), unsentTexts.texts)
    }

    @Test
    fun `Write for me waits until the chat is open, and asks for this character's chat`() = runTest {
        repository.openGate = CompletableDeferred()
        openReadyChat(here.chatFile)
        viewModel.onWriteForMe()
        assertEquals(0, chat.impersonateCalls)

        repository.openGate!!.complete(Unit)
        viewModel.onWriteForMe()
        assertEquals(1, chat.impersonateCalls)
        assertEquals(listOf(here.characterId), chat.actedFor)
    }

    @Test
    fun `Write for me's text that arrives while its chat opens again goes after what is typed`() = runTest {
        openReadyChat(here.chatFile)
        chat.pageChat.value = OpenChat(here.characterId, here.chatFile)
        viewModel.onScreenVisible(true)
        viewModel.onWriteForMe()
        repository.openGate = CompletableDeferred()
        chat.pageChat.value = OpenChat(null, null)
        assertTrue(viewModel.uiState.value is ChatUiState.Loading)

        viewModel.onInputChange("Hold on")
        chat.impersonations.emit(WrittenForMe(here, "I wave back."))
        assertEquals("Hold on\nI wave back.", viewModel.input)

        chat.pageChat.value = OpenChat(here.characterId, here.chatFile)
        repository.openGate!!.complete(Unit)
        assertTrue(viewModel.uiState.value is ChatUiState.Ready)
        assertEquals("Hold on\nI wave back.", viewModel.input)
        assertEquals(mapOf(here to "Hold on\nI wave back."), unsentTexts.texts)
    }

    @Test
    fun `Write for me stopped before its first word leaves the typed text alone`() = runTest {
        openReadyChat(here.chatFile)
        viewModel.onInputChange("wave")
        viewModel.onWriteForMe()
        chat.impersonations.emit(WrittenForMe(here, ""))
        assertEquals("wave", viewModel.input)
        assertEquals(mapOf(here to "wave"), unsentTexts.texts)
    }

    @Test
    fun `Write for me says so when the page shows another character`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.impersonateResult = ChatActionResult.Stale
        viewModel.onWriteForMe()
        assertEquals(listOf<ChatEvent>(ChatEvent.ActionFailed), events)
    }

    @Test
    fun `what is typed while a message is on its way stays, whether the message left or not`() = runTest {
        listOf(ChatActionResult.Done(), ChatActionResult.NotSent).forEach { result ->
            chat = FakeChatSessionRepository().apply { sendSuspends = true; sendResult = result }
            openReadyChat(here.chatFile)
            viewModel.onInputChange("Good morning!")
            viewModel.onSend()
            viewModel.onInputChange("Something else")
            chat.releaseSend()
            assertEquals("Something else", viewModel.input)
            assertEquals(mapOf(here to "Something else"), unsentTexts.texts)
        }
    }

    @Test
    fun `Write for me's text for another chat of this character is kept for that chat`() = runTest {
        openReadyChat(here.chatFile)
        viewModel.onInputChange("Good morn")
        chat.impersonations.emit(WrittenForMe(there, "I wave back."))
        assertEquals("Good morn", viewModel.input)
        assertEquals(mapOf(here to "Good morn", there to "I wave back."), unsentTexts.texts)
    }

    @Test
    fun `a send that ran out of time before the page had it comes back and says so`() = runTest {
        openReadyChat(here.chatFile)
        val events = collectEvents()
        chat.sendResult = ChatActionResult.NotSent
        viewModel.onInputChange("Good morning!")
        viewModel.onSend()

        assertEquals("Good morning!", viewModel.input)
        assertEquals(mapOf(here to "Good morning!"), unsentTexts.texts)
        assertEquals(listOf<ChatEvent>(ChatEvent.NotSent), events)
        assertEquals(1, chat.sendCalls)
        assertEquals(ReplyNotStartedNotice.TryAgain, noticeShown())

        // Never into another chat.
        chat.sendSuspends = true
        viewModel.onSend()
        chat.chatChanges.emit(OpenChat(there.characterId, there.chatFile))
        chat.releaseSend()
        assertEquals("", viewModel.input)
        assertEquals(mapOf(here to "Good morning!"), unsentTexts.texts)
    }

    @Test
    fun `leaving right after Send keeps the text unless it was on its way`() = runTest {
        openReadyChat(here.chatFile)
        chat.sendSuspends = true
        viewModel.onInputChange("Good morning!")
        viewModel.onSend()
        viewModel.viewModelScope.cancel()
        assertEquals(mapOf(here to "Good morning!"), unsentTexts.texts)

        chat.sendSuspends = false
        chat.sendAnswerSuspends = true
        openReadyChat(here.chatFile)
        viewModel.onSend()
        viewModel.viewModelScope.cancel()
        assertTrue(unsentTexts.texts.isEmpty())
    }

    @Test
    fun `a refused send puts the text back for the chat it was typed in`() = runTest {
        openReadyChat(here.chatFile)
        chat.sendResult = ChatActionResult.Busy
        chat.sendSuspends = true
        viewModel.onInputChange("Good morning!")
        viewModel.onSend()
        chat.chatChanges.emit(OpenChat(there.characterId, there.chatFile))
        chat.releaseSend()

        assertEquals("", viewModel.input)
        assertEquals(mapOf(here to "Good morning!"), unsentTexts.texts)
    }

    @Test
    fun `Restart chat takes the deleted chat's text along, Start new chat leaves it`() = runTest {
        openReadyChat(here.chatFile)
        viewModel.onInputChange("Good morn")
        viewModel.onStartNewChat()
        assertEquals(mapOf(here to "Good morn"), unsentTexts.texts)
        viewModel.onRestartChat()
        viewModel.onConfirm()
        assertTrue(unsentTexts.texts.isEmpty())
    }

    @Test
    fun `a busy send never puts the text over new typing`() = runTest {
        openReadyChat()
        chat.sendResult = ChatActionResult.Busy
        chat.sendSuspends = true
        viewModel.onInputChange("Good morning!")
        viewModel.onSend()

        viewModel.onInputChange("Something else")
        chat.releaseSend()

        assertEquals("Something else", viewModel.input)
    }

    @Test
    fun `a not-connected send never puts the text over new typing`() = runTest {
        openReadyChat()
        chat.sendResult = ChatActionResult.NotConnected
        chat.sendSuspends = true
        viewModel.onInputChange("Good morning!")
        viewModel.onSend()

        viewModel.onInputChange("Something else")
        chat.releaseSend()

        assertEquals("Something else", viewModel.input)
    }

    @Test
    fun `Write for me with no model connected says so`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.impersonateResult = ChatActionResult.NotConnected

        viewModel.onWriteForMe()

        assertEquals(1, chat.impersonateCalls)
        assertEquals(listOf<ChatEvent>(ChatEvent.NotConnected), events)
    }

    // -- Regenerate and Continue under the latest message

    @Test
    fun `an icon tap runs that action on the message's index and date`() = runTest {
        openReadyChat()

        chat.latestActionTaps.emit(LatestActionTap(7, "d7", MessageAction.Regenerate))
        generationRuns()
        chat.latestActionTaps.emit(LatestActionTap(8, "d8", MessageAction.Continue))

        assertEquals(
            listOf(Triple(7, "d7", MessageAction.Regenerate), Triple(8, "d8", MessageAction.Continue)),
            chat.actions
        )
    }

    @Test
    fun `Regenerate and Continue with no model connected say so, without retrying`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.actionResult = ChatActionResult.NotConnected

        chat.latestActionTaps.emit(LatestActionTap(7, "d7", MessageAction.Regenerate))
        chat.latestActionTaps.emit(LatestActionTap(7, "d7", MessageAction.Continue))

        assertEquals(listOf(MessageAction.Regenerate, MessageAction.Continue), chat.actions.map { it.third })
        assertEquals(listOf<ChatEvent>(ChatEvent.NotConnected, ChatEvent.NotConnected), events)
        assertEquals(0, chat.reloadCalls)
    }

    @Test
    fun `Regenerate and Continue while SillyTavern is still finishing the last reply say so`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.actionResult = ChatActionResult.Busy

        chat.latestActionTaps.emit(LatestActionTap(7, "d7", MessageAction.Regenerate))
        chat.latestActionTaps.emit(LatestActionTap(7, "d7", MessageAction.Continue))

        assertEquals(listOf(MessageAction.Regenerate, MessageAction.Continue), chat.actions.map { it.third })
        assertEquals(listOf<ChatEvent>(ChatEvent.ReplyBusy, ChatEvent.ReplyBusy), events)
    }

    @Test
    fun `another message action answered busy still says it didn't work`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.actionResult = ChatActionResult.Busy

        chat.messageTaps.tryEmit(tappedMessage())
        viewModel.onMessageAction(MessageAction.Hide)

        assertEquals(listOf<ChatEvent>(ChatEvent.ActionFailed), events)
    }

    @Test
    fun `an icon tap on a changed message says so and re-reads the chat`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.actionResult = ChatActionResult.Stale

        chat.latestActionTaps.emit(LatestActionTap(7, "d7", MessageAction.Regenerate))

        assertEquals(listOf<ChatEvent>(ChatEvent.MessageChanged), events)
        assertEquals(1, chat.reloadCalls)
    }

    /** SillyTavern starts generating, then finishes. */
    private fun generationRuns() {
        chat.generating.value = true
        chat.generating.value = false
    }

    @Test
    fun `further icon taps are ignored until the first is answered and its generation starts`() = runTest {
        openReadyChat()
        chat.actionSuspends = true
        val tap = LatestActionTap(7, "d7", MessageAction.Regenerate)

        chat.latestActionTaps.emit(tap)
        chat.latestActionTaps.emit(tap)
        chat.latestActionTaps.emit(LatestActionTap(7, "d7", MessageAction.Continue))
        assertEquals(1, chat.actions.size)

        chat.releaseAction()
        chat.latestActionTaps.emit(tap)
        assertEquals(1, chat.actions.size)

        chat.generating.value = true
        chat.latestActionTaps.emit(tap)
        assertEquals(1, chat.actions.size)

        chat.generating.value = false
        chat.latestActionTaps.emit(tap)
        assertEquals(2, chat.actions.size)
    }

    @Test
    fun `an ok answer whose generation never starts frees the icons after a while`() = runTest {
        openReadyChat()
        val tap = LatestActionTap(7, "d7", MessageAction.Continue)

        chat.latestActionTaps.emit(tap)
        testScheduler.advanceTimeBy(ChatViewModel.GENERATION_START_WAIT - 1.milliseconds)
        chat.latestActionTaps.emit(tap)
        assertEquals(1, chat.actions.size)

        testScheduler.advanceTimeBy(2)
        chat.latestActionTaps.emit(tap)
        assertEquals(2, chat.actions.size)
    }

    @Test
    fun `an answer that isn't ok frees the icons at once`() = runTest {
        openReadyChat()
        chat.actionResult = ChatActionResult.Failed
        val tap = LatestActionTap(7, "d7", MessageAction.Regenerate)

        chat.latestActionTaps.emit(tap)
        chat.latestActionTaps.emit(tap)

        assertEquals(2, chat.actions.size)
    }

    @Test
    fun `icon taps do nothing while generating or before the chat is open`() = runTest {
        repository.characters.value = listOf(character("Tide Pods"))
        repository.openGate = CompletableDeferred()
        createViewModel()
        chat.latestActionTaps.emit(LatestActionTap(7, "d7", MessageAction.Regenerate))
        assertTrue(chat.actions.isEmpty())

        repository.openGate!!.complete(Unit)
        chat.generating.value = true
        chat.latestActionTaps.emit(LatestActionTap(7, "d7", MessageAction.Continue))
        assertTrue(chat.actions.isEmpty())
    }

    // -- Stir things up and Their side

    /** Ready, with the page on this chat file. */
    private suspend fun TestScope.openSceneChat() {
        openReadyChat()
        chat.chatChanges.emit(OpenChat("Tide Pods.png", "Tide Pods - 2"))
    }

    private val sceneChat = ChatRef("Tide Pods.png", "Tide Pods - 2")

    @Test
    fun `each scene action starts one reply in the chat the screen shows, keeping the typed text`() = runTest {
        openSceneChat()
        val events = collectEvents()
        viewModel.onInputChange("half a thought")

        viewModel.onSceneAction(SceneAction.StirThingsUp)
        generationRuns()
        viewModel.onSceneAction(SceneAction.TheirSide)

        assertEquals(listOf(sceneChat to SceneAction.StirThingsUp, sceneChat to SceneAction.TheirSide), chat.sceneActions)
        assertEquals("half a thought", viewModel.input)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `a second scene tap does nothing until the first reply starts, also from an icon`() = runTest {
        openSceneChat()
        chat.actionSuspends = true

        viewModel.onSceneAction(SceneAction.TheirSide)
        viewModel.onSceneAction(SceneAction.TheirSide)
        chat.releaseAction()
        viewModel.onSceneAction(SceneAction.StirThingsUp)
        chat.latestActionTaps.emit(LatestActionTap(7, "d7", MessageAction.Regenerate))
        assertEquals(1, chat.sceneActions.size)
        assertTrue(chat.actions.isEmpty())

        testScheduler.advanceTimeBy(ChatViewModel.GENERATION_START_WAIT + 1.milliseconds)
        viewModel.onSceneAction(SceneAction.StirThingsUp)
        assertEquals(2, chat.sceneActions.size)
    }

    @Test
    fun `a scene action that didn't start says why once, and is never tried again`() = runTest {
        openSceneChat()
        val events = collectEvents()
        val answers = listOf(
            ChatActionResult.Busy to ChatEvent.ReplyBusy,
            ChatActionResult.Loading to ChatEvent.ChatLoading,
            ChatActionResult.NotLoaded to ChatEvent.ChatNotLoaded,
            ChatActionResult.NotConnected to ChatEvent.NotConnected,
            ChatActionResult.TimedOut to ChatEvent.ActionFailed,
            ChatActionResult.Failed to ChatEvent.ActionFailed,
            ChatActionResult.Stale to ChatEvent.MessageChanged
        )

        answers.forEach { (answer, _) ->
            chat.actionResult = answer
            viewModel.onSceneAction(SceneAction.TheirSide)
        }

        assertEquals(answers.map { it.second }, events)
        assertEquals(answers.size, chat.sceneActions.size)
        assertEquals(1, chat.reloadCalls)
    }

    @Test
    fun `the voice sheet opens only when the page says that a reply could be asked for`() = runTest {
        openSceneChat()
        val events = collectEvents()
        viewModel.onScreenVisible(true)
        var opened = 0
        viewModel.beforeVoiceNote { opened++ }
        assertEquals(1, opened)
        assertEquals(listOf(sceneChat to SceneAction.VoiceNote), chat.sceneChecks)

        listOf(ChatActionResult.Busy to ChatEvent.ReplyBusy, ChatActionResult.NotConnected to ChatEvent.NotConnected).forEach { (answer, event) ->
            chat.canWriteResult = answer
            viewModel.beforeVoiceNote { opened++ }
            assertEquals(event, events.last())
        }
        assertEquals(1, opened)

        chat.canWriteResult = ChatActionResult.Done()
        chat.actionSuspends = true
        viewModel.beforeVoiceNote { opened++ }
        viewModel.beforeVoiceNote { opened++ }
        chat.releaseAction()
        assertEquals("a second tap waits for the first", 2, opened)
        assertTrue("nothing was asked for", chat.sceneActions.isEmpty())
    }

    @Test
    fun `the voice sheet stays closed when Chat was left before the page answered`() = runTest {
        openSceneChat()
        val events = collectEvents()
        viewModel.onScreenVisible(true)
        chat.actionSuspends = true
        var opened = 0
        viewModel.beforeVoiceNote { opened++ }
        viewModel.onScreenVisible(false)
        chat.releaseAction()
        assertEquals(1, chat.sceneChecks.size)
        assertEquals(0, opened)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `the voice sheet stays closed when another chat opened before the page answered`() = runTest {
        openSceneChat()
        val events = collectEvents()
        viewModel.onScreenVisible(true)
        chat.actionSuspends = true
        var opened = 0
        viewModel.beforeVoiceNote { opened++ }
        chat.chatChanges.emit(OpenChat("Tide Pods.png", "Tide Pods - 3"))
        chat.releaseAction()
        assertEquals(1, chat.sceneChecks.size)
        assertEquals(0, opened)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `Write for me while a scene reply is starting says that SillyTavern is busy`() = runTest {
        openSceneChat()
        val events = collectEvents()
        chat.impersonateResult = ChatActionResult.Busy

        viewModel.onWriteForMe()

        assertEquals(listOf<ChatEvent>(ChatEvent.ReplyBusy), events)
    }

    @Test
    fun `a Scene reply that couldn't start says Try again, without Regenerate or text put back`() = runTest {
        openSceneChat()
        val notices = mutableListOf<ReplyNotStartedNotice>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.replyNotStarted.collect { notices += it } }

        viewModel.onSceneAction(SceneAction.StirThingsUp)
        lease.replyNotStarted.emit(Unit)

        assertEquals(listOf<ReplyNotStartedNotice>(ReplyNotStartedNotice.TryAgain), notices)
        assertEquals("", viewModel.input)
    }

    @Test
    fun `a voice note whose reply couldn't start offers Regenerate, and the typed text stays`() = runTest {
        openReadyChat()
        val notices = mutableListOf<ReplyNotStartedNotice>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.replyNotStarted.collect { notices += it } }
        viewModel.onInputChange("half a thought")

        viewModel.onVoiceNoteSent()
        lease.replyNotStarted.emit(Unit)

        assertEquals(listOf<ReplyNotStartedNotice>(ReplyNotStartedNotice.MessageSaved(null)), notices)
        assertEquals("half a thought", viewModel.input)
    }

    @Test
    fun `the snackbar's Regenerate with no model connected says so and keeps the put-back text`() = runTest {
        openReadyChat()
        val events = collectEvents()
        sendThatCouldNotStart("Good morning!")
        chat.regenerateReplyResult = ChatActionResult.NotConnected

        viewModel.onRegenerateReply()

        assertEquals(1, chat.regenerateReplyCalls)
        assertEquals("Good morning!", viewModel.input)
        assertEquals(listOf<ChatEvent>(ChatEvent.NotConnected), events)
    }

    @Test
    fun `an open editor shows, and Save and Cancel go to the page`() = runTest {
        openReadyChat()
        assertFalse(ready().isEditing)
        chat.isEditing.value = true
        assertTrue(ready().isEditing)

        viewModel.onFinishEdit(save = true)
        viewModel.onFinishEdit(save = false)

        assertEquals(listOf(true, false), chat.finishedEdits)
    }

    @Test
    fun `an edit that can't be saved yet says so`() = runTest {
        openReadyChat()
        val events = collectEvents()
        chat.actionResult = ChatActionResult.Loading

        viewModel.onFinishEdit(save = true)

        assertEquals(listOf<ChatEvent>(ChatEvent.ChatLoading), events)
    }

    @Test
    fun `while generating Send is disabled and Stop stops`() = runTest {
        openReadyChat()
        viewModel.onInputChange("Wait")
        chat.generating.value = true

        assertTrue(ready().generating)
        assertFalse(ready().canSend(viewModel.input))
        viewModel.onSend()
        viewModel.onWriteForMe()
        viewModel.onStop()

        assertTrue(chat.sent.isEmpty())
        assertEquals(0, chat.impersonateCalls)
        assertEquals(1, chat.stopCalls)
    }

    @Test
    fun `Write for me fills an empty field with impersonate's text`() = runTest {
        openReadyChat(here.chatFile)

        viewModel.onWriteForMe()
        chat.impersonations.emit(WrittenForMe(here, "I wave back."))

        assertEquals(1, chat.impersonateCalls)
        assertEquals("I wave back.", viewModel.input)
    }

    @Test
    fun `Write for me adds its text after what is typed, even what was typed meanwhile`() = runTest {
        openReadyChat(here.chatFile)
        viewModel.onInputChange("Good")

        viewModel.onWriteForMe()
        viewModel.onInputChange("Good morning!")
        chat.impersonations.emit(WrittenForMe(here, "I wave back."))

        assertEquals("Good morning!\nI wave back.", viewModel.input)
        assertEquals(mapOf(here to "Good morning!\nI wave back."), unsentTexts.texts)
    }

    @Test
    fun `the model banner shows in a ready chat and follows the repository`() = runTest {
        openReadyChat()
        assertNull((viewModel.uiState.value as ChatUiState.Ready).modelBanner)

        lease.modelBanner.value = ModelBanner()
        assertEquals(ModelBanner(), (viewModel.uiState.value as ChatUiState.Ready).modelBanner)

        lease.modelBanner.value = null
        assertNull((viewModel.uiState.value as ChatUiState.Ready).modelBanner)
    }

    @Test
    fun `the stuck banner shows in a ready chat and follows the repository`() = runTest {
        openReadyChat()
        assertNull(ready().stuckPage)

        chat.stuckPage.value = StuckPage.ReplySave
        assertEquals(StuckPage.ReplySave, ready().stuckPage)

        chat.stuckPage.value = null
        assertNull(ready().stuckPage)
    }

    @Test
    fun `the stuck banner's Refresh reloads the page only when tapped`() = runTest {
        openReadyChat()
        chat.stuckPage.value = StuckPage.ReplySave
        assertTrue(lease.leaseCalls.isEmpty())

        viewModel.onRefreshStuckPage()

        assertEquals(listOf("refresh"), lease.leaseCalls)
    }

    @Test
    fun `Connect asks SillyTavern to connect`() = runTest {
        openReadyChat()

        viewModel.onConnectModel()

        assertEquals(1, lease.connectCalls)
    }

    // -- A reply that couldn't start

    /** A notice arrives while the screen is collecting; returns what it showed (and tells the ViewModel, as the screen does). */
    private fun TestScope.noticeShown(): ReplyNotStartedNotice {
        val seen = mutableListOf<ReplyNotStartedNotice>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.replyNotStarted.collect { seen += it } }
        lease.replyNotStarted.tryEmit(Unit)
        job.cancel()
        return seen.single().also { viewModel.onReplyNotStartedShown(it) }
    }

    /** A send whose reply couldn't start: SillyTavern shows Stop briefly, the notice arrives, Stop goes. */
    private fun TestScope.sendThatCouldNotStart(text: String = "Good morning!"): ReplyNotStartedNotice {
        viewModel.onInputChange(text)
        viewModel.onSend()
        chat.generating.value = true
        val notice = noticeShown()
        chat.generating.value = false
        return notice
    }

    @Test
    fun `after a send that couldn't start, the text comes back and the snackbar offers Regenerate`() = runTest {
        openReadyChat()

        assertEquals(ReplyNotStartedNotice.MessageSaved("Good morning!"), sendThatCouldNotStart())
        assertEquals("Good morning!", viewModel.input)
    }

    @Test
    fun `the text never goes over new typing`() = runTest {
        openReadyChat()
        viewModel.onInputChange("Good morning!")
        viewModel.onSend()
        viewModel.onInputChange("Something else")

        assertEquals(ReplyNotStartedNotice.MessageSaved("Good morning!"), noticeShown())
        assertEquals("Something else", viewModel.input)
    }

    @Test
    fun `when nobody sees the notice that a reply didn't start, the text isn't put back`() = runTest {
        openReadyChat()
        viewModel.onInputChange("Good morning!")
        viewModel.onSend()

        lease.replyNotStarted.tryEmit(Unit)

        assertEquals("", viewModel.input)
        assertEquals(ReplyNotStartedNotice.MessageSaved(text = null), noticeShown())
    }

    @Test
    fun `after the reply came, a later notice says Try again and leaves the field alone`() = runTest {
        openReadyChat()
        viewModel.onInputChange("Good morning!")
        viewModel.onSend()
        chat.generating.value = true
        chat.generating.value = false

        assertEquals(ReplyNotStartedNotice.TryAgain, noticeShown())
        assertEquals("", viewModel.input)
    }

    @Test
    fun `after a notice without a message, a reply that came still counts as the end of the next message`() = runTest {
        openReadyChat()
        assertEquals(ReplyNotStartedNotice.TryAgain, noticeShown())
        viewModel.onInputChange("Good morning!")
        viewModel.onSend()
        chat.generating.value = true
        chat.generating.value = false

        assertEquals(ReplyNotStartedNotice.TryAgain, noticeShown())
        assertEquals("", viewModel.input)
    }

    @Test
    fun `Regenerate asks SillyTavern once and clears the put-back text`() = runTest {
        openReadyChat()
        sendThatCouldNotStart()

        viewModel.onRegenerateReply()

        assertEquals(1, chat.regenerateReplyCalls)
        assertEquals(listOf("Good morning!"), chat.sent)
        assertEquals("", viewModel.input)
    }

    @Test
    fun `Regenerate keeps text the user changed`() = runTest {
        openReadyChat()
        sendThatCouldNotStart()
        viewModel.onInputChange("Good morning! Edited")

        viewModel.onRegenerateReply()

        assertEquals("Good morning! Edited", viewModel.input)
    }

    @Test
    fun `a Regenerate that couldn't start again still offers Regenerate, without text`() = runTest {
        openReadyChat()
        sendThatCouldNotStart()
        viewModel.onRegenerateReply()

        assertEquals(ReplyNotStartedNotice.MessageSaved(text = null), noticeShown())
        assertEquals("", viewModel.input)
    }

    @Test
    fun `Regenerate when the last message isn't the user's says so and re-reads the chat`() = runTest {
        openReadyChat()
        val events = collectEvents()
        sendThatCouldNotStart()
        chat.regenerateReplyResult = ChatActionResult.Stale

        viewModel.onRegenerateReply()

        assertEquals(listOf<ChatEvent>(ChatEvent.MessageChanged), events)
        assertEquals(1, chat.reloadCalls)
        assertEquals("Good morning!", viewModel.input)
        assertEquals(ReplyNotStartedNotice.TryAgain, noticeShown())
    }

    @Test
    fun `Regenerate refused says it didn't work and keeps the text`() = runTest {
        openReadyChat()
        val events = collectEvents()
        sendThatCouldNotStart()
        chat.regenerateReplyResult = ChatActionResult.Failed

        viewModel.onRegenerateReply()

        assertEquals(listOf<ChatEvent>(ChatEvent.ActionFailed), events)
        assertEquals("Good morning!", viewModel.input)
    }

    @Test
    fun `Regenerate that timed out says it didn't work and keeps the text`() = runTest {
        openReadyChat()
        val events = collectEvents()
        sendThatCouldNotStart()
        chat.regenerateReplyResult = ChatActionResult.TimedOut

        viewModel.onRegenerateReply()

        assertEquals(listOf<ChatEvent>(ChatEvent.ActionFailed), events)
        assertEquals("Good morning!", viewModel.input)
    }

    @Test
    fun `Regenerate while SillyTavern is still finishing the last reply says so and keeps the text`() = runTest {
        openReadyChat()
        val events = collectEvents()
        sendThatCouldNotStart()
        chat.regenerateReplyResult = ChatActionResult.Busy

        viewModel.onRegenerateReply()

        assertEquals(listOf<ChatEvent>(ChatEvent.ReplyBusy), events)
        assertEquals("Good morning!", viewModel.input)
    }

    @Test
    fun `Regenerate does nothing while generating`() = runTest {
        openReadyChat()
        chat.generating.value = true

        viewModel.onRegenerateReply()

        assertEquals(0, chat.regenerateReplyCalls)
    }

    @Test
    fun `after Write for me or a message action the notice says Try again, without Regenerate`() = runTest {
        openReadyChat()
        viewModel.onInputChange("Good morning!")
        viewModel.onSend()
        viewModel.onWriteForMe()
        assertEquals(ReplyNotStartedNotice.TryAgain, noticeShown())

        viewModel.onInputChange("Hi")
        viewModel.onSend()
        chat.latestActionTaps.emit(LatestActionTap(7, "d7", MessageAction.Continue))
        assertEquals(ReplyNotStartedNotice.TryAgain, noticeShown())
        assertEquals("", viewModel.input)
    }

    @Test
    fun `a notice without any send from this screen says Try again`() = runTest {
        openReadyChat()

        assertEquals(ReplyNotStartedNotice.TryAgain, noticeShown())
        assertEquals("", viewModel.input)
    }

    @Test
    fun `after switching chats, a notice no longer offers to send the earlier message again`() = runTest {
        openReadyChat(chatFile = "Tide Pods - 1")
        viewModel.onInputChange("Good morning!")
        viewModel.onSend()

        chat.chatChanges.emit(OpenChat("Tide Pods.png", "Tide Pods - 2"))

        assertEquals(ReplyNotStartedNotice.TryAgain, noticeShown())
    }
}
