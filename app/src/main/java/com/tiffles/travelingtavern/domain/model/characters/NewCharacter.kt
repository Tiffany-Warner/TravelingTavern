package com.tiffles.travelingtavern.domain.model.characters

import com.tiffles.travelingtavern.domain.model.PhotoCrop

/**
 * A character to create. [pictureUri] is a picture picked on the phone (a content URI), or null
 * for SillyTavern's default avatar; [pictureCrop] is the part of it the user framed (2:3).
 */
data class NewCharacter(
    val name: String,
    val description: String,
    val firstMessage: String,
    val pictureUri: String? = null,
    val pictureCrop: PhotoCrop = PhotoCrop.Full
)
