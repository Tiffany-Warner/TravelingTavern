package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.ApiConnectOutcome
import com.tiffles.travelingtavern.domain.model.ApiConnectRequest
import com.tiffles.travelingtavern.domain.model.ApiConnection
import com.tiffles.travelingtavern.domain.model.ApiModel
import com.tiffles.travelingtavern.domain.model.ModelPickOutcome
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.TestMessageOutcome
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
    var modelsAnswer: Result<List<ApiModel>> = Result.success(emptyList())
    var modelsCalls = 0
    val setModelCalls = mutableListOf<String>()
    var setModelAnswer: CompletableDeferred<ModelPickOutcome> = CompletableDeferred(ModelPickOutcome.Picked)
    var testCalls = 0
    var testAnswer: CompletableDeferred<TestMessageOutcome> = CompletableDeferred(TestMessageOutcome.Answered)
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

    override suspend fun models(): Result<List<ApiModel>> {
        modelsCalls++
        return modelsAnswer
    }

    override suspend fun setModel(id: String): ModelPickOutcome {
        setModelCalls += id
        return setModelAnswer.await()
    }

    override suspend fun testMessage(): TestMessageOutcome {
        testCalls++
        return testAnswer.await()
    }

    override suspend fun setAutoConnect(enabled: Boolean): Result<Unit> {
        autoConnectCalls += enabled
        return Result.success(Unit)
    }
}
