package com.tiffles.travelingtavern.domain.model.characters

import com.tiffles.travelingtavern.domain.SOME_CITIES
import org.junit.Assert.assertEquals
import org.junit.Test

class CitySuggestionsTest {

    private fun suggested(about: String, name: String = "Haru") = suggestCities(SOME_CITIES, about, name).map { it.name }
    private val none = emptyList<String>()

    @Test
    fun `whole words with the same capitals`() {
        assertEquals(listOf("Tokyo"), suggested("Haru lives in Tokyo."))
        assertEquals(listOf("Tokyo"), suggested("Tokyo"))
        assertEquals(listOf("Osaka"), suggested("He misses Osaka's summers"))
        assertEquals(listOf("New York"), suggested("a New York apartment"))
        listOf("", "tokyo", "TOKYO", "Tokyoite", "NeoTokyo", "Tokyo2", "New\nYork").forEach { assertEquals(it, none, suggested(it)) }
        assertEquals("a later whole word counts", listOf("Tokyo"), suggested("Tokyoites love Tokyo"))
    }

    @Test
    fun `a country counts only with a single time zone, for its zone's own city`() {
        assertEquals(listOf("Tokyo"), suggested("Born in Japan"))
        assertEquals(listOf("Paris"), suggested("A chef from France"))
        listOf("Australia", "Canada", "United States").forEach { assertEquals(it, none, suggested("Born in $it")) }
        assertEquals("the same place once", listOf("Singapore"), suggested("Singapore, in Singapore"))
    }

    @Test
    fun `the longer name wins, so a part of it isn't read as another country`() {
        assertEquals(listOf("Malabo"), suggested("Equatorial Guinea"))
        assertEquals(listOf("Malabo", "Conakry"), suggested("From Equatorial Guinea to Guinea"))
    }

    @Test
    fun `the character's own name is skipped`() {
        assertEquals(none, suggested("Paris is a nurse", name = "Paris Hale"))
        assertEquals(listOf("Tokyo"), suggested("Paris moved to Tokyo", name = "PARIS"))
        assertEquals("only a whole word of the name", listOf("Paris"), suggested("Lives in Paris", name = "Parisa"))
    }

    @Test
    fun `at most three, in the order they appear, each once`() {
        assertEquals(listOf("Vienna", "Tokyo"), suggested("From Vienna to Tokyo, and back to Vienna"))
        assertEquals(listOf("Sydney", "Osaka", "Toronto"), suggested("Sydney, Osaka, Toronto, Tokyo and Vienna"))
    }
}
