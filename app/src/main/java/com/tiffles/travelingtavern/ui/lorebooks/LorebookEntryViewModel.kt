package com.tiffles.travelingtavern.ui.lorebooks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookKeywords
import com.tiffles.travelingtavern.domain.repository.LorebookException
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.usecase.lorebooks.DeleteLorebookEntryUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebookEntriesUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.SaveLorebookEntryUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The editable fields, as typed. [keywords] are the finished keywords (the chips), exactly as loaded
 * or added; [keywordLine] is the text still being typed after them, saved as keywords too.
 */
data class EntryForm(
    val title: String = "",
    val keywords: List<String> = emptyList(),
    val keywordLine: String = "",
    val content: String = "",
    val enabled: Boolean = true
)

sealed interface LorebookEntryUiState {
    data object Loading : LorebookEntryUiState
    data object NotFound : LorebookEntryUiState
    data object LoadFailed : LorebookEntryUiState

    /**
     * [original] is the form as loaded (empty for a new entry). [tokenCount] is for the content
     * field; null until SillyTavern has counted. [showDiscard]: Back asked whether to throw away
     * the changes. [addedKeywords]: keywords added since the screen opened, which stay visible while
     * the keyword field is collapsed. [editedAt]: where the chip tapped for editing was, so the edited
     * keyword goes back to its place.
     */
    data class Editing(
        val form: EntryForm,
        val isNew: Boolean,
        val original: EntryForm = form,
        val isWorking: Boolean = false,
        val tokenCount: Int? = null,
        val showDiscard: Boolean = false,
        val addedKeywords: Set<String> = emptySet(),
        val editedAt: Int? = null
    ) : LorebookEntryUiState {
        /** The form as Save would save it: text left in the keyword line added as keywords. */
        val committedForm: EntryForm get() = withKeywords(LorebookKeywords.split(form.keywordLine), line = "").form

        /** Something was typed that isn't saved (a chip tapped for editing and left as it was is not). */
        val hasChanges: Boolean get() = committedForm != original

        /**
         * Adds the new ones of [added] as chips and sets the keyword line to [line]. The first new one
         * goes where the chip being edited was ([editedAt]), the rest at the
         * end; all of them are remembered as added.
         */
        fun withKeywords(added: List<String>, line: String): LorebookEntryUiState.Editing {
            val new = LorebookKeywords.merge(form.keywords, added).drop(form.keywords.size)
            if (new.isEmpty()) return copy(form = form.copy(keywordLine = line))
            val at = editedAt?.coerceAtMost(form.keywords.size)
            val keywords = if (at == null) form.keywords + new
            else form.keywords.take(at) + new.first() + form.keywords.drop(at) + new.drop(1)
            return copy(
                form = form.copy(keywords = keywords, keywordLine = line),
                addedKeywords = addedKeywords + new,
                editedAt = null
            )
        }
    }
}

