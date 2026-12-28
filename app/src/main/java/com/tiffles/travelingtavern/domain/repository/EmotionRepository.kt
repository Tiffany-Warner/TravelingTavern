package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.expressions.ChatEmotion
import com.tiffles.travelingtavern.domain.model.expressions.EmotionPreparation
import kotlinx.coroutines.flow.Flow

/**
 * The emotions of a character's replies. SillyTavern works them out with its own small model on the user's computer, never with an
 * AI service. The first time on a server it downloads that model.
 */
interface EmotionRepository {

    /** What there is to say about getting that model on the server in use; null: nothing. */
    val preparation: Flow<EmotionPreparation?>

    /**
     * While this is collected, the page asks for the emotion of character [characterId]'s newest reply in the open chat: once for
     * each text, and never while a reply is written.
     */
    fun emotionsOf(characterId: String): Flow<ChatEmotion>

    /** Has SillyTavern get its model, unless it is known to have it on this server or was asked already. Doesn't wait for it. */
    fun prepareOnce()

    /** The same after it didn't work: the user tapped Try again. */
    fun prepareAgain()
}
