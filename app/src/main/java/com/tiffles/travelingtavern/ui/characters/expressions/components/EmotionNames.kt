package com.tiffles.travelingtavern.ui.characters.expressions.components

import androidx.annotation.StringRes
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.expressions.Emotion

/** The name of an emotion, as the page shows it. */
@get:StringRes
internal val Emotion.nameRes: Int
    get() = when (this) {
        Emotion.Admiration -> R.string.emotion_admiration
        Emotion.Amusement -> R.string.emotion_amusement
        Emotion.Anger -> R.string.emotion_anger
        Emotion.Annoyance -> R.string.emotion_annoyance
        Emotion.Approval -> R.string.emotion_approval
        Emotion.Caring -> R.string.emotion_caring
        Emotion.Confusion -> R.string.emotion_confusion
        Emotion.Curiosity -> R.string.emotion_curiosity
        Emotion.Desire -> R.string.emotion_desire
        Emotion.Disappointment -> R.string.emotion_disappointment
        Emotion.Disapproval -> R.string.emotion_disapproval
        Emotion.Disgust -> R.string.emotion_disgust
        Emotion.Embarrassment -> R.string.emotion_embarrassment
        Emotion.Excitement -> R.string.emotion_excitement
        Emotion.Fear -> R.string.emotion_fear
        Emotion.Gratitude -> R.string.emotion_gratitude
        Emotion.Grief -> R.string.emotion_grief
        Emotion.Joy -> R.string.emotion_joy
        Emotion.Love -> R.string.emotion_love
        Emotion.Nervousness -> R.string.emotion_nervousness
        Emotion.Optimism -> R.string.emotion_optimism
        Emotion.Pride -> R.string.emotion_pride
        Emotion.Realization -> R.string.emotion_realization
        Emotion.Relief -> R.string.emotion_relief
        Emotion.Remorse -> R.string.emotion_remorse
        Emotion.Sadness -> R.string.emotion_sadness
        Emotion.Surprise -> R.string.emotion_surprise
        Emotion.Neutral -> R.string.emotion_neutral
    }
