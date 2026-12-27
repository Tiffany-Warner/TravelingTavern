package com.tiffles.travelingtavern.ui.settings.pictures.models

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface PictureModelsUiState {
    data object Loading : PictureModelsUiState

    data object Failed : PictureModelsUiState

    /** [query]: what is typed in Search. [pickedId]: the model tapped here; null: still the profile's own. */
    data class Content(val all: List<PictureModel>, val query: String = "", val pickedId: String? = null) : PictureModelsUiState {
        private val found = query.trim().let { words ->
            all.filter { it.name.contains(words, ignoreCase = true) || it.id.contains(words, ignoreCase = true) }
        }
        val takingPortrait: List<PictureModel> = found.filter { it.takesPortrait }
        val onlyWords: List<PictureModel> = found.filterNot { it.takesPortrait }

        /** The model Save uses, when the profile has model [currentId]. Null: none, or one the service no longer has. */
        fun selected(currentId: String?): PictureModel? = all.firstOrNull { it.id == (pickedId ?: currentId) }
    }
}

/** The models of a service that make pictures. The profile editor gets the one that is picked. */
@HiltViewModel
class PictureModelsViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val pictures: PictureRepository
) : ViewModel() {

    /** Whose models these are. */
    val service: PictureService = PictureService.valueOf(checkNotNull(savedStateHandle[Routes.FullScreen.PictureModels.ARG_SERVICE]))

    private val _uiState = MutableStateFlow<PictureModelsUiState>(PictureModelsUiState.Loading)
    val uiState: StateFlow<PictureModelsUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        _uiState.value = PictureModelsUiState.Loading
        viewModelScope.launch {
            _uiState.value = pictures.loadModels(service).fold(
                onSuccess = { PictureModelsUiState.Content(it, savedStateHandle[KEY_QUERY] ?: "", savedStateHandle[KEY_PICKED]) },
                onFailure = { PictureModelsUiState.Failed }
            )
        }
    }

    fun search(query: String) {
        savedStateHandle[KEY_QUERY] = query
        update { it.copy(query = query) }
    }

    fun pick(id: String) {
        savedStateHandle[KEY_PICKED] = id
        update { it.copy(pickedId = id) }
    }

    private fun update(change: (PictureModelsUiState.Content) -> PictureModelsUiState.Content) =
        _uiState.update { if (it is PictureModelsUiState.Content) change(it) else it }

    private companion object {
        const val KEY_QUERY = "query"
        const val KEY_PICKED = "picked"
    }
}
