package com.tiffles.travelingtavern.ui.chat.prompts

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.chats.AppPrompt
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.domain.repository.AppPromptRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface AppPromptsUiState {
    data object Loading : AppPromptsUiState
    data object LoadFailed : AppPromptsUiState
    data class Ready(val prompts: List<AppPrompt>) : AppPromptsUiState
}

/** The list of the Scene sheet's or Real time's prompts, as saved in SillyTavern. */
@HiltViewModel
class AppPromptsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: AppPromptRepository,
    page: PageRepository
) : ViewModel() {

    /** Which prompts the screen lists. */
    val set: AppPromptSet = AppPromptSet.valueOf(checkNotNull(savedStateHandle[Routes.FullScreen.AppPrompts.ARG_SET]))

    private val _uiState = MutableStateFlow<AppPromptsUiState>(AppPromptsUiState.Loading)
    val uiState: StateFlow<AppPromptsUiState> = _uiState.asStateFlow()

    private var loading: Job? = null

    init {
        // A fresh page (after Use here, for one) may have prompts another device changed.
        viewModelScope.launch { page.pageReady.collect { load() } }
    }

    /** Reads the prompts, each time the screen shows (an editor may have changed one) and on Retry. What is there stays meanwhile. */
    fun load() {
        if (_uiState.value !is AppPromptsUiState.Ready) _uiState.value = AppPromptsUiState.Loading
        loading?.cancel()
        loading = viewModelScope.launch {
            repository.prompts(set).fold(
                onSuccess = { _uiState.value = AppPromptsUiState.Ready(it.prompts) },
                onFailure = { if (_uiState.value !is AppPromptsUiState.Ready) _uiState.value = AppPromptsUiState.LoadFailed }
            )
        }
    }
}
