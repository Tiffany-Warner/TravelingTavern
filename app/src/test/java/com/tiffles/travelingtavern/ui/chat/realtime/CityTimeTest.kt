package com.tiffles.travelingtavern.ui.chat.realtime

import com.tiffles.travelingtavern.domain.TOKYO
import com.tiffles.travelingtavern.domain.model.characters.City
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CityTimeTest {

    private val losAngeles = ZonedDateTime.of(2026, 12, 24, 8, 12, 0, 0, ZoneId.of("America/Los_Angeles"))
    private fun city(zone: String) = City(zone, "Somewhere", "")

    @Test
    fun `the time in the city, and the user's own without one`() {
        assertEquals("2026-12-25T01:12", TOKYO.timeAt(losAngeles).toLocalDateTime().toString())
        assertEquals("2026-12-24T21:42", city("Asia/Calcutta").timeAt(losAngeles).toLocalDateTime().toString())
        assertEquals(losAngeles, null.timeAt(losAngeles))
    }

    @Test
    fun `another time only when the clocks differ right now, also by half an hour`() {
        assertTrue(TOKYO.isAtAnotherTime(losAngeles))
        assertFalse(city("America/Los_Angeles").isAtAnotherTime(losAngeles))
        assertFalse("another zone at the same hour", city("America/Tijuana").isAtAnotherTime(losAngeles))
        val karachi = losAngeles.withZoneSameInstant(ZoneId.of("Asia/Karachi"))
        assertTrue(city("Asia/Calcutta").isAtAnotherTime(karachi))
        // Phoenix has no daylight-saving time: Los Angeles' hour in summer, Denver's in winter.
        assertTrue(city("America/Phoenix").isAtAnotherTime(losAngeles))
        assertFalse(city("America/Phoenix").isAtAnotherTime(losAngeles.withMonth(7)))
    }

    @Test
    fun `the day shows only when it isn't the user's`() {
        assertTrue(isAnotherDay(TOKYO.timeAt(losAngeles), losAngeles))
        assertFalse(isAnotherDay(city("Africa/Accra").timeAt(losAngeles), losAngeles))
        assertFalse("before midnight in Tokyo", isAnotherDay(TOKYO.timeAt(losAngeles.withHour(6)), losAngeles.withHour(6)))
        val kiritimati = losAngeles.withZoneSameInstant(ZoneId.of("Pacific/Kiritimati"))
        assertTrue("the same hour a day apart", isAnotherDay(city("Pacific/Honolulu").timeAt(kiritimati), kiritimati))
        assertTrue(city("Pacific/Honolulu").isAtAnotherTime(kiritimati))
    }
}
