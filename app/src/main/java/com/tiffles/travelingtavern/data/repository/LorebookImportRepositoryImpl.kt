package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.lorebooks.LorebookFileParser
import com.tiffles.travelingtavern.data.media.CardFileReader
import com.tiffles.travelingtavern.data.media.WholeFile
import com.tiffles.travelingtavern.data.media.readWhole
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookAdd
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFile
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFileResult
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookImportFailure
import com.tiffles.travelingtavern.domain.model.lorebooks.MAX_LOREBOOK_BYTES
import com.tiffles.travelingtavern.domain.repository.LorebookImportRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** [LorebookImportRepository] backed by the JS bridge (`lorebook-import.js`, with the file handed over through `character-import.js`). */
@Singleton
class LorebookImportRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val lease: LeaseStateStore,
    private val files: CardFileReader,
    @param:ApplicationScope private val scope: CoroutineScope
) : LorebookImportRepository {

    /** One at a time, with what is still to be found out after a cancelled one. */
    private val one = Mutex()

    override suspend fun read(uri: String): LorebookFileResult = when (val file = files.readWhole(uri, MAX_LOREBOOK_BYTES)) {
        WholeFile.Unreadable -> LorebookFileResult.Failed(LorebookImportFailure.Unreadable)
        WholeFile.TooBig -> LorebookFileResult.Failed(LorebookImportFailure.TooBig)
        is WholeFile.Read -> withContext(Dispatchers.Default) { LorebookFileParser.parse(file.name, file.content) }
    }

    override suspend fun add(file: LorebookFile, name: String): LorebookAdd {
        val result = one.withLock { addOnce(file, name) }
        Log.i(TAG, "Adding a lorebook ended: ${(result as? LorebookAdd.Failed)?.failure ?: result}")
        return result
    }

    private suspend fun addOnce(file: LorebookFile, name: String): LorebookAdd {
        val attempt = Attempt()
        var ended = false
        try {
            val known = withTimeoutOrNull(ADD_LIMIT) { handOver(attempt, file, name) }
            val result = known ?: afterNoAnswer(attempt)
            ended = true
            return result
        } finally {
            // Started now, so it is next in line for the lock, before another add.
            if (!ended) scope.launch(start = CoroutineStart.UNDISPATCHED) { one.withLock { afterNoAnswer(attempt) } }
        }
    }

    /** Gives the page the file and waits for the answer. Null when there is none, or the page went away first. */
    private suspend fun handOver(attempt: Attempt, file: LorebookFile, name: String): LorebookAdd? =
        untilPageLost(bridge, lease, lost = null) {
            launch(start = CoroutineStart.UNDISPATCHED) {
                val sent = bridge.messages.first { it is BridgeMessage.LorebookAdding && it.requestId == attempt.requestId }
                attempt.sentAs = (sent as BridgeMessage.LorebookAdding).name
            }
            sendFile(attempt, file, name)
        }

    /** The one place that sends a file on to SillyTavern. */
    private suspend fun sendFile(attempt: Attempt, file: LorebookFile, name: String): LorebookAdd? {
        attempt.server = bridge.server.value
        if (!client.startImport(attempt.requestId, "json")) return LorebookAdd.Refused
        if (!client.givePieces(attempt.requestId, file.content)) return null
        val answer = bridge.messages.sendAndAwait({ client.importLorebook(attempt.requestId, file, name) }) {
            it is BridgeMessage.LorebookResult && it.requestId == attempt.requestId
        } as BridgeMessage.LorebookResult?
        if (answer == null) client.cancelImport(attempt.requestId)
        return when {
            answer == null -> LorebookAdd.Refused
            answer.ok && answer.name != null -> LorebookAdd.Added(answer.name)
            answer.error == "failed" -> failed(LorebookImportFailure.NotAdded)
            else -> null
        }
    }

    /** Stops what is left of [attempt] and finds out by the list whether it was added after all. Never sends it again. */
    private suspend fun afterNoAnswer(attempt: Attempt): LorebookAdd {
        client.cancelImport(attempt.requestId)
        val name = attempt.sentAs ?: return failed(LorebookImportFailure.NothingAdded)
        // SillyTavern may still be writing it, so an empty first look isn't the last.
        for (wait in LOOKS) {
            delay(wait)
            withTimeoutOrNull(PAGE_LIMIT) { bridge.isReady.first { it } } ?: break
            // Another server's lorebooks have nothing to do with it.
            if (attempt.server == null || attempt.server != bridge.server.value) break
            val answer = askOutcome(attempt.requestId, name)
            when {
                answer?.ok == true -> return LorebookAdd.Added(name)
                answer?.error != "nothing" && answer?.error != "running" -> break
                answer?.error == "nothing" && wait == LOOKS.last() -> return failed(LorebookImportFailure.NothingAdded)
            }
        }
        return failed(LorebookImportFailure.MaybeAdded)
    }

    private suspend fun askOutcome(importId: String, name: String): BridgeMessage.LorebookResult? {
        val requestId = newRequestId()
        return withTimeoutOrNull(READ_LIMIT) {
            bridge.messages.sendAndAwait({ client.requestLorebookImportOutcome(requestId, importId, name) }) {
                it is BridgeMessage.LorebookResult && it.requestId == requestId
            }
        } as BridgeMessage.LorebookResult?
    }

    private fun failed(failure: LorebookImportFailure) = LorebookAdd.Failed(failure)

    /** One file on its way. [sentAs]: it may have reached SillyTavern under that name, on the page's [server] at that moment. */
    private class Attempt {
        val requestId = newRequestId()
        @Volatile var server: String? = null
        @Volatile var sentAs: String? = null
    }

    internal companion object {
        private const val TAG = "LorebookImport"

        private fun newRequestId() = "li${UUID.randomUUID()}"

        /** For handing the file over and for SillyTavern's answer together: 10 MB on a slow connection. */
        val ADD_LIMIT = 2.minutes
        val READ_LIMIT = 15.seconds

        /** For a page that is loading again. */
        val PAGE_LIMIT = 30.seconds

        /** When to look for the lorebook after the wait for it ended. */
        val LOOKS = listOf(1.seconds, 4.seconds)
    }
}
