package com.tiffles.travelingtavern.ui.settings.memorybooks.profiles

import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksAvailability
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MemoryBooksProfilesViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val memoryBooks = FakeMemoryBooksRepository()
    private val repository = FakeMemoryBooksSettingsRepository()
    private val page = FakePageRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = MemoryBooksProfilesViewModel(repository, memoryBooks, page)

    private fun MemoryBooksProfilesViewModel.ready() = uiState.value as ProfilesUiState.Ready

    @Test
    fun `lists the profiles with their prompt names`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(listOf("Current SillyTavern Settings", "Main", "Manual"), vm.ready().setup.profiles.map { it.name })
        assertEquals("Summary", vm.ready().promptNames["summary"])
    }

    @Test
    fun `each profile offers only the actions Memory Books allows for it`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val (builtin, main, manual) = vm.ready().setup.profiles
        assertEquals(listOf(ProfileAction.MakeDefault, ProfileAction.Duplicate), vm.ready().actionsFor(builtin))
        assertEquals(listOf(ProfileAction.Duplicate, ProfileAction.Delete), vm.ready().actionsFor(main))
        assertEquals(listOf(ProfileAction.MakeDefault, ProfileAction.Duplicate, ProfileAction.Delete), vm.ready().actionsFor(manual))
    }

    @Test
    fun `make default saves at once`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.makeDefault(vm.ready().setup.profiles[2])
        advanceUntilIdle()
        assertEquals(2, vm.ready().setup.defaultIndex)
    }

    @Test
    fun `delete asks first, then the list follows`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val main = vm.ready().setup.profiles[1]
        vm.requestDelete(main)
        advanceUntilIdle()
        assertEquals(main, vm.ready().confirmDelete)
        vm.delete()
        advanceUntilIdle()
        assertEquals(listOf(main.ref), repository.deleted)
        assertEquals(listOf("Current SillyTavern Settings", "Manual"), vm.ready().setup.profiles.map { it.name })
        assertEquals(0, vm.ready().setup.defaultIndex)
        assertNull(vm.ready().confirmDelete)
    }

    @Test
    fun `a change that fails reads the list again and says so`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repository.failNext = MemoryBooksFailure.Gone
        vm.makeDefault(vm.ready().setup.profiles[0])
        val failed = backgroundScope.launch { vm.actionFailed.first() }
        advanceUntilIdle()
        assertEquals(true, failed.isCompleted)
        assertEquals(1, vm.ready().setup.defaultIndex)
    }

    @Test
    fun `a read that fails offers retry`() = runTest(dispatcher) {
        repository.failReads = true
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(ProfilesUiState.LoadFailed, vm.uiState.value)
        repository.failReads = false
        vm.retry()
        advanceUntilIdle()
        assertEquals(3, vm.ready().setup.profiles.size)
    }

    @Test
    fun `the Profiles page says so when Memory Books is turned off`() = runTest(dispatcher) {
        val vm = viewModel()
        memoryBooks.available.value = false
        advanceUntilIdle()
        assertEquals(ProfilesUiState.Off, vm.uiState.value)
    }

    @Test
    fun `a page that hasn't said yet whether Memory Books is on shows Loading, not Off`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        memoryBooks.available.value = false
        memoryBooks.availability.value = MemoryBooksAvailability.Checking
        advanceUntilIdle()
        assertEquals(ProfilesUiState.Loading, vm.uiState.value)
        memoryBooks.availability.value = MemoryBooksAvailability.Off
        advanceUntilIdle()
        assertEquals(ProfilesUiState.Off, vm.uiState.value)
    }

    @Test
    fun `the page reload after a prompt save shows Loading, then the profiles as SillyTavern has them`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repository.promptReload.value = PromptReload.Reloading
        memoryBooks.available.value = false
        advanceUntilIdle()
        assertEquals(ProfilesUiState.Loading, vm.uiState.value)

        repository.failReads = true
        memoryBooks.available.value = true
        advanceUntilIdle()
        assertEquals(ProfilesUiState.LoadFailed, vm.uiState.value)
    }

    @Test
    fun `an error page shows the server error with Retry instead of Off`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        memoryBooks.available.value = false
        page.pageState.value = PageState.Error(PageError.Unreachable)
        advanceUntilIdle()
        assertEquals(ProfilesUiState.ServerError(PageError.Unreachable), vm.uiState.value)
        vm.retryPage()
        assertEquals(1, page.retryCalls)
    }

    @Test
    fun `a profile that has no id in Memory Books offers no actions`() {
        val setup = com.tiffles.travelingtavern.domain.fakeSetup()
        assertEquals(emptyList<ProfileAction>(), profileActions(setup.profiles[2].copy(key = ""), setup))
    }
}
