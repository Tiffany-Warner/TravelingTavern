package com.tiffles.travelingtavern.ui.memorybooks.summaries.make

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettingChange
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRequest
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import com.tiffles.travelingtavern.domain.model.memorybooks.SummarySource
import com.tiffles.travelingtavern.domain.model.memorybooks.SummarySources
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.repository.SummariesRepository
import com.tiffles.travelingtavern.ui.memorybooks.OwnChat
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Why the Make button is off. */
sealed interface MakeSummaryBlock {
    /** A SillyTavern pop-up waits for an answer in the chat. */
    data object PopupWaiting : MakeSummaryBlock

    /** A reply is being written. */
    data object ReplyRunning : MakeSummaryBlock

    /** Memory Books is making something for this chat, or a summary was just started. */
    data object Working : MakeSummaryBlock

    /** The book has nothing this kind can be made from. */
    data object NoSources : MakeSummaryBlock

    /** The book has [missing] entries fewer than Memory Books wants. */
    data class BelowMinimum(val missing: Int) : MakeSummaryBlock

    data object NothingTicked : MakeSummaryBlock
}

sealed interface MakeSummaryUiState {
    data object Loading : MakeSummaryUiState

    /** Couldn't read what a summary can be made from. */
    data object Failed : MakeSummaryUiState

    /**
     * One summary to make from [bookName]'s entries. [kinds]: the chips, [selected] the one on.
     * [own]: the entries it can be made from, [others] those from other chats' memories, both oldest
     * first; [ticked] the uids it will use. [mayBeOtherChats]: some of [own] can come from another
     * chat (a summary doesn't say). [minimum]: how many entries Memory Books wants the book to have.
     * [block]: why Make is off, null when it is on; [working]: a tap is being handed over.
     */
    data class Ready(
        val bookName: String,
        val manual: Boolean,
        val kinds: List<SummaryKind>,
        val selected: SummaryKind,
        val own: List<SummarySource>,
        val others: List<SummarySource>,
        val ticked: Set<Int>,
        val mayBeOtherChats: Boolean,
        val minimum: Int,
        val review: Boolean,
        val originalsOff: Boolean,
        val block: MakeSummaryBlock?,
        val working: Boolean = false
    ) : MakeSummaryUiState {
        /** How many entries the book has for this kind: what [minimum] counts. */
        val available: Int get() = own.size + others.size
        val allTicked: Boolean get() = ticked.size == available
        val canMake: Boolean get() = block == null && !working
    }
}

/** One-shot events of the Make a summary screen, each following the user's own tap. */
enum class MakeSummaryEvent {
    /** Memory Books has it (or it can't be told): back to Memories, which shows the rest. */
    Started,

    /** Not started: what it was to be made from changed; the list was read again. */
    Changed,

    /** Not started: a pop-up, a reply or another job is in the way. */
    Busy,

    /** Not started: the chat is still being read. */
    ChatLoading,

    /** Not started: the page has another chat open. */
    NotOpen,

    /** Not started. */
    Failed,

    /** The minimum or the review switch couldn't be saved. */
    NotSaved
}

/**
 * Make a summary: picks what one Arc, Chapter … is made from, as Memory Books offers it, and starts
 * it there. Read fresh when the screen opens and whenever the book or Memory Books' work changes; the
 * user's own ticks stay through a re-read. Memory Books' model is asked only after a tap on Make.
 */
