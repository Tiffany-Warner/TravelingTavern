package com.tiffles.travelingtavern.ui.memorybooks.jobs

import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.memoryJob
import com.tiffles.travelingtavern.domain.memoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRun
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KeepScreenOnViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val memoryBooks = FakeMemoryBooksRepository()
    private val summaries = FakeSummariesRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun run(state: SummaryRunState, followed: Boolean = state == SummaryRunState.Running) =
        SummaryRun("Mara.png", "Mara - 1", SummaryKind.Arc, state, followed)

    @Test
    fun `the screen stays on while a memory or summary is made, not for side prompts, waiting jobs or reviews`() = runTest(dispatcher) {
        val vm = KeepScreenOnViewModel(memoryBooks, summaries)
        assertFalse(vm.keepOn.value)
        memoryBooks.jobs.value = listOf(memoryJob(state = MemoryJobState.Making))
        assertTrue(vm.keepOn.value)
        memoryBooks.jobs.value = listOf(memoryJob(kind = MemoryJobKind.Other, title = "Arc", summary = SummaryKind.Arc))
        assertTrue(vm.keepOn.value)

        memoryBooks.jobs.value = listOf(
            memoryJob(id = "side", kind = MemoryJobKind.Other, title = "Tracker"),
            memoryJob(id = "w", state = MemoryJobState.Waiting),
            memoryJob(id = "f", state = MemoryJobState.Failed)
        )
        memoryBooks.preview.value = memoryPreview()
        assertFalse(vm.keepOn.value)
    }

    @Test
    fun `the screen stays on for a summary that runs without a job, but not behind a pop-up`() = runTest(dispatcher) {
        val vm = KeepScreenOnViewModel(memoryBooks, summaries)
        summaries.run.value = run(SummaryRunState.Running)
        assertTrue(vm.keepOn.value)
        memoryBooks.popupWaiting.value = true
        assertFalse(vm.keepOn.value)
        memoryBooks.popupWaiting.value = false
        assertTrue(vm.keepOn.value)
        summaries.run.value = run(SummaryRunState.Unknown, followed = true)
        assertTrue(vm.keepOn.value)
        listOf(run(SummaryRunState.Unknown), run(SummaryRunState.Saved), run(SummaryRunState.Failed), null).forEach { over ->
            summaries.run.value = run(SummaryRunState.Unknown, followed = true)
            summaries.run.value = over
            assertFalse("$over", vm.keepOn.value)
        }
    }

    @Test
    fun `one job keeps the screen on for 30 minutes at most, counted for each job on its own`() = runTest(dispatcher) {
        val vm = KeepScreenOnViewModel(memoryBooks, summaries)
        val stuck = memoryJob(id = "stuck")
        memoryBooks.jobs.value = listOf(stuck)
        advanceTimeBy(20.minutes.inWholeMilliseconds)
        memoryBooks.jobs.value = listOf(stuck, memoryJob(id = "new"))
        advanceTimeBy(5.minutes.inWholeMilliseconds)
        memoryBooks.jobs.value = listOf(stuck)
        advanceTimeBy(5.minutes.inWholeMilliseconds - 1)
        assertTrue(vm.keepOn.value)
        advanceTimeBy(2)
        assertFalse(vm.keepOn.value)

        memoryBooks.jobs.value = listOf(stuck, memoryJob(id = "newer"))
        assertTrue(vm.keepOn.value)
        advanceTimeBy(30.minutes.inWholeMilliseconds + 1)
        assertFalse(vm.keepOn.value)
    }
}
