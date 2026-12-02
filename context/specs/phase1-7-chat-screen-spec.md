# Phase 1.7 — Chat Screen (Story Chat)

## Overview

Chat shows the character's SillyTavern **main chat**, the only conversation per character (decision in `project-schema.md` → One Conversation), in a clean layout made for a phone: message cards, a tap on a message for its actions, and a native input bar. Everything runs on SillyTavern's own features and code; the app only changes how they look and how you reach them.

1.7 also lays the groundwork the final phase (Phase 8, proactive messages and reminders) builds on: fresh chats when the app comes back, lifecycle events, opening a specific chat, and cleanup of the earlier plans (EchoText, the in-app mic).

This is the **story** style. A second style, the deferred texting style (`phase2-texting-style-spec.md`), would build on this layout.

**The actions are SillyTavern's.** Every action, menu item and option maps to something SillyTavern already does. Don't add features SillyTavern doesn't have. SillyTavern's wand (extensions) menu and options (hamburger) menu are not in the app at all; they stay in Advanced, and features from them come back one at a time later.

## Requirements

### Investigation first (do this before writing code)

- Message elements and attributes: message block, text, name, timestamp, user vs character (e.g. `.mes[is_user="true"]`), the message index (e.g. `mesid`), the swipe arrows and counter, the inline editor and its confirm / cancel buttons **(verify)**
- How SillyTavern runs each message action from script, preferring whatever its own buttons call: copy, edit, delete (inside edit mode), create branch, hide / unhide from the prompt, regenerate, continue, impersonate, stop, start a new chat **(verify)**
- **Regenerate as a new swipe:** on a character message, the call that adds a new swipe (what SillyTavern's right swipe arrow runs on the last reply), and what SillyTavern does when that generation fails or is stopped: does the previous reply stay as the shown swipe? **(verify)**. On a user message, SillyTavern's Regenerate asks the character to reply **(verify)**
- **Swipes:** how to stop SillyTavern from generating on the last reply: its right-arrow handler and its swipe gesture (the `gestures` setting / its touch handler) **(verify)**
- How to tell a generation is running: SillyTavern's generation started / ended / stopped events, or a flag such as `is_send_press` **(verify)**. Whether its typing indicator (`#typing_indicator` setting) or a streaming placeholder already shows something before the first text **(verify)**
- **Sending:** putting text into `#send_textarea` and running SillyTavern's own send (the function its send button calls) while the input area is hidden; a typed `/command` is then handled by SillyTavern as if typed there **(verify)**
- **Impersonate:** how to detect that it finished and read its text from `#send_textarea` (e.g. an `IMPERSONATE_READY` event, or generation ended with the textarea changed), and what it does with text already in the textarea **(verify)**
- SillyTavern's whole input area and what extensions attach to it (`#send_form`, Quick Replies' bar), so clean mode can hide all of it **(verify)**
- How to re-read the open chat from script without reloading the page, keeping the view at the newest message: `reloadCurrentChat()` or equivalent **(verify)**
- The open chat's file name from `getContext()` (e.g. `chatId` / `getCurrentChatId()`), and how to open a given chat file (e.g. `openCharacterChat(fileName)`) **(verify)**
- Whether `/api/chats/recent` (used by 1.6) returns each row's chat file name **(verify)**
- Write the findings into Notes and add every name to `st-selectors.js`

### Cleanup from the earlier plans

- **`bridge.js` runs without the app.** Today it ends with `if (!port) return;`, so in a desktop browser or a headless page it never hooks SillyTavern's events. Remove the early return: everything runs in any page, and only `post()` does nothing when the `TravelingTavern` port is missing
- **Delete `setMode` / `tt-mode-*`** (`bridge.js`, `BridgeScript`, `BridgeClient.setMode`; nothing calls them). The deferred texting style would add `setChatStyle` / `tt-style-*`
- **1.5 input-row rules:** the 48 × 48 sizing of SillyTavern's input-row buttons becomes unused once the input area is hidden; remove it
- **Remove the 1.7b in-app mic; voice typing comes from the keyboard** (decision 2026-11-19, user). Android keyboards (for example Gboard) already have a voice-typing mic, and it works in the native input bar like typing does. In chat apps an in-app mic usually means sending a voice note, so the app's own speech-to-text button goes. Remove, with their tests:
    - **Page side:** `#tt-mic`, `micPressed` and `setVoiceInputAvailable` / `beginVoiceInput` / `updateVoiceInput` / `endVoiceInput` in `bridge.js`; the mic names in `st-selectors.js` (`micButtonClasses`, the `#microphone_button` and `#tt-mic` comments); in `clean-theme.css`, the `#tt-mic` and `.tt-mic-listening` rules **and** the rule hiding the Speech Recognition extension's `#microphone_button` (dead once SillyTavern's input area is hidden), with their header comments
    - **Bridge (Kotlin):** `BridgeClient.setVoiceInputAvailable` / `beginVoiceInput` / `updateVoiceInput` / `endVoiceInput`, `BridgeMessage.MicPressed` and its `"micPressed"` case in `BridgeMessageParser`, and in `BridgeInstaller` the mic availability push (`setVoiceInputAvailable` after each page load) and its `SpeechInputRepository` dependency
    - **Files:** `data/speech/OnDeviceSpeechInput.kt`, `data/speech/AndroidMicrophonePermission.kt`, `data/repository/ChatInputRepositoryImpl.kt`, `domain/model/Speech.kt` (`SpeechEvent`, `SpeechError`, `VoiceSessionEvent`, `ChatInputTarget`), `domain/repository/SpeechInputRepository.kt`, `domain/repository/ChatInputRepository.kt` (with `MicrophonePermission`), `domain/usecase/IsVoiceInputAvailableUseCase.kt`, `domain/usecase/ListenForSpeechUseCase.kt`
    - **Hilt:** in `di/DataModule.kt`, `bindSpeechInputRepository`, `bindMicrophonePermission` and `bindChatInputRepository`, with their imports
    - **Chat screen:** in `ChatViewModel`, `VoiceInputState`, `VoiceMessage`, the `voiceInput` / `voiceMessage` state, `permissionRequests`, `onMicPermissionResult`, `stopListening` and the `micPresses` collection; in `ChatScreen`, the `RECORD_AUDIO` launcher (`rememberLauncherForActivityResult`), the `ON_STOP` → `stopListening()` effect, `VoiceMessageEffect` and its Settings snackbar action (`appDetailsSettings`), and the `chat_voice_*` strings
    - **Tests:** `ListenForSpeechUseCaseTest`, `FakeSpeechInputRepository`, `FakeChatInputRepository`, the voice tests in `ChatViewModelTest`, the voice snackbar tests in `ChatContentTest`, and the mic cases in `BridgeMessageParserTest` and `BridgeScriptTest`
    - **Keep:** the `RECORD_AUDIO` permission in the manifest and the WebView's permission handling (SillyTavern's own extensions in Advanced and later features such as calls may ask for the mic)
    - Ask before deleting files, per `ai-guidelines.md`; list them in the history entry
    - A `micPressed` from an old page then parses as an unknown type (logged and ignored)

### Look (CSS in `clean-theme.css`, under `body.tt-clean`)

