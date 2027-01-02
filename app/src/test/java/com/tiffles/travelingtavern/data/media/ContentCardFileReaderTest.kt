package com.tiffles.travelingtavern.data.media

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.util.Log
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import kotlin.random.Random

class ContentCardFileReaderTest {

    private val resolver: ContentResolver = mockk()
    private val context: Context = mockk { every { contentResolver } returns resolver }
    private val reader = ContentCardFileReader(context)
    private val logged = mutableListOf<String>()

    @Before
    fun setUp() {
        mockkStatic(Uri::class, Log::class)
        every { Uri.parse(any()) } returns mockk()
        every { Log.w(any<String>(), any<String>()) } answers { logged += secondArg<String>(); 0 }
    }

    @After
    fun tearDown() = unmockkAll()

    private fun holds(stream: InputStream) = every { resolver.openInputStream(any()) } returns stream

    /** Hands out at most [step] bytes at a time, as a file from the network does. */
    private class SlowStream(bytes: ByteArray, private val step: Int) : ByteArrayInputStream(bytes) {
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(len, step))
    }

    @Test
    fun `the pieces put together are the file, each full but the last`() = runTest {
        listOf(0, 1, 299, 300, 301, 1000).forEach { size ->
            val file = Random(size).nextBytes(size)
            holds(SlowStream(file, step = 7))
            val pieces = mutableListOf<ByteArray>()
            assertTrue(reader.read("content://card", pieceSize = 300) { pieces += it; true })
            assertArrayEquals(file, pieces.fold(ByteArray(0)) { all, piece -> all + piece })
            assertTrue(pieces.dropLast(1).all { it.size == 300 })
        }
    }

    @Test
    fun `reading stops as soon as the receiver wants no more pieces`() = runTest {
        holds(ByteArrayInputStream(ByteArray(1000)))
        var pieces = 0
        assertTrue(reader.read("content://card", pieceSize = 300) { ++pieces < 2 })
        assertEquals(2, pieces)
    }

    @Test
    fun `a file that can't be opened or read is unreadable, and its name isn't logged`() = runTest {
        every { resolver.openInputStream(any()) } throws FileNotFoundException("Secret Ash.png")
        assertFalse(reader.read("content://card", 300) { true })
        every { resolver.openInputStream(any()) } returns null
        assertFalse(reader.read("content://card", 300) { true })
        holds(object : InputStream() {
            override fun read(): Int = throw IOException("Secret Ash.png")
        })
        assertFalse(reader.read("content://card", 300) { true })
        every { resolver.query(any(), any(), null, null, null) } throws SecurityException("Secret Ash.png")
        assertNull(reader.describe("content://card"))
        assertTrue(logged.isNotEmpty() && logged.none { "Secret" in it })
    }
}
