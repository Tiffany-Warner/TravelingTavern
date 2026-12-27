package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.pictures.OwnPicture
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureResult
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureWish

/** Pictures made for a character's own picture. Until the character is saved, SillyTavern has nothing of them. */
interface OwnPictureRepository {
    /**
     * Makes one picture, named [id] by the caller, and waits for it, which can take many minutes. Never tried again by itself.
     * Cancelling the call stops it.
     */
    suspend fun make(id: String, wish: OwnPictureWish): OwnPictureResult

    /** Stops picture [id]. True when a service had been asked for it, or nobody can tell: it may still charge. */
    suspend fun stop(id: String): Boolean

    /** Writes [picture] to a file that can be cropped and saved like a picked photo; its address, or null when that failed. */
    suspend fun asFile(picture: OwnPicture): String?
}
