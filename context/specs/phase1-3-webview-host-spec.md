# Phase 1.3 — WebView Host

## Overview

One WebView, created once and kept alive for the whole app session, showing the user's SillyTavern. Screens attach and detach it — they never create their own and never reload it. Ports the file upload and permission handling from the Aegis wrapper.

## Requirements

### WebViewHolder (`data/webview/WebViewHolder.kt`, `@Singleton`)

- Creates the WebView lazily with a `MutableContextWrapper(applicationContext)`
- `attach(activity)` swaps the wrapper's base context to the Activity; `detach()` swaps back to the application context
- Loads `ServerConfig.baseUrl` on first creation; reloads only when the saved URL changes
- Every load it starts (server change, Retry, Continue without protection) is a fresh start: once that page has finished on the saved server (an error page too), the WebView's history is cleared (fix `0.1.34`, see Notes). `reload()` and the lease's takeover reloads keep the history (unless an app-started load never finished, e.g. stopped by the load watchdog: then the next finish on that server clears it)
- `canGoBack` / `goBack()` only when the previous history entry is on the saved server (`canGoBackWithin` in `BackHistory.kt`); `canGoBack` is recomputed when the saved server changes, and a refused `goBack()` recomputes it too, so Back is never swallowed
- Exposes `pageState: StateFlow<PageState>` — `Loading`, `Ready`, `Error(type)` where type is `Unreachable`, `AuthFailed`, `HttpError(code)`
    - *(Update `0.1.48`: also `SignInRequired`, when a load finishes on SillyTavern's own sign-in page (`/login` on the saved server, user accounts on). The tabs and Chat say "SillyTavern is asking you to sign in" with Open full SillyTavern; full SillyTavern shows the page itself, uncovered. A settings change doesn't reload it (an unrelated save could otherwise reload the page while the user types there); Save on Connect and Retry still do)*
- WebView settings:
    - `javaScriptEnabled = true`, `domStorageEnabled = true`
    - `mediaPlaybackRequiresUserGesture = false` (voice notes later)
    - Cookies accepted and flushed on `onPause`
    - `setWebContentsDebuggingEnabled(BuildConfig.DEBUG)`

### WebViewClient

