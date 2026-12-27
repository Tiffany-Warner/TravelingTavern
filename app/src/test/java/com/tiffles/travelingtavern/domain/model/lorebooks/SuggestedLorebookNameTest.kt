package com.tiffles.travelingtavern.domain.model.lorebooks

import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestedLorebookNameTest {

    private fun suggest(name: String, existing: List<String> = listOf("Eldoria", "Café")) = SuggestedLorebookName.of(name, existing, "Lorebook")

    private fun assertSuggests(expected: String, name: String, taken: String? = null, existing: List<String> = listOf("Eldoria", "Café")) =
        assertEquals(name, SuggestedLorebookName(expected, taken), suggest(name, existing))

    @Test
    fun `the file's name without its ending`() {
        assertSuggests("Old Harbor", "Old Harbor.json")
        assertSuggests("Old Harbor", "Old Harbor.JSON")
        assertSuggests("Tales v1.2", "Tales v1.2.lorebook")
        assertSuggests("The Coast", " The Coast ")
        assertSuggests("Notes.txt", "Notes.txt")
        assertSuggests("ab", "a/b?.json")
    }

    @Test
    fun `a taken name gets the next free number and says whose it is`() {
        assertSuggests("Eldoria (2)", "Eldoria.json", taken = "Eldoria")
        assertSuggests("eldoria (2)", "eldoria.json", taken = "Eldoria")
        assertSuggests("CAFE (3)", "CAFE.json", taken = "Café", existing = listOf("Café", "Cafe (2)"))
    }

    @Test
    fun `nothing usable left`() {
        listOf(".json", "", "???.json", "con.json", " . .json").forEach { assertSuggests("Lorebook", it) }
        assertSuggests("Lorebook (2)", ".json", taken = "lorebook", existing = listOf("lorebook"))
    }

    @Test
    fun `a long name leaves room for its number`() {
        val long = "a".repeat(100)
        assertSuggests(long, "a".repeat(120))
        assertSuggests("a".repeat(96) + " (2)", "a".repeat(120), taken = long, existing = listOf(long))
    }
}