@OptIn(FlowPreview::class)
@HiltViewModel
class LorebookEntryViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getEntries: GetLorebookEntriesUseCase,
    private val saveEntry: SaveLorebookEntryUseCase,
    private val deleteEntry: DeleteLorebookEntryUseCase,
    private val repository: LorebookRepository
) : ViewModel() {

    val lorebook: String = checkNotNull(savedStateHandle[Routes.FullScreen.LorebookEntry.ARG_NAME])
    private val uid: Int? = checkNotNull(savedStateHandle.get<Int>(Routes.FullScreen.LorebookEntry.ARG_UID))
        .takeIf { it != Routes.FullScreen.LorebookEntry.NEW_ENTRY }

    private val _uiState = MutableStateFlow<LorebookEntryUiState>(
        if (uid == null) LorebookEntryUiState.Editing(EntryForm(), isNew = true) else LorebookEntryUiState.Loading
    )
    val uiState: StateFlow<LorebookEntryUiState> = _uiState.asStateFlow()

    private val _done = Channel<Unit>(Channel.BUFFERED)

    /** One-shot: saved, deleted, or Back with nothing to lose; leave the screen. */
    val done: Flow<Unit> = _done.receiveAsFlow()

    private val _actionFailed = Channel<LorebookFailure>(Channel.BUFFERED)

    /** A save or delete failed; [LorebookFailure.MaybeSaved]: a new entry got no answer in time. */
    val actionFailed: Flow<LorebookFailure> = _actionFailed.receiveAsFlow()

    private var loadJob: Job? = null

    init {
        if (uid != null) {
            load(uid)
            // A load that failed (e.g. while the page was parked) tries again once a fresh page is
            // ready, such as after Use here. Only from the error: never while editing, so typing
            // is never replaced.
            viewModelScope.launch {
                repository.pageReady.collect { if (_uiState.value is LorebookEntryUiState.LoadFailed) load(uid) }
            }
        }
        countTokensWhileEditing()
    }

    fun retry() {
        if (uid != null) load(uid)
    }

    fun update(form: EntryForm) {
        _uiState.update { if (it is LorebookEntryUiState.Editing) it.copy(form = form) else it }
    }

    /**
     * The keyword line's text after an edit. Keywords a comma has finished become chips, or every
     * keyword in it when [pasted]; returns the text that stays in the line (without leading spaces,
     * so a space typed after a comma leaves the line empty).
     */
    fun typeKeywords(line: String, pasted: Boolean): String {
        val state = _uiState.value as? LorebookEntryUiState.Editing ?: return line
        val (finished, rest) = if (pasted) LorebookKeywords.Tokens(LorebookKeywords.split(line), "")
        else LorebookKeywords.takeFinished(line)
        val kept = rest.trimStart()
        _uiState.value = state.withKeywords(finished, line = kept)
        return kept
    }

    /** Enter or Done in the keyword line: everything in it becomes chips and the line empties. */
    fun commitKeywordLine() {
        _uiState.update { state ->
            if (state is LorebookEntryUiState.Editing) {
                state.withKeywords(LorebookKeywords.split(state.form.keywordLine), line = "").copy(editedAt = null)
            } else {
                state
            }
        }
    }

    fun removeKeyword(keyword: String) {
        _uiState.update { state ->
            if (state !is LorebookEntryUiState.Editing) return@update state
            val index = state.form.keywords.indexOf(keyword)
            if (index < 0) return@update state
            state.copy(
                form = state.form.copy(keywords = state.form.keywords - keyword),
                editedAt = state.editedAt?.let { if (index < it) it - 1 else it }
            )
        }
    }

    /**
     * A tapped chip goes back into the line to be edited; the first keyword finished in the line then
     * takes its place. Text already in the line becomes chips first, so nothing typed is lost.
     */
    fun editKeyword(keyword: String) {
        _uiState.update { state ->
            if (state !is LorebookEntryUiState.Editing) return@update state
            val committed = state.withKeywords(LorebookKeywords.split(state.form.keywordLine), line = keyword)
            val index = committed.form.keywords.indexOf(keyword)
            if (index < 0) return@update committed
            committed.copy(form = committed.form.copy(keywords = committed.form.keywords - keyword), editedAt = index)
        }
    }

    fun save() {
        val state = _uiState.value as? LorebookEntryUiState.Editing ?: return
        if (state.isWorking) return
        _uiState.value = state.copy(isWorking = true)
        viewModelScope.launch {
            saveEntry(lorebook, state.committedForm.toEntry())
                .onSuccess { _done.send(Unit) }
                .onFailure { fail(it) }
        }
    }

    fun delete() {
        val state = _uiState.value as? LorebookEntryUiState.Editing ?: return
        if (state.isWorking || uid == null) return
        _uiState.value = state.copy(isWorking = true)
        viewModelScope.launch {
            deleteEntry(lorebook, uid)
                .onSuccess { _done.send(Unit) }
                .onFailure { fail(it) }
        }
    }

    /**
     * Back: asks first when changes would be thrown away. While saving or deleting there is
     * nothing to discard, so it just leaves. Back never waits.
     */
    fun back() {
        val state = _uiState.value
        if (state is LorebookEntryUiState.Editing && state.hasChanges && !state.isWorking) {
            _uiState.value = state.copy(showDiscard = true)
        } else {
            _done.trySend(Unit)
        }
    }

    fun keepEditing() = hideDiscard()

    fun discard() {
        hideDiscard()
        _done.trySend(Unit)
    }

    private fun hideDiscard() =
        _uiState.update { if (it is LorebookEntryUiState.Editing) it.copy(showDiscard = false) else it }

    private suspend fun fail(error: Throwable) {
        _uiState.update { if (it is LorebookEntryUiState.Editing) it.copy(isWorking = false) else it }
        _actionFailed.send((error as? LorebookException)?.failure ?: LorebookFailure.Failed)
    }

    /** Reads the entry; a newer read replaces one still running. */
    private fun load(uid: Int) {
        loadJob?.cancel()
        _uiState.value = LorebookEntryUiState.Loading
        loadJob = viewModelScope.launch {
            _uiState.value = getEntries(lorebook).fold(
                onSuccess = { entries -> entries.firstOrNull { it.uid == uid }?.let(::editing) ?: LorebookEntryUiState.NotFound },
                onFailure = {
                    if ((it as? LorebookException)?.failure == LorebookFailure.NotFound) LorebookEntryUiState.NotFound
                    else LorebookEntryUiState.LoadFailed
                }
            )
        }
    }

    private fun editing(entry: LorebookEntry) = LorebookEntryUiState.Editing(
        form = EntryForm(title = entry.title, keywords = entry.keywords, content = entry.content, enabled = entry.enabled),
        isNew = false
    )

    /** The loaded keywords are saved as they are, never re-split. */
    private fun EntryForm.toEntry() = LorebookEntry(
        uid = uid,
        title = title,
        keywords = keywords,
        content = content,
        enabled = enabled
    )

    private fun countTokensWhileEditing() {
        viewModelScope.launch {
            _uiState.filterIsInstance<LorebookEntryUiState.Editing>()
                .map { it.form.content }
                .distinctUntilChanged()
                .debounce(TOKEN_DEBOUNCE)
                .collect { content ->
                    val count = if (content.isEmpty()) 0 else repository.countTokens(content)
                    _uiState.update { if (it is LorebookEntryUiState.Editing) it.copy(tokenCount = count) else it }
                }
        }
    }

    private companion object {
        val TOKEN_DEBOUNCE = 500.milliseconds
    }
}
