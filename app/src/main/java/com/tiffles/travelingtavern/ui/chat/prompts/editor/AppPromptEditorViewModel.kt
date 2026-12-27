package com.tiffles.travelingtavern.ui.chat.prompts.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.chats.AppPrompt
import com.tiffles.travelingtavern.domain.model.chats.AppPromptChange
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.HowOften
import com.tiffles.travelingtavern.domain.repository.AppPromptRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** [kind] is known before anything is read. [showDiscard]: Back asks whether the changes may go. */
data class AppPromptEditorUiState(
    val kind: AppPromptKind,
    val content: AppPromptEditorContentState = AppPromptEditorContentState.Loading,
    val showDiscard: Boolean = false
)

sealed interface AppPromptEditorContentState {
    data object Loading : AppPromptEditorContentState
    data object LoadFailed : AppPromptEditorContentState

    /**
     * [prompt]: as saved in SillyTavern; [text] and [howOften] as on the screen. [isNewer]: a newer version of
     * the app saved the prompts, so they can only be read. [isWorking]: a save or reset is running.
     */
    data class Editing(
        val prompt: AppPrompt,
        val text: String = prompt.text,
        val howOften: HowOften? = prompt.howOften,
        val isNewer: Boolean = false,
        val isWorking: Boolean = false,
        val saveFailed: Boolean = false,
        val confirmReset: Boolean = false
    ) : AppPromptEditorContentState {
        val hasChanges: Boolean get() = text != prompt.text || howOften != prompt.howOften
        val canEdit: Boolean get() = !isNewer && !isWorking
        val canSave: Boolean get() = canEdit && hasChanges && text.isNotBlank()
        val canReset: Boolean get() = canEdit && (prompt.isEdited || hasChanges)

        /** Never shows a text. */
        override fun toString() = "Editing(${prompt.kind}, isNewer=$isNewer, isWorking=$isWorking, saveFailed=$saveFailed)"
    }
}

/**
 * The editor of one of the app's prompts: the Scene sheet's, Real time's, the voice note prompt or those for pictures. Changes are kept
 * through a rotation and through Android closing the app, until they are saved or thrown away. Save and Reset go back
 * once SillyTavern has them; until then the editor stays, so a text that couldn't be saved is never lost.
 */
@HiltViewModel
class AppPromptEditorViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val repository: AppPromptRepository,
    page: PageRepository
) : ViewModel() {

    private val kind = AppPromptKind.valueOf(checkNotNull(savedStateHandle[Routes.FullScreen.AppPrompt.ARG_KIND]))

    private val _uiState = MutableStateFlow(AppPromptEditorUiState(kind))
    val uiState: StateFlow<AppPromptEditorUiState> = _uiState.asStateFlow()

    private val _done = Channel<Unit>(Channel.BUFFERED)

    /** The editor is finished: back to where it was opened. */
    val done: Flow<Unit> = _done.receiveAsFlow()

    private var loading: Job? = null

    init {
        load()
        // A fresh page (after Use here, for one) may have a prompt another device changed.
        viewModelScope.launch { page.pageReady.collect { load() } }
    }

    /** Reads the prompt. An open editor stays as it is meanwhile, and when nothing comes. */
    fun load() {
        if (editing() == null) setContent(AppPromptEditorContentState.Loading)
        loading?.cancel()
        loading = viewModelScope.launch {
            repository.prompts(kind.set).fold(
                onSuccess = { show(it[kind], it.isNewer) },
                onFailure = { if (editing() == null) setContent(AppPromptEditorContentState.LoadFailed) }
            )
        }
    }

    /** Shows [prompt] as saved now; changes the user made stay on top of it. */
    private fun show(prompt: AppPrompt, isNewer: Boolean) {
        val open = editing()
        val fresh = open?.copy(prompt = prompt, isNewer = isNewer)
            ?: AppPromptEditorContentState.Editing(prompt, isNewer = isNewer)
        val next = fresh.copy(text = savedStateHandle[DRAFT_TEXT] ?: prompt.text, howOften = draftHowOften() ?: prompt.howOften)
        setContent(next.copy(saveFailed = next.saveFailed && next.hasChanges, confirmReset = next.confirmReset && next.canReset))
        keepDraft()
    }

    fun updateText(text: String) = change { it.copy(text = text) }

    fun updateHowOften(howOften: HowOften) = change { it.copy(howOften = howOften) }

    private fun change(edit: (AppPromptEditorContentState.Editing) -> AppPromptEditorContentState.Editing) {
        if (editing()?.canEdit != true) return
        updateEditing(edit)
        keepDraft()
    }

    fun save() {
        val state = editing()?.takeIf { it.canSave } ?: return
        write { repository.savePrompt(kind, state.text, state.howOften) }
    }

    fun askReset() = updateEditing { it.copy(confirmReset = it.canReset) }

    fun cancelReset() = updateEditing { it.copy(confirmReset = false) }

    /** Puts the original back in SillyTavern right away. */
    fun reset() {
        if (editing()?.canReset != true) return
        write { repository.resetPrompt(kind) }
    }

    private fun write(send: suspend () -> AppPromptChange) {
        updateEditing { it.copy(isWorking = true, saveFailed = false, confirmReset = false) }
        viewModelScope.launch {
            when (send()) {
                AppPromptChange.Saved -> {
                    dropDraft()
                    _done.send(Unit)
                }
                AppPromptChange.Newer -> updateEditing { it.copy(isWorking = false, isNewer = true) }
                AppPromptChange.Failed -> updateEditing { it.copy(isWorking = false, saveFailed = true) }
            }
        }
    }

    /** Back: asks first when changes would be thrown away. Waits while a save runs, whose text could still come back. */
    fun back() {
        when {
            editing()?.isWorking == true -> Unit
            hasDraft() -> _uiState.update { it.copy(showDiscard = true) }
            else -> _done.trySend(Unit)
        }
    }

    fun keepEditing() = _uiState.update { it.copy(showDiscard = false) }

    fun discard() {
        _uiState.update { it.copy(showDiscard = false) }
        dropDraft()
        _done.trySend(Unit)
    }

    /** Only what the user changed, so the rest follows a prompt changed elsewhere. */
    private fun keepDraft() {
        val state = editing() ?: return
        dropDraft()
        if (state.text != state.prompt.text) savedStateHandle[DRAFT_TEXT] = state.text
        if (state.howOften != state.prompt.howOften) savedStateHandle[DRAFT_EVERY] = state.howOften?.name
    }

    private fun dropDraft() {
        savedStateHandle.remove<String>(DRAFT_TEXT)
        savedStateHandle.remove<String>(DRAFT_EVERY)
    }

    private fun hasDraft(): Boolean = savedStateHandle.contains(DRAFT_TEXT) || savedStateHandle.contains(DRAFT_EVERY)

    private fun draftHowOften(): HowOften? =
        savedStateHandle.get<String>(DRAFT_EVERY)?.let { name -> HowOften.entries.firstOrNull { it.name == name } }

    private fun editing() = _uiState.value.content as? AppPromptEditorContentState.Editing

    private fun setContent(content: AppPromptEditorContentState) = _uiState.update { it.copy(content = content) }

    private fun updateEditing(change: (AppPromptEditorContentState.Editing) -> AppPromptEditorContentState.Editing) =
        _uiState.update { state -> (state.content as? AppPromptEditorContentState.Editing)?.let { state.copy(content = change(it)) } ?: state }

    private companion object {
        const val DRAFT_TEXT = "draftText"
        const val DRAFT_EVERY = "draftHowOften"
    }
}
