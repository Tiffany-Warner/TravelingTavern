# TravelingTavern — Project Schema

> Take your SillyTavern companions with you. A clean Android shell around your desktop SillyTavern, with proactive messages, reminders, voice, and selfies.

---

## Tech Stack

- **Language**: Kotlin
- **UI**: Jetpack Compose + Material 3
- **Architecture**: MVVM + Clean Architecture
- **DI**: Hilt
- **Settings**: DataStore (Preferences) + encrypted credentials
- **Local DB**: Room (app-owned data only)
- **Navigation**: Jetpack Navigation Compose
- **WebView / bridge**: AndroidX WebKit (`addWebMessageListener`)
- **Network / images**: OkHttp, Coil
- **Serialization**: Kotlin Serialization

## How It Fits Together

- **Desktop:** SillyTavern + TravelingTavern-Bridge (server plugin, final phase). No EchoText: SillyTavern's main chat is the only conversation
- **Network:** any address the phone can reach; Tailscale between phone and PC is the recommended setup (private, works away from home)
- **Phone (this repo):** native screens + one shared WebView showing SillyTavern + a JS bridge between them

## One Conversation: the Main Chat

**Decision (2026-11-18, user):** SillyTavern's main chat is the only conversation per character. EchoText is no longer used, as the chat or as a Text tab.

- **Why:** SillyTavern's memory tools work on the main chat: Memory Books, keyword-triggered lorebooks (chat, global and persona), vector storage and summarizers. EchoText's threads are invisible to all of them, and EchoText only reads the character's own lorebook, filtered by entry Order. Using it as the chat would make Memory Books almost pointless
- **Proactive messages and reminders** are generated in the main chat by SillyTavern itself, on the desktop. That's the final phase (Phase 8): it is the most advanced feature and the rest of the app comes first
- EchoText and EchoText-Proactive should be uninstalled from the desktop, so their own scheduler can't send messages. The app still hides EchoText's UI in clean mode (0.1.12 fix) in case it's installed
- The earlier EchoText design and its findings (1.7 spec Notes, thread storage) are in Git history before this change

## Built Toward the Final Phase

Proactive messages and reminders come last, but every phase before them keeps to these rules, so Phase 8 adds to the app instead of undoing it. In Phase 8, a SillyTavern page on the desktop (a headless browser driven by TravelingTavern-Bridge) runs the same `bridge.js` as the app and generates the character's message in the main chat.

