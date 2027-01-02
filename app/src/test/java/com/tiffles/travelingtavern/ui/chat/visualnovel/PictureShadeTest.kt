package com.tiffles.travelingtavern.ui.chat.visualnovel

import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.Rgb
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.domain.model.appearance.pictureTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** A phone of 412 x 915 dp, 1 px per dp, with the keyboard closed and open. */
class PictureShadeTest {

    private val closed = PicturePlaces(height = 915f, pictureBottom = 618f, halfTop = 915 * HALF_TEXT_TOP, barBottom = 88f, inputTop = 780f, dp = 1f, typingTop = 915 * TYPING_TEXT_TOP)
    private val open = closed.copy(inputTop = 520f)
    private val white = Rgb.White

    /** Bars' secondary text, and names and buttons between messages. */
    private val barText = Rgb(0xDD, 0xDD, 0xDD)
    private val dark = Rgb(15, 15, 15)

    private val looks = MessageLook.entries.flatMap { look -> TextRoom.entries.map { look to it } }

    private fun alphaAt(y: Float, stops: List<ShadeStop>): Double {
        val next = stops.indexOfFirst { it.y >= y }.coerceAtLeast(1)
        val (from, to) = stops[next - 1] to stops[next]
        return (from.alpha + (to.alpha - from.alpha) * (y - from.y) / (to.y - from.y)).toDouble()
    }

    private fun behind(y: Float, look: MessageLook, room: TextRoom, places: PicturePlaces, picture: Rgb): Rgb {
        val base = if (look == MessageLook.Immersion) pictureTint(picture) else dark
        return base.over(picture, alphaAt(y, pictureShade(look, room, places)))
    }

    @Test
    fun `text on the bars reaches 4,5 to 1 on a white picture in every look`() {
        listOf(closed, open).forEach { places ->
            looks.forEach { (look, room) ->
                (0..88 step 4).plus(places.inputTop.toInt()..915 step 5).forEach { y ->
                    val contrast = barText.contrastOn(behind(y.toFloat(), look, room, places, white))
                    assertTrue("$look $room at $y: $contrast", contrast >= 4.5)
                }
            }
        }
    }

    @Test
    fun `messages can be read on a white picture, at 7 to 1 without boxes`() {
        listOf(closed, open).forEach { places ->
            looks.forEach { (look, room) ->
                val from = if (room == TextRoom.FullScreen) places.barBottom + 1 else textTop(places)
                (from.toInt() + 1..places.inputTop.toInt() step 4).forEach { y ->
                    val contrast = white.contrastOn(behind(y.toFloat(), look, room, places, white))
                    assertTrue("$look $room at $y: $contrast", contrast >= if (look == MessageLook.Immersion) 7.0 else 4.5)
                }
            }
        }
    }

    @Test
    fun `the face isn't dimmed in Half screen, and is in Full screen while scrolled up`() {
        assertEquals(0.0, alphaAt(180f, pictureShade(MessageLook.Boxes, TextRoom.HalfScreen, closed)), 0.0)
        assertTrue(alphaAt(180f, pictureShade(MessageLook.Boxes, TextRoom.FullScreen, closed)) > 0.6)
    }

    @Test
    fun `Full screen starts with the same shade as Half screen and darkens gradually while scrolling up`() {
        MessageLook.entries.forEach { look ->
            val half = pictureShade(look, TextRoom.HalfScreen, closed)
            val full = pictureShade(look, TextRoom.FullScreen, closed)
            assertEquals(half, pictureShade(look, TextRoom.FullScreen, closed, rest = 1f))
            assertEquals(half, pictureShade(look, TextRoom.HalfScreen, closed, rest = 0.5f))
            assertEquals(full, pictureShade(look, TextRoom.FullScreen, closed, rest = 0f))
            val between = pictureShade(look, TextRoom.FullScreen, closed, rest = 0.5f)
            (0..915 step 5).forEach { y ->
                assertEquals((alphaAt(y.toFloat(), half) + alphaAt(y.toFloat(), full)) / 2, alphaAt(y.toFloat(), between), 0.001)
            }
        }
    }

    @Test
    fun `while typing, the face isn't dimmed and text on a white picture stays readable`() {
        val top = typingTextTop(open)
        assertEquals(915 * 0.22f, top, 0.01f)
        looks.forEach { (look, room) ->
            val stops = pictureShade(look, room, open, rest = 0f, typing = 1f)
            assertEquals("as in Half screen", pictureShade(look, TextRoom.HalfScreen, open, typing = 1f), stops)
            assertEquals(0.0, alphaAt(130f, stops), 0.0)
            val base = if (look == MessageLook.Immersion) pictureTint(white) else dark
            (top.toInt() + 1..open.inputTop.toInt() step 4).forEach { y ->
                val contrast = white.contrastOn(base.over(white, alphaAt(y.toFloat(), stops)))
                assertTrue("$look at $y: $contrast", contrast >= if (look == MessageLook.Immersion) 7.0 else 4.5)
            }
            (0..88 step 4).plus(open.inputTop.toInt()..915 step 5).forEach { y ->
                assertTrue("$look at $y", barText.contrastOn(base.over(white, alphaAt(y.toFloat(), stops))) >= 4.5)
            }
        }
    }

