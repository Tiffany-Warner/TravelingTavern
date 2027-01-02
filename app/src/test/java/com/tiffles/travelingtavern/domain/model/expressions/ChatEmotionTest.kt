package com.tiffles.travelingtavern.domain.model.expressions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ChatEmotionTest {

    @Test
    fun `each emotion is found by its name, and an unknown name counts as neutral`() {
        Emotion.entries.forEach { assertEquals(it, emotionOf(it.label, 0.9)) }
        assertEquals(Emotion.Joy, emotionOf("JOY", 0.9))
        assertEquals(Emotion.Neutral, emotionOf("smug", 0.9))
        assertEquals(Emotion.Neutral, emotionOf("", 0.9))
    }

    @Test
    fun `an emotion with a score under 0,12 is neutral`() {
        assertEquals(Emotion.Joy, emotionOf("joy", 0.12))
        assertEquals(Emotion.Neutral, emotionOf("joy", 0.119))
        assertEquals(Emotion.Neutral, emotionOf("joy", 0.0))
    }

    @Test
    fun `an emotion and its chat never show in toString`() = assertFalse("oy" in ChatEmotion("Joys chat", Emotion.Joy).toString())
}
