package com.tiffles.travelingtavern.data.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

/** The files of a chat's background, made from a photo whose left half is red and whose right half is blue. */
@RunWith(AndroidJUnit4::class)
class JpegBackgroundPicturesTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val pictures = JpegBackgroundPictures(InstrumentationRegistry.getInstrumentation().targetContext)

    private fun photo(width: Int, height: Int): File = temp.newFile("photo.png").also { file ->
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        Canvas(bitmap).run {
            clipRect(0, 0, width / 2, height)
            drawColor(Color.RED)
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun File.size(): Pair<Int, Int> = BitmapFactory.Options().apply { inJustDecodeBounds = true }.let {
        BitmapFactory.decodeFile(path, it)
        it.outWidth to it.outHeight
    }

    @Test
    fun aLargePhoto_isKeptSmaller_inItsOwnShape() = runBlocking {
        val copy = temp.newFile("copy.jpg")
        val aspect = pictures.copy(photo(5000, 2500).toUri().toString(), copy)
        assertEquals(2f, aspect, 0.01f)
        assertEquals(4096 to 2048, copy.size())
    }

    @Test
    fun theChosenPart_isCutFromIt() = runBlocking {
        val part = temp.newFile("part.jpg")
        pictures.cut(photo(400, 200), PhotoCrop(0.5f, 0f, 0.75f, 1f), part)
        assertEquals(100 to 200, part.size())
        val color = BitmapFactory.decodeFile(part.path).getPixel(50, 100)
        assertTrue("the right half", Color.blue(color) > 200 && Color.red(color) < 60)
    }

    @Test
    fun theLightestParts_tellHowBrightItIs() = runBlocking {
        val part = temp.newFile("part.jpg")
        assertEquals("blue", 0.11f, pictures.cut(photo(400, 200), PhotoCrop(0.6f, 0f, 1f, 1f), part), 0.05f)
        assertEquals("red counts, though half is blue", 0.3f, pictures.cut(File(temp.root, "photo.png"), PhotoCrop.Full, part), 0.05f)
    }

    @Test
    fun whatIsntAPicture_isUnreadable() {
        val text = temp.newFile("text.jpg").apply { writeText("not a picture") }
        assertThrows(UnreadablePicture::class.java) { runBlocking { pictures.copy(text.toUri().toString(), temp.newFile("copy.jpg")) } }
        assertThrows(UnreadablePicture::class.java) { runBlocking { pictures.copy("file:///nowhere.jpg", temp.newFile("copy2.jpg")) } }
    }
}
