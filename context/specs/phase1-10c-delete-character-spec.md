# Phase 1.10c — Delete a Character

## Overview

Delete a character from the app: its card, its picture and **all of its chats**, on the user's SillyTavern, with SillyTavern's own delete code through the bridge. Today the only way is full SillyTavern. A confirmation dialog always comes first and says exactly what will be removed (user rule, 2026-12-01: every delete action asks first).

Comes after `0.1.34` and before the `1.0.0` release. Version `0.1.35` (`versionCode` 63).

## Requirements

Numbers are append-only: a dropped requirement keeps its number and is marked *Dropped*.

### Entry

- **DC1** The Characters long-press sheet (1.10b decision 5, "Character options") gets **Delete character** under Edit character, in the error color with the delete icon, like Delete in the Chats sheet
- **DC2** Chat's ⋮ menu: **no Delete character** in 1.0.0 (user, 2026-12-01, Q1). Chat's ⋮ already has Start new chat, Delete and restart and Edit character; a second, much bigger delete next to Delete and restart is easy to mistake for it
- **DC3** No new route: the sheet closes and the confirmation dialog opens over Characters

### Confirmation

- **DC4** **Always a confirmation dialog**, never a sheet or an undo snackbar: the existing `ConfirmDeleteDialog` (red delete icon, bold red first line, red button), as for chats, personas and API profiles
  - Title: **Delete {name}?**
  - Bold red line: **This deletes {name} and all of their chats on your SillyTavern.**
  - Text: **Their lorebooks stay. This can't be undone.**
  - Buttons: **Delete** (red) / **Cancel**
  - Final wording is Claude Code's to tune (keep: the name, "all of their chats", "on your SillyTavern", "can't be undone"); tell the user what was picked
- **DC5** While deleting: the dialog stays, buttons disabled, Back and outside taps ignored (`isWorking`), bounded by DC10, so the dialog always closes within 15 s (no-lockout)
- **DC6** **Not while a reply generates** (SillyTavern's delete closes the page's chat first and refuses while generating): Delete character in the sheet is disabled, no extra text (same rule as Edit's Save, 1.10b EC12). If a reply starts while the dialog is open, its Delete button is disabled (`canConfirm = false`); Cancel still works. The bridge also answers `busy` as a backstop (DC8)

### Deleting (bridge)

- **DC7** New bridge command `deleteCharacter(requestId, characterId)`. It calls SillyTavern's own **`deleteCharacter(avatar, { deleteChats: true })`**, exported from `script.js` (import by absolute URL, like `closeCurrentChat`; not on `getContext()`). This is the function the desktop's Delete button, Bulk delete and `/char-delete` all end in, so the result is the same as deleting on the desktop. The slash command isn't used: its callback only adds a confirm popup (skipped with `silent=true`) and a by-name lookup in front of the same call
  - What it does (1.19.1 source, Notes): closes the page's chat (`closeCurrentChat`), reads the character's chat list, `POST /api/characters/delete` with `delete_chats: true` (the server deletes the card file, its thumbnail and the character's whole chat folder), clears SillyTavern's own per-character data (tags, quick replies, gallery folder, attachments, prompt manager, regex allow-list), emits `CHAT_DELETED` per chat and `CHARACTER_DELETED`, then resets the page (no character selected, re-reads the character list, saves settings, `CHAT_CHANGED`)
  - Returns true only when the server said OK
- **DC8** **Before the call, the bridge closes the page's chat itself** (`closeCurrentChat()`, as 0.1.30's `deleteChat` does). Reason: after one delete SillyTavern leaves the page in its "temporary chat" state (`this_chid` undefined, `name2` = `Assistant`), and a second `deleteCharacter` in the same page would then open a **"You are currently in a temporary chat…" confirm popup** in the hidden page and wait on it forever. Closing first sets `name2` to `''`, so no popup. `closeCurrentChat` writes nothing; it returns false while a reply generates → answer `busy`
- **DC9** Answer: `characterResult { requestId, ok, avatar?, error? }` (reused from 1.10 / 1.10b). `ok` only when `deleteCharacter` returned true **and** the page's re-read list no longer has that avatar. `error`: `notFound` (not in the page's list, checked first), `busy` (DC8, or a reply generating), `failed` (anything else, a thrown error included). A thrown error is reported with the bridge's usual `error` message (its text, never card content)
- **DC10** **Timeout 15 s** (`DELETE_CHARACTER_TIMEOUT_MS`, including the wait for the page). A timeout, a refusal, an unreachable server and `failed` are one failure
- **DC11** Goes through `BridgeClient.run()`, so the session lease's pre-check applies (it writes). Parked: refused with the scrim, nothing deleted, the dialog closes, no snackbar (the scrim already says why). If the page is parked mid-delete, its requests are held, never sent; the app's wait ends at 15 s as a failure and the character is still there
- **DC12** All new SillyTavern names (`deleteCharacter`, its `deleteChats` option) go in `st-selectors.js`
- **DC13** Never an LLM call: nothing here generates

