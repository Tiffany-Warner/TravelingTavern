package com.tiffles.travelingtavern.ui.chat.continuechat

import com.tiffles.travelingtavern.domain.model.chats.NewChatResult

/** What the Memories card says about the chat's memories. */
sealed interface MemoriesCard {
    data object Loading : MemoriesCard

    /** Couldn't be read, or not in time. */
    data object Failed : MemoriesCard

    /** Memory Books is off or missing. The chat's own [lorebook], if it has one, comes along. */
    data class Off(val lorebook: String?) : MemoriesCard

    /** No Memory Book. [manual]: Memory Books' Manual mode, where it is picked there. */
    data class NoBook(val manual: Boolean) : MemoriesCard

    /**
     * What is on in the Memory Book, and how many of the chat's messages, the last ones, aren't in a memory
     * yet. [noneCovered]: none of them is.
     */
    data class Book(
        val memories: Int,
        val summaries: Int,
        val trackers: Int,
        val clips: Int,
        val uncovered: Int,
        val noneCovered: Boolean
    ) : MemoriesCard {
        val isEmpty: Boolean get() = memories + summaries + trackers + clips == 0
    }
}

/** One of the card's greetings, the names filled in. [number]: which other greeting; null for the first message. */
data class Greeting(val number: Int?, val text: String)

/** A question over the screen. */
sealed interface ContinueChatQuestion {
    /** Back with something in the field. */
    data object Discard : ContinueChatQuestion

    /** A picked greeting would replace what the user wrote. */
    data class Replace(val greeting: String) : ContinueChatQuestion

    /** Start, though the memories couldn't be read. */
    data object StartWithout : ContinueChatQuestion
}

/**
 * [name]: the character's. [text]: the new chat's first message. [failure]: why the last start made no new
 * chat. While [isStarting] nothing can be changed.
 */
data class ContinueChatUiState(
    val name: String = "",
    val text: String = "",
    val greetings: List<Greeting> = emptyList(),
    val card: MemoriesCard = MemoriesCard.Loading,
    val question: ContinueChatQuestion? = null,
    val isStarting: Boolean = false,
    val failure: NewChatResult.Failed? = null
) {
    val bringsMemories: Boolean get() = (card as? MemoriesCard.Book)?.isEmpty == false
    val canStart: Boolean get() = text.isNotBlank() && card != MemoriesCard.Loading && !isStarting
}

/** One-shot events of the screen. */
sealed interface ContinueChatEvent {
    /** The user goes back. */
    data object Leave : ContinueChatEvent

    /** The page has the new chat open, and Chat underneath follows it. */
    data object Started : ContinueChatEvent

    /** The new chat is saved as [chatFile]; Chat has to open it. */
    data class OpenChat(val chatFile: String) : ContinueChatEvent
}
