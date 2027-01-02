package com.tiffles.travelingtavern.ui.settings.memorybooks.sideprompts.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePromptList
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.ui.components.EditorDraft
import com.tiffles.travelingtavern.ui.navigation.Routes
import com.tiffles.travelingtavern.ui.settings.memorybooks.failure
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.serialization.Serializable

/** Something for the side prompt editor to do once. */
sealed interface SidePromptEditorEvent {
    data object Done : SidePromptEditorEvent
    data object Failed : SidePromptEditorEvent

    /** The file couldn't be read when saving: nothing was written. */
    data object Unreadable : SidePromptEditorEvent

    /** The side prompt has no entry any more (deleted or reset in SillyTavern). */
    data object Gone : SidePromptEditorEvent
}

/**
 * A save Memory Books' own rules refuse, with the custom [macros] that caused it: [Kind.Macro], a
 * side prompt that runs by itself would keep a custom macro (Memory Books would then never run it by
 * itself); [Kind.KeywordMacro], its lorebook entry keywords use one the new text no longer has.
 */
data class SideMacroRefusal(val kind: Kind, val macros: List<String>) {
    enum class Kind { Macro, KeywordMacro }
}

sealed interface SidePromptEditorUiState {
    data object Loading : SidePromptEditorUiState
    data object LoadFailed : SidePromptEditorUiState

    /** Memory Books' side prompt file can't be read or isn't its shape. */
    data object Unreadable : SidePromptEditorUiState

    /** The side prompt isn't in the file (deleted or reset in SillyTavern), or is Memory Assistance. */
    data object Gone : SidePromptEditorUiState

    /**
     * [prompt]: as last read or saved; [name], [text] and [format] as typed. [writable]: a Memory
     * Books version the app may write. [saved]: the last Save went through and nothing changed since.
     * [refusal]: the last Save was refused for a custom macro, shown until the next edit.
     */
    data class Editing(
        val prompt: SidePrompt,
        val name: String,
        val text: String,
        val format: String,
        val writable: Boolean,
        val working: Boolean = false,
        val saved: Boolean = false,
        val showDiscard: Boolean = false,
        val confirmOverwrite: Boolean = false,
        val refusal: SideMacroRefusal? = null
    ) : SidePromptEditorUiState {
        val hasChanges: Boolean get() = name != prompt.name || text != prompt.prompt || format != prompt.responseFormat
        val canSave: Boolean get() = writable && !working && hasChanges && name.isNotBlank() && text.isNotBlank()
    }
}

@Serializable
private data class SidePromptTexts(val name: String, val text: String, val format: String)

/** What was [typed] and not saved, and the texts it was typed over: a change made elsewhere meanwhile is still noticed. */
@Serializable
private data class UnsavedSidePrompt(val typed: SidePromptTexts, val loaded: SidePromptTexts)

/**
 * The side prompt editor: a side prompt's name, Prompt and Response format. Save writes only those,
 * on the file read fresh just before, and never over a version saved elsewhere since without the
 * user's yes. Memory Books' own rules on custom macros refuse a save, with a line naming the macro.
 */
