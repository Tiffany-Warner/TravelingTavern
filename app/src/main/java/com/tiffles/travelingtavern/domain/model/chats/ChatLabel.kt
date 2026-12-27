package com.tiffles.travelingtavern.domain.model.chats

import java.time.LocalDateTime

/**
 * What tells a character's chats apart in the Chats tab. [name] is the user's own name for the chat, or
 * the one its file was given in SillyTavern; [offshoot] says it was made from another chat; [startedAt] is
 * on the clock of the device that started it. [showTime]: another of the character's chats started that day.
 */
data class ChatLabel(
    val name: String? = null,
    val offshoot: ChatOffshoot? = null,
    val startedAt: LocalDateTime? = null,
    val showTime: Boolean = false
)

/** A chat SillyTavern copied from another one, with the number it gave the copy. */
data class ChatOffshoot(val kind: Kind, val number: Int) {
    enum class Kind { Branch, Checkpoint }
}

/** What a chat file's name says about the chat. All null when it says nothing. */
data class ChatFileInfo(val name: String?, val offshoot: ChatOffshoot?, val startedAt: LocalDateTime?)

/**
 * Reads [chatFile], a chat file name without `.jsonl`. SillyTavern names a new chat
 * `Mara - 2026-12-12@14h19m05s123ms` (older versions: `Mara - 2023-6-5 @14h 19m 05s 123ms`), adds
 * ` imported` to an imported one, and ` - Branch #1` or ` - Checkpoint #1` to a copy. What is left without
 * these and the character's own name (any of [characterNames]) is a name someone gave the file.
 */
fun chatFileInfo(chatFile: String, characterNames: List<String>): ChatFileInfo {
    val offshoot = OFFSHOOT.find(chatFile)
    val base = if (offshoot == null) chatFile else chatFile.removeRange(offshoot.range)
    val date = DATE.find(base)
    val startedAt = date?.toDateTime()
    val rest = if (date == null || startedAt == null) base else base.removeRange(date.range)
    val name = rest.trim { it.isWhitespace() || it == '-' }
    val isCharacter = characterNames.any { it.lettersOnly() == name.lettersOnly() }
    return ChatFileInfo(
        name = name.takeUnless { it.isEmpty() || isCharacter },
        offshoot = offshoot?.toOffshoot(),
        startedAt = startedAt
    )
}

private val OFFSHOOT = Regex("""\s*-\s*(Branch|Checkpoint) #(\d{1,6})$""")

private val DATE = Regex(
    """(\d{4})-(\d{1,2})-(\d{1,2})\s*@\s*(\d{1,2})h\s*(\d{1,2})m(?:\s*(\d{1,2})s)?(?:\s*\d{1,3}ms)?(?:\s+imported)?"""
)

private fun MatchResult.toOffshoot() = ChatOffshoot(ChatOffshoot.Kind.valueOf(groupValues[1]), groupValues[2].toInt())

/** Null when the numbers are no real date, such as month 13. */
private fun MatchResult.toDateTime(): LocalDateTime? {
    val (year, month, day, hour, minute, second) = groupValues.drop(1).map { it.toIntOrNull() ?: 0 }
    return runCatching { LocalDateTime.of(year, month, day, hour, minute, second) }.getOrNull()
}

private operator fun List<Int>.component6(): Int = this[5]

/** SillyTavern drops characters a file name can't have, so names are compared by letters and digits. */
private fun String.lettersOnly(): String = filter { it.isLetterOrDigit() }.lowercase()
