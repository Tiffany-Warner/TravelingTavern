package com.tiffles.travelingtavern.ui.chat.display.background

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackground
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackgroundResult
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatBackgroundRepository
import com.tiffles.travelingtavern.domain.repository.PortraitRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Why the last thing asked for in the sheet didn't happen. */
enum class ChatBackgroundProblem { Unreadable, NotSaved, NotRemoved }

/** The picture on the crop screen. [edited]: the background it is, when only another part of it is chosen; null for a new picture. */
data class BackgroundCrop(val uri: String, val edited: ChatBackground? = null)

/**
 * A character's background on Chat display. [background]: null without one. [portraitUrl]: the character's own picture, null while they have
 * none. [isRemoving]: the question before it is deleted is open. [isWorking]: a picture is being saved or deleted.
 */
data class ChatBackgroundUiState(
    val characterName: String = "",
    val background: ChatBackground? = null,
    val portraitUrl: String? = null,
    val isSheetOpen: Boolean = false,
    val crop: BackgroundCrop? = null,
    val isRemoving: Boolean = false,
    val isWorking: Boolean = false,
    val problem: ChatBackgroundProblem? = null
)

/** The picture behind one character's chats: chosen, cut to the screen's shape, changed and removed. Kept on this phone only. */
@HiltViewModel
class ChatBackgroundViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repository: ChatBackgroundRepository,
    characters: CharacterRepository,
    private val portraits: PortraitRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedState[Routes.FullScreen.ChatDisplay.ARG_CHARACTER_ID])

    private val own = MutableStateFlow(ChatBackgroundUiState())
    private val character = characters.characters.map { library -> library?.find { it.id == characterId } }

    val uiState: StateFlow<ChatBackgroundUiState> = combine(own, character, repository.backgrounds) { own, character, backgrounds ->
        own.copy(characterName = character?.name.orEmpty(), background = backgrounds?.get(characterId))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ChatBackgroundUiState(background = repository.backgrounds.value?.get(characterId)))

    init {
        viewModelScope.launch {
            // SillyTavern's question mark for a character without a picture isn't offered.
            character.map { it?.portraitUrl }.distinctUntilChanged().collectLatest { url ->
                val portrait = url?.takeIf { portraits.isPlaceholder(it) != true }
                own.update { it.copy(portraitUrl = portrait) }
            }
        }
    }

    fun open() = own.update { it.copy(isSheetOpen = true, problem = null) }

    fun close() = own.update { it.copy(isSheetOpen = false, problem = null) }

    /** A picture was chosen from the phone. */
    fun onPicked(uri: String) = own.update { if (it.isWorking) it else it.copy(crop = BackgroundCrop(uri), problem = null) }

    fun usePortrait() {
        own.value.portraitUrl?.let(::onPicked)
    }

    /** Another part of the picture that is there. */
    fun edit() {
        val background = uiState.value.background ?: return
        own.update { if (it.isWorking) it else it.copy(crop = BackgroundCrop(background.originalUri, edited = background), problem = null) }
    }

    fun cancelCrop() = own.update { it.copy(crop = null) }

    fun onCropped(crop: PhotoCrop) {
        val picked = own.value.crop ?: return
        own.update { it.copy(crop = null) }
        work {
            val result = if (picked.edited != null) repository.recrop(characterId, crop) else repository.set(characterId, picked.uri, crop)
            when (result) {
                ChatBackgroundResult.Saved -> null
                ChatBackgroundResult.Unreadable -> ChatBackgroundProblem.Unreadable
                ChatBackgroundResult.NotSaved -> ChatBackgroundProblem.NotSaved
            }
        }
    }

    fun askToRemove() = own.update { if (it.isWorking) it else it.copy(isRemoving = true, problem = null) }

    fun cancelRemove() = own.update { it.copy(isRemoving = false) }

    fun remove() {
        own.update { it.copy(isRemoving = false) }
        work { if (repository.remove(characterId)) null else ChatBackgroundProblem.NotRemoved }
    }

    /** Goes on when the page is left meanwhile. The sheet shows what went wrong, also when it was closed. */
    private fun work(what: suspend () -> ChatBackgroundProblem?) {
        if (own.value.isWorking) return
        own.update { it.copy(isWorking = true, problem = null) }
        viewModelScope.launch {
            withContext(NonCancellable) {
                val problem = what()
                own.update { it.copy(isWorking = false, problem = problem, isSheetOpen = it.isSheetOpen || problem != null) }
            }
        }
    }
}
