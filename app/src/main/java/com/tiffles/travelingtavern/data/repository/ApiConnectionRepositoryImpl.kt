package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.ApiConnectInput
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeReply
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiActionOutcome
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnectOutcome
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnectRequest
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiModel
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.apiconnections.TestMessageOutcome
import com.tiffles.travelingtavern.domain.repository.ApiConnectionRepository
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [ApiConnectionRepository] backed by the JS bridge: the `apiConnection` state message, and
 * commands tagged with a request ID that wait for the page's answer carrying the same ID.
 */
@Singleton
class ApiConnectionRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val holder: WebViewHolder
) : ApiConnectionRepository {

    private val nextRequestId = AtomicLong()

    override val connection: Flow<ApiConnection?> = bridge.apiConnection

    override val generating: Flow<Boolean> = bridge.generating

    override val pageState: Flow<PageState> = holder.pageState

    override fun retry() = holder.retry()

    override suspend fun refresh() {
        withTimeoutOrNull(REFRESH_TIMEOUT) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait({ client.requestApiConnection() }) {
                it is BridgeMessage.ApiConnection || it is BridgeMessage.Error
            }
        }
    }

    override suspend fun connect(request: ApiConnectRequest): ApiConnectOutcome {
        val input = ApiConnectInput(request.api, request.source, request.type, request.key, request.url, request.model, request.unencrypted)
        return when (val reply = request(CONNECT_TIMEOUT) { client.connectApi(it, input) }) {
            BridgeReply.TimedOut -> ApiConnectOutcome.Failed
            is BridgeReply.Answered -> when ((reply.message as? BridgeMessage.ApiConnectResult)?.outcome) {
                null -> if (reply.message == null) ApiConnectOutcome.Refused else ApiConnectOutcome.Failed
                OUTCOME_CONNECTED -> ApiConnectOutcome.Connected
                OUTCOME_NOT_CONNECTED -> ApiConnectOutcome.NotConnected
                OUTCOME_KEY_FAILED -> ApiConnectOutcome.KeyFailed
                OUTCOME_ASK_UNENCRYPTED -> ApiConnectOutcome.AsksUnencrypted
                else -> ApiConnectOutcome.Failed
            }
        }
    }

    override suspend fun models(): Result<List<ApiModel>> {
        val answer = (request(ACTION_TIMEOUT) { client.requestApiModels(it) } as? BridgeReply.Answered)?.message
        val list = (answer as? BridgeMessage.ApiModels)?.takeIf { it.ok } ?: return Result.failure(IllegalStateException("models"))
        return Result.success(list.models.map { ApiModel(it.id, it.name.ifBlank { it.id }) })
    }

    override suspend fun setModel(id: String): ApiActionOutcome = action(ACTION_TIMEOUT) { client.setModel(it, id) }

    override suspend fun selectProfile(id: String?): ApiActionOutcome = action(CONNECT_TIMEOUT) { client.selectProfile(it, id) }

    override suspend fun createProfile(name: String): ApiActionOutcome = action(ACTION_TIMEOUT) { client.createProfile(it, name) }

    override suspend fun updateProfile(): ApiActionOutcome = action(ACTION_TIMEOUT) { client.updateProfile(it) }

    override suspend fun renameProfile(id: String, name: String): ApiActionOutcome =
        action(ACTION_TIMEOUT) { client.renameProfile(it, id, name) }

    override suspend fun deleteProfile(id: String): ApiActionOutcome = action(ACTION_TIMEOUT) { client.deleteProfile(it, id) }

    override suspend fun suggestProfileName(): String? {
        val answer = (request(ACTION_TIMEOUT) { client.requestProfileName(it) } as? BridgeReply.Answered)?.message
        return (answer as? BridgeMessage.ApiResult)?.takeIf { it.ok }?.name?.takeIf { it.isNotBlank() }
    }

    override suspend fun testMessage(): TestMessageOutcome =
        when (val reply = request(TEST_MESSAGE_TIMEOUT) { client.testMessage(it) }) {
            BridgeReply.TimedOut -> TestMessageOutcome.NoAnswer
            is BridgeReply.Answered -> when ((reply.message as? BridgeMessage.ApiResult)?.ok) {
                true -> TestMessageOutcome.Answered
                false -> TestMessageOutcome.NoAnswer
                null -> if (reply.message == null) TestMessageOutcome.Refused else TestMessageOutcome.NoAnswer
            }
        }

    override suspend fun setAutoConnect(enabled: Boolean): Result<Unit> = okResult(ACTION_TIMEOUT) { client.setAutoConnect(it, enabled) }

    /** A command answered by `apiResult`: [ApiActionOutcome.Refused] when the lease refused it, else Done only on `ok`. */
    private suspend fun action(timeout: Duration, send: suspend (requestId: String) -> Boolean): ApiActionOutcome =
        when (val reply = request(timeout, send)) {
            BridgeReply.TimedOut -> ApiActionOutcome.Failed
            is BridgeReply.Answered -> when ((reply.message as? BridgeMessage.ApiResult)?.ok) {
                true -> ApiActionOutcome.Done
                false -> ApiActionOutcome.Failed
                null -> if (reply.message == null) ApiActionOutcome.Refused else ApiActionOutcome.Failed
            }
        }

    /** A command answered by `apiResult`: success only on `ok`. */
    private suspend fun okResult(timeout: Duration, send: suspend (requestId: String) -> Boolean): Result<Unit> {
        val answer = (request(timeout, send) as? BridgeReply.Answered)?.message
        return if ((answer as? BridgeMessage.ApiResult)?.ok == true) Result.success(Unit) else Result.failure(IllegalStateException("apiResult"))
    }

    /** Sends a tagged request (once the page is ready); a refusal answers null, no answer in time is [BridgeReply.TimedOut]. */
    private suspend fun request(timeout: Duration, send: suspend (requestId: String) -> Boolean): BridgeReply {
        val requestId = "ac${nextRequestId.incrementAndGet()}"
        val reply = withTimeoutOrNull(timeout) {
            bridge.isReady.first { it }
            BridgeReply.Answered(bridge.messages.sendAndAwait({ send(requestId) }) { it.requestId() == requestId })
        } ?: BridgeReply.TimedOut
        if (reply == BridgeReply.TimedOut) Log.w(TAG, "No answer to an API connections request within $timeout")
        return reply
    }

    private fun BridgeMessage.requestId(): String? = when (this) {
        is BridgeMessage.ApiConnectResult -> requestId
        is BridgeMessage.ApiResult -> requestId
        is BridgeMessage.ApiModels -> requestId
        else -> null
    }

    internal companion object {
        private const val TAG = "ApiConnectionRepository"
        private const val OUTCOME_CONNECTED = "connected"
        private const val OUTCOME_NOT_CONNECTED = "notConnected"
        private const val OUTCOME_KEY_FAILED = "keyFailed"
        private const val OUTCOME_ASK_UNENCRYPTED = "askUnencrypted"
        val REFRESH_TIMEOUT = 15.seconds

        /** Connect (and selecting a profile, which applies it): SillyTavern's own check waits up to 15 s. */
        val CONNECT_TIMEOUT = 20.seconds

        /** For a whole answer, also of a slow model that thinks first. */
        val TEST_MESSAGE_TIMEOUT = 60.seconds
        val ACTION_TIMEOUT = 10.seconds
    }
}
