package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.OSAKA
import com.tiffles.travelingtavern.domain.model.characters.RealTime
import com.tiffles.travelingtavern.domain.model.characters.RealTimeChange
import io.mockk.coEvery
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
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class RealTimeRepositoryImplTest {

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val repository = RealTimeRepositoryImpl(bridge, client)
    private var requestId = ""
    private val sent = mutableListOf<String>()
    private val fresh = mutableListOf<Boolean>()

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        coEvery { client.requestRealTime(any(), "Haru.png", any()) } answers { requestId = firstArg(); fresh += thirdArg<Boolean>(); true }
        coEvery { client.setRealTime(any(), "Haru.png", any()) } answers {
            requestId = firstArg()
            sent += thirdArg<JsonObject>().toString()
            true
        }
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun page(type: String, body: String = "") = bridge.onRawMessage("""{"v":1,"type":"$type"$body}""")
    private fun answer(type: String, id: String, body: String, character: String = "Haru.png") =
        page(type, ""","requestId":"$id","characterId":"$character",$body""")

    @Test
    fun `reads what the card has`() = runTest(UnconfinedTestDispatcher()) {
        page("ready")
        listOf(
            """"ok":true""" to RealTime(),
            """"ok":true,"isNewer":false,"on":true,"zone":"Asia/Tokyo","city":"Osaka","away":false,"about":"A baker"""" to
                RealTime(isOn = true, noticesAway = false, zone = "Asia/Tokyo", city = "Osaka", about = "A baker"),
            """"ok":true,"on":true,"zone":null,"city":null,"away":true""" to RealTime(isOn = true),
            """"ok":true,"isNewer":true,"on":true""" to RealTime(isOn = false, isNewer = true)
        ).forEach { (body, expected) ->
            val read = async { repository.read("Haru.png") }
            answer("realTime", "another", """"ok":true""")
            answer("realTime", requestId, """"ok":true""", character = "Mara.png")
            assertFalse(read.isCompleted)
            answer("realTime", requestId, body)
            assertEquals(expected, read.await().getOrThrow())
        }
        val current = async { repository.current("Haru.png") }
        answer("realTime", requestId, """"ok":true,"on":true""")
        assertEquals(RealTime(isOn = true), current.await().getOrThrow())
        assertEquals("only the last from the page's own copy", listOf(true, true, true, true, false), fresh)
    }

    @Test
    fun `not read, no answer in 10 seconds, or no page in that time`() = runTest(UnconfinedTestDispatcher()) {
        val noPage = async { repository.read("Haru.png") }
        advanceTimeBy(RealTimeRepositoryImpl.READ_LIMIT - 1.milliseconds)
        runCurrent()
        assertFalse(noPage.isCompleted)
        advanceTimeBy(2.milliseconds)
        assertTrue(noPage.await().isFailure)
        assertEquals("", requestId)

        page("ready")
        val failed = async { repository.read("Haru.png") }
        answer("realTime", requestId, """"ok":false""")
        assertTrue(failed.await().isFailure)

        val silent = async { repository.read("Haru.png") }
        advanceTimeBy(RealTimeRepositoryImpl.READ_LIMIT + 1.milliseconds)
        assertTrue(silent.await().isFailure)
    }

    @Test
    fun `saves only what changed, and tells the answers apart`() = runTest(UnconfinedTestDispatcher()) {
        listOf(
            """"ok":true""" to RealTimeChange.Saved,
            """"ok":false,"error":"busy"""" to RealTimeChange.Busy,
            """"ok":false,"error":"newer"""" to RealTimeChange.Newer,
            """"ok":false,"error":"failed"""" to RealTimeChange.Failed,
            """"ok":false,"error":"notFound"""" to RealTimeChange.Failed
        ).forEach { (body, expected) ->
            val change = async { repository.setOn("Haru.png", true) }
            answer("realTimeResult", "another", """"ok":true""")
            answer("realTimeResult", requestId, """"ok":true""", character = "Mara.png")
            assertFalse(change.isCompleted)
            answer("realTimeResult", requestId, body)
            assertEquals(expected, change.await())
        }
        val away = async { repository.setNoticesAway("Haru.png", false) }
        answer("realTimeResult", requestId, """"ok":true""")
        assertEquals(RealTimeChange.Saved, away.await())
        for (city in listOf(OSAKA, null)) {
            val home = async { repository.setHome("Haru.png", city) }
            answer("realTimeResult", requestId, """"ok":true""")
            assertEquals(RealTimeChange.Saved, home.await())
        }
        val expected = listOf("""{"on":true}""", """{"away":false}""", """{"zone":"Asia/Tokyo","city":"Osaka"}""", """{"zone":null,"city":null}""")
        assertEquals(expected, sent.distinct())
    }

    @Test
    fun `without an answer it fails at 15 seconds, and a late one doesn't count for the next`() = runTest(UnconfinedTestDispatcher()) {
        val change = async { repository.setOn("Haru.png", true) }
        val late = requestId
        advanceTimeBy(RealTimeRepositoryImpl.SAVE_LIMIT - 1.milliseconds)
        runCurrent()
        assertFalse(change.isCompleted)
        advanceTimeBy(2.milliseconds)
        assertEquals(RealTimeChange.Failed, change.await())

        val next = async { repository.setOn("Haru.png", false) }
        answer("realTimeResult", late, """"ok":true""")
        assertFalse(next.isCompleted)
        answer("realTimeResult", requestId, """"ok":true""")
        assertEquals(RealTimeChange.Saved, next.await())
    }

    @Test
    fun `a page that starts again, or a lease that refuses, ends the wait at once`() = runTest(UnconfinedTestDispatcher()) {
        val change = async { repository.setOn("Haru.png", true) }
        page("ready")
        assertEquals(RealTimeChange.Failed, change.await())

        coEvery { client.setRealTime(any(), any(), any()) } returns false
        assertEquals(RealTimeChange.Failed, repository.setOn("Haru.png", true))
        coEvery { client.requestRealTime(any(), any(), any()) } returns false
        assertTrue(repository.read("Haru.png").isFailure)
    }
}
