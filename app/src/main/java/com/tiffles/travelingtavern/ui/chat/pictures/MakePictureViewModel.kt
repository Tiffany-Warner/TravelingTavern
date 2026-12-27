package com.tiffles.travelingtavern.ui.chat.pictures

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.PictureCardTap
import com.tiffles.travelingtavern.domain.model.pictures.PictureKind
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.domain.model.pictures.SelfieSetup
import com.tiffles.travelingtavern.domain.model.pictures.UndescribedMoment
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatPictureRepository
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * The Picture sheet. [settings] is null until SillyTavern has told them. [profile] makes the picture: the one picked for
 * this one, or else the default. [hasLooks]: Looks is filled in for the character. [isMaking]: another picture is being made, so this one has to wait.
 */
data class MakePictureUiState(
    val isOpen: Boolean = false,
    val characterName: String = "",
    val kind: PictureKind = PictureKind.Selfie,
    val description: String = "",
    val isCharacterInIt: Boolean = true,
    val settings: PictureSettings? = null,
    val profile: PictureProfile? = null,
    val hasLooks: Boolean = false,
    val isMaking: Boolean = false,
    val isStarting: Boolean = false
) {
    /** Who says what the picture shows; only a selfie has the choice. */
    val setup: SelfieSetup
        get() = if (kind == PictureKind.Selfie) settings?.selfieSetup ?: SelfieSetup.ChatAi else SelfieSetup.ChatAi

    val canMake: Boolean
        get() = profile != null && !isMaking && !isStarting && (kind != PictureKind.Other || description.isNotBlank())

    /** The character is in the picture, but the model can't be given their portrait. */
    val isPortraitLeftOut: Boolean
        get() = profile?.model?.takesPortrait == false && (kind != PictureKind.Other || isCharacterInIt)
}

/** One-shot things for the Chat screen to say. */
sealed interface MakePictureEvent {
    data object Stopped : MakePictureEvent
    data class NotBegun(val why: PictureStart) : MakePictureEvent

    /** Your selfie opens, for a selfie in [chatFile] with the profile [profileId]. */
    data class SetUpSelfie(val chatFile: String, val profileId: String) : MakePictureEvent
}

/**
 * Asks for a picture in Chat. What the user chose and typed stays while the sheet is closed, until
 * another chat opens; only the profile is for one picture. The page shows how the picture goes and what went wrong, in the chat.
 */
