package com.tiffles.travelingtavern.domain.model.characters

import com.tiffles.travelingtavern.domain.model.PhotoCrop

/**
 * A character to create from [card]. [pictureUri] is a picture picked on the phone (a content or file URI),
 * or null for SillyTavern's default avatar; [pictureCrop] is the part of it the user framed (2:3).
 * [idea] is what was typed for Draft with AI, which never becomes part of the character.
 */
data class NewCharacter(
    val card: CharacterCard,
    val pictureUri: String? = null,
    val pictureCrop: PhotoCrop = PhotoCrop.Full,
    val idea: String = ""
) {
    /** Nothing typed and no picture. */
    val isBlank: Boolean
        get() = pictureUri == null && idea.isBlank() && card.writtenGreetings.isNullOrEmpty() &&
            card.changesFrom(CharacterCard()).values.all { it.isBlank() }
}
