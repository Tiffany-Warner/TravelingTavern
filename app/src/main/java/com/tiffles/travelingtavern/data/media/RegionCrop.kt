package com.tiffles.travelingtavern.data.media

import com.tiffles.travelingtavern.domain.model.PhotoCrop
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * How to decode the [PhotoCrop] part of a picture: scale the whole picture to [scaledWidth] ×
 * [scaledHeight], then keep the rectangle from ([left], [top]) to ([right], [bottom]) in scaled
 * pixels. The kept part's long edge is at most the given limit; a smaller part is never enlarged.
 */
data class RegionCrop(
    val scaledWidth: Int,
    val scaledHeight: Int,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    companion object {
        /** The region of a [width] × [height] picture (both at least 1) for [crop], its long edge at most [maxEdge]. */
        fun of(width: Int, height: Int, crop: PhotoCrop, maxEdge: Int): RegionCrop {
            val cropWidth = width * (crop.right - crop.left)
            val cropHeight = height * (crop.bottom - crop.top)
            val scale = min(1f, maxEdge / max(cropWidth, cropHeight))
            val scaledWidth = (width * scale).roundToInt().coerceAtLeast(1)
            val scaledHeight = (height * scale).roundToInt().coerceAtLeast(1)
            // Rounding must never leave an empty or out-of-bounds rectangle.
            val left = (crop.left * scaledWidth).roundToInt().coerceIn(0, scaledWidth - 1)
            val top = (crop.top * scaledHeight).roundToInt().coerceIn(0, scaledHeight - 1)
            return RegionCrop(
                scaledWidth = scaledWidth,
                scaledHeight = scaledHeight,
                left = left,
                top = top,
                right = (crop.right * scaledWidth).roundToInt().coerceIn(left + 1, scaledWidth),
                bottom = (crop.bottom * scaledHeight).roundToInt().coerceIn(top + 1, scaledHeight)
            )
        }
    }
}
