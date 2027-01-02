package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.pictures.OwnPicture
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureFailure
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureResult
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureWish
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class OwnPictureRepositoryImplTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val bridge = BridgeRepository(LeaseStateStore())
    private val client: BridgeClient = mockk(relaxed = true)
    private val logged = mutableListOf<String>()
    private val dispatcher = UnconfinedTestDispatcher()
    private val wish = OwnPictureWish("A secret baker", "ink", "a")

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } answers { logged += secondArg<String>(); 0 }
        every { Log.w(any(), any<String>()) } answers { logged += secondArg<String>(); 0 }
        coEvery { client.makeOwnPicture(any(), any()) } returns true
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun TestScope.repository() = OwnPictureRepositoryImpl(bridge, client, folder.root, backgroundScope)

    private suspend fun TestScope.resultOf(answer: String): OwnPictureResult {
        val result = async { repository().make("r", wish) }
        bridge.onRawMessage("""{"v":1,"type":"ownPicture","requestId":"other","ok":true,"pieces":1}""")
        assertFalse(result.isCompleted)
        bridge.onRawMessage("""{"v":1,"type":"ownPicture","requestId":"r",$answer}""")
        return result.await()
    }

    private fun why(result: OwnPictureResult) = (result as OwnPictureResult.NotMade).why

    @Test
    fun `the picture's pieces are joined in order, a lost piece is asked for again, and the page then frees it`() = runTest(dispatcher) {
        val asked = mutableListOf<Int>()
        coEvery { client.ownPicturePiece("r", any()) } answers {
            val index = secondArg<Int>()
            asked += index
            if (asked == listOf(0, 1)) null else Base64.getEncoder().encodeToString("piece$index;".toByteArray())
        }
        val result = resultOf(""""ok":true,"pieces":3""") as OwnPictureResult.Made
        assertArrayEquals("piece0;piece1;piece2;".toByteArray(), result.picture.bytes)
        assertEquals(listOf(0, 1, 1, 2), asked)
        coVerify(exactly = 1) { client.stopOwnPicture("r") }
    }

    @Test
    fun `when a piece never arrives the picture counts as lost, and the page frees it`() = runTest(dispatcher) {
        coEvery { client.ownPicturePiece("r", 0) } returns "YQ=="
        coEvery { client.ownPicturePiece("r", 1) } returns null
        assertEquals(OwnPictureFailure.Unknown(isLate = false), why(resultOf(""""ok":true,"pieces":2""")))
        coVerify(exactly = 3) { client.ownPicturePiece("r", 1) }
        coVerify(exactly = 1) { client.stopOwnPicture("r") }
    }

    @Test
    fun `each failure is told apart, and the service's words aren't logged`() = runTest(dispatcher) {
        mapOf(
            """"error":"making"""" to OwnPictureFailure.AlreadyMaking,
            """"error":"notAsked"""" to OwnPictureFailure.NotAsked,
            """"error":"notSetUp"""" to OwnPictureFailure.NotSetUp,
            """"error":"stopped"""" to OwnPictureFailure.Stopped,
            """"error":"unknown","isLate":true""" to OwnPictureFailure.Unknown(isLate = true),
            """"error":"refused","words":"secret words"""" to OwnPictureFailure.Refused("secret words", isMute = false),
            """"error":"refused","isMute":true""" to OwnPictureFailure.Refused(null, isMute = true),
            """"error":"failed"""" to OwnPictureFailure.NotBegun,
            """"error":"somethingNew"""" to OwnPictureFailure.NotBegun
        ).forEach { (answer, expected) -> assertEquals(expected, why(resultOf(""""ok":false,$answer"""))) }
        assertTrue(logged.toString(), logged.none { it.contains("secret") })
    }

    @Test
    fun `a refused request, a page restart and no answer each end as a failure`() = runTest(dispatcher) {
        val lost = async { repository().make("r", wish) }
        bridge.onRawMessage("""{"v":1,"type":"ready"}""")
        assertEquals(OwnPictureFailure.Unknown(isLate = false), why(lost.await()))
        val late = async { repository().make("r", wish) }
        advanceTimeBy(OwnPictureRepositoryImpl.LIMIT + 1.seconds)
        assertEquals(OwnPictureFailure.Unknown(isLate = true), why(late.await()))
        coEvery { client.makeOwnPicture(any(), any()) } returns false
        val refused = async { repository().make("r", wish) }
        advanceTimeBy(OwnPictureRepositoryImpl.LIMIT + 1.seconds)
        assertEquals(OwnPictureFailure.NotBegun, why(refused.await()))
    }

    @Test
    fun `an answer without the request's id is ignored`() = runTest(dispatcher) {
        val result = async { repository().make("r", wish) }
        bridge.onRawMessage("""{"v":1,"type":"ownPicture","ok":true,"pieces":1}""")
        assertFalse(result.isCompleted)
        result.cancelAndJoin()
    }

    @Test
    fun `cancelling stops the request in the page`() = runTest(dispatcher) {
        val job = launch { repository().make("r", wish) }
        job.cancelAndJoin()
        coVerify(exactly = 1) { client.stopOwnPicture("r") }
    }

    @Test
    fun `a taken picture is a new file each time, and only old ones go`() = runTest(dispatcher) {
        val repository = repository()
        val first = File(repository.asFile(OwnPicture(byteArrayOf(1, 2)))!!.removePrefix("file://"))
        assertArrayEquals(byteArrayOf(1, 2), first.readBytes())
        val old = File(first.parentFile, "old.jpg").apply { writeText("x"); setLastModified(System.currentTimeMillis() - 2.days.inWholeMilliseconds) }
        repository.asFile(OwnPicture(byteArrayOf(3)))
        assertTrue(first.exists())
        assertFalse(old.exists())
    }
}
