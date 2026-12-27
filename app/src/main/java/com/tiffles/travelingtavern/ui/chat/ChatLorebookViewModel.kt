package com.tiffles.travelingtavern.ui.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.LorebookException
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebooksUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Why a lorebook in the chat sheet is already in this chat without being its chat lorebook. */
enum class ChatLorebookNote { None, Character, Global }

/** One lorebook the chat sheet offers, with its note. */
data class ChatLorebookOption(val card: LorebookCard, val note: ChatLorebookNote)

/** A change waiting for its confirmation. */
sealed interface ChatLorebookConfirm {
    /** [old] is the chat's lorebook now; [memoryBooks]: Memory Books saves into the chat's lorebook. */
    data class Replace(val old: String, val new: String, val memoryBooks: Boolean) : ChatLorebookConfirm

    data class Remove(val name: String) : ChatLorebookConfirm
}

/** What went wrong, shown inside the sheet. */
enum class ChatLorebookError {
    /** Reading the chat's lorebook failed. */
    LoadFailed,

    /** SillyTavern didn't save the change. */
    Failed,

    /** A reply is generating or not saved yet. */
    Busy,

    /** The chat is still being read. */
    ChatLoading,

    /** The page has another chat open now. */
    NotOpen
}

/**
 * The chat's lorebook sheet. [current] is the chat's lorebook (null for none), [characterName]
 * the chat's character, for the notes; [options] every other lorebook. [savingName] is the row a
 * change is saving for: the picked book, or the current one while it is removed.
 */
data class ChatLorebookUiState(
    val isOpen: Boolean = false,
    val isLoading: Boolean = false,
    val current: LorebookCard? = null,
    val memoryBooks: Boolean = false,
    val characterName: String = "",
    val options: List<ChatLorebookOption> = emptyList(),
    val confirm: ChatLorebookConfirm? = null,
    val savingName: String? = null,
    val error: ChatLorebookError? = null
) {
    val isSaving: Boolean get() = savingName != null
}

/**
 * The one lorebook tied to the open chat (saved in the chat file's metadata by SillyTavern), read
 * when the sheet opens. Picking a book sets it at once when the chat has none; replacing and
 * removing ask first. Closing the sheet while a change saves lets the save run to its end; the
 * sheet opened again reads the chat's lorebook once it has. Its own ViewModel so Chat's stays
 * about the chat itself.
 */
