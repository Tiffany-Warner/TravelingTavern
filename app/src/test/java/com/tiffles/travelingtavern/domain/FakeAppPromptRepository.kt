package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.chats.AppPrompt
import com.tiffles.travelingtavern.domain.model.chats.AppPromptChange
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.domain.model.chats.AppPrompts
import com.tiffles.travelingtavern.domain.model.chats.HowOften
import com.tiffles.travelingtavern.domain.repository.AppPromptRepository
import kotlinx.coroutines.CompletableDeferred

/** An [AppPromptRepository] that records its changes and answers each with [promptResult], once [gate] (if set) completes. */
class FakeAppPromptRepository : AppPromptRepository {

    /** What [prompts] answers, once [promptsGate] (if set) completes. */
    var saved: Result<AppPrompts> = Result.success(appPrompts())
    val setsRead = mutableListOf<AppPromptSet>()
    var promptsGate: CompletableDeferred<Unit>? = null

    /** What saving and resetting answer, once [gate] (if set) completes. */
    var gate: CompletableDeferred<Unit>? = null
    var promptResult = AppPromptChange.Saved
    val promptChanges = mutableListOf<String>()

    override suspend fun prompts(set: AppPromptSet): Result<AppPrompts> {
        setsRead += set
        promptsGate?.await()
        return saved
    }

    override suspend fun savePrompt(kind: AppPromptKind, text: String, howOften: HowOften?): AppPromptChange {
        promptChanges += "$kind=$text/$howOften"
        gate?.await()
        return promptResult
    }

    override suspend fun resetPrompt(kind: AppPromptKind): AppPromptChange {
        promptChanges += "reset $kind"
        gate?.await()
        return promptResult
    }
}

/** The Scene sheet's prompts as the app ships them, except [mindRead] when given. */
fun appPrompts(mindRead: AppPrompt? = null, isNewer: Boolean = false) = AppPrompts(
    AppPromptKind.entries.filter { it.set == AppPromptSet.Scene }.map { kind ->
        mindRead?.takeIf { kind == AppPromptKind.MindRead }
            ?: AppPrompt(kind, "$kind text", "$kind text", howOften = HowOften.EveryOther.takeIf { kind == AppPromptKind.MindRead })
    },
    isNewer
)

/** Real time's prompts as the app ships them, except [away] when given. */
fun timePrompts(away: AppPrompt? = null, isNewer: Boolean = false) = AppPrompts(
    listOf(
        AppPrompt(AppPromptKind.KnowsTheTime, "Time text", "Time text"),
        away ?: AppPrompt(AppPromptKind.NoticesAway, "Away text", "Away text")
    ),
    isNewer
)

/** The voice prompts as the app ships them; [isEdited]: the user changed the voice note prompt. */
fun voicePrompts(isEdited: Boolean = false) = AppPrompts(
    listOf(
        AppPrompt(AppPromptKind.VoiceNote, if (isEdited) "Mine" else "Voice text", "Voice text", isEdited = isEdited),
        AppPrompt(AppPromptKind.Tone, "Tone text", "Tone text")
    )
)
