package com.tiffles.travelingtavern.domain.model

/** Load state of the SillyTavern page inside the shared WebView. */
sealed interface PageState {
    data object Loading : PageState
    data object Ready : PageState
    data class Error(val error: PageError) : PageState
}

/** Why the main page failed to load. */
sealed interface PageError {
    /** The server didn't answer — usually Tailscale is off or SillyTavern isn't running. */
    data object Unreachable : PageError

    /** Like [Unreachable], with Android's permission for the phone's own network, where the server is, missing. */
    data object LocalNetworkBlocked : PageError

    /** The server asked for a login and the saved one was missing or rejected. */
    data object AuthFailed : PageError

    data class HttpError(val code: Int) : PageError

    /** The phone's Android System WebView lacks the messaging feature the bridge needs. */
    data object WebViewOutdated : PageError

    /**
     * The page is SillyTavern's own sign-in page (its user accounts are on), so SillyTavern
     * won't start until the user signs in there, in full SillyTavern.
     */
    data object SignInRequired : PageError

    /**
     * The page loaded on the saved server, but SillyTavern didn't start in it (no `ready` from
     * the bridge in time). Goes back to [PageState.Ready] if it starts after all.
     */
    data object NotStarted : PageError

    /**
     * The page began to load and still hasn't finished after a while. The load goes on:
     * back to [PageState.Ready] when it finishes after all.
     */
    data object Slow : PageError

    /**
     * SillyTavern's welcome popup (it asks for the user's name on a first run) holds its start; only
     * full SillyTavern shows it. Goes back to [PageState.Ready] once SillyTavern starts.
     */
    data object SetupNeeded : PageError
}
