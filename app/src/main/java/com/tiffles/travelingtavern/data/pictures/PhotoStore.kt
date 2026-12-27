package com.tiffles.travelingtavern.data.pictures

import java.io.File

/** Where the phone keeps photos, and its clipboard. Both throw when Android refuses. */
interface PhotoStore {
    /** Adds [file] to the phone's photos as [name]. */
    suspend fun add(file: File, name: String)

    /** Puts [file], which must be in [CLIPBOARD_FOLDER], on the clipboard. */
    suspend fun putOnClipboard(file: File)

    companion object {
        /** In the app's cache; the only folder that other apps can be given a file of (`res/xml/copied_pictures.xml`). */
        const val CLIPBOARD_FOLDER = "copied-pictures"
    }
}
