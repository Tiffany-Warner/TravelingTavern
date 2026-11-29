# Current Feature

Review fixes 2026-11-27 — `0.1.21` (branch `fix/review-2026-11-27`)

## Status

**Done, not merged: all items fixed and committed locally on `fix/review-2026-11-27`; version `0.1.21` (`versionCode` 49).** Fixes every item of the 2026-11-27 app code review (local review file, not committed) before `1.0.0`. No GitHub issues. Skipped: R4 (split `bridge.js`), R6 (one request-ID helper).

Still open from the session lease (`0.1.20`, Order step 6): privacy check of `spike/session-lease`, tag `archive/spike-session-lease`, push the tag, delete the branch (ask first).

## Items

Bugs:
- [x] N1 — Back from Me lands on Lorebooks after visiting Lorebooks; Back on a non-Chats tab closes the app. Cause: the first tab switch's `popUpTo(Routes.Tab.CHATS)` pops `CHATS_ROOT` and the then-empty Chats graph entry, so later `popUpTo(CHATS)` does nothing and tabs pile up. Fix: `popUpTo(Routes.Tab.CHATS_ROOT) { saveState = true }` (`findStartDestination()` is Connect after a first Connect). Failing `TestNavHostController` test first
- [x] N3 — send with no model connected: `sendMessage` answers `chatResult` with `notConnected` before touching the textarea; the app keeps the typed text and shows a "Not connected to a model" snackbar (no action). Same for Write for me, Regenerate, Continue. Messages starting with `/` skip the check (SillyTavern runs slash commands before its connection check). Never sends or retries by itself
    - A send that times out leaves the field empty: it may have been sent; text comes back only for NotConnected or a refusal / error answer
- [x] N4 — persona carries over between chats: SillyTavern's own rule when a chat has no lock and no Default is set (unchanged); the Personas screen now suggests setting a Default. Switching between chats locked to different personas switches correctly (verified). No `saveMetadata()` change (user decision 2026-11-28): a lock picked less than about 1 s before leaving may not be saved, a known limit in the 1.9 spec
- [x] B1 — "chat is visible" becomes a counter (`AtomicInteger`), so an old Chat screen's `onCleared` can't hide a new one
- [x] B2 — a create that saves after the timeout must be safe to retry (new lorebook entry, persona, lorebook); timeouts stay. Chosen: no answer in time says "This may have saved. Check before trying again." (`MaybeSaved`) instead of a plain failure; a refusal before sending or an error from SillyTavern still says it didn't work. Not re-reading the list: an entry or persona has no key that proves it's the one just sent (titles and names may repeat), and the late save can land after the re-read
    - Device check skipped (user decision 2026-11-28): forcing a real timeout means holding SillyTavern's save request open past the timeout through DevTools and creating a throwaway lorebook; the unit tests cover the timeout and refusal paths
- [x] B3 — `deleteLorebook` unlinks the lorebook from characters only after SillyTavern's delete succeeds (SillyTavern's own Delete unlinks first; noted in the 1.6b spec). Checked on the emulator against the test install with a throwaway lorebook linked to a character's extra lorebooks: deleted, link removed on the server; the failed-delete path isn't reproducible on a device
- [x] B4 — `openChat` and `refresh` stop ending their wait on unrelated bridge errors: each ends only on its own command's error, told apart by the error's new optional `source` (`selectCharacter`, `recentChats`; other errors have none and still parse), else the timeout
- [x] B5 — `selectById` removes its `CHAT_CHANGED` listener and rejects after a bound (5 s, `SELECT_WAIT_MS`). Checked on the emulator: switching characters four times opens each chat and SillyTavern's `CHAT_CHANGED` listener count stays flat; the never-changes path can't be forced on a device
- [x] B6 — `chatFileExists`'s SillyTavern names move into `st-selectors.js` (`characterChats`: `avatar_url`, `simple`, `file_id`). Checked on the emulator: opening a second chat of the same character finds the file and opens it

Readability:
- [x] R1 — rename the inner `P = S.powerUser` in `lorebookLinks`
- [x] R2 — indentation of `setUpChatScreen(ctx)` in `waitForSillyTavern`
- [x] R3 — `CHARACTERS_DEBOUNCE_MS` → `LIST_DEBOUNCE_MS`
- [x] R5 — nullable result instead of the `-1` uid in `saveEntry` (`Result<Int?>`: null when SillyTavern's answer has no uid; no caller reads it)
- [x] R7 — `BasicAuthInterceptor` checks the host before decrypting (new `BasicAuthInterceptorTest`)
- [x] N2 — deprecated Compose calls (`ListItem` ×4, `rememberModalBottomSheetState` ×2, `PasswordVisualTransformation` on Connect), no visible change. The new `ListItem` pads less, so the lorebook entry rows keep 12 dp vertical padding and the entry screen's Enabled row a 64 dp minimum, as before. The password field is an `OutlinedSecureTextField` with Hidden obfuscation (every character masked at once, as before). Checked on the emulator with before/after screenshots of each screen and sheet; Compose UI tests pass (new: typing a password calls back)

## History

### 2026-11-28 — Review fixes 2026-11-27 — `0.1.21`
- Bugs: Back from any tab lands on Chats (`popUpTo(CHATS_ROOT)`); sending with no model says "Not connected to a model" and keeps the text; send timeout keeps the field empty; Personas suggests a Default; the chat-visible flag is a counter; a create that times out says "This may have saved"; a lorebook is unlinked only after its delete succeeds; chat-open and refresh waits end only on their own error (new optional `source` on bridge errors); `selectById` gives up after 5 s and drops its listener; `chatFileExists`'s field names live in `st-selectors.js`
- Cleanup: `bridge.js` names and indentation, nullable uid in `saveEntry`, `BasicAuthInterceptor` checks the server before decrypting, deprecated Compose calls replaced (two list rows keep their old padding and height explicitly; the password field is an `OutlinedSecureTextField` with Hidden masking). Skipped by decision: R4, R6, the `saveMetadata()` change
- Known limits: a persona lock picked under ~1 s before leaving may not be saved; a stalled open that gives up after the user opened another chat can end that chat's wait early; a failed reply shows only SillyTavern's toast
- Verified on an emulator (API 37) against the test install; not verified on a device: B2's late save (unit tests), B3's failed delete, B4's unrelated error and B5's never-changing chat (code reading and unit tests), Pixel 8. `versionCode` 49
