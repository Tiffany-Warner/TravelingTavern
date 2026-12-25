package com.tiffles.travelingtavern.ui.chat.continuechat

import com.tiffles.travelingtavern.domain.model.chats.NewChatResult
import com.tiffles.travelingtavern.domain.model.memorybooks.PendingReview
import com.tiffles.travelingtavern.ui.memorybooks.memories.MakeMemoryBlock

/** What the Memories card says about the chat's memories. */
sealed interface MemoriesCard {
    data object Loading : MemoriesCard

    /** The page was loaded anew, and with it everything read before. Start doesn't wait for this one. */
    data object Rereading : MemoriesCard

    /** Couldn't be read, or not in time. */
    data object Failed : MemoriesCard

    /** Memory Books is off or missing. The chat's own [lorebook], if it has one, comes along. */
    data class Off(val lorebook: String?) : MemoriesCard

    /** No Memory Book. [manual]: Memory Books' Manual mode, where it is picked there. */
    data class NoBook(val manual: Boolean) : MemoriesCard

    /**
     * What is on in the Memory Book, and how many of the chat's messages, the last ones, aren't in a memory
     * yet. [noneCovered]: none of them is. [first]: a memory of those, made first; null when there is nothing
     * to make one of.
     */
    data class Book(
        val memories: Int,
        val summaries: Int,
        val trackers: Int,
        val clips: Int,
        val uncovered: Int,
        val noneCovered: Boolean,
        val first: MemoryFirst? = null
    ) : MemoriesCard {
        val isEmpty: Boolean get() = memories + summaries + trackers + clips == 0
    }
}

/** Make a memory first, on the Memories card. */
sealed interface MemoryFirst {
    /** The button; off while there is a [block]. [hasFailed]: the last one wasn't made. */
    data class Offer(val block: MakeMemoryBlock? = null, val hasFailed: Boolean = false) : MemoryFirst

    /**
     * It is being made: of the [lastMessages] last messages, or of [messages] when those aren't the last ones.
     * Both null: not known. [isReviewed]: the user reviews it before it is saved. [hasJob]: Memory Books makes
     * it in its job queue, so it goes to its own chat whichever one is open. [isAsking]: it goes on only once
     * a SillyTavern pop-up is answered.
     */
    data class Making(
        val lastMessages: Int?,
        val messages: IntRange?,
        val isReviewed: Boolean,
        val hasJob: Boolean = false,
        val isAsking: Boolean = false
    ) : MemoryFirst

    /** It waits for the user's review. */
    data object InReview : MemoryFirst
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

    /**
     * Start, though a memory of this chat is being made, or waits for its review ([inReview]). [canStart] false:
     * without Memory Books' job queue it would be noted in the new chat, so the only answer is to wait.
     */
    data class WithoutNewMemory(val inReview: Boolean, val canStart: Boolean) : ContinueChatQuestion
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

    /** What Start asks first while a memory is on its way, or null. */
    val newMemoryQuestion: ContinueChatQuestion.WithoutNewMemory?
        get() = when (val first = (card as? MemoriesCard.Book)?.first) {
            is MemoryFirst.Making -> ContinueChatQuestion.WithoutNewMemory(inReview = false, canStart = first.hasJob)
            MemoryFirst.InReview -> ContinueChatQuestion.WithoutNewMemory(inReview = true, canStart = true)
            is MemoryFirst.Offer, null -> null
        }
}

/** One-shot events of the screen. */
sealed interface ContinueChatEvent {
    /** The user goes back. */
    data object Leave : ContinueChatEvent

    /** The page has the new chat open, and Chat underneath follows it. */
    data object Started : ContinueChatEvent

    /** The new chat is saved as [chatFile]; Chat has to open it. */
    data class OpenChat(val chatFile: String) : ContinueChatEvent

    /** The user wants to see the memory waiting for [review]. */
    data class OpenReview(val review: PendingReview) : ContinueChatEvent
}
