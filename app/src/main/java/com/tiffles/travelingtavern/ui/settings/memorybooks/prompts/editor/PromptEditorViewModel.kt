package com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPromptList
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPromptRules
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileFields
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.ui.components.EditorDraft
import com.tiffles.travelingtavern.ui.navigation.Routes
import com.tiffles.travelingtavern.ui.settings.memorybooks.failure
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.PromptAction
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.PromptConfirm
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.confirmFor
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.promptActions
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.thatCanUsePrompts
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

/** Something for the editor screen to do once. */
sealed interface PromptEditorEvent {
    data object Done : PromptEditorEvent
    data object Failed : PromptEditorEvent

    /** The file couldn't be read when saving: nothing was written. */
    data object Unreadable : PromptEditorEvent

    /** The prompt has no entry any more (deleted or reset in SillyTavern). */
    data object Gone : PromptEditorEvent

    /** A copy was made: the editor for it replaces this one. */
    data class OpenCopy(val key: String) : PromptEditorEvent
}

sealed interface PromptEditorUiState {
    data object Loading : PromptEditorUiState
    data object LoadFailed : PromptEditorUiState

    /** Memory Books' prompt file can't be read or isn't its shape. */
    data object Unreadable : PromptEditorUiState

    /** The prompt has no entry in the file (deleted, or a built-in reset, in SillyTavern). */
    data object Gone : PromptEditorUiState

    /**
     * [prompt]: as last read or saved; [name] and [text] as typed. [writable]: a Memory Books
     * version the app may write. [profiles]: those whose prompt the app may set. [saved]: the last
     * Save went through and nothing changed since. [useSheet]: Use in a profile is open.
     */
    data class Editing(
        val prompt: MemoryPrompt,
        val name: String,
        val text: String,
        val writable: Boolean,
        val profiles: List<MemoryBooksProfile>,
        val working: Boolean = false,
        val saved: Boolean = false,
        val showDiscard: Boolean = false,
        val confirmJson: Boolean = false,
        val confirm: PromptConfirm? = null,
        val useSheet: Boolean = false,
        val confirmOverwrite: Boolean = false
    ) : PromptEditorUiState {
        val hasChanges: Boolean get() = name != prompt.name || text != prompt.text
        val canSave: Boolean get() = writable && !working && hasChanges && name.isNotBlank() && text.isNotBlank()
        val actions: List<PromptAction> get() = promptActions(prompt, writable)
    }
}

/** What was typed and not saved, with the prompt it was typed over: a change made elsewhere meanwhile is still noticed. */
@Serializable
private data class UnsavedPrompt(val name: String, val text: String, val loadedName: String, val loadedText: String?)

/**
 * The prompt editor: a prompt's name and text. Save writes only those, on the file read fresh just
 * before; a text that no longer asks for Memory Books' JSON reply asks first. Make a copy (and
 * Duplicate) copies the prompt, takes any unsaved changes along, and opens the copy instead. A
 * prompt the user just made offers Use in a profile once, after its first save.
 */
