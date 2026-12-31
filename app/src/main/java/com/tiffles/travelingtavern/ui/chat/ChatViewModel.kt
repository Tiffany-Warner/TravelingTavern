package com.tiffles.travelingtavern.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.chats.ChatActionResult
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.LatestActionTap
import com.tiffles.travelingtavern.domain.model.chats.MessageAction
import com.tiffles.travelingtavern.domain.model.apiconnections.ModelBanner
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.chats.StuckPage
import com.tiffles.travelingtavern.domain.model.personas.Persona
import com.tiffles.travelingtavern.domain.model.chats.SceneAction
import com.tiffles.travelingtavern.domain.model.chats.TappedMessage
import com.tiffles.travelingtavern.domain.model.chats.WrittenForMe
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatNotOpenedException
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.LeaseRepository
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.repository.OtherChatUnsavedException
import com.tiffles.travelingtavern.domain.repository.PageNotReadyException
import com.tiffles.travelingtavern.domain.repository.PersonaRepository
import com.tiffles.travelingtavern.domain.repository.UnsentTextRepository
import com.tiffles.travelingtavern.domain.usecase.chats.GetMessageActionsUseCase
import com.tiffles.travelingtavern.ui.components.dialogs.ChatLorebookChoice
import com.tiffles.travelingtavern.ui.components.dialogs.ChatLorebookChooser
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

sealed interface ChatUiState {
    /** SillyTavern is still opening the chat; [character] once the library is known. */
    data class Loading(val character: CharacterSummary? = null) : ChatUiState

    data class Ready(
        val character: CharacterSummary,
        val generating: Boolean = false,
        /** A message is open in SillyTavern's editor: Cancel and Save show for it. */
        val isEditing: Boolean = false,
        val sheet: MessageSheet? = null,
        val confirmation: ChatConfirmation? = null,
        /** The persona the user is chatting as, for the input bar's chip; null until known. */
        val persona: Persona? = null,
        /** "Not connected to a model" after a takeover; null when not shown. */
        val modelBanner: ModelBanner? = null,
        /** What SillyTavern is stuck at: the banner with Refresh shows. */
        val stuckPage: StuckPage? = null
    ) : ChatUiState {
        /** Send needs text in the message field and no reply generating. */
        fun canSend(input: String): Boolean = input.isNotBlank() && !generating

        /** Start new chat, Restart chat and Lorebook wait until a reply has finished. */
        val menuEnabled: Boolean get() = !generating
    }

    data class Error(val error: PageError) : ChatUiState

    /**
     * The chat couldn't be opened; offers Retry. [character] once known. [isOtherUnsaved]: because the chat that was open
     * before has something new that can't be saved; offers to open this one all the same.
     */
    data class OpenFailed(val character: CharacterSummary? = null, val isOtherUnsaved: Boolean = false) : ChatUiState

    /**
     * The chat couldn't be opened and the character isn't in SillyTavern's library (deleted, or a
     * link with an unknown id); offers Back.
     */
    data object NotFound : ChatUiState

    /**
     * Another chat's reply is generating, so SillyTavern won't switch to this chat yet: the page
     * stays covered (it still shows the other chat) until the reply ends; offers Stop.
     */
    data class WaitingForReply(val character: CharacterSummary? = null) : ChatUiState
}

/** The message actions sheet for [message]; [enabled] is false for actions that can't run now. */
data class MessageSheet(
    val message: TappedMessage,
    val actions: List<MessageAction>,
    val enabled: Set<MessageAction>
)

/** A confirmation sheet the Chat screen is showing. */
sealed interface ChatConfirmation {
    data object RestartChat : ChatConfirmation
    data class DeleteMessage(val message: TappedMessage) : ChatConfirmation
}

/** One-shot things for the screen to do. */
sealed interface ChatEvent {
    data class CopyText(val text: String) : ChatEvent
    data object MessageChanged : ChatEvent
    data object ActionFailed : ChatEvent

    /** Send found SillyTavern still saving the chat or finishing a reply: nothing was sent, the text is back. */
    data object SendBusy : ChatEvent

    /** Send found the chat still being read: nothing was sent, the text is back. */
    data object SendLoading : ChatEvent

    /** SillyTavern couldn't load the chat: nothing was sent, the text is back. */
    data object SendNotLoaded : ChatEvent

