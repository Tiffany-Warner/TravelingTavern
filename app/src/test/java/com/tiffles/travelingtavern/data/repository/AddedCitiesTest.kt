package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.domain.model.characters.City
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class AddedCitiesTest {

    /** As Android 15 lists them: `Asia/Kolkata` only under its older id. */
    private val phone = listOf(
        "America/Los_Angeles", "America/New_York", "America/Chicago", "America/Denver", "America/Toronto", "America/Sao_Paulo",
        "Europe/London", "Europe/Berlin", "Europe/Paris", "Europe/Madrid", "Europe/Rome", "Europe/Moscow",
        "Asia/Tokyo", "Asia/Shanghai", "Asia/Calcutta", "Asia/Seoul", "Australia/Sydney"
    ).map { City(it, "own city of $it", "country of $it") }

    private fun canonicalId(zone: String) = if (zone == "Asia/Kolkata") "Asia/Calcutta" else zone

    @Test
    fun `every city the app adds has a time zone the phone knows, with the country of that zone`() {
        val all = withAddedCities(phone, ::canonicalId)
        assertEquals(phone.size + ADDED_CITIES.values.sumOf { it.size }, all.size)
        ADDED_CITIES.forEach { (zone, names) ->
            ZoneId.of(zone)
            names.forEach { name ->
                val city = all.single { it.name == name }
                assertEquals(City(canonicalId(zone), name, "country of ${canonicalId(zone)}", isZoneCity = false), city)
            }
        }
        assertTrue(all.containsAll(phone))
    }

    @Test
    fun `a zone the phone doesn't list adds nothing, and a city it names itself stays its own`() {
        val seoul = City("Asia/Seoul", "Busan", "South Korea")
        assertEquals(listOf(seoul), withAddedCities(listOf(seoul), ::canonicalId))
        assertFalse(withAddedCities(phone.take(1), ::canonicalId).any { it.name == "Osaka" })
    }
}
