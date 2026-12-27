package com.tiffles.travelingtavern.domain.model.pictures

import com.tiffles.travelingtavern.domain.model.chats.ChatRef

/** One picture of a message: its [path] on SillyTavern, its [url], and what it [shows]. [toString] shows nothing of it. */
data class ShownPicture(val path: String, val url: String, val shows: String) {
    override fun toString() = "ShownPicture"
}

/**
 * A picture message of [name]'s in [chat], number [messageId] there and sent at [sendDate], with one or more [pictures], of which
 * number [index] shows. [isHidden]: the chat's AI doesn't get the message, so it knows nothing of its pictures.
 */
data class OpenPicture(
    val chat: ChatRef,
    val sendDate: String,
    val name: String,
    val index: Int,
    val pictures: List<ShownPicture>,
    val messageId: Int,
    val isHidden: Boolean
) {
    /** The one that shows. */
    val shown: ShownPicture get() = pictures[index]
}

/** What another picture is made from: the description of this one, which the user edits. */
sealed interface PictureToChange {
    val chat: ChatRef
    val name: String
    val shows: String

    /** The new picture is added to the message sent at [sendDate]. */
    data class InMessage(override val chat: ChatRef, val sendDate: String, override val name: String, override val shows: String) : PictureToChange {
        override fun toString() = "InMessage"
    }

    /** The picture of card [cardId] wasn't made; the new one takes its place. */
    data class Failed(override val chat: ChatRef, val cardId: String, override val name: String, override val shows: String) : PictureToChange {
        override fun toString() = "Failed"
    }
}

/** How deleting a picture ended. */
sealed interface PictureRemoval {
    /** [left]: its message with the other pictures; null when it was the only one, so the message is gone too. */
    data class Done(val left: OpenPicture?) : PictureRemoval

    /** Everything is as it was. */
    data class NotDone(val why: PictureStart) : PictureRemoval
}
