package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.pictures.GalleryPicture
import com.tiffles.travelingtavern.domain.model.pictures.GalleryResult

/** All pictures SillyTavern has of a character. No chat is read or changed here. */
interface GalleryRepository {
    suspend fun load(characterId: String): GalleryResult

    /** Deletes the file of [picture] on SillyTavern. True once it is gone, also when it was gone before. */
    suspend fun delete(picture: GalleryPicture): Boolean
}
