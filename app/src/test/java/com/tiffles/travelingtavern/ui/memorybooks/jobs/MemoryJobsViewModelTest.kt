package com.tiffles.travelingtavern.ui.memorybooks.jobs

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.memoryJob
import com.tiffles.travelingtavern.domain.memoryPreview
import com.tiffles.travelingtavern.domain.summaryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.advanceTimeBy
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
class MemoryJobsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = FakeMemoryBooksRepository()
    private val pip = MemoryChat(characterId = "Pip.png", chatFile = "Pip - 1", characterName = "Pip")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** In Chat for [characterId], or on the Chats tab when null. */
    private fun TestScope.viewModel(characterId: String? = "Mara.png"): MemoryJobsViewModel {
        val args = characterId?.let { mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to it) } ?: emptyMap()
        val vm = MemoryJobsViewModel(SavedStateHandle(args), repository)
        backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
        return vm
    }

    @Test
    fun `jobs are sorted into making, ready to review, waiting and failed, and all count`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.jobs.value = listOf(
            memoryJob(id = "f", state = MemoryJobState.Failed),
            memoryJob(id = "w", state = MemoryJobState.Waiting),
            memoryJob(id = "m", state = MemoryJobState.Making)
        )
        repository.preview.value = memoryPreview(id = 3, chat = pip)

        val state = vm.uiState.value
        assertEquals(
            listOf("m", "review", "w", "f"),
            state.rows.map { if (it is MemoryJobRow.Job) it.job.id else "review" }
        )
        assertEquals(MemoryJobRow.Review(previewId = 3, chat = pip), state.rows[1])
        assertEquals(4, state.count)
        assertFalse(state.failedOnly)
    }

    @Test
    fun `the icon shows an error only when every job has failed`() = runTest(dispatcher) {
        val vm = viewModel()
        assertEquals(0, vm.uiState.value.count)

        repository.jobs.value = listOf(memoryJob(state = MemoryJobState.Failed))

        assertTrue(vm.uiState.value.failedOnly)
        assertEquals(1, vm.uiState.value.count)
    }

    @Test
    fun `the chat's notice skips failed jobs, side prompts and jobs the user dismissed`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.jobs.value = listOf(
            memoryJob(id = "s", kind = MemoryJobKind.Other, title = "Tracker"),
            memoryJob(id = "f", state = MemoryJobState.Failed),
            memoryJob(id = "m")
        )
        val notice = vm.uiState.value.notice!!
        assertEquals("m", notice.jobId)
        assertTrue(notice.isHere)
        assertEquals(14, notice.firstMessage)

        vm.dismissNotice("m")
        assertNull(vm.uiState.value.notice)

        repository.jobs.value = listOf(memoryJob(id = "p", state = MemoryJobState.Waiting, chat = pip))
        val other = vm.uiState.value.notice!!
        assertFalse(other.isHere)
        assertEquals("Pip", other.characterName)
        assertNull(other.summary)

        repository.jobs.value = listOf(memoryJob(id = "a", kind = MemoryJobKind.Other, title = "Arc", summary = SummaryKind.Arc))
        assertEquals(SummaryKind.Arc, vm.uiState.value.notice!!.summary)
    }

    @Test
    fun `the Chats tab has the icon but no notice`() = runTest(dispatcher) {
        val vm = viewModel(characterId = null)
        repository.jobs.value = listOf(memoryJob())

        assertEquals(1, vm.uiState.value.count)
        assertNull(vm.uiState.value.notice)
    }

    @Test
    fun `Cancel asks first, and answering no cancels nothing`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.jobs.value = listOf(memoryJob(id = "m"))
        vm.openSheet()

        vm.requestCancel("m")
        assertEquals("m", vm.uiState.value.confirmCancel)
        vm.cancelConfirm()
        assertNull(vm.uiState.value.confirmCancel)
        assertTrue(repository.canceled.isEmpty())

        vm.requestCancel("m")
        vm.confirmCancel()
        assertEquals(listOf("m"), repository.canceled)
        assertFalse(vm.uiState.value.actionFailed)
    }

    @Test
    fun `the cancel question closes when the job finishes meanwhile`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.jobs.value = listOf(memoryJob(id = "m"))
        vm.requestCancel("m")

        repository.jobs.value = emptyList()

        assertNull(vm.uiState.value.confirmCancel)
        vm.confirmCancel()
        assertTrue(repository.canceled.isEmpty())
    }

    @Test
    fun `a failed Cancel or Retry shows a message, unless the job has already finished`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.jobs.value = listOf(memoryJob(id = "f", state = MemoryJobState.Failed))

        repository.failure = MemoryBooksFailure.Gone
        vm.retry("f")
        assertFalse(vm.uiState.value.actionFailed)

        repository.failure = MemoryBooksFailure.Failed
        vm.retry("f")
        assertTrue(vm.uiState.value.actionFailed)
        assertFalse(vm.uiState.value.isChatLoading)

        repository.failure = MemoryBooksFailure.ChatLoading
        vm.retry("f")
        assertTrue(vm.uiState.value.actionFailed && vm.uiState.value.isChatLoading)
        assertEquals(listOf("f", "f", "f"), repository.retried)
    }

    @Test
    fun `summaries waiting for review show as one row with their kind`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.preview.value = summaryPreview(id = 4, chat = pip)

        assertEquals(listOf(MemoryJobRow.Review(previewId = 4, chat = pip, summaryTier = "Arc")), vm.uiState.value.rows)
        assertEquals(pip, vm.openReview(4))
    }

    @Test
    fun `opening a review closes the sheet and gives its chat, or nothing when the review is gone`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.preview.value = memoryPreview(id = 3, chat = pip)
        repository.claimed += 3L
        vm.openSheet()

        assertEquals(pip, vm.openReview(3))
        assertFalse(3L in repository.claimed)
        assertFalse(vm.uiState.value.sheetOpen)

        repository.preview.value = null
        assertNull(vm.openReview(3))
    }

    @Test
    fun `a second tap on Retry does nothing until Memory Books reports the job again`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.jobs.value = listOf(memoryJob(id = "f", state = MemoryJobState.Failed))

        vm.retry("f")
        vm.retry("f")
        assertEquals(listOf("f"), repository.retried)
        assertTrue("f" in vm.uiState.value.retrying)

        repository.jobs.value = listOf(memoryJob(id = "f", state = MemoryJobState.Making))
        assertTrue(vm.uiState.value.retrying.isEmpty())
    }

    @Test
    fun `dismissing the only failure takes the icon away, and asks for nothing`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.jobs.value = listOf(memoryJob(id = "f", state = MemoryJobState.Failed))
        vm.dismissFailed("f")

        assertEquals(0, vm.uiState.value.count)
        assertTrue(repository.retried.isEmpty() && repository.canceled.isEmpty())
    }

    @Test
    fun `a retry that fails again can be retried`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.jobs.value = listOf(memoryJob(id = "f", state = MemoryJobState.Failed))
        vm.retry("f")
        repository.jobs.value = listOf(memoryJob(id = "f", state = MemoryJobState.Making))
        repository.jobs.value = listOf(memoryJob(id = "f", state = MemoryJobState.Failed))

        assertTrue(vm.uiState.value.retrying.isEmpty())
        vm.retry("f")
        assertEquals(listOf("f", "f"), repository.retried)
    }

    @Test
    fun `Retry works again after a few seconds when Memory Books never reports the job`() = runTest(dispatcher) {
        val vm = viewModel()
        repository.jobs.value = listOf(memoryJob(id = "f", state = MemoryJobState.Failed))
        vm.retry("f")
        assertTrue("f" in vm.uiState.value.retrying)

        advanceTimeBy(6_000)
        assertTrue(vm.uiState.value.retrying.isEmpty())
    }
}
