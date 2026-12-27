package com.tiffles.travelingtavern.domain.repository

/** Takes pictures that SillyTavern has to the phone. [Boolean] answers: it worked. */
interface PhonePictureRepository {
    /** Puts the picture at [path] with the phone's photos. */
    suspend fun savePhoto(path: String): Boolean

    /** Puts the picture at [path] on the phone's clipboard. */
    suspend fun copy(path: String): Boolean
}
