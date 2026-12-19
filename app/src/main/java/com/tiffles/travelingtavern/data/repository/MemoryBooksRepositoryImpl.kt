package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreviewAnswer
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryScene
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [MemoryBooksRepository] backed by the JS bridge (`memory-books.js`). The page numbers its previews
 * per load; each one the page reports gets an app-wide id here, so a preview after a reload is never
 * taken for one from before it.
 */
@Singleton
class MemoryBooksRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    lease: LeaseStateStore,
    @ApplicationScope scope: CoroutineScope
) : MemoryBooksRepository {

    /** A preview as the page reported it, with its app-wide [id]. */
    private class Numbered(val id: Long, val page: BridgeMessage.MemoryPreview)

    private val nextId = AtomicLong()
    private val nextRequestId = AtomicLong()
    private val lastClaimed = AtomicLong()

    private val numbered: StateFlow<Numbered?> = bridge.memoryPreview
        .map { page -> page?.let { Numbered(nextId.incrementAndGet(), it) } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** A parked page can't answer, so its preview is gone for the app (Use here reloads the page anyway). */
    override val preview: StateFlow<MemoryPreview?> =
        combine(numbered, lease.status) { current, status -> if (status is LeaseStatus.Parked) null else current?.toDomain() }
            .stateIn(scope, SharingStarted.Eagerly, null)

    override val retryEnded: Flow<Unit> = bridge.messages.filter { it == BridgeMessage.MemoryRetryEnded }.map { }

    override fun claimReview(id: Long): Boolean = lastClaimed.getAndUpdate { maxOf(it, id) } < id

    override suspend fun answer(id: Long, answer: MemoryPreviewAnswer): Result<Unit> {
        val current = numbered.value?.takeIf { it.id == id && preview.value?.id == id } ?: return failure(MemoryBooksFailure.Gone)
        val requestId = "mb${nextRequestId.incrementAndGet()}"
        val reply = withTimeoutOrNull(ACTION_TIMEOUT) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait({ send(requestId, current.page.id, answer) }) {
                it is BridgeMessage.MemoryPreviewResult && it.requestId == requestId
            }
        } as? BridgeMessage.MemoryPreviewResult
        return when {
            reply?.ok == true -> Result.success(Unit)
            reply?.error == ERROR_GONE -> failure(MemoryBooksFailure.Gone)
            else -> {
                Log.w(TAG, "Memory preview answer failed: ${reply?.error ?: "no answer"}")
                failure(MemoryBooksFailure.Failed)
            }
        }
    }

    private suspend fun send(requestId: String, pageId: Int, answer: MemoryPreviewAnswer): Boolean = when (answer) {
        is MemoryPreviewAnswer.Save ->
            client.answerMemoryPreview(requestId, pageId, ACTION_SAVE, answer.title, answer.content, answer.keywords)
        MemoryPreviewAnswer.TryAgain -> client.answerMemoryPreview(requestId, pageId, ACTION_RETRY, "", "", emptyList())
        MemoryPreviewAnswer.Discard -> client.answerMemoryPreview(requestId, pageId, ACTION_DISCARD, "", "", emptyList())
    }

    private fun failure(reason: MemoryBooksFailure): Result<Unit> = Result.failure(MemoryBooksException(reason))

    private fun Numbered.toDomain() = MemoryPreview(
        id = id,
        title = page.title,
        content = page.content,
        keywords = page.keywords,
        titleLocked = page.titleLocked,
        scene = MemoryScene(
            firstMessage = page.scene?.start,
            lastMessage = page.scene?.end,
            messageCount = page.scene?.count,
            profile = page.scene?.profile
        )
    )

    internal companion object {
        private const val TAG = "MemoryBooksRepository"
        private const val ACTION_SAVE = "save"
        private const val ACTION_RETRY = "retry"
        private const val ACTION_DISCARD = "discard"
        private const val ERROR_GONE = "gone"
        val ACTION_TIMEOUT = 10.seconds
    }
}