@HiltViewModel
class PromptEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: MemoryBooksSettingsRepository,
    page: PageRepository
) : ViewModel() {

    private val key: String = checkNotNull(savedStateHandle[Routes.FullScreen.MemoryPrompt.ARG_KEY])
    private val isNew: Boolean = savedStateHandle[Routes.FullScreen.MemoryPrompt.ARG_NEW] ?: false
    private var offeredUse = false

    private val unsaved = EditorDraft(savedStateHandle, UnsavedPrompt.serializer())

    private val _uiState = MutableStateFlow<PromptEditorUiState>(PromptEditorUiState.Loading)
    val uiState: StateFlow<PromptEditorUiState> = _uiState.asStateFlow()

    private val _events = Channel<PromptEditorEvent>(Channel.BUFFERED)
    val events: Flow<PromptEditorEvent> = _events.receiveAsFlow()

    /** The page reload after a save: the line under Save follows it. */
    val reload: StateFlow<PromptReload> = repository.promptReload

    init {
        load()
        // Retry in the connection banner loads the page; the editor then loads by itself.
        viewModelScope.launch { page.pageReady.collect { if (_uiState.value is PromptEditorUiState.LoadFailed) load() } }
        viewModelScope.launch {
            _uiState.filterIsInstance<PromptEditorUiState.Editing>().collect { state -> unsaved.keep(if (state.hasChanges) state.unsaved() else null) }
        }
    }

    fun retry() = load()

    private fun load() {
        _uiState.value = PromptEditorUiState.Loading
        viewModelScope.launch {
            val read = repository.prompts()
            val profiles = repository.setup().getOrNull()?.profiles?.thatCanUsePrompts().orEmpty()
            _uiState.value = read.fold(
                onSuccess = { list -> editingState(list, profiles) ?: PromptEditorUiState.Gone },
                onFailure = {
                    if (read.failure() == MemoryBooksFailure.Unreadable) PromptEditorUiState.Unreadable else PromptEditorUiState.LoadFailed
                }
            )
        }
    }

    private fun editingState(list: MemoryPromptList, profiles: List<MemoryBooksProfile>): PromptEditorUiState.Editing? {
        val prompt = list.prompts.firstOrNull { it.key == key && it.inFile } ?: return null
        val kept = unsaved.read()?.takeIf { it.name != prompt.name || it.text != prompt.text }
            ?: return PromptEditorUiState.Editing(prompt, prompt.name, prompt.text.orEmpty(), list.writable, profiles)
        return PromptEditorUiState.Editing(prompt.copy(name = kept.loadedName, text = kept.loadedText), kept.name, kept.text, list.writable, profiles)
    }

    private fun PromptEditorUiState.Editing.unsaved() = UnsavedPrompt(name, text, loadedName = prompt.name, loadedText = prompt.text)

    fun updateName(name: String) = updateEditing { it.copy(name = name, saved = false) }

    fun updateText(text: String) = updateEditing { it.copy(text = text, saved = false) }

    /** Saves, asking first when the text no longer mentions title, content and keywords. */
    fun save() {
        val state = editing() ?: return
        if (!state.canSave) return
        if (!MemoryPromptRules.mentionsReplyFormat(state.text)) {
            _uiState.value = state.copy(confirmJson = true)
        } else {
            saveNow()
        }
    }

    fun cancelJson() = updateEditing { it.copy(confirmJson = false) }

    fun saveNow() = save(overwrite = false)

    /** Saves over a version saved elsewhere since the editor opened, after the user said so. */
    fun overwrite() = save(overwrite = true)

    fun cancelOverwrite() = updateEditing { it.copy(confirmOverwrite = false) }

    /**
     * Saves the text, checked against the prompt as the editor opened it unless [overwrite]: a
     * version saved elsewhere since is never replaced without the user's yes.
     */
    private fun save(overwrite: Boolean) {
        val state = editing() ?: return
        if (!state.canSave) return
        _uiState.value = state.copy(working = true, confirmJson = false, confirmOverwrite = false)
        viewModelScope.launch {
            repository.savePrompt(key, state.name, state.text, loaded = state.prompt.takeUnless { overwrite }).fold(
                onSuccess = { list -> afterSave(list) },
                onFailure = { error ->
                    if ((error as? MemoryBooksException)?.failure == MemoryBooksFailure.Changed) {
                        updateEditing { it.copy(working = false, confirmOverwrite = true) }
                    } else {
                        failed(error)
                    }
                }
            )
        }
    }

    private fun afterSave(list: MemoryPromptList) {
        val saved = list.prompts.firstOrNull { it.key == key && it.inFile }
        val offer = isNew && !offeredUse
        offeredUse = offeredUse || offer
        updateEditing { state ->
            if (saved == null) state.copy(working = false)
            else state.copy(prompt = saved, name = saved.name, text = saved.text.orEmpty(), working = false, saved = true, useSheet = offer)
        }
    }

    fun onAction(action: PromptAction) {
        when (action) {
            PromptAction.Duplicate -> makeCopy()
            PromptAction.UseInProfile -> updateEditing { it.copy(useSheet = true) }
            PromptAction.Delete, PromptAction.Reset -> editing()?.let { state -> _uiState.value = state.copy(confirm = confirmFor(action, state.prompt)) }
        }
    }

    /** Copies the prompt as saved; unsaved changes to its text go into the copy, and the copy opens. */
    fun makeCopy() {
        val state = editing() ?: return
        if (state.working || !state.writable) return
        _uiState.value = state.copy(working = true)
        viewModelScope.launch {
            val carry = state.text != state.prompt.text && state.text.isNotBlank()
            val copied = repository.copyPrompt(key, text = state.text.takeIf { carry }).getOrElse { return@launch failed(it) }
            _events.send(PromptEditorEvent.OpenCopy(copied.key))
        }
    }

    fun cancelConfirm() = updateEditing { it.copy(confirm = null) }

    /** Delete, or Reset to original: either way this prompt's entry goes, so the editor closes. */
    fun confirm() {
        val state = editing() ?: return
        if (state.confirm == null || state.working) return
        _uiState.value = state.copy(working = true, confirm = null)
        viewModelScope.launch {
            repository.deletePrompt(key).fold(onSuccess = { _events.send(PromptEditorEvent.Done) }, onFailure = { failed(it) })
        }
    }

    fun closeUseSheet() = updateEditing { it.copy(useSheet = false) }

    /** Sets [profile]'s prompt to this one, through the profile save (every other field stays). */
    fun useIn(profile: MemoryBooksProfile) {
        val state = editing() ?: return
        if (state.working) return
        _uiState.value = state.copy(working = true, useSheet = false)
        viewModelScope.launch {
            val result = repository.saveProfile(profile.ref, ProfileFields(prompt = key), makeDefault = false)
            if (result.isFailure) _events.send(PromptEditorEvent.Failed)
            val usedBy = repository.prompts().getOrNull()?.prompts?.firstOrNull { it.key == key }?.usedBy
            updateEditing { it.copy(working = false, prompt = usedBy?.let { users -> it.prompt.copy(usedBy = users) } ?: it.prompt) }
        }
    }

    /** Back: asks first when changes would be thrown away; never waits. */
    fun back() {
        val state = _uiState.value
        if (state is PromptEditorUiState.Editing && state.hasChanges && !state.working) {
            _uiState.value = state.copy(showDiscard = true)
        } else {
            _events.trySend(PromptEditorEvent.Done)
        }
    }

    fun keepEditing() = updateEditing { it.copy(showDiscard = false) }

    fun discard() {
        updateEditing { it.copy(showDiscard = false) }
        _events.trySend(PromptEditorEvent.Done)
    }

    private suspend fun failed(error: Throwable) {
        updateEditing { it.copy(working = false) }
        _events.send(
            when ((error as? MemoryBooksException)?.failure) {
                MemoryBooksFailure.Gone -> PromptEditorEvent.Gone
                MemoryBooksFailure.Unreadable -> PromptEditorEvent.Unreadable
                else -> PromptEditorEvent.Failed
            }
        )
    }

    private fun editing() = _uiState.value as? PromptEditorUiState.Editing

    private fun updateEditing(change: (PromptEditorUiState.Editing) -> PromptEditorUiState.Editing) =
        _uiState.update { if (it is PromptEditorUiState.Editing) change(it) else it }
}