- **`bridge.js` never requires the app.** It runs in any SillyTavern page: it hooks SillyTavern's events and its commands work whether or not the `TravelingTavern` port exists, and only `post()` does nothing without the port. Nothing in it assumes Android
- **SillyTavern's own IDs.** A chat is identified by the character's avatar file plus SillyTavern's chat file name, the same keys the Bridge will use. No app-side chat IDs
- **No chat copies.** The app never keeps its own copy of messages as a source of truth (Room or otherwise); caching for display is fine, SillyTavern's file always wins. A second writer is what Phase 8 has to avoid
- **Settings live in SillyTavern.** Anything that affects generation (model, preset, prompt) is saved in SillyTavern, never applied only in the app's WebView session, so a message generated on the desktop matches one generated in the app. **One deliberate exception:** the deferred texting style (see Later), if it returns, is a TravelingTavern-only feature, stored per chat in the app, so SillyTavern on the desktop never changes. Vibes (Phase 2) keep their generation settings in SillyTavern (the connection profile and the vibe's preset copy); only the name, icon, chips and description live on the phone
- **Reload the open chat when the app comes back** (resume, and later a notification tap). SillyTavern doesn't sync open pages, so another page may have added messages
- **Lifecycle events reach the page:** the app going to the background and back (`ProcessLifecycleOwner`, not Activity events, which also fire on rotation) and chat switches go to `bridge.js`. In Phase 8 the same state becomes the heartbeat that tells the Bridge which chat the app has open
- **A deep link to a chat** (character + chat) exists before Phase 8, so a notification tap only has to use it
- **Times come from SillyTavern's `send_date`**, never from app-side tracking. The Bridge's scheduler reads the same field
- **One active page per SillyTavern user.** A session lease (TravelingTavern-Extension's `session-lease.js`, bundled in the app) lets only one page write; every other page is parked until the user taps Use here. The Phase 8 headless page must hold the lease too (decided with Phase 8)
- **Never stuck:** every lease state offers a way back in; going ahead at your own risk is a tap after a warning (`session-lease-app-spec.md` A1, A3)
- **Login stays simple:** whatever auth the Connect screen supports must also work for a desktop browser page, since the headless page signs in the same way

---

## Phase 1 — Foundation & Clean Shell

> Goal: A clean, fast phone experience on top of the real SillyTavern. No companion features yet.

- [x] 1.1 Project setup & app shell (dependencies, theme, navigation, placeholder screens)
- [x] 1.1b Bottom navigation (Chats, Characters, Me) & quiet visual style *(Update 2026-11-29: renamed Settings)*
- [x] 1.2 Connect screen — server URL, optional login; one Connect button tests, saves and opens the app (refreshed 2026-11-19)
- [x] 1.3 WebView host — single retained WebView, file upload, mic/camera permissions, back handling, error states
- [x] 1.4 JS bridge foundation — injected script, typed messages, Kotlin ↔ JS calls
- [x] 1.5 Clean theme — injected CSS that hides SillyTavern clutter inside the app only
- [x] 1.6 Chats & Characters tabs — recent-chats list and portrait grid
- [x] 1.6b Lorebooks tab — browse, create and delete lorebooks; view, add, edit and delete entries
- [x] 1.6c Chats tab hide and delete — long press a chat to hide it (app only) or delete it in SillyTavern; ⋮ → Show hidden chats
- [x] 1.6d Lorebook pictures (`0.1.36`) — an optional cover per lorebook (also shown small on its detail screen): a character's picture or a photo; one shared Picture sheet and crop screen for lorebooks, personas and characters (2:3 for Create / Edit character), stored in the lorebook file's `extensions.travelingtavern` (`context/specs/phase1-6d-lorebook-pictures-spec.md`)
- [x] 1.7b Voice input — on-device speech-to-text mic in the main chat. **Replaced (2026-11-19):** voice typing comes from the keyboard's own mic; 1.7 removes the in-app mic
- [x] 1.7 Chat screen — story chat: message cards, tap for SillyTavern's message actions, native input bar; reload on resume, lifecycle events, deep link to a chat
- [x] 1.8 Settings tab & Advanced — personas row (with 1.9), API connections row (with 1.11), server, full SillyTavern UI behind Advanced, open-source licenses. No Notify me row (returns with Phase 8) and no Appearance (Later).
- [x] Session lease (`0.1.20`) — one active SillyTavern page per user: bundled lease at document start, native parked state with Use here, reply foreground service, extension install / update (`context/specs/session-lease-app-spec.md`)
- [x] 1.9 Personas — a chip in the chat's input bar shows the active persona; tapping it opens a full-screen persona list to switch (picking in a chat locks it to that chat; a chat with no lock uses SillyTavern's Default persona), create, edit and delete personas, and set the default
- [x] 1.10 Create a character (simple) — the Characters + opens one native screen: picture (optional), name (required), description, first message; saved through the bridge with SillyTavern's own create code, then the new chat opens. Import is later; Phase 3 grows this screen into the full creator (`context/specs/phase1-10-create-character-spec.md`)
- [x] 1.8b Settings redesign (`0.1.26`) — the Settings tab becomes a short list of large rows (icon, name, one status line): Personas, Server (opens Connect), Overwrite protection (renamed from Desktop protection; its own page with Install, Update and Uninstall), Open full SillyTavern; a quiet footer with licenses, source code and version. 1.11 adds the API connections row (`context/specs/phase1-8b-settings-redesign-spec.md`)
- [x] 1.11 API connections (`0.1.27`) — a native screen to choose and connect a model, saved through SillyTavern's own code so the desktop uses the same connection (Settings live in SillyTavern). The extension's automatic Connect press after a takeover (E10) stays through 1.0.0; revisit later (`context/specs/phase1-11-api-connections-spec.md`)
- [x] 1.10b Edit a character (simple) (`0.1.29`) — Chat's ⋮ and a long-press on a Characters card open the 1.10 screen filled in: picture, description, first message (the name is shown but can't be changed; renaming comes later). Saves only what changed, with SillyTavern's own `/char-update`, so every other card field stays as it is (`context/specs/phase1-10b-edit-character-spec.md`)
- [x] 1.10c Delete a character (`0.1.35`) — long-press a Characters card → Delete character → a confirmation dialog naming what goes (the character and all of their chats); SillyTavern's own `deleteCharacter` through the bridge. Lorebooks stay (`context/specs/phase1-10c-delete-character-spec.md`)
- [ ] **1.0.0 release** — Phase 1 complete and usable day-to-day (`CLAUDE.md` → Versioning): a signed release APK attached to a GitHub Release
    - Final end-to-end test before it, on a real model, **on the release build** (`assembleRelease`, signed): it shares the debug build's app id but not its signature, so installing it means uninstalling the debug app first. WebView debugging (`chrome://inspect`) is off in it
        - The reply service (session lease): start a reply that ends within about 40 s, press Home, come back after it ends: the reply finished and was saved. A reply still running 45 s after Home is stopped, and on return Chat shows the interrupted-reply notice with the partial reply saved. No notification is expected: the app doesn't ask for the notification permission until Phase 8
        - API connections (1.11): the server stopped in the middle of a Connect (an error within the bound and a usable screen); OpenRouter with a real key (key saved, model list, a model pick, a wrong key); Connect with only a saved key (empty key field); one local Text Completion type with a loaded model; the desktop tab after Use here showing the same source, address, model and Connection Manager profiles
        - Edit character (1.10b): opening Edit with the server off (Tailscale off) shows "Couldn't load this character." with Retry within 10 s, and Back works
        - Untouched chats (0.1.30): delete the chat open in the app while a desktop tab is open; the desktop gets Use here as usual and no chat file is recreated
        - Edit character name field (0.1.31): TalkBack reads the disabled Name field (the name and "disabled")
        - Greeting of an untouched chat (0.1.32): edit the First message while a desktop tab has that character's untouched chat open; open it in the app: the new greeting shows, the desktop gets Use here as usual, and no second chat file appears
        - Server change with an error page (0.1.34): switch servers so the new server fails right after Connect's test (stop it in between); after it recovers, Back in Chat never reaches the old server and Open full SillyTavern shows the new one
        - Delete character (0.1.35): delete a character while a desktop tab has its chat open: the desktop gets Use here as usual, and no chat file is recreated
        - Delete character during a real reply (0.1.35): the sheet's Delete character and the dialog's Delete grey out; nothing is deleted
        - Lorebook pictures (0.1.36): set a picture in the app, edit that lorebook on the desktop, and check the picture is still there on both; crop a rotated portrait camera photo (EXIF orientation) and check the cover shows the framed part the right way up; frame a character's picture, then change that character's picture to a different shape: the cover stays filled and inside the picture
        - Opening a chat during another chat's reply (0.1.38): the "still writing a reply" cover, its Stop, and the chat opening by itself when the reply ends
        - App icon (0.1.46): the themed (monochrome) icon on the home screen shows the new tavern shape. The reply notification's small icon uses the same drawable; it is seen only once Phase 8 asks for the notification permission
        - Message edit on return (0.1.47): edit a message, press Home, come back: the editor and its text are still there
        - Editor typing (0.1.48 check): swipe-type a long paragraph into a lorebook entry, a persona and Create a character: no lost or reordered letters
        - On the Pixel 8

