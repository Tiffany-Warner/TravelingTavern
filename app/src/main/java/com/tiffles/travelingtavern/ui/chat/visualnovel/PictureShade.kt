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
    val dp: Float,
    /** Where messages begin while typing when there is room enough. */
    val typingTop: Float = halfTop
)

/** Where messages begin in Half screen, and in Full screen at rest, from the top of the shell; an open keyboard still leaves them [MIN_ROOM_DP]. */
fun textTop(places: PicturePlaces): Float =
    maxOf(places.barBottom, minOf(places.halfTop, places.inputTop - MIN_ROOM_DP * places.dp))

/** Where messages begin while the keyboard is open, in every look, from the top of the shell. */
fun typingTextTop(places: PicturePlaces): Float =
    maxOf(places.barBottom, minOf(places.typingTop, places.inputTop - MIN_TYPING_ROOM_DP * places.dp))

/** The part of the screen's height above the messages in Half screen, and while the keyboard is open. */
const val HALF_TEXT_TOP = 0.35f
const val TYPING_TEXT_TOP = 0.22f

/** What messages keep above the message box, and while the keyboard is open; `clean-theme.css` has the same numbers. */
private const val MIN_ROOM_DP = 240f
private const val MIN_TYPING_ROOM_DP = 120f

/**
 * How large the picture is while the keyboard is open, as a part of its usual size. [top]: its upper edge, [pictureHeight]: its usual
 * height, both in pixels. Smaller than [TYPING_SCALE] where the messages, from [textTop] on, would lie over a face.
 */
fun typingScale(top: Float, pictureHeight: Float, textTop: Float): Float =
    if (pictureHeight <= 0f) TYPING_SCALE else ((textTop - top) / (pictureHeight * FACE_BOTTOM)).coerceIn(MIN_TYPING_SCALE, TYPING_SCALE)

internal const val TYPING_SCALE = 0.7f
private const val MIN_TYPING_SCALE = 0.25f

/** The part of a portrait's height that a face takes, from the top of the picture to the chin. */
private const val FACE_BOTTOM = 0.48f

/** How solid the dark color over the picture is at [y], in pixels. */
data class ShadeStop(val y: Float, val alpha: Float)

/**
 * The one half-clear layer over the picture, from top to bottom: dark behind the top bar, behind the messages and behind the message
 * box, so that all text can be read on any picture, clear over the face in Half screen, and solid where the picture ends. [rest]:
 * how far Full screen is at rest, where it looks as Half screen does, from 0 to 1. [typing]: how far the picture has got smaller for the
 * keyboard, from 0 to 1. Every look is as Half screen then, with messages that begin higher, and the blurred picture goes on below.
 */
fun pictureShade(messages: MessageLook, room: TextRoom, places: PicturePlaces, rest: Float = 0f, typing: Float = 0f): List<ShadeStop> {
    val full = { shadeOf(messages, room, places) }
    val half = { shadeOf(messages, TextRoom.HalfScreen, places) }
    val closed = { if (room == TextRoom.HalfScreen) half() else between(full, half, rest) }
    return between(closed, { shadeOf(messages, TextRoom.HalfScreen, places, isTyping = true) }, typing)
}

/** [from] at 0, [to] at 1, and each point between both on the way there. */
private fun between(from: () -> List<ShadeStop>, to: () -> List<ShadeStop>, part: Float): List<ShadeStop> {
    if (part <= 0f) return from()
    val end = to()
    if (part >= 1f) return end
    val start = from()
    return (start + end).map { it.y }.distinct().sorted()
        .map { y -> ShadeStop(y, start.alphaAt(y) * (1 - part) + end.alphaAt(y) * part) }
}

