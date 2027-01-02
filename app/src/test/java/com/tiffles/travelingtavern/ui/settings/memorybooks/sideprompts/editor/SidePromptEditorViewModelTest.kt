package com.tiffles.travelingtavern.ui.settings.memorybooks.sideprompts.editor

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeMemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.ui.navigation.Routes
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

@OptIn(ExperimentalCoroutinesApi::class)
class SidePromptEditorViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val page = FakePageRepository()
    private val repository = FakeMemoryBooksSettingsRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun handle(key: String) = SavedStateHandle(mapOf(Routes.FullScreen.SidePrompt.ARG_KEY to key))

    private fun viewModel(key: String = "assess") = SidePromptEditorViewModel(handle(key), repository, page)

    private fun SidePromptEditorViewModel.editing() = uiState.value as SidePromptEditorUiState.Editing

    @Test
    fun `opens with the name, prompt and response format, Save is off until something changes`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        with(vm.editing()) {
            assertEquals(listOf("Assess", "Assess text", "Format"), listOf(name, text, format))
            assertFalse(canSave)
        }
        vm.updateFormat("New format")
        assertTrue(vm.editing().canSave)
        vm.updateText(" ")
        assertFalse(vm.editing().canSave)
    }

    @Test
    fun `Save writes the three fields with what the editor opened with, then shows them as saved`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.updateName("Assess 2")
        vm.updateText("New text")
        vm.save()
        advanceUntilIdle()
        assertEquals(listOf(listOf("assess", "Assess 2", "New text", "Format")), repository.savedSidePrompts)
        with(vm.editing()) {
            assertTrue(saved)
            assertFalse(hasChanges)
            assertEquals("New text", prompt.prompt)
        }
    }

    @Test
    fun `a version saved elsewhere asks first, and Save mine saves over it`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repository.sidePrompts[0] = repository.sidePrompts[0].copy(prompt = "Saved on the desktop")
        vm.updateText("Mine")
        vm.save()
        advanceUntilIdle()
        assertTrue(vm.editing().confirmOverwrite)
        assertEquals("Saved on the desktop", repository.sidePrompts[0].prompt)
        vm.overwrite()
        advanceUntilIdle()
        assertEquals("Mine", repository.sidePrompts[0].prompt)
        assertFalse(vm.editing().confirmOverwrite)
    }

    @Test
    fun `a custom macro refusal names the macro until the next edit`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repository.refuseMacros = listOf("{{topic}}")
        vm.updateText("About {{topic}}")
        vm.save()
        advanceUntilIdle()
        assertEquals(SideMacroRefusal(SideMacroRefusal.Kind.Macro, listOf("{{topic}}")), vm.editing().refusal)
        assertFalse(vm.editing().working)
        vm.updateText("About it")
        assertNull(vm.editing().refusal)
    }

    @Test
    fun `Memory Assistance and a missing prompt open as Gone, an unreadable file as Unreadable`() = runTest(dispatcher) {
        val assistance = viewModel("clip-review")
        val missing = viewModel("nope")
        advanceUntilIdle()
        assertEquals(SidePromptEditorUiState.Gone, assistance.uiState.value)
        assertEquals(SidePromptEditorUiState.Gone, missing.uiState.value)

        repository.failSideReads = MemoryBooksFailure.Unreadable
        val unreadable = viewModel()
        advanceUntilIdle()
        assertEquals(SidePromptEditorUiState.Unreadable, unreadable.uiState.value)
    }

    @Test
    fun `Back with changes asks, Discard leaves without saving`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.updateName("Changed")
        vm.back()
        assertTrue(vm.editing().showDiscard)
        val done = async { vm.events.first() }
        vm.discard()
        assertEquals(SidePromptEditorEvent.Done, done.await())
        assertEquals(emptyList<List<String>>(), repository.savedSidePrompts)
    }

    @Test
    fun `a save that fails says so and keeps the edits`() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val failed = async { vm.events.first() }
        repository.failNext = MemoryBooksFailure.Unreadable
        vm.updateText("Edited")
        vm.save()
        advanceUntilIdle()
        assertEquals(SidePromptEditorEvent.Unreadable, failed.await())
        assertEquals("Edited", vm.editing().text)
        assertFalse(vm.editing().working)
    }

    @Test
    fun `what was typed is there again after Android closed the app, and a version saved elsewhere still asks`() = runTest(dispatcher) {
        val handle = handle("assess")
        val vm = SidePromptEditorViewModel(handle, repository, page)
        advanceUntilIdle()
        vm.updateText("Mine")
        vm.updateFormat("My format")
        advanceUntilIdle()
        repository.sidePrompts[0] = repository.sidePrompts[0].copy(prompt = "Saved on the desktop")

        val again = SidePromptEditorViewModel(handle, repository, page)
        advanceUntilIdle()
        assertEquals(listOf("Assess", "Mine", "My format"), with(again.editing()) { listOf(name, text, format) })
        again.save()
        advanceUntilIdle()
        assertTrue(again.editing().confirmOverwrite)
    }

    @Test
    fun `after a read that failed, the page being ready again reads it, and never what was typed`() = runTest(dispatcher) {
        repository.failSideReads = MemoryBooksFailure.Failed
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(SidePromptEditorUiState.LoadFailed, vm.uiState.value)

        repository.failSideReads = null
        page.pageReady.emit(Unit)
        advanceUntilIdle()
        vm.updateText("Typed")
        page.pageReady.emit(Unit)
        advanceUntilIdle()
        assertEquals("Typed", vm.editing().text)
    }
}
