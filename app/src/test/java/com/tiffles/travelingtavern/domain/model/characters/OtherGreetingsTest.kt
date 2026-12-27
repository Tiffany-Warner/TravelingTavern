package com.tiffles.travelingtavern.domain.model.characters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OtherGreetingsTest {

    private val original = CharacterCard(otherGreetings = listOf("a", "b"))

    private fun toSave(vararg greetings: String) = original.copy(otherGreetings = greetings.toList()).greetingsChangedFrom(original)

    @Test
    fun `unchanged greetings, or only empty ones added, save nothing`() {
        assertNull(toSave("a", "b"))
        assertNull(toSave("a", "b", "", " \n"))
    }

    @Test
    fun `a change saves the whole list in order, without the empty ones`() {
        assertEquals(listOf("a", "b", "c"), toSave("a", " ", "b", "c"))
        assertEquals(listOf("b", "a"), toSave("b", "a"))
    }

    @Test
    fun `clearing all saves an empty list`() {
        assertEquals(emptyList<String>(), toSave())
        assertEquals(emptyList<String>(), toSave("", " "))
    }

    @Test
    fun `when the card's list isn't known the same list is saved again`() {
        assertEquals(listOf("a", "b"), original.greetingsChangedFrom(original, unsure = true))
    }

    @Test
    fun `greetings the app couldn't read are never saved`() {
        val unread = CharacterCard(otherGreetings = null)
        assertNull(unread.greetingsChangedFrom(unread, unsure = true))
    }
}
