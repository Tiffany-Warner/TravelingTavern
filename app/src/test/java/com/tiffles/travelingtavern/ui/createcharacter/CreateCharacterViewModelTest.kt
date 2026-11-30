package com.tiffles.travelingtavern.ui.createcharacter

import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.model.ChatRef
import com.tiffles.travelingtavern.domain.model.NewCharacter
import com.tiffles.travelingtavern.domain.repository.CreateCharacterFailure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
class CreateCharacterViewModelTest {

    private val repository = FakeCharacterRepository()
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel() = CreateCharacterViewModel(repository).also { runCurrent() }

    private fun TestScope.events(vm: CreateCharacterViewModel): MutableList<CreateCharacterEvent> {
        val events = mutableListOf<CreateCharacterEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.events.collect { events += it } }
        return events
    }

    private fun CreateCharacterViewModel.type(name: String = "", description: String = "", firstMessage: String = "") =
        update(CharacterForm(name = name, description = description, firstMessage = firstMessage))

    @Test
    fun `save is enabled only with a usable name`() = runTest(dispatcher) {
        val vm = viewModel()
        assertFalse(vm.uiState.value.canSave)

        vm.type(name = "   ")
        assertFalse(vm.uiState.value.canSave)
        vm.type(name = "???")
        assertFalse(vm.uiState.value.canSave)
        vm.type(name = "Ash")
        assertTrue(vm.uiState.value.canSave)
    }

    @Test
    fun `save is disabled while a reply generates`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.type(name = "Ash")

        repository.generatingChat.value = ChatRef("Bob.png", "Bob - 1")
        runCurrent()
        assertFalse(vm.uiState.value.canSave)
        vm.save()
        runCurrent()
        assertTrue(repository.createdCharacters.isEmpty())

        repository.generatingChat.value = null
        runCurrent()
        assertTrue(vm.uiState.value.canSave)
    }

    @Test
    fun `the saved-as hint shows what SillyTavern will keep`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.type(name = "Dr: Who?")
        assertEquals("Dr Who", vm.uiState.value.savedAs)
        vm.type(name = "Ash")
        assertNull(vm.uiState.value.savedAs)
    }

    @Test
    fun `while saving the form is read-only and save disabled, then the new chat opens`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)
        repository.createGate = CompletableDeferred()
        repository.createdAvatar = "Ash.png"
        vm.type(name = " Ash ", description = "A ranger.", firstMessage = "Hello {{user}}.")
        vm.setPicture("content://picked/1")

        vm.save()
        runCurrent()
        assertTrue(vm.uiState.value.isSaving)
        assertFalse(vm.uiState.value.canSave)
        vm.save()
        vm.type(name = "Changed while saving")
        runCurrent()
        assertEquals(1, repository.createdCharacters.size)
        assertEquals(" Ash ", vm.uiState.value.form.name)

        repository.createGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(
            NewCharacter(name = "Ash", description = "A ranger.", firstMessage = "Hello {{user}}.", pictureUri = "content://picked/1"),
            repository.createdCharacters.single()
        )
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.OpenChat("Ash.png")), events)
    }

    @Test
    fun `a failed create shows the inline error and keeps the inputs`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)
        repository.createdAvatar = null
        vm.type(name = "Ash", description = "A ranger.")

        vm.save()
        advanceUntilIdle()

        assertEquals(CreateCharacterError.Failed, vm.uiState.value.error)
        assertFalse(vm.uiState.value.isSaving)
        assertEquals(CharacterForm(name = "Ash", description = "A ranger."), vm.uiState.value.form)
        assertTrue(vm.uiState.value.canSave)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `an unanswered create says it may have been saved`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.createdAvatar = null
        repository.createFailure = CreateCharacterFailure.MaybeSaved
        vm.type(name = "Ash")

        vm.save()
        advanceUntilIdle()

        assertEquals(CreateCharacterError.MaybeSaved, vm.uiState.value.error)
    }

    @Test
    fun `an unreadable picture shows the same inline error`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.createdAvatar = null
        repository.createFailure = CreateCharacterFailure.PictureUnreadable
        vm.type(name = "Ash")

        vm.save()
        advanceUntilIdle()

        assertEquals(CreateCharacterError.Failed, vm.uiState.value.error)
    }

    @Test
    fun `typing again clears the error`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.createdAvatar = null
        vm.type(name = "Ash")
        vm.save()
        advanceUntilIdle()

        vm.type(name = "Ash2")
        assertNull(vm.uiState.value.error)
    }

    @Test
    fun `back with nothing typed closes at once`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)
        vm.type(name = "  ")

        vm.back()

        assertFalse(vm.uiState.value.showDiscard)
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.Close), events)
    }

    @Test
    fun `back with something typed or a picture asks first`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)

        vm.type(firstMessage = "Hi")
        vm.back()
        assertTrue(vm.uiState.value.showDiscard)
        vm.keepEditing()
        assertFalse(vm.uiState.value.showDiscard)

        vm.type()
        vm.setPicture("content://picked/1")
        vm.back()
        assertTrue(vm.uiState.value.showDiscard)
        vm.discard()

        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.Close), events)
    }

    @Test
    fun `back while saving leaves without asking`() = runTest(dispatcher) {
        val vm = viewModel()
        val events = events(vm)
        repository.createGate = CompletableDeferred()
        vm.type(name = "Ash")
        vm.save()
        runCurrent()

        vm.back()

        assertFalse(vm.uiState.value.showDiscard)
        assertEquals(listOf<CreateCharacterEvent>(CreateCharacterEvent.Close), events)
    }

    @Test
    fun `a picture can be removed`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setPicture("content://picked/1")
        vm.removePicture()
        assertNull(vm.uiState.value.pictureUri)
    }
}
