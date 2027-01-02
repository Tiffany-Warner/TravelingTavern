package com.tiffles.travelingtavern.domain.model.characters

import com.tiffles.travelingtavern.domain.SOME_CITIES
import org.junit.Assert.assertEquals
import org.junit.Test

class CitySuggestionsTest {

    private fun suggested(about: String, name: String = "Haru") = suggestCities(SOME_CITIES, about, name).map { it.name }
    private val none = emptyList<String>()

    @Test
    fun `a city is found only as a whole word with the same capitals`() {
        assertEquals(listOf("Tokyo"), suggested("Haru lives in Tokyo."))
        assertEquals(listOf("Tokyo"), suggested("Tokyo"))
        assertEquals(listOf("Osaka"), suggested("He misses Osaka's summers"))
        assertEquals(listOf("New York"), suggested("a New York apartment"))
        listOf("", "tokyo", "TOKYO", "Tokyoite", "NeoTokyo", "Tokyo2", "New\nYork").forEach { assertEquals(it, none, suggested(it)) }
        assertEquals("a later whole word counts", listOf("Tokyo"), suggested("Tokyoites love Tokyo"))
    }

    @Test
    fun `a country suggests its main city only when it has a single time zone`() {
        assertEquals(listOf("Tokyo"), suggested("Born in Japan"))
        assertEquals(listOf("Paris"), suggested("A chef from France"))
        listOf("Australia", "Canada", "United States").forEach { assertEquals(it, none, suggested("Born in $it")) }
        assertEquals("the same place once", listOf("Singapore"), suggested("Singapore, in Singapore"))
    }

    @Test
    fun `a country named next to one of its cities suggests only that city`() {
        assertEquals(listOf("Osaka"), suggested("Osaka, Japan"))
        assertEquals(listOf("Osaka"), suggested("Japan is home; Osaka most of all"))
        assertEquals(listOf("Osaka", "Paris"), suggested("From Osaka, Japan to France"))
    }

    @Test
    fun `Germany has one time zone, whatever the phone lists`() {
        val german = listOf(City("Europe/Berlin", "Berlin", "Germany"), City("Europe/Busingen", "Busingen", "Germany"))
        assertEquals(listOf("Berlin"), suggestCities(german, "from Germany", "Haru").map { it.name })
        assertEquals(listOf("Busingen"), suggestCities(german, "from Busingen", "Haru").map { it.name })
    }

    @Test
    fun `cities are found with or without accents`() {
        assertEquals(listOf("São Paulo"), suggested("Lives in Sao Paulo"))
        val plain = listOf(City("America/Sao_Paulo", "Sao Paulo", "Brazil"))
        assertEquals(plain, suggestCities(plain, "Vive em São Paulo.", "João"))
        assertEquals(none, suggestCities(plain, "são paulo", "João").map { it.name })
    }

    @Test
    fun `places that are also ordinary words or names aren't suggested, but their country is`() {
        val places = listOf(
            City("Indian/Christmas", "Christmas", "Christmas Island"), City("Pacific/Easter", "Easter", "Chile"),
            City("Antarctica/Troll", "Troll", "Antarctica"), City("Antarctica/Casey", "Casey", "Antarctica"),
            City("Indian/Reunion", "Réunion", "Réunion"),
            City("Asia/Oral", "Oral", "Kazakhstan"), City("America/Resolute", "Resolute", "Canada")
        )
        assertEquals(none, suggestCities(places, "Loves Christmas and Easter. A Troll called Casey. Reunion after ten years. Oral history. Resolute.", "Haru").map { it.name })
        assertEquals(places.take(1), suggestCities(places, "Born on Christmas Island", "Haru"))
    }

    @Test
    fun `Equatorial Guinea isn't also read as Guinea`() {
        assertEquals(listOf("Malabo"), suggested("Equatorial Guinea"))
        assertEquals(listOf("Malabo", "Conakry"), suggested("From Equatorial Guinea to Guinea"))
    }

    @Test
    fun `New Jersey isn't read as Jersey, nor Northern Ireland as Ireland`() {
        val places = SOME_CITIES + City("Europe/Jersey", "Jersey", "Jersey") + City("Europe/Dublin", "Dublin", "Ireland")
        fun names(about: String) = suggestCities(places, about, "Haru").map { it.name }
        listOf("New Jersey", "Papua New Guinea", "Northern Ireland").forEach { assertEquals(it, none, names("Born in $it.")) }
        assertEquals(listOf("Jersey", "Dublin", "Tokyo"), names("Jersey, then Ireland, New Jersey and Tokyo"))
    }

    @Test
    fun `a city in the character's own name isn't suggested`() {
        assertEquals(none, suggested("Paris is a nurse", name = "Paris Hale"))
        assertEquals(listOf("Tokyo"), suggested("Paris moved to Tokyo", name = "PARIS"))
        assertEquals("only a whole word of the name", listOf("Paris"), suggested("Lives in Paris", name = "Parisa"))
    }

    @Test
    fun `at most three cities are suggested, in the order they appear and without repeats`() {
        assertEquals(listOf("Vienna", "Tokyo"), suggested("From Vienna to Tokyo, and back to Vienna"))
        assertEquals(listOf("Sydney", "Osaka", "Toronto"), suggested("Sydney, Osaka, Toronto, Tokyo and Vienna"))
    }
}
