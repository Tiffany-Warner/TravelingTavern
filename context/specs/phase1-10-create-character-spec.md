# Phase 1.10 — Create a Character (simple)

## Overview

The **+** on Characters opens one native screen: a picture (optional), a name (required), a description and a first message. Save creates the character in SillyTavern with SillyTavern's own create code, through the bridge, then opens the new character's chat. The app never writes a card itself.

Phase 3 grows this same screen into the full step-by-step creator. Import (a card file) is a later feature.

## Requirements

### Entry

- The **+** on Characters (the screen's one primary action, `ui-guidelines.md`) opens the Create a character screen directly. The Create / Import sheet (`AddCharacterSheet`, "Coming soon") is removed; it comes back when Import does
- Full-screen destination: no bottom bar (`ui-guidelines.md` → Navigation)
- The Characters empty state says "No characters yet. Tap + to create one." (was "Create or import one in SillyTavern"; decision 13). Since 0.1.37 it says "No characters yet." with a "Create a character" button opening this screen (was Open full SillyTavern)

### Create a character screen (`ui/characters/create/CreateCharacterScreen.kt`)

- Top app bar: back, title "New character"
- **Picture** (optional): a round 96 dp avatar placeholder with an icon; tap (or Choose picture / Change picture) → the shared Picture sheet (Choose from photos, Browse files; no Remove), then the crop screen with a 2:3 frame. Shows the framed part; Cancel keeps the current picture; after a pick the sheet also offers Use default picture (no dialog). Without a picture SillyTavern uses its default avatar (*updated by 1.6d slice 9*)
- **Name** (required), single line. When the name has characters SillyTavern removes (Notes: `sanitize-filename`), a small hint under it: "Will be saved as: <cleaned name>". It never blocks Save; a name that cleans to nothing keeps Save disabled (decision 3)
- **Description**, multi-line
- **First message**, multi-line: what the character says when the chat opens
- **Save** at the bottom above the keyboard: the screen's one filled button, enabled when the name has a character SillyTavern keeps (Notes: `sanitize-filename`) and nothing is saving or generating
- While saving: Save shows progress, the fields are read-only
- Back with anything typed → a confirm dialog "Discard this character?" (Discard / Keep editing); with nothing typed, back just closes
- Edge-to-edge with IME insets; the fields scroll above the keyboard
- Errors: an inline message above Save, inputs kept ("Couldn't create the character. Try again."): a failed create, an unreadable picture, a refusal and an unreachable server all show it. Sent but unanswered (`MaybeSaved`): "SillyTavern didn't answer in time. Check Characters before trying again." (decision 8)
- Back while saving leaves without the dialog: nothing is discarded, the character is on its way to SillyTavern (decision 9)

### Saving

- Save sends one bridge command, `createCharacter(requestId, fields)`, answered by `characterResult { requestId, ok, avatar?, error? }`, with a 20 s timeout, as long as persona actions (`CREATE_CHARACTER_TIMEOUT_MS`; `/char-create` uploads the picture as a second request, decision 1). A timeout or an unreachable server is a failure (the inline error above). Sent but unanswered: the list is re-read from the server (up to 5 s, `CREATE_RECHECK_TIMEOUT_MS`); a card that wasn't there just before sending and carries the saved name (`CharacterName.clean`) counts as created and its chat opens; otherwise `MaybeSaved` (decisions 6, 8)
- `bridge.js` calls SillyTavern's own `/char-create` callback directly, as 1.9 does for personas (`SlashCommandParser.commands['char-create'].callback(args, '')`, not through the parser, so `{{char}}`, quotes and pipes in a field are kept as typed): `name`, `description`, `firstMessage`, `avatar` (the picture as a `data:image/…` URL), `avatarPromptResize=false` (no crop popup), `select=false`. It returns the new avatar key (`<file name>.png`); an empty string means it failed
- **Picture:** shrunk and cropped on the phone before sending: the part framed in the crop screen (2:3; was a center crop before 1.6d slice 9) scaled to 512 × 768 px (SillyTavern's own avatar size, `AVATAR_WIDTH` / `AVATAR_HEIGHT`), as a JPEG. SillyTavern stores an uploaded picture at its own size when no crop is given, so the phone does the crop. Reuses 1.9's `PictureEncoder`, with a new shape (`PictureShape.Card(crop)`, crop math in `CardCrop`; personas use `PictureShape.Original`). *(Verified in slice 3: see Notes)*
- After success: Characters refreshes with `requestCharacters(fromServer = false)` (`/char-create` already called `getCharacters()`, so the page's list is current), then the app opens the new character's chat through the existing Chat route (`openChat(avatar, chatFile = null)`). SillyTavern starts the chat with the first message as the greeting, as it does for any character without a chat *(verified in slice 3)*. Back from that chat goes to Characters, not to the create screen (the create screen is popped)
- **Not while a reply generates:** SillyTavern's own Create button refuses while generating ("Cannot create characters while generating"); `/char-create` doesn't check. Save is disabled while `generating` is true
- The command goes through `BridgeClient.run()`, so the session lease's pre-check applies (it writes)
- All `/char-create` names and the slash-command path go in `st-selectors.js`

### Out of scope

- Import (card file or URL): later
- Every other card field (personality, scenario, example messages, tags, lorebook, alternate greetings, creator notes, depth prompt), editing an existing card (1.10b: picture, description, first message), AI drafting: Phase 3. (Crop UI came with 1.6d slice 9)
- Groups

## Tests

**Unit**

- Repository: success → `requestCharacters(fromServer = false)` and the avatar key; picture unreadable, SillyTavern error, refused by the session lease, page never ready → `Failed` / `PictureUnreadable`; sent but unanswered in 20 s → the list re-read from the server: a new card with the saved name → success, else `MaybeSaved` (decisions 4, 6, 8)
- ViewModel: Save enabled only with a usable name, not while saving or generating; success → navigate to the chat with the avatar key; failure, timeout or unreachable → the inline error, inputs kept; discard dialog only when something is typed
- Name check (`CharacterName`): empty, spaces only, only characters `sanitize-filename` removes, dots only, Windows reserved names → not usable; the saved-as hint; the 255-byte cut
- `characterResult` parsing (ok, failed, missing fields, unknown fields)

**Compose UI** (`CreateCharacterContent`): empty state, Save enabled / disabled, saving state, error message, discard dialog.

## Verify on Device

On the **test install** (throwaway characters):

- Create with and without a picture; the card appears in Characters and in SillyTavern's own list (desktop), picture shape correct
- The new chat opens with the first message; back goes to Characters
- A name that already exists: a second card is created with the same display name and a different file (Notes)
- A name with `?` or `:`: SillyTavern saves it without them (Notes); decide whether the app shows that before saving
- Save disabled while a reply generates; parked (session lease): refused with the scrim
- Back while saving: the new card still shows in Characters (decision 9)

## Decisions while building

1. Timeout 20 s, like persona actions, not lorebooks' 10 s: `/char-create` uploads the picture as a second request (user, 2026-11-29)
2. The Create / Import sheet (`AddCharacterSheet.kt`) and the strings only it uses are deleted (user, 2026-11-29)
3. Names with characters SillyTavern removes: a hint under Name, "Will be saved as: <cleaned name>", no block; a name that cleans to nothing keeps Save disabled (user, 2026-11-29)
4. Slice 1: the repository refreshes Characters itself after a successful create (`requestCharacters(fromServer = false)`), as `deleteChat` re-reads its lists; the screen only navigates. Every failure (picture unreadable, SillyTavern error or empty avatar key, refused by the session lease, timeout) is one `CreateCharacterException`, logged with the reason only
5. Slice 1: `bridge.js` sends `description` and `firstMessage` as empty strings when missing (the callback would otherwise store `undefined`) and leaves `avatar` out without a picture, so SillyTavern uses its default avatar
6. Slice 1 (reviewer): a create that was sent but got no answer in 20 s fails as `MaybeSaved`, apart from a page that never got ready or a refusal (`Failed`): SillyTavern may still have created the card, and a retry would make a second one (a taken name gets a new file). The list is then re-read from the server, so a late card still shows. What the screen says for it is decided in slice 2 (open question to the user)
7. Known limit: a picture upload that fails inside `/char-create` isn't detected (SillyTavern returns the key anyway); the card keeps SillyTavern's default avatar. Not checked on the device: it can't be triggered from the app (slice 3 Notes)
8. `MaybeSaved` says "SillyTavern didn't answer in time. Check Characters before trying again."; but when the re-read list has a new card with that name (one not there just before sending, name as SillyTavern saves it), it counts as created and its chat opens (user, 2026-11-29). The re-read waits up to 5 s for the list
9. Slice 2: Back (top bar or system) while saving leaves without the discard dialog: nothing is thrown away. The app stops waiting (its refresh and any re-read don't run), but SillyTavern finishes the create; the new card should still show in Characters (`/char-create` re-reads the list). Not checked on the device: a save takes under a second; covered by unit tests (slice 3 Notes)
10. Slice 2: the picture sits in a round 96 dp avatar with a "Choose picture" / "Change picture" button under it, and "Remove picture" once one is picked; the avatar itself also opens the picker. **Replaced (1.6d slice 9, user, 2026-12-01):** the avatar and the button open the shared Picture sheet (Choose from photos, Browse files), then the 2:3 crop screen; no Remove picture (Cancel keeps the current picture)
11. Slice 2: the name is sent trimmed (SillyTavern trims it too); description and first message exactly as typed. An unreadable picture shows the "Couldn't create" message
12. Slice 2: Save while a reply generates is only disabled, with no extra text (as specced). The name rule is a pure `domain/model/characters/CharacterName` (mirrors `sanitize-filename` 1.6.3: trim, illegal and control characters, dots only, Windows reserved names, trailing dots and spaces, 255 UTF-8 bytes) used by the screen and by the repository's re-read match
13. The Characters empty state points at the +: "No characters yet. Tap + to create one." (user, 2026-11-29)
14. Slice 3 device checks run on the test install only, never the user's real server (user, 2026-11-29)

## Notes

### Slice 1 check (2026-11-29, SillyTavern 1.19.1 source on the test install)

- `createCharacterCallback` reads `args.name`, `args.description`, `args.firstMessage`, `args.avatar`, `args.avatarPromptResize`, `args.select` (names in `st-selectors.js` → `characterCreate`). It trims the name before posting (`ch_name: name.trim()`) and returns `''` on any failure (with a red toast). A picture upload that fails without the resize prompt is silent: the character is still created and the key returned, with SillyTavern's default avatar

### Device check (2026-11-29, slice 3: emulator, `leaseTest` build, SillyTavern 1.19.1 test install only)

- **Without a picture:** the card is created by SillyTavern (512 × 768 with its default avatar), description saved, the chat opens; Back from it lands on Characters
- **With a picture:** a 1200 × 600 picture in red / green / blue thirds came out as a 512 × 768 card that is all green, so the 2:3 center crop is right; SillyTavern's own list (Advanced on the phone: the same server list a desktop browser shows) shows it, its thumbnail is 96 × 144. The phone's preview and the chat's top bar show the same picture
- **Greeting:** "Hello {{user}}, welcome." is stored as typed (`first_mes`) and shown as "Hello Test Persona, welcome." when the chat opens
- **Name with `?`:** "TT Two?" showed "Will be saved as: TT Two" and was saved as "TT Two"; `:` was not tried on the device (same `sanitize-filename` rule, covered by the `CharacterName` tests)
- **A taken name:** a second "TT Two" became `TT Two1.png` (no overwrite), and its own chat opened with its own greeting; SillyTavern's list shows both
- **Save while a reply generates:** disabled with a usable name while the mock model streamed, enabled again once the reply was saved
- **Parked:** another page took the session (Use here on a headless desktop page of the test install), then Save → refused with the scrim, no card created. Back under the scrim opens the discard dialog (drawn above the scrim), Back closes it, Discard leaves to Characters, and Back leaves the app (no lockout)
- **Toast:** SillyTavern's "created successfully" toast is in the page ("Tap to close" in the accessibility tree) but not visible in the app; nothing to hide
- **Discard dialog:** Back with text typed asks; Keep editing returns to the form
- **Not verified on the device:** Back while saving (a save takes under a second; the Back sent right after Save was lost and the chat opened; covered by unit tests), a picture upload failing inside `/char-create` (decision 7, can't be provoked from the app), the empty Characters state (the test install has characters; covered by the string and the Compose test)
- Keyboard note: with the keyboard open, Save rides directly above it, so a tap meant for the field under it can hit Save

### Slice 2 check (2026-11-29, SillyTavern 1.19.1 on the test install)

- `sanitize-filename` 1.6.3, read from the test install's dependencies: with the empty replacement `/char-create`'s server route uses, it removes `/ ? < > \ : * | "` and control characters (C0, C1), empties a name made only of dots or a Windows reserved name (`con`, `prn`, `aux`, `nul`, `com0`–`com9`, `lpt0`–`lpt9`, with or without an extension), removes trailing dots and spaces, then cuts to 255 UTF-8 bytes (`truncate-utf8-bytes`). The client trims the name before posting. `CharacterName` mirrors this

### Investigation (2026-11-21, SillyTavern 1.19.1 source on the test install)

- **SillyTavern's own Create** (`public/script.js` `createOrEditCharacter`, exported): reads the whole `#form_create` DOM form (every field, hidden defaults, the crop from its popup) and posts it as `multipart/form-data` to `/api/characters/create`. Refuses an empty name ("Name is required") and creating while generating. Driving it from the bridge would mean filling SillyTavern's form fields through DOM selectors
- **`/char-create`** (`public/scripts/slash-commands.js`, `createCharacterCallback`): SillyTavern's own create without the form. Builds the same fields the form sends (defaults: talkativeness `0.5`, depth prompt depth `4`, role `system`, empty tags and greetings, `extensions: '{}'`), posts them as JSON to `/api/characters/create`, then uploads the picture to `/api/characters/edit-avatar` (`avatar` file + `avatar_url` = the new key), refreshes the list (`getCharacters()`), selects the character unless `select=false`, and returns the avatar key. `avatar` takes a `data:image/…` URL (`resolveAvatarData` in `scripts/utils.js`), `prompt`, or a same-origin path; `avatarPromptResize=false` skips the crop popup (with it, SillyTavern's crop dialog would open in the hidden page). Shows a green toast "Character "{name}" created successfully" or a red one on failure *(slice 3: it is in the page but not visible in the app; see Notes)*. No check for a running reply. **Chosen:** same approach as 1.9 personas, no DOM form
- **Server** (`src/endpoints/characters.js`, `POST /create`): `ch_name` is passed through `sanitize-filename` (the default replacement is empty, so `/ \ ? < > : * | "`, control characters, names made only of dots, trailing dots and spaces and Windows reserved names are **removed from the name itself**, not only from the file name). The card is written as a V2 card (`charaFormatData`), with SillyTavern's default avatar when no picture is uploaded. The chats folder `chats/<file name>` is created. Answers the avatar key as text
- **A taken name** (`getPngName`): no error and no overwrite. Display names may repeat; the file name is the sanitized name, and if `<name>.png` exists SillyTavern tries `<name>1.png`, `<name>2.png`, … (up to 10 000) and uses the first free one. So creating "Alice" twice gives two characters called Alice, files `Alice.png` and `Alice1.png`. The app needs no check of its own; the avatar key it gets back is the one to open
- **Picture size:** with no crop, `applyAvatarCropResize` keeps the uploaded size (`image.cover` to its own width and height). SillyTavern's own UI crops to 2:3 and, when asked to resize, to 512 × 768 (`AVATAR_WIDTH`, `AVATAR_HEIGHT` in `src/constants.js`), hence the phone-side crop above

## References

- @context/coding-standards.md
- @context/specs/phase1-9-personas-spec.md (same slash-command approach, picture encoding)
- @context/specs/phase1-6-home-character-list-spec.md (Characters tab, avatar cache keys)
- @context/specs/phase1-7-chat-screen-spec.md (opening a chat)
