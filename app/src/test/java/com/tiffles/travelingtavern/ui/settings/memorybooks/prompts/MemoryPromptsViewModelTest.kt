package com.tiffles.travelingtavern.ui.settings.memorybooks.prompts

import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksAvailability
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptResetNotice
import java.time.Instant
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileFields
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MemoryPromptsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val memoryBooks = FakeMemoryBooksRepository()
    private val repository = FakeMemoryBooksSettingsRepository().apply {
        prompts.add(0, MemoryPrompt("mine", "Mine", "Mine text with title, content and keywords", usedBy = listOf("Main", "Side")))
        prompts.add(MemoryPrompt("sumup", "Sum Up", builtin = true))
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val page = FakePageRepository()

    private fun viewModel() = MemoryPromptsViewModel(repository, memoryBooks, page)

    private fun MemoryPromptsViewModel.ready() = uiState.value as PromptsUiState.Ready

    private fun MemoryPromptsViewModel.prompt(key: String) = ready().list.prompts.first { it.key == key }

    @Test
    fun `every prompt shows who uses it, and only profiles the app may change can be picked for it`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(listOf("mine", "summary", "minimal", "sumup"), vm.ready().list.prompts.map { it.key })
        assertEquals(listOf("Main", "Side"), vm.prompt("mine").usedBy)
        assertEquals(listOf("Current SillyTavern Settings", "Main"), vm.ready().profiles.map { it.name })
    }

    @Test
    fun `custom prompts offer Delete, edited built-in ones Reset, and ones without text only Use in a profile`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(listOf(PromptAction.Duplicate, PromptAction.UseInProfile, PromptAction.Delete), vm.ready().actionsFor(vm.prompt("mine")))
        assertEquals(listOf(PromptAction.Duplicate, PromptAction.UseInProfile, PromptAction.Reset), vm.ready().actionsFor(vm.prompt("summary")))
        assertEquals(listOf(PromptAction.UseInProfile), vm.ready().actionsFor(vm.prompt("sumup")))
        assertEquals(listOf("mine", "summary", "minimal"), vm.ready().startFrom.map { it.key })
    }

    @Test
    fun `a version the app wasn't checked with offers only Use in a profile`() = runTest(dispatcher) {
        repository.promptsWritable = false
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(listOf(PromptAction.UseInProfile), vm.ready().actionsFor(vm.prompt("mine")))
    }

    @Test
    fun `an unreadable file and a failed read show different screens, and Retry reads again`() = runTest(dispatcher) {
        repository.failPromptReads = MemoryBooksFailure.Unreadable
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(PromptsUiState.Unreadable, vm.uiState.value)

        repository.failPromptReads = MemoryBooksFailure.Failed
        vm.retry()
        advanceUntilIdle()
        assertEquals(PromptsUiState.LoadFailed, vm.uiState.value)

        repository.failPromptReads = null
        vm.retry()
        advanceUntilIdle()
        assertTrue(vm.uiState.value is PromptsUiState.Ready)
    }

    @Test
    fun `Memory Books turned off shows Off`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        memoryBooks.available.value = false
        advanceUntilIdle()
        assertEquals(PromptsUiState.Off, vm.uiState.value)
    }

    @Test
    fun `a page that hasn't said yet whether Memory Books is on shows Loading, not Off`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        memoryBooks.available.value = false
        memoryBooks.availability.value = MemoryBooksAvailability.Checking
        advanceUntilIdle()
        assertEquals(PromptsUiState.Loading, vm.uiState.value)
        memoryBooks.availability.value = MemoryBooksAvailability.Off
        advanceUntilIdle()
        assertEquals(PromptsUiState.Off, vm.uiState.value)
    }

    @Test
    fun `an error page shows the server error with Retry instead of Loading`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        memoryBooks.available.value = false
        memoryBooks.availability.value = MemoryBooksAvailability.Checking
        page.pageState.value = PageState.Error(PageError.Unreachable)
        advanceUntilIdle()
        assertEquals(PromptsUiState.ServerError(PageError.Unreachable), vm.uiState.value)
        vm.retryPage()
        assertEquals(1, page.retryCalls)
    }

    @Test
    fun `a reset shows its notice, Restore asks first and then restores`() = runTest(dispatcher) {
        val notice = PromptResetNotice(Instant.parse("2026-12-19T09:00:00Z"))
        repository.promptReset.value = notice
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(notice, (vm.uiState.value as PromptsUiState.Ready).reset)
        vm.askRestore()
        advanceUntilIdle()
        assertTrue((vm.uiState.value as PromptsUiState.Ready).confirmRestore)
        assertEquals(0, repository.restoreCalls)
        vm.restore()
        advanceUntilIdle()
        val state = vm.uiState.value as PromptsUiState.Ready
        assertEquals(1, repository.restoreCalls)
        assertEquals(null, state.reset)
        assertEquals(false, state.confirmRestore)
    }

    @Test
    fun `Dismiss keeps the reset file and hides the notice`() = runTest(dispatcher) {
        repository.promptReset.value = PromptResetNotice(Instant.parse("2026-12-19T09:00:00Z"))
        val vm = viewModel()
        advanceUntilIdle()
        vm.dismissReset()
        advanceUntilIdle()
        assertEquals(1, repository.dismissCalls)
        assertEquals(0, repository.restoreCalls)
        assertEquals(null, (vm.uiState.value as PromptsUiState.Ready).reset)
    }

    @Test
    fun `the page reload after a save shows Loading, not Off`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repository.promptReload.value = PromptReload.Reloading
        memoryBooks.available.value = false
        advanceUntilIdle()
        assertEquals(PromptsUiState.Loading, vm.uiState.value)
        repository.promptReload.value = PromptReload.Idle
        advanceUntilIdle()
        assertEquals(PromptsUiState.Off, vm.uiState.value)
    }

    @Test
    fun `Duplicate makes Memory Books' copy and opens it`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val event = backgroundScope.async { vm.events.first() }
        vm.onAction(vm.prompt("mine"), PromptAction.Duplicate)
        advanceUntilIdle()
        assertEquals(listOf("mine" to ""), repository.copiedPrompts)
        assertEquals(PromptsEvent.OpenNew("mine-copy"), event.await())
        assertEquals("Mine (Copy)", vm.prompt("mine-copy").name)
    }

    @Test
    fun `New prompt starts as a copy of the picked prompt, named New prompt`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.openStartFrom()
        advanceUntilIdle()
        assertEquals(PromptsSheet.StartFrom, vm.ready().sheet)
        vm.startFrom(vm.prompt("summary"), "New prompt")
        advanceUntilIdle()
        assertNull(vm.ready().sheet)
        assertEquals(listOf("summary" to "New prompt"), repository.copiedPrompts)
        assertEquals("Summary text with title, content and keywords", vm.prompt("new-prompt").text)
    }

    @Test
    fun `Delete asks first, Reset brings the built-in's own text back`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.onAction(vm.prompt("mine"), PromptAction.Delete)
        advanceUntilIdle()
        assertEquals(PromptConfirm.Delete(vm.prompt("mine")), vm.ready().confirm)
        assertTrue(repository.deletedPrompts.isEmpty())
        vm.confirm()
        advanceUntilIdle()
        assertEquals(listOf("mine"), repository.deletedPrompts)
        assertTrue(vm.ready().list.prompts.none { it.key == "mine" })
        assertNull(vm.ready().confirm)

        vm.onAction(vm.prompt("summary"), PromptAction.Reset)
        advanceUntilIdle()
        assertTrue(vm.ready().confirm is PromptConfirm.Reset)
        vm.confirm()
        advanceUntilIdle()
        assertEquals(false, vm.prompt("summary").inFile)
    }

    @Test
    fun `a change that fails tells the screen and reads the list again`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val event = backgroundScope.async { vm.events.first() }
        repository.failNext = MemoryBooksFailure.Gone
        vm.onAction(vm.prompt("mine"), PromptAction.Delete)
        vm.confirm()
        advanceUntilIdle()
        assertEquals(PromptsEvent.Failed, event.await())
        assertEquals(false, vm.ready().working)
    }

    @Test
    fun `a change refused because the file broke shows the can't-read screen`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repository.failNext = MemoryBooksFailure.Unreadable
        repository.failPromptReads = MemoryBooksFailure.Unreadable
        vm.onAction(vm.prompt("mine"), PromptAction.Delete)
        vm.confirm()
        advanceUntilIdle()
        assertEquals(PromptsUiState.Unreadable, vm.uiState.value)
    }

    @Test
    fun `Use in a profile saves only that profile's prompt`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.onAction(vm.prompt("mine"), PromptAction.UseInProfile)
        advanceUntilIdle()
        assertEquals(PromptsSheet.UseIn(vm.prompt("mine")), vm.ready().sheet)
        val main = vm.ready().profiles[1]
        vm.useIn(vm.prompt("mine"), main)
        advanceUntilIdle()
        assertEquals(listOf(Triple(main.ref, ProfileFields(prompt = "mine"), false)), repository.saved)
        assertNull(vm.ready().sheet)
    }
}
