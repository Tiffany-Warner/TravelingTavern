package com.tiffles.travelingtavern.domain.model.pictures

import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LooksDraftTest {

    private fun read(answer: String, cutOff: Boolean = false) = LooksDraft.read(answer, "Theo", cutOff)

    @Test
    fun `the request has the name and the description, with markers for the braces`() {
        val prompt = LooksDraft.prompt(CharacterCard(name = " Theo ", description = "{{char}} has a beard.\n", firstMessage = "Hello."))
        assertEquals("The character's name: Theo\n\nThe description:\n[CHAR] has a beard.", prompt.user)
        assertFalse("{{" in prompt.system)
    }

    @Test
    fun `an answer is used without its thinking, and with the name for the marker`() {
        assertEquals("Theo has a beard.", read("<think>Hm.</think>\n [CHAR] has a beard. "))
        assertEquals("", read("<think>Hm."))
        assertEquals("", read(" \n"))
    }

    @Test
    fun `an answer that is too long or cut off is shortened to its last whole sentence`() {
        assertEquals("A beard. Tall.", read("A beard. Tall. Wears gla", cutOff = true))
        assertEquals("", read("A beard and", cutOff = true))
        val long = read("Brown eyes. ".repeat(200))
        assertTrue(long.length <= PictureSettings.MAX_LOOKS)
        assertTrue(long.endsWith("eyes."))
    }
}
