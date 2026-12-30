package com.tiffles.travelingtavern.domain.model.appearance

import com.tiffles.travelingtavern.domain.model.PhotoCrop

/**
 * The picture behind a character's chats. [pictureUri]: the part that shows. [originalUri]: the whole picture as it was chosen, to choose
 * another part of it later. [crop]: the part of it that shows, [originalAspect]: its width divided by its height. Both are the app's own files.
 * [brightness]: how bright the lightest parts of what shows are, from 0 (black) to 1 (white).
 */
data class ChatBackground(
    val pictureUri: String,
    val originalUri: String,
    val crop: PhotoCrop,
    val originalAspect: Float,
    val brightness: Float = 1f
)

/** What became of a picture that was to be a chat's background. */
enum class ChatBackgroundResult {
    Saved,

    /** The picture can't be read. */
    Unreadable,

    /** The phone couldn't keep it, for example for want of room. */
    NotSaved
}
