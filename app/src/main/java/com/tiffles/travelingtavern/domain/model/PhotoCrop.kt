package com.tiffles.travelingtavern.domain.model

/**
 * The part of a picture to keep, as fractions of its width ([left], [right]) and height ([top],
 * [bottom]), each 0 to 1. Fractions rather than pixels, so the same crop fits the picture at any
 * size it is decoded at.
 */
data class PhotoCrop(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        require(left in 0f..1f && right in 0f..1f && top in 0f..1f && bottom in 0f..1f) { "Crop outside the picture" }
        require(left < right && top < bottom) { "Empty crop" }
    }

    companion object {
        /** The whole picture. */
        val Full = PhotoCrop(0f, 0f, 1f, 1f)
    }
}
