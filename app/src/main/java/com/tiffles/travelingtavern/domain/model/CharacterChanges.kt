package com.tiffles.travelingtavern.domain.model

/**
 * What Edit character saves: only the fields that changed; null ones stay as they are in
 * SillyTavern. An empty string clears that field. [pictureUri] is a newly picked picture (a
 * content URI). There is no name: renaming isn't offered (EC21).
 */
data class CharacterChanges(
    val description: String? = null,
    val firstMessage: String? = null,
    val pictureUri: String? = null
) {
    val isEmpty: Boolean get() = description == null && firstMessage == null && pictureUri == null
}
