package com.tiffles.travelingtavern.ui.apiconnections.models

import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiActionOutcome
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiChoice
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiForm
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ApiModelsViewModelTest {

    private val repository = FakeApiConnectionRepository()
    private val dispatcher = UnconfinedTestDispatcher()
    private val models = listOf(
        ApiModel("vendor/model-a", "Vendor: Model A"),
        ApiModel("vendor/model-b", "Vendor: Model B"),
        ApiModel("other/tiny", "Tiny")
    )

    private val connection = ApiConnection(
        api = "openai", chatSource = "openrouter", textType = "", connected = true, bypassed = false,
        model = "vendor/model-b", autoConnect = false,
        apis = listOf(ApiChoice("openai", "Chat Completion", ApiForm.Chat)),
        chatSources = emptyList(), textTypes = emptyList(),
        profilesAvailable = false, profiles = emptyList(), selectedProfileId = null
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository.connection.value = connection
        repository.modelsAnswer = Result.success(models)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(): ApiModelsViewModel {
        val vm = ApiModelsViewModel(repository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        runCurrent()
        return vm
    }

    private fun TestScope.events(vm: ApiModelsViewModel): MutableList<ApiModelsEvent> {
        val events = mutableListOf<ApiModelsEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.collect { events += it } }
        return events
    }

    private fun ApiModelsViewModel.content() = uiState.value as ApiModelsUiState.Content

    @Test
    fun `loads SillyTavern's list and marks the current model`() = runTest(dispatcher) {
        val vm = viewModel()

        assertEquals(models, vm.content().models)
        assertEquals("vendor/model-b", vm.content().selectedId)
    }

    @Test
    fun `a list that can't be loaded says so, and Retry asks again`() = runTest(dispatcher) {
        repository.modelsAnswer = Result.failure(IllegalStateException())
        val vm = viewModel()
        assertEquals(ApiModelsUiState.LoadFailed, vm.uiState.value)

        repository.modelsAnswer = Result.success(models)
        vm.retry()
        assertEquals(2, repository.modelsCalls)
        assertEquals(3, vm.content().models.size)
    }

    @Test
    fun `search matches the name or the id, any case`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.setQuery("model a")
        assertEquals(listOf("vendor/model-a"), vm.content().models.map { it.id })

        vm.setQuery("OTHER/")
        assertEquals(listOf("other/tiny"), vm.content().models.map { it.id })

        vm.setQuery("nothing like it")
        assertTrue(vm.content().models.isEmpty())
    }

    @Test
    fun `a tap picks exactly that model and closes`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)

        vm.pick("vendor/model-a")
        runCurrent()

        assertEquals(listOf("vendor/model-a"), repository.setModelCalls)
        assertEquals(listOf(ApiModelsEvent.Close), events)
    }

    @Test
    fun `a failed pick stays open with the error, and one pick at a time`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)
        repository.setModelAnswer = CompletableDeferred()

        vm.pick("vendor/model-a")
        vm.pick("other/tiny")
        assertEquals(listOf("vendor/model-a"), repository.setModelCalls)
        assertFalse(vm.content().canPick)

        repository.setModelAnswer.complete(ApiActionOutcome.Failed)
        runCurrent()
        assertTrue(vm.content().pickFailed)
        assertTrue(vm.content().canPick)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `a refused pick shows no error and can be tried again`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)
        repository.setModelAnswer = CompletableDeferred(ApiActionOutcome.Refused)

        vm.pick("vendor/model-a")
        runCurrent()

        assertFalse(vm.content().pickFailed)
        assertTrue(vm.content().canPick)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `no model can be picked while a reply is written`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.generating.value = true

        vm.pick("vendor/model-a")

        assertFalse(vm.content().canPick)
        assertTrue(repository.setModelCalls.isEmpty())
    }
}
