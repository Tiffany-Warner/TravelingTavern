package com.tiffles.travelingtavern.domain.model.characters

import com.tiffles.travelingtavern.domain.model.PhotoCrop

/**
 * What Edit character saves: only the [fields] that changed, with their new value; the others stay
 * as they are in SillyTavern. An empty string clears that field. A changed name changes only the
 * card: the character's ID (its file name) stays. [pictureUri] is a newly picked picture (a content
 * URI) and [pictureCrop] the part of it the user framed (2:3).
 */
data class CharacterChanges(
    val fields: Map<CharacterField, String> = emptyMap(),
    val pictureUri: String? = null,
    val pictureCrop: PhotoCrop = PhotoCrop.Full
) {
    val isEmpty: Boolean get() = fields.isEmpty() && pictureUri == null
}
