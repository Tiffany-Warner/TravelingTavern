package com.tiffles.travelingtavern.ui.chat.visualnovel

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LoadedPictureCopiesTest {

    private fun picture(width: Int, height: Int, color: Int = Color.RED) =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.asImageBitmap()

    private fun copies(width: Int, height: Int, window: Int, color: Int = Color.RED) =
        runBlocking { withCopies(picture(width, height, color), window) }

    @Test
    fun theFadedCopyIsAsWideAsItIsShown_andNeverWiderThanThePicture() {
        assertEquals(700 to 1050, copies(1000, 1500, window = 1000).faded.let { it.width to it.height })
        assertEquals("a small picture loses nothing", 400 to 600, copies(400, 600, window = 1000).faded.let { it.width to it.height })
        assertEquals("another shape is cut to 2:3", 400 to 600, copies(400, 400, window = 1000).faded.let { it.width to it.height })
    }

    @Test
    fun theSidesAndTheLowerEndFadeOut_theMiddleStays() {
        val faded = copies(200, 300, window = 1000).faded.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        assertEquals(Color.RED, faded.getPixel(100, 100))
        listOf(0 to 100, 199 to 100, 100 to 299).forEach { (x, y) -> assertTrue("$x, $y", Color.alpha(faded.getPixel(x, y)) < 10) }
    }

    @Test
    fun thePictureKeepsItsSize_andASeeThroughOneIsBlurredOnTheAppsDarkColor() {
        val copies = copies(200, 300, window = 1000, color = Color.TRANSPARENT)
        assertEquals(200 to 300, copies.picture.let { it.width to it.height })
        assertEquals(255, Color.alpha(copies.blurred.asAndroidBitmap().getPixel(5, 5)))
    }
}
