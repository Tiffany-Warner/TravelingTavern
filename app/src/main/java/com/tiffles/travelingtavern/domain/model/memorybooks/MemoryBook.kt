package com.tiffles.travelingtavern.domain.model.memorybooks

/**
 * A chat's Memory Book as Memory Books sees it. [name]: the lorebook it saves into (null: none
 * yet, or it no longer exists); [manual]: picked in Memory Books (Manual mode) rather than the
 * chat's lorebook. [boundary]: the last message id in a memory (null: none yet); [messageCount]:
 * messages in the chat. [processing]: Memory Books is making a memory for the open chat.
 * [previews]: it shows each memory for review first; [overlapAllowed]: it makes a memory that
 * overlaps an earlier one. [profile]: the name of the profile this chat's memories use (the
 * chat's own pick, else the default). [entries]: its entries in the book. [canMakeSummary]: a
 * Memory Books version the app can start a summary in. [chatLorebook]: the lorebook tied to the chat
 * (null: none), which in Manual mode can be another one than [name].
 */
data class MemoryBook(
    val name: String?,
    val manual: Boolean,
    val boundary: Int?,
    val messageCount: Int,
    val processing: Boolean,
    val previews: Boolean,
    val overlapAllowed: Boolean,
    val profile: String?,
    val entries: List<MemoryEntry>,
    val canMakeSummary: Boolean = false,
    val chatLorebook: String? = null
) {
    /** Messages after the boundary, which the next memory would cover. */
    val newMessages: Int get() = (messageCount - 1 - (boundary ?: -1)).coerceAtLeast(0)
}

/**
 * One entry Memory Books made: a memory, summary, tracker or clip ([kind]). [title] keeps Memory
 * Books' own parts apart from the words the user edits. Messages [firstMessage]–[lastMessage] and
 * [chatFile] only on memories; [tier] only on summaries (1 Arc, 2 Chapter, 3 Book …).
 */
data class MemoryEntry(
    val uid: Int,
    val kind: MemoryKind,
    val title: MemoryTitle,
    val content: String,
    val keywords: List<String>,
    val enabled: Boolean,
    val firstMessage: Int? = null,
    val lastMessage: Int? = null,
    val chatFile: String? = null,
    val tier: Int? = null
)

enum class MemoryKind { Memory, Summary, Tracker, Clip }
