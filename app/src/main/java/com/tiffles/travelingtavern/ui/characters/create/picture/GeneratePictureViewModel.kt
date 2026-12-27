package com.tiffles.travelingtavern.ui.characters.create.picture

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailures
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftResult
import com.tiffles.travelingtavern.domain.model.pictures.OwnPicture
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureDraft
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureFailure
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureResult
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureWish
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.repository.CharacterDraftRepository
import com.tiffles.travelingtavern.domain.repository.ChatPictureRepository
import com.tiffles.travelingtavern.domain.repository.OwnPictureRepository
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import com.tiffles.travelingtavern.domain.usecase.characters.DraftBlocker
import com.tiffles.travelingtavern.domain.usecase.characters.GetDraftBlockerUseCase
import com.tiffles.travelingtavern.ui.characters.create.draft.asCause
import com.tiffles.travelingtavern.ui.characters.create.draft.draftWithinLimit
import com.tiffles.travelingtavern.ui.characters.create.draft.isOverWith
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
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
import java.util.UUID
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** A question over the page Generate a picture. */
enum class GeneratePictureDialog { ReplaceText, StopMaking, LeavePictures }

/** One-shot things for the page to say or do. */
sealed interface GeneratePictureEvent {
    /** The user took a picture: it is at [uri], to be cropped like a picked photo. */
    data class Use(val uri: String) : GeneratePictureEvent
    data object NotUsed : GeneratePictureEvent

    /** Stopped after the service had been asked. */
    data object Stopped : GeneratePictureEvent
}

/** The picture [id] is being made. [isSlow]: long enough to say that it can take minutes. */
data class PictureInMaking(val id: String, val isSlow: Boolean = false)

/**
 * Generate a picture, in place of the character's form while [isOpen]. [shows] and [style] are what the fields hold and
 * [profile] makes the picture; null: there is none. [isBusy]: another picture is being made, in a chat. [blocker], [isWriting],
 * [isWritingSlow] and [draftFailure] are about Write it for me. [failure]: why the last try brought no picture. [pictures]: what was made
 * while the page is open, the newest last; [index]: the one that shows, null while the fields show. [toString] never shows the texts.
 */
data class GeneratePictureUiState(
    val isOpen: Boolean = false,
    val shows: String = "",
    val style: String = "",
    val profiles: List<PictureProfile> = emptyList(),
    val profile: PictureProfile? = null,
    val isBusy: Boolean = false,
    val blocker: DraftBlocker? = null,
    val isWriting: Boolean = false,
    val isWritingSlow: Boolean = false,
    val draftFailure: DraftFailure? = null,
    val making: PictureInMaking? = null,
    val failure: OwnPictureFailure? = null,
    val pictures: List<OwnPicture> = emptyList(),
    val index: Int? = null,
    val isTaking: Boolean = false,
    val dialog: GeneratePictureDialog? = null
) {
    val shown: OwnPicture? get() = index?.let(pictures::getOrNull)
    val canEdit: Boolean get() = !isWriting && making == null
    val canMake: Boolean get() = canEdit && !isBusy && !isTaking && profile != null && shows.isNotBlank()
    val canWrite: Boolean get() = canEdit && blocker == null

    override fun toString() = "GeneratePictureUiState(isOpen=$isOpen, making=${making != null}, pictures=${pictures.size}, index=$index)"
}

/**
 * Makes pictures for the character in the form, one for each tap and never one by itself. What was typed survives Android
 * closing the app; the pictures don't, and are gone when the page closes.
 */
