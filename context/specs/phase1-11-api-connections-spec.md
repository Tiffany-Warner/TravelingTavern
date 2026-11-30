# Phase 1.11 — API Connections

> Comes after 1.8b (Settings redesign): the API connections row goes into the slot 1.8b's spec S1 defines.

## Overview

A native **API connections** screen, opened from the Settings tab, to choose which model SillyTavern talks to: pick a connection profile, or set up the API by hand (API, source or type, key or server address, Connect, model), then Test Message. Everything is saved by SillyTavern's own code through the bridge, so the desktop uses the same connection the next time it loads (Settings live in SillyTavern). The app stores no keys and no connection settings of its own.

"API connections" is this screen's name everywhere. **Connect** (1.2) stays the server-address screen.

Presets, samplers, prompts, instruct and context templates, reverse proxies and the APIs the app doesn't set up stay in SillyTavern (Advanced, 1.8). Text Completion needs instruct and context templates that match the model; they are set in Advanced, and a connection profile can carry them.

## Requirements

### Entry

- Settings tab → **API connections** row (1.8): subtitle "Connected · {model}", "Not checked · {model}" (bypass, below), or "Not connected", from the bridge's `apiConnection` message
- The session lease's `notConnected` banner (A7) and N3's "Not connected to a model" snackbar link here (Lease and Connect)
- Full-screen destination: no bottom bar (`ui-guidelines.md` → Navigation)

### Connection profiles (SillyTavern's Connection Manager)

The top section of the screen. Shown only when SillyTavern's built-in Connection Manager extension is enabled; otherwise the section is absent and the rest works.

- **Profile** row: the selected profile's name or "None"; tap → a sheet listing the profiles (single select, "None" first). Picking one applies it at once through SillyTavern (`/profile <name>`), which also switches the preset, templates and key the profile saved. One line under the row: "A profile also switches its saved preset and templates."
- ⋮ next to the row (dropdown, `ui-guidelines.md` → Overflow menus):
  - **New profile** → name dialog (pre-filled with SillyTavern's own suggestion "{api} {model} - {preset}" **(verify)**); Create disabled while empty or taken, or "<None>". `/profile-create <name>`: saves every field of the current connection (the app has no field checkboxes; SillyTavern's own popup ticks them all by default), and selects it
  - **Save current settings** (a profile selected) → `/profile-update`. No dialog: it overwrites the profile with the current settings, as SillyTavern's save button does. Snackbar "Saved to {name}"
  - **Rename** (a profile selected) → name dialog, same checks as New
  - **Delete** (a profile selected) → **always** the confirm dialog (`ConfirmDeleteDialog`, as 1.9): "Delete {name}?", "This deletes the profile in your SillyTavern. Your keys and presets stay." Delete / Cancel
- **Rename and delete have no SillyTavern command** (only its popups, which would open in the hidden page). After the app's own dialog, the bridge repeats exactly what SillyTavern's code does once its popup is confirmed (`connection-manager/index.js`, Notes): delete → remove the profile from `extension_settings.connectionManager.profiles`, clear `selectedProfile`, `saveSettingsDebounced()`, emit `CONNECTION_PROFILE_DELETED`, refresh SillyTavern's profile dropdown; rename → set `name`, save, emit `CONNECTION_PROFILE_UPDATED`, refresh the dropdown. No clicking through hidden popups (user decision 2026-11-28: the bridge acting here is accepted; it must not be flaky). Every name in `st-selectors.js`; the steps checked against SillyTavern's source on each SillyTavern update

### Manual setup

Below the profile section, under the heading "Connection".

