package com.tiffles.travelingtavern.ui.characters.pictures.looks

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailures
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftResult
import com.tiffles.travelingtavern.domain.model.pictures.LooksDraft
import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.domain.repository.CharacterDraftRepository
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import com.tiffles.travelingtavern.domain.usecase.characters.DraftBlocker
import com.tiffles.travelingtavern.domain.usecase.characters.GetDraftBlockerUseCase
import com.tiffles.travelingtavern.ui.characters.create.draft.asCause
import com.tiffles.travelingtavern.ui.characters.create.draft.draftWithinLimit
import com.tiffles.travelingtavern.ui.characters.create.draft.isOverWith
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.TimeSource

/** A question over the Looks screen. */
enum class LooksDialog { Discard, Replace }

/** The chat's AI is writing. [takingLong]: long enough to say that it can take minutes. */
data class LooksWriting(val takingLong: Boolean = false)

/**
 * What never changes about how a character looks. [text] is what the field holds and [saved] what SillyTavern has.
 * [hasDescription]: there is something to write it from; null while that isn't known, and then it is read at the tap. [blocker]: why nothing can be written now.
 * [failure]: why the last request brought nothing. [problem]: why the text wasn't saved. [toString] never shows the texts.
 */
data class CharacterLooksUiState(
    val name: String = "",
    val isLoading: Boolean = true,
    val error: PageError? = null,
    val saved: String = "",
    val text: String = "",
    val hasDescription: Boolean? = null,
    val blocker: DraftBlocker? = null,
    val writing: LooksWriting? = null,
    val failure: DraftFailure? = null,
    val isSaving: Boolean = false,
    val problem: PictureChange? = null,
    val dialog: LooksDialog? = null
) {
    val hasChanges: Boolean get() = text.trim() != saved.trim()
    val canEdit: Boolean get() = !isSaving && writing == null
    val canSave: Boolean get() = canEdit && hasChanges
    val canWrite: Boolean get() = canEdit && hasDescription != false && blocker == null

    override fun toString() = "CharacterLooksUiState(isLoading=$isLoading, hasChanges=$hasChanges, isSaving=$isSaving)"
}

/**
 * Looks in pictures, for one character. What is typed survives Android closing the app, until it is saved or thrown away.
 * Write it for me sends one request for each tap and never one by itself.
 */
