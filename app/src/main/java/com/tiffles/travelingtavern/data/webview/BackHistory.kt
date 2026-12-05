package com.tiffles.travelingtavern.data.webview

/**
 * True when Back may take the WebView to [previousUrl], the entry before the current one: only
 * when it is on the saved server [serverBaseUrl], and never to SillyTavern's sign-in page. Going
 * back to another server would load a page the app neither listens to nor protects with the
 * session lease; going back to the sign-in page would leave SillyTavern for its login form while
 * the account is still signed in.
 */
fun canGoBackWithin(previousUrl: String?, serverBaseUrl: String?): Boolean =
    previousUrl != null && serverBaseUrl != null && isSameServer(previousUrl, serverBaseUrl) &&
        !isSignInPage(url = previousUrl, baseUrl = serverBaseUrl)

/**
 * True when a page that finished at [finishedUrl] is SillyTavern itself, loaded right after its
 * sign-in page ([previousUrl]): signing in adds a history entry, so the history is cleared then
 * and the sign-in page is never one Back away.
 */
fun isFirstPageAfterSignIn(finishedUrl: String, previousUrl: String?, serverBaseUrl: String?): Boolean =
    previousUrl != null && serverBaseUrl != null && isSameServer(url = finishedUrl, baseUrl = serverBaseUrl) &&
        !isSignInPage(url = finishedUrl, baseUrl = serverBaseUrl) &&
        isSignInPage(url = previousUrl, baseUrl = serverBaseUrl)

/**
 * Every load the app starts (a server change, Retry, Continue without protection) is a fresh
 * start: the history is cleared once that page has finished, so the previous page, possibly on
 * the old server, is never one Back away. It can't be cleared when the load starts, since
 * `WebView.clearHistory()` only removes the entries before the current one.
 */
class HistoryReset {
    /** The server the pending load was started for, or null when nothing is pending. */
    private var pendingFor: String? = null

    /** An app-initiated load of [baseUrl] is starting. */
    fun onLoad(baseUrl: String) {
        pendingFor = baseUrl
    }

    /**
     * A main page finished at [finishedUrl] (an error page too). True once after [onLoad], when that
     * page is on the server the load was for: a late finish of the page being replaced doesn't use it up.
     */
    fun shouldClearOnFinish(finishedUrl: String?): Boolean {
        val server = pendingFor ?: return false
        if (finishedUrl == null || !isSameServer(finishedUrl, server)) return false
        pendingFor = null
        return true
    }
}
