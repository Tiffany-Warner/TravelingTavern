package com.tiffles.travelingtavern.domain.usecase.chats

import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.chats.ChatActivity
import com.tiffles.travelingtavern.domain.model.chats.ChatFileInfo
import com.tiffles.travelingtavern.domain.model.chats.ChatLabel
import com.tiffles.travelingtavern.domain.model.chats.ChatList
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.RecentChat
import com.tiffles.travelingtavern.domain.model.chats.chatFileInfo
import com.tiffles.travelingtavern.domain.model.chats.ref
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.ChatNamesRepository
import com.tiffles.travelingtavern.domain.repository.HiddenChatsRepository
import com.tiffles.travelingtavern.domain.repository.chatNameKeys
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Instant
import java.time.LocalDateTime
import javax.inject.Inject

/**
 * The Chats tab's rows: one per chat (a character with two chats has two rows), sorted by
 * last message (newest first), without untouched chats ([isUntouched]) and without the chats
 * hidden in the app. What tells a character's chats apart ([RecentChat.label]) is worked out from the
 * rows that show. At most [RECENT_CHATS_LIMIT] rows. Null until SillyTavern has reported both lists.
 */
class GetRecentChatsUseCase @Inject constructor(
    private val repository: CharacterRepository,
    private val hiddenChats: HiddenChatsRepository,
    private val chatNames: ChatNamesRepository
) {
    operator fun invoke(): Flow<ChatList?> =
        combine(
            repository.characters, repository.chatActivity, hiddenChats.hiddenChats, chatNames.names
        ) { characters, activity, hidden, names ->
            recentChats(characters, activity)
                ?.map { chat -> chat.copy(ownName = chatNameKeys(chat).firstNotNullOfOrNull(names::get)) }
                ?.let { chats -> splitHidden(chats, hidden) }
                ?.let { list -> list.copy(visible = labelled(list.visible)) }
        }
}

/**
 * Gives each chat its label. A character's only chat has none, unless the user named it: a file name alone
 * can hold an old name of the character.
 */
private fun labelled(chats: List<RecentChat>): List<RecentChat> {
    val files = chats.map { it.fileInfo() }
    val byCharacter = chats.indices.groupBy { chats[it].character.id }
    return chats.mapIndexed { index, chat ->
        val file = files[index]
        val others = byCharacter.getValue(chat.character.id) - index
        if (others.isEmpty() && chat.ownName == null) return@mapIndexed chat
        val label = ChatLabel(
            name = chat.ownName ?: file?.name,
            offshoot = file?.offshoot.takeIf { chat.ownName == null },
            startedAt = file?.startedAt,
            showTime = others.any { startedLaterOrEarlierThatDay(files[it]?.startedAt, file?.startedAt) }
        )
        chat.copy(label = label.takeUnless { it == ChatLabel() })
    }
}

/** An avatar file keeps the character's first name (`Mara.png`, `Mara1.png`), and so do the chat files from then. */
private fun RecentChat.fileInfo(): ChatFileInfo? {
    val firstName = character.id.substringBeforeLast('.')
    return chatFile?.let { chatFileInfo(it, listOf(character.name, firstName, firstName.trimEnd { c -> c.isDigit() })) }
}

/** A branch has the very same start as its chat, so the time wouldn't tell those two apart. */
private fun startedLaterOrEarlierThatDay(other: LocalDateTime?, own: LocalDateTime?): Boolean =
    other != null && own != null && other != own && other.toLocalDate() == own.toLocalDate()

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
            RecentChat(character, chat.lastMessage, chat.lastMessageAt, chat.chatFile, chat.chatId)
        }
        .take(RECENT_CHATS_LIMIT)
        .sortedWith(
            compareByDescending<RecentChat, Instant?>(nullsFirst()) { it.lastMessageAt }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.character.name }
        )
}
