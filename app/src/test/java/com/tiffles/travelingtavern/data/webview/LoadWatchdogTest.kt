package com.tiffles.travelingtavern.data.webview

import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoadWatchdogTest {

    // -- shouldGiveUp

    @Test
    fun `a load still loading is given up on`() {
        assertTrue(shouldGiveUp(PageState.Loading, reloadPending = false, progress = 10))
    }

    @Test
    fun `a reload that never started is given up on, whatever the state still shows`() {
        assertTrue(shouldGiveUp(PageState.Ready, reloadPending = true, progress = 10))
        assertTrue(shouldGiveUp(PageState.Error(PageError.Unreachable), reloadPending = true, progress = 10))
    }

    @Test
    fun `a reload the page cancelled, a ready page and an ended load are left alone`() {
        assertFalse(shouldGiveUp(PageState.Ready, reloadPending = true, progress = 100))
        assertFalse(shouldGiveUp(PageState.Ready, reloadPending = false, progress = 10))
        assertFalse(shouldGiveUp(PageState.Error(PageError.Unreachable), reloadPending = false, progress = 10))
    }
}
