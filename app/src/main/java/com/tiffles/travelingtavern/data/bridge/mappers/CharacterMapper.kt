package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.CharacterDto
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import java.time.Instant

internal fun CharacterDto.toDomain() = CharacterSummary(
    id = id,
    name = name,
    avatarUrl = avatarUrl,
    portraitUrl = fullAvatarUrl ?: avatarUrl,
    lastChatAt = lastChatAt?.let(Instant::ofEpochMilli),
    hasGreeting = hasGreeting
)
