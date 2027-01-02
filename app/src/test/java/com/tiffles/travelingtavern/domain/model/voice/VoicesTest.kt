package com.tiffles.travelingtavern.domain.model.voice

import com.tiffles.travelingtavern.domain.FakeVoiceRepository.Companion.voices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoicesTest {

    private val phone = voices("a", "b", "c")

    @Test
    fun `a character uses its own voice, else the default voice, else the first one`() {
        val choices = VoiceChoices(everyone = "b", characters = mapOf("Theo.png" to "c"))
        assertEquals("c", phone.forCharacter("Theo.png", choices)?.id)
        assertEquals("b", phone.forCharacter("Mira.png", choices)?.id)
        assertEquals("a", phone.forCharacter("Theo.png", VoiceChoices())?.id)
    }

    @Test
    fun `a chosen voice that no longer exists counts as not chosen`() {
        val choices = VoiceChoices(everyone = "b", characters = mapOf("Theo.png" to "gone"))
        assertEquals("b", phone.forCharacter("Theo.png", choices)?.id)
        assertNull(phone.ownVoice("Theo.png", choices))
        assertEquals("a", phone.forCharacter("Theo.png", choices.copy(everyone = "gone too"))?.id)
    }

    @Test
    fun `a phone without voices gives no character a voice`() {
        assertNull(voices().forCharacter("Theo.png", VoiceChoices(everyone = "b")))
    }
}
