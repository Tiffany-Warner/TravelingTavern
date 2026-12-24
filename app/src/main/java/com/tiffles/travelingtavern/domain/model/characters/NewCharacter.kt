package com.tiffles.travelingtavern.domain.model.characters

import com.tiffles.travelingtavern.domain.model.PhotoCrop

/**
 * A character to create from [card]. [pictureUri] is a picture picked on the phone (a content URI),
 * or null for SillyTavern's default avatar; [pictureCrop] is the part of it the user framed (2:3).
 */
data class NewCharacter(
    val card: CharacterCard,
    val pictureUri: String? = null,
    val pictureCrop: PhotoCrop = PhotoCrop.Full
) {
    /** Nothing typed and no picture. */
    val isBlank: Boolean
        get() = pictureUri == null && card.writtenGreetings.isNullOrEmpty() &&
            card.changesFrom(CharacterCard()).values.all { it.isBlank() }
}
