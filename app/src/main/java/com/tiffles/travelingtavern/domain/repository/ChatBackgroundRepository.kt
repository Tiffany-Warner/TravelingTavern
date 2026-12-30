package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackground
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackgroundResult
import kotlinx.coroutines.flow.StateFlow

/** The pictures behind characters' chats, one per character, kept on this phone only. SillyTavern never hears of them. */
interface ChatBackgroundRepository {

    /** By character id; null until they have been read. */
    val backgrounds: StateFlow<Map<String, ChatBackground>?>

    /** Keeps a copy of the picture at [uri] (a content or file URI, or an address on the server) and shows its [crop], in place of the one before. */
    suspend fun set(characterId: String, uri: String, crop: PhotoCrop): ChatBackgroundResult

    /** Shows another part of the picture [characterId] has. */
    suspend fun recrop(characterId: String, crop: PhotoCrop): ChatBackgroundResult

    /** Deletes the character's background, both files of it. False when that failed; it is still there then. */
    suspend fun remove(characterId: String): Boolean
}
