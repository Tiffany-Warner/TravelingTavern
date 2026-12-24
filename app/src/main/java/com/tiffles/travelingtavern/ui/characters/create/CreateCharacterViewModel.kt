package com.tiffles.travelingtavern.ui.characters.create

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.CharacterChanges
import com.tiffles.travelingtavern.domain.model.characters.CharacterField
import com.tiffles.travelingtavern.domain.model.characters.CharacterName
import com.tiffles.travelingtavern.domain.model.characters.NewCharacter
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.CreateCharacterException
import com.tiffles.travelingtavern.domain.repository.CreateCharacterFailure
import com.tiffles.travelingtavern.domain.repository.TokenCounter
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The fields whose tokens are counted. */
private val countedFields = listOf(
    CharacterField.Name,
    CharacterField.Description,
    CharacterField.FirstMessage,
    CharacterField.Scenario,
    CharacterField.Personality,
    CharacterField.Reminder,
    CharacterField.StartInstructions,
    CharacterField.EndInstructions
)

/** Those SillyTavern sends with every message, whatever the chat holds (its "permanent" tokens). */
private val alwaysSentFields = setOf(
    CharacterField.Name,
    CharacterField.Description,
    CharacterField.Scenario,
    CharacterField.Personality,
    CharacterField.Reminder
)

/** [text] is [tokens] tokens long. */
data class CountedText(val text: String, val tokens: Int)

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
 * Edit mode when [editingId] is set: [original] holds the values read from the card and
 * [currentPictureUrl] its portrait.
 *
 * [unsureFields] were sent by a save that failed or wasn't answered, so the card may already hold them:
 * they are sent again with the next save, also when typed back to what they were.
 *
 * [counts] has the last token count of each counted field; [tokensIn] says whether it still holds.
 */
data class CreateCharacterUiState(
    val form: CharacterCard = CharacterCard(),
    val pictureUri: String? = null,
    val pictureCrop: PhotoCrop = PhotoCrop.Full,
    val isSaving: Boolean = false,
    val isGenerating: Boolean = false,
    val error: CreateCharacterError? = null,
    val showDiscard: Boolean = false,
    val editingId: String? = null,
    val load: CardLoad = CardLoad.Loaded,
    val original: CharacterCard? = null,
    val unsureFields: Set<CharacterField> = emptySet(),
    val currentPictureUrl: String? = null,
    val counts: Map<CharacterField, CountedText> = emptyMap()
) {
    val isEditing: Boolean get() = editingId != null

    /**
     * Edit mode: only the fields that differ from the card (see [CharacterCard.changesFrom]), plus a
     * newly picked picture. Empty in create mode and until the card has loaded.
     */
    val changes: CharacterChanges
        get() {
            val loaded = original ?: return CharacterChanges()
            return CharacterChanges(fields = form.changesFrom(loaded, unsureFields), pictureUri = pictureUri, pictureCrop = pictureCrop)
        }

    /** Edit mode: the name was emptied. */
    val isNameMissing: Boolean get() = isEditing && load == CardLoad.Loaded && form.name.isBlank()

    val canSave: Boolean
        get() = !isSaving && !isGenerating && when {
            isEditing -> load == CardLoad.Loaded && !isNameMissing && !changes.isEmpty
            else -> CharacterName.isUsable(form.name)
        }

    /** Tokens in [field]'s text as it is now; null while it is being counted or when no count came. */
    fun tokensIn(field: CharacterField): Int? {
        val text = field.valueIn(form)
        return if (text.isEmpty()) 0 else counts[field]?.takeIf { it.text == text }?.tokens
    }

    /** Tokens sent with every message, or null while one of those fields has no count. */
    val alwaysSentTokens: Int?
        get() = alwaysSentFields.sumOf { tokensIn(it) ?: return null }

    /** The name SillyTavern will save, when it differs from what was typed. Create only. */
    val savedAs: String?
        get() = if (isEditing) null else CharacterName.savedAs(form.name)

    /** Anything that Back would throw away. */
    val hasInput: Boolean
        get() = if (isEditing) {
            !changes.isEmpty
        } else {
            pictureUri != null || form.changesFrom(CharacterCard()).values.any { it.isNotBlank() }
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
    private val tokenCounter: TokenCounter,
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
        countedFields.forEach(::countTokensWhileEditing)
    }

    /** Edit mode: reads the card again after a failed load. */
    fun retryLoad() {
        val id = editingId ?: return
        if (_uiState.value.load == CardLoad.Failed) loadCard(id)
    }

    /** Ignored while saving: the fields are read-only then. */
    fun update(form: CharacterCard) = updateUnlessSaving { it.copy(form = form, error = null) }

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
                    .onFailure {
                        _uiState.update {
                            it.copy(
                                isSaving = false,
                                error = CreateCharacterError.Failed,
                                unsureFields = it.unsureFields + state.changes.fields.keys
                            )
                        }
                    }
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
                    _uiState.update { it.copy(load = CardLoad.Loaded, form = card, original = card) }
                }
                .onFailure { _uiState.update { it.copy(load = CardLoad.Failed) } }
        }
    }

    private fun CreateCharacterUiState.newCharacter() = NewCharacter(
        card = form,
        pictureUri = pictureUri,
        pictureCrop = pictureCrop
    )

    /** Counts [field] again once its text has stayed the same for a moment; only that field, not the others. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun countTokensWhileEditing(field: CharacterField) {
        viewModelScope.launch {
            _uiState.map { field.valueIn(it.form) }.distinctUntilChanged().collectLatest { text ->
                if (text.isEmpty()) return@collectLatest
                delay(TOKEN_DEBOUNCE)
                val tokens = countWithRetries(text) ?: return@collectLatest
                _uiState.update { it.copy(counts = it.counts + (field to CountedText(text, tokens))) }
            }
        }
    }

    /** A count can fail while the page is still loading or the connection is slow, so it is asked for again. */
    private suspend fun countWithRetries(text: String): Int? {
        repeat(TOKEN_RETRIES) {
            tokenCounter.count(text)?.let { return it }
            delay(TOKEN_RETRY_DELAY)
        }
        return tokenCounter.count(text)
    }

    private fun Throwable.toUiError(): CreateCharacterError =
        if ((this as? CreateCharacterException)?.failure == CreateCharacterFailure.MaybeSaved) CreateCharacterError.MaybeSaved
        else CreateCharacterError.Failed

    private inline fun updateUnlessSaving(crossinline change: (CreateCharacterUiState) -> CreateCharacterUiState) {
        _uiState.update { if (it.isSaving) it else change(it) }
    }

    private companion object {
        val TOKEN_DEBOUNCE = 500.milliseconds
        const val TOKEN_RETRIES = 3
        val TOKEN_RETRY_DELAY = 5.seconds
    }
}
