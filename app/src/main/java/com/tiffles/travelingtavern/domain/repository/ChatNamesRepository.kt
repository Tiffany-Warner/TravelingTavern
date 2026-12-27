package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.chats.RecentChat
import com.tiffles.travelingtavern.domain.model.chats.ref
import kotlinx.coroutines.flow.Flow

/**
 * The user's own names for chats, shown in the Chats tab. On this phone only and display-only: nothing
 * changes in SillyTavern, and nothing here affects generation.
 */
interface ChatNamesRepository {

    /** Every name, by [chatNameKeys]. */
    val names: Flow<Map<String, String>>

    /** Names [chat]; a blank [name] removes the name. */
    suspend fun rename(chat: RecentChat, name: String)
}

/**
 * The keys a name of [chat] can be stored under, best first: SillyTavern's id of the chat, which stays when
 * the file or the character is renamed, then `avatar/chatFile`, for an old chat that has no id yet.
 */
fun chatNameKeys(chat: RecentChat): List<String> =
    listOfNotNull(chat.chatId, chat.ref?.let { it.characterId + "/" + it.chatFile })
