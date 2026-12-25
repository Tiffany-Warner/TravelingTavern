package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.domain.model.chats.ChatMindRead
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.HowOften
import com.tiffles.travelingtavern.domain.model.chats.MindReadChange
import com.tiffles.travelingtavern.domain.model.chats.ScenePrompt
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptChange
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptKind
import com.tiffles.travelingtavern.domain.model.chats.ScenePrompts
import com.tiffles.travelingtavern.domain.repository.SceneRepository
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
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
            else -> MindReadChange.Failed
        }
    }

    override suspend fun prompts(): Result<ScenePrompts> {
        val requestId = UUID.randomUUID().toString()
        val answer = withTimeoutOrNull(LOAD_LIMIT) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait({ client.requestScenePrompts(requestId) }) {
                it is BridgeMessage.ScenePrompts && it.requestId == requestId
            }
        } as? BridgeMessage.ScenePrompts
        return answer?.takeIf { it.ok }?.toDomain()?.let { Result.success(it) }
            ?: Result.failure(IllegalStateException("Scene prompts not read"))
    }

    override suspend fun savePrompt(kind: ScenePromptKind, text: String, howOften: HowOften?): ScenePromptChange =
        changePrompt { client.saveScenePrompt(it, kind.wireName(), text, howOften?.everyNth) }

    override suspend fun resetPrompt(kind: ScenePromptKind): ScenePromptChange =
        changePrompt { client.resetScenePrompt(it, kind.wireName()) }

    private suspend fun changePrompt(send: suspend (requestId: String) -> Boolean): ScenePromptChange {
        val requestId = UUID.randomUUID().toString()
        val answer = withTimeoutOrNull(PROMPT_SAVE_LIMIT) {
            // As above: a page that starts again never answers.
            bridge.messages.sendAndAwait({ send(requestId) }) {
                it == BridgeMessage.Ready || (it is BridgeMessage.ScenePromptResult && it.requestId == requestId)
            }
        } as? BridgeMessage.ScenePromptResult
        return when {
            answer?.ok == true -> ScenePromptChange.Saved
            answer?.error == "newer" -> ScenePromptChange.Newer
            else -> ScenePromptChange.Failed
        }
    }

    /** Null when a prompt is missing, so no screen ever shows a part of them. */
    private fun BridgeMessage.ScenePrompts.toDomain(): ScenePrompts? {
        val often = HowOften.entries.firstOrNull { it.everyNth == every } ?: return null
        val all = ScenePromptKind.entries.map { kind ->
            val dto = prompts.firstOrNull { it.id == kind.wireName() } ?: return null
            ScenePrompt(kind, dto.text, dto.original, dto.isEdited, howOften = often.takeIf { kind == ScenePromptKind.MindRead })
        }
        return ScenePrompts(all, isNewer)
    }

    /** The names `scene.js` knows them by. */
    private fun ScenePromptKind.wireName(): String = when (this) {
        ScenePromptKind.MindRead -> "mindRead"
        ScenePromptKind.StirThingsUp -> "stir"
        ScenePromptKind.TheirSide -> "side"
    }

    internal companion object {
        val LOAD_LIMIT = 10.seconds

        /** Longer than the page's own 30 s, after which it puts the old text back and says so. */
        val PROMPT_SAVE_LIMIT = 35.seconds

        /** Longer than the page's own limit, after which it puts the old setting back and says so. */
        val SAVE_LIMIT = 60.seconds
    }
}
