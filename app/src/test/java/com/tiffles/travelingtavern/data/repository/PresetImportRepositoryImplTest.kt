package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.media.CardFile
import com.tiffles.travelingtavern.data.media.CardFileReader
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.presets.MAX_PRESET_BYTES
import com.tiffles.travelingtavern.domain.model.presets.PresetAdd
import com.tiffles.travelingtavern.domain.model.presets.PresetFile
import com.tiffles.travelingtavern.domain.model.presets.PresetFileResult
import com.tiffles.travelingtavern.domain.model.presets.PresetImportFailure
import com.tiffles.travelingtavern.domain.model.presets.PresetRules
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
class PresetImportRepositoryImplTest {

    private val lease = LeaseStateStore()
    private val bridge = BridgeRepository(lease)
    private val client: BridgeClient = mockk(relaxed = true)
    private val files = FakeFiles()
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val repository = PresetImportRepositoryImpl(bridge, client, lease, files, scope.backgroundScope)
    private val file = PresetFile("Secret.json", ByteArray(FILE_PIECE_BYTES + 5) { it.toByte() }, PresetRules())

    /** What the page answers to the add; null for no answer. */
    private var answer: String? = """"ok":true,"name":"Secret""""

    /** Whether the page gets as far as saving. */
    private var saves = true

    /** What the page answers when it is asked how the add ended; null for no answer. */
    private var outcomes = listOf<String?>(NOTHING)
    private var lastAdd = ""
    private val given = mutableListOf<Byte>()
    private val outcomeRules = mutableListOf<Boolean>()

