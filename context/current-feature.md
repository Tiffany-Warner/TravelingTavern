# Current Feature

1.10b Edit a character (simple) — `0.1.29` (branch `feature/edit-character`)

## Status

**In progress.** All four slices done; waiting for the user's review (merge into `dev`, then branch deletion). One open question: SillyTavern's success toast over the chat after editing from Chat's ⋮ (spec Notes → Device pass). Spec: `context/specs/phase1-10b-edit-character-spec.md`.

## Goal

Edit a character's picture, description and first message from Chat's ⋮ and a long-press on a Characters card. The name is shown, read-only. The 1.10 Create a character screen and ViewModel get an edit mode (names kept, user 2026-11-30). The card is read fresh with SillyTavern's `getOneCharacter`; Save sends only the changed fields through SillyTavern's own `/char-update`, so every other field stays as it is. `versionCode` 57.

## Slices

1. **Verify and bridge:** settle the spec's (verify) items on the test install; `requestCharacterCard` and `updateCharacter` in `bridge.js` (names in `st-selectors.js`), the `characterCard` message, `BridgeClient` calls; parser and `BridgeScriptTest` tests. Version bump
2. **Data and domain:** `CharacterRepository` load (10 s) and update (20 s), only changed fields, one failure type, Characters refresh after success; repository tests
3. **Screen and entry points:** edit mode in `CreateCharacterViewModel` / `CreateCharacterScreen` (loading, load error with Retry, read-only name, first-message line, Save and Back rules), route `character/edit/{characterId}`, Chat ⋮ and the Characters long-press menu; ViewModel and Compose tests, previews
4. **Device pass and docs:** the spec's Verify on Device list on the emulator against the test install; the server-off check only with the user's OK, otherwise unverified and on the 1.0.0 end-to-end list; the upload watch's 25 s cap; editing the character whose chat is open (nothing opens or flashes in clean mode, the chat isn't reloaded); ui-guidelines, project-schema, history

## History

- **Slice 1:** the (verify) items checked on the 1.19.1 test install (spec Notes → Live check). `getOneCharacter` comes from `getContext()`; it returns nothing and fails silently, so a read counts only when the page's entry was replaced (decision 2). A failed picture upload only toasts while `/char-update` still returns the key, so the bridge watches that call's `edit-avatar` answer passively and treats an error or no answer within 2 s as a failed save (decision 1, user). The same gap in Create is logged as a later item
- **Slice 2:** `CharacterRepository.loadCharacterCard` (`LOAD_CHARACTER_TIMEOUT_MS` 10 s, including the wait for the page, so a parked or hung page ends in an error, never a spinner) and `updateCharacter` (`UPDATE_CHARACTER_TIMEOUT_MS` 20 s; only the changed fields; a successful save refreshes Characters from the page). Every failure is one `EditCharacterException`. New domain models `CharacterCard` and `CharacterChanges`. Source check: an emptied Description or First message is saved as empty, so no UI block (spec Notes → Clearing a field)
- **Slice 3:** edit mode in `CreateCharacterViewModel` / `CreateCharacterScreen` (names kept): route `character/edit/{characterId}`, the card read before the fields show, the error with Retry, the name read-only, "Used when a new chat starts." under First message, changes compared exactly as typed, Save and Back rules (decisions 4, 6, 7). Chat's ⋮ gets Edit character (enabled while a reply generates); a long-press on a Characters card opens a sheet with Edit character (label "Character options", decision 5). Unit tests for the ViewModel; Compose tests for edit mode and the long-press, run once the emulator is up
- **Slice 4:** Compose tests ran on the emulator (28 passed). Device pass on the test install (spec Notes → Device pass): every Verify on Device item passed except the server-off load (on the 1.0.0 end-to-end list), the new picture in the Chats list (not looked at), TalkBack's speech and the Pixel 8. Found: SillyTavern's toast shows over the chat after editing from Chat's ⋮ (open). Comments on this branch no longer carry requirement IDs, decision numbers or phase tags (new rule in coding-standards.md → Quality)
