package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionChange
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionFile
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionsResult

/** A character's expression pictures in SillyTavern, one per emotion. Files with other names are never shown, changed or deleted. */
interface ExpressionRepository {

    /** [hadSome]: some were shown a moment ago. "None" is then asked twice, as SillyTavern says it too when it couldn't look. */
    suspend fun load(characterId: String, hadSome: Boolean): ExpressionsResult

    /**
     * Sends [file] once, as the picture for [emotion]. When that one is there already and the user hasn't been told that it is
     * replaced ([mayReplace] false), nothing is sent. Without a clear answer, SillyTavern's list tells whether it was added.
     */
    suspend fun add(characterId: String, emotion: Emotion, file: ExpressionFile, mayReplace: Boolean): ExpressionChange

    /** Deletes every file of [picture], the character's for [emotion]. */
    suspend fun remove(characterId: String, emotion: Emotion, picture: ExpressionPicture): ExpressionChange
}
