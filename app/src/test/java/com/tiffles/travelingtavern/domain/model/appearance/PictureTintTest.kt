package com.tiffles.travelingtavern.domain.model.appearance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureTintTest {

    private val pictures = listOf(
        Rgb.White, Rgb.Black, Rgb(128, 128, 128), Rgb(255, 0, 0), Rgb(0, 0, 255), Rgb(0, 255, 0), Rgb(255, 230, 0), Rgb(90, 60, 40), Rgb(1, 0, 0)
    )

    @Test
    fun `white text reaches 7 to 1 on every tint, solid and over a white picture as solid as the chat has it`() {
        pictures.map(::pictureTint).forEach { tint ->
            assertTrue("$tint", Rgb.White.contrastOn(tint) >= 7)
            assertTrue("$tint", Rgb.White.contrastOn(tint.over(Rgb.White, IMMERSION_ALPHA)) >= 7)
        }
    }

    @Test
    fun `a tint keeps the picture's hue, but quietly`() {
        val tint = pictureTint(Rgb(200, 40, 40))
        assertTrue(tint.red > tint.green)
        assertEquals(tint.green.toDouble(), tint.blue.toDouble(), 1.0)
        assertTrue(tint.green >= tint.red * 0.5)
    }

    @Test
    fun `gray, white and black pictures get a gray one`() {
        listOf(Rgb.White, Rgb.Black, Rgb(128, 128, 128)).map(::pictureTint).forEach {
            assertEquals(it.red, it.green)
            assertEquals(it.green, it.blue)
        }
    }

    @Test
    fun `contrast is counted as WCAG does`() {
        assertEquals(21.0, Rgb.White.contrastOn(Rgb.Black), 0.01)
        assertEquals(1.0, Rgb.White.contrastOn(Rgb.White), 0.0)
        assertEquals(4.54, Rgb(118, 118, 118).contrastOn(Rgb.White), 0.01)
    }

    private companion object {
        /** The least solid the tint is behind text in Immersion. */
        const val IMMERSION_ALPHA = 0.84
    }
}
