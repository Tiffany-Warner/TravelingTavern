package com.tiffles.travelingtavern.data.voice

import java.io.File

/** Fetches a voice's sample that its service has ready. */
interface SampleDownloader {
    /** Saves what is at [url] in [file]; throws an [java.io.IOException] when it can't. */
    suspend fun download(url: String, file: File)
}