- **API** dropdown: SillyTavern's APIs (Chat Completion, Text Completion, KoboldAI Classic, NovelAI, AI Horde), names from SillyTavern's own `#main_api` options **(verify)**. Chat Completion and Text Completion get the form below. The others show "Set up {API} in Advanced."
- **Chat Completion Source** dropdown (Chat Completion): SillyTavern's source list. Every source whose setup is a key plus a model list gets the form: the key and model list SillyTavern uses for it come from its own maps (`onConnectButtonClick`'s key per source, `getModelOptions`' model select per source; Notes). **Custom (OpenAI-compatible)** also gets a server address and a free-text model name. Sources with other setup (Azure OpenAI, Vertex AI, Pollinations' endpoint choice **(verify the full list)**) show "Set up {source} in Advanced."
- **Text Completion Type** dropdown (Text Completion): SillyTavern's type list. Local servers (`SERVER_INPUTS`: Text Generation WebUI, KoboldCpp, llama.cpp, Ollama, TabbyAPI, vLLM, Aphrodite, Generic, Hugging Face) get a server address; online types (OpenRouter, Featherless, Mancer, TogetherAI, InfermaticAI, DreamGen) get a key; a type with both gets both **(verify which local types take an optional key)**
- **API key**: a password field, never pre-filled. Under it: "Key saved" when SillyTavern has an active key for this source or type (`secret_state`, Notes), with the key's label, never its value or masked value. Empty field + a saved key → Connect uses the saved key. Typing a key adds it as the active key; SillyTavern keeps the old one in its key manager (Notes), so nothing is deleted
- **Server address**: pre-filled with SillyTavern's saved address for that type. Placeholder `http://192.0.2.1:5001` style (private-data rule)
- **Model**
  - From a list (most Chat Completion sources, Ollama, the online Text Completion types): row → a full-screen, searchable list of SillyTavern's model options (OpenRouter's has hundreds). Disabled until connected ("Connect to load models"). Tap a model → saved at once through SillyTavern, list closes
  - Free text (Custom): saved on Connect
  - Loaded by the server (KoboldCpp, llama.cpp and other local servers without a model list): read-only, SillyTavern's status text (the loaded model's name, Notes)
