package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.chats.AppPrompt
import com.tiffles.travelingtavern.domain.model.chats.AppPromptChange
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.domain.model.chats.AppPrompts
import com.tiffles.travelingtavern.domain.model.chats.HowOften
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class AppPromptRepositoryImplTest {

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val repository = AppPromptRepositoryImpl(bridge, client)
    private var requestId = ""

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun page(type: String, body: String = "") = bridge.onRawMessage("""{"v":1,"type":"$type"$body}""")
    private fun answer(type: String, body: String) = page(type, ""","requestId":"$requestId",$body""")

    private fun all(every: Int = 3) = """"ok":true,"every":$every,"prompts":[""" +
        """{"id":"mindRead","text":"Mine","original":"M","isEdited":true},""" +
        """{"id":"stir","text":"S","original":"S"},{"id":"side","text":"T","original":"T"},{"id":"write","text":"W","original":"W"}]"""

    @Test
    fun `the Scene prompts are read once the page is ready`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { client.requestAppPrompts(any(), any()) } answers { requestId = firstArg(); true }
        val read = async { repository.prompts(AppPromptSet.Scene) }
        coVerify(exactly = 0) { client.requestAppPrompts(any(), any()) }
        page("ready")
        answer("appPrompts", all())
        val expected = listOf(
            AppPrompt(AppPromptKind.MindRead, "Mine", "M", isEdited = true, howOften = HowOften.EveryThird),
            AppPrompt(AppPromptKind.StirThingsUp, "S", "S"),
            AppPrompt(AppPromptKind.TheirSide, "T", "T"),
            AppPrompt(AppPromptKind.WriteForMe, "W", "W")
        )
        assertEquals(AppPrompts(expected), read.await().getOrThrow())
        assertFalse("Mine" in expected.toString())
    }

    @Test
    fun `reading the prompts fails after 10 seconds, on an error, or when a part is missing`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { client.requestAppPrompts(any(), any()) } answers { requestId = firstArg(); true }
        val early = async { repository.prompts(AppPromptSet.Scene) }
        advanceTimeBy(AppPromptRepositoryImpl.LOAD_LIMIT + 1.milliseconds)
        assertTrue(early.await().isFailure)
        page("ready")
        listOf(""""ok":false""", all(every = 7), """"ok":true,"every":2,"prompts":[]""").forEach { body ->
            val read = async { repository.prompts(AppPromptSet.Scene) }
            answer("appPrompts", body)
            assertTrue(body, read.await().isFailure)
        }
    }

    @Test
    fun `the voice prompts are read and saved as their own set, without How often`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { client.requestAppPrompts(any(), any()) } answers { requestId = firstArg(); true }
        coEvery { client.saveAppPrompt(any(), any(), any(), any(), any()) } answers { requestId = firstArg(); true }
        page("ready")
        val read = async { repository.prompts(AppPromptSet.Voice) }
        answer("appPrompts", """"ok":true,"every":null,"prompts":[{"id":"prompt","text":"Mine","original":"V","isEdited":true},{"id":"tonePrompt","text":"T","original":"T"}]""")
        val saved = listOf(AppPrompt(AppPromptKind.VoiceNote, "Mine", "V", isEdited = true), AppPrompt(AppPromptKind.Tone, "T", "T"))
        assertEquals(AppPrompts(saved), read.await().getOrThrow())
        coVerify { client.requestAppPrompts(any(), "voice") }
        val save = async { repository.savePrompt(AppPromptKind.VoiceNote, "x", null) }
        answer("appPromptResult", """"ok":true""")
        assertEquals(AppPromptChange.Saved, save.await())
        coVerify { client.saveAppPrompt(any(), "voice", "prompt", "x", null) }
    }

    @Test
    fun `the picture prompts are read and saved as their own set`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { client.requestAppPrompts(any(), any()) } answers { requestId = firstArg(); true }
        coEvery { client.saveAppPrompt(any(), any(), any(), any(), any()) } answers { requestId = firstArg(); true }
        page("ready")
        val read = async { repository.prompts(AppPromptSet.Pictures) }
        answer(
            "appPrompts",
            """"ok":true,"every":null,"prompts":[{"id":"selfie","text":"Mine","original":"S","isEdited":true},""" +
                """{"id":"scene","text":"C","original":"C"},{"id":"moment","text":"M","original":"M"}]"""
        )
        val expected = listOf(
            AppPrompt(AppPromptKind.Selfie, "Mine", "S", isEdited = true),
            AppPrompt(AppPromptKind.ScenePicture, "C", "C"),
            AppPrompt(AppPromptKind.Moment, "M", "M")
        )
        assertEquals(AppPrompts(expected), read.await().getOrThrow())
        coVerify { client.requestAppPrompts(any(), "pictures") }
        val save = async { repository.savePrompt(AppPromptKind.ScenePicture, "x", null) }
        answer("appPromptResult", """"ok":true""")
        assertEquals(AppPromptChange.Saved, save.await())
        coVerify { client.saveAppPrompt(any(), "pictures", "scene", "x", null) }
    }

    @Test
    fun `a prompt is saved exactly as written, and each answer is told apart`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { client.saveAppPrompt(any(), any(), any(), any(), any()) } answers { requestId = firstArg(); true }
        coEvery { client.resetAppPrompt(any(), any(), any()) } answers { requestId = firstArg(); true }
        val written = " > \"Hi\"\n"

        val save = async { repository.savePrompt(AppPromptKind.MindRead, written, HowOften.EveryReply) }
        answer("appPromptResult", """"ok":true""")
        assertEquals(AppPromptChange.Saved, save.await())
        coVerify { client.saveAppPrompt(any(), "scene", "mindRead", written, 1) }

        val newer = async { repository.savePrompt(AppPromptKind.StirThingsUp, "x", null) }
        answer("appPromptResult", """"error":"newer","ok":false""")
        assertEquals(AppPromptChange.Newer, newer.await())
        coVerify { client.saveAppPrompt(any(), "scene", "stir", "x", null) }

        val reset = async { repository.resetPrompt(AppPromptKind.TheirSide) }
        answer("appPromptResult", """"error":"failed","ok":false""")
        assertEquals(AppPromptChange.Failed, reset.await())
        coVerify { client.resetAppPrompt(any(), "scene", "side") }
    }

    @Test
    fun `a save fails when no answer comes in time or the page restarts`() =
        runTest(UnconfinedTestDispatcher()) {
            coEvery { client.saveAppPrompt(any(), any(), any(), any(), any()) } answers { requestId = firstArg(); true }
            val slow = async { repository.savePrompt(AppPromptKind.TheirSide, "x", null) }
            advanceTimeBy(AppPromptRepositoryImpl.SAVE_LIMIT - 1.milliseconds)
            runCurrent()
            assertFalse(slow.isCompleted)
            advanceTimeBy(2.milliseconds)
            assertEquals(AppPromptChange.Failed, slow.await())
            val late = requestId

            val next = async { repository.savePrompt(AppPromptKind.TheirSide, "y", null) }
            page("appPromptResult", ""","requestId":"$late","ok":true""")
            assertFalse("a late answer is dropped", next.isCompleted)
            page("ready")
            assertEquals(AppPromptChange.Failed, next.await())
        }

    @Test
    fun `Real time's prompts are read, saved and reset as their own set`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { client.requestAppPrompts(any(), any()) } answers { requestId = firstArg(); true }
        coEvery { client.saveAppPrompt(any(), any(), any(), any(), any()) } answers { requestId = firstArg(); true }
        coEvery { client.resetAppPrompt(any(), any(), any()) } answers { requestId = firstArg(); true }
        page("ready")
        val time = """{"id":"time","text":"T","original":"T"}"""
        val read = async { repository.prompts(AppPromptSet.RealTime) }
        coVerify { client.requestAppPrompts(any(), "realTime") }
        answer("appPrompts", """"ok":true,"isNewer":true,"every":null,"prompts":[$time,{"id":"away","text":"Mine","original":"A","isEdited":true}]""")
        val expected = listOf(AppPrompt(AppPromptKind.KnowsTheTime, "T", "T"), AppPrompt(AppPromptKind.TimeAway, "Mine", "A", isEdited = true))
        assertEquals(AppPrompts(expected, isNewer = true), read.await().getOrThrow())

        val half = async { repository.prompts(AppPromptSet.RealTime) }
        answer("appPrompts", """"ok":true,"prompts":[$time]""")
        assertTrue(half.await().isFailure)

        val save = async { repository.savePrompt(AppPromptKind.KnowsTheTime, " x\n", null) }
        answer("appPromptResult", """"ok":true""")
        assertEquals(AppPromptChange.Saved, save.await())
        coVerify { client.saveAppPrompt(any(), "realTime", "time", " x\n", null) }
        val reset = async { repository.resetPrompt(AppPromptKind.TimeAway) }
        answer("appPromptResult", """"ok":true""")
        assertEquals(AppPromptChange.Saved, reset.await())
        coVerify { client.resetAppPrompt(any(), "realTime", "away") }
    }
}
