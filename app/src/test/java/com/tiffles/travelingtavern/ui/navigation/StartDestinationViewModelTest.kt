package com.tiffles.travelingtavern.ui.navigation

import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StartDestinationViewModelTest {

    private val server = MutableStateFlow<ServerConfig?>(null)
    private val repository: ServerConfigRepository = mockk { every { observe() } returns server }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `opens Connect without a saved server, and stays there when one is saved`() {
        val viewModel = StartDestinationViewModel(repository)
        assertEquals(Routes.FullScreen.CONNECT, viewModel.startDestination.value)

        server.value = SAVED
        assertEquals(Routes.FullScreen.CONNECT, viewModel.startDestination.value)
    }

    @Test
    fun `opens Chats with a saved server`() {
        server.value = SAVED
        assertEquals(Routes.Tab.CHATS, StartDestinationViewModel(repository).startDestination.value)
    }

    private companion object {
        val SAVED = ServerConfig("http://192.0.2.1:8000", username = null, hasPassword = false)
    }
}
