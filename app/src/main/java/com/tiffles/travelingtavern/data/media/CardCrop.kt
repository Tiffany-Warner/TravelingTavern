package com.tiffles.travelingtavern.data.media

import com.tiffles.travelingtavern.domain.model.PhotoCrop
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * How to fit a picture to a character card ([WIDTH] × [HEIGHT], SillyTavern's `AVATAR_WIDTH` /
 * `AVATAR_HEIGHT`): scale it to [scaledWidth] × [scaledHeight] so the framed part covers the card,
 * then crop the card's size at ([left], [top]).
 */
data class CardCrop(val scaledWidth: Int, val scaledHeight: Int, val left: Int, val top: Int) {

    companion object {
        const val WIDTH = 512
        const val HEIGHT = 768

        /**
         * The crop for the [framed] part of a [width] × [height] picture (both at least 1). The
         * card is centered on that part (the crop screen frames 2:3, so it is the whole part, give
         * or take a pixel of rounding) and never reaches past the picture's edges. The whole
         * picture ([PhotoCrop.Full]) gives a plain center crop. A part smaller than the card (a small
         * picture, or a close zoom) is enlarged to it.
         */
        fun of(width: Int, height: Int, framed: PhotoCrop = PhotoCrop.Full): CardCrop {
            val framedWidth = width * (framed.right - framed.left).toDouble()
            val framedHeight = height * (framed.bottom - framed.top).toDouble()
            val scale = max(WIDTH / framedWidth, HEIGHT / framedHeight)
            // Rounding may land a pixel short of the card; never go below it.
            val scaledWidth = (width * scale).roundToInt().coerceAtLeast(WIDTH)
            val scaledHeight = (height * scale).roundToInt().coerceAtLeast(HEIGHT)
            val centerX = (framed.left + framed.right) / 2.0 * scaledWidth
            val centerY = (framed.top + framed.bottom) / 2.0 * scaledHeight
            return CardCrop(
                scaledWidth = scaledWidth,
                scaledHeight = scaledHeight,
                left = (centerX - WIDTH / 2.0).toInt().coerceIn(0, scaledWidth - WIDTH),
                top = (centerY - HEIGHT / 2.0).toInt().coerceIn(0, scaledHeight - HEIGHT)
            )
        }
    }
}