- **Status line** above Connect: "Connected · {model}" / "Connecting…" / "Not connected"
  - SillyTavern's **Bypass status check** on (Custom, Text Completion): "Not checked · {model}" with "SillyTavern skips its connection check, so replies may still fail. Use Test Message to check." SillyTavern then counts as connected even when the server isn't running (Notes), so the app never shows a plain "Connected" for it **(verify how to detect bypass: SillyTavern's setting, not its translated status text)**
- **Auto-connect when SillyTavern starts** switch: SillyTavern's own setting ("Auto-connect to Last Server"), on or off, saved in SillyTavern
- **Connect**: the screen's one filled button, at the bottom above the keyboard. Enabled when the form is complete (key typed or saved where a key is required; address where one is required) and no reply is generating. While it runs: "Connecting…", fields read-only
- **Test Message**: a tonal button next to Connect, enabled while connected (or "Not checked") and no reply is generating. One line under it: "Sends a short message to the model. Your provider may charge for it." Result as a snackbar: "The model answered." / "No answer from the model. Check the key, address and model." Never sent by the app on its own (generation rule)
- One line of secondary text at the bottom: "Presets, samplers, templates and prompts are in Advanced."
- Errors: inline banner at the top, inputs kept except the key field (cleared after every attempt):
  - "Couldn't connect. Check the key and try again." (key-only setups)
  - "Couldn't reach {address}. Is it running?" (setups with an address)
  - "Couldn't save the key." (the key write failed; nothing else changed)
  - "Couldn't update the profile." (any profile command failed or timed out)
- Back with a typed key or a changed API / source / type / address → "Discard changes?" (Discard / Keep editing), as 1.10
- Edge-to-edge with IME insets

### Bridge

Every command answers with a request ID and goes through `BridgeClient.run()`, so the session lease's pre-check applies (they all write, except reads). Kotlin: `ApiConnectionRepository` + `ApiConnectionRepositoryImpl`; 20 s answer bound for `connectApi` and `testMessage`, 10 s (`ACTION_TIMEOUT_MS`) for the others. No answer → the matching inline error; nothing waits without an end (no-lockout rule).

- **`connectApi(requestId, { api, source?, type?, key?, url?, model? })`** → `apiConnectResult { requestId, outcome, connected }`, in this order, stopping at the first failure:
  1. `key` given → SillyTavern's `writeSecret(<secret key for this source or type>, key)` (imported by absolute URL, as 1.6b's lorebook functions). Never called with an empty value: `writeSecret` **deletes** the key when the value is empty (Notes). `null` back → outcome `keyFailed`
  2. `url` given → SillyTavern's `/api-url` callback with `api=<type or custom>`, `connect=false`, `quiet=true`
  3. `model` given (Custom) → SillyTavern's Custom model field set and its `input` event fired, as typing would
  4. API / source / type differ from SillyTavern's → `/api` callback with `quiet=true` (SillyTavern presses its own Connect when they change, Notes); otherwise press the API's Connect button (D33's `connectModel`, reused)
  5. Wait for `ONLINE_STATUS_CHANGED` to anything but `no_connection` (subscribed before step 4, D33), at most **15 s** → `connected` / `notConnected`
- **`setModel(requestId, value)`** → `ok`: checks `value` is one of the current model options exactly, then SillyTavern's `/model` callback with `quiet=true`. Never a fuzzy match (`/model` falls back to one, Notes)
- **`setAutoConnect(requestId, enabled)`** → `ok`: `#auto-connect-checkbox` set and the event SillyTavern listens to fired, as a click would (its handler saves settings) **(verify the event)**
- **`testMessage(requestId)`** → `{ requestId, ok }`: SillyTavern's `generateRaw({ prompt: 'Hi', responseLength: 16 })` from `getContext()` (works for Chat and Text Completion; SillyTavern's own Test Message button only toasts and returns nothing). `ok` = a non-empty answer; the answer's text is not sent to Kotlin or logged. Runs through SillyTavern's generation endpoints, so the lease's `busy` applies (E8) **(verify)**
- **Profiles:** `selectProfile(requestId, name | null)`, `createProfile(requestId, name)`, `updateProfile(requestId)`, `renameProfile(requestId, id, name)`, `deleteProfile(requestId, id)` → `{ requestId, ok }` (as above)
- **`apiConnection`** message (state): `api`, `source`, `type`, `connected`, `bypassed`, `model`, `keySaved` (per source or type: true / false and the active key's label), `url` (per local type), `autoConnect`, `profiles` (`id`, `name`), `selectedProfile`, `profilesAvailable`. Models only on request (`requestApiModels(requestId)`: value + text). Sent after `ready` and on `MAIN_API_CHANGED`, `CHATCOMPLETION_SOURCE_CHANGED`, `CHATCOMPLETION_MODEL_CHANGED`, `ONLINE_STATUS_CHANGED`, `SECRET_WRITTEN`, `SECRET_DELETED`, `CONNECTION_PROFILE_LOADED` / `_CREATED` / `_UPDATED` / `_DELETED` (debounced, as `characters`)
- All names (APIs, sources, types, secret keys, model selects, server inputs, `#auto-connect-checkbox`, slash commands, profile settings and events) in `st-selectors.js`

### Keys (security)

- The key goes from the native field straight into the `connectApi` call (JSON-encoded, `BridgeScript`), then the field is cleared. Not in `UiState` after the call, not in `SavedStateHandle` / `rememberSaveable`, not in DataStore, never logged (not even at DEBUG), never in a bridge message back
- The screen never shows a key's value or SillyTavern's masked value (with `allowKeysExposure` on, SillyTavern sends the whole key: Notes)
- The field uses the non-deprecated secure text field (review item (c): no `PasswordVisualTransformation`)
- Keys are typed by the user. Claude never enters one, in code, tests or on the test install

### Not while a reply generates

Connect, Test Message, the model list, the Auto-connect switch and every profile action are disabled while `generating` is true (SillyTavern cancels its status check on an API change and would change the model under a running reply).

### Lease and Connect

- **App:** A7's `notConnected` banner keeps **Connect** (D33, a user tap). After a failed Connect, its second text "Connect to a model in SillyTavern's API Connections." is replaced by "Couldn't connect." with **API connections** (opens this screen)
- **N3** (`fix/review-2026-11-27`): the "Not connected to a model" snackbar gets the action **API connections** (navigation only, never a send; user decision 2026-11-28)
- `session-lease-app-spec.md`: A3's known limit (no reconnect after Refresh / Turn off) and A7's "until 1.11" lines updated to point at the Auto-connect switch and this screen
- **Extension E10** (the automatic Connect press after a takeover): unchanged in 1.11 (Decisions)

### Out of scope

- OpenRouter's **Authorize** (sign-in) button (user decision 2026-11-28): SillyTavern sends its page to openrouter.ai, which in the app opens the phone's browser; the return lands in a second SillyTavern page there, which the lease parks, so the key never saves. Paste a key instead
- APIs and sources with other setup (Horde, NovelAI, KoboldAI Classic, Azure, Vertex AI and the like): Advanced
- The profile field checkboxes (the app saves every field), reverse proxies, prompt post-processing, the key manager (several keys per source), credit balances, Bypass status check itself (a setting in Advanced)
- Presets, samplers, prompts, instruct and context templates

## Tests

**Unit**

- `ApiConnectionsViewModel`: Connect enabled only with a complete form and not while generating; outcome → status / inline error; key field cleared after every attempt (success, failure, timeout); key never in `UiState` after Connect; discard dialog only with changes; model list disabled until connected; a model tap calls `setModel`; Test Message enabled only while connected or bypassed and not generating, result snackbar; "Not checked" when `bypassed`; the form per API / source / type (key, address, model kind, "Set up in Advanced")
- Profiles: section hidden when unavailable; New / Rename name checks (empty, taken, "<None>"); Delete always goes through the dialog; Save current settings and Delete only with a profile selected
- `ApiConnectionRepositoryImpl`: request-ID matching, timeouts → failure, pre-check refusal → no call
- Parser: `apiConnection`, `apiConnectResult` (each outcome), the `{ requestId, ok }` results (ok, failed, missing and unknown fields)
- `BridgeScriptTest`: a key with quotes, backslashes, newlines, U+2028/2029 encodes safely

**Compose UI** (`ApiConnectionsContent`): each status (incl. Not checked), keyed vs address forms, "Key saved" line, "Set up in Advanced", Connect / Test Message enabled and disabled, each inline error, profile section shown / hidden, delete dialog, discard dialog.

## Verify on Device

On the **test install** only; any real key is added by the user:

- Custom (OpenAI-compatible) against the mock model: address, model name, Connect → connected; Test Message → "The model answered."; the desktop tab, after Use here, shows the same source, address and model in SillyTavern's own API Connections
- OpenRouter (the user enters the key): key saved ("Key saved" with its label), model list loads and searches, pick a model → SillyTavern's own select shows it; a wrong key → the inline error, the previous key still in SillyTavern's key manager
- One Text Completion local type (e.g. KoboldCpp or llama.cpp, if the user runs one): address, Connect, the loaded model's name shown
- Connect with an empty key field and a saved key works; the key never appears in logcat (search for a fragment of it)
- Profiles: create, select another, save current settings, rename, delete (dialog every time); the desktop's Connection Manager matches after Use here; Connection Manager disabled → the section is gone, the rest works
- Switch from an API the app doesn't set up (e.g. Horde) to a supported one and back in Advanced: the old settings are still there
- Auto-connect on → takeover reload → connected without any press; off → A7 banner, Connect, then a failed Connect shows API connections
- Bypass status check on (Custom) with the endpoint stopped: "Not checked", never "Connected"; Test Message → the failure snackbar
- Disabled while a reply generates; parked → refused with the scrim
- Server down mid-Connect → error within the bound, screen usable

## Notes

Phase 2 Vibes builds on these connection profiles (see project-schema.md Phase 2).

### Investigation (2026-11-29, SillyTavern 1.19.1 source; live page still to check)

- **API names** (`public/scripts/slash-commands.js`, `CONNECT_API_MAP`, on `getContext()`): maps a name (`openrouter`, `claude`, `koboldcpp`, …) to `selected` (`main_api`: `openai`, `textgenerationwebui`, `kobold`, `koboldhorde`, `novel`), `source` (Chat Completion) or `type` (Text Completion), and its Connect button
- **`/api` callback:** sets `#main_api`, `#chat_completion_source` or `#textgen_type` and fires `change` (SillyTavern's own handlers save settings), presses the Connect button when anything changed, waits up to 5 s for a connection, toasts unless `quiet=true`. The source `change` handler also presses Connect (`reconnectOpenAi`)
- **Keys** (`public/scripts/secrets.js`): `writeSecret(key, value, label)` posts `/api/secrets/write`; the server adds a new key, makes it active and keeps the old ones (`src/endpoints/secrets.js`). An **empty value deletes** the active key. `secret_state` (from `/api/secrets/read`) lists per key `id`, `label`, `active` and a masked value, unmasked when `allowKeysExposure` is on. SillyTavern's own Connect writes the typed key first, then checks one is saved (`openai.js` `onConnectButtonClick`). `/secret-write` refuses a key that has none saved yet ("No saved secrets found"), so the bridge calls `writeSecret` directly
- **Status check** (`/api/backends/chat-completions/status`): lists the service's models; no generation. Chat Completion status reads "Valid" (or "Status check bypassed"); Text Completion's is the loaded model's name for most types (`textgen-settings.js`)
- **Models:** `getModelOptions` (module-private) maps each API to its select (`model_openrouter_select`, `model_claude_select`, `custom_model_id`, `ollama_model`, …); the bridge reads the same selects. `/model` tries an exact value, then exact text, then a fuzzy match, hence the bridge's own exact check. A model change also clamps max context / temperature for some sources (SillyTavern's own `onModelChange`)
- **Server addresses:** `/api-url` (`setApiUrlCallback`) covers Text Completion types and Custom; `connect=false` skips its auto-connect
- **Auto-connect:** `power_user.auto_connect` (off by default), `#auto-connect-checkbox`; `RA_autoconnect` presses Connect at startup when on. Horde has no case
- **Events:** `MAIN_API_CHANGED`, `CHATCOMPLETION_SOURCE_CHANGED`, `CHATCOMPLETION_MODEL_CHANGED`, `ONLINE_STATUS_CHANGED`, `SECRET_WRITTEN`, `SECRET_DELETED`
- **From the N3 device check (2026-11-29, 1.19.1, test install):** no Disconnect button. Cancelling a connect attempt runs `cancelStatusCheck()`, which sets `no_connection` in the page's memory only. With **Bypass status check** on, the page always counts as connected, even with the endpoint down, so N3's not-connected check never fires and the send fails at generation. With Auto-connect off a plain reload stays unconnected; the takeover's Connect press (E10) restores "Status check bypassed". Details in the 1.7 spec Notes (branch `fix/review-2026-11-27`)
- **Connection Manager** (`public/scripts/extensions/connection-manager/index.js`): commands `/profile` (select; `<None>` clears), `/profile-list`, `/profile-create <name>` (`createConnectionProfile(forceName)`: no popup, every field saved, the new profile selected), `/profile-update` (overwrites the selected profile from the current settings), `/profile-get`. **Delete and rename have no command:** the toolbar's trash runs `deleteConnectionProfile()` (`Popup.show.confirm`, then `profiles.splice`, `selectedProfile = null`, `saveSettingsDebounced()`, `CONNECTION_PROFILE_DELETED`); the pencil opens a popup with the name and the field checkboxes. Profiles live in `extension_settings.connectionManager` (SillyTavern's settings file). CC profiles store `api`, `preset`, `api-url`, `model`, `proxy`, `stop-strings`, `start-reply-with`, `reasoning-template`, `prompt-post-processing`, `secret-id`, `regex-preset`; TC profiles add `sysprompt`, `instruct`, `context`, `tokenizer` and their states
- **Test Message** (`openai.js` `testApiConnection`): Chat Completion only, sends "Hi" through `sendOpenAIRequest` (not exported), shows a toast and returns nothing. `generateRaw` (on `getContext()`) is SillyTavern's own raw generation for both APIs and returns the text or throws
- **Authorize** (`secrets.js` `authorizeOpenRouter`): stores a PKCE verifier, saves settings, then sets `location.href` to openrouter.ai; the return (`/callback/openrouter`) exchanges the code and calls `writeSecret` in whichever page loads it
- **Text Completion** (`textgen-settings.js`): `textgen_types`; `SERVER_INPUTS` maps the local types to their address fields

