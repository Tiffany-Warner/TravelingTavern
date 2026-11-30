package com.tiffles.travelingtavern.domain.model

/**
 * A character to create. [pictureUri] is a picture picked on the phone (a content URI), or null
 * for SillyTavern's default avatar.
 */
data class NewCharacter(
    val name: String,
    val description: String,
    val firstMessage: String,
    val pictureUri: String? = null
)
