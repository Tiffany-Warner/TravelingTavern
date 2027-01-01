package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.MemoryChatDto
import com.tiffles.travelingtavern.data.bridge.MemoryJobDto
import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
import com.tiffles.travelingtavern.data.bridge.mappers.toPage
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.di.ApplicationScope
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
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [MemoryBooksRepository] backed by the JS bridge (`memory-books.js`). The page numbers its previews
 * per load; each one the page reports gets an app-wide id here, so a preview after a reload is never
 * taken for one from before it. Jobs come from Memory Books' Jobs drawer, which lists only the open
 * chat's jobs; a job's start is worked out once from the elapsed time the page reports.
 */
@Singleton
class MemoryBooksRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    lease: LeaseStateStore,
    @ApplicationScope private val scope: CoroutineScope
) : MemoryBooksRepository {

    /** A preview as the page reported it, with its app-wide [id]. */
    private class Numbered(val id: Long, val page: BridgeMessage.Preview)

    private val nextId = AtomicLong()
    private val nextRequestId = AtomicLong()
    private val lastClaimed = AtomicLong()
    private val requested = AtomicLong()

    private val numbered: StateFlow<Numbered?> = bridge.memoryPreview
        .map { page -> page?.let { Numbered(nextId.incrementAndGet(), it) } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** A parked page can't answer, so its preview is gone for the app (Use here reloads the page anyway). */
    override val preview: StateFlow<PendingReview?> =
        combine(numbered, lease.status) { current, status -> if (status is LeaseStatus.Parked) null else current?.toDomain() }
            .stateIn(scope, SharingStarted.Eagerly, null)

    override fun claimReview(id: Long): Boolean =
        requested.compareAndSet(id, 0) or (lastClaimed.getAndUpdate { maxOf(it, id) } < id)

    override fun requestReview(id: Long) = requested.set(id)

    override suspend fun answer(id: Long, answer: MemoryPreviewAnswer): Result<Unit> {
        if (preview.value !is MemoryPreview) return failure(MemoryBooksFailure.Gone)
        return pressPreviewButton(id) { requestId, pageId -> send(requestId, pageId, answer) }
    }

    override suspend fun answerSummaries(id: Long, answer: SummaryPreviewAnswer): Result<Unit> {
        if (preview.value !is SummaryPreview) return failure(MemoryBooksFailure.Gone)
        return pressPreviewButton(id) { requestId, pageId ->
            when (answer) {
                is SummaryPreviewAnswer.Save -> client.answerSummaryPreview(requestId, pageId, ACTION_SAVE, answer.cards)
                SummaryPreviewAnswer.TryAgain -> client.answerSummaryPreview(requestId, pageId, ACTION_RETRY, emptyList())
                SummaryPreviewAnswer.Discard -> client.answerSummaryPreview(requestId, pageId, ACTION_DISCARD, emptyList())
            }
        }
    }

    /** Sends an answer for preview [id], while it is still the open one, and waits for the page's result. */
    private suspend fun pressPreviewButton(id: Long, send: suspend (requestId: String, pageId: Int) -> Boolean): Result<Unit> {
        val current = numbered.value?.takeIf { it.id == id && preview.value?.id == id } ?: return failure(MemoryBooksFailure.Gone)
        val requestId = "mb${nextRequestId.incrementAndGet()}"
        val reply = awaitReply({ send(requestId, current.page.id) }) {
            it is BridgeMessage.MemoryPreviewResult && it.requestId == requestId
        } as? BridgeMessage.MemoryPreviewResult
        return outcome("Preview answer", ok = reply?.ok, error = reply?.error)
    }

    /** A question as the page asked it, with the app-wide [id] of its [question]. */
    private class NumberedQuestion(val pageId: Int, val question: MemoryQuestion)

    private val numberedQuestion: StateFlow<NumberedQuestion?> = bridge.memoryQuestion
        .map { page -> page?.toDomain(nextId.incrementAndGet())?.let { NumberedQuestion(page.id, it) } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    override val question: StateFlow<MemoryQuestion?> =
        combine(numberedQuestion, lease.status) { current, status -> current?.question?.takeIf { status !is LeaseStatus.Parked } }
            .stateIn(scope, SharingStarted.Eagerly, null)

    override suspend fun answerQuestion(id: Long, answer: MemoryAnswer): Result<Unit> {
        val current = numberedQuestion.value?.takeIf { it.question.id == id && question.value?.id == id } ?: return failure(MemoryBooksFailure.Gone)
        val requestId = "mbq${nextRequestId.incrementAndGet()}"
        val limit = if (answer == MemoryAnswer.MoveOn || answer == MemoryAnswer.KeepPlace) PROGRESS_TIMEOUT else QUESTION_TIMEOUT
        val send = suspend { client.answerMemoryQuestion(requestId, current.pageId, answer.toPage(), (answer as? MemoryAnswer.Lorebook)?.name) }
        val reply = awaitReply(send, limit) {
            it is BridgeMessage.MemoryQuestionResult && it.requestId == requestId
        } as? BridgeMessage.MemoryQuestionResult
        return outcome("Memory question", ok = reply?.ok, error = reply?.error)
    }

    private val dismissedFailures = MutableStateFlow<Set<String>>(emptySet())

    override val jobs: StateFlow<List<MemoryJob>> =
        combine(bridge.memoryJobs, lease.status, dismissedFailures) { page, status, dismissed ->
            if (status is LeaseStatus.Parked || page?.chat == null) emptyList()
            else page.jobs.mapNotNull { it.toDomain(page.chat) }.filterNot { it.state == MemoryJobState.Failed && it.id in dismissed }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _dismissedJobNotices = MutableStateFlow<Set<String>>(emptySet())
    override val dismissedJobNotices: StateFlow<Set<String>> = _dismissedJobNotices.asStateFlow()

    override fun dismissFailedJob(id: String) = dismissedFailures.update { it + id }

    override fun dismissJobNotice(id: String) = _dismissedJobNotices.update { it + id }

    override suspend fun cancelJob(id: String): Result<Unit> = pressJobButton(id) { requestId -> client.cancelMemoryJob(requestId, id) }

    override suspend fun retryJob(id: String): Result<Unit> = pressJobButton(id) { requestId -> client.retryMemoryJob(requestId, id) }

    private suspend fun pressJobButton(id: String, send: suspend (requestId: String) -> Boolean): Result<Unit> {
        if (jobs.value.none { it.id == id }) return failure(MemoryBooksFailure.Gone)
        val requestId = "mbj${nextRequestId.incrementAndGet()}"
        val reply = awaitReply({ send(requestId) }) {
            it is BridgeMessage.MemoryJobResult && it.requestId == requestId
        } as? BridgeMessage.MemoryJobResult
        return outcome("Memory job action", ok = reply?.ok, error = reply?.error)
    }

    /** The last command sent, by its request. */
    private class SentCommand(val requestId: String, val command: MemoryCommand)

    private val sentCommand = MutableStateFlow<SentCommand?>(null)

    override val memoryCommand: StateFlow<MemoryCommand?> =
        combine(sentCommand, lease.status) { sent, status -> sent?.command?.takeIf { status !is LeaseStatus.Parked } }
            .stateIn(scope, SharingStarted.Eagerly, null)

    init {
        scope.launch { bridge.messages.filterIsInstance<BridgeMessage.MemoryCommandOver>().collect { forgetCommand(it.requestId) } }
        scope.launch { bridge.isReady.collect { ready -> if (!ready) sentCommand.value = null } }
    }

    private fun forgetCommand(requestId: String) = sentCommand.update { if (it?.requestId == requestId) null else it }

    override suspend fun makeMemory(first: Int?, last: Int?): Result<Unit> {
        val requestId = "mbm${nextRequestId.incrementAndGet()}"
        bridge.openChat.value?.let { chat ->
            val messages = if (first != null && last != null) first..last else null
            sentCommand.value = SentCommand(requestId, MemoryCommand(OpenChat(chat.characterId, chat.chatFile), messages))
        }
        val reply = awaitReply({ client.makeMemory(requestId, first, last) }) {
            it is BridgeMessage.MemoryJobResult && it.requestId == requestId
        } as? BridgeMessage.MemoryJobResult
        if (reply?.ok != true) forgetCommand(requestId)
        return outcome("Make a memory", ok = reply?.ok, error = reply?.error)
    }

    override suspend fun display(): Result<MemoryBooksDisplay> =
        readDisplay { requestId -> client.requestChatDisplay(requestId) }

    override suspend fun setDisplay(display: MemoryBooksDisplay): Result<MemoryBooksDisplay> =
        readDisplay { requestId -> client.setChatDisplay(requestId, display.line, display.jumpButton, display.clipButton) }

    private suspend fun readDisplay(send: suspend (requestId: String) -> Boolean): Result<MemoryBooksDisplay> {
        val requestId = "mbd${nextRequestId.incrementAndGet()}"
        val reply = awaitReply({ send(requestId) }) {
            it is BridgeMessage.ChatDisplay && it.requestId == requestId
        } as? BridgeMessage.ChatDisplay
        return if (reply?.ok == true) {
            Result.success(MemoryBooksDisplay(line = reply.line, jumpButton = reply.jumpButton, clipButton = reply.clipButton))
        } else {
            Log.w(TAG, "Chat display ${if (reply == null) "got no answer" else "failed"}")
            Result.failure(MemoryBooksException(MemoryBooksFailure.Failed))
        }
    }

    override val pickedMessages: Flow<Int> =
        bridge.messages.filterIsInstance<BridgeMessage.MessagePicked>().map { it.id }

    override suspend fun startPicking(firstLabel: String, lastLabel: String) {
        client.startPicking(firstLabel, lastLabel)
    }

    override suspend fun showPicked(first: Int?, last: Int?, faded: List<IntRange>) {
        client.showPicked(first, last, faded)
    }

    // On the app's scope: it must reach the page even when the screen that asked is going away.
    override fun stopPicking() {
        scope.launch { client.stopPicking() }
    }

    override val available: StateFlow<Boolean> = bridge.memoryBooksOn

    // Memory Books says whether it is on once SillyTavern itself is ready, a moment after the page
    // is: until then it is Checking. One wait per ready page, never repeated; a page that never says
    // counts as off once it is over.
    @OptIn(ExperimentalCoroutinesApi::class)
    override val availability: StateFlow<MemoryBooksAvailability> =
        combine(bridge.isReady, bridge.memoryBooksReported, bridge.memoryBooksOn, ::Triple)
            .distinctUntilChanged()
            .transformLatest { (ready, reported, on) ->
                when {
                    reported -> emit(if (on) MemoryBooksAvailability.On else MemoryBooksAvailability.Off)
                    !ready -> emit(MemoryBooksAvailability.Checking)
                    else -> {
                        emit(MemoryBooksAvailability.Checking)
                        delay(REPORT_WAIT)
                        emit(MemoryBooksAvailability.Off)
                    }
                }
            }
            .stateIn(scope, SharingStarted.Eagerly, MemoryBooksAvailability.Checking)

    override val popupWaiting: StateFlow<Boolean> =
        combine(bridge.popupWaiting, lease.status) { waiting, status -> waiting && status !is LeaseStatus.Parked }
            .stateIn(scope, SharingStarted.Eagerly, false)

    override val bookChanged: Flow<String> =
        bridge.messages.filterIsInstance<BridgeMessage.MemoryBookChanged>().map { it.name }

    override suspend fun memoryBook(characterId: String, chatFile: String, limit: Duration): Result<MemoryBook> =
        readBook(limit) { requestId -> client.requestMemoryBook(requestId, characterId, chatFile) }.map { it.toDomain() }

    override suspend fun memories(book: String): Result<List<MemoryEntry>> =
        readBook { requestId -> client.requestMemories(requestId, book) }.map { answer -> answer.entries.mapNotNull { it.toDomain() } }

    private suspend fun readBook(limit: Duration = ACTION_TIMEOUT, send: suspend (requestId: String) -> Boolean): Result<BridgeMessage.MemoryBook> {
        val requestId = "mbb${nextRequestId.incrementAndGet()}"
        val reply = awaitReply({ send(requestId) }, limit) {
            it is BridgeMessage.MemoryBook && it.requestId == requestId
        } as? BridgeMessage.MemoryBook
        return when {
            reply?.ok == true -> Result.success(reply)
            reply?.error == ERROR_NOT_OPEN -> Result.failure(MemoryBooksException(MemoryBooksFailure.NotOpen))
            reply?.error == ERROR_NOT_FOUND -> Result.failure(MemoryBooksException(MemoryBooksFailure.Gone))
            else -> {
                Log.w(TAG, "Memory Book read failed: ${reply?.error ?: "no answer"}")
                Result.failure(MemoryBooksException(MemoryBooksFailure.Failed))
            }
        }
    }

    /** Sends a command once the page is ready and waits for its answer; null when none came in time. */
    private suspend fun awaitReply(send: suspend () -> Boolean, limit: Duration = ACTION_TIMEOUT, matches: (BridgeMessage) -> Boolean): BridgeMessage? =
        withTimeoutOrNull(limit) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait(send, matches)
        }

    private fun outcome(what: String, ok: Boolean?, error: String?): Result<Unit> = when {
        ok == true -> Result.success(Unit)
        error == ERROR_GONE -> failure(MemoryBooksFailure.Gone)
        error == ERROR_MISMATCH -> failure(MemoryBooksFailure.Changed)
        error == ERROR_BUSY -> failure(MemoryBooksFailure.Busy)
        error == ERROR_LOADING -> failure(MemoryBooksFailure.ChatLoading)
        else -> {
            Log.w(TAG, "$what failed: ${error ?: "no answer"}")
            failure(MemoryBooksFailure.Failed)
        }
    }

    private suspend fun send(requestId: String, pageId: Int, answer: MemoryPreviewAnswer): Boolean = when (answer) {
        is MemoryPreviewAnswer.Save ->
            client.answerMemoryPreview(requestId, pageId, ACTION_SAVE, answer.title, answer.content, answer.keywords)
        MemoryPreviewAnswer.Discard -> client.answerMemoryPreview(requestId, pageId, ACTION_DISCARD, "", "", emptyList())
    }

    private fun failure(reason: MemoryBooksFailure): Result<Unit> = Result.failure(MemoryBooksException(reason))

    private fun Numbered.toDomain(): PendingReview = when (page) {
        is BridgeMessage.MemoryPreview -> page.toDomain(id)
        is BridgeMessage.SummaryPreview -> page.toDomain(id)
    }

    private fun BridgeMessage.SummaryPreview.toDomain(id: Long) = SummaryPreview(
        id = id,
        tier = tier,
        kind = SummaryKind.entries.find { it.tier == level },
        choices = choices,
        saved = saved,
        leftOver = leftOver,
        cards = cards.map { SummaryCard(it.index, it.title, it.content, it.keywords, it.keep, sources = it.sources.map { source -> source.title }) },
        chat = chat.toDomain()
    )

    private fun BridgeMessage.MemoryPreview.toDomain(id: Long) = MemoryPreview(
        id = id,
        title = title,
        content = content,
        keywords = keywords,
        titleLocked = titleLocked,
        trackerName = trackerName?.takeIf { titleLocked && it.isNotBlank() },
        scene = MemoryScene(
            firstMessage = scene?.start,
            lastMessage = scene?.end,
            messageCount = scene?.count,
            profile = scene?.profile
        ),
        chat = chat.toDomain()
    )

    private fun MemoryChatDto.toDomain() = MemoryChat(characterId = characterId, chatFile = chatFile, characterName = name)

    /** Null for a state this app doesn't show (ready for review: that is the preview) or doesn't know. */
    private fun MemoryJobDto.toDomain(chat: MemoryChatDto): MemoryJob? {
        val jobState = when (state) {
            STATE_MAKING -> MemoryJobState.Making
            STATE_WAITING -> MemoryJobState.Waiting
            STATE_FAILED -> MemoryJobState.Failed
            else -> return null
        }
        return MemoryJob(
            id = id,
            state = jobState,
            kind = if (kind == KIND_MEMORY) MemoryJobKind.Memory else MemoryJobKind.Other,
            title = title,
            firstMessage = start,
            lastMessage = end,
            started = elapsed?.let { TimeSource.Monotonic.markNow() - it.seconds },
            error = error?.takeIf { it.isNotBlank() },
            chat = chat.toDomain(),
            sourcesChanged = changed,
            summary = SummaryKind.entries.find { it.tier == tier }
        )
    }

    internal companion object {
        private const val TAG = "MemoryBooksRepository"

        /**
         * How long a ready page may take to say whether Memory Books is on: it says so right after
         * SillyTavern's own start, seen at up to 3 s after the page was ready on a slow emulator.
         */
        val REPORT_WAIT = 10.seconds
        private const val ACTION_SAVE = "save"
        private const val ACTION_DISCARD = "discard"
        private const val ACTION_RETRY = "retry"
        private const val ERROR_GONE = "gone"
        private const val ERROR_MISMATCH = "mismatch"
        private const val ERROR_BUSY = "busy"
        private const val ERROR_LOADING = "loading"
        private const val ERROR_NOT_OPEN = "notOpen"
        private const val ERROR_NOT_FOUND = "notFound"
        private const val STATE_MAKING = "making"
        private const val STATE_WAITING = "waiting"
        private const val STATE_FAILED = "failed"
        private const val KIND_MEMORY = "memory"
        val ACTION_TIMEOUT = 10.seconds

        /** The page saves the chat for some answers, and waits until Memory Books is done with the question. */
        val QUESTION_TIMEOUT = 25.seconds

        /** Memory Books checks the memory and the chat before it moves on: the page waits up to 40 s for it. */
        val PROGRESS_TIMEOUT = 60.seconds
    }
}
