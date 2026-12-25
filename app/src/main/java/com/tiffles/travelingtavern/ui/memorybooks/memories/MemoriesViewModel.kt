package com.tiffles.travelingtavern.ui.memorybooks.memories

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJob
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRun
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.SummariesRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What the status line says: messages [first]–[last] are in memories, [newSince] came after. */
data class MemoryCoverage(val first: Int, val last: Int, val newSince: Int)

/** Why Make a memory is off right now. */
enum class MakeMemoryBlock {
    /** A SillyTavern pop-up waits for an answer in the chat. */
    PopupWaiting,

    /** A reply is being written. */
    ReplyRunning,

    /** Memory Books is already making one for this chat. */
    MemoryRunning,

    /** Memory Books is making something else for this chat, such as a summary. */
    OtherRunning,

    /** Nothing after the last memory. */
    NothingNew
}

/**
 * The Make a memory button: off with [block], else it makes a memory from message [from] to the
 * newest with the chat's Memory Books profile [profile]. [working]: the tap is being handed over.
 */
data class MakeMemoryState(val block: MakeMemoryBlock?, val from: Int, val profile: String?, val working: Boolean = false) {
    val enabled: Boolean get() = block == null && !working
}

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
    chat: ChatSessionRepository
) : ViewModel() {

    val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Memories.ARG_CHARACTER_ID])
    val chatFile: String = checkNotNull(savedStateHandle[Routes.FullScreen.Memories.ARG_CHAT_FILE])

    /** What the last read found: null while loading. */
    private val loaded = MutableStateFlow<Loaded?>(null)
    private val selectedKind = MutableStateFlow<MemoryKind?>(null)
    private val making = MutableStateFlow(false)

    /** What Memory Books and SillyTavern are doing now. */
    private val activity: Flow<Activity> =
        combine(chat.generating, memoryBooks.jobs, memoryBooks.popupWaiting, summaries.run, making) { generating, jobs, waiting, run, working ->
            Activity(generating, jobs.filter { it.chat.chatFile == chatFile }, waiting, run?.takeIf { it.chatFile == chatFile && it.characterId == characterId }, working)
        }

    val uiState: StateFlow<MemoriesUiState> =
        combine(loaded, selectedKind, activity) { result, kind, now ->
            when (result) {
                null -> MemoriesUiState.Loading
                Loaded.Failed -> MemoriesUiState.Failed
                is Loaded.Book -> if (result.book.name == null) MemoriesUiState.NoBook(result.book.manual)
                else ready(result.book, kind, makeState(result.book, now)).copy(summaryRun = now.run?.takeIf { it.state in SHOWN_RUNS })
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, MemoriesUiState.Loading)

    private val _events = Channel<MemoriesEvent>(Channel.BUFFERED)
    val events: Flow<MemoriesEvent> = _events.receiveAsFlow()

    /** This chat's memories when Make a memory was tapped with previews off; null when none is awaited. */
    private var awaitedAfter: Int? = null
    private var loadJob: Job? = null

    init {
        load(showLoading = true)
        viewModelScope.launch {
            memoryBooks.bookChanged.collect { name ->
                val shown = (loaded.value as? Loaded.Book)?.book?.name
                if (shown == null || shown == name) load(showLoading = false)
            }
        }
        // A job that ends (saved, failed or canceled) moves the boundary or adds an entry.
        viewModelScope.launch {
            memoryBooks.jobs.map { jobs -> jobs.map { it.id to it.state }.toSet() }.distinctUntilChanged().drop(1).collect { load(showLoading = false) }
        }
        // The answer to a pop-up can end what Memory Books was doing.
        viewModelScope.launch { memoryBooks.popupWaiting.drop(1).collect { load(showLoading = false) } }
        viewModelScope.launch {
            summaries.run.collect { run ->
                if (run?.state == SummaryRunState.Saved && run.chatFile == chatFile && run.characterId == characterId) {
                    summaries.dismissRun()
                    _events.send(MemoriesEvent.SummarySaved(run.kind))
                }
            }
        }
    }

    fun retry() = load(showLoading = true)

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
        making.value = true
        val before = memoryBooks.jobs.value.map { it.id }.toSet()
        viewModelScope.launch {
            val result = memoryBooks.makeMemory()
            if (result.isSuccess) {
                if (!state.book.previews) awaitedAfter = memoriesOfThisChat(state.book)
                // Memory Books doesn't refuse a second /nextmemory while a job runs: stay off until
                // its job shows (or the book changes), with a bound.
                withTimeoutOrNull(JOB_SHOW_LIMIT) {
                    val newJob = memoryBooks.jobs.filter { jobs ->
                        jobs.any { it.id !in before && it.state != MemoryJobState.Failed && it.chat.chatFile == chatFile }
                    }
                    merge<Any>(newJob, memoryBooks.bookChanged).first()
                }
                making.value = false
            } else {
                making.value = false
                _events.send(MemoriesEvent.MakeFailed)
            }
        }
    }

    private fun load(showLoading: Boolean) {
        loadJob?.cancel()
        if (showLoading) loaded.value = null
        loadJob = viewModelScope.launch {
            val book = memoryBooks.memoryBook(characterId, chatFile).getOrNull()
            when {
                book != null -> {
                    loaded.value = Loaded.Book(book)
                    noticeSaved(book)
                }
                // A failed re-read keeps what is shown.
                showLoading || loaded.value !is Loaded.Book -> loaded.value = Loaded.Failed
            }
        }
    }

    private suspend fun noticeSaved(book: MemoryBook) {
        val before = awaitedAfter ?: return
        if (memoriesOfThisChat(book) > before) {
            awaitedAfter = null
            _events.send(MemoriesEvent.MemorySaved)
        }
    }

    private fun memoriesOfThisChat(book: MemoryBook): Int = book.entries.count { it.kind == MemoryKind.Memory && isThisChat(it) }

    private fun isThisChat(entry: MemoryEntry): Boolean = entry.chatFile == null || entry.chatFile == chatFile

    private fun makeState(book: MemoryBook, now: Activity): MakeMemoryState {
        val running = now.jobs.filter { it.state != MemoryJobState.Failed }
        val otherRunning = now.run?.state == SummaryRunState.Running || running.any { it.kind != MemoryJobKind.Memory }
        val block = when {
            // Before the others: Memory Books counts as busy while it waits behind its own pop-up.
            now.popupWaiting -> MakeMemoryBlock.PopupWaiting
            now.generating -> MakeMemoryBlock.ReplyRunning
            running.any { it.kind == MemoryJobKind.Memory } -> MakeMemoryBlock.MemoryRunning
            otherRunning -> MakeMemoryBlock.OtherRunning
            book.processing -> MakeMemoryBlock.MemoryRunning
            book.newMessages == 0 -> MakeMemoryBlock.NothingNew
            else -> null
        }
        return MakeMemoryState(block = block, from = (book.boundary ?: -1) + 1, profile = book.profile, working = now.working)
    }

    private fun ready(book: MemoryBook, kind: MemoryKind?, make: MakeMemoryState): MemoriesUiState.Ready {
        val kinds = MemoryKind.entries.filter { k -> book.entries.any { it.kind == k } }
        val selected = kind?.takeIf { it in kinds } ?: kinds.firstOrNull()
        val (own, others) = book.entries.partition { it.kind != MemoryKind.Memory || isThisChat(it) }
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
        val JOB_SHOW_LIMIT = 10.seconds

        /** The ends of a summary the screen has to tell; a saved one is a notice, a running one the Make line. */
        val SHOWN_RUNS = setOf(SummaryRunState.Failed, SummaryRunState.Unknown)
    }

    /** [jobs] and [run]: this chat's. [working]: a Make a memory tap is being handed over. */
    private data class Activity(
        val generating: Boolean,
        val jobs: List<MemoryJob>,
        val popupWaiting: Boolean,
        val run: SummaryRun?,
        val working: Boolean
    )

    private sealed interface Loaded {
        data object Failed : Loaded
        data class Book(val book: MemoryBook) : Loaded
    }
}
