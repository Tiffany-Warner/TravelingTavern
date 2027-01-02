package com.tiffles.travelingtavern.data.webview

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackHistoryTest {

    private val server = "http://192.0.2.1:8000"

    // -- canGoBackWithin

    @Test
    fun `back is allowed to a previous page on the saved server`() {
        assertTrue(canGoBackWithin(previousUrl = "http://192.0.2.1:8000/", serverBaseUrl = server))
        assertTrue(canGoBackWithin(previousUrl = "http://192.0.2.1:8000/?x=1#top", serverBaseUrl = server))
    }

    @Test
    fun `back is refused to another port or host`() {
        assertFalse(canGoBackWithin(previousUrl = "http://192.0.2.1:8001/", serverBaseUrl = server))
        assertFalse(canGoBackWithin(previousUrl = "http://192.0.2.2:8000/", serverBaseUrl = server))
        assertFalse(canGoBackWithin(previousUrl = "https://192.0.2.1:8000/", serverBaseUrl = server))
    }

    @Test
    fun `back is refused with no previous entry, a malformed URL or no saved server`() {
        assertFalse(canGoBackWithin(previousUrl = null, serverBaseUrl = server))
        assertFalse(canGoBackWithin(previousUrl = "about:blank", serverBaseUrl = server))
        assertFalse(canGoBackWithin(previousUrl = "not a url", serverBaseUrl = server))
        assertFalse(canGoBackWithin(previousUrl = "http://192.0.2.1:8000/", serverBaseUrl = null))
    }

    @Test
    fun `back is refused to SillyTavern's sign-in page`() {
        assertFalse(canGoBackWithin(previousUrl = "http://192.0.2.1:8000/login", serverBaseUrl = server))
        assertFalse(canGoBackWithin(previousUrl = "http://192.0.2.1:8000/login/", serverBaseUrl = server))
        assertFalse(canGoBackWithin(previousUrl = "http://192.0.2.1:8000/login?next=x", serverBaseUrl = server))
    }

    // -- isFirstPageAfterSignIn

    @Test
    fun `SillyTavern finishing right after its sign-in page clears the history`() {
        assertTrue(isFirstPageAfterSignIn("http://192.0.2.1:8000/", "http://192.0.2.1:8000/login", server))
    }

    @Test
    fun `other finishes don't count as the first page after a sign-in`() {
        // No sign-in page before it, or none at all
        assertFalse(isFirstPageAfterSignIn("http://192.0.2.1:8000/", "http://192.0.2.1:8000/", server))
        assertFalse(isFirstPageAfterSignIn("http://192.0.2.1:8000/", null, server))
        // The sign-in page itself, again (a wrong password, a sign-out)
        assertFalse(isFirstPageAfterSignIn("http://192.0.2.1:8000/login", "http://192.0.2.1:8000/login", server))
        assertFalse(isFirstPageAfterSignIn("http://192.0.2.1:8000/login", "http://192.0.2.1:8000/", server))
        // Another server, or no saved server
        assertFalse(isFirstPageAfterSignIn("http://192.0.2.2:8000/", "http://192.0.2.1:8000/login", server))
        assertFalse(isFirstPageAfterSignIn("http://192.0.2.1:8000/", "http://192.0.2.1:8000/login", null))
    }

    // -- HistoryReset

    @Test
    fun `a load clears the history once, on the next finish on that load's server`() {
        val reset = HistoryReset()
        reset.onLoad(server)

        assertTrue(reset.shouldClearOnFinish("http://192.0.2.1:8000/"))
        assertFalse(reset.shouldClearOnFinish("http://192.0.2.1:8000/"))
    }

    @Test
    fun `the back history is cleared after every page load`() {
        val reset = HistoryReset()
        reset.onLoad(server)
        assertTrue(reset.shouldClearOnFinish("http://192.0.2.1:8000/"))

        reset.onLoad(server)
        assertTrue(reset.shouldClearOnFinish("http://192.0.2.1:8000/"))
    }

    @Test
    fun `a finish with no load before it, like a plain reload, clears nothing`() {
        val reset = HistoryReset()

        assertFalse(reset.shouldClearOnFinish("http://192.0.2.1:8000/"))
    }

    @Test
    fun `a late finish of the old server's page, or no URL, doesn't use up the clear`() {
        val reset = HistoryReset()
        reset.onLoad(server)

        assertFalse(reset.shouldClearOnFinish("http://192.0.2.2:8000/"))
        assertFalse(reset.shouldClearOnFinish(null))
        assertTrue(reset.shouldClearOnFinish("http://192.0.2.1:8000/"))
    }
}
