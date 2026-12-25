package com.tiffles.travelingtavern.ui.settings.voice

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoice
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoices
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** The voice list's rows. */
sealed interface VoiceList {
    data object Loading : VoiceList
    data object Failed : VoiceList

    /** The phone has no voices. */
    data object None : VoiceList

    /**
     * [selected]: the voice that is on; null for Same as everyone, which only a character's list has. [everyone]:
     * the voice that means then.
     */
    data class Loaded(val voices: List<PhoneVoice>, val selected: String?, val everyone: PhoneVoice) : VoiceList
}

/** The sample of [voiceId]: being made, or (once [isPlaying]) heard. */
data class VoiceSample(val voiceId: String, val isPlaying: Boolean = false)

enum class VoicePickProblem { NotSaved, SampleFailed }

/** [characterName]: whose voice this is; null: the voice for everyone. */
data class VoicePickUiState(
    val characterName: String? = null,
    val list: VoiceList = VoiceList.Loading,
    val sample: VoiceSample? = null,
    val isSaving: Boolean = false,
    val problem: VoicePickProblem? = null
)

/** The list of this phone's voices, for everyone or for one character: Play to hear one, Save to keep the choice. */
@HiltViewModel
class VoicePickViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val voices: VoiceRepository,
    characters: CharacterRepository
) : ViewModel() {

    private val characterId: String? = savedStateHandle[Routes.FullScreen.VoicePick.ARG_CHARACTER_ID]

    private val local = MutableStateFlow(LocalState(picked = savedStateHandle[KEY_PICKED]))
    private var loading: Job? = null
    private var playing: Job? = null

    // A channel: the end of a save during a rotation waits for the screen.
    private val _saved = Channel<Unit>(Channel.BUFFERED)
    val saved: Flow<Unit> = _saved.receiveAsFlow()

    val uiState: StateFlow<VoicePickUiState> =
        combine(voices.phoneVoices, voices.choices, characters.characters, local) { phoneVoices, choices, library, local ->
            VoicePickUiState(
                characterName = characterId?.let { id -> library?.find { it.id == id }?.name.orEmpty() },
                list = when {
                    local.loadFailed -> VoiceList.Failed
                    !local.isLoaded || phoneVoices == null -> VoiceList.Loading
                    else -> listOf(phoneVoices, choices, local.picked)
                },
                sample = local.sample,
                isSaving = local.isSaving,
                problem = local.problem
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), VoicePickUiState())

    /** Asks for the phone's voices, also again when the user comes back from the phone's settings. */
    fun loadVoices() {
        if (loading?.isActive == true) return
        loading = viewModelScope.launch {
            local.update { it.copy(loadFailed = false) }
            val result = voices.loadPhoneVoices()
            local.update { it.copy(isLoaded = result.isSuccess, loadFailed = result.isFailure) }
        }
    }

    /** Null [voiceId]: Same as everyone. */
    fun pick(voiceId: String?) {
        if (local.value.isSaving) return
        val picked = voiceId ?: SAME_AS_EVERYONE
        savedStateHandle[KEY_PICKED] = picked
        local.update { it.copy(picked = picked, problem = null) }
    }

    /** Play on [voiceId], or Stop when it is the one being made or heard. One at a time. */
    fun toggleSample(voiceId: String) {
        val isStop = local.value.sample?.voiceId == voiceId
        stopSample()
        if (isStop) return
        local.update { it.copy(sample = VoiceSample(voiceId), problem = null) }
        playing = viewModelScope.launch {
            val played = voices.playSample(voiceId) { local.update { it.copy(sample = VoiceSample(voiceId, isPlaying = true)) } }
            local.update { it.copy(sample = null, problem = if (played) it.problem else VoicePickProblem.SampleFailed) }
        }
    }

    fun stopSample() {
        playing?.cancel()
        playing = null
        local.update { it.copy(sample = null) }
    }

    fun save() {
        val list = uiState.value.list as? VoiceList.Loaded ?: return
        if (local.value.isSaving) return
        stopSample()
        local.update { it.copy(isSaving = true, problem = null) }
        viewModelScope.launch {
            val result = when {
                characterId != null -> voices.chooseForCharacter(characterId, list.selected)
                else -> voices.chooseForEveryone(list.selected ?: list.everyone.id)
            }
            local.update { it.copy(isSaving = false, problem = VoicePickProblem.NotSaved.takeIf { result.isFailure }) }
            if (result.isSuccess) _saved.send(Unit)
        }
    }

    private fun listOf(phone: PhoneVoices, choices: PhoneVoiceChoices, picked: String?): VoiceList {
        val everyone = phone.forEveryone(choices) ?: return VoiceList.None
        val stored = if (characterId != null) phone.ownVoice(characterId, choices)?.id else everyone.id
        val selected = when {
            picked == SAME_AS_EVERYONE -> null
            phone.all.any { it.id == picked } -> picked
            else -> stored
        }
        return VoiceList.Loaded(phone.all, selected, everyone)
    }

    private data class LocalState(
        /** What the user tapped, or [SAME_AS_EVERYONE]; null: nothing yet, so what is saved. */
        val picked: String? = null,
        val isLoaded: Boolean = false,
        val loadFailed: Boolean = false,
        val sample: VoiceSample? = null,
        val isSaving: Boolean = false,
        val problem: VoicePickProblem? = null
    )

    private companion object {
        /** No engine calls a voice this. */
        const val SAME_AS_EVERYONE = ""
        const val KEY_PICKED = "pickedVoice"
        val STOP_TIMEOUT = 5.seconds
    }
}
