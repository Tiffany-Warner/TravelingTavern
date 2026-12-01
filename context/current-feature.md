# Current Feature

Fix: hide untouched chats in the Chats tab — `0.1.30` (branch `fix/hide-untouched-chats`)

## Status

**Completed.** Checked on the emulator against the test install and on the Pixel 8; merged into `dev`, branch `fix/hide-untouched-chats` deleted. Not checked: a desktop tab open during the delete (on the 1.0.0 end-to-end list).

## Goal

The Chats tab lists a chat for nearly every character ever opened, each holding only the greeting: SillyTavern itself saves a greeting-only file whenever it opens a character with no chat (`getChatResult` → `saveChatConditional`), and the app listed every file `/api/chats/recent` returned. Deleting a character's only chat while it's open in the page made a new one at once (`replaceCurrentChat`). This reverses the 1.6c decision of 2026-11-19 (see the 1.6c spec's Notes, 2026-11-30). `versionCode` 58.

- **Hide untouched chats:** a chat the user never wrote in (empty, or only the greeting) isn't a row and doesn't count toward Show hidden chats. It stays on the server; opening the character reuses it. No exception for the chat just opened (user decision 2026-11-30)
- **Don't crowd out real chats:** the server caps by file time before counting messages, so the bridge asks for 100 + the number of characters; the use case drops untouched chats and keeps the newest 100 in the server's order
- **Delete doesn't recreate:** when the deleted chat is the one open in the page, the bridge closes the page's chat first (SillyTavern's `closeCurrentChat`), then deletes; no `replaceCurrentChat`
- Out of scope: bulk-deleting existing greeting-only files, how SillyTavern opens a character, the desktop extension

## History

- **Fix: hide untouched chats (`0.1.30`, `versionCode` 58):** the Chats tab drops chats with 0 messages, or 1 when the character has a greeting (`chat_items` from `/api/chats/recent`, `hasGreeting` from `first_mes` / `data.alternate_greetings`); unknown counts or lazy-loaded characters show. The bridge asks for 100 + one per character and `GetRecentChatsUseCase` keeps the first 100 real chats in the server's order. Deleting the chat open in the page now closes it first (`closeCurrentChat`) instead of `replaceCurrentChat()` afterwards, so no new greeting-only file appears and the remaining chat isn't re-saved
- Reverses the 1.6c decision of 2026-11-19; findings in the 1.6c spec's Notes. Known misses: a user's single message after deleting the greeting hides; a desktop Use here after such a delete has no chat to reopen
- Checked on the Pixel 8 (user, 2026-11-30). Not verified: a desktop tab open during the delete (on the 1.0.0 end-to-end list)
