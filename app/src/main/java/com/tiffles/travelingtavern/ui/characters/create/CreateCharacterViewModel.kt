package com.tiffles.travelingtavern.ui.characters.create

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.CharacterChanges
import com.tiffles.travelingtavern.domain.model.characters.CharacterField
import com.tiffles.travelingtavern.domain.model.characters.CharacterName
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.characters.CreatedCharacter
import com.tiffles.travelingtavern.domain.model.characters.NewCharacter
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.repository.CharacterDraftRepository
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.CreateCharacterException
import com.tiffles.travelingtavern.domain.repository.CreateCharacterFailure
import com.tiffles.travelingtavern.domain.repository.LastingSaves
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.TokenCounter
import com.tiffles.travelingtavern.domain.repository.UnsavedCharacterRepository
import com.tiffles.travelingtavern.domain.usecase.characters.GetDraftBlockerUseCase
import com.tiffles.travelingtavern.ui.characters.create.draft.CharacterDrafter
import com.tiffles.travelingtavern.ui.characters.create.draft.DraftHost
import com.tiffles.travelingtavern.ui.characters.create.draft.DraftUiState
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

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
    MaybeSaved,

    /** "The character was saved, but its other greetings weren't. Try again." */
    GreetingsNotSaved,

    /** "The character was saved, but its picture wasn't. Try again." */
    PictureNotSaved,

    /** The same for both. */
    PictureAndGreetingsNotSaved
}

/** The lorebook inside a card that was just imported, with [entries] entries: add it, or not now. */
data class CardLorebookOffer(val entries: Int, val isAdding: Boolean = false, val hasFailed: Boolean = false)

/** Edit mode's card read. Create mode is always [Loaded]. */
enum class CardLoad { Loading, Failed, Loaded }

/**
 * [pictureUri] is a picture picked on the phone (a content or file URI), [pictureCrop] the 2:3 part of it
 * the user framed. [isGenerating]: SillyTavern is
 * writing a reply, so Save waits (SillyTavern's own Create refuses meanwhile).
 *
 * Edit mode when [editingId] is set: [original] holds the values read from the card and
 * [currentPictureUrl] its portrait.
 *
 * [unsureFields] were sent by a save that failed or wasn't answered, so the card may already hold them:
 * they are sent again with the next save, also when typed back to what they were.
 *
 * [unsureGreetings]: the same for the other greetings, which are saved in a write of their own.
 *
 * [counts] has the last token count of each counted field; [tokensIn] says whether it still holds.
 * [listCounts] are those of the open list's texts, by text.
 *
 * [openList] is the list shown in place of the form. [kept] is an unsaved character found on the phone:
 * the user chooses first whether to go on with it. [isNewlyCreated]: this screen created the character
 * it now edits, because its picture or its other greetings weren't saved with it. [draft] is Draft with AI over the form.
 * [cardLorebook] asks about the lorebook an imported card brought. [isImported]: the screen opened right
 * after an import, so the character is already saved without a tap on Save.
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
    val counts: Map<CharacterField, CountedText> = emptyMap(),
    val unsureGreetings: Boolean = false,
    val listCounts: Map<String, Int> = emptyMap(),
    val openList: CharacterTextList? = null,
    val kept: NewCharacter? = null,
    val isNewlyCreated: Boolean = false,
    val draft: DraftUiState = DraftUiState(),
    val cardLorebook: CardLorebookOffer? = null,
    val isImported: Boolean = false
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

    /** The other greetings to save, the whole list; null when they are as on the card. */
    val greetingsToSave: List<String>?
        get() = form.greetingsChangedFrom(original ?: CharacterCard(), unsureGreetings)

    /** Something on the card has to change. Edit mode only. */
    private val hasChanges: Boolean get() = !changes.isEmpty || (original != null && greetingsToSave != null)

    /** Edit mode: the name was emptied. */
    val isNameMissing: Boolean get() = isEditing && load == CardLoad.Loaded && form.name.isBlank()

    val canSave: Boolean
        get() = !isSaving && !isGenerating && when {
            isEditing -> load == CardLoad.Loaded && !isNameMissing && hasChanges
            else -> CharacterName.isUsable(form.name)
        }

    /** Just imported and nothing changed since: the screen says it is saved and offers a chat in place of Save. */
    val showsImported: Boolean
        get() = isImported && load == CardLoad.Loaded && !isSaving && !isNameMissing && !hasChanges

    /** Tokens in [field]'s text as it is now; null while it is being counted or when no count came. */
    fun tokensIn(field: CharacterField): Int? {
        val text = field.valueIn(form)
        return if (text.isEmpty()) 0 else counts[field]?.takeIf { it.text == text }?.tokens
    }

    /** Tokens in [text], one of the open list's; null while there is no count. */
    fun tokensIn(text: String): Int? = if (text.isEmpty()) 0 else listCounts[text]

    /** Tokens sent with every message, or null while one of those fields has no count. */
    val alwaysSentTokens: Int?
        get() = alwaysSentFields.sumOf { tokensIn(it) ?: return null }

    /** The name SillyTavern will save, when it differs from what was typed. Create only. */
    val savedAs: String?
        get() = if (isEditing) null else CharacterName.savedAs(form.name)

    /** Anything that Back would throw away. */
    val hasInput: Boolean
        get() = if (isEditing) hasChanges else !newCharacter.isBlank

    /** The form as a character to create. */
    val newCharacter: NewCharacter get() = NewCharacter(card = form, pictureUri = pictureUri, pictureCrop = pictureCrop, idea = draft.idea)

    /**
     * The character [id] is on SillyTavern without its picture, its other greetings or both: the screen edits
     * it from here on, so another Save never creates it again and sends only what is still missing.
     */
    fun withNotSaved(id: String, picture: Boolean, greetings: Boolean): CreateCharacterUiState {
        val saved = if (isEditing) form else form.copy(name = CharacterName.clean(form.name))
        return copy(
            editingId = id,
            isNewlyCreated = isNewlyCreated || !isEditing,
            isSaving = false,
            error = when {
                picture && greetings -> CreateCharacterError.PictureAndGreetingsNotSaved
                picture -> CreateCharacterError.PictureNotSaved
                else -> CreateCharacterError.GreetingsNotSaved
            },
            form = saved,
            original = if (greetings) saved.copy(otherGreetings = (original ?: CharacterCard()).otherGreetings) else saved,
            unsureFields = emptySet(),
            unsureGreetings = greetings,
            pictureUri = pictureUri.takeIf { picture },
            pictureCrop = if (picture) pictureCrop else PhotoCrop.Full
        )
    }
}

