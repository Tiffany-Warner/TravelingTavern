package com.tiffles.travelingtavern.ui.chat.visualnovel

import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom

/** Where the parts of a chat are, in pixels from the top of the app shell. [dp]: the pixels of one dp. */
data class PicturePlaces(
    val height: Float,
    val pictureBottom: Float,
    /** Where messages begin in Half screen when there is room enough. */
    val halfTop: Float,
    /** The lower edge of the top bar. */
    val barBottom: Float,
    /** The upper edge of the message box, above an open keyboard. */
    val inputTop: Float,
    val dp: Float
)

/** Where messages begin in Half screen, and in Full screen at rest, from the top of the shell; an open keyboard still leaves them [MIN_ROOM_DP]. */
fun textTop(places: PicturePlaces): Float =
    maxOf(places.barBottom, minOf(places.halfTop, places.inputTop - MIN_ROOM_DP * places.dp))

/** The part of the screen's height above the messages in Half screen. */
const val HALF_TEXT_TOP = 0.35f

/** What messages keep above an open keyboard; `clean-theme.css` has the same number. */
private const val MIN_ROOM_DP = 240f

/** How solid the dark color over the picture is at [y], in pixels. */
data class ShadeStop(val y: Float, val alpha: Float)

/**
 * The one half-clear layer over the picture, from top to bottom: dark behind the top bar, behind the messages and behind the message
 * box, so that all text can be read on any picture, clear over the face in Half screen, and solid where the picture ends. [rest]:
 * how far Full screen is at rest, where it looks as Half screen does, from 0 to 1.
 */
fun pictureShade(messages: MessageLook, room: TextRoom, places: PicturePlaces, rest: Float = 0f): List<ShadeStop> {
    if (room == TextRoom.HalfScreen || rest <= 0f) return shadeOf(messages, room, places)
    val half = shadeOf(messages, TextRoom.HalfScreen, places)
    if (rest >= 1f) return half
    val full = shadeOf(messages, room, places)
    return (half + full).map { it.y }.distinct().sorted()
        .map { y -> ShadeStop(y, full.alphaAt(y) * (1 - rest) + half.alphaAt(y) * rest) }
}

private fun shadeOf(messages: MessageLook, room: TextRoom, places: PicturePlaces): List<ShadeStop> {
    val dim = when {
        messages == MessageLook.Boxes -> BOXES_DIM
        room == TextRoom.FullScreen -> IMMERSION_FULL_DIM
        else -> IMMERSION_HALF_DIM
    }
    val parts = listOf(
        topBar(messages, room, dim, places),
        if (room == TextRoom.FullScreen) listOf(ShadeStop(0f, dim)) else {
            textTop(places).let { listOf(ShadeStop(it - TEXT_RAMP_DP * places.dp, 0f), ShadeStop(it, dim)) }
        },
        listOf(ShadeStop(places.inputTop - INPUT_RAMP_DP * places.dp, 0f), ShadeStop(places.inputTop, INPUT_DIM)),
        listOf(ShadeStop(places.pictureBottom * (1 - PICTURE_FADE), 0f), ShadeStop(places.pictureBottom, 1f))
    )
    return (parts.flatten().map { it.y } + 0f + places.height)
        .filter { it in 0f..places.height }.distinct().sorted()
        .map { y -> ShadeStop(y, parts.maxOf { it.alphaAt(y) }) }
}

/**
 * In Full screen the page has a dark strip right under the bar; the bar is as dark as that strip's upper edge, so no line shows
 * between them.
 */
private fun topBar(messages: MessageLook, room: TextRoom, dim: Float, places: PicturePlaces): List<ShadeStop> =
    if (room == TextRoom.FullScreen) {
        listOf(ShadeStop(places.barBottom, 1 - (1 - STRIP) * (1 - dim)), ShadeStop(places.barBottom + 1, 0f))
    } else {
        val alpha = if (messages == MessageLook.Boxes) BOXES_BAR else IMMERSION_BAR
        listOf(ShadeStop(places.barBottom, alpha), ShadeStop(places.barBottom + BAR_RAMP_DP * places.dp, 0f))
    }

/** Straight lines between the stops, and level before the first and after the last one. */
private fun List<ShadeStop>.alphaAt(y: Float): Float {
    val next = indexOfFirst { it.y >= y }
    if (next < 0) return last().alpha
    if (next == 0) return first().alpha
    val (from, to) = this[next - 1] to this[next]
    return from.alpha + (to.alpha - from.alpha) * (y - from.y) / (to.y - from.y)
}

// White text reaches 7:1 on the tint over a white picture (Immersion), other text 4.5:1 (names, buttons, bars).
private const val BOXES_DIM = 0.64f
private const val IMMERSION_FULL_DIM = 0.84f
private const val IMMERSION_HALF_DIM = 0.9f
private const val BOXES_BAR = 0.7f
private const val IMMERSION_BAR = 0.76f
private const val INPUT_DIM = 0.86f

/** The upper edge of the strip in `clean-theme.css` (`.tt-vn-full #sheld::before`). */
private const val STRIP = 0.62f

private const val BAR_RAMP_DP = 32f
private const val TEXT_RAMP_DP = 56f
private const val INPUT_RAMP_DP = 24f

/** The part of the picture's height in which it goes over into the background. */
private const val PICTURE_FADE = 0.25f
