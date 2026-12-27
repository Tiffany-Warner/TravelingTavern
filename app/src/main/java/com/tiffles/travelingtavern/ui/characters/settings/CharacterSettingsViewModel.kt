package com.tiffles.travelingtavern.ui.characters.settings

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * What the app does for one character. [sendsWhenAsked]: they offer a picture when the user asks for one; null while no
 * picture can be made. [error]: SillyTavern's page didn't load. [problem]: why the switch wasn't saved.
 */
data class CharacterSettingsUiState(
    val name: String = "",
    val isLoading: Boolean = true,
    val error: PageError? = null,
    val sendsWhenAsked: Boolean? = null,
    val isSaving: Boolean = false,
    val problem: PictureChange? = null
)

/** A character's settings, opened from Edit character. Each is saved at the tap. */
@HiltViewModel
class CharacterSettingsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    characters: CharacterRepository,
    private val pictures: PictureRepository,
    private val page: PageRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.CharacterSettings.ARG_CHARACTER_ID])

    private data class Switching(val to: Boolean? = null, val problem: PictureChange? = null)

    private val switching = MutableStateFlow(Switching())

    val uiState: StateFlow<CharacterSettingsUiState> =
        combine(characters.characters, page.pageState, pictures.settings, switching) { all, state, settings, switching ->
            CharacterSettingsUiState(
                name = all?.find { it.id == characterId }?.name.orEmpty(),
                isLoading = settings == null,
                error = (state as? PageState.Error)?.error,
                sendsWhenAsked = settings?.takeIf { it.isSetUp }?.let { switching.to ?: (characterId in it.sendWhenAsked) },
                isSaving = switching.to != null,
                problem = switching.problem
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), CharacterSettingsUiState())

    fun setSendsWhenAsked(isOn: Boolean) {
        if (switching.value.to != null) return
        switching.value = Switching(to = isOn)
        viewModelScope.launch {
            val result = pictures.setSendsWhenAsked(characterId, isOn)
            switching.value = Switching(problem = result.takeIf { it != PictureChange.Saved })
        }
    }

    fun retryPage() = page.retry()

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
