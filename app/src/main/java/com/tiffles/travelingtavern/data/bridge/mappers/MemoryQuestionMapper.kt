package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryQuestion
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind

/** The page's question as the app asks it, numbered [id]; null for a kind this app doesn't know, or without what it is about. */
internal fun BridgeMessage.MemoryQuestion.toDomain(id: Long): MemoryQuestion? {
    val chat = MemoryChat(characterId = chat.characterId, chatFile = chat.chatFile, characterName = chat.name)
    val messages = if (start != null && end != null && start <= end) start..end else null
    return when (kind) {
        "needsLorebook" -> MemoryQuestion.NeedsLorebook(id, chat, missingBook = book, messages = messages, isManual = manual)
        "confirmMemory" -> messages?.let { MemoryQuestion.ConfirmMemory(id, chat, it, isLong, tokens, profile, isWaiting = waits) }
        "suggestSummary" -> SummaryKind.entries.find { it.tier == tier }?.let { MemoryQuestion.SuggestSummary(id, chat, it, count ?: return null) }
        "progressPending" -> messages?.let { MemoryQuestion.ProgressPending(id, chat, it, next ?: return null) }
        "unfinishedSummary" -> SummaryKind.entries.find { it.tier == tier }?.let {
            MemoryQuestion.UnfinishedSummary(id, chat, it, title.orEmpty(), lorebook = book ?: return null, isUnsure = unsure)
        }
        "rollBackMemories" -> count?.let { MemoryQuestion.RollBackMemories(id, chat, it) }
        "rollBackSummaries" -> MemoryQuestion.RollBackSummaries(id, chat, titles)
        else -> null
    }
}

/** The page's name for the answer. */
internal fun MemoryAnswer.toPage(): String = when (this) {
    MemoryAnswer.Later -> "later"
    is MemoryAnswer.Lorebook -> "lorebook"
    MemoryAnswer.LookAgain -> "again"
    MemoryAnswer.Make -> "make"
    MemoryAnswer.FewerMessages -> "fewer"
    MemoryAnswer.ChooseSources -> "choose"
    MemoryAnswer.MoveOn -> "move"
    MemoryAnswer.KeepPlace -> "keep"
    MemoryAnswer.SaveSummary -> "save"
    MemoryAnswer.ForgetSummary -> "forget"
    MemoryAnswer.DeleteAffected -> "affected"
    MemoryAnswer.DeleteAllNewer -> "all"
    MemoryAnswer.DeleteSummaries -> "remove"
}
