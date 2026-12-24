package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.MemoryEntryDto
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle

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
    entries = entries.mapNotNull { it.toDomain() }
)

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
