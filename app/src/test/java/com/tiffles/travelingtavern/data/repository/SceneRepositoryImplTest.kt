package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.chats.ChatMindRead
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.MindReadChange
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class SceneRepositoryImplTest {

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val repository = SceneRepositoryImpl(bridge, client)
    private val chat = ChatRef("Theo.png", "Theo - 1")
    private var requestId = ""

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        coEvery { client.setMindRead(any(), any(), any(), any()) } answers { requestId = firstArg(); true }
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun page(type: String, body: String = "") = bridge.onRawMessage("""{"v":1,"type":"$type"$body}""")
    private fun result(id: String, body: String) = page("mindReadResult", ""","requestId":"$id",$body""")
    private fun state(file: String, on: Boolean) = page("mindRead", ""","characterId":"Theo.png","chatFile":"$file","on":$on""")

    @Test
    fun `each answer to a Mind read change is told apart`() = runTest(UnconfinedTestDispatcher()) {
        listOf(
            """"ok":true""" to MindReadChange.Saved,
            """"ok":false,"error":"busy"""" to MindReadChange.Busy,
            """"ok":false,"error":"loading"""" to MindReadChange.Loading,
            """"ok":false,"error":"failed"""" to MindReadChange.Failed,
            """"ok":false,"error":"notFound"""" to MindReadChange.Failed
        ).forEach { (body, expected) ->
            val change = async { repository.setMindRead(chat, true) }
            result("another", """"ok":true""")
            assertFalse(change.isCompleted)
            result(requestId, body)
            assertEquals(expected, change.await())
        }
        coVerify(exactly = 5) { client.setMindRead(any(), "Theo.png", "Theo - 1", true) }
    }

    @Test
    fun `a Mind read change without an answer fails after 60 seconds, and a late answer is ignored`() = runTest(UnconfinedTestDispatcher()) {
        val change = async { repository.setMindRead(chat, true) }
        advanceTimeBy(SceneRepositoryImpl.SAVE_LIMIT - 1.milliseconds)
        runCurrent()
        assertFalse(change.isCompleted)
        advanceTimeBy(2.milliseconds)
        assertEquals(MindReadChange.Failed, change.await())

        val next = async { repository.setMindRead(chat, false) }
        val late = requestId
        result("late-$late", """"ok":true""")
        assertFalse(next.isCompleted)
        result(late, """"ok":true""")
        assertEquals(MindReadChange.Saved, next.await())
    }

    @Test
    fun `a page that starts again, or a lease that refuses, ends the wait at once`() = runTest(UnconfinedTestDispatcher()) {
        val change = async { repository.setMindRead(chat, true) }
        page("ready")
        assertEquals(MindReadChange.Failed, change.await())

        coEvery { client.setMindRead(any(), any(), any(), any()) } returns false
        assertEquals(MindReadChange.Failed, repository.setMindRead(chat, true))
    }

    @Test
    fun `Mind read's state belongs to the open chat and is forgotten when another one opens`() {
        fun open(type: String, file: String, extra: String = "") = page(type, """$extra,"characterId":"Theo.png","chatFile":"$file"""")
        assertNull(repository.mindRead.value)
        open("chatChanged", "Theo - 1")
        state("Theo - 1", true)
        assertEquals(ChatMindRead(chat, true), repository.mindRead.value)
        open("chatOpened", "Theo - 1", ""","requestId":"r"""")
        assertEquals("the same chat", ChatMindRead(chat, true), repository.mindRead.value)
        open("chatChanged", "Theo - 2")
        assertNull(repository.mindRead.value)
        state("Theo - 2", false)
        assertEquals(ChatMindRead(ChatRef("Theo.png", "Theo - 2"), false), repository.mindRead.value)
        bridge.onPageStarted()
        assertNull(repository.mindRead.value)
    }

    @Test
    fun `a state that names no chat is dropped`() {
        page("mindRead", ""","on":true""")
        page("mindRead", ""","characterId":"Theo.png","chatFile":null,"on":true""")
        assertNull(repository.mindRead.value)
    }
}
