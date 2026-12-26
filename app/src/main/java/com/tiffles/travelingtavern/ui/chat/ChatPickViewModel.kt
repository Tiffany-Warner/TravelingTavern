package com.tiffles.travelingtavern.ui.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.isChatLoading
import com.tiffles.travelingtavern.ui.memorybooks.memories.MakeMemoryBlock
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A memory of the book the chosen range would overlap: its number (null when its title has none). */
data class PickOverlap(val number: Int?)

/**
 * Choosing messages for a memory. [first] / [last]: the chosen range's ends (message ids, null
 * until tapped). [overlap]: an earlier memory the range overlaps; Memory Books refuses that unless
 * [overlapAllowed]. [block]: a reply or a memory is running. [profile]: Memory Books' default
 * profile. [working]: Make memory is being handed over.
 */
data class ChatPickUiState(
    val first: Int? = null,
    val last: Int? = null,
    val overlap: PickOverlap? = null,
    val overlapAllowed: Boolean = false,
    val block: MakeMemoryBlock? = null,
    val profile: String? = null,
    val working: Boolean = false
) {
    /** Messages in the range, once both ends are chosen. */
    val count: Int? get() = if (first != null && last != null) last - first + 1 else null

    val canMake: Boolean
        get() = count != null && block == null && !working && (overlap == null || overlapAllowed)
}

/** One-shot notices while choosing messages. */
enum class ChatPickEvent {
    /** Memory Books' memories couldn't be read, so picking didn't start. */
    LoadFailed,

    /** Memory Books didn't take Make memory. */
    MakeFailed,

    /** Nothing was made: the chat is still being read. */
    ChatLoading
}

/**
 * Choosing messages for a memory in Chat: the page takes taps on the chat's messages and marks the
 * range; nothing changes in SillyTavern until Make memory, which runs Memory Books' own command for
 * those messages (the user's tap). Leaving, Back, a page reload or Make memory ends it.
 */
@HiltViewModel
class ChatPickViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val memoryBooks: MemoryBooksRepository,
    chat: ChatSessionRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Chat.ARG_CHARACTER_ID])

    /** Null while not picking. */
    private val picking = MutableStateFlow<Picking?>(null)
    private var chatFile: String? = null
    private var tapsJob: Job? = null
    private var startJob: Job? = null

    val uiState: StateFlow<ChatPickUiState?> =
        combine(picking, chat.generating, memoryBooks.jobs) { state, generating, jobs ->
            state ?: return@combine null
            val running = state.processing || jobs.any { it.state != MemoryJobState.Failed && it.chat.chatFile == chatFile }
            val block = when {
                generating -> MakeMemoryBlock.ReplyRunning
                running -> MakeMemoryBlock.MemoryRunning
                else -> null
            }
            ChatPickUiState(
                first = state.first,
                last = state.last,
                overlap = state.overlap(),
                overlapAllowed = state.overlapAllowed,
                block = block,
                profile = state.profile,
                working = state.working
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _events = Channel<ChatPickEvent>(Channel.BUFFERED)
    val events: Flow<ChatPickEvent> = _events.receiveAsFlow()

    init {
        // A page reload drops the page's marks and taps: picking ends with it (nothing to tell the page).
        viewModelScope.launch { memoryBooks.available.filter { !it }.collect { end() } }
    }

    /** Starts choosing messages in chat [file], with the First / Last tags' texts. */
    fun start(file: String, firstLabel: String, lastLabel: String) {
        if (picking.value != null || startJob?.isActive == true) return
        chatFile = file
        startJob = viewModelScope.launch {
            val book = memoryBooks.memoryBook(characterId, file).getOrNull()
            if (book == null) {
                _events.send(ChatPickEvent.LoadFailed)
                return@launch
            }
            // Memory Books checks a scene against every memory in the book that has a range.
            val memories = book.entries.filter { it.kind == MemoryKind.Memory }.mapNotNull { entry ->
                val from = entry.firstMessage
                val to = entry.lastMessage
                if (from != null && to != null) Memorized(from..to, entry.title.number) else null
            }
            picking.value = Picking(memories = memories, overlapAllowed = book.overlapAllowed, profile = book.profile, processing = book.processing)
            memoryBooks.startPicking(firstLabel, lastLabel)
            memoryBooks.showPicked(null, null, memories.map { it.range })
            tapsJob = launch { memoryBooks.pickedMessages.collect(::onTap) }
        }
    }

    /** Clear: no message chosen. */
    fun clear() = setRange(null, null)

    /** The user's tap on Make memory: Memory Books makes a memory of the chosen messages. */
    fun makeMemory() {
        val state = uiState.value ?: return
        val first = state.first ?: return
        val last = state.last ?: return
        if (!state.canMake) return
        picking.update { it?.copy(working = true) }
        viewModelScope.launch {
            val result = memoryBooks.makeMemory(first, last)
            if (result.isSuccess) {
                stop()
            } else {
                picking.update { it?.copy(working = false) }
                _events.send(if (result.isChatLoading()) ChatPickEvent.ChatLoading else ChatPickEvent.MakeFailed)
            }
        }
    }

    /** Ends picking (X, Back, leaving Chat), also one still starting: every mark goes from the chat. Nothing is made. */
    fun stop() {
        val starting = startJob?.isActive == true
        if (picking.value == null && tapsJob == null && !starting) return
        end()
        memoryBooks.stopPicking()
    }

    override fun onCleared() {
        if (picking.value != null) memoryBooks.stopPicking()
    }

    private fun end() {
        startJob?.cancel()
        startJob = null
        picking.value = null
        tapsJob?.cancel()
        tapsJob = null
    }

    private fun onTap(id: Int) {
        val state = picking.value ?: return
        val (first, last) = pickRange(state.first, state.last, id)
        setRange(first, last)
    }

    private fun setRange(first: Int?, last: Int?) {
        val state = picking.value ?: return
        picking.value = state.copy(first = first, last = last)
        viewModelScope.launch { memoryBooks.showPicked(first, last, state.memories.map { it.range }) }
    }

    /** A memory's messages and number. */
    private data class Memorized(val range: IntRange, val number: Int?)

    private data class Picking(
        val memories: List<Memorized>,
        val overlapAllowed: Boolean,
        val profile: String?,
        val processing: Boolean = false,
        val first: Int? = null,
        val last: Int? = null,
        val working: Boolean = false
    ) {
        fun overlap(): PickOverlap? {
            val from = first ?: return null
            val to = last ?: from
            return memories.firstOrNull { from <= it.range.last && to >= it.range.first }?.let { PickOverlap(it.number) }
        }
    }
}

/**
 * The range after a tap on message [tap]: the first tap sets the first message, the second the last
 * (in either order; the same message again makes a one-message range); after that a tap moves the
 * nearer end (the first one on a tie).
 */
internal fun pickRange(first: Int?, last: Int?, tap: Int): Pair<Int?, Int?> = when {
    first == null -> tap to null
    last == null -> minOf(first, tap) to maxOf(first, tap)
    abs(tap - first) <= abs(tap - last) -> minOf(tap, last) to maxOf(tap, last)
    else -> minOf(first, tap) to maxOf(first, tap)
}
