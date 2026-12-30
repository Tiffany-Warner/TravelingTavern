package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

/**
 * Asks the page something that changes nothing, also right after a return to the app or while the page still loads: [send] gets the
 * request's id, and the message [isAnswer] accepts is the answer. A page that starts again has forgotten the request, so it is asked
 * again. Null when the page isn't the active one. The caller bounds the wait.
 */
internal suspend fun askWhenBack(
    bridge: BridgeRepository,
    lease: LeaseStateStore,
    send: suspend (requestId: String) -> Boolean,
    isAnswer: (BridgeMessage, requestId: String) -> Boolean
): BridgeMessage? {
    while (true) {
        bridge.isReady.first { it }
        val reports = lease.reports.value
        val requestId = UUID.randomUUID().toString()
        when (val answer = bridge.messages.sendAndAwait({ send(requestId) }) { it == BridgeMessage.Ready || isAnswer(it, requestId) }) {
            BridgeMessage.Ready -> Unit
            // Refused right after a return to the app, while the page still makes sure that it is the active one: again once it says so.
            null -> withTimeoutOrNull(REPORT_LIMIT) { lease.reports.first { it != reports } } ?: return null
            else -> return answer
        }
    }
}

private val REPORT_LIMIT = 5.seconds
