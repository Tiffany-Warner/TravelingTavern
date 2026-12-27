package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.media.CardFile
import com.tiffles.travelingtavern.data.media.CardFileReader
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookAdd
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFile
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFileResult
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookImportFailure
import com.tiffles.travelingtavern.domain.model.lorebooks.MAX_LOREBOOK_BYTES
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class LorebookImportRepositoryImplTest {

    private val lease = LeaseStateStore()
    private val bridge = BridgeRepository(lease)
    private val client: BridgeClient = mockk(relaxed = true)
    private val files = FakeFiles()
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val repository = LorebookImportRepositoryImpl(bridge, client, lease, files, scope.backgroundScope)
    private val file = LorebookFile("Secret.json", ByteArray(FILE_PIECE_BYTES + 5) { it.toByte() }, entryCount = 3, isCardFormat = true)

    /** What the page answers to the add; null for no answer. */
    private var answer: String? = """"ok":true,"name":"Secret (2)""""

    /** Whether the page gets as far as sending it. */
    private var sends = true

    /** What the page answers when it is asked how the add ended; null for no answer. */
    private var outcomes = listOf<String?>(NOTHING)
    private var lastAdd = ""
    private val given = mutableListOf<Byte>()

    private companion object {
        const val HOME = "http://192.0.2.1:8000"
        const val NOTHING = """"ok":false,"error":"nothing""""
        const val RUNNING = """"ok":false,"error":"running""""
        const val THERE = """"ok":true,"name":"Secret (2)""""
    }

    private class FakeFiles : CardFileReader {
        var file: CardFile? = CardFile("Mine.json", null)
        var pieces = listOf<ByteArray>()
        var isRead = true

        override suspend fun describe(uri: String) = file

        override suspend fun read(uri: String, pieceSize: Int, onPiece: suspend (ByteArray) -> Boolean): Boolean {
            pieces.forEach { if (!onPiece(it)) return true }
            return isRead
        }
    }

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.i(any(), any()) } returns 0
        every { Log.w(any<String>(), any<String>()) } returns 0
        coEvery { client.startImport(any(), any()) } returns true
        coEvery { client.importPiece(any(), any(), any()) } answers { given += Base64.getDecoder().decode(thirdArg<String>()).toList(); true }
        coEvery { client.importLorebook(any(), any(), any()) } answers {
            lastAdd = firstArg()
            if (sends) post("lorebookAdding", lastAdd, """"name":"Secret (2)"""")
            answer?.let { post("lorebookResult", lastAdd, it) }
            true
        }
        coEvery { client.requestLorebookImportOutcome(any(), any(), any()) } answers {
            val next = outcomes.first()
            if (outcomes.size > 1) outcomes = outcomes.drop(1)
            next?.let { post("lorebookResult", firstArg(), it) }
            true
        }
        ready()
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun ready(server: String = HOME) = bridge.onRawMessage("""{"v":1,"type":"ready"}""", server)

    private fun post(type: String, id: String, body: String) = bridge.onRawMessage("""{"v":1,"type":"$type","requestId":"$id",$body}""")

    private fun TestScope.adding() = async { repository.add(file, "Secret") }

    private fun failed(failure: LorebookImportFailure) = LorebookAdd.Failed(failure)

    private fun assertSent(times: Int) = coVerify(exactly = times) { client.importLorebook(any(), any(), any()) }

    private fun assertNeverLooked() = coVerify(exactly = 0) { client.requestLorebookImportOutcome(any(), any(), any()) }

    @Test
    fun `reading checks the size while it reads, up to exactly 10 MB`() = scope.runTest {
        val start = """{"entries":{}"""
        val whole = (start + " ".repeat(MAX_LOREBOOK_BYTES.toInt() - start.length - 1) + "}").toByteArray()
        files.pieces = listOf(whole.copyOfRange(0, 1000), whole.copyOfRange(1000, whole.size))
        val read = repository.read("content://x") as LorebookFileResult.Read
        assertEquals("Mine.json", read.file.name)
        assertArrayEquals(whole, read.file.content)

        files.pieces += byteArrayOf(' '.code.toByte())
        assertEquals(LorebookFileResult.Failed(LorebookImportFailure.TooBig), repository.read("content://x"))
        files.file = CardFile("Mine.json", MAX_LOREBOOK_BYTES + 1)
        assertEquals(LorebookFileResult.Failed(LorebookImportFailure.TooBig), repository.read("content://x"))
    }

    @Test
    fun `a file that can't be opened or breaks off`() = scope.runTest {
        files.file = null
        assertEquals(LorebookFileResult.Failed(LorebookImportFailure.Unreadable), repository.read("content://x"))
        files.file = CardFile("Mine.json", 4)
        files.isRead = false
        assertEquals(LorebookFileResult.Failed(LorebookImportFailure.Unreadable), repository.read("content://x"))
        coVerify(exactly = 0) { client.startImport(any(), any()) }
    }

    @Test
    fun `the file goes over whole and in order, once, and the name is the one it was saved under`() = scope.runTest {
        assertEquals(LorebookAdd.Added("Secret (2)"), adding().await())
        assertArrayEquals(file.content, given.toByteArray())
        coVerify(exactly = 1) { client.importLorebook(any(), file, "Secret") }
        assertNeverLooked()
        verify(exactly = 0) { Log.i(any(), match { "Secret" in it }) }
    }

    @Test
    fun `SillyTavern didn't add it`() = scope.runTest {
        answer = """"ok":false,"error":"failed""""
        assertEquals(failed(LorebookImportFailure.NotAdded), adding().await())
        assertNeverLooked()
    }

    @Test
    fun `refused by the lease`() = scope.runTest {
        coEvery { client.startImport(any(), any()) } returns false
        assertEquals(LorebookAdd.Refused, adding().await())
        coEvery { client.startImport(any(), any()) } returns true
        coEvery { client.importLorebook(any(), any(), any()) } returns false
        assertEquals(LorebookAdd.Refused, adding().await())
        coVerify(exactly = 1) { client.cancelImport(any()) }
    }

    @Test
    fun `an unclear answer is settled by the list, never by sending it again`() = scope.runTest {
        answer = """"ok":false,"error":"unsure""""
        outcomes = listOf(THERE)
        assertEquals(LorebookAdd.Added("Secret (2)"), adding().await())
        coVerify(exactly = 1) { client.requestLorebookImportOutcome(any(), lastAdd, "Secret (2)") }
        assertSent(1)
    }

    @Test
    fun `no answer in 2 minutes, by what the list says then`() = scope.runTest {
        answer = null
        val expected = listOf(
            listOf(NOTHING) to failed(LorebookImportFailure.NothingAdded),
            listOf(NOTHING, THERE) to LorebookAdd.Added("Secret (2)"),
            listOf(RUNNING, THERE) to LorebookAdd.Added("Secret (2)"),
            listOf(RUNNING, NOTHING) to failed(LorebookImportFailure.NothingAdded),
            listOf(RUNNING) to failed(LorebookImportFailure.MaybeAdded),
            listOf(""""ok":false,"error":"unsure"""") to failed(LorebookImportFailure.MaybeAdded),
            listOf<String?>(null) to failed(LorebookImportFailure.MaybeAdded)
        )
        expected.forEachIndexed { index, (looks, result) ->
            outcomes = looks
            val adding = adding()
            advanceTimeBy(LorebookImportRepositoryImpl.ADD_LIMIT - 1.seconds)
            assertTrue(adding.isActive)
            assertEquals("$looks", result, adding.await())
            assertSent(index + 1)
        }
    }

    @Test
    fun `a file that never got as far as SillyTavern needs no look`() = scope.runTest {
        sends = false
        listOf(null, """"ok":false,"error":"incomplete"""").forEach {
            answer = it
            assertEquals(failed(LorebookImportFailure.NothingAdded), adding().await())
        }
        coEvery { client.importPiece(any(), any(), any()) } returns false
        assertEquals(failed(LorebookImportFailure.NothingAdded), adding().await())
        assertNeverLooked()
        assertSent(2)
    }

    @Test
    fun `a page that loads again and a takeover end the wait`() = scope.runTest {
        answer = null
        val reloaded = adding()
        bridge.onPageStarted()
        ready()
        assertEquals(failed(LorebookImportFailure.NothingAdded), reloaded.await())

        val takenOver = adding()
        lease.onPreCheckFailed(ParkReason.Held)
        assertEquals(failed(LorebookImportFailure.NothingAdded), takenOver.await())
        assertTrue(testScheduler.currentTime < LorebookImportRepositoryImpl.ADD_LIMIT.inWholeMilliseconds)
        assertSent(2)
    }

    @Test
    fun `another server's list says nothing about it`() = scope.runTest {
        answer = null
        val adding = adding()
        bridge.onPageStarted()
        ready("http://192.0.2.2:8000")
        assertEquals(failed(LorebookImportFailure.MaybeAdded), adding.await())
        assertNeverLooked()
    }

    @Test
    fun `cancelling before and after it was sent, and the next one waits for the look`() = scope.runTest {
        answer = null
        sends = false
        adding().cancelAndJoin()
        coVerify(exactly = 1) { client.cancelImport(lastAdd) }
        assertNeverLooked()

        sends = true
        adding().cancelAndJoin()
        answer = THERE
        val next = adding()
        assertTrue(next.isActive)
        assertEquals(LorebookAdd.Added("Secret (2)"), next.await())
        coVerify(exactly = 2) { client.requestLorebookImportOutcome(any(), any(), any()) }
        assertSent(3)
    }
}
