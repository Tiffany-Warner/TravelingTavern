# Current Feature

1.8 Me tab & Advanced — `0.1.24` (branch `feature/me-tab`)

## Status

**In progress: slices 1–4 of 5 done.** Slice 5 starts with the parked-scrim Back check on Advanced, done with the user; if the takeover doesn't reach the emulator, find out why first (no-lockout rule). Spec: `context/specs/phase1-8-settings-advanced-spec.md`. Slices are committed and pushed to `feature/me-tab` after the reviewer approves; no merge into `dev`.

Next version numbers: 1.10 and 1.11 each take the next free number when they start (`0.1.25` on).

## Slices

1. [x] Me layout: Personas, Server (address, login saved), Desktop protection, Advanced, About (version); "Me" only in `tab_settings`, Settings in code names
2. [x] Change server: Connect shows the saved address and username, login switch on; empty password keeps the saved one on the same server
3. [x] Advanced: full SillyTavern under a back / "Full SillyTavern" bar, clean mode off and back on (also after a kill or restart), first-visit banner, never traps you while parked
4. [x] Licenses: AGPL-3.0-only notice first, then the third-party notices; `ui-guidelines.md` full-screen list
5. [ ] Final emulator pass, spec checklist, history entry; README: remove the Speech Recognition row from the SillyTavern extensions table (keyboard voice typing now, Android speech-to-text for voice notes; user, 2026-11-29)

## Decisions while building

1. Desktop protection (A8, session lease) stays on Me, between Server and Advanced (user, 2026-11-29)
2. "Me" lives only in the `tab_settings` string; classes, files, routes and the package use Settings (`ui/settings/`, `SettingsScreen`, `Routes.Tab.SETTINGS`), so the tab can be renamed by changing one string (user, 2026-11-29)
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
