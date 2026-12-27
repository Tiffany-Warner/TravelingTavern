package com.tiffles.travelingtavern.domain.model.pictures

/**
 * A picture for a character's own picture, made with picture profile [profileId]: what it [shows], and its art [style] (empty: none is
 * named). Nothing of a chat goes along, and no portrait. [toString] never shows the texts.
 */
data class OwnPictureWish(val shows: String, val style: String, val profileId: String) {
    override fun toString() = "OwnPictureWish"
}

/** A picture that was made for a character, as a JPEG that is only on the phone. */
class OwnPicture(val bytes: ByteArray)

/** How asking for an [OwnPicture] ended. */
sealed interface OwnPictureResult {
    class Made(val picture: OwnPicture) : OwnPictureResult
    data class NotMade(val why: OwnPictureFailure) : OwnPictureResult
}

/** Why there is no picture. */
sealed interface OwnPictureFailure {
    /** The service was asked and made none. [words]: what it said, if anything. [isMute]: this SillyTavern can't pass that on. */
    data class Refused(val words: String?, val isMute: Boolean) : OwnPictureFailure {
        override fun toString() = "Refused(isMute=$isMute)"
    }

    /** Nobody knows whether the service made it. [isLate]: no answer in time; otherwise the connection was lost. */
    data class Unknown(val isLate: Boolean) : OwnPictureFailure

    /** The connection was gone before the service was asked. */
    data object NotAsked : OwnPictureFailure

    /** Full SillyTavern has no setup for pictures. */
    data object NotSetUp : OwnPictureFailure

    /** Another picture is being made; nothing was sent. */
    data object AlreadyMaking : OwnPictureFailure

    /** Stopped in SillyTavern itself. */
    data object Stopped : OwnPictureFailure

    /** Nothing was sent, for another reason. */
    data object NotBegun : OwnPictureFailure
}
