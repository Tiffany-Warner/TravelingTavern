package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.PictureShape

internal fun PictureService.wireName(): String = when (this) {
    PictureService.OpenRouter -> "openrouter"
    PictureService.Google -> "google"
}

internal fun PictureShape.wireName(): String = when (this) {
    PictureShape.Tall -> "tall"
    PictureShape.Square -> "square"
    PictureShape.Wide -> "wide"
}

/** Profiles of a service the app doesn't know are left out; the page keeps them. */
internal fun BridgeMessage.PictureSettings.toDomain() = PictureSettings(
    isSupported = isSupported,
    isNewer = isNewer,
    profiles = profiles.mapNotNull { it.toDomain() },
    defaultId = defaultId.ifEmpty { null },
    keys = keys.mapNotNull(::pictureServiceOf).toSet()
)

private fun BridgeMessage.PictureSettings.Profile.toDomain(): PictureProfile? {
    return PictureProfile(
        id = id,
        name = name,
        service = pictureServiceOf(service) ?: return null,
        model = PictureModel(model, modelName, takesPortrait),
        shape = PictureShape.entries.firstOrNull { it.wireName() == shape } ?: PictureShape.Tall,
        style = style
    )
}

internal fun PictureProfile.toDto() = BridgeMessage.PictureSettings.Profile(
    id = id,
    name = name,
    service = service.wireName(),
    model = model.id,
    modelName = model.name,
    takesPortrait = model.takesPortrait,
    shape = shape.wireName(),
    style = style
)

internal fun BridgeMessage.PictureModels.toDomain(): List<PictureModel> =
    models.map { PictureModel(it.id, it.name, it.takesPortrait) }.distinctBy { it.id }

private fun pictureServiceOf(wireName: String): PictureService? = PictureService.entries.firstOrNull { it.wireName() == wireName }