@HiltViewModel
class CharacterLooksViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val characters: CharacterRepository,
    private val pictures: PictureRepository,
    private val drafts: CharacterDraftRepository,
    private val clock: TimeSource.WithComparableMarks,
    private val page: PageRepository,
    getDraftBlocker: GetDraftBlockerUseCase
) : ViewModel() {

    private val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.CharacterLooks.ARG_CHARACTER_ID])

    /** [typed]: what the user changed the text to; null: nothing, so the field follows SillyTavern. */
    private data class LocalState(
        val typed: String? = null,
        val card: CharacterCard? = null,
        val blocker: DraftBlocker? = null,
        val writing: LooksWriting? = null,
        val failure: DraftFailure? = null,
        val isSaving: Boolean = false,
        val problem: PictureChange? = null,
        val dialog: LooksDialog? = null
    )

    private val local = MutableStateFlow(LocalState(typed = savedStateHandle[KEY_TYPED]))
    private var writing: Job? = null

    // A channel: the end of a save during a rotation waits for the screen.
    private val _closed = Channel<Unit>(Channel.BUFFERED)

    /** The text was saved or its changes were thrown away: back to the character's Picture settings. */
    val closed: Flow<Unit> = _closed.receiveAsFlow()

    // Eagerly: Save and Back go by it, also right after the screen comes back.
    val uiState: StateFlow<CharacterLooksUiState> =
        combine(characters.characters, page.pageState, pictures.settings, local) { all, state, settings, local ->
            val saved = settings?.looks?.get(characterId).orEmpty()
            CharacterLooksUiState(
                name = all?.find { it.id == characterId }?.name.orEmpty(),
                isLoading = settings == null,
                error = (state as? PageState.Error)?.error.takeIf { settings == null },
                saved = saved,
                text = local.typed ?: saved,
                hasDescription = local.card?.description?.isNotBlank(),
                blocker = local.blocker,
                writing = local.writing,
                failure = local.failure,
                isSaving = local.isSaving,
                problem = local.problem,
                dialog = local.dialog
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, CharacterLooksUiState())

    init {
        // Again for a fresh page: the first read may have failed, or the description may have changed elsewhere.
        viewModelScope.launch { loadCard() }
        viewModelScope.launch { page.pageReady.collect { loadCard() } }
        viewModelScope.launch {
            getDraftBlocker().collect { blocker ->
                local.update { it.copy(blocker = blocker, failure = it.failure.takeUnless { failure -> failure.isOverWith(blocker) }) }
            }
        }
    }

    /** From [local], which a second tap finds changed at once; [uiState] follows a moment later. */
    private val isBusy: Boolean get() = local.value.run { isSaving || writing != null }

    private suspend fun loadCard() {
        characters.loadCharacterCard(characterId).onSuccess { card -> local.update { it.copy(card = card) } }
    }

    fun retryPage() = page.retry()

    fun setText(text: String) {
        if (uiState.value.canEdit) keep(text)
    }

    /** The user's tap on Write it for me; asks first when there is a text. */
    fun writeForMe() {
        if (isBusy) return
        val now = uiState.value
        when {
            !now.canWrite -> Unit
            now.text.isNotBlank() -> show(LooksDialog.Replace)
            else -> write()
        }
    }

    fun replace() {
        if (local.value.dialog != LooksDialog.Replace || isBusy) return
        show(null)
        val now = uiState.value
        val blocker = local.value.blocker
        if (blocker != null) local.update { it.copy(failure = DraftFailure(blocker.asCause())) } else if (now.canWrite) write()
    }

    private fun write() {
        val since = clock.markNow()
        local.update { it.copy(writing = LooksWriting(), failure = null, problem = null) }
        writing = viewModelScope.launch {
            if (local.value.card == null) loadCard()
            ensureActive()
            val card = local.value.card
            if (card == null || card.description.isBlank()) {
                local.update { it.copy(writing = null, failure = DraftFailure(DraftFailureCause.ConnectionLost).takeIf { card == null }) }
                return@launch
            }
            val result = drafts.draftWithinLimit(LooksDraft.prompt(card), since) {
                local.update { it.copy(writing = it.writing?.copy(takingLong = true)) }
            }
            // Stopped just now: whatever came is ignored.
            ensureActive()
            val failure = when (result) {
                is DraftResult.Written -> use(result, card.name)
                is DraftResult.Failed -> result.failure
                DraftResult.NotSent -> null
            }
            local.update { it.copy(writing = null, failure = failure) }
        }
    }

    /** Puts what the AI wrote in the field; null, or why there is nothing in it. */
    private fun use(result: DraftResult.Written, name: String): DraftFailure? {
        val looks = LooksDraft.read(result.text, name, result.cutOff)
        if (looks.isEmpty()) return DraftFailures.ofEmptyAnswer(result.cutOff, onlyThinking = result.text.isNotBlank())
        keep(looks)
        return null
    }

    /** SillyTavern is told, not waited for. The text stays as it was. */
    fun stop() {
        writing?.cancel()
        local.update { it.copy(writing = null) }
    }

    fun save() {
        val now = uiState.value
        if (!now.canSave || isBusy) return
        local.update { it.copy(isSaving = true, problem = null) }
        viewModelScope.launch {
            val result = pictures.saveLooks(characterId, now.text.trim())
            local.update { it.copy(isSaving = false, problem = result.takeIf { change -> change != PictureChange.Saved }) }
            if (result == PictureChange.Saved) close()
        }
    }

    /** Back: stops what is being written, waits for a save, and asks before changes are thrown away. */
    fun back() {
        val now = uiState.value
        when {
            now.isSaving -> Unit
            now.writing != null -> stop()
            now.hasChanges || (now.isLoading && local.value.typed != null) -> show(LooksDialog.Discard)
            else -> close()
        }
    }

    fun discard() {
        show(null)
        close()
    }

    fun closeDialog() = show(null)

    private fun close() {
        _closed.trySend(Unit)
    }

    private fun show(dialog: LooksDialog?) = local.update { it.copy(dialog = dialog) }

    private fun keep(text: String) {
        savedStateHandle[KEY_TYPED] = text
        local.update { it.copy(typed = text) }
    }

    private companion object {
        const val KEY_TYPED = "typedLooks"
    }
}
