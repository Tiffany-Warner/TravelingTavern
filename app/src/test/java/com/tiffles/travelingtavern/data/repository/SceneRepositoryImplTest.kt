package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.chats.ChatMindRead
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.HowOften
import com.tiffles.travelingtavern.domain.model.chats.MindReadChange
import com.tiffles.travelingtavern.domain.model.chats.ScenePrompt
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptChange
import com.tiffles.travelingtavern.domain.model.chats.ScenePromptKind
import com.tiffles.travelingtavern.domain.model.chats.ScenePrompts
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
import org.junit.Assert.assertTrue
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
    fun `saved, busy, failed and another chat`() = runTest(UnconfinedTestDispatcher()) {
        listOf(
            """"ok":true""" to MindReadChange.Saved,
            """"ok":false,"error":"busy"""" to MindReadChange.Busy,
            """"ok":false,"error":"failed"""" to MindReadChange.Failed,
            """"ok":false,"error":"notFound"""" to MindReadChange.Failed
        ).forEach { (body, expected) ->
            val change = async { repository.setMindRead(chat, true) }
            result("another", """"ok":true""")
            assertFalse(change.isCompleted)
            result(requestId, body)
            assertEquals(expected, change.await())
        }
        coVerify(exactly = 4) { client.setMindRead(any(), "Theo.png", "Theo - 1", true) }
    }

    @Test
    fun `without an answer it fails at 60 seconds, and a late one is dropped`() = runTest(UnconfinedTestDispatcher()) {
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
    fun `the state is the open chat's only, and goes with it`() {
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

    private fun answer(type: String, body: String) = page(type, ""","requestId":"$requestId",$body""")

    private fun all(every: Int = 3) = """"ok":true,"every":$every,"prompts":[""" +
        """{"id":"mindRead","text":"Mine","original":"M","isEdited":true},""" +
        """{"id":"stir","text":"S","original":"S"},{"id":"side","text":"T","original":"T"}]"""

    @Test
    fun `the prompts, once the page is ready`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { client.requestScenePrompts(any()) } answers { requestId = firstArg(); true }
        val read = async { repository.prompts() }
        coVerify(exactly = 0) { client.requestScenePrompts(any()) }
        page("ready")
        answer("scenePrompts", all())
        val expected = listOf(
            ScenePrompt(ScenePromptKind.MindRead, "Mine", "M", isEdited = true, howOften = HowOften.EveryThird),
            ScenePrompt(ScenePromptKind.StirThingsUp, "S", "S"),
            ScenePrompt(ScenePromptKind.TheirSide, "T", "T")
        )
        assertEquals(ScenePrompts(expected), read.await().getOrThrow())
        assertFalse("Mine" in expected.toString())
    }

    @Test
    fun `no prompts after 10 seconds, a failure or an answer with a part missing`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { client.requestScenePrompts(any()) } answers { requestId = firstArg(); true }
        val early = async { repository.prompts() }
        advanceTimeBy(SceneRepositoryImpl.LOAD_LIMIT + 1.milliseconds)
        assertTrue(early.await().isFailure)
        page("ready")
        listOf(""""ok":false""", all(every = 7), """"ok":true,"every":2,"prompts":[]""").forEach { body ->
            val read = async { repository.prompts() }
            answer("scenePrompts", body)
            assertTrue(body, read.await().isFailure)
        }
    }

    @Test
    fun `a prompt is sent as written, and its answer read`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { client.saveScenePrompt(any(), any(), any(), any()) } answers { requestId = firstArg(); true }
        coEvery { client.resetScenePrompt(any(), any()) } answers { requestId = firstArg(); true }
        val written = " > \"Hi\"\n"

        val save = async { repository.savePrompt(ScenePromptKind.MindRead, written, HowOften.EveryReply) }
        answer("scenePromptResult", """"ok":true""")
        assertEquals(ScenePromptChange.Saved, save.await())
        coVerify { client.saveScenePrompt(any(), "mindRead", written, 1) }

        val newer = async { repository.savePrompt(ScenePromptKind.StirThingsUp, "x", null) }
        answer("scenePromptResult", """"error":"newer","ok":false""")
        assertEquals(ScenePromptChange.Newer, newer.await())
        coVerify { client.saveScenePrompt(any(), "stir", "x", null) }

        val reset = async { repository.resetPrompt(ScenePromptKind.TheirSide) }
        answer("scenePromptResult", """"error":"failed","ok":false""")
        assertEquals(ScenePromptChange.Failed, reset.await())
        coVerify { client.resetScenePrompt(any(), "side") }
    }

    @Test
    fun `a save without an answer fails after the page's own limit, and a page that starts again ends it`() =
        runTest(UnconfinedTestDispatcher()) {
            coEvery { client.saveScenePrompt(any(), any(), any(), any()) } answers { requestId = firstArg(); true }
            val slow = async { repository.savePrompt(ScenePromptKind.TheirSide, "x", null) }
            advanceTimeBy(SceneRepositoryImpl.PROMPT_SAVE_LIMIT - 1.milliseconds)
            runCurrent()
            assertFalse(slow.isCompleted)
            advanceTimeBy(2.milliseconds)
            assertEquals(ScenePromptChange.Failed, slow.await())
            val late = requestId

            val next = async { repository.savePrompt(ScenePromptKind.TheirSide, "y", null) }
            page("scenePromptResult", ""","requestId":"$late","ok":true""")
            assertFalse("a late answer is dropped", next.isCompleted)
            page("ready")
            assertEquals(ScenePromptChange.Failed, next.await())
        }

    @Test
    fun `a state that names no chat is dropped`() {
        page("mindRead", ""","on":true""")
        page("mindRead", ""","characterId":"Theo.png","chatFile":null,"on":true""")
        assertNull(repository.mindRead.value)
    }
}
