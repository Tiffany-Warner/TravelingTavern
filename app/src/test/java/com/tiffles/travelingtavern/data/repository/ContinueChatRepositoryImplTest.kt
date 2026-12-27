package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.chats.NewChatFailure
import com.tiffles.travelingtavern.domain.model.chats.NewChatResult
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ContinueChatRepositoryImplTest {

    private val lease = LeaseStateStore()
    private val bridge = BridgeRepository(lease)
    private val client: BridgeClient = mockk(relaxed = true)
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val repository = ContinueChatRepositoryImpl(bridge, client, lease, scope.backgroundScope)

    /** What the page answers; null for no answer. */
    private var answer: String? = null
    private var requestId = ""

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.i(any(), any()) } returns 0
        every { Log.w(any<String>(), any<String>()) } returns 0
        coEvery { client.continueInNewChat(any(), any(), any(), any(), any()) } answers {
            requestId = firstArg()
            answer?.let { post(requestId, it) }
            true
        }
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun post(id: String, body: String) = bridge.onRawMessage("""{"v":1,"type":"newChatResult","requestId":"$id",$body}""")

    private fun TestScope.starting() = async { repository.start("Mara.png", "Mara - 1", "Hello.", withMemories = true) }

    private fun left(times: Int) = coVerify(exactly = times) { client.leaveNewChat(requestId) }

    private fun answers(body: String, expected: NewChatResult) = scope.runTest {
        answer = body
        assertEquals(expected, starting().await())
        left(0)
    }

    @Test
    fun `the new chat is open`() = answers(""""ok":true,"chatFile":"Mara - 2"""", NewChatResult.Opened("Mara - 2"))

    @Test
    fun `the new chat is saved but not open`() =
        answers(""""ok":false,"error":"notOpened","chatFile":"Mara - 2"""", NewChatResult.NotOpened("Mara - 2"))

    @Test
    fun `a failed save names the copy it left`() =
        answers(""""ok":false,"error":"saveFailed","copy":"Harbor Part 2"""", NewChatResult.Failed(NewChatFailure.SaveFailed, "Harbor Part 2"))

    @Test
    fun `each refusal is told apart`() = scope.runTest {
        val refusals = mapOf(
            "busy" to NewChatFailure.Busy, "editing" to NewChatFailure.Editing,
            "notOpen" to NewChatFailure.NotOpen, "notLoaded" to NewChatFailure.NotLoaded, "copyFailed" to NewChatFailure.CopyFailed
        )
        refusals.forEach { (error, failure) ->
            answer = """"ok":false,"error":"$error""""
            assertEquals(NewChatResult.Failed(failure), starting().await())
        }
    }

    @Test
    fun `an answer that makes no sense counts as none`() = scope.runTest {
        listOf(""""ok":true""", """"ok":false,"error":"other"""", """"ok":false""").forEach {
            answer = it
            assertEquals(NewChatResult.Failed(NewChatFailure.NoAnswer), starting().await())
        }
    }

    @Test
    fun `refused by the session lease nothing was sent`() = scope.runTest {
        coEvery { client.continueInNewChat(any(), any(), any(), any(), any()) } returns false
        assertEquals(NewChatResult.Failed(NewChatFailure.NotSent), starting().await())
    }

    @Test
    fun `refused because another device took over nothing was sent either`() = scope.runTest {
        coEvery { client.continueInNewChat(any(), any(), any(), any(), any()) } returns false
        lease.onPreCheckFailed(ParkReason.Held)
        assertEquals(NewChatResult.Failed(NewChatFailure.NotSent), starting().await())
    }

    @Test
    fun `without an answer it gives up at 90 seconds, tells the page and sends nothing again`() = scope.runTest {
        val start = starting()
        advanceTimeBy(90.seconds - 1.milliseconds)
        runCurrent()
        assertFalse(start.isCompleted)
        advanceTimeBy(2.milliseconds)

        assertEquals(NewChatResult.Failed(NewChatFailure.NoAnswer), start.await())
        left(1)
        coVerify(exactly = 1) { client.continueInNewChat(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `an answer to an earlier start is ignored`() = scope.runTest {
        val start = starting()
        post("older", """"ok":true,"chatFile":"Mara - old"""")
        assertFalse(start.isCompleted)
        post(requestId, """"ok":true,"chatFile":"Mara - 2"""")
        assertEquals(NewChatResult.Opened("Mara - 2"), start.await())
    }

    @Test
    fun `the page loading again ends it`() = scope.runTest {
        val start = starting()
        bridge.onPageStarted()
        assertEquals(NewChatResult.Failed(NewChatFailure.NoAnswer), start.await())
    }

    @Test
    fun `another device taking over ends it`() = scope.runTest {
        val start = starting()
        lease.onPreCheckFailed(ParkReason.Held)
        assertEquals(NewChatResult.Failed(NewChatFailure.NoAnswer), start.await())
    }

    @Test
    fun `leaving the screen tells the page`() = scope.runTest {
        val start = starting()
        start.cancelAndJoin()
        left(1)
    }

    @Test
    fun `it waits for the page to be ready before it sends`() = scope.runTest {
        bridge.onPageStarted()
        answer = """"ok":true,"chatFile":"Mara - 2""""
        val start = starting()
        coVerify(exactly = 0) { client.continueInNewChat(any(), any(), any(), any(), any()) }
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        assertEquals(NewChatResult.Opened("Mara - 2"), start.await())
    }
}
