package com.tiffles.travelingtavern.data.media

import com.tiffles.travelingtavern.domain.model.PhotoCrop

/** Turns a picture picked on the phone into a small `data:` URL the page can upload. */
fun interface PictureEncoder {
    /** [uri] (a content or file URI) as a JPEG `data:` URL in [shape], or null if it couldn't be read. */
    suspend fun encode(uri: String, shape: PictureShape): String?
}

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
}
