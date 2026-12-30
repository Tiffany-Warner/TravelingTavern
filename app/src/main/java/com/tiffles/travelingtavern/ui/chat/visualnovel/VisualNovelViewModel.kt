package com.tiffles.travelingtavern.ui.chat.visualnovel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackground
import com.tiffles.travelingtavern.domain.model.appearance.Rgb
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import com.tiffles.travelingtavern.domain.model.characters.CharacterChanges
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionsResult
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatBackgroundRepository
import com.tiffles.travelingtavern.domain.repository.ExpressionRepository
import com.tiffles.travelingtavern.domain.repository.PortraitRepository
import com.tiffles.travelingtavern.domain.repository.VisualNovelRepository
import com.tiffles.travelingtavern.domain.usecase.expressions.ShowExpressionUseCase
import com.tiffles.travelingtavern.domain.usecase.expressions.ShownExpression
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What is open over the chat because of the mode. */
enum class VisualNovelSheet {
    /** What the mode is; the character has a portrait. */
    Intro,

    /** The same for a character without a portrait. */
    IntroWithoutPortrait,

    /** Where the portrait comes from. */
    Sources
}

/**
 * Visual novel mode in [characterId]'s chat. [settings]: null until they have been read. [shownPortraitUrl]: the portrait behind the
 * chat: the last one that could be loaded, so a new one takes its place only once it is there. [expression]: the picture for the
 * newest reply's emotion, in the portrait's place. [background]: the user's own picture behind the chat while the mode is off, null for none.
 * [tint]: the portrait's color, null until known. [crop]: the picked picture on the crop screen. [isWaiting]: a reply is written, so the character can't be saved.
 */
data class VisualNovelUiState(
    val characterId: String = "",
    val settings: VisualNovelSettings? = null,
    val name: String = "",
    val shownPortraitUrl: String? = null,
    val expression: ShownExpression = ShownExpression(),
    val tint: Rgb? = null,
    val sheet: VisualNovelSheet? = null,
    val crop: String? = null,
    val isWaiting: Boolean = false,
    val background: ChatBackground? = null
)

