package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.chats.NewChatResult
import com.tiffles.travelingtavern.domain.repository.ContinueChatRepository
import kotlinx.coroutines.CompletableDeferred

/** A [ContinueChatRepository] that records its starts and answers with [result], once [gate] (if set) completes. */
class FakeContinueChatRepository : ContinueChatRepository {
    data class Start(val characterId: String, val chatFile: String, val text: String, val withMemories: Boolean)

    var result: NewChatResult = NewChatResult.Opened("Mara - 2")
    var gate: CompletableDeferred<Unit>? = null
    val starts = mutableListOf<Start>()

    /** Starts that were cancelled before they ended. */
    var cancelled = 0

    override suspend fun start(characterId: String, chatFile: String, text: String, withMemories: Boolean): NewChatResult {
        starts += Start(characterId, chatFile, text, withMemories)
        var isOver = false
        try {
            gate?.await()
            isOver = true
        } finally {
            if (!isOver) cancelled++
        }
        return result
    }
}
