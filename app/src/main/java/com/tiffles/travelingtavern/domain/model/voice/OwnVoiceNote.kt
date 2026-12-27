package com.tiffles.travelingtavern.domain.model.voice

import com.tiffles.travelingtavern.domain.model.chats.ChatRef

/**
 * One of the user's voice notes in [chat]. [messageId] and SillyTavern's [sendDate] together detect a message that
 * changed meanwhile. [text]: what the AI reads. [isLatest]: their newest, with at most one reply after it, by [replyBy].
 * [toString] never shows the text.
 */
data class OwnVoiceNote(
    val chat: ChatRef,
    val messageId: Int,
    val sendDate: String,
    val text: String,
    val isLatest: Boolean,
    val replyBy: String?
) {
    override fun toString() = "OwnVoiceNote(messageId=$messageId, isLatest=$isLatest)"
}

/** A tap on one of the two buttons under an open voice note of the user's. */
sealed interface OwnVoiceNoteTap {
    val note: OwnVoiceNote

    data class FixText(override val note: OwnVoiceNote) : OwnVoiceNoteTap
    data class RecordAgain(override val note: OwnVoiceNote) : OwnVoiceNoteTap
}

/** How changing or deleting one of the user's voice notes went. */
enum class OwnVoiceNoteChange {
    /** Done, and saved in SillyTavern. */
    Done,

    /** The new text is saved, but no new reply could be asked for. */
    NoReply,

    /** Nothing was changed: no model is connected. */
    NotConnected,

    /** Nothing was changed: a reply is being written or saved. */
    Busy,

    /** Nothing was changed: the chat is still being read. */
    Loading,

    /** The chat isn't as it was when the user tapped. A delete may have taken the reply already. */
    Stale,

    /** Not saved, or no answer in time. A delete may have taken the reply already. */
    Failed
}