- **Theme colors reach the page.** The page can't read the app's Compose theme. The app shell writes the current colors (surface, on-surface, secondary text, primary container and on-primary-container for user cards, accent; light or dark) into a small store, `PageThemeStore` (like `PageModeStore`), whenever the theme changes. `BridgeInstaller` reads it and sends the colors as CSS variables (`--tt-*`) after every page load, and the store's changes are sent while the page is loaded. The CSS uses only those variables
- **Background:** SillyTavern's own chat background stays (whatever is set in SillyTavern), under a dark scrim so text stays readable. No background set → the theme's background
    - The picture stays still while the page's height changes (the input bar growing, the keyboard): `bridge.js` sizes it as `cover` at the tallest page height seen at that width (from the image's natural size) and passes `--tt-bg-size` / `--tt-bg-y`; a shorter page only hides its bottom. A new width starts over (user decision, 2026-11-19)
- **Messages as cards:**
    - Character messages on the left, user messages on the right, each at most about 85% of the width, 20dp rounded corners, 16dp inner padding, 12dp between messages
    - Character cards use the theme's surface color; user cards use the theme's amber container color (`primaryContainer`, with `onPrimaryContainer` text; user decision, 2026-11-19), so your messages stand apart in both light and dark
    - The sender's name sits under each card in small secondary text, left under the character's and right under the user's
    - Hidden: per-message avatars, the header timestamp, message numbers, token counts, timers and SillyTavern's per-message button row. The time is in the message actions sheet
- **Reasoning:** SillyTavern's "Thought for …" bar stays, in the message field's colors (`--tt-surface-container-highest`, secondary text, 12dp). Its arrow, actions and the reasoning text are hidden and it can't be opened; a tap on it opens the message's actions sheet. The reasoning stays in SillyTavern (Advanced shows it). CSS only (user decision, 2026-11-19)
- **Hidden from the AI:** the card stays solid (no transparency, which made image messages see-through); its text uses the secondary color
- **Text:** narration (SillyTavern's `*asterisks*`, rendered as `<em>`) in italic secondary color; dialogue and plain text in the primary text color; message text at least 16px as in 1.5
- **SillyTavern's input area is hidden** (`#form_sheld`: `#send_form`, what extensions add to it such as Quick Replies' bar, and the delete-mode bar). The native input bar replaces it
- **While a reply is starting:** a small "…" card on the character's side until the first text arrives (with streaming on, the text then appears live). Shown only if SillyTavern isn't already showing its own typing indicator or placeholder **(verify)**, so there's never two
- **Scroll to newest:** when scrolled up, a round button with a down chevron sits at the bottom right of the page, just above the native input bar; tap scrolls to the newest message. Hidden at the bottom
- Light and dark both work; nothing outside `body.tt-clean` changes, so Advanced (1.8) and the desktop are unaffected

### Swipes

- Swipes stay on the latest character message as SillyTavern shows them (arrows and counter), with 48 × 48 touch targets, plus SillyTavern's own swipe gesture
- **Where (since `0.1.23`):** on the latest message's action line, at its right: ‹ counter › in that order, ending at the card's right edge (with a short card, at the action line's own width; see Latest message actions → Look). SillyTavern's own elements, moved by CSS only. Each arrow has a fixed slot, so a hidden arrow (no other replies, or the right one on the last reply) keeps its space and the counter never moves
- **In clean mode, swipes never generate.** They only move between replies that already exist. On the last existing reply, the right arrow is hidden or inert and the swipe gesture does nothing **(verify how, see Investigation)**
- **Regenerate** (under the latest message) is the only way to get a new reply. Advanced keeps SillyTavern's normal swipe behavior

### Top app bar (native, from 1.6)

- Back, character avatar and name, as now
- ⋮ overflow menu with only two items (the deferred texting style would add the style switch):
    - **Start new chat:** SillyTavern's own new chat for this character (its greeting starts it). The current chat is kept and stays in SillyTavern's chat list. A confirmation sheet first; then the new chat opens
    - **Restart chat:** the same, but SillyTavern also deletes the current chat, exactly like ticking "Delete the current chat" in SillyTavern's own "Start new chat" popup. A delete-chat alert dialog first (`ConfirmDeleteChatDialog`, changed from a sheet in 1.6c so it can't be mistaken for Start new chat; "Delete and restart?", bold red "This also deletes the chat on your SillyTavern.", then "Every message in it is gone for good, and a fresh chat starts with the greeting. This can't be undone.", red Delete and restart button). The ⋮ item is labelled **Delete and restart** (renamed from Restart chat in 1.6c, user decision 2026-11-19, so the menu says it deletes). No line about memories (user decision 2026-11-19): Memory Books' lorebook file stays, but in its default Automatic mode the lorebook is bound in the chat file's metadata, so after the delete no chat uses it; "memories stay" would mislead
    - Both run SillyTavern's `doNewChat({ deleteCurrentChat })` (`public/script.js`, found 2026-11-19), reached the way its own menu reaches it **(verify how to call it from the bridge)**
    - Both are **disabled while a reply is generating**

### Message actions

