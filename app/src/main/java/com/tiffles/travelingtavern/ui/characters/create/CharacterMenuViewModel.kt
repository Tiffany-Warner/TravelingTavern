package com.tiffles.travelingtavern.ui.characters.create

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** What Edit character's menu has, besides what always works. */
data class CharacterMenuItems(val hasPictures: Boolean = false, val hasVoice: Boolean = false)

/** Keeps out of Edit character's menu what isn't set up. */
@HiltViewModel
class CharacterMenuViewModel @Inject constructor(pictures: PictureRepository, voices: VoiceRepository) : ViewModel() {

    val items: StateFlow<CharacterMenuItems> = combine(pictures.settings, voices.service) { settings, service ->
        CharacterMenuItems(hasPictures = settings?.isSetUp == true, hasVoice = service != null && service != VoiceService.None)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), CharacterMenuItems())

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
