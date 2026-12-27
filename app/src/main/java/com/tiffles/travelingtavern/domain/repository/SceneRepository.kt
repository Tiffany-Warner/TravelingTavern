package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.chats.ChatMindRead
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.MindReadChange
import kotlinx.coroutines.flow.StateFlow

/** Mind read, the switch in Chat's Scene sheet. Nothing here asks the model for anything. */
interface SceneRepository {

    /** Mind read in the chat the page has open; null while that isn't known. */
    val mindRead: StateFlow<ChatMindRead?>

    /** Asks the page for [mindRead] again. */
    suspend fun requestMindRead()

    /** Turns Mind read [on] or off in [chat], which must be the open one, and saves the chat. */
    suspend fun setMindRead(chat: ChatRef, on: Boolean): MindReadChange
}
