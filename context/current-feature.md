# Current Feature

1.10 Create a character (simple) — `0.1.25` (branch `feature/create-character`)

## Status

**In progress.** Slice 1 done (bridge and data). Spec: `context/specs/phase1-10-create-character-spec.md`.

Versioning: `0.1.25`, `versionCode` 53, for the whole feature. 1.11 takes the next free number when it starts.

## Slices

1. [x] Bridge and data: `createCharacter` in `bridge.js` (SillyTavern's own `/char-create` callback, names in `st-selectors.js`), `characterResult` message, `BridgeClient` / `CharacterRepository.createCharacter`, the 2:3 512 × 768 picture shape for `PictureEncoder`
2. [ ] Create a character screen: + on Characters opens it (Create / Import sheet removed), picture / name / description / first message, Save, discard dialog, inline error; after Save, Characters refreshes and the new chat opens with the create screen popped
3. [ ] Device pass on the test install and emulator (spec's Verify on Device), spec Notes for the **(verify)** items, history entry

## Decisions while building

1. Timeout 20 s, like persona actions (user, 2026-11-29)
2. Delete `AddCharacterSheet.kt` and the strings only it uses (user, 2026-11-29)
3. Name hint "Will be saved as: <cleaned name>" when SillyTavern would strip characters; no block; empty cleaned name keeps Save disabled (user, 2026-11-29)
4. The repository refreshes Characters after a create; every failure is one `CreateCharacterException` (slice 1)
5. `bridge.js` sends empty description / first message instead of leaving them out; no `avatar` without a picture (slice 1)
6. Sent but unanswered → `MaybeSaved` (list re-read from the server), apart from not-ready / refused → `Failed` (slice 1, reviewer). Screen wording: open question
7. Known limit: a failed picture upload inside `/char-create` isn't detected; the card keeps the default avatar (slice 3 checks it)

## History

(written at the end of the feature)