    /** Send ran out of time before SillyTavern had the message: nothing was sent, the text is back. */
    data object NotSent : ChatEvent

    /** Regenerate or Continue found SillyTavern still saving the chat or finishing a reply: nothing ran. */
    data object ReplyBusy : ChatEvent

    /** Anything else found the chat still being read: nothing ran. */
    data object ChatLoading : ChatEvent

    /** Anything else, in a chat SillyTavern couldn't load: nothing ran. */
    data object ChatNotLoaded : ChatEvent

    /** Send, Write for me, Regenerate or Continue found no model connected in SillyTavern: nothing ran. */
    data object NotConnected : ChatEvent

    /** What is new in the chat couldn't be saved, so no new one was started. */
    data object NewChatUnsaved : ChatEvent

    /** Restart chat started the new chat, but the old one (and its lorebook) is still there. */
    data object OldChatLeft : ChatEvent

    /** The chat is deleted, but its lorebook [name], which should go too, may still be there. */
    data class LorebookLeft(val name: String) : ChatEvent
}

/** What the Chat screen says when SillyTavern couldn't start a reply. */
sealed interface ReplyNotStartedNotice {
    /**
     * After a send (or the snackbar's Regenerate): the user's message is saved; offers Regenerate.
     * [text] is the sent text to put back in the field, null after a Regenerate.
     */
    data class MessageSaved(val text: String?) : ReplyNotStartedNotice

    /** After anything else (Write for me, a message action, a background generation): "Try again", no action. */
    data object TryAgain : ReplyNotStartedNotice
}

/** The last reply start that saved the user's message first. */
private sealed interface ReplyStart {
    /** A send of [text]; the text goes back in the field once if the reply can't start. */
    data class Send(val text: String) : ReplyStart

    /** The snackbar's Regenerate, a voice note, or a send whose text was already put back. */
    data object Regenerate : ReplyStart
}

/**
 * Where opening this screen's chat in the page stands. [Waiting]: the open didn't switch the page
 * because another chat's reply is generating; it is tried again when that reply ends. [OtherUnsaved]: the page keeps
 * the chat it has, whose last messages can't be saved, until the user decides.
 */
private enum class OpenStatus { Opening, Open, Waiting, Failed, OtherUnsaved }

/** Things the screen holds that don't come from SillyTavern. */
private data class LocalState(
    val tapped: TappedMessage? = null,
    val confirmation: ChatConfirmation? = null
)

/**
 * One character's chat. Opens it in SillyTavern on entry (the page is the shared WebView),
 * then follows the chat the page has open, so Branch / Start new chat / Restart chat and a
 * restore after process death all land on the right chat. While on screen it opens its chat
 * again when the page reloads or moves to another character or none (a delete, a takeover).
 */