@HiltViewModel
class GeneratePictureViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    profiles: PictureRepository,
    chatPictures: ChatPictureRepository,
    private val pictures: OwnPictureRepository,
    private val drafts: CharacterDraftRepository,
    private val clock: TimeSource.WithComparableMarks,
    getDraftBlocker: GetDraftBlockerUseCase
) : ViewModel() {

    /** What the user changed goes before the profile's own [GeneratePictureUiState.style] and the default profile. */
    private data class Local(val typedStyle: String? = null, val pickedProfile: String? = null, val state: GeneratePictureUiState)

    private val local = MutableStateFlow(restored())
    private var writing: Job? = null
    private var making: Job? = null

    private val _events = Channel<GeneratePictureEvent>(Channel.BUFFERED)
    val events: Flow<GeneratePictureEvent> = _events.receiveAsFlow()

    // Eagerly: the taps go by it, also right after the screen comes back.
    val uiState: StateFlow<GeneratePictureUiState> = combine(local, profiles.settings, chatPictures.isMaking) { local, settings, isMaking ->
        local.shownWith(settings, isMaking)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, local.value.shownWith(profiles.settings.value, isMaking = false))

    init {
        viewModelScope.launch {
            getDraftBlocker().collect { blocker ->
                update { it.copy(blocker = blocker, draftFailure = it.draftFailure.takeUnless { failure -> failure.isOverWith(blocker) }) }
            }
        }
    }

    private fun restored() = Local(
        typedStyle = saved[KEY_STYLE],
        pickedProfile = saved[KEY_PROFILE],
        state = GeneratePictureUiState(
            isOpen = saved[KEY_OPEN] ?: false,
            shows = saved[KEY_SHOWS] ?: "",
            // Android closed the app meanwhile. Nobody knows what became of it, and it is never asked for again by itself.
            failure = if (saved.get<Boolean>(KEY_MAKING) == true) OwnPictureFailure.Unknown(isLate = false) else null
        )
    )

    private fun Local.shownWith(settings: PictureSettings?, isMaking: Boolean): GeneratePictureUiState {
        val profile = pickedProfile?.let { settings?.profile(it) } ?: settings?.default
        return state.copy(
            profiles = settings?.profiles.orEmpty(),
            profile = profile.takeIf { settings?.isSetUp == true },
            style = typedStyle ?: profile?.style.orEmpty(),
            isBusy = isMaking && state.making == null
        )
    }

    private fun update(change: (GeneratePictureUiState) -> GeneratePictureUiState) = local.update { it.copy(state = change(it.state)) }

    /** From [local], which a second tap finds changed at once; [uiState] follows a moment later. */
    private val now: GeneratePictureUiState get() = local.value.state

    fun open() {
        // What was still to be said is about the last time.
        while (_events.tryReceive().isSuccess) Unit
        saved[KEY_OPEN] = true
        update { it.copy(isOpen = true) }
    }

    /** Leaves the page: what was typed and made here is gone, and what still runs is stopped. */
    fun close() {
        writing?.cancel()
        // That ends it in the page too.
        making?.cancel()
        listOf(KEY_OPEN, KEY_SHOWS, KEY_STYLE, KEY_PROFILE, KEY_MAKING).forEach { saved.remove<Any>(it) }
        local.update { Local(state = GeneratePictureUiState(blocker = it.state.blocker)) }
    }

    fun setShows(text: String) {
        if (now.canEdit) keepShows(text)
    }

    private fun keepShows(text: String) {
        saved[KEY_SHOWS] = text
        update { it.copy(shows = text) }
    }

    fun setStyle(text: String) {
        if (!now.canEdit) return
        saved[KEY_STYLE] = text
        local.update { it.copy(typedStyle = text) }
    }

    fun pickProfile(id: String) {
        if (!now.canEdit) return
        saved[KEY_PROFILE] = id
        local.update { it.copy(pickedProfile = id) }
    }

    /** The user's tap on Write it for me, from [card]'s name and description; asks first when there is a text. */
    fun write(card: CharacterCard) {
        if (!now.canWrite || card.description.isBlank()) return
        if (now.shows.isNotBlank()) show(GeneratePictureDialog.ReplaceText) else draft(card)
    }

    fun replace(card: CharacterCard) {
        if (now.dialog != GeneratePictureDialog.ReplaceText) return
        show(null)
        val blocker = now.blocker
        if (blocker != null) update { it.copy(draftFailure = DraftFailure(blocker.asCause())) } else if (now.canWrite) draft(card)
    }

    private fun draft(card: CharacterCard) {
        val since = clock.markNow()
        update { it.copy(isWriting = true, isWritingSlow = false, draftFailure = null) }
        writing = viewModelScope.launch {
            val result = drafts.draftWithinLimit(OwnPictureDraft.prompt(card), since) { update { it.copy(isWritingSlow = true) } }
            // Stopped just now: whatever came is ignored.
            ensureActive()
            val failure = when (result) {
                is DraftResult.Written -> use(result, card.name)
                is DraftResult.Failed -> result.failure
                DraftResult.NotSent -> null
            }
            update { it.copy(isWriting = false, draftFailure = failure) }
        }
    }

    /** Puts what the AI wrote in the field; null, or why there is nothing in it. */
    private fun use(result: DraftResult.Written, name: String): DraftFailure? {
        val text = OwnPictureDraft.read(result.text, name, result.cutOff)
        if (text.isEmpty()) return DraftFailures.ofEmptyAnswer(result.cutOff, onlyThinking = result.text.isNotBlank())
        keepShows(text)
        return null
    }

    fun stopWriting() {
        writing?.cancel()
        update { it.copy(isWriting = false) }
    }

    /** The user's tap on Make picture or Try again: one request. */
    fun make() {
        val shown = uiState.value
        val profile = shown.profile
        if (!shown.canMake || !now.canEdit || profile == null) return
        val id = UUID.randomUUID().toString()
        val wish = OwnPictureWish(now.shows.trim(), shown.style.trim(), profile.id)
        saved[KEY_MAKING] = true
        update { it.copy(making = PictureInMaking(id), failure = null, draftFailure = null, index = null) }
        making = viewModelScope.launch {
            val slow = launch {
                delay(SLOW_AFTER)
                update { it.copy(making = it.making?.copy(isSlow = true)) }
            }
            val result = pictures.make(id, wish)
            slow.cancel()
            // Stopped just now: a late picture is dropped.
            if (now.making?.id == id) finish(result)
        }
    }

    private fun finish(result: OwnPictureResult) {
        saved.remove<Boolean>(KEY_MAKING)
        update {
            val over = it.copy(making = null, dialog = null)
            when (result) {
                is OwnPictureResult.Made -> (it.pictures + result.picture).takeLast(MAX_PICTURES).let { all -> over.copy(pictures = all, index = all.lastIndex) }
                is OwnPictureResult.NotMade -> over.copy(failure = result.why.takeUnless { why -> why == OwnPictureFailure.Stopped })
            }
        }
        if (result is OwnPictureResult.NotMade && result.why == OwnPictureFailure.Stopped) _events.trySend(GeneratePictureEvent.Stopped)
    }

    /** Stop, without a question. */
    fun stop() {
        val id = now.making?.id ?: return
        val job = making
        saved.remove<Boolean>(KEY_MAKING)
        update { it.copy(making = null, dialog = null) }
        viewModelScope.launch {
            val wasAsked = pictures.stop(id)
            job?.cancel()
            if (wasAsked) _events.trySend(GeneratePictureEvent.Stopped)
        }
    }

    fun previous() = goTo(-1)

    fun next() = goTo(1)

    private fun goTo(step: Int) = update {
        val index = (it.index ?: return@update it) + step
        if (index in it.pictures.indices) it.copy(index = index) else it
    }

    /** Back to the pictures that were made before. */
    fun showPictures() = update { if (it.canEdit && it.pictures.isNotEmpty()) it.copy(index = it.pictures.lastIndex) else it }

    /** Takes the picture that shows. The page stays until it is cropped, so Cancel there comes back here. */
    fun use() {
        val picture = now.shown ?: return
        if (now.isTaking) return
        update { it.copy(isTaking = true) }
        viewModelScope.launch {
            val uri = pictures.asFile(picture)
            update { it.copy(isTaking = false) }
            _events.trySend(if (uri == null) GeneratePictureEvent.NotUsed else GeneratePictureEvent.Use(uri))
        }
    }

    /**
     * Back: from a picture to the fields, and from there to the form. Writing just stops. It asks first while a picture is
     * being made, and before finished pictures are dropped.
     */
    fun back() {
        val now = now
        when {
            now.making != null -> show(GeneratePictureDialog.StopMaking)
            now.isWriting -> stopWriting()
            now.index != null -> update { it.copy(index = null) }
            now.pictures.isNotEmpty() -> show(GeneratePictureDialog.LeavePictures)
            else -> close()
        }
    }

    /** The user's yes to leaving without the pictures. */
    fun leave() {
        if (now.dialog == GeneratePictureDialog.LeavePictures) close()
    }

    fun closeDialog() = show(null)

    private fun show(dialog: GeneratePictureDialog?) = update { it.copy(dialog = dialog) }

    internal companion object {
        const val MAX_PICTURES = 5
        val SLOW_AFTER = 60.seconds
        private const val KEY_OPEN = "generatePicture"
        private const val KEY_SHOWS = "generatePictureShows"
        private const val KEY_STYLE = "generatePictureStyle"
        private const val KEY_PROFILE = "generatePictureProfile"
        private const val KEY_MAKING = "generatePictureMaking"
    }
}
