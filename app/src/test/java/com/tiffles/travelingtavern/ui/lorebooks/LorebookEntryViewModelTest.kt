package com.tiffles.travelingtavern.ui.lorebooks

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeLorebookRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.FakeTokenCounter
import com.tiffles.travelingtavern.domain.entry
import com.tiffles.travelingtavern.domain.repository.LorebookFailure
import com.tiffles.travelingtavern.domain.usecase.lorebooks.DeleteLorebookEntryUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.GetLorebookEntriesUseCase
import com.tiffles.travelingtavern.domain.usecase.lorebooks.SaveLorebookEntryUseCase
import com.tiffles.travelingtavern.ui.components.EntryForm
import com.tiffles.travelingtavern.ui.components.dialogs.ChangedElsewhere
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
class LorebookEntryViewModelTest {

    private val repository = FakeLorebookRepository()
    private val tokens = FakeTokenCounter().apply { tokenCount = 7 }
    private val page = FakePageRepository()
    private val dispatcher = StandardTestDispatcher()

    private val regexEntry = entry(uid = 4, title = "Wood", keywords = listOf("/a,b/", "wood"), content = "Trees")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository.entriesByName["Eldoria"] = listOf(entry(0), regexEntry)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun handle(uid: Int) = SavedStateHandle(
        mapOf(Routes.FullScreen.LorebookEntry.ARG_NAME to "Eldoria", Routes.FullScreen.LorebookEntry.ARG_UID to uid)
    )

    private fun viewModel(uid: Int, handle: SavedStateHandle = handle(uid)) = LorebookEntryViewModel(
        handle,
        GetLorebookEntriesUseCase(repository),
        SaveLorebookEntryUseCase(repository),
        DeleteLorebookEntryUseCase(repository),
        page,
        tokens
    )

    private val LorebookEntryViewModel.editing get() = uiState.value as LorebookEntryUiState.Editing

