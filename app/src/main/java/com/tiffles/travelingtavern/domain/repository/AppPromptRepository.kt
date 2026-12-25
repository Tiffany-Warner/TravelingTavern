package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.chats.AppPromptChange
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.domain.model.chats.AppPrompts
import com.tiffles.travelingtavern.domain.model.chats.HowOften

/** The app's prompts the user can change, saved in SillyTavern's settings. Nothing here asks the model for anything. */
interface AppPromptRepository {

    /** The prompts of [set], as saved in SillyTavern. */
    suspend fun prompts(set: AppPromptSet): Result<AppPrompts>

    /** Saves [text] as prompt [kind], exactly as written; [howOften] goes with Mind read's. */
    suspend fun savePrompt(kind: AppPromptKind, text: String, howOften: HowOften?): AppPromptChange

    /** Puts prompt [kind] back to the app's original, How often too. */
    suspend fun resetPrompt(kind: AppPromptKind): AppPromptChange
}
