package com.tiffles.travelingtavern.data.remote

import java.io.File

/** Fetches a picture that SillyTavern has. */
interface PictureDownloader {
    /** Saves the picture at [path] (`/user/images/…`) in [file]; throws an [java.io.IOException] when it can't. */
    suspend fun download(path: String, file: File)
}
