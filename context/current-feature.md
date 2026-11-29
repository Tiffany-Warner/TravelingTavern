# Current Feature

Session Lease — `0.1.20` (merged into `dev`; Order step 6 left)

## Status

**Slices 1–11 done; submodule re-pinned to the released extension `v0.2.0`, one-tap install from `main` passed; merged into `dev` (Order step 5).** `context/specs/session-lease-app-spec.md` is reviewed (replaces the superseded `fix-stale-page-overwrites-spec.md`). Extension `v0.2.0` (`eb6e3af`) is pinned; its `session-lease.js` is rc.5's, byte for byte: rc.4 keeps `busy` until the reply's chat save (E8, D44); rc.5 makes every lease state offer a way out, which the app follows on its scrim and in its own states (D45–D49).

The decision, the spike's evidence and the requirement map are in that repo's `context/decisions/` (`session-lease-spike.md`, which now holds the direction change and the architecture assessment); the shared contract is its `context/specs/ext-0.2-session-lease-spec.md`.

## Order

1. [x] TravelingTavern-Extension builds the lease in slices and tags **`v0.2.0-rc.1`** on its `dev`
2. [x] Extension fixes the SillyTavern context hook bug (`v0.2.0-rc.2`) and makes `onForeground()` always report (`v0.2.0-rc.3`); submodule re-pinned to rc.3 (`17004d5`) before slice 8; "unreadable read, then recovers" and the takeover reload re-tested (spec Notes, slice 8)
3. [x] Feature branch here: submodule pinned to `v0.2.0-rc.5` (`abbfb4f`; rc.1 through slice 7, rc.3 in slices 8–10, rc.4 for D44); `0.1.20` implemented; app spec checklist (A10) and the extension's E14 checklist pass with the `leaseTest` build on the test install. Slice 10 ran them; "takeover while generating" with the phone's reply ending in the background failed there (extension E8) and passed after the re-pin to rc.4 (spec Notes). Left for step 5: the install item; document start without support isn't reproducible
4. [x] The extension releases `v0.2.0` to its `main` (2026-11-24, `eb6e3af`)
5. [x] Re-pin the submodule to `v0.2.0`, re-run the build and unit tests, check the app's one-tap extension install succeeds against `main` (passed on the test install, plus `409` and up to date: spec Notes, re-pin to `v0.2.0`)
   - [x] then merge (into `dev`, 2026-11-25)
6. [ ] After the release: privacy check of `spike/session-lease`, tag `archive/spike-session-lease`, push the tag, delete the branch (ask first)

## History

### 2026-11-27 — SDK 37 and AGP 9.5
- Target SDK 37, compile SDK 37.2 (Compose BOM 2026.11 needs 37.1+); AGP 9.5.3, Gradle 9.6.1; the libraries held back for SDK 36 moved up (core-ktx 1.19.1, lifecycle 2.11.1, activity-compose 1.13.0, Compose BOM 2026.11.01). New lint error fixed: snackbar text now comes from `LocalResources`, not `LocalContext`
- Verified on an emulator (API 37) against the test install: page and scrim, takeover both ways, release, the reply service starting from the background (`shortService`), insets on every tab, Compose UI test `ChatContentTest`. Android logs "Foreground service start … does not have any types" for it: seen, harmless (a service with no type can't start on target 34+). Not verified: the reply notification (no model on the test install; moves to the final sweep's end-to-end test), Pixel 8
- No `versionName` bump (build chore); `versionCode` 48
- Follow-up before `1.0.0`: deprecated Compose calls (`ListItem` ×4, `rememberModalBottomSheetState` ×2, `PasswordVisualTransformation` on Connect); Back from Me lands on Lorebooks instead of Chats after visiting Lorebooks, also on `dev` with SDK 36 (pre-existing)

### 2026-11-23 — Session lease: never stuck (extension rc.5) — `0.1.20` (merged)
- Rule: every lease state offers a way back in; going ahead at your own risk is a tap after a warning. Scrim buttons come from `leaseState.actions` (Use here, Refresh, Take over anyway, Turn off protection); new `damaged` and `error` rows; warning step inside the scrim; "Protection is off" banner with Turn protection back on
- App-only states: unknown state and Restart needed get Refresh plus the app's Continue without protection when the page can't turn itself off (D45); pages without `actions` get rc.4's buttons plus Refresh (D46); pre-check results get Refresh, which falls back to a plain reload (D47); off is never holder (D49)
- Gotchas: off lives in the WebView's `sessionStorage`, so an app restart is protected again; a Refresh or Turn off reload leaves ST unconnected when Auto-connect is off; with protection off a background reply is cut off after about 5 s
- Verified on an emulator (API 37) against SillyTavern 1.19.1 with a real desktop tab: damaged, unknown format, error, unreadable, Take over anyway at 10 s, off and back on (spec Notes, rc.5); not verified: Restart needed and unknown states on a device (unit and UI tests only), Refresh's 2 s no-answer bound (device only, the repository test covers the fallback), Pixel 8. `versionCode` 46

### 2026-11-22 — Session lease — `0.1.20` (merged)
- Cause: SillyTavern pages save whole files from their own copy, so a stale page erased newer data. Now one active page per user (TravelingTavern-Extension's lease, bundled through a submodule pinned to `v0.2.0`, injected at document start)
- Parked: native scrim with Use here. Kotlin checks the lease before bridge commands and releases in the background; replies run on under a `shortService` (45 s deadline, then interrupt). Notices, one-tap extension install / update, persona re-read only without the extension. Without document-start support (or when `addDocumentStartJavaScript` throws) the scrim offers Update (Android System WebView) or Continue without protection: this launch only, with a "Not protected" banner (decision 2026-11-21; A2, A3, D13, D14)
- Slice 10 fixes: the scrim sits in its own window so it covers open sheets (D42); the interrupted-reply message no longer vanishes a frame after it appears (D43)
- Gotchas: SillyTavern saves after the reply ends, so an interrupt waits for `chatSaved` (D30); extension rc.4 holds `busy` until that save (E8), so a reply ending in the background releases on `busy: false` (D44); a desktop tab that didn't know it lost the lease writes a stale marker on reload (E13)
- Verified on emulators (API 33, 35, 37) against SillyTavern 1.19.1 with a real desktop Chrome tab, incl. takeover while a phone reply ends in the background (rc.4) and one-tap install from `main` (`v0.2.0`, API 37); not verified: a WebView without document-start support, API 34 / 36, Pixel 8 for slices 4–10. `versionCode` 47
