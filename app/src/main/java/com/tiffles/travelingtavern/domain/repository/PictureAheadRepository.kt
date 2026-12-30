package com.tiffles.travelingtavern.domain.repository

/** Loads pictures before they are needed. */
interface PictureAheadRepository {

    /** Loads the picture at [url] to the phone, only on Wi-Fi, and waits for it. */
    suspend fun loadAhead(url: String): LoadedAhead
}

/** How loading a picture ahead ended. */
enum class LoadedAhead { Done, Failed, NotOnWifi }
