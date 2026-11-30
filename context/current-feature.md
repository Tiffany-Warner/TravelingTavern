# Current Feature

1.10 Create a character (simple) — `0.1.25` (branch `feature/create-character`)

## Status

**Done on the branch, not merged.** Slices 1 (bridge and data), 2 (screen) and 3 (device pass) done; waiting for the user before merging into `dev`. Spec: `context/specs/phase1-10-create-character-spec.md`.

Versioning: `0.1.25`, `versionCode` 53, for the whole feature. 1.11 takes the next free number when it starts.

## Slices

1. [x] Bridge and data: `createCharacter` in `bridge.js` (SillyTavern's own `/char-create` callback, names in `st-selectors.js`), `characterResult` message, `BridgeClient` / `CharacterRepository.createCharacter`, the 2:3 512 × 768 picture shape for `PictureEncoder`
2. [x] Create a character screen: + on Characters opens it (Create / Import sheet removed), picture / name / description / first message, Save, discard dialog, inline error; after Save, Characters refreshes and the new chat opens with the create screen popped
3. [x] Device pass on the test install and emulator (spec's Verify on Device), spec Notes for the **(verify)** items, history entry

## Decisions while building

1. Timeout 20 s, like persona actions (user, 2026-11-29)
2. Delete `AddCharacterSheet.kt` and the strings only it uses (user, 2026-11-29)
3. Name hint "Will be saved as: <cleaned name>" when SillyTavern would strip characters; no block; empty cleaned name keeps Save disabled (user, 2026-11-29)
4. The repository refreshes Characters after a create; every failure is one `CreateCharacterException` (slice 1)
5. `bridge.js` sends empty description / first message instead of leaving them out; no `avatar` without a picture (slice 1)
6. Sent but unanswered → `MaybeSaved` (list re-read from the server), apart from not-ready / refused → `Failed` (slice 1, reviewer). Screen wording: open question (answered: decision 8)
7. Known limit: a failed picture upload inside `/char-create` isn't detected; the card keeps the default avatar (slice 3 checks it)
8. `MaybeSaved` wording "SillyTavern didn't answer in time. Check Characters before trying again."; a new card with that name in the re-read counts as created (user, 2026-11-29)
9. Back while saving leaves without the discard dialog; the app stops waiting, SillyTavern finishes (slice 2; device check in slice 3)
10. Picture: round avatar + Choose / Change picture, Remove picture (slice 2)
11. Name sent trimmed; unreadable picture shows "Couldn't create" (slice 2)
12. Disabled Save while generating has no extra text; name rule in `domain/model/CharacterName` (slice 2)
13. Characters empty state: "No characters yet. Tap + to create one." (user, 2026-11-29)
14. Slice 3 device checks on the test install only, never the real server (user, 2026-11-29)

## History

### 2026-11-29 — 1.10 Create a character — `0.1.25`
- + on Characters opens a native Create a character screen (picture, name, description, first message); saved by SillyTavern's own `/char-create` callback through the bridge (`select=false`, no crop popup), then the new chat opens in place of the form. The Create / Import sheet is gone; the empty state says "Tap + to create one"
- Picture center-cropped to 2:3 and scaled to 512 × 768 on the phone (SillyTavern keeps an uncropped upload at its own size). Name rule mirrors `sanitize-filename` 1.6.3 for the "Will be saved as" hint and Save's enabled state
- 20 s timeout like personas; sent but unanswered re-reads the list and opens a new card with that name, else "Check Characters before trying again" (a retry could duplicate: taken names get `Name1.png`)
- Gotchas: Save rides right above the keyboard; the parked scrim refuses Save and Back still gets out. Not verified on a device: Back while saving, a failed picture upload inside `/char-create` (not detected, keeps the default avatar). `versionCode` 53
