package com.tiffles.travelingtavern.domain.usecase.characters

import com.tiffles.travelingtavern.domain.FakeApiConnectionRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeSummariesRepository
import com.tiffles.travelingtavern.domain.memoryJob
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryJobState
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRun
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GetDraftBlockerUseCaseTest {

    private val connections = FakeApiConnectionRepository()
    private val memoryBooks = FakeMemoryBooksRepository()
    private val summaries = FakeSummariesRepository()
    private val blocker = GetDraftBlockerUseCase(connections, memoryBooks, summaries)

    private fun connection(connected: Boolean): ApiConnection = mockk { every { this@mockk.connected } returns connected }

    private fun run(state: SummaryRunState) = SummaryRun("Mara.png", "Mara - 1", SummaryKind.Arc, state)

    @Test
    fun `a connected and quiet SillyTavern can draft, and so can one that hasn't reported`() = runTest {
        assertNull(blocker().first())
        connections.connection.value = connection(connected = true)
        assertNull(blocker().first())
    }

    @Test
    fun `no AI, a reply and Memory Books each stand in the way`() = runTest {
        connections.connection.value = connection(connected = false)
        assertEquals(DraftBlocker.NotConnected, blocker().first())

        connections.connection.value = connection(connected = true)
        connections.generating.value = true
        assertEquals(DraftBlocker.ReplyRunning, blocker().first())

        connections.generating.value = false
        memoryBooks.jobs.value = listOf(memoryJob(state = MemoryJobState.Making))
        assertEquals(DraftBlocker.MemoryBooksWorking, blocker().first())
        memoryBooks.jobs.value = listOf(memoryJob(state = MemoryJobState.Failed))
        assertNull(blocker().first())

        summaries.run.value = run(SummaryRunState.Running)
        assertEquals(DraftBlocker.MemoryBooksWorking, blocker().first())
        summaries.run.value = run(SummaryRunState.Saved)
        assertNull(blocker().first())
    }
}
