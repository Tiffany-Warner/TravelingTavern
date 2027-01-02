package com.tiffles.travelingtavern.ui.settings.memorybooks.sideprompts

import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksAvailability
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptResetNotice
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class SidePromptsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val memoryBooks = FakeMemoryBooksRepository()
    private val repository = FakeMemoryBooksSettingsRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val page = FakePageRepository()

    private fun viewModel() = SidePromptsViewModel(repository, memoryBooks, page)

    private fun SidePromptsViewModel.ready() = uiState.value as SidePromptsUiState.Ready

    private fun SidePromptsViewModel.prompt(key: String) = ready().list.prompts.first { it.key == key }

    @Test
    fun `lists every side prompt in the file's order, with sets`() = runTest(dispatcher) {
        repository.sideHasSets = true
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(listOf("assess", "notes", "clip-review"), vm.ready().list.prompts.map { it.key })
        assertTrue(vm.ready().list.hasSets)
        assertTrue(vm.ready().canSwitch)
    }

    @Test
    fun `a switch shows the state asked for while it saves, then SillyTavern's`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        repository.writeGate = gate
        vm.setEnabled(vm.prompt("assess"), true)
        advanceUntilIdle()
        assertTrue(vm.ready().shownEnabled(vm.prompt("assess")))
        assertFalse(vm.ready().canSwitch)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("assess" to true), repository.switched)
        assertTrue(vm.prompt("assess").enabled)
        assertNull(vm.ready().switching)
    }

    @Test
    fun `prompts that run only by hand, and Memory Assistance, can't be switched on or off`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.setEnabled(vm.prompt("notes"), true)
        vm.setEnabled(vm.prompt("clip-review"), true)
        advanceUntilIdle()
        assertEquals(emptyList<Pair<String, Boolean>>(), repository.switched)
    }

    @Test
    fun `a switch that fails reads again and says so`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val failed = async { vm.events.first() }
        repository.failNext = MemoryBooksFailure.Failed
        vm.setEnabled(vm.prompt("assess"), true)
        advanceUntilIdle()
        assertEquals(SidePromptsEvent.Failed, failed.await())
        assertFalse(vm.prompt("assess").enabled)
        assertFalse(vm.ready().shownEnabled(vm.prompt("assess")))
    }

    @Test
    fun `a switch refused because the file broke shows the can't-read screen`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repository.failNext = MemoryBooksFailure.Unreadable
        repository.failSideReads = MemoryBooksFailure.Unreadable
        vm.setEnabled(vm.prompt("assess"), true)
        advanceUntilIdle()
        assertEquals(SidePromptsUiState.Unreadable, vm.uiState.value)
    }

    @Test
    fun `an unreadable file, a failed read and Memory Books turned off each show their own screen`() = runTest(dispatcher) {
        repository.failSideReads = MemoryBooksFailure.Unreadable
        val unreadable = viewModel()
        advanceUntilIdle()
        assertEquals(SidePromptsUiState.Unreadable, unreadable.uiState.value)

        repository.failSideReads = MemoryBooksFailure.Failed
        val failed = viewModel()
        advanceUntilIdle()
        assertEquals(SidePromptsUiState.LoadFailed, failed.uiState.value)

        memoryBooks.available.value = false
        advanceUntilIdle()
        assertEquals(SidePromptsUiState.Off, failed.uiState.value)
    }

    @Test
    fun `a page that hasn't said yet whether Memory Books is on shows Loading, not Off`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        memoryBooks.available.value = false
        memoryBooks.availability.value = MemoryBooksAvailability.Checking
        advanceUntilIdle()
        assertEquals(SidePromptsUiState.Loading, vm.uiState.value)
        memoryBooks.availability.value = MemoryBooksAvailability.Off
        advanceUntilIdle()
        assertEquals(SidePromptsUiState.Off, vm.uiState.value)
    }

    @Test
    fun `an error page shows the server error with Retry instead of Loading`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        memoryBooks.available.value = false
        memoryBooks.availability.value = MemoryBooksAvailability.Checking
        page.pageState.value = PageState.Error(PageError.Unreachable)
        advanceUntilIdle()
        assertEquals(SidePromptsUiState.ServerError(PageError.Unreachable), vm.uiState.value)
        vm.retryPage()
        assertEquals(1, page.retryCalls)
    }

    @Test
    fun `the page reload after a save isn't Memory Books turning off`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repository.promptReload.value = PromptReload.Reloading
        memoryBooks.available.value = false
        advanceUntilIdle()
        assertEquals(SidePromptsUiState.Loading, vm.uiState.value)
    }

    @Test
    fun `a reset shows its banner, Restore asks first, Dismiss keeps the file`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val notice = PromptResetNotice(Instant.parse("2026-12-20T15:30:00Z"))
        repository.sidePromptReset.value = notice
        advanceUntilIdle()
        assertEquals(notice, vm.ready().reset)

        vm.askRestore()
        advanceUntilIdle()
        assertTrue(vm.ready().confirmRestore)
        assertEquals(0, repository.sideRestoreCalls)
        vm.restore()
        advanceUntilIdle()
        assertEquals(1, repository.sideRestoreCalls)
        assertNull(vm.ready().reset)

        repository.sidePromptReset.value = notice
        vm.dismissReset()
        advanceUntilIdle()
        assertEquals(1, repository.sideDismissCalls)
        assertNull(vm.ready().reset)
    }
}
