package com.tiffles.travelingtavern.data.expressions

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.util.Log
import com.tiffles.travelingtavern.data.media.CardFile
import com.tiffles.travelingtavern.data.media.CardFileReader
import com.tiffles.travelingtavern.data.media.PictureEncoder
import com.tiffles.travelingtavern.data.media.PictureShape
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionZip
import com.tiffles.travelingtavern.domain.model.expressions.PickedExpression
import com.tiffles.travelingtavern.domain.model.expressions.ZipLook
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class PickedExpressionRepositoryImplTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val resolver: ContentResolver = mockk()
    private val context: Context = mockk { every { contentResolver } returns resolver }
    private val logged = mutableListOf<String>()
    private val shapes = mutableListOf<PictureShape>()
    private var closed = 0

    /** What starts with "GIF" moves. */
    private val moving = object : MovingPictures {
        override suspend fun typeOf(uri: String) = "gif".takeIf { bytesAt(uri).decodeToString().startsWith("GIF") }
        override suspend fun isLoadedOneMoving(url: String) = false
    }

    /** What starts with "bad" is no picture. */
    private val encoder = PictureEncoder { uri, shape ->
        shapes += shape
        bytesAt(uri).takeUnless { it.decodeToString().startsWith("bad") }?.let { "data:image/webp;base64," + Base64.getEncoder().encodeToString(it) }
    }
    private val phone = mutableMapOf<String, ByteArray>()
    private val files = object : CardFileReader {
        override suspend fun describe(uri: String): CardFile? = phone[uri]?.let { CardFile("x", it.size.toLong()) }
        override suspend fun read(uri: String, pieceSize: Int, onPiece: suspend (ByteArray) -> Boolean): Boolean {
            onPiece(phone[uri] ?: return false)
            return true
        }
    }
    private lateinit var repository: PickedExpressionRepositoryImpl

    @Before
    fun setUp() {
        mockkStatic(Uri::class, Log::class)
        every { Uri.parse(any()) } returns mockk()
        every { Uri.fromFile(any()) } answers { mockk { every { this@mockk.toString() } returns "file:" + firstArg<File>().path } }
        every { Log.w(any<String>(), any<String>()) } answers { logged += secondArg<String>(); 0 }
        repository = PickedExpressionRepositoryImpl(files, encoder, moving, ZipFiles(context), folder.root)
    }

    @After
    fun tearDown() = unmockkAll()

    private fun bytesAt(uri: String) = if (uri.startsWith("file:")) File(uri.removePrefix("file:")).readBytes() else phone[uri] ?: ByteArray(0)

    private fun holds(bytes: ByteArray) = every { resolver.openInputStream(any()) } answers {
        object : ByteArrayInputStream(bytes) {
            override fun close() {
                closed++
            }
        } as InputStream
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
            }
        }
    }.toByteArray()

    private fun zipOf(vararg names: String) = zip(*names.map { it to "of $it".toByteArray() }.toTypedArray())

    private suspend fun look() = repository.lookInside("content://zip")
    private suspend fun places() = (look() as ZipLook.Found).zip.places

    @Test
    fun `emotion names are found in any folder and in any case, and the plain name is used before a numbered one`() = runTest {
        holds(zipOf("Ivy/", "Ivy/joy-1.png", "Ivy/sub/joy.png", "ANGER.PNG", "win\\folder\\Fear.jpeg", "../../love.webp", "grief.gif", "sadness.JPG"))
        assertEquals(
            mapOf(Emotion.Joy to 2, Emotion.Anger to 3, Emotion.Fear to 4, Emotion.Love to 5, Emotion.Grief to 6, Emotion.Sadness to 7), places()
        )
        assertTrue(closed > 0)
    }

    @Test
    fun `a ZIP file without any picture named after an emotion has nothing to add`() = runTest {
        holds(zipOf("joyful.png", "readme.txt", "joy.txt", "joy", "background.png"))
        assertEquals(ZipLook.None, look())
    }

    @Test
    fun `a ZIP file with too many files, or too much data in one file or in all, is too large`() = runTest {
        holds(zip(*Array(500) { "$it.txt" to ByteArray(0) }))
        assertEquals(ZipLook.None, look())
        holds(zip(*Array(600) { (if (it < 100) "$it/" else "$it.txt") to ByteArray(0) }))
        assertEquals(ZipLook.None, look())
        holds(zip(*Array(501) { "$it.txt" to ByteArray(0) }))
        assertEquals(ZipLook.TooLarge, look())
        holds(zip("joy.png" to ByteArray(40 * MB)))
        assertTrue(look() is ZipLook.Found)
        holds(zip("joy.png" to ByteArray(40 * MB + 1)))
        assertEquals(ZipLook.TooLarge, look())
        val large = ByteArray(38 * MB)
        holds(zip(*Array(8) { "$it.txt" to large }))
        assertEquals(ZipLook.TooLarge, look())
    }

    @Test
    fun `a file in the ZIP that is larger than it claims to be is found out`() = runTest {
        holds(fileThatLies("joy.png", ByteArray(41 * MB), stated = 10))
        assertEquals(ZipLook.TooLarge, look())
        holds(fileThatLies("joy.png", ByteArray(100), stated = 10))
        assertEquals(ZipLook.Unreadable, look())
    }

    @Test
    fun `a file that isn't a ZIP, is cut off or can't be opened is unreadable`() = runTest {
        holds("not a zip".toByteArray())
        assertEquals(ZipLook.Unreadable, look())
        holds(zip("joy.png" to Random(1).nextBytes(5000)).copyOf(700))
        assertEquals(ZipLook.Unreadable, look())
        every { resolver.openInputStream(any()) } throws SecurityException("content://secret")
        assertEquals(ZipLook.Unreadable, look())
        assertFalse(logged.any { "secret" in it || "joy" in it })
    }

    @Test
    fun `only the wanted pictures are unpacked, one at a time, and no copy stays on the phone`() = runTest {
        holds(zip("a/joy.png" to "still".toByteArray(), "anger.gif" to "GIF moves".toByteArray(), "fear.png" to "bad".toByteArray(), "love.png" to "x".toByteArray()))
        val found = (look() as ZipLook.Found).zip
        val got = mutableListOf<Pair<Emotion, PickedExpression>>()
        assertTrue(
            repository.eachIn(found, setOf(Emotion.Joy, Emotion.Anger, Emotion.Fear)) { emotion, picture ->
                assertEquals(1, folder.root.list()?.size)
                got += emotion to picture
                true
            }
        )
        assertEquals(listOf(Emotion.Joy, Emotion.Anger, Emotion.Fear), got.map { it.first })
        val (joy, anger) = got.take(2).map { (it.second as PickedExpression.Ready).file }
        assertEquals("webp", joy.type)
        assertEquals("gif", anger.type)
        assertArrayEquals("GIF moves".toByteArray(), anger.content)
        assertEquals(PickedExpression.Unreadable, got[2].second)
        assertEquals(PictureShape.Expression(PhotoCrop.Full), shapes.first())
        assertEquals(0, folder.root.list()?.size)
    }

    @Test
    fun `unpacking stops when the caller says so, and fails when the ZIP file has changed`() = runTest {
        holds(zipOf("joy.png", "anger.png"))
        val found = (look() as ZipLook.Found).zip
        var count = 0
        assertTrue(repository.eachIn(found, found.places.keys) { _, _ -> count++; false })
        assertEquals(1, count)
        holds(zipOf("joy.png"))
        assertFalse(repository.eachIn(found, found.places.keys) { _, _ -> true })
    }

    @Test
    fun `Stop deletes the copy and closes the file`() = runTest {
        holds(zipOf("joy.png"))
        val arrived = CompletableDeferred<Unit>()
        val run = launch {
            repository.eachIn(ExpressionZip("content://zip", mapOf(Emotion.Joy to 0)), setOf(Emotion.Joy)) { _, _ ->
                arrived.complete(Unit)
                CompletableDeferred<Unit>().await()
                true
            }
        }
        arrived.await()
        run.cancelAndJoin()
        assertEquals(0, folder.root.list()?.size)
        assertTrue(closed > 0)
    }

    @Test
    fun `a still picture is cropped, and a moving one up to 10 MB is sent unchanged`() = runTest {
        val crop = PhotoCrop(0f, 0f, 0.5f, 1f)
        phone["still"] = "still".toByteArray()
        phone["moves"] = "GIF moves".toByteArray()
        phone["large"] = "GIF".toByteArray() + ByteArray(10 * MB)
        phone["bad"] = "bad".toByteArray()
        assertFalse(repository.isMoving("still"))
        assertTrue(repository.isMoving("moves"))
        assertEquals("webp", (repository.read("still", crop) as PickedExpression.Ready).file.type)
        assertEquals(listOf<PictureShape>(PictureShape.Expression(crop)), shapes)
        assertArrayEquals(phone["moves"], (repository.read("moves", crop) as PickedExpression.Ready).file.content)
        assertEquals(PickedExpression.TooLarge, repository.read("large", crop))
        assertEquals(PickedExpression.Unreadable, repository.read("bad", crop))
    }

    /** One file in a ZIP file whose header states [stated] bytes. */
    private fun fileThatLies(name: String, content: ByteArray, stated: Int): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true).apply { setInput(content); finish() }
        val packed = ByteArrayOutputStream()
        val piece = ByteArray(64 * 1024)
        while (!deflater.finished()) packed.write(piece, 0, deflater.deflate(piece))
        val header = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x04034b50).putShort(20).putShort(0).putShort(8).putInt(0)
            .putInt(CRC32().apply { update(content) }.value.toInt()).putInt(packed.size()).putInt(stated)
            .putShort(name.length.toShort()).putShort(0)
        return header.array() + name.toByteArray() + packed.toByteArray()
    }

    private companion object {
        const val MB = 1024 * 1024
    }
}
