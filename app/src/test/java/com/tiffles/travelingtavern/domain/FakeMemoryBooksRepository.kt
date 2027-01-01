package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksAvailability
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryCommand
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJob
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreviewAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryQuestion
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryScene
import com.tiffles.travelingtavern.domain.model.memorybooks.PendingReview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryCard
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryPreviewAnswer
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Duration

/** An in-memory [MemoryBooksRepository]: tests set [preview] and [jobs], and decide each answer's result ([failure]). */
class FakeMemoryBooksRepository : MemoryBooksRepository {
    override val preview = MutableStateFlow<PendingReview?>(null)

    val answers = mutableListOf<Pair<Long, MemoryPreviewAnswer>>()
    val summaryAnswers = mutableListOf<Pair<Long, SummaryPreviewAnswer>>()
    val claimed = mutableSetOf<Long>()

    /** The next answer's result; null: success. */
    var failure: MemoryBooksFailure? = null

    /** When set, answers wait for it to complete. */
    var gate: CompletableDeferred<Unit>? = null

    override fun claimReview(id: Long): Boolean = claimed.add(id)

    override fun requestReview(id: Long) {
        claimed.remove(id)
    }

    override suspend fun answer(id: Long, answer: MemoryPreviewAnswer): Result<Unit> {
        answers += id to answer
        gate?.await()
        return failure?.let { Result.failure(MemoryBooksException(it)) } ?: Result.success(Unit)
    }

    override suspend fun answerSummaries(id: Long, answer: SummaryPreviewAnswer): Result<Unit> {
        summaryAnswers += id to answer
        gate?.await()
        return failure?.let { Result.failure(MemoryBooksException(it)) } ?: Result.success(Unit)
    }

    /** What Memory Books asks; an answer that works closes it, as the page does. Answers wait for [gate]. */
    override val question = MutableStateFlow<MemoryQuestion?>(null)
    val questionAnswers = mutableListOf<Pair<Long, MemoryAnswer>>()

    override suspend fun answerQuestion(id: Long, answer: MemoryAnswer): Result<Unit> {
        questionAnswers += id to answer
        gate?.await()
        failure?.let { return Result.failure(MemoryBooksException(it)) }
        question.value = null
        return Result.success(Unit)
    }

    override val jobs = MutableStateFlow<List<MemoryJob>>(emptyList())
    override val dismissedJobNotices = MutableStateFlow<Set<String>>(emptySet())
    val canceled = mutableListOf<String>()
    val retried = mutableListOf<String>()

    override fun dismissFailedJob(id: String) = jobs.update { list -> list.filterNot { it.id == id } }

    override fun dismissJobNotice(id: String) = dismissedJobNotices.update { it + id }

    override suspend fun cancelJob(id: String): Result<Unit> {
        canceled += id
        return failure?.let { Result.failure(MemoryBooksException(it)) } ?: Result.success(Unit)
    }

    override suspend fun retryJob(id: String): Result<Unit> {
        retried += id
        return failure?.let { Result.failure(MemoryBooksException(it)) } ?: Result.success(Unit)
    }

    /** Each Make a memory: its first and last message (null for "from the last memory"). */
    val made = mutableListOf<Pair<Int?, Int?>>()

    override suspend fun makeMemory(first: Int?, last: Int?): Result<Unit> {
        made += first to last
        failure?.let { return Result.failure(MemoryBooksException(it)) }
        memoryCommand.value = MemoryCommand(OpenChat("Mara.png", "Mara - 1"), if (first != null && last != null) first..last else null)
        return Result.success(Unit)
    }

    /** Set by [makeMemory]; tests set it back to null when Memory Books is done. */
    override val memoryCommand = MutableStateFlow<MemoryCommand?>(null)

    /** Memory Books' chat display settings as saved; every save is kept in [savedDisplays]. */
    var display = MemoryBooksDisplay(line = true, jumpButton = true, clipButton = true)
    val savedDisplays = mutableListOf<MemoryBooksDisplay>()

