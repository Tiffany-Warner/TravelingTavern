package com.tiffles.travelingtavern.ui.memorybooks.memories

import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJob
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRun
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.SummariesRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/** Why Make a memory is off right now. */
enum class MakeMemoryBlock {
    /** A SillyTavern pop-up waits for an answer in the chat. */
    PopupWaiting,

    /** A reply is being written. */
    ReplyRunning,

    /** Memory Books is already making one for this chat. */
    MemoryRunning,

    /** Memory Books is making something else for this chat, such as a summary. */
    OtherRunning,

    /** Nothing after the last memory. */
    NothingNew
}

/**
 * The Make a memory button: off with [block], else it makes a memory from message [from] to the
 * newest with the chat's Memory Books profile [profile]. [working]: the tap is being handed over.
 */
data class MakeMemoryState(val block: MakeMemoryBlock?, val from: Int, val profile: String?, val working: Boolean = false) {
    val enabled: Boolean get() = block == null && !working
}

/** What Memory Books and SillyTavern are doing now. [jobs] and [run]: this chat's. [working]: a Make a memory tap is being handed over. */
data class MemoryActivity(
    val generating: Boolean,
    val jobs: List<MemoryJob>,
    val popupWaiting: Boolean,
    val run: SummaryRun?,
    val working: Boolean
) {
    /** The memory being made for this chat, or waiting its turn. */
    val memoryJob: MemoryJob? get() = jobs.firstOrNull { it.kind == MemoryJobKind.Memory && it.state != MemoryJobState.Failed }
}

/**
 * Make a memory for character [characterId]'s chat [chatFile], for the screens that offer it: whether it can
 * be made, Memory Books' own command, only ever from the user's tap, and noticing that it was saved.
 */
class MemoryMaker(
    private val memoryBooks: MemoryBooksRepository,
    summaries: SummariesRepository,
    chat: ChatSessionRepository,
    private val characterId: String,
    private val chatFile: String
) {
    private val working = MutableStateFlow(false)

    /** This chat's memories when Make a memory was tapped with previews off; null when none is awaited. */
    private var awaitedAfter: Int? = null

    val activity: Flow<MemoryActivity> =
        combine(chat.generating, memoryBooks.jobs, memoryBooks.popupWaiting, summaries.run, working) { generating, jobs, waiting, run, working ->
            MemoryActivity(generating, jobs.filter { it.isHere() }, waiting, run?.takeIf { it.chatFile == chatFile && it.characterId == characterId }, working)
        }

    /**
     * Something ended or started that can change the chat's Memory Book, so it has to be read again: a job
     * that ends (saved, failed or canceled) moves the boundary or adds an entry, and the answer to a pop-up
     * can end what Memory Books was doing. So can Discard in a review, whose job shows nowhere any more.
     */
    val changes: Flow<Unit> = merge(
        memoryBooks.jobs.map { jobs -> jobs.map { it.id to it.state }.toSet() }.distinctUntilChanged().drop(1),
        memoryBooks.popupWaiting.drop(1),
        memoryBooks.preview.map { it?.id }.distinctUntilChanged().drop(1)
    ).map { }

    /** Memory Books is done with a command for this chat. Without a job, nothing else tells that the memory failed. */
    val commandOver: Flow<Unit> =
        memoryBooks.memoryCommand.map { it?.chat.isHere() }.distinctUntilChanged().drop(1).filter { runs -> !runs }.map { }

    /** A command, a job or a review of this chat's memory shows, so [changes] or [commandOver] tells when it is over. */
    private val tellsItself: Boolean
        get() = memoryBooks.memoryCommand.value?.chat.isHere() ||
            (memoryBooks.preview.value as? MemoryPreview)?.let { !it.titleLocked && it.chat.isHere() } == true ||
            memoryBooks.jobs.value.any { it.kind == MemoryJobKind.Memory && it.state != MemoryJobState.Failed && it.isHere() }

    /**
     * For a book read while Memory Books was still busy, with nothing on show here that tells when it is done: waits,
     * each time twice as long, for about 20 minutes in all, and says whether to read it again. [checks]: how often it
     * was read again for this already.
     */
    suspend fun shouldCheckAgain(checks: Int): Boolean {
        if (checks == CHECKS) return false
        delay(CHECK_AFTER * (1 shl checks))
        return !tellsItself
    }

    fun state(book: MemoryBook, now: MemoryActivity): MakeMemoryState {
        val running = now.jobs.filter { it.state != MemoryJobState.Failed }
        val otherRunning = now.run?.state == SummaryRunState.Running || running.any { it.kind != MemoryJobKind.Memory }
        val block = when {
            // Before the others: Memory Books counts as busy while it waits behind its own pop-up.
            now.popupWaiting -> MakeMemoryBlock.PopupWaiting
            now.generating -> MakeMemoryBlock.ReplyRunning
            now.memoryJob != null -> MakeMemoryBlock.MemoryRunning
            otherRunning -> MakeMemoryBlock.OtherRunning
            book.processing -> MakeMemoryBlock.MemoryRunning
            book.newMessages == 0 -> MakeMemoryBlock.NothingNew
            else -> null
        }
        return MakeMemoryState(block = block, from = (book.boundary ?: -1) + 1, profile = book.profile, working = now.working)
    }

    /**
     * Has Memory Books make one from the last memory in [book] to the newest message. A failure when it didn't
     * take the command. Returns once its job shows, or after a moment.
     */
    suspend fun make(book: MemoryBook): Result<Unit> {
        working.value = true
        val before = memoryBooks.jobs.value.map { it.id }.toSet()
        try {
            val result = memoryBooks.makeMemory()
            if (result.isFailure) return result
            if (!book.previews) awaitedAfter = memoriesOfThisChat(book)
            // Memory Books doesn't refuse a second /nextmemory while a job runs: stay off until
            // its job shows (or the book changes), with a bound.
            withTimeoutOrNull(JOB_SHOW_LIMIT) {
                val newJob = memoryBooks.jobs.filter { jobs -> jobs.any { it.id !in before && it.state != MemoryJobState.Failed && it.isHere() } }
                merge<Any>(newJob, memoryBooks.bookChanged).first()
            }
            return result
        } finally {
            working.value = false
        }
    }

    /** True once, when [book] holds the memory awaited since [make] with previews off. */
    fun noticeSaved(book: MemoryBook): Boolean {
        val before = awaitedAfter ?: return false
        if (memoriesOfThisChat(book) <= before) return false
        awaitedAfter = null
        return true
    }

    fun isThisChat(entry: MemoryEntry): Boolean = entry.chatFile == null || entry.chatFile == chatFile

    private fun memoriesOfThisChat(book: MemoryBook): Int = book.entries.count { it.kind == MemoryKind.Memory && isThisChat(it) }

    private fun MemoryJob.isHere(): Boolean = chat.chatFile == chatFile && chat.characterId == characterId

    private fun MemoryChat.isHere(): Boolean = characterId == this@MemoryMaker.characterId && chatFile == this@MemoryMaker.chatFile

    private fun OpenChat?.isHere(): Boolean = this != null && characterId == this@MemoryMaker.characterId && chatFile == this@MemoryMaker.chatFile

    companion object {
        private val JOB_SHOW_LIMIT = 10.seconds

        /** The first wait before a busy Memory Books is asked again, and how often it is asked. */
        val CHECK_AFTER = 5.seconds
        const val CHECKS = 8
    }
}
