package com.tiffles.travelingtavern.ui.settings.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

sealed interface VoiceSettingsUiState {
    data object Loading : VoiceSettingsUiState

    data class Error(val error: PageError) : VoiceSettingsUiState

    /** [everyone]: the number of the voice for everyone; null while the phone's voices aren't known, or it has none. */
    data class Content(val service: VoiceService, val everyone: Int? = null) : VoiceSettingsUiState
}

/** Settings → Voice: who gives the characters their voices, and the voice for everyone. */
@HiltViewModel
class VoiceSettingsViewModel @Inject constructor(
    private val voices: VoiceRepository,
    private val page: PageRepository
) : ViewModel() {

    val uiState: StateFlow<VoiceSettingsUiState> =
        combine(page.pageState, voices.service, voices.phoneVoices, voices.choices) { state, service, phoneVoices, choices ->
            when {
                state is PageState.Error -> VoiceSettingsUiState.Error(state.error)
                service == null -> VoiceSettingsUiState.Loading
                else -> VoiceSettingsUiState.Content(service, phoneVoices?.forEveryone(choices)?.number)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), VoiceSettingsUiState.Loading)

    init {
        viewModelScope.launch { voices.loadPhoneVoices() }
    }

    fun retry() = page.retry()

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
