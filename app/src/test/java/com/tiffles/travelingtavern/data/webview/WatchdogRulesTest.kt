package com.tiffles.travelingtavern.data.webview

import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchdogRulesTest {

    // -- shouldGiveUp

    @Test
    fun `a load still loading is given up on`() {
        assertTrue(shouldGiveUp(PageState.Loading, reloadPending = false, progress = 10))
    }

    @Test
    fun `a reload that never started is given up on, even while the old page still shows as ready`() {
        assertTrue(shouldGiveUp(PageState.Ready, reloadPending = true, progress = 10))
        assertTrue(shouldGiveUp(PageState.Error(PageError.Unreachable), reloadPending = true, progress = 10))
    }

    @Test
    fun `a cancelled reload, a ready page and a load that has ended are left alone`() {
        assertFalse(shouldGiveUp(PageState.Ready, reloadPending = true, progress = 100))
        assertFalse(shouldGiveUp(PageState.Ready, reloadPending = false, progress = 10))
        assertFalse(shouldGiveUp(PageState.Error(PageError.Unreachable), reloadPending = false, progress = 10))
    }

    // -- isNotStarted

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
