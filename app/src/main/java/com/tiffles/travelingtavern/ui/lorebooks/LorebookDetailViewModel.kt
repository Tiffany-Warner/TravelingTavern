package com.tiffles.travelingtavern.ui.lorebooks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookPicture
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.repository.LorebookException
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.usecase.lorebooks.DeleteLorebookUseCase
import com.tiffles.travelingtavern.domain.usecase.characters.GetCharacterLibraryUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebookEntriesUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebooksUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.SetLorebookActiveUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.SetLorebookPhotoUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.SetLorebookPictureUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Loading a lorebook's entries. */
sealed interface EntriesLoad {
    data object Loading : EntriesLoad
    data class Loaded(val entries: List<LorebookEntry>) : EntriesLoad
    data class Failed(val failure: LorebookFailure) : EntriesLoad
}

sealed interface LorebookDetailUiState {
    data object Loading : LorebookDetailUiState
    data class Error(val error: PageError) : LorebookDetailUiState

    /** The lorebook was deleted or renamed elsewhere. */
    data object NotFound : LorebookDetailUiState
    data object LoadFailed : LorebookDetailUiState

    /**
     * [characters] and [personaNames] are where it's attached (an empty persona name = the
     * current persona). [isGlobal] already includes a switch the user just flipped. [picture] is
     * its cover; [pictureCharacters] the characters a picture can come from, attached ones first.
     * [coverUrl], [coverCrop] and [coverIsPortrait] are what the cover shows, as on the Lorebooks grid (null: the book tile).
     */
    data class Success(
        val name: String,
        val entries: List<LorebookEntry>,
        val isGlobal: Boolean,
        val characters: List<CharacterSummary>,
        val personaNames: List<String>,
        val isWorking: Boolean,
        val picture: LorebookPicture? = null,
        val pictureCharacters: List<CharacterSummary> = emptyList(),
        val coverUrl: String? = null,
        val coverCrop: PhotoCrop? = null,
        val coverIsPortrait: Boolean = false
    ) : LorebookDetailUiState
}

