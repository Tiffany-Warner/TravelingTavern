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

sealed interface TextServiceUiState {
    data object Loading : TextServiceUiState

    data class Error(val error: PageError) : TextServiceUiState

    /** [service]: null until one was picked. [hasSavedKey]: SillyTavern has a key for it. */
    data class Content(
        val service: TextService? = null,
        val hasSavedKey: Boolean = false,
        val isSaving: Boolean = false,
        val problem: VoiceSaveProblem? = null
    ) : TextServiceUiState {
        /** [hasTypedKey]: there is something in the key field, which isn't in this state. */
        fun canUse(hasTypedKey: Boolean): Boolean = service != null && !isSaving && (hasTypedKey || hasSavedKey)
    }
}

/** The page of the voice service that turns the user's voice notes into text. It only saves; nothing is sent to the service. */
@HiltViewModel
class TextServiceViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val voices: VoiceRepository,
    private val page: PageRepository
) : ViewModel() {

    /**
     * The API key field. Not in the UI state or saved anywhere, and emptied by every save. A save that failed puts the key
     * back, so trying again can't quietly go on without it.
     */
    val keyField = TextFieldState()

    private val local = MutableStateFlow(LocalState(picked = savedStateHandle.get<String>(KEY_PICKED)?.let(TextService::valueOf)))

    // A channel: the end of a save during a rotation waits for the screen.
    private val _saved = Channel<Unit>(Channel.BUFFERED)

    /** The service is in use now: back to the Voice page. */
    val saved: Flow<Unit> = _saved.receiveAsFlow()

    val uiState: StateFlow<TextServiceUiState> = combine(page.pageState, voices.settings, local) { state, settings, local ->
        when {
            state is PageState.Error && !local.isSaving -> TextServiceUiState.Error(state.error)
            settings == null -> TextServiceUiState.Loading
            else -> {
                val service = local.picked ?: settings.toText.takeIf { it != TextService.ThisPhone }
                TextServiceUiState.Content(service, service in settings.textKeys, local.isSaving, local.problem)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), TextServiceUiState.Loading)

    fun retryPage() = page.retry()

    /** A service from the sheet. A key that was typed for another one goes. */
    fun pickService(service: TextService) {
        val now = content() ?: return
        if (now.isSaving) return
        if (service != now.service) keyField.clearText()
        savedStateHandle[KEY_PICKED] = service.name
        local.update { it.copy(picked = service, problem = null) }
    }

    fun use() {
        val now = content() ?: return
        val service = now.service ?: return
        val key = keyField.text.toString().trim()
        if (!now.canUse(key.isNotEmpty())) return
        keyField.clearText()
        // Kept, so what the page reports meanwhile doesn't change the fields.
        savedStateHandle[KEY_PICKED] = service.name
        local.update { it.copy(picked = service, isSaving = true, problem = null) }
        viewModelScope.launch {
            val problem = voices.setTextService(service, key).problem()
            // Nothing can be typed or picked while it saves, so the field is still this service's.
            if (problem != null && keyField.text.isEmpty()) keyField.setTextAndPlaceCursorAtEnd(key)
            local.update { it.copy(isSaving = false, problem = problem) }
            if (problem == null) _saved.send(Unit)
        }
    }

    private fun content(): TextServiceUiState.Content? = uiState.value as? TextServiceUiState.Content

    private data class LocalState(
        /** The service the user picked; null: the one in use. */
        val picked: TextService? = null,
        val isSaving: Boolean = false,
        val problem: VoiceSaveProblem? = null
    )

    private companion object {
        const val KEY_PICKED = "pickedTextService"
        val STOP_TIMEOUT = 5.seconds
    }
}
