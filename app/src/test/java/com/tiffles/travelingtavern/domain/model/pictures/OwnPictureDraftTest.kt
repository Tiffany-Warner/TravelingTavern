package com.tiffles.travelingtavern.domain.model.pictures

import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnPictureDraftTest {

    @Test
    fun `the request has the name and the description, and works without a name`() {
        val prompt = OwnPictureDraft.prompt(CharacterCard(name = "Theo", description = "{{char}} has a beard."))
        assertTrue(prompt.user, "Theo" in prompt.user && "has a beard." in prompt.user)
        assertTrue(OwnPictureDraft.prompt(CharacterCard(description = "A beard.")).user.contains("the character"))
    }

    @Test
    fun `the instructions name no gender`() {
        assertFalse(Regex("""\b(he|she|his|her|him|hers|man|woman)\b""", RegexOption.IGNORE_CASE).containsMatchIn(OwnPictureDraft.INSTRUCTIONS))
    }

    @Test
    fun `an answer that is too long is shortened to its last whole sentence`() {
        val text = OwnPictureDraft.read("Red hair. " + "A long coat. ".repeat(200), "Theo", cutOff = false)
        assertTrue(text.length in 1_900..PictureWish.MAX_DESCRIPTION)
        assertTrue(text.endsWith("."))
        assertEquals("the character smiles.", OwnPictureDraft.read("{{char}} smiles.", "", cutOff = false))
    }
}
