package com.tiffles.travelingtavern.ui.characters.lorebooks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebooksUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** One row of the Add lorebooks sheet. [isTied]: already tied (Primary or Additional). */
data class AddLorebookOption(val card: LorebookCard, val isTied: Boolean, val isPrimary: Boolean)

/** A lorebook waiting for the untie confirmation; [isPrimary] when it is the Primary (saved in the card). */
data class UntieRequest(val name: String, val isPrimary: Boolean)

sealed interface CharacterLorebooksUiState {
    data object Loading : CharacterLorebooksUiState
    data class Error(val error: PageError) : CharacterLorebooksUiState

    /** The character was deleted elsewhere. */
    data object NotFound : CharacterLorebooksUiState

    /**
     * [primary] is the character's Primary Lorebook, if any; [additional] its Additional ones by
     * name. [addOptions] lists every lorebook for the Add sheet, tied ones first. [saving] holds
     * the lorebooks being written; [isAdding] while the sheet's Add runs.
     */
    data class Success(
        val character: CharacterSummary,
        val primary: LorebookCard?,
        val additional: List<LorebookCard>,
        val addOptions: List<AddLorebookOption>,
        val untie: UntieRequest? = null,
        val saving: Set<String> = emptySet(),
        val isAdding: Boolean = false
    ) : CharacterLorebooksUiState
}

sealed interface CharacterLorebooksEvent {
    /** The Add sheet's lorebooks are tied; close it. */
    data object Added : CharacterLorebooksEvent

    data object AddFailed : CharacterLorebooksEvent

    /** Untying [name] didn't work; it stays tied. */
    data class UntieFailed(val name: String) : CharacterLorebooksEvent
}

/**
 * One character's lorebooks: its Primary (saved in the card) and its Additional ones (saved in
 * SillyTavern's settings), from the same lorebook list the Lorebooks tab shows, so both sides
 * always agree. Adds only Additional links; unties either kind after a confirmation.
 */
@HiltViewModel
class CharacterLorebooksViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    getLorebooks: GetLorebooksUseCase,
    characters: CharacterRepository,
    private val repository: LorebookRepository
) : ViewModel() {

    val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.CharacterLorebooks.ARG_CHARACTER_ID])

    private val saving = MutableStateFlow<Set<String>>(emptySet())
    private val untie = MutableStateFlow<UntieRequest?>(null)
    private val adding = MutableStateFlow(false)
    private val local = combine(saving, untie, adding, ::LocalState)

    private val _events = Channel<CharacterLorebooksEvent>(Channel.BUFFERED)
    val events: Flow<CharacterLorebooksEvent> = _events.receiveAsFlow()

    val uiState: StateFlow<CharacterLorebooksUiState> =
        combine(repository.pageState, getLorebooks(), characters.characters, local) { page, cards, library, state ->
            when {
                page is PageState.Error -> CharacterLorebooksUiState.Error(page.error)
                cards == null || library == null -> CharacterLorebooksUiState.Loading
                else -> library.find { it.id == characterId }
                    ?.let { successState(it, cards, state) }
                    ?: CharacterLorebooksUiState.NotFound
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), CharacterLorebooksUiState.Loading)

    /** Reloads the SillyTavern page after an error. */
    fun retry() = repository.retry()

    /**
     * Ties every lorebook in [names] as an Additional Lorebook, one after another. Stops at the
     * first failure; the ones tied before it stay tied, and the list shows them.
     */
    fun add(names: Set<String>) {
        if (names.isEmpty() || adding.value) return
        adding.value = true
        viewModelScope.launch {
            val allTied = names.all { repository.setCharacterLorebook(it, characterId, tied = true).isSuccess }
            if (allTied) {
                awaitList { books -> names.all { name -> books.isTied(name) } }
                _events.send(CharacterLorebooksEvent.Added)
            } else {
                _events.send(CharacterLorebooksEvent.AddFailed)
            }
            adding.value = false
        }
    }

    /** Asks for the confirmation before untying [name]; nothing happens while it is being written. */
    fun requestUntie(name: String) {
        val state = uiState.value as? CharacterLorebooksUiState.Success ?: return
        if (name in saving.value || state.isAdding) return
        when {
            state.primary?.lorebook?.name == name -> untie.value = UntieRequest(name, isPrimary = true)
            state.additional.any { it.lorebook.name == name } -> untie.value = UntieRequest(name, isPrimary = false)
        }
    }

    fun cancelUntie() {
        untie.value = null
    }

    /**
     * The untie was confirmed: unties the waiting lorebook (from the card for the Primary). It
     * shows as saving until the lorebook list stops listing the link, or a short wait passes.
     */
    fun confirmUntie() {
        val request = untie.value ?: return
        untie.value = null
        if (request.name in saving.value) return
        saving.update { it + request.name }
        viewModelScope.launch {
            val result = if (request.isPrimary) repository.untiePrimaryLorebook(request.name, characterId)
            else repository.setCharacterLorebook(request.name, characterId, tied = false)
            result
                .onSuccess {
                    awaitList { books ->
                        if (request.isPrimary) !books.isPrimary(request.name) else !books.isTied(request.name)
                    }
                }
                .onFailure { _events.send(CharacterLorebooksEvent.UntieFailed(request.name)) }
            saving.update { it - request.name }
        }
    }

    private fun successState(
        character: CharacterSummary,
        cards: List<LorebookCard>,
        state: LocalState
    ): CharacterLorebooksUiState.Success {
        val primary = cards.firstOrNull { characterId in it.lorebook.primaryCharacterIds }
        val additional = cards.filter { it !== primary && characterId in it.lorebook.characterIds }
        val tied = listOfNotNull(primary) + additional
        val tiedNames = tied.mapTo(HashSet()) { it.lorebook.name }
        val options = (tied + cards.filterNot { it.lorebook.name in tiedNames }).map {
            AddLorebookOption(card = it, isTied = it.lorebook.name in tiedNames, isPrimary = it === primary)
        }
        // A pending untie whose lorebook went away is dropped, so its dialog can't come back by itself.
        val untieShown = state.untie?.takeIf { it.name in tiedNames }
        if (state.untie != null && untieShown == null) untie.value = null
        return CharacterLorebooksUiState.Success(
            character = character,
            primary = primary,
            additional = additional,
            addOptions = options,
            untie = untieShown,
            saving = state.saving,
            isAdding = state.adding
        )
    }

    private fun List<Lorebook>.isTied(name: String): Boolean = any { it.name == name && characterId in it.characterIds }

    private fun List<Lorebook>.isPrimary(name: String): Boolean = any { it.name == name && characterId in it.primaryCharacterIds }

    /** Waits, at most a short while, for SillyTavern's lorebook list to show a write. */
    private suspend fun awaitList(done: (List<Lorebook>) -> Boolean) {
        withTimeoutOrNull(LIST_CONFIRM_TIMEOUT) { repository.lorebooks.first { it != null && done(it) } }
    }

    private data class LocalState(val saving: Set<String>, val untie: UntieRequest?, val adding: Boolean)

    private companion object {
        val STOP_TIMEOUT = 5.seconds
        val LIST_CONFIRM_TIMEOUT = 5.seconds
    }
}
