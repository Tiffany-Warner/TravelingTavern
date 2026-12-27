package com.tiffles.travelingtavern.ui.settings.pictures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.SelfieSetup
import com.tiffles.travelingtavern.domain.repository.AppPromptRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

sealed interface PictureSettingsUiState {
    data object Loading : PictureSettingsUiState

    data class Error(val error: PageError) : PictureSettingsUiState

    /**
     * [savingSetup]: who sets up a selfie, while that is being saved. [problem]: why it wasn't. [editedPrompts]: the prompts
     * the user changed; null until they were read.
     */
    data class Content(
        val settings: PictureSettings,
        val savingSetup: SelfieSetup? = null,
        val problem: PictureChange? = null,
        val editedPrompts: Set<AppPromptKind>? = null
    ) : PictureSettingsUiState {
        val setup: SelfieSetup get() = savingSetup ?: settings.selfieSetup
    }
}

/** Settings → Image generation: the picture profiles, who sets up a selfie, and the prompts. */
@HiltViewModel
class PictureSettingsViewModel @Inject constructor(
    private val pictures: PictureRepository,
    private val prompts: AppPromptRepository,
    private val page: PageRepository
) : ViewModel() {

    private data class Choice(val saving: SelfieSetup? = null, val problem: PictureChange? = null)

    private val choice = MutableStateFlow(Choice())

    private val editedPrompts = MutableStateFlow<Set<AppPromptKind>?>(null)
    private var loadingPrompts: Job? = null

    val uiState: StateFlow<PictureSettingsUiState> = combine(page.pageState, pictures.settings, choice, editedPrompts) { state, settings, choice, edited ->
        when {
            state is PageState.Error -> PictureSettingsUiState.Error(state.error)
            settings == null -> PictureSettingsUiState.Loading
            else -> PictureSettingsUiState.Content(settings, choice.saving, choice.problem, edited)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), PictureSettingsUiState.Loading)

    init {
        // A fresh page may have prompts another device changed.
        viewModelScope.launch { page.pageReady.collect { loadPrompts() } }
    }

    /** Asks which prompts were edited, each time the page shows: their editor is opened from here. */
    fun loadPrompts() {
        loadingPrompts?.cancel()
        loadingPrompts = viewModelScope.launch {
            prompts.prompts(AppPromptSet.Pictures).onSuccess { found ->
                editedPrompts.value = found.prompts.filter { it.isEdited }.map { it.kind }.toSet()
            }
        }
    }

    /** Saved at the tap; the old choice is back when that fails. */
    fun setSelfieSetup(setup: SelfieSetup) {
        if (choice.value.saving != null || (setup == pictures.settings.value?.selfieSetup && choice.value.problem == null)) return
        choice.value = Choice(saving = setup)
        viewModelScope.launch {
            val result = pictures.setSelfieSetup(setup)
            choice.value = Choice(problem = result.takeIf { it != PictureChange.Saved })
        }
    }

    fun retryPage() = page.retry()

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
