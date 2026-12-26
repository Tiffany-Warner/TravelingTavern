package com.tiffles.travelingtavern.ui.chat.scene

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.chats.ChatMindRead
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.MindReadChange
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import com.tiffles.travelingtavern.domain.repository.SceneRepository
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** What the Scene sheet says went wrong. */
enum class SceneProblem { LoadFailed, NotSaved, Busy, ChatLoading }

/**
 * Chat's Scene chip and its sheet. [mindRead]: whether Mind read is on in the open chat, as the user last
 * set it while that [isSaving]; null while it isn't known. [hasVoices]: characters can answer with a voice note.
 * [canHavePictures]: false once SillyTavern is known to be too old for pictures.
 */
data class SceneUiState(
    val isOpen: Boolean = false,
    val characterName: String = "",
    val mindRead: Boolean? = null,
    val isSaving: Boolean = false,
    val problem: SceneProblem? = null,
    val hasVoices: Boolean = false,
    val canHavePictures: Boolean = true
) {
    val canSwitch: Boolean get() = mindRead != null && !isSaving
}

/**
 * The Scene sheet: Mind read, saved in the open chat by SillyTavern. The state always comes from the page,
 * for the chat it has open. Closing the sheet lets a change save to its end; if it then fails, the sheet
 * shows what is really set the next time.
 */
@HiltViewModel
class SceneViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    characters: CharacterRepository,
    private val scene: SceneRepository,
    private val voices: VoiceRepository,
    pictures: PictureRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Chat.ARG_CHARACTER_ID])

    private val sheet = MutableStateFlow(SheetState())

    /** Main thread only. Bumped on every open and close, so a failure shows only in the sheet that asked. */
    private var session = 0

    /** Mind read in this character's open chat; null while unknown or while the page shows another character. */
    private val current: Flow<ChatMindRead?> = scene.mindRead.map(::ofThisCharacter)

    val uiState: StateFlow<SceneUiState> =
        combine(sheet, current, characters.characters, voices.service, pictures.settings) { state, mindRead, library, voiceService, pictureSettings ->
            SceneUiState(
                isOpen = state.isOpen,
                characterName = library?.find { it.id == characterId }?.name.orEmpty(),
                mindRead = if (mindRead != null && state.saving?.chat == mindRead.chat) state.saving.isOn else mindRead?.isOn,
                isSaving = state.saving != null,
                problem = if (mindRead == null) SceneProblem.LoadFailed.takeIf { state.loadFailed } else state.problem,
                hasVoices = voiceService != null && voiceService != VoiceService.None,
                canHavePictures = pictureSettings?.isSupported != false
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), SceneUiState())

    init {
        viewModelScope.launch {
            combine(sheet, current) { state, mindRead -> state.isOpen && mindRead == null }
                .distinctUntilChanged()
                .collectLatest { isWaiting -> if (isWaiting) waitForState() }
        }
    }

    /** Asks the page for the chat's state and says so when it doesn't come in time. Cancelled once it is there. */
    private suspend fun waitForState() {
        sheet.update { it.copy(loadFailed = false) }
        viewModelScope.launch { scene.requestMindRead() }
        delay(LOAD_LIMIT)
        sheet.update { it.copy(loadFailed = true) }
    }

    fun open() {
        session++
        sheet.update { it.copy(isOpen = true, loadFailed = false, problem = null) }
    }

    fun dismiss() {
        session++
        sheet.update { it.copy(isOpen = false, loadFailed = false, problem = null) }
    }

    /** Chat isn't showing any more: a voice note that plays stops, and none starts. */
    fun onChatLeft() = voices.stopVoiceNote()

    /** Turns Mind read [on] or off in the chat the page has open now. Asks the model for nothing. */
    fun setMindRead(on: Boolean) {
        val chat = ofThisCharacter(scene.mindRead.value)?.chat ?: return
        if (sheet.value.saving != null) return
        val started = session
        sheet.update { it.copy(saving = ChatMindRead(chat, on), problem = null) }
        viewModelScope.launch {
            val problem = when (scene.setMindRead(chat, on)) {
                MindReadChange.Saved -> null
                MindReadChange.Busy -> SceneProblem.Busy
                MindReadChange.Loading -> SceneProblem.ChatLoading
                MindReadChange.Failed -> SceneProblem.NotSaved
            }
            val isStillShown = session == started && isOpen(chat)
            sheet.update { it.copy(saving = null, problem = if (isStillShown) problem else it.problem) }
        }
    }

    private fun isOpen(chat: ChatRef): Boolean = scene.mindRead.value?.chat == chat

    private fun ofThisCharacter(mindRead: ChatMindRead?): ChatMindRead? = mindRead?.takeIf { it.chat.characterId == characterId }

    private data class SheetState(
        val isOpen: Boolean = false,
        val loadFailed: Boolean = false,
        /** The change being saved, and its chat; null when nothing saves. */
        val saving: ChatMindRead? = null,
        val problem: SceneProblem? = null
    )

    internal companion object {
        private val STOP_TIMEOUT = 5.seconds
        val LOAD_LIMIT = 10.seconds
    }
}