@HiltViewModel
class ChatViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val characters: CharacterRepository,
    private val chat: ChatSessionRepository,
    private val getMessageActions: GetMessageActionsUseCase,
    personas: PersonaRepository,
    private val lease: LeaseRepository,
    private val unsentTexts: UnsentTextRepository,
    lorebooks: LorebookRepository
) : ViewModel() {

    val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Chat.ARG_CHARACTER_ID])

    /** The chat file this screen shows: the route's at first, then whatever the page switched to. */
    var followedChatFile: String?
        get() = savedStateHandle[KEY_FOLLOWED_CHAT_FILE]
            ?: savedStateHandle[Routes.FullScreen.Chat.ARG_CHAT_FILE]
        private set(value) {
            savedStateHandle[KEY_FOLLOWED_CHAT_FILE] = value
        }

    /**
     * The message the user was reading in [followedChatFile], kept with the screen: after a page reload, or when Android had
     * closed the app, the chat opens there again. Null at the chat's end.
     */
    private var readingPlace: String?
        get() = savedStateHandle.get<String>(KEY_READING_PLACE).takeIf { savedStateHandle.get<String>(KEY_READING_PLACE_FILE) == followedChatFile }
        set(value) {
            savedStateHandle[KEY_READING_PLACE] = value
            savedStateHandle[KEY_READING_PLACE_FILE] = followedChatFile
        }

    /**
     * The message field's text. Compose state rather than part of [uiState]: a text field must get
     * each edit back synchronously, and a round trip through the StateFlow lags a frame, so the
     * keyboard's next edit lands on stale text (dropped letters, a jumping cursor). Read-only outside.
     */
    var input by mutableStateOf("")
        private set

    /** Main thread only. The chat [input] belongs to, which keeps it when the user leaves; null until its file is known. */
    private var inputChat: ChatRef? = null

    private val openStatus = MutableStateFlow(OpenStatus.Opening)
    /** Main thread only. The running open, if any. */
    private var openJob: Job? = null

    /** Main thread only. Opening the chat again won't do for the next Retry: the page itself is loaded again. */
    private var retryReloads = false

    /** Main thread only. The page changed while [openJob] ran, so the page is checked again when it ends. */
    private var pageChangedWhileOpening = false

    /** Main thread only. The page's open chat, as last reported (null while it loads). */
    private var pageChat: OpenChat? = null

    /** Main thread only. The screen is started (visible), so the page shows this chat. */
    private var onScreen = false
    private val generating = MutableStateFlow(false)
    private val local = MutableStateFlow(LocalState())
    private val _events = Channel<ChatEvent>(Channel.BUFFERED)
    private val lorebookChooser = ChatLorebookChooser(lorebooks, viewModelScope)

    /** Whether the chat's lorebook goes too, while Delete and restart asks. */
    val lorebookChoice: StateFlow<ChatLorebookChoice> = lorebookChooser.choice

    /**
     * Main thread only. Cleared when another kind of generation starts, the chat changes, or a
     * generation ends without a notice (the reply came, so a later notice belongs to something else,
     * such as an extension's background generation).
     */
    private var replyStart: ReplyStart? = null

    /** A notice arrived during the running generation; read when it ends. */
    private var noticeThisGeneration = false

    private val _replyNotStarted = MutableSharedFlow<ReplyNotStartedNotice>(extraBufferCapacity = 1)

    /** The text put back after a reply that couldn't start, until a Regenerate or another send. */
    private var restoredText: String? = null

    /** Main thread only. A tap that starts a reply ([startReply]) awaits its answer, then that reply's start. */
    private var replyStarting = false

    /**
     * Results of the user's own taps (Copy, a failed action). A channel, unlike [replyNotStarted]:
     * one sent during a rotation waits for the screen instead of being dropped.
     */
    val events: Flow<ChatEvent> = _events.receiveAsFlow()

    /**
     * A reply was interrupted when the app went to the background. A flag rather than an
     * event, so the screen shows it once it is visible again.
     */
    val replyInterrupted: StateFlow<Boolean> = lease.replyInterrupted

    /**
     * SillyTavern couldn't start a reply, told apart by what started it. Not replayed: the
     * screen collects it only while it is on view, so a notice that arrives while the user is
     * elsewhere is dropped, not shown later.
     */
    val replyNotStarted: SharedFlow<ReplyNotStartedNotice> = _replyNotStarted.asSharedFlow()

    private val activePersona = personas.personas
        .map { list -> list?.firstOrNull { it.isActive } }
        .distinctUntilChanged()

    private val chatState =
        combine(characters.pageState, characters.characters, openStatus, generating, local) { page, all, open, busy, state ->
            val character = all?.firstOrNull { it.id == characterId }
            when {
                page is PageState.Error -> ChatUiState.Error(page.error)
                // Only after a failed open: a character created a moment ago may not be listed yet, and an
                // open that succeeds never shows it.
                open == OpenStatus.Failed && all != null && character == null -> ChatUiState.NotFound
                open == OpenStatus.Failed -> ChatUiState.OpenFailed(character)
                open == OpenStatus.OtherUnsaved -> ChatUiState.OpenFailed(character, isOtherUnsaved = true)
                open == OpenStatus.Waiting -> ChatUiState.WaitingForReply(character)
                character == null || open != OpenStatus.Open -> ChatUiState.Loading(character)
                else -> ChatUiState.Ready(
                    character = character,
                    generating = busy,
                    sheet = state.tapped?.let { sheetFor(it, busy) },
                    confirmation = state.confirmation
                )
            }
        }

    val uiState: StateFlow<ChatUiState> =
        combine(chatState, activePersona, lease.modelBanner, chat.stuckPage, chat.isEditing) { state, persona, banner, stuck, editing ->
            if (state is ChatUiState.Ready) {
                state.copy(persona = persona, modelBanner = banner, stuckPage = stuck, isEditing = editing)
            } else {
                state
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), ChatUiState.Loading())

    init {
        characters.setChatVisible(true)
        // Before the chat is open: the user can type meanwhile, and that goes on from the kept text.
        followedChatFile?.let(::showInputOf)
        viewModelScope.launch {
            chat.pageChat.collect { page ->
                pageChat = page
                if (isOpen) showInputOfPage()
                guardCharacter()
            }
        }
        viewModelScope.launch {
            chat.generating.collect { busy ->
                val ended = generating.value && !busy
                if (!generating.value && busy) noticeThisGeneration = false
                if (ended) onGenerationEnded()
                generating.value = busy
                // Also during an open: SillyTavern may have ignored it, so it's checked again when it ends.
                if (ended && (openStatus.value == OpenStatus.Waiting || openJob?.isActive == true)) guardCharacter()
            }
        }
        viewModelScope.launch {
            lease.replyNotStarted.collect { _replyNotStarted.tryEmit(classifyReplyNotStarted()) }
        }
        viewModelScope.launch {
            chat.chatChanges.collect { open ->
                if (isOpen && open.characterId == characterId && open.chatFile != null) {
                    if (open.chatFile != followedChatFile) replyStart = null
                    followedChatFile = open.chatFile
                    showInputOf(open.chatFile)
                }
            }
        }
        viewModelScope.launch {
            chat.places.collect { if (isOpen && it.chat == followedChat()) readingPlace = it.place }
        }
        viewModelScope.launch {
            chat.messageTaps.collect { message ->
                if (isOpen) local.update { it.copy(tapped = message) }
            }
        }
        viewModelScope.launch {
            chat.latestActionTaps.collect(::onLatestAction)
        }
        viewModelScope.launch {
            chat.impersonations.collect(::onWrittenForMe)
        }
        viewModelScope.launch {
            chat.untakenMessages.collect(::onMessageUntaken)
        }
        // Last, so the open's outcome is judged with the page's chat and generation state known.
        reopen()
    }

    /** The screen showed the interrupted-reply notice. */
    fun onReplyInterruptedShown() = lease.onReplyInterruptedShown()

    /** Connect on the "Not connected to a model" banner. */
    fun onConnectModel() {
        viewModelScope.launch { lease.connectModel() }
    }

    private val isOpen: Boolean get() = openStatus.value == OpenStatus.Open

    /** The screen became visible ([visible]) or stopped being visible. */
    fun onScreenVisible(visible: Boolean) {
        onScreen = visible
        if (visible) guardCharacter()
    }

    /**
     * Retry on "Couldn't open this chat.": opens it again. When that already failed once, or the page never got ready, the
     * page is loaded again first. Not while another chat has something unsaved, which would be lost with the page.
     */
    fun onRetryOpen() {
        if (openStatus.value == OpenStatus.Failed) {
            if (retryReloads) characters.retry()
            retryReloads = true
        } else if (openStatus.value != OpenStatus.OtherUnsaved) {
            return
        }
        reopen()
    }

    /** Opens this chat although the last messages of the one that is open are lost with that. */
    fun onOpenAnyway() {
        if (openStatus.value == OpenStatus.OtherUnsaved) reopen(leaveUnsaved = true)
    }

    /**
     * While on screen, covers the page and opens this screen's chat again when the page reloaded
     * or shows another character or none. Once per change: a change while an open is running is
     * checked when that open ends (a reload can drop the open's request). A failed open waits for
     * Retry or for the page to report a chat, this character's included. An open waiting for
     * another chat's reply (another character's, or another chat of this one) is tried again once
     * no reply is generating.
     */
    private fun guardCharacter() {
        if (!onScreen) return
        if (openJob?.isActive == true) {
            pageChangedWhileOpening = true
            return
        }
        val page = pageChat
        val upToDate = when (openStatus.value) {
            OpenStatus.Failed -> page == null
            OpenStatus.OtherUnsaved -> page == null || (page.characterId != null && !showsFollowedChat(page))
            OpenStatus.Waiting -> generating.value && !showsFollowedChat(page)
            OpenStatus.Opening, OpenStatus.Open -> page?.characterId == characterId
        }
        if (!upToDate) reopen()
    }

    private fun reopen(leaveUnsaved: Boolean = false) {
        pageChangedWhileOpening = false
        // Stored before it starts: on Main.immediate the body can finish (and reopen) synchronously.
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            openFollowedChat(leaveUnsaved)
            openJob = null
            if (pageChangedWhileOpening) {
                pageChangedWhileOpening = false
                guardCharacter()
            }
        }
        openJob = job
        job.start()
    }

    /** [page] shows this character and, when this screen follows a chat file, that file. */
    private fun showsFollowedChat(page: OpenChat?): Boolean {
        val file = followedChatFile
        return page?.characterId == characterId && (file == null || page.chatFile == file)
    }

    /**
     * Opens this screen's chat and reveals the page only once it shows this character: an open
     * SillyTavern didn't confirm (it ignores a switch while a reply generates) must never leave
     * this screen's title over another character's chat, where Send or Restart chat would act.
     * While a reply generates in another chat of this character, the page waits too (opening a
     * chat then would lose that reply), so the screen covers that chat the same way.
     */
    private suspend fun openFollowedChat(leaveUnsaved: Boolean) {
        openStatus.value = OpenStatus.Opening
        characters.openChat(characterId, followedChatFile, leaveUnsaved)
            .onSuccess { opened ->
                retryReloads = false
                if (opened != null) followedChatFile = opened
                // Before the page shows, so the chat isn't seen at its end first.
                followPlace()
                openStatus.value = OpenStatus.Open
                if (opened != null) showInputOf(opened) else showInputOfPage()
            }
            .onFailure { error ->
                if (error is PageNotReadyException) retryReloads = true
                openStatus.value = when {
                    error is OtherChatUnsavedException -> OpenStatus.OtherUnsaved
                    error !is ChatNotOpenedException -> OpenStatus.Failed
                    showsFollowedChat(pageChat) -> OpenStatus.Open
                    generating.value -> OpenStatus.Waiting
                    pageChat?.characterId == characterId -> OpenStatus.Open
                    else -> OpenStatus.Failed
                }
                // Unconfirmed: the page may still show another chat of this character, and Send goes there.
                if (isOpen) {
                    showInputOfPage()
                    followPlace()
                }
            }
    }

    private fun followedChat(): ChatRef? = followedChatFile?.let { ChatRef(characterId, it) }

    private suspend fun followPlace() {
        followedChat()?.let { chat.followPlace(it, readingPlace) }
    }

    private fun sheetFor(message: TappedMessage, busy: Boolean): MessageSheet {
        val actions = getMessageActions(message)
        return MessageSheet(message, actions, actions.filter { getMessageActions.isEnabled(it, busy) }.toSet())
    }

    // -- Input bar

    /**
     * The stuck banner's Refresh: reloads the page (the lease's Refresh, a plain reload for a page
     * that holds the lease), only from the user's tap.
     */
    fun onRefreshStuckPage() {
        viewModelScope.launch { lease.refresh() }
    }

    fun onInputChange(text: String) = changeInput(text)

    private fun changeInput(text: String) {
        input = text
        inputChat?.let { unsentTexts.keep(it, text) }
    }

    /** The field has the unsent text of the chat the page shows, which is the one Send goes to. */
    private fun showInputOfPage() {
        pageChat?.takeIf { it.characterId == characterId }?.chatFile?.let(::showInputOf)
    }

    /** The unsent text of [chatFile] is in the field, followed by what was typed before any file was known. */
    private fun showInputOf(chatFile: String) {
        val shown = ChatRef(characterId, chatFile)
        if (inputChat == shown) return
        val typedBefore = input.takeIf { inputChat == null }.orEmpty()
        inputChat = shown
        restoredText = null
        changeInput(joined(unsentTexts.textOf(shown), typedBefore))
    }

    private fun joined(first: String, second: String) = listOf(first, second).filter { it.isNotEmpty() }.joinToString("\n")

    /** [text] wasn't sent after all: it is back in the field, or kept for [from] when another chat is open now. Never over new typing. */
    private fun putBack(text: String, from: ChatRef?) {
        if (from == inputChat) {
            if (input.isEmpty()) changeInput(text)
        } else {
            keepUnsent(text, from)
        }
    }

    private fun keepUnsent(text: String, from: ChatRef?) {
        if (from != null && unsentTexts.textOf(from).isEmpty()) unsentTexts.keep(from, text)
    }

    /** Sends [text]. When the user leaves before it was on its way to SillyTavern, it stays unsent and is kept for [from]. */
    private suspend fun sendOrKeep(text: String, from: ChatRef?): ChatActionResult {
        var isOnItsWay = false
        try {
            return chat.send(text, characterId = characterId, onHandedOver = { isOnItsWay = true })
        } catch (e: CancellationException) {
            if (!isOnItsWay) keepUnsent(text, from)
            throw e
        }
    }

    fun onSend() {
        val text = input
        if (text.isBlank() || generating.value) return
        val from = inputChat
        changeInput("")
        restoredText = null
        // Set before sending, so a notice can't arrive before the app knows about the send.
        replyStart = ReplyStart.Send(text)
        viewModelScope.launch {
            val result = sendOrKeep(text, from)
            // Done, or sent with no answer in time (the message may be in the chat): the field
            // stays empty and nothing new shows.
            if (result is ChatActionResult.Done || result == ChatActionResult.TimedOut) return@launch
            // Not connected, the page on another character, SillyTavern still finishing the last
            // reply or reading the chat, out of time before the page had it, or refused by the
            // session lease: nothing was sent, so the text comes back (only into an empty field). Never sent again by the app.
            replyStart = null
            putBack(text, from)
            when (result) {
                ChatActionResult.NotConnected -> _events.trySend(ChatEvent.NotConnected)
                ChatActionResult.Stale -> _events.trySend(ChatEvent.ActionFailed)
                ChatActionResult.Busy -> _events.trySend(ChatEvent.SendBusy)
                ChatActionResult.Loading -> _events.trySend(ChatEvent.SendLoading)
                ChatActionResult.NotLoaded -> _events.trySend(ChatEvent.SendNotLoaded)
                ChatActionResult.NotSent -> _events.trySend(ChatEvent.NotSent)
                else -> Unit
            }
        }
    }

    /** The user's voice note is in the chat, or has its new text. If its reply can't start, the snackbar's Regenerate asks for one. */
    fun onVoiceNoteSent() {
        restoredText = null
        replyStart = ReplyStart.Regenerate
    }

    /**
     * Relies on the notice arriving before the generation's end: the extension's `beginGeneration()`
     * posts `leaseNotice` before it aborts the request, and `bridge.js` reports `generationState`
     * false only after SillyTavern has handled that abort.
     */
    private fun onGenerationEnded() {
        if (!noticeThisGeneration) replyStart = null
        noticeThisGeneration = false
    }

    /** Which notice this is: after a send or the snackbar's Regenerate the user's message is saved. */
    private fun classifyReplyNotStarted(): ReplyNotStartedNotice {
        // A background request without Stop (no generationState) must not mark the next generation.
        if (generating.value) noticeThisGeneration = true
        return when (val start = replyStart) {
            null -> ReplyNotStartedNotice.TryAgain
            is ReplyStart.Send -> {
                replyStart = ReplyStart.Regenerate
                ReplyNotStartedNotice.MessageSaved(start.text)
            }
            ReplyStart.Regenerate -> ReplyNotStartedNotice.MessageSaved(text = null)
        }
    }

    /**
     * The screen is showing [notice]. After a send, SillyTavern has already saved the user's
     * message: its text goes back in the field (only into an empty one), so the user can edit and
     * send it again, or use the snackbar's Regenerate instead. Not kept for later: it was sent.
     */
    fun onReplyNotStartedShown(notice: ReplyNotStartedNotice) {
        val text = (notice as? ReplyNotStartedNotice.MessageSaved)?.text ?: return
        if (input.isEmpty()) {
            input = text
            restoredText = text
        }
    }

    /**
     * Regenerate on the snackbar: a reply to the saved message, without adding it again. Only from
     * the user's tap, never retried by the app. Once started, the put-back text (if unchanged) goes,
     * so it can't be sent a second time by mistake.
     */
    fun onRegenerateReply() {
        if (generating.value) return
        replyStart = ReplyStart.Regenerate
        viewModelScope.launch {
            val result = chat.regenerateReply(characterId)
            if (result is ChatActionResult.Done) {
                if (restoredText != null && input == restoredText) changeInput("")
                restoredText = null
                return@launch
            }
            if (result == ChatActionResult.Stale) replyStart = null
            onActionResult(result, MessageAction.Regenerate)
        }
    }

    fun onWriteForMe() {
        if (!isOpen || generating.value) return
        replyStart = null
        viewModelScope.launch {
            when (chat.impersonate(characterId)) {
                ChatActionResult.Stale -> _events.trySend(ChatEvent.ActionFailed)
                ChatActionResult.NotConnected -> _events.trySend(ChatEvent.NotConnected)
                ChatActionResult.Busy -> _events.trySend(ChatEvent.ReplyBusy)
                ChatActionResult.Loading -> _events.trySend(ChatEvent.ChatLoading)
                ChatActionResult.NotLoaded -> _events.trySend(ChatEvent.ChatNotLoaded)
                else -> Unit
            }
        }
    }

    /**
     * SillyTavern wrote [written] for the user: it goes after that chat's unsent text, on a new line, whether
     * that text is in the field or kept for later: what the user typed is never replaced. Stopped before the first word,
     * there is nothing to put in.
     */
    private fun onWrittenForMe(written: WrittenForMe) {
        if (written.text.isBlank()) return
        val isInField = written.chat == inputChat
        val before = if (isInField) input else unsentTexts.textOf(written.chat)
        val text = joined(before, written.text)
        if (isInField) changeInput(text) else unsentTexts.keep(written.chat, text)
    }

    /** SillyTavern never took the message sent in [from]: its text is kept for that chat again, and never sent by the app. */
    private fun onMessageUntaken(from: ChatRef) {
        if (from != inputChat) return
        replyStart = null
        input = unsentTexts.textOf(from)
        _events.trySend(ChatEvent.NotSent)
    }

    fun onStop() {
        viewModelScope.launch { chat.stop() }
    }

    /** Save ([save]) or Cancel for the message that is being edited. */
    fun onFinishEdit(save: Boolean) {
        viewModelScope.launch { onActionResult(chat.finishEdit(save), MessageAction.Edit) }
    }

    // -- Message actions

    fun onSheetDismissed() {
        local.update { it.copy(tapped = null) }
    }

    fun onMessageAction(action: MessageAction) {
        val message = local.value.tapped ?: return
        if (!getMessageActions.isEnabled(action, generating.value)) return
        if (action == MessageAction.Delete) {
            onSheetDismissed()
            local.update { it.copy(confirmation = ChatConfirmation.DeleteMessage(message)) }
            return
        }
        onSheetDismissed()
        runAction(message, action)
    }

    private fun runAction(message: TappedMessage, action: MessageAction) {
        viewModelScope.launch { onActionResult(chat.runAction(message.messageId, message.sendDate, action, characterId), action) }
    }

    /** Regenerate or Continue under the latest message. Taps are ignored while a reply is generating. */
    private fun onLatestAction(tap: LatestActionTap) {
        if (!isOpen || generating.value) return
        startReply(tap.action) { chat.runAction(tap.messageId, tap.sendDate, tap.action, characterId) }
    }

    /** Stir things up, Their side or Voice note on the Scene sheet: starts that reply in the chat this screen shows. */
    fun onSceneAction(action: SceneAction) = startReply(MessageAction.Regenerate) {
        followedChat()?.let { chat.writeScene(it, action) } ?: ChatActionResult.Stale
    }

    /**
     * Runs [then] when Voice note could be asked for now; else says why not, as [onSceneAction] would. Asks for nothing.
     * Neither happens when Chat was left, or shows another chat, by the time that is known.
     */
    fun beforeVoiceNote(then: () -> Unit) {
        if (replyStarting) return
        replyStarting = true
        viewModelScope.launch {
            val asked = followedChat()
            val result = try {
                asked?.let { chat.canWriteScene(it, SceneAction.VoiceNote) } ?: ChatActionResult.Stale
            } finally {
                replyStarting = false
            }
            if (!onScreen || followedChat() != asked) return@launch
            if (result is ChatActionResult.Done) then() else onActionResult(result, MessageAction.Regenerate)
        }
    }

    /**
     * One tap, one generation: runs [start] and shows how it went as for [action]. Further taps are
     * ignored until this one is answered; after an ok answer, also until the generation starts
     * (SillyTavern reports it up to about a second later), at most [GENERATION_START_WAIT].
     * Nothing runs again by itself.
     */
    private fun startReply(action: MessageAction, start: suspend () -> ChatActionResult) {
        if (replyStarting) return
        replyStarting = true
        replyStart = null
        viewModelScope.launch {
            try {
                val result = start()
                onActionResult(result, action)
                if (result is ChatActionResult.Done) {
                    withTimeoutOrNull(GENERATION_START_WAIT) { generating.first { it } }
                }
            } finally {
                replyStarting = false
            }
        }
    }

    /** Busy from Regenerate or Continue means SillyTavern is still saving the chat or finishing a reply. */
    private suspend fun onActionResult(result: ChatActionResult, action: MessageAction) {
        when (result) {
            is ChatActionResult.Done -> result.text?.let { _events.trySend(ChatEvent.CopyText(it)) }
            ChatActionResult.Stale -> {
                _events.trySend(ChatEvent.MessageChanged)
                chat.reloadChat()
            }
            ChatActionResult.NotConnected -> _events.trySend(ChatEvent.NotConnected)
            ChatActionResult.Busy -> _events.trySend(if (action in REPLY_ACTIONS) ChatEvent.ReplyBusy else ChatEvent.ActionFailed)
            ChatActionResult.Loading -> _events.trySend(ChatEvent.ChatLoading)
            ChatActionResult.NotLoaded -> _events.trySend(ChatEvent.ChatNotLoaded)
            ChatActionResult.Unsaved, ChatActionResult.OldChatLeft, ChatActionResult.Failed, ChatActionResult.NotSent, ChatActionResult.TimedOut ->
                _events.trySend(ChatEvent.ActionFailed)
        }
    }

    // -- ⋮ menu and confirmations

    /** The chat that is open stays in the list, so nothing is asked first. */
    fun onStartNewChat() {
        if (!generating.value) startNewChat(deleteCurrent = false)
    }

    fun onRestartChat() {
        if (generating.value) return
        local.update { it.copy(confirmation = ChatConfirmation.RestartChat) }
        lorebookChooser.open(followedChat())
    }

    fun onDeleteLorebookChange(isChecked: Boolean) = lorebookChooser.onCheckedChange(isChecked)

    fun onConfirmationDismissed() = local.update { it.copy(confirmation = null) }

    fun onConfirm() {
        val confirmation = local.value.confirmation ?: return
        local.update { it.copy(confirmation = null) }
        when (confirmation) {
            is ChatConfirmation.DeleteMessage -> runAction(confirmation.message, MessageAction.Delete)
            ChatConfirmation.RestartChat -> startNewChat(deleteCurrent = true, lorebook = lorebookChooser.chosen())
        }
    }

    /** [lorebook]: the old chat's, to delete once that chat is gone. */
    private fun startNewChat(deleteCurrent: Boolean, lorebook: String? = null) {
        viewModelScope.launch {
            val current = inputChat
            when (chat.startNewChat(deleteCurrent, characterId)) {
                is ChatActionResult.Done -> {
                    if (deleteCurrent && current != null) unsentTexts.keep(current, "")
                    if (lorebook != null && !lorebookChooser.delete(lorebook)) _events.trySend(ChatEvent.LorebookLeft(lorebook))
                }
                ChatActionResult.Loading -> _events.trySend(ChatEvent.ChatLoading)
                ChatActionResult.NotLoaded -> _events.trySend(ChatEvent.ChatNotLoaded)
                ChatActionResult.Unsaved -> _events.trySend(ChatEvent.NewChatUnsaved)
                ChatActionResult.OldChatLeft -> _events.trySend(ChatEvent.OldChatLeft)
                else -> _events.trySend(ChatEvent.ActionFailed)
            }
        }
    }

    override fun onCleared() {
        characters.setChatVisible(false)
    }

    internal companion object {
        private val STOP_TIMEOUT = 5.seconds
        val GENERATION_START_WAIT = 3.seconds
        private val REPLY_ACTIONS = setOf(MessageAction.Regenerate, MessageAction.Continue)
        const val KEY_FOLLOWED_CHAT_FILE = "followedChatFile"
        const val KEY_READING_PLACE = "readingPlace"
        const val KEY_READING_PLACE_FILE = "readingPlaceFile"
    }
}
