package com.tiffles.travelingtavern.domain.model.lorebooks

import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestedLorebookNameTest {

    private fun suggest(name: String, existing: List<String> = listOf("Eldoria", "Café")) = SuggestedLorebookName.of(name, existing, "Lorebook")

    private fun assertSuggests(expected: String, name: String, taken: String? = null, existing: List<String> = listOf("Eldoria", "Café")) =
        assertEquals(name, SuggestedLorebookName(expected, taken), suggest(name, existing))

    @Test
    fun `the suggested name is the file's name without its ending`() {
        assertSuggests("Old Harbor", "Old Harbor.json")
        assertSuggests("Old Harbor", "Old Harbor.JSON")
        assertSuggests("Tales v1.2", "Tales v1.2.lorebook")
        assertSuggests("The Coast", " The Coast ")
        assertSuggests("Notes.txt", "Notes.txt")
        assertSuggests("ab", "a/b?.json")
    }

    @Test
    fun `a name that is taken gets the next free number, and the lorebook that has it is named`() {
        assertSuggests("Eldoria (2)", "Eldoria.json", taken = "Eldoria")
        assertSuggests("eldoria (2)", "eldoria.json", taken = "Eldoria")
        assertSuggests("CAFE (3)", "CAFE.json", taken = "Café", existing = listOf("Café", "Cafe (2)"))
    }

    @Test
    fun `a file name with nothing usable suggests the name Lorebook`() {
        listOf(".json", "", "???.json", "con.json", " . .json").forEach { assertSuggests("Lorebook", it) }
        assertSuggests("Lorebook (2)", ".json", taken = "lorebook", existing = listOf("lorebook"))
    }

    @Test
    fun `a long name is shortened to leave room for its number`() {
        val long = "a".repeat(100)
        assertSuggests(long, "a".repeat(120))
        assertSuggests("a".repeat(96) + " (2)", "a".repeat(120), taken = long, existing = listOf(long))
    }
}
