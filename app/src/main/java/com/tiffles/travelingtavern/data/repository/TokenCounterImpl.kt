package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.domain.repository.TokenCounter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/** [TokenCounter] backed by the JS bridge; gives up after [TIMEOUT], including the wait for the page. */
@Singleton
class TokenCounterImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient
) : TokenCounter {

    private val nextRequestId = AtomicLong()

    override suspend fun count(text: String): Int? {
        val requestId = "tc${nextRequestId.incrementAndGet()}"
        val answer = withTimeoutOrNull(TIMEOUT) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait({ client.countTokens(requestId, text) }) {
                it is BridgeMessage.TokenCount && it.requestId == requestId
            }
        } as? BridgeMessage.TokenCount
        if (answer == null) Log.w(TAG, "No token count within $TIMEOUT, or refused")
        // The page says 0 when SillyTavern came back without a number; no text is 0 tokens long.
        return answer?.count?.takeIf { it > 0 || text.isEmpty() }
    }

    internal companion object {
        private const val TAG = "TokenCounter"
        val TIMEOUT = 5.seconds
    }
}
