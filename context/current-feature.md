# Current Feature

1.10b Edit a character (simple) — `0.1.29` (branch `feature/edit-character`)

## Status

**Completed.** All four slices done and reviewed; merged into `dev`, branch `feature/edit-character` deleted. Spec: `context/specs/phase1-10b-edit-character-spec.md`.

## Goal

Edit a character's picture, description and first message from Chat's ⋮ and a long-press on a Characters card. The name is shown, read-only. The 1.10 Create a character screen and ViewModel get an edit mode (names kept, user 2026-11-30). The card is read fresh with SillyTavern's `getOneCharacter`; Save sends only the changed fields through SillyTavern's own `/char-update`, so every other field stays as it is. `versionCode` 57.

## Slices

1. **Verify and bridge:** settle the spec's (verify) items on the test install; `requestCharacterCard` and `updateCharacter` in `bridge.js` (names in `st-selectors.js`), the `characterCard` message, `BridgeClient` calls; parser and `BridgeScriptTest` tests. Version bump
2. **Data and domain:** `CharacterRepository` load (10 s) and update (20 s), only changed fields, one failure type, Characters refresh after success; repository tests
3. **Screen and entry points:** edit mode in `CreateCharacterViewModel` / `CreateCharacterScreen` (loading, load error with Retry, read-only name, first-message line, Save and Back rules), route `character/edit/{characterId}`, Chat ⋮ and the Characters long-press menu; ViewModel and Compose tests, previews
4. **Device pass and docs:** the spec's Verify on Device list on the emulator against the test install; the server-off check only with the user's OK, otherwise unverified and on the 1.0.0 end-to-end list; the upload watch's 25 s cap; editing the character whose chat is open (nothing opens or flashes in clean mode, the chat isn't reloaded); ui-guidelines, project-schema, history

## History

- **1.10b Edit a character (`0.1.29`, `versionCode` 57):** the Create a character screen gets an edit mode (route `character/edit/{characterId}`), opened from Chat's ⋮ (enabled while a reply generates) and a long-press sheet on Characters cards ("Character options"). The card is read fresh with SillyTavern's `getOneCharacter` (10 s, Retry; fields hidden until it arrives); Save sends only fields that differ exactly as typed through `/char-update`, which merges on the server; the name is read-only
- Decisions: a failed picture upload only toasts while `/char-update` returns the key, so the bridge watches that call's `edit-avatar` answer passively (2 xx within 2 s, self-disarms at 25 s) and fails the save otherwise; the same gap in Create is a later item. An emptied Description or First message is saved as empty (source), so no UI block. The edit route pops only while resumed. New coding standard: comments say what code does, no spec IDs or phase tags
- Known look: SillyTavern's success toast shows over the chat after saving from Chat's ⋮ (left as is; app-wide toast handling later)
- Not verified: the server-off load (on the 1.0.0 end-to-end list), the new picture in the Chats list, TalkBack's speech, the Pixel 8
