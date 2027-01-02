package com.tiffles.travelingtavern.domain.usecase.presets

import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.memoryJob
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRun
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IsGeneratingUseCaseTest {

    private val connections = FakeApiConnectionRepository()
    private val memoryBooks = FakeMemoryBooksRepository()
    private val summaries = FakeSummariesRepository()
    private val isGenerating = IsGeneratingUseCase(connections, memoryBooks, summaries)

    @Test
    fun `a reply, a memory and a summary each count as generating, a failed memory doesn't`() = runTest {
        assertFalse(isGenerating().first())
        connections.generating.value = true
        assertTrue(isGenerating().first())
        connections.generating.value = false

        memoryBooks.jobs.value = listOf(memoryJob(state = MemoryJobState.Making))
        assertTrue(isGenerating().first())
        memoryBooks.jobs.value = listOf(memoryJob(state = MemoryJobState.Failed))
        assertFalse(isGenerating().first())

        summaries.run.value = SummaryRun("Mara.png", "Mara - 1", SummaryKind.Arc, SummaryRunState.Running)
        assertTrue(isGenerating().first())
    }
}
