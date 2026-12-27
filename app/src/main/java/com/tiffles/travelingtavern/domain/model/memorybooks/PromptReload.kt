package com.tiffles.travelingtavern.domain.model.memorybooks

/**
 * Where the SillyTavern page reload after a memory prompt save stands. Memory Books keeps its
 * prompts from its first read until the page reloads, so a saved prompt is used after the reload.
 */
sealed interface PromptReload {
    /** Nothing waiting: no prompt saved since, or its reload is done. */
    data object Idle : PromptReload

    /** Saved; the reload starts in a moment (a few saves close together make one reload). */
    data object Pending : PromptReload

    /** Saved; the reload waits for [reason] to end, so nothing is lost. */
    data class Waiting(val reason: PromptReloadWait) : PromptReload

    data object Reloading : PromptReload

    /** The page is parked, loading or unreachable: the new text is used when it next loads. */
    data object NextLoad : PromptReload
}

/** What a reload after a prompt save waits for. */
enum class PromptReloadWait {
    /** A reply running, or its save (or another chat save). */
    Reply,

    /** Memory Books making a memory (a job making or queued, or its direct path). */
    Memory,

    /** Review memory open: its memory would be lost. */
    Review,

    /** A message open in SillyTavern's editor: the edit would be lost. */
    Edit,

    /** A picture being made for the chat: a reload would lose it. */
    Picture
}
