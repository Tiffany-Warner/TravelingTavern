package com.tiffles.travelingtavern.data.media

import com.tiffles.travelingtavern.domain.model.PhotoCrop
import java.io.IOException

/** Turns a picture picked on the phone into a small `data:` URL the page can upload. */
fun interface PictureEncoder {
    /** [uri] (a content or file URI) as a JPEG `data:` URL in [shape] (WebP for [PictureShape.Expression]), or null if it couldn't be read. Throws [TooManyPixels] for an [PictureShape.Expression] only. */
    suspend fun encode(uri: String, shape: PictureShape): String?
}

/** The picture has more pixels than the phone can safely decode. */
class TooManyPixels : IOException()

/** How a picked picture is prepared before it is sent. */
sealed interface PictureShape {
    /** Its own shape, scaled down: SillyTavern crops and resizes it itself (personas). */
    data object Original : PictureShape

    /**
     * The [crop] part the user framed (2:3, the crop screen), scaled to 512 × 768 ([CardCrop]): a
     * character card. SillyTavern keeps a character picture uploaded without a crop at the size it was sent.
     */
    data class Card(val crop: PhotoCrop) : PictureShape

    /** Only the [crop] part the user chose (the crop screen), scaled down like [Original] ([RegionCrop]). */
    data class Region(val crop: PhotoCrop) : PictureShape

    /** The [crop] part at its own size, at most [MAX_WIDTH] × [MAX_HEIGHT], with its see-through parts: an expression picture. */
    data class Expression(val crop: PhotoCrop) : PictureShape {
        companion object {
            const val MAX_WIDTH = 1080
            const val MAX_HEIGHT = 1620

            /** The largest cameras of phones make 200 megapixels. More could fill the phone's memory while it is made smaller. */
            private const val MAX_PIXELS = 210_000_000L

            fun isTooLarge(width: Int, height: Int): Boolean = width.toLong() * height > MAX_PIXELS
        }
    }
}
