package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionZip
import com.tiffles.travelingtavern.domain.model.expressions.PickedExpression
import com.tiffles.travelingtavern.domain.model.expressions.ZipLook

/** Expression pictures on the phone, made ready to be sent. Nothing is sent here. */
interface PickedExpressionRepository {

    /** Whether the picture at [uri] moves: it is then sent as it is, without the crop screen. */
    suspend fun isMoving(uri: String): Boolean

    /** The picture at [uri]: the [crop] part made small enough, or the file as it is when it moves. */
    suspend fun read(uri: String, crop: PhotoCrop): PickedExpression

    /** Reads the ZIP file at [uri] once, to its end. */
    suspend fun lookInside(uri: String): ZipLook

    /**
     * Gives [onPicture] the pictures of [zip] for the [wanted] emotions, one after another, until it returns false. False when the
     * file couldn't be read to the last of them.
     */
    suspend fun eachIn(zip: ExpressionZip, wanted: Set<Emotion>, onPicture: suspend (Emotion, PickedExpression) -> Boolean): Boolean

    /** Whether the picture from SillyTavern that was shown from [url] moves; false also when the phone doesn't have it any more. */
    suspend fun isShownOneMoving(url: String): Boolean
}
