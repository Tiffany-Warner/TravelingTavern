package com.tiffles.travelingtavern.domain.model.memorybooks

/**
 * Something Memory Books asks about [chat] that the app asks in its place. [id] is the app's own, unique for
 * the whole app session. Messages are counted as SillyTavern does, from 0.
 */
sealed interface MemoryQuestion {
    val id: Long
    val chat: MemoryChat

    /**
     * A memory has no lorebook to go in: the chat has none, or [missingBook] can't be opened. [messages]: those the
     * memory is due of; null when something else needs the lorebook. [isManual]: Memory Books' Manual mode, where
     * the lorebook is a setting of its own instead of the chat's.
     */
    data class NeedsLorebook(
        override val id: Long,
        override val chat: MemoryChat,
        val missingBook: String?,
        val messages: IntRange?,
        val isManual: Boolean
    ) : MemoryQuestion

    /**
     * Whether to make a memory of [messages]. [isLong]: they are over Memory Books' limit for a warning. [isWaiting]:
     * Memory Books' own window waits for the answer; else the memory still has to be asked for after a yes.
     */
    data class ConfirmMemory(
        override val id: Long,
        override val chat: MemoryChat,
        val messages: IntRange,
        val isLong: Boolean,
        val tokens: Int?,
        val profile: String?,
        val isWaiting: Boolean
    ) : MemoryQuestion

    /** There are [count] entries a summary of [kind] can be made from. */
    data class SuggestSummary(
        override val id: Long,
        override val chat: MemoryChat,
        val kind: SummaryKind,
        val count: Int
    ) : MemoryQuestion

    /** A memory of [messages] was saved while the chat changed: whether the next one starts at [next]. */
    data class ProgressPending(
        override val id: Long,
        override val chat: MemoryChat,
        val messages: IntRange,
        val next: Int
    ) : MemoryQuestion

    /**
     * SillyTavern's page ended while the summary [title], maybe made in another chat, was being saved in [lorebook].
     * [isUnsure]: Memory Books can't tell any more whether it is there, so it can't finish it either.
     */
    data class UnfinishedSummary(
        override val id: Long,
        override val chat: MemoryChat,
        val kind: SummaryKind,
        val title: String,
        val lorebook: String,
        val isUnsure: Boolean
    ) : MemoryQuestion

    /** Messages that [count] memories were made from are deleted: whether those memories go too. */
    data class RollBackMemories(override val id: Long, override val chat: MemoryChat, val count: Int) : MemoryQuestion

    /** The summaries [titles] were made from the memories about to be deleted, and would go with them. */
    data class RollBackSummaries(override val id: Long, override val chat: MemoryChat, val titles: List<String>) : MemoryQuestion
}

/** The user's answer to a [MemoryQuestion]. */
sealed interface MemoryAnswer {
    /** Not now, for every question: nothing is made, moved or deleted. */
    data object Later : MemoryAnswer

    /** [MemoryQuestion.NeedsLorebook]: keep the chat's memories in lorebook [name]. */
    data class Lorebook(val name: String) : MemoryAnswer

    /** [MemoryQuestion.NeedsLorebook]: look for the missing lorebook again. */
    data object LookAgain : MemoryAnswer

    /** [MemoryQuestion.ConfirmMemory]: make it. */
    data object Make : MemoryAnswer

    /** [MemoryQuestion.ConfirmMemory]: the user picks fewer messages instead. */
    data object FewerMessages : MemoryAnswer

    /** [MemoryQuestion.SuggestSummary]: the user picks what it is made from. */
    data object ChooseSources : MemoryAnswer

    /** [MemoryQuestion.ProgressPending]: the next memory starts after the saved one. */
    data object MoveOn : MemoryAnswer

    /** [MemoryQuestion.ProgressPending]: the next memory starts where it would have before. */
    data object KeepPlace : MemoryAnswer

    /** [MemoryQuestion.UnfinishedSummary]: save it. Nothing is sent to the model. */
    data object SaveSummary : MemoryAnswer

    /** [MemoryQuestion.UnfinishedSummary]: the user looks after it; don't ask again. */
    data object ForgetSummary : MemoryAnswer

    /** [MemoryQuestion.RollBackMemories]: delete only the memories the messages are part of. */
    data object DeleteAffected : MemoryAnswer

    /** [MemoryQuestion.RollBackMemories]: delete those and every newer memory. */
    data object DeleteAllNewer : MemoryAnswer

    /** [MemoryQuestion.RollBackSummaries]: delete the summaries, and with them the memories. */
    data object DeleteSummaries : MemoryAnswer
}
