package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.chats.ChatMindRead
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.HowOften
import com.tiffles.travelingtavern.domain.model.chats.MindReadChange
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptChange
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptKind
import com.tiffles.travelingtavern.domain.model.chats.ScenePrompts
import kotlinx.coroutines.flow.StateFlow

/** Mind read, the switch in Chat's Scene sheet, and the sheet's prompts. Nothing here asks the model for anything. */
interface SceneRepository {

    /** Mind read in the chat the page has open; null while that isn't known. */
    val mindRead: StateFlow<ChatMindRead?>

    /** Asks the page for [mindRead] again. */
    suspend fun requestMindRead()

    /** Turns Mind read [on] or off in [chat], which must be the open one, and saves the chat. */
    suspend fun setMindRead(chat: ChatRef, on: Boolean): MindReadChange

    /** What the sheet asks the model for, as saved in SillyTavern. */
    suspend fun prompts(): Result<ScenePrompts>

    /** Saves [text] as prompt [kind], exactly as written; [howOften] goes with Mind read's. For all chats. */
    suspend fun savePrompt(kind: ScenePromptKind, text: String, howOften: HowOften?): ScenePromptChange

    /** Puts prompt [kind] back to the app's original, How often too. */
    suspend fun resetPrompt(kind: ScenePromptKind): ScenePromptChange
}
