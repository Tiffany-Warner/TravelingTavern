package com.tiffles.travelingtavern.ui.characters.create

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.characters.CharacterChanges
import com.tiffles.travelingtavern.domain.model.characters.CharacterName
import com.tiffles.travelingtavern.domain.model.characters.NewCharacter
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.CreateCharacterException
import com.tiffles.travelingtavern.domain.repository.CreateCharacterFailure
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

/** The fields as typed. */
data class CharacterForm(
    val name: String = "",
    val description: String = "",
    val firstMessage: String = ""
)

/** The inline error above Save. */
enum class CreateCharacterError {
    /** "Couldn't create the character. Try again." / in edit mode "Couldn't save the changes. Try again." */
    Failed,

    /** Sent but unanswered, and no new card found: "Check Characters before trying again." Create only. */
    MaybeSaved
}

/** Edit mode's card read. Create mode is always [Loaded]. */
enum class CardLoad { Loading, Failed, Loaded }

/**
 * [pictureUri] is a picture picked on the phone (a content URI), [pictureCrop] the 2:3 part of it
 * the user framed. [isGenerating]: SillyTavern is
 * writing a reply, so Save waits (SillyTavern's own Create refuses meanwhile).
 *
 * Edit mode when [editingId] is set: [original] holds the values read from the card,
 * [currentPictureUrl] its portrait, and the name can't change.
 */
data class CreateCharacterUiState(
    val form: CharacterForm = CharacterForm(),
    val pictureUri: String? = null,
    val pictureCrop: PhotoCrop = PhotoCrop.Full,
    val isSaving: Boolean = false,
    val isGenerating: Boolean = false,
    val error: CreateCharacterError? = null,
    val showDiscard: Boolean = false,
    val editingId: String? = null,
    val load: CardLoad = CardLoad.Loaded,
    val original: CharacterForm? = null,
    val currentPictureUrl: String? = null
) {
    val isEditing: Boolean get() = editingId != null

    /**
     * Edit mode: only the fields that differ from the card, exactly as typed (nothing trimmed),
     * plus a newly picked picture. Empty in create mode and until the card has loaded.
     */
    val changes: CharacterChanges
        get() {
            val loaded = original ?: return CharacterChanges()
            return CharacterChanges(
                description = form.description.takeIf { it != loaded.description },
                firstMessage = form.firstMessage.takeIf { it != loaded.firstMessage },
                pictureUri = pictureUri,
                pictureCrop = pictureCrop
            )
        }

    val canSave: Boolean
        get() = !isSaving && !isGenerating && when {
            isEditing -> load == CardLoad.Loaded && !changes.isEmpty
            else -> CharacterName.isUsable(form.name)
        }

    /** The name SillyTavern will save, when it differs from what was typed. Create only. */
    val savedAs: String?
        get() = if (isEditing) null else CharacterName.savedAs(form.name)

    /** Anything that Back would throw away. */
    val hasInput: Boolean
        get() = if (isEditing) {
            !changes.isEmpty
        } else {
            form.name.isNotBlank() || form.description.isNotBlank() || form.firstMessage.isNotBlank() || pictureUri != null
        }
}

sealed interface CreateCharacterEvent {
    /** Leave the screen (also after an edit was saved). */
    data object Close : CreateCharacterEvent

    /** Created: open [characterId]'s chat in place of this screen. */
    data class OpenChat(val characterId: String) : CreateCharacterEvent
}

/**
 * Create a character, or edit one when the route carries a character ID: saved
 * with SillyTavern's own create and update code through the repository.
 */
