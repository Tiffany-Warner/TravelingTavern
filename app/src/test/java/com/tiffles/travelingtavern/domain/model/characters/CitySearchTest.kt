package com.tiffles.travelingtavern.domain.model.characters

import com.tiffles.travelingtavern.domain.SOME_CITIES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CitySearchTest {

    private val search = CitySearch(SOME_CITIES)
    private fun names(query: String) = search.find(query)?.map { it.name }

    @Test
    fun `a city is found by the start of any of its words, without regard to capitals and accents`() {
        assertEquals(listOf("São Paulo"), names("sao"))
        assertEquals(listOf("São Paulo"), names("PÃU"))
        assertEquals(listOf("New York"), names("york"))
        assertEquals(listOf("New York"), names(" new  yo "))
        assertEquals("not the middle of a word", emptyList<String>(), names("ork"))
        assertEquals(listOf("St. John’s"), names("st johns"))
        assertEquals(listOf("St. John’s"), names("St. John's"))
    }

    @Test
    fun `a country finds all its cities, and city plus country finds that city`() {
        assertEquals(listOf("Adelaide", "Sydney", "Vienna"), names("austr"))
        assertEquals(listOf("Osaka", "Tokyo"), names("japan"))
        assertEquals(listOf("Osaka"), names("Osaka, Japan"))
        assertEquals("both words must fit", emptyList<String>(), names("Osaka Canada"))
    }

    /** Named as on a phone in Spanish: the other names don't depend on the language. */
    private val abroad = CitySearch(
        listOf(
            City("Africa/Abidjan", "Abiyán", "Côte d’Ivoire", region = "CI"),
            City("Europe/Amsterdam", "Ámsterdam", "Países Bajos", region = "NL"),
            City("Pacific/Auckland", "Auckland", "Nueva Zelanda", region = "NZ"),
            City("Europe/London", "Cardiff", "Reino Unido", isZoneCity = false, region = "GB"),
            City("Asia/Dubai", "Dubái", "Emiratos Árabes Unidos", region = "AE"),
            City("Europe/London", "Edinburgh", "Reino Unido", isZoneCity = false, region = "GB"),
            City("Europe/Istanbul", "Estambul", "Turquía", region = "TR"),
            City("Europe/London", "Glasgow", "Reino Unido", isZoneCity = false, region = "GB"),
            City("Africa/Kampala", "Kampala", "Uganda", region = "UG"),
            City("Europe/London", "Londres", "Reino Unido", region = "GB"),
            City("Europe/London", "Manchester", "Reino Unido", isZoneCity = false, region = "GB"),
            City("America/New_York", "Nueva York", "Estados Unidos", region = "US"),
            City("Europe/Prague", "Praga", "Chequia", region = "CZ"),
            City("Asia/Samarkand", "Samarcanda", "Uzbekistán", region = "UZ"),
            City("Asia/Seoul", "Seúl", "Corea del Sur", region = "KR")
        )
    )

    private fun abroad(query: String) = abroad.find(query)?.map { it.name }

    @Test
    fun `a country is also found by its short names, such as US and UK`() {
        listOf("US", "usa", "Usa", "u.s.", "U.S", "U.S.A.", "America", "amer", "United States of America", "york usa").forEach {
            assertEquals(it, listOf("Nueva York"), abroad(it))
        }
        val british = listOf("Cardiff", "Edinburgh", "Glasgow", "Londres", "Manchester")
        listOf("UK", "uk", "u.k.", "U.K", "Britain", "Great Britain").forEach { assertEquals(it, british, abroad(it)) }
        val others = mapOf(
            "UAE" to "Dubái", "u.a.e." to "Dubái", "holland" to "Ámsterdam", "NZ" to "Auckland", "Turkey" to "Estambul",
            "Czech Republic" to "Praga", "Ivory Coast" to "Abiyán"
        )
        others.forEach { (query, name) -> assertEquals(query, listOf(name), abroad(query)) }
    }

    @Test
    fun `England, Scotland and Wales each find only their own cities`() {
        assertEquals(listOf("Londres", "Manchester"), abroad("England"))
        assertEquals(listOf("Edinburgh", "Glasgow"), abroad("scotland"))
        assertEquals(listOf("Cardiff"), abroad("Wales"))
        assertEquals(emptyList<String>(), abroad("Glasgow, England"))
    }

    @Test
    fun `the first letters of a country's other name find nothing extra`() {
        assertEquals(listOf("Ámsterdam"), abroad("am"))
        assertEquals(listOf("Edinburgh"), abroad("ed"))
        listOf("en", "bri", "gre").forEach { assertEquals(it, emptyList<String>(), abroad(it)) }
        assertEquals(5, abroad("brit")?.size)
        assertEquals(listOf("Kampala", "Samarcanda"), listOf("ug", "uz").flatMap { abroad(it).orEmpty() })
    }

    @Test
    fun `a search without a match gives an empty list, and an empty search gives none`() {
        assertEquals(emptyList<String>(), names("Riverdale"))
        listOf("", "  ", "?", "'").forEach { assertNull(names(it)) }
    }
}
