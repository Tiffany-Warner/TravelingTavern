package com.tiffles.travelingtavern.ui.memorybooks.review

import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.memoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreviewAnswer
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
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
class ReviewMemoryViewModelTest {

    private val repository = FakeMemoryBooksRepository()
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val ReviewMemoryViewModel.reviewing get() = uiState.value as ReviewMemoryUiState.Reviewing

    /** The view model with [preview] open, and the endings it sends. */
    private fun TestScope.open(preview: MemoryPreview? = memoryPreview()):
        Pair<ReviewMemoryViewModel, List<ReviewMemoryEnd>> {
        repository.preview.value = preview
        val vm = ReviewMemoryViewModel(repository)
        val ended = mutableListOf<ReviewMemoryEnd>()
        backgroundScope.launch(dispatcher) { vm.ended.collect { ended += it } }
        return vm to ended
    }

    @Test
    fun `shows the open preview and claims it`() = runTest(dispatcher) {
        val (vm, _) = open()

        assertEquals("The keeper", vm.reviewing.title)
        assertEquals(listOf("lighthouse"), vm.reviewing.keywords.keywords)
        assertTrue(1L in repository.claimed)
    }

    @Test
    fun `opening without a preview closes the screen as not saved`() = runTest(dispatcher) {
        val (_, ended) = open(preview = null)

        assertEquals(listOf(ReviewMemoryEnd.NotSaved), ended)
    }

    @Test
    fun `edits are saved with the keyword line committed`() = runTest(dispatcher) {
        val (vm, ended) = open()
        vm.onTitleChange("New title")
        vm.onContentChange("New text")
        vm.removeKeyword("lighthouse")
        vm.typeKeywords("keeper, tide", pasted = false)

        vm.save()

        assertEquals(listOf(1L to MemoryPreviewAnswer.Save("New title", "New text", listOf("keeper", "tide"))), repository.answers)
        assertEquals(listOf(ReviewMemoryEnd.Done), ended)
    }

    @Test
    fun `save is off while the title or the memory is blank`() = runTest(dispatcher) {
        val (vm, _) = open()
        vm.onTitleChange("  ")
        assertFalse(vm.reviewing.canSave)
        vm.save()
        vm.onTitleChange("T")
        vm.onContentChange("")
        assertFalse(vm.reviewing.canSave)
        vm.save()

        assertTrue(repository.answers.isEmpty())
    }

    @Test
    fun `a locked title can't be edited`() = runTest(dispatcher) {
        val (vm, _) = open(memoryPreview(title = "Relationship tracker (STMB SidePrompt)", titleLocked = true, trackerName = "Relationship tracker"))

        vm.onTitleChange("Other")

        assertEquals("Relationship tracker (STMB SidePrompt)", vm.reviewing.title)
        assertEquals("Relationship tracker", vm.reviewing.trackerName)
    }

    @Test
    fun `discard asks first, and nothing is sent on Cancel`() = runTest(dispatcher) {
        val (vm, ended) = open()

        vm.back()
        assertTrue(vm.reviewing.showDiscard)
        vm.keepReviewing()

        assertFalse(vm.reviewing.showDiscard)
        assertTrue(repository.answers.isEmpty())
        assertTrue(ended.isEmpty())
    }

    @Test
    fun `the dialog's Discard presses Memory Books' Cancel and leaves`() = runTest(dispatcher) {
        val (vm, ended) = open()
        vm.back()

        vm.discard()

        assertEquals(listOf(1L to MemoryPreviewAnswer.Discard), repository.answers)
        assertEquals(listOf(ReviewMemoryEnd.Done), ended)
    }

    @Test
    fun `saving a preview that is gone closes the screen as not saved`() = runTest(dispatcher) {
        val (vm, ended) = open()
        repository.failure = MemoryBooksFailure.Gone

        vm.save()

        assertEquals(listOf(ReviewMemoryEnd.NotSaved), ended)
    }

    @Test
    fun `a failed answer keeps the edits and says so`() = runTest(dispatcher) {
        val (vm, ended) = open()
        val failures = mutableListOf<MemoryBooksFailure>()
        backgroundScope.launch(dispatcher) { vm.actionFailed.collect { failures += it } }
        vm.onContentChange("Edited")
        repository.failure = MemoryBooksFailure.Failed
        vm.save()
        repository.failure = MemoryBooksFailure.Changed

        vm.save()

        assertEquals(listOf(MemoryBooksFailure.Failed, MemoryBooksFailure.Changed), failures)
        assertEquals("Edited", vm.reviewing.content)
        assertFalse(vm.reviewing.isWorking)
        assertTrue(ended.isEmpty())
    }

    @Test
    fun `a preview that closes in SillyTavern closes the screen as not saved`() = runTest(dispatcher) {
        val (_, ended) = open()

        repository.preview.value = null

        assertEquals(listOf(ReviewMemoryEnd.NotSaved), ended)
    }

    @Test
    fun `buttons wait while an answer is on its way`() = runTest(dispatcher) {
        val (vm, _) = open()
        repository.gate = CompletableDeferred()

        vm.save()
        vm.back()
        vm.discard()

        assertEquals(1, repository.answers.size)
        assertFalse(vm.reviewing.showDiscard)
        repository.gate?.complete(Unit)
    }

    @Test
    fun `a save on its way ends with its own answer, not with the preview closing`() = runTest(dispatcher) {
        val (vm, ended) = open()
        repository.gate = CompletableDeferred()
        repository.failure = MemoryBooksFailure.Gone

        vm.save()
        repository.preview.value = null
        assertTrue(ended.isEmpty())
        repository.gate?.complete(Unit)

        assertEquals(listOf(ReviewMemoryEnd.NotSaved), ended)
    }

    @Test
    fun `Back still leaves after the screen has already ended`() = runTest(dispatcher) {
        val (vm, ended) = open()
        repository.preview.value = null

        vm.back()

        assertEquals(listOf(ReviewMemoryEnd.NotSaved, ReviewMemoryEnd.Done), ended)
    }
}
