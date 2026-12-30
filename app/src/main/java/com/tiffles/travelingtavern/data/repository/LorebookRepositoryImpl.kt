package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeReply
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.bridge.mappers.LorebookPictureMapper
import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
import com.tiffles.travelingtavern.data.bridge.mappers.toInput
import com.tiffles.travelingtavern.data.media.PictureEncoder
import com.tiffles.travelingtavern.data.media.PictureShape
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.lorebooks.ChatLorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.DeletableLorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookPicture
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.repository.LastingSaves
import com.tiffles.travelingtavern.domain.repository.LorebookException
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.LorebookRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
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
    private val pictures: PictureEncoder,
    private val saves: LastingSaves
) : LorebookRepository {

    private val nextRequestId = AtomicLong()
    private val _entriesChanged = MutableSharedFlow<String>(extraBufferCapacity = EVENT_BUFFER)

    override val lorebooks: Flow<List<Lorebook>?> = bridge.lorebooks

    override val pageState: Flow<PageState> = holder.pageState

    override val entriesChanged: SharedFlow<String> = _entriesChanged.asSharedFlow()

    override suspend fun refresh() {
        withTimeoutOrNull(REFRESH_TIMEOUT) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait({ client.requestLorebooks() }) { it is BridgeMessage.Lorebooks || it is BridgeMessage.Error }
        }
    }

    override fun retry() = holder.retry()

    override suspend fun entries(name: String): Result<List<LorebookEntry>> =
        when (val answer = ask { client.requestLorebook(it, name) }) {
            is BridgeMessage.LorebookEntries -> Result.success(answer.entries.map { it.toDomain() })
            else -> failure(answer)
        }

    override suspend fun create(name: String): Result<String> = request { client.createLorebook(it, name) }
        .toCreateResult { it.name ?: name }

    override suspend fun addCardLorebook(characterId: String, again: Boolean): Result<Unit> =
        ask(CARD_LOREBOOK_TIMEOUT) { client.addCardLorebook(it, characterId, again) }.toResult { }

    override suspend fun stopAddingCardLorebook() {
        client.stopCardLorebook()
    }

    override suspend fun delete(name: String): Result<Unit> = ask { client.deleteLorebook(it, name) }
        .toResult { }

    override suspend fun deletableLorebook(chat: ChatRef): DeletableLorebook {
        val answer = ask(ALL_CHATS_TIMEOUT) { client.requestDeletableLorebook(it, chat.characterId, chat.chatFile) }
        return (answer as? BridgeMessage.DeletableLorebook)?.toDomain() ?: DeletableLorebook.Unknown
    }

    override suspend fun deleteUnused(name: String): Result<Unit> =
        ask(ALL_CHATS_TIMEOUT) { client.deleteUnusedLorebook(it, name) }.toResult { }

    override suspend fun setGlobal(name: String, enabled: Boolean): Result<Unit> =
        ask { client.setLorebookGlobal(it, name, enabled) }.toResult { }

    override suspend fun setCharacterLorebook(lorebook: String, characterId: String, tied: Boolean): Result<Unit> =
        ask { client.setCharacterLorebook(it, characterId, lorebook, tied) }.toResult { }

    /** Three server round trips (read the card, write it, read it again), so it gets the longer bound. */
    override suspend fun untiePrimaryLorebook(lorebook: String, characterId: String): Result<Unit> =
        ask(CARD_TIMEOUT) { client.untiePrimaryLorebook(it, characterId, lorebook) }.toResult { }

    override suspend fun chatLorebook(characterId: String, chatFile: String, limit: Duration): Result<ChatLorebook> {
        val answer = ask(limit) { client.requestChatLorebook(it, characterId, chatFile) } as? BridgeMessage.ChatLorebook
        return when {
            answer != null && answer.ok -> Result.success(ChatLorebook(answer.name, answer.memoryBooks))
            answer?.error == ERROR_NOT_FOUND -> Result.failure(LorebookException(LorebookFailure.NotFound))
            else -> Result.failure(LorebookException(LorebookFailure.Failed))
        }
    }

    override suspend fun setChatLorebook(characterId: String, chatFile: String, lorebook: String?): Result<Unit> =
        ask(CHAT_SAVE_TIMEOUT) { client.setChatLorebook(it, characterId, chatFile, lorebook) }.toResult { }

    override suspend fun saveEntry(lorebook: String, entry: LorebookEntry, loaded: LorebookEntry?): Result<Int?> = saves.run {
        val input = entry.toInput()
        val reply = request { client.saveLorebookEntry(it, lorebook, input, loaded?.toInput()) }
        // Only a new entry can be made twice by a retry; saving an existing one again is harmless.
        val result = if (entry.uid == null) reply.toCreateResult { it.uid }
        else reply.answer().toResult { it.uid ?: entry.uid }
        if (result.isSuccess) _entriesChanged.tryEmit(lorebook)
        result
    }

    override suspend fun deleteEntry(lorebook: String, uid: Int, loaded: LorebookEntry?): Result<Unit> = saves.run {
        val result = ask { client.deleteLorebookEntry(it, lorebook, uid, loaded?.toInput()) }.toResult { }
        if (result.isSuccess) _entriesChanged.tryEmit(lorebook)
        result
    }

    /** The same four server round trips as [setPicture], so the same bound. */
    override suspend fun clearEntries(lorebook: String, uids: List<Int>): Result<Unit> {
        val result = ask(PICTURE_TIMEOUT) { client.clearLorebookEntries(it, lorebook, uids) }.toResult { }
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

    /** Sends a tagged request (once the page is ready) and returns its answer, or null if refused or on timeout. */
    private suspend fun ask(
        timeout: Duration = ACTION_TIMEOUT,
        send: suspend (requestId: String) -> Boolean
    ): BridgeMessage? = (request(timeout, send) as? BridgeReply.Answered)?.message

    /**
     * Sends a tagged request (once the page is ready) and tells a refusal apart from no answer in time. A page
     * that never got ready counts as a refusal: nothing was sent.
     */
    private suspend fun request(
        timeout: Duration = ACTION_TIMEOUT,
        send: suspend (requestId: String) -> Boolean
    ): BridgeReply {
        val requestId = "lb${nextRequestId.incrementAndGet()}"
        var sent = false
        val reply = withTimeoutOrNull(timeout) {
            bridge.isReady.first { it }
            BridgeReply.Answered(bridge.messages.sendAndAwait({ send(requestId).also { sent = it } }) { it.requestId() == requestId })
        }
        if (reply == null) Log.w(TAG, "No answer to a lorebook request within $timeout")
        return reply ?: if (sent) BridgeReply.TimedOut else BridgeReply.Answered(null)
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
        is BridgeMessage.DeletableLorebook -> requestId
        else -> null
    }

    private inline fun <T> BridgeMessage?.toResult(value: (BridgeMessage.LorebookResult) -> T): Result<T> =
        if (this is BridgeMessage.LorebookResult && ok) Result.success(value(this)) else failure(this)

    private fun <T> failure(answer: BridgeMessage?): Result<T> {
        val reason = when ((answer as? BridgeMessage.LorebookResult)?.error) {
            ERROR_NOT_FOUND -> LorebookFailure.NotFound
            ERROR_EXISTS -> LorebookFailure.NameTaken
            ERROR_BUSY -> LorebookFailure.Busy
            ERROR_CHANGED -> LorebookFailure.Changed
            ERROR_LOADING -> LorebookFailure.ChatLoading
            else -> LorebookFailure.Failed
        }
        return Result.failure(LorebookException(reason))
    }

    internal companion object {
        private const val TAG = "LorebookRepository"
        private const val EVENT_BUFFER = 8
        private const val ERROR_NOT_FOUND = "notFound"
        private const val ERROR_EXISTS = "exists"
        private const val ERROR_BUSY = "busy"
        private const val ERROR_CHANGED = "changed"
        private const val ERROR_LOADING = "loading"
        val ACTION_TIMEOUT = 10.seconds
        val REFRESH_TIMEOUT = 15.seconds
        val PICTURE_TIMEOUT = 15.seconds
        val CARD_TIMEOUT = 15.seconds
        /**
         * A chat save waits for any save already running, then writes the whole chat file; longer
         * than the page's own 55 s watch on that save, so the answer always reflects it.
         */
        val CHAT_SAVE_TIMEOUT = 60.seconds
        val PHOTO_TIMEOUT = 30.seconds

        /** The server reads every chat file once to list all chats. */
        val ALL_CHATS_TIMEOUT = 30.seconds

        /** About eight server round trips: the card, the names, the save, its check, the link and its check. */
        val CARD_LOREBOOK_TIMEOUT = 30.seconds
    }
}