- `onReceivedHttpAuthRequest` → proceed once with stored credentials; if it repeats for the same request, cancel and set `Error(AuthFailed)`
- Main-frame `onReceivedError` → `Error(Unreachable)`; main-frame `onReceivedHttpError` → `Error(HttpError(code))`
- Links to other hosts open in the system browser, not in the WebView
- `onPageFinished` emits a `pageFinished` event (1.4 and 1.5 hook in here)
    - *(Update `0.1.48`: a finish on SillyTavern's sign-in page (`/login` on the saved server) sets `Error(SignInRequired)` instead of `Ready`, unless an earlier error of the same load already set one)*

### WebChromeClient (ported from Aegis — keep its ISC notice at the top of ported files)

- `onShowFileChooser` → system file picker via an Activity Result launcher; returns the result to the `ValueCallback` (and `null` on cancel, so the page isn't stuck)
- `onPermissionRequest` → for audio capture, request `RECORD_AUDIO`; for video capture, request `CAMERA`; grant only what the user approved
- Add `RECORD_AUDIO` and `CAMERA` to the manifest (requested at runtime only when the page asks)

### Composable (`ui/webview/SillyTavernWebView.kt`)

- `AndroidView` that attaches the holder's WebView on enter and removes it from its parent on dispose (without destroying it)
- Overlays for `Loading` (progress indicator) and `Error` (message + Retry + "Server settings" button that navigates to Connect)
    - *(Update `0.1.48`: for `SignInRequired`, the message and only Open full SillyTavern; on full SillyTavern itself no overlay, so the sign-in page shows)*
- `BackHandler`: if the WebView can go back, go back in the WebView; otherwise let navigation handle it

## Notes

- Use this composable as a temporary full-screen view on Home to verify it works; 1.6 replaces Home with the real list
- Mic access in WebView requires HTTPS (secure origin). Over plain `http://` the mic prompt won't fire — that's expected until the user switches to a `tailscale serve` HTTPS address
- Verify on device: file upload (character import), back gesture, rotating the phone doesn't reload, backgrounding and returning doesn't reload

### Sign-in page (`0.1.48`, SillyTavern 1.19.1, 2026-12-02)

- **With user accounts on (`enableUserAccounts`), `/` redirects to `/login`** when nobody is signed in (`src/server-main.js`, the `/` route's `shouldRedirectToLogin`; seen with curl and on the emulator)
- **`/login` has the same `<title>SillyTavern</title>`** as the app page (`public/login.html`), so Connect's title check passes on it
- **One user without a password is signed in automatically** (`src/users.js` `tryAutoLogin` → `singleUserLogin`): `/login` sets a session cookie and redirects to `/`. Without cookies that redirect repeats (curl: 5 redirects ending in 302; Connect's OkHttp test: `ProtocolException`). With two users the account picker shows; tapping a user without a password signs in and SillyTavern loads `/` (emulator, temporary server with its own data)

### The old server after a server change (fix `0.1.34`, SillyTavern 1.19.1, test install, 2026-12-01)

User report: after Settings → Server → another server, the lists showed the new server but Open full SillyTavern showed the old one.

- **Setup:** one test install reached at two origins: A = its Tailscale address, B = `http://127.0.0.1:<port>`, a local-only TCP proxy on the PC to A's port plus `adb reverse tcp:<port> tcp:<port>`. The install's MagicDNS name didn't resolve inside the emulator (also not with `-dns-server` pointed at Tailscale's MagicDNS resolver). Debug build (any server), emulator
- **Cause (confirmed):** `load()` → `loadUrl(B)` adds a history entry: after the switch `copyBackForwardList()` was size 2, current 1, origins `[A, B]`. Right after the switch Open full SillyTavern showed B, as it should (Advanced has no back handler). Chat's `WebViewBackHandler` runs `goBack()` while `canGoBack`: one Back in Chat kept Chat on screen and loaded A (`back_forward` navigation, a fresh document, history index 0). The listener and the lease script are registered for B only, so the app heard nothing: Chat's reopen timed out to "Couldn't open this chat." (0.1.33) and Open full SillyTavern showed A
- **Lease on the old page:** `__ttLease.source` was `extension` (the extension's copy, loaded with SillyTavern's extensions), not `app`; it parked the page behind B's lease with its in-page "In use on another device" scrim. The app's document-start copy didn't run there, and the app got no `leaseState`. Without the extension on the old server the page would have no lease at all
- **Switching servers wrote no release:** `tt-session-release.json` stayed the same through each switch (A→B, B→A, A→B); the new origin's page came up parked with Use here (a fresh tab id, the lease still naming the old page). Not stuck
- **Fix:** `load()` arms a `HistoryReset` for the URL it loads; the next main-page finish on that server (judged by `onPageFinished`'s own URL: `WebView.getUrl()` may already name the uncommitted new load) clears the history (`clearHistory()` only drops entries before the current one, so it can't run in `load()`), then `canGoBack` is recomputed. `canGoBack` and `goBack()` require the previous entry to be on the saved server
- **(live, emulator, fixed build)** B→A and A→B: history size 1 after each switch; one Back in Chat left Chat, the page stayed on the saved server with `__ttLease.source` `app`; Open full SillyTavern showed the saved server. Retry after a failed reload (test install stopped, then started): history size 1. A lease takeover (desktop Chrome tab took the lease, Use here in the app): the chat came back, history size 1, Back left Chat. **Pixel 8 (user, 2026-12-01):** switching servers works. Not verified: an error page right after a switch (Connect tests a server before saving it, so it needs the server to fail between the test and the load)

## References

- @context/coding-standards.md
- @context/specs/phase1-2-connect-screen-spec.md
- Aegis wrapper reference: https://github.com/aegis-plus/sillytavern-android (ISC)
