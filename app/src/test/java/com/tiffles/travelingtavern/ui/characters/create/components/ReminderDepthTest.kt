package com.tiffles.travelingtavern.ui.characters.create.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReminderDepthTest {

    @Test
    fun `a depth over SillyTavern's limit isn't accepted`() {
        listOf("0", "4", "9999", "").forEach { assertEquals(it, reminderDepthOf(it)) }
        assertNull(reminderDepthOf("10000"))
        assertNull(reminderDepthOf("99999999999"))
    }

    @Test
    fun `everything but digits is dropped from the depth`() {
        assertEquals("12", reminderDepthOf("-1.2"))
        assertEquals("", reminderDepthOf("abc"))
    }
}
