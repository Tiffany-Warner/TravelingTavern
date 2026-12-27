package com.tiffles.travelingtavern.ui.settings.voice

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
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

sealed interface YourVoiceUiState {
    data object Loading : YourVoiceUiState

    data class Error(val error: PageError) : YourVoiceUiState

    /**
     * [shown]: the chip that is on. [saved]: who does it now; the rest counts only once a button was tapped. [service]: null
     * until one was picked. [hasSavedKey]: SillyTavern has a key for it.
     */
    data class Content(
        val shown: VoiceSource,
        val saved: TextService,
        val service: TextService? = null,
        val hasSavedKey: Boolean = false,
        val isSaving: Boolean = false,
        val problem: VoiceSaveProblem? = null
    ) : YourVoiceUiState {
        val isInUse: Boolean get() = saved == if (shown == VoiceSource.ThisPhone) TextService.ThisPhone else service

        /** [hasTypedKey]: there is something in the key field, which isn't in this state. */
        fun canUse(hasTypedKey: Boolean): Boolean = service != null && !isSaving && (hasTypedKey || hasSavedKey)
    }
}

/** Who turns the user's voice notes into text: this phone or a voice service. It only saves, with a button; nothing is sent to a service. */
@HiltViewModel
class YourVoiceViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val voices: VoiceRepository,
    private val page: PageRepository
) : ViewModel() {

    /**
     * The API key field. Not in the UI state or saved anywhere, and emptied by every save. A save that failed puts the key
     * back, so trying again can't quietly go on without it.
     */
    val keyField = TextFieldState()

    private val local = MutableStateFlow(
        LocalState(
            shown = savedStateHandle.get<String>(KEY_SHOWN)?.let(VoiceSource::valueOf),
            picked = savedStateHandle.get<String>(KEY_PICKED)?.let(TextService::valueOf)
        )
    )

    // A channel: the end of a save during a rotation waits for the screen.
    private val _saved = Channel<Unit>(Channel.BUFFERED)

    /** The choice is in use now: back to the Voice page. */
    val saved: Flow<Unit> = _saved.receiveAsFlow()

    val uiState: StateFlow<YourVoiceUiState> = combine(page.pageState, voices.settings, local) { state, settings, local ->
        when {
            state is PageState.Error && !local.isSaving -> YourVoiceUiState.Error(state.error)
            settings == null -> YourVoiceUiState.Loading
            else -> {
                val service = local.picked ?: settings.toText.takeIf { it != TextService.ThisPhone }
                YourVoiceUiState.Content(
                    shown = local.shown ?: VoiceSource.of(settings.toText),
                    saved = settings.toText,
                    service = service,
                    hasSavedKey = service in settings.textKeys,
                    isSaving = local.isSaving,
                    problem = local.problem
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), YourVoiceUiState.Loading)

    fun retryPage() = page.retry()

    /** A tap on a chip. */
    fun show(source: VoiceSource) {
        if (local.value.isSaving) return
        savedStateHandle[KEY_SHOWN] = source.name
        local.update { it.copy(shown = source, problem = null) }
    }

    /** A service from the sheet. A key that was typed for another one goes. */
    fun pickService(service: TextService) {
        val now = content() ?: return
        if (now.isSaving) return
        if (service != now.service) keyField.clearText()
        savedStateHandle[KEY_PICKED] = service.name
        local.update { it.copy(picked = service, problem = null) }
    }

    fun useThisPhone() {
        val now = content() ?: return
        if (now.isSaving || now.saved == TextService.ThisPhone) return
        save(TextService.ThisPhone)
    }

    fun useService() {
        val now = content() ?: return
        val service = now.service ?: return
        val key = keyField.text.toString().trim()
        if (!now.canUse(key.isNotEmpty())) return
        keyField.clearText()
        // Kept, so what the page reports meanwhile doesn't change the fields.
        savedStateHandle[KEY_PICKED] = service.name
        local.update { it.copy(picked = service) }
        save(service, key)
    }

    private fun save(service: TextService, key: String = "") {
        // Kept, so the page doesn't change to another part once it is saved.
        local.update { it.copy(shown = VoiceSource.of(service), isSaving = true, problem = null) }
        viewModelScope.launch {
            val problem = voices.setTextService(service, key).problem()
            // Nothing can be typed or picked while it saves, so the field is still this service's.
            if (problem != null && key.isNotEmpty() && keyField.text.isEmpty()) keyField.setTextAndPlaceCursorAtEnd(key)
            local.update { it.copy(isSaving = false, problem = problem) }
            if (problem == null) _saved.send(Unit)
        }
    }

    private fun content(): YourVoiceUiState.Content? = uiState.value as? YourVoiceUiState.Content

    private data class LocalState(
        /** The chip the user tapped; null: the one in use. */
        val shown: VoiceSource? = null,
        /** The service the user picked; null: the one in use. */
        val picked: TextService? = null,
        val isSaving: Boolean = false,
        val problem: VoiceSaveProblem? = null
    )

    private companion object {
        const val KEY_SHOWN = "shownTextSource"
        const val KEY_PICKED = "pickedTextService"
        val STOP_TIMEOUT = 5.seconds
    }
}
