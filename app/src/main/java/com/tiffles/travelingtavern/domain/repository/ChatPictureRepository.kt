package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.MomentToCheck
import com.tiffles.travelingtavern.domain.model.pictures.OpenPicture
import com.tiffles.travelingtavern.domain.model.pictures.PictureCardTap
import com.tiffles.travelingtavern.domain.model.pictures.PictureRemoval
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.PictureToChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.domain.model.pictures.UndescribedMoment
import kotlinx.coroutines.flow.Flow

/** Pictures in the chat. SillyTavern's page makes them one at a time, shows how that goes, and adds them to their chat. */
interface ChatPictureRepository {
    /** A picture is being made, in whatever chat. */
    val isMaking: Flow<Boolean>

    /** The moment that couldn't be described in the open chat, while its card shows. */
    val undescribed: Flow<UndescribedMoment?>

    /** What the chat's AI wrote for a picture in the open chat, until the user made it or dropped it. */
    val toCheck: Flow<MomentToCheck?>

    /** Taps on a picture in the chat. */
    val opened: Flow<OpenPicture>

    /** Taps on a picture's card, or on the button under a reply, that the app has to answer. */
    val cardTaps: Flow<PictureCardTap>

    /** Asks for a picture in [chat], which must be the open one. Returns once it is begun; never tried again by itself. */
    suspend fun make(chat: ChatRef, wish: PictureWish): PictureStart

    /** No picture is made of the [MomentToCheck] with [id]. */
    suspend fun dropCheck(id: String)

    /**
     * Makes another picture that shows [shows], with the default profile and without the chat's AI. [picture]'s chat must be
     * the open one. Returns once it is begun, as [make].
     */
    suspend fun change(picture: PictureToChange, shows: String): PictureStart

    /** [picture]'s message shows its picture [OpenPicture.index] from now on, in the chat too. */
    suspend fun show(picture: OpenPicture)

    /** Deletes the picture that shows, in the chat and then its file. */
    suspend fun delete(picture: OpenPicture): PictureRemoval

    /** Shows [lines] on the card of [moment]: why it couldn't be described. */
    suspend fun explain(moment: UndescribedMoment, lines: List<String>)
}
