package com.tiffles.travelingtavern.ui.chat.visualnovel

import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.Rgb
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.domain.model.appearance.pictureTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A phone of 412 x 915 dp, 1 px per dp, with the keyboard closed and open. */
class PictureShadeTest {

    private val closed = PicturePlaces(height = 915f, pictureBottom = 618f, halfTop = 915 * HALF_TEXT_TOP, barBottom = 88f, inputTop = 780f, dp = 1f)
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
    fun `in Half screen the face stays clear, in Full screen it is dimmed`() {
        assertEquals(0.0, alphaAt(180f, pictureShade(MessageLook.Boxes, TextRoom.HalfScreen, closed)), 0.0)
        assertTrue(alphaAt(180f, pictureShade(MessageLook.Boxes, TextRoom.FullScreen, closed)) > 0.6)
    }

    @Test
    fun `at rest Full screen looks as Half screen, and on the way there each point is between both`() {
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
    fun `where the picture ends the background is solid`() {
        looks.forEach { (look, room) ->
            listOf(618f, 700f, 915f).forEach { assertEquals(1.0, alphaAt(it, pictureShade(look, room, closed)), 0.0) }
        }
    }

    @Test
    fun `messages begin at 35 percent, higher only when the keyboard needs the room, never behind the top bar`() {
        assertEquals(915 * 0.35f, textTop(closed), 0.01f)
        assertEquals(280f, textTop(open), 0.01f)
        assertEquals(88f, textTop(closed.copy(inputTop = 300f)), 0.01f)
    }

    @Test
    fun `the stops go down the screen without a gap`() {
        looks.forEach { (look, room) ->
            val stops = pictureShade(look, room, open)
            assertEquals(0f, stops.first().y)
            assertEquals(915f, stops.last().y)
            assertEquals(stops.map { it.y }.distinct().sorted(), stops.map { it.y })
            assertTrue(stops.all { it.alpha in 0f..1f })
        }
    }
}
