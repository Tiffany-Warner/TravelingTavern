package com.tiffles.travelingtavern.ui.settings.voice

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceChange
import com.tiffles.travelingtavern.domain.model.voice.Voices
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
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
     * [selected]: the voice that is on; null for Default voice, which only a character's list has. [everyone]:
     * the voice that means then.
     */
    data class Loaded(val voices: List<Voice>, val selected: String?, val everyone: Voice) : VoiceList
}

/** The sample of [voiceId], or of the row Default voice when that is null: being made, or (once [isPlaying]) heard. */
data class VoiceSample(val voiceId: String?, val isPlaying: Boolean = false)

enum class VoicePickProblem { NotSaved, Newer, SampleFailed }

/**
 * [characterName]: whose voice this is; null: the default voice. [isDefaultPicked]: a character's Default voice is on, which
 * is known without the list too. [hasPaidSamples]: Play costs a little.
 */
data class VoicePickUiState(
    val characterName: String? = null,
    val list: VoiceList = VoiceList.Loading,
    val isDefaultPicked: Boolean = false,
    val sample: VoiceSample? = null,
    val hasPaidSamples: Boolean = false,
    val isSaving: Boolean = false,
    val problem: VoicePickProblem? = null
) {
    /** Default voice can be chosen for a character while the voices couldn't be loaded. */
    val canSave: Boolean get() = !isSaving && (list is VoiceList.Loaded || list == VoiceList.Failed && isDefaultPicked)
}

/** The voices of the service in use or of this phone, as the default or for one character: Play to hear one, Save to keep the choice. Chat's sheet has them too. */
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
    private var saving: Job? = null

    // A channel: the end of a save during a rotation waits for the screen.
    private val _saved = Channel<Unit>(Channel.BUFFERED)
    val saved: Flow<Unit> = _saved.receiveAsFlow()

    val uiState: StateFlow<VoicePickUiState> =
        combine(voices.service, voices.voices, voices.choices, characters.characters, local) { service, known, choices, library, local ->
            VoicePickUiState(
                characterName = characterId?.let { id -> library?.find { it.id == id }?.name.orEmpty() },
                list = when {
                    local.loadFailed -> VoiceList.Failed
                    !local.isLoaded || known == null -> VoiceList.Loading
                    else -> listOf(service, known, choices, local.picked)
                },
                isDefaultPicked = characterId != null && (local.picked?.let { it == PICKED_DEFAULT } ?: choices.isDefault(characterId)),
                sample = local.sample,
                hasPaidSamples = service?.hasPaidSamples == true,
                isSaving = local.isSaving,
                problem = local.problem
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), VoicePickUiState())

    init {
        // Another service was set up on another device meanwhile: its voices take the place of the ones shown.
        viewModelScope.launch {
            voices.settings.map { it?.setup }.filterNotNull().distinctUntilChanged().drop(1).collect {
                // Chat has this ViewModel too, and may never have shown its sheet.
                val asked = loading ?: return@collect
                asked.cancelAndJoin()
                stopSample()
                loadVoices()
            }
        }
    }

    /** The sheet opens or closes: what was tapped before is gone, and so are a sample and a save that still run. */
    fun reset() {
        saving?.cancel()
        stopSample()
        savedStateHandle[KEY_PICKED] = null
        local.update { it.copy(picked = null, isSaving = false, problem = null) }
    }

    /** Asks for the voices, also again when the user comes back from the phone's settings. A list that is there stays when that fails. */
    fun loadVoices() {
        if (loading?.isActive == true) return
        loading = viewModelScope.launch {
            local.update { it.copy(loadFailed = false) }
            val hasList = voices.loadVoices().isSuccess || !voices.voices.value?.all.isNullOrEmpty()
            local.update { it.copy(isLoaded = hasList, loadFailed = !hasList) }
        }
    }

    /** Null [voiceId]: Default voice. */
    fun pick(voiceId: String?) {
        if (local.value.isSaving) return
        val picked = voiceId ?: PICKED_DEFAULT
        savedStateHandle[KEY_PICKED] = picked
        local.update { it.copy(picked = picked, problem = null) }
    }

    /** Play on [voiceId] (null: Default voice), or Stop when it is the one being made or heard. One at a time. */
    fun toggleSample(voiceId: String?) {
        val list = uiState.value.list as? VoiceList.Loaded ?: return
        val voice = if (voiceId == null) list.everyone else list.voices.find { it.id == voiceId } ?: return
        val isStop = local.value.sample.let { it != null && it.voiceId == voiceId }
        stopSample()
        if (isStop) return
        local.update { it.copy(sample = VoiceSample(voiceId), problem = null) }
        playing = viewModelScope.launch {
            val played = voices.playSample(voice) { local.update { it.copy(sample = VoiceSample(voiceId, isPlaying = true)) } }
            local.update { it.copy(sample = null, problem = if (played) it.problem else VoicePickProblem.SampleFailed) }
        }
    }

    fun stopSample() {
        playing?.cancel()
        playing = null
        local.update { it.copy(sample = null) }
    }

    fun save() {
        val state = uiState.value
        if (!state.canSave || local.value.isSaving) return
        val list = state.list as? VoiceList.Loaded
        stopSample()
        local.update { it.copy(isSaving = true, problem = null) }
        saving = viewModelScope.launch {
            val result = when {
                characterId != null -> voices.chooseForCharacter(characterId, list?.selected)
                list != null -> voices.chooseForEveryone(list.selected ?: list.everyone.id)
                else -> VoiceServiceChange.Failed
            }
            val problem = when (result) {
                VoiceServiceChange.Saved -> null
                VoiceServiceChange.Newer -> VoicePickProblem.Newer
                VoiceServiceChange.Failed -> VoicePickProblem.NotSaved
            }
            local.update { it.copy(isSaving = false, problem = problem) }
            if (problem == null) _saved.send(Unit)
        }
    }

    private fun listOf(service: VoiceService?, known: Voices, choices: VoiceChoices, picked: String?): VoiceList {
        val everyone = known.forEveryone(choices)
            ?: return if (service?.isOutsidePhone == true) VoiceList.Failed else VoiceList.None
        val stored = if (characterId != null) known.ownVoice(characterId, choices)?.id else everyone.id
        val selected = when {
            picked == PICKED_DEFAULT -> null
            known.all.any { it.id == picked } -> picked
            else -> stored
        }
        return VoiceList.Loaded(known.all, selected, everyone)
    }

    private data class LocalState(
        /** What the user tapped, or [PICKED_DEFAULT]; null: nothing yet, so what is saved. */
        val picked: String? = null,
        val isLoaded: Boolean = false,
        val loadFailed: Boolean = false,
        val sample: VoiceSample? = null,
        val isSaving: Boolean = false,
        val problem: VoicePickProblem? = null
    )

    private companion object {
        /** No engine or service calls a voice this. */
        const val PICKED_DEFAULT = ""
        const val KEY_PICKED = "pickedVoice"
        val STOP_TIMEOUT = 5.seconds
    }
}
