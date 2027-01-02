package com.tiffles.travelingtavern.domain.model.characters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OtherGreetingsTest {

    private val original = CharacterCard(otherGreetings = listOf("a", "b"))

    private fun toSave(vararg greetings: String) = original.copy(otherGreetings = greetings.toList()).greetingsChangedFrom(original)

    @Test
    fun `nothing is saved when no greeting changed or only empty ones were added`() {
        assertNull(toSave("a", "b"))
        assertNull(toSave("a", "b", "", " \n"))
    }

    @Test
    fun `when a greeting changed, the whole list is saved in order without the empty ones`() {
        assertEquals(listOf("a", "b", "c"), toSave("a", " ", "b", "c"))
        assertEquals(listOf("b", "a"), toSave("b", "a"))
    }

    @Test
    fun `removing all greetings saves an empty list`() {
        assertEquals(emptyList<String>(), toSave())
        assertEquals(emptyList<String>(), toSave("", " "))
    }

    @Test
    fun `when it is unclear what the card holds, the same list is saved again`() {
        assertEquals(listOf("a", "b"), original.greetingsChangedFrom(original, unsure = true))
    }

    @Test
    fun `greetings that couldn't be read are never saved over`() {
        val unread = CharacterCard(otherGreetings = null)
        assertNull(unread.greetingsChangedFrom(unread, unsure = true))
    }
}
