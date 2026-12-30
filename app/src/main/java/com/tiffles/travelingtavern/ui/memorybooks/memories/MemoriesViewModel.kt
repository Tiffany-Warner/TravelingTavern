package com.tiffles.travelingtavern.ui.memorybooks.memories

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRun
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.SummariesRepository
import com.tiffles.travelingtavern.domain.repository.isChatLoading
import com.tiffles.travelingtavern.ui.memorybooks.OwnChat
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.merge
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the status line says: messages [first]–[last] are in memories, [newSince] came after. */
data class MemoryCoverage(val first: Int, val last: Int, val newSince: Int)

sealed interface MemoriesUiState {
    data object Loading : MemoriesUiState

    /** Couldn't read Memory Books' data (the page didn't answer, or has another chat open now). */
    data object Failed : MemoriesUiState

    /** No book to save into yet. [manual]: Memory Books picks it (Manual mode), in full SillyTavern. */
    data class NoBook(val manual: Boolean) : MemoriesUiState

    /**
     * The chat's Memory Book. [kinds]: the kinds present, for the filter chips (shown only when
     * more than one); [selected] the chip on; [cards] that kind's entries, newest first, without the
     * memories of other chats in the same book, which are [fromOtherChats], newest first.
     * [coverage]: null when there are no memories yet. [make]: the Make a memory button.
     * [summaryRun]: a summary that failed, or may have, with no Memory jobs to show it in.
     */
    data class Ready(
        val book: MemoryBook,
        val kinds: List<MemoryKind>,
        val selected: MemoryKind?,
        val cards: List<MemoryEntry>,
        val coverage: MemoryCoverage?,
        val make: MakeMemoryState = MakeMemoryState(block = null, from = 0, profile = null),
        val summaryRun: SummaryRun? = null,
        val fromOtherChats: List<MemoryEntry> = emptyList()
    ) : MemoriesUiState {
        val bookName: String get() = book.name.orEmpty()
    }
}

/** One-shot notices on the Memories screen, each following the user's own tap. */
sealed interface MemoriesEvent {
    /** The memory from Make a memory is in the book (previews off). */
    data object MemorySaved : MemoriesEvent

    /** Memory Books didn't take the Make a memory tap. */
    data object MakeFailed : MemoriesEvent

    /** Nothing was made: the chat is still being read. */
    data object ChatLoading : MemoriesEvent

    /** The summary from Make a summary is in the book. */
    data class SummarySaved(val kind: SummaryKind) : MemoriesEvent
}

/**
 * A chat's Memories: Memory Books' entries in the chat's Memory Book, read fresh when the screen
 * opens and again whenever the book is saved or one of Memory Books' jobs ends. Memories of other
 * chats sharing the book are a group of their own and never count for this chat; summaries, trackers and
 * clips carry no chat, so all show.
 * Make a memory runs Memory Books' own command, only from the user's tap.
 */
