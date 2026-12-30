package com.tiffles.travelingtavern.data.webview

import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Turns WebViewClient callbacks into a [PageState]. WebView calls `onPageFinished` even
 * after a failed load, so an error has to survive until the next load starts.
 *
 * WebView reports an HTTP error of the main page (a 401 from a server with a login, a 502)
 * before `onPageStarted` of the load it belongs to, and a network error after it. An error
 * that arrives before the start is held with its URL and becomes that load's error only when
 * a load of the same URL starts; any other start drops it.
 */
class PageStateTracker {

    private val _state = MutableStateFlow<PageState>(PageState.Loading)
    val state: StateFlow<PageState> = _state.asStateFlow()

    /** The current load has already failed: its first error wins. */
    private var failed = false

    /** WebView's `onPageStarted` came and its `onPageFinished` hasn't yet. */
    private var started = false

    /** A main-page error that arrived before its load started. */
    private var early: EarlyError? = null

    /** The app starts a load (or decides not to): nothing from an earlier load carries into it. */
    fun onLoadRequested() {
        failed = false
        started = false
        early = null
        _state.value = PageState.Loading
    }

    /** WebView's `onPageStarted` for [url]: adopts an error held for this URL, drops any other. */
    fun onPageStarted(url: String) {
        val held = early?.takeIf { it.url == url.withoutFragment() }
        early = null
        started = true
        failed = held != null
        _state.value = held?.let { PageState.Error(it.error) } ?: PageState.Loading
    }

    /**
     * A main-page error for [url]. Before its load started, it is held for that load (the first
     * one wins); after, the first error of the load wins.
     */
    fun onMainFrameError(error: PageError, url: String) {
        if (!started) {
            if (early == null) early = EarlyError(url.withoutFragment(), error)
            return
        }
        fail(error)
    }

    /** The load failed without a WebView callback (no load started, or it was given up on). */
    fun onLoadFailed(error: PageError) {
        early = null
        fail(error)
    }

    fun onPageFinished() {
        started = false
        if (!failed) _state.value = PageState.Ready
    }

    /** The load finished on SillyTavern's sign-in page instead of SillyTavern itself. */
    fun onSignInPageFinished() {
        started = false
        if (!failed) _state.value = PageState.Error(PageError.SignInRequired)
    }

    /** The page loaded but SillyTavern never started in it (the start [Watchdog] ran out). */
    fun onNotStarted() {
        if (_state.value == PageState.Ready) _state.value = PageState.Error(PageError.NotStarted)
    }

    /** The page began to load but still isn't there (the start [Watchdog] ran out). The load goes on, and its end or error replaces this. */
    fun onSlow() {
        if (_state.value == PageState.Loading) _state.value = PageState.Error(PageError.Slow)
    }

    /**
     * SillyTavern's welcome popup holds its start: replaces a loaded page (Ready) or "didn't start";
     * never a loading page or a failed load.
     */
    fun onSetupNeeded() {
        if (_state.value == PageState.Ready || _state.value == PageState.Error(PageError.NotStarted)) {
            _state.value = PageState.Error(PageError.SetupNeeded)
        }
    }

    /** The server that didn't answer is on the phone's own network, which Android keeps from the app. */
    fun onLocalNetworkBlocked() {
        if (_state.value == PageState.Error(PageError.Unreachable)) _state.value = PageState.Error(PageError.LocalNetworkBlocked)
    }

    /** SillyTavern started after all: a "didn't start" or setup error goes away. */
    fun onSillyTavernStarted() {
        val state = _state.value
        if (state == PageState.Error(PageError.NotStarted) || state == PageState.Error(PageError.SetupNeeded)) {
            _state.value = PageState.Ready
        }
    }

    private fun fail(error: PageError) {
        if (failed) return
        failed = true
        _state.value = PageState.Error(error)
    }

    private fun String.withoutFragment(): String = substringBefore('#')

    private data class EarlyError(val url: String, val error: PageError)
}
