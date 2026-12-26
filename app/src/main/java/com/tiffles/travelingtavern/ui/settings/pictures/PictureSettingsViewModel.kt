package com.tiffles.travelingtavern.ui.settings.pictures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

sealed interface PictureSettingsUiState {
    data object Loading : PictureSettingsUiState

    data class Error(val error: PageError) : PictureSettingsUiState

    data class Content(val settings: PictureSettings) : PictureSettingsUiState
}

/** Settings → Image generation: the picture profiles. */
@HiltViewModel
class PictureSettingsViewModel @Inject constructor(
    pictures: PictureRepository,
    private val page: PageRepository
) : ViewModel() {

    val uiState: StateFlow<PictureSettingsUiState> = combine(page.pageState, pictures.settings) { state, settings ->
        when {
            state is PageState.Error -> PictureSettingsUiState.Error(state.error)
            settings == null -> PictureSettingsUiState.Loading
            else -> PictureSettingsUiState.Content(settings)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), PictureSettingsUiState.Loading)

    fun retryPage() = page.retry()

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
