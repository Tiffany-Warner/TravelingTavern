package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.PersonaDto
import com.tiffles.travelingtavern.domain.model.personas.Persona

internal fun PersonaDto.toDomain() = Persona(
    avatarId = avatarId,
    name = name,
    title = title,
    description = description,
    pictureUrl = pictureUrl,
    isActive = isActive,
    isDefault = isDefault
)
