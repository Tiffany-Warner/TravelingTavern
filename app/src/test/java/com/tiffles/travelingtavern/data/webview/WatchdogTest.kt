package com.tiffles.travelingtavern.data.webview

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class WatchdogTest {

    private fun TestScope.watchdog() = Watchdog(scope = backgroundScope, timeout = 15.seconds)

    @Test
    fun `the watchdog fires after its time limit`() = runTest {
        var timeouts = 0
        val watchdog = watchdog()

        watchdog.start { timeouts++ }
        advanceTimeBy(14_999L)
        runCurrent()
        assertEquals(0, timeouts)

        advanceTimeBy(2L)
        runCurrent()
        assertEquals(1, timeouts)
    }

    @Test
    fun `cancel before the deadline stops it`() = runTest {
        var timeouts = 0
        val watchdog = watchdog()

        watchdog.start { timeouts++ }
        advanceTimeBy(10_000L)
        watchdog.cancel()
        advanceTimeBy(60_000L)
        runCurrent()

        assertEquals(0, timeouts)
    }

    @Test
    fun `a new start restarts the clock and only the latest one can run out`() = runTest {
        val fired = mutableListOf<String>()
        val watchdog = watchdog()

        watchdog.start { fired += "first" }
        advanceTimeBy(10_000L)
        watchdog.start { fired += "second" }
        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(emptyList<String>(), fired)

        advanceTimeBy(5_001L)
        runCurrent()
        assertEquals(listOf("second"), fired)
    }
}
