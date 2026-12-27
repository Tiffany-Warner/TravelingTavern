package com.tiffles.travelingtavern.ui.chat.pictures.change

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.pictures.PictureCardTap
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.PictureToChange
import com.tiffles.travelingtavern.domain.repository.ChatPictureRepository
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The sheet Change it for [picture]; [text] is what the new one shows. [problem]: why it wasn't begun. */
data class ChangePictureUiState(
    val picture: PictureToChange,
    val text: String = picture.shows,
    val isStarting: Boolean = false,
    val problem: PictureStart? = null
) {
    val canMake: Boolean get() = !isStarting && text.isNotBlank()

    /** There is a picture already, which stays. */
    val isAnother: Boolean get() = picture is PictureToChange.InMessage

    /** Never shows the text. */
    override fun toString() = "ChangePictureUiState(isAnother=$isAnother)"
}

/** Another picture from an edited description: from the large view, or in place of one that wasn't made. One request per tap. */
@HiltViewModel
class ChangePictureViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val pictures: ChatPictureRepository,
    private val chats: ChatSessionRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Chat.ARG_CHARACTER_ID])

    private val state = MutableStateFlow<ChangePictureUiState?>(null)

    /** Null while the sheet is closed. */
    val uiState: StateFlow<ChangePictureUiState?> = state.asStateFlow()

    private val _begun = Channel<Unit>(Channel.BUFFERED)

    /** Another picture than the one in the large view is being made, so that view closes. */
    val begun: Flow<Unit> = _begun.receiveAsFlow()

    init {
        viewModelScope.launch {
            pictures.cardTaps.filterIsInstance<PictureCardTap.ChangeIt>().collect { tap ->
                if (tap.picture.chat.characterId == characterId) open(tap.picture)
            }
        }
        viewModelScope.launch {
            chats.chatChanges.collect { open ->
                val mine = state.value?.picture?.chat ?: return@collect
                if (open.chatFile != null && (open.characterId != mine.characterId || open.chatFile != mine.chatFile)) close()
            }
        }
    }

    fun open(picture: PictureToChange) {
        state.value = ChangePictureUiState(picture)
    }

    fun setText(text: String) = state.update { if (it == null || it.isStarting) it else it.copy(text = text) }

    /** Makes the picture. The sheet closes once it is begun; otherwise it says why not. */
    fun make() {
        val now = state.value?.takeIf { it.canMake } ?: return
        val starting = now.copy(isStarting = true, problem = null)
        state.value = starting
        viewModelScope.launch {
            val result = pictures.change(now.picture, now.text.trim())
            if (result == PictureStart.Stale) chats.reloadChat()
            // Closed meanwhile, or another chat is open.
            if (state.value != starting) return@launch
            state.value = if (result == PictureStart.Begun) null else now.copy(problem = result)
            if (result == PictureStart.Begun && now.isAnother) _begun.trySend(Unit)
        }
    }

    /** Back, a swipe or a tap outside. */
    fun close() {
        state.value = null
    }
}
