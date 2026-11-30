package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.bridge.sendAndAwait
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.model.ApiConnection
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.repository.ApiConnectionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** [ApiConnectionRepository] backed by the JS bridge's `apiConnection` state message. */
@Singleton
class ApiConnectionRepositoryImpl @Inject constructor(
    private val bridge: BridgeRepository,
    private val client: BridgeClient,
    private val holder: WebViewHolder
) : ApiConnectionRepository {

    override val connection: Flow<ApiConnection?> = bridge.apiConnection

    override val generating: Flow<Boolean> = bridge.generating

    override val pageState: Flow<PageState> = holder.pageState

    override suspend fun refresh() {
        withTimeoutOrNull(REFRESH_TIMEOUT_MS) {
            bridge.isReady.first { it }
            bridge.messages.sendAndAwait({ client.requestApiConnection() }) {
                it is BridgeMessage.ApiConnection || it is BridgeMessage.Error
            }
        }
    }

    internal companion object {
        const val REFRESH_TIMEOUT_MS = 15_000L
    }
}
