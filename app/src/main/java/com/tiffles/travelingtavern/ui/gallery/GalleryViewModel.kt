package com.tiffles.travelingtavern.ui.gallery

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.pictures.GalleryPicture
import com.tiffles.travelingtavern.domain.model.pictures.GalleryResult
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.GalleryRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.PhonePictureRepository
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import com.tiffles.travelingtavern.ui.chat.pictures.large.LargePictureEvent
import com.tiffles.travelingtavern.ui.chat.pictures.large.LargePictureStatus
import com.tiffles.travelingtavern.ui.chat.pictures.large.copied
import com.tiffles.travelingtavern.ui.chat.pictures.large.saved
import com.tiffles.travelingtavern.ui.components.PicturesProblem
import com.tiffles.travelingtavern.ui.components.PicturesReader
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * [name]: the character's, empty while it isn't known. [pictures]: null until they were read once. [reads]: how often that
 * worked. [isConnecting]: they are read again after a problem.
 * [open]: the picture that shows large, and [large] what its bar and dialog show. [canMakePicture]: this page came from
 * a chat that can have pictures. [hasPictureSettings]: pictures are set up, so the character has settings for them.
 */
data class GalleryUiState(
    val name: String = "",
    val pictures: List<GalleryPicture>? = null,
    val reads: Int = 0,
    val problem: PicturesProblem? = null,
    val isConnecting: Boolean = false,
    val open: GalleryPicture? = null,
    val large: LargePictureStatus = LargePictureStatus(),
    val canMakePicture: Boolean = false,
    val hasPictureSettings: Boolean = false
) {
    /** Not next to the Retry of a list that failed: a page has one filled button. */
    val showsMakePicture: Boolean get() = canMakePicture && (problem != PicturesProblem.NotLoaded || !pictures.isNullOrEmpty())
}

/** All pictures SillyTavern has of one character, and the one that shows large. */
@HiltViewModel
class GalleryViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    characters: CharacterRepository,
    settings: PictureRepository,
    page: PageRepository,
    private val gallery: GalleryRepository,
    private val phone: PhonePictureRepository
) : ViewModel() {

    val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Gallery.ARG_CHARACTER_ID])
    private val isFromChat: Boolean = savedStateHandle[Routes.FullScreen.Gallery.ARG_FROM_CHAT] ?: false

    private val state = MutableStateFlow(GalleryUiState())

    /** A list never changes what shows while a picture is deleted. */
    private val reader = PicturesReader(viewModelScope, page, isChanging = { state.value.large.isDeleting }, read = ::read)

    val uiState: StateFlow<GalleryUiState> =
        combine(state, characters.characters, settings.settings, reader.status) { now, library, pictureSettings, status ->
            now.copy(
                name = library?.find { it.id == characterId }?.name.orEmpty(),
                problem = status.problem,
                isConnecting = status.isConnecting,
                canMakePicture = isFromChat && pictureSettings?.isSupported != false,
                hasPictureSettings = pictureSettings?.isSetUp == true
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), GalleryUiState())

    private val _events = Channel<LargePictureEvent>(Channel.BUFFERED)
    val events: Flow<LargePictureEvent> = _events.receiveAsFlow()

    fun onShown() = reader.onShown()

    fun onHidden() = reader.onHidden()

    fun retry() = reader.retry()

    /** What was read before stays meanwhile, and also when it fails. */
    private suspend fun read(): PicturesProblem? = when (val result = gallery.load(characterId)) {
        is GalleryResult.Loaded -> {
            state.update { it.withPictures(result.pictures).copy(reads = it.reads + 1) }
            null
        }
        GalleryResult.NoAnswer -> PicturesProblem.NotConnected(PageError.Unreachable)
        GalleryResult.LoginRefused -> PicturesProblem.NotConnected(PageError.AuthFailed)
        GalleryResult.Failed -> PicturesProblem.NotLoaded
    }

    /** [picture] shows large now, by a tap, a swipe or an arrow. */
    fun open(picture: GalleryPicture) = state.update { now -> if (now.pictures?.contains(picture) == true) now.copy(open = picture) else now }

    fun close() = state.update { if (it.large.isDeleting) it else it.copy(open = null, large = it.large.copy(asksToDelete = false)) }

    fun save() = take(phone::saved)

    fun copy() = take(phone::copied)

    private fun take(run: suspend (path: String) -> LargePictureEvent) {
        val now = state.value
        val picture = now.open ?: return
        if (now.large.isTaking) return
        state.value = now.copy(large = now.large.copy(isTaking = true))
        viewModelScope.launch {
            val event = run(picture.path)
            state.update { it.copy(large = it.large.copy(isTaking = false)) }
            _events.trySend(event)
        }
    }

    fun askToDelete() = state.update { if (it.open == null || it.large.isDeleting) it else it.copy(large = it.large.copy(asksToDelete = true)) }

    fun keep() = state.update { if (it.large.isDeleting) it else it.copy(large = it.large.copy(asksToDelete = false)) }

    /** Deletes the picture that shows; then the next one does. */
    fun delete() {
        val now = state.value
        val picture = now.open ?: return
        if (!now.large.asksToDelete || now.large.isDeleting) return
        // A list asked for before the picture is gone may still have it.
        reader.onChangeStarts()
        state.value = now.copy(large = now.large.copy(isDeleting = true))
        viewModelScope.launch {
            val isGone = gallery.delete(picture)
            state.update { after ->
                val left = if (isGone) after.withPictures(after.pictures.orEmpty() - picture) else after
                left.copy(large = left.large.copy(asksToDelete = false, isDeleting = false))
            }
            if (!isGone) _events.trySend(LargePictureEvent.FileNotDeleted)
            reader.onChangeEnds()
        }
    }

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}

/** With [now] as its pictures. When the large one isn't among them, the next that is shows, or else the one before; its dialog goes. */
private fun GalleryUiState.withPictures(now: List<GalleryPicture>): GalleryUiState {
    if (open == null || open in now) return copy(pictures = now)
    val before = pictures.orEmpty()
    val at = before.indexOf(open)
    val nearest = before.drop(at + 1).firstOrNull { it in now } ?: before.take(at.coerceAtLeast(0)).lastOrNull { it in now }
    return copy(pictures = now, open = nearest, large = large.copy(asksToDelete = false))
}
