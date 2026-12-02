package com.tiffles.travelingtavern.domain.model.characters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterNameTest {

    @Test
    fun `a plain name is kept, trimmed`() {
        assertEquals("Ash", CharacterName.clean("  Ash "))
        assertEquals("Ash the Bold", CharacterName.clean("Ash the Bold"))
        assertEquals("Zoë 🌙", CharacterName.clean("Zoë 🌙"))
    }

    @Test
    fun `characters sanitize-filename removes are dropped from the name`() {
        assertEquals("Who", CharacterName.clean("Who?"))
        assertEquals("Dr Who", CharacterName.clean("Dr: Who"))
        assertEquals("ab", CharacterName.clean("a/\\?<>:*|\"b"))
        assertEquals("ab", CharacterName.clean("a\u0007\u0085b"))
    }

    @Test
    fun `trailing dots and spaces, dot-only and Windows reserved names are dropped`() {
        assertEquals("Ash", CharacterName.clean("Ash..."))
        assertEquals("Ash", CharacterName.clean("Ash. ?"))
        assertEquals("", CharacterName.clean(".."))
        assertEquals("", CharacterName.clean("con"))
        assertEquals("", CharacterName.clean("LPT1.txt"))
        assertEquals("Connor", CharacterName.clean("Connor"))
    }

    @Test
    fun `long names are cut to 255 UTF-8 bytes without splitting a character`() {
        assertEquals(255, CharacterName.clean("a".repeat(300)).length)
        val cut = CharacterName.clean("é".repeat(200))
        assertEquals(127, cut.length)
        assertTrue(cut.toByteArray(Charsets.UTF_8).size <= 255)
    }

    @Test
    fun `usable only when something is left after cleaning`() {
        assertFalse(CharacterName.isUsable(""))
        assertFalse(CharacterName.isUsable("   "))
        assertFalse(CharacterName.isUsable("??::"))
        assertFalse(CharacterName.isUsable("nul"))
        assertTrue(CharacterName.isUsable("Ash"))
    }

    @Test
    fun `saved-as hint only when SillyTavern would change more than the outer spaces`() {
        assertNull(CharacterName.savedAs("Ash"))
        assertNull(CharacterName.savedAs("  Ash  "))
        assertNull(CharacterName.savedAs("???"))
        assertEquals("Who", CharacterName.savedAs("Who?"))
    }
}
