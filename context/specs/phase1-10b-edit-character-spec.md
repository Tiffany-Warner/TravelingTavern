# Phase 1.10b — Edit a Character (simple)

## Overview

Edit three of the four things Create a character (1.10) shows: **picture, description, first message**. The **name is shown but can't be changed** (EC21). The same screen opens filled in with the character's current values; Save writes only what changed, with SillyTavern's own update code through the bridge. The app never writes a card itself, and nothing else on the card changes.

Comes after 1.11 merges and before the `1.0.0` release. Phase 3 grows this same screen into the full creator and editor (every other field); nothing here is thrown away.

## Requirements

Numbers are append-only: a dropped requirement keeps its number and is marked *Dropped*.

### Entry

- **EC1** Chat's ⋮ menu gets **Edit character** (after Start new chat and Delete and restart). Unlike those two, it stays enabled while a reply generates (the screen opens; only Save waits, EC12)
- **EC2** Long-press on a card in Characters opens a small menu with **Edit character**, like the Chats list's long-press menu (`combinedClickable`, `onLongClickLabel` "Character options"). Tap still opens the chat (user, 2026-11-30)
- **EC3** New full-screen route `character/edit/{characterId}` (`Routes.FullScreen.EditCharacter.create(characterId)`, URL-encoded like Chat). No bottom bar. Only the ID is passed; the screen loads the rest (coding standards → Navigation)

### Screen

- **EC4** The same screen and ViewModel as 1.10, in an edit mode (like the persona editor, which does Create and Edit): `CreateCharacterScreen` / `CreateCharacterViewModel` get a mode from the route (no character ID = create). Rename them only if Claude Code thinks it's clearer (`CharacterEditorScreen`); one screen either way
- **EC5** Title **Edit character**; Save button text **Save** (unchanged)
- **EC6** **Loading:** opening the screen reads the card fresh from the server (EC14), with a loading indicator in place of the fields. Fields aren't shown until the values arrive, so nothing typed can be overwritten by a late answer
- **EC7** **Load failed or timed out (10 s):** an inline message "Couldn't load this character." with **Retry**; Back always works. No other state blocks Back (no-lockout)
- **EC8** **Picture:** shows the current portrait. Tap (or **Change picture**) opens the system photo picker; the new one is cropped to 2:3 and 512 × 768 JPEG like Create (`PictureEncoder`, `PictureShape.Card`). **Remove picture** only undoes a newly picked picture; there is no "back to SillyTavern's default avatar" (`/char-update` has none)
- **EC9** *Dropped (user, 2026-11-30): no renaming; see EC21*
- **EC10** **First message:** a supporting line under it: "Used when a new chat starts." Existing chats keep their greeting (user, 2026-11-30)
- **EC11** **Save** is enabled when something changed, the values have loaded, nothing is saving and no reply is generating. While saving: progress on Save, fields read-only (as 1.10)
- **EC12** **Not while a reply generates:** Save disabled, no extra text (same rule as 1.10 decision 12)
- **EC13** **Back:** with changes → "Discard changes?" (Discard / Keep editing); without changes, or while loading or saving, Back just leaves (1.10 decision 9). Errors above Save: "Couldn't save the changes. Try again." with inputs kept

### Loading and saving (bridge)

- **EC14** **Load:** new bridge command `requestCharacterCard(requestId, characterId)`. It calls SillyTavern's `getOneCharacter(avatar)` (re-reads the card from the server, so a change made on the desktop shows; it also refreshes the page's own copy), then answers `characterCard { requestId, ok, name?, description?, firstMessage?, error? }`. Only these three text fields cross the bridge; nothing is logged but the type. **(verify)** `getOneCharacter` is reachable from the bridge (exported from `script.js`, imported by absolute URL as lorebooks do, or via `getContext()`)
- **EC15** **Save:** new bridge command `updateCharacter(requestId, characterId, fields)`, which calls SillyTavern's own `/char-update` callback directly, as 1.10 does for `/char-create` (`SlashCommandParser.commands['char-update'].callback(args, '')`, not through the parser, so `{{char}}`, quotes and pipes are kept as typed). Arguments: `char` = the avatar key, then **only the fields that changed** (`description`, `firstMessage`, `avatar` as a `data:image/…` URL; never `name`, EC21) and `avatarPromptResize=false`. Answer: `characterResult { requestId, ok, avatar?, error? }` (reused from 1.10). It returns the avatar key; an empty string means it failed
  - What `/char-update` does (1.19.1 source, `updateCharacterCallback`): posts only the given fields to `/api/characters/merge-attributes`, which **reads the card file on the server and merges into it**, so every other field, and any change the desktop made to a field the app didn't touch, is kept. Then it uploads the picture (`uploadCharacterAvatar`, same file name), re-reads the card (`getOneCharacter`), emits `CHARACTER_EDITED`, and refreshes SillyTavern's panel if it's the open character
  - **(verify)** `findChar` matches `char` by avatar key first (it does in source: `allowAvatar`), and the bridge checks the returned key equals `characterId`; anything else is a failure
