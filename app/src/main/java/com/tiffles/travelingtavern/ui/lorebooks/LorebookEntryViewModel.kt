package com.tiffles.travelingtavern.ui.lorebooks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.repository.LorebookException
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.TokenCounter
import com.tiffles.travelingtavern.domain.usecase.lorebooks.DeleteLorebookEntryUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebookEntriesUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.SaveLorebookEntryUseCase
import com.tiffles.travelingtavern.ui.components.EditorDraft
import com.tiffles.travelingtavern.ui.components.EntryDraft
import com.tiffles.travelingtavern.ui.components.EntryForm
import com.tiffles.travelingtavern.ui.components.KeywordDraft
import com.tiffles.travelingtavern.ui.components.dialogs.ChangedElsewhere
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

sealed interface LorebookEntryUiState {
    data object Loading : LorebookEntryUiState
    data object NotFound : LorebookEntryUiState
    data object LoadFailed : LorebookEntryUiState

    /**
     * [original] is the form as loaded (empty for a new entry). [tokenCount] is for the content
     * field; null until SillyTavern has counted. [showDiscard]: Back asked whether to throw away
     * the changes. [addedKeywords]: keywords added since the screen opened, which stay visible while
     * the keyword field is collapsed. [editedAt]: where the chip tapped for editing was, so the edited
     * keyword goes back to its place. [changed]: the entry was saved somewhere else since it was loaded,
     * and the user is asked whether to go on.
     */
    data class Editing(
        val form: EntryForm,
        val isNew: Boolean,
        val original: EntryForm = form,
        val isWorking: Boolean = false,
        val tokenCount: Int? = null,
        val showDiscard: Boolean = false,
        val addedKeywords: Set<String> = emptySet(),
        val editedAt: Int? = null,
        val changed: ChangedElsewhere? = null
    ) : LorebookEntryUiState {
        /** The form as Save would save it: text left in the keyword line added as keywords. */
        val committedForm: EntryForm get() = form.copy(keywords = keywordDraft.committed, keywordLine = "")

        /** Something was typed that isn't saved (a chip tapped for editing and left as it was is not). */
        val hasChanges: Boolean get() = committedForm != original

        /** The keyword field's part of this state. */
        val keywordDraft: KeywordDraft get() = KeywordDraft(form.keywords, form.keywordLine, addedKeywords, editedAt)

        /** This state with the keyword field's part replaced by [draft]. */
        fun withKeywordDraft(draft: KeywordDraft): LorebookEntryUiState.Editing = copy(
            form = form.copy(keywords = draft.keywords, keywordLine = draft.line),
            addedKeywords = draft.added,
            editedAt = draft.editedAt
        )
    }
}