---

## 1.0.x — Fixes after 1.0.0

> Smaller items from the 2026-12-02 app audit (local report in `context/audits/`), none blocking 1.0.0. Each fix bumps the patch number (`CLAUDE.md` → Versioning). Security items are named only here; the details stay in the local report.

- [ ] Slow chat open (N4): a chat that takes more than about 3 s to arrive shows "Couldn't open this chat." for a moment, then opens by itself. Wait as long as the page does before calling it failed
- [ ] Connect's password field (N6): handle the typed password the way the API key field does
- [ ] WebView hardening (F6)
- [ ] Saved login and cookie handling (F7, F15)
- [ ] What Android backup includes (F8)
- [ ] Chat delete that times out (F9): it says "Couldn't delete the chat" and doesn't refresh, though the chat may be gone. Refresh the list and say it may have been deleted
- [ ] One style of delete confirmation (F10): a lorebook, a lorebook entry and a message confirm in a sheet, everything else in the red dialog
- [ ] Bridge messages dropped when the app falls behind (F11): log or recover instead of dropping silently
- [ ] Character pictures with SillyTavern's user accounts (F12): the lists' pictures don't load on a server that uses SillyTavern's own accounts
- [ ] Typed text when Android closes the app in the background (F13): keep the editors' and Chat's unsaved text
- [ ] Crop screen without drag and pinch (F14): a way to move and zoom the frame with TalkBack or switch access

---

## Phase 2 — Vibes

> Goal: Pick how a chat feels (gentle, cozy, gritty…) without knowing what a model or preset is. A Vibe is a SillyTavern connection profile underneath (API, model, preset, prompt), plus a name, icon, chips and short description the app keeps on the phone. Builds on 1.11's connection profiles. App-only: no extension work.
>
> **Not specced yet** (decisions 2026-11-29, user). The old Phase 2, texting style, is deferred (see Later).