- **EC16** **Timeout 20 s** (`UPDATE_CHARACTER_TIMEOUT_MS`, like create: the picture is a second request). A timeout, a refusal, an unreachable server or an empty key are one failure: the inline error (EC13). No `MaybeSaved` state: saving the same changes again is harmless (a merge, not a new card)
- **EC17** After success: Characters refreshes (`requestCharacters(fromServer = false)`; `getOneCharacter` already updated the page's list) and the screen closes back to where it came from (Chat or Characters). The new picture shows without a pull to refresh: the card file's change time moves, so `tt_v` changes (0.1.15). **(verify)** the bridge's `characters` message follows `CHARACTER_EDITED` (it's in `st-selectors.js`'s event list) and Chat's top bar shows the new picture
- **EC18** Both commands go through `BridgeClient.run()`, so the session lease's pre-check applies to Save (it writes). Parked: refused with the scrim, inputs kept
- **EC19** All new SillyTavern names (`char-update`, its argument names, `getOneCharacter`) go in `st-selectors.js`
- **EC20** Never an LLM call: nothing here generates. `/char-update` doesn't, and the screen has no Draft with AI

### Name

- **EC21** **No renaming in 1.10b** (user, 2026-11-30: too complex for now; later). In edit mode the name field is shown, read-only, with the current name; `characterCard` still carries it. The bridge never sends `name` to `/char-update`. Renaming stays in SillyTavern itself (Settings → Open full SillyTavern, or the desktop)

### Out of scope

- Every other card field (personality, scenario, example messages, tags, creator notes, alternate greetings, lorebook, depth prompt): Phase 3. Until then: Settings → Open full SillyTavern
- Renaming (EC21), and a "save as a copy with a new name" workaround: SillyTavern's duplicate copies only the card file (as `<file name>_1.png`), not its chats, so it isn't a rename; the old character would still need deleting, which the app can't do yet
- Resetting to SillyTavern's default avatar, crop UI
- Deleting a character, duplicating, favorites, groups

## Tests

**Unit**

- Repository: load success; load failure and 10 s timeout; save sends only the changed fields; success → `requestCharacters(fromServer = false)`; SillyTavern error, empty or different avatar key, refused by the session lease, 20 s timeout → one failure
- ViewModel: edit mode loads before showing fields; the name can't change in edit mode; Save enabled only with a change, not while loading, saving or generating; Discard dialog only with changes; Back while loading or saving leaves; Remove picture only undoes a new pick; success closes
- `characterCard` parsing (ok, failed, missing fields, unknown fields)
- `BridgeScriptTest`: `updateCharacter` arguments with quotes, backslashes, newlines, `{{char}}`, emoji

**Compose UI** (`CreateCharacterContent` in edit mode): loading, load error with Retry, filled fields, name read-only, Save disabled until a change, "Discard changes?" dialog, Edit character title.

## Verify on Device

On the **test install** only (throwaway characters):

- Edit each field alone and all four together; the desktop shows the same after a reload, and fields the app doesn't edit (personality, scenario, tags, a lorebook link) are unchanged
- Change a field on the desktop, then open Edit in the app: the new value shows (fresh read)
- New picture: shows in Characters, Chats and Chat's top bar without a pull to refresh; 2:3 shape
- Name field is read-only in edit mode and shows the current name
- Edit the open character from Chat's ⋮; back in the chat, the top bar shows the change and the chat didn't reload
- Save disabled while a reply generates; parked → refused with the scrim; Back under the scrim works
- Load with the server off (Tailscale off): the error with Retry within 10 s, Back works

## Decisions while building

*(Claude Code adds them here, numbered.)*

## Notes

### Source check (2026-11-30, SillyTavern 1.19.1 `release` source, read online; re-check on the test install)

- `/char-update` (`public/scripts/slash-commands.js`, `updateCharacterCallback`): arguments `char` (name or avatar key; current character if missing), `name`, `description`, `firstMessage` (→ `first_mes`), `avatar`, `avatarPromptResize`, plus others the app doesn't send. Only arguments that are present are sent. No check for a running reply. Toasts "Character "{name}" updated successfully" or "Failed to update character: …" (1.10 found the create toast isn't visible in the app; expect the same)
- `POST /api/characters/merge-attributes` (`src/endpoints/characters.js`), single mode: merges the body into the card read from disk, validates, writes; `400` on validation failure
- `getOneCharacter(avatarUrl)` (`public/script.js`, exported): `POST /api/characters/get`, replaces the page's entry in `characters`
- `renameCharacter` (`public/script.js`): the desktop's Rename. `/api/characters/rename` gives a **new avatar key**, then moves tags, lorebook and Author's Note links, group membership, optionally rewrites past chats, and on any error **reloads the page**. Not used here
- SillyTavern's own desktop editor updates the chat's greeting when a chat has only the greeting and the first message is edited; `/char-update` doesn't

## References

- @context/specs/phase1-10-create-character-spec.md (the screen, picture encoding, `characterResult`)
- @context/specs/phase1-9-personas-spec.md (one editor for create and edit; slash-command callbacks called directly)
- @context/specs/phase1-6-home-character-list-spec.md (avatar `tt_v`)
- @context/specs/phase1-6c-chats-actions-spec.md (long-press menu)