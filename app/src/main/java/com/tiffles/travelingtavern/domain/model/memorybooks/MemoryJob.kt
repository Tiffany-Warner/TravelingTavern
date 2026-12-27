package com.tiffles.travelingtavern.domain.model.memorybooks

import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import kotlin.time.TimeMark

/**
 * One of Memory Books' jobs for the page's open chat [chat]: making a memory, a summary or a side
 * prompt ([kind], named by [title] when it isn't a memory). Messages [firstMessage]–[lastMessage]
 * when Memory Books shows them; [started] when it started (null when unknown); [error]: why a
 * failed job failed, in Memory Books' words. [sourcesChanged]: a summary Memory Books won't save,
 * because its memories changed after it started; trying it again can't help, only a new one.
 * [summary]: the kind of summary it makes, null for a memory or a side prompt.
 */
data class MemoryJob(
    val id: String,
    val state: MemoryJobState,
    val kind: MemoryJobKind,
    val title: String,
    val firstMessage: Int?,
    val lastMessage: Int?,
    val started: TimeMark?,
    val error: String?,
    val chat: MemoryChat,
    val sourcesChanged: Boolean = false,
    val summary: SummaryKind? = null
) {
    /** False for side prompts, which run on their own after a memory or every few messages. */
    val isMemoryOrSummary: Boolean get() = kind == MemoryJobKind.Memory || summary != null
}

/**
 * Where a job is. A job ready for review isn't one of these: its review is the open memory preview
 * (Memory Books opens it only while the job's chat is open).
 */
enum class MemoryJobState { Making, Waiting, Failed }

/** A memory [chat] asked Memory Books for: messages [messages], or null for everything after its last memory. */
data class MemoryCommand(val chat: OpenChat, val messages: IntRange?)

/** A memory, or something else Memory Books makes (a summary, a side prompt). */
enum class MemoryJobKind { Memory, Other }
