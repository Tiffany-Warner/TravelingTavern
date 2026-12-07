package com.tiffles.travelingtavern.data.webview

import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartWatchdogTest {

    private fun TestScope.watchdog() = StartWatchdog(scope = backgroundScope, timeout = 30.seconds)

    @Test
    fun `runs out 30 s after the page finished`() = runTest {
        var timeouts = 0
        val watchdog = watchdog()

        watchdog.onPageFinished { timeouts++ }
        advanceTimeBy(29_999L)
        runCurrent()
        assertEquals(0, timeouts)

        advanceTimeBy(2L)
        runCurrent()
        assertEquals(1, timeouts)
    }

    @Test
    fun `the next page start cancels it`() = runTest {
        var timeouts = 0
        val watchdog = watchdog()

        watchdog.onPageFinished { timeouts++ }
        advanceTimeBy(20_000L)
        watchdog.cancel()
        advanceTimeBy(60_000L)
        runCurrent()

        assertEquals(0, timeouts)
    }

    @Test
    fun `one timer per load, counted from the last finish`() = runTest {
        var timeouts = 0
        val watchdog = watchdog()

        watchdog.onPageFinished { timeouts++ }
        advanceTimeBy(20_000L)
        watchdog.onPageFinished { timeouts++ }
        advanceTimeBy(20_000L)
        runCurrent()
        assertEquals(0, timeouts)

        advanceTimeBy(10_001L)
        runCurrent()
        assertEquals(1, timeouts)
    }

    @Test
    fun `a loaded page without ready did not start`() {
        assertTrue(isNotStarted(PageState.Ready, bridgeReady = false, setupNeeded = false, lease = LeaseStatus.NotReported))
        assertTrue(isNotStarted(PageState.Ready, bridgeReady = false, setupNeeded = false, lease = LeaseStatus.Holder(busy = false, connected = true)))
        assertTrue(isNotStarted(PageState.Ready, bridgeReady = false, setupNeeded = false, lease = LeaseStatus.Off))
        assertTrue(isNotStarted(PageState.Ready, bridgeReady = false, setupNeeded = false, lease = LeaseStatus.Unprotected))
    }

    @Test
    fun `a started page, a failed load or a page the lease holds back is not reported`() {
        assertFalse(isNotStarted(PageState.Ready, bridgeReady = true, setupNeeded = false, lease = LeaseStatus.NotReported))
        assertFalse(isNotStarted(PageState.Error(PageError.AuthFailed), bridgeReady = false, setupNeeded = false, lease = LeaseStatus.NotReported))
        assertFalse(isNotStarted(PageState.Loading, bridgeReady = false, setupNeeded = false, lease = LeaseStatus.NotReported))
        assertFalse(isNotStarted(PageState.Ready, bridgeReady = false, setupNeeded = false, lease = LeaseStatus.Parked(ParkReason.Held)))
        assertFalse(isNotStarted(PageState.Ready, bridgeReady = false, setupNeeded = false, lease = LeaseStatus.VersionMismatch()))
        assertFalse(isNotStarted(PageState.Ready, bridgeReady = false, setupNeeded = false, lease = LeaseStatus.NoDocumentStart))
    }

    @Test
    fun `a page waiting for SillyTavern's welcome popup is not reported`() {
        assertFalse(isNotStarted(PageState.Ready, bridgeReady = false, setupNeeded = true, lease = LeaseStatus.NotReported))
        assertFalse(isNotStarted(PageState.Ready, bridgeReady = false, setupNeeded = true, lease = LeaseStatus.Holder(busy = false, connected = true)))
    }
}
