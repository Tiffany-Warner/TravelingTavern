package com.tiffles.travelingtavern.data.webview

import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import org.junit.Assert.assertEquals
import org.junit.Test

class PageStateTrackerTest {

    private val tracker = PageStateTracker()

    @Test
    fun `the page starts as loading`() {
        assertEquals(PageState.Loading, tracker.state.value)
    }

    @Test
    fun `a finished load without errors is ready`() {
        tracker.onPageStarted(URL)
        tracker.onPageFinished()

        assertEquals(PageState.Ready, tracker.state.value)
    }

    @Test
    fun `an error after the start survives the page finished callback that follows it`() {
        tracker.onPageStarted(URL)
        tracker.onMainFrameError(PageError.Unreachable, url = URL)
        tracker.onPageFinished()

        assertEquals(PageState.Error(PageError.Unreachable), tracker.state.value)
    }

    @Test
    fun `the first error of a load wins`() {
        tracker.onPageStarted(URL)
        tracker.onMainFrameError(PageError.AuthFailed, url = URL)
        tracker.onMainFrameError(PageError.HttpError(code = 500), url = URL)

        assertEquals(PageState.Error(PageError.AuthFailed), tracker.state.value)
    }

    @Test
    fun `a new load clears the previous error`() {
        tracker.onPageStarted(URL)
        tracker.onMainFrameError(PageError.HttpError(code = 502), url = URL)
        tracker.onPageFinished()

        tracker.onPageStarted(URL)
        assertEquals(PageState.Loading, tracker.state.value)

        tracker.onPageFinished()
        assertEquals(PageState.Ready, tracker.state.value)
    }

    @Test
    fun `a 401 before its load starts makes that load fail the login`() {
        tracker.onLoadRequested()
        tracker.onMainFrameError(PageError.AuthFailed, url = URL)
        assertEquals(PageState.Loading, tracker.state.value)

        tracker.onPageStarted(URL)
        tracker.onPageFinished()

        assertEquals(PageState.Error(PageError.AuthFailed), tracker.state.value)
    }

    @Test
    fun `a 502 before its load starts is that load's error`() {
        tracker.onMainFrameError(PageError.HttpError(code = 502), url = URL)
        tracker.onPageStarted(URL)
        tracker.onPageFinished()

        assertEquals(PageState.Error(PageError.HttpError(code = 502)), tracker.state.value)
    }

    @Test
    fun `an early error on a reload of a finished page is kept`() {
        tracker.onPageStarted(URL)
        tracker.onPageFinished()

        tracker.onMainFrameError(PageError.AuthFailed, url = URL)
        tracker.onPageStarted(URL)
        tracker.onPageFinished()

        assertEquals(PageState.Error(PageError.AuthFailed), tracker.state.value)
    }

    @Test
    fun `an early error is dropped when another URL starts`() {
        tracker.onMainFrameError(PageError.AuthFailed, url = URL)
        tracker.onPageStarted(OTHER_URL)
        assertEquals(PageState.Loading, tracker.state.value)

        tracker.onPageFinished()
        assertEquals(PageState.Ready, tracker.state.value)
    }

    @Test
    fun `an error that came before the page started is used only once`() {
        tracker.onMainFrameError(PageError.AuthFailed, url = URL)
        tracker.onPageStarted(OTHER_URL)
        tracker.onPageFinished()

        tracker.onPageStarted(URL)
        tracker.onPageFinished()

        assertEquals(PageState.Ready, tracker.state.value)
    }

    @Test
    fun `the app's load request clears an early error`() {
        tracker.onMainFrameError(PageError.AuthFailed, url = URL)
        tracker.onLoadRequested()
        tracker.onPageStarted(URL)
        tracker.onPageFinished()

        assertEquals(PageState.Ready, tracker.state.value)
    }

    @Test
    fun `the app's load request clears the previous load's error`() {
        tracker.onPageStarted(URL)
        tracker.onMainFrameError(PageError.Unreachable, url = URL)

        tracker.onLoadRequested()

        assertEquals(PageState.Loading, tracker.state.value)
    }