private fun shadeOf(messages: MessageLook, room: TextRoom, places: PicturePlaces, isTyping: Boolean = false): List<ShadeStop> {
    val dim = when {
        messages == MessageLook.Boxes -> BOXES_DIM
        room == TextRoom.FullScreen -> IMMERSION_FULL_DIM
        else -> IMMERSION_HALF_DIM
    }
    val parts = listOf(
        topBar(messages, room, dim, places),
        if (room == TextRoom.FullScreen) listOf(ShadeStop(0f, dim)) else {
            (if (isTyping) typingTextTop(places) else textTop(places)).let { listOf(ShadeStop(it - TEXT_RAMP_DP * places.dp, 0f), ShadeStop(it, dim)) }
        },
        inputBar(places.inputTop, places.dp),
        if (isTyping) listOf(ShadeStop(0f, 0f)) else {
            listOf(ShadeStop(places.pictureBottom * (1 - PICTURE_FADE), 0f), ShadeStop(places.pictureBottom, 1f))
        }
    )
    return darkest(parts, places.height)
}

/**
 * How dark the layer over the user's own background is, for a picture whose lighter parts are this bright (0 to 1): as dark as the page's over
 * SillyTavern's background, and on a brighter picture as much darker as light text without a card needs (4.5:1).
 */
fun backgroundDim(brightness: Float): Float =
    ((brightness - TEXT_GROUND) / (brightness - DARK_GROUND)).takeIf { brightness > TEXT_GROUND }?.coerceAtLeast(BACKGROUND_DIM) ?: BACKGROUND_DIM

/**
 * The one half-clear layer over the user's own background, [dim] dark (see [backgroundDim]), and darker behind the top
 * bar and the message box. All in pixels from the top of the app shell, [height] tall; [barBottom], [inputTop] and [dp]: see [PicturePlaces].
 */
fun backgroundShade(height: Float, barBottom: Float, inputTop: Float, dp: Float, dim: Float): List<ShadeStop> = darkest(
    listOf(barOverStrip(dim, barBottom), listOf(ShadeStop(0f, dim)), inputBar(inputTop, dp, from = dim)),
    height
)

/** At each point the darkest of [parts], from 0 to [height]. */
private fun darkest(parts: List<List<ShadeStop>>, height: Float): List<ShadeStop> =
    (parts.flatten().map { it.y } + 0f + height)
        .filter { it in 0f..height }.distinct().sorted()
        .map { y -> ShadeStop(y, parts.maxOf { it.alphaAt(y) }) }

/** [from]: how dark it is above. */
private fun inputBar(inputTop: Float, dp: Float, from: Float = 0f): List<ShadeStop> =
    listOf(ShadeStop(inputTop - INPUT_RAMP_DP * dp, from), ShadeStop(inputTop, INPUT_DIM))

/**
 * Where the page has a dark strip right under the bar, the bar is as dark as that strip's upper edge over [dim], so no line shows
 * between them.
 */
private fun barOverStrip(dim: Float, barBottom: Float): List<ShadeStop> =
    listOf(ShadeStop(barBottom, 1 - (1 - STRIP) * (1 - dim)), ShadeStop(barBottom + 1, 0f))

/** In Full screen the page has a strip under the bar. */
private fun topBar(messages: MessageLook, room: TextRoom, dim: Float, places: PicturePlaces): List<ShadeStop> =
    if (room == TextRoom.FullScreen) {
        barOverStrip(dim, places.barBottom)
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

/** What `clean-theme.css` has over SillyTavern's own background (`.tt-has-bg #chat`). */
private const val BACKGROUND_DIM = 0.45f

/** The brightest gray that the page's light text (94 % white) is readable on, and the dark layer's own (`BackgroundDark`). */
private const val TEXT_GROUND = 0.42f
private const val DARK_GROUND = 0.06f

/** The upper edge of the strip in `clean-theme.css` (`:is(.tt-vn-full, .tt-own-bg) #sheld::before`). */
private const val STRIP = 0.62f

private const val BAR_RAMP_DP = 32f
private const val TEXT_RAMP_DP = 56f
private const val INPUT_RAMP_DP = 24f

/** The part of the picture's height in which it goes over into the background. */
private const val PICTURE_FADE = 0.25f
