package com.tiffles.travelingtavern.ui.memorybooks.memories.editor

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
class MemoryEditorViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val memoryBooks = FakeMemoryBooksRepository()
    private val lorebooks = FakeLorebookRepository()

    private val keeper = MemoryEntry(
        uid = 12, kind = MemoryKind.Memory, title = MemoryTitle("[012] - ", "The keeper", "", 12),
        content = "Mara met the keeper.", keywords = listOf("lighthouse"), enabled = true, firstMessage = 120, lastMessage = 160
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        memoryBooks.book = MemoryBook("Harbor", false, 160, 170, false, false, false, "Main", listOf(keeper))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): Pair<MemoryEditorViewModel, MutableList<Unit>> {
        val vm = MemoryEditorViewModel(
            SavedStateHandle(mapOf(Routes.FullScreen.MemoryEditor.ARG_BOOK to "Harbor", Routes.FullScreen.MemoryEditor.ARG_UID to 12)),
            memoryBooks,
            lorebooks
        )
        val done = mutableListOf<Unit>()
        backgroundScope.launch(dispatcher) { vm.done.collect { done += it } }
        return vm to done
    }

    private fun MemoryEditorViewModel.editing() = uiState.value as MemoryEditorUiState.Editing

    @Test
    fun `loads the title words alone, with the number and messages kept aside`() = runTest(dispatcher) {
        val (vm, _) = viewModel()

        val state = vm.editing()
        assertEquals("The keeper", state.form.title)
        assertEquals(12, state.title.number)
        assertEquals(120, state.firstMessage)
    }

    @Test
    fun `save puts Memory Books' number back and writes only the edited fields`() = runTest(dispatcher) {
        val (vm, done) = viewModel()
        vm.update(vm.editing().form.copy(title = "The keeper's warning", content = "New", enabled = false))
        vm.typeKeywords("tide", pasted = false)

        vm.save()

        assertEquals(
            "Harbor" to LorebookEntry(uid = 12, title = "[012] - The keeper's warning", keywords = listOf("lighthouse", "tide"), content = "New", enabled = false),
            lorebooks.savedEntries.single()
        )
        assertEquals(1, done.size)
    }

    @Test
    fun `Back with changes asks first, without changes leaves`() = runTest(dispatcher) {
        val (vm, done) = viewModel()
        vm.back()
        assertEquals(1, done.size)

        vm.update(vm.editing().form.copy(title = "Changed"))
        vm.back()
        assertTrue(vm.editing().showDiscard)
        vm.keepEditing()
        assertFalse(vm.editing().showDiscard)
        vm.back()
        vm.discard()
        assertEquals(2, done.size)
        assertTrue(lorebooks.savedEntries.isEmpty())
    }

    @Test
    fun `Delete asks first, then deletes only the entry`() = runTest(dispatcher) {
        val (vm, done) = viewModel()
        vm.requestDelete()
        assertTrue(vm.editing().confirmDelete)
        vm.cancelDelete()
        assertTrue(lorebooks.deletedEntries.isEmpty())

        vm.requestDelete()
        vm.delete()
        assertEquals(listOf("Harbor" to 12), lorebooks.deletedEntries)
        assertEquals(1, done.size)
    }

    @Test
    fun `a failed save keeps the edits and lets the user try again`() = runTest(dispatcher) {
        val (vm, done) = viewModel()
        lorebooks.failure = LorebookFailure.Failed
        vm.update(vm.editing().form.copy(title = "Changed"))

        vm.save()

        assertFalse(vm.editing().isWorking)
        assertEquals("Changed", vm.editing().form.title)
        assertTrue(done.isEmpty())
    }

    @Test
    fun `a memory that's gone, and a read that failed`() = runTest(dispatcher) {
        memoryBooks.book = memoryBooks.book!!.copy(entries = emptyList())
        assertEquals(MemoryEditorUiState.NotFound, viewModel().first.uiState.value)

        memoryBooks.bookFailure = MemoryBooksFailure.Failed
        assertEquals(MemoryEditorUiState.LoadFailed, viewModel().first.uiState.value)
    }

    @Test
    fun `a second tap while it saves or deletes does nothing`() = runTest(dispatcher) {
        val saving = viewModel().first
        lorebooks.actionGate = CompletableDeferred()
        saving.save()
        saving.save()
        saving.delete()
        lorebooks.actionGate!!.complete(Unit)
        assertEquals(1, lorebooks.savedEntries.size)
        assertEquals(0, lorebooks.deletedEntries.size)

        val deleting = viewModel().first
        lorebooks.actionGate = CompletableDeferred()
        deleting.delete()
        deleting.delete()
        deleting.save()
        lorebooks.actionGate!!.complete(Unit)
        assertEquals(1, lorebooks.deletedEntries.size)
        assertEquals(1, lorebooks.savedEntries.size)
    }
}
