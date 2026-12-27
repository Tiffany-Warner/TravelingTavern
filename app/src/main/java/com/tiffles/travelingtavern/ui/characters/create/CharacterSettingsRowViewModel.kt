package com.tiffles.travelingtavern.ui.characters.create

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** Whether the character on the form has settings of their own to open: only once pictures are set up. */
@HiltViewModel
class CharacterSettingsRowViewModel @Inject constructor(pictures: PictureRepository) : ViewModel() {

    val isShown: StateFlow<Boolean> = pictures.settings.map { it?.isSetUp == true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), pictures.settings.value?.isSetUp == true)

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
