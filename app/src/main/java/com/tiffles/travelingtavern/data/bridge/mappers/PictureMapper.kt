package com.tiffles.travelingtavern.data.bridge.mappers

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftErrorFacts
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailures
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.GalleryPicture
import com.tiffles.travelingtavern.domain.model.pictures.MomentDescriber
import com.tiffles.travelingtavern.domain.model.pictures.MomentToCheck
import com.tiffles.travelingtavern.domain.model.pictures.OpenPicture
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureFailure
import com.tiffles.travelingtavern.domain.model.pictures.PictureKind
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.PictureShape
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.PictureToChange
import com.tiffles.travelingtavern.domain.model.pictures.SelfieSetup
import com.tiffles.travelingtavern.domain.model.pictures.ShownPicture
import com.tiffles.travelingtavern.domain.model.pictures.UndescribedMoment
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal fun PictureService.wireName(): String = when (this) {
    PictureService.OpenRouter -> "openrouter"
    PictureService.Google -> "google"
    PictureService.FullSillyTavern -> "sillytavern"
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
    keys = keys.mapNotNull(::pictureServiceOf).toSet(),
    selfieSetup = SelfieSetup.entries.firstOrNull { it.wireName() == selfieSetup } ?: SelfieSetup.ChatAi,
    sendWhenAsked = askInChat.toSet(),
    lastOutfits = lastOutfits,
    selfiePosition = selfiePosition,
    looks = looks,
    describers = describers.map { MomentDescriber(it.id, it.name) }
)

internal fun SelfieSetup.wireName(): String = when (this) {
    SelfieSetup.ChatAi -> "ai"
    SelfieSetup.ChatAiChecked -> "check"
    SelfieSetup.Myself -> "me"
}

private fun BridgeMessage.PictureSettings.Profile.toDomain(): PictureProfile? {
    return PictureProfile(
        id = id,
        name = name,
        service = pictureServiceOf(service) ?: return null,
        model = PictureModel(model, modelName, takesPortrait, answersText),
        shape = PictureShape.entries.firstOrNull { it.wireName() == shape } ?: PictureShape.Tall,
        style = style,
        describer = describer.ifEmpty { null }
    )
}

internal fun PictureProfile.toDto() = BridgeMessage.PictureSettings.Profile(
    id = id,
    name = name,
    service = service.wireName(),
    model = model.id,
    modelName = model.name,
    takesPortrait = model.takesPortrait,
    answersText = model.answersText,
    shape = shape.wireName(),
    style = style,
    describer = describer.orEmpty()
)

internal fun BridgeMessage.PictureModels.toDomain(): List<PictureModel> =
    models.map { PictureModel(it.id, it.name, it.takesPortrait, it.answersText) }.distinctBy { it.id }

internal fun PictureKind.wireName(): String = when (this) {
    PictureKind.Selfie -> "selfie"
    PictureKind.Scene -> "scene"
    PictureKind.Other -> "other"
}

/** Why the page didn't begin a picture. */
internal fun pictureRefusalOf(error: String?): PictureStart = when (error) {
    "making" -> PictureStart.AlreadyMaking
    "stale" -> PictureStart.Stale
    "loading" -> PictureStart.ChatLoading
    "notLoaded" -> PictureStart.ChatNotLoaded
    "busy" -> PictureStart.Busy
    "notConnected" -> PictureStart.NotConnected
    "memoryBusy" -> PictureStart.MemoryBooksWorking
    "full" -> PictureStart.Full
    else -> PictureStart.Failed
}

/** Why there is no picture for a character. */
internal fun BridgeMessage.OwnPicture.failure(): OwnPictureFailure = when (error) {
    "making" -> OwnPictureFailure.AlreadyMaking
    "notAsked" -> OwnPictureFailure.NotAsked
    "notSetUp" -> OwnPictureFailure.NotSetUp
    "stopped" -> OwnPictureFailure.Stopped
    "unknown" -> OwnPictureFailure.Unknown(isLate)
    "refused" -> OwnPictureFailure.Refused(words, isMute)
    else -> OwnPictureFailure.NotBegun
}

internal fun BridgeMessage.PictureState.Problem.toDomain() = UndescribedMoment(
    id = id,
    tries = tries,
    failure = when (error) {
        "background" -> DraftFailure(DraftFailureCause.InBackground)
        "late" -> DraftFailure(DraftFailureCause.TimedOut)
        "noAnswer" -> DraftFailure(DraftFailureCause.ConnectionLost)
        "reloaded" -> DraftFailure(DraftFailureCause.PageReloaded)
        "empty" -> DraftFailure(DraftFailureCause.Empty)
        "profileGone" -> null
        else -> DraftFailures.of(DraftErrorFacts(status, serverStatus, words))
    }
)

internal fun BridgeMessage.PictureState.Check.toDomain() =
    MomentToCheck(id, ChatRef(characterId, chatFile), profileId, isSelfie, outfit, scene)

internal fun BridgeMessage.PictureChange.toDomain() = PictureToChange.Failed(ChatRef(characterId, chatFile), cardId, name, shows)

/** Null when it holds no picture that can be shown. [server]: SillyTavern's address. */
internal fun BridgeMessage.PictureOpened.toDomain(server: String): OpenPicture? {
    val shown = pictures.map { ShownPicture(it.path, pictureUrl(server, it.path) ?: return null, it.shows) }
    return if (index in shown.indices) OpenPicture(ChatRef(characterId, chatFile), sendDate, name, index, shown, messageId, isHidden) else null
}

/**
 * The address of the picture that SillyTavern has at [path] (`/user/images/…`); null for any other file. Not encoded, but for `#` and
 * `?` in the name of a picture that full SillyTavern's own setup made.
 */
internal fun pictureUrl(server: String, path: String): String? {
    val parts = path.removePrefix("/").split('/')
    if (parts.size < 3 || parts[0] != "user" || parts[1] != "images" || parts.any { it.isEmpty() || it == "." || it == ".." }) return null
    val address = server.toHttpUrlOrNull()?.newBuilder() ?: return null
    return parts.fold(address) { url, part -> url.addPathSegment(part.replace("%23", "#").replace("%3F", "?", ignoreCase = true)) }.build().toString()
}

/** What can't be shown is left out. [server]: SillyTavern's address. */
internal fun BridgeMessage.Gallery.galleryPictures(server: String): List<GalleryPicture> = files.mapNotNull { file ->
    // SillyTavern decodes an address twice, so a percent sign in a name is encoded twice.
    val path = "/" + file.replace("%", "%25")
    pictureUrl(server, path)?.let { GalleryPicture(file, path, it) }
}

private fun pictureServiceOf(wireName: String): PictureService? = PictureService.entries.firstOrNull { it.wireName() == wireName }
