package com.tiffles.travelingtavern.ui.settings

import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.FakeLeaseRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.FakePersonaRepository
import com.tiffles.travelingtavern.domain.FakePresetRepository
import com.tiffles.travelingtavern.domain.FakePictureRepository
import com.tiffles.travelingtavern.domain.FakeVoiceRepository
import com.tiffles.travelingtavern.domain.model.appearance.Appearance
import com.tiffles.travelingtavern.domain.repository.AppearanceRepository
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsMemoryBooksRowTest {

    private val dispatcher = StandardTestDispatcher()
    private val memoryBooks = FakeMemoryBooksRepository()
    private val settings = FakeMemoryBooksSettingsRepository()
    private val serverConfig: ServerConfigRepository = mockk { every { observe() } returns flowOf(null) }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val presets = FakePresetRepository()

    private fun viewModel() = SettingsViewModel(
        serverConfig, FakePersonaRepository(), FakeLeaseRepository(), FakeApiConnectionRepository(), presets, memoryBooks, settings,
        FakeVoiceRepository(), FakePictureRepository(),
        mockk<AppearanceRepository> { every { appearance } returns MutableStateFlow(Appearance.Light) }
    )

    @Test
    fun `the row names the default profile while Memory Books is on, and hides when it is off`() = runTest(dispatcher) {
        val vm = viewModel()
        backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()
        assertEquals(MemoryBooksRow.Named("Main"), vm.uiState.value.memoryBooks)

        settings.makeDefault(settings.current.profiles[0].ref)
        advanceUntilIdle()
        assertEquals(MemoryBooksRow.Named("Current SillyTavern Settings"), vm.uiState.value.memoryBooks)

        memoryBooks.available.value = false
        advanceUntilIdle()
        assertEquals(MemoryBooksRow.Hidden, vm.uiState.value.memoryBooks)
    }

    @Test
    fun `the Memory Books row says when its settings couldn't be read`() = runTest(dispatcher) {
        settings.failReads = true
        val vm = viewModel()
        backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()
        assertEquals(MemoryBooksRow.Unreadable, vm.uiState.value.memoryBooks)
    }
}
