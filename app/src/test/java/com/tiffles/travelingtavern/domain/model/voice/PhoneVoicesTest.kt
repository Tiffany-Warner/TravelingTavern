package com.tiffles.travelingtavern.domain.model.voice

import com.tiffles.travelingtavern.domain.FakeVoiceRepository.Companion.voices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneVoicesTest {

    private val phone = voices("a", "b", "c")

    @Test
    fun `the character's own voice, else the one for everyone, else the first`() {
        val choices = PhoneVoiceChoices(everyone = "b", characters = mapOf("Theo.png" to "c"))
        assertEquals("c", phone.forCharacter("Theo.png", choices)?.id)
        assertEquals("b", phone.forCharacter("Mira.png", choices)?.id)
        assertEquals("a", phone.forCharacter("Theo.png", PhoneVoiceChoices())?.id)
    }

    @Test
    fun `a voice that is gone counts as not chosen`() {
        val choices = PhoneVoiceChoices(everyone = "b", characters = mapOf("Theo.png" to "gone"))
        assertEquals("b", phone.forCharacter("Theo.png", choices)?.id)
        assertNull(phone.ownVoice("Theo.png", choices))
        assertEquals("a", phone.forCharacter("Theo.png", choices.copy(everyone = "gone too"))?.id)
    }

    @Test
    fun `a phone without voices has none for anyone`() {
        assertNull(voices().forCharacter("Theo.png", PhoneVoiceChoices(everyone = "b")))
    }
}