    @Test
    fun `the fragment doesn't change which load an early error belongs to`() {
        tracker.onMainFrameError(PageError.AuthFailed, url = "$URL#chat")
        tracker.onPageStarted(URL)

        assertEquals(PageState.Error(PageError.AuthFailed), tracker.state.value)
    }

    @Test
    fun `a load that fails without a callback shows its error at once`() {
        tracker.onLoadRequested()
        tracker.onLoadFailed(PageError.WebViewOutdated)

        assertEquals(PageState.Error(PageError.WebViewOutdated), tracker.state.value)
    }

    @Test
    fun `a load given up on is unreachable`() {
        tracker.onLoadRequested()
        tracker.onPageStarted(URL)
        tracker.onLoadFailed(PageError.Unreachable)
        tracker.onPageFinished()

        assertEquals(PageState.Error(PageError.Unreachable), tracker.state.value)
    }

    @Test
    fun `a load that ends on SillyTavern's sign-in page asks for a sign-in`() {
        tracker.onPageStarted(URL)
        tracker.onSignInPageFinished()

        assertEquals(PageState.Error(PageError.SignInRequired), tracker.state.value)
    }

    @Test
    fun `an earlier error of the load wins over the sign-in page`() {
        tracker.onPageStarted(URL)
        tracker.onMainFrameError(PageError.HttpError(code = 500), url = URL)
        tracker.onSignInPageFinished()

        assertEquals(PageState.Error(PageError.HttpError(code = 500)), tracker.state.value)
    }

    @Test
    fun `a loaded page SillyTavern didn't start in says so, and recovers if it starts later`() {
        tracker.onPageStarted(URL)
        tracker.onPageFinished()

        tracker.onNotStarted()
        assertEquals(PageState.Error(PageError.NotStarted), tracker.state.value)

        tracker.onSillyTavernStarted()
        assertEquals(PageState.Ready, tracker.state.value)
    }

    @Test
    fun `SillyTavern's welcome popup replaces ready or didn't start, and starting clears it`() {
        tracker.onPageStarted(URL)
        tracker.onPageFinished()

        tracker.onSetupNeeded()
        assertEquals(PageState.Error(PageError.SetupNeeded), tracker.state.value)
        tracker.onNotStarted()
        assertEquals(PageState.Error(PageError.SetupNeeded), tracker.state.value)
        tracker.onSillyTavernStarted()
        assertEquals(PageState.Ready, tracker.state.value)

        tracker.onNotStarted()
        tracker.onSetupNeeded()
        assertEquals(PageState.Error(PageError.SetupNeeded), tracker.state.value)
    }

    @Test
    fun `the welcome popup never replaces a loading page or a failed load`() {
        tracker.onPageStarted(URL)
        tracker.onSetupNeeded()
        assertEquals(PageState.Loading, tracker.state.value)

        tracker.onMainFrameError(PageError.Unreachable, url = URL)
        tracker.onPageFinished()
        tracker.onSetupNeeded()
        assertEquals(PageState.Error(PageError.Unreachable), tracker.state.value)
    }

    @Test
    fun `a blocked local network replaces only an unreachable server`() {
        tracker.onPageStarted(URL)
        tracker.onLocalNetworkBlocked()
        assertEquals(PageState.Loading, tracker.state.value)

        tracker.onMainFrameError(PageError.Unreachable, url = URL)
        tracker.onLocalNetworkBlocked()
        assertEquals(PageState.Error(PageError.LocalNetworkBlocked), tracker.state.value)

        tracker.onLoadRequested()
        assertEquals(PageState.Loading, tracker.state.value)
    }

    @Test
    fun `didn't start never replaces another state`() {
        tracker.onPageStarted(URL)
        tracker.onNotStarted()
        assertEquals(PageState.Loading, tracker.state.value)

        tracker.onMainFrameError(PageError.Unreachable, url = URL)
        tracker.onPageFinished()
        tracker.onNotStarted()
        tracker.onSillyTavernStarted()
        assertEquals(PageState.Error(PageError.Unreachable), tracker.state.value)
    }

    private companion object {
        const val URL = "http://192.0.2.1:8000/"
        const val OTHER_URL = "http://192.0.2.1:8000/login"
    }
}
