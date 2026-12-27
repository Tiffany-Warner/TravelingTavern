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
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

sealed interface VoiceSettingsUiState {
    data object Loading : VoiceSettingsUiState

    data class Error(val error: PageError) : VoiceSettingsUiState

    /** [default]: the default voice; null while the voices aren't known, or there are none. [toText]: who turns the user's voice into text. */
    data class Content(
        val service: VoiceService,
        val default: Voice? = null,
        val toText: TextService = TextService.ThisPhone,
        /** The voice note prompt isn't the app's own; null while that isn't known. */
        val isPromptEdited: Boolean? = null
    ) : VoiceSettingsUiState
}

/** Settings → Voice: who gives the characters their voices, the default voice, who turns the user's into text, and the prompt. */
@HiltViewModel
class VoiceSettingsViewModel @Inject constructor(
    private val voices: VoiceRepository,
    private val prompts: AppPromptRepository,
    private val page: PageRepository
) : ViewModel() {

    private val isPromptEdited = MutableStateFlow<Boolean?>(null)
    private var loadingPrompt: Job? = null

    private val default: Flow<Voice?> = combine(voices.voices, voices.choices) { known, choices -> known?.forEveryone(choices) }

    val uiState: StateFlow<VoiceSettingsUiState> =
        combine(page.pageState, voices.settings, default, isPromptEdited) { state, settings, default, isPromptEdited ->
            when {
                state is PageState.Error -> VoiceSettingsUiState.Error(state.error)
                settings == null -> VoiceSettingsUiState.Loading
                else -> VoiceSettingsUiState.Content(
                    service = settings.setup.service,
                    default = default,
                    toText = settings.toText,
                    isPromptEdited = isPromptEdited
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
            prompts.prompts(AppPromptSet.Voice).onSuccess { isPromptEdited.value = it[AppPromptKind.VoiceNote].isEdited }
        }
    }

    fun retry() = page.retry()

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
