package com.tiffles.travelingtavern.data.webview

import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartWatchdogTest {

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
