package com.tiffles.travelingtavern.ui.memorybooks.memories.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.ui.components.EntryForm
import com.tiffles.travelingtavern.ui.components.KeywordDraft
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface MemoryEditorUiState {
    data object Loading : MemoryEditorUiState
    data object NotFound : MemoryEditorUiState
    data object LoadFailed : MemoryEditorUiState

    /**
     * [form] holds only the words of the title the user edits; [title] keeps Memory Books' number
     * prefix (and a tracker's or clip's suffix) to put back on save. [original]: the form as loaded.
     * [showDiscard]: Back asked whether to throw away the changes; [confirmDelete]: Delete asked first.
     * [addedKeywords], [editedAt]: the keyword field's part, as in the lorebook entry editor.
     */
    data class Editing(
        val form: EntryForm,
        val title: MemoryTitle,
        val kind: MemoryKind,
        val firstMessage: Int?,
        val lastMessage: Int?,
        val original: EntryForm = form,
        val isWorking: Boolean = false,
        val showDiscard: Boolean = false,
        val confirmDelete: Boolean = false,
        val addedKeywords: Set<String> = emptySet(),
        val editedAt: Int? = null
    ) : MemoryEditorUiState {
        /** The form as Save would save it: text left in the keyword line added as keywords. */
        val committedForm: EntryForm get() = form.copy(keywords = keywordDraft.committed, keywordLine = "")

        val hasChanges: Boolean get() = committedForm != original

        val keywordDraft: KeywordDraft get() = KeywordDraft(form.keywords, form.keywordLine, addedKeywords, editedAt)

        fun withKeywordDraft(draft: KeywordDraft): Editing = copy(
            form = form.copy(keywords = draft.keywords, keywordLine = draft.line),
            addedKeywords = draft.added,
            editedAt = draft.editedAt
        )
    }
}

/**
 * Edits one entry Memory Books made: its title words, keywords, content and On. The number before
 * the title is fixed, so an edit can't change how Memory Books numbers the next memory. Saving and
 * deleting go through SillyTavern's own lorebook code, which keeps every Memory Books field.
 * Deleting changes nothing else: no boundary or hidden messages change.
 */
@HiltViewModel
class MemoryEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val memoryBooks: MemoryBooksRepository,
    private val lorebooks: LorebookRepository
) : ViewModel() {

    val book: String = checkNotNull(savedStateHandle[Routes.FullScreen.MemoryEditor.ARG_BOOK])
    private val uid: Int = checkNotNull(savedStateHandle[Routes.FullScreen.MemoryEditor.ARG_UID])

    private val _uiState = MutableStateFlow<MemoryEditorUiState>(MemoryEditorUiState.Loading)
    val uiState: StateFlow<MemoryEditorUiState> = _uiState.asStateFlow()

    private val _done = Channel<Unit>(Channel.BUFFERED)

    /** One-shot: saved, deleted, or Back with nothing to lose; leave the screen. */
    val done: Flow<Unit> = _done.receiveAsFlow()

    private val _actionFailed = Channel<Unit>(Channel.BUFFERED)

    /** A save or delete failed. */
    val actionFailed: Flow<Unit> = _actionFailed.receiveAsFlow()

    init {
        load()
    }

    fun retry() = load()

    fun update(form: EntryForm) = updateEditing { it.copy(form = form) }

    /** The keyword line's text after an edit; returns the text that stays in the line. */
    fun typeKeywords(line: String, pasted: Boolean): String {
        val state = _uiState.value as? MemoryEditorUiState.Editing ?: return line
        val next = state.withKeywordDraft(state.keywordDraft.type(line, pasted))
        _uiState.value = next
        return next.form.keywordLine
    }

    fun commitKeywordLine() = updateEditing { it.withKeywordDraft(it.keywordDraft.commitLine()) }

    fun removeKeyword(keyword: String) = updateEditing { it.withKeywordDraft(it.keywordDraft.remove(keyword)) }

    fun editKeyword(keyword: String) = updateEditing { it.withKeywordDraft(it.keywordDraft.edit(keyword)) }

    /** Saves the title (with Memory Books' prefix put back), keywords, content and On. */
    fun save() {
        val state = _uiState.value as? MemoryEditorUiState.Editing ?: return
        if (state.isWorking) return
        _uiState.value = state.copy(isWorking = true)
        val form = state.committedForm
        val entry = LorebookEntry(uid = uid, title = state.title.withText(form.title), keywords = form.keywords, content = form.content, enabled = form.enabled)
        viewModelScope.launch {
            lorebooks.saveEntry(book, entry).onSuccess { _done.send(Unit) }.onFailure { fail() }
        }
    }

    fun requestDelete() = updateEditing { it.copy(confirmDelete = true) }

    fun cancelDelete() = updateEditing { it.copy(confirmDelete = false) }

    fun delete() {
        val state = _uiState.value as? MemoryEditorUiState.Editing ?: return
        if (state.isWorking) return
        _uiState.value = state.copy(isWorking = true)
        viewModelScope.launch {
            lorebooks.deleteEntry(book, uid).onSuccess { _done.send(Unit) }.onFailure { fail() }
        }
    }

    /** Back: asks first when changes would be thrown away; never waits. */
    fun back() {
        val state = _uiState.value
        if (state is MemoryEditorUiState.Editing && state.hasChanges && !state.isWorking) {
            _uiState.value = state.copy(showDiscard = true)
        } else {
            _done.trySend(Unit)
        }
    }

    fun keepEditing() = updateEditing { it.copy(showDiscard = false) }

    fun discard() {
        updateEditing { it.copy(showDiscard = false) }
        _done.trySend(Unit)
    }

    private fun updateEditing(change: (MemoryEditorUiState.Editing) -> MemoryEditorUiState.Editing) =
        _uiState.update { if (it is MemoryEditorUiState.Editing) change(it) else it }

    private suspend fun fail() {
        updateEditing { it.copy(isWorking = false, confirmDelete = false) }
        _actionFailed.send(Unit)
    }

    private fun load() {
        _uiState.value = MemoryEditorUiState.Loading
        viewModelScope.launch {
            _uiState.value = memoryBooks.memories(book).fold(
                onSuccess = { entries -> entries.firstOrNull { it.uid == uid }?.let(::editing) ?: MemoryEditorUiState.NotFound },
                onFailure = {
                    if ((it as? MemoryBooksException)?.failure == MemoryBooksFailure.Gone) MemoryEditorUiState.NotFound
                    else MemoryEditorUiState.LoadFailed
                }
            )
        }
    }

    private fun editing(entry: MemoryEntry) = MemoryEditorUiState.Editing(
        form = EntryForm(title = entry.title.text, keywords = entry.keywords, content = entry.content, enabled = entry.enabled),
        title = entry.title,
        kind = entry.kind,
        firstMessage = entry.firstMessage,
        lastMessage = entry.lastMessage
    )
}
