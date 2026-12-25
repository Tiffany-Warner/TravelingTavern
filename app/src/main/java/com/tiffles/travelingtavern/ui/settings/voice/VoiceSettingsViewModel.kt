package com.tiffles.travelingtavern.ui.settings.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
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

    /** [everyone]: the voice for everyone; null while the voices aren't known, or there are none. */
    data class Content(val service: VoiceService, val everyone: Voice? = null) : VoiceSettingsUiState
}

/** Settings → Voice: who gives the characters their voices, and the voice for everyone. */
@HiltViewModel
class VoiceSettingsViewModel @Inject constructor(
    private val voices: VoiceRepository,
    private val page: PageRepository
) : ViewModel() {

    val uiState: StateFlow<VoiceSettingsUiState> =
        combine(page.pageState, voices.service, voices.voices, voices.choices) { state, service, known, choices ->
            when {
                state is PageState.Error -> VoiceSettingsUiState.Error(state.error)
                service == null -> VoiceSettingsUiState.Loading
                else -> VoiceSettingsUiState.Content(service, known?.forEveryone(choices))
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), VoiceSettingsUiState.Loading)

    init {
        // Again when another service, or another of its models, is in use: this page stays open behind Character voices.
        viewModelScope.launch {
            voices.settings.map { it?.setup }.filterNotNull().distinctUntilChanged().collectLatest {
                if (it.service != VoiceService.None) voices.loadVoices()
            }
        }
    }

    fun retry() = page.retry()

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