@HiltViewModel
class MemoriesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val memoryBooks: MemoryBooksRepository,
    private val summaries: SummariesRepository,
    characters: CharacterRepository,
    chat: ChatSessionRepository
) : ViewModel() {

    val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Memories.ARG_CHARACTER_ID])
    val chatFile: String = checkNotNull(savedStateHandle[Routes.FullScreen.Memories.ARG_CHAT_FILE])

    /** What the last read found: null while loading. */
    private val loaded = MutableStateFlow<Loaded?>(null)
    private val selectedKind = MutableStateFlow<MemoryKind?>(null)
    private val maker = MemoryMaker(memoryBooks, summaries, chat, characterId, chatFile)
    private val ownChat = OwnChat(characters, chat, characterId, chatFile, viewModelScope) { load(showLoading = loaded.value !is Loaded.Book) }

    val uiState: StateFlow<MemoriesUiState> =
        combine(loaded, selectedKind, maker.activity) { result, kind, now ->
            when (result) {
                null -> MemoriesUiState.Loading
                Loaded.Failed -> MemoriesUiState.Failed
                is Loaded.Book -> if (result.book.name == null) MemoriesUiState.NoBook(result.book.manual)
                else ready(result.book, kind, maker.state(result.book, now)).copy(summaryRun = now.run?.takeIf { it.state in SHOWN_RUNS })
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, MemoriesUiState.Loading)

    private val _events = Channel<MemoriesEvent>(Channel.BUFFERED)
    val events: Flow<MemoriesEvent> = _events.receiveAsFlow()

    private var loadJob: Job? = null
    private var checkJob: Job? = null

    init {
        load(showLoading = true)
        viewModelScope.launch {
            memoryBooks.bookChanged.collect { name ->
                val shown = (loaded.value as? Loaded.Book)?.book?.name
                if (shown == null || shown == name) load(showLoading = false)
            }
        }
        viewModelScope.launch { merge(maker.changes, maker.commandOver).collect { load(showLoading = false) } }
        viewModelScope.launch {
            summaries.run.collect { run ->
                if (run?.state == SummaryRunState.Saved && run.chatFile == chatFile && run.characterId == characterId) {
                    summaries.dismissRun()
                    _events.send(MemoriesEvent.SummarySaved(run.kind))
                }
            }
        }
    }

    fun retry() {
        viewModelScope.launch { if (ownChat.isOpenOrReopen()) load(showLoading = true) else loaded.value = null }
    }

    /** The screen is on view, maybe again: the page may have been loaded again meanwhile. */
    fun onShown() {
        ownChat.onShown()
        if (loaded.value == Loaded.Failed) retry()
    }

    fun onHidden() = ownChat.onHidden()

    /** Reads again without the loading state, e.g. after the chat's lorebook sheet closed. */
    fun refresh() = load(showLoading = false)

    fun selectKind(kind: MemoryKind) {
        selectedKind.value = kind
    }

    /** The user read that their summary failed, or may have. */
    fun dismissSummaryRun() = summaries.dismissRun()

    /** The user's tap on Make a memory: Memory Books makes one from the last memory to the newest message. */
    fun makeMemory() {
        val state = uiState.value as? MemoriesUiState.Ready ?: return
        if (!state.make.enabled) return
        viewModelScope.launch {
            // Memory Books makes it of whichever chat is open.
            if (!ownChat.isOpenOrReopen()) {
                _events.send(MemoriesEvent.ChatLoading)
                return@launch
            }
            val result = maker.make(state.book)
            if (result.isFailure) _events.send(if (result.isChatLoading()) MemoriesEvent.ChatLoading else MemoriesEvent.MakeFailed)
        }
    }

    /** [checks]: how often this was read again because Memory Books was still busy. */
    private fun load(showLoading: Boolean, checks: Int = 0) {
        loadJob?.cancel()
        checkJob?.cancel()
        if (showLoading) loaded.value = null
        loadJob = viewModelScope.launch {
            val book = memoryBooks.memoryBook(characterId, chatFile).getOrNull()
            when {
                book != null -> {
                    loaded.value = Loaded.Book(book)
                    if (book.processing) checkAgain(checks)
                    if (maker.noticeSaved(book)) _events.send(MemoriesEvent.MemorySaved)
                }
                // A failed re-read keeps what is shown.
                showLoading || loaded.value !is Loaded.Book -> loaded.value = Loaded.Failed
            }
        }
    }

    private fun checkAgain(checks: Int) {
        checkJob = viewModelScope.launch { if (maker.shouldCheckAgain(checks)) load(showLoading = false, checks + 1) }
    }

    private fun ready(book: MemoryBook, kind: MemoryKind?, make: MakeMemoryState): MemoriesUiState.Ready {
        val kinds = MemoryKind.entries.filter { k -> book.entries.any { it.kind == k } }
        val selected = kind?.takeIf { it in kinds } ?: kinds.firstOrNull()
        val (own, others) = book.entries.partition { it.kind != MemoryKind.Memory || maker.isThisChat(it) }
        return MemoriesUiState.Ready(
            book, kinds, selected, own.newestFirst(selected), coverage(book, own), make, fromOtherChats = others.newestFirst(selected)
        )
    }

    private fun List<MemoryEntry>.newestFirst(kind: MemoryKind?): List<MemoryEntry> = filter { it.kind == kind }
        .sortedWith(compareByDescending<MemoryEntry> { it.title.number ?: Int.MIN_VALUE }.thenByDescending { it.uid })

    /** [entries]: this chat's. */
    private fun coverage(book: MemoryBook, entries: List<MemoryEntry>): MemoryCoverage? {
        val boundary = book.boundary ?: return null
        val first = entries.filter { it.kind == MemoryKind.Memory }.mapNotNull { it.firstMessage }.minOrNull() ?: 0
        return MemoryCoverage(first = first, last = boundary, newSince = book.newMessages)
    }

    private companion object {
        /** The ends of a summary the screen has to tell; a saved one is a notice, a running one the Make line. */
        val SHOWN_RUNS = setOf(SummaryRunState.Failed, SummaryRunState.Unknown)
    }

    private sealed interface Loaded {
        data object Failed : Loaded
        data class Book(val book: MemoryBook) : Loaded
    }
}
