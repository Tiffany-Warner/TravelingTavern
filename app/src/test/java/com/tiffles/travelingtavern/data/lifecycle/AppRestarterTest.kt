package com.tiffles.travelingtavern.data.lifecycle

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRestarterTest {

    @Test
    fun `a restart within 30 s of the last one is a repeat`() {
        assertTrue(AppRestarter.isRepeat(now = 100_000, last = 71_000))
        assertFalse(AppRestarter.isRepeat(now = 100_000, last = 70_000))
    }

    @Test
    fun `no earlier restart, or one from before a reboot, is not a repeat`() {
        assertFalse(AppRestarter.isRepeat(now = 100_000, last = Long.MIN_VALUE))
        assertFalse(AppRestarter.isRepeat(now = 5_000, last = 90_000))
    }
}
