package com.tiffles.travelingtavern.ui.lorebooks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.repository.LorebookException
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.usecase.lorebooks.DeleteLorebookEntryUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebookEntriesUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.SaveLorebookEntryUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The editable fields, as typed. [keywords] is comma-separated. */
data class EntryForm(
    val title: String = "",
    val keywords: String = "",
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
     * the changes.
     */
    data class Editing(
        val form: EntryForm,
        val isNew: Boolean,
        val original: EntryForm = form,
        val isWorking: Boolean = false,
        val tokenCount: Int? = null,
        val showDiscard: Boolean = false
    ) : LorebookEntryUiState {
        /** Something was typed that isn't saved. */
        val hasChanges: Boolean get() = form != original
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

    /** The keywords as loaded, kept as-is unless the user edits the keyword text. */
    private var originalKeywords: List<String> = emptyList()

    private val _uiState = MutableStateFlow<LorebookEntryUiState>(
        if (uid == null) LorebookEntryUiState.Editing(EntryForm(), isNew = true) else LorebookEntryUiState.Loading
    )
    val uiState: StateFlow<LorebookEntryUiState> = _uiState.asStateFlow()

    private val _done = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** One-shot: saved, deleted, or Back with nothing to lose; leave the screen. */
    val done: SharedFlow<Unit> = _done.asSharedFlow()

    private val _actionFailed = MutableSharedFlow<LorebookFailure>(extraBufferCapacity = 1)

    /** A save or delete failed; [LorebookFailure.MaybeSaved]: a new entry got no answer in time (B2). */
    val actionFailed: SharedFlow<LorebookFailure> = _actionFailed.asSharedFlow()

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

    fun save() {
        val state = _uiState.value as? LorebookEntryUiState.Editing ?: return
        if (state.isWorking) return
        _uiState.value = state.copy(isWorking = true)
        viewModelScope.launch {
            saveEntry(lorebook, state.form.toEntry())
                .onSuccess { _done.emit(Unit) }
                .onFailure { fail(it) }
        }
    }

    fun delete() {
        val state = _uiState.value as? LorebookEntryUiState.Editing ?: return
        if (state.isWorking || uid == null) return
        _uiState.value = state.copy(isWorking = true)
        viewModelScope.launch {
            deleteEntry(lorebook, uid)
                .onSuccess { _done.emit(Unit) }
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
            _done.tryEmit(Unit)
        }
    }

    fun keepEditing() = hideDiscard()

    fun discard() {
        hideDiscard()
        _done.tryEmit(Unit)
    }

    private fun hideDiscard() =
        _uiState.update { if (it is LorebookEntryUiState.Editing) it.copy(showDiscard = false) else it }

    private suspend fun fail(error: Throwable) {
        _uiState.update { if (it is LorebookEntryUiState.Editing) it.copy(isWorking = false) else it }
        _actionFailed.emit((error as? LorebookException)?.failure ?: LorebookFailure.Failed)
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

    private fun editing(entry: LorebookEntry): LorebookEntryUiState.Editing {
        originalKeywords = entry.keywords
        return LorebookEntryUiState.Editing(
            form = EntryForm(entry.title, entry.keywords.joinToString(KEYWORD_SEPARATOR), entry.content, entry.enabled),
            isNew = false
        )
    }

    /**
     * Keywords are re-split only if the user changed them, so a keyword that itself contains
     * a comma (e.g. a regex) survives saving other fields.
     */
    private fun EntryForm.toEntry() = LorebookEntry(
        uid = uid,
        title = title,
        keywords = if (keywords == originalKeywords.joinToString(KEYWORD_SEPARATOR)) originalKeywords
        else keywords.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        content = content,
        enabled = enabled
    )

    private fun countTokensWhileEditing() {
        viewModelScope.launch {
            _uiState.filterIsInstance<LorebookEntryUiState.Editing>()
                .map { it.form.content }
                .distinctUntilChanged()
                .debounce(TOKEN_DEBOUNCE_MS)
                .collect { content ->
                    val count = if (content.isEmpty()) 0 else repository.countTokens(content)
                    _uiState.update { if (it is LorebookEntryUiState.Editing) it.copy(tokenCount = count) else it }
                }
        }
    }

    private companion object {
        const val KEYWORD_SEPARATOR = ", "
        const val TOKEN_DEBOUNCE_MS = 500L
    }
}
