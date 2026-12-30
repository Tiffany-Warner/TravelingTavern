package com.tiffles.travelingtavern.ui.characters.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardImportResult
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.repository.CharacterImportRepository
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.DeleteCharacterException
import com.tiffles.travelingtavern.domain.repository.DeleteCharacterFailure
import com.tiffles.travelingtavern.domain.usecase.characters.GetCharacterLibraryUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface CharactersUiState {
    data object Loading : CharactersUiState
    data class Error(val error: PageError) : CharactersUiState

    /** The library itself is empty (not just the search results). */
    data object Empty : CharactersUiState

    /** [characters] already filtered by [query]; may be empty when nothing matches. */
    data class Success(val characters: List<CharacterSummary>, val query: String) : CharactersUiState
}

/**
 * The long-press options. [optionsFor] is the character whose options sheet is open,
 * [confirmDeleteFor] the one whose delete confirmation is open, [isDeleting] while SillyTavern
 * deletes it. [canDelete] is false while a reply generates (SillyTavern won't delete then).
 */
data class CharacterOptionsState(
    val optionsFor: CharacterSummary? = null,
    val confirmDeleteFor: CharacterSummary? = null,
    val isDeleting: Boolean = false,
    val canDelete: Boolean = true
)

/** One-shot messages for the snackbar. */
sealed interface CharactersEvent {
    /** Deleting [name] failed; [busy] when a reply was generating. */
    data class DeleteFailed(val name: String, val busy: Boolean) : CharactersEvent

    /** Nothing was deleted: the open chat was still being read. */
    data object ChatLoading : CharactersEvent
}

/** What to say after deleting [name] failed; null when the session lease's scrim already shows why. */
internal fun Throwable.toDeleteEvent(name: String): CharactersEvent? = when ((this as? DeleteCharacterException)?.failure) {
    DeleteCharacterFailure.Refused -> null
    DeleteCharacterFailure.ChatLoading -> CharactersEvent.ChatLoading
    DeleteCharacterFailure.Busy -> CharactersEvent.DeleteFailed(name, busy = true)
    else -> CharactersEvent.DeleteFailed(name, busy = false)
}

@HiltViewModel
class CharactersViewModel @Inject constructor(
    getLibrary: GetCharacterLibraryUseCase,
    private val repository: CharacterRepository,
    private val importer: CharacterImportRepository
) : ViewModel() {

    private val query = MutableStateFlow("")

    /** The search text as typed, for the search field. */
    val searchQuery: StateFlow<String> = query.asStateFlow()

    val uiState: StateFlow<CharactersUiState> =
        combine(repository.pageState, getLibrary(query), query) { page, characters, text ->
            when {
                page is PageState.Error -> CharactersUiState.Error(page.error)
                characters == null -> CharactersUiState.Loading
                characters.isEmpty() && text.isBlank() -> CharactersUiState.Empty
                else -> CharactersUiState.Success(characters, text)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), CharactersUiState.Loading)

    private val _isRefreshing = MutableStateFlow(false)

    /** True while a pull-to-refresh is waiting for SillyTavern's answer. */
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    fun setQuery(text: String) {
        query.value = text
    }

    /** Re-reads the characters from the server, e.g. to pick up an avatar changed on the desktop. */
    fun refresh() {
        if (_isRefreshing.value) return
        _isRefreshing.value = true
        viewModelScope.launch {
            try {
                repository.refresh()
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun retry() = repository.retry()

    private val dialogs = MutableStateFlow(CharacterOptionsState())

    val optionsState: StateFlow<CharacterOptionsState> =
        combine(dialogs, repository.generatingChat) { state, generating ->
            state.copy(canDelete = generating == null)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), CharacterOptionsState())

    private val _events = Channel<CharactersEvent>(Channel.BUFFERED)
    val events: Flow<CharactersEvent> = _events.receiveAsFlow()

    /** Long press on a card: opens its options sheet. */
    fun onCharacterLongPress(character: CharacterSummary) = dialogs.update { it.copy(optionsFor = character) }

    /** Closes the options sheet (also before Edit character navigates). */
    fun onDismissOptions() = dialogs.update { it.copy(optionsFor = null) }

    /** Delete character in the sheet: always asks first. */
    fun onDelete() {
        val character = dialogs.value.optionsFor ?: return
        if (!optionsState.value.canDelete) return
        dialogs.update { it.copy(optionsFor = null, confirmDeleteFor = character) }
    }

    fun onDismissDelete() {
        if (dialogs.value.isDeleting) return
        dialogs.update { it.copy(confirmDeleteFor = null) }
    }

    /**
     * The confirmation's Delete: SillyTavern deletes the character and its chats. On success the
     * card disappears by itself (the page re-sends the list); on failure a snackbar says so,
     * except for a session-lease refusal, whose scrim already says why.
     */
    fun onConfirmDelete() {
        val state = dialogs.value
        val character = state.confirmDeleteFor ?: return
        if (state.isDeleting || !optionsState.value.canDelete) return
        dialogs.update { it.copy(isDeleting = true) }
        viewModelScope.launch {
            repository.deleteCharacter(character.id).onFailure { error ->
                error.toDeleteEvent(character.name)?.let { _events.send(it) }
            }
            dialogs.update { it.copy(confirmDeleteFor = null, isDeleting = false) }
        }
    }

    private val addStep = MutableStateFlow<AddCharacterStep?>(null)
    private var importJob: Job? = null

    /** The + and its sheet. */
    val addState: StateFlow<AddCharacterState> =
        combine(addStep, repository.generatingChat) { step, generating ->
            AddCharacterState(step, canImport = generating == null)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), AddCharacterState())

    private val _imported = Channel<String>(Channel.BUFFERED)

    /**
     * One-shot: a card was imported; open the character by its ID. Only while the screen is showing: an
     * import that ends after the user left doesn't open it on return.
     */
    val imported: Flow<String> = _imported.receiveAsFlow()

    /** Main thread only. The screen is showing; a rotation doesn't count as leaving. */
    private var showing = false

    fun onScreenShown() {
        showing = true
    }

    /** The user left the screen: drops an imported character that the screen didn't open yet. */
    fun onScreenLeft() {
        showing = false
        while (_imported.tryReceive().isSuccess) Unit
    }

    fun onAdd() {
        if (importJob?.isActive != true) addStep.value = AddCharacterStep.Choosing
    }

    /** Closes the sheet. An import goes on until [cancelImport]. */
    fun onDismissAdd() {
        if (importJob?.isActive != true) addStep.value = null
    }

    /** The user picked the file behind [uri]. The one import at a time. */
    fun importCard(uri: String) = importCard(uri, replaceExpressions = false)

    /** The user agreed that the card's expression pictures replace those of another character. */
    fun importAnyway() {
        val step = addStep.value as? AddCharacterStep.ReplacesExpressions ?: return
        importCard(step.uri, replaceExpressions = true)
    }

    private fun importCard(uri: String, replaceExpressions: Boolean) {
        if (importJob?.isActive == true) return
        addStep.value = AddCharacterStep.Importing
        importJob = viewModelScope.launch {
            when (val result = importer.importCard(uri, replaceExpressions)) {
                is CardImportResult.Imported -> {
                    addStep.value = null
                    if (showing) _imported.send(result.characterId)
                }
                is CardImportResult.ReplacesExpressions -> addStep.value = AddCharacterStep.ReplacesExpressions(uri, result.name)
                is CardImportResult.Failed -> addStep.value = AddCharacterStep.ImportFailed(result.failure)
            }
        }
    }

    fun cancelImport() {
        importJob?.cancel()
        importJob = null
        addStep.value = null
    }

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
