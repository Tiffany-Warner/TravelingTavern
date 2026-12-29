package com.tiffles.travelingtavern.ui.characters.create

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import com.tiffles.travelingtavern.ui.characters.list.CharactersEvent
import com.tiffles.travelingtavern.ui.characters.list.toDeleteEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What Edit character's menu has, besides what always works. [canDelete] is false while a reply generates. */
data class CharacterMenuItems(val hasPictures: Boolean = false, val canDelete: Boolean = true)

/** The confirmation for deleting the character [id], called [name]; [isDeleting] while SillyTavern deletes it. */
data class CharacterToDelete(val id: String, val name: String, val isDeleting: Boolean = false)

/** One-shot, after the confirmation's Delete. */
sealed interface CharacterMenuEvent {
    data object Deleted : CharacterMenuEvent
    data class DeleteFailed(val reason: CharactersEvent) : CharacterMenuEvent
}

/** Keeps out of Edit character's menu what isn't set up, and deletes the character from there. */
@HiltViewModel
class CharacterMenuViewModel @Inject constructor(
    pictures: PictureRepository,
    private val characters: CharacterRepository
) : ViewModel() {

    val items: StateFlow<CharacterMenuItems> = combine(pictures.settings, characters.generatingChat) { settings, generating ->
        CharacterMenuItems(hasPictures = settings?.isSetUp == true, canDelete = generating == null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), CharacterMenuItems())

    private val _toDelete = MutableStateFlow<CharacterToDelete?>(null)

    /** Not null while the confirmation is open. */
    val toDelete: StateFlow<CharacterToDelete?> = _toDelete.asStateFlow()

    private val _events = Channel<CharacterMenuEvent>(Channel.BUFFERED)
    val events: Flow<CharacterMenuEvent> = _events.receiveAsFlow()

    /** Delete character in the menu: always asks first. */
    fun onDelete(id: String, name: String) {
        if (_toDelete.value == null && items.value.canDelete) _toDelete.value = CharacterToDelete(id, name)
    }

    fun onDismissDelete() {
        if (_toDelete.value?.isDeleting != true) _toDelete.value = null
    }

    /** The confirmation's Delete: SillyTavern deletes the character and its chats. */
    fun onConfirmDelete() {
        val character = _toDelete.value ?: return
        if (character.isDeleting || !items.value.canDelete) return
        _toDelete.value = character.copy(isDeleting = true)
        viewModelScope.launch {
            characters.deleteCharacter(character.id).fold(
                onSuccess = { _events.send(CharacterMenuEvent.Deleted) },
                onFailure = { error -> error.toDeleteEvent(character.name)?.let { _events.send(CharacterMenuEvent.DeleteFailed(it)) } }
            )
            _toDelete.value = null
        }
    }

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
