# Current Feature

Fix: refresh the greeting of an untouched chat — `0.1.32` (branch `fix/refresh-untouched-greeting`)

## Status

**In progress.**

## Goal

Found on the test install (user, 2026-11-30): Edit character → change the First message → Save → open the character's chat: the old greeting still shows, though Edit shows the new text. Tapping a character reopens its current chat file, and SillyTavern adds a greeting only to an empty chat; `/char-update` doesn't rebuild the greeting the way the desktop editor does, and only the open chat would be reached anyway. Since 0.1.30 untouched chats are hidden, so it looks like the edit didn't save. `versionCode` 60.

- **Refresh an untouched chat's greeting** (user decision 2026-11-30): bridge `refreshUntouchedGreeting`, SillyTavern's desktop rule and steps (`createOrEditCharacter`), on every chat open (before `chatOpened`) and after `updateCharacter` succeeds for the open character
- Only when untouched (no group, not tainted, 0 messages or 1 non-user, non-system) and out of date (built like `getFirstMessage()`, compared by texts); skipped while a reply generates. Same file, normal chat save (lease wraps it); no LLM call
- Chats with a user message keep their greeting (EC10). The Edit hint becomes "Used when a new chat starts, and in chats you haven't written in yet."
- Spec: 1.10b EC10, new EC22, decision 10, Notes. No lease or extension change; `chatOpened` unchanged
- Out of scope: chats that aren't opened (they refresh when next opened), group chats

## History
