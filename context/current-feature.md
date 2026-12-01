# Current Feature

1.10c Delete a character — `0.1.35` (branch `feature/delete-character`)

## Status

**Completed.** Checked on the emulator against the test install (spec Notes → Device pass) and on the Pixel 8 with a throwaway character (user, 2026-12-01); merged into `dev`. Not checked: a real reply generating and a desktop tab holding the deleted character's chat (both on the 1.0.0 end-to-end list).

## Goal

Delete a character from the app (card, picture and all of its chats) with SillyTavern's own `deleteCharacter`, from the Characters long-press sheet, always after a confirmation dialog that says what will be removed. Today the only way is full SillyTavern. Must ship before 1.0.0. `versionCode` 63.

Spec: `context/specs/phase1-10c-delete-character-spec.md` (DC1–DC17; Decisions Q1: long-press on Characters only, Q2: always delete the chats).

- **Entry:** Delete character under Edit character in `CharacterOptionsSheet` (error color, delete icon); not in Chat's ⋮
- **Confirmation:** `ConfirmDeleteDialog`: "Delete {name}?", bold red "This deletes {name} and all of their chats on your SillyTavern.", "Their lorebooks stay. This can't be undone.", red Delete / Cancel. Held with its buttons disabled while deleting, at most 15 s
- **Bridge:** `deleteCharacter(requestId, characterId)`: `notFound` if not in the page's list, `busy` while generating, `closeCurrentChat()` first (false → `busy`), then `deleteCharacter(avatar, { deleteChats: true })`; `ok` only if it returned true and the re-read list no longer has it. Answered with `characterResult`
- **Why close first:** after one delete the page is in SillyTavern's temporary-chat state, and the next `deleteCharacter` waits on a confirm popup in the hidden page (reproduced on the test install, spec Notes)
- **After:** success: no snackbar, the lists update from the bridge's `CHARACTER_DELETED` handling, the character's hidden-chats entries are removed. Failure: "Couldn't delete {name}." (busy: "Wait for the reply to finish.") and a re-read from the server
- **Disabled while a reply generates:** the sheet row and the dialog's Delete
- 0.1.33's guard: deleting the character whose chat was open in Chat leaves the app on Characters, and the next chat opens normally (spec Notes)

## History

- **1.10c Delete a character (`0.1.35`, `versionCode` 63):** Delete character in the Characters long-press sheet, always after `ConfirmDeleteDialog`; bridge `deleteCharacter` closes the page's chat first (after one delete SillyTavern sits in its temporary-chat state, and a second `deleteCharacter` waits on a hidden confirm popup, reproduced), then SillyTavern's own `deleteCharacter` with the chats; hidden-chats entries forgotten. Sheet and dialog state moved into `CharactersViewModel`
- Review fix: the 15 s bound covers the whole call (the re-read after a sent failure runs in the background, DC18); a lease refusal shows only the scrim
- Checked on the emulator (test install, throwaway characters; generating simulated via `#mes_stop`) and the Pixel 8 (user). Not verified: a real reply generating (bridge backstop), a desktop tab with the deleted chat open (1.0.0 list)
