package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.media.CardFileReader
import com.tiffles.travelingtavern.data.media.CharxPictures
import com.tiffles.travelingtavern.data.media.CharxReader
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardFileRules
import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardImportFailure
import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardImportResult
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.isTakenOver
import com.tiffles.travelingtavern.domain.repository.CharacterImportRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Base64
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * [CharacterImportRepository] backed by the JS bridge (`character-import.js`). Never logs anything about
 * the file.
 */
@Singleton
class CharacterImportRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val lease: LeaseStateStore,
    private val files: CardFileReader,
    private val charx: CharxReader,
    @param:ApplicationScope private val scope: CoroutineScope
) : CharacterImportRepository {

    private val nextRequestId = AtomicLong()

    /** One import at a time, with what is still to be found out after a cancelled one. */
    private val one = Mutex()

    override suspend fun importCard(uri: String, replaceExpressions: Boolean): CardImportResult {
        val result = importChecked(uri, replaceExpressions)
        val end = when (result) {
            is CardImportResult.Imported -> "imported"
            is CardImportResult.ReplacesExpressions -> "asks first"
            is CardImportResult.Failed -> result.failure
        }
        Log.i(TAG, "Import ended: $end")
        return result
    }

    private suspend fun importChecked(uri: String, replaceExpressions: Boolean): CardImportResult {
        val file = files.describe(uri) ?: return failed(CardImportFailure.Unreadable)
        val type = CardFileRules.typeOf(file.name) ?: return failed(CardImportFailure.WrongType)
        if ((file.size ?: 0) > CardFileRules.MAX_BYTES) return failed(CardImportFailure.TooBig)
        if (type == CardFileRules.CHARX && !replaceExpressions) replacedExpressions(uri)?.let { return it }
        return one.withLock { import(uri, type) }
    }

    /** What keeps the card at [uri] from being sent: SillyTavern has expression pictures under its name, or nobody can say. Else null. */
    private suspend fun replacedExpressions(uri: String): CardImportResult? {
        val name = when (val pictures = charx.expressions(uri)) {
            CharxPictures.None -> return null
            CharxPictures.Unknown -> return CardImportResult.ReplacesExpressions(name = null)
            is CharxPictures.InFolder -> pictures.name
        }
        val requestId = newRequestId()
        val answer = withTimeoutOrNull(READ_LIMIT) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait({ client.requestExpressionsNamed(requestId, name) }) {
                it is BridgeMessage.Expressions && it.requestId == requestId
            }
        } as BridgeMessage.Expressions?
        return when {
            answer?.ok != true -> failed(CardImportFailure.NothingAdded)
            answer.files.isEmpty() -> null
            else -> CardImportResult.ReplacesExpressions(name)
        }
    }

    private suspend fun import(uri: String, type: String): CardImportResult {
        val attempt = Attempt(newRequestId())
        var ended = false
        try {
            val end = withTimeoutOrNull(IMPORT_LIMIT) { handOver(attempt, uri, type) } ?: ImportEnd.NoAnswer
            val result = when (end) {
                is ImportEnd.Known -> end.result
                ImportEnd.NoAnswer -> afterNoAnswer(attempt)
            }
            ended = true
            return result
        } finally {
            // Started now, so it is next in line for the lock, before another import.
            if (!ended) scope.launch(start = CoroutineStart.UNDISPATCHED) { one.withLock { afterNoAnswer(attempt) } }
        }
    }

    /** Gives the page the file and waits for the answer, or for the page to go away, whichever is first. */
    private suspend fun handOver(attempt: Attempt, uri: String, type: String): ImportEnd = channelFlow {
        bridge.isReady.first { it }
        launch {
            bridge.isReady.first { !it }
            send(ImportEnd.NoAnswer)
        }
        launch {
            lease.status.first { it.isTakenOver() }
            send(ImportEnd.NoAnswer)
        }
        send(sendFile(attempt, uri, type))
    }.first()

    private suspend fun sendFile(attempt: Attempt, uri: String, type: String): ImportEnd = coroutineScope {
        val before = async { readCharacterIds() }
        if (!client.startImport(attempt.requestId, type)) return@coroutineScope ImportEnd.NoAnswer
        val pieces = givePieces(attempt.requestId, uri)
        attempt.before = before.await()
        when (pieces) {
            is Pieces.Given -> awaitAnswer(attempt, pieces.size)
            is Pieces.Stopped -> {
                client.cancelImport(attempt.requestId)
                ImportEnd.Known(failed(pieces.failure))
            }
            Pieces.PageLost -> ImportEnd.NoAnswer
        }
    }

    /** The size is counted here too: not every app that offers files knows it beforehand. */
    private suspend fun givePieces(requestId: String, uri: String): Pieces {
        var index = 0
        var size = 0L
        var stopped: Pieces? = null
        val wasRead = files.read(uri, PIECE_BYTES) { piece ->
            size += piece.size
            stopped = when {
                size > CardFileRules.MAX_BYTES -> Pieces.Stopped(CardImportFailure.TooBig)
                !client.importPiece(requestId, index++, Base64.getEncoder().encodeToString(piece)) -> Pieces.PageLost
                else -> null
            }
            stopped == null
        }
        return stopped ?: if (wasRead) Pieces.Given(size) else Pieces.Stopped(CardImportFailure.Unreadable)
    }

    /** The one place that sends the file on to SillyTavern. */
    private suspend fun awaitAnswer(attempt: Attempt, size: Long): ImportEnd {
        attempt.server = bridge.server.value
        attempt.sent = true
        attempt.size = size
        val answer = bridge.messages.sendAndAwait({ client.sendImport(attempt.requestId, size) }) {
            it is BridgeMessage.ImportResult && it.requestId == attempt.requestId
        } as BridgeMessage.ImportResult?
        val known = when {
            answer?.ok == true && answer.avatar != null -> CardImportResult.Imported(answer.avatar)
            answer?.error == "busy" -> failed(CardImportFailure.ReplyRunning)
            answer?.error == "noCharacter" -> failed(CardImportFailure.NoCharacter)
            else -> null
        }
        if (answer == null || answer.error == "incomplete") attempt.sent = false
        return known?.let(ImportEnd::Known) ?: ImportEnd.NoAnswer
    }

    /** Stops what is left of [attempt] and finds out by the characters whether it was added after all. */
    private suspend fun afterNoAnswer(attempt: Attempt): CardImportResult {
        client.cancelImport(attempt.requestId)
        if (!attempt.sent) return failed(CardImportFailure.NothingAdded)
        val added = newCharacters(attempt)
        when {
            added == null -> scope.launch { settleLater(attempt) }
            added.isNotEmpty() -> finish(added)
        }
        return when {
            added == null || added.size > 1 -> failed(CardImportFailure.MaybeAdded)
            added.isEmpty() -> failed(CardImportFailure.NothingAdded)
            else -> CardImportResult.Imported(added.single())
        }
    }

    /**
     * The characters that weren't there before [attempt], or null when that can't be told, also because the
     * page is on another server now.
     */
    private suspend fun newCharacters(attempt: Attempt): List<String>? {
        val before = attempt.before ?: return null
        var added: List<String>? = null
        // SillyTavern may still be working on a card whose request was just stopped, so an empty first look isn't the last.
        for (wait in if (attempt.size > LARGE_BYTES) LANDING_LOOKS + LATE_LOOK else LANDING_LOOKS) {
            delay(wait)
            withTimeoutOrNull(PAGE_LIMIT) { bridge.isReady.first { it } } ?: return null
            added = readCharacterIds()?.takeIf { isOnServerOf(attempt) }?.minus(before.toSet())
            if (added == null || added.isNotEmpty()) break
        }
        return added
    }

    /**
     * The user was told to check Characters. Once this page may work again (the server is back, or Use here
     * after another device), a character that did land is made safe to open. Never on another server than the
     * one the file was sent to: its characters have nothing to do with the import.
     */
    private suspend fun settleLater(attempt: Attempt) {
        val before = attempt.before?.toSet() ?: return finish(emptyList())
        val server = attempt.server
        val added = if (server == null) null else withTimeoutOrNull(SETTLE_LIMIT) { awaitAdded(attempt, server, before) }
        when {
            added == null -> Log.w(TAG, "A lost import couldn't be settled")
            // Another import can hold the lock for minutes: long enough to switch servers.
            added.isNotEmpty() -> one.withLock { if (isOnServerOf(attempt)) finish(added, late = true) }
        }
    }

    /** Whether the page is on the server [attempt]'s file was sent to. False when either isn't known. */
    private fun isOnServerOf(attempt: Attempt): Boolean = attempt.server != null && attempt.server == bridge.server.value

    /** The characters on [attempt]'s [server] that aren't in [before], however long it takes to read them. */
    private suspend fun awaitAdded(attempt: Attempt, server: String, before: Set<String>): List<String> {
        while (true) {
            combine(bridge.server, lease.status) { now, status -> now == server && status.letsCommandsRun() }.first { it }
            readCharacterIds(QUIET_READ_LIMIT)?.takeIf { isOnServerOf(attempt) }?.let { return it - before }
            delay(SETTLE_PAUSE)
        }
    }

    private fun LeaseStatus.letsCommandsRun() = this is LeaseStatus.Holder || this == LeaseStatus.Off || this == LeaseStatus.Unprotected

    private suspend fun readCharacterIds(limit: Duration = READ_LIMIT): List<String>? {
        val requestId = newRequestId()
        val answer = withTimeoutOrNull(limit) {
            bridge.messages.sendAndAwait({ client.requestCharacterIds(requestId) }) {
                it is BridgeMessage.CharacterIds && it.requestId == requestId
            }
        } as BridgeMessage.CharacterIds?
        return answer?.takeIf { it.ok }?.ids
    }

    /** Readies [added] for opening and reads the character list again. Whatever comes of it, they exist. */
    private suspend fun finish(added: List<String>, late: Boolean = false) {
        val requestId = newRequestId()
        withTimeoutOrNull(READ_LIMIT) {
            bridge.messages.sendAndAwait({ client.finishImport(requestId, added, late) }) {
                it is BridgeMessage.ImportResult && it.requestId == requestId
            }
        } ?: Log.w(TAG, "The characters couldn't be read again")
    }

    private fun newRequestId() = "ci${nextRequestId.incrementAndGet()}"

    private fun failed(failure: CardImportFailure) = CardImportResult.Failed(failure)

    /**
     * One file on its way. [before]: the characters before it was sent, null when they couldn't be read.
     * [sent]: it may have reached SillyTavern, [size] bytes long, on the page's [server] at that moment.
     */
    private class Attempt(val requestId: String) {
        @Volatile var server: String? = null
        @Volatile var before: List<String>? = null
        @Volatile var sent = false
        @Volatile var size = 0L
    }

    private sealed interface ImportEnd {
        data class Known(val result: CardImportResult) : ImportEnd
        data object NoAnswer : ImportEnd
    }

    private sealed interface Pieces {
        data class Given(val size: Long) : Pieces
        data class Stopped(val failure: CardImportFailure) : Pieces
        data object PageLost : Pieces
    }

    internal companion object {
        private const val TAG = "CharacterImport"

        /** 512 KB once encoded. A multiple of 3, so only the last piece is padded. */
        const val PIECE_BYTES = 384 * 1024

        /** For handing the file over and for SillyTavern's answer together: 50 MB on a slow connection. */
        val IMPORT_LIMIT = 5.minutes
        val READ_LIMIT = 15.seconds
        val PAGE_LIMIT = 60.seconds

        /**
         * When to look for a character after its request was stopped. SillyTavern saves the picture anew,
         * which took it 23 s for one of 46 MB, so a large file gets a [LATE_LOOK] too.
         */
        val LANDING_LOOKS = listOf(2.seconds, 10.seconds)
        val LATE_LOOK = 20.seconds
        const val LARGE_BYTES = 10L * 1024 * 1024

        /** For settling a lost import later, when nobody waits for it. */
        val SETTLE_LIMIT = 30.minutes
        val SETTLE_PAUSE = 30.seconds
        val QUIET_READ_LIMIT = 60.seconds
    }
}
