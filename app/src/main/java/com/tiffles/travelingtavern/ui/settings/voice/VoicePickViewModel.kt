package com.tiffles.travelingtavern.ui.settings.voice

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailure
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailureException
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceChange
import com.tiffles.travelingtavern.domain.model.voice.VoiceSettings
import com.tiffles.travelingtavern.domain.model.voice.Voices
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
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

    /** The service needs its key before it says which voices it has. */
    data object NoKey : VoiceList

    /** The phone has no voices. */
    data object None : VoiceList

    /**
     * [selected]: the voice that is on; null for Default voice, which only a character's list has. [everyone]:
     * the voice that means then.
     */
    data class Loaded(val voices: List<Voice>, val selected: String?, val everyone: Voice) : VoiceList
}

/**
 * The sample of [voiceId], or of the row Default voice when that is null: being made, or (once [isPlaying]) heard. [waitingFor]:
 * the service that hasn't answered for a while.
 */
data class VoiceSample(val voiceId: String?, val isPlaying: Boolean = false, val waitingFor: VoiceService? = null)

/** Why the sample of [voiceId] (null: the row Default voice) couldn't be heard, or can't be right now. [service]: the one that was asked. */
data class SampleProblem(val voiceId: String?, val why: VoiceFailure, val service: VoiceService)

/** What went wrong with Save, or with the switch. */
enum class VoicePickProblem { NotSaved, Newer }

/** Answer with voice notes. [mayCharge]: hearing one may cost money. */
data class AnswerSwitchState(
    val isOn: Boolean = false,
    val mayCharge: Boolean = false,
    val isSaving: Boolean = false,
    val problem: VoicePickProblem? = null
)

/**
 * [characterName]: whose voice this is; null: the default voice. [isDefaultPicked]: a character's Default voice is on, which
 * is known without the list too. [answers]: whether the character answers voice notes with one; null: there is nothing to turn on. [service]: whose voices these are; null while that isn't known. [hasPaidSamples]: Play costs a little.
 */
