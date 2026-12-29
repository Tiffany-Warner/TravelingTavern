package com.tiffles.travelingtavern.ui.lorebooks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookPicture
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookTie
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.repository.LorebookException
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.usecase.lorebooks.DeleteLorebookUseCase
import com.tiffles.travelingtavern.domain.usecase.characters.GetCharacterLibraryUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebookEntriesUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebooksUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.SetLorebookActiveUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.SetLorebookPhotoUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.SetLorebookPictureUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Loading a lorebook's entries. */
sealed interface EntriesLoad {
    data object Loading : EntriesLoad
    data class Loaded(val entries: List<LorebookEntry>) : EntriesLoad
    data class Failed(val failure: LorebookFailure) : EntriesLoad
}

/**
 * One row of the Tie sheet. [isTied] already includes a change the user just made; [isSaving]
 * while that change isn't confirmed yet. Unchecking a Primary link ([isPrimary]) unties it from
 * the card.
 */
data class TieOption(
    val character: CharacterSummary,
    val isTied: Boolean,
    val isPrimary: Boolean,
    val isSaving: Boolean = false
)

sealed interface LorebookDetailUiState {
    data object Loading : LorebookDetailUiState
    data class Error(val error: PageError) : LorebookDetailUiState

    /** The lorebook was deleted or renamed elsewhere. */
    data object NotFound : LorebookDetailUiState
    data object LoadFailed : LorebookDetailUiState

    /**
     * [primaryCharacters] are the characters whose Primary Lorebook it is, as SillyTavern reports
     * them, and [personaNames] the personas it's attached to (an empty name = the current persona):
     * the links a delete leaves behind. [isGlobal] already includes a switch the user just flipped. [picture] is
     * its cover; [pictureCharacters] the characters a picture can come from, attached ones first.
     * [coverUrl], [coverCrop] and [coverIsPortrait] are what the cover shows, as on the Lorebooks grid (null: the book tile).
     * [ties] are the tied characters for the Tied to row, and [tieOptions] every character for the
     * Tie sheet (tied ones first), both with the user's unconfirmed changes. [untieCharacter] is
     * waiting for the untie confirmation; [untieIsPrimary] when that untie is its Primary Lorebook.
     */
    data class Success(
        val name: String,
        val entries: List<LorebookEntry>,
        val isGlobal: Boolean,
        val primaryCharacters: List<CharacterSummary>,
        val personaNames: List<String>,
        val isWorking: Boolean,
        val picture: LorebookPicture? = null,
        val pictureCharacters: List<CharacterSummary> = emptyList(),
        val coverUrl: String? = null,
        val coverCrop: PhotoCrop? = null,
        val coverIsPortrait: Boolean = false,
        val ties: List<LorebookTie> = emptyList(),
        val tieOptions: List<TieOption> = emptyList(),
        val untieCharacter: CharacterSummary? = null,
        val untieIsPrimary: Boolean = false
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
    private val repository: LorebookRepository,
    private val page: PageRepository
) : ViewModel() {

    val name: String = checkNotNull(savedStateHandle[Routes.FullScreen.LorebookDetail.ARG_NAME])

    private val load = MutableStateFlow<EntriesLoad>(EntriesLoad.Loading)

    /** The global switch's value while SillyTavern hasn't confirmed it yet. */
    private val pendingGlobal = MutableStateFlow<Boolean?>(null)
    private val working = MutableStateFlow(false)

    /** Character id → tied, for ties and unties SillyTavern hasn't confirmed yet. */
    private val pendingTies = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    /** The character whose untie waits for the confirmation dialog. */
    private val untieRequest = MutableStateFlow<String?>(null)

    private val _closed = Channel<Unit>(Channel.BUFFERED)

    /** One-shot: the lorebook was deleted; leave the screen. */
    val closed: Flow<Unit> = _closed.receiveAsFlow()

    private val _entriesCleared = Channel<Unit>(Channel.BUFFERED)

    /** One-shot: the entries were cleared; close the dialog. */
    val entriesCleared: Flow<Unit> = _entriesCleared.receiveAsFlow()

    private val _actionFailed = Channel<Unit>(Channel.BUFFERED)

    /** One-shot: a toggle, delete or clear didn't work. */
    val actionFailed: Flow<Unit> = _actionFailed.receiveAsFlow()

    private val _pictureSaved = Channel<Unit>(Channel.BUFFERED)

    /** One-shot: the picture was set or removed; close the sheet or dialog. */
    val pictureSaved: Flow<Unit> = _pictureSaved.receiveAsFlow()

    private val _pictureFailed = Channel<Unit>(Channel.BUFFERED)

    /** One-shot: setting or removing the picture didn't work; the old one stays. */
    val pictureFailed: Flow<Unit> = _pictureFailed.receiveAsFlow()

    private val _tieFailed = Channel<Unit>(Channel.BUFFERED)

    /** One-shot: a tie or untie didn't work; the character keeps its old state. */
    val tieFailed: Flow<Unit> = _tieFailed.receiveAsFlow()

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

    /** What the user just changed on this screen and SillyTavern hasn't confirmed yet. */
    private val local = combine(pendingGlobal, working, pendingTies, untieRequest, ::LocalChanges)

    val uiState: StateFlow<LorebookDetailUiState> =
        combine(repository.pageState, load, cardWithLibrary, local) { page, entries, (found, pickable), changes ->
            detailState(page, entries, found, pickable, changes)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), LorebookDetailUiState.Loading)

