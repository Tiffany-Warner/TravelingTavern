package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackground
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackgroundResult
import com.tiffles.travelingtavern.domain.repository.ChatBackgroundRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In-memory [ChatBackgroundRepository] for tests. The address of a picture stands for the picture. */
class FakeChatBackgroundRepository : ChatBackgroundRepository {
    override val backgrounds = MutableStateFlow<Map<String, ChatBackground>?>(emptyMap())
    var result = ChatBackgroundResult.Saved
    var canRemove = true

    /** Set: a save waits for it. */
    var slow: CompletableDeferred<Unit>? = null

    override suspend fun set(characterId: String, uri: String, crop: PhotoCrop) = save(characterId, ChatBackground(uri, uri, crop, originalAspect = 1f, brightness = 1f))

    override suspend fun recrop(characterId: String, crop: PhotoCrop) = save(characterId, backgrounds.value!!.getValue(characterId).copy(crop = crop))

    private suspend fun save(characterId: String, background: ChatBackground): ChatBackgroundResult {
        slow?.await()
        if (result == ChatBackgroundResult.Saved) backgrounds.update { it.orEmpty() + (characterId to background) }
        return result
    }

    override suspend fun remove(characterId: String): Boolean {
        if (canRemove) backgrounds.update { it.orEmpty() - characterId }
        return canRemove
    }
}
