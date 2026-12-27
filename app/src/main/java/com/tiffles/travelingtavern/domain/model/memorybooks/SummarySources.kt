package com.tiffles.travelingtavern.domain.model.memorybooks

/** The kinds of summary Memory Books makes, each from entries of the one before it ([source]; an Arc from memories). */
enum class SummaryKind {
    Arc, Chapter, Book, Legend, Series, Epic;

    /** Memory Books' number for it: 1 Arc … 6 Epic. */
    val tier: Int get() = ordinal + 1

    /** The kind it is made from; null for an Arc, which is made from memories. */
    val source: SummaryKind? get() = entries.getOrNull(ordinal - 1)
}

/**
 * One entry a summary can be made from. [kind]: null for a memory, else the summary it is. Messages
 * [firstMessage]–[lastMessage] and [chatFile] only on memories; [madeFrom], how many entries it was
 * made from, only on summaries (null when Memory Books didn't note it).
 */
data class SummarySource(
    val uid: Int,
    val kind: SummaryKind?,
    val title: MemoryTitle,
    val firstMessage: Int? = null,
    val lastMessage: Int? = null,
    val chatFile: String? = null,
    val madeFrom: Int? = null
)

/**
 * What summaries of a chat can be made from: the available entries of its Memory Book [book] (null:
 * none), in Memory Books' order. [otherChats]: the book also holds other chats' memories.
 * [minimums]: how many available entries Memory Books wants for each kind. [review]: it shows
 * summaries for review before it saves them. [busy]: it is making something for this chat.
 * [canMake]: a Memory Books version the app can start a summary in.
 */
data class SummarySources(
    val canMake: Boolean,
    val book: String?,
    val manual: Boolean,
    val sources: List<SummarySource>,
    val otherChats: Boolean,
    val minimums: Map<SummaryKind, Int>,
    val review: Boolean,
    val busy: Boolean
) {
    /** The entries a summary of [kind] can be made from. */
    fun forKind(kind: SummaryKind): List<SummarySource> = sources.filter { it.kind == kind.source }
}

/**
 * One summary to make, exactly as the user saw it: from [entries] of [book], turning them off
 * afterwards when [originalsOff], reviewed before saving when [review].
 */
data class SummaryRequest(
    val characterId: String,
    val chatFile: String,
    val book: String,
    val kind: SummaryKind,
    val entries: List<SummarySource>,
    val originalsOff: Boolean,
    val review: Boolean
)

/**
 * The summary of [kind] started last, for [characterId]'s chat [chatFile], and what is known about it.
 * [followed]: the app is still watching for how it ends, which can go on after it can't be told.
 */
data class SummaryRun(
    val characterId: String,
    val chatFile: String,
    val kind: SummaryKind,
    val state: SummaryRunState,
    val followed: Boolean = state == SummaryRunState.Running
)

enum class SummaryRunState {
    /** Started; nothing seen of it yet. */
    Running,

    /** The new summary is in the book. */
    Saved,

    /** Memory Books showed an error. */
    Failed,

    /**
     * Neither a new summary nor an error was seen: it may have been made or not, or still be running.
     * The real end takes its place if it shows later.
     */
    Unknown
}
