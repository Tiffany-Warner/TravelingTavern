package com.tiffles.travelingtavern.ui.chat.continuechat

import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksAvailability
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryCommand
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJob
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.PendingReview
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.SummariesRepository
import com.tiffles.travelingtavern.domain.repository.isChatLoading
import com.tiffles.travelingtavern.ui.memorybooks.memories.MakeMemoryBlock
import com.tiffles.travelingtavern.ui.memorybooks.memories.MakeMemoryFailure
import com.tiffles.travelingtavern.ui.memorybooks.memories.MemoryActivity
import com.tiffles.travelingtavern.ui.memorybooks.memories.MemoryAttempt
import com.tiffles.travelingtavern.ui.memorybooks.memories.MemoryMaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * The Memories card of Continue in a new chat, for character [characterId]'s chat [chatFile]: which memories
 * come along, read again whenever they may have changed, and the memory the user has made first. One memory
 * per tap; nothing is made or tried again by itself.
 */
internal class MemoriesToBring(
    private val memoryBooks: MemoryBooksRepository,
    summaries: SummariesRepository,
    private val lorebooks: LorebookRepository,
    private val chat: ChatSessionRepository,
    private val characterId: String,
    private val chatFile: String,
    private val scope: CoroutineScope
) {
    private val loaded = MutableStateFlow<Loaded>(Loaded.Reading(again = false))
    private val maker = MemoryMaker(memoryBooks, summaries, chat, characterId, chatFile, scope) { bookRead }

    val card: StateFlow<MemoriesCard> =
        combine(loaded, maker.activity, memoryBooks.memoryCommand, memoryBooks.preview, maker.attempt) { loaded, now, command, preview, attempt ->
            when (loaded) {
                is Loaded.Reading -> if (loaded.again) MemoriesCard.Rereading else MemoriesCard.Loading
                Loaded.Failed -> MemoriesCard.Failed
                is Loaded.Off -> MemoriesCard.Off(loaded.lorebook)
                is Loaded.Book -> loaded.book.toCard(first(loaded.book, now, command, preview, attempt))
            }
        }.stateIn(scope, SharingStarted.Eagerly, MemoriesCard.Loading)

    /**
     * What Start asks first while a memory of this chat is on its way, or null. Also when the memories couldn't
     * be read: without a job, a memory that ends in another chat is noted there.
     */
    val question: StateFlow<ContinueChatQuestion.WithoutNewMemory?> =
        combine(card, maker.activity, memoryBooks.memoryCommand) { card, now, command ->
            when (val first = (card as? MemoriesCard.Book)?.first) {
                is MemoryFirst.Making -> ContinueChatQuestion.WithoutNewMemory(canStart = first.hasJob, isAsking = first.isAsking)
                MemoryFirst.InReview -> ContinueChatQuestion.WithoutNewMemory(inReview = true)
                is MemoryFirst.Offer, null ->
                    if (command.isHere() && now.memoryJob == null) ContinueChatQuestion.WithoutNewMemory(canStart = false, isAsking = now.popupWaiting) else null
            }
        }.stateIn(scope, SharingStarted.Eagerly, null)

    /** The memory of this chat waiting for the user's review, or null. */
    val review: PendingReview? get() = memoryBooks.preview.value?.takeIf { it.isMemoryHere() }

    private var readJob: Job? = null
    private var checkJob: Job? = null

    /** Whether the last read that wasn't replaced by another one found something. */
    private var isFresh = false

    init {
        read()
        scope.launch { maker.changes.collect { refresh() } }
        scope.launch {
            memoryBooks.bookChanged.collect { name ->
                val shown = bookRead?.name
                if (shown == null || shown == name) refresh()
            }
        }
        scope.launch { maker.commandOver.collect { maker.onCommandOver(::readAgain) } }
    }

    /** Reads the memories, with the spinner. [again]: the page was loaded anew, so what was read before may no longer hold. */
    fun read(again: Boolean = false) {
        loaded.value = Loaded.Reading(again)
        load()
    }

    fun readIfFailed() {
        if (loaded.value == Loaded.Failed) read()
    }

    /** Reads again behind what is shown; a failure keeps it. */
    fun refresh() = load()

    /** [checks]: how often this was asked again because Memory Books was still busy. */
    private fun load(checks: Int = 0) {
        readJob?.cancel()
        checkJob?.cancel()
        readJob = scope.launch {
            val found = withTimeoutOrNull(READ_LIMIT) { memories() }
            isFresh = found != null
            if ((found as? Loaded.Book)?.book?.processing == true) checkAgain(checks)
            if (found != null) loaded.value = found else if (loaded.value is Loaded.Reading) loaded.value = Loaded.Failed
        }
    }

    private fun checkAgain(checks: Int) {
        checkJob = scope.launch { if (maker.shouldCheckAgain(checks)) load(checks + 1) }
    }

    /** The page is loading, or has another chat open: whatever was read, or was being made, is from before. */
    fun onPageLost() {
        if (loaded.value !is Loaded.Reading) read(again = true)
    }

    /** Null when they couldn't be read. */
    private suspend fun memories(): Loaded? {
        chat.pageChat.first { it?.characterId == characterId && it.chatFile == chatFile }
        val availability = memoryBooks.availability.first { it != MemoryBooksAvailability.Checking }
        return if (availability == MemoryBooksAvailability.On) {
            memoryBooks.memoryBook(characterId, chatFile, READ_LIMIT).getOrNull()?.let { Loaded.Book(it) }
        } else {
            lorebooks.chatLorebook(characterId, chatFile, READ_LIMIT).getOrNull()?.let { Loaded.Off(it.name) }
        }
    }

    /** The tap on Make a memory first. */
    fun makeFirst() {
        val book = bookRead ?: return
        val offer = (card.value as? MemoriesCard.Book)?.first as? MemoryFirst.Offer ?: return
        if (offer.block != null) return
        scope.launch { maker.make(book) }
    }

    /** Reads the book again and waits for it; null when it couldn't be read. */
    private suspend fun readAgain(): MemoryBook? {
        refresh()
        do {
            val job = readJob
            job?.join()
        } while (readJob !== job)
        return bookRead.takeIf { isFresh }
    }

    private val bookRead: MemoryBook? get() = (loaded.value as? Loaded.Book)?.book

    /** The card's part about a memory made first; null when every message is in one and nothing runs. */
    private fun first(book: MemoryBook, now: MemoryActivity, command: MemoryCommand?, preview: PendingReview?, attempt: MemoryAttempt): MemoryFirst? {
        if (book.name == null) return null
        val block = maker.state(book, now).block
        val job = now.memoryJob
        return when {
            preview.isMemoryHere() -> MemoryFirst.InReview
            job != null -> making(book, job.messages, attempt).copy(hasJob = true)
            attempt.isRunning || command.isHere() -> making(book, command?.messages, attempt).copy(isAsking = now.popupWaiting)
            // Another chat's memory: Memory Books takes no second one until it is done.
            block == MakeMemoryBlock.MemoryRunning && command != null -> offer(book, MakeMemoryBlock.OtherRunning, attempt)
            block == MakeMemoryBlock.MemoryRunning -> making(book, null, attempt)
            else -> offer(book, block, attempt)
        }
    }

    private fun offer(book: MemoryBook, block: MakeMemoryBlock?, attempt: MemoryAttempt): MemoryFirst? =
        if (book.newMessages == 0) {
            null
        } else {
            val failure = maker.failureFor(book, attempt)
            MemoryFirst.Offer(block, hasFailed = failure != null, isChatLoading = failure == MakeMemoryFailure.ChatLoading)
        }

    /** [messages]: the ones the memory is of, when Memory Books says so. Else it is of all that were in none when it started. */
    private fun making(book: MemoryBook, messages: IntRange?, attempt: MemoryAttempt): MemoryFirst.Making {
        val isLast = messages == null || messages.last == book.messageCount - 1
        val count = messages?.count() ?: attempt.messages.takeIf { attempt.isRunning } ?: book.newMessages.takeIf { it > 0 }
        return MemoryFirst.Making(lastMessages = count.takeIf { isLast }, messages = messages.takeIf { !isLast }, isReviewed = book.previews)
    }

    private val MemoryJob.messages: IntRange? get() = firstMessage?.let { first -> lastMessage?.let { first..it } }

    /** A tracker's review isn't one: its title can't be changed. */
    private fun PendingReview?.isMemoryHere() = this is MemoryPreview && !titleLocked && chat.isHere()

    private fun MemoryChat.isHere() = characterId == this@MemoriesToBring.characterId && chatFile == this@MemoriesToBring.chatFile

    private fun MemoryCommand?.isHere() =
        this != null && chat.characterId == this@MemoriesToBring.characterId && chat.chatFile == this@MemoriesToBring.chatFile

    /** What the last read found. */
    private sealed interface Loaded {
        data class Reading(val again: Boolean) : Loaded
        data object Failed : Loaded
        data class Off(val lorebook: String?) : Loaded
        data class Book(val book: MemoryBook) : Loaded
    }

    companion object {
        /** For one read, the page's loading included. */
        val READ_LIMIT = 20.seconds
    }
}

private fun MemoryBook.toCard(first: MemoryFirst?): MemoriesCard {
    if (name == null) return MemoriesCard.NoBook(manual)
    val on = entries.filter { it.enabled }.groupingBy { it.kind }.eachCount()
    fun count(kind: MemoryKind) = on[kind] ?: 0
    return MemoriesCard.Book(
        memories = count(MemoryKind.Memory),
        summaries = count(MemoryKind.Summary),
        trackers = count(MemoryKind.Tracker),
        clips = count(MemoryKind.Clip),
        uncovered = newMessages,
        noneCovered = boundary == null,
        first = first
    )
}
