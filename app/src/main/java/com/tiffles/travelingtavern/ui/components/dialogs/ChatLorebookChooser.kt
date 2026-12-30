package com.tiffles.travelingtavern.ui.components.dialogs

import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.lorebooks.DeletableLorebook
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The delete dialog's part about the chat's lorebook: [found] null while it is looked up; [isChecked] the user's choice. */
data class ChatLorebookChoice(val found: DeletableLorebook? = null, val isChecked: Boolean = false)

/**
 * Holds the "Also delete its lorebook" choice while a ViewModel's dialog asks before a chat is
 * deleted. Off until the user turns it on, and only offered when nothing else uses the lorebook.
 */
class ChatLorebookChooser(private val repository: LorebookRepository, private val scope: CoroutineScope) {

    private val _choice = MutableStateFlow(ChatLorebookChoice())
    val choice: StateFlow<ChatLorebookChoice> = _choice.asStateFlow()

    private var lookup: Job? = null

    /** The dialog for [chat] opens (null: its file isn't known): looks its lorebook up, with nothing chosen yet. */
    fun open(chat: ChatRef?) {
        lookup?.cancel()
        _choice.value = ChatLorebookChoice(found = if (chat == null) DeletableLorebook.Unknown else null)
        if (chat == null) return
        lookup = scope.launch {
            val found = repository.deletableLorebook(chat)
            _choice.update { it.copy(found = found) }
        }
    }

    fun onCheckedChange(isChecked: Boolean) = _choice.update { it.copy(isChecked = isChecked && it.found is DeletableLorebook.Unused) }

    /** The lorebook to delete with the chat, or null. Read when the user confirms: the dialog may close before the chat is gone. */
    fun chosen(): String? = _choice.value.takeIf { it.isChecked }?.let { (it.found as? DeletableLorebook.Unused)?.name }

    /**
     * Deletes [name] now that its chat is gone; false when it may still be there. Goes on when the user
     * leaves the screen meanwhile.
     */
    suspend fun delete(name: String): Boolean = withContext(NonCancellable) { repository.deleteUnused(name).isSuccess }
}
