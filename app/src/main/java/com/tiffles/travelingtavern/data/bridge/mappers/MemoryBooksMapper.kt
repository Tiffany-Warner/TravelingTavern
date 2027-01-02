package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.MemoryEntryDto
import com.tiffles.travelingtavern.data.bridge.SummaryOptionDto
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRequest
import com.tiffles.travelingtavern.domain.model.memorybooks.SummarySource
import com.tiffles.travelingtavern.domain.model.memorybooks.SummarySources
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Types the page's `memoryBook` answer. Entries of a kind this app doesn't know are left out. */
internal fun BridgeMessage.MemoryBook.toDomain() = MemoryBook(
    name = book,
    manual = manual,
    boundary = boundary,
    messageCount = messageCount,
    processing = processing,
    previews = previews,
    overlapAllowed = overlapAllowed,
    profile = profile,
    entries = entries.mapNotNull { it.toDomain() },
    canMakeSummary = summaries,
    chatLorebook = chatLorebook
)

/** Types the page's `summarySources` answer. A minimum the page left out reads as Memory Books' lowest. */
internal fun BridgeMessage.SummarySources.toDomain() = SummarySources(
    canMake = checked,
    book = book,
    manual = manual,
    sources = sources.map { it.toDomain() },
    otherChats = otherChats,
    minimums = SummaryKind.entries.associateWith { minimums.getOrNull(it.ordinal) ?: 1 },
    review = review,
    busy = busy
)

private fun SummaryOptionDto.toDomain() = SummarySource(
    uid = uid,
    kind = SummaryKind.entries.getOrNull(level - 1),
    title = MemoryTitle.parse(title, if (level == 0) MemoryKind.Memory else MemoryKind.Summary),
    firstMessage = start,
    lastMessage = end,
    chatFile = chatId,
    madeFrom = madeFrom
)

/** The page's `makeSummary` request. [deadlineMillis]: past it (since 1970) the page starts nothing any more. */
internal fun SummaryRequest.toPage(deadlineMillis: Long): JsonObject {
    val request = this
    return buildJsonObject {
        put("characterId", request.characterId)
        put("chatFile", request.chatFile)
        put("book", request.book)
        put("tier", request.kind.tier)
        putJsonArray("entries") {
            request.entries.forEach { entry ->
                addJsonObject {
                    put("uid", entry.uid)
                    put("title", entry.title.withText(entry.title.text))
                }
            }
        }
        put("originalsOff", request.originalsOff)
        put("review", request.review)
        put("deadline", deadlineMillis)
    }
}

internal fun MemoryEntryDto.toDomain(): MemoryEntry? {
    val type = when (kind) {
        "memory" -> MemoryKind.Memory
        "summary" -> MemoryKind.Summary
        "tracker" -> MemoryKind.Tracker
        "clip" -> MemoryKind.Clip
        else -> return null
    }
    return MemoryEntry(
        uid = uid,
        kind = type,
        title = MemoryTitle.parse(title, type),
        content = content,
        keywords = keys,
        enabled = !disabled,
        firstMessage = start,
        lastMessage = end,
        chatFile = chatId,
        tier = tier
    )
}
