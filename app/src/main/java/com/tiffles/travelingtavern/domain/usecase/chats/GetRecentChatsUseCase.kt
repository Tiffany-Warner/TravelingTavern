package com.tiffles.travelingtavern.domain.usecase.chats

import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.chats.ChatActivity
import com.tiffles.travelingtavern.domain.model.chats.ChatList
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.RecentChat
import com.tiffles.travelingtavern.domain.model.chats.ref
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.HiddenChatsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Instant
import javax.inject.Inject

/**
 * The Chats tab's rows: one per chat (a character with two chats has two rows), sorted by
 * last message (newest first), without untouched chats ([isUntouched]) and without the chats
 * hidden in the app. At most [RECENT_CHATS_LIMIT] rows. Null until SillyTavern has reported
 * both lists.
 */
class GetRecentChatsUseCase @Inject constructor(
    private val repository: CharacterRepository,
    private val hiddenChats: HiddenChatsRepository
) {
    operator fun invoke(): Flow<ChatList?> =
        combine(repository.characters, repository.chatActivity, hiddenChats.hiddenChats) { characters, activity, hidden ->
            recentChats(characters, activity)?.let { chats -> splitHidden(chats, hidden) }
        }
}

/**
 * Hidden entries match rows by SillyTavern's keys, so an entry for a chat that no longer exists
 * matches nothing: it neither hides a row nor counts as hidden.
 */
private fun splitHidden(chats: List<RecentChat>, hidden: Set<ChatRef>): ChatList {
    val (hiddenRows, visible) = chats.partition { chat -> chat.ref in hidden }
    return ChatList(visible = visible, hiddenCount = hiddenRows.size)
}

/**
 * Rows the Chats tab shows at most. `bridge.js` asks SillyTavern for this many plus one per
 * character (`recentChatsMax`), so untouched chats dropped here (usually at most one per
 * character) don't push real ones out.
 */
internal const val RECENT_CHATS_LIMIT = 100

/**
 * Whether the user never wrote in [chat]: it's empty, or holds only the greeting SillyTavern
 * saves when it opens a character with no chat (always the first message), unless SillyTavern marks
 * that message as changed. When the count or the greeting is unknown the chat counts as touched, so a
 * chat the user wrote in still shows.
 */
private fun isUntouched(chat: ChatActivity, character: CharacterSummary): Boolean = when (chat.messageCount) {
    0 -> true
    1 -> !chat.isTouched && character.hasGreeting == true
    else -> false
}

/** [activity] comes newest file first, as SillyTavern sends it; the cut keeps that order. */
private fun recentChats(
    characters: List<CharacterSummary>?,
    activity: List<ChatActivity>?
): List<RecentChat>? {
    if (characters == null || activity == null) return null
    val charactersById = characters.associateBy { it.id }
    return activity
        .mapNotNull { chat ->
            // Chats for a character that's no longer in the library are skipped.
            val character = charactersById[chat.characterId] ?: return@mapNotNull null
            if (isUntouched(chat, character)) return@mapNotNull null
            RecentChat(character, chat.lastMessage, chat.lastMessageAt, chat.chatFile)
        }
        .take(RECENT_CHATS_LIMIT)
        .sortedWith(
            compareByDescending<RecentChat, Instant?>(nullsFirst()) { it.lastMessageAt }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.character.name }
        )
}
