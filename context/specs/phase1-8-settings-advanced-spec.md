# Phase 1.8 — Settings & Advanced

## Overview

The native **Settings** tab with the few things a phone user needs, and an Advanced entry that shows the full, unstyled SillyTavern UI for everything else (presets, lorebooks, extensions). Tuning stays on the desktop or behind Advanced.

## Requirements

### Settings (`ui/settings/SettingsScreen.kt`)

The tab's label "Settings" lives only in the `tab_settings` string, so a rename is a one-string change (decisions 2, 20).

- **Personas**
    - "Personas" → the 1.9 Personas screen (the same list the chat's chip opens; the Chat screen isn't showing, so picking doesn't lock any chat) (`phase1-9-personas-spec.md`); no separate persona UI here
- **Server**
    - Shows the current server URL and whether a login is saved
    - "Change server" → Connect
    - Connect opened from Change server (or the banner's Server settings) shows the saved address, and the login switch on when a login is saved; the saved password is never shown, so leaving it empty keeps it
    - Under the empty password field: "Leave empty to keep your saved password" while the address and username are the saved ones; "New server or username: enter the password" once either changed (decisions 3, 9)
- **Overwrite protection** (session lease A8, already built; renamed from Desktop protection in 1.8b, which also moves it to its own page): stays as it is, between Server and Advanced (decision 1)
- **Advanced**
    - "Open full SillyTavern" → Advanced screen
- **About**
    - App version
    - Open-source licenses → screen that starts with the app's own license (AGPL-3.0-only, no warranty, link to the source on GitHub), then each third-party notice, including the Aegis wrapper's ISC license in full
    - Built (slice 4): `ui/settings/licenses/`, a full-screen destination; each entry has Show license (full text from `res/raw`). The app's section shows "Copyright (C) 2026 TravelingTavern contributors" above the no-warranty notice. Entries: the bundled `session-lease.js` (AGPL-3.0-only), Aegis (ISC), Inter (OFL 1.1), Protocol Buffers inside DataStore and Tink (BSD-3-Clause), the Public Suffix List inside OkHttp (MPL 2.0), and one entry for every runtime library under Apache 2.0 (decision 15)

### Full SillyTavern (`ui/fullsillytavern/FullSillyTavernScreen.kt`)

- Top app bar: back, title "Full SillyTavern"
- Body: the shared `SillyTavernWebView` with `tt-clean` **removed** (the 1.7 layout and, later, the deferred texting style's `tt-style-*` classes only apply under it)
- On leaving: restore `tt-clean`
- A small info banner on first visit: "Changes here save to your SillyTavern, same as on desktop"
    - Dismissable (×); shown only on the first visit, remembered on the phone (`advanced_banner_seen`)
- Back (the arrow or the system gesture) always leaves Advanced, also under the parked scrim, which hands Back to the app (decision 5)

### ViewModels

- `SettingsViewModel` — observes `ServerConfig`; exposes `SettingsUiState(serverUrl, hasLogin, appVersion)` plus A8's `protection` and `dialog`
- `FullSillyTavernViewModel` — the first-visit banner only. Clean mode follows the current destination instead (decision 12)

## Notes

- Keep Settings short. Anything SillyTavern already has a setting for stays in SillyTavern (reachable through Advanced)
- Licenses screen can be a simple hand-maintained list for now
- AGPL section 5(d): a program with an interactive interface shows its license notice and that there is no warranty; the licenses screen covers it (decided 2026-11-22)
- **Advanced and the session lease (checked 2026-11-21):** Advanced shows the same shared WebView page, so it is under the lease like every other screen: while this phone holds the lease its changes save to SillyTavern, and while parked the scrim covers it and nothing saves. The first-visit banner ("Changes here save to your SillyTavern, same as on desktop") still fits and needs no lease wording; the scrim explains the parked case
- **1.0.0 scope (user decision, 2026-11-21):** no "Notify me — Coming soon" row: it returns with Phase 8, wired up. No Appearance section: it's a later nice-to-have (`project-schema.md` → Later). "Settings" is renamed **Me** everywhere, matching the tab (`ui/me/MeScreen.kt` already exists as the placeholder). *Update 2026-11-29: the label stays "Me", but code names use Settings (decision 2)* *(Update 2026-11-29: renamed Settings)*

## Decisions (2026-11-29, user)

1. Desktop protection (A8) stays on Me, between Server and Advanced *(Update 2026-11-29: renamed Settings)* *(Update 2026-11-29: renamed Overwrite protection, 1.8b)*
2. "Me" lives only in the `tab_settings` string; the package, classes, files and routes use Settings (`ui/settings/`, `SettingsScreen`, `SettingsViewModel`, `Routes.Tab.SETTINGS` = `tab/settings`), so renaming the tab is a one-string change *(Update 2026-11-29: renamed Settings)*
3. Change server keeps the saved password only while the address stays on the same server; a new address needs the password again, so the login is never sent to another machine (username too: decision 9)
4. Advanced reveals the shared WebView under its own bar and gives the page the input bar's space while open. Known limit: one page re-layout (a short blank) on opening and closing Advanced
5. Advanced: clean mode comes back after the app is killed or restarted while Advanced is open; while another device holds the session, Back always leaves Advanced (no lockout)
6. No API connections row in 1.8 (1.11 adds it)
7. "Login saved" means a username is saved; the password is never shown
8. Version `0.1.24` (`versionCode` 52) for the whole feature, built in five slices: Me layout, Change server, Advanced, Licenses, final pass *(Update 2026-11-29: renamed Settings)*
9. (Implementation) Change server: saving says what happens to the stored password (`PasswordUpdate`: Keep, Replace, Clear). The data layer clears a kept password if the address or the username changed or the login was turned off, and hands the stored password to the connection test only for the saved server and username, so the same-server rule holds in one place even if a screen gets it wrong; the password never enters any UI state. A changed username needs the password typed again, the same as a changed address: Keep is never used then (changed 2026-11-29, user; it first kept the password); a stored password that can't be decrypted is dropped instead of kept
10. (Implementation) The saved address loads after Connect opens (a few ms); if the user already typed, it never overwrites their input
11. (Implementation, reviewer) The connection test sends exactly the login typed on Connect: its request is tagged `SkipSavedAuth`, so the shared client's `BasicAuthInterceptor` never adds the saved login. Before, a test with the login switched off could pass on the saved login, and the save then dropped it
12. (Implementation) Clean mode isn't switched by `FullSillyTavernViewModel` on enter / exit: the app shell derives it from the current destination (`pageChromeFor`: off only on full SillyTavern) and the shared WebView applies it. So it comes back however full SillyTavern is left (arrow, gesture, Back under the scrim), a fast re-open can't race an old exit, a process restore into full SillyTavern turns it off again, and a fresh start always has it on (it isn't saved)
13. (Implementation) The banner is marked seen when it first shows, but stays for that whole visit until dismissed
14. `PlaceholderScreen` is unused since Advanced is built; kept until the user decides (files aren't deleted without asking)
15. (Implementation) Licenses: every runtime library (AndroidX, Kotlin / kotlinx, JetBrains Compose, Dagger / Hilt, OkHttp / Okio, Coil, Tink, Gson, Guava, Accompanist, Error Prone, JSR 305, javax / Jakarta Inject, JSpecify) was checked to be Apache 2.0 from its POM, so they share one entry and one license text. Code that libraries copy into their own jars has its own entries (reviewer): protobuf-lite inside DataStore and Tink (BSD-3-Clause, text from protobuf's LICENSE) and the Public Suffix List inside OkHttp (MPL 2.0, OkHttp's own NOTICE). Check the jars too, not only the POMs. The texts are copied, not retyped: AGPL from the repo's `LICENSE`, OFL from `licenses/Inter-OFL.txt`, Apache 2.0 from the AndroidX jars, ISC from `TavernWebChromeClient.kt`'s header. Keep the list in step when a runtime dependency is added. Copyright line: "Copyright (C) 2026 TravelingTavern contributors" (user, 2026-11-29), so the screen has every Appropriate Legal Notice of AGPL section 0
16. Known limit (user, 2026-11-29: later): with TalkBack, the revealed page (Chat, Advanced) is read before the top bar's Back, because the WebView comes before the screens in the shell
17. `PlaceholderScreen` deleted in slice 4 (user), replacing decision 14
18. (Implementation) Licenses has no ViewModel: static content, no state beyond Show / Hide (`rememberSaveable`); a license text is read on IO only when shown
19. (Found in slice 5) A page holding the session learns of a takeover only at its next write or when the app comes back to the foreground (`onForeground()`), by the extension's design (no polling; extension spec: "the original parks at its next write"). So an idle Advanced isn't parked right away; it is as soon as it saves or the app returns. Back under the scrim was checked that way
20. The tab is named **Settings** (user, 2026-11-29), not Me: only the `tab_settings` string changed (decision 2 kept it to one string), and the docs say Settings tab. Dated decisions keep "Me" with an update note

## Verify on Device (2026-11-29, API 37 emulator against the test install)

- [x] Settings: Personas (list, no chat locked), Server (address, "No login"), Change server, Desktop protection, Advanced, About (version, licenses); Back from each, Back from Settings lands on Chats; light mode, plus Settings in dark
- [x] Change server: saved address shown, switch off without a login; Connect unchanged saves and returns; a placeholder address with the login on shows no hint (no login saved) and Back keeps the saved server. Login-saved path (switch on, keep / retype hints): unit and Compose tests only, the test install has no login
- [x] Advanced: full UI below the bar down to the navigation bar, first-visit banner and ×, page takes taps; arrow and system Back restore clean mode; second visit no banner; killed in the background → restored with clean off, Back → on; force-stopped → fresh start, clean on; light and dark
- [x] Advanced while parked (another page took the session, then the app returned to the foreground): the scrim shows, Back leaves Advanced (clean on) and stays parked on Settings; two more Backs → Chats → out of the app
- [x] Licenses: AGPL notice with the copyright line first, source link, Show / Hide (35 KB AGPL text), all six notices; light and dark
- [ ] Pixel 8 (daily phone): not used for checks

## References

- @context/coding-standards.md
- @context/specs/phase1-7-chat-screen-spec.md
