package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.ApiConnectOutcome
import com.tiffles.travelingtavern.domain.model.ApiConnectRequest
import com.tiffles.travelingtavern.domain.model.ApiConnection
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.repository.ApiConnectionRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory [ApiConnectionRepository]: tests set the state and decide each answer. */
class FakeApiConnectionRepository : ApiConnectionRepository {
    override val connection = MutableStateFlow<ApiConnection?>(null)
    override val generating = MutableStateFlow(false)
    override val pageState = MutableStateFlow<PageState>(PageState.Ready)

    val connectRequests = mutableListOf<ApiConnectRequest>()
    var connectAnswer: CompletableDeferred<ApiConnectOutcome> = CompletableDeferred(ApiConnectOutcome.Connected)
    val autoConnectCalls = mutableListOf<Boolean>()
    var refreshCount = 0
    var retryCount = 0

    override fun retry() {
        retryCount++
    }

    override suspend fun refresh() {
        refreshCount++
    }

    override suspend fun connect(request: ApiConnectRequest): ApiConnectOutcome {
        connectRequests += request
        return connectAnswer.await()
    }

    override suspend fun setAutoConnect(enabled: Boolean): Result<Unit> {
        autoConnectCalls += enabled
        return Result.success(Unit)
    }
}