@HiltViewModel
class ChatLorebookViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    getLorebooks: GetLorebooksUseCase,
    characters: CharacterRepository,
    private val repository: LorebookRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Chat.ARG_CHARACTER_ID])

    private val sheet = MutableStateFlow(SheetState())

    /** Main thread only. The chat file the open sheet acts on. */
    private var chatFile: String? = null
    private var loadJob: Job? = null
    private var writeJob: Job? = null

    /** Main thread only. Bumped on every open and close, so a save's result reaches only the sheet that asked for it. */
    private var session = 0

    val uiState: StateFlow<ChatLorebookUiState> =
        combine(sheet, getLorebooks(), characters.characters) { state, cards, library ->
            val name = library?.find { it.id == characterId }?.name.orEmpty()
            state.toUiState(cards.orEmpty(), name)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), ChatLorebookUiState())

    /** Opens the sheet for chat [file] and reads its lorebook. */
    fun open(file: String?) {
        loadJob?.cancel()
        session++
        chatFile = file
        if (file == null) {
            // The chat's file isn't known yet (it is still opening): nothing to read or change.
            sheet.value = SheetState(isOpen = true, error = ChatLorebookError.LoadFailed)
            return
        }
        sheet.value = SheetState(isOpen = true, isLoading = true)
        loadJob = viewModelScope.launch {
            // A save from before the sheet closed may still run: read once it has ended.
            writeJob?.join()
            repository.chatLorebook(characterId, file)
                .onSuccess { book ->
                    sheet.update { it.copy(isLoading = false, isLoaded = true, current = book.name, memoryBooks = book.memoryBooksSavesHere) }
                }
                .onFailure { error ->
                    val reason = if (error.failure() == LorebookFailure.NotFound) ChatLorebookError.NotOpen else ChatLorebookError.LoadFailed
                    sheet.update { it.copy(isLoading = false, error = reason) }
                }
        }
    }

    /** Closes the sheet; a change being saved is neither cancelled nor undone. [onSettled]: called once it has ended. */
    fun dismiss(onSettled: () -> Unit = {}) {
        loadJob?.cancel()
        session++
        sheet.value = SheetState()
        viewModelScope.launch {
            writeJob?.join()
            onSettled()
        }
    }

    /** Sets [name] at once when the chat has no lorebook; otherwise asks before replacing. */
    fun pick(name: String) {
        val state = sheet.value
        if (!state.isLoaded || state.isSaving || name == state.current) return
        val current = state.current
        if (current == null) write(name, row = name)
        else sheet.update { it.copy(confirm = ChatLorebookConfirm.Replace(current, name, state.memoryBooks)) }
    }

    /** Asks before removing the chat's lorebook. */
    fun requestRemove() {
        val state = sheet.value
        val current = state.current ?: return
        if (!state.isLoaded || state.isSaving) return
        sheet.update { it.copy(confirm = ChatLorebookConfirm.Remove(current)) }
    }

    fun cancelConfirm() {
        sheet.update { it.copy(confirm = null) }
    }

    fun confirm() {
        when (val confirm = sheet.value.confirm) {
            is ChatLorebookConfirm.Replace -> write(confirm.new, row = confirm.new)
            is ChatLorebookConfirm.Remove -> write(null, row = confirm.name)
            null -> Unit
        }
    }

    /**
     * Saves [name] (null removes) as the chat's lorebook, showing Saving on [row]; a failure keeps
     * the old one and says why.
     */
    private fun write(name: String?, row: String) {
        val file = chatFile ?: return
        val started = session
        sheet.update { it.copy(confirm = null, saving = row, error = null) }
        writeJob = viewModelScope.launch {
            val result = repository.setChatLorebook(characterId, file, name)
            if (session != started) return@launch
            result
                .onSuccess { sheet.update { it.copy(saving = null, current = name) } }
                .onFailure { error ->
                    val reason = when (error.failure()) {
                        LorebookFailure.Busy -> ChatLorebookError.Busy
                        LorebookFailure.ChatLoading -> ChatLorebookError.ChatLoading
                        LorebookFailure.NotFound -> ChatLorebookError.NotOpen
                        else -> ChatLorebookError.Failed
                    }
                    sheet.update { it.copy(saving = null, error = reason) }
                }
        }
    }

    private fun SheetState.toUiState(cards: List<LorebookCard>, characterName: String): ChatLorebookUiState {
        val currentCard = current?.let { name ->
            cards.find { it.lorebook.name == name } ?: LorebookCard(Lorebook(name, null, false, emptyList(), emptyList()), emptyList())
        }
        val options = cards.filter { it.lorebook.name != current }.map { ChatLorebookOption(it, it.lorebook.note()) }
        return ChatLorebookUiState(
            isOpen = isOpen,
            isLoading = isLoading,
            current = currentCard,
            memoryBooks = memoryBooks,
            characterName = characterName,
            options = if (isLoading) emptyList() else options,
            confirm = confirm,
            savingName = saving,
            error = error
        )
    }

    private fun Lorebook.note(): ChatLorebookNote = when {
        characterId in characterIds -> ChatLorebookNote.Character
        isGlobal -> ChatLorebookNote.Global
        else -> ChatLorebookNote.None
    }

    private fun Throwable.failure(): LorebookFailure? = (this as? LorebookException)?.failure

    private data class SheetState(
        val isOpen: Boolean = false,
        val isLoading: Boolean = false,
        /** The chat's lorebook was read; only then can it be changed. */
        val isLoaded: Boolean = false,
        val current: String? = null,
        val memoryBooks: Boolean = false,
        val confirm: ChatLorebookConfirm? = null,
        /** The row a change is saving for; null when nothing saves. */
        val saving: String? = null,
        val error: ChatLorebookError? = null
    ) {
        val isSaving: Boolean get() = saving != null
    }

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