@OptIn(FlowPreview::class)
@HiltViewModel
class LorebookEntryViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getEntries: GetLorebookEntriesUseCase,
    private val saveEntry: SaveLorebookEntryUseCase,
    private val deleteEntry: DeleteLorebookEntryUseCase,
    private val page: PageRepository,
    private val tokens: TokenCounter
) : ViewModel() {

    val lorebook: String = checkNotNull(savedStateHandle[Routes.FullScreen.LorebookEntry.ARG_NAME])
    private val uid: Int? = checkNotNull(savedStateHandle.get<Int>(Routes.FullScreen.LorebookEntry.ARG_UID))
        .takeIf { it != Routes.FullScreen.LorebookEntry.NEW_ENTRY }

    private val draft = EditorDraft(savedStateHandle, EntryDraft.serializer())

    private val _uiState = MutableStateFlow<LorebookEntryUiState>(
        if (uid == null) LorebookEntryUiState.Editing(draft.read()?.form ?: EntryForm(), isNew = true, original = EntryForm())
        else LorebookEntryUiState.Loading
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
            // ready, such as after Use here. A form without changes is read again too, as another
            // device may have changed the entry; one with changes never is, so typing isn't replaced.
            viewModelScope.launch {
                page.pageReady.collect { if (_uiState.value is LorebookEntryUiState.LoadFailed) load(uid) else renew(uid) }
            }
        }
        viewModelScope.launch {
            _uiState.filterIsInstance<LorebookEntryUiState.Editing>().collect { state ->
                draft.keep(if (state.hasChanges) EntryDraft(state.form, state.original) else null)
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
     * The keyword line's text after an edit (see [KeywordDraft.type]); returns the text that stays in
     * the line.
     */
    fun typeKeywords(line: String, pasted: Boolean): String {
        val state = _uiState.value as? LorebookEntryUiState.Editing ?: return line
        val next = state.withKeywordDraft(state.keywordDraft.type(line, pasted))
        _uiState.value = next
        return next.form.keywordLine
    }

    /** Enter or Done in the keyword line: everything in it becomes chips and the line empties. */
    fun commitKeywordLine() = updateKeywords { it.commitLine() }

    fun removeKeyword(keyword: String) = updateKeywords { it.remove(keyword) }

    /** A tapped chip goes back into the line to be edited (see [KeywordDraft.edit]). */
    fun editKeyword(keyword: String) = updateKeywords { it.edit(keyword) }

    private fun updateKeywords(change: (KeywordDraft) -> KeywordDraft) {
        _uiState.update { if (it is LorebookEntryUiState.Editing) it.withKeywordDraft(change(it.keywordDraft)) else it }
    }

    fun save() = save(overwrite = false)

    fun delete() = delete(overwrite = false)

    /** Saves or deletes although the entry was saved somewhere else, after the user said so. */
    fun confirmChanged() {
        when ((_uiState.value as? LorebookEntryUiState.Editing)?.changed) {
            ChangedElsewhere.Saving -> save(overwrite = true)
            ChangedElsewhere.Deleting -> delete(overwrite = true)
            null -> Unit
        }
    }

    fun cancelChanged() =
        _uiState.update { if (it is LorebookEntryUiState.Editing) it.copy(changed = null) else it }

    private fun save(overwrite: Boolean) = write(ChangedElsewhere.Saving) { state ->
        saveEntry(lorebook, state.committedForm.toEntry(), loaded = state.loadedEntry().takeUnless { overwrite })
    }

    private fun delete(overwrite: Boolean) {
        if (uid == null) return
        write(ChangedElsewhere.Deleting) { state -> deleteEntry(lorebook, uid, loaded = state.loadedEntry().takeUnless { overwrite }) }
    }

    private fun write(change: ChangedElsewhere, send: suspend (LorebookEntryUiState.Editing) -> Result<*>) {
        val state = _uiState.value as? LorebookEntryUiState.Editing ?: return
        if (state.isWorking) return
        _uiState.value = state.copy(isWorking = true, changed = null)
        viewModelScope.launch {
            send(state)
                .onSuccess { _done.send(Unit) }
                .onFailure { fail(it, change) }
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

    private suspend fun fail(error: Throwable, change: ChangedElsewhere) {
        val failure = (error as? LorebookException)?.failure ?: LorebookFailure.Failed
        val asks = change.takeIf { failure == LorebookFailure.Changed }
        _uiState.update { if (it is LorebookEntryUiState.Editing) it.copy(isWorking = false, changed = asks) else it }
        if (asks == null) _actionFailed.send(failure)
    }

    /** Reads the entry; a newer read replaces one still running. */
    private fun load(uid: Int) {
        loadJob?.cancel()
        _uiState.value = LorebookEntryUiState.Loading
        loadJob = viewModelScope.launch { _uiState.value = read(uid) }
    }

    /** Reads the entry again under a form without changes; what doesn't arrive leaves it as it is. */
    private fun renew(uid: Int) {
        if (!isUntouched()) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val fresh = read(uid)
            if (isUntouched() && fresh != LorebookEntryUiState.LoadFailed) _uiState.value = fresh
        }
    }

    private fun isUntouched(): Boolean =
        (_uiState.value as? LorebookEntryUiState.Editing)?.let { !it.hasChanges && !it.isWorking } == true

    private suspend fun read(uid: Int): LorebookEntryUiState = getEntries(lorebook).fold(
        onSuccess = { entries -> entries.firstOrNull { it.uid == uid }?.let(::editing) ?: LorebookEntryUiState.NotFound },
        onFailure = {
            if ((it as? LorebookException)?.failure == LorebookFailure.NotFound) LorebookEntryUiState.NotFound
            else LorebookEntryUiState.LoadFailed
        }
    )

    /** [entry] to edit, with what was typed before Android closed the app, unless that is saved by now. */
    private fun editing(entry: LorebookEntry): LorebookEntryUiState.Editing {
        val loaded = EntryForm(title = entry.title, keywords = entry.keywords, content = entry.content, enabled = entry.enabled)
        val kept = draft.read()?.takeIf { it.form != loaded } ?: return LorebookEntryUiState.Editing(loaded, isNew = false)
        return LorebookEntryUiState.Editing(kept.form, isNew = false, original = kept.original)
    }

    /** The entry as it was loaded; null for a new one. */
    private fun LorebookEntryUiState.Editing.loadedEntry(): LorebookEntry? = if (isNew) null else original.toEntry()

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
                    val count = if (content.isEmpty()) 0 else tokens.count(content)
                    _uiState.update { if (it is LorebookEntryUiState.Editing) it.copy(tokenCount = count) else it }
                }
        }
    }

    private companion object {
        val TOKEN_DEBOUNCE = 500.milliseconds
    }
}
