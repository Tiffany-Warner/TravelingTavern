package com.tiffles.travelingtavern.ui.settings.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.repository.AppPromptRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

sealed interface VoiceSettingsUiState {
    data object Loading : VoiceSettingsUiState

    data class Error(val error: PageError) : VoiceSettingsUiState

    /** [everyone]: the voice for everyone; null while the voices aren't known, or there are none. */
    data class Content(
        val service: VoiceService,
        val everyone: Voice? = null,
        val yours: YourVoiceNotesState = YourVoiceNotesState(),
        /** The voice note prompt isn't the app's own; null while that isn't known. */
        val isPromptEdited: Boolean? = null
    ) : VoiceSettingsUiState
}

/** Who turns the user's own voice notes into text. [problem]: why This phone wasn't saved. */
data class YourVoiceNotesState(
    val service: TextService = TextService.ThisPhone,
    val isSaving: Boolean = false,
    val problem: VoiceSaveProblem? = null
)

/** Settings → Voice: who gives the characters their voices, the voice for everyone, who turns the user's into text, and the prompt. */
@HiltViewModel
class VoiceSettingsViewModel @Inject constructor(
    private val voices: VoiceRepository,
    private val prompts: AppPromptRepository,
    private val page: PageRepository
) : ViewModel() {

    private val local = MutableStateFlow(LocalState())
    private var loadingPrompt: Job? = null

    private val everyone: Flow<Voice?> = combine(voices.voices, voices.choices) { known, choices -> known?.forEveryone(choices) }

    val uiState: StateFlow<VoiceSettingsUiState> =
        combine(page.pageState, voices.settings, everyone, local) { state, settings, everyone, local ->
            when {
                state is PageState.Error -> VoiceSettingsUiState.Error(state.error)
                settings == null -> VoiceSettingsUiState.Loading
                else -> VoiceSettingsUiState.Content(
                    service = settings.setup.service,
                    everyone = everyone,
                    yours = YourVoiceNotesState(settings.toText, local.isSaving, local.problem),
                    isPromptEdited = local.isPromptEdited
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), VoiceSettingsUiState.Loading)

    init {
        // Again when another service, or another of its models, is in use: this page stays open behind Character voices.
        viewModelScope.launch {
            voices.settings.map { it?.setup }.filterNotNull().distinctUntilChanged().collectLatest {
                if (it.service != VoiceService.None) voices.loadVoices()
            }
        }
        // A fresh page may have a prompt another device changed.
        viewModelScope.launch { page.pageReady.collect { loadPrompt() } }
    }

    /** Asks whether the prompt was edited, each time the page shows: its editor is opened from here. */
    fun loadPrompt() {
        loadingPrompt?.cancel()
        loadingPrompt = viewModelScope.launch {
            prompts.prompts(AppPromptSet.Voice).onSuccess { found ->
                local.update { it.copy(isPromptEdited = found[AppPromptKind.VoiceNote].isEdited) }
            }
        }
    }

    /** This phone turns the user's voice notes into text from now on. A service is chosen on its own page. */
    fun useThisPhone() {
        if (local.value.isSaving || voices.settings.value?.toText == TextService.ThisPhone) return
        local.update { it.copy(isSaving = true, problem = null) }
        viewModelScope.launch {
            val problem = voices.setTextService(TextService.ThisPhone).problem()
            local.update { it.copy(isSaving = false, problem = problem) }
        }
    }

    /** What went wrong before no longer matters once the user goes on to something else. */
    fun forgetProblem() = local.update { it.copy(problem = null) }

    fun retry() = page.retry()

    private data class LocalState(
        val isSaving: Boolean = false,
        val problem: VoiceSaveProblem? = null,
        val isPromptEdited: Boolean? = null
    )

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
