package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.domain.model.chats.AppPrompt
import com.tiffles.travelingtavern.domain.model.chats.AppPromptChange
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.domain.model.chats.AppPrompts
import com.tiffles.travelingtavern.domain.model.chats.HowOften
import com.tiffles.travelingtavern.domain.repository.AppPromptRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/** [AppPromptRepository] backed by the JS bridge (`app-prompts.js`). */
@Singleton
class AppPromptRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient
) : AppPromptRepository {

    override suspend fun prompts(set: AppPromptSet): Result<AppPrompts> {
        val requestId = UUID.randomUUID().toString()
        val answer = withTimeoutOrNull(LOAD_LIMIT) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait({ client.requestAppPrompts(requestId, set.wireName()) }) {
                it is BridgeMessage.AppPrompts && it.requestId == requestId
            }
        } as? BridgeMessage.AppPrompts
        return answer?.takeIf { it.ok }?.toDomain(set)?.let { Result.success(it) }
            ?: Result.failure(IllegalStateException("Prompts not read"))
    }

    override suspend fun savePrompt(kind: AppPromptKind, text: String, howOften: HowOften?): AppPromptChange =
        changePrompt { client.saveAppPrompt(it, kind.set.wireName(), kind.wireName(), text, howOften?.everyNth) }

    override suspend fun resetPrompt(kind: AppPromptKind): AppPromptChange =
        changePrompt { client.resetAppPrompt(it, kind.set.wireName(), kind.wireName()) }

    private suspend fun changePrompt(send: suspend (requestId: String) -> Boolean): AppPromptChange {
        val requestId = UUID.randomUUID().toString()
        val answer = withTimeoutOrNull(SAVE_LIMIT) {
            // A page that starts again has forgotten the request, so it will never answer it.
            bridge.messages.sendAndAwait({ send(requestId) }) {
                it == BridgeMessage.Ready || (it is BridgeMessage.AppPromptResult && it.requestId == requestId)
            }
        } as? BridgeMessage.AppPromptResult
        return when {
            answer?.ok == true -> AppPromptChange.Saved
            answer?.error == "newer" -> AppPromptChange.Newer
            else -> AppPromptChange.Failed
        }
    }

    /** Null when a prompt is missing, so no screen ever shows a part of them. */
    private fun BridgeMessage.AppPrompts.toDomain(set: AppPromptSet): AppPrompts? {
        val often = HowOften.entries.firstOrNull { it.everyNth == every }
        val all = AppPromptKind.entries.filter { it.set == set }.map { kind ->
            val dto = prompts.firstOrNull { it.id == kind.wireName() } ?: return null
            val howOften = if (kind == AppPromptKind.MindRead) often ?: return null else null
            AppPrompt(kind, dto.text, dto.original, dto.isEdited, howOften)
        }
        return AppPrompts(all, isNewer)
    }

    /** The names the page's scripts know them by. */
    private fun AppPromptSet.wireName(): String = when (this) {
        AppPromptSet.Scene -> "scene"
        AppPromptSet.RealTime -> "realTime"
        AppPromptSet.Voice -> "voice"
        AppPromptSet.Pictures -> "pictures"
    }

    private fun AppPromptKind.wireName(): String = when (this) {
        AppPromptKind.MindRead -> "mindRead"
        AppPromptKind.StirThingsUp -> "stir"
        AppPromptKind.TheirSide -> "side"
        AppPromptKind.WriteForMe -> "write"
        AppPromptKind.KnowsTheTime -> "time"
        AppPromptKind.NoticesAway -> "away"
        AppPromptKind.VoiceNote -> "prompt"
        AppPromptKind.Tone -> "tonePrompt"
        AppPromptKind.Selfie -> "selfie"
        AppPromptKind.ScenePicture -> "scene"
        AppPromptKind.Moment -> "moment"
    }

    internal companion object {
        val LOAD_LIMIT = 10.seconds

        /** Longer than the page's own 30 s, after which it puts the old text back and says so. */
        val SAVE_LIMIT = 35.seconds
    }
}