@HiltViewModel
class LorebookDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    getLorebooks: GetLorebooksUseCase,
    private val getEntries: GetLorebookEntriesUseCase,
    private val setActive: SetLorebookActiveUseCase,
    private val deleteLorebook: DeleteLorebookUseCase,
    private val setPicture: SetLorebookPictureUseCase,
    private val setPhoto: SetLorebookPhotoUseCase,
    getCharacterLibrary: GetCharacterLibraryUseCase,
    private val repository: LorebookRepository
) : ViewModel() {

    val name: String = checkNotNull(savedStateHandle[Routes.FullScreen.LorebookDetail.ARG_NAME])

    private val load = MutableStateFlow<EntriesLoad>(EntriesLoad.Loading)

    /** The global switch's value while SillyTavern hasn't confirmed it yet. */
    private val pendingGlobal = MutableStateFlow<Boolean?>(null)
    private val working = MutableStateFlow(false)

    private val _closed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** One-shot: the lorebook was deleted; leave the screen. */
    val closed: SharedFlow<Unit> = _closed.asSharedFlow()

    private val _actionFailed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** One-shot: a toggle or delete didn't work. */
    val actionFailed: SharedFlow<Unit> = _actionFailed.asSharedFlow()

    private val _pictureSaved = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** One-shot: the picture was set or removed; close the sheet or dialog. */
    val pictureSaved: SharedFlow<Unit> = _pictureSaved.asSharedFlow()

    private val _pictureFailed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** One-shot: setting or removing the picture didn't work; the old one stays. */
    val pictureFailed: SharedFlow<Unit> = _pictureFailed.asSharedFlow()

    private val card = combine(getLorebooks(), pendingGlobal) { cards, pending ->
        val found = cards?.firstOrNull { it.lorebook.name == name }
        // SillyTavern confirmed the flip: the list now says the same.
        if (found != null && found.lorebook.isGlobal == pending) pendingGlobal.value = null
        found
    }

    /** The lorebook's card, with the characters its picture can come from. */
    private val cardWithLibrary = combine(card, getCharacterLibrary(flowOf(""))) { found, library ->
        found to pictureCharacters(found, library.orEmpty())
    }

    val uiState: StateFlow<LorebookDetailUiState> =
        combine(repository.pageState, load, cardWithLibrary, pendingGlobal, working) { page, entries, (found, pickable), pending, busy ->
            when {
                page is PageState.Error -> LorebookDetailUiState.Error(page.error)
                entries is EntriesLoad.Loading -> LorebookDetailUiState.Loading
                entries is EntriesLoad.Failed && entries.failure == LorebookFailure.NotFound ->
                    LorebookDetailUiState.NotFound
                entries is EntriesLoad.Failed -> LorebookDetailUiState.LoadFailed
                else -> LorebookDetailUiState.Success(
                    name = name,
                    entries = (entries as EntriesLoad.Loaded).entries,
                    isGlobal = pending ?: found?.lorebook?.isGlobal ?: false,
                    characters = found?.characters.orEmpty(),
                    personaNames = found?.lorebook?.personaNames.orEmpty(),
                    isWorking = busy,
                    picture = found?.lorebook?.picture,
                    pictureCharacters = pickable,
                    coverUrl = found?.coverUrl,
                    coverCrop = found?.coverCrop,
                    coverIsPortrait = found?.coverIsPortrait ?: false
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LorebookDetailUiState.Loading)

    private var loadJob: Job? = null
    private var retryJob: Job? = null

    init {
        reload()
        viewModelScope.launch {
            repository.entriesChanged.filter { it == name }.collect { reload() }
        }
        // A fresh page (Use here, a takeover, Refresh, Retry) may hold newer entries, or be the
        // first page that can answer at all. Loaded entries stay if only this re-read fails.
        viewModelScope.launch {
            repository.pageReady.collect { reload(keepLoadedOnFailure = true) }
        }
    }

    /**
     * Reads the entries again. Loaded entries stay on screen until the answer comes; with
     * [keepLoadedOnFailure] they also stay if the read fails (a lorebook that is gone still shows
     * NotFound). A newer read replaces one still running.
     */
    fun reload(keepLoadedOnFailure: Boolean = false) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val shown = load.value
            if (shown !is EntriesLoad.Loaded) load.value = EntriesLoad.Loading
            load.value = getEntries(name).fold(
                onSuccess = { EntriesLoad.Loaded(it) },
                onFailure = {
                    val failure = (it as? LorebookException)?.failure ?: LorebookFailure.Failed
                    if (keepLoadedOnFailure && shown is EntriesLoad.Loaded && failure != LorebookFailure.NotFound) shown
                    else EntriesLoad.Failed(failure)
                }
            )
        }
    }

    /**
     * Reloads the page and shows Loading; the entries are read when the new page reports ready
     * (see init), never from the page being replaced. No ready page within the bound shows the
     * failure again.
     */
    fun retry() {
        if (retryJob?.isActive == true) return
        loadJob?.cancel()
        load.value = EntriesLoad.Loading
        retryJob = viewModelScope.launch {
            if (!repository.reloadPage() && load.value is EntriesLoad.Loading) {
                load.value = EntriesLoad.Failed(LorebookFailure.Failed)
            }
        }
    }

    fun setGlobal(enabled: Boolean) {
        if (working.value) return
        pendingGlobal.value = enabled
        working.value = true
        viewModelScope.launch {
            setActive(name, enabled).onFailure {
                pendingGlobal.value = null
                _actionFailed.emit(Unit)
            }
            working.value = false
        }
    }

    fun delete() {
        if (working.value) return
        working.value = true
        viewModelScope.launch {
            deleteLorebook(name)
                .onSuccess { _closed.emit(Unit) }
                .onFailure { _actionFailed.emit(Unit) }
            working.value = false
        }
    }

    /**
     * Uses [character]'s own picture as the cover, framed to [crop] (only the framing is saved, so
     * the cover follows the character's picture); null for the automatic crop from the top.
     */
    fun useCharacterPicture(character: CharacterSummary, crop: PhotoCrop?) =
        savePicture(LorebookPicture.Character(character.id, crop))

    /** Uses the [crop] part of the photo at [uri] (picked on the phone) as the cover, replacing any photo it had. */
    fun usePhoto(uri: String, crop: PhotoCrop) = saveCover { setPhoto(name, uri, crop) }

    /** Removes the cover; the screen asks first. */
    fun removePicture() = savePicture(null)

    private fun savePicture(picture: LorebookPicture?) = saveCover { setPicture(name, picture) }

    private fun saveCover(save: suspend () -> Result<Unit>) {
        if (working.value) return
        working.value = true
        viewModelScope.launch {
            save()
                .onSuccess { _pictureSaved.emit(Unit) }
                .onFailure { _pictureFailed.emit(Unit) }
            working.value = false
        }
    }

    /** The whole library (sorted by name), with the characters [card] is attached to first. */
    private fun pictureCharacters(card: LorebookCard?, library: List<CharacterSummary>): List<CharacterSummary> {
        val attached = card?.characters.orEmpty()
        val attachedIds = attached.mapTo(HashSet()) { it.id }
        return attached + library.filterNot { it.id in attachedIds }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