    override suspend fun display(): Result<MemoryBooksDisplay> =
        failure?.let { Result.failure(MemoryBooksException(it)) } ?: Result.success(display)

    override suspend fun setDisplay(display: MemoryBooksDisplay): Result<MemoryBooksDisplay> {
        failure?.let { return Result.failure(MemoryBooksException(it)) }
        savedDisplays += display
        this.display = display
        return Result.success(display)
    }

    override val pickedMessages = MutableSharedFlow<Int>(extraBufferCapacity = 8)

    /** The page's picking state: null when not picking, else the last marks shown. */
    var pickingLabels: Pair<String, String>? = null
    var shownPick: Triple<Int?, Int?, List<IntRange>>? = null
    var pickingStopped = 0

    override suspend fun startPicking(firstLabel: String, lastLabel: String) {
        pickingLabels = firstLabel to lastLabel
    }

    override suspend fun showPicked(first: Int?, last: Int?, faded: List<IntRange>) {
        shownPick = Triple(first, last, faded)
    }

    override fun stopPicking() {
        pickingLabels = null
        shownPick = null
        pickingStopped++
    }

    override val popupWaiting = MutableStateFlow(false)
    override val available = MutableStateFlow(true)
    override val availability = MutableStateFlow(MemoryBooksAvailability.On)
    override val bookChanged = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** What [memoryBook] answers; [bookFailure] wins when set. Counts reads in [bookReads]. */
    var book: MemoryBook? = null
    var bookFailure: MemoryBooksFailure? = null
    var bookReads = 0

    /** Runs before each [memoryBook] answer: lets a test hold a read open. */
    var beforeBookRead: suspend () -> Unit = {}

    override suspend fun memoryBook(characterId: String, chatFile: String, limit: Duration): Result<MemoryBook> {
        bookReads++
        beforeBookRead()
        bookFailure?.let { return Result.failure(MemoryBooksException(it)) }
        return book?.let { Result.success(it) } ?: Result.failure(MemoryBooksException(MemoryBooksFailure.Failed))
    }

    override suspend fun memories(book: String): Result<List<MemoryEntry>> {
        bookFailure?.let { return Result.failure(MemoryBooksException(it)) }
        return Result.success(this.book?.entries.orEmpty())
    }
}

fun memoryJob(
    id: String = "job-1",
    state: MemoryJobState = MemoryJobState.Making,
    kind: MemoryJobKind = MemoryJobKind.Memory,
    title: String = "Memory",
    chat: MemoryChat = MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = "Mara"),
    error: String? = null,
    summary: SummaryKind? = null
) = MemoryJob(id, state, kind, title, firstMessage = 14, lastMessage = 15, started = null, error = error, chat = chat, summary = summary)

fun memoryPreview(
    id: Long = 1,
    title: String = "The keeper",
    content: String = "Mara met the keeper.",
    keywords: List<String> = listOf("lighthouse"),
    titleLocked: Boolean = false,
    chat: MemoryChat = MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = "Mara"),
    trackerName: String? = null
) = MemoryPreview(id, title, content, keywords, titleLocked, MemoryScene(firstMessage = 1, lastMessage = 9, messageCount = 9), chat, trackerName)

fun summaryCard(index: Int = 0, title: String = "Arc title $index", content: String = "Arc text $index", keywords: List<String> = listOf("harbour"), keep: Boolean = true) =
    SummaryCard(index, title, content, keywords, keep, sources = listOf("[001] - The keeper", "[002] - A ship"))

fun summaryPreview(
    id: Long = 1,
    choices: Boolean = true,
    saved: Int = 0,
    leftOver: Int = 0,
    cards: List<SummaryCard> = listOf(summaryCard(0), summaryCard(1)),
    chat: MemoryChat = MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = "Mara"),
    kind: SummaryKind? = SummaryKind.Arc
) = SummaryPreview(id, tier = kind?.name ?: "Bogen", kind, choices, saved, leftOver, cards, chat)
