package com.tiffles.travelingtavern.domain.model.memorybooks

import kotlin.time.TimeMark

/**
 * One of Memory Books' jobs for the page's open chat [chat]: making a memory, a summary or a side
 * prompt ([kind], named by [title] when it isn't a memory). Messages [firstMessage]–[lastMessage]
 * when Memory Books shows them; [started] when it started (null when unknown); [error]: why a
 * failed job failed, in Memory Books' words.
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
    val chat: MemoryChat
)

/**
 * Where a job is. A job ready for review isn't one of these: its review is the open memory preview
 * (Memory Books opens it only while the job's chat is open).
 */
enum class MemoryJobState { Making, Waiting, Failed }

/** A memory, or something else Memory Books makes (a summary, a side prompt). */
enum class MemoryJobKind { Memory, Other }