@HiltViewModel
class MakeSummaryViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val summaries: SummariesRepository,
    private val memoryBooks: MemoryBooksRepository,
    private val settings: MemoryBooksSettingsRepository,
    characters: CharacterRepository,
    chat: ChatSessionRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.MakeSummary.ARG_CHARACTER_ID])
    private val chatFile: String = checkNotNull(savedStateHandle[Routes.FullScreen.MakeSummary.ARG_CHAT_FILE])

    private val loaded = MutableStateFlow<Loaded>(Loaded.Loading)
    private val choice = MutableStateFlow(Choice(kind = savedStateHandle.get<String>(Routes.FullScreen.MakeSummary.ARG_KIND).toKind()))
    private val ownChat = OwnChat(characters, chat, characterId, chatFile, viewModelScope) { load(showLoading = loaded.value !is Loaded.Found) }

    /** What is in the way of a start right now, before looking at the entries. */
    private val inTheWay: Flow<MakeSummaryBlock?> =
        combine(chat.generating, memoryBooks.jobs, memoryBooks.popupWaiting, summaries.run) { generating, jobs, waiting, run ->
            when {
                waiting -> MakeSummaryBlock.PopupWaiting
                generating -> MakeSummaryBlock.ReplyRunning
                run?.state == SummaryRunState.Running ||
                    jobs.any { it.state != MemoryJobState.Failed && it.chat.chatFile == chatFile } -> MakeSummaryBlock.Working
                else -> null
            }
        }

    val uiState: StateFlow<MakeSummaryUiState> = combine(loaded, choice, inTheWay) { result, choice, block ->
        when (result) {
            Loaded.Loading -> MakeSummaryUiState.Loading
            Loaded.Failed -> MakeSummaryUiState.Failed
            is Loaded.Found -> ready(result.bookName, result.sources, choice, block)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, MakeSummaryUiState.Loading)

    private val _events = Channel<MakeSummaryEvent>(Channel.BUFFERED)
    val events: Flow<MakeSummaryEvent> = _events.receiveAsFlow()

    private var loadJob: Job? = null

    init {
        load(showLoading = true)
        viewModelScope.launch {
            merge(
                memoryBooks.bookChanged,
                memoryBooks.jobs.map { jobs -> jobs.map { it.id to it.state }.toSet() }.distinctUntilChanged().drop(1),
                memoryBooks.popupWaiting.drop(1)
            ).collect { load(showLoading = false) }
        }
    }

    fun retry() {
        viewModelScope.launch { if (ownChat.isOpenOrReopen()) load(showLoading = true) else loaded.value = Loaded.Loading }
    }

    /** The screen is on view, maybe again: the page may have been loaded again meanwhile. */
    fun onShown() {
        ownChat.onShown()
        if (loaded.value == Loaded.Failed) retry()
    }

    fun onHidden() = ownChat.onHidden()

    fun selectKind(kind: SummaryKind) = choice.update { it.copy(kind = kind) }

    fun setTicked(uid: Int, ticked: Boolean) = choice.update { it.copy(ticks = it.ticks + (uid to ticked)) }

    /** Select all, or Select none when every entry is ticked. */
    fun toggleAll() {
        val state = uiState.value as? MakeSummaryUiState.Ready ?: return
        val ticks = (state.own + state.others).associate { it.uid to !state.allTicked }
        choice.update { it.copy(ticks = it.ticks + ticks) }
    }

    fun setOriginalsOff(off: Boolean) = choice.update { it.copy(originalsOff = off) }

    /** Memory Books' own setting, saved at once; back to what it was when that fails. */
    fun setReview(on: Boolean) = save(choice.value.copy(review = on)) { settings.set(MemoryBooksSettingChange.ReviewSummaries(on)) }

    /** Lowers Memory Books' minimum for the shown kind to what the book has. */
    fun lowerMinimum() {
        val state = uiState.value as? MakeSummaryUiState.Ready ?: return
        if (state.available == 0 || state.available >= state.minimum) return
        save(choice.value) { settings.setSummaryMinimum(state.selected, state.available) }
    }

    /** Saves one Memory Books setting while showing [meanwhile], then reads everything again. */
    private fun save(meanwhile: Choice, write: suspend () -> Result<*>) {
        if (choice.value.working) return
        choice.value = meanwhile.copy(working = true)
        viewModelScope.launch {
            val saved = write().isSuccess
            val fresh = read()
            // Saved but not read back: what was read before is the old value.
            choice.update { it.copy(working = false, review = it.review.takeIf { saved && !fresh }) }
            if (!saved) _events.send(MakeSummaryEvent.NotSaved)
        }
    }

    /** The user's tap on Make: exactly what the screen shows. A refusal reads the list again and starts nothing. */
    fun make() {
        val state = uiState.value as? MakeSummaryUiState.Ready ?: return
        if (!state.canMake) return
        choice.update { it.copy(working = true) }
        viewModelScope.launch {
            val failure = summaries.make(state.toRequest()).exceptionOrNull()
            if (failure == null) {
                _events.send(MakeSummaryEvent.Started)
                return@launch
            }
            val fresh = read()
            choice.update { it.copy(working = false, review = it.review.takeUnless { fresh }) }
            _events.send(
                when ((failure as? MemoryBooksException)?.failure) {
                    MemoryBooksFailure.Changed -> MakeSummaryEvent.Changed
                    MemoryBooksFailure.Busy -> MakeSummaryEvent.Busy
                    MemoryBooksFailure.ChatLoading -> MakeSummaryEvent.ChatLoading
                    MemoryBooksFailure.NotOpen -> MakeSummaryEvent.NotOpen
                    else -> MakeSummaryEvent.Failed
                }
            )
        }
    }

    private fun MakeSummaryUiState.Ready.toRequest() = SummaryRequest(
        characterId = characterId,
        chatFile = chatFile,
        book = bookName,
        kind = selected,
        entries = (own + others).filter { it.uid in ticked },
        originalsOff = originalsOff,
        review = review
    )

    private fun load(showLoading: Boolean) {
        loadJob?.cancel()
        if (showLoading) loaded.value = Loaded.Loading
        loadJob = viewModelScope.launch {
            if (read()) choice.update { if (it.working) it else it.copy(review = null) }
        }
    }

    /** False when it couldn't be read. A failed re-read keeps what is shown: the page checks everything again before it starts one. */
    private suspend fun read(): Boolean {
        val sources = summaries.sources(characterId, chatFile).getOrNull()
        val book = sources?.book
        if (sources != null && book != null && sources.canMake) loaded.value = Loaded.Found(book, sources)
        else if (sources != null || loaded.value !is Loaded.Found) loaded.value = Loaded.Failed
        return sources != null
    }

    private fun ready(book: String, sources: SummarySources, choice: Choice, inTheWay: MakeSummaryBlock?): MakeSummaryUiState.Ready {
        val kinds = SummaryKind.entries.filter { it in ALWAYS_SHOWN || sources.forKind(it).isNotEmpty() }
        val kind = choice.kind.takeIf { it in kinds } ?: SummaryKind.Arc
        val entries = sources.forKind(kind)
        val (own, others) = entries.partition { it.chatFile == null || it.chatFile == chatFile }
        val ticked = own.filter { choice.ticks[it.uid] ?: true } + others.filter { choice.ticks[it.uid] ?: false }
        val minimum = sources.minimums[kind] ?: 1
        return MakeSummaryUiState.Ready(
            bookName = book,
            manual = sources.manual,
            kinds = kinds,
            selected = kind,
            own = own,
            others = others,
            ticked = ticked.map { it.uid }.toSet(),
            mayBeOtherChats = kind.source != null && sources.otherChats && entries.isNotEmpty(),
            minimum = minimum,
            review = choice.review ?: sources.review,
            originalsOff = choice.originalsOff,
            block = inTheWay ?: when {
                sources.busy -> MakeSummaryBlock.Working
                entries.isEmpty() -> MakeSummaryBlock.NoSources
                entries.size < minimum -> MakeSummaryBlock.BelowMinimum(minimum - entries.size)
                ticked.isEmpty() -> MakeSummaryBlock.NothingTicked
                else -> null
            },
            working = choice.working
        )
    }

    /**
     * The user's picks: the [kind], their own [ticks] by uid (the rest keep their first state), the
     * originals switch, and [review] until it has been read back. [working]: a save or a start is on its way.
     */
    private data class Choice(
        val kind: SummaryKind = SummaryKind.Arc,
        val ticks: Map<Int, Boolean> = emptyMap(),
        val originalsOff: Boolean = true,
        val review: Boolean? = null,
        val working: Boolean = false
    )

    private sealed interface Loaded {
        data object Loading : Loaded
        data object Failed : Loaded
        data class Found(val bookName: String, val sources: SummarySources) : Loaded
    }

    private companion object {
        fun String?.toKind(): SummaryKind = SummaryKind.entries.find { it.name == this } ?: SummaryKind.Arc

        /** The kinds offered even with nothing to make them from; a higher one shows once there is. */
        val ALWAYS_SHOWN = setOf(SummaryKind.Arc, SummaryKind.Chapter)
    }
}
