package com.tiffles.travelingtavern.ui.chat.continuechat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.withNames
import com.tiffles.travelingtavern.domain.model.chats.NewChatFailure
import com.tiffles.travelingtavern.domain.model.chats.NewChatResult
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.ContinueChatRepository
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.PersonaRepository
import com.tiffles.travelingtavern.domain.repository.SummariesRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * Continue in a new chat: the user writes the character's first message, sees which memories come along and
 * starts the chat. Only their tap on Make a memory first asks a model, through Memory Books, and nothing is
 * tried again by itself. The message is kept when Android closes the app; a start isn't.
 */
@HiltViewModel
class ContinueChatViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val newChats: ContinueChatRepository,
    memoryBooks: MemoryBooksRepository,
    summaries: SummariesRepository,
    lorebooks: LorebookRepository,
    private val characters: CharacterRepository,
    private val chat: ChatSessionRepository,
    personas: PersonaRepository
) : ViewModel() {

    val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.ContinueChat.ARG_CHARACTER_ID])
    val chatFile: String = checkNotNull(savedStateHandle[Routes.FullScreen.ContinueChat.ARG_CHAT_FILE])

    /** Android closed the app since the screen opened: the Chat underneath is new too, and follows no page yet. */
    private val isRestored = savedStateHandle.contains(KEY_OPENED)

    private val name = savedStateHandle.getStateFlow(KEY_NAME, "")
    private val text = savedStateHandle.getStateFlow(KEY_TEXT, "")
    private val memories = MemoriesToBring(memoryBooks, summaries, lorebooks, chat, characterId, chatFile, viewModelScope)
    private val characterCard = MutableStateFlow<CharacterCard?>(null)
    private val startState = MutableStateFlow(Start())

    /** The greetings with the names filled in. */
    private val greetings: Flow<List<Greeting>> = combine(characterCard, name, personas.personas) { card, name, all ->
        card?.greetings(name, user = all?.firstOrNull { it.isActive }?.name).orEmpty()
    }

    val uiState: StateFlow<ContinueChatUiState> = combine(name, text, greetings, memories.card, startState) { name, text, greetings, card, start ->
        ContinueChatUiState(name, text, greetings, card, start.question, start.isRunning, start.failure)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ContinueChatUiState(name = name.value, text = text.value))

    private val _events = Channel<ContinueChatEvent>(Channel.BUFFERED)
    val events: Flow<ContinueChatEvent> = _events.receiveAsFlow()

    private var reopenJob: Job? = null
    private var startJob: Job? = null
    private var isShown = true

    init {
        savedStateHandle[KEY_OPENED] = true
        viewModelScope.launch {
            characters.characters.mapNotNull { all -> all?.firstOrNull { it.id == characterId }?.name }.collect { savedStateHandle[KEY_NAME] = it }
        }
        viewModelScope.launch {
            chat.pageChat.collect { page ->
                if (page?.characterId != null || startState.value.isRunning) return@collect
                memories.onPageLost()
                if (page != null && isShown) reopenChat()
            }
        }
        viewModelScope.launch { memories.question.collect(::onNewMemoryChanged) }
        viewModelScope.launch { readGreetings() }
    }

    /**
     * The page was loaded again and shows no chat, or shows another one: opens this screen's own, as Chat does when it is on
     * screen. Then reads again what couldn't be read without it.
     */
    private fun reopenChat() {
        if (reopenJob?.isActive == true) return
        reopenJob = viewModelScope.launch {
            characters.openChat(characterId, chatFile)
            memories.readIfFailed()
            if (characterCard.value == null) viewModelScope.launch { readGreetings() }
        }
    }

    /** The screen is on view, maybe again: another chat may have been opened in full SillyTavern meanwhile. */
    fun onShown() {
        isShown = true
        viewModelScope.launch {
            val page = chat.pageChat.first()
            if (page != null && page.characterId == null && !startState.value.isRunning) reopenChat() else bringBackChat()
        }
    }

    /** Full SillyTavern may be over the screen now: what the user opens or closes there stays. */
    fun onHidden() {
        isShown = false
    }

    /** Opens this screen's chat again if the page has another one open. True: it had. */
    private suspend fun bringBackChat(): Boolean {
        if (!chat.pageChat.first().isAnother() || startState.value.isRunning) return false
        memories.onPageLost()
        reopenChat()
        return true
    }

    private fun OpenChat?.isAnother() =
        this != null && characterId != null && chatFile != null && (characterId != this@ContinueChatViewModel.characterId || chatFile != this@ContinueChatViewModel.chatFile)

    /** Retry on the card. */
    fun readMemories() {
        viewModelScope.launch { if (!bringBackChat()) memories.read() }
    }

    /** The chat's lorebook sheet was closed. */
    fun refreshMemories() = memories.refresh()

    /** The tap on Make a memory first. */
    fun makeMemoryFirst() {
        // Memory Books makes it of whichever chat is open.
        viewModelScope.launch { if (!bringBackChat() && !startState.value.isRunning) memories.makeFirst() }
    }

    /** The tap on the memory that waits for its review. */
    fun openReview() {
        if (!startState.value.isRunning) memories.review?.let { _events.trySend(ContinueChatEvent.OpenReview(it)) }
    }

    private suspend fun readGreetings() {
        val card = withTimeoutOrNull(READ_LIMIT) { characters.loadCharacterCard(characterId, READ_LIMIT).getOrNull() }
        if (card != null) characterCard.value = card
    }

    fun onTextChange(value: String) {
        if (value == text.value || startState.value.isRunning) return
        savedStateHandle[KEY_TEXT] = value
        savedStateHandle[KEY_WRITTEN] = true
    }

    /** A greeting from the sheet goes in the field; over the user's own words only after they say so. */
    fun onPickGreeting(greeting: String) {
        val isWritten = savedStateHandle[KEY_WRITTEN] ?: false
        if (isWritten && text.value.isNotBlank()) ask(ContinueChatQuestion.Replace(greeting)) else useGreeting(greeting)
    }

    private fun useGreeting(greeting: String) {
        savedStateHandle[KEY_TEXT] = greeting
        savedStateHandle[KEY_WRITTEN] = false
    }

    /** The tap on Start new chat. */
    fun onStart() {
        if (!uiState.value.canStart) return
        val newMemory = memories.question.value
        when {
            newMemory != null -> {
                ask(newMemory)
                // Without a job nothing may have told that it ended.
                if (!newMemory.canStart) memories.refresh()
            }
            uiState.value.card == MemoriesCard.Failed -> ask(ContinueChatQuestion.StartWithout)
            else -> start(withMemories = true)
        }
    }

    /** The question about the new memory goes once the memory isn't there any more, or became something else to wait for. */
    private fun onNewMemoryChanged(now: ContinueChatQuestion.WithoutNewMemory?) {
        val asked = startState.value.question as? ContinueChatQuestion.WithoutNewMemory ?: return
        if (now != asked) ask(now?.takeIf { it.inReview == asked.inReview })
    }

    private fun start(withMemories: Boolean) {
        if (startState.value.isRunning) return
        startState.value = Start(isRunning = true)
        startJob = viewModelScope.launch {
            val result = withTimeoutOrNull(START_LIMIT) {
                awaitOpenChat()
                newChats.start(characterId, chatFile, text.value, withMemories)
            } ?: NewChatResult.Failed(NewChatFailure.NoAnswer)
            when (result) {
                // The button stays off: the screen is about to go.
                is NewChatResult.Opened -> _events.send(if (isRestored) ContinueChatEvent.OpenChat(result.chatFile) else ContinueChatEvent.Started)
                is NewChatResult.NotOpened -> _events.send(ContinueChatEvent.OpenChat(result.chatFile))
                // Refused by the session lease: its own scrim or message already says why.
                is NewChatResult.Failed -> {
                    startState.value = Start(failure = result.takeIf { it.failure != NewChatFailure.NotSent })
                    onPageLostDuringStart()
                }
            }
        }
    }

    /** The page was loaded again meanwhile: what was put off for the start. */
    private suspend fun onPageLostDuringStart() {
        val page = chat.pageChat.first()
        if (page?.characterId != null) return
        memories.onPageLost()
        if (page != null) reopenChat()
    }

    /** While the page loads again it has no chat, and may not say so before a start was tapped. Or it still has another one. */
    private suspend fun awaitOpenChat() {
        val page = chat.pageChat.filterNotNull().first()
        if (page.characterId == null || page.isAnother()) reopenChat()
        reopenJob?.join()
    }

    /** The yes to the question on show. */
    fun onConfirm() {
        val question = startState.value.question ?: return
        ask(null)
        when (question) {
            ContinueChatQuestion.Discard -> leave()
            is ContinueChatQuestion.Replace -> useGreeting(question.greeting)
            ContinueChatQuestion.StartWithout -> start(withMemories = false)
            is ContinueChatQuestion.WithoutNewMemory -> if (question.canStart) start(withMemories = true)
        }
    }

    fun onCancelQuestion() = ask(null)

    /** Back. During a start it leaves at once; the page then opens nothing. */
    fun onBack() {
        if (!startState.value.isRunning && text.value.isNotBlank()) ask(ContinueChatQuestion.Discard) else leave()
    }

    private fun leave() {
        startJob?.cancel()
        _events.trySend(ContinueChatEvent.Leave)
    }

    private fun ask(question: ContinueChatQuestion?) = startState.update { it.copy(question = question) }

    private data class Start(val isRunning: Boolean = false, val question: ContinueChatQuestion? = null, val failure: NewChatResult.Failed? = null)

    internal companion object {
        /** For the greetings, the page's loading included. */
        val READ_LIMIT = 20.seconds

        /** For the whole start, the page's loading and opening this chat again included. */
        val START_LIMIT = 90.seconds
        private const val KEY_OPENED = "opened"
        private const val KEY_NAME = "name"
        private const val KEY_TEXT = "text"

        /** Whether the user typed or changed the text, so a greeting doesn't replace it without asking. */
        private const val KEY_WRITTEN = "written"
    }
}

/** The first message and the other greetings that have text. */
private fun CharacterCard.greetings(character: String, user: String?): List<Greeting> {
    val first = listOf(Greeting(null, firstMessage)).filter { it.text.isNotBlank() }
    val others = writtenGreetings.orEmpty().mapIndexed { index, text -> Greeting(index + 1, text) }
    return (first + others).map { it.copy(text = it.text.replace("\r\n", "\n").withNames(character, user)) }
}