/** The mode's switch in Chat's top bar, the character's portrait, and the sheet that explains the mode once per phone. */
@HiltViewModel
class VisualNovelViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val characters: CharacterRepository,
    private val repository: VisualNovelRepository,
    private val portraits: PortraitRepository,
    private val expressions: ExpressionRepository,
    showExpression: ShowExpressionUseCase,
    backgrounds: ChatBackgroundRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedState[Routes.FullScreen.Chat.ARG_CHARACTER_ID])

    private data class Own(
        /** The portrait that could be loaded last: its address and its color. */
        val portrait: Pair<String, Rgb>? = null,
        val hasFailed: Boolean = false,
        val sheet: VisualNovelSheet? = null,
        val crop: String? = null,
        val isSaving: Boolean = false
    )

    private val own = MutableStateFlow(Own())

    private val isChatShown = MutableStateFlow(false)

    private val expression: Flow<ShownExpression> =
        showExpression(characterId, isOn = repository.settings.map { it?.isOn == true }, isShown = isChatShown).onStart { emit(ShownExpression()) }

    private val looks = combine(repository.settings, backgrounds.backgrounds) { settings, all -> settings to all?.get(characterId) }

    val uiState: StateFlow<VisualNovelUiState> =
        combine(looks, characters.characters, characters.generatingChat, own, expression) { (settings, background), library, writing, own, expression ->
            val character = library?.find { it.id == characterId }
            VisualNovelUiState(
                characterId = characterId,
                settings = settings,
                name = character?.name.orEmpty(),
                // The address changes with each save of the card, mostly with the same picture.
                shownPortraitUrl = own.portrait?.first ?: character?.portraitUrl.takeIf { own.hasFailed },
                expression = expression,
                tint = own.portrait?.second,
                sheet = own.sheet,
                crop = own.crop,
                isWaiting = writing != null,
                background = background
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            VisualNovelUiState(characterId, repository.settings.value, background = backgrounds.backgrounds.value?.get(characterId))
        )

    private val _saveFailed = Channel<Unit>(Channel.BUFFERED)

    /** The picked portrait wasn't saved, or SillyTavern didn't say so. */
    val saveFailed: Flow<Unit> = _saveFailed.receiveAsFlow()

    /** The portrait's newest address. */
    private val portraitUrl: Flow<String?> = characters.characters.map { library -> library?.find { it.id == characterId }?.portraitUrl }

    private var intro: Job? = null

    /** Counts up to have a portrait that couldn't be loaded asked for again. */
    private val attempt = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            // One at a time: a newer address ends the older one's.
            combine(portraitUrl, repository.settings.map { it?.isOn == true }, attempt) { url, isOn, attempt -> url.takeIf { isOn } to attempt }
                .distinctUntilChanged()
                .collectLatest { (url, _) -> if (url != null) loadPortrait(url) }
        }
    }

    private suspend fun loadPortrait(url: String) {
        if (own.value.portrait?.first == url) return
        val tint = portraits.tint(url)
        own.update { if (tint == null) it.copy(hasFailed = true) else it.copy(portrait = url to tint, hasFailed = false) }
    }

    /** The chat itself is on view, not another screen, or it no longer is. */
    fun onChatShown(shown: Boolean) {
        isChatShown.value = shown
        if (!shown) intro?.cancel()
        // A portrait that couldn't be loaded before may load now, as the picture itself is asked for again.
        if (shown && own.value.hasFailed) attempt.update { it + 1 }
    }

    /** A tap on the smiley. */
    fun toggle() {
        val isOn = repository.settings.value?.isOn ?: return
        repository.toggle()
        intro?.cancel()
        if (!isOn) intro = viewModelScope.launch { explainOnce() }
    }

    /**
     * The sheet, for a character without expression pictures, the first time on this phone. When something it depends on can't be
     * read, it doesn't come now and may come at a later tap; it is remembered as shown before it shows, so it never comes twice.
     */
    private suspend fun explainOnce() {
        if (repository.isIntroSeen() != false) return
        val pictures = withTimeoutOrNull(READ_LIMIT) { expressions.load(characterId, hadSome = false) } as? ExpressionsResult.Loaded ?: return
        if (pictures.pictures.isNotEmpty()) return
        val url = portraitUrl.first() ?: return
        val hasNoPortrait = withTimeoutOrNull(READ_LIMIT) {
            // The portrait is on its way for the picture already.
            own.first { it.portrait?.first == url || it.hasFailed }
            portraits.isPlaceholder(url)
        } ?: return
        if (!isChatShown.value || repository.settings.value?.isOn != true) return
        if (!repository.saveIntroSeen()) return
        own.update { it.copy(sheet = if (hasNoPortrait) VisualNovelSheet.IntroWithoutPortrait else VisualNovelSheet.Intro) }
    }

    fun closeSheet() = own.update { it.copy(sheet = null) }

    fun choosePicture() = own.update { it.copy(sheet = VisualNovelSheet.Sources) }

    fun onPicked(uri: String) = own.update { it.copy(sheet = null, crop = uri) }

    fun cancelCrop() = own.update { it.copy(crop = null) }

    /** Saves the picked picture as the character's portrait, as Edit character does: also when the chat is left meanwhile. */
    fun onCropped(crop: PhotoCrop) {
        val uri = own.value.crop ?: return
        if (own.value.isSaving) return
        if (uiState.value.isWaiting) {
            _saveFailed.trySend(Unit)
            return
        }
        own.update { it.copy(crop = null, isSaving = true) }
        viewModelScope.launch {
            withContext(NonCancellable) {
                val saved = characters.updateCharacter(characterId, CharacterChanges(pictureUri = uri, pictureCrop = crop))
                own.update { it.copy(isSaving = false) }
                if (saved.isFailure) _saveFailed.trySend(Unit)
            }
        }
    }

    private companion object {
        val READ_LIMIT = 5.seconds
    }
}
