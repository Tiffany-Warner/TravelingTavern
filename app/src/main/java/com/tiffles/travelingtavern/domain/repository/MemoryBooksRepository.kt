package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksAvailability
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryCommand
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJob
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreviewAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryQuestion
import com.tiffles.travelingtavern.domain.model.memorybooks.PendingReview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryPreviewAnswer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Why answering a memory preview failed. */
enum class MemoryBooksFailure {
    /** The preview isn't open in the page any more (answered there, closed by Memory Books, or reloaded), or the job has no such button any more. */
    Gone,

    /** Not sent (the session lease refused it), SillyTavern reported an error, or no answer in time. */
    Failed,

    /** That chat isn't the one the page has open, so its Memory Book can't be read. */
    NotOpen,

    /** SillyTavern has a pop-up open, or Memory Books is making something: nothing was started. */
    Busy,

    /** The open chat is still being read: nothing was saved or started. */
    ChatLoading,

    /** Memory Books' prompt file can't be read or isn't its shape: nothing was written. */
    Unreadable,

    /** The prompt was saved elsewhere since the editor opened it, what a summary was to be made from changed, or a review's fields were changed in Memory Books' own pop-up since the app read them: nothing was written. */
    Changed,

    /**
     * A side prompt that runs by itself would keep a custom macro (named in [MemoryBooksException.macros]):
     * Memory Books then never runs it by itself. Nothing was written.
     */
    Macro,

    /**
     * A side prompt's lorebook entry keywords use a custom macro (named in [MemoryBooksException.macros])
     * that its new texts no longer have: Memory Books refuses that too. Nothing was written.
     */
    KeywordMacro
}

/** Carries a [MemoryBooksFailure] inside a [Result]. */
class MemoryBooksException(val failure: MemoryBooksFailure, val macros: List<String> = emptyList()) : Exception(failure.name)

/** Whether it failed only because the open chat is still being read. */
fun Result<*>.isChatLoading(): Boolean = (exceptionOrNull() as? MemoryBooksException)?.failure == MemoryBooksFailure.ChatLoading

/**
 * The Memory Books extension, as its page shows it. The app never makes or saves a memory itself:
 * every answer presses Memory Books' own button through the JS bridge.
 */
interface MemoryBooksRepository {

    /**
     * The memory or summary preview open in the page, or null: none, closed, the page reloaded, or
     * parked by the session lease. A new preview replaces the old one.
     */
    val preview: StateFlow<PendingReview?>

    /**
     * True the first time it is called for preview [id], false after: its review opens once per
     * preview, not again each time Chat shows while it waits.
     */
    fun claimReview(id: Long): Boolean

    /** The next [claimReview] for preview [id] is true again: the user asked to review it on its chat. */
    fun requestReview(id: Long)

    /** Hands [answer] to Memory Books for memory preview [id]. Success means its button was pressed. */
    suspend fun answer(id: Long, answer: MemoryPreviewAnswer): Result<Unit>

    /**
     * Hands [answer] to Memory Books for summary preview [id]. Success means its button was pressed;
     * another round, if one follows, is a new [preview]. Save and Try again may ask the model, so
     * only from a user tap.
     */
    suspend fun answerSummaries(id: Long, answer: SummaryPreviewAnswer): Result<Unit>

    /**
     * What Memory Books asks about the open chat, or null: nothing, answered, another chat opened, the page
     * reloaded, or parked by the session lease.
     */
    val question: StateFlow<MemoryQuestion?>

    /**
     * Hands [answer] to Memory Books for question [id]. A failure other than [MemoryBooksFailure.Busy] and
     * [MemoryBooksFailure.ChatLoading] can mean that Memory Books shows its own window again. Only from a user tap.
     */
    suspend fun answerQuestion(id: Long, answer: MemoryAnswer): Result<Unit>

    /**
     * Memory Books' jobs for the chat the page has open, in its drawer's order; empty when there are
     * none, before the page reports them, after a reload, or while parked. Memory Books lists only
     * the open chat's jobs, so another chat's jobs show again once that chat is open. Without failed ones
     * the user dismissed.
     */
    val jobs: StateFlow<List<MemoryJob>>

    /** Jobs whose "making a memory" notice the user closed (this app session). */
    val dismissedJobNotices: StateFlow<Set<String>>

    /** Closes the notice for job [id]. */
    fun dismissJobNotice(id: String)

    /** Takes failed job [id] off the app's list (this app session). Memory Books' own list keeps it. */
    fun dismissFailedJob(id: String)

    /** Presses Memory Books' Cancel for job [id]: it stops, and nothing is saved. */
    suspend fun cancelJob(id: String): Result<Unit>

    /** Presses Memory Books' Retry for failed job [id]: it makes the memory again. Only from a user tap. */
    suspend fun retryJob(id: String): Result<Unit>

    /**
     * Starts a memory with Memory Books' own command: messages [first]–[last] when both are given,
     * else from the last memory to the newest message. It uses the connected model, so only from a
     * user tap. Success means Memory Books took the command; its job (or its own pop-up) follows.
     */
    suspend fun makeMemory(first: Int? = null, last: Int? = null): Result<Unit>

    /**
     * The last [makeMemory] while Memory Books works on the command itself, else null: a moment with its
     * job queue, until the job shows in [jobs]; without the queue until the memory is saved, failed or
     * refused. Null after a reload and while parked.
     */
    val memoryCommand: StateFlow<MemoryCommand?>

    /** Memory Books' chat display settings. */
    suspend fun display(): Result<MemoryBooksDisplay>

    /** Saves Memory Books' chat display settings in SillyTavern; the result is what is saved now. */
    suspend fun setDisplay(display: MemoryBooksDisplay): Result<MemoryBooksDisplay>

    /** While choosing messages: the id of each message the user taps in the chat. */
    val pickedMessages: Flow<Int>

    /** Starts choosing messages in the chat page; the range's ends get the tags [firstLabel] and [lastLabel]. */
    suspend fun startPicking(firstLabel: String, lastLabel: String)

    /** Shows messages [first]–[last] as chosen (either may be null) and [faded] ranges as already in a memory. */
    suspend fun showPicked(first: Int?, last: Int?, faded: List<IntRange>)

    /** Ends choosing messages and removes every mark from the chat; sent even if the caller goes away. */
    fun stopPicking()

    /** True while Memory Books is installed and on (false until the page has said so, and after a reload). */
    val available: StateFlow<Boolean>

    /**
     * Like [available], but [MemoryBooksAvailability.Checking] until a ready page has said, for at
     * most a short wait; screens that say "Memory Books is off" use it so a reload never shows that.
     */
    val availability: StateFlow<MemoryBooksAvailability>

    /**
     * True while a SillyTavern pop-up waits for an answer in the page, also one whose question the app asks
     * ([question]); the previews the app reviews aren't among them. False after a reload and while parked.
     */
    val popupWaiting: StateFlow<Boolean>

    /** Emits a lorebook's name after it was saved, by Memory Books, the app or full SillyTavern. */
    val bookChanged: Flow<String>

    /**
     * Character [characterId]'s chat [chatFile]'s Memory Book, read fresh. [MemoryBooksFailure.NotOpen]:
     * that chat isn't the page's open chat. [limit]: the longest wait for it, the page's loading included.
     */
    suspend fun memoryBook(characterId: String, chatFile: String, limit: Duration = 10.seconds): Result<MemoryBook>

    /** Memory Books' entries in lorebook [book], read fresh. [MemoryBooksFailure.Gone]: no such lorebook. */
    suspend fun memories(book: String): Result<List<MemoryEntry>>
}
