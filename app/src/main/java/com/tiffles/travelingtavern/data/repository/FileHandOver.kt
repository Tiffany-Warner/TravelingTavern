package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.session.isTakenOver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Base64

/** 512 KB once encoded. A multiple of 3, so only the last piece is padded. */
internal const val FILE_PIECE_BYTES = 384 * 1024

/** Gives the page [content], for which `startImport` made room under [requestId]. False when the page lost it. */
internal suspend fun BridgeClient.givePieces(requestId: String, content: ByteArray): Boolean =
    content.indices.step(FILE_PIECE_BYTES).withIndex().all { (index, from) ->
        val piece = content.copyOfRange(from, minOf(from + FILE_PIECE_BYTES, content.size))
        importPiece(requestId, index, Base64.getEncoder().encodeToString(piece))
    }

/** Waits for the page, then does [work]; [lost] when the page goes away or is taken over before that is done. */
internal suspend fun <T> untilPageLost(
    bridge: BridgeRepository,
    lease: LeaseStateStore,
    lost: T,
    work: suspend CoroutineScope.() -> T
): T = channelFlow {
    bridge.isReady.first { it }
    launch {
        bridge.isReady.first { !it }
        send(lost)
    }
    launch {
        lease.status.first { it.isTakenOver() }
        send(lost)
    }
    send(work())
}.first()