- A **tap** on a message opens its actions. Long press is left alone, so Android's text selection keeps working
- A tap while text is selected only clears the selection; it doesn't open the sheet
- Taps on links, images, swipe arrows and inside an open editor do what they normally do
- **Sheet (native, `ModalBottomSheet`):** the rest of the screen is dimmed and the tapped message is scrolled into view above the sheet. At the top: the message's date and time (from `send_date`) and "Sent by {name}". Below: a grid of actions, four per row, each an icon with a short label
- **Actions** (SillyTavern's own; only the ones that apply are shown):

| Action | Shown on | What runs |
|---|---|---|
| Regenerate | Not in the sheet: icons under the latest message (see Latest message actions) | On a character message: a new reply added as a new swipe (SillyTavern's swipe generation), so a failed or stopped generation leaves the previous reply in place **(verify, see Investigation)**. On a user message (for example after a failed first reply): SillyTavern's Regenerate, which asks the character to reply |
| Continue | Not in the sheet: icons under the latest message (see Latest message actions) | SillyTavern's continue |
| Copy | Every message | Copies the message text (as SillyTavern's copy button does) |
| Edit | Every message | SillyTavern's inline editor opens in the card, with its own confirm and cancel kept visible. Editing never regenerates |
| Branch | Every message | SillyTavern's "create branch": a new chat up to this message, which then opens |
| Hide from AI / Show to AI | Every message | SillyTavern's hide / unhide (excluded from the prompt, still shown, marked as hidden) |
| Delete | Every message | Confirmation first (the shared `ConfirmDeleteSheet`, "Delete this message?"), then SillyTavern deletes it. Any message, not only the last |

- No multi-message delete mode. Deleting is per message (this sheet) or the whole chat (⋮ → Restart chat)
- Extension buttons (translate, narrate, generate image) are not in the sheet; they stay in Advanced
- **While a reply is generating:** everything except Copy is disabled
- **Bridge:**
    - `bridge.js` posts `messageTapped { messageId, sendDate, isUser, isLatest, isHidden, name }`
    - `messageAction(messageId, sendDate, action)` runs an action and answers with a request ID and success or error, like the lorebook commands
    - **Stale check:** a message's index moves when anything earlier is deleted (for example on the desktop). Before acting, the bridge checks that the message at `messageId` still has that `sendDate`; if not, it answers `stale`, the app shows "This message has changed. Try again." and re-reads the chat
    - `generationState { running }` is posted when a generation starts and when it ends or stops (impersonate included), so Kotlin knows when to disable actions and show Stop
    - `latestActionTapped { messageId, sendDate, action }` (`action` = `regenerate` | `continue`) when an icon under the latest message is tapped; an unknown action or a missing field is logged and ignored

### Latest message actions

Regenerate and Continue are two small icons under the latest message instead of items in the sheet (decision 2026-11-29, Notes), so a new reply is one tap.

| Latest message | Regenerate | Continue |
|---|---|---|
| Character's reply | Yes (adds a new swipe) | Yes |
| Your own message (e.g. the reply failed) | Yes (asks the character to reply) | No |
| Untouched greeting | No | Yes |
| Hidden from AI | No | No |

- **Hidden** (not just disabled) while a reply is generating (impersonate included) and while the latest message is open in the editor; they come back when that ends
- **Not connected to a model:** the icons stay enabled; a tap gets the "Not connected to a model" snackbar (N3) and nothing changes in the chat
- **One tap, one generation:** further taps are ignored until the tap is answered and, after an ok answer, until the generation starts (at most 3 s). Nothing generates on its own: no retry, no regenerate after a failure
- **Clean mode only** (`body.tt-clean`): the bridge doesn't add the row outside clean mode, so Advanced and the desktop are unchanged. Nothing changes in SillyTavern's data
- **Look (since `0.1.23`, redesign "A", 2026-11-29):** one action line right under the latest message's card: Regenerate / Continue on the left, SillyTavern's swipe arrows and counter on the right (‹ 2/2 ›, together, ending at the card's right edge, or at the action line's own width with a short card); the name on its own line below. Your own message last: only Regenerate, at the right edge, your name below it. About 8px from the card to the action line and from the line to the name. Messages that aren't the latest keep the name under the card, with no arrows and no icons. Icons about 20px in the secondary text color (the swipe arrows' light color over a chat background), each a 48 × 48 touch target, no accent color, no text labels. The swipe arrows and counter in the same color at full strength (SillyTavern's own 0.3 / 0.7 opacity was hard to read on dark; user request 2026-11-29). *(Replaced: `0.1.22` put the icons on their own line right under the name and swipe counter.)* The Material icons the sheet used (`ic_refresh`, `ic_fast_forward`) as fixed inline SVGs; `aria-label` "Regenerate" / "Continue" for TalkBack
- **Page side:** a row of `<button>`s (`#tt-latest-actions`) that `bridge.js` keeps inside the latest `.mes`, refreshed by `refreshChatDecorations()`. Taps on it never open the sheet (`button` is in `tapIgnore`). At tap time the bridge checks again that the message is still the latest, not hidden, and allows that action; otherwise nothing is posted
- **App side:** `latestActionTapped` runs through the same `messageAction(messageId, sendDate, action)` path the sheet used, so the stale check ("This message has changed. Try again." and a re-read), the N3 snackbar and the generation state stay in one place. The "couldn't start the reply" snackbar's Regenerate (A7) is unchanged

### Input bar (native, `ui/chat/components/ChatInputBar.kt`)

A native Compose bar at the bottom of the Chat screen. SillyTavern's own input area is hidden in clean mode (Look, above).

- **One rounded container** (user decision, 2026-11-19) holding the message field (placeholder "Message") and, pinned to its bottom-right corner, Write for me (`auto_fix_high` icon, content description "Write for me") directly left of Send. The field takes the rest of the width, so its text never runs under the buttons
    - The field grows upward with its text up to 5 lines, then scrolls; the buttons stay bottom-aligned on its last line
    - **While a reply is generating** (impersonate included): Stop replaces Send and runs SillyTavern's own stop; Write for me is disabled
    - The 1.9 persona chip no longer has a control row to sit in; 1.9 decides where it goes (above the container, or inside it at the bottom-left)
    - The field's text lives in Compose state, not in the screen's `StateFlow`: a text field fed back asynchronously drops letters and moves the cursor when typing fast (found on device)
- **Send:** copies the field's text into SillyTavern's `#send_textarea` and runs SillyTavern's own send, then clears the field. A typed `/command` behaves as SillyTavern handles it **(verify)**. Disabled while the field is empty
- **Write for me:** runs SillyTavern's impersonate, which writes a message for you. When it finishes, its text is copied from `#send_textarea` into the native field, to edit or send **(verify how to detect it)**. This is the only sync from the page into the field
- **No in-app mic.** Voice typing is the keyboard's own mic (for example Gboard's), which types into the native field like the keyboard does. Nothing sends until you tap Send
- Not in the app (Advanced only): an options button, SillyTavern's wand (extensions) and options (hamburger) menus and everything in them, including Attach a file and Memory Books' menu (its automatic summaries keep running), slash-command autocomplete, and extension input tools such as Quick Replies
- **Layout:** the WebView shrinks to sit above the bar, so the page's bottom (the newest message, the scroll-to-newest button) is never under it. The keyboard pushes the bar up (IME insets) and the WebView shrinks with it. Resizing never reloads the page; when the chat was at the newest message it stays there **(verify)**

### Foreground and background

- Use **`ProcessLifecycleOwner`** (the whole app going to the background and back), not the Activity's `ON_START` / `ON_STOP`. The Activity is recreated on rotation, so its events would treat every rotation as leaving and coming back
- On each change, the app shell sends `setAppState(foreground)` to the page. `bridge.js` keeps it, together with the open character and chat file (from `chatChanged`), in one object, `appState`. Nothing reads it in 1.7; Phase 8 uses it as the heartbeat

### Fresh chats on return

When the app comes back to the foreground:

- **Chat is showing:** re-read the open chat (`reloadChat()`), staying at the newest message. If a generation is running, wait until it ends, then re-read. No cover: the chat updates in place. If the reload fails, keep the chat as it is and log a warning (no message data). *(Update `0.1.47`: skipped while SillyTavern's message editor is open and no other page can have written the chat (the page holds the lease, protection is on, the desktop extension reported), so the edit and its typed text stay; not re-run when the edit ends. Otherwise the re-read runs as before and closes the editor. The same applies to every `reloadChat`, including the one after a `stale` answer.)*
- **Chat isn't showing:** mark the page's open chat **stale**. The next time Chat opens that same chat, it is re-read before the cover lifts, instead of being shown as it is (this re-read still closes an open editor)
- **Always:** refresh the Chats list (`requestRecentChats`)
- Rotation, and switching screens or tabs inside the app, are not a return

### After a page reload

- `BridgeInstaller` already re-sends clean mode after every page load. It also re-sends the current app state and the theme colors (from `PageThemeStore`)
- Anything sent before the bridge exists (before the first load finishes) is lost, so state is pushed by the installer after each load instead of relying on earlier calls
- Kotlin treats a page start as "no generation running" until the page says otherwise
- **Chat guards its character** (fix `0.1.33`): while Chat is on screen, a page reload or the page moving to another character or none (a delete from Chats, a lease takeover) covers the page and opens Chat's chat again, once per change; also when Chat comes back on screen (Back from Edit character). A change while an open is running is checked when that open ends, since a reload can drop the open's request
- **Bounded open:** `openChat` waits at most 15 s for the bridge's `ready`; past that Chat shows "Couldn't open this chat." with Retry (reloads the page, then opens again) and Open full SillyTavern. See Notes
- **Only this character's chat is shown** (fix `0.1.38`): SillyTavern ignores a character switch while a reply generates or a chat saves. An open the page didn't confirm shows the chat only if the page already shows this character; while another chat's reply generates, a cover says "Another chat is still writing a reply. This chat opens when it's done." with Stop that reply and Open full SillyTavern, and Chat opens again when the reply ends; otherwise "Couldn't open this chat.". Send, Regenerate, message actions and Start new chat / Restart chat name the screen's character, and the bridge refuses them (`stale`, nothing done) when the page shows another. See Notes

### Opening a specific chat

- The Chat route takes `characterId` and an optional `chatFile`
- `selectCharacter(id, chatFile?)`:
    - With `chatFile`: select the character, then open that chat. Without it: SillyTavern's current chat for the character, as in 1.6
    - The "already showing" shortcut compares the character **and** the chat file, so another chat of the same character is never mistaken for the open one
    - `chatOpened` and `chatChanged` carry `characterId` and `chatFile`, and `openChat()` matches both
- The Chats list passes each row's chat file (if the investigation confirms it's available)
- Same `chatOpened` wait and 3 s cap as 1.6, but a timeout, an error or a lease refusal fails the open (`ChatNotOpenedException`, `0.1.38`) instead of showing the chat anyway; Chat then checks which character the page shows
- A `chatFile` that doesn't exist for that character (for example deleted by Restart chat, or on the desktop): open the current chat instead and log a warning

### Following the open chat

Branch, Start new chat and Restart chat change the open chat while the Chat screen stays, so the route's `chatFile` goes out of date.

- The ViewModel opens the route's chat once, then **follows `chatChanged`** for this character
- The chat file it follows is kept in its `SavedStateHandle` and updated on every `chatChanged`, so a restore after process death reopens the chat that was showing, not the route's original one. If that chat no longer exists, the fallback above applies

### Deep link

- Register a deep link for the Chat route: `travelingtavern://chat/{characterId}?chatFile={chatFile}`, so Phase 8's notification tap only has to build that URI
- `MainActivity` becomes `launchMode="singleTop"` and handles `onNewIntent` (passed to the NavController), so a link opened while the app is running reuses the one Activity and the one WebView instead of starting a second Activity
- **No server saved:** go to Connect and drop the link
- **Back** from a chat opened by link goes to the Chats tab, whatever the start destination was
- **Not browsable** *(Update 2026-12-02, 0.1.40)*: the intent filter has no `BROWSABLE` category, so a link on a web page can't open the app into a chat. A notification's `PendingIntent` doesn't need it
- **Unknown character** *(Update 2026-12-02, 0.1.40)*: when the open fails and SillyTavern's library (once loaded) doesn't have the id, Chat says "This character no longer exists." with Back, instead of "Couldn't open this chat." with a Retry that can't help. Only after a failed open, so a character created a moment ago and not listed yet doesn't show it when its open works (and shows it at most until it's listed when its open fails too)

### ViewModel (`ui/chat/ChatViewModel.kt`)

- Takes `characterId` and optional `chatFile` from the nav arguments; keeps the followed chat file in `SavedStateHandle` (Following the open chat)
- Holds the input bar state: field text, whether Send is enabled, whether a generation is running (Stop, Write for me disabled)
- Holds the message actions state: the tapped message, its actions, the delete confirmation, stale and error messages
- Holds the ⋮ menu's confirmation state (start new / restart), disabled while generating

### Out of scope

- The deferred texting style
- Personas: the persona chip in the input bar and the persona screen come in 1.9 (`phase1-9-personas-spec.md`); where the chip goes in the input bar is decided there
- Anything from SillyTavern's wand (extensions) or options (hamburger) menus, including Attach a file; they stay in Advanced
- An in-app mic of any kind (voice typing is the keyboard's); voice notes are Phase 4
- Multi-message delete
- Group chats
- Picking among a character's older chats in the app (SillyTavern's chat list stays in Advanced)
- Extension message buttons (translate, narrate, generate image) in the actions sheet
- Notifications, the heartbeat to the Bridge, anything that generates without the user (Phase 8)

## Tests

- Unit tests:
    - `ChatViewModel`:
        - `chatFile` passed to the open; the followed chat file updated on `chatChanged` and restored from `SavedStateHandle` (process death) instead of the route's
        - Tap → actions for that message: never Regenerate or Continue (they're the icons under the latest message); all but Copy disabled while generating; Delete asks first, then calls the bridge; a stale answer shows the message and re-reads the chat
        - Icon under the latest message → that action with its `messageId` and `sendDate`; not connected → snackbar, nothing sent; stale → "This message has changed" and a re-read; no second run while one is in flight or before its generation starts
        - Start new chat and Restart chat call SillyTavern with the right `deleteCurrentChat` only after confirming, and are disabled while generating
        - Input bar: Send disabled while the field is empty, sends the field's text and clears it; Write for me's text fills the field; Stop replaces Send and Write for me is disabled while generating
        - Never stuck (`0.1.33`): a page that never gets ready → OpenFailed, Retry reloads and opens again; on screen, the page moving to another character or none reopens once; a reload reopens the followed chat; the page staying on this character doesn't; off screen nothing reopens and coming back checks the page; a page change during an open is checked when it ends; a failed open waits while the page loads, then reopens when the page reports any chat
        - Another chat's reply (`0.1.38`): an unconfirmed open while it generates → WaitingForReply, reopened when the reply ends (also after coming back on screen, and after a page reload); Stop stops it; an unconfirmed open with the page already on this character → Ready, with no reply generating → OpenFailed; send, regenerate, message actions and new chats name the screen's character; a `stale` send puts the text back and shows "That didn't work"
    - `ChatSessionRepositoryImpl.pageChat`: null while the page loads, the open chat once ready, null again on a page start
    - `BridgeMessageParser`: `messageTapped`, `latestActionTapped` (valid, unknown action, missing fields), `generationState`, `chatOpened` and `chatChanged` with and without `chatFile` (valid, missing, malformed); `micPressed` is now an unknown type (logged and ignored)
    - `BridgeScript`: `messageAction`, `sendMessage`, `impersonate`, `stopGeneration`, `setAppState`, `reloadChat`, the theme variables, `selectCharacter` with a chat file (argument encoding: quotes, newlines, emoji, a `/command`)
    - `CharacterRepositoryImpl.openChat()`: matches on character and chat file; another chat of the same character doesn't count; fails with `PageNotReadyException` when the page isn't ready within 15 s (virtual time); a refusal, the open's own error and no `chatOpened` within 3 s fail with `ChatNotOpenedException` (`0.1.38`)
    - Return handling: reload when Chat is showing, wait for a running generation, stale mark when it isn't, Chats list refreshed; no reload for a configuration change
    - Navigation: the route and deep link parse `characterId` and an optional `chatFile` (including names with spaces)
- Compose UI tests:
    - `ChatInputBar`: Send disabled when empty and enabled with text; Stop replaces Send and Write for me is disabled while generating; Write for me has its content description; no mic button
    - Actions sheet: no Regenerate or Continue on any message; all but Copy disabled while generating; Delete asks for confirmation before calling back. The icons under the latest message are page elements, so no Compose test for them
    - ⋮ menu: Start new chat and Restart chat each ask first, Restart asks in the delete-chat dialog, both disabled while generating
    - "Couldn't open this chat." state: Retry and Open full SillyTavern call back
    - Waiting for another chat's reply (`0.1.38`): the sentence, Send disabled, Stop that reply and Open full SillyTavern call back
- Version bump per `CLAUDE.md`

## Verify on Device

- [ ] Character and user cards on the correct sides, names under them, narration in italic secondary color, no avatars, message numbers or per-message buttons; light and dark
- [ ] SillyTavern's background shows behind the chat and text stays readable; SillyTavern's own input area and Quick Replies' bar are hidden
- [ ] Tap on a message opens the sheet with its time and sender; long press still selects text, and a tap while text is selected only clears it; links and swipe arrows still work
- [ ] Each action does what SillyTavern's own button does, and the desktop shows the same result after a reload: copy, edit (nothing regenerates), branch, hide / show, delete (including a message in the middle)
- [ ] Character reply last: both icons under it, on its side, below the swipe arrows; arrows still work
- [ ] Your message last (stop or fail a reply): only Regenerate, on your side; tap → the character replies
- [ ] Untouched greeting: only Continue
- [ ] Regenerate adds a new swipe and the old reply is still reachable; Continue extends the reply; a generation that fails or is stopped leaves the previous reply showing
- [ ] Icons hidden while generating (incl. Write for me) and while editing the latest message; back afterwards
- [ ] Tap on an icon doesn't open the sheet; tap on the message still does, and the sheet has no Regenerate / Continue
- [ ] Not connected: tap → "Not connected to a model" snackbar, nothing changes in the chat
- [ ] Hidden-from-AI latest message: no icons
- [ ] Light and dark; TalkBack reads "Regenerate" / "Continue"
- [ ] Advanced (clean off) and the desktop: no icons
- [ ] Swipes move between existing replies; on the last one, the right arrow and the swipe gesture don't generate anything. In Advanced, swiping right on the last reply generates as usual
- [ ] Actions and the ⋮ items are disabled while a reply is generating; a message changed on the desktop gives "This message has changed" instead of acting on the wrong one
- [ ] ⋮ Start new chat opens a new chat and the old one is still in SillyTavern's chat list; Restart chat deletes the current chat (gone from the list on the desktop too) and opens a fresh one; both ask first
- [ ] Native input bar: Send is disabled when empty; sending puts the message in the chat as SillyTavern's own send does, and a typed `/command` runs as in SillyTavern; Write for me fills the field; Stop replaces Send while generating and stops the reply
- [ ] Gboard's mic fills the native field, and nothing sends until you tap Send; no in-app mic is shown
- [ ] The keyboard pushes the bar up and the newest message stays visible above it; the WebView never reloads when it resizes
- [ ] "…" shows before a reply starts, and only once; the scroll-to-newest button appears when scrolled up and works
- [ ] Advanced and the desktop look unchanged
- [ ] A message added from a desktop tab while the app is in the background shows after returning to the app, with the view at the newest message
- [ ] Same, but leaving from the Chats tab and then opening that character: the new message is there, and the Chats list shows it too
- [ ] Returning while a reply is generating doesn't interrupt it; the chat is re-read after it finishes
- [ ] Rotation doesn't reload the chat or send `setAppState`
- [ ] After Branch (or Start new chat), killing the app in the background (`adb shell am kill`) and returning reopens the branch, not the original chat; after Restart chat, the same reopens the fresh chat
- [ ] A Chats list row opens that exact chat, including for a character with several chats while another of its chats is open
- [ ] `adb shell am start -d "travelingtavern://chat/<id>?chatFile=<file>"` opens that chat, both from a cold start and while the app is running (one Activity, no page reload); Back goes to Chats
- [ ] In a desktop browser (no app), the bridge hooks SillyTavern's events and `__ttBridge.setAppState`, `reloadChat` and `messageAction` run without errors

## Notes

### Decision (2026-11-18, user): the main chat is the only conversation

The previous 1.7 (EchoText thread as the chat, main chat as Story view) is dropped, together with 1.7c (Chats list previews from EchoText threads). Its EchoText findings and the thread storage investigation are in Git history: this file before this change (`dev` at `9fd0aa0`). Why it was dropped and what replaces it: `project-schema.md` → One Conversation and Phase 8.

### Decision (2026-11-19, user): story first, texting later

1.7 is the story chat only. Texting style moved to its own spec and phase (Phase 2) so 1.7 delivers a clean, reliable chat first. Message actions open with a tap, not a long press, which also leaves text selection alone. (Update 2026-11-29: texting style is deferred, see project-schema.md Later.)

### Decision (2026-11-19, user): native input bar, no SillyTavern menus, no in-app mic

The input bar is native Compose instead of SillyTavern's restyled input, so the persona chip (1.9) is a real Compose chip. SillyTavern's wand and options menus are left out entirely (Advanced only) and features from them come back one at a time. Voice typing is the keyboard's own mic; the 1.7b in-app mic is removed. Swipes never generate in clean mode; Regenerate (a new swipe) is the one way to a new reply, offered on the latest message whoever sent it so a failed first reply can be retried.

### Investigation findings (SillyTavern 1.19.0 source, 2026-11-19)

Read from the SillyTavern 1.19.0 source; items marked *(live)* are still to be confirmed on the live page during implementation.

- **Message markup:** `#chat > .mes[mesid][is_user][is_system][ch_name]`, the latest one also `.last_mes`; inside `.mes_block`: `.ch_name .name_text`, `.timestamp`, `.mesIDDisplay`, `.mes_timer`, `.tokenCounterDisplay`, `.mes_buttons` (with `.extraMesButtons`), `.mes_text`, `.swipe_left` / `.swipe_right` / `.swipes-counter`; `.mesAvatarWrapper` holds the avatar. Inline editor: `#curEditTextarea` and `.mes_edit_buttons` (`.mes_edit_done`, `.mes_edit_cancel`, plus `.mes_edit_delete`, `.mes_edit_copy`, `.mes_edit_up` / `.mes_edit_down`, `.mes_edit_add_reasoning`). Clean mode keeps only done and cancel visible
- **Hidden from AI:** a hidden message has `is_system: true` (`.mes[is_system="true"]`); `isHidden` = `chat[id].is_system`
- **Message actions, what runs** (each through SillyTavern's own handler):
    - Copy: SillyTavern copies `chat[id].mes` (`.mes_copy` on `pointerup`). The app copies the same text natively (`ClipboardManager`), since the WebView's clipboard needs page focus
    - Edit: `.mes_edit` click (jQuery `trigger('click')` on the hidden button runs SillyTavern's handler); confirm / cancel are `.mes_edit_done` / `.mes_edit_cancel`
    - Delete: `getContext().deleteMessage(id)` with no confirmation (the app confirms natively). It deletes the whole message, all swipes included (SillyTavern's own popup can offer "Delete Swipe" on the latest reply; the app doesn't)
    - Branch: `.mes_create_branch` click → `branchChat(mesId)` (`scripts/bookmarks.js`), which opens the new chat through `openCharacterChat`
    - Hide / Show: `.mes_hide` / `.mes_unhide` click → `hideChatMessageRange(id, id, unhide)` (`scripts/chats.js`)
    - Continue: `getContext().generate('continue')`, guarded like SillyTavern's `#option_continue` (not while editing the latest message, not while generating)
    - Regenerate on a **user** message: `generate('regenerate')`; SillyTavern's own comment: "Attempting to regenerate a user message will instead generate a new message"
    - Regenerate on a **character** message as a new swipe: `getContext().swipe.to(null, 'right', { forceMesId: last, forceSwipeId: swipes.length })`, which takes SillyTavern's overswipe path and generates (`OVERSWIPE_BEHAVIOR.REGENERATE` for character messages). If the generation fails, `endSwipe()` clamps `swipe_id` back into range, so the **last existing** reply shows again (the same as the shown one, since swipes only move between existing replies and Regenerate is on the latest message) *(live: a stopped generation keeps its partial text as a swipe?)*
    - **Exception:** the greeting of an untouched chat (`messageId === 0` and `!chat_metadata.tainted`) has `OVERSWIPE_BEHAVIOR.PRISTINE_GREETING`: an overswipe loops through the alternate greetings instead of generating. See the open question below
    - Impersonate (Write for me): `generate('impersonate')`. SillyTavern writes the result into `#send_textarea` (live while streaming, with an `input` event) and emits `IMPERSONATE_READY` with the text, which the bridge forwards to the native field. Existing text in the textarea is overwritten, not used as a prompt
    - Stop: `getContext().stopGeneration()` (what `#mes_stop` runs)
    - Start new chat / Restart chat: `doNewChat({ deleteCurrentChat })`, exported from `/script.js` but not on `getContext()`; imported by absolute URL like the 1.6b lorebook functions. SillyTavern's own menu shows its popup first; the app calls `doNewChat` directly after its own confirmation. Not while generating (`is_send_press`)
- **Sending:** set `#send_textarea`'s value, dispatch `input`, then `trigger('click')` on `#send_but`, which runs `sendTextareaMessage()` through SillyTavern's mutex. `Generate('normal')` runs `processCommands()` on the textarea text first, so a typed `/command` behaves as in SillyTavern. With "continue on send" on, an empty send continues; the app's Send is disabled when empty, so this never triggers
- **Generation state:** `GENERATION_STARTED` also fires for quiet generations (Memory Books summaries, other extensions) and dry runs, so it can't be used alone. SillyTavern's own "generating" UI is `#mes_stop` being shown (`showStopButton()` / `hideStopButton()`, which emits `GENERATION_ENDED`); `stopGeneration()` emits `GENERATION_STOPPED`. The bridge reports `generationState` from `#mes_stop`'s display (a `MutationObserver` on its `style`), which matches exactly when SillyTavern itself shows Stop, impersonate included
- **"…" card:** SillyTavern core 1.19.0 has no typing indicator (`#typing_indicator_container` is only an extension slot; none installed on this server). With streaming on, SillyTavern adds the reply's message at once with `...` as its text (`StreamingProcessor.firstMessageText`, and `.mes_text` set to `...` on a swipe generation); without streaming nothing appears until the reply is done. So the bridge shows the "…" card only while generating **and** no new character message (or swipe placeholder) has appeared yet
- **Swipes never generating:** the right arrow's handler is `$(document).on('click', '.last_mes .swipe_right', …)`; the touch gesture (`swiped-left` in `RossAscends-mods.js`) clicks `.swipe_right:last` **only if it's visible**. So the bridge marks the latest message when it is on its last existing swipe (`tt-swipe-end`, refreshed on `MESSAGE_SWIPED`, `CHARACTER_MESSAGE_RENDERED`, `MESSAGE_DELETED`, `CHAT_CHANGED`) and the CSS hides `.swipe_right` there with `!important` (SillyTavern sets `display: flex` inline). Hidden = no arrow and no gesture. The keyboard path (`ArrowRight`) also needs the arrow visible
- **Input area:** `#form_sheld` holds the delete-mode bar (`#dialogue_del_mes`) and `#send_form`, into which Quick Replies inserts `#qr--bar`. Clean mode hides `#form_sheld`
- **Open chat file:** `getContext().getCurrentChatId()` = `characters[this_chid].chat`, the file name **without** `.jsonl`. `openCharacterChat(fileName)` (same form) is on `getContext()`. `/api/chats/recent` rows have `file_id` (without `.jsonl`) and `file_name` (with), so the Chats list passes `file_id`. A chat file's existence is checked with `POST /api/characters/chats { avatar_url, simple: true }` (list of `{ file_name, file_id }`)
- **Reloading the open chat:** `getContext().reloadCurrentChat()` clears and re-reads the chat (`getChat()`), which emits `CHAT_CHANGED` with the same file; the ViewModel ignores a `chatChanged` for the file it already follows *(live: stays at the newest message)*

#### Decision (2026-11-19, user): reasoning bar kept, can't be opened

Hiding the whole reasoning block needed extra JavaScript for the thinking phase (an empty card while the model thinks). Keeping the bar and hiding only its arrow, actions and text is CSS only, with nothing running per message. The block gets `pointer-events: none` because the bridge's tap handler ignores taps on `details` / `summary`, so a tap on the bar reaches the card.

#### Decision (2026-11-19, user): no Regenerate on an untouched greeting

SillyTavern itself never generates on the greeting of an untouched chat (its arrows loop through the alternate greetings). No Regenerate on that message (since 2026-11-29: no Regenerate icon under it; only Continue); swiping cycles the existing greetings. Once you reply, the chat is no longer untouched and Regenerate works as specified.

### Review of this spec against the code (2026-11-19)

A review against `dev` found the early `if (!port) return;` in `bridge.js`, the unused `setMode` / `tt-mode-*`, the mic's leftover `"text"` target (now moot: the whole in-app mic is removed), the character-only "already showing" check and `chatOpened`, Activity-level lifecycle events firing on rotation, no stale handling when returning through the Chats list, state lost on a page reload, the deep link's launch mode, reloading during a generation, no generation state for Kotlin, and message indexes moving when the desktop deletes a message. A second pass found no way to retry a failed first reply, the route's chat file going out of date after Branch / Start new chat / Restart chat, the ⋮ items during a generation, and mic-removal pieces missing from the cleanup list (Hilt bindings, the installer's push, the Chat screen's permission and lifecycle wiring, test fakes). All are written into the sections above.

### Send with no model connected (review N3, 2026-11-28, SillyTavern 1.19.1 source on the test install)

- **SillyTavern:** `Generate` (`public/script.js`) first runs slash commands (`processCommands`, which takes a message whose `trim()` starts with `/`), then returns early when `online_status` is `'no_connection'`, before reading `#send_textarea`. Nothing tells the user: no toast, no user message added, and the text stays in SillyTavern's hidden textarea. Impersonate, regenerate, swipe and continue reach the same early return; regenerate deletes nothing
- **Before:** the app cleared its own field before sending and `sendMessage` didn't answer, so the message just vanished
- **Now:** `sendMessage(requestId, text)` and `impersonate(requestId)` answer `chatResult`; `messageAction` (Regenerate, Continue) and `regenerateReply` check too. With no model connected each answers `notConnected` without touching SillyTavern, and the Chat screen shows "Not connected to a model" as a snackbar with no action (no Connect button: connecting a model in the app is 1.11, API connections). Send puts the text back into an empty field. A message starting with `/` skips the check, as in SillyTavern. The app never sends, regenerates or retries by itself. The takeover banner (`ModelConnectionBanner`) is unchanged
- **Verified on an emulator (API 37) against the test install:** send keeps the text and shows the snackbar, Write for me and Regenerate (message actions) show it too, and the chat stays as it was; `/echo` still runs. Not on a device: Continue (needs a character message last) and the snackbar's Regenerate (needs a reply that couldn't start); unit tests cover both
- **Known limit (2026-11-28):** a reply that starts and then fails (for example the model's endpoint refuses the connection, seen with "Bypass status check" on) shows only SillyTavern's own red error toast over the chat for a few seconds. The user's message stays saved, the field is cleared, and the app shows no snackbar of its own
- **Testing it:** SillyTavern 1.19.1 has no Disconnect button. The page's own `cancelStatusCheck()` (exported from `script.js`, what a click on a connecting API's spinner runs) sets `no_connection` in memory only. A test install with "Bypass status check" on counts as connected (`Status check bypassed`), so a send there does start a request

### Decision (2026-11-29, user): Regenerate and Continue under the latest message

Moved out of the sheet so a new reply is one tap; the sheet keeps Copy, Edit, Branch, Hide / Show and Delete. Icons only, no text labels. Enabled when no model is connected (a tap gets the N3 snackbar): a greyed-out icon wouldn't say why. See Latest message actions.

- **Names stay in clean mode** (2026-11-29, user decision; hiding them was considered). The icons sit on their own line right under the name and swipe counter *(replaced the same day, see the redesign note below)*
- **`canRegenerate` / `canContinue` removed** from `messageTapped` and `TappedMessage`: once the sheet stopped offering Regenerate / Continue, nothing read them. `isLatest` stays (already unread before this change; out of scope)

#### Findings (SillyTavern 1.19.1 source and the live page on the test install, 2026-11-29)

- **Where the row goes: inside the latest `.mes`.** A swipe re-renders the message in place (`addOneMessage(…, { type: 'swipe' })` updates the same element), and a new message is appended as a new `.mes`, so `refreshChatDecorations()` moves the row and never duplicates it (checked: one row after swipes, Regenerate, Continue and an edit). A sibling after the message would be at risk: delete mode removes `.nextAll('div')` after a message. SillyTavern finds messages with `children('.mes')` / `[mesid]`; the row has neither
- **Taps:** the icons are `<button>`s, already in `tapIgnore`, so they never open the sheet; a tap on the message around them still does (checked)
- **When the row refreshes:** `refreshChatDecorations()` already runs on swipes, renders (character and user), deletes, chat changes and generation start / end. Hiding (`hideChatMessageRange`) only sets the `is_system` attribute, and opening the editor fires no event, so both are handled in CSS (`.mes[is_system="true"]`, `.mes:has(#curEditTextarea)`; `:has` works in the app's WebView) instead of new events. The bridge also refreshes when clean mode is switched
- **Continue on your own message (1.19.1):** SillyTavern's Continue extends *your* message (the model writes more of it; its comment: "This allows to use continue on user messages"); it doesn't reply. No Continue under your message either way
- **Double taps:** SillyTavern guards against a second generation itself (`swipe()` allows one swipe at a time, `#option_continue` checks `is_send_press`), but the answer comes about 0.8 s before `generationState` on the emulator, so a second tap in that window reached the page and was answered "ok" without generating. The app now also waits for the generation to start (at most 3 s) before taking another tap
- **The gap under the name line** *(`0.1.22` layout, replaced by the redesign below)*: the name / counter line is a grid row 48px tall (the left arrow's 48 × 48 target; hidden arrows keep their box, because SillyTavern hides them with `visibility: hidden` and `pointer-events: none`), with the 16px name centered (about 14px of space under it), and each 20px icon was centered in its 48px target (14px more): about 28px in all. No margins, and `.mes` has no padding. Now the row moves up 8px and each icon sits at the top of its target: about 6px between the name line and the icons. The arrows and counter stack above the row (`z-index`), so where the targets overlap (8px, next to the left arrow) a tap goes to the arrow (checked)
- **Side note (not this feature):** after Write for me, SillyTavern's swipe counter stays hidden (`hideSwipeButtons({ hideCounters: true })`) until the next swipe

#### Redesigned after testing on the Pixel (2026-11-29, user decision "A")

Redesigned after testing on the Pixel: action line under the card (icons left, swipes right), name below. `0.1.23`.

Findings (live page on the test install, SillyTavern 1.19.1):

- **SillyTavern's elements in the latest `.mes`:** `.swipe_left` (a direct child), `.mes_block`, then `.swipeRightBlock` holding `.swipe_right` and `.swipes-counter` (the block has `pointer-events: none`, its children don't). The counter is a button too (`swipe-picker-enabled`: a tap opens SillyTavern's swipe list, as before). The latest message has `.last_mes`, and `.swipes_visible` when it has other replies (or is an untouched greeting)
- **How they move (CSS only, never cloned):** on `.last_mes` the grid becomes action icons | space | left arrow (48px) | counter | right arrow (48px), and `.swipeRightBlock` gets `display: contents` so its arrow and counter sit on that grid directly. The fixed 48px columns keep a hidden arrow's slot: the counter stayed put through 1/1, 2/2, 1/2 and 1/4 to 4/4 (checked). The latest character message shrinks to its card (`fit-content`, at most 85%), so the swipes end at the card's right edge; with a short card they end at the line's own width
- **The right arrow on the last reply stays `display: none`,** not `visibility: hidden`: SillyTavern's swipe gesture clicks it only if jQuery's `:visible` says so, and `:visible` counts `visibility: hidden` as visible. Its empty grid column keeps the space. SillyTavern hides arrows it doesn't need with `visibility: hidden` (their box stays)
- **Spacing:** the action line is drawn 6px higher (`translateY`, over the card's bottom padding), about 8px from the card to the icons. The name moves up only as far (6px, no top padding), so it starts exactly at the targets' bottom edge and never overlaps them: about 14px from the icons to the name. *(Replaced: the name pulled 16px up with `pointer-events: none` over the icons' targets, about 8px; a tap on the top of the name ran Regenerate.)*
- **The name takes its own taps (2026-11-29, user decision):** a tap on the name must never reach Regenerate / Continue. The `::after` name couldn't do that even without the overlap: a pseudo-element isn't a tap target, so Chrome's touch adjustment moved a tap on the name's top half to the nearest button just above it (checked: top and middle ran Regenerate, bottom opened the sheet). On the latest message `bridge.js` adds the name as a real element (`.tt-latest-name`, text from `ch_name`, with its own click listener) and the CSS hides the `::after` there; a tap on it bubbles to the message and opens the sheet, like a tap on the card. Checked on the emulator: top, middle and bottom of the name (and its end under Continue) open the sheet and never generate, on the character's message and your own; the icons themselves still regenerate; the " · hidden from AI" suffix, the light color over a picture, and removal when clean mode is off
- **Your own message's name:** the name moves up only while the Regenerate icon shows; with nothing on the action line (hidden from AI, editing, generating) it sits 4px under the card as on older messages (checked)
- **The character's latest message never loses its action line:** while generating, editing or hidden from AI the icons go, but SillyTavern hides the arrows with `visibility: hidden`, so the left arrow's 48px box keeps the line open and the name stays clear of the card (checked: same 36px from the card to the name in all three states)
- **Arrows above the card's padding:** the arrows and counter stack above the card (`z-index`), so a tap in the 6px where the left arrow overlaps the card's bottom padding swipes (checked with `elementFromPoint`); the icons' grid placement applies only on `.last_mes`
- **Your own message last:** SillyTavern's swipe elements are `display: none` there (never swipeable), so the line holds only Regenerate at the right edge
- **Long names** wrap within the message's width (`overflow-wrap: anywhere` for one long word); the swipes don't move (checked)
- **Verified on the emulator (API 37) against the test install:** replies with 1, 2 and 4 swipes (arrows work, counter fixed), the swipe gesture (left to the next reply, nothing on the last one, right back), a very long name (page attribute only), your own message last, an untouched greeting (Continue only), light and dark, a picture background (set in the page only). Not verified: Pixel 8

#### Transparent placeholder background counts as no background (2026-11-29, user decision, `0.1.23`)

- **Found while checking the swipe counter's contrast:** SillyTavern's default background is `__transparent.png` (`background_settings` in `scripts/backgrounds.js`), a transparent image. The bridge counted any image as a picture, so with no picture chosen clean mode still drew the dark scrim over the theme background: a flat mid-gray in the light theme, with the light text meant for pictures. Names, swipe arrows, counter and icons measured 2.9:1 there
- **Now:** that file name (`st-selectors.js` → `dom.transparentBackgroundFile`) counts as no background, as "No background set → the theme's background" (Look) intended. Light theme without a picture: off-white background, secondary gray text, 5.0:1
- **Also fixed:** #bg1 fades between images (`transition: background-image 0.375s`), so the computed style still held the old image when the bridge's style observer fired, and the flag lagged one change behind (hidden until now, since every page counted as having a picture). The bridge reads the inline value SillyTavern sets first
- **Contrast after the fix** (screenshot pixels; swipe counter, arrows and icons alike): dark, no picture 7.6:1; light, no picture 5.0:1; a picture (both themes) depends on the spot under the action line (3.6:1 to 15:1 measured). Not changed: the scrim strength for pictures

#### Verified on the emulator (API 37) against the test install (2026-11-29)

The icon items in Verify on Device, with the mock model: both icons under a character reply and only Regenerate under your own message, each on its side; Regenerate adds a swipe (also from an earlier swipe) and the older ones stay reachable; Continue extends the reply; hidden while generating, during Write for me and in the editor, back afterwards; hidden from AI: no icons; untouched greeting: only Continue; not connected: snackbar, chat unchanged, no sheet; the sheet has no Regenerate / Continue; light and dark; clean off: no row. TalkBack: the buttons' accessible names ("Regenerate", "Continue") were read from the WebView's accessibility tree over DevTools, not heard with TalkBack running. Not checked: the desktop (it doesn't load `bridge.js`), Pixel 8

### Stuck chat after a delete or reload (fix `0.1.33`, SillyTavern 1.19.1, test install, 2026-11-30 – 12-01)

Pixel 8 (user, 2026-11-30): SillyTavern's welcome screen (Recent Chats, Temporary Chat, the Assistant's tip) showed inside Chat, then opening a chat from Characters spun forever.

- **Cause of the welcome screen:** a page reload while Chat is on screen. The lease's Use here and takeover reload the page (`location.reload()`); SillyTavern loads with no character and `welcome-screen.js` draws its welcome screen on `APP_READY` / `CHAT_CHANGED` with no chat open. Chat never reopened its character. Deleting the open chat from Chats (`closeCurrentChat`, 1.6c Notes) leaves the page on the same screen. Delete and Restart themselves don't reload the page (no page start in logcat)
- **Restart with no character open:** `doNewChat()` returns early and does nothing; the bridge still answered `chatResult ok`. `newChat` now refuses with `noChat` (Chat's usual failure snackbar)
- **Endless spinner:** `openChat` waited for `ready` with no bound; with `script.js` blocked (DevTools `Fetch.failRequest`) the page loads but never reports `ready`
- **(live, emulator, leaseTest build)** Reload with Chat open (`location.reload()` over DevTools): Chat's spinner about 3 s, then the same chat. Page moved to no character (`closeCurrentChat`) while Edit character was over Chat: Edit unaffected; Back to Chat reopened the chat. Delete the only chat from Chats, then open the character: a fresh chat with its greeting. `script.js` blocked for 30 s: spinner to 14 s, "Couldn't open this chat." by 17 s and it stays; Retry reopened the same chat in about 7 s. Real takeover (a desktop Chrome tab took the lease; the app parked on its next save; Use here in the app): "Taking over…", Chat's spinner, then the chat. Screenshots every 0.6 s in all of these: the welcome screen never showed in Chat (a shorter flash can't be ruled out). After the review's fix (a page change during an open is checked when it ends), the reload and the Edit character → Back checks were repeated on the final build with the same result. **Pixel 8 (user, 2026-12-01):** takeover, delete from Chats, Restart chat and Edit character → Back all work
- A parked page learns it lost the lease only on its next lease check (a save), not by polling; the app stayed on Chat until then

### Wrong chat after opening one during another chat's reply (fix `0.1.38`, SillyTavern 1.19.1, test install, 2026-12-01)

Found in an audit (2026-12-01), reproduced on the emulator (leaseTest build, mock model, two throwaway characters X and Y): send to X, Back while the reply streams, open Y. Chat showed Y's name over X's chat; after the reply ended nothing re-checked, and a message typed on Y's screen was saved in X's chat file. Restart chat there would have deleted X's chat.

- **Cause (source):** `selectCharacterById()` in `script.js` returns without switching while `isChatSaving` (a toast only) or `is_send_press` (a send or reply in progress) is set; both are live exports of `script.js`. `bridge.js` waited 5 s for `CHAT_CHANGED` and rejected; the app's 3 s `openChat` bound turned both a timeout and an error into "open, show the chat anyway"
- **Right at a reply's end** a switch is ignored too: `generationState false` arrives before SillyTavern's save, so a reopen at that moment failed the same way (seen live before the bridge fix)
- **Fix:** `openChat` fails (`ChatNotOpenedException`) unless the page confirms the switch. Chat reveals the page only when it shows this character: an unconfirmed open with the page already on it shows the chat; with another chat's reply generating, a cover says "Another chat is still writing a reply…" with Stop and Open full SillyTavern, and Chat opens again when the reply ends, also when it ends during the open; otherwise "Couldn't open this chat." with Retry. `selectById` waits (within its 5 s) until neither flag is set and no other switch is running; a newer open replaces an older waiting one without reporting an error, so the older one can't end the newer one's wait; an open of the character the page already shows also cancels an older waiting switch, and a waiting switch whose character is already showing doesn't select again. A `selectCharacterById` that never settles keeps later switches waiting (Retry reloads the page). Send, Regenerate, message actions and Start new chat / Restart chat name the screen's character, and `bridge.js` answers `stale` (nothing done) when the page shows another
- **(live, emulator, leaseTest build `0.1.38`, mock model)** Same steps: the cover showed over X's chat; when X's reply ended Y opened by itself; Stop on the cover stopped X's reply and Y opened; "hello Y again" sent from Y was saved in Y's chat. Over DevTools, with the page on Y: `sendMessage` and `newChat(…, true)` naming X sent nothing and deleted nothing
- **Not verified:** the Pixel 8; `isChatSaving` alone (a slow save) apart from a reply's end

### From 1.6

`ChatScreen` / `ChatViewModel` already exist (top bar with back, avatar and name). The WebView is hosted by the app shell, not by this screen; Chat is transparent below its bar. `CharacterRepository.openChat()` returns once SillyTavern posts `chatOpened` (chat drawn and settled) and Chat covers the page until then. In 1.6 the shell keeps the WebView at a fixed size below `ChatChromeHeight`. 1.7 adds native chrome at the bottom too (the input bar, whose height changes as the field grows and with the keyboard), so the WebView's bottom now follows the top of the input bar; it is resized, never reloaded.

## References

- @context/coding-standards.md
- @context/ui-guidelines.md
- @context/project-schema.md (One Conversation; Built Toward the Final Phase)
- @context/specs/phase1-5-clean-theme-spec.md
- @context/specs/phase1-6-home-character-list-spec.md
- @context/specs/phase1-7b-voice-input-spec.md (replaced; what the cleanup removes)
- @context/specs/phase1-9-personas-spec.md (persona chip)
- @context/specs/phase2-texting-style-spec.md (the deferred texting style)
