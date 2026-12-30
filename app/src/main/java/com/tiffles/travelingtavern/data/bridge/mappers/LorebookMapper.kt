package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.LorebookDto
import com.tiffles.travelingtavern.data.bridge.LorebookEntryDto
import com.tiffles.travelingtavern.data.bridge.LorebookEntryInput
import com.tiffles.travelingtavern.domain.model.lorebooks.DeletableLorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookUse

internal fun LorebookDto.toDomain() = Lorebook(
    name = name,
    entryCount = entryCount,
    isGlobal = global,
    characterIds = characterIds,
    personaNames = personaNames,
    picture = LorebookPictureMapper.fromStored(picture),
    // A Primary link is also a tie: only ids the tied list has count.
    primaryCharacterIds = primaryCharacterIds.filter { it in characterIds }
)

internal fun LorebookEntryDto.toDomain() = LorebookEntry(
    uid = uid,
    title = title,
    keywords = keys,
    content = content,
    enabled = enabled,
    isMemory = memory
)

/** A use this version of the app doesn't know keeps the lorebook too, without a reason. */
internal fun BridgeMessage.DeletableLorebook.toDomain(): DeletableLorebook = when {
    !ok -> DeletableLorebook.Unknown
    name == null -> DeletableLorebook.None
    usedBy == null -> DeletableLorebook.Unused(name, memories, otherEntries)
    else -> LOREBOOK_USES[usedBy]?.let { DeletableLorebook.InUse(name, it) } ?: DeletableLorebook.Unknown
}

private val LOREBOOK_USES = mapOf(
    "allChats" to LorebookUse.AllChats,
    "character" to LorebookUse.Character,
    "persona" to LorebookUse.Persona,
    "chat" to LorebookUse.OtherChat,
    "memoryBooks" to LorebookUse.MemoryBooks
)

/** The entry as the page's save command takes it. */
internal fun LorebookEntry.toInput() = LorebookEntryInput(
    uid = uid,
    title = title,
    keys = keywords,
    content = content,
    enabled = enabled
)
