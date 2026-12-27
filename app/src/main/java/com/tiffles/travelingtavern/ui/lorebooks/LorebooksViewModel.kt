package com.tiffles.travelingtavern.ui.lorebooks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFilter
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.SavedNames
import com.tiffles.travelingtavern.domain.repository.LorebookException
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.LorebookImportRepository
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.usecase.lorebooks.CreateLorebookUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.FilterLorebooksUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebooksUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.LorebookNameCheck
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

sealed interface LorebooksUiState {
    data object Loading : LorebooksUiState
    data class Error(val error: PageError) : LorebooksUiState

    /** There are no lorebooks at all (not just none matching). */
    data object Empty : LorebooksUiState

    /**
     * [cards] already filtered; may be empty when nothing matches. [filterCharacters] are the
     * Character chip's choices (empty = chip hidden); [selectedCharacter] is set while the
     * Character filter is on.
     */
    data class Success(
        val cards: List<LorebookCard>,
        val filter: LorebookFilter,
        val filterCharacters: List<CharacterSummary>,
        val selectedCharacter: CharacterSummary?
    ) : LorebooksUiState
}

/** The create sheet's state. [failed] is set when SillyTavern refused or didn't answer. */
data class CreateLorebookState(
    val name: String = "",
    val check: LorebookNameCheck = LorebookNameCheck.Empty,
    val isCreating: Boolean = false,
    val failed: Boolean = false,
    /** No answer in time: SillyTavern may still have created it. */
    val maybeSaved: Boolean = false
) {
    val canCreate: Boolean get() = check == LorebookNameCheck.Ok && !isCreating
}

@HiltViewModel
class LorebooksViewModel @Inject constructor(
    getLorebooks: GetLorebooksUseCase,
    private val filterLorebooks: FilterLorebooksUseCase,
    private val createLorebook: CreateLorebookUseCase,
    private val repository: LorebookRepository,
    importRepository: LorebookImportRepository
) : ViewModel() {

    private val filter = MutableStateFlow<LorebookFilter>(LorebookFilter.All)
    private val query = MutableStateFlow("")
    private val allCards = getLorebooks().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The search text as typed, for the search field. */
    val searchQuery: StateFlow<String> = query.asStateFlow()

    val uiState: StateFlow<LorebooksUiState> =
        combine(repository.pageState, allCards, filter, query) { page, cards, chip, text ->
            when {
                page is PageState.Error -> LorebooksUiState.Error(page.error)
                cards == null -> LorebooksUiState.Loading
                cards.isEmpty() -> LorebooksUiState.Empty
                else -> success(cards, chip, text)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), LorebooksUiState.Loading)

    private val _isRefreshing = MutableStateFlow(false)

    /** True while a pull-to-refresh is waiting for SillyTavern's answer. */
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _createState = MutableStateFlow(CreateLorebookState())
    val createState: StateFlow<CreateLorebookState> = _createState.asStateFlow()

    private val _openLorebook = Channel<String>(Channel.BUFFERED)

    /**
     * One-shot: a lorebook was created or imported; open it by name. Only while the screen is showing: a
     * create or import that ends after the user left (another tab or screen) doesn't open it on return.
     */
    val openLorebook: Flow<String> = _openLorebook.receiveAsFlow()

    /** The + sheet and the import of a file. */
    val importer = LorebookImporter(importRepository, viewModelScope, ::existingNames, onAdded = ::openIfShowing)

    /** Whether the name typed for an imported lorebook can be used. */
    val importNameCheck: StateFlow<LorebookNameCheck> = combine(importer.step, allCards) { step, _ -> nameCheckOf(step) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LorebookNameCheck.Ok)

    /** Main thread only. The screen is showing; a rotation doesn't count as leaving. */
    private var showing = false

    fun onScreenShown() {
        showing = true
    }

    /** The user left the screen: drops a lorebook to open that the screen didn't take yet. */
    fun onScreenLeft() {
        showing = false
        while (_openLorebook.tryReceive().isSuccess) Unit
    }

    fun setFilter(value: LorebookFilter) {
        filter.value = value
    }

    fun setQuery(text: String) {
        query.value = text
    }

    /** Back to All with no search text. */
    fun clearFilters() {
        filter.value = LorebookFilter.All
        query.value = ""
    }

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

    /** The create sheet opened: start from an empty name. */
    fun startCreate() {
        _createState.value = CreateLorebookState()
    }

    fun setCreateName(name: String) {
        _createState.update {
            it.copy(name = name, check = createLorebook.check(name, existingNames()), failed = false, maybeSaved = false)
        }
    }

    fun create() {
        val state = _createState.value
        if (!state.canCreate) return
        _createState.value = state.copy(isCreating = true, failed = false, maybeSaved = false)
        viewModelScope.launch {
            createLorebook(state.name)
                .onSuccess { name ->
                    _createState.value = CreateLorebookState()
                    openIfShowing(name)
                }
                .onFailure { error ->
                    val failure = (error as? LorebookException)?.failure
                    _createState.update {
                        when (failure) {
                            LorebookFailure.NameTaken -> it.copy(isCreating = false, check = LorebookNameCheck.Taken)
                            LorebookFailure.MaybeSaved -> it.copy(isCreating = false, maybeSaved = true)
                            else -> it.copy(isCreating = false, failed = true)
                        }
                    }
                }
        }
    }

    private suspend fun openIfShowing(name: String) {
        if (showing) _openLorebook.send(name)
    }

    /** SillyTavern leaves some signs out of a name: it is checked as it would be saved. */
    private fun nameCheckOf(step: AddLorebookStep?): LorebookNameCheck =
        if (step is AddLorebookStep.Naming) createLorebook.check(SavedNames.clean(step.name), existingNames()) else LorebookNameCheck.Ok

    private fun existingNames(): List<String> = allCards.value.orEmpty().map { it.lorebook.name }

    private fun success(cards: List<LorebookCard>, chip: LorebookFilter, text: String): LorebooksUiState.Success {
        val choices = filterLorebooks.charactersWithLorebooks(cards)
        val selected = (chip as? LorebookFilter.Character)?.let { c -> choices.firstOrNull { it.id == c.characterId } }
        // A character that no longer has a lorebook can't stay selected.
        val effective = if (chip is LorebookFilter.Character && selected == null) LorebookFilter.All else chip
        return LorebooksUiState.Success(
            cards = filterLorebooks(cards, effective, text),
            filter = effective,
            filterCharacters = choices,
            selectedCharacter = selected
        )
    }

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