    private fun detailState(
        page: PageState,
        entries: EntriesLoad,
        found: LorebookCard?,
        pickable: List<CharacterSummary>,
        changes: LocalChanges
    ): LorebookDetailUiState {
        val state = when {
            page is PageState.Error -> LorebookDetailUiState.Error(page.error)
            entries is EntriesLoad.Loading -> LorebookDetailUiState.Loading
            entries is EntriesLoad.Failed && entries.failure == LorebookFailure.NotFound ->
                LorebookDetailUiState.NotFound
            entries is EntriesLoad.Failed -> LorebookDetailUiState.LoadFailed
            else -> LorebookDetailUiState.Success(
                name = name,
                entries = (entries as EntriesLoad.Loaded).entries,
                isGlobal = changes.global ?: found?.lorebook?.isGlobal ?: false,
                primaryCharacters = found?.ties.orEmpty().filter { it.isPrimary }.map { it.character },
                personaNames = found?.lorebook?.personaNames.orEmpty(),
                isWorking = changes.busy,
                picture = found?.lorebook?.picture,
                pictureCharacters = pickable,
                coverUrl = found?.coverUrl,
                coverCrop = found?.coverCrop,
                coverIsPortrait = found?.coverIsPortrait ?: false,
                ties = shownTies(found, pickable, changes.ties),
                tieOptions = tieOptions(found, pickable, changes.ties),
                untieCharacter = changes.untie?.let { id -> pickable.find { it.id == id } },
                untieIsPrimary = changes.untie != null && changes.untie in found?.lorebook?.primaryCharacterIds.orEmpty()
            )
        }
        // A pending untie whose screen or character went away is dropped, so its dialog can't come back by itself.
        if (changes.untie != null && (state as? LorebookDetailUiState.Success)?.untieCharacter == null) untieRequest.value = null
        return state
    }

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
            page.pageReady.collect { reload(keepLoadedOnFailure = true) }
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
            if (!page.reloadPage() && load.value is EntriesLoad.Loading) {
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
                _actionFailed.send(Unit)
            }
            working.value = false
        }
    }

    fun delete() {
        if (working.value) return
        working.value = true
        viewModelScope.launch {
            deleteLorebook(name)
                .onSuccess { _closed.send(Unit) }
                .onFailure { _actionFailed.send(Unit) }
            working.value = false
        }
    }

    /**
     * Deletes every entry the screen shows; the lorebook stays, and so does an entry added meanwhile.
     * After a failure the entries are read again: a clear that got no answer may still have worked.
     */
    fun clearEntries() {
        val uids = (load.value as? EntriesLoad.Loaded)?.entries.orEmpty().mapNotNull { it.uid }
        if (working.value || uids.isEmpty()) return
        working.value = true
        viewModelScope.launch {
            repository.clearEntries(name, uids)
                .onSuccess { _entriesCleared.send(Unit) }
                .onFailure {
                    _actionFailed.send(Unit)
                    reload(keepLoadedOnFailure = true)
                }
            working.value = false
        }
    }

    /**
     * Ties this lorebook to [characterId] as an Additional Lorebook ([tied] true) at once, or asks
     * for the untie confirmation first (a Primary one too). A change still saving is left alone.
     */
    fun setTie(characterId: String, tied: Boolean) {
        val option = tieOption(characterId)
        if (working.value || option == null || option.isSaving || option.isTied == tied) return
        // The app never sets a Primary: checking only ever adds an Additional link.
        if (tied) saveTie(characterId, tied = true) else untieRequest.value = characterId
    }

    /**
     * The untie was confirmed: unties the character waiting for it, from the card when it is
     * the character's Primary Lorebook.
     */
    fun confirmUntie() {
        val characterId = untieRequest.value ?: return
        untieRequest.value = null
        val option = tieOption(characterId)
        if (working.value || option == null || option.isSaving || !option.isTied) return
        saveTie(characterId, tied = false, primary = option.isPrimary)
    }

    private fun tieOption(characterId: String): TieOption? =
        (uiState.value as? LorebookDetailUiState.Success)?.tieOptions?.find { it.character.id == characterId }

    fun cancelUntie() {
        untieRequest.value = null
    }

    /**
     * Shows [tied] at once and writes it. Once written, it stays shown until the lorebook list
     * says the same (or a short wait passes); a failure puts the old state back.
     */
    private fun saveTie(characterId: String, tied: Boolean, primary: Boolean = false) {
        pendingTies.update { it + (characterId to tied) }
        viewModelScope.launch {
            val written = if (primary) repository.untiePrimaryLorebook(name, characterId)
            else repository.setCharacterLorebook(name, characterId, tied)
            written
                .onSuccess {
                    withTimeoutOrNull(TIE_CONFIRM_TIMEOUT) {
                        repository.lorebooks.first { list ->
                            val book = list?.find { it.name == name }
                            // A Primary untie is confirmed by the Primary list (the book may also stay Additional).
                            if (primary) book != null && characterId !in book.primaryCharacterIds
                            else book?.characterIds?.contains(characterId) == tied
                        }
                    }
                }
                .onFailure { _tieFailed.send(Unit) }
            pendingTies.update { it - characterId }
        }
    }

    /** The tied characters as shown: confirmed ties plus unconfirmed ones, minus unconfirmed unties. */
    private fun shownTies(card: LorebookCard?, library: List<CharacterSummary>, pending: Map<String, Boolean>): List<LorebookTie> {
        val confirmed = card?.ties.orEmpty().filter { pending[it.character.id] != false }
        val confirmedIds = confirmed.mapTo(HashSet()) { it.character.id }
        val added = library.filter { pending[it.id] == true && it.id !in confirmedIds }.map { LorebookTie(it, isPrimary = false) }
        return confirmed + added
    }

    private fun tieOptions(card: LorebookCard?, library: List<CharacterSummary>, pending: Map<String, Boolean>): List<TieOption> {
        val primaryIds = card?.lorebook?.primaryCharacterIds.orEmpty().toSet()
        val tiedIds = card?.lorebook?.characterIds.orEmpty().toSet()
        return library.map {
            TieOption(
                character = it,
                isTied = pending[it.id] ?: (it.id in tiedIds),
                isPrimary = it.id in primaryIds,
                isSaving = it.id in pending
            )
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
                .onSuccess { _pictureSaved.send(Unit) }
                .onFailure { _pictureFailed.send(Unit) }
            working.value = false
        }
    }

    /** The whole library (sorted by name), with the characters [card] is attached to first. */
    private fun pictureCharacters(card: LorebookCard?, library: List<CharacterSummary>): List<CharacterSummary> {
        val attached = card?.characters.orEmpty()
        val attachedIds = attached.mapTo(HashSet()) { it.id }
        return attached + library.filterNot { it.id in attachedIds }
    }

    private data class LocalChanges(
        val global: Boolean?,
        val busy: Boolean,
        val ties: Map<String, Boolean>,
        val untie: String?
    )

    private companion object {
        val STOP_TIMEOUT = 5.seconds

        /** How long a written tie waits for the lorebook list to show it before the list alone is shown. */
        val TIE_CONFIRM_TIMEOUT = 5.seconds
    }
}