@HiltViewModel
class MakePictureViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    characters: CharacterRepository,
    private val profiles: PictureRepository,
    private val pictures: ChatPictureRepository,
    private val chats: ChatSessionRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Chat.ARG_CHARACTER_ID])

    private val sheet = MutableStateFlow(SheetState())

    /** The chat the choices are for. Main thread only. */
    private var chatFile: String? = null

    val uiState: StateFlow<MakePictureUiState> =
        combine(sheet, characters.characters, profiles.settings, pictures.isMaking) { state, library, settings, isMaking ->
            MakePictureUiState(
                isOpen = state.isOpen,
                characterName = library?.find { it.id == characterId }?.name.orEmpty(),
                kind = state.kind,
                description = state.description,
                isCharacterInIt = state.isCharacterInIt,
                settings = settings,
                profile = settings?.let { it.profile(state.profileId.orEmpty()) ?: it.default },
                hasLooks = !settings?.looks?.get(characterId).isNullOrBlank(),
                isMaking = isMaking,
                isStarting = state.isStarting
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), MakePictureUiState())

    /** What the page's card needs words for, while it shows. */
    val undescribed: Flow<UndescribedMoment?> = pictures.undescribed

    private val _events = Channel<MakePictureEvent>(Channel.BUFFERED)
    val events: Flow<MakePictureEvent> = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            chats.chatChanges.collect { open ->
                val file = open.chatFile ?: return@collect
                if (chatFile != null && file != chatFile) sheet.value = SheetState()
                chatFile = file
            }
        }
        viewModelScope.launch {
            pictures.cardTaps.collect { tap ->
                when (tap) {
                    PictureCardTap.Stopped -> _events.trySend(MakePictureEvent.Stopped)
                    is PictureCardTap.Refused -> onNotBegun(tap.why)
                    is PictureCardTap.DescribeIt -> sheet.update {
                        it.copy(isOpen = true, kind = PictureKind.Other, isAskedFor = tap.isAskedFor, isCharacterInIt = tap.isCharacterInIt)
                    }
                    is PictureCardTap.SetUp -> if (tap.chat.characterId == characterId) setUp(tap)
                    is PictureCardTap.ChangeIt -> Unit
                }
            }
        }
    }

    private fun setUp(tap: PictureCardTap.SetUp) {
        val profile = profiles.settings.value?.default ?: return
        if (tap.isSelfie) _events.trySend(MakePictureEvent.SetUpSelfie(tap.chat.chatFile, profile.id))
        else sheet.update { it.copy(isOpen = true, kind = PictureKind.Other, isCharacterInIt = false, isAskedFor = true) }
    }

    fun open() = sheet.update { it.copy(isOpen = true, isAskedFor = false, isCharacterInIt = it.isCharacterInIt || it.isAskedFor) }

    fun dismiss() = sheet.update { it.copy(isOpen = false) }

    fun pickKind(kind: PictureKind) = change { it.copy(kind = kind) }

    fun describe(text: String) = change { it.copy(description = text) }

    fun setCharacterInIt(isInIt: Boolean) = change { it.copy(isCharacterInIt = isInIt) }

    /** For this one picture only: the default in Settings stays. */
    fun pickProfile(id: String) = change { it.copy(profileId = id) }

    private fun change(change: (SheetState) -> SheetState) = sheet.update { if (it.isStarting) it else change(it) }

    /**
     * Makes the picture in [chatFile], the chat on the screen. The sheet closes with the page's answer. A selfie that the
     * user sets up themselves goes on to its own sheet instead.
     */
    fun make(chatFile: String) {
        val now = uiState.value
        val profile = now.profile ?: return
        if (!now.canMake || sheet.value.isStarting) return
        if (now.setup == SelfieSetup.Myself) {
            sheet.update { it.copy(isOpen = false, profileId = null) }
            _events.trySend(MakePictureEvent.SetUpSelfie(chatFile, profile.id))
            return
        }
        val asked = sheet.updateAndGet { it.copy(isStarting = true) }
        viewModelScope.launch {
            val wish = PictureWish(asked.kind, profile.id, asked.description.trim(), asked.isCharacterInIt, asked.isAskedFor && asked.kind == PictureKind.Other)
            val result = pictures.make(ChatRef(characterId, chatFile), wish)
            // Another chat opened meanwhile: its sheet has nothing to do with this.
            if (sheet.value.isStarting) {
                sheet.update { it.copy(isOpen = false, isStarting = false, profileId = it.profileId.takeIf { result != PictureStart.Begun }) }
            }
            if (result != PictureStart.Begun) onNotBegun(result)
        }
    }

    private suspend fun onNotBegun(why: PictureStart) {
        _events.trySend(MakePictureEvent.NotBegun(why))
        // The chat isn't the one on the screen: read it again, as after any other action.
        if (why == PictureStart.Stale) chats.reloadChat()
    }

    /** Puts [lines] on the card of [moment]. */
    fun explain(moment: UndescribedMoment, lines: List<String>) {
        viewModelScope.launch { pictures.explain(moment, lines) }
    }

    private data class SheetState(
        val isOpen: Boolean = false,
        val kind: PictureKind = PictureKind.Selfie,
        val description: String = "",
        val isCharacterInIt: Boolean = true,
        /** The user asked the character for this picture, with the button under a reply. */
        val isAskedFor: Boolean = false,
        /** The profile picked for this one picture; null: the default. */
        val profileId: String? = null,
        val isStarting: Boolean = false
    )

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
