package com.tiffles.travelingtavern.ui.chats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.chats.RecentChat
import com.tiffles.travelingtavern.domain.model.chats.ref
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatNamesRepository
import com.tiffles.travelingtavern.domain.repository.DeleteChatResult
import com.tiffles.travelingtavern.domain.repository.HiddenChatsRepository
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.usecase.chats.GetRecentChatsUseCase
import com.tiffles.travelingtavern.ui.components.dialogs.ChatLorebookChoice
import com.tiffles.travelingtavern.ui.components.dialogs.ChatLorebookChooser
import dagger.hilt.android.lifecycle.HiltViewModel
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
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ChatsUiState {
    data object Loading : ChatsUiState
    data class Error(val error: PageError) : ChatsUiState
    data object Empty : ChatsUiState
    data class Success(val chats: List<RecentChat>) : ChatsUiState
}

/**
 * The long press options and the ⋮ menu. [optionsFor] is the chat whose options sheet is open
 * ([canDelete] false while SillyTavern generates in it); [confirmDeleteFor] the chat whose
 * delete confirmation is open, [isDeleting] while SillyTavern deletes it; [renaming] the open Rename dialog.
 */
data class ChatOptionsState(
    val hasHiddenChats: Boolean = false,
    val optionsFor: RecentChat? = null,
    val canDelete: Boolean = true,
    val confirmDeleteFor: RecentChat? = null,
    val isDeleting: Boolean = false,
    val renaming: ChatRenaming? = null
)

/** The Rename dialog for [chat], with [name] as typed so far. */
data class ChatRenaming(val chat: RecentChat, val name: String)

/** One-shot messages for the snackbar. */
sealed interface ChatsEvent {
    /** [chat] was hidden; the snackbar's Undo shows it again. */
    data class ChatHidden(val chat: ChatRef) : ChatsEvent
    /** Deleting failed; [busy]: the chat's reply isn't saved yet, so it says to wait for it. */
    data class DeleteFailed(val busy: Boolean) : ChatsEvent
    /** Nothing was deleted: it is the open chat, still being read. */
    data object ChatLoading : ChatsEvent
    /** The chat is deleted, but its lorebook [name], which should go too, may still be there. */
    data class LorebookLeft(val name: String) : ChatsEvent
}

