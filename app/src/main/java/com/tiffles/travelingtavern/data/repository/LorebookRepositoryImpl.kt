package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeReply
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.bridge.LorebookEntryDto
import com.tiffles.travelingtavern.data.bridge.LorebookEntryInput
import com.tiffles.travelingtavern.data.bridge.mappers.LorebookPictureMapper
import com.tiffles.travelingtavern.data.media.PictureEncoder
import com.tiffles.travelingtavern.data.media.PictureShape
import com.tiffles.travelingtavern.data.webview.LoadWatchdog
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.model.lorebooks.ChatLorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookPicture
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.repository.LorebookException
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [LorebookRepository] backed by the JS bridge. Each action is tagged with a request ID and
 * waits for the page's answer carrying the same ID (including any wait for the page to
 * load), up to a timeout.
 */
@Singleton
class LorebookRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val holder: WebViewHolder,
    private val pictures: PictureEncoder
) : LorebookRepository {

    private val nextRequestId = AtomicLong()
    private val _entriesChanged = MutableSharedFlow<String>(extraBufferCapacity = EVENT_BUFFER)

    override val lorebooks: Flow<List<Lorebook>?> = bridge.lorebooks

    override val pageState: Flow<PageState> = holder.pageState

    override val entriesChanged: SharedFlow<String> = _entriesChanged.asSharedFlow()

    override suspend fun refresh() {
        withTimeoutOrNull(REFRESH_TIMEOUT) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait({ client.requestLorebooks(fromServer = true) }) { it is BridgeMessage.Lorebooks || it is BridgeMessage.Error }
        }
    }

    override fun retry() = holder.retry()

    override val pageReady: Flow<Unit> = bridge.messages.filter { it is BridgeMessage.Ready }.map { }

    /**
     * Listens for the new page's ready before reloading, so a ready from the page being replaced
     * (the bridge's ready flag stays true until the reload starts) is never taken for it.
     */
    override suspend fun reloadPage(): Boolean {
        val ready = withTimeoutOrNull(PAGE_READY_TIMEOUT) {
            bridge.messages.onSubscription { holder.retry() }.first { it is BridgeMessage.Ready }
        }
        if (ready == null) Log.w(TAG, "Page not ready within $PAGE_READY_TIMEOUT after a reload")
        return ready != null
    }

    override suspend fun entries(name: String): Result<List<LorebookEntry>> =
        when (val answer = ask { client.requestLorebook(it, name) }) {
            is BridgeMessage.LorebookEntries -> Result.success(answer.entries.map { it.toDomain() })
            else -> failure(answer)
        }

    override suspend fun create(name: String): Result<String> = request { client.createLorebook(it, name) }
        .toCreateResult { it.name ?: name }

    override suspend fun delete(name: String): Result<Unit> = ask { client.deleteLorebook(it, name) }
        .toResult { }

    override suspend fun setGlobal(name: String, enabled: Boolean): Result<Unit> =
        ask { client.setLorebookGlobal(it, name, enabled) }.toResult { }

    override suspend fun setCharacterLorebook(lorebook: String, characterId: String, tied: Boolean): Result<Unit> =
        ask { client.setCharacterLorebook(it, characterId, lorebook, tied) }.toResult { }

    /** Three server round trips (read the card, write it, read it again), so it gets the longer bound. */
    override suspend fun untiePrimaryLorebook(lorebook: String, characterId: String): Result<Unit> =
        ask(CARD_TIMEOUT) { client.untiePrimaryLorebook(it, characterId, lorebook) }.toResult { }

    override suspend fun chatLorebook(characterId: String, chatFile: String): Result<ChatLorebook> {
        val answer = ask { client.requestChatLorebook(it, characterId, chatFile) } as? BridgeMessage.ChatLorebook
        return when {
            answer != null && answer.ok -> Result.success(ChatLorebook(answer.name, answer.memoryBooks))
            answer?.error == ERROR_NOT_FOUND -> Result.failure(LorebookException(LorebookFailure.NotFound))
            else -> Result.failure(LorebookException(LorebookFailure.Failed))
        }
    }

    override suspend fun setChatLorebook(characterId: String, chatFile: String, lorebook: String?): Result<Unit> =
        ask(CHAT_SAVE_TIMEOUT) { client.setChatLorebook(it, characterId, chatFile, lorebook) }.toResult { }

    override suspend fun saveEntry(lorebook: String, entry: LorebookEntry): Result<Int?> {
        val input = LorebookEntryInput(entry.uid, entry.title, entry.keywords, entry.content, entry.enabled)
        val reply = request { client.saveLorebookEntry(it, lorebook, input) }
        // Only a new entry can be made twice by a retry; saving an existing one again is harmless.
        val result = if (entry.uid == null) reply.toCreateResult { it.uid }
        else reply.answer().toResult { it.uid ?: entry.uid }
        if (result.isSuccess) _entriesChanged.tryEmit(lorebook)
        return result
    }

    override suspend fun deleteEntry(lorebook: String, uid: Int): Result<Unit> {
        val result = ask { client.deleteLorebookEntry(it, lorebook, uid) }.toResult { }
        if (result.isSuccess) _entriesChanged.tryEmit(lorebook)
        return result
    }

    /** Four server round trips (list, load, save, re-read), so it gets the longer bound. */
    override suspend fun setPicture(lorebook: String, picture: LorebookPicture?): Result<Unit> =
        ask(PICTURE_TIMEOUT) { client.setLorebookPicture(it, lorebook, LorebookPictureMapper.toStored(picture)) }.toResult { }

    /** An upload plus the four round trips of [setPicture], so it gets a longer bound still. */
    override suspend fun setPhoto(lorebook: String, uri: String, crop: PhotoCrop): Result<Unit> {
        val dataUrl = pictures.encode(uri, PictureShape.Region(crop))
            ?: return Result.failure(LorebookException(LorebookFailure.Failed))
        return ask(PHOTO_TIMEOUT) { client.setLorebookPhoto(it, lorebook, dataUrl) }.toResult { }
    }

    override suspend fun countTokens(text: String): Int? =
        (ask(TOKEN_TIMEOUT) { client.countTokens(it, text) } as? BridgeMessage.TokenCount)?.count

    /** Sends a tagged request (once the page is ready) and returns its answer, or null if refused or on timeout. */
    private suspend fun ask(
        timeout: Duration = ACTION_TIMEOUT,
        send: suspend (requestId: String) -> Boolean
    ): BridgeMessage? = (request(timeout, send) as? BridgeReply.Answered)?.message

    /** Sends a tagged request (once the page is ready) and tells a refusal apart from no answer in time. */
    private suspend fun request(
        timeout: Duration = ACTION_TIMEOUT,
        send: suspend (requestId: String) -> Boolean
    ): BridgeReply {
        val requestId = "lb${nextRequestId.incrementAndGet()}"
        val reply = withTimeoutOrNull(timeout) {
            bridge.isReady.first { it }
            BridgeReply.Answered(bridge.messages.sendAndAwait({ send(requestId) }) { it.requestId() == requestId })
        } ?: BridgeReply.TimedOut
        if (reply == BridgeReply.TimedOut) Log.w(TAG, "No answer to a lorebook request within $timeout")
        return reply
    }

    private fun BridgeReply.answer(): BridgeMessage? = (this as? BridgeReply.Answered)?.message

    /** A create's result: no answer in time is [LorebookFailure.MaybeSaved], not a plain failure. */
    private inline fun <T> BridgeReply.toCreateResult(value: (BridgeMessage.LorebookResult) -> T): Result<T> =
        if (this == BridgeReply.TimedOut) Result.failure(LorebookException(LorebookFailure.MaybeSaved))
        else answer().toResult(value)

    private fun BridgeMessage.requestId(): String? = when (this) {
        is BridgeMessage.LorebookEntries -> requestId
        is BridgeMessage.LorebookResult -> requestId
        is BridgeMessage.ChatLorebook -> requestId
        is BridgeMessage.TokenCount -> requestId
        else -> null
    }

    private inline fun <T> BridgeMessage?.toResult(value: (BridgeMessage.LorebookResult) -> T): Result<T> =
        if (this is BridgeMessage.LorebookResult && ok) Result.success(value(this)) else failure(this)

    private fun <T> failure(answer: BridgeMessage?): Result<T> {
        val reason = when ((answer as? BridgeMessage.LorebookResult)?.error) {
            ERROR_NOT_FOUND -> LorebookFailure.NotFound
            ERROR_EXISTS -> LorebookFailure.NameTaken
            ERROR_BUSY -> LorebookFailure.Busy
            else -> LorebookFailure.Failed
        }
        return Result.failure(LorebookException(reason))
    }

    private fun LorebookEntryDto.toDomain() = LorebookEntry(
        uid = uid,
        title = title,
        keywords = keys,
        content = content,
        enabled = enabled
    )

    internal companion object {
        private const val TAG = "LorebookRepository"
        private const val EVENT_BUFFER = 8
        private const val ERROR_NOT_FOUND = "notFound"
        private const val ERROR_EXISTS = "exists"
        private const val ERROR_BUSY = "busy"
        val ACTION_TIMEOUT = 10.seconds
        val REFRESH_TIMEOUT = 15.seconds
        val TOKEN_TIMEOUT = 5.seconds
        val PICTURE_TIMEOUT = 15.seconds
        val CARD_TIMEOUT = 15.seconds
        /**
         * A chat save waits for any save already running, then writes the whole chat file; longer
         * than the page's own 55 s watch on that save, so the answer always reflects it.
         */
        val CHAT_SAVE_TIMEOUT = 60.seconds
        val PHOTO_TIMEOUT = 30.seconds
        val PAGE_READY_TIMEOUT = LoadWatchdog.DEFAULT_TIMEOUT
    }
}
