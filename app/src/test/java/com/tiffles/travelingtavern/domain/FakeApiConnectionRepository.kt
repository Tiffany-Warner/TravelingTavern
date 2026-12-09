package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.apiconnections.ApiActionOutcome
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnectOutcome
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnectRequest
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiModel
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.apiconnections.TestMessageOutcome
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
    var setModelAnswer: CompletableDeferred<ApiActionOutcome> = CompletableDeferred(ApiActionOutcome.Done)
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

    override suspend fun setModel(id: String): ApiActionOutcome {
        setModelCalls += id
        return setModelAnswer.await()
    }

    override suspend fun testMessage(): TestMessageOutcome {
        testCalls++
        return testAnswer.await()
    }

    /** Every profile call, as "select:<id>", "create:<name>", "update", "rename:<id>:<name>", "delete:<id>". */
    val profileCalls = mutableListOf<String>()
    var profileAnswer: CompletableDeferred<ApiActionOutcome> = CompletableDeferred(ApiActionOutcome.Done)
    var suggestion: CompletableDeferred<String?> = CompletableDeferred("custom mock-model - Default")

    private suspend fun profile(call: String): ApiActionOutcome {
        profileCalls += call
        return profileAnswer.await()
    }

    override suspend fun selectProfile(id: String?) = profile("select:$id")

    override suspend fun createProfile(name: String) = profile("create:$name")

    override suspend fun updateProfile() = profile("update")

    override suspend fun renameProfile(id: String, name: String) = profile("rename:$id:$name")

    override suspend fun deleteProfile(id: String) = profile("delete:$id")

    override suspend fun suggestProfileName(): String? = suggestion.await()

    override suspend fun setAutoConnect(enabled: Boolean): Result<Unit> {
        autoConnectCalls += enabled
        return Result.success(Unit)
    }
}
