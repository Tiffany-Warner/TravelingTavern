package com.tiffles.travelingtavern.ui.chat.display

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.appearance.MessageTextSize
import com.tiffles.travelingtavern.domain.model.memorybooks.DisplaySwitch
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import com.tiffles.travelingtavern.domain.model.memorybooks.with
import com.tiffles.travelingtavern.domain.repository.ChatDisplayRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksDisplayRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The Chat display page. [textSize]: null until the saved one has been read. [memoryBooks]: null while Memory
 * Books is off.
 */
data class ChatDisplayUiState(
    val textSize: MessageTextSize? = null,
    val memoryBooks: MemoryBooksDisplayState? = null
)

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
 * Chat → ⋮ → Chat display: the size of messages' text, kept on the phone, and Memory Books' line where memories
 * end, its jump button and its Clip button, saved at once in SillyTavern's settings.
 */
@HiltViewModel
class ChatDisplayViewModel @Inject constructor(
    private val chatDisplay: ChatDisplayRepository,
    private val memoryBooksDisplay: MemoryBooksDisplayRepository,
    memoryBooks: MemoryBooksRepository
) : ViewModel() {

    private val memoryBooksState = MutableStateFlow(MemoryBooksDisplayState())

    val uiState: StateFlow<ChatDisplayUiState> =
        combine(chatDisplay.textSize, memoryBooks.available, memoryBooksState, memoryBooksDisplay.waiting) { size, isOn, state, waiting ->
            ChatDisplayUiState(textSize = size, memoryBooks = if (isOn) state.copy(waiting = waiting) else null)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, ChatDisplayUiState(textSize = chatDisplay.textSize.value))

    init {
        viewModelScope.launch {
            // Also after SillyTavern loaded again: Memory Books is off until it says that it's on.
            memoryBooks.available.collectLatest { isOn -> if (isOn) readMemoryBooks() }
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
