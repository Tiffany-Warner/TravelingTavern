package com.tiffles.travelingtavern.ui.characters.pictures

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
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the app does about pictures of one character, by [name]. [isSetUp]: there is a picture profile. [sendsWhenAsked]: they offer a picture when the user asks for one.
 * [looks]: what never changes about how they look. [error]: SillyTavern's page didn't load. [problem]: why the
 * switch wasn't saved.
 */
data class CharacterPicturesUiState(
    val name: String = "",
    val isLoading: Boolean = true,
    val error: PageError? = null,
    val isSetUp: Boolean = false,
    val sendsWhenAsked: Boolean = false,
    val looks: String = "",
    val isSaving: Boolean = false,
    val problem: PictureChange? = null
)

/** Pictures of a character, opened from Edit character. The switch is saved at the tap; Looks saves its own. */
@HiltViewModel
class CharacterPicturesViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val characters: CharacterRepository,
    private val pictures: PictureRepository,
    private val page: PageRepository
) : ViewModel() {

    val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.CharacterPictures.ARG_CHARACTER_ID])

    private data class Switching(val to: Boolean? = null, val problem: PictureChange? = null)

    private val switching = MutableStateFlow(Switching())

    val uiState: StateFlow<CharacterPicturesUiState> =
        combine(characters.characters, page.pageState, pictures.settings, switching) { all, state, settings, switching ->
            CharacterPicturesUiState(
                name = all?.find { it.id == characterId }?.name.orEmpty(),
                isLoading = settings == null,
                error = (state as? PageState.Error)?.error,
                isSetUp = settings?.isSetUp == true,
                sendsWhenAsked = switching.to ?: (characterId in settings?.sendWhenAsked.orEmpty()),
                looks = settings?.looks?.get(characterId).orEmpty(),
                isSaving = switching.to != null,
                problem = switching.problem
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), CharacterPicturesUiState())

    fun setSendsWhenAsked(isOn: Boolean) {
        if (switching.value.to != null) return
        switching.value = Switching(to = isOn)
        viewModelScope.launch {
            val result = pictures.setSendsWhenAsked(characterId, isOn)
            switching.value = Switching(problem = result.takeIf { it != PictureChange.Saved })
        }
    }

    /** What went wrong before is no news when Chat's sheet opens again. */
    fun forgetProblem() = switching.update { it.copy(problem = null) }

    fun retryPage() = page.retry()

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
