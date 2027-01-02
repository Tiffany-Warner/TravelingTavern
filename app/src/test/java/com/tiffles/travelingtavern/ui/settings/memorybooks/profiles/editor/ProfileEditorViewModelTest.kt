package com.tiffles.travelingtavern.ui.settings.memorybooks.profiles.editor

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeMemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileConnection
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileFields
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.ui.navigation.Routes.FullScreen.MemoryBooksProfile as Route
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileEditorViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val page = FakePageRepository()
    private val repository = FakeMemoryBooksSettingsRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(mode: String = Route.MODE_EDIT, index: Int = 1, key: String = "k$index") =
        ProfileEditorViewModel(handle(mode, index, key), repository, page)

    private fun handle(mode: String, index: Int, key: String) =
        SavedStateHandle(mapOf(Route.ARG_MODE to mode, Route.ARG_INDEX to index, Route.ARG_KEY to key))

    private fun ProfileEditorViewModel.editing() = uiState.value as ProfileEditorUiState.Editing

    @Test
    fun `editing saves only what changed and keeps the rest`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertFalse(vm.editing().canSave)
        vm.update(vm.editing().draft.copy(model = "deepseek-chat", temperature = 1.2, prompt = "minimal"))
        vm.save()
        val event = async { vm.events.first() }
        advanceUntilIdle()
        assertEquals(ProfileFields(model = "deepseek-chat", temperature = 1.2, prompt = "minimal"), repository.saved.single().second)
        assertEquals(ProfileEditorEvent.Done, event.await())
        assertEquals("Main", repository.current.profiles[1].name)
    }

    @Test
    fun `Same as SillyTavern hides model and temperature, and sends neither`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.update(vm.editing().draft.copy(connection = ProfileConnection.SameAsSillyTavern, model = "ignored"))
        assertFalse(vm.editing().showsModel)
        vm.save()
        advanceUntilIdle()
        assertEquals(ProfileFields(connection = ProfileConnection.SameAsSillyTavern), repository.saved.single().second)
    }

    @Test
    fun `the default switch saves with the profile`() = runTest(dispatcher) {
        repository.current = repository.current.copy(defaultIndex = 0)
        val vm = viewModel()
        advanceUntilIdle()
        vm.update(vm.editing().draft.copy(makeDefault = true))
        vm.save()
        advanceUntilIdle()
        assertEquals(true, repository.saved.single().third)
        assertEquals(1, repository.current.defaultIndex)
    }

    @Test
    fun `the built-in profile keeps its name and connection but its prompt can change`() = runTest(dispatcher) {
        val vm = viewModel(index = 0)
        advanceUntilIdle()
        val access = vm.editing().access
        assertFalse(access.name)
        assertFalse(access.connection)
        assertTrue(access.prompt)
        assertFalse(vm.editing().canDelete)
        assertEquals(listOf(ProfileNote.Builtin), vm.editing().notes)
    }

    @Test
    fun `a profile with its own key is read only`() = runTest(dispatcher) {
        val vm = viewModel(index = 2)
        advanceUntilIdle()
        val access = vm.editing().access
        assertFalse(access.name || access.connection || access.prompt)
        assertEquals(listOf(ProfileNote.OwnKey), vm.editing().notes)
    }

    @Test
    fun `new profile copies the default with a free name, saved only on Save`() = runTest(dispatcher) {
        val vm = viewModel(mode = Route.MODE_NEW)
        advanceUntilIdle()
        assertEquals("New profile", vm.editing().draft.name)
        assertTrue(vm.editing().canSave)
        assertTrue(repository.created.isEmpty())
        vm.save()
        advanceUntilIdle()
        val (source, fields, _) = repository.created.single()
        assertEquals(1, source.index)
        assertEquals(ProfileFields(name = "New profile"), fields)
        assertEquals(4, repository.current.profiles.size)
    }

    @Test
    fun `a duplicate is named as a copy, and a copy of a locked profile says it keeps the connection`() = runTest(dispatcher) {
        val vm = viewModel(mode = Route.MODE_DUPLICATE, index = 2)
        advanceUntilIdle()
        assertEquals("Manual (copy)", vm.editing().draft.name)
        assertTrue(vm.editing().access.name)
        assertFalse(vm.editing().access.connection)
        assertEquals(listOf(ProfileNote.CopyKeepsConnection), vm.editing().notes)
    }

    @Test
    fun `a blank name can't be saved`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.update(vm.editing().draft.copy(name = "  "))
        assertFalse(vm.editing().canSave)
    }

    @Test
    fun `back with changes asks first`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.update(vm.editing().draft.copy(model = "x"))
        vm.back()
        assertTrue(vm.editing().showDiscard)
        vm.keepEditing()
        assertFalse(vm.editing().showDiscard)
    }

    @Test
    fun `delete asks first, then leaves`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertTrue(vm.editing().canDelete)
        vm.requestDelete()
        assertTrue(vm.editing().confirmDelete)
        vm.delete()
        advanceUntilIdle()
        assertEquals(1, repository.deleted.single().index)
    }

    @Test
    fun `a profile that was moved or removed meanwhile says that it is gone, when opened and when saved`() = runTest(dispatcher) {
        val moved = viewModel(key = "other")
        advanceUntilIdle()
        assertEquals(ProfileEditorUiState.Gone, moved.uiState.value)

        val vm = viewModel()
        advanceUntilIdle()
        vm.update(vm.editing().draft.copy(model = "x"))
        repository.failNext = MemoryBooksFailure.Gone
        vm.save()
        val event = async { vm.events.first() }
        advanceUntilIdle()
        assertEquals(ProfileEditorEvent.Gone, event.await())
        assertFalse(vm.editing().isWorking)
    }

    @Test
    fun `a new profile whose answer didn't come but was saved counts as saved`() = runTest(dispatcher) {
        val vm = viewModel(mode = Route.MODE_NEW)
        advanceUntilIdle()
        repository.saveThenFail = true
        vm.save()
        val event = async { vm.events.first() }
        advanceUntilIdle()
        assertEquals(ProfileEditorEvent.Done, event.await())
    }

    @Test
    fun `the lists of choices also contain the profile's own unusual prompt, and Custom only when it is set`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertFalse(ProfileConnection.Custom in vm.editing().connectionChoices)
        vm.update(vm.editing().draft.copy(prompt = "gone-prompt", temperature = 1.26))
        assertEquals("gone-prompt", vm.editing().promptChoices.last().key)
        assertEquals(1.3, vm.editing().draft.temperature, 0.0001)
    }

    @Test
    fun `a desktop temperature isn't sent when only the name changes`() = runTest(dispatcher) {
        repository.current = repository.current.copy(
            profiles = repository.current.profiles.map { if (it.index == 1) it.copy(temperature = 0.75) else it }
        )
        val vm = viewModel()
        advanceUntilIdle()
        vm.update(vm.editing().draft.copy(name = "Renamed"))
        assertEquals(ProfileFields(name = "Renamed"), vm.editing().fieldsToSave())
    }

    @Test
    fun `a refused new profile named like an existing one still fails`() = runTest(dispatcher) {
        val vm = viewModel(mode = Route.MODE_NEW)
        advanceUntilIdle()
        vm.update(vm.editing().draft.copy(name = "Main"))
        repository.failNext = MemoryBooksFailure.Failed
        vm.save()
        val event = async { vm.events.first() }
        advanceUntilIdle()
        assertEquals(ProfileEditorEvent.Failed, event.await())
        assertEquals(3, repository.current.profiles.size)
    }

    @Test
    fun `what was changed is there again after Android closed the app`() = runTest(dispatcher) {
        val handle = handle(Route.MODE_EDIT, 1, "k1")
        val vm = ProfileEditorViewModel(handle, repository, page)
        advanceUntilIdle()
        val changed = vm.editing().draft.copy(name = "Mine", connection = ProfileConnection.Provider("openai", "OpenAI"), model = "m")
        vm.update(changed)
        advanceUntilIdle()

        val again = ProfileEditorViewModel(handle, repository, page)
        advanceUntilIdle()

        assertEquals(changed, again.editing().draft)
        assertTrue(again.editing().hasChanges)
    }

    @Test
    fun `after a read that failed, the page being ready again reads it, and never what was typed`() = runTest(dispatcher) {
        repository.failReads = true
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(ProfileEditorUiState.LoadFailed, vm.uiState.value)

        repository.failReads = false
        page.pageReady.emit(Unit)
        advanceUntilIdle()
        vm.update(vm.editing().draft.copy(name = "Typed"))
        page.pageReady.emit(Unit)
        advanceUntilIdle()
        assertEquals("Typed", vm.editing().draft.name)
    }
}
