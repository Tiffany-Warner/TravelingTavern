package com.tiffles.travelingtavern.ui.memorybooks

import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Character [characterId]'s chat [chatFile], for a screen about it that lies over Chat: Memory Books can only be asked about the
 * chat the page has open. A page that was loaded again has none, and full SillyTavern may have opened another one. While the
 * screen is on view the chat is opened again then, as Chat does, and [onReopened] runs, also when that failed.
 */
internal class OwnChat(
    private val characters: CharacterRepository,
    private val chat: ChatSessionRepository,
    private val characterId: String,
    private val chatFile: String,
    private val scope: CoroutineScope,
    private val onReopened: () -> Unit
) {
    private var isShown = true
    private var reopenJob: Job? = null

    init {
        scope.launch {
            chat.pageChat.collect { page -> if (page != null && page.characterId == null && isShown) reopen() }
        }
    }

    /** The screen is on view, maybe again. */
    fun onShown() {
        isShown = true
        scope.launch { if (hasAnother()) reopen() }
    }

    /** Something may be over the screen: what the user opens or closes there stays. */
    fun onHidden() {
        isShown = false
    }

    /** True when the page has the chat open, or is still loading; else opens it again. */
    suspend fun isOpenOrReopen(): Boolean {
        if (!hasAnother()) return true
        reopen()
        return false
    }

    /** The page is there with another chat or none. */
    private suspend fun hasAnother(): Boolean {
        val page = chat.pageChat.first() ?: return false
        return page.characterId != characterId || (page.chatFile != null && page.chatFile != chatFile)
    }

    private fun reopen() {
        if (reopenJob?.isActive == true) return
        reopenJob = scope.launch {
            characters.openChat(characterId, chatFile)
            onReopened()
        }
    }
}
