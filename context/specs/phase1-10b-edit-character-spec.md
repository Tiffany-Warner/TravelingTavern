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
- **EC7** **Load failed or timed out (10 s, `LOAD_CHARACTER_TIMEOUT_MS`, including the wait for the page, so a parked or never-ready page ends here, not on a spinner):** an inline message "Couldn't load this character." with **Retry**; Back always works. No other state blocks Back (no-lockout)
- **EC8** **Picture:** shows the current portrait. Tap (or **Change picture**) opens the shared Picture sheet (Choose from photos, Browse files), then the crop screen with a 2:3 frame; the framed part is saved as a 512 × 768 JPEG like Create (`PictureEncoder`, `PictureShape.Card(crop)`). **Cancel** keeps the current picture. No Remove picture: a character always has a picture, and there is no "back to SillyTavern's default avatar" (`/char-update` has none) (*updated by 1.6d slice 9*; until then the system photo picker, a center crop and a Remove picture that only undid a new pick)
- **EC9** *Dropped (user, 2026-11-30): no renaming; see EC21*
- **EC10** **First message:** a supporting line under it: "Used when a new chat starts, and in chats you haven't written in yet." (0.1.32; was "Used when a new chat starts."). Chats with a user message keep their greeting (user, 2026-11-30); untouched chats get the new one (EC22)
- **EC11** **Save** is enabled when something changed, the values have loaded, nothing is saving and no reply is generating. While saving: progress on Save, fields read-only (as 1.10)
- **EC12** **Not while a reply generates:** Save disabled, no extra text (same rule as 1.10 decision 12)
- **EC13** **Back:** with changes → "Discard changes?" (Discard / Keep editing); without changes, or while loading or saving, Back just leaves (1.10 decision 9). Errors above Save: "Couldn't save the changes. Try again." with inputs kept

### Loading and saving (bridge)

- **EC14** **Load:** new bridge command `requestCharacterCard(requestId, characterId)`. It calls SillyTavern's `getOneCharacter(avatar)` (re-reads the card from the server, so a change made on the desktop shows; it also refreshes the page's own copy), then answers `characterCard { requestId, ok, name?, description?, firstMessage?, error? }`. Only these three text fields cross the bridge; nothing is logged but the type. Verified (slice 1): `getOneCharacter` is on `getContext()`; it returns nothing and fails silently, so the bridge reads the page's refreshed entry and counts the read only when that entry was replaced (decision 2)
- **EC15** **Save:** new bridge command `updateCharacter(requestId, characterId, fields)`, which calls SillyTavern's own `/char-update` callback directly, as 1.10 does for `/char-create` (`SlashCommandParser.commands['char-update'].callback(args, '')`, not through the parser, so `{{char}}`, quotes and pipes are kept as typed). Arguments: `char` = the avatar key, then **only the fields that changed** (`description`, `firstMessage`, `avatar` as a `data:image/…` URL; never `name`, EC21) and `avatarPromptResize=false`. Answer: `characterResult { requestId, ok, avatar?, error? }` (reused from 1.10). It returns the avatar key; an empty string means it failed
  - What `/char-update` does (1.19.1 source, `updateCharacterCallback`): posts only the given fields to `/api/characters/merge-attributes`, which **reads the card file on the server and merges into it**, so every other field, and any change the desktop made to a field the app didn't touch, is kept. Then it uploads the picture (`uploadCharacterAvatar`, same file name), re-reads the card (`getOneCharacter`), emits `CHARACTER_EDITED`, and refreshes SillyTavern's panel if it's the open character
  - Verified (slice 1): `findChar` matches the open character by name or key first, then any character by key; the bridge checks the returned key equals `characterId`; anything else is a failure
  - A failed picture upload only toasts and `/char-update` still returns the key, so the bridge also watches that upload's answer (decision 1)