sealed interface CreateCharacterEvent {
    /** Leave the screen (also after an edit was saved). */
    data object Close : CreateCharacterEvent

    /** Created, or just imported and Start chat was tapped: open [characterId]'s chat in place of this screen. */
    data class OpenChat(val characterId: String) : CreateCharacterEvent
}

/**
 * Create a character, or edit one when the route carries a character ID: saved
 * with SillyTavern's own create and update code through the repository. A new character that isn't
 * saved yet is kept on the phone.
 */
@HiltViewModel
class CreateCharacterViewModel @Inject constructor(
    private val repository: CharacterRepository,
    private val tokenCounter: TokenCounter,
    private val unsavedCharacter: UnsavedCharacterRepository,
    private val lorebooks: LorebookRepository,
    private val saves: LastingSaves,
    page: PageRepository,
    draftRepository: CharacterDraftRepository,
    draftBlocker: GetDraftBlockerUseCase,
    clock: TimeSource.WithComparableMarks,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        savedStateHandle.get<String>(Routes.FullScreen.EditCharacter.ARG_CHARACTER_ID).let { id ->
            CreateCharacterUiState(
                editingId = id,
                load = if (id != null) CardLoad.Loading else CardLoad.Loaded,
                isImported = savedStateHandle[Routes.FullScreen.EditCharacter.ARG_IMPORTED] ?: false
            )
        }
    )
    val uiState: StateFlow<CreateCharacterUiState> = _uiState.asStateFlow()

    // A channel, not a SharedFlow: an event sent while the screen isn't collecting (a rotation)
    // waits for it instead of being dropped, which would leave Save spinning.
    private val _events = Channel<CreateCharacterEvent>(Channel.BUFFERED)
    val events: Flow<CreateCharacterEvent> = _events.receiveAsFlow()

    private var loadJob: Job? = null

    /** The character was just imported and the lorebook in its card, if any, isn't answered for yet. */
    private val asksForLorebook: Boolean
        get() = _uiState.value.isImported && !(savedStateHandle[LOREBOOK_ANSWERED] ?: false)

    /** Draft with AI: the screen calls it directly, except for Back, which comes through [back]. */
    val drafter = CharacterDrafter(draftRepository, clock, viewModelScope, FormAsDraftHost())

    /** The form is a new character's, and any older one kept on the phone has been answered for. */
    private var keepsUnsaved = false

    /**
     * What is kept on the phone came from this form or was continued in it. Otherwise it can be an
     * earlier character whose save failed after its screen was left: this form mustn't delete that one.
     */
    private var ownsKept = false

    init {
        viewModelScope.launch {
            repository.generatingChat.collect { chat -> _uiState.update { it.copy(isGenerating = chat != null) } }
        }
        viewModelScope.launch {
            combine(repository.characters, _uiState.map { it.editingId }.distinctUntilChanged()) { all, id ->
                all?.firstOrNull { it.id == id }?.portraitUrl
            }.collect { portrait -> _uiState.update { it.copy(currentPictureUrl = portrait) } }
        }
        val editingId = _uiState.value.editingId
        if (editingId != null) {
            loadCard(editingId)
        } else {
            viewModelScope.launch { offerKept() }
            keepWhileEditing()
        }
        // Retry in the connection banner loads the page; the editor then loads by itself.
        viewModelScope.launch { page.pageReady.collect { retryLoad() } }
        countedFields.forEach(::countTokensWhileEditing)
        countOpenListTokens()
        viewModelScope.launch {
            draftBlocker().collect(drafter::onBlocker)
        }
    }

    /** Edit mode: reads the card again after a failed load. */
    fun retryLoad() {
        val id = _uiState.value.editingId ?: return
        if (_uiState.value.load == CardLoad.Failed) loadCard(id, isRetry = true)
    }

    /** Ignored while saving: the fields are read-only then. */
    fun update(form: CharacterCard) = updateUnlessSaving { it.copy(form = form, error = null) }

    /** A picked picture ([uri]) and the 2:3 part of it the user framed ([crop]); saved with Save. */
    fun setPicture(uri: String, crop: PhotoCrop) =
        updateUnlessSaving { it.copy(pictureUri = uri, pictureCrop = crop, error = null) }

    /** Drops the unsaved pick, back to SillyTavern's default avatar (Create; in Edit the card's own picture shows again). */
    fun clearPicture() = updateUnlessSaving { it.copy(pictureUri = null, pictureCrop = PhotoCrop.Full) }

    /** Shows [list] in place of the form; [back] returns to the form with the changes kept. */
    fun openList(list: CharacterTextList) = updateUnlessSaving { it.copy(openList = list) }

    /** Opens Draft with AI over the form. Not while saving: the fields are read-only then. */
    fun openDraft() {
        if (!_uiState.value.isSaving) drafter.open()
    }

    /**
     * Goes on with the character found on the phone. A picture picked just now stays: Android can close
     * the app while the photo picker is open, and the pick then arrives here before the answer.
     */
    fun continueKept() {
        val kept = _uiState.value.kept ?: return
        _uiState.update {
            val picked = it.pictureUri != null
            it.copy(
                form = kept.card,
                pictureUri = if (picked) it.pictureUri else kept.pictureUri,
                pictureCrop = if (picked) it.pictureCrop else kept.pictureCrop,
                kept = null,
                draft = it.draft.copy(idea = kept.idea)
            )
        }
        ownsKept = true
        keepsUnsaved = true
    }

    /** Deletes the character found on the phone and starts with an empty form. */
    fun startOver() {
        unsavedCharacter.delete()
        _uiState.update { it.copy(form = CharacterCard(), pictureUri = null, pictureCrop = PhotoCrop.Full, kept = null) }
        keepsUnsaved = true
    }

    /** Leaves without choosing: the character found on the phone stays there. */
    fun leaveKept() {
        _events.trySend(CreateCharacterEvent.Close)
    }

    /**
     * The app may be closed from now on: keeps what was typed since the last time. During a save the
     * character is already kept, and a newer one may be there by now.
     */
    fun keepUnsaved() {
        val state = _uiState.value
        if (!keepsUnsaved || state.isSaving) return
        if (state.newCharacter.isBlank && !ownsKept) return
        ownsKept = true
        unsavedCharacter.keep(state.newCharacter)
    }

    override fun onCleared() = keepUnsaved()

    /**
     * Saves the fields, then the other greetings in a write of their own, each only when it has to
     * change. Goes on to its end when the screen is left meanwhile, or the second write would be missing;
     * what isn't saved then is told wherever the user is.
     */
    fun save() {
        val state = _uiState.value
        if (!state.canSave) return
        _uiState.value = state.copy(isSaving = true, error = null)
        if (!state.isEditing) ownsKept = true
        viewModelScope.launch {
            saves.run(SavedForm::isWhole) { send(state) }
                .onSuccess { onSaved(it, state) }
                .onFailure { onNotSaved(it, state) }
        }
    }

    /** What a save got to SillyTavern: the [character] with its fields, and whether its other greetings are there too. */
    private class SavedForm(val character: CreatedCharacter, val areGreetingsSaved: Boolean) {
        val isWhole: Boolean get() = character.isPictureSaved && areGreetingsSaved
    }

    /** Fails when the fields weren't saved; the greetings aren't sent then. */
    private suspend fun send(state: CreateCharacterUiState): Result<SavedForm> {
        val fields = when {
            state.editingId == null -> unsavedCharacter.whileSaving(state.newCharacter) { repository.createCharacter(state.newCharacter) }
            state.changes.isEmpty -> Result.success(CreatedCharacter(state.editingId))
            else -> repository.updateCharacter(state.editingId, state.changes).map { CreatedCharacter(state.editingId) }
        }
        return fields.map { saved ->
            val greetings = state.greetingsToSave
            SavedForm(saved, areGreetingsSaved = greetings == null || repository.saveOtherGreetings(saved.id, greetings).isSuccess)
        }
    }

    /** The screen stays open with whatever is still missing. */
    private suspend fun onSaved(saved: SavedForm, state: CreateCharacterUiState) {
        if (!state.isEditing) keepsUnsaved = false
        val id = saved.character.id
        if (!saved.isWhole) {
            _uiState.update { it.withNotSaved(id, picture = !saved.character.isPictureSaved, greetings = !saved.areGreetingsSaved) }
            return
        }
        val opensChat = !state.isEditing || state.isNewlyCreated
        _events.send(if (opensChat) CreateCharacterEvent.OpenChat(id) else CreateCharacterEvent.Close)
    }

    private fun onNotSaved(error: Throwable, state: CreateCharacterUiState) = _uiState.update {
        if (state.isEditing) {
            it.copy(isSaving = false, error = CreateCharacterError.Failed, unsureFields = it.unsureFields + state.changes.fields.keys)
        } else {
            it.copy(isSaving = false, error = error.toUiError())
        }
    }

    /** Start chat, in place of Save while nothing was changed since the import. */
    fun startChat() {
        val state = _uiState.value
        val id = state.editingId ?: return
        if (state.showsImported) _events.trySend(CreateCharacterEvent.OpenChat(id))
    }

    /**
     * Back: from Draft with AI or a list to the form. From the form it asks first when something would be thrown away.
     * While saving there is nothing to discard (it is on its way to SillyTavern), so it just leaves;
     * while loading nothing was typed yet. After an unanswered save it leaves too, and the text stays kept
     * on the phone: the message sends the user to Characters to check. Back never waits (no lockout).
     */
    fun back() {
        if (drafter.back()) return
        val state = _uiState.value
        when {
            state.openList != null -> _uiState.update { it.copy(openList = null) }
            state.hasInput && !state.isSaving && state.error != CreateCharacterError.MaybeSaved -> _uiState.update { it.copy(showDiscard = true) }
            else -> _events.trySend(CreateCharacterEvent.Close)
        }
    }

    fun keepEditing() = _uiState.update { it.copy(showDiscard = false) }

    fun discard() {
        if (!_uiState.value.isEditing) {
            keepsUnsaved = false
            if (ownsKept) unsavedCharacter.delete()
        }
        _uiState.update { it.copy(showDiscard = false) }
        _events.trySend(CreateCharacterEvent.Close)
    }

    /** The fields appear only once the card arrived, so nothing typed can be overwritten. */
    private fun loadCard(id: String, isRetry: Boolean = false) {
        loadJob?.cancel()
        _uiState.update { it.copy(load = CardLoad.Loading) }
        loadJob = viewModelScope.launch {
            if (_uiState.value.isImported) awaitImported(id, isRetry)
            repository.loadCharacterCard(id)
                .onSuccess { card ->
                    val offer = CardLorebookOffer(card.lorebookEntries).takeIf { asksForLorebook && it.entries > 0 }
                    _uiState.update { it.copy(load = CardLoad.Loaded, form = card, original = card, cardLorebook = offer) }
                }
                .onFailure { _uiState.update { it.copy(load = CardLoad.Failed) } }
        }
    }

    /**
     * SillyTavern reads its whole library again after an import, which can take a while on a slow
     * connection; until then it doesn't know [id]. A retry asks for that list once more.
     */
    private suspend fun awaitImported(id: String, isRetry: Boolean) {
        val isListed: (List<CharacterSummary>?) -> Boolean = { all -> all.orEmpty().any { it.id == id } }
        if (isRetry && !isListed(repository.characters.first())) repository.refresh()
        withTimeoutOrNull(LIBRARY_LIMIT) { repository.characters.first(isListed) }
    }

    /** Adds the lorebook the imported card brought and links it. The form stays as it is. */
    fun addCardLorebook() {
        val state = _uiState.value
        val id = state.editingId ?: return
        val offer = state.cardLorebook?.takeUnless { it.isAdding } ?: return
        _uiState.update { it.copy(cardLorebook = offer.copy(isAdding = true, hasFailed = false)) }
        // An earlier try may have saved the lorebook without linking it, also one before Android closed the app.
        val again = savedStateHandle[LOREBOOK_TRIED] ?: false
        savedStateHandle[LOREBOOK_TRIED] = true
        viewModelScope.launch {
            lorebooks.addCardLorebook(id, again)
                .onSuccess { closeCardLorebook() }
                .onFailure { _uiState.update { it.copy(cardLorebook = offer.copy(isAdding = false, hasFailed = true)) } }
        }
    }

    /** Not now: isn't asked again. A try that got no answer in time may still be under way. */
    fun skipCardLorebook() {
        val offer = _uiState.value.cardLorebook?.takeUnless { it.isAdding } ?: return
        if (offer.hasFailed) viewModelScope.launch { lorebooks.stopAddingCardLorebook() }
        closeCardLorebook()
    }

    private fun closeCardLorebook() {
        savedStateHandle[LOREBOOK_ANSWERED] = true
        _uiState.update { it.copy(cardLorebook = null) }
    }

    /** A character left unsaved is offered first; without one, what is typed from here on is kept. */
    private suspend fun offerKept() {
        val kept = unsavedCharacter.read()
        if (kept == null) keepsUnsaved = true else _uiState.update { it.copy(kept = kept) }
    }

    private fun keepWhileEditing() {
        viewModelScope.launch {
            _uiState.map { it.newCharacter }.distinctUntilChanged().drop(1).collectLatest {
                delay(KEEP_DELAY)
                keepUnsaved()
            }
        }
    }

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

    /** Counts the texts of the list that is open, one after the other, once typing pauses. */
    private fun countOpenListTokens() {
        viewModelScope.launch {
            _uiState
                .map { state -> state.openList?.run { textsIn(state.form).filterNot(::isEmpty) }.orEmpty() }
                .distinctUntilChanged()
                .collectLatest { texts ->
                    delay(TOKEN_DEBOUNCE)
                    texts.distinct().filter { it !in _uiState.value.listCounts }.forEach { text ->
                        val tokens = countWithRetries(text) ?: return@forEach
                        _uiState.update { it.copy(listCounts = it.listCounts.filterKeys(texts::contains) + (text to tokens)) }
                    }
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

    /** The form and its state, as [CharacterDrafter] needs them. */
    private inner class FormAsDraftHost : DraftHost {
        override val card get() = _uiState.value.form
        override val draft get() = _uiState.value.draft

        override fun updateDraft(change: (DraftUiState) -> DraftUiState) = _uiState.update { it.copy(draft = change(it.draft)) }

        override fun useCard(card: CharacterCard) = update(card)

        override suspend fun countTokens(text: String) = countWithRetries(text)
    }

    private inline fun updateUnlessSaving(crossinline change: (CreateCharacterUiState) -> CreateCharacterUiState) {
        _uiState.update { if (it.isSaving) it else change(it) }
    }

    private companion object {
        val TOKEN_DEBOUNCE = 500.milliseconds
        const val TOKEN_RETRIES = 3
        val LIBRARY_LIMIT = 60.seconds
        const val LOREBOOK_TRIED = "cardLorebookTried"
        const val LOREBOOK_ANSWERED = "cardLorebookAnswered"
        val TOKEN_RETRY_DELAY = 5.seconds
        val KEEP_DELAY = 1.seconds
    }
}
