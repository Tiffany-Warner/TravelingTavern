package com.tiffles.travelingtavern.data.media

import android.content.Context
import android.net.Uri
import android.util.Log
import com.tiffles.travelingtavern.data.expressions.ZipFiles
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ZipCharxReaderTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = mockk()
    private val reader by lazy { ZipCharxReader(ZipFiles(context), folder.root) }

    @Before
    fun setUp() {
        mockkStatic(Uri::class, Log::class)
        every { Uri.parse(any()) } returns mockk()
        every { Log.w(any<String>(), any<String>()) } returns 0
    }

    @After
    fun tearDown() = unmockkAll()

    private fun holds(bytes: ByteArray) = every { context.contentResolver.openInputStream(any()) } answers { ByteArrayInputStream(bytes) }

    private fun charx(card: String, name: String = "card.json") = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("assets/joy.png"))
            zip.write(1)
            zip.putNextEntry(ZipEntry(name))
            zip.write(card.toByteArray())
        }
    }.toByteArray()

    private suspend fun folderOf(card: String) = holds(charx(card)).let { reader.expressions("content://card") }

    private fun folder(name: String) = CharxPictures.InFolder(name)

    @Test
    fun `the folder is the character's name as SillyTavern writes it, only with expression pictures`() = runTest {
        val joy = """{"type":"Emotion","name":"joy","uri":"embeded://assets/joy.png","ext":"png"}"""
        val icon = """{"type":"icon","name":"main","uri":"embeded://assets/joy.png","ext":"png"}"""
        assertEquals(folder("Mira"), folderOf("""{"spec":"chara_card_v3","data":{"name":"Mira","assets":[$icon,$joy]}}"""))
        assertEquals(folder("AC DC"), folderOf("""{"name":"A/C DC?","data":{"assets":[$joy]}}"""))
        assertEquals(CharxPictures.None, folderOf("""{"data":{"name":"Mira","assets":[$icon]}}"""))
        assertEquals(CharxPictures.None, folderOf("""{"data":{"name":"Mira"}}"""))
        assertEquals(0, folder.root.listFiles()?.size)
    }

    @Test
    fun `the card is found where SillyTavern finds it`() = runTest {
        val card = """{"data":{"name":"Mira","assets":[{"type":"emotion"}]}}"""
        holds(charx(card, name = "Mira/card.json"))
        assertEquals(folder("Mira"), reader.expressions("content://card"))
        holds(charx(card, name = "__MACOSX/card.json"))
        assertEquals(CharxPictures.None, reader.expressions("content://card"))
    }

    @Test
    fun `a CHARX file without a card has no pictures, and one that can't be read may have some`() = runTest {
        assertEquals(CharxPictures.None, folderOf("not json"))
        holds(charx("{}", name = "other.json"))
        assertEquals(CharxPictures.None, reader.expressions("content://card"))
        // A program that unpacks itself: SillyTavern skips what is in front of the ZIP file.
        holds("not a zip".toByteArray() + charx("{}"))
        assertEquals(CharxPictures.Unknown, reader.expressions("content://card"))
        assertEquals(CharxPictures.Unknown, folderOf(" ".repeat(10 * 1024 * 1024 + 1)))
        assertEquals(0, folder.root.listFiles()?.size)
    }
}
