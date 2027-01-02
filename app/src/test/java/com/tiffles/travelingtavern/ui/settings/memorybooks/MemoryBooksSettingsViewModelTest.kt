package com.tiffles.travelingtavern.ui.settings.memorybooks

import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.fakeSettings
import com.tiffles.travelingtavern.domain.fakeSetup
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.memorybooks.AutoMemoryCount
import com.tiffles.travelingtavern.domain.model.memorybooks.HideAfterMemory
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksAvailability
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettingChange
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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
class MemoryBooksSettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeMemoryBooksSettingsRepository()
    private val memoryBooks = FakeMemoryBooksRepository()
    private val page = FakePageRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = MemoryBooksSettingsViewModel(repository, memoryBooks, page)

    private fun MemoryBooksSettingsViewModel.ready() = uiState.value as MemoryBooksSettingsUiState.Ready

    @Test
    fun `the settings are read on opening, and a failed read offers Retry`() = runTest(dispatcher) {
        repository.failReads = true
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(MemoryBooksSettingsUiState.LoadFailed, vm.uiState.value)

        repository.failReads = false
        vm.retry()
        advanceUntilIdle()
        assertEquals(repository.current, vm.ready().setup)
    }

    @Test
    fun `the Side prompts row counts only side prompts that run by themselves and are on`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(0, vm.ready().sidePromptsOn)

        repository.sidePrompts.replaceAll { it.copy(enabled = true) }
        repository.sidePrompts()
        advanceUntilIdle()
        // Notes runs only by hand and Memory Assistance is never counted: only Assess.
        assertEquals(1, vm.ready().sidePromptsOn)
    }

    @Test
    fun `Memory Books turned off shows Off`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        memoryBooks.available.value = false
        advanceUntilIdle()
        assertEquals(MemoryBooksSettingsUiState.Off, vm.uiState.value)
    }

    @Test
    fun `a page reload shows Loading, and Off only when Memory Books is missing on the new page`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        memoryBooks.available.value = false
        memoryBooks.availability.value = MemoryBooksAvailability.Checking
        advanceUntilIdle()
        assertEquals(MemoryBooksSettingsUiState.Loading, vm.uiState.value)
        memoryBooks.availability.value = MemoryBooksAvailability.Off
        advanceUntilIdle()
        assertEquals(MemoryBooksSettingsUiState.Off, vm.uiState.value)
    }

    @Test
    fun `the page reload after a prompt save isn't Memory Books turning off`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repository.promptReload.value = PromptReload.Reloading
        memoryBooks.available.value = false
        advanceUntilIdle()
        assertEquals(MemoryBooksSettingsUiState.Loading, vm.uiState.value)
    }

    @Test
    fun `an error page shows the server error, and its Retry reloads the page`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        memoryBooks.available.value = false
        memoryBooks.availability.value = MemoryBooksAvailability.Checking
        page.pageState.value = PageState.Error(PageError.Unreachable)
        advanceUntilIdle()
        assertEquals(MemoryBooksSettingsUiState.ServerError(PageError.Unreachable), vm.uiState.value)
        vm.retryPage()
        assertEquals(1, page.retryCalls)
    }

    @Test
    fun `when Memory Books comes back the settings are read again`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        memoryBooks.available.value = false
        advanceUntilIdle()
        repository.current = repository.current.copy(settings = repository.current.settings.copy(keepVisible = 7))
        memoryBooks.available.value = true
        advanceUntilIdle()
        assertEquals(7, vm.ready().setup.settings.keepVisible)
    }

    @Test
    fun `each control saves its own change at once`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val all = listOf(
            MemoryBooksSettingChange.ReviewMemories(true), MemoryBooksSettingChange.AutoMemories(true),
            MemoryBooksSettingChange.Count(AutoMemoryCount.Tokens), MemoryBooksSettingChange.AutoTokens(8000),
            MemoryBooksSettingChange.AutoMessages(25), MemoryBooksSettingChange.ReviewSummaries(true),
            MemoryBooksSettingChange.Hide(HideAfterMemory.Nothing), MemoryBooksSettingChange.KeepVisible(5),
            MemoryBooksSettingChange.EarlierMemories(3), MemoryBooksSettingChange.MaxLength(0)
        )
        repository.writeGate = CompletableDeferred()
        all.forEach { vm.set(it) }
        runCurrent()
        val shown = vm.ready().setup.settings
        assertEquals(true, shown.autoMemories)
        assertEquals(AutoMemoryCount.Tokens, shown.autoCount)
        assertEquals(8000, shown.autoTokens)
        assertEquals(HideAfterMemory.Nothing, shown.hide)
        assertEquals(0, shown.maxLength)

        repository.writeGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(all, repository.changes)
        assertEquals(repository.current, vm.ready().setup)
    }

    @Test
    fun `picking a value closes the sheet, but picking Messages or Tokens keeps How often open`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.openPicker(MemoryBooksPicker.HowOften)
        vm.set(MemoryBooksSettingChange.Count(AutoMemoryCount.Tokens))
        runCurrent()
        assertEquals(MemoryBooksPicker.HowOften, vm.ready().picker)
        vm.set(MemoryBooksSettingChange.AutoTokens(2000))
        runCurrent()
        assertNull(vm.ready().picker)

        vm.openPicker(MemoryBooksPicker.KeepVisible)
        runCurrent()
        assertEquals(MemoryBooksPicker.KeepVisible, vm.ready().picker)
        vm.closePicker()
        runCurrent()
        assertNull(vm.ready().picker)
    }

    @Test
    fun `a change that doesn't save is put back to what SillyTavern holds`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repository.failNext = MemoryBooksFailure.Failed
        repository.writeGate = CompletableDeferred()
        vm.set(MemoryBooksSettingChange.KeepVisible(10))
        runCurrent()
        assertEquals(10, vm.ready().setup.settings.keepVisible)

        repository.writeGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(2, vm.ready().setup.settings.keepVisible)
        assertTrue(vm.ready().saveFailed)

        vm.set(MemoryBooksSettingChange.KeepVisible(3))
        runCurrent()
        assertFalse(vm.ready().saveFailed)
    }

    @Test
    fun `when the read after a failed save fails too, the value before comes back`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repository.failNext = MemoryBooksFailure.Failed
        repository.failReads = true
        vm.set(MemoryBooksSettingChange.EarlierMemories(5))
        advanceUntilIdle()
        assertEquals(0, vm.ready().setup.settings.earlierMemories)
        assertTrue(vm.ready().saveFailed)
    }

    @Test
    fun `when two settings are changed quickly, both new values show while they are saved`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.set(MemoryBooksSettingChange.KeepVisible(5))
        vm.set(MemoryBooksSettingChange.EarlierMemories(4))
        runCurrent()
        assertEquals(5 to 4, vm.ready().setup.settings.let { it.keepVisible to it.earlierMemories })
        advanceUntilIdle()
        assertEquals(2, repository.changes.size)
        assertEquals(repository.current, vm.ready().setup)
    }

    @Test
    fun `nothing is saved on a Memory Books version the app wasn't checked with`() = runTest(dispatcher) {
        repository.current = fakeSetup(fakeSettings(writable = false))
        val vm = viewModel()
        advanceUntilIdle()
        vm.set(MemoryBooksSettingChange.ReviewMemories(true))
        advanceUntilIdle()
        assertTrue(repository.changes.isEmpty())
        assertEquals(false, vm.ready().setup.settings.reviewMemories)
    }
}
