package com.tiffles.travelingtavern.ui.components

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.tiffles.travelingtavern.domain.model.PhotoCrop

/**
 * Where a picture sits under the crop screen's fixed frame: [zoom] (1 = the picture just covers
 * the frame) and the picture point at the frame's center ([centerX], [centerY], fractions of its
 * width and height). Fractions, not pixels, so the same crop survives a rotation or a new size.
 * Every function takes the picture's and the frame's width-to-height ratios.
 */
data class CropFrame(val zoom: Float = 1f, val centerX: Float = 0.5f, val centerY: Float = 0.5f) {

    /** The part of the picture inside the frame, as fractions of its width and height. */
    fun visible(imageAspect: Float, frameAspect: Float): Pair<Float, Float> =
        if (imageAspect > frameAspect) {
            frameAspect / imageAspect / zoom to 1f / zoom
        } else {
            1f / zoom to imageAspect / frameAspect / zoom
        }

    /** Moves the center so the frame never shows past the picture's edges. */
    fun clamped(imageAspect: Float, frameAspect: Float): CropFrame {
        val (width, height) = visible(imageAspect, frameAspect)
        return copy(
            centerX = centerX.coerceIn(width / 2, 1 - width / 2),
            centerY = centerY.coerceIn(height / 2, 1 - height / 2)
        )
    }

    /** After a drag of ([dx], [dy]) pixels across a frame [frameWidth] pixels wide: the picture follows the finger. */
    fun moved(dx: Float, dy: Float, frameWidth: Float, imageAspect: Float, frameAspect: Float): CropFrame {
        if (frameWidth <= 0f) return this
        val (width, height) = visible(imageAspect, frameAspect)
        val frameHeight = frameWidth / frameAspect
        return copy(centerX = centerX - dx * width / frameWidth, centerY = centerY - dy * height / frameHeight)
            .clamped(imageAspect, frameAspect)
    }

    /** After a pinch by [factor] around the frame's center, between 1 and [MAX_ZOOM]. */
    fun zoomed(factor: Float, imageAspect: Float, frameAspect: Float): CropFrame =
        copy(zoom = (zoom * factor).coerceIn(1f, MAX_ZOOM)).clamped(imageAspect, frameAspect)

    /** The part of the picture inside the frame. */
    fun crop(imageAspect: Float, frameAspect: Float): PhotoCrop {
        val frame = clamped(imageAspect, frameAspect)
        val (width, height) = visible(imageAspect, frameAspect)
        val left = (frame.centerX - width / 2).coerceIn(0f, 1f)
        val top = (frame.centerY - height / 2).coerceIn(0f, 1f)
        return PhotoCrop(
            left = left,
            top = top,
            right = (frame.centerX + width / 2).coerceIn(0f, 1f).coerceAtLeast(left + MIN_FRACTION),
            bottom = (frame.centerY + height / 2).coerceIn(0f, 1f).coerceAtLeast(top + MIN_FRACTION)
        )
    }

    companion object {
        const val MAX_ZOOM = 5f

        /**
         * The frame for a stored [crop], on a picture now [imageAspect] wide per unit of height:
         * the same center and, as far as the shape allows, the same width. If the picture changed
         * shape since, it is zoomed and moved just enough to keep the frame inside the picture.
         */
        fun fromCrop(crop: PhotoCrop, imageAspect: Float, frameAspect: Float): CropFrame {
            val fullWidth = CropFrame().visible(imageAspect, frameAspect).first
            val zoom = (fullWidth / (crop.right - crop.left)).coerceIn(1f, MAX_ZOOM)
            return CropFrame(
                zoom = zoom,
                centerX = (crop.left + crop.right) / 2,
                centerY = (crop.top + crop.bottom) / 2
            ).clamped(imageAspect, frameAspect)
        }

        /** Keeps a crop from rounding to nothing; far below a pixel of any real picture. */
        private const val MIN_FRACTION = 1e-4f

        val Saver: Saver<CropFrame, Any> = listSaver(
            save = { listOf(it.zoom, it.centerX, it.centerY) },
            restore = { CropFrame(zoom = it[0], centerX = it[1], centerY = it[2]) }
        )
    }
}
