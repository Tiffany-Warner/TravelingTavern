package com.tiffles.travelingtavern.ui.chat.scene

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.chats.ChatMindRead
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.MindReadChange
import com.tiffles.travelingtavern.domain.model.voice.Voice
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
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** Whose voice the open character's voice notes have. */
sealed interface CharacterVoice {
    /** The user hasn't chosen yet, so the first voice note asks. */
    data object NotChosen : CharacterVoice
    data object Default : CharacterVoice

    /** Null [voice]: chosen, but the voices aren't known yet. */
    data class Own(val voice: Voice?) : CharacterVoice
}

/** What the character's voice sheet is open for. */
enum class VoiceSheetUse {
    /** Its button saves the choice and asks for a voice note. */
    GetVoiceNote,

    /** Its button only saves. */
    Change
}

/** What the Scene sheet says went wrong. */
enum class SceneProblem { LoadFailed, NotSaved, Busy, ChatLoading }

/**
 * Chat's Scene chip and its sheet. [mindRead]: whether Mind read is on in the open chat, as the user last
 * set it while that [isSaving]; null while it isn't known. [voice]: null while characters can't answer with a voice note.
 * [voiceSheet]: null while the character's voice sheet is closed.
 * [canHavePictures]: false once SillyTavern is known to be too old for pictures.
 */
data class SceneUiState(
    val isOpen: Boolean = false,
    val characterName: String = "",
    val mindRead: Boolean? = null,
    val isSaving: Boolean = false,
    val problem: SceneProblem? = null,
    val voice: CharacterVoice? = null,
    val voiceSheet: VoiceSheetUse? = null,
    val canHavePictures: Boolean = true
) {
    val hasVoices: Boolean get() = voice != null
    val canSwitch: Boolean get() = mindRead != null && !isSaving
}

/**
 * The Scene sheet: Mind read, saved in the open chat by SillyTavern. The state always comes from the page,
 * for the chat it has open. Closing the sheet lets a change save to its end; if it then fails, the sheet
 * shows what is really set the next time.
 */
@HiltViewModel
class SceneViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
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

    private val voice: Flow<CharacterVoice?> = combine(voices.service, voices.choices, voices.voices) { service, choices, known ->
        when {
            service == null || service == VoiceService.None -> null
            characterId !in choices.characters -> CharacterVoice.NotChosen
            choices.isDefault(characterId) -> CharacterVoice.Default
            known == null -> CharacterVoice.Own(null)
            // One that is gone: the default voice speaks.
            else -> known.ownVoice(characterId, choices)?.let { CharacterVoice.Own(it) } ?: CharacterVoice.Default
        }
    }

    val uiState: StateFlow<SceneUiState> =
        combine(sheet, current, characters.characters, voice, pictures.settings) { state, mindRead, library, voice, pictureSettings ->
            SceneUiState(
                isOpen = state.isOpen,
                characterName = library?.find { it.id == characterId }?.name.orEmpty(),
                mindRead = if (mindRead != null && state.saving?.chat == mindRead.chat) state.saving.isOn else mindRead?.isOn,
                isSaving = state.saving != null,
                problem = if (mindRead == null) SceneProblem.LoadFailed.takeIf { state.loadFailed } else state.problem,
                voice = voice,
                voiceSheet = state.voiceSheet,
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
        // Only for the name on the voice's chip.
        if (uiState.value.voice == CharacterVoice.Own(null)) viewModelScope.launch { voices.loadVoices() }
    }

    fun dismiss() {
        session++
        sheet.update { it.copy(isOpen = false, loadFailed = false, problem = null) }
    }

    /** Opens the character's voice sheet in chat [chatFile]. */
    fun openVoiceSheet(use: VoiceSheetUse, chatFile: String?) = sheet.update { it.copy(voiceSheet = use, voiceSheetChat = chatFile) }

    fun closeVoiceSheet() {
        sheet.update { it.copy(voiceSheet = null, voiceSheetChat = null) }
    }

    /**
     * The voice is saved: closes the sheet. True when a voice note is to be asked for now: the sheet was still open
     * for one, and [chatFile], the chat that is open now, is the one it was opened in.
     */
    fun onVoiceSaved(chatFile: String?): Boolean {
        val before = sheet.getAndUpdate { it.copy(voiceSheet = null, voiceSheetChat = null) }
        return before.voiceSheet == VoiceSheetUse.GetVoiceNote && chatFile != null && before.voiceSheetChat == chatFile
    }

    val isVoiceSheetOpen: Boolean get() = sheet.value.voiceSheet != null

    /** Character voices opens from chat [chatFile], so that setting them up there goes on with the voice sheet. */
    fun onSetUpVoices(chatFile: String?) {
        savedStateHandle[KEY_SET_UP_FROM] = chatFile
        savedStateHandle[KEY_SET_UP_SHEET] = null
    }

    /** Character voices opens from the voice sheet, which closes now and opens again on the way back. */
    fun onSetUpVoicesFromSheet() {
        val before = sheet.getAndUpdate { it.copy(voiceSheet = null, voiceSheetChat = null) }
        // A second tap while the sheet closes.
        val use = before.voiceSheet ?: return
        savedStateHandle[KEY_SET_UP_FROM] = before.voiceSheetChat
        savedStateHandle[KEY_SET_UP_SHEET] = use.name
    }

    /**
     * Chat shows [chatFile] again after Character voices, where voices were set up or not ([isSetUp]): the voice sheet to open
     * now, or null when there is none or another chat is open. Answers once.
     */
    fun takeSetUp(chatFile: String?, isSetUp: Boolean): VoiceSheetUse? {
        val from = savedStateHandle.remove<String>(KEY_SET_UP_FROM)
        val before = savedStateHandle.remove<String>(KEY_SET_UP_SHEET)?.let(VoiceSheetUse::valueOf)
        return when {
            from == null || from != chatFile -> null
            isSetUp -> before ?: VoiceSheetUse.GetVoiceNote
            // Turned off there: no voices to choose from.
            voices.service.value == VoiceService.None -> null
            else -> before
        }
    }

    /** A tap on Check setup or Add a key under a voice note in the chat. */
    val setUpTaps: Flow<Unit> = voices.setUpTaps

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
        val problem: SceneProblem? = null,
        val voiceSheet: VoiceSheetUse? = null,
        /** The chat file [voiceSheet] was opened in. */
        val voiceSheetChat: String? = null
    )

    internal companion object {
        private const val KEY_SET_UP_FROM = "voicesSetUpFrom"
        private const val KEY_SET_UP_SHEET = "voicesSetUpSheet"
        private val STOP_TIMEOUT = 5.seconds
        val LOAD_LIMIT = 10.seconds
    }
}
