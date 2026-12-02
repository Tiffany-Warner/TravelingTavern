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

## Checks

## Known limits

## History