    @Test
    fun `while typing, the picture shrinks so that the face ends above the messages`() {
        listOf(24f, 40f, 52f).forEach { bar ->
            val scale = typingScale(bar, 618f, 201f)
            assertTrue("$bar: $scale", scale in 0.4f..0.7f)
            assertTrue("$bar", bar + scale * 618f * 0.48f <= 201.01f)
        }
        assertEquals("never larger than this", 0.7f, typingScale(0f, 618f, 600f), 0f)
        assertEquals("nor smaller", 0.25f, typingScale(50f, 618f, 60f), 0f)
        // An unfolded foldable, 674 x 841.
        assertTrue("the chin is above the text", 24 + typingScale(24f, 1011f, 185f) * 1011 * 0.48f <= 185.1f)
    }

    @Test
    fun `while typing, messages keep some room above a tall keyboard and stay below the top bar`() {
        assertEquals(180f, typingTextTop(open.copy(inputTop = 300f)), 0.01f)
        assertEquals(88f, typingTextTop(open.copy(inputTop = 150f)), 0.01f)
    }

    @Test
    fun `below the end of the picture the shade is solid`() {
        looks.forEach { (look, room) ->
            listOf(618f, 700f, 915f).forEach { assertEquals(1.0, alphaAt(it, pictureShade(look, room, closed)), 0.0) }
        }
    }

    @Test
    fun `messages begin at 35 percent of the height, higher when the keyboard needs the room`() {
        assertEquals(915 * 0.35f, textTop(closed), 0.01f)
        assertEquals(280f, textTop(open), 0.01f)
        assertEquals(88f, textTop(closed.copy(inputTop = 300f)), 0.01f)
    }

    @Test
    fun `the shade runs from the top to the bottom of the screen without gaps`() {
        looks.forEach { (look, room) ->
            val stops = pictureShade(look, room, open)
            assertEquals(0f, stops.first().y)
            assertEquals(915f, stops.last().y)
            assertEquals(stops.map { it.y }.distinct().sorted(), stops.map { it.y })
            assertTrue(stops.all { it.alpha in 0f..1f })
        }
    }

    @Test
    fun `over the user's own background text on the bars reaches 4,5 to 1 on a white picture`() {
        val stops = backgroundShade(height = 915f, barBottom = 88f, inputTop = 780f, dp = 1f, dim = backgroundDim(0.3f))
        assertEquals("as SillyTavern's background", 0.45f, stops.first { it.y >= 89f }.alpha, 0.001f)
        listOf(0f, 88f, 780f, 915f).forEach { y ->
            val alpha = stops.last { it.y <= y }.alpha
            // White over the dark color over white: the darkness alone tells.
            assertTrue("at $y", alpha >= 0.78f)
        }
        assertEquals(stops.sortedBy { it.y }, stops)
    }

    @Test
    fun `a bright background is darkened until light text is readable, and a dark one stays as it is`() {
        listOf(0f, 0.3f, 0.42f, 0.5f).forEach { assertEquals(0.45f, backgroundDim(it), 0.001f) }
        listOf(0.7f, 0.85f, 1f).forEach { brightness ->
            val dim = backgroundDim(brightness)
            val ground = brightness * (1 - dim) + 15f / 255 * dim
            assertTrue("$brightness: $dim", contrast(ground * 0.06f + 0.94f, ground) >= 4.5f)
        }
        assertTrue(backgroundDim(1f) < 0.65f)
    }

    private fun contrast(light: Float, dark: Float): Float {
        fun luminance(gray: Float) = if (gray <= 0.04045f) gray / 12.92f else ((gray + 0.055f) / 1.055f).pow(2.4f)
        return (luminance(light) + 0.05f) / (luminance(dark) + 0.05f)
    }

    @Test
    fun `the background's shade stays inside the screen when the keyboard leaves no room`() {
        val stops = backgroundShade(height = 400f, barBottom = 88f, inputTop = -20f, dp = 1f, dim = backgroundDim(1f))
        assertTrue(stops.all { it.y in 0f..400f })
        assertEquals(0.86f, stops.last().alpha, 0.001f)
    }
}
