package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.chats.ChatMindRead
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.HowOften
import com.tiffles.travelingtavern.domain.model.chats.MindReadChange
import com.tiffles.travelingtavern.domain.model.chats.ScenePrompt
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptChange
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptKind
import com.tiffles.travelingtavern.domain.model.chats.ScenePrompts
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

    /** What [prompts] answers, once [promptsGate] (if set) completes. */
    var saved: Result<ScenePrompts> = Result.success(scenePrompts())
    var promptsGate: CompletableDeferred<Unit>? = null
    var reads = 0

    /** What saving and resetting answer, once [gate] (if set) completes. */
    var promptResult = ScenePromptChange.Saved
    val promptChanges = mutableListOf<String>()

    override suspend fun prompts(): Result<ScenePrompts> {
        reads++
        promptsGate?.await()
        return saved
    }

    override suspend fun savePrompt(kind: ScenePromptKind, text: String, howOften: HowOften?): ScenePromptChange {
        promptChanges += "$kind=$text/$howOften"
        gate?.await()
        return promptResult
    }

    override suspend fun resetPrompt(kind: ScenePromptKind): ScenePromptChange {
        promptChanges += "reset $kind"
        gate?.await()
        return promptResult
    }
}

/** All three prompts as the app ships them, except [mindRead] when given. */
fun scenePrompts(mindRead: ScenePrompt? = null, isNewer: Boolean = false) = ScenePrompts(
    ScenePromptKind.entries.map { kind ->
        mindRead?.takeIf { kind == ScenePromptKind.MindRead }
            ?: ScenePrompt(kind, "$kind text", "$kind text", howOften = HowOften.EveryOther.takeIf { kind == ScenePromptKind.MindRead })
    },
    isNewer
)
