package com.tiffles.travelingtavern.domain.model.characters

import com.tiffles.travelingtavern.domain.model.PhotoCrop

/**
 * What Edit character saves: only the fields that changed; null ones stay as they are in
 * SillyTavern. An empty string clears that field. [pictureUri] is a newly picked picture (a
 * content URI) and [pictureCrop] the part of it the user framed (2:3). There is no name: renaming isn't offered.
 */
data class CharacterChanges(
    val description: String? = null,
    val firstMessage: String? = null,
    val pictureUri: String? = null,
    val pictureCrop: PhotoCrop = PhotoCrop.Full
) {
    val isEmpty: Boolean get() = description == null && firstMessage == null && pictureUri == null
}
