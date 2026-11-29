# Current Feature

1.8 Settings tab & Advanced — `0.1.24` (branch `feature/me-tab`)

## Status

**Completed.** Merged into `dev`, branch `feature/me-tab` deleted. Five slices plus the rename to Settings; spec: `context/specs/phase1-8-settings-advanced-spec.md`.

Next version numbers: 1.10 and 1.11 each take the next free number when they start (`0.1.25` on).

## Slices

1. [x] Me layout: Personas, Server (address, login saved), Desktop protection, Advanced, About (version); "Me" only in `tab_settings`, Settings in code names *(Update 2026-11-29: renamed Settings)*
2. [x] Change server: Connect shows the saved address and username, login switch on; empty password keeps the saved one on the same server
3. [x] Advanced: full SillyTavern under a back / "Full SillyTavern" bar, clean mode off and back on (also after a kill or restart), first-visit banner, never traps you while parked
4. [x] Licenses: AGPL-3.0-only notice first, then the third-party notices; `ui-guidelines.md` full-screen list
5. [x] Final emulator pass, spec checklist, history entry; README: remove the Speech Recognition row from the SillyTavern extensions table (keyboard voice typing now, Android speech-to-text for voice notes; user, 2026-11-29)

## Decisions while building

1. Desktop protection (A8, session lease) stays on Me, between Server and Advanced (user, 2026-11-29) *(Update 2026-11-29: renamed Settings)*
2. "Me" lives only in the `tab_settings` string; classes, files, routes and the package use Settings (`ui/settings/`, `SettingsScreen`, `Routes.Tab.SETTINGS`), so the tab can be renamed by changing one string (user, 2026-11-29) *(Update 2026-11-29: renamed Settings)*
3. The saved password is kept only when the address stays on the same server; a new address needs the password again, so the login is never sent to another machine (user, 2026-11-29)
4. Advanced reveals the shared WebView under its own bar and gives the page the input bar's space while open: one page re-layout (a short blank) on opening and closing Advanced, a known limit (user, 2026-11-29)
5. No API connections row in 1.8: the spec has none; 1.11 adds it
6. "Login saved" means a username is saved (a login without a password is still a login); the password is never shown
7. Versioning: `0.1.24`, `versionCode` 52, for the whole feature
8. Change server: saves say Keep / Replace / Clear (`PasswordUpdate`); the data layer re-checks the same-server rule and only hands the stored password to the connection test for the saved server. The password never enters UI state; `Replace.toString()` masks it. A changed username needs the password again, like a changed address (user, 2026-11-29); an undecryptable one is dropped
9. Password hints under the empty field: "Leave empty to keep your saved password" (same server and username) or "New server or username: enter the password" (either changed)
10. The saved address loads after Connect opens and never overwrites what the user already typed
11. The connection test sends only the login typed on Connect (`SkipSavedAuth` tag), never the saved one the shared OkHttp client adds (reviewer, slice 2)
12. Decision 9 changed (user): a changed username needs the password again, like a changed address
13. Clean mode follows the current destination (`pageChromeFor`), not Advanced's enter / exit; nothing is saved, so a fresh start always has it on and a process restore into Advanced turns it off again
14. Advanced's banner: marked seen on first show, stays for that visit until dismissed (×)
15. Known limit: one page re-layout (short blank) on opening and leaving Advanced. Found while checking, not fixed (older than 1.8): `#chat` has a hairline black border in clean mode. **Its own fix after 1.8** (user, 2026-11-29)
16. Licenses: hand-kept list in `ui/licenses/OpenSourceNotices.kt`; runtime libraries are Apache 2.0 (POMs) and share one entry, plus protobuf-lite inside DataStore and Tink (BSD-3) and the Public Suffix List inside OkHttp (MPL 2.0), found in the jars; license texts copied into `res/raw`, not retyped. Copyright line "Copyright (C) 2026 TravelingTavern contributors" (user). No ViewModel (static). `PlaceholderScreen.kt` deleted (user)
17. Known limit (user: later): TalkBack reads the revealed page before the top bar's Back on Chat and Advanced
18. Parked-screen Back check (with the user): an idle holder parks only at its next write or on returning to the foreground (extension design, no polling), so the check sends the app to the background and back. Back leaves Advanced under the scrim and goes on out of the app (no lockout)

## History

### 2026-11-29 — 1.8 Settings tab & Advanced — `0.1.24`
- Settings tab (renamed from Me before the merge, user): Personas, Server (address, login saved), Desktop protection, Advanced, About (version, licenses); "Me" only in `tab_settings`, Settings in code names (user). Change server shows the saved address and username; an empty password keeps the saved one only for the same server and username (user decisions 3, 9), enforced on Connect, in the connection test and in saving; the test no longer borrows the saved login from the shared OkHttp client (`SkipSavedAuth`)
- Advanced: full SillyTavern under its own bar, clean mode derived from the current screen (off only on Advanced; comes back after a kill, restart or Back under the parked scrim), first-visit banner. Known limits: one re-layout blank on opening / leaving, TalkBack reads the page before Back
- Licenses: AGPL notice with "TravelingTavern contributors" copyright first, then six notices incl. protobuf (BSD-3) and the Public Suffix List (MPL 2.0) found inside jars; texts copied, not retyped. README drops Speech Recognition
- Gotcha: a session holder parks only at its next write or on foreground (no polling). Not verified: the login-saved path on a device (test install has no login), Pixel 8. Found, not fixed: `#chat` hairline border (own fix later). `versionCode` 52
19. The tab is named Settings (user, 2026-11-29): only `tab_settings` changed; dated decisions keep "Me" with an update note (spec decision 20)
