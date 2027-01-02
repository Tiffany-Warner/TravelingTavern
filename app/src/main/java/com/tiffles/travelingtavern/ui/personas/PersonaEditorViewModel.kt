package com.tiffles.travelingtavern.ui.personas

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.personas.CreatedPersona
import com.tiffles.travelingtavern.domain.model.personas.Persona
import com.tiffles.travelingtavern.domain.model.personas.PersonaChanges
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.PersonaException
import com.tiffles.travelingtavern.domain.repository.PersonaFailure
import com.tiffles.travelingtavern.domain.repository.PersonaRepository
import com.tiffles.travelingtavern.domain.repository.TokenCounter
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.FlowPreview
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

/** The editable fields, as typed. */
data class PersonaForm(
    val name: String = "",
    val title: String = "",
    val description: String = ""
)

sealed interface PersonaEditorUiState {
    data object Loading : PersonaEditorUiState
    data object NotFound : PersonaEditorUiState
    data object LoadFailed : PersonaEditorUiState

    /**
     * [original] is the form as loaded (empty for a new persona). [pictureUrl] is the current
     * picture, [newPictureUri] one picked on the phone and not saved yet. [tokenCount] is for the
     * description; null until SillyTavern has counted. [showDiscard]: Back asked whether to throw
     * away the changes.
     */
    data class Editing(
        val form: PersonaForm,
        val original: PersonaForm,
        val isNew: Boolean,
        val pictureUrl: String? = null,
        val newPictureUri: String? = null,
        val isWorking: Boolean = false,
        val tokenCount: Int? = null,
        val showDiscard: Boolean = false
    ) : PersonaEditorUiState {
        /** Something was typed or picked that isn't saved. */
        val hasChanges: Boolean
            get() = form != original || newPictureUri != null

        /** Save needs a name and something changed. */
        val canSave: Boolean
            get() = form.name.isNotBlank() && !isWorking && hasChanges
    }
}

/** Create (no avatar ID in the route) or edit a persona. */
@OptIn(FlowPreview::class)
@HiltViewModel
class PersonaEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: PersonaRepository,
    private val tokens: TokenCounter,
    page: PageRepository
) : ViewModel() {

    /** The persona being edited; null for a new one until it is saved. */
    private var avatarId: String? = savedStateHandle[Routes.FullScreen.PersonaEditor.ARG_AVATAR_ID]

    private val _uiState = MutableStateFlow<PersonaEditorUiState>(
        if (avatarId == null) PersonaEditorUiState.Editing(PersonaForm(), PersonaForm(), isNew = true)
        else PersonaEditorUiState.Loading
    )
    val uiState: StateFlow<PersonaEditorUiState> = _uiState.asStateFlow()

    private val _done = Channel<Unit>(Channel.BUFFERED)

    /** One-shot: saved, or Back with nothing to lose; leave the screen. */
    val done: Flow<Unit> = _done.receiveAsFlow()

    private val _failed = Channel<PersonaFailure>(Channel.BUFFERED)
    val failed: Flow<PersonaFailure> = _failed.receiveAsFlow()

    init {
        avatarId?.let(::load)
        // Retry in the connection banner loads the page; the editor then loads by itself.
        viewModelScope.launch { page.pageReady.collect { if (_uiState.value is PersonaEditorUiState.LoadFailed) retry() } }
        countTokensWhileEditing()
    }

    fun retry() {
        avatarId?.let(::load)
    }

    fun update(form: PersonaForm) = updateEditing { it.copy(form = form) }

    /** A picture was picked on the phone ([uri] is a content URI). */
    fun setPicture(uri: String) = updateEditing { it.copy(newPictureUri = uri) }

    fun save() {
        val state = _uiState.value as? PersonaEditorUiState.Editing ?: return
        if (!state.canSave) return
        _uiState.value = state.copy(isWorking = true)
        viewModelScope.launch {
            val id = avatarId
            val result = if (id == null) repository.create(state.newPersona()).mapCatching(::onCreated)
            else repository.save(id, state.changes())
            result
                .onSuccess { _done.send(Unit) }
                .onFailure { error ->
                    updateEditing { it.copy(isWorking = false) }
                    _failed.send((error as? PersonaException)?.failure ?: PersonaFailure.Failed)
                }
        }
    }

    /** Without its picture the new persona is edited from here on: another Save sends only the picture, and never makes a second one. */
    private fun onCreated(persona: CreatedPersona) {
        if (persona.isPictureSaved) return
        avatarId = persona.avatarId
        updateEditing { it.copy(original = it.form, isNew = false) }
        throw PersonaException(PersonaFailure.PictureNotSaved)
    }

    /**
     * Back: asks first when changes would be thrown away. While saving there is nothing to discard
     * (it is on its way to SillyTavern), so it just leaves. Back never waits.
     */
    fun back() {
        val state = _uiState.value
        if (state is PersonaEditorUiState.Editing && state.hasChanges && !state.isWorking) {
            updateEditing { it.copy(showDiscard = true) }
        } else {
            _done.trySend(Unit)
        }
    }

    fun keepEditing() = updateEditing { it.copy(showDiscard = false) }

    fun discard() {
        updateEditing { it.copy(showDiscard = false) }
        _done.trySend(Unit)
    }

    private fun PersonaEditorUiState.Editing.newPersona() = PersonaChanges(
        name = form.name.trim(),
        title = form.title.trim(),
        description = form.description,
        pictureUri = newPictureUri
    )

    /** Only what changed, so SillyTavern leaves every other field alone. */
    private fun PersonaEditorUiState.Editing.changes() = PersonaChanges(
        name = form.name.trim().takeIf { form.name != original.name },
        title = form.title.trim().takeIf { form.title != original.title },
        description = form.description.takeIf { it != original.description },
        pictureUri = newPictureUri
    )

    private fun load(id: String) {
        _uiState.value = PersonaEditorUiState.Loading
        viewModelScope.launch {
            _uiState.value = repository.details(id).fold(
                onSuccess = ::editing,
                onFailure = {
                    if ((it as? PersonaException)?.failure == PersonaFailure.NotFound) PersonaEditorUiState.NotFound
                    else PersonaEditorUiState.LoadFailed
                }
            )
        }
    }

    private fun editing(persona: Persona): PersonaEditorUiState.Editing {
        val form = PersonaForm(persona.name, persona.title, persona.description)
        return PersonaEditorUiState.Editing(form = form, original = form, isNew = false, pictureUrl = persona.pictureUrl)
    }

    private inline fun updateEditing(crossinline change: (PersonaEditorUiState.Editing) -> PersonaEditorUiState.Editing) {
        _uiState.update { if (it is PersonaEditorUiState.Editing) change(it) else it }
    }

    private fun countTokensWhileEditing() {
        viewModelScope.launch {
            _uiState.filterIsInstance<PersonaEditorUiState.Editing>()
                .map { it.form.description }
                .distinctUntilChanged()
                .debounce(TOKEN_DEBOUNCE)
                .collect { description ->
                    val count = if (description.isEmpty()) 0 else tokens.count(description)
                    updateEditing { it.copy(tokenCount = count) }
                }
        }
    }

    private companion object {
        val TOKEN_DEBOUNCE = 500.milliseconds
    }
}
