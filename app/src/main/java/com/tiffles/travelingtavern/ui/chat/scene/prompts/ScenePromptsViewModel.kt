package com.tiffles.travelingtavern.ui.chat.scene.prompts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.chats.ScenePrompt
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.SceneRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ScenePromptsUiState {
    data object Loading : ScenePromptsUiState
    data object LoadFailed : ScenePromptsUiState
    data class Ready(val prompts: List<ScenePrompt>) : ScenePromptsUiState
}

/** The list of the Scene sheet's prompts, as saved in SillyTavern. */
@HiltViewModel
class ScenePromptsViewModel @Inject constructor(
    private val repository: SceneRepository,
    page: PageRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<ScenePromptsUiState>(ScenePromptsUiState.Loading)
    val uiState: StateFlow<ScenePromptsUiState> = _uiState.asStateFlow()

    private var loading: Job? = null

    init {
        // A fresh page (after Use here, for one) may have prompts another device changed.
        viewModelScope.launch { page.pageReady.collect { load() } }
    }

    /** Reads the prompts, each time the screen shows (an editor may have changed one) and on Retry. What is there stays meanwhile. */
    fun load() {
        if (_uiState.value !is ScenePromptsUiState.Ready) _uiState.value = ScenePromptsUiState.Loading
        loading?.cancel()
        loading = viewModelScope.launch {
            repository.prompts().fold(
                onSuccess = { _uiState.value = ScenePromptsUiState.Ready(it.prompts) },
                onFailure = { if (_uiState.value !is ScenePromptsUiState.Ready) _uiState.value = ScenePromptsUiState.LoadFailed }
            )
        }
    }
}
