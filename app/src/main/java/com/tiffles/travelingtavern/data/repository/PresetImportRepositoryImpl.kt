package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.media.CardFileReader
import com.tiffles.travelingtavern.data.presets.PresetFileParser
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.presets.MAX_PRESET_BYTES
import com.tiffles.travelingtavern.domain.model.presets.PresetAdd
import com.tiffles.travelingtavern.domain.model.presets.PresetFile
import com.tiffles.travelingtavern.domain.model.presets.PresetFileResult
import com.tiffles.travelingtavern.domain.model.presets.PresetImportFailure
import com.tiffles.travelingtavern.domain.model.session.isTakenOver
import com.tiffles.travelingtavern.domain.repository.PresetImportRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** [PresetImportRepository] backed by the JS bridge (`presets.js`, with the file handed over through `character-import.js`). */
@Singleton
class PresetImportRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val lease: LeaseStateStore,
    private val files: CardFileReader,
    @param:ApplicationScope private val scope: CoroutineScope
) : PresetImportRepository {

    /** One at a time, with what is still to be found out after a cancelled one. */
    private val one = Mutex()

    override suspend fun read(uri: String): PresetFileResult {
        val file = files.describe(uri) ?: return PresetFileResult.Failed(PresetImportFailure.Unreadable)
        if ((file.size ?: 0) > MAX_PRESET_BYTES) return PresetFileResult.Failed(PresetImportFailure.TooBig)
        val content = ByteArrayOutputStream()
        // Counted here too: not every app that offers files knows the size beforehand.
        val isRead = files.read(uri, PIECE_BYTES) { piece ->
            content.write(piece)
            content.size() <= MAX_PRESET_BYTES
        }
        return when {
            !isRead -> PresetFileResult.Failed(PresetImportFailure.Unreadable)
            content.size() > MAX_PRESET_BYTES -> PresetFileResult.Failed(PresetImportFailure.TooBig)
            else -> withContext(Dispatchers.Default) { PresetFileParser.parse(file.name, content.toByteArray()) }
        }
    }

    override suspend fun add(file: PresetFile, name: String, useRules: Boolean): PresetAdd {
        val result = one.withLock { addOnce(file, name, useRules) }
        Log.i(TAG, "Adding a preset ended: ${(result as? PresetAdd.Failed)?.failure ?: result}")
        return result
    }

    private suspend fun addOnce(file: PresetFile, name: String, useRules: Boolean): PresetAdd {
        val attempt = Attempt()
        var ended = false
        try {
            val end = withTimeoutOrNull(ADD_LIMIT) { handOver(attempt, file, name, useRules) } ?: AddEnd.NoAnswer
            val result = when (end) {
                is AddEnd.Known -> end.result
                AddEnd.NoAnswer -> afterNoAnswer(attempt, useRules)
            }
            ended = true
            return result
        } finally {
            // Started now, so it is next in line for the lock, before another add.
            if (!ended) scope.launch(start = CoroutineStart.UNDISPATCHED) { one.withLock { afterNoAnswer(attempt, useRules = false) } }
        }
    }

    /** Gives the page the file and waits for the answer, or for the page to go away, whichever is first. */
    private suspend fun handOver(attempt: Attempt, file: PresetFile, name: String, useRules: Boolean): AddEnd = channelFlow {
        bridge.isReady.first { it }
        launch {
            bridge.isReady.first { !it }
            send(AddEnd.NoAnswer)
        }
        launch {
            lease.status.first { it.isTakenOver() }
            send(AddEnd.NoAnswer)
        }
        launch(start = CoroutineStart.UNDISPATCHED) {
            val sent = bridge.messages.first { it is BridgeMessage.PresetAdding && it.requestId == attempt.requestId }
            attempt.sent = sent as BridgeMessage.PresetAdding
        }
        send(sendFile(attempt, file, name, useRules))
    }.first()

    /** The one place that sends a file on to SillyTavern. */
    private suspend fun sendFile(attempt: Attempt, file: PresetFile, name: String, useRules: Boolean): AddEnd {
        attempt.server = bridge.server.value
        if (!client.startImport(attempt.requestId, "json")) return AddEnd.Known(PresetAdd.Refused)
        if (!givePieces(attempt.requestId, file.content)) return AddEnd.NoAnswer
        val answer = bridge.messages.sendAndAwait({ client.addPreset(attempt.requestId, file.content.size.toLong(), name, useRules) }) {
            it is BridgeMessage.PresetResult && it.requestId == attempt.requestId
        } as BridgeMessage.PresetResult?
        if (answer == null) client.cancelImport(attempt.requestId)
        return when {
            answer == null -> AddEnd.Known(PresetAdd.Refused)
            answer.ok && answer.name != null -> AddEnd.Known(PresetAdd.Added(answer.name))
            answer.error == "unsure" -> AddEnd.NoAnswer
            else -> AddEnd.Known(failed(answer.failure()))
        }
    }

    private fun BridgeMessage.PresetResult.failure(): PresetImportFailure = when (error) {
        "notPreset" -> PresetImportFailure.NotAPreset
        "busy" -> PresetImportFailure.Generating
        else -> PresetImportFailure.NotAdded
    }

    /** False when the page lost the file. */
    private suspend fun givePieces(requestId: String, content: ByteArray): Boolean =
        content.indices.step(PIECE_BYTES).withIndex().all { (index, from) ->
            val piece = content.copyOfRange(from, minOf(from + PIECE_BYTES, content.size))
            client.importPiece(requestId, index, Base64.getEncoder().encodeToString(piece))
        }

    /** Stops what is left of [attempt] and finds out by the list whether it was added after all. Never sends it again. */
    private suspend fun afterNoAnswer(attempt: Attempt, useRules: Boolean): PresetAdd {
        client.cancelImport(attempt.requestId)
        val sent = attempt.sent ?: return failed(PresetImportFailure.NothingAdded)
        // SillyTavern may still be writing a file whose request was just stopped, so an empty first look isn't the last.
        for (wait in LOOKS) {
            delay(wait)
            withTimeoutOrNull(PAGE_LIMIT) { bridge.isReady.first { it } } ?: break
            // Another server's presets have nothing to do with it.
            if (attempt.server == null || attempt.server != bridge.server.value) break
            val answer = askOutcome(sent, useRules)
            when {
                answer?.name != null -> return PresetAdd.Added(answer.name)
                answer?.error != "nothing" -> break
                wait == LOOKS.last() -> return failed(PresetImportFailure.NothingAdded)
            }
        }
        return failed(PresetImportFailure.MaybeAdded)
    }

    private suspend fun askOutcome(sent: BridgeMessage.PresetAdding, useRules: Boolean): BridgeMessage.PresetResult? {
        val requestId = newRequestId()
        return withTimeoutOrNull(READ_LIMIT) {
            bridge.messages.sendAndAwait({ client.requestAddOutcome(requestId, sent.name, sent.names, useRules) }) {
                it is BridgeMessage.PresetResult && it.requestId == requestId
            }
        } as BridgeMessage.PresetResult?
    }

    private fun failed(failure: PresetImportFailure) = PresetAdd.Failed(failure)

    /** One file on its way. [sent]: it may have reached SillyTavern, on the page's [server] at that moment. */
    private class Attempt {
        val requestId = newRequestId()
        @Volatile var server: String? = null
        @Volatile var sent: BridgeMessage.PresetAdding? = null
    }

    private sealed interface AddEnd {
        data class Known(val result: PresetAdd) : AddEnd
        data object NoAnswer : AddEnd
    }

    internal companion object {
        private const val TAG = "PresetImport"

        private fun newRequestId() = "pi${UUID.randomUUID()}"

        /** 512 KB once encoded. A multiple of 3, so only the last piece is padded. */
        const val PIECE_BYTES = 384 * 1024

        /** For handing the file over and for SillyTavern's answer together: 10 MB on a slow connection. */
        val ADD_LIMIT = 2.minutes
        val READ_LIMIT = 15.seconds

        /** For a page that is loading again. */
        val PAGE_LIMIT = 30.seconds

        /** When to look for the preset after its request was stopped. */
        val LOOKS = listOf(1.seconds, 4.seconds)
    }
}