- **EC16** **Timeout 20 s** (`UPDATE_CHARACTER_TIMEOUT_MS`, including the wait for the page, like create: the picture is a second request). A timeout, a refusal, an unreachable server or an empty key are one failure: the inline error (EC13). No `MaybeSaved` state: saving the same changes again is harmless (a merge, not a new card)
- **EC17** After success: Characters refreshes (`requestCharacters(fromServer = false)`; `getOneCharacter` already updated the page's list) and the screen closes back to where it came from (Chat or Characters). The new picture shows without a pull to refresh: the card file's change time moves, so `tt_v` changes (0.1.15). Verified (slice 1): the bridge's `characters` message follows `CHARACTER_EDITED`. Chat's top bar showing the new picture is checked in the device pass
- **EC18** Both commands go through `BridgeClient.run()`, so the session lease's pre-check applies to Save (it writes). Parked: refused with the scrim, inputs kept
- **EC19** All new SillyTavern names (`char-update`, its argument names, `getOneCharacter`) go in `st-selectors.js`
- **EC20** Never an LLM call: nothing here generates. `/char-update` doesn't, and the screen has no Draft with AI

### Name

- **EC21** **No renaming in 1.10b** (user, 2026-11-30: too complex for now; later). In edit mode the name field shows the current name **disabled** (`enabled = false`: Material's disabled colors, not focusable, no cursor or selection), with the supporting text "Names can't be changed yet." (0.1.31, user, 2026-11-30: read-only alone looked like a normal field and read as a bug); `characterCard` still carries it. The bridge never sends `name` to `/char-update`. Renaming stays in SillyTavern itself (Settings → Open full SillyTavern, or the desktop)

### Greeting of an untouched chat

- **EC22** **An untouched chat gets the card's current greeting** (user, 2026-11-30, 0.1.32). Found on the test install: edit the First message from Characters, Save, open the chat: the old greeting showed, because tapping a character reopens its current chat file, and SillyTavern adds a greeting only to an empty chat. Since 0.1.30 untouched chats aren't listed, so it looked like the edit hadn't saved. The bridge's `refreshUntouchedGreeting` does what SillyTavern's desktop editor does after a save (`createOrEditCharacter`):
  - **When:** every time the app opens a chat (after it's loaded, before `chatOpened`), and after `updateCharacter` succeeds when the edited character's chat is the one open in the page
  - **Only if untouched**, SillyTavern's rule: no group, `chat_metadata.tainted` not set, and 0 messages or 1 that isn't the user's or a system message. Skipped (not waited for) while a reply generates
  - **Only if out of date:** the greeting is built the way `getFirstMessage()` does (first message through the AI-output regex scripts, alternate greetings as swipes, `swipe_id` 0) and compared with message 0's texts (its swipes, or its text when it has none). Equal: nothing happens (no save; a greeting the user swiped to stays). An empty built greeting: nothing happens
  - **Rebuild:** SillyTavern's own steps in the desktop's order: replace the chat with the greeting, `MESSAGE_RECEIVED` (`first_message`), `clearChat`, `printMessages`, `CHARACTER_MESSAGE_RENDERED` (`first_message`), then its normal chat save (the session lease wraps it as usual). Same chat file; no new file, no delete, no LLM call
  - A chat with any user message keeps its greeting (EC10)
  - `chatOpened` waits for the redraw, not for the save (the app waits at most 3 s for `chatOpened`)
  - **Known limits:** (1) On open, SillyTavern's own `first_message` events follow `CHAT_CHANGED`; the refresh runs after the chat has settled (`whenChatSettled`), so a very slow `CHAT_CHANGED` listener could let them land after the rebuild and an extension (TTS, translate) could handle the greeting twice. (2) With overwrite protection off, a page holding an old copy of the card could rebuild a greeting-only chat back to the old greeting (with protection on, a desktop edit parks the page and Use here reloads it). (3) An AI-output regex script whose replacement uses a changing macro (`{{random}}`, `{{time}}`) builds different text each time, so such a character's untouched chat is rebuilt and saved on every open

### Out of scope

- Every other card field (personality, scenario, example messages, tags, creator notes, alternate greetings, lorebook, depth prompt): Phase 3. Until then: Settings → Open full SillyTavern
- Renaming (EC21), and a "save as a copy with a new name" workaround: SillyTavern's duplicate copies only the card file (as `<file name>_1.png`), not its chats, so it isn't a rename; the old character would still need deleting, which the app can't do yet
- Resetting to SillyTavern's default avatar (crop UI came with 1.6d slice 9)
- **Later:** Create (1.10) has the same picture gap as decision 1: `/char-create` with a picture whose upload fails only toasts and still returns the new key, so the app reports success with the default avatar. Not fixed here (user, 2026-11-30)
- Deleting a character: 1.10c
- Duplicating, favorites, groups

## Tests

**Unit**

- Repository: load success; load failure and 10 s timeout; save sends only the changed fields; success → `requestCharacters(fromServer = false)`; SillyTavern error, empty or different avatar key, refused by the session lease, 20 s timeout → one failure
- ViewModel: edit mode loads before showing fields; the name can't change in edit mode; Save enabled only with a change, not while loading, saving or generating; Discard dialog only with changes; Back while loading or saving leaves; a new picture with its framing is a change (Remove picture until 1.6d slice 9); success closes
- `characterCard` parsing (ok, failed, missing fields, unknown fields)
- `BridgeScriptTest`: `updateCharacter` arguments with quotes, backslashes, newlines, `{{char}}`, emoji

**Compose UI** (`CreateCharacterContent` in edit mode): loading, load error with Retry, filled fields, name disabled with "Names can't be changed yet." (Create's stays enabled), Save disabled until a change, "Discard changes?" dialog, Edit character title.

## Verify on Device

On the **test install** only (throwaway characters):

- Edit each field alone and all three together; the desktop shows the same after a reload, and fields the app doesn't edit (personality, scenario, tags, a lorebook link) are unchanged
- Change a field on the desktop, then open Edit in the app: the new value shows (fresh read)
- New picture: shows in Characters, Chats and Chat's top bar without a pull to refresh; 2:3 shape
- Name field is disabled in edit mode (greyed in light and dark, can't be tapped into, text still readable), shows the current name and "Names can't be changed yet."
- Edit the open character from Chat's ⋮; back in the chat, the top bar shows the change and the chat didn't reload
- Save disabled while a reply generates; parked → refused with the scrim; Back under the scrim works
- Load with the server off (Tailscale off): the error with Retry within 10 s, Back works (only with the user's OK to stop the server; otherwise unverified and on the 1.0.0 end-to-end list)
- The upload watch's 25 s cap (decision 1) disarms when `/char-update` never returns
- Edit from a cold-started chat (deep link, Characters list not loaded yet): the current picture shows once the list arrives
- Back tapped twice quickly on Edit opened from Chat's ⋮: back in the chat, not further
- Greeting of an untouched chat (EC22): open a character and go back without writing; Edit its First message from Characters → Save → open it: the new greeting, same chat file on the server with the new text, no second file. The same from Chat's ⋮ with the chat open: the greeting updates on screen after Save, no reload. A chat with a user message keeps the old greeting. An untouched chat whose greeting is current: no `/api/chats/save` on open. Alternate greetings: a swipe to greeting 2 survives reopening; after a First message edit the chat is back on greeting 1 with the new text and the alternates still swipe. Nothing generated at any point
- Edit the character whose chat is open: `/char-update` refreshes SillyTavern's own character panel (`select_selected_character`), so check nothing opens or flashes in clean mode and the open chat isn't reloaded

## Decisions while building

1. **A failed picture upload is a failed save** (user, 2026-11-30, slice 1). `/char-update` merges the text, then uploads the picture; a failed upload only toasts and the command still returns the avatar key. The bridge watches only that one call's `/api/characters/edit-avatar` request, passively (a `PerformanceObserver` on resource entries and their `responseStatus`, like the interrupt's save watch, so the lease's fetch wrapper stays the only one), and waits at most 2 s after the command returns for its entry (`AVATAR_UPLOAD_WAIT_MS`). Only a same-origin entry with a 2xx status counts; another status, a network error (status 0) or no entry is a failure. It fails closed: a WebView before Chrome 109 has no `responseStatus`, so a picture save there always reports a failure (the emulator's is 124). The watch disarms itself after 25 s if the command never returns. The text merged by the same call is already saved then; retrying is harmless (a merge)
2. **EC14 changes** (slice 1): `getOneCharacter` is taken from `getContext()` (no module import needed), and since it returns nothing and fails silently, the bridge reads the refreshed entry from `characters` and treats an entry that wasn't replaced (same object) as a failed read; a character that isn't in the page's list answers `notFound`
3. `requestCharacterCard` answers `characterCard` with `error` `notFound` (not in the page's list) or `failed`; `updateCharacter` answers `characterResult` with `error` always `failed`, an unknown character included; `characterCard` sends `name`, `description` and `firstMessage` (`first_mes`) as strings, empty when missing. `avatarPromptResize=false` is always sent (harmless without a picture)
4. **Changes are compared exactly as typed** (user, 2026-11-30, slice 3): a field is a change when its text differs from the loaded card's in any way, spaces and an emptied field included; nothing is trimmed. Only changed fields go into `CharacterChanges`; Save is disabled while it is empty
5. **The long-press opens a bottom sheet**, the Chats list's pattern (EC2 "like the Chats list's long-press menu"; ui-guidelines "Sheets over dialogs for choices"): the character's avatar and name, then Edit character. The card's long-press label is "Character options" (user, 2026-11-30, slice 3). The sheet's option row moved to a shared `ui/components/SheetOptionRow` used by both sheets
6. **Edit mode is the route's character ID** (`SavedStateHandle`); no ID is create mode. While the card loads or after a failed load, the Save bar isn't shown (only the spinner or the error with Retry). The current picture comes from the Characters list (`portraitUrl`, `tt_v`), shown until a new one is picked
7. **Leaving mid-save just leaves** (user, 2026-11-30, slice 3): no "are you sure"; the save goes on in the page (a merge, harmless), and the screen's own wait ends with it
8. **The edit route pops only while it is resumed** (`dropUnlessResumed`, slice 3 reviewer): Back tapped twice, or a save finishing after Back, sends a second Close during the exit animation, and a second pop would also close the Chat underneath
9. **The name is shown disabled, not only read-only** (user, 2026-11-30, 0.1.31): a read-only field could still be focused and selected and looked editable. `enabled = false` in edit mode, with the supporting text "Names can't be changed yet."; Create's name field is unchanged, and while saving the other fields stay read-only as before
10. **Untouched chats get the new greeting, as SillyTavern's desktop editor does** (user, 2026-11-30); chats with a user message keep theirs. On every chat open and after a save of the open character, only when the greeting is out of date (EC22)

## Notes

### Source check (2026-11-30, SillyTavern 1.19.1 `release` source, read online; re-check on the test install)

- `/char-update` (`public/scripts/slash-commands.js`, `updateCharacterCallback`): arguments `char` (name or avatar key; current character if missing), `name`, `description`, `firstMessage` (→ `first_mes`), `avatar`, `avatarPromptResize`, plus others the app doesn't send. Only arguments that are present are sent. No check for a running reply. Toasts "Character "{name}" updated successfully" or "Failed to update character: …" (1.10 found the create toast isn't visible in the app; this one does show over the chat after an edit from Chat's ⋮: Device pass)
- `POST /api/characters/merge-attributes` (`src/endpoints/characters.js`), single mode: merges the body into the card read from disk, validates, writes; `400` on validation failure
- `getOneCharacter(avatarUrl)` (`public/script.js`, exported): `POST /api/characters/get`, replaces the page's entry in `characters`
- `renameCharacter` (`public/script.js`): the desktop's Rename. `/api/characters/rename` gives a **new avatar key**, then moves tags, lorebook and Author's Note links, group membership, optionally rewrites past chats, and on any error **reloads the page**. Not used here
- SillyTavern's own desktop editor updates the chat's greeting when a chat has only the greeting and the first message is edited; `/char-update` doesn't. The bridge does it itself since 0.1.32 (EC22; source check of 2026-11-30 below)

### Greeting refresh (2026-11-30, SillyTavern 1.19.1 `release` source)

- `getChatResult` (`public/script.js`) adds a greeting only when the loaded chat is empty (`getFirstMessage()`, then `saveChatConditional`), so a reopened greeting-only chat keeps its old text
- `createOrEditCharacter`, after an edit: `shouldRegenerateMessage = !isNewChat && message.mes && !selected_group && !chat_metadata.tainted && (chat.length === 0 || (chat.length === 1 && !chat[0].is_user && !chat[0].is_system))`, then `chat.splice(0, chat.length, message)`, `MESSAGE_RECEIVED` (`'first_message'`), `clearChat()`, `printMessages()`, `CHARACTER_MESSAGE_RENDERED` (`'first_message'`), `saveChatConditional()`. It only touches the chat open in the page
- `getFirstMessage()` isn't exported. **The bridge's `buildGreeting` mirrors getFirstMessage in 1.19.1; re-check on a SillyTavern update.** It builds `{ name: name2, is_user: false, is_system: false, send_date: getMessageTimeStamp(), mes: getRegexedString(first_mes, regex_placement.AI_OUTPUT), extra: {} }`; with alternate greetings, `swipes` = [mes, …alternates through the same regex] (the first dropped when `mes` is empty, and `mes` becomes the next one), `swipe_id` 0, `swipe_info` one `{ send_date, gen_started, gen_finished, extra }` per swipe
- On `getContext()`: `name2`, `groupId` (`selected_group`), `chatMetadata`, `clearChat`, `printMessages`, `saveChat` (= `saveChatConditional`). Imported by absolute URL: `getRegexedString`, `regex_placement` (`/scripts/extensions/regex/engine.js`), `getMessageTimeStamp` (`/scripts/RossAscends-mods.js`, an ISO string). `chat` is never reassigned (`export let chat`, changed in place), so `getContext().chat` is the live array

### Clearing a field (2026-11-30, slice 2: 1.19.1 source)

- An emptied Description or First message is **saved as empty**, not skipped: `updateCharacterCallback` adds a field when `args[name] !== undefined` (the bridge calls the callback directly, so `""` arrives as `""`); `mergeCharacterUpdate` merges it with `deepMerge` (plain assignment); `TavernCardValidator` only checks that the fields exist (`Object.hasOwn`), not that they're non-empty. No UI block needed
- The only special value is the server's unset sentinel `__@@UNSET@@__`: a field set to exactly that is removed, the card then fails validation (`400`), and the save fails with the inline error. Not worth guarding

### Live check (2026-11-30, slice 1: SillyTavern 1.19.1 test install over `chrome://inspect`, a throwaway character, deleted afterwards)

- `getOneCharacter` is on `getContext()` and exported from `script.js`; it resolves `undefined`, replaces the entry in `characters` (a new object), and for an unknown key resolves without changing anything. A change written to the card outside the page (`merge-attributes`, as the desktop does) shows after it
- `/char-update` lists `char`, `description`, `firstMessage`, `avatar`, `avatarPromptResize` (plus fields the app doesn't send). Quotes, pipes, `{{char}}`, backslashes, newlines and emoji are saved as typed; personality, scenario and tags stay as they were; an unknown `char` returns `''`. CHARACTER_EDITED fires once per call, and the bridge's `characters` message followed
- Picture: a 512 × 768 JPEG data URL replaces the picture (`edit-avatar` 200). An unreadable data URL also got 200 and the card kept its previous picture (the server falls back); the app only sends pictures it encoded. The upload's resource entry arrives just **after** the command returns (so the watch waits), with `responseStatus` 400 for a refused upload and 0 for a network error. With the upload blocked (DevTools `Network.setBlockedURLs`), `updateCharacter` answered `failed`, and the first message sent in the same call was saved
- Bridge commands live: `requestCharacterCard` → `characterCard ok` / `notFound`; `updateCharacter` → `characterResult ok` for text and for a picture, `failed` for a blocked upload and an unknown character

### Device pass (2026-11-30, slice 4: emulator API 35, leaseTest build, SillyTavern 1.19.1 test install, a throwaway character with personality, scenario, a tag and a lorebook link, deleted afterwards)

- **Fields:** description alone, first message alone, picture alone and all three together each saved (`characterResult ok`) and read back from the server; personality, scenario, the tag and the lorebook link unchanged every time. The name field took no typing
- **Fresh read:** a description written to the card outside the page (`merge-attributes`, as the desktop does) showed in Edit while the page's own copy was still old
- **Picture:** a 1200 × 600 picture saved as 512 × 768, center-cropped (exact stripe edges); Characters showed it at once, Chat's top bar too. Remove picture only undid the new pick (Save disabled again)
- **From Chat's ⋮:** Edit character stays enabled while a reply generates (Start new chat and Delete and restart grey). After Save the chat wasn't reloaded (a marker on a message element survived) and SillyTavern's character panel stayed hidden. **Known look** (user, 2026-11-30: leave it): SillyTavern's own success toast "Character "…" updated successfully" shows over the chat for a few seconds after saving from Chat's ⋮ (from Characters the page is hidden, so it doesn't show). Deciding how the app handles SillyTavern's toasts app-wide is a later item
- **Generating:** Save disabled between the bridge's `generationState true` and `false` (mock model), enabled after
- **Back:** with a change → "Discard changes?"; Discard and Keep editing work; Back during the spinner and after a load error leaves. The top bar's Back tapped twice stays in the chat (decision 8). Two quick system Backs go back two screens (Edit, then Chat): two presses, normal Android behavior
- **Load errors:** the card read blocked (DevTools `Network.setBlockedURLs`) → "Couldn't load this character." at once, Retry fails again while blocked and loads once unblocked; the read held (DevTools `Fetch` pause, as a hung page) → spinner, then the error at 10 s
- **25 s watch cap:** `merge-attributes` held for about 29 s with a picture in the save: the app showed "Couldn't save the changes. Try again." at 20 s with the inputs kept; when released, the late answer was `characterResult failed` (the watch had disarmed, so the upload's 200 was never counted)
- **Parked:** desktop Chrome took the session; Save on the phone was refused by the lease (no request sent) and the scrim showed; Back under the scrim opened "Discard changes?"; Keep editing, then Use here, kept the inputs and Save went through
- **Cold start:** a deep link to the chat after a force stop, then Edit: the current picture showed (the Characters list had already arrived, so the moment before it loads wasn't reproduced)
- **Not verified:** the server off (Tailscale off) while loading: on the 1.0.0 end-to-end list (user, 2026-11-30); the new picture in the Chats list (not looked at; it uses the same `tt_v` avatar URL as Characters); TalkBack's spoken output for the long-press label (the Compose test checks the label); the Pixel 8

## References

- @context/specs/phase1-10-create-character-spec.md (the screen, picture encoding, `characterResult`)
- @context/specs/phase1-9-personas-spec.md (one editor for create and edit; slash-command callbacks called directly)
- @context/specs/phase1-6-home-character-list-spec.md (avatar `tt_v`)
- @context/specs/phase1-6c-chats-actions-spec.md (long-press menu)