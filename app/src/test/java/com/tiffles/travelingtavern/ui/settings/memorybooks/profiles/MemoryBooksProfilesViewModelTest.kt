package com.tiffles.travelingtavern.ui.settings.memorybooks.profiles

import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksSettingsRepository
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

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = MemoryBooksProfilesViewModel(repository, memoryBooks)

    private fun MemoryBooksProfilesViewModel.ready() = uiState.value as ProfilesUiState.Ready

    @Test
    fun `lists the profiles with their prompt names`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(listOf("Current SillyTavern Settings", "Main", "Manual"), vm.ready().setup.profiles.map { it.name })
        assertEquals("Summary", vm.ready().promptNames["summary"])
    }

    @Test
    fun `the menu follows Memory Books' rules`() = runTest(dispatcher) {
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
    fun `Memory Books off`() = runTest(dispatcher) {
        val vm = viewModel()
        memoryBooks.available.value = false
        advanceUntilIdle()
        assertEquals(ProfilesUiState.Off, vm.uiState.value)
    }

    @Test
    fun `a profile without a key offers nothing`() {
        val setup = com.tiffles.travelingtavern.domain.fakeSetup()
        assertEquals(emptyList<ProfileAction>(), profileActions(setup.profiles[2].copy(key = ""), setup))
    }
}
