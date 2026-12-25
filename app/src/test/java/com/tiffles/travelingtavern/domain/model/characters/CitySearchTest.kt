package com.tiffles.travelingtavern.domain.model.characters

import com.tiffles.travelingtavern.domain.SOME_CITIES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CitySearchTest {

    private val search = CitySearch(SOME_CITIES)
    private fun names(query: String) = search.find(query)?.map { it.name }

    @Test
    fun `finds the start of any word, without capitals and accents`() {
        assertEquals(listOf("São Paulo"), names("sao"))
        assertEquals(listOf("São Paulo"), names("PÃU"))
        assertEquals(listOf("New York"), names("york"))
        assertEquals(listOf("New York"), names(" new  yo "))
        assertEquals("not the middle of a word", emptyList<String>(), names("ork"))
        assertEquals(listOf("St. John’s"), names("st johns"))
        assertEquals(listOf("St. John’s"), names("St. John's"))
    }

    @Test
    fun `finds countries, and a city with its country, in the list's order`() {
        assertEquals(listOf("Adelaide", "Sydney", "Vienna"), names("austr"))
        assertEquals(listOf("Osaka", "Tokyo"), names("japan"))
        assertEquals(listOf("Osaka"), names("Osaka, Japan"))
        assertEquals("both words must fit", emptyList<String>(), names("Osaka Canada"))
    }

    @Test
    fun `nothing found is not the same as nothing to look for`() {
        assertEquals(emptyList<String>(), names("Riverdale"))
        listOf("", "  ", "?", "'").forEach { assertNull(names(it)) }
    }
}
