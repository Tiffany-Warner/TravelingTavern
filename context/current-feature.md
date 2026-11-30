# Current Feature

Fix: Settings groups and status icons — `0.1.28` (branch `fix/settings-groups-status-icons`)

## Status

**Completed.** Merged into `dev`, branch `fix/settings-groups-status-icons` deleted. Spec: `context/specs/phase1-8b-settings-redesign-spec.md` (S1 updated, S15 added, decision 9). Requested by the user, 2026-11-30.

## Goal

1. **Groups:** the Settings rows sit under three section headers, most-used first and the escape hatch last (like Android's own settings):
    - **You:** Personas
    - **Connection:** API connections, Server
    - **SillyTavern:** Overwrite protection, Open full SillyTavern
    - Headers: `labelLarge`, `onSurfaceVariant`, 16dp start padding, 16dp above (none above the first), 8dp below, marked as headings for TalkBack. No dividers, no cards. Never "Advanced". Footer unchanged
2. **Status icons:** an optional trailing 20dp icon on `SettingsRow`, a different shape per kind so color is never the only signal:
    - Ok: `check_circle`, new theme color `statusOk` (green, light and dark)
    - Off: `do_not_disturb_on`, `onSurfaceVariant`
    - Problem: `error`, `colorScheme.error`
    - Overwrite protection: Installed / UpdateAvailable → Ok; Off on this phone → Off; NotInstalled / AppUpdateNeeded → Problem
    - API connections: Connected → Ok; NotChecked / NotConnected → Off
    - No icon while Checking / not reported; no icon on the other rows. Icon has no content description (the status line says it)
    - Mapping in pure functions, unit tested
3. **Docs:** spec S1 + new S15 + decision; `ui-guidelines.md` Common Patterns line
4. **Tests:** unit tests for the mappings; `SettingsContentTest` headers in order, rows still open the right page; previews with Ok, Off and Problem, light and dark
5. **Version:** `0.1.28` / `versionCode` 56

## Verify

`./gradlew build`; emulator against the test install: headers and order; protection on → green check, turned off → grey; API connected → green, disconnected in full SillyTavern → grey, back → green; TalkBack headings and one item per row.

## History

- **Fix: Settings groups and status icons (`0.1.28`):** the Settings rows sit under three headers (You; Connection; SillyTavern), most-used first and Open full SillyTavern last; headers are TalkBack headings, no dividers. Overwrite protection and API connections get a trailing 20dp status icon, a different shape per kind: Ok (green check, new theme extended color `statusOk`), Off (grey bar), Problem (red exclamation)
- Decisions: grey for off on purpose and not connected, red only for something to fix; an update available still counts as Ok; no icon until the status is known; the mapping is pure functions (`protectionIcon`, `apiIcon`); header word "SillyTavern", never "Advanced"
- Gotcha: Turn off protection is only offered on a parked page in an error state; on the test install, emptying the lease file (backed up first) reaches the "damaged" park
- Not verified on a device: the Problem icon (unit tests and previews cover it), TalkBack's spoken output; `SettingsContentTest` runs before release
