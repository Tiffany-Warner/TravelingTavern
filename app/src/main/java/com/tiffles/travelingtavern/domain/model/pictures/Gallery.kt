package com.tiffles.travelingtavern.domain.model.pictures

/**
 * A picture SillyTavern has of a character. [file]: its plain path, as SillyTavern deletes it. [path]: the same as its address
 * needs it, for saving and copying. [url]: its whole address. [toString] shows nothing of it.
 */
data class GalleryPicture(val file: String, val path: String, val url: String) {
    override fun toString() = "GalleryPicture"
}

/** What came of reading a character's gallery. */
sealed interface GalleryResult {
    /** All of them, newest first. Empty: there are none. */
    data class Loaded(val pictures: List<GalleryPicture>) : GalleryResult

    data object NoAnswer : GalleryResult
    data object LoginRefused : GalleryResult

    /** SillyTavern answered with an error. */
    data object Failed : GalleryResult
}