## Decisions (2026-11-28, user)

- Chat Completion and Text Completion both get setup in the app; OpenRouter and Custom are the ones the user uses (and tests)
- Auto-connect switch on this screen, on or off
- Connection profiles: create, select, save current settings, rename, delete; delete always confirms. Rename and delete repeat SillyTavern's own steps in the bridge (no command exists); no clicking through hidden popups
- Test Message yes (a user tap); Authorize no
- N3's snackbar gets API connections as its action
- Version: the next free `0.1.x` when it starts (`0.1.22` and `0.1.23` went to the latest-message fixes), after 1.8 (the Settings row) and 1.10
- **Extension E10** (the lease presses SillyTavern's Connect once after a takeover reload) stays through 1.0.0 and is revisited later; with the Auto-connect switch here it only matters when Auto-connect is off. The extension README now says what it does

## References

- @context/coding-standards.md
- @context/specs/phase1-8-settings-advanced-spec.md (Settings row, Advanced)
- @context/specs/phase1-9-personas-spec.md (`ConfirmDeleteDialog`, slash-command callbacks)
- @context/specs/session-lease-app-spec.md (A3, A7, D33)
- TravelingTavern-Extension `context/specs/ext-0.2-session-lease-spec.md` (E8, E10, E11)
- SillyTavern 1.19.1: `public/script.js` (`generateRaw`), `public/scripts/slash-commands.js`, `secrets.js`, `openai.js`, `textgen-settings.js`, `RossAscends-mods.js`, `extensions/connection-manager/index.js`, `src/endpoints/secrets.js`, `src/endpoints/backends/chat-completions.js`