@HiltViewModel
class SidePromptEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: MemoryBooksSettingsRepository,
    page: PageRepository
) : ViewModel() {

    private val key: String = checkNotNull(savedStateHandle[Routes.FullScreen.SidePrompt.ARG_KEY])

    private val unsaved = EditorDraft(savedStateHandle, UnsavedSidePrompt.serializer())

    private val _uiState = MutableStateFlow<SidePromptEditorUiState>(SidePromptEditorUiState.Loading)
    val uiState: StateFlow<SidePromptEditorUiState> = _uiState.asStateFlow()

    private val _events = Channel<SidePromptEditorEvent>(Channel.BUFFERED)
    val events: Flow<SidePromptEditorEvent> = _events.receiveAsFlow()

    /** The page reload after a save: the line under Save follows it. */
    val reload: StateFlow<PromptReload> = repository.promptReload

    init {
        load()
        // Retry in the connection banner loads the page; the editor then loads by itself.
        viewModelScope.launch { page.pageReady.collect { if (_uiState.value is SidePromptEditorUiState.LoadFailed) load() } }
        viewModelScope.launch {
            _uiState.filterIsInstance<SidePromptEditorUiState.Editing>().collect { state -> unsaved.keep(if (state.hasChanges) state.unsaved() else null) }
        }
    }

    fun retry() = load()

    private fun load() {
        _uiState.value = SidePromptEditorUiState.Loading
        viewModelScope.launch {
            val read = repository.sidePrompts()
            _uiState.value = read.fold(
                onSuccess = { list -> editingState(list) ?: SidePromptEditorUiState.Gone },
                onFailure = {
                    if (read.failure() == MemoryBooksFailure.Unreadable) SidePromptEditorUiState.Unreadable else SidePromptEditorUiState.LoadFailed
                }
            )
        }
    }

    private fun editingState(list: SidePromptList): SidePromptEditorUiState.Editing? {
        val prompt = list.prompts.firstOrNull { it.key == key && !it.assistance } ?: return null
        val kept = unsaved.read()?.takeIf { it.typed != prompt.texts() }
            ?: return SidePromptEditorUiState.Editing(prompt, prompt.name, prompt.prompt, prompt.responseFormat, list.writable)
        val loaded = prompt.copy(name = kept.loaded.name, prompt = kept.loaded.text, responseFormat = kept.loaded.format)
        return SidePromptEditorUiState.Editing(loaded, kept.typed.name, kept.typed.text, kept.typed.format, list.writable)
    }

    private fun SidePromptEditorUiState.Editing.unsaved() = UnsavedSidePrompt(SidePromptTexts(name, text, format), prompt.texts())

    private fun SidePrompt.texts() = SidePromptTexts(name, prompt, responseFormat)

    fun updateName(name: String) = updateEditing { it.copy(name = name, saved = false, refusal = null) }

    fun updateText(text: String) = updateEditing { it.copy(text = text, saved = false, refusal = null) }

    fun updateFormat(format: String) = updateEditing { it.copy(format = format, saved = false, refusal = null) }

    fun save() = save(overwrite = false)

    /** Saves over a version saved elsewhere since the editor opened, after the user said so. */
    fun overwrite() = save(overwrite = true)

    fun cancelOverwrite() = updateEditing { it.copy(confirmOverwrite = false) }

    /**
     * Saves the name and texts, checked against the side prompt as the editor opened it unless
     * [overwrite]: a version saved elsewhere since is never replaced without the user's yes.
     */
    private fun save(overwrite: Boolean) {
        val state = editing() ?: return
        if (!state.canSave) return
        _uiState.value = state.copy(working = true, confirmOverwrite = false, refusal = null)
        viewModelScope.launch {
            repository.saveSidePrompt(key, state.name, state.text, state.format, loaded = state.prompt.takeUnless { overwrite }).fold(
                onSuccess = { list -> afterSave(list) },
                onFailure = { error ->
                    val refusal = (error as? MemoryBooksException)?.let(::refusalOf)
                    when {
                        (error as? MemoryBooksException)?.failure == MemoryBooksFailure.Changed ->
                            updateEditing { it.copy(working = false, confirmOverwrite = true) }
                        refusal != null -> updateEditing { it.copy(working = false, refusal = refusal) }
                        else -> failed(error)
                    }
                }
            )
        }
    }

    private fun afterSave(list: SidePromptList) {
        val saved = list.prompts.firstOrNull { it.key == key }
        updateEditing { state ->
            if (saved == null) state.copy(working = false)
            else state.copy(prompt = saved, name = saved.name, text = saved.prompt, format = saved.responseFormat, working = false, saved = true)
        }
    }

    /** A save refused by Memory Books' rules on custom macros, with the macros; null for any other failure. */
    private fun refusalOf(error: MemoryBooksException): SideMacroRefusal? = when (error.failure) {
        MemoryBooksFailure.Macro -> SideMacroRefusal(SideMacroRefusal.Kind.Macro, error.macros)
        MemoryBooksFailure.KeywordMacro -> SideMacroRefusal(SideMacroRefusal.Kind.KeywordMacro, error.macros)
        else -> null
    }

    /** Back: asks first when changes would be thrown away; never waits. */
    fun back() {
        val state = _uiState.value
        if (state is SidePromptEditorUiState.Editing && state.hasChanges && !state.working) {
            _uiState.value = state.copy(showDiscard = true)
        } else {
            _events.trySend(SidePromptEditorEvent.Done)
        }
    }

    fun keepEditing() = updateEditing { it.copy(showDiscard = false) }

    fun discard() {
        updateEditing { it.copy(showDiscard = false) }
        _events.trySend(SidePromptEditorEvent.Done)
    }

    private suspend fun failed(error: Throwable) {
        updateEditing { it.copy(working = false) }
        _events.send(
            when ((error as? MemoryBooksException)?.failure) {
                MemoryBooksFailure.Gone -> SidePromptEditorEvent.Gone
                MemoryBooksFailure.Unreadable -> SidePromptEditorEvent.Unreadable
                else -> SidePromptEditorEvent.Failed
            }
        )
    }

    private fun editing() = _uiState.value as? SidePromptEditorUiState.Editing

    private fun updateEditing(change: (SidePromptEditorUiState.Editing) -> SidePromptEditorUiState.Editing) =
        _uiState.update { if (it is SidePromptEditorUiState.Editing) change(it) else it }
}
