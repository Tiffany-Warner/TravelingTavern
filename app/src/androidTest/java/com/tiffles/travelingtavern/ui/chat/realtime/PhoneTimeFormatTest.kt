package com.tiffles.travelingtavern.ui.chat.realtime

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/** Both clocks, whatever the device is set to. */
@RunWith(AndroidJUnit4::class)
class PhoneTimeFormatTest {

    private val now = ZonedDateTime.of(2026, 12, 24, 8, 12, 0, 0, ZoneId.of("America/Los_Angeles"))
    private val tokyo = now.withZoneSameInstant(ZoneId.of("Asia/Tokyo"))

    /** Android may put a narrow space before AM. */
    private fun String.plain() = replace('\u202F', ' ')

    @Test
    fun twelveHours() {
        val format = PhoneTimeFormat(Locale.US, is24Hour = false)
        assertEquals("1:12 AM", format.time(tokyo).plain())
        assertEquals("Fri 1:12 AM", format.timeInList(tokyo, now).plain())
        assertEquals("8:12 AM", format.timeInList(now, now).plain())
    }

    @Test
    fun twentyFourHours() {
        val format = PhoneTimeFormat(Locale.US, is24Hour = true)
        assertEquals("01:12", format.time(tokyo))
        assertEquals("Fri 01:12", format.timeInList(tokyo, now))
        assertEquals("16:12", format.time(now.plusHours(8)))
    }
}