data class VoicePickUiState(
    val characterName: String? = null,
    val service: VoiceService? = null,
    val list: VoiceList = VoiceList.Loading,
    val isDefaultPicked: Boolean = false,
    val sample: VoiceSample? = null,
    val sampleProblem: SampleProblem? = null,
    val hasPaidSamples: Boolean = false,
    val isSaving: Boolean = false,
    val problem: VoicePickProblem? = null,
    val answers: AnswerSwitchState? = null
) {
    /** Default voice can be chosen for a character while the voices couldn't be loaded. */
    val canSave: Boolean get() = !isSaving && (list is VoiceList.Loaded || (list == VoiceList.Failed || list == VoiceList.NoKey) && isDefaultPicked)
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
        combine(voices.settings, voices.voices, voices.choices, characters.characters, local) { settings, known, choices, library, local ->
            val service = settings?.setup?.service
            VoicePickUiState(
                characterName = characterId?.let { id -> library?.find { it.id == id }?.name.orEmpty() },
                service = service,
                list = when {
                    local.loadFailure == VoiceFailure.NoKey -> VoiceList.NoKey
                    local.loadFailure != null -> VoiceList.Failed
                    !local.isLoaded || known == null -> VoiceList.Loading
                    else -> listOf(service, known, choices, local.picked)
                },
                isDefaultPicked = characterId != null && (local.picked?.let { it == PICKED_DEFAULT } ?: choices.isDefault(characterId)),
                sample = local.sample,
                sampleProblem = local.sampleProblem,
                hasPaidSamples = service?.hasPaidSamples == true,
                isSaving = local.isSaving,
                problem = local.problem,
                answers = settings?.let { answersOf(it, local) }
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
                local.update { it.copy(sampleProblem = null) }
                loadVoices()
            }
        }
    }

    /** The sheet opens or closes: what was tapped before is gone, and so are a sample and a save that still run. */
    fun reset() {
        saving?.cancel()
        stopSample()
        savedStateHandle[KEY_PICKED] = null
        local.update { it.copy(picked = null, isSaving = false, problem = null, sampleProblem = null, answersProblem = null) }
    }

    /** Character voices opens from here: nothing goes on meanwhile, and what was wrong may be put right there. What was tapped stays. */
    fun pause() {
        saving?.cancel()
        stopSample()
        local.update { it.copy(isSaving = false, problem = null, sampleProblem = null) }
    }

    /** Asks for the voices, also again when the user comes back from the phone's settings. A list that is there stays when that fails. */
    fun loadVoices() {
        if (loading?.isActive == true) return
        loading = viewModelScope.launch {
            local.update { it.copy(loadFailure = null) }
            val result = voices.loadVoices()
            // While nobody knows whose voices to show, a list from before may be another server's or the phone's.
            val hasList = result.isSuccess || voices.service.value != null && !voices.voices.value?.all.isNullOrEmpty()
            val failure = (result.exceptionOrNull() as? VoiceFailureException)?.why ?: VoiceFailure.Failed
            local.update { it.copy(isLoaded = hasList, loadFailure = failure.takeUnless { hasList }) }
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
        val service = uiState.value.service ?: return
        local.update { it.copy(sample = VoiceSample(voiceId), sampleProblem = null) }
        playing = viewModelScope.launch {
            val waiting = launch { sayWaiting(service) }
            val failure = voices.playSample(voice) { isVolumeOff ->
                waiting.cancel()
                val problem = if (isVolumeOff) SampleProblem(voiceId, VoiceFailure.VolumeOff, service) else null
                local.update { it.copy(sample = VoiceSample(voiceId, isPlaying = true), sampleProblem = problem) }
            }
            waiting.cancel()
            local.update { it.copy(sample = null, sampleProblem = failure?.let { why -> SampleProblem(voiceId, why, service) } ?: it.sampleProblem) }
        }
    }

    /** Says after a while that [service] hasn't answered yet. The phone's own voices need no service. */
    private suspend fun sayWaiting(service: VoiceService) {
        if (!service.isOutsidePhone) return
        delay(WAITING_AFTER)
        local.update { it.copy(sample = it.sample?.copy(waitingFor = service)) }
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
            val problem = problemOf(result)
            local.update { it.copy(isSaving = false, problem = problem) }
            if (problem == null) _saved.send(Unit)
        }
    }

    /** Saved at the tap, unlike the voice. */
    fun setAnswers(isOn: Boolean) {
        if (characterId == null || local.value.answersTo != null) return
        local.update { it.copy(answersTo = isOn, answersProblem = null) }
        viewModelScope.launch {
            val problem = problemOf(voices.setAnswersInVoice(characterId, isOn))
            local.update { it.copy(answersTo = null, answersProblem = problem) }
        }
    }

    private fun problemOf(result: VoiceServiceChange): VoicePickProblem? = when (result) {
        VoiceServiceChange.Saved -> null
        VoiceServiceChange.Newer -> VoicePickProblem.Newer
        VoiceServiceChange.Failed -> VoicePickProblem.NotSaved
    }

    private fun answersOf(settings: VoiceSettings, local: LocalState): AnswerSwitchState? {
        val service = settings.setup.service
        if (characterId == null || service == VoiceService.None) return null
        return AnswerSwitchState(
            isOn = local.answersTo ?: (characterId in settings.answersInVoice),
            mayCharge = service.mayCharge,
            isSaving = local.answersTo != null,
            problem = local.answersProblem
        )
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
        /** Null: not failed. */
        val loadFailure: VoiceFailure? = null,
        val sample: VoiceSample? = null,
        val sampleProblem: SampleProblem? = null,
        val isSaving: Boolean = false,
        val problem: VoicePickProblem? = null,
        /** What the switch is being set to; null: nothing is being saved. */
        val answersTo: Boolean? = null,
        val answersProblem: VoicePickProblem? = null
    )

    internal companion object {
        val WAITING_AFTER = 8.seconds

        /** No engine or service calls a voice this. */
        private const val PICKED_DEFAULT = ""
        private const val KEY_PICKED = "pickedVoice"
        private val STOP_TIMEOUT = 5.seconds
    }
}
