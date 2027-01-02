package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.memoryJob
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBook
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryEntry
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryTitle
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRequest
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryRunState
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.summaryPreview
import com.tiffles.travelingtavern.domain.summarySource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SummariesRepositoryImplTest {

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val memoryBooks = FakeMemoryBooksRepository()
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val repository = SummariesRepositoryImpl(bridge, client, memoryBooks, scope.backgroundScope)

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any<String>(), any<String>()) } returns 0
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        book()
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    /** The book holds memory 1 and the Arcs [arcs]. */
    private fun book(vararg arcs: Int) {
        val entries = listOf(MemoryEntry(1, MemoryKind.Memory, MemoryTitle("", "M", "", 1), "C", emptyList(), true)) +
            arcs.map { MemoryEntry(it, MemoryKind.Summary, MemoryTitle("", "A$it", "", it), "C", emptyList(), true, tier = 1) }
        memoryBooks.book = MemoryBook("Harbor", false, 9, 12, processing = false, previews = false, overlapAllowed = false, profile = "Main", entries = entries)
    }

    private fun request(kind: SummaryKind = SummaryKind.Arc) =
        SummaryRequest("Mara.png", "Mara - 1", "Harbor", kind, listOf(summarySource(1), summarySource(2)), originalsOff = true, review = false)

    private fun pageAnswers(body: String) {
        coEvery { client.makeSummary(any(), any()) } answers {
            bridge.onRawMessage("""{"v":1,"type":"summaryStarted","requestId":"${firstArg<String>()}",$body}""")
            true
        }
    }

    private val state get() = repository.run.value?.state

    @Test
    fun `the sources of a summary are read with their kind, and another open chat is a failure`() = scope.runTest {
        coEvery { client.requestSummarySources(any(), "Mara.png", "Mara - 1") } answers {
            bridge.onRawMessage(
                """{"v":1,"type":"summarySources","requestId":"${firstArg<String>()}","ok":true,"checked":true,"book":"Harbor","otherChats":true,""" +
                    """"sources":[{"uid":1,"title":"[001] - The keeper","level":0,"start":0,"end":40,"chatId":"Mara - 1"},""" +
                    """{"uid":7,"title":"[ARC 002] - Harbor City","level":1,"madeFrom":5}],"minimums":[5,4,3,2,1,6],"review":true}"""
            )
            true
        }
        val sources = repository.sources("Mara.png", "Mara - 1").getOrThrow()
        assertEquals(listOf(1), sources.forKind(SummaryKind.Arc).map { it.uid })
        val arc = sources.forKind(SummaryKind.Chapter).single()
        assertEquals("Harbor City", arc.title.text)
        assertEquals(2, arc.title.number)
        assertEquals(5, arc.madeFrom)
        assertEquals(listOf(5, 4, 3, 2, 1, 6), SummaryKind.entries.map { sources.minimums[it] })
        assertTrue(sources.review)

        coEvery { client.requestSummarySources(any(), any(), any()) } answers {
            bridge.onRawMessage("""{"v":1,"type":"summarySources","requestId":"${firstArg<String>()}","ok":false,"error":"notOpen"}""")
            true
        }
        assertEquals(MemoryBooksFailure.NotOpen, failureOf(repository.sources("Mara.png", "Mara - 1")))
    }

    @Test
    fun `a start hands over each kind's number, the entries with their full titles and a deadline`() = scope.runTest {
        for (kind in SummaryKind.entries) {
            val sent = slot<JsonObject>()
            coEvery { client.makeSummary(any(), capture(sent)) } answers {
                bridge.onRawMessage("""{"v":1,"type":"summaryStarted","requestId":"${firstArg<String>()}","ok":false,"error":"busy"}""")
                true
            }
            repository.make(request(kind))
            assertEquals(kind.ordinal + 1, sent.captured.getValue("tier").jsonPrimitive.int)
            val first = sent.captured.getValue("entries").jsonArray.first().jsonObject
            assertEquals(JsonPrimitive("[001] - Entry 1"), first["title"])
            assertTrue(sent.captured.getValue("deadline").jsonPrimitive.content.toLong() > System.currentTimeMillis())
        }
    }

    @Test
    fun `a refused start leaves nothing running`() = scope.runTest {
        val reasons = mapOf(
            "changed" to MemoryBooksFailure.Changed, "waiting" to MemoryBooksFailure.Busy, "busy" to MemoryBooksFailure.Busy,
            "loading" to MemoryBooksFailure.ChatLoading,
            "notOpen" to MemoryBooksFailure.NotOpen, "unchecked" to MemoryBooksFailure.Failed, "failed" to MemoryBooksFailure.Failed
        )
        for ((error, failure) in reasons) {
            pageAnswers(""""ok":false,"error":"$error"""")
            assertEquals(failure, failureOf(repository.make(request())))
            assertNull(repository.run.value)
        }
    }

    @Test
    fun `an unreadable book or a parked page starts nothing`() = scope.runTest {
        memoryBooks.bookFailure = MemoryBooksFailure.Failed
        assertEquals(MemoryBooksFailure.Failed, failureOf(repository.make(request())))
        coVerify(exactly = 0) { client.makeSummary(any(), any()) }

        memoryBooks.bookFailure = null
        coEvery { client.makeSummary(any(), any()) } returns false
        assertEquals(MemoryBooksFailure.Failed, failureOf(repository.make(request())))
        assertNull(repository.run.value)
    }

    @Test
    fun `a summary without an answer from the page is unknown, and isn't asked for again`() = scope.runTest {
        coEvery { client.makeSummary(any(), any()) } returns true
        assertTrue(repository.make(request()).isSuccess)
        assertEquals(SummaryRunState.Unknown, state)
        coVerify(exactly = 1) { client.makeSummary(any(), any()) }
    }

    @Test
    fun `a summary with a job is left to that job, and without one in time its state is unknown`() = scope.runTest {
        pageAnswers(""""ok":true,"jobs":true""")
        memoryBooks.jobs.value = listOf(memoryJob(id = "old"))
        repository.make(request())
        assertEquals(SummaryRunState.Running, state)
        memoryBooks.jobs.value = listOf(memoryJob(id = "old"), memoryJob(id = "new"))
        assertNull(repository.run.value)

        repository.make(request())
        advanceTimeBy(SummariesRepositoryImpl.JOB_LIMIT.inWholeMilliseconds + 1)
        assertEquals(SummaryRunState.Unknown, state)
    }

    @Test
    fun `a summary without a job is saved once the book has a new one of its kind`() = scope.runTest {
        book(5)
        pageAnswers(""""ok":true""")
        repository.make(request())
        memoryBooks.bookChanged.emit("Harbor")
        assertEquals(SummaryRunState.Running, state)
        assertEquals(MemoryBooksFailure.Busy, failureOf(repository.make(request())))
        repository.dismissRun()
        assertEquals("a running one stays", SummaryRunState.Running, state)

        book(5, 6)
        memoryBooks.bookChanged.emit("Harbor")
        assertEquals(SummaryRunState.Saved, state)
        repository.dismissRun()
        assertNull(repository.run.value)
    }

    @Test
    fun `a summary without a job fails when Memory Books reports an error for that start`() = scope.runTest {
        pageAnswers(""""ok":true""")
        repository.make(request())
        bridge.onRawMessage("""{"v":1,"type":"summaryFailed","requestId":"another"}""")
        assertEquals(SummaryRunState.Running, state)
        bridge.onRawMessage("""{"v":1,"type":"summaryFailed","requestId":"mbu1"}""")
        assertEquals(SummaryRunState.Failed, state)
    }

    @Test
    fun `a summary without a job is left to its review, and is unknown after a reload or the time limit`() = scope.runTest {
        pageAnswers(""""ok":true""")
        repository.make(request())
        memoryBooks.preview.value = summaryPreview()
        assertNull(repository.run.value)
        memoryBooks.preview.value = null

        repository.make(request())
        advanceTimeBy(SummariesRepositoryImpl.RUN_LIMIT.inWholeMilliseconds + 1)
        assertEquals(SummaryRunState.Unknown, state)

        repository.make(request())
        assertEquals(SummaryRunState.Running, state)
        bridge.onPageStarted()
        assertEquals(SummaryRunState.Unknown, state)
    }

    @Test
    fun `a summary is still followed after the time limit, and shows as saved when it arrives`() = scope.runTest {
        pageAnswers(""""ok":true""")
        repository.make(request())
        advanceTimeBy(SummariesRepositoryImpl.RUN_LIMIT.inWholeMilliseconds + 1)
        assertEquals(SummaryRunState.Unknown, state)
        advanceTimeBy(20.minutes.inWholeMilliseconds)
        book(6)
        memoryBooks.bookChanged.emit("Harbor")
        assertEquals(SummaryRunState.Saved, state)
        advanceTimeBy(SummariesRepositoryImpl.FOLLOW_LIMIT.inWholeMilliseconds)
        assertEquals("not taken back at the end of the watch", SummaryRunState.Saved, state)

        repository.make(request())
        advanceTimeBy(SummariesRepositoryImpl.RUN_LIMIT.inWholeMilliseconds + 1)
        bridge.onRawMessage("""{"v":1,"type":"summaryFailed","requestId":"mbu2"}""")
        assertEquals(SummaryRunState.Failed, state)
    }

    @Test
    fun `following ends after 30 minutes, once dismissed, and with a new start`() = scope.runTest {
        pageAnswers(""""ok":true""")
        repository.make(request())
        advanceTimeBy(SummariesRepositoryImpl.FOLLOW_LIMIT.inWholeMilliseconds + 1)
        book(6)
        memoryBooks.bookChanged.emit("Harbor")
        assertEquals(SummaryRunState.Unknown, state)

        repository.make(request())
        advanceTimeBy(SummariesRepositoryImpl.RUN_LIMIT.inWholeMilliseconds + 1)
        repository.dismissRun()
        book(6, 7)
        memoryBooks.bookChanged.emit("Harbor")
        assertNull(repository.run.value)

        repository.make(request())
        advanceTimeBy(SummariesRepositoryImpl.RUN_LIMIT.inWholeMilliseconds + 1)
        repository.make(request())
        bridge.onRawMessage("""{"v":1,"type":"summaryFailed","requestId":"mbu3"}""")
        assertEquals("the first one's error isn't the second one's", SummaryRunState.Running, state)
    }

    @Test
    fun `a refused second start goes on following the first`() = scope.runTest {
        pageAnswers(""""ok":true""")
        repository.make(request())
        advanceTimeBy(SummariesRepositoryImpl.RUN_LIMIT.inWholeMilliseconds + 1)
        pageAnswers(""""ok":false,"error":"busy"""")
        assertEquals(MemoryBooksFailure.Busy, failureOf(repository.make(request())))
        assertEquals(SummaryRunState.Unknown, state)
        bridge.onRawMessage("""{"v":1,"type":"summaryFailed","requestId":"mbu1"}""")
        assertEquals(SummaryRunState.Failed, state)
    }

    @Test
    fun `when the first summary ends while a second start is refused, its end still shows`() = scope.runTest {
        pageAnswers(""""ok":true""")
        repository.make(request())
        advanceTimeBy(SummariesRepositoryImpl.RUN_LIMIT.inWholeMilliseconds + 1)
        coEvery { client.makeSummary(any(), any()) } answers {
            bridge.onRawMessage("""{"v":1,"type":"summaryFailed","requestId":"mbu1"}""")
            assertEquals("the new one is shown meanwhile", SummaryRunState.Running, state)
            bridge.onRawMessage("""{"v":1,"type":"summaryStarted","requestId":"${firstArg<String>()}","ok":false,"error":"busy"}""")
            true
        }
        repository.make(request())
        assertEquals(SummaryRunState.Failed, state)
    }

    @Test
    fun `a summary counts as followed until its end, a reload, Dismiss or the limit`() = scope.runTest {
        val followed = { repository.run.value?.followed }
        pageAnswers(""""ok":true""")
        suspend fun followedPastTheTimeLimit() {
            repository.make(request())
            assertEquals(true, followed())
            advanceTimeBy(SummariesRepositoryImpl.RUN_LIMIT.inWholeMilliseconds + 1)
            assertEquals(SummaryRunState.Unknown, state)
            assertEquals(true, followed())
        }

        followedPastTheTimeLimit()
        bridge.onRawMessage("""{"v":1,"type":"summaryFailed","requestId":"mbu1"}""")
        assertEquals(false, followed())

        followedPastTheTimeLimit()
        repository.dismissRun()
        assertNull(repository.run.value)

        followedPastTheTimeLimit()
        advanceTimeBy(SummariesRepositoryImpl.FOLLOW_LIMIT.inWholeMilliseconds)
        assertEquals(SummaryRunState.Unknown, state)
        assertEquals(false, followed())

        followedPastTheTimeLimit()
        book(6)
        memoryBooks.bookChanged.emit("Harbor")
        assertEquals(SummaryRunState.Saved, state)
        assertEquals(false, followed())

        followedPastTheTimeLimit()
        bridge.onPageStarted()
        assertEquals(SummaryRunState.Unknown, state)
        assertEquals(false, followed())
    }

    @Test
    fun `a summary isn't followed when the page never confirmed its start`() = scope.runTest {
        coEvery { client.makeSummary(any(), any()) } returns true
        repository.make(request())
        assertEquals(SummaryRunState.Unknown, state)
        assertEquals(false, repository.run.value?.followed)
    }

    @Test
    fun `a summary whose job never showed up isn't followed`() = scope.runTest {
        pageAnswers(""""ok":true,"jobs":true""")
        repository.make(request())
        advanceTimeBy(SummariesRepositoryImpl.JOB_LIMIT.inWholeMilliseconds + 1)
        assertEquals(SummaryRunState.Unknown, state)
        assertEquals(false, repository.run.value?.followed)
    }

    private fun failureOf(result: Result<*>) = (result.exceptionOrNull() as MemoryBooksException).failure
}
