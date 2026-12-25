package com.tiffles.travelingtavern.ui.characters.create

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** Edit character's Voice row. */
sealed interface CharacterVoiceRow {
    /** Characters have no voices, or the character doesn't exist yet. */
    data object Hidden : CharacterVoiceRow

    data object SameAsEveryone : CharacterVoiceRow

    /** The character has their own [voice]; null while it isn't known which one that is. */
    data class Own(val voice: Voice?) : CharacterVoiceRow
}

/** Which voice the character on the form has. Apart from the form: the voice list saves it by itself. */
@HiltViewModel
class CharacterVoiceViewModel @Inject constructor(private val voices: VoiceRepository) : ViewModel() {

    private val characterId = MutableStateFlow<String?>(null)

    val row: StateFlow<CharacterVoiceRow> =
        combine(characterId, voices.service, voices.voices, voices.choices) { id, service, known, choices ->
            when {
                id == null || service == null || service == VoiceService.None -> CharacterVoiceRow.Hidden
                known == null && id in choices.characters -> CharacterVoiceRow.Own(null)
                else -> known?.ownVoice(id, choices)?.let { CharacterVoiceRow.Own(it) } ?: CharacterVoiceRow.SameAsEveryone
            }
        }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), CharacterVoiceRow.Hidden)

    init {
        viewModelScope.launch {
            voices.service.filter { it != null && it != VoiceService.None }.first()
            if (voices.voices.value == null) voices.loadVoices()
        }
    }

    /** The character on the form; null while it is a new one. */
    fun onCharacter(id: String?) {
        characterId.value = id
    }

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