- [ ] The UI says Vibe / Vibes, never "model"; a vibe's details show "Profile" for SillyTavern users
- [ ] Vibe chip next to the Persona chip in Chat → full-screen Vibes screen: saved vibes on top (with chips), the OpenRouter model list below with search and fact chips (price, context)
- [ ] Per-vibe settings sheet: Response length slider (max tokens), Creativity slider (temperature), Custom instruction, Reset to the preset's values
- [ ] Save as vibe: a profile from the current settings, then name, icon, chips, description
- [ ] Icons: an emoji, a Material Symbols drink icon, or your own picture (Android photo picker, no permission needed, cropped to a circle, stored on the phone)
- [ ] Presets: a vibe can use any existing or imported preset. The first slider tweak saves one copy of the preset per vibe, named `<Preset> (<Vibe>)`; later tweaks save into that copy. Deleting a vibe offers to delete its copy
- [ ] Shipped vibes (drink theme): preset settings and chips only; the model is filled in after the user connects
- [ ] Open for the spec: where the Custom instruction is saved. It must be saved in SillyTavern (for example in the vibe's preset copy) to keep "Settings live in SillyTavern"

| Vibe | Feel |
|---|---|
| Chamomile | Gentle |
| House Red | Default |
| Mulled Wine | Cozy romance |
| Whiskey | Gritty |
| Absinthe | Wild, dark |
| Mead | Adventure |

---

## Phase 3 — Character Creator

> Goal: Guided, step-by-step creator that writes a standard SillyTavern V2 card. Grows 1.10's Create a character screen; it doesn't replace it with a second one.

- [ ] Step-by-step creator (Basics → Who they are → Memories → How they talk → Greeting → Look & voice → Journals)
- [ ] Live token estimate per field
- [ ] Draft with AI
- [ ] Edit every other card field and renaming (1.10b edits picture, description and first message)

---

## Phase 4 — Voice Notes & Selfies

> Goal: You can send a voice note, and a character's reply can come as a voice note or a selfie (ComfyUI), shown and played in the main chat. Voice notes are read by SillyTavern's TTS or Android's own TTS. Comes after 1.0.0 and before voice calls (Phase 6).
>
> Replies only: you're in the chat when they arrive. Voice notes and selfies that arrive on their own, with notifications, are Phase 8 (they need an opt-in exception to the no-auto-generation rule).

| # | Part | Plan |
|---|---|---|
| 1 | You send a voice note | Mic records, on-device speech-to-text turns it into text, sent as a normal message |
| 2 | The character replies with a voice note | Shown as a voice-note bubble; Play reads it with SillyTavern's TTS or Android's own TTS |
| 3 | No narration: prompt | When you send a voice note, a one-time depth-0 instruction: spoken words only, inside `[VN]...[/VN]` |
| 4 | No narration: cleanup | Before playing, strip text in asterisks or brackets |
| 5 | No narration: fallback | No tags in the reply: play only the quoted dialogue, show the rest as text |

- [ ] Send a voice note (1)
- [ ] Voice-note bubbles with Play (MediaSession) (2)
- [ ] No narration: prompt, cleanup, fallback (3–5)
- [ ] Selfies shown in the chat
- [ ] Per-character voice and style settings

---

## Phase 5 — Characters Who Live in Real Time

> Goal: Time awareness and time zones. The current time reaches the prompt through SillyTavern (a macro or an injected prompt), not through the app.

- [ ] Lives in real time toggle per character
- [ ] Time zone toggles: use persona's zone, use character's zone from backstory
- [ ] Detected zone display + manual override

---

## Phase 6 — Voice Calls

> Goal: Hands-free calls, under 2.5 s to first audio.

- [ ] Call screen + foreground service (microphone, mediaPlayback)
- [ ] VAD turn-taking, on-device STT, Eleven v4 Turbo playback, barge-in
- Eleven v4 Turbo is for calls only; Phase 4 voice notes use SillyTavern's or Android's TTS
- [ ] Monthly minutes counter

---

## Phase 7 — Avatar Generation

> Goal: Pick a style, get four avatar options from local ComfyUI.

- [ ] Style chips loaded from Bridge (`GET /styles`)
- [ ] 2×2 results grid, regenerate, vary

---

## Phase 8 — Proactive Messages & Reminders (final phase)

> Goal: Characters reach you when the app is closed: spontaneous messages, and reminders you asked for, delivered on time with the character's own words in the notification. One toggle turns it off.
>
> Depends on desktop milestone M0: the TravelingTavern-Bridge server plugin with its scheduler, headless SillyTavern page and ntfy push.

**Use cases**

1. **Reminder:** you ask a character to remind you at 2:00 PM. At 2:00 PM their in-character reminder is in the main chat and a notification shows it. No tap needed
2. **Spontaneous message:** a morning greeting, a check-in after a quiet day, a late-night text

**Desktop (TravelingTavern-Bridge repo)**

- Server plugin: 60 s scheduler, trigger logic, reminder store (a file, survives restarts), app heartbeat, ntfy push
- Generation in a SillyTavern page on the PC (headless Chromium via Playwright) running `bridge.js`: open the chat, add a one-time hidden instruction (`/inject … ephemeral=true`), then `/trigger`. SillyTavern builds the full prompt (lorebooks, Memory Books) and saves only the character's reply
- Never generates into a chat the app has open in the foreground: the app generates it there instead, using the same command
- Reminder delivery: generate a minute or two early, push at the due time; if generation fails, push the plain reminder text on time
- In the headless page `post()` has no port: Playwright supplies a `TravelingTavern` stand-in, or the Bridge reads `__ttBridge.appState` and command results directly. Decide in the Phase 8 spec
- When-to-text logic ported from EchoText's `lib/proactive-messaging.js` (MIT, keep its copyright notice): trigger types and templates, daily jitter, day patterns, cooldowns

**App**

- [ ] UnifiedPush receiver (ntfy as distributor)
- [ ] Notify me toggle (global, a row in Settings) + per-character on/off
- [ ] Declare and ask for `POST_NOTIFICATIONS` (until then no notification shows on Android 13+, the reply notification included); check the reply notification's small icon then
- [ ] One notification channel per character, avatar as large icon, hide text on lock screen option
- [ ] Tap opens that character's chat, reloaded
- [ ] Heartbeat to the Bridge (from the lifecycle events built in 1.7), including each chat's texting / story style if the deferred texting style returns, so the headless page adds the texting instruction for texting chats
- [ ] Reminder chip under the message that set it; reminders list per character (upcoming / past, delete, snooze)
- [ ] Backup alarm on the phone for a confirmed reminder, cancelled when it's delivered (covers the PC being asleep)
- [ ] Proactive voice notes and selfies, with Play action (MediaSession) and selfie preview (BigPictureStyle) on the notification
- [ ] Quiet hours
- [ ] Inline reply from notification (stretch)

---

## Later (nice to have)

Not in 1.0.0 and not tied to a phase yet:

- **Appearance** (Settings): theme choice and the "Use wallpaper colors" (dynamic color) toggle. Until then the app follows the system's light / dark setting with dynamic color off
- **Import a character** (card file or URL) from the Characters +
- **Texting style** (deferred 2026-11-29, very low priority): a character can already be set up for dialogue only, so it may not be needed (`context/specs/phase2-texting-style-spec.md`)
- **Clean up unused lorebook photos:** deleting a lorebook outside the app's Lorebooks screen (desktop or full SillyTavern) leaves its photo in `user/images/tt-lorebooks` (1.6d known limit). Remove photos no lorebook stores any more, from the app
- **Re-read on fresh ready for persona editor, Edit character, API models:** like the lorebook entry editor (1.6d), read again when a fresh page reports ready, only while the screen shows its load error (never while editing). A load that failed while the page was parked then recovers after Use here without Retry (1.6b spec Notes → Detail Retry after Use here)
- **Release on server switch:** switching servers in the app doesn't write a lease release on the old server, so the new server's page parks with Use here (not stuck). Release the old server's lease on a switch (0.1.34 known limit)
- **Decouple the page channel from the session lease:** `BridgeClient` and `BridgeRepository` (`data/bridge/`) depend on `data/session` (`LeaseGate`, `LeaseStateStore`). Decouple them (found in the 0.1.37 folder reorganization)
- Notification for a character created on the desktop after the page loaded: refresh the character list before showing 'no longer exists'.
- **Chat break** (needs planning): from the message tap sheet, start a new chat that keeps the character's memories, with a greeting you write (no LLM call). An optional summary is an LLM call: clearly labelled, user-tapped, with a size warning for long chats; with Memory Books installed it may be skippable

---

## Out of Scope (for now)

- Running SillyTavern on the phone
- Using the app while the PC is off
- iOS
- Multiple users / accounts
- Exposing SillyTavern to the public internet for the user (the app connects to whatever address it's given; Tailscale is recommended)

---

## Context Files

| File | Purpose |
|---|---|
| `context/ai-guidelines.md` | How Claude Code should behave |
| `context/current-feature.md` | Active feature being worked on |
| `context/coding-standards.md` | Kotlin/Compose/architecture/WebView rules |
| `context/ui-guidelines.md` | Visual style, navigation, and common UI patterns |
| `context/project-schema.md` | This file — phases and roadmap |
| `context/specs/` | Feature specs, one per feature |
