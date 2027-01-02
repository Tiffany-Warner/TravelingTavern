package com.tiffles.travelingtavern.ui.memorybooks.summaries

import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.memoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.EditedSummary
import com.tiffles.travelingtavern.domain.model.memorybooks.PendingReview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryPreviewAnswer
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.summaryCard
import com.tiffles.travelingtavern.domain.summaryPreview
import com.tiffles.travelingtavern.ui.memorybooks.review.ReviewMemoryEnd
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReviewSummariesViewModelTest {

    private val repository = FakeMemoryBooksRepository()
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val ReviewSummariesViewModel.reviewing get() = uiState.value as ReviewSummariesUiState.Reviewing

    /** The view model with [preview] open, and the endings it sends. */
    private fun TestScope.open(preview: PendingReview? = summaryPreview()): Pair<ReviewSummariesViewModel, List<ReviewMemoryEnd>> {
        repository.preview.value = preview
        val vm = ReviewSummariesViewModel(repository)
        val ended = mutableListOf<ReviewMemoryEnd>()
        backgroundScope.launch(dispatcher) { vm.ended.collect { ended += it } }
        return vm to ended
    }

    @Test
    fun `shows the open round and claims it`() = runTest(dispatcher) {
        val (vm, _) = open(summaryPreview(saved = 2, leftOver = 1, kind = SummaryKind.Chapter))

        assertEquals(listOf("Arc title 0", "Arc title 1"), vm.reviewing.cards.map { it.title })
        assertEquals(listOf("[001] - The keeper", "[002] - A ship"), vm.reviewing.cards[0].sources)
        assertEquals(2, vm.reviewing.saved)
        assertEquals(SummaryKind.Chapter, vm.reviewing.kind)
        assertTrue(1L in repository.claimed)
    }

    @Test
    fun `opening without summaries to review closes the screen as not saved`() = runTest(dispatcher) {
        assertEquals(listOf(ReviewMemoryEnd.SummariesNotSaved), open(preview = null).second)
        assertEquals(listOf(ReviewMemoryEnd.SummariesNotSaved), open(preview = memoryPreview()).second)
    }

    @Test
    fun `save sends every card as edited, with its choice and the keyword line committed`() = runTest(dispatcher) {
        val (vm, ended) = open()
        vm.onTitleChange(0, "New title")
        vm.onContentChange(0, "New text")
        vm.typeKeywords(0, "tide", pasted = false)
        vm.setKeep(1, false)

        vm.save()

        val cards = listOf(
            EditedSummary(0, "New title", "New text", listOf("harbour", "tide"), keep = true),
            EditedSummary(1, "Arc title 1", "Arc text 1", listOf("harbour"), keep = false)
        )
        assertEquals(listOf(1L to SummaryPreviewAnswer.Save(cards)), repository.summaryAnswers)
        assertEquals(listOf(ReviewMemoryEnd.Done), ended)
    }

    @Test
    fun `try again sends no cards`() = runTest(dispatcher) {
        val (vm, ended) = open()

        vm.tryAgain()

        assertEquals(listOf(1L to SummaryPreviewAnswer.TryAgain), repository.summaryAnswers)
        assertEquals(listOf(ReviewMemoryEnd.Done), ended)
    }

    @Test
    fun `try again asks first when a title, text or keyword was edited, and Cancel keeps the edits`() = runTest(dispatcher) {
        val edits = listOf<(ReviewSummariesViewModel) -> Unit>(
            { it.onTitleChange(1, "Mine") },
            { it.onContentChange(1, "Mine") },
            { it.typeKeywords(1, "mine", pasted = false) },
            { it.removeKeyword(1, "harbour") }
        )
        edits.forEachIndexed { i, edit ->
            val (vm, ended) = open(summaryPreview(id = i + 1L))
            edit(vm)
            val before = vm.reviewing.cards

            vm.tryAgain()
            assertTrue(vm.reviewing.showTryAgain)
            assertEquals(i, repository.summaryAnswers.size)
            vm.keepReviewing()
            assertFalse(vm.reviewing.showTryAgain)
            assertEquals(before, vm.reviewing.cards)

            vm.tryAgain()
            vm.confirmTryAgain()
            assertEquals(i + 1L to SummaryPreviewAnswer.TryAgain, repository.summaryAnswers.last())
            assertEquals(listOf(ReviewMemoryEnd.Done), ended)
        }
    }

    @Test
    fun `try again doesn't ask for an edit that was undone or a changed choice`() = runTest(dispatcher) {
        val (vm, _) = open()
        vm.onTitleChange(0, "Mine")
        vm.onTitleChange(0, "Arc title 0")
        vm.setKeep(1, false)

        vm.tryAgain()

        assertEquals(listOf(1L to SummaryPreviewAnswer.TryAgain), repository.summaryAnswers)
    }

    @Test
    fun `save is off while any title or summary is blank, also on a card to write again`() = runTest(dispatcher) {
        val (vm, _) = open()
        vm.setKeep(1, false)
        vm.onTitleChange(1, "  ")
        assertFalse(vm.reviewing.canSave)
        vm.save()
        vm.onTitleChange(1, "T")
        assertTrue(vm.reviewing.canSave)
        vm.onContentChange(0, "")
        assertFalse(vm.reviewing.canSave)
        vm.save()

        assertTrue(repository.summaryAnswers.isEmpty())
    }

    @Test
    fun `save writes again when a card isn't kept or memories are left over`() = runTest(dispatcher) {
        val (vm, _) = open()
        assertFalse(vm.reviewing.saveWritesAgain)
        vm.setKeep(0, false)
        assertTrue(vm.reviewing.saveWritesAgain)
        vm.setKeep(0, true)
        assertFalse(vm.reviewing.saveWritesAgain)

        assertTrue(open(summaryPreview(id = 2, leftOver = 1)).first.reviewing.saveWritesAgain)
    }

    @Test
    fun `save asks for keywords only while a kept card has none, a typed one counts`() = runTest(dispatcher) {
        val (vm, _) = open(summaryPreview(cards = listOf(summaryCard(0, keywords = emptyList()), summaryCard(1))))
        assertTrue(vm.reviewing.saveAsksForKeywords)
        vm.setKeep(0, false)
        assertFalse(vm.reviewing.saveAsksForKeywords)
        vm.setKeep(0, true)
        vm.typeKeywords(0, "tide", pasted = false)
        assertFalse(vm.reviewing.saveAsksForKeywords)
    }

    @Test
    fun `without choices every card stays kept`() = runTest(dispatcher) {
        val (vm, _) = open(summaryPreview(choices = false))

        vm.setKeep(0, false)

        assertTrue(vm.reviewing.cards.all { it.keep })
    }

    @Test
    fun `back closes the open text first, then asks, and Cancel sends nothing`() = runTest(dispatcher) {
        val (vm, ended) = open()
        vm.openText(1)
        assertEquals(1, vm.reviewing.editing)

        vm.back()
        assertNull(vm.reviewing.editing)
        assertFalse(vm.reviewing.showDiscard)
        vm.back()
        assertTrue(vm.reviewing.showDiscard)
        vm.keepReviewing()

        assertFalse(vm.reviewing.showDiscard)
        assertTrue(repository.summaryAnswers.isEmpty())
        assertTrue(ended.isEmpty())
    }

    @Test
    fun `Discard closes the screen even when the summaries are already gone`() = runTest(dispatcher) {
        val (vm, ended) = open()
        repository.failure = MemoryBooksFailure.Gone

        vm.discard()

        assertEquals(listOf(1L to SummaryPreviewAnswer.Discard), repository.summaryAnswers)
        assertEquals(listOf(ReviewMemoryEnd.Done), ended)
    }

    @Test
    fun `summaries that are gone at Save or close in SillyTavern end as not saved`() = runTest(dispatcher) {
        val (vm, ended) = open()
        repository.failure = MemoryBooksFailure.Gone
        vm.save()
        assertEquals(listOf(ReviewMemoryEnd.SummariesNotSaved), ended)

        val (_, closed) = open(summaryPreview(id = 2))
        repository.preview.value = null
        assertEquals(listOf(ReviewMemoryEnd.SummariesNotSaved), closed)
    }

    @Test
    fun `when the summaries changed in SillyTavern, Save keeps the edits and says so`() = runTest(dispatcher) {
        val (vm, ended) = open()
        val failures = mutableListOf<MemoryBooksFailure>()
        backgroundScope.launch(dispatcher) { vm.actionFailed.collect { failures += it } }
        vm.onContentChange(0, "Edited")
        repository.failure = MemoryBooksFailure.Changed

        vm.save()

        assertEquals(listOf(MemoryBooksFailure.Changed), failures)
        assertEquals("Edited", vm.reviewing.cards[0].content)
        assertFalse(vm.reviewing.busy)
        assertTrue(ended.isEmpty())
    }

    @Test
    fun `no second answer is sent while the first one is on its way`() = runTest(dispatcher) {
        val (vm, _) = open()
        repository.gate = CompletableDeferred()

        vm.save()
        vm.tryAgain()
        vm.discard()
        vm.back()
        vm.onTitleChange(0, "Late")

        assertEquals(1, repository.summaryAnswers.size)
        assertEquals("Arc title 0", vm.reviewing.cards[0].title)
        assertFalse(vm.reviewing.showDiscard)
        repository.gate?.complete(Unit)
    }

    @Test
    fun `the next summaries to review aren't opened by this screen, but left for Chat`() = runTest(dispatcher) {
        val (vm, ended) = open()
        repository.gate = CompletableDeferred()

        vm.save()
        repository.preview.value = null
        repository.preview.value = summaryPreview(id = 2, saved = 1)
        repository.gate?.complete(Unit)

        assertEquals(listOf(ReviewMemoryEnd.Done), ended)
        assertFalse(2L in repository.claimed)
    }

    @Test
    fun `a Save that fails after the summaries have gone closes the screen as not saved`() = runTest(dispatcher) {
        val (vm, ended) = open()
        repository.gate = CompletableDeferred()
        repository.failure = MemoryBooksFailure.Failed

        vm.save()
        repository.preview.value = null
        assertTrue(ended.isEmpty())
        repository.gate?.complete(Unit)

        assertEquals(listOf(ReviewMemoryEnd.SummariesNotSaved), ended)
    }
}
