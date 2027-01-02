package com.tiffles.travelingtavern.domain.model.characters

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.Collator
import java.util.Locale

class CountryTest {

    private val perth = City("Australia/Perth", "Perth", "Australien", region = "AU")
    private val sydney = City("Australia/Sydney", "Sydney", "Australien", region = "AU")
    private val vienna = City("Europe/Vienna", "Wien", "Österreich", region = "AT")
    private val harare = City("Africa/Harare", "Harare", "Simbabwe", region = "ZW")
    private val nowhere = City("Etc/Nowhere", "Nowhere", "")

    @Test
    fun `countries are sorted as the language sorts, with their cities in the list's order`() {
        val countries = citiesByCountry(listOf(harare, nowhere, perth, sydney, vienna), Collator.getInstance(Locale.GERMAN))
        assertEquals(listOf("Australien", "Österreich", "Simbabwe", ""), countries.map { it.name })
        assertEquals(listOf("AU", "AT", "ZW", ""), countries.map { it.key })
        assertEquals(listOf(listOf(perth, sydney), listOf(vienna), listOf(harare), listOf(nowhere)), countries.map { it.cities })
    }

    @Test
    fun `an empty list of cities gives no countries`() = assertEquals(emptyList<Country>(), citiesByCountry(emptyList()))
}