@HiltViewModel
class ChatsViewModel @Inject constructor(
    getRecentChats: GetRecentChatsUseCase,
    private val repository: CharacterRepository,
    private val hiddenChats: HiddenChatsRepository,
    private val chatNames: ChatNamesRepository,
    lorebooks: LorebookRepository
) : ViewModel() {

    private val chatList = getRecentChats().shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), replay = 1)

    val uiState: StateFlow<ChatsUiState> =
        combine(repository.pageState, chatList) { page, list ->
            when {
                page is PageState.Error -> ChatsUiState.Error(page.error)
                list == null -> ChatsUiState.Loading
                list.visible.isEmpty() -> ChatsUiState.Empty
                else -> ChatsUiState.Success(list.visible)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), ChatsUiState.Loading)

    private val dialogs = MutableStateFlow(ChatOptionsState())

    val optionsState: StateFlow<ChatOptionsState> =
        combine(dialogs, chatList, repository.generatingChat) { state, list, generating ->
            state.copy(
                hasHiddenChats = (list?.hiddenCount ?: 0) > 0,
                canDelete = state.optionsFor?.ref.let { it != null && it != generating }
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), ChatOptionsState())

    private val lorebookChooser = ChatLorebookChooser(lorebooks, viewModelScope)

    /** Whether the lorebook of the chat in the delete confirmation goes too. */
    val lorebookChoice: StateFlow<ChatLorebookChoice> = lorebookChooser.choice

    private val _events = Channel<ChatsEvent>(Channel.BUFFERED)
    val events: Flow<ChatsEvent> = _events.receiveAsFlow()

    private val _isRefreshing = MutableStateFlow(false)

    /** True while a pull-to-refresh is waiting for SillyTavern's answer. */
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    fun refresh() {
        if (_isRefreshing.value) return
        _isRefreshing.value = true
        viewModelScope.launch {
            try {
                repository.refresh()
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun retry() = repository.retry()

    /** Long press: opens the options sheet (only for chats SillyTavern reported a file for). */
    fun onChatLongPress(chat: RecentChat) {
        if (chat.ref == null) return
        dialogs.update { it.copy(optionsFor = chat) }
    }

    fun onDismissOptions() = dialogs.update { it.copy(optionsFor = null) }

    /** Rename in the options sheet: opens the dialog with the user's own name for the chat, if any. */
    fun onRename() {
        val chat = dialogs.value.optionsFor ?: return
        dialogs.update { it.copy(optionsFor = null, renaming = ChatRenaming(chat, chat.ownName.orEmpty())) }
    }

    fun onNameChange(name: String) =
        dialogs.update { it.copy(renaming = it.renaming?.copy(name = name.take(NAME_MAX_CHARS))) }

    fun onDismissRename() = dialogs.update { it.copy(renaming = null) }

    /** The dialog's Save. An empty name removes the one the chat had. */
    fun onSaveName() {
        val renaming = dialogs.value.renaming ?: return
        dialogs.update { it.copy(renaming = null) }
        viewModelScope.launch { chatNames.rename(renaming.chat, renaming.name.replace(WHITESPACE, " ").trim()) }
    }

    fun onHide() {
        val chat = dialogs.value.optionsFor?.ref ?: return
        dialogs.update { it.copy(optionsFor = null) }
        viewModelScope.launch {
            hiddenChats.hide(chat)
            _events.send(ChatsEvent.ChatHidden(chat))
        }
    }

    fun onUndoHide(chat: ChatRef) {
        viewModelScope.launch { hiddenChats.unhide(chat) }
    }

    /** Delete in the options sheet: asks first. */
    fun onDelete() {
        val chat = dialogs.value.optionsFor ?: return
        if (!optionsState.value.canDelete) return
        dialogs.update { it.copy(optionsFor = null, confirmDeleteFor = chat) }
        lorebookChooser.open(chat.ref)
    }

    fun onDeleteLorebookChange(isChecked: Boolean) = lorebookChooser.onCheckedChange(isChecked)

    fun onDismissDelete() {
        if (dialogs.value.isDeleting) return
        dialogs.update { it.copy(confirmDeleteFor = null) }
    }

    /**
     * The confirmation's Delete: SillyTavern deletes the chat, then its lorebook if the user chose that. When the
     * chat can't be deleted, its row and the lorebook stay and a snackbar says so.
     */
    fun onConfirmDelete() {
        val state = dialogs.value
        val row = state.confirmDeleteFor ?: return
        val chat = row.ref ?: return
        if (state.isDeleting) return
        val lorebook = lorebookChooser.chosen()
        dialogs.update { it.copy(isDeleting = true) }
        viewModelScope.launch {
            val result = repository.deleteChat(chat)
            when (result) {
                DeleteChatResult.Deleted -> {
                    hiddenChats.unhide(chat)
                    chatNames.rename(row, "")
                }
                DeleteChatResult.ChatLoading -> _events.send(ChatsEvent.ChatLoading)
                DeleteChatResult.Busy -> _events.send(ChatsEvent.DeleteFailed(busy = true))
                DeleteChatResult.Failed -> _events.send(ChatsEvent.DeleteFailed(busy = false))
            }
            dialogs.update { it.copy(confirmDeleteFor = null, isDeleting = false) }
            if (result != DeleteChatResult.Deleted || lorebook == null) return@launch
            if (!lorebookChooser.delete(lorebook)) _events.send(ChatsEvent.LorebookLeft(lorebook))
        }
    }

    /** ⋮ → Show hidden chats. */
    fun onShowHiddenChats() {
        viewModelScope.launch { hiddenChats.showAll() }
    }

    private companion object {
        val STOP_TIMEOUT = 5.seconds
        const val NAME_MAX_CHARS = 100
        val WHITESPACE = Regex("\\s+")
    }
}
