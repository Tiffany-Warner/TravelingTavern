package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.LorebookDto
import com.tiffles.travelingtavern.data.bridge.LorebookEntryDto
import com.tiffles.travelingtavern.data.bridge.LorebookEntryInput
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry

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

/** The entry as the page's save command takes it. */
internal fun LorebookEntry.toInput() = LorebookEntryInput(
    uid = uid,
    title = title,
    keys = keywords,
    content = content,
    enabled = enabled
)
