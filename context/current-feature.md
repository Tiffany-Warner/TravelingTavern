# Current Feature

Fix: Edit character's Name field looks editable — `0.1.31` (branch `fix/edit-character-name-field`)

## Status

**Completed.** Checked on the emulator against the test install; merged into `dev`, branch `fix/edit-character-name-field` deleted. Not checked: TalkBack's speech (on the 1.0.0 end-to-end list).

## Goal

On Edit character the Name field is `readOnly`: it can't be changed, but it can still be focused and selected and looks like a normal field, so it reads as a bug. `versionCode` 59.

- **Shown disabled in edit mode:** `enabled = false` (Material's disabled colors, not focusable, no cursor or selection), not only `readOnly`. Create mode is unchanged; while saving, the other fields keep their current behavior (read-only)
- **Supporting text** under it in edit mode: "Names can't be changed yet."
- **TalkBack** still reads the name, plus "disabled"; fixed with semantics only if it doesn't
- **Compose test:** the edit-mode name test checks the current name, not enabled, and the supporting text; Create's name field stays enabled
- **Spec:** EC21 and the name lines in the 1.10b spec say shown disabled with that supporting text; a Decisions line
- Out of scope: renaming (later)

## History

- **Fix: Edit character's Name field (`0.1.31`, `versionCode` 59):** in edit mode the name field is `enabled = false` (Material's disabled colors, not focusable, no cursor or selection) with "Names can't be changed yet." under it; Create's field is unchanged
- Checked on the emulator against the test install: greyed in light and dark, a tap gives no focus or keyboard, a long-press no selection, text readable. Not verified: TalkBack's speech (not captured; the accessibility tree shows an EditText with the name and enabled=false, so no semantics fix was added)
