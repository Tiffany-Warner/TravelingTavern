# Current Feature

Fix: stuck chat after deleting or restarting a chat — `0.1.33` (branch `fix/stuck-chat-after-delete`)

## Status

**Completed.** Checked on the emulator against the test install and on the Pixel 8 (user, 2026-12-01: takeover, delete from Chats, Restart chat, Edit character → Back); merged into `dev`, branch `fix/stuck-chat-after-delete` deleted. Delete character (next) moves to `0.1.34`.

## Goal

On the Pixel 8 (user, 2026-11-30): SillyTavern's own welcome screen (Recent Chats, Temporary Chat, the Assistant's "If you're connected to an API…") showed inside the app's Chat screen, then opening a chat from Characters spun forever with no way out (breaks never-stuck). `versionCode` 61.

Reproduced on the emulator against the test install (details in the 1.7 spec's Notes):

- **Welcome screen in Chat:** a page reload while Chat is on screen (a lease Use here or takeover reloads it). SillyTavern loads with no character and draws its welcome screen (`welcome-screen.js`, first on `CHAT_CHANGED` / `APP_READY` when no chat is open); Chat never reopens its character. Deleting the open chat from Chats (0.1.30's `closeCurrentChat`) leaves the page on the same welcome screen. Delete and Restart themselves don't reload the page
- **Restart does nothing but says done:** `doNewChat()` returns early with no character open; the bridge still answered `chatResult ok`
- **Endless spinner:** `openChat` waited for the bridge's `ready` with no bound; a page that loads but never reports `ready` spun forever

Fix:

- **Bounded open:** `openChat` waits at most 15 s (the load watchdog's bound) for `ready`; past that Chat shows "Couldn't open this chat." with Retry (reloads the page, then opens again) and Open full SillyTavern
- **Chat guards its character:** while Chat is on screen, when the page reloads or opens another character or none, Chat covers the page and opens its chat again (once per change); also when Chat comes back on screen
- **`newChat` refuses with no character open** (`noChat`); Chat shows its normal failure snackbar
- **After a delete the page stays closed** (keeps 0.1.30's close-before-delete); the guard covers it
- Out of scope: hiding the welcome screen in clean mode unless it still shows after the guard; group chats

## History

- **Fix: stuck chat after a delete or reload (`0.1.33`, `versionCode` 61):** a page reload (lease Use here / takeover) left SillyTavern's welcome screen in Chat, and `openChat` waited for `ready` with no bound. Now `openChat` gives up after 15 s ("Couldn't open this chat." with Retry), Chat reopens its character while on screen whenever the page reloads or shows another character or none (also on return, and after an open that saw a page change), and `newChat` refuses with `noChat` when no character is open
- Gotcha: a phone that lost the lease only notices on its next save, so it stays on Chat until then
- Checked on the emulator (test install) and the Pixel 8 (user). Not verified: a welcome-screen flash shorter than 0.6 s; the never-ready page on the Pixel