    private fun TestScope.events(vm: LorebookEntryViewModel): Pair<MutableList<Unit>, MutableList<LorebookFailure>> {
        val done = mutableListOf<Unit>()
        val failed = mutableListOf<LorebookFailure>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.done.collect { done += it } }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.actionFailed.collect { failed += it } }
        return done to failed
    }

    @Test
    fun `a new entry starts empty and saves without a uid`() = runTest(dispatcher) {
        val vm = viewModel(Routes.FullScreen.LorebookEntry.NEW_ENTRY)
        val (done, _) = events(vm)
        assertTrue(vm.editing.isNew)

        vm.update(EntryForm(title = "Glade", content = "A clearing"))
        vm.typeKeywords("glade, refuge , ", pasted = false)
        vm.save()
        advanceUntilIdle()

        val saved = repository.savedEntries.single()
        assertEquals("Eldoria", saved.first)
        assertEquals(entry(uid = null, title = "Glade", keywords = listOf("glade", "refuge"), content = "A clearing"), saved.second)
        assertEquals(1, done.size)
    }

    @Test
    fun `an existing entry loads its keywords as chips`() = runTest(dispatcher) {
        val vm = viewModel(4)
        advanceUntilIdle()
        assertEquals(EntryForm(title = "Wood", keywords = listOf("/a,b/", "wood"), content = "Trees"), vm.editing.form)
    }

    @Test
    fun `editing only the content saves every keyword unchanged, a regex with a comma too`() = runTest(dispatcher) {
        val vm = viewModel(4)
        advanceUntilIdle()

        vm.update(vm.editing.form.copy(content = "Tall trees"))
        vm.save()
        advanceUntilIdle()

        val saved = repository.savedEntries.single().second
        assertEquals(listOf("/a,b/", "wood"), saved.keywords)
        assertEquals("Tall trees", saved.content)
    }

    @Test
    fun `a comma turns typed text into a chip and keeps the rest in the line`() = runTest(dispatcher) {
        val vm = viewModel(4)
        advanceUntilIdle()

        val rest = vm.typeKeywords("forest, gla", pasted = false)

        assertEquals("gla", rest)
        assertEquals(listOf("/a,b/", "wood", "forest"), vm.editing.form.keywords)
        assertEquals("gla", vm.editing.form.keywordLine)
        assertEquals(setOf("forest"), vm.editing.addedKeywords)
    }

    @Test
    fun `a regex being typed stays in the line until it's closed`() = runTest(dispatcher) {
        val vm = viewModel(Routes.FullScreen.LorebookEntry.NEW_ENTRY)

        assertEquals("/a,b", vm.typeKeywords("/a,b", pasted = false))
        assertEquals(emptyList<String>(), vm.editing.form.keywords)

        assertEquals("", vm.typeKeywords("/a,b/i,", pasted = false))
        assertEquals(listOf("/a,b/i"), vm.editing.form.keywords)
    }

    @Test
    fun `a pasted list adds every keyword at once`() = runTest(dispatcher) {
        val vm = viewModel(Routes.FullScreen.LorebookEntry.NEW_ENTRY)

        val rest = vm.typeKeywords("a, b, c", pasted = true)

        assertEquals("", rest)
        assertEquals(listOf("a", "b", "c"), vm.editing.form.keywords)
    }

    @Test
    fun `Enter adds the whole line and empties it`() = runTest(dispatcher) {
        val vm = viewModel(4)
        advanceUntilIdle()
        vm.typeKeywords("glade", pasted = false)

        vm.commitKeywordLine()

        assertEquals(listOf("/a,b/", "wood", "glade"), vm.editing.form.keywords)
        assertEquals("", vm.editing.form.keywordLine)
    }

    @Test
    fun `duplicates are skipped, case ignored`() = runTest(dispatcher) {
        val vm = viewModel(4)
        advanceUntilIdle()

        vm.typeKeywords("WOOD, Glade, glade, ", pasted = false)

        assertEquals(listOf("/a,b/", "wood", "Glade"), vm.editing.form.keywords)
        assertEquals(setOf("Glade"), vm.editing.addedKeywords)
    }

    @Test
    fun `removing a chip drops it and counts as a change`() = runTest(dispatcher) {
        val vm = viewModel(4)
        advanceUntilIdle()

        vm.removeKeyword("wood")

        assertEquals(listOf("/a,b/"), vm.editing.form.keywords)
        assertTrue(vm.editing.hasChanges)
    }

    @Test
    fun `tapping a chip puts it back in the line, and text already there becomes a chip first`() = runTest(dispatcher) {
        val vm = viewModel(4)
        advanceUntilIdle()
        vm.typeKeywords("gla", pasted = false)

        vm.editKeyword("wood")

        assertEquals(listOf("/a,b/", "gla"), vm.editing.form.keywords)
        assertEquals("wood", vm.editing.form.keywordLine)
    }

    @Test
    fun `typing a space after a comma adds nothing and doesn't count as a change`() = runTest(dispatcher) {
        val vm = viewModel(4)
        advanceUntilIdle()

        assertEquals("", vm.typeKeywords(" ", pasted = false))
        assertFalse(vm.editing.hasChanges)
    }

    @Test
    fun `an edited keyword goes back to its place, and unchanged it's no change`() = runTest(dispatcher) {
        val vm = viewModel(4)
        advanceUntilIdle()

        vm.editKeyword("/a,b/")
        vm.commitKeywordLine()
        assertEquals(listOf("/a,b/", "wood"), vm.editing.form.keywords)
        assertFalse(vm.editing.hasChanges)

        vm.editKeyword("/a,b/")
        assertEquals("", vm.typeKeywords("/a,c/, glade,", pasted = false))
        assertEquals(listOf("/a,c/", "wood", "glade"), vm.editing.form.keywords)
    }

    @Test
    fun `a tapped chip left as it was is no change, and Save without Enter keeps its place`() = runTest(dispatcher) {
        val vm = viewModel(4)
        val (done, _) = events(vm)
        advanceUntilIdle()
        vm.editKeyword("/a,b/")
        assertFalse(vm.editing.hasChanges)

        vm.update(vm.editing.form.copy(content = "Tall trees"))
        vm.save()
        advanceUntilIdle()

        assertEquals(listOf("/a,b/", "wood"), repository.savedEntries.single().second.keywords)
        assertEquals(1, done.size)
    }

    @Test
    fun `removing a chip before the one being edited keeps the edit's place`() = runTest(dispatcher) {
        repository.entriesByName["Eldoria"] = listOf(entry(uid = 5, keywords = listOf("a", "b", "c")))
        val vm = viewModel(5)
        advanceUntilIdle()

        vm.editKeyword("c")
        vm.removeKeyword("a")
        vm.commitKeywordLine()

        assertEquals(listOf("b", "c"), vm.editing.form.keywords)
    }

    @Test
    fun `text left in the line is saved as keywords`() = runTest(dispatcher) {
        val vm = viewModel(4)
        advanceUntilIdle()
        vm.editKeyword("wood")
        vm.typeKeywords("woods", pasted = false)

        vm.save()
        advanceUntilIdle()

        assertEquals(listOf("/a,b/", "woods"), repository.savedEntries.single().second.keywords)
    }

    @Test
    fun `text typed in the keyword line counts as a change`() = runTest(dispatcher) {
        val vm = viewModel(4)
        val (done, _) = events(vm)
        advanceUntilIdle()
        vm.typeKeywords("gl", pasted = false)

        vm.back()

        assertTrue(vm.editing.showDiscard)
        assertTrue(done.isEmpty())
    }

    @Test
    fun `a failed load reads again once a fresh page is ready`() = runTest(dispatcher) {
        repository.failure = LorebookFailure.Failed
        val vm = viewModel(4)
        advanceUntilIdle()
        assertEquals(LorebookEntryUiState.LoadFailed, vm.uiState.value)
        repository.failure = null

        page.pageReady.emit(Unit)
        advanceUntilIdle()

        assertEquals("Wood", vm.editing.form.title)
    }

    @Test
    fun `a fresh page while editing reads nothing and keeps the typing`() = runTest(dispatcher) {
        val vm = viewModel(4)
        advanceUntilIdle()
        vm.update(vm.editing.form.copy(content = "Typed on the phone"))
        val reads = repository.entriesCalls

        page.pageReady.emit(Unit)
        advanceUntilIdle()

        assertEquals(reads, repository.entriesCalls)
        assertEquals("Typed on the phone", vm.editing.form.content)
    }

    @Test
    fun `a fresh page doesn't read again for NotFound or a new entry`() = runTest(dispatcher) {
        val missing = viewModel(42)
        val new = viewModel(Routes.FullScreen.LorebookEntry.NEW_ENTRY)
        advanceUntilIdle()
        val reads = repository.entriesCalls

        page.pageReady.emit(Unit)
        advanceUntilIdle()

        assertEquals(reads, repository.entriesCalls)
        assertEquals(LorebookEntryUiState.NotFound, missing.uiState.value)
        assertTrue(new.editing.isNew)
    }

    @Test
    fun `a newer read replaces one still running`() = runTest(dispatcher) {
        repository.failure = LorebookFailure.Failed
        val vm = viewModel(4)
        advanceUntilIdle()
        repository.failure = null
        val first = CompletableDeferred<Unit>()
        repository.entriesGate = first
        vm.retry()
        advanceUntilIdle()
        val second = CompletableDeferred<Unit>()
        repository.entriesGate = second
        vm.retry()
        advanceUntilIdle()

        second.complete(Unit)
        advanceUntilIdle()
        repository.failure = LorebookFailure.Failed
        first.complete(Unit)
        advanceUntilIdle()

        assertEquals("the replaced read can't overwrite the newer one", "Wood", vm.editing.form.title)
    }

    @Test
    fun `an entry that no longer exists shows as not found`() = runTest(dispatcher) {
        val vm = viewModel(42)
        advanceUntilIdle()
        assertEquals(LorebookEntryUiState.NotFound, vm.uiState.value)
    }

    @Test
    fun `a new entry that may have saved reports it, without leaving`() = runTest(dispatcher) {
        val vm = viewModel(Routes.FullScreen.LorebookEntry.NEW_ENTRY)
        val (done, failed) = events(vm)
        advanceUntilIdle()

        repository.failure = LorebookFailure.MaybeSaved
        vm.save()
        advanceUntilIdle()

        assertTrue(done.isEmpty())
        assertEquals(listOf(LorebookFailure.MaybeSaved), failed)
        assertEquals(false, vm.editing.isWorking)
    }

    @Test
    fun `delete removes it and leaves, a failure stays and reports`() = runTest(dispatcher) {
        val vm = viewModel(4)
        val (done, failed) = events(vm)
        advanceUntilIdle()

        repository.failure = LorebookFailure.Failed
        vm.delete()
        advanceUntilIdle()
        assertEquals(listOf(LorebookFailure.Failed), failed)
        assertEquals(false, vm.editing.isWorking)

        repository.failure = null
        vm.delete()
        advanceUntilIdle()
        assertEquals(listOf("Eldoria" to 4), repository.deletedEntries)
        assertEquals(1, done.size)
    }

    @Test
    fun `a save that ends while the screen isn't collecting (a rotation) still closes it`() = runTest(dispatcher) {
        val vm = viewModel(4)
        advanceUntilIdle()
        vm.update(vm.editing.form.copy(title = "Woods"))
        vm.save()
        advanceUntilIdle()

        val (done, _) = events(vm)

        assertEquals(1, done.size)
    }

    @Test
    fun `Back with nothing changed leaves at once`() = runTest(dispatcher) {
        val vm = viewModel(4)
        val (done, _) = events(vm)
        advanceUntilIdle()

        vm.back()

        assertEquals(1, done.size)
        assertFalse(vm.editing.showDiscard)
    }

    @Test
    fun `Back with changes asks first, Keep editing stays and Discard leaves`() = runTest(dispatcher) {
        val vm = viewModel(4)
        val (done, _) = events(vm)
        advanceUntilIdle()
        vm.update(vm.editing.form.copy(content = "Tall trees"))

        vm.back()
        assertTrue(vm.editing.showDiscard)
        assertTrue(done.isEmpty())

        vm.keepEditing()
        assertFalse(vm.editing.showDiscard)
        assertEquals("Tall trees", vm.editing.form.content)

        vm.back()
        vm.discard()
        assertEquals(1, done.size)
        assertTrue(repository.savedEntries.isEmpty())
    }

    @Test
    fun `typing back to the loaded text counts as unchanged`() = runTest(dispatcher) {
        val vm = viewModel(4)
        val (done, _) = events(vm)
        advanceUntilIdle()
        vm.update(vm.editing.form.copy(content = "Tree"))
        vm.update(vm.editing.form.copy(content = "Trees"))

        vm.back()

        assertEquals(1, done.size)
    }

    @Test
    fun `Back on a new entry asks only once something is typed`() = runTest(dispatcher) {
        val vm = viewModel(Routes.FullScreen.LorebookEntry.NEW_ENTRY)
        val (done, _) = events(vm)

        vm.back()
        assertEquals(1, done.size)

        vm.update(EntryForm(title = "Glade"))
        vm.back()
        assertTrue(vm.editing.showDiscard)
    }

    @Test
    fun `Back while saving leaves without asking`() = runTest(dispatcher) {
        val vm = viewModel(4)
        val (done, _) = events(vm)
        advanceUntilIdle()
        vm.update(vm.editing.form.copy(title = "Woods"))
        vm.save()

        vm.back()

        assertFalse(vm.editing.showDiscard)
        assertEquals(1, done.size)
    }

    @Test
    fun `Back while the entry loads closes the screen`() = runTest(dispatcher) {
        val vm = viewModel(4)
        val (done, _) = events(vm)

        vm.back()

        assertEquals(1, done.size)
    }

    @Test
    fun `tokens are counted once typing pauses`() = runTest(dispatcher) {
        val vm = viewModel(Routes.FullScreen.LorebookEntry.NEW_ENTRY)
        runCurrent()

        vm.update(EntryForm(content = "H"))
        advanceTimeBy(100)
        vm.update(EntryForm(content = "Hello"))
        advanceTimeBy(600)

        assertEquals(listOf("Hello"), tokens.countedTexts)
        assertEquals(7, vm.editing.tokenCount)
    }

    @Test
    fun `a second tap while it saves or deletes does nothing`() = runTest(dispatcher) {
        val saving = viewModel(4)
        advanceUntilIdle()
        repository.actionGate = CompletableDeferred()
        saving.save()
        saving.save()
        saving.delete()
        repository.actionGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, repository.savedEntries.size)
        assertEquals(0, repository.deletedEntries.size)

        val deleting = viewModel(4)
        advanceUntilIdle()
        repository.actionGate = CompletableDeferred()
        deleting.delete()
        deleting.delete()
        repository.actionGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, repository.deletedEntries.size)
    }

    @Test
    fun `an entry saved somewhere else asks before it is saved over or deleted, and Cancel keeps the typing`() = runTest(dispatcher) {
        val vm = viewModel(4)
        val (done, failed) = events(vm)
        advanceUntilIdle()
        repository.onServer = regexEntry.copy(content = "Changed on the desktop")
        vm.update(vm.editing.form.copy(content = "Mine"))

        vm.save()
        advanceUntilIdle()
        assertEquals(ChangedElsewhere.Saving, vm.editing.changed)
        vm.cancelChanged()
        assertNull(vm.editing.changed)
        assertEquals("Mine", vm.editing.form.content)
        vm.delete()
        advanceUntilIdle()
        assertEquals(ChangedElsewhere.Deleting, vm.editing.changed)
        assertTrue(repository.savedEntries.isEmpty() && repository.deletedEntries.isEmpty() && done.isEmpty() && failed.isEmpty())

        vm.confirmChanged()
        advanceUntilIdle()
        assertEquals(listOf("Eldoria" to 4), repository.deletedEntries)
        assertEquals(1, done.size)
    }

    @Test
    fun `what was typed is there again after Android closed the app, still compared with what it was typed over`() = runTest(dispatcher) {
        val handle = handle(4)
        val vm = viewModel(4, handle)
        advanceUntilIdle()
        vm.update(vm.editing.form.copy(content = "Mine"))
        advanceUntilIdle()
        val changed = regexEntry.copy(content = "Changed on the desktop")
        repository.entriesByName["Eldoria"] = listOf(changed)
        repository.onServer = changed

        val again = viewModel(4, handle)
        advanceUntilIdle()
        assertEquals("Mine", again.editing.form.content)
        assertEquals("Trees", again.editing.original.content)
        again.save()
        advanceUntilIdle()
        assertEquals(ChangedElsewhere.Saving, again.editing.changed)
    }

    @Test
    fun `a new entry's text is kept too, and nothing once it was thrown away by hand`() = runTest(dispatcher) {
        val handle = handle(Routes.FullScreen.LorebookEntry.NEW_ENTRY)
        val vm = viewModel(Routes.FullScreen.LorebookEntry.NEW_ENTRY, handle)
        vm.update(EntryForm(content = "A long text"))
        advanceUntilIdle()
        assertEquals("A long text", viewModel(Routes.FullScreen.LorebookEntry.NEW_ENTRY, handle).editing.form.content)

        val emptied = handle(Routes.FullScreen.LorebookEntry.NEW_ENTRY)
        val other = viewModel(Routes.FullScreen.LorebookEntry.NEW_ENTRY, emptied)
        other.update(EntryForm(content = "A long text"))
        advanceUntilIdle()
        other.update(EntryForm())
        advanceUntilIdle()
        assertFalse(viewModel(Routes.FullScreen.LorebookEntry.NEW_ENTRY, emptied).editing.hasChanges)
    }

    @Test
    fun `a form without changes shows the entry as a fresh page has it`() = runTest(dispatcher) {
        val vm = viewModel(4)
        advanceUntilIdle()
        repository.entriesByName["Eldoria"] = listOf(regexEntry.copy(content = "Changed on the desktop"))

        page.pageReady.emit(Unit)
        advanceUntilIdle()
        assertEquals("Changed on the desktop", vm.editing.form.content)

        repository.failure = LorebookFailure.Failed
        page.pageReady.emit(Unit)
        advanceUntilIdle()
        assertEquals("Changed on the desktop", vm.editing.form.content)
    }
}
