package com.tiffles.travelingtavern.ui.characters.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.DeleteCharacterException
import com.tiffles.travelingtavern.domain.repository.DeleteCharacterFailure
import com.tiffles.travelingtavern.domain.usecase.characters.GetCharacterLibraryUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.seconds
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
}

@HiltViewModel
class CharactersViewModel @Inject constructor(
    getLibrary: GetCharacterLibraryUseCase,
    private val repository: CharacterRepository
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
                when ((error as? DeleteCharacterException)?.failure) {
                    // The session lease's scrim already shows why.
                    DeleteCharacterFailure.Refused -> Unit
                    DeleteCharacterFailure.Busy -> _events.send(CharactersEvent.DeleteFailed(character.name, busy = true))
                    else -> _events.send(CharactersEvent.DeleteFailed(character.name, busy = false))
                }
            }
            dialogs.update { it.copy(confirmDeleteFor = null, isDeleting = false) }
        }
    }

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
