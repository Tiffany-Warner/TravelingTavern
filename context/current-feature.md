# Current Feature

Fix: audit follow-ups (2026-12-02 audit) — `0.1.47`–`0.1.48` (branch `fix/audit-2`) — **Completed**

## Status

**Completed (2026-12-02):** all five items, one commit each, merged into `dev`. The reply notification decision (keep D31) was accepted by the owner.

## Goal

Act on the 2026-12-02 app audit (local report in `context/audits/`):

1. **Reply notification test items:** the 1.0.0 test list asks for the reply notification and its small icon, which can't show on Android 13+ before Phase 8 (no `POST_NOTIFICATIONS`, session lease spec D31). Reword the list to what can be checked
2. **Chat reload while editing:** coming back to the app re-reads the open chat and closes a message edit in progress, losing the typed text. Skip the re-read while SillyTavern's message editor is open
3. **SillyTavern's own login page:** with SillyTavern's user accounts on, Connect passes and the tabs spin forever on the hidden login page. Say so and offer full SillyTavern
4. **Editor typing:** check on the emulator whether fast typing drops letters in the lorebook entry, persona and character editors; fix only if it does
5. **1.0.x list:** log the remaining audit items in `project-schema.md`

## Decisions

- **Reply notification (made while the owner was away; to review):** no permission request added. The session lease spec (D31, corrected 2026-11-21) decides the app doesn't declare or ask for `POST_NOTIFICATIONS` until Phase 8, so the notification not showing on Android 13+ is by design, and asking now would change that spec's scope. Instead the two 1.0.0 test items now check what can be seen (the reply finishes in the background; the themed icon), and Phase 8 gets the permission item with the small-icon check
- **Chat reload while editing:** skip the re-read rather than re-run it once the edit ends (after a confirmed edit SillyTavern saves the chat itself, and a re-read racing that save could redraw the old text). The skip applies only while the app's page holds the lease, protection is on and the desktop extension reported. Otherwise (protection off, continuing without protection, or no extension on the desktop) another page may have added messages, and confirming the edit on the old copy would save over them, so the re-read runs as before and the typed text is lost rather than SillyTavern data. Applies to every `reloadChat` (the return and the re-read after a `stale` answer); the re-read when opening a chat marked stale still runs
- **SillyTavern's sign-in page:** a page state of its own (`SignInRequired`), not a spinner. Connect still passes (the address is right, and blocking would leave no way to sign in); the tabs, Chat, Personas, the lorebook screen and API connections then say "SillyTavern is asking you to sign in" with Open full SillyTavern, the one place the user can sign in. No Retry or Server settings for it: neither helps
- **Editor typing:** no change, because letters only dropped when adb typed faster than any person and then in every field (Android's own too); at a fast human pace the three editors kept every letter (plain key events; composition and swipe typing untested, see the Pixel 8 check on the 1.0.0 list)
- **Connect with SillyTavern's automatic sign-in (found while testing):** SillyTavern with user accounts and one user without a password signs in with a cookie and a redirect, which looped in Connect's cookie-less test ("Can't reach the server"). The test now keeps cookies in memory for its own redirects only
- **1.0.x list:** a new `1.0.x` section in `project-schema.md` between Phase 1 and Phase 2, one line per item with its audit id. The security items (F6, F7, F8, F15) and N6 get a short name only, since the repo is public; the details stay in the local audit report. Two device checks from this work joined the 1.0.0 test list (message edit on return; swipe typing in the editors)

## Checks

- **Chat reload while editing (`0.1.47`, emulator, leaseTest build, test install):** opened a chat, opened SillyTavern's editor on the last message and added text, pressed Home and came back: the editor and its text stayed, and a marker on the drawn messages showed the chat wasn't redrawn. With no editor open, the same return redrew the chat (the re-read still runs). The edit was cancelled, so nothing was saved. Re-checked after the skip was limited to a protected page (lease held, extension reported): same result. The unprotected path is covered by unit tests only
- **SillyTavern's sign-in page (`0.1.48`, emulator, debug build, a temporary SillyTavern 1.19.1 from the test install's code with user accounts on, its own empty data and a local-only port):** with two users, Connect passed, Chats, Characters and Lorebooks showed the sign-in banner; Open full SillyTavern showed SillyTavern's account picker uncovered; signing in loaded SillyTavern and the Characters tab then listed the new server's character. With one user without a password, Connect passed (before the fix: "Can't reach the server", `ProtocolException` from the redirect loop). The debug app was switched back to the test install and the temporary server stopped
- Not checked on a device: Chat's and the persona/lorebook/API screens' sign-in state (same `PageError` path, covered by the shared banner and overlay). Compose tests `ChatsContentTest` (sign-in banner) and `PageStateOverlayTest` (sign-in overlay: only Open full SillyTavern) pass on the emulator

- **Editor typing (`0.1.48`, emulator, leaseTest build, test install; nothing saved, every editor left with Discard):** 180 characters typed through `adb shell input text` in 5-character steps (about 5 characters a second, fast for a person) arrived exactly, twice each, in Create a character's Description, a new lorebook entry's Content and a new persona's Description. At adb's top speed (180 characters in one go, or three senders at once) every field lost letters, Chat's message field and Android's own Settings search included, so that loss comes from the injection, not from how the editors hold their text. No fix made
- Not covered: keyboard composition and swipe typing (adb sends plain key events, which the keyboard doesn't compose), which is how Chat's dropped letters were seen on a device. Worth a minute on the Pixel 8: swipe-type a long paragraph into a lorebook entry

## Known limits

- **Chat reload while editing:** a return during an edit skips the re-read; it isn't run again when the edit ends. Safe while protected: another page can only write after taking the lease, and then the app's page is parked and reloads on Use here (a desktop tab opened before the extension was installed has no lease until it is reloaded, as everywhere else). Without protection or the desktop extension the re-read still closes the editor and its typed text is lost
- **SillyTavern's sign-in page:** character pictures in the app's lists still don't load with user accounts on (the pictures are fetched without the WebView's cookies; audit F12, on the 1.0.x list). Right after a server switch the tabs can show the old server's lists until the new page reports its own (audit nit, not changed here)

## History

- **Audit follow-ups (`0.1.47`–`0.1.48`):** 1.0.0 test items for the reply notification reworded (no notification before Phase 8, D31 kept); the return reload skips while SillyTavern's message editor is open, only when no other page can have written the chat (lease held, protection on, extension reported); SillyTavern's own sign-in page is a page state with Open full SillyTavern instead of an endless spinner; Connect's test keeps cookies in memory, so SillyTavern's automatic sign-in of a single passwordless user no longer reads as "Can't reach the server"
- No editor fix: letters dropped only at adb's top speed, in every field including Android's own. Remaining audit items in `project-schema.md` → 1.0.x
- Not verified: swipe typing and the message edit on return on the Pixel 8 (both on the 1.0.0 list); the sign-in state on Chat and the persona, lorebook and API screens on a device. `versionCode` 76
