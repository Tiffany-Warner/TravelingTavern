package com.tiffles.travelingtavern.data.media

/** Turns a picture picked on the phone into a small `data:` URL the page can upload. */
fun interface PictureEncoder {
    /** [uri] (a content URI) as a JPEG `data:` URL in [shape], or null if it couldn't be read. */
    suspend fun encode(uri: String, shape: PictureShape): String?
}

/** How a picked picture is prepared before it is sent. */
enum class PictureShape {
    /** Its own shape, scaled down: SillyTavern crops and resizes it itself (personas). */
    Original,

    /**
     * Center-cropped to 2:3 and scaled to 512 × 768 ([CardCrop]): a character card. SillyTavern
     * keeps a character picture uploaded without a crop at the size it was sent.
     */
    Card
}
