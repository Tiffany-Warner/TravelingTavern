package com.tiffles.travelingtavern.data.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PhoneVoiceListTest {

    private fun voice(id: String, tag: String) = EngineVoice(id, Locale.forLanguageTag(tag))
    private fun list(voices: List<EngineVoice>, phone: Locale = Locale.UK) = phoneVoicesOf(voices, phone) { it.toLanguageTag() }

    @Test
    fun `the phone's language comes first, its own country before others, whatever the engine's order`() {
        val voices = listOf(voice("f1", "fr-FR"), voice("u2", "en-US"), voice("d1", "de-DE"), voice("g1", "en-GB"), voice("u1", "en-US"))
        val expected = listOf("g1", "u1", "u2", "d1", "f1")
        assertEquals(expected, list(voices).all.map { it.id })
        assertEquals(expected, list(voices.reversed()).all.map { it.id })
        assertEquals(listOf(1, 2, 3, 4, 5), list(voices).all.map { it.number })
        assertEquals("en-GB", list(voices).all.first().language)
    }

    @Test
    fun `languages with three letters are the same languages`() {
        @Suppress("DEPRECATION") // Nothing else makes a locale with a three-letter country, as those engines do.
        val scottish = Locale("eng", "GBR")
        val list = list(listOf(voice("f", "fr-FR"), EngineVoice("s", scottish)))
        assertEquals(listOf("s", "f"), list.all.map { it.id })
        assertEquals("en-GB", list.all.first().language)
        assertTrue(list.hasPhoneLanguage)
    }

    @Test
    fun `it says when there is no voice for the phone's language`() {
        assertFalse(list(listOf(voice("f", "fr-FR"))).hasPhoneLanguage)
        assertFalse(list(emptyList()).hasPhoneLanguage)
    }
}