### After

- **DC14** **Success:** the dialog closes, Characters and Chats update by themselves (the bridge already posts `characters` and `recentChats` after `CHARACTER_DELETED` / `CHAT_CHANGED`). No snackbar: the card disappearing is the confirmation (SillyTavern's own "Character Deleted" toast lands in the hidden page; known look, like 1.10b's toast)
- **DC15** **Failure:** the dialog closes and a snackbar **Couldn't delete {name}.**; `busy` → **Wait for the reply to finish.** After a failure of a command that was sent, Characters refreshes from the server (`requestCharacters(fromServer = true)`, in the background, DC18), so a delete that went through after a timeout still shows as gone. A refusal by the session lease, or a page that never got ready, sent nothing, so there is nothing to refresh
- **DC16** **Hidden chats:** entries in the app's hidden-chats list for that character are removed (a chat deleted in the app is already removed from it, 1.6c)
- **DC17** **No recreated chat, no lockout:** after the delete the page has no character open. SillyTavern's `saveChat` returns early with no character (no file written), and opening any character later goes through `selectCharacter` as usual. The app's own Chat state treats the page's `chatChanged` with no chat as 0.1.30's delete of the open chat does

- **DC18** The 15 s bound covers the whole call: the refresh after a failure (DC15) runs in the background and never holds the dialog, since it goes through the session lease's pre-check, which can wait for the page or re-read the lease file (added after review, 2026-12-01)

### Out of scope

