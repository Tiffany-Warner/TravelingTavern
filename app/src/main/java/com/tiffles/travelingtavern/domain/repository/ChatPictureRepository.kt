package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.PictureCardTap
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.domain.model.pictures.UndescribedMoment
import kotlinx.coroutines.flow.Flow

/** Pictures in the chat. SillyTavern's page makes them one at a time, shows how that goes, and adds them to their chat. */
interface ChatPictureRepository {
    /** A picture is being made, in whatever chat. */
    val isMaking: Flow<Boolean>

    /** The moment that couldn't be described in the open chat, while its card shows. */
    val undescribed: Flow<UndescribedMoment?>

    /** Taps on a picture's card that the app has to answer. */
    val cardTaps: Flow<PictureCardTap>

    /** Asks for a picture in [chat], which must be the open one. Returns once it is begun; never tried again by itself. */
    suspend fun make(chat: ChatRef, wish: PictureWish): PictureStart

    /** Shows [lines] on the card of [moment]: why it couldn't be described. */
    suspend fun explain(moment: UndescribedMoment, lines: List<String>)
}
