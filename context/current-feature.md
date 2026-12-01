# Current Feature

Fix: the old server after a server change — `0.1.34` (branch `fix/old-server-after-switch`)

## Status

**Completed.** Checked on the emulator against the test install at two origins and on the Pixel 8 (user, 2026-12-01: switching servers works); merged into `dev`, branch `fix/old-server-after-switch` deleted. Not checked: an error page right after a switch (on the 1.0.0 end-to-end list). Delete character (next) moves to `0.1.35`.

## Goal

User report: Settings → Server → a different server → Connect. The app's lists showed the new server, but Settings → Open full SillyTavern still showed the old one. `versionCode` 62.

Reproduced on the emulator with two addresses for the same test install (details in the 1.3 spec's Notes):

- **Cause:** a server change loads the new server with `loadUrl()`, which adds a history entry; the old server's page stays one Back away and nothing clears it. Chat's Back runs `WebView.goBack()` while `canGoBack`, so the first Back in Chat moves the page to the old server and leaves Chat on screen. The bridge listener and the lease's document-start script are registered for the new origin only, so the app hears nothing from that page; Open full SillyTavern then shows the old server
- **Lease:** the old page gets only the extension's own lease copy (if installed there), which starts after SillyTavern's first requests; the app's document-start copy doesn't run there and the app sees no lease state

Fix:

- **Every app-initiated load starts with empty history:** `WebViewHolder.load()` (server change, Retry, Continue without protection) arms a reset; the next main-page finish on the saved server (an error page too) clears the history. `reload()` and the lease's takeover reloads don't go through `load()`
- **Back never leaves the saved server:** `canGoBack` and `goBack()` only when the previous history entry is on the saved server (`canGoBackWithin`)
- Out of scope: the lease, the bridge scripts, Advanced, Chat
- **Known limit:** switching servers doesn't write a lease release on the old server; the new page parks with Use here, so it isn't stuck (release on server switch: `project-schema.md` → Later)
- Not checked here: an error page right after a switch (Connect tests a server before saving it); on the 1.0.0 end-to-end list

## History

- **Fix: the old server after a server change (`0.1.34`, `versionCode` 62):** `loadUrl()` on a server change left the old server's page one Back away; Back in Chat loaded it (no app listener, no document-start lease) and Open full SillyTavern showed it. Now every app-started load clears the history once its page finishes on that server (`HistoryReset`, judged by `onPageFinished`'s URL), and Back only goes to a previous entry on the saved server (`canGoBackWithin`), recomputed on a server change and on a refused Back
- Known limit: a switch writes no lease release on the old server; the new page parks with Use here (Later: release on server switch)
- Checked on the emulator (test install at two origins: Tailscale address and a local proxy; MagicDNS didn't resolve in the emulator) and the Pixel 8 (user). Not verified: an error page right after a switch (1.0.0 list)