- A "keep the chats" choice (the desktop's "Also delete chat files" checkbox; user, 2026-12-01, Q2). Kept chats would be orphaned: nothing in the app or SillyTavern's UI can open them once the card is gone
- Deleting the character's lorebook. Lorebooks stay; a lorebook attached only to this character shows as **Unused** afterwards (the bridge builds attachments from the page's character list, so a deleted character's `charLore` row is ignored). SillyTavern doesn't remove that `charLore` row or the character's persona connections either; the desktop's Delete leaves them too
- Groups (not in the app)
- Undo, Recently deleted, bulk delete, Delete from Chat's ⋮ (DC2) or from the Chats list

## Tests

**Unit**

- Repository: success; `notFound`, `busy`, `failed`, refused by the session lease and the 15 s timeout → failure (busy and refused told apart); `requestCharacters(fromServer = true)` after a failure of a sent command only (none after a refusal or a page that never loaded), and the call returns at 15 s even when that refresh hangs; hidden-chats entries for the character removed on success only
- ViewModel (`CharactersViewModel`): long-press → sheet; Delete character → dialog; Cancel deletes nothing; Delete → working state, then closed; Delete disabled while generating (sheet row and dialog button); failure → snackbar with the name; `busy` → the wait snackbar; a lease refusal → no snackbar
- `characterResult` parsing for the new errors (`notFound`, `busy`)
- `BridgeScriptTest`: `deleteCharacter` arguments with quotes, spaces and emoji in the avatar key

**Compose UI** (`CharacterOptionsContent`, `CharactersContent`): the sheet shows Delete character (disabled while generating); the dialog shows the name, "all of their chats" and "can't be undone"; Delete calls back, Cancel dismisses; buttons disabled while working.

## Verify on Device

On the **test install** only, with throwaway characters (create them in the app; never delete a character that was there before):

- Delete a character with two chats and a linked lorebook: gone from Characters and Chats without a pull to refresh; on the server the card, its thumbnail and its chat folder are gone; the lorebook file is still there and shows as Unused; no new chat file anywhere
- **Two deletes in a row** without opening a chat in between: no popup in the page (DC8: `chrome://inspect`, no `.popup` open), both answer `ok`
- Delete the character whose chat was open in the page (open it, back to Characters, delete): page has no chat open, nothing saved afterwards (no `/api/chats/save`), opening another character works
- Delete a character whose chat isn't open while another character's chat is open in the page: that other chat reopens normally from Chats
- A reply generating (mock model): the sheet's Delete is grey; start a reply with the dialog open: its Delete greys, Cancel works
- Parked: desktop Chrome takes the session; Delete → refused with the scrim, the character still there on the server; Use here, then Delete works
- The server stopped mid-delete or `/api/characters/delete` held (DevTools `Fetch` pause): snackbar at 15 s, Back usable; when released, Characters shows the truth after the refresh
- A Chats row hidden for that character: gone from the hidden list (Show hidden chats no longer counts it)
- Nothing generated at any point (mock model log empty)
- Light and dark: the dialog and the red sheet row
- Not on the Pixel 8 with real characters: the device check there uses a throwaway character only, or is left to the 1.0.0 end-to-end list

## Notes

### Source check (2026-12-01, SillyTavern 1.19.1 tag, read from GitHub; re-checked on the test install)

- `deleteCharacter(characterKey, { deleteChats = true })` (`public/script.js`, exported, not on `getContext()`): if `this_chid === undefined && name2 === neutralCharacterName` ("temporary chat") it first shows `Popup.show.confirm(…)` and waits; then `closeCurrentChat()` (false while `is_send_press` → returns false); for each key: `getPastCharacterChats(chid)`, `POST /api/characters/delete { avatar_url, delete_chats }` (not OK → error toast, skipped), removes `AlertWI_` / `AlertRegex_` / `mediaWarningShown:` account-storage keys and `tag_map[avatar]`, `select_rm_info('char_delete')` (toast "Character Deleted: …"), `CHAT_DELETED` per chat when `deleteChats`, `CHARACTER_DELETED { id, character }`; then `removeCharacterFromUI()`. Returns true if at least one key was deleted
- `removeCharacterFromUI()`: `clearChat`, clicks `#character_cross`, `resetChatState()` (`name2` = `Assistant` because `this_chid` is undefined, `chat` = SillyTavern's safety system messages, `characters.length = 0`), `getCharacters()` (re-reads `/api/characters/all`), `printMessages()`, `saveSettingsDebounced()`, `CHAT_CHANGED`
- So after one delete the page is in the temporary-chat state, and the next `deleteCharacter` opens the confirm popup (DC8). `closeCurrentChat()` sets `name2` to `''` (`setCharacterName('')`), which avoids it
- `saveChat()` with no character: `fileName` is undefined and `name2 === Assistant` → returns early, nothing written
- `POST /api/characters/delete` (`src/endpoints/characters.js`): `400` if the card file doesn't exist; deletes the card, invalidates its thumbnail; with `delete_chats == true` removes `chats/<avatar without .png>` recursively (`500` on error). Doesn't touch lorebooks, groups or settings
- `CHARACTER_DELETED` listeners in 1.19.1 (none opens a popup): quick-reply (drops the character's sets), gallery (drops its folder setting), attachments (drops its Data Bank list), regex (drops the allow-list key), `PromptManager` (drops the character's prompt settings)
- `/char-delete` (`slash-commands.js`, `deleteCharacterCallback`): `char` (name or avatar key via `findChar`; current character if missing), `deleteChats` (default **false**), `silent` (default false = a confirm popup); then the same `deleteCharacter`. Returns `'true'` / `'false'`
- The desktop's Delete button: a confirm popup with "Also delete chat files", **unchecked** by default, then `deleteCharacter`

### Re-check on the test install (SillyTavern 1.19.1, 2026-12-01)

- Every name above matches the test install's own source: `deleteCharacter(characterKey, { deleteChats = true })` and `closeCurrentChat()` exported from `public/script.js`; the `inTempChat` check (`this_chid === undefined && name2 === neutralCharacterName`, `neutralCharacterName = 'Assistant'`); `POST /api/characters/delete` as described; `saveChat()`'s early return with no file and `name2 === 'Assistant'`
- One detail the GitHub read left out: `removeCharacterFromUI()` also calls `preserveNeutralChat()` / `restoreNeutralChat()` (`scripts/chats.js`). They only save and restore the temporary chat's messages in `sessionStorage`; `resetChatState()` still sets `name2` to `Assistant`, so the temporary-chat state after a delete is as described
- **Two raw deletes in a row (before the fix, through DevTools):** `deleteCharacter('Zz Delete Alpha.png')` returned true and left `this_chid` undefined, `name2` `Assistant`; `deleteCharacter('Zz Delete Beta.png')` right after opened "You are currently in a temporary chat…" in the page and was still waiting 8 s later (cancelled by hand; Beta stayed). DC8 confirmed
- The bridge's existing hooks cover DC14: `CHARACTER_DELETED` and `CHAT_CHANGED` are in `charactersChanged`, which posts `characters` and `recentChats`

### Device pass (2026-12-01, emulator API 35, `leaseTest` build `0.1.35`, test install, throwaway "Zz Delete …" characters only)

- **Two chats, a linked lorebook and a hidden Chats row** (Gamma, deleted right after Beta, with no chat opened in between, so the page was in the temporary-chat state): both answered `ok`, no popup in the page, each dialog closed in 3–4 s with no snackbar; Characters and Chats updated without a refresh; on the server the cards, thumbnails and chat folders gone, no chat file written afterwards; the lorebook file stayed and the Lorebooks tab listed it under Unused ("Not active"); Gamma's hidden-chats entry removed. Requests logged in the page during both deletes: only `/api/characters/delete` (no `/api/chats/save`, nothing generated)
- **The character whose chat was open in Chat** (0.1.33's guard, user request): Delta's chat opened in Chat and written in (`/send`, no generation), Back to Characters, Delete: the dialog held with its buttons disabled, then closed onto Characters; the page had no chat open and nothing saved. Chats, then an existing chat opened: Chat's short spinner, then the chat. No welcome screen and no endless spinner in screenshots every 0.7 s
- **Another character's chat open in the page** (Seraphina, read only): deleting Epsilon closed the page's chat (SillyTavern always does); opening Seraphina from Chats reopened the same chat file normally
- **A reply generating** (simulated: SillyTavern's `#mes_stop` shown through DevTools, which is what the bridge watches; no model call): the sheet's Delete character greyed and a tap did nothing; with the dialog open, its Delete greyed and a tap did nothing, Cancel closed it; the character stayed
- **Parked** (a desktop Chrome tab took the session): Delete → the scrim within 3 s, the dialog closed, the character still on the server; after Use here, Delete worked
- **`/api/characters/delete` held** (DevTools `Fetch`, 25 s): the dialog stayed until the 15 s bound, then "Couldn't delete Zz Delete Eta."; once released the delete went through and Characters dropped the card
- Light and dark: the sheet's red row and the dialog
- **After the review's fix (DC18, no snackbar on a refusal), on the final build:** the held request again closed the dialog at the 15 s bound with the snackbar, and the card dropped once the request went through; a delete while parked showed only the scrim (no snackbar after Use here), nothing deleted
- Not checked: the server stopped mid-delete (the held request covers the same app path); a real reply (the bridge's `busy` backstop, when `closeCurrentChat()` refuses because SillyTavern's `is_send_press` is set, wasn't reached: the bridge's own `generating` check answers first; on the 1.0.0 list)
- **Pixel 8 (user, 2026-12-01):** deleting a throwaway character works
- Seen, not changed: with Characters' search open, the keyboard comes back when the dialog closes (the search field regains focus)

### Known limits

- With overwrite protection **off**, a desktop tab that still has the deleted character's chat open can save it again, which recreates that chat file in an orphaned folder (with protection on, the desktop is parked and Use here reloads it from fresh data)
- SillyTavern's "Character Deleted" toast sits in the hidden page for a few seconds; it can show if a chat is opened right away
- SillyTavern leaves the character's `charLore` row and persona connections in settings (same as the desktop's Delete)
- A delete that lands after the 15 s bound leaves the character's hidden-chats entries behind: harmless, since no chat matches them any more
- The options sheet and the dialog live in `CharactersViewModel` (like Chats): they survive rotation, but after process death they come back closed (the safe direction for a delete confirmation). The sheet holds a copy of the character, so one deleted on the desktop while it's open answers `notFound` ("Couldn't delete …")

## Decisions (user, 2026-12-01)

| # | Question | Decision |
|---|---|---|
| Q1 | Delete character also in Chat's ⋮? | **Decided (user, 2026-12-01): long-press on Characters only** |
| Q2 | Always delete the chats, or a "Also delete chats" choice like the desktop (unchecked there)? | **Decided (user, 2026-12-01): always delete them** |

## References

- @context/specs/phase1-10b-edit-character-spec.md (Character options sheet, `characterResult`)
- @context/specs/phase1-6c-chats-actions-spec.md (`closeCurrentChat` before a delete, hidden chats, `ConfirmDeleteChatDialog`)
- @context/specs/phase1-9-personas-spec.md (`ConfirmDeleteDialog`)
- @context/specs/session-lease-app-spec.md (pre-check and refusal with the scrim)
