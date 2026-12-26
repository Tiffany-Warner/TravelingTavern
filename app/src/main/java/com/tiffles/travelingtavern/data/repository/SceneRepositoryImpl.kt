package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.domain.model.chats.ChatMindRead
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.MindReadChange
import com.tiffles.travelingtavern.domain.repository.SceneRepository
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/** [SceneRepository] backed by the JS bridge (`scene.js`). */
@Singleton
class SceneRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient
) : SceneRepository {

    override val mindRead: StateFlow<ChatMindRead?> = bridge.mindRead

    override suspend fun requestMindRead() {
        client.requestMindRead()
    }

    override suspend fun setMindRead(chat: ChatRef, on: Boolean): MindReadChange {
        val requestId = UUID.randomUUID().toString()
        val answer = withTimeoutOrNull(SAVE_LIMIT) {
            // A page that starts again has forgotten the request, so it will never answer it.
            bridge.messages.sendAndAwait({ client.setMindRead(requestId, chat.characterId, chat.chatFile, on) }) {
                it == BridgeMessage.Ready || (it is BridgeMessage.MindReadResult && it.requestId == requestId)
            }
        } as? BridgeMessage.MindReadResult
        return when {
            answer?.ok == true -> MindReadChange.Saved
            answer?.error == "busy" -> MindReadChange.Busy
            answer?.error == "loading" -> MindReadChange.Loading
            else -> MindReadChange.Failed
        }
    }

    internal companion object {
        /** Longer than the page's own limit, after which it puts the old setting back and says so. */
        val SAVE_LIMIT = 60.seconds
    }
}
