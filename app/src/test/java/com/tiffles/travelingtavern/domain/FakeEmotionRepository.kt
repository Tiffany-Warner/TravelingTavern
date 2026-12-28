package com.tiffles.travelingtavern.domain

import com.tiffles.travelingtavern.domain.model.expressions.ChatEmotion
import com.tiffles.travelingtavern.domain.model.expressions.EmotionPreparation
import com.tiffles.travelingtavern.domain.repository.EmotionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart

class FakeEmotionRepository : EmotionRepository {
    override val preparation = MutableStateFlow<EmotionPreparation?>(null)
    val emotions = MutableSharedFlow<ChatEmotion>(extraBufferCapacity = 8)

    /** The characters watched now, and how often watching began. */
    val watched = mutableListOf<String>()
    var starts = 0
    var onceAsked = 0
    var againAsked = 0

    override fun emotionsOf(characterId: String): Flow<ChatEmotion> = emotions
        .onStart {
            starts++
            watched += characterId
        }
        .onCompletion { watched -= characterId }

    override fun prepareOnce() {
        onceAsked++
    }

    override fun prepareAgain() {
        againAsked++
    }
}