@HiltViewModel
class CreateCharacterViewModel @Inject constructor(
    private val repository: CharacterRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val editingId: String? = savedStateHandle[Routes.FullScreen.EditCharacter.ARG_CHARACTER_ID]

    private val _uiState = MutableStateFlow(
        CreateCharacterUiState(editingId = editingId, load = if (editingId != null) CardLoad.Loading else CardLoad.Loaded)
    )
    val uiState: StateFlow<CreateCharacterUiState> = _uiState.asStateFlow()

    // A channel, not a SharedFlow: an event sent while the screen isn't collecting (a rotation)
    // waits for it instead of being dropped, which would leave Save spinning.
    private val _events = Channel<CreateCharacterEvent>(Channel.BUFFERED)
    val events: Flow<CreateCharacterEvent> = _events.receiveAsFlow()

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            repository.generatingChat.collect { chat -> _uiState.update { it.copy(isGenerating = chat != null) } }
        }
        if (editingId != null) {
            viewModelScope.launch {
                repository.characters.collect { all ->
                    val portrait = all?.firstOrNull { it.id == editingId }?.portraitUrl
                    _uiState.update { it.copy(currentPictureUrl = portrait) }
                }
            }
            loadCard(editingId)
        }
    }

    /** Edit mode: reads the card again after a failed load. */
    fun retryLoad() {
        val id = editingId ?: return
        if (_uiState.value.load == CardLoad.Failed) loadCard(id)
    }

    /** Ignored while saving: the fields are read-only then. The name never changes in edit mode. */
    fun update(form: CharacterForm) = updateUnlessSaving {
        val kept = if (it.isEditing) form.copy(name = it.form.name) else form
        it.copy(form = kept, error = null)
    }

    /** A picked picture ([uri]) and the 2:3 part of it the user framed ([crop]); saved with Save. */
    fun setPicture(uri: String, crop: PhotoCrop) =
        updateUnlessSaving { it.copy(pictureUri = uri, pictureCrop = crop, error = null) }

    /** Drops the unsaved pick, back to SillyTavern's default avatar (Create; in Edit the card's own picture shows again). */
    fun clearPicture() = updateUnlessSaving { it.copy(pictureUri = null, pictureCrop = PhotoCrop.Full) }

    fun save() {
        val state = _uiState.value
        if (!state.canSave) return
        _uiState.value = state.copy(isSaving = true, error = null)
        viewModelScope.launch {
            val id = state.editingId
            if (id != null) {
                repository.updateCharacter(id, state.changes)
                    .onSuccess { _events.send(CreateCharacterEvent.Close) }
                    .onFailure { _uiState.update { it.copy(isSaving = false, error = CreateCharacterError.Failed) } }
            } else {
                repository.createCharacter(state.newCharacter())
                    .onSuccess { avatar -> _events.send(CreateCharacterEvent.OpenChat(avatar)) }
                    .onFailure { error -> _uiState.update { it.copy(isSaving = false, error = error.toUiError()) } }
            }
        }
    }

    /**
     * Back: asks first when something would be thrown away. While saving there is nothing to
     * discard (it is on its way to SillyTavern), so it just leaves; while loading
     * nothing was typed yet. Back never waits (no lockout).
     */
    fun back() {
        val state = _uiState.value
        if (state.hasInput && !state.isSaving) {
            _uiState.update { it.copy(showDiscard = true) }
        } else {
            _events.trySend(CreateCharacterEvent.Close)
        }
    }

    fun keepEditing() = _uiState.update { it.copy(showDiscard = false) }

    fun discard() {
        _uiState.update { it.copy(showDiscard = false) }
        _events.trySend(CreateCharacterEvent.Close)
    }

    /** The fields appear only once the card arrived, so nothing typed can be overwritten. */
    private fun loadCard(id: String) {
        loadJob?.cancel()
        _uiState.update { it.copy(load = CardLoad.Loading) }
        loadJob = viewModelScope.launch {
            repository.loadCharacterCard(id)
                .onSuccess { card ->
                    val form = CharacterForm(name = card.name, description = card.description, firstMessage = card.firstMessage)
                    _uiState.update { it.copy(load = CardLoad.Loaded, form = form, original = form) }
                }
                .onFailure { _uiState.update { it.copy(load = CardLoad.Failed) } }
        }
    }

    private fun CreateCharacterUiState.newCharacter() = NewCharacter(
        name = form.name.trim(),
        description = form.description,
        firstMessage = form.firstMessage,
        pictureUri = pictureUri,
        pictureCrop = pictureCrop
    )

    private fun Throwable.toUiError(): CreateCharacterError =
        if ((this as? CreateCharacterException)?.failure == CreateCharacterFailure.MaybeSaved) CreateCharacterError.MaybeSaved
        else CreateCharacterError.Failed

    private inline fun updateUnlessSaving(crossinline change: (CreateCharacterUiState) -> CreateCharacterUiState) {
        _uiState.update { if (it.isSaving) it else change(it) }
    }
}
