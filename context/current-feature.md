# Current Feature

Fix: audit follow-ups (2026-12-02 audit) — branch `fix/audit-2` — **In progress**

## Status

**In progress (2026-12-02).** One commit per item.

## Goal

Act on the 2026-12-02 app audit (local report in `context/audits/`):

1. **Reply notification test items:** the 1.0.0 test list asks for the reply notification and its small icon, which can't show on Android 13+ before Phase 8 (no `POST_NOTIFICATIONS`, session lease spec D31). Reword the list to what can be checked
2. **Chat reload while editing:** coming back to the app re-reads the open chat and closes a message edit in progress, losing the typed text. Skip the re-read while SillyTavern's message editor is open
3. **SillyTavern's own login page:** with SillyTavern's user accounts on, Connect passes and the tabs spin forever on the hidden login page. Say so and offer full SillyTavern
4. **Editor typing:** check on the emulator whether fast typing drops letters in the lorebook entry, persona and character editors; fix only if it does
5. **1.0.x list:** log the remaining audit items in `project-schema.md`

## Decisions

- **Reply notification (made while the owner was away; to review):** no permission request added. The session lease spec (D31, corrected 2026-11-21) decides the app doesn't declare or ask for `POST_NOTIFICATIONS` until Phase 8, so the notification not showing on Android 13+ is by design, and asking now would change that spec's scope. Instead the two 1.0.0 test items now check what can be seen (the reply finishes in the background; the themed icon), and Phase 8 gets the permission item with the small-icon check
- **Chat reload while editing:** skip the re-read rather than re-run it once the edit ends (after a confirmed edit SillyTavern saves the chat itself, and a re-read racing that save could redraw the old text). The skip applies only while the app's page holds the lease, protection is on and the desktop extension reported. Otherwise (protection off, continuing without protection, or no extension on the desktop) another page may have added messages, and confirming the edit on the old copy would save over them, so the re-read runs as before and the typed text is lost rather than SillyTavern data. Applies to every `reloadChat` (the return and the re-read after a `stale` answer); the re-read when opening a chat marked stale still runs

## Checks

- **Chat reload while editing (`0.1.47`, emulator, leaseTest build, test install):** opened a chat, opened SillyTavern's editor on the last message and added text, pressed Home and came back: the editor and its text stayed, and a marker on the drawn messages showed the chat wasn't redrawn. With no editor open, the same return redrew the chat (the re-read still runs). The edit was cancelled, so nothing was saved. Re-checked after the skip was limited to a protected page (lease held, extension reported): same result. The unprotected path is covered by unit tests only

## Known limits

- **Chat reload while editing:** a return during an edit skips the re-read; it isn't run again when the edit ends. Safe while protected: another page can only write after taking the lease, and then the app's page is parked and reloads on Use here (a desktop tab opened before the extension was installed has no lease until it is reloaded, as everywhere else). Without protection or the desktop extension the re-read still closes the editor and its typed text is lost

## History
