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
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
    fun `no preview when it opens ends it as not saved`() = runTest(dispatcher) {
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
        val (vm, _) = open(memoryPreview(title = "Relationship tracker", titleLocked = true))

        vm.onTitleChange("Other")

        assertEquals("Relationship tracker", vm.reviewing.title)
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
    fun `gone on save ends it as not saved`() = runTest(dispatcher) {
        val (vm, ended) = open()
        repository.failure = MemoryBooksFailure.Gone

        vm.save()

        assertEquals(listOf(ReviewMemoryEnd.NotSaved), ended)
    }

    @Test
    fun `a failed answer keeps the edits and says so`() = runTest(dispatcher) {
        val (vm, ended) = open()
        var failures = 0
        backgroundScope.launch(dispatcher) { vm.actionFailed.collect { failures++ } }
        vm.onContentChange("Edited")
        repository.failure = MemoryBooksFailure.Failed

        vm.save()

        assertEquals(1, failures)
        assertEquals("Edited", vm.reviewing.content)
        assertEquals(null, vm.reviewing.busy)
        assertTrue(ended.isEmpty())
    }

    @Test
    fun `the preview closing in the page ends it as not saved`() = runTest(dispatcher) {
        val (_, ended) = open()

        repository.preview.value = null

        assertEquals(listOf(ReviewMemoryEnd.NotSaved), ended)
    }

    @Test
    fun `try again waits through the close, then shows the new version`() = runTest(dispatcher) {
        val (vm, ended) = open()
        vm.onContentChange("Edited")

        vm.tryAgain()
        assertEquals(ReviewBusy.TryingAgain, vm.reviewing.busy)
        repository.preview.value = null
        assertEquals(ReviewBusy.TryingAgain, vm.reviewing.busy)
        repository.preview.value = memoryPreview(id = 2, content = "Second version")

        assertEquals(2L, vm.reviewing.previewId)
        assertEquals("Second version", vm.reviewing.content)
        assertEquals(null, vm.reviewing.busy)
        assertTrue(2L in repository.claimed)
        assertTrue(ended.isEmpty())
    }

    @Test
    fun `try again that Memory Books ends without a new version`() = runTest(dispatcher) {
        val (vm, ended) = open()
        vm.tryAgain()
        repository.preview.value = null

        repository.retryEnded.emit(Unit)

        assertEquals(listOf(ReviewMemoryEnd.NoNewVersion), ended)
    }

    @Test
    fun `try again gives up after its limit`() = runTest(dispatcher) {
        val (vm, ended) = open()
        vm.tryAgain()
        repository.preview.value = null

        advanceTimeBy(ReviewMemoryViewModel.RETRY_LIMIT)
        runCurrent()

        assertEquals(listOf(ReviewMemoryEnd.NoNewVersion), ended)
    }

    @Test
    fun `back during try again just leaves`() = runTest(dispatcher) {
        val (vm, ended) = open()
        vm.tryAgain()

        vm.back()

        assertEquals(listOf(ReviewMemoryEnd.Done), ended)
    }

    @Test
    fun `buttons wait while an answer is on its way`() = runTest(dispatcher) {
        val (vm, _) = open()
        repository.gate = CompletableDeferred()

        vm.save()
        vm.tryAgain()
        vm.back()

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
    fun `back after the screen ended still leaves`() = runTest(dispatcher) {
        val (vm, ended) = open()
        repository.preview.value = null

        vm.back()

        assertEquals(listOf(ReviewMemoryEnd.NotSaved, ReviewMemoryEnd.Done), ended)
    }
}
