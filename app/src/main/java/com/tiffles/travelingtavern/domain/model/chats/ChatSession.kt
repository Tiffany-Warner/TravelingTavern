package com.tiffles.travelingtavern.domain.model.chats

/**
 * A chat as SillyTavern identifies it: the character's avatar file and the chat file name
 * (without `.jsonl`). [characterId] is null when no single character is open.
 */
data class OpenChat(val characterId: String?, val chatFile: String?)

/** Whether SillyTavern has a chat open that isn't [chat]. False while none is open, as in the moment a chat loads. */
fun OpenChat.isAnotherThan(chat: ChatRef): Boolean =
    chatFile != null && (characterId != chat.characterId || chatFile != chat.chatFile)

/**
 * A message the user tapped in the chat. [messageId] is its index in the chat and [sendDate]
 * SillyTavern's `send_date`, which together detect a message that changed meanwhile. [isPicture]: it holds pictures the app made.
 * [deletesMemory]: when it is deleted, Memory Books deletes the memory it is part of too, without asking.
 */
data class TappedMessage(
    val messageId: Int,
    val sendDate: String,
    val senderName: String,
    val isHidden: Boolean,
    val isPicture: Boolean = false,
    val deletesMemory: Boolean = false
)

/** What SillyTavern's impersonate (Write for me) wrote as the user, for [chat]. */
data class WrittenForMe(val chat: ChatRef, val text: String)

/**
 * A tap on Regenerate or Continue under the latest message ([action] is one of those two).
 * [messageId] and [sendDate] identify the message for the stale check, as for [TappedMessage].
 */
data class LatestActionTap(val messageId: Int, val sendDate: String, val action: MessageAction)

/**
 * SillyTavern's own message actions. The sheet shows Copy to Delete in this order; Regenerate and
 * Continue are the icons under the latest message.
 */
enum class MessageAction { Regenerate, Continue, Copy, Edit, Branch, Hide, Show, Delete }

/** How a chat command went. */
sealed interface ChatActionResult {
    /** Done; [text] is set by [MessageAction.Copy]. */
    data class Done(val text: String? = null) : ChatActionResult

    /** The message changed (for example deleted on the desktop) before the action ran. */
    data object Stale : ChatActionResult

    /** A reply is generating; only Copy runs meanwhile. */
    data object Busy : ChatActionResult

    /** The open chat's messages are still being read, so nothing ran: a save now would replace them. */
    data object Loading : ChatActionResult

    /** SillyTavern gave up on the open chat's messages, so nothing ran: only a page reload reads them again. */
    data object NotLoaded : ChatActionResult

    /** What is new in the open chat can't be saved, so it wasn't closed for a new one. */
    data object Unsaved : ChatActionResult

    /** Restart chat started the new chat, but SillyTavern didn't delete the old one. */
    data object OldChatLeft : ChatActionResult

    /** No model is connected in SillyTavern, so nothing that generates ran (nothing was sent). */
    data object NotConnected : ChatActionResult

    /** Sent, but no answer in time: the page may still have done it. */
    data object TimedOut : ChatActionResult

    /** Given up before the page had it: it wasn't done, and won't be any more. */
    data object NotSent : ChatActionResult

    /** Refused before sending (the session lease), or SillyTavern answered with an error. */
    data object Failed : ChatActionResult
}