    private companion object {
        const val HOME = "http://192.0.2.1:8000"
        const val NOTHING = """"ok":false,"error":"nothing""""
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
        coEvery { client.addPreset(any(), any(), any(), any()) } answers {
            lastAdd = firstArg()
            if (saves) post("presetAdding", lastAdd, """"name":"Secret","names":["Default"]""")
            answer?.let { post("presetResult", lastAdd, it) }
            true
        }
        coEvery { client.requestAddOutcome(any(), any(), any(), any()) } answers {
            outcomeRules += arg<Boolean>(3)
            val next = outcomes.first()
            if (outcomes.size > 1) outcomes = outcomes.drop(1)
            next?.let { post("presetResult", firstArg(), it) }
            true
        }
        ready()
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun ready(server: String = HOME) = bridge.onRawMessage("""{"v":1,"type":"ready"}""", server)

    private fun post(type: String, id: String, body: String) = bridge.onRawMessage("""{"v":1,"type":"$type","requestId":"$id",$body}""")

    private fun TestScope.adding(useRules: Boolean = false) = async { repository.add(file, "Secret", useRules) }

    private fun failed(failure: PresetImportFailure) = PresetAdd.Failed(failure)

    private fun assertAddedOnce() = coVerify(exactly = 1) { client.addPreset(any(), any(), any(), any()) }

    @Test
    fun `reading checks the size while it reads, up to exactly 10 MB`() = scope.runTest {
        val start = """{"prompts":[]"""
        val whole = (start + " ".repeat(MAX_PRESET_BYTES.toInt() - start.length - 1) + "}").toByteArray()
        assertEquals(MAX_PRESET_BYTES, whole.size.toLong())
        files.pieces = listOf(whole.copyOfRange(0, 1000), whole.copyOfRange(1000, whole.size))
        val read = repository.read("content://x") as PresetFileResult.Read
        assertEquals("Mine.json", read.file.fileName)
        assertArrayEquals(whole, read.file.content)

        files.pieces += byteArrayOf(' '.code.toByte())
        assertEquals(PresetFileResult.Failed(PresetImportFailure.TooBig), repository.read("content://x"))
    }

    @Test
    fun `a file that is too big, can't be opened or breaks off isn't read`() = scope.runTest {
        files.file = CardFile("Mine.json", MAX_PRESET_BYTES + 1)
        assertEquals(PresetFileResult.Failed(PresetImportFailure.TooBig), repository.read("content://x"))
        files.file = null
        assertEquals(PresetFileResult.Failed(PresetImportFailure.Unreadable), repository.read("content://x"))
        files.file = CardFile("Mine.json", 4)
        files.isRead = false
        assertEquals(PresetFileResult.Failed(PresetImportFailure.Unreadable), repository.read("content://x"))
        coVerify(exactly = 0) { client.startImport(any(), any()) }
    }

    @Test
    fun `the file is sent once, in order and unchanged, with its name and the text rules switch`() = scope.runTest {
        assertEquals(PresetAdd.Added("Secret"), adding(useRules = true).await())
        assertArrayEquals(file.content, given.toByteArray())
        coVerify(exactly = 1) { client.addPreset(any(), file.content.size.toLong(), "Secret", true) }
        coVerify(exactly = 0) { client.requestAddOutcome(any(), any(), any(), any()) }
        verify(exactly = 0) { Log.i(any(), match { "Secret" in it }) }
    }

    @Test
    fun `each refusal by SillyTavern has its own failure`() = scope.runTest {
        mapOf(
            "notPreset" to PresetImportFailure.NotAPreset,
            "busy" to PresetImportFailure.Generating,
            "incomplete" to PresetImportFailure.NotAdded,
            "failed" to PresetImportFailure.NotAdded
        ).forEach { (error, failure) ->
            answer = """"ok":false,"error":"$error""""
            assertEquals(error, failed(failure), adding().await())
        }
        coVerify(exactly = 0) { client.requestAddOutcome(any(), any(), any(), any()) }
    }

    @Test
    fun `an import refused by the lease sends nothing more`() = scope.runTest {
        coEvery { client.startImport(any(), any()) } returns false
        assertEquals(PresetAdd.Refused, adding().await())
        coEvery { client.startImport(any(), any()) } returns true
        coEvery { client.addPreset(any(), any(), any(), any()) } returns false
        assertEquals(PresetAdd.Refused, adding().await())
        coVerify(exactly = 1) { client.cancelImport(any()) }
    }

    @Test
    fun `after an unclear answer the list of presets decides, and the file isn't sent again`() = scope.runTest {
        answer = """"ok":false,"error":"unsure""""
        outcomes = listOf(""""ok":true,"name":"Secret (2)"""")
        assertEquals(PresetAdd.Added("Secret (2)"), adding(useRules = true).await())
        assertEquals(listOf(true), outcomeRules)
        assertAddedOnce()
    }

    @Test
    fun `after 2 minutes without an answer the list of presets decides`() = scope.runTest {
        answer = null
        val expected = listOf(
            listOf(NOTHING) to failed(PresetImportFailure.NothingAdded),
            listOf(NOTHING, """"ok":true,"name":"Secret"""") to PresetAdd.Added("Secret"),
            listOf(""""ok":false,"error":"unsure"""") to failed(PresetImportFailure.MaybeAdded),
            listOf<String?>(null) to failed(PresetImportFailure.MaybeAdded)
        )
        expected.forEachIndexed { index, (looks, result) ->
            outcomes = looks
            val adding = adding()
            advanceTimeBy(PresetImportRepositoryImpl.ADD_LIMIT - 1.seconds)
            assertTrue(adding.isActive)
            assertEquals(result, adding.await())
            coVerify(exactly = index + 1) { client.addPreset(any(), any(), any(), any()) }
        }
    }

    @Test
    fun `when the file never reached SillyTavern, the import failed without checking the list`() = scope.runTest {
        answer = null
        saves = false
        assertEquals(failed(PresetImportFailure.NothingAdded), adding().await())
        coVerify(exactly = 0) { client.requestAddOutcome(any(), any(), any(), any()) }
    }

    @Test
    fun `a page reload or a takeover ends the wait at once`() = scope.runTest {
        answer = null
        val reloaded = adding()
        bridge.onPageStarted()
        ready()
        assertEquals(failed(PresetImportFailure.NothingAdded), reloaded.await())

        val takenOver = adding()
        lease.onPreCheckFailed(ParkReason.Held)
        assertEquals(failed(PresetImportFailure.NothingAdded), takenOver.await())
        assertTrue(testScheduler.currentTime < PresetImportRepositoryImpl.ADD_LIMIT.inWholeMilliseconds)
        coVerify(exactly = 2) { client.addPreset(any(), any(), any(), any()) }
    }

    @Test
    fun `when the server changed meanwhile its list isn't checked, and the preset may have been added`() = scope.runTest {
        answer = null
        val adding = adding()
        bridge.onPageStarted()
        ready("http://192.0.2.2:8000")
        assertEquals(failed(PresetImportFailure.MaybeAdded), adding.await())
        coVerify(exactly = 0) { client.requestAddOutcome(any(), any(), any(), any()) }
    }

    @Test
    fun `cancelling checks the list quietly and leaves the text rules off, and the next import waits for that`() = scope.runTest {
        answer = null
        val adding = adding(useRules = true)
        adding.cancelAndJoin()
        coVerify(exactly = 1) { client.cancelImport(lastAdd) }
        answer = """"ok":true,"name":"Next""""
        val next = adding()
        assertTrue(next.isActive)
        assertEquals(PresetAdd.Added("Next"), next.await())
        assertEquals(listOf(false, false), outcomeRules)
    }
}
