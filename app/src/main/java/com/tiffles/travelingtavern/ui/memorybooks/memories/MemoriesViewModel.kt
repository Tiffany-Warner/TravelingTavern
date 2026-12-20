package com.tiffles.travelingtavern.ui.memorybooks.memories

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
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
     * more than one); [selected] the chip on; [cards] that kind's entries, newest first.
     * [coverage]: null when there are no memories yet.
     */
    data class Ready(
        val book: MemoryBook,
        val kinds: List<MemoryKind>,
        val selected: MemoryKind?,
        val cards: List<MemoryEntry>,
        val coverage: MemoryCoverage?
    ) : MemoriesUiState {
        val bookName: String get() = book.name.orEmpty()
    }
}

/**
 * A chat's Memories: Memory Books' entries in the chat's Memory Book, read fresh when the screen
 * opens and again whenever the book is saved or one of Memory Books' jobs ends. Memories of other
 * chats sharing the book are left out; summaries, trackers and clips carry no chat, so all show.
 */
@HiltViewModel
class MemoriesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val memoryBooks: MemoryBooksRepository
) : ViewModel() {

    val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Memories.ARG_CHARACTER_ID])
    val chatFile: String = checkNotNull(savedStateHandle[Routes.FullScreen.Memories.ARG_CHAT_FILE])

    private val _uiState = MutableStateFlow<MemoriesUiState>(MemoriesUiState.Loading)
    val uiState: StateFlow<MemoriesUiState> = _uiState.asStateFlow()

    private var selectedKind: MemoryKind? = null
    private var loadJob: Job? = null

    init {
        load(showLoading = true)
        viewModelScope.launch {
            memoryBooks.bookChanged.collect { name ->
                val shown = (_uiState.value as? MemoriesUiState.Ready)?.book?.name
                if (shown == null || shown == name) load(showLoading = false)
            }
        }
        // A job that ends (saved, failed or canceled) moves the boundary or adds an entry.
        viewModelScope.launch {
            memoryBooks.jobs.map { jobs -> jobs.map { it.id }.toSet() }.distinctUntilChanged().drop(1).collect { load(showLoading = false) }
        }
    }

    fun retry() = load(showLoading = true)

    /** Reads again without the loading state, e.g. after the chat's lorebook sheet closed. */
    fun refresh() = load(showLoading = false)

    fun selectKind(kind: MemoryKind) {
        selectedKind = kind
        _uiState.update { state -> if (state is MemoriesUiState.Ready) ready(state.book) else state }
    }

    private fun load(showLoading: Boolean) {
        loadJob?.cancel()
        if (showLoading) _uiState.value = MemoriesUiState.Loading
        loadJob = viewModelScope.launch {
            val result = memoryBooks.memoryBook(characterId, chatFile)
            val book = result.getOrNull()
            _uiState.value = when {
                book == null -> if (_uiState.value is MemoriesUiState.Ready && !showLoading) _uiState.value else MemoriesUiState.Failed
                book.name == null -> MemoriesUiState.NoBook(manual = book.manual)
                else -> ready(book)
            }
        }
    }

    private fun ready(book: MemoryBook): MemoriesUiState.Ready {
        val entries = book.entries.filter { it.kind != MemoryKind.Memory || it.chatFile == null || it.chatFile == chatFile }
        val kinds = MemoryKind.entries.filter { kind -> entries.any { it.kind == kind } }
        val selected = selectedKind?.takeIf { it in kinds } ?: kinds.firstOrNull()
        val cards = entries.filter { it.kind == selected }
            .sortedWith(compareByDescending<MemoryEntry> { it.title.number ?: Int.MIN_VALUE }.thenByDescending { it.uid })
        return MemoriesUiState.Ready(book, kinds, selected, cards, coverage(book, entries))
    }

    private fun coverage(book: MemoryBook, entries: List<MemoryEntry>): MemoryCoverage? {
        val boundary = book.boundary ?: return null
        val first = entries.filter { it.kind == MemoryKind.Memory }.mapNotNull { it.firstMessage }.minOrNull() ?: 0
        return MemoryCoverage(first = first, last = boundary, newSince = book.newMessages)
    }
}
