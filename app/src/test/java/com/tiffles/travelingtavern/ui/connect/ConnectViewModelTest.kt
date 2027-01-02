package com.tiffles.travelingtavern.ui.connect

import com.tiffles.travelingtavern.domain.model.connection.ConnectionResult
import com.tiffles.travelingtavern.domain.model.connection.PasswordUpdate
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.repository.LocalNetworkAccess
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import com.tiffles.travelingtavern.domain.usecase.connection.TestConnectionUseCase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectViewModelTest {

    private val testConnection: TestConnectionUseCase = mockk()
    private val repository: ServerConfigRepository = mockk(relaxed = true)
    private val localNetwork: LocalNetworkAccess = mockk { coEvery { isMissingFor(any()) } returns false }
    private val saved = MutableStateFlow<ServerConfig?>(null)
    private lateinit var viewModel: ConnectViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { repository.observe() } returns saved
        viewModel = ConnectViewModel(testConnection, repository, localNetwork)
    }

    /** Change server: a server is already saved when Connect opens. */
    private fun openWithSaved(config: ServerConfig) {
        saved.value = config
        viewModel = ConnectViewModel(testConnection, repository, localNetwork)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.collectEvents(): List<ConnectEvent> {
        val events = mutableListOf<ConnectEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) }
        return events
    }

    @Test
    fun `connect is disabled until there is an address`() {
        assertFalse(viewModel.uiState.value.canConnect)

        viewModel.onUrlChange("192.0.2.1:8000")

        assertTrue(viewModel.uiState.value.canConnect)
    }

    @Test
    fun `success saves the normalized config and emits Saved`() = runTest {
        val events = collectEvents()
        viewModel.onUrlChange("192.0.2.1:8000/")
        viewModel.onLoginEnabledChange(true)
        viewModel.onUsernameChange("user")
        viewModel.onPasswordChange("pass")
        coEvery { testConnection(any(), "user", "pass") } returns ConnectionResult.Success

        viewModel.connect()

        assertEquals(listOf(ConnectEvent.Saved), events)
        coVerify { repository.save("http://192.0.2.1:8000", "user", PasswordUpdate.Replace("pass")) }
    }

    @Test
    fun `shows connecting while the test runs and ignores repeat taps`() = runTest {
        val gate = CompletableDeferred<ConnectionResult>()
        viewModel.onUrlChange("192.0.2.1:8000")
        coEvery { testConnection(any(), any(), any()) } coAnswers { gate.await() }

        viewModel.connect()
        viewModel.connect()
        viewModel.onUrlChange("ignored while connecting")

        assertEquals(ConnectStatus.Connecting, viewModel.uiState.value.status)
        assertEquals("192.0.2.1:8000", viewModel.uiState.value.url)
        coVerify(exactly = 1) { testConnection(any(), any(), any()) }
        gate.complete(ConnectionResult.Unreachable)
        assertEquals(ConnectStatus.Failed(ConnectionResult.Unreachable), viewModel.uiState.value.status)
    }

    @Test
    fun `failure shows the error, keeps the inputs and saves nothing`() = runTest {
        val events = collectEvents()
        viewModel.onUrlChange("192.0.2.1:8000")
        viewModel.onLoginEnabledChange(true)
        viewModel.onUsernameChange("user")
        viewModel.onPasswordChange("wrong")
        coEvery { testConnection(any(), any(), any()) } returns ConnectionResult.AuthFailed

        viewModel.connect()

        val state = viewModel.uiState.value
        assertEquals(ConnectStatus.Failed(ConnectionResult.AuthFailed), state.status)
        assertEquals(listOf("192.0.2.1:8000", "user", "wrong"), listOf(state.url, state.username, state.password))
        assertTrue(state.loginEnabled && state.canConnect)
        assertTrue(events.isEmpty())
        coVerify(exactly = 0) { repository.save(any(), any(), any()) }
    }

    @Test
    fun `editing any field clears the error`() = runTest {
        viewModel.onUrlChange("192.0.2.1:8000")
        coEvery { testConnection(any(), any(), any()) } returns ConnectionResult.Unreachable
        viewModel.connect()

        viewModel.onUrlChange("192.0.2.1:8080")

        assertEquals(ConnectStatus.Idle, viewModel.uiState.value.status)
    }

    @Test
    fun `auth required turns on the authentication fields`() = runTest {
        viewModel.onUrlChange("192.0.2.1:8000")
        coEvery { testConnection(any(), null, null) } returns ConnectionResult.AuthRequired

        viewModel.connect()

        assertTrue(viewModel.uiState.value.loginEnabled)
        assertEquals(ConnectStatus.Failed(ConnectionResult.AuthRequired), viewModel.uiState.value.status)
    }

    @Test
    fun `credentials are only sent when authentication is on`() = runTest {
        viewModel.onUrlChange("192.0.2.1:8000")
        viewModel.onUsernameChange("user")
        viewModel.onPasswordChange("pass")
        coEvery { testConnection("192.0.2.1:8000", null, null) } returns ConnectionResult.Success

        viewModel.connect()

        coVerify(exactly = 1) { testConnection("192.0.2.1:8000", null, null) }
        coVerify { repository.save("http://192.0.2.1:8000", null, PasswordUpdate.Clear) }
    }

    @Test
    fun `first launch starts empty`() {
        val state = viewModel.uiState.value

        assertEquals("", state.url)
        assertFalse(state.loginEnabled)
        assertFalse(state.keepsSavedPassword)
    }

    @Test
    fun `change server shows the saved address and login, never the password`() {
        openWithSaved(ServerConfig(SERVER, username = "user", hasPassword = true))

        val state = viewModel.uiState.value
        assertEquals(SERVER, state.url)
        assertTrue(state.loginEnabled)
        assertEquals("user", state.username)
        assertEquals("", state.password)
        assertTrue(state.keepsSavedPassword)
    }

    @Test
    fun `a saved server without login leaves the switch off`() {
        openWithSaved(ServerConfig(SERVER, username = null, hasPassword = false))

        assertEquals(SERVER, viewModel.uiState.value.url)
        assertFalse(viewModel.uiState.value.loginEnabled)
    }

    @Test
    fun `an empty password keeps the saved one`() = runTest {
        openWithSaved(ServerConfig(SERVER, username = "user", hasPassword = true))
        coEvery { testConnection(any(), "user", "", true) } returns ConnectionResult.Success

        viewModel.connect()

        coVerify { repository.save(SERVER, "user", PasswordUpdate.Keep) }
    }

    @Test
    fun `a typed password replaces the saved one`() = runTest {
        openWithSaved(ServerConfig(SERVER, username = "user", hasPassword = true))
        viewModel.onPasswordChange("new")
        coEvery { testConnection(any(), "user", "new", false) } returns ConnectionResult.Success

        viewModel.connect()

        coVerify { repository.save(SERVER, "user", PasswordUpdate.Replace("new")) }
    }

    @Test
    fun `turning the login off clears it`() = runTest {
        openWithSaved(ServerConfig(SERVER, username = "user", hasPassword = true))
        viewModel.onLoginEnabledChange(false)
        coEvery { testConnection(any(), null, null, false) } returns ConnectionResult.Success

        viewModel.connect()

        assertFalse(viewModel.uiState.value.keepsSavedPassword)
        coVerify { repository.save(SERVER, null, PasswordUpdate.Clear) }
    }

    @Test
    fun `a different address needs the password again`() = runTest {
        openWithSaved(ServerConfig(SERVER, username = "user", hasPassword = true))
        viewModel.onUrlChange("192.0.2.2:8000")

        val state = viewModel.uiState.value
        assertFalse(state.keepsSavedPassword)
        assertTrue(state.savedPasswordNeedsRetyping)
        coEvery { testConnection(any(), "user", "", false) } returns ConnectionResult.AuthFailed
        viewModel.connect()
        coVerify(exactly = 1) { testConnection("192.0.2.2:8000", "user", "", false) }
    }

    @Test
    fun `the same server typed differently still keeps the password`() {
        openWithSaved(ServerConfig(SERVER, username = "user", hasPassword = true))

        viewModel.onUrlChange("192.0.2.1:8000/")

        assertTrue(viewModel.uiState.value.keepsSavedPassword)
    }

    @Test
    fun `a slow saved config never overwrites what the user typed`() {
        val gate = CompletableDeferred<ServerConfig?>()
        every { repository.observe() } returns flow { emit(gate.await()) }
        viewModel = ConnectViewModel(testConnection, repository, localNetwork)
        viewModel.onUrlChange("192.0.2.9:8000")

        gate.complete(ServerConfig(SERVER, username = "user", hasPassword = true))

        assertEquals("192.0.2.9:8000", viewModel.uiState.value.url)
        assertFalse(viewModel.uiState.value.loginEnabled)
    }

    @Test
    fun `a changed username needs the password again`() = runTest {
        openWithSaved(ServerConfig(SERVER, username = "user", hasPassword = true))
        viewModel.onUsernameChange("someone")

        val state = viewModel.uiState.value
        assertFalse(state.keepsSavedPassword)
        assertTrue(state.savedPasswordNeedsRetyping)
        coEvery { testConnection(any(), "someone", "", false) } returns ConnectionResult.Success
        viewModel.connect()
        coVerify { repository.save(SERVER, "someone", PasswordUpdate.Clear) }
    }

    private companion object {
        const val SERVER = "http://192.0.2.1:8000"
    }

    @Test
    fun `a home address asks for the local network before anything is sent`() = runTest {
        val events = collectEvents()
        coEvery { localNetwork.isMissingFor("http://192.0.2.1:8000") } returns true
        viewModel.onUrlChange("192.0.2.1:8000")

        viewModel.connect()

        assertEquals(listOf(ConnectEvent.AskForLocalNetwork), events)
        assertTrue(viewModel.uiState.value.isConnecting)
        coVerify(exactly = 0) { testConnection(any(), any(), any(), any()) }
    }

    @Test
    fun `once the local network is allowed it connects`() = runTest {
        val events = collectEvents()
        coEvery { localNetwork.isMissingFor(any()) } returns true
        coEvery { testConnection(any(), any(), any(), any()) } returns ConnectionResult.Success
        viewModel.onUrlChange("192.0.2.1:8000")
        viewModel.connect()

        coEvery { localNetwork.isMissingFor(any()) } returns false
        viewModel.onLocalNetworkAnswered()

        assertEquals(listOf(ConnectEvent.AskForLocalNetwork, ConnectEvent.Saved), events)
    }

    @Test
    fun `a refused local network still tries the server, then says what is missing`() = runTest {
        coEvery { localNetwork.isMissingFor(any()) } returns true
        coEvery { testConnection(any(), any(), any(), any()) } returns ConnectionResult.Unreachable
        viewModel.onUrlChange("192.0.2.1:8000")
        viewModel.connect()

        viewModel.onLocalNetworkAnswered()

        coVerify(exactly = 1) { testConnection(any(), any(), any(), any()) }
        assertEquals(ConnectStatus.Failed(ConnectionResult.LocalNetworkBlocked), viewModel.uiState.value.status)
        assertTrue(viewModel.uiState.value.canConnect)
    }

    @Test
    fun `a refused local network doesn't matter when the server answers`() = runTest {
        val events = collectEvents()
        coEvery { localNetwork.isMissingFor(any()) } returns true
        coEvery { testConnection(any(), any(), any(), any()) } returns ConnectionResult.Success
        viewModel.onUrlChange("192.0.2.1:8000")
        viewModel.connect()

        viewModel.onLocalNetworkAnswered()

        assertEquals(ConnectEvent.Saved, events.last())
    }

    @Test
    fun `an answer about the local network that nobody asked for does nothing`() = runTest {
        viewModel.onUrlChange("192.0.2.1:8000")

        viewModel.onLocalNetworkAnswered()

        coVerify(exactly = 0) { testConnection(any(), any(), any(), any()) }
    }

    @Test
    fun `an address that redirects to https on the same host is tested and saved as https`() = runTest {
        val events = collectEvents()
        viewModel.onUrlChange("tavern.example")
        viewModel.onLoginEnabledChange(true)
        viewModel.onUsernameChange("user")
        viewModel.onPasswordChange("pass")
        coEvery { testConnection("tavern.example", "user", "pass") } returns ConnectionResult.Moved("https://tavern.example")
        coEvery { testConnection("https://tavern.example", "user", "pass") } returns ConnectionResult.Success

        viewModel.connect()

        assertEquals(listOf(ConnectEvent.Saved), events)
        assertEquals("https://tavern.example", viewModel.uiState.value.url)
        coVerify(exactly = 1) { repository.save(any(), any(), any()) }
        coVerify { repository.save("https://tavern.example", "user", PasswordUpdate.Replace("pass")) }
    }

    @Test
    fun `a redirect to another host, or from https to http, is shown but not followed`() = runTest {
        listOf("http://tavern.example" to "https://other.example", "https://tavern.example" to "http://tavern.example").forEach { (typed, target) ->
            viewModel.onUrlChange(typed)
            coEvery { testConnection(typed, null, null) } returns ConnectionResult.Moved(target)

            viewModel.connect()

            assertEquals(ConnectStatus.Failed(ConnectionResult.Moved(target)), viewModel.uiState.value.status)
            assertEquals(typed, viewModel.uiState.value.url)
        }
        coVerify(exactly = 0) { repository.save(any(), any(), any()) }
    }

    @Test
    fun `only the first redirect to https is followed`() = runTest {
        viewModel.onUrlChange("tavern.example")
        coEvery { testConnection("tavern.example", null, null) } returns ConnectionResult.Moved("https://tavern.example")
        coEvery { testConnection("https://tavern.example", null, null) } returns ConnectionResult.Moved("https://tavern.example:8443")

        viewModel.connect()

        assertEquals(ConnectStatus.Failed(ConnectionResult.Moved("https://tavern.example:8443")), viewModel.uiState.value.status)
    }

    @Test
    fun `the saved password doesn't follow an address that moved`() = runTest {
        openWithSaved(ServerConfig(baseUrl = "http://tavern.example", username = "user", hasPassword = true))
        coEvery { testConnection("http://tavern.example", "user", "", true) } returns ConnectionResult.Moved("https://tavern.example")
        coEvery { testConnection("https://tavern.example", "user", "", false) } returns ConnectionResult.AuthRequired

        viewModel.connect()

        assertEquals(ConnectStatus.Failed(ConnectionResult.AuthRequired), viewModel.uiState.value.status)
        assertTrue(viewModel.uiState.value.savedPasswordNeedsRetyping)
    }
}
