package com.tiffles.travelingtavern.ui.settings.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceChange
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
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

/** Whether this phone can read aloud in its own language. */
enum class PhoneVoicesState { Loading, Ready, None, Failed }

/** What the Character voices page says went wrong with a save. */
enum class VoiceSaveProblem { Failed, Newer }

sealed interface CharacterVoicesUiState {
    data object Loading : CharacterVoicesUiState

    data class Error(val error: PageError) : CharacterVoicesUiState

    /** [shown]: the chip that is on. [saved]: what SillyTavern has; This phone counts only once its button was tapped. */
    data class Content(
        val shown: VoiceService,
        val saved: VoiceService,
        val phone: PhoneVoicesState = PhoneVoicesState.Loading,
        val isSaving: Boolean = false,
        val problem: VoiceSaveProblem? = null
    ) : CharacterVoicesUiState {
        /** Nothing left to do once it is in use, so the button goes. */
        val offersThisPhone: Boolean
            get() = shown == VoiceService.ThisPhone && saved != VoiceService.ThisPhone && phone == PhoneVoicesState.Ready
    }
}

/** Character voices: None or This phone. None saves at once, This phone with its button; the chosen voices stay. */
@HiltViewModel
class CharacterVoicesViewModel @Inject constructor(
    private val voices: VoiceRepository,
    private val page: PageRepository
) : ViewModel() {

    private val local = MutableStateFlow(LocalState())
    private var loading: Job? = null

    // A channel: the end of a save during a rotation waits for the screen.
    private val _saved = Channel<Unit>(Channel.BUFFERED)

    /** This phone is in use now: back to the Voice page, which has the voices. */
    val saved: Flow<Unit> = _saved.receiveAsFlow()

    val uiState: StateFlow<CharacterVoicesUiState> =
        combine(page.pageState, voices.service, local) { state, service, local ->
            when {
                state is PageState.Error -> CharacterVoicesUiState.Error(state.error)
                service == null -> CharacterVoicesUiState.Loading
                else -> CharacterVoicesUiState.Content(local.shown ?: service, service, local.phone, local.isSaving, local.problem)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), CharacterVoicesUiState.Loading)

    fun retryPage() = page.retry()

    /** Asks for the phone's voices, also again when the user comes back from the phone's settings. */
    fun loadVoices() {
        if (loading?.isActive == true) return
        loading = viewModelScope.launch {
            local.update { if (it.phone == PhoneVoicesState.Failed) it.copy(phone = PhoneVoicesState.Loading) else it }
            val found = voices.loadPhoneVoices().fold(
                onSuccess = { if (it.hasPhoneLanguage) PhoneVoicesState.Ready else PhoneVoicesState.None },
                onFailure = { PhoneVoicesState.Failed }
            )
            local.update { it.copy(phone = found) }
        }
    }

    /** A tap on a chip. */
    fun show(service: VoiceService) {
        if (local.value.isSaving) return
        local.update { it.copy(shown = service, problem = null) }
        if (service == VoiceService.None && voices.service.value != VoiceService.None) save(service)
    }

    fun useThisPhone() {
        if (!local.value.isSaving) save(VoiceService.ThisPhone)
    }

    private fun save(service: VoiceService) {
        local.update { it.copy(isSaving = true, problem = null) }
        viewModelScope.launch {
            val problem = when (voices.setService(service)) {
                VoiceServiceChange.Saved -> null
                VoiceServiceChange.Newer -> VoiceSaveProblem.Newer
                VoiceServiceChange.Failed -> VoiceSaveProblem.Failed
            }
            // None that wasn't saved goes back to what is in use; This phone stays open, with its button.
            val shown = service.takeUnless { problem != null && service == VoiceService.None }
            local.update { it.copy(isSaving = false, problem = problem, shown = shown) }
            if (problem == null && service == VoiceService.ThisPhone) _saved.send(Unit)
        }
    }

    private data class LocalState(
        /** The chip the user tapped; null: the one in use. */
        val shown: VoiceService? = null,
        val phone: PhoneVoicesState = PhoneVoicesState.Loading,
        val isSaving: Boolean = false,
        val problem: VoiceSaveProblem? = null
    )

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
