package com.tiffles.travelingtavern.ui.characters.create

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What Edit character's menu has, besides what always works. */
data class CharacterMenuItems(val hasPictures: Boolean = false)

/** Keeps out of Edit character's menu what isn't set up. */
@HiltViewModel
class CharacterMenuViewModel @Inject constructor(pictures: PictureRepository) : ViewModel() {

    val items: StateFlow<CharacterMenuItems> = pictures.settings.map { settings ->
        CharacterMenuItems(hasPictures = settings?.isSetUp == true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), CharacterMenuItems())

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
