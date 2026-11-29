# Current Feature

Review fixes 2026-11-27 — `0.1.21` (branch `fix/review-2026-11-27`)

## Status

**In progress: N1 done (test first, emulator test passes; device check of the N1 steps with the rest at the end).** Fixes every item of the 2026-11-27 app code review (local review file, not committed) before `1.0.0`. No GitHub issues. Skipped: R4 (split `bridge.js`), R6 (one request-ID helper).

Still open from the session lease (`0.1.20`, Order step 6): privacy check of `spike/session-lease`, tag `archive/spike-session-lease`, push the tag, delete the branch (ask first).

## Items

Bugs:
- [x] N1 — Back from Me lands on Lorebooks after visiting Lorebooks; Back on a non-Chats tab closes the app. Cause: the first tab switch's `popUpTo(Routes.Tab.CHATS)` pops `CHATS_ROOT` and the then-empty Chats graph entry, so later `popUpTo(CHATS)` does nothing and tabs pile up. Fix: `popUpTo(Routes.Tab.CHATS_ROOT) { saveState = true }` (`findStartDestination()` is Connect after a first Connect). Failing `TestNavHostController` test first
- [ ] N3 — send with no model connected: `sendMessage` answers `chatResult` with `notConnected` before touching the textarea; the app keeps the typed text and shows a "Not connected to a model" snackbar (no action). Same for Write for me, Regenerate, Continue. Messages starting with `/` skip the check (SillyTavern runs slash commands before its connection check). Never sends or retries by itself
- [ ] N4 — persona carries over between chats: save the chat's metadata right away (`saveMetadata()`) after `setPersonaLockState(true, 'chat')` in `selectPersona`, since SillyTavern's debounced save is cancelled when the chat changes within 1 s. A chat without its own lock uses SillyTavern's Default persona (its own rule, unchanged); the Personas screen hints when no Default is set. Findings in the 1.9 spec
- [ ] B1 — "chat is visible" becomes a counter (`AtomicInteger`), so an old Chat screen's `onCleared` can't hide a new one
- [ ] B2 — a create that saves after the 10 s timeout must be safe to retry (new lorebook entry, persona, lorebook); timeouts stay
- [ ] B3 — `deleteLorebook` unlinks the lorebook from characters only after SillyTavern's delete succeeds (SillyTavern's own Delete unlinks first; noted in the 1.6b spec)
- [ ] B4 — `openChat` and `refresh` stop ending their wait on unrelated bridge errors
- [ ] B5 — `selectById` removes its `CHAT_CHANGED` listener and rejects after a bound
- [ ] B6 — `chatFileExists`'s SillyTavern names move into `st-selectors.js`

Readability:
- [ ] R1 — rename the inner `P = S.powerUser` in `lorebookLinks`
- [ ] R2 — indentation of `setUpChatScreen(ctx)` in `waitForSillyTavern`
- [ ] R3 — `CHARACTERS_DEBOUNCE_MS` → `LIST_DEBOUNCE_MS`
- [ ] R5 — named constant or nullable result instead of the `-1` uid in `saveEntry`
- [ ] R7 — `BasicAuthInterceptor` checks the host before decrypting
- [ ] N2 — deprecated Compose calls (`ListItem` ×4, `rememberModalBottomSheetState` ×2, `PasswordVisualTransformation` on Connect), no visible change

## History
