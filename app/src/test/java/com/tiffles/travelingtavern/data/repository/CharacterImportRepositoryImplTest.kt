package com.tiffles.travelingtavern.data.repository

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.BridgeClient
import com.tiffles.travelingtavern.data.bridge.BridgeRepository
import com.tiffles.travelingtavern.data.media.CardFile
import com.tiffles.travelingtavern.data.media.CardFileReader
import com.tiffles.travelingtavern.data.media.CharxPictures
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardFileRules
import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardImportFailure
import com.tiffles.travelingtavern.domain.model.characters.cardimport.CardImportResult
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class CharacterImportRepositoryImplTest {

    private val lease = LeaseStateStore()
    private val bridge = BridgeRepository(lease)
    private val client: BridgeClient = mockk(relaxed = true)
    private val files = FakeFiles()
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val repository = CharacterImportRepositoryImpl(bridge, client, lease, files, { pictures }, scope.backgroundScope)

    /** The folder of the expression pictures in the picked card; null for none. */
    private var pictures: CharxPictures = CharxPictures.None

    /** The characters on the server; null while they can't be read. */
    private var characters: List<String>? = listOf("Ash.png")

    /** What the page answers to the send; null for no answer. */
    private var answer: String? = """"ok":true,"avatar":"Wren.png""""
    private var lastSent = ""
    private val given = mutableListOf<String>()
    private val finished = mutableListOf<List<String>>()

    private companion object {
        const val HOME = "http://192.0.2.1:8000"
        const val OTHER = "http://192.0.2.2:8000"
    }

    private class FakeFiles : CardFileReader {
        var file: CardFile? = CardFile("Wren.png", 4)
        var pieces = listOf(byteArrayOf(1, 2, 3), byteArrayOf(4))
        var isRead = true

        /** When set, reading waits for it after the first piece. */
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun describe(uri: String) = file

        override suspend fun read(uri: String, pieceSize: Int, onPiece: suspend (ByteArray) -> Boolean): Boolean {
            pieces.forEach { piece ->
                if (!onPiece(piece)) return true
                gate?.await()
            }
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
        coEvery { client.importPiece(any(), any(), any()) } answers { given += thirdArg<String>(); true }
        coEvery { client.sendImport(any(), any()) } answers {
            lastSent = firstArg()
            answer?.let { post("importResult", lastSent, it) }
            true
        }
        coEvery { client.requestCharacterIds(any()) } answers {
            val ids = characters?.joinToString(",") { "\"$it\"" }
            post("characterIds", firstArg(), if (ids == null) """"ok":false""" else """"ok":true,"ids":[$ids]""")
            true
        }
        coEvery { client.finishImport(any(), any(), any()) } answers {
            finished += secondArg<List<String>>()
            post("importResult", firstArg(), """"ok":true""")
            true
        }
        ready()
    }

    @After
    fun tearDown() = unmockkStatic(Log::class)

    private fun ready(server: String? = HOME) = bridge.onRawMessage("""{"v":1,"type":"ready"}""", server)

    private fun switchTo(server: String?) {
        bridge.onPageStarted()
        ready(server)
    }

    private fun post(type: String, id: String, body: String) = bridge.onRawMessage("""{"v":1,"type":"$type","requestId":"$id",$body}""")

    private fun TestScope.importing() = async { repository.importCard("content://card", replaceExpressions = false) }

    private fun failed(failure: CardImportFailure) = CardImportResult.Failed(failure)

    private fun sends(times: Int) = coVerify(exactly = times) { client.sendImport(any(), any()) }

    @Test
    fun `the file goes over in order and unchanged, and is sent once`() = scope.runTest {
        assertEquals(CardImportResult.Imported("Wren.png"), importing().await())
        assertEquals(listOf<Byte>(1, 2, 3, 4), given.flatMap { Base64.getDecoder().decode(it).toList() })
        coVerify(exactly = 1) { client.startImport("ci1", "png") }
        coVerify(exactly = 1) { client.sendImport("ci1", 4) }
        assertEquals(emptyList<List<String>>(), finished)
    }

    @Test
    fun `a file of the wrong kind, too big or unreadable never reaches the page`() = scope.runTest {
        files.file = CardFile("Wren.jpg", 4)
        assertEquals(failed(CardImportFailure.WrongType), importing().await())
        files.file = CardFile("Wren.png", CardFileRules.MAX_BYTES + 1)
        assertEquals(failed(CardImportFailure.TooBig), importing().await())
        files.file = null
        assertEquals(failed(CardImportFailure.Unreadable), importing().await())
        coVerify(exactly = 0) { client.startImport(any(), any()) }
    }

    @Test
    fun `a card of exactly 50 MB is accepted and a larger one refused, even when the size wasn't known before`() = scope.runTest {
        val half = ByteArray((CardFileRules.MAX_BYTES / 2).toInt())
        files.file = CardFile("Wren.png", CardFileRules.MAX_BYTES)
        files.pieces = listOf(half, half)
        assertEquals(CardImportResult.Imported("Wren.png"), importing().await())
        given.clear()
        files.file = CardFile("Wren.png", null)
        files.pieces = listOf(half, half, ByteArray(1))
        assertEquals(failed(CardImportFailure.TooBig), importing().await())
        given.clear()
        sends(1)
        coVerify(exactly = 1) { client.cancelImport(any()) }
    }

    @Test
    fun `a file that breaks off isn't sent`() = scope.runTest {
        files.isRead = false
        assertEquals(failed(CardImportFailure.Unreadable), importing().await())
        sends(0)
        coVerify(exactly = 1) { client.cancelImport("ci1") }
    }

    @Test
    fun `each answer SillyTavern can give has its own result`() = scope.runTest {
        answer = """"ok":false,"error":"noCharacter""""
        assertEquals(failed(CardImportFailure.NoCharacter), importing().await())
        answer = """"ok":false,"error":"busy""""
        assertEquals(failed(CardImportFailure.ReplyRunning), importing().await())
        answer = """"ok":false,"error":"incomplete""""
        assertEquals(failed(CardImportFailure.NothingAdded), importing().await())
        sends(3)
    }

    /** No answer, and the characters are [after] afterwards. */
    private suspend fun TestScope.unanswered(after: List<String>?): CardImportResult {
        characters = listOf("Ash.png")
        answer = null
        val import = importing()
        advanceTimeBy(1.seconds)
        characters = after
        advanceTimeBy(CharacterImportRepositoryImpl.IMPORT_LIMIT - 2.seconds)
        assertFalse(import.isCompleted)
        advanceTimeBy(20.seconds)
        assertTrue(import.isCompleted)
        return import.await()
    }

    @Test
    fun `without an answer, the list of characters tells whether the card was added, and it isn't sent again`() = scope.runTest {
        assertEquals(failed(CardImportFailure.NothingAdded), unanswered(listOf("Ash.png")))
        assertEquals(emptyList<List<String>>(), finished)
        assertEquals(CardImportResult.Imported("Wren.png"), unanswered(listOf("Ash.png", "Wren.png")))
        assertEquals(listOf("Wren.png"), finished.last())
        assertEquals(failed(CardImportFailure.MaybeAdded), unanswered(listOf("Ash.png", "Wren.png", "Finn.png")))
        assertEquals(listOf("Wren.png", "Finn.png"), finished.last())
        assertEquals(failed(CardImportFailure.MaybeAdded), unanswered(null))
        sends(4)
    }

    @Test
    fun `without an answer and without an earlier list, the import may have been added`() = scope.runTest {
        characters = null
        answer = """"ok":false,"error":"noAnswer""""
        val import = importing()
        characters = listOf("Ash.png", "Wren.png")
        advanceTimeBy(10.seconds)
        assertEquals(failed(CardImportFailure.MaybeAdded), import.await())
    }

    @Test
    fun `when the page reloads after the card was sent, the list is checked once the page is back`() = scope.runTest {
        answer = null
        val import = importing()
        characters = listOf("Ash.png", "Wren.png")
        bridge.onPageStarted()
        advanceTimeBy(20.seconds)
        assertFalse(import.isCompleted)
        ready()
        assertEquals(CardImportResult.Imported("Wren.png"), import.await())
        sends(1)
    }

    @Test
    fun `a character that lands late is still found`() = scope.runTest {
        answer = """"ok":false,"error":"noAnswer""""
        val import = importing()
        advanceTimeBy(5.seconds)
        assertFalse(import.isCompleted)
        characters = listOf("Ash.png", "Wren.png")
        advanceTimeBy(10.seconds)
        assertEquals(CardImportResult.Imported("Wren.png"), import.await())
        sends(1)
    }

    @Test
    fun `for a large card the list is checked a third time`() = scope.runTest {
        answer = """"ok":false,"error":"noAnswer""""
        files.pieces = listOf(ByteArray(11 * 1024 * 1024))
        val import = importing()
        advanceTimeBy(20.seconds)
        assertFalse(import.isCompleted)
        characters = listOf("Ash.png", "Wren.png")
        advanceTimeBy(15.seconds)
        assertEquals(CardImportResult.Imported("Wren.png"), import.await())
    }

    private fun holds(server: String = HOME) = bridge.onRawMessage(
        """{"v":1,"type":"leaseState","state":"holder","reason":null,"pageId":"t1.l1","epoch":1,""" +
            """"busy":false,"connected":true,"origin":"$server"}"""
    )

    /** The file was sent, then the page stopped working because of [reason]; the character is there. */
    private suspend fun TestScope.lost(reason: ParkReason): CardImportResult {
        holds()
        answer = null
        val import = importing()
        characters = null
        bridge.onRawMessage("""{"v":1,"type":"importResult","requestId":"ci1","ok":false,"error":"noAnswer"}""")
        lease.onPreCheckFailed(reason)
        advanceTimeBy(3.seconds)
        characters = listOf("Ash.png", "Wren.png")
        return import.await()
    }

    private suspend fun TestScope.readiedOnceBackFrom(reason: ParkReason) {
        assertEquals(failed(CardImportFailure.MaybeAdded), lost(reason))
        advanceTimeBy(15.minutes)
        assertEquals(emptyList<List<String>>(), finished)
        holds()
        advanceTimeBy(1.seconds)
        assertEquals(listOf(listOf("Wren.png")), finished)
        coVerify(exactly = 1) { client.finishImport(any(), any(), late = true) }
        sends(1)
    }

    @Test
    fun `a character that was added during a takeover is finished once this phone has SillyTavern again`() = scope.runTest { readiedOnceBackFrom(ParkReason.Held) }

    @Test
    fun `a character that was added while the server was unreachable is finished once it is back`() = scope.runTest { readiedOnceBackFrom(ParkReason.Unreadable) }

    @Test
    fun `a lost import isn't settled on another server`() = scope.runTest {
        lost(ParkReason.Unreadable)
        switchTo(OTHER)
        holds(server = OTHER)
        advanceTimeBy(5.minutes)
        assertEquals(emptyList<List<String>>(), finished)

        switchTo(HOME)
        holds()
        advanceTimeBy(1.seconds)
        assertEquals(listOf(listOf("Wren.png")), finished)
    }

    /** Without any lease report: the file was sent, and the characters can't be read afterwards. */
    private suspend fun TestScope.lostUnprotected() {
        lease.onContinueWithoutProtection()
        answer = """"ok":false,"error":"noAnswer""""
        val import = importing()
        characters = null
        advanceTimeBy(5.seconds)
        assertEquals(failed(CardImportFailure.MaybeAdded), import.await())
    }

    @Test
    fun `without lease reports a lost import is settled on its own server`() = scope.runTest {
        lostUnprotected()
        characters = listOf("Ash.png", "Wren.png")
        advanceTimeBy(1.minutes)
        assertEquals(listOf(listOf("Wren.png")), finished)
    }

    @Test
    fun `without lease reports a lost import isn't settled on another server either`() = scope.runTest {
        lostUnprotected()
        switchTo(OTHER)
        characters = listOf("Ash.png", "Wren.png")
        advanceTimeBy(5.minutes)
        assertEquals(emptyList<List<String>>(), finished)
    }

    @Test
    fun `when the server isn't known, the import may have been added and isn't checked later`() = scope.runTest {
        switchTo(null)
        answer = """"ok":false,"error":"noAnswer""""
        val import = importing()
        characters = listOf("Ash.png", "Wren.png")
        advanceTimeBy(5.seconds)
        assertEquals(failed(CardImportFailure.MaybeAdded), import.await())
        advanceTimeBy(5.minutes)
        assertEquals(emptyList<List<String>>(), finished)
    }

    @Test
    fun `an import from before the first lease report is settled too`() = scope.runTest {
        answer = """"ok":false,"error":"noAnswer""""
        val import = importing()
        characters = null
        advanceTimeBy(5.seconds)
        assertEquals(failed(CardImportFailure.MaybeAdded), import.await())
        characters = listOf("Ash.png", "Wren.png")
        holds()
        advanceTimeBy(1.minutes)
        assertEquals(listOf(listOf("Wren.png")), finished)
    }

    /** A lost import whose character was found, but another import holds the lock. */
    private suspend fun TestScope.settlingBehindAnother(): Deferred<CardImportResult> {
        lostUnprotected()
        answer = null
        characters = listOf("Ash.png", "Wren.png")
        val other = importing()
        advanceTimeBy(1.minutes)
        assertFalse(other.isCompleted)
        assertEquals(emptyList<List<String>>(), finished)
        return other
    }

    @Test
    fun `a lost import is settled once another import is done`() = scope.runTest {
        val other = settlingBehindAnother()
        post("importResult", lastSent, """"ok":true,"avatar":"Finn.png"""")
        assertEquals(CardImportResult.Imported("Finn.png"), other.await())
        assertEquals(listOf(listOf("Wren.png")), finished)
    }

    @Test
    fun `when the server changes during a second import, neither import is checked later`() = scope.runTest {
        val other = settlingBehindAnother()
        characters = listOf("Ash.png", "Wren.png", "Ivy.png")
        switchTo(OTHER)
        assertEquals(failed(CardImportFailure.MaybeAdded), other.await())
        advanceTimeBy(5.minutes)
        assertEquals(emptyList<List<String>>(), finished)
    }

    @Test
    fun `a server switched right after Cancel isn't taken for the one the file went to`() = scope.runTest {
        answer = null
        importing().cancelAndJoin()
        switchTo(OTHER)
        characters = listOf("Ivy.png")
        advanceTimeBy(5.minutes)
        assertEquals(emptyList<List<String>>(), finished)
    }

    @Test
    fun `settling a lost import ends after half an hour`() = scope.runTest {
        lost(ParkReason.Held)
        advanceTimeBy(31.minutes)
        holds()
        advanceTimeBy(60.seconds)
        assertEquals(emptyList<List<String>>(), finished)
    }

    @Test
    fun `a page that goes before the send, or another device taking over, adds nothing`() = scope.runTest {
        files.gate = CompletableDeferred()
        val reloaded = importing()
        bridge.onPageStarted()
        assertEquals(failed(CardImportFailure.NothingAdded), reloaded.await())
        ready()
        val takenOver = importing()
        lease.onPreCheckFailed(ParkReason.Held)
        assertEquals(failed(CardImportFailure.NothingAdded), takenOver.await())
        sends(0)
    }

    @Test
    fun `when a piece of the file is refused or lost, no import is started`() = scope.runTest {
        coEvery { client.importPiece(any(), any(), any()) } returns false
        assertEquals(failed(CardImportFailure.NothingAdded), importing().await())
        coEvery { client.startImport(any(), any()) } returns false
        assertEquals(failed(CardImportFailure.NothingAdded), importing().await())
        sends(0)
    }

    @Test
    fun `cancel stops the request and quietly readies a character that landed anyway`() = scope.runTest {
        answer = null
        val import = importing()
        characters = listOf("Ash.png", "Wren.png")
        import.cancelAndJoin()
        coVerify(exactly = 1) { client.cancelImport("ci1") }
        advanceTimeBy(5.seconds)
        assertEquals(listOf(listOf("Wren.png")), finished)
        sends(1)
    }

    @Test
    fun `a new import waits until a cancelled one is settled`() = scope.runTest {
        answer = null
        val first = importing()
        first.cancelAndJoin()
        characters = listOf("Ash.png", "Finn.png")
        answer = """"ok":true,"avatar":"Wren.png""""
        val second = importing()
        assertFalse(second.isCompleted)
        sends(1)
        advanceTimeBy(5.seconds)
        assertEquals(CardImportResult.Imported("Wren.png"), second.await())
        sends(2)
    }

    @Test
    fun `cancel before the send only frees the pieces`() = scope.runTest {
        files.gate = CompletableDeferred()
        importing().cancelAndJoin()
        advanceTimeBy(5.seconds)
        coVerify(exactly = 1) { client.cancelImport(any()) }
        coVerify(exactly = 1) { client.requestCharacterIds(any()) }
        sends(0)
    }

    @Test
    fun `a card whose expression pictures would replace others is sent only after the user agreed`() = scope.runTest {
        files.file = CardFile("Mira.charx", 4)
        pictures = CharxPictures.InFolder("Mira")
        var listed = """"ok":true,"files":[{"path":"/characters/Mira/joy.png"}]"""
        coEvery { client.requestExpressionsNamed(any(), "Mira") } answers { post("expressions", firstArg(), listed); true }

        assertEquals(CardImportResult.ReplacesExpressions("Mira"), importing().await())
        listed = """"ok":false,"error":"failed""""
        assertEquals(failed(CardImportFailure.NothingAdded), importing().await())
        coVerify(exactly = 0) { client.startImport(any(), any()) }

        listed = """"ok":true,"files":[]"""
        assertEquals(CardImportResult.Imported("Wren.png"), importing().await())
        assertEquals(CardImportResult.Imported("Wren.png"), repository.importCard("content://card", replaceExpressions = true))
        coVerify(exactly = 3) { client.requestExpressionsNamed(any(), any()) }
        sends(2)
    }

    @Test
    fun `a card nobody can look into is sent only after the user said so`() = scope.runTest {
        files.file = CardFile("Mira.charx", 4)
        pictures = CharxPictures.Unknown
        assertEquals(CardImportResult.ReplacesExpressions(null), importing().await())
        sends(0)
        assertEquals(CardImportResult.Imported("Wren.png"), repository.importCard("content://card", replaceExpressions = true))
    }
}
