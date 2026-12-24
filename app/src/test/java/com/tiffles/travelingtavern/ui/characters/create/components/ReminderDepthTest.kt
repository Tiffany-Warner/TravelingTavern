package com.tiffles.travelingtavern.ui.characters.create.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReminderDepthTest {

    @Test
    fun `whole numbers up to SillyTavern's limit are taken, more is ignored`() {
        listOf("0", "4", "9999", "").forEach { assertEquals(it, reminderDepthOf(it)) }
        assertNull(reminderDepthOf("10000"))
        assertNull(reminderDepthOf("99999999999"))
    }

    @Test
    fun `anything but digits is dropped`() {
        assertEquals("12", reminderDepthOf("-1.2"))
        assertEquals("", reminderDepthOf("abc"))
    }
}
