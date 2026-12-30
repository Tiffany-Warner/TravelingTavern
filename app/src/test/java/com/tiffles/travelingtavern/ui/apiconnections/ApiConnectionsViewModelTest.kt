package com.tiffles.travelingtavern.ui.apiconnections

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiChoice
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnectOutcome
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiForm
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiSetup
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiStatus
import com.tiffles.travelingtavern.domain.model.apiconnections.KeyRule
import com.tiffles.travelingtavern.domain.model.apiconnections.ModelKind
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.apiconnections.TestMessageOutcome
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ApiConnectionsViewModelTest {

    private val repository = FakeApiConnectionRepository()
    private val dispatcher = UnconfinedTestDispatcher()

    private val custom = ApiSetup(
        id = "custom", name = "Custom (OpenAI-compatible)", setUp = true, key = KeyRule.Optional,
        hasAddress = true, address = "http://192.0.2.1:5001/v1", modelKind = ModelKind.Text, model = "mock-model"
    )
    private val openRouter = ApiSetup(id = "openrouter", name = "OpenRouter", setUp = true, key = KeyRule.Required, modelKind = ModelKind.List)
    private val azure = ApiSetup(id = "azure_openai", name = "Azure OpenAI", setUp = false)
    private val koboldCpp = ApiSetup(
        id = "koboldcpp", name = "KoboldCpp", setUp = true, key = KeyRule.Optional, hasAddress = true, modelKind = ModelKind.Server
    )

    private fun connection(
        source: String = "custom",
        connected: Boolean = true,
        bypassed: Boolean = false,
        chatSources: List<ApiSetup> = listOf(custom, openRouter, azure)
    ) = ApiConnection(
        api = "openai", chatSource = source, textType = "koboldcpp", connected = connected, bypassed = bypassed,
        model = "mock-model", autoConnect = false,
        apis = listOf(
            ApiChoice("openai", "Chat Completion", ApiForm.Chat),
            ApiChoice("textgenerationwebui", "Text Completion", ApiForm.Text),
            ApiChoice("koboldhorde", "AI Horde", null)
        ),
        chatSources = chatSources, textTypes = listOf(koboldCpp),
        profilesAvailable = false, profiles = emptyList(), selectedProfileId = null
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(state: ApiConnection? = connection()): ApiConnectionsViewModel {
        repository.connection.value = state
        val vm = ApiConnectionsViewModel(repository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        runCurrent()
        return vm
    }

    private fun TestScope.events(vm: ApiConnectionsViewModel): MutableList<ApiConnectionsEvent> {
        val events = mutableListOf<ApiConnectionsEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.collect { events += it } }
        return events
    }

    private fun ApiConnectionsViewModel.content() = uiState.value as ApiConnectionsUiState.Content

    private fun ApiConnectionsViewModel.typeKey(key: String) {
        keyField.setTextAndPlaceCursorAtEnd(key)
        onKeyChanged(key.isNotEmpty())
    }

    @Test
    fun `loading until SillyTavern reports, error when the page failed, and a refresh on open`() = runTest(dispatcher) {
        val vm = viewModel(state = null)
        assertEquals(ApiConnectionsUiState.Loading, vm.uiState.value)
        assertEquals(1, repository.refreshCount)

        repository.pageState.value = PageState.Error(PageError.Unreachable)
        runCurrent()
        assertEquals(ApiConnectionsUiState.Error(PageError.Unreachable), vm.uiState.value)
    }

    @Test
    fun `the form follows SillyTavern's selection`() = runTest(dispatcher) {
        val content = viewModel().content()

        assertEquals("openai", content.api?.id)
        assertTrue(content.isChat)
        assertEquals(custom, content.setup)
        assertEquals("http://192.0.2.1:5001/v1", content.address)
        assertEquals("mock-model", content.model)
        assertFalse(content.hasChanges)
    }

    @Test
    fun `status is Not checked when bypassed`() = runTest(dispatcher) {
        assertEquals(ApiStatus.NotChecked, viewModel(connection(bypassed = true)).content().status)
    }

    @Test
    fun `the form per API and source - key, address, model kind, Set up in full SillyTavern`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.selectChoice("openrouter")
        assertEquals(KeyRule.Required, vm.content().setup?.key)
        assertFalse(vm.content().setup!!.hasAddress)
        assertEquals(ModelKind.List, vm.content().setup?.modelKind)

        vm.selectChoice("azure_openai")
        assertFalse(vm.content().hasForm)

        vm.selectApi("textgenerationwebui")
        assertEquals(koboldCpp, vm.content().setup)
        assertEquals(ModelKind.Server, vm.content().setup?.modelKind)

        vm.selectApi("koboldhorde")
        assertFalse(vm.content().hasForm)
    }

    @Test
    fun `Connect needs a key typed or saved where one is required`() = runTest(dispatcher) {
        val vm = viewModel(connection(source = "openrouter"))
        assertFalse(vm.content().canConnect)

        vm.typeKey("k")
        assertTrue(vm.content().canConnect)

        repository.connection.value = connection(
            source = "openrouter",
            chatSources = listOf(custom, openRouter.copy(keyLabel = "home"), azure)
        )
        vm.typeKey("")
        runCurrent()
        assertTrue(vm.content().canConnect)
    }

    @Test
    fun `Connect needs an address where one is taken`() = runTest(dispatcher) {
        val vm = viewModel()
        assertTrue(vm.content().canConnect)

        vm.setAddress("  ")
        assertFalse(vm.content().canConnect)
    }

    @Test
    fun `Connect is disabled while a reply generates`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.generating.value = true
        runCurrent()

        assertFalse(vm.content().canConnect)
        vm.connect()
        assertTrue(repository.connectRequests.isEmpty())
    }

    @Test
    fun `Connect sends the typed key, a changed address and a typed model, then clears the key`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.typeKey("sk-test")
        vm.setAddress("http://192.0.2.2:5001/v1")
        vm.setModel("other-model")

        vm.connect()
        runCurrent()

        val request = repository.connectRequests.single()
        assertEquals("openai", request.api)
        assertEquals("custom", request.source)
        assertNull(request.type)
        assertEquals("sk-test", request.key)
        assertEquals("http://192.0.2.2:5001/v1", request.url)
        assertEquals("other-model", request.model)
        assertEquals("", vm.keyField.text.toString())
        assertFalse(vm.content().keyTyped)
    }

    @Test
    fun `Connect leaves out an empty key and an unchanged address and model`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.connect()
        runCurrent()

        val request = repository.connectRequests.single()
        assertNull(request.key)
        assertNull(request.url)
        assertNull(request.model)
    }

    @Test
    fun `the eye shows only a typed key and masks it again after Connect, an empty field and leaving view`() = runTest(dispatcher) {
        val vm = viewModel(connection(source = "openrouter"))
        vm.toggleKeyVisible()
        assertFalse(vm.content().keyVisible)

        vm.typeKey("sk-test")
        assertFalse(vm.content().keyVisible)
        vm.toggleKeyVisible()
        assertTrue(vm.content().keyVisible)
        vm.toggleKeyVisible()
        assertFalse(vm.content().keyVisible)

        vm.toggleKeyVisible()
        vm.typeKey("")
        assertFalse(vm.content().keyVisible)

        vm.typeKey("sk-test")
        vm.toggleKeyVisible()
        vm.hideKey()
        assertFalse(vm.content().keyVisible)

        vm.toggleKeyVisible()
        vm.connect()
        runCurrent()
        assertFalse(vm.content().keyVisible)
    }

    @Test
    fun `the key is cleared after a failure and after a timeout too`() = runTest(dispatcher) {
        val vm = viewModel(connection(source = "openrouter"))
        listOf(
            ApiConnectOutcome.NotConnected,
            ApiConnectOutcome.Failed,
            ApiConnectOutcome.KeyFailed,
            ApiConnectOutcome.Refused,
            ApiConnectOutcome.Connected
        ).forEach { outcome ->
            repository.connectAnswer = CompletableDeferred(outcome)
            vm.typeKey("sk-test")
            vm.connect()
            runCurrent()
            assertEquals(outcome.name, "", vm.keyField.text.toString())
            assertFalse(vm.content().keyTyped)
        }
    }

    @Test
    fun `the key never appears in the UI state`() = runTest(dispatcher) {
        val vm = viewModel(connection(source = "openrouter"))
        vm.typeKey("sk-secret-123")
        assertFalse(vm.uiState.value.toString().contains("sk-secret-123"))

        repository.connectAnswer = CompletableDeferred()
        vm.connect()
        runCurrent()
        assertFalse(vm.uiState.value.toString().contains("sk-secret-123"))
        assertFalse(repository.connectRequests.single().toString().contains("sk-secret-123"))
    }

    @Test
    fun `while connecting the form is read-only and the status says so`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.connectAnswer = CompletableDeferred()

        vm.connect()
        runCurrent()
        assertTrue(vm.content().connecting)
        assertFalse(vm.content().canConnect)

        vm.setAddress("http://192.0.2.9:1/v1")
        assertEquals("http://192.0.2.1:5001/v1", vm.content().address)
    }

    @Test
    fun `outcomes map to the inline errors`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.connectAnswer = CompletableDeferred(ApiConnectOutcome.NotConnected)
        vm.connect()
        runCurrent()
        assertEquals(ApiConnectionsError.Unreachable("http://192.0.2.1:5001/v1"), vm.content().error)

        vm.selectChoice("openrouter")
        vm.typeKey("k")
        repository.connectAnswer = CompletableDeferred(ApiConnectOutcome.Failed)
        vm.connect()
        runCurrent()
        assertEquals(ApiConnectionsError.CheckKey, vm.content().error)

        vm.typeKey("k")
        repository.connectAnswer = CompletableDeferred(ApiConnectOutcome.KeyFailed)
        vm.connect()
        runCurrent()
        assertEquals(ApiConnectionsError.KeySaveFailed, vm.content().error)
    }

    @Test
    fun `a refused Connect shows no error, a successful one drops the edits`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.connectAnswer = CompletableDeferred(ApiConnectOutcome.Refused)
        vm.connect()
        runCurrent()
        assertNull(vm.content().error)

        vm.setAddress("http://192.0.2.2:5001/v1")
        repository.connectAnswer = CompletableDeferred(ApiConnectOutcome.Connected)
        vm.connect()
        runCurrent()
        assertNull(vm.content().error)
        assertFalse(vm.content().hasChanges)
    }

    @Test
    fun `Back asks first only with a typed key or a change`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)

        vm.back()
        assertEquals(listOf(ApiConnectionsEvent.Close), events)

        vm.typeKey("k")
        vm.back()
        assertTrue(vm.content().showDiscard)
        vm.keepEditing()
        assertFalse(vm.content().showDiscard)

        vm.typeKey("")
        vm.selectChoice("openrouter")
        vm.back()
        assertTrue(vm.content().showDiscard)
        vm.discard()
        assertEquals(2, events.size)
    }

    @Test
    fun `discard clears a typed key`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.typeKey("k")
        vm.back()
        vm.discard()

        assertEquals("", vm.keyField.text.toString())
    }

    @Test
    fun `a changed model alone doesn't ask before leaving`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setModel("other")

        assertFalse(vm.content().asksBeforeLeaving)
    }

    @Test
    fun `the model list opens only once this list setup is the connected one`() = runTest(dispatcher) {
        val vm = viewModel(connection(source = "openrouter", connected = false))
        val events = events(vm)
        assertFalse(vm.content().canPickModel)
        vm.openModels()
        assertTrue(events.isEmpty())

        repository.connection.value = connection(source = "openrouter", connected = true)
        assertTrue(vm.content().canPickModel)
        vm.openModels()
        assertEquals(listOf(ApiConnectionsEvent.OpenModels), events)

        vm.selectChoice("custom")
        assertFalse(vm.content().canPickModel)
    }

    @Test
    fun `the model list waits while a reply generates`() = runTest(dispatcher) {
        val vm = viewModel(connection(source = "openrouter", connected = true))
        repository.generating.value = true

        assertFalse(vm.content().canPickModel)
    }

    @Test
    fun `Test Message is enabled while connected or not checked, and not while generating`() = runTest(dispatcher) {
        val vm = viewModel(connection(connected = false))
        assertFalse(vm.content().canTestMessage)

        repository.connection.value = connection(connected = true, bypassed = true)
        assertTrue(vm.content().canTestMessage)

        repository.connection.value = connection(connected = true)
        assertTrue(vm.content().canTestMessage)

        repository.generating.value = true
        assertFalse(vm.content().canTestMessage)
        vm.testMessage()
        assertEquals(0, repository.testCalls)
    }

    @Test
    fun `Test Message runs once per tap and reports its result`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)
        repository.testAnswer = CompletableDeferred()

        vm.testMessage()
        vm.testMessage()
        assertEquals(1, repository.testCalls)
        assertTrue(vm.content().testing)
        assertFalse(vm.content().canConnect)

        repository.testAnswer.complete(TestMessageOutcome.Answered)
        runCurrent()
        assertFalse(vm.content().testing)
        assertEquals(listOf(ApiConnectionsEvent.TestResult(answered = true)), events)

        repository.testAnswer = CompletableDeferred(TestMessageOutcome.NoAnswer)
        vm.testMessage()
        runCurrent()
        assertEquals(ApiConnectionsEvent.TestResult(answered = false), events.last())
        assertEquals(2, repository.testCalls)
    }

    @Test
    fun `a refused Test Message shows nothing`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)
        repository.testAnswer = CompletableDeferred(TestMessageOutcome.Refused)

        vm.testMessage()
        runCurrent()

        assertTrue(events.isEmpty())
        assertFalse(vm.content().testing)
    }

    @Test
    fun `nothing generates on its own - opening the screen and connecting send no Test Message`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.connect()
        runCurrent()

        assertEquals(0, repository.testCalls)
    }

    @Test
    fun `Auto-connect saves through SillyTavern and is ignored while generating`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setAutoConnect(true)
        runCurrent()
        assertEquals(listOf(true), repository.autoConnectCalls)

        repository.generating.value = true
        runCurrent()
        vm.setAutoConnect(false)
        runCurrent()
        assertEquals(listOf(true), repository.autoConnectCalls)
    }

    @Test
    fun `the error of a failed Connect stays when the key field is emptied, until something is typed`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.typeKey("sk-1")
        repository.connectAnswer = CompletableDeferred(ApiConnectOutcome.KeyFailed)
        vm.connect()
        runCurrent()

        // The screen hears of the emptied field only now.
        vm.onKeyChanged(false)
        runCurrent()
        assertEquals(ApiConnectionsError.KeySaveFailed, vm.content().error)

        vm.typeKey("s")
        runCurrent()
        assertNull(vm.content().error)
    }

    @Test
    fun `before a key goes out without encryption the user is asked, and the typed key stays for the answer`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.typeKey("sk-1")
        repository.connectAnswer = CompletableDeferred(ApiConnectOutcome.AsksUnencrypted)
        vm.connect()
        runCurrent()
        assertTrue(vm.content().confirmUnencrypted)
        assertEquals("sk-1", vm.keyField.text.toString())

        vm.dismissUnencrypted()
        runCurrent()
        vm.connectUnencrypted()
        assertEquals("no yes, no request", 1, repository.connectRequests.size)

        vm.connect()
        runCurrent()
        repository.connectAnswer = CompletableDeferred(ApiConnectOutcome.Connected)
        vm.connectUnencrypted()
        runCurrent()
        val (key, unencrypted) = repository.connectRequests.last().let { it.key to it.unencrypted }
        assertEquals("sk-1" to true, key to unencrypted)
        assertFalse(vm.content().confirmUnencrypted)
        assertEquals("", vm.keyField.text.toString())
    }
}
