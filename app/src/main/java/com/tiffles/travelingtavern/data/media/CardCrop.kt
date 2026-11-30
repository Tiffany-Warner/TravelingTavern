package com.tiffles.travelingtavern.data.media

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * How to fit a picture to a character card ([WIDTH] × [HEIGHT], SillyTavern's `AVATAR_WIDTH` /
 * `AVATAR_HEIGHT`): scale it to [scaledWidth] × [scaledHeight] so it covers the card, then crop
 * the card's size at ([left], [top]), centered.
 */
data class CardCrop(val scaledWidth: Int, val scaledHeight: Int, val left: Int, val top: Int) {

    companion object {
        const val WIDTH = 512
        const val HEIGHT = 768

        /** The crop for a [width] × [height] picture (both at least 1). */
        fun of(width: Int, height: Int): CardCrop {
            val scale = max(WIDTH.toDouble() / width, HEIGHT.toDouble() / height)
            // Rounding may land a pixel short of the card; never go below it.
            val scaledWidth = (width * scale).roundToInt().coerceAtLeast(WIDTH)
            val scaledHeight = (height * scale).roundToInt().coerceAtLeast(HEIGHT)
            return CardCrop(
                scaledWidth = scaledWidth,
                scaledHeight = scaledHeight,
                left = (scaledWidth - WIDTH) / 2,
                top = (scaledHeight - HEIGHT) / 2
            )
        }
    }
}
