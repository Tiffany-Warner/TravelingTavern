package com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.editor

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeMemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileFields
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.ui.navigation.Routes
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.PromptAction
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.PromptConfirm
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
class PromptEditorViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val good = "Write it. Return JSON with title, content and keywords."
    private val page = FakePageRepository()
    private val repository = FakeMemoryBooksSettingsRepository().apply {
        prompts.add(0, MemoryPrompt("mine", "Mine", good, usedBy = listOf("Main")))
        prompts.add(MemoryPrompt("sumup", "Sum Up", builtin = true))
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun handle(key: String, isNew: Boolean = false) =
        SavedStateHandle(mapOf(Routes.FullScreen.MemoryPrompt.ARG_KEY to key, Routes.FullScreen.MemoryPrompt.ARG_NEW to isNew))

    private fun viewModel(key: String = "mine", isNew: Boolean = false) = PromptEditorViewModel(handle(key, isNew), repository, page)

    private fun PromptEditorViewModel.editing() = uiState.value as PromptEditorUiState.Editing

    @Test
    fun `opens with the prompt's name and text, Save waits for a change`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals("Mine" to good, vm.editing().name to vm.editing().text)
        assertFalse(vm.editing().canSave)
        vm.updateText("$good More.")
        assertTrue(vm.editing().hasChanges)
        assertTrue(vm.editing().canSave)
    }

    @Test
    fun `an empty name or text can't be saved`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.updateName("  ")
        assertFalse(vm.editing().canSave)
        vm.updateName("Mine 2")
        vm.updateText(" \n ")
        assertFalse(vm.editing().canSave)
    }

    @Test
    fun `a built-in without text or a missing prompt shows as gone, an unreadable file as unreadable`() = runTest(dispatcher) {
        val builtin = viewModel("sumup")
        val missing = viewModel("nope")
        advanceUntilIdle()
        assertEquals(PromptEditorUiState.Gone, builtin.uiState.value)
        assertEquals(PromptEditorUiState.Gone, missing.uiState.value)

        repository.failPromptReads = MemoryBooksFailure.Unreadable
        val unreadable = viewModel()
        advanceUntilIdle()
        assertEquals(PromptEditorUiState.Unreadable, unreadable.uiState.value)
    }

    @Test
    fun `Save writes the name and text and shows Saved until the next change`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.updateName("Archivist")
        vm.save()
        advanceUntilIdle()
        assertEquals(listOf(Triple("mine", "Archivist", good)), repository.savedPrompts)
        assertTrue(vm.editing().saved)
        assertFalse(vm.editing().hasChanges)
        assertFalse(vm.editing().useSheet)
        vm.updateText("x$good")
        assertFalse(vm.editing().saved)
    }

    @Test
    fun `the JSON warning shows only when title, content or keywords is missing`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.updateText("Write a short memory with a title and content.")
        vm.save()
        assertTrue(vm.editing().confirmJson)
        assertTrue(repository.savedPrompts.isEmpty())
        vm.cancelJson()
        assertFalse(vm.editing().confirmJson)

        vm.save()
        vm.saveNow()
        advanceUntilIdle()
        assertEquals(1, repository.savedPrompts.size)
        assertFalse(vm.editing().confirmJson)

        vm.updateText(good + " Again.")
        vm.save()
        assertFalse(vm.editing().confirmJson)
        advanceUntilIdle()
        assertEquals(2, repository.savedPrompts.size)
    }

    @Test
    fun `a new prompt offers Use in a profile once, after its first save`() = runTest(dispatcher) {
        val vm = viewModel(isNew = true)
        advanceUntilIdle()
        vm.updateName("Archivist")
        vm.save()
        advanceUntilIdle()
        assertTrue(vm.editing().useSheet)
        vm.closeUseSheet()
        assertFalse(vm.editing().useSheet)
        vm.updateName("Archivist 2")
        vm.save()
        advanceUntilIdle()
        assertFalse(vm.editing().useSheet)
    }

    @Test
    fun `Use in a profile saves the profile's prompt and updates who uses it`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val main = vm.editing().profiles.first { it.name == "Main" }
        val i = repository.prompts.indexOfFirst { it.key == "mine" }
        repository.prompts[i] = repository.prompts[i].copy(usedBy = listOf("Main", "Side"))
        vm.useIn(main)
        advanceUntilIdle()
        assertEquals(listOf(Triple(main.ref, ProfileFields(prompt = "mine"), false)), repository.saved)
        assertEquals(listOf("Main", "Side"), vm.editing().prompt.usedBy)
    }

    @Test
    fun `Back with changes asks, Discard leaves, without changes it leaves at once`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val done = backgroundScope.async { vm.events.first() }
        vm.updateText("changed")
        vm.back()
        assertTrue(vm.editing().showDiscard)
        vm.keepEditing()
        assertFalse(vm.editing().showDiscard)
        vm.discard()
        assertEquals(PromptEditorEvent.Done, done.await())

        val untouched = viewModel()
        advanceUntilIdle()
        val left = backgroundScope.async { untouched.events.first() }
        untouched.back()
        assertEquals(PromptEditorEvent.Done, left.await())
    }

    @Test
    fun `Delete asks first and closes the editor, a built-in gets Reset`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.onAction(PromptAction.Delete)
        assertTrue(vm.editing().confirm is PromptConfirm.Delete)
        val done = backgroundScope.async { vm.events.first() }
        vm.confirm()
        advanceUntilIdle()
        assertEquals(listOf("mine"), repository.deletedPrompts)
        assertEquals(PromptEditorEvent.Done, done.await())

        val summary = viewModel("summary")
        advanceUntilIdle()
        assertEquals(listOf(PromptAction.Duplicate, PromptAction.UseInProfile, PromptAction.Reset), summary.editing().actions)
    }

    @Test
    fun `a prompt saved elsewhere since it opened asks before Save replaces it`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val i = repository.prompts.indexOfFirst { it.key == "mine" }
        repository.prompts[i] = repository.prompts[i].copy(text = "Desktop text")
        vm.updateName("Archivist")
        vm.save()
        advanceUntilIdle()
        assertTrue(vm.editing().confirmOverwrite)
        assertEquals("Desktop text", repository.prompts.first { it.key == "mine" }.text)
        vm.cancelOverwrite()
        assertFalse(vm.editing().confirmOverwrite)
        assertEquals("Desktop text", repository.prompts.first { it.key == "mine" }.text)
        vm.save()
        advanceUntilIdle()
        vm.overwrite()
        advanceUntilIdle()
        assertEquals(good, repository.prompts.first { it.key == "mine" }.text)
        assertTrue(vm.editing().saved)
    }

    @Test
    fun `Make a copy puts unsaved changes into a new prompt and opens it, and the built-in stays as it was`() = runTest(dispatcher) {
        val vm = viewModel("summary")
        advanceUntilIdle()
        val original = vm.editing().text
        vm.updateText("My version with title, content and keywords")
        val opened = backgroundScope.async { vm.events.first() }
        vm.makeCopy()
        advanceUntilIdle()
        assertEquals(PromptEditorEvent.OpenCopy("summary-copy"), opened.await())
        assertEquals(listOf("summary" to ""), repository.copiedPrompts)
        assertEquals(listOf<String?>("My version with title, content and keywords"), repository.copiedTexts)
        assertTrue("one write: the copy carries the text", repository.savedPrompts.isEmpty())
        assertEquals("My version with title, content and keywords", repository.prompts.first { it.key == "summary-copy" }.text)
        assertEquals(original, repository.prompts.first { it.key == "summary" }.text)
    }

    @Test
    fun `a save the page refuses as gone says so and keeps the typing`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.updateText("$good More.")
        val event = backgroundScope.async { vm.events.first() }
        repository.failNext = MemoryBooksFailure.Gone
        vm.save()
        advanceUntilIdle()
        assertEquals(PromptEditorEvent.Gone, event.await())
        assertEquals("$good More.", vm.editing().text)
        assertFalse(vm.editing().working)
    }

    @Test
    fun `a version the app wasn't checked with can't save`() = runTest(dispatcher) {
        repository.promptsWritable = false
        val vm = viewModel()
        advanceUntilIdle()
        vm.updateText("$good More.")
        assertFalse(vm.editing().canSave)
        assertEquals(listOf(PromptAction.UseInProfile), vm.editing().actions)
    }

    @Test
    fun `what was typed is there again after Android closed the app, and a version saved elsewhere still asks`() = runTest(dispatcher) {
        val handle = handle("mine")
        val vm = PromptEditorViewModel(handle, repository, page)
        advanceUntilIdle()
        vm.updateText("$good Mine.")
        advanceUntilIdle()
        repository.prompts[0] = repository.prompts[0].copy(text = "$good Saved on the desktop.")

        val again = PromptEditorViewModel(handle, repository, page)
        advanceUntilIdle()
        assertEquals("$good Mine.", again.editing().text)
        again.save()
        advanceUntilIdle()
        assertTrue(again.editing().confirmOverwrite)
        again.overwrite()
        advanceUntilIdle()
        assertFalse(again.editing().hasChanges)

        repository.prompts[0] = repository.prompts[0].copy(text = "$good Later.")
        val afterSave = PromptEditorViewModel(handle, repository, page)
        advanceUntilIdle()
        assertEquals("$good Later.", afterSave.editing().text)
    }

    @Test
    fun `after a read that failed, the page being ready again reads it, and never what was typed`() = runTest(dispatcher) {
        repository.failPromptReads = MemoryBooksFailure.Failed
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(PromptEditorUiState.LoadFailed, vm.uiState.value)

        repository.failPromptReads = null
        page.pageReady.emit(Unit)
        advanceUntilIdle()
        vm.updateText("Typed")
        page.pageReady.emit(Unit)
        advanceUntilIdle()
        assertEquals("Typed", vm.editing().text)
    }
}
