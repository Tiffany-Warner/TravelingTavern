package com.tiffles.travelingtavern.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A switch on the Chat display sheet. */
enum class DisplaySwitch { Line, JumpButton, ClipButton }

/**
 * The Chat display sheet. [display]: Memory Books' settings (null while loading or after [loadFailed]).
 * [waiting]: the boundary switch whose change shows once the running reply finishes. [clipTurnedOn]:
 * the Clip button was turned on here, which shows only after SillyTavern reloads. [saveFailed]:
 * the last change wasn't saved (the switch went back).
 */
data class ChatDisplayUiState(
    val open: Boolean = false,
    val display: MemoryBooksDisplay? = null,
    val loadFailed: Boolean = false,
    val saving: Boolean = false,
    val saveFailed: Boolean = false,
    val waiting: DisplaySwitch? = null,
    val clipTurnedOn: Boolean = false
)

/**
 * Chat → ⋮ → Chat display: Memory Books' line where memories end, its jump button and its Clip
 * button, saved at once in SillyTavern's settings. Memory Books draws its line and button again only
 * when a chat opens, so after a change to either the open chat is re-opened, but never during a
 * reply: it waits for the reply to finish (the page also waits for the chat's save).
 */
@HiltViewModel
class ChatDisplayViewModel @Inject constructor(
    private val memoryBooks: MemoryBooksRepository,
    private val chat: ChatSessionRepository
) : ViewModel() {

    private val state = MutableStateFlow(ChatDisplayUiState())

    /** The switch whose change still has to be shown by re-opening the chat; null when none. */
    private val reopenFor = MutableStateFlow<DisplaySwitch?>(null)
    private var reopenJob: Job? = null

    val uiState: StateFlow<ChatDisplayUiState> =
        combine(state, reopenFor, chat.generating) { current, pending, generating ->
            current.copy(waiting = pending.takeIf { generating })
        }.stateIn(viewModelScope, SharingStarted.Eagerly, ChatDisplayUiState())

    fun open() {
        state.value = ChatDisplayUiState(open = true)
        viewModelScope.launch {
            val display = memoryBooks.display().getOrNull()
            state.update { if (it.open) it.copy(display = display, loadFailed = display == null) else it }
        }
    }

    fun dismiss() {
        state.update { it.copy(open = false) }
    }

    fun set(switch: DisplaySwitch, on: Boolean) {
        val before = state.value.display ?: return
        if (state.value.saving) return
        val after = when (switch) {
            DisplaySwitch.Line -> before.copy(line = on)
            DisplaySwitch.JumpButton -> before.copy(jumpButton = on)
            DisplaySwitch.ClipButton -> before.copy(clipButton = on)
        }
        state.update { it.copy(display = after, saving = true, saveFailed = false) }
        viewModelScope.launch {
            val saved = memoryBooks.setDisplay(after).getOrNull()
            state.update {
                it.copy(
                    display = saved ?: before,
                    saving = false,
                    saveFailed = saved == null,
                    clipTurnedOn = if (saved != null && switch == DisplaySwitch.ClipButton) on && !before.clipButton else it.clipTurnedOn
                )
            }
            if (saved != null && switch != DisplaySwitch.ClipButton) reopenChat(switch)
        }
    }

    /** Re-opens the chat once no reply runs; a second change soon after makes it one re-open. */
    private fun reopenChat(switch: DisplaySwitch) {
        reopenFor.value = switch
        reopenJob?.cancel()
        reopenJob = viewModelScope.launch {
            delay(REOPEN_DEBOUNCE)
            chat.generating.first { !it }
            chat.reloadChat()
            reopenFor.value = null
        }
    }

    private companion object {
        val REOPEN_DEBOUNCE = 600.milliseconds
    }
}
