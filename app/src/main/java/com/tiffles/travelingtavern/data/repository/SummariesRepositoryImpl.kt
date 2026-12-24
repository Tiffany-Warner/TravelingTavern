package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
import com.tiffles.travelingtavern.data.bridge.mappers.toPage
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRequest
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRun
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import com.tiffles.travelingtavern.domain.model.memorybooks.SummarySources
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.SummariesRepository
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [SummariesRepository] backed by the JS bridge (`memory-books.js`). A start and the watch after it
 * run on the app's scope: leaving the screen neither stops nor forgets a summary that is being started.
 */
@Singleton
class SummariesRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val memoryBooks: MemoryBooksRepository,
    @ApplicationScope private val scope: CoroutineScope
) : SummariesRepository {

    /** A start on its way: what to make, the summaries of that kind and the jobs there were before it. */
    private class Start(val request: SummaryRequest, val requestId: String, val known: Set<Int>, val jobsBefore: Set<String>) {
        fun run(state: SummaryRunState) = SummaryRun(request.characterId, request.chatFile, request.kind, state)
    }

    private val nextRequestId = AtomicLong()
    private val _run = MutableStateFlow<SummaryRun?>(null)
    override val run: StateFlow<SummaryRun?> = _run.asStateFlow()

    /** The last start Memory Books showed an error after; collected all the time, so none is missed. */
    private val failed: StateFlow<String?> = bridge.messages.filterIsInstance<BridgeMessage.SummaryFailed>()
        .map { it.requestId }
        .stateIn(scope, SharingStarted.Eagerly, null)

    override fun dismissRun() = _run.update { it?.takeIf { run -> run.state == SummaryRunState.Running } }

    override suspend fun sources(characterId: String, chatFile: String): Result<SummarySources> {
        val requestId = "mbu${nextRequestId.incrementAndGet()}"
        val reply = withTimeoutOrNull(READ_TIMEOUT) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait({ client.requestSummarySources(requestId, characterId, chatFile) }) {
                it is BridgeMessage.SummarySources && it.requestId == requestId
            }
        } as? BridgeMessage.SummarySources
        if (reply?.ok == true) return Result.success(reply.toDomain())
        Log.w(TAG, "Summary sources read failed: ${reply?.error ?: "no answer"}")
        return failure(if (reply?.error == ERROR_NOT_OPEN) MemoryBooksFailure.NotOpen else MemoryBooksFailure.Failed)
    }

    override suspend fun make(request: SummaryRequest): Result<Unit> {
        val running = SummaryRun(request.characterId, request.chatFile, request.kind, SummaryRunState.Running)
        val before = _run.value
        if (before?.state == SummaryRunState.Running || !_run.compareAndSet(before, running)) return failure(MemoryBooksFailure.Busy)
        return scope.async { start(request) }.await()
    }

    private suspend fun start(request: SummaryRequest): Result<Unit> {
        val known = summaries(request)
        if (known == null || !bridge.isReady.value) return notStarted(MemoryBooksFailure.Failed)
        val start = Start(request, "mbu${nextRequestId.incrementAndGet()}", known, memoryBooks.jobs.value.map { it.id }.toSet())
        var sent = false
        val reply = withTimeoutOrNull(START_TIMEOUT) {
            val page = request.toPage(deadlineMillis = System.currentTimeMillis() + START_LIMIT.inWholeMilliseconds)
            bridge.messages.sendAndAwait({ client.makeSummary(start.requestId, page).also { sent = it } }) {
                it is BridgeMessage.SummaryStarted && it.requestId == start.requestId
            }
        } as? BridgeMessage.SummaryStarted
        return when {
            reply?.ok == true -> {
                scope.launch { watch(start, reply.jobs) }
                Result.success(Unit)
            }
            // Sent, but the page never said what it did.
            reply == null && sent -> {
                Log.w(TAG, "Make a summary got no answer")
                _run.value = start.run(SummaryRunState.Unknown)
                Result.success(Unit)
            }
            else -> notStarted(reasonOf(reply?.error))
        }
    }

    private fun reasonOf(error: String?): MemoryBooksFailure = when (error) {
        ERROR_NOT_OPEN -> MemoryBooksFailure.NotOpen
        ERROR_CHANGED -> MemoryBooksFailure.Changed
        ERROR_WAITING, ERROR_BUSY -> MemoryBooksFailure.Busy
        else -> MemoryBooksFailure.Failed
    }

    private fun notStarted(reason: MemoryBooksFailure): Result<Unit> {
        Log.w(TAG, "Make a summary didn't start: $reason")
        _run.value = null
        return failure(reason)
    }

    /** Follows a started summary to the first thing that says what became of it. [jobs]: Memory Books makes it as a job. */
    private suspend fun watch(start: Start, jobs: Boolean) {
        // Wrapped, so running out of time isn't taken for a null end (it shows elsewhere).
        val end = withTimeoutOrNull(if (jobs) JOB_LIMIT else RUN_LIMIT) { Result.success(ends(start, jobs).first()) }
        val state = if (end == null) SummaryRunState.Unknown else end.getOrNull()
        _run.value = state?.let { start.run(it) }
    }

    /** What can end the watch; null when the summary shows elsewhere now: its job, its review, or a pop-up in the chat. */
    private fun ends(start: Start, jobs: Boolean): Flow<SummaryRunState?> {
        val request = start.request
        val job: Flow<SummaryRunState?> = if (!jobs) emptyFlow() else memoryBooks.jobs
            .filter { list -> list.any { it.id !in start.jobsBefore && it.chat.chatFile == request.chatFile } }
            .map { null }
        val review: Flow<SummaryRunState?> = memoryBooks.preview
            .filter { it is SummaryPreview && it.chat.characterId == request.characterId && it.chat.chatFile == request.chatFile }
            .map { null }
        // Without a job, the watch goes on behind a pop-up: its answer decides what becomes of the summary.
        val popup: Flow<SummaryRunState?> = if (jobs) memoryBooks.popupWaiting.filter { it }.map { null } else emptyFlow()
        val error = failed.filter { it == start.requestId }.map { SummaryRunState.Failed }
        val saved = memoryBooks.bookChanged.onStart { emit(request.book) }
            .filter { book -> book == request.book && summaries(request).orEmpty().any { it !in start.known } }
            .map { SummaryRunState.Saved }
        val reload = bridge.isReady.filter { !it }.map { SummaryRunState.Unknown }
        return merge(job, review, popup, error, saved, reload)
    }

    /** The uids of [request]'s kind of summary in its book, on or off; null when it can't be read. */
    private suspend fun summaries(request: SummaryRequest): Set<Int>? = memoryBooks.memories(request.book).getOrNull()
        ?.filter { it.kind == MemoryKind.Summary && (it.tier ?: 1) == request.kind.tier }
        ?.map { it.uid }?.toSet()

    private fun <T> failure(reason: MemoryBooksFailure): Result<T> = Result.failure(MemoryBooksException(reason))

    internal companion object {
        private const val TAG = "SummariesRepository"
        private const val ERROR_NOT_OPEN = "notOpen"
        private const val ERROR_CHANGED = "changed"
        private const val ERROR_WAITING = "waiting"
        private const val ERROR_BUSY = "busy"
        val READ_TIMEOUT = 10.seconds

        /** How long the page may take before it presses Run; past it, it starts nothing any more. */
        val START_LIMIT = 20.seconds

        /** Longer than [START_LIMIT] and the closing of the page's pop-ups, so no answer means it can't be told. */
        val START_TIMEOUT = 30.seconds

        /** How long Memory Books' job may take to show after Run. */
        val JOB_LIMIT = 10.seconds

        /** How long a summary without a job is followed; Memory Books may ask the model several times. */
        val RUN_LIMIT = 5.minutes
    }
}
