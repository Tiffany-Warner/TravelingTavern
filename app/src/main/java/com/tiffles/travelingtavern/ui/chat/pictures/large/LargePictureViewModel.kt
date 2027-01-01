package com.tiffles.travelingtavern.ui.chat.pictures.large

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.chats.ChatActionResult
import com.tiffles.travelingtavern.domain.model.chats.MessageAction
import com.tiffles.travelingtavern.domain.model.pictures.OpenPicture
import com.tiffles.travelingtavern.domain.model.pictures.PictureRemoval
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.repository.ChatPictureRepository
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.PhonePictureRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The large view of [picture]. [isTaking]: it is being saved to the phone or copied. [isHiding]: it is being hidden from the AI, or shown to it. */
data class LargePictureUiState(
    val picture: OpenPicture,
    val isTaking: Boolean = false,
    val isHiding: Boolean = false,
    val asksToDelete: Boolean = false,
    val isDeleting: Boolean = false
)

/** One-shot things for the large view to say or do. */
sealed interface LargePictureEvent {
    data object Saved : LargePictureEvent
    data object NotSaved : LargePictureEvent
    data object Copied : LargePictureEvent
    data object NotCopied : LargePictureEvent
    data class NotDeleted(val why: PictureStart) : LargePictureEvent

    /** Hide from AI or Show to AI didn't work. */
    data class NotHidden(val why: PictureStart) : LargePictureEvent

    /** In the gallery, where a picture is only a file. */
    data object FileNotDeleted : LargePictureEvent

    /** Its last picture is deleted. */
    data object Gone : LargePictureEvent
}

/** Saves the picture at [path] with the phone's photos, and what to say then. */
internal suspend fun PhonePictureRepository.saved(path: String): LargePictureEvent =
    if (savePhoto(path)) LargePictureEvent.Saved else LargePictureEvent.NotSaved

/** Copies the picture at [path], and what to say then. */
internal suspend fun PhonePictureRepository.copied(path: String): LargePictureEvent =
    if (copy(path)) LargePictureEvent.Copied else LargePictureEvent.NotCopied

/** The picture the user tapped in Chat, shown large. It belongs to the chat's screen, which hears the tap. */
@HiltViewModel
class LargePictureViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val pictures: ChatPictureRepository,
    private val phone: PhonePictureRepository,
    private val chats: ChatSessionRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Chat.ARG_CHARACTER_ID])

    /** Taps on pictures in this screen's chat. */
    val taps: Flow<OpenPicture> = pictures.opened.filter { it.chat.characterId == characterId }

    private val state = MutableStateFlow<LargePictureUiState?>(null)

    /** Null when no picture was tapped, as after Android closed the app. */
    val uiState: StateFlow<LargePictureUiState?> = state.asStateFlow()

    private val _events = Channel<LargePictureEvent>(Channel.BUFFERED)
    val events: Flow<LargePictureEvent> = _events.receiveAsFlow()

    fun open(picture: OpenPicture) {
        // What was still to be said is about another picture.
        while (_events.tryReceive().isSuccess) Unit
        state.value = LargePictureUiState(picture)
    }

    fun previous() = goTo { it.index - 1 }

    fun next() = goTo { it.index + 1 }

    /** The message in the chat follows, and so does what the chat's AI reads. */
    private fun goTo(index: (OpenPicture) -> Int) {
        val now = state.value?.takeUnless { it.isDeleting } ?: return
        val picture = now.picture.copy(index = index(now.picture))
        if (picture.index !in picture.pictures.indices) return
        state.value = now.copy(picture = picture)
        viewModelScope.launch { pictures.show(picture) }
    }

    fun save() = take(phone::saved)

    fun copy() = take(phone::copied)

    private fun take(run: suspend (path: String) -> LargePictureEvent) {
        val now = state.value ?: return
        if (now.isTaking) return
        state.value = now.copy(isTaking = true)
        viewModelScope.launch {
            val event = run(now.picture.shown.path)
            state.update { it?.copy(isTaking = false) }
            _events.trySend(event)
        }
    }

    /** Hides the picture's message from the chat's AI, or shows it again, as the message's own action does. */
    fun toggleHidden() {
        val now = state.value ?: return
        if (now.isHiding || now.isDeleting) return
        val picture = now.picture
        val action = if (picture.isHidden) MessageAction.Show else MessageAction.Hide
        state.value = now.copy(isHiding = true)
        viewModelScope.launch {
            val refusal = chats.runAction(picture.messageId, picture.sendDate, action, characterId).refusal()
            state.update { current ->
                // Another picture can have been opened meanwhile.
                if (current == null || !current.picture.isSameMessage(picture)) return@update current
                val shown = if (refusal == null) current.picture.copy(isHidden = !picture.isHidden) else current.picture
                current.copy(picture = shown, isHiding = false)
            }
            if (refusal != null) _events.trySend(LargePictureEvent.NotHidden(refusal))
            if (refusal == PictureStart.Stale) chats.reloadChat()
        }
    }

    private fun OpenPicture.isSameMessage(other: OpenPicture) = chat == other.chat && sendDate == other.sendDate

    /** Null when it was done. */
    private fun ChatActionResult.refusal(): PictureStart? = when (this) {
        is ChatActionResult.Done -> null
        ChatActionResult.Stale -> PictureStart.Stale
        ChatActionResult.Busy -> PictureStart.Busy
        ChatActionResult.Loading -> PictureStart.ChatLoading
        ChatActionResult.NotLoaded -> PictureStart.ChatNotLoaded
        ChatActionResult.Unsaved, ChatActionResult.OldChatLeft, ChatActionResult.NotConnected, ChatActionResult.Failed, ChatActionResult.NotSent, ChatActionResult.TimedOut -> PictureStart.Failed
    }

    fun askToDelete() = state.update { it?.copy(asksToDelete = true) }

    fun keep() = state.update { if (it?.isDeleting == true) it else it?.copy(asksToDelete = false) }

    /** Deletes the picture that shows. The view stays while its message has others. */
    fun delete() {
        val now = state.value ?: return
        if (!now.asksToDelete || now.isDeleting) return
        state.value = now.copy(isDeleting = true)
        viewModelScope.launch {
            val result = pictures.delete(now.picture)
            val left = (result as? PictureRemoval.Done)?.left
            state.update { it?.copy(picture = left ?: it.picture, asksToDelete = false, isDeleting = false) }
            when {
                result is PictureRemoval.NotDone -> {
                    _events.trySend(LargePictureEvent.NotDeleted(result.why))
                    if (result.why == PictureStart.Stale) chats.reloadChat()
                }
                left == null -> _events.trySend(LargePictureEvent.Gone)
            }
        }
    }
}
