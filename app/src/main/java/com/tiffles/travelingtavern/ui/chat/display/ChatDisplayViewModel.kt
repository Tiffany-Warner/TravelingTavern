package com.tiffles.travelingtavern.ui.chat.display

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.MessageTextSize
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionsResult
import com.tiffles.travelingtavern.domain.model.memorybooks.DisplaySwitch
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import com.tiffles.travelingtavern.domain.model.memorybooks.with
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatDisplayRepository
import com.tiffles.travelingtavern.domain.repository.ExpressionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksDisplayRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.VisualNovelRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The Chat display page. [visualNovel] and [textSize]: null until the saved ones have been read. [characterName]: whose chat it was
 * opened from, empty until known. [memoryBooks]: null while Memory Books is off.
 */
data class ChatDisplayUiState(
    val visualNovel: VisualNovelSettings? = null,
    val characterName: String = "",
    val expressions: ExpressionCount = ExpressionCount.Loading,
    val textSize: MessageTextSize? = null,
    val memoryBooks: MemoryBooksDisplayState? = null
)

/** How many expression pictures the character has. */
sealed interface ExpressionCount {
    data object Loading : ExpressionCount
    data object Failed : ExpressionCount
    data class Added(val count: Int) : ExpressionCount
}

/**
 * Memory Books' part of the page. [display]: its settings (null while loading or after [loadFailed]).
 * [waiting]: the boundary switch whose change shows once the running reply finishes. [clipTurnedOn]:
 * the Clip button was turned on here, which shows only after SillyTavern reloads. [saveFailed]:
 * the last change wasn't saved (the switch went back).
 */
data class MemoryBooksDisplayState(
    val display: MemoryBooksDisplay? = null,
    val loadFailed: Boolean = false,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
    val waiting: DisplaySwitch? = null,
    val clipTurnedOn: Boolean = false
)

/**
 * Chat → ⋮ → Chat display: visual novel mode and the size of messages' text, kept on the phone, and Memory Books' line where memories
 * end, its jump button and its Clip button, saved at once in SillyTavern's settings.
 */
@HiltViewModel
class ChatDisplayViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val visualNovel: VisualNovelRepository,
    private val expressions: ExpressionRepository,
    characters: CharacterRepository,
    private val chatDisplay: ChatDisplayRepository,
    private val memoryBooksDisplay: MemoryBooksDisplayRepository,
    memoryBooks: MemoryBooksRepository
) : ViewModel() {

    val characterId: String = checkNotNull(savedState[Routes.FullScreen.ChatDisplay.ARG_CHARACTER_ID])

    private val memoryBooksState = MutableStateFlow(MemoryBooksDisplayState())
    private val expressionCount = MutableStateFlow<ExpressionCount>(ExpressionCount.Loading)
    private var counting: Job? = null

    private val memoryBooksPart = combine(memoryBooks.available, memoryBooksState, memoryBooksDisplay.waiting) { isOn, state, waiting ->
        if (isOn) state.copy(waiting = waiting) else null
    }

    val uiState: StateFlow<ChatDisplayUiState> = combine(
        visualNovel.settings, characters.characters, expressionCount, chatDisplay.textSize, memoryBooksPart
    ) { settings, library, count, size, memoryBooks ->
        ChatDisplayUiState(settings, library?.find { it.id == characterId }?.name.orEmpty(), count, size, memoryBooks)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        ChatDisplayUiState(visualNovel = visualNovel.settings.value, textSize = chatDisplay.textSize.value)
    )

    init {
        viewModelScope.launch {
            // Also after SillyTavern loaded again: Memory Books is off until it says that it's on.
            memoryBooks.available.collectLatest { isOn -> if (isOn) readMemoryBooks() }
        }
    }

    fun turnVisualNovel(on: Boolean) = visualNovel.turn(on)

    fun chooseMessages(look: MessageLook) = visualNovel.chooseMessages(look)

    fun chooseRoom(room: TextRoom) = visualNovel.chooseRoom(room)

    /** Reads how many expression pictures the character has. What was read before stays meanwhile. */
    fun countExpressions() {
        counting?.cancel()
        counting = viewModelScope.launch {
            val before = expressionCount.value
            val result = expressions.load(characterId, hadSome = before is ExpressionCount.Added && before.count > 0)
            expressionCount.value = if (result is ExpressionsResult.Loaded) ExpressionCount.Added(result.pictures.size) else ExpressionCount.Failed
        }
    }

    fun setTextSize(size: MessageTextSize) = chatDisplay.chooseTextSize(size)

    fun set(switch: DisplaySwitch, on: Boolean) {
        val before = memoryBooksState.value.display ?: return
        if (memoryBooksState.value.saving) return
        memoryBooksState.update { it.copy(display = before.with(switch, on), saving = true, saveFailed = false) }
        viewModelScope.launch {
            val saved = memoryBooksDisplay.set(before, switch, on).getOrNull()
            memoryBooksState.update {
                it.copy(
                    display = saved ?: before,
                    saving = false,
                    saveFailed = saved == null,
                    clipTurnedOn = if (saved != null && switch == DisplaySwitch.ClipButton) on && !before.clipButton else it.clipTurnedOn
                )
            }
        }
    }

    private suspend fun readMemoryBooks() {
        memoryBooksState.value = MemoryBooksDisplayState()
        val display = memoryBooksDisplay.read().getOrNull()
        memoryBooksState.update { it.copy(display = display, loadFailed = display == null) }
    }
}
