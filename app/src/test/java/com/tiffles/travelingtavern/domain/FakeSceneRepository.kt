package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.chats.ChatMindRead
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.MindReadChange
import com.tiffles.travelingtavern.domain.repository.SceneRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/** A [SceneRepository] that records its changes and answers each with [result], once [gate] (if set) completes. */
class FakeSceneRepository : SceneRepository {
    override val mindRead = MutableStateFlow<ChatMindRead?>(null)

    var result = MindReadChange.Saved
    var gate: CompletableDeferred<Unit>? = null
    var requests = 0
    val changes = mutableListOf<ChatMindRead>()

    override suspend fun requestMindRead() {
        requests++
    }

    /** As the page does: a saved change is reported before it is answered. */
    override suspend fun setMindRead(chat: ChatRef, on: Boolean): MindReadChange {
        changes += ChatMindRead(chat, on)
        gate?.await()
        if (result == MindReadChange.Saved && mindRead.value?.chat == chat) mindRead.value = ChatMindRead(chat, on)
        return result
    }
}
