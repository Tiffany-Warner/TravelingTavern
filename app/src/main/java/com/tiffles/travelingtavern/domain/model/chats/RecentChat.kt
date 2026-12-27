package com.tiffles.travelingtavern.domain.model.chats

import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import java.time.Instant

/**
 * The latest activity in one SillyTavern chat file. A character can have several chats.
 * [chatFile] is SillyTavern's chat file name without `.jsonl` (null if not reported); [chatId] its id of the
 * chat, which stays when the file or the character is renamed (null in an old chat not opened since);
 * [lastMessage] is null when the chat has no messages yet. [messageCount] counts the greeting
 * too; null if SillyTavern didn't report it. [isTouched]: SillyTavern marks the chat as one someone
 * changed, such as one that began with the user's own first message.
 */
data class ChatActivity(
    val characterId: String,
    val lastMessage: String?,
    val lastMessageAt: Instant?,
    val chatFile: String? = null,
    val messageCount: Int? = null,
    val isTouched: Boolean = false,
    val chatId: String? = null
)

/**
 * A row in the Chats tab: one of a character's chats ([chatFile], [chatId]) and its latest message. [ownName] is
 * the user's name for it; [label] is what tells it apart, null when there is nothing to tell.
 */
data class RecentChat(
    val character: CharacterSummary,
    val lastMessage: String?,
    val lastMessageAt: Instant?,
    val chatFile: String? = null,
    val chatId: String? = null,
    val ownName: String? = null,
    val label: ChatLabel? = null
)

/** The row's chat as SillyTavern identifies it, or null if SillyTavern didn't report the file. */
val RecentChat.ref: ChatRef?
    get() = chatFile?.let { ChatRef(character.id, it) }

/**
 * One SillyTavern chat, by SillyTavern's own keys: the character's avatar file ([characterId])
 * and the chat file name without `.jsonl` ([chatFile]).
 */
data class ChatRef(val characterId: String, val chatFile: String)

/**
 * The Chats tab's list: [visible] rows, and how many of SillyTavern's chats are hidden in the
 * app ([hiddenCount]; hidden entries for chats that no longer exist don't count).
 */
data class ChatList(val visible: List<RecentChat>, val hiddenCount: Int)
