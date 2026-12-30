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
import org.junit.Assert.assertNull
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

    private suspend fun folderOf(card: String) = holds(charx(card)).let { reader.expressionsFolder("content://card") }

    @Test
    fun `the folder is the character's name as SillyTavern writes it, only with expression pictures`() = runTest {
        val joy = """{"type":"Emotion","name":"joy","uri":"embeded://assets/joy.png","ext":"png"}"""
        val icon = """{"type":"icon","name":"main","uri":"embeded://assets/joy.png","ext":"png"}"""
        assertEquals("Mira", folderOf("""{"spec":"chara_card_v3","data":{"name":"Mira","assets":[$icon,$joy]}}"""))
        assertEquals("AC DC", folderOf("""{"name":"A/C DC?","data":{"assets":[$joy]}}"""))
        assertNull(folderOf("""{"data":{"name":"Mira","assets":[$icon]}}"""))
        assertNull(folderOf("""{"data":{"name":"Mira"}}"""))
        assertEquals(0, folder.root.listFiles()?.size)
    }

    @Test
    fun `what is no card says nothing`() = runTest {
        assertNull(folderOf("not json"))
        holds(charx("{}", name = "other.json"))
        assertNull(reader.expressionsFolder("content://card"))
        holds("not a zip".toByteArray())
        assertNull(reader.expressionsFolder("content://card"))
    }
}
