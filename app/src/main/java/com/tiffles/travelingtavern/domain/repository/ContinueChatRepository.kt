package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.chats.NewChatResult

/** Continue in a new chat: a fresh SillyTavern chat with the same character, with the old one's memories. */
interface ContinueChatRepository {

    /**
     * Starts a new chat with character [characterId], whose chat [chatFile] must be the page's open one: [text]
     * is its first message, and a copy of the old chat's Memory Book comes along ([withMemories] false: no
     * lorebook at all). The old chat and its lorebook stay as they are. Never repeated by itself. Cancelling it
     * keeps the page from opening the new chat.
     */
    suspend fun start(characterId: String, chatFile: String, text: String, withMemories: Boolean): NewChatResult
}
