# Phase 1.11 — API Connections

Status: **done** (`0.1.27`, branch `feature/api-connections`; waiting for the merge into `dev`). Slices 1 (live-page checks, read side), 2 (the page, setup and Connect), 3 (model list, Test Message), 4 (connection profiles) and 5 (lease and Connect links, device pass) done.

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

- **Profile** row: the selected profile's name or "None"; tap → a sheet listing the profiles (single select, "None" first). Picking one applies it at once through SillyTavern (`/profile <name>`, only ever with the profile's exact name: `/profile` falls back to a fuzzy match), which also switches the preset, templates and key the profile saved. One line under the row: "A profile also switches its saved preset and templates."
- ⋮ next to the row (dropdown, `ui-guidelines.md` → Overflow menus):
  - **New profile** and **Save current settings** save SillyTavern's current connection, so both are disabled while the form has unsaved changes; the line under the buttons says "Connect first to test your changes." while connected, "Connect first to use your changes." while not (user, 2026-11-29, D18)
  - **New profile** → name dialog (pre-filled with SillyTavern's own suggestion "{api} {model} - {preset}", spaces collapsed, " (1)" added while taken; verified in source, Notes); Create disabled while empty or taken, or "<None>". `/profile-create <name>`: saves every field of the current connection (the app has no field checkboxes; SillyTavern's own popup ticks them all by default), and selects it
  - **Save current settings** (a profile selected) → `/profile-update`. No dialog: it overwrites the profile with the current settings, as SillyTavern's save button does. Snackbar "Saved to {name}"
  - **Rename** (a profile selected) → name dialog, same checks as New
  - **Delete** (a profile selected) → **always** the confirm dialog (`ConfirmDeleteDialog`, as 1.9): "Delete {name}?", "This deletes the profile in your SillyTavern. Your keys and presets stay." Delete / Cancel
- **Rename and delete have no SillyTavern command** (only its popups, which would open in the hidden page). After the app's own dialog, the bridge repeats exactly what SillyTavern's code does once its popup is confirmed (`connection-manager/index.js`, Notes): delete → remove the profile from `extension_settings.connectionManager.profiles`, clear `selectedProfile`, `saveSettingsDebounced()`, emit `CONNECTION_PROFILE_DELETED`, refresh SillyTavern's profile dropdown; rename → set `name`, save, emit `CONNECTION_PROFILE_UPDATED`, refresh the dropdown (and, as SillyTavern's edit popup, sanitize the name with its `DOMPurify` and refuse an empty or taken one). Delete also emits `CONNECTION_PROFILE_LOADED` `<None>` after the refresh, as SillyTavern's delete button does. No clicking through hidden popups (user decision 2026-11-28: the bridge acting here is accepted; it must not be flaky). Every name in `st-selectors.js`; the steps checked against SillyTavern's source on each SillyTavern update

### Manual setup

Below the profile section, under the heading "Connection".

- **API** dropdown: SillyTavern's APIs (Chat Completion, Text Completion, KoboldAI Classic, NovelAI, AI Horde), names from SillyTavern's own `#main_api` options (verified: Text Completion, Chat Completion, NovelAI, AI Horde, KoboldAI Classic). Chat Completion and Text Completion get the form below. The others show "Set up {API} in full SillyTavern." with an **Open full SillyTavern** text button, which opens the same screen as the Settings row (user, 2026-11-30)
- **Chat Completion Source** dropdown (Chat Completion): SillyTavern's source list. Every source whose setup is a key plus a model list gets the form: the key and model list SillyTavern uses for it come from its own maps (`onConnectButtonClick`'s key per source, `getModelOptions`' model select per source; Notes). **Custom (OpenAI-compatible)** also gets a server address and a free-text model name, and its key is optional (SillyTavern's `keyless`). Sources with other required setup (Azure OpenAI, Google Vertex AI, Cloudflare Workers AI's account ID, Pollinations' endpoint choice; verified, Notes) show "Set up {source} in full SillyTavern." with the same button SiliconFlow, MiniMax and Z.AI keep their saved endpoint / region (set in Advanced) and get the form
- **Text Completion Type** dropdown (Text Completion): SillyTavern's type list. Local servers (`SERVER_INPUTS`: Text Generation WebUI, KoboldCpp, llama.cpp, Ollama, TabbyAPI, vLLM, Aphrodite, Generic, Hugging Face) get a server address; online types (OpenRouter, Featherless, Mancer, TogetherAI, InfermaticAI, DreamGen) get a key; local types also take an optional key, except Ollama (no key field; verified, Notes)
- **API key**: a password field, never pre-filled. Under it: "Key saved" when SillyTavern has an active key for this source or type (`secret_state`, Notes), with the key's label, never its value or masked value. Empty field + a saved key → Connect uses the saved key. Typing a key adds it as the active key; SillyTavern keeps the old one in its key manager (Notes), so nothing is deleted
- **Server address**: pre-filled with SillyTavern's saved address for that type. Placeholder `http://192.0.2.1:5001` style (private-data rule)
- **Model**
  - From a list (most Chat Completion sources, Ollama, the online Text Completion types): row → a full-screen, searchable list of SillyTavern's model options (OpenRouter's has hundreds). Disabled until connected ("Connect to load models"). Tap a model → saved at once through SillyTavern, list closes
  - From a list also: vLLM, Aphrodite, TabbyAPI, llama.cpp (verified: their model controls are selects)
  - Free text (Custom, and Text Completion's Text Generation WebUI and Generic, whose model controls are text inputs): saved on Connect
  - Loaded by the server (KoboldCpp, Hugging Face: no model control): read-only, SillyTavern's status text (the loaded model's name, Notes)
- **Status line** above Connect: "Connected · {model}" / "Connecting…" / "Not connected"
  - SillyTavern skipped its check (status "Status check bypassed"): "Not checked · {model}" with the hint "Use Test Message to check it works." (user, 2026-11-29) That is Custom whenever its check fails (it has no Bypass checkbox), and OpenAI or Text Completion Generic / Text Generation WebUI with **Bypass status check** on. SillyTavern then counts as connected even when the server isn't running (Notes), so the app never shows a plain "Connected" for it. Detected by comparing the status with SillyTavern's own `translate('Status check bypassed')`, so any UI language matches (verified, Notes)
- **Auto-connect when SillyTavern starts** switch: SillyTavern's own setting ("Auto-connect to Last Server"), on or off, saved in SillyTavern
- **Connect**: the screen's one filled button, at the bottom above the keyboard. Enabled when the form is complete (key typed or saved where a key is required; address where one is required), no reply is generating and Test Message isn't running. While it runs: "Connecting…", fields read-only
- **Test Message**: a tonal button beside Connect, enabled while connected (or "Not checked"), no reply is generating, Connect isn't running and the form has no unsaved change (a typed key, or an API, source, type, address or model SillyTavern doesn't have yet). While there is one, it is disabled and a line says "Connect first to test your changes." (user, 2026-11-29). It tests SillyTavern's current connection, the one the status line names. One line under both buttons: "Test Message sends a short message to the model. Your provider may charge for it." Result as a snackbar: "The model answered." / "No answer from the model. Check the key, address and model." Never sent by the app on its own (generation rule)
- One line of secondary text at the bottom: "Presets, samplers, templates and prompts are in full SillyTavern."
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
  3. `model` given (a free-text model: Custom, Text Generation WebUI, Generic) → SillyTavern's model field set and its `input` event fired, as typing would
  4. API / source / type differ from SillyTavern's → `/api` callback with `quiet=true` (SillyTavern presses its own Connect when they change, Notes); otherwise press the API's Connect button (D33's `connectModel`, reused)
  5. Wait until SillyTavern's check has finished: its Connect button carries the `disabled` class from `startStatusLoading()` to `stopStatusLoading()`; done once it is idle for 300 ms after being busy, or never started within 2 s (SillyTavern returns before checking, e.g. no key saved), at most **15 s**; then `connected` / `notConnected` from its status. Not the first `ONLINE_STATUS_CHANGED`: Custom sets "Status check bypassed" before its check runs, and an already connected page fires no change at all, so the old status would answer (slice 2). Other outcomes: `keyFailed`, `failed` (an `/api-url` refusal or an exception), `unsupported` (not a source / type the app sets up), `noContext`
- **`setModel(requestId, value)`** → `apiResult { requestId, ok }`: checks `value` is one of the current model options exactly, then SillyTavern's `/model` callback with `quiet=true`. Never a fuzzy match (`/model` falls back to one, Notes)
- **`setAutoConnect(requestId, enabled)`** → `apiResult { requestId, ok }`: `#auto-connect-checkbox` set and its `input` event fired, as a click would (its handler sets `power_user.auto_connect` and saves settings; verified)
- **`testMessage(requestId)`** → `{ requestId, ok }`: SillyTavern's `generateRaw({ prompt: 'Hi', responseLength: 16 })` from `getContext()` (works for Chat and Text Completion; SillyTavern's own Test Message button only toasts and returns nothing). `ok` = a non-empty answer; the answer's text is not sent to Kotlin or logged. Runs through SillyTavern's generation endpoints (`/api/backends/chat-completions/generate`, `…/text-completions/generate`), which match the lease's generation paths, so its `busy` applies (E8; verified in source and live in slice 3: `busy` true during the test, cleared after the extension's 3 s wait for a chat save that never comes)
- **Profiles:** `selectProfile(requestId, id | null)` (the bridge looks up the exact name), `createProfile(requestId, name)`, `updateProfile(requestId)`, `renameProfile(requestId, id, name)`, `deleteProfile(requestId, id)` (only the selected profile) → `apiResult { requestId, ok }`; `requestProfileName(requestId)` → `apiResult { requestId, ok, name }` (SillyTavern's suggestion for New). `apiConnection` also carries `noneProfileName` (`<None>`), so the app's name check needs no copy of it
- **`apiConnection`** message (state): `api`, `chatSource`, `textType` (not `source` / `type`: `type` is the message's own field), `connected`, `bypassed`, `model`, `autoConnect`, `apis` (`#main_api`'s options: `id`, `name`, `setUp`, `form` `chat` / `text`, so the app never names SillyTavern's APIs itself), `chatSources` and `textTypes` (each option: `id`, `name`, `setUp`; when set up also `key` `required` / `optional` / `none`, `keyLabel` (the active key's label, '' unlabeled, null none saved), `hasAddress`, `address`, `modelKind` `list` / `text` / `server`, `model`), `profilesAvailable`, `profiles` (`id`, `name`), `selectedProfile`. Not sent before SillyTavern has an API (a page parked at load). Models only on request (`requestApiModels(requestId)` → `apiModels { requestId, ok, models: [{ id, name }] }`: the selected setup's select options, `ok` false when its model control isn't a select). Sent after `ready`, on `requestApiConnection`, and on `MAIN_API_CHANGED`, `CHATCOMPLETION_SOURCE_CHANGED`, `CHATCOMPLETION_MODEL_CHANGED`, `ONLINE_STATUS_CHANGED`, `SECRET_WRITTEN` / `_DELETED` / `_ROTATED` / `_EDITED`, `CONNECTION_PROFILE_LOADED` / `_CREATED` / `_UPDATED` / `_DELETED` and `SETTINGS_UPDATED` (after every settings save: Text Completion models, addresses, Auto-connect), debounced as `characters`
- All names (APIs, sources, types, secret keys, model selects, server inputs, `#auto-connect-checkbox`, slash commands, profile settings and events) in `st-selectors.js`

### Keys (security)

- The key goes from the native field straight into the `connectApi` call (JSON-encoded, `BridgeScript`), then the field is cleared. Not in `UiState` after the call, not in `SavedStateHandle` / `rememberSaveable`, not in DataStore, never logged (not even at DEBUG), never in a bridge message back
- The screen never shows a key's value or SillyTavern's masked value (with `allowKeysExposure` on, SillyTavern sends the whole key: Notes)
- The field uses the non-deprecated secure text field (review item (c): no `PasswordVisualTransformation`)
- **Show / hide (user, 2026-11-30):** an eye icon in the field, only while something is typed, shows or masks the typed text (`TextObfuscationMode`); TalkBack reads "Show key" / "Hide key". Masked by default, and masked again after every Connect attempt, when the field is emptied, when the screen leaves view (the model list, the app in the background) and when leaving the page. A saved key is never in the field, so it is never shown
- Keys are typed by the user. Claude never enters one, in code, tests or on the test install

### Not while a reply generates

Connect, Test Message, the model list, the Auto-connect switch and every profile action are disabled while `generating` is true (SillyTavern cancels its status check on an API change and would change the model under a running reply).

### Lease and Connect

- **App:** A7's `notConnected` banner keeps **Connect** (D33, a user tap). After a failed Connect, its second text "Connect to a model in SillyTavern's API Connections." is replaced by "Couldn't connect." with **API connections** (opens this screen)
- **N3** (`fix/review-2026-11-27`): the "Not connected to a model" snackbar gets the action **API connections** (navigation only, never a send; user decision 2026-11-28), shown long (`SnackbarDuration.Long`) so it goes away untapped (slice 5 reviewer)
- `session-lease-app-spec.md`: A3's known limit (no reconnect after Refresh / Turn off) and A7's "until 1.11" lines updated to point at the Auto-connect switch and this screen
- **Extension E10** (the automatic Connect press after a takeover): unchanged in 1.11 (Decisions)

### Out of scope

- OpenRouter's **Authorize** (sign-in) button (user decision 2026-11-28): SillyTavern sends its page to openrouter.ai, which in the app opens the phone's browser; the return lands in a second SillyTavern page there, which the lease parks, so the key never saves. Paste a key instead
- APIs and sources with other setup (Horde, NovelAI, KoboldAI Classic, Azure, Vertex AI and the like): Advanced
- The profile field checkboxes (the app saves every field), reverse proxies, prompt post-processing, the key manager (several keys per source), credit balances, Bypass status check itself (a setting in Advanced)
- Presets, samplers, prompts, instruct and context templates

## Tests

**Unit**

- `ApiConnectionsViewModel`: Connect enabled only with a complete form and not while generating; outcome → status / inline error; key field cleared after every attempt (success, failure, timeout); key never in `UiState` after Connect; discard dialog only with changes; model list disabled until connected; a model tap calls `setModel`; Test Message enabled only while connected or bypassed and not generating, result snackbar; "Not checked" when `bypassed`; the form per API / source / type (key, address, model kind, "Set up in full SillyTavern")
- Profiles: section hidden when unavailable; New / Rename name checks (empty, taken, "<None>"); Delete always goes through the dialog; Save current settings and Delete only with a profile selected
- `ApiConnectionRepositoryImpl`: request-ID matching, timeouts → failure, pre-check refusal → no call
- Parser: `apiConnection`, `apiConnectResult` (each outcome), the `{ requestId, ok }` results (ok, failed, missing and unknown fields)
- `BridgeScriptTest`: a key with quotes, backslashes, newlines, U+2028/2029 encodes safely

**Compose UI** (`ApiConnectionsContent`): each status (incl. Not checked), keyed vs address forms, "Key saved" line, "Set up in full SillyTavern", Connect / Test Message enabled and disabled, each inline error, profile section shown / hidden, delete dialog, discard dialog.

## Verify on Device

On the **test install** only; any real key is added by the user:

- Custom (OpenAI-compatible) against the mock model: address, model name, Connect → connected; Test Message → "The model answered."; the desktop tab, after Use here, shows the same source, address and model in SillyTavern's own API Connections
- OpenRouter (the user enters the key): key saved ("Key saved" with its label), model list loads and searches, pick a model → SillyTavern's own select shows it; a wrong key → the inline error, the previous key still in SillyTavern's key manager
- One Text Completion local type (e.g. KoboldCpp or llama.cpp, if the user runs one): address, Connect, the loaded model's name shown
- Connect with an empty key field and a saved key works; the key never appears in logcat (search for a fragment of it)
- Profiles: create, select another, save current settings, rename, delete (dialog every time); the desktop's Connection Manager matches after Use here; Connection Manager disabled → the section is gone, the rest works
- Switch from an API the app doesn't set up (e.g. Horde) to a supported one and back in Advanced: the old settings are still there
- Auto-connect on → takeover reload → connected without any press; off → A7 banner, Connect, then a failed Connect shows API connections
- Custom with the endpoint stopped (SillyTavern counts it as bypassed): "Not checked", never "Connected"; Test Message → the failure snackbar
- Disabled while a reply generates; parked → refused with the scrim
- Server down mid-Connect → error within the bound, screen usable (unverified in slice 5: moved to the final end-to-end test before 1.0.0, project-schema.md, with the other items under Device pass → Not verified)

## Notes

Phase 2 Vibes builds on these connection profiles (see project-schema.md Phase 2).

### Investigation (2026-11-29, SillyTavern 1.19.1 source; live page: see Live page below)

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

### Live page (2026-11-29, slice 1: SillyTavern 1.19.1 test install over `chrome://inspect`, plus source)

- **APIs** (`#main_api`): `textgenerationwebui` Text Completion, `openai` Chat Completion, `novel` NovelAI, `koboldhorde` AI Horde, `kobold` KoboldAI Classic
- **Chat Completion sources** (`#chat_completion_source`, 25): every source in `onConnectButtonClick`'s key map has a `SECRET_KEYS` member and a `getModelOptions` control, all found in the page. Custom is `keyless` (key optional). Extra required setup: Azure OpenAI (base URL, deployment, version), Vertex AI (auth mode, project, region, service account), Cloudflare Workers AI (account ID), Pollinations (its endpoint choice decides whether a key is needed). SiliconFlow, MiniMax and Z.AI only add an endpoint / region select with a saved default. CometAPI is in the maps but not in the dropdown, so it never shows
- **Text Completion types** (`#textgen_type`, 15): the Connect button writes any typed key for 14 types (`textgen-settings.js`); Ollama has no key field. `SERVER_INPUTS` (address): Text Generation WebUI, vLLM, Aphrodite, TabbyAPI, KoboldCpp, llama.cpp, Ollama, Hugging Face, Generic. Model controls: selects for vLLM, Aphrodite, TabbyAPI, llama.cpp, Ollama and the online types; text inputs for Text Generation WebUI and Generic; none for KoboldCpp and Hugging Face
- **Bypass:** Custom has no Bypass status check box: `getStatusOpen` sets "Status check bypassed" first and keeps it when the check fails (`canBypass` is always true for Custom), "Valid" when it succeeds. OpenAI has the box (`bypass_status_check`); Text Completion has it for Generic and Text Generation WebUI and then skips the check. The status is translated (`t`), so the bridge compares it with `translate('Status check bypassed')` from `i18n.js`; matched live (Custom, mock endpoint down)
- **Auto-connect:** `#auto-connect-checkbox`; its `input` handler (`power-user.js`) sets `power_user.auto_connect` and calls `saveSettingsDebounced()`. Off on the test install
- **Keys:** `secret_state` entries carry `id`, `value` (masked), `label`, `active`; the bridge reads only `active` and `label`. The key manager also emits `SECRET_ROTATED` and `SECRET_EDITED`
- **Settings:** `getContext().chatCompletionSettings` (`chat_completion_source`, `custom_url`, `custom_model`, `bypass_status_check`) and `textCompletionSettings` (`type`, `server_urls`) are SillyTavern's live objects; `getContext().getChatCompletionModel()` names the selected Chat Completion model
- **Profiles:** `extensionSettings.connectionManager` = `{ selectedProfile, profiles }`; a profile has `id`, `name`, `mode` and the saved settings. The `/profile` command is registered only while Connection Manager is enabled, so the bridge uses it to tell whether profiles are available. `/profile-create <name>` sanitizes the name (DOMPurify) and refuses an empty, taken or `<None>` name with a toast and `''`. The suggestion is built in `createConnectionProfile` from `readProfileFromCommands` (`api`, `model`, `preset`); slice 4 decides how the bridge gets those values without the popup
- **Parked page:** a page parked at load hasn't read SillyTavern's settings (`mainApi` undefined, default values in the selects), so the bridge sends nothing until it has an API

### Connect (2026-11-29, slice 2: 1.19.1 source and the live test install)

- **Check in progress** (source, `script.js`): `startStatusLoading()` adds `disabled` to every `.api_button` (the Connect buttons have that class, checked live) and `resultCheckStatus()` → `stopStatusLoading()` removes it when the check ends. Chat Completion's `onConnectButtonClick` returns before `startStatusLoading()` when no key is saved for a keyed source (`openai.js`), hence the 2 s "never started" limit. Live: Connect on Custom with the mock model running went bypassed → Valid and answered `connected`; with an unreachable address it answered `connected` with the status still bypassed ("Not checked")
- **`CONNECT_API_MAP`** (live, `getContext()`): every source and type in `st-selectors.js` has an entry; Text Completion's OpenRouter is `openrouter-text` (Chat Completion's is `openrouter`), so the bridge looks entries up by `selected` plus `source` / `type`, never by name
- **Address before the switch** (source): `/api-url` with `api=custom` and `connect=false` only warns when it would auto-connect to a source that isn't selected, then sets `#custom_api_url_text`; for a Text Completion type it sets that type's `SERVER_INPUTS` field. Both fields' `input` handlers save whatever source or type is selected (`oai_settings.custom_url`, `textgenerationwebui_settings.server_urls[type]`), so writing the address before `/api` switches is safe. Live: a new Custom address reached SillyTavern's settings
- **Typed model before the switch** (source): `#custom_model_id`'s `input` handler sets `oai_settings.custom_model`, and the Text Completion model inputs (`custom_model_textgenerationwebui`, `generic_model_textgenerationwebui`) save through the delegated `#<setting>_textgenerationwebui` handler, both whatever is selected
- **Known limit:** a page parked at load never sends `apiConnection`, so the Settings row stays "Checking SillyTavern…" and the page shows its spinner until Use here (as the Personas row); Back always works

### Model list and Test Message (2026-11-29, slice 3: the live test install with the mock model)

- **Model list:** a Text Completion vLLM connection to the mock loaded `vllm_model` with its one model; the list showed it marked current, and a tap picked it through `/model` (`apiResult ok`) and closed. `setModel` refused `mock` and `MOCK-MODEL` (SillyTavern's `/model` alone takes the first case-insensitively and would fuzzy-match the second), accepted `mock-model`
- **Test Message:** `generateRaw` against the mock answered; the snackbar said "The model answered.". The lease's `busy` went true during it and false after the extension's 3 s wait for a chat save (a raw generation saves no chat). The answer text never reached logcat (895 lines searched)
- **Gotcha (testing):** `adb shell input text` with the emulator's keyboard dropped zeros and colons in URLs; values for live checks were set through SillyTavern's own `/api-url` instead, and the test install was restored to its snapshot afterwards

### Profiles (2026-11-29, slice 4: 1.19.1 source and the live test install, Connection Manager enabled, no profiles before or after)

- **New:** the name dialog filled with SillyTavern's suggestion (`custom mock-model - Default`); Create made the profile through `/profile-create` with every field (mode `cc`, api, model and the rest), selected it, and SillyTavern's dropdown showed it selected
- **Rename:** an empty field showed "Enter a name."; Save renamed it in the page, the dropdown and the server's settings file (`/api/settings/get`), so `saveSettingsDebounced` ran
- **Save current settings:** snackbar "Saved to Renamed". **Sheet:** None cleared the selection (`selectedProfile` `''`); picking the profile again applied it; the connection status stayed as before
- **Delete:** the dialog named the profile; Cancel kept it; Delete removed it from the page and the server's settings, selection `null` (as SillyTavern's own button), the app back to None
- **Known gap:** the app checks a name as typed, the bridge after SillyTavern's `DOMPurify` (as its popup). A name that only collides once sanitized (e.g. with markup) ends as "Couldn't update the profile." rather than the dialog's own hint. Accepted
- **Gotcha (testing):** `adb shell input keyevent KEYCODE_DEL` before the field has focus does nothing, and the emulator keyboard mangles quick key bursts; one keyevent per call, then `input text` with plain letters

### Device pass (2026-11-29 and 30, slice 5: emulator, test install 1.19.1, Custom against the mock model)

- **Custom:** address and model, Connect → "Connected · mock-model"; Test Message → "The model answered."; the answer text never reached logcat
- **Key never in logcat:** the user typed a made-up key and tapped Connect; "Key saved" showed, the field cleared, and a fragment of the key matched nothing in logcat in any case (the whole log since the emulator booted). The dummy keys were then deleted from the test install's key manager
- **Not while a reply generates:** with a mock reply running (sent from the chat by a tap), Connect, Test Message, the Profile row and its ⋮ and the Auto-connect switch were disabled, Back enabled; all came back when the reply ended
- **Horde:** "Set up AI Horde in Advanced." (the wording then, now "…in full SillyTavern."); switching back left Custom's address and model as they were
- **N3:** the "Not connected to a model" snackbar's API connections opened this screen, with no send
- **A7:** after a takeover (the emulator's Chrome claimed the session, then Use here in the app) with Auto-connect off, the banner showed; a Connect against the stopped mock gave "Couldn't connect." with API connections, which opened this screen. With Auto-connect on, the takeover reload came back connected with no press from the lease
- **Mock stopped:** "Not checked" with the hint, never "Connected"; Test Message → "No answer from the model. Check the key, address and model."
- **Connection Manager disabled** (SillyTavern's own `disableExtension`, then `enableExtension`): the Profile section was gone, the rest of the screen worked
- **Not verified:** server down mid-Connect (final end-to-end test); OpenRouter (no key on the test install, decision 1); a Text Completion local type with a loaded model; Connect with an empty key field and a saved key; a Connect refused while parked (unit-tested only); the desktop tab after Use here showing the same source, address and model, and the same profiles in its Connection Manager (slice 4 checked the server's saved settings, which the desktop loads, not a desktop tab); the Pixel 8
- **Gotcha (testing):** the mock ignores `max_tokens`, so at its default 500 ms per token a Test Message takes about 22 s, past the 20 s bound, and ends as "No answer". Run it at 50 ms for Test Message; a chat reply at 300 ms lasts long enough (about 13 s) to open this screen while it runs

## Decisions (2026-11-28, user)

- Chat Completion and Text Completion both get setup in the app; OpenRouter and Custom are the ones the user uses (and tests)
- Auto-connect switch on this screen, on or off
- Connection profiles: create, select, save current settings, rename, delete; delete always confirms. Rename and delete repeat SillyTavern's own steps in the bridge (no command exists); no clicking through hidden popups
- Test Message yes (a user tap); Authorize no
- N3's snackbar gets API connections as its action
- Version: the next free `0.1.x` when it starts (`0.1.22` and `0.1.23` went to the latest-message fixes), after 1.8 (the Settings row) and 1.10
- **Extension E10** (the lease presses SillyTavern's Connect once after a takeover reload) stays through 1.0.0 and is revisited later; with the Auto-connect switch here it only matters when Auto-connect is off. The extension README now says what it does

## Decisions while building

1. No OpenRouter key on the test install: live Connect and Test Message checks use Horde or a Custom endpoint, picked at slice 5; the "key never in logcat" check uses whichever key the user enters (user, 2026-11-29)
2. Text Generation WebUI and Generic get the free-text model, as Custom does (their model controls are text inputs). Only KoboldCpp and Hugging Face show the server's loaded model; llama.cpp has a list (slice 1, live page)
3. Custom's key is optional (`keyless`). Custom has no Bypass checkbox, so a failed check shows "Not checked"; detected with SillyTavern's own `translate('Status check bypassed')` (slice 1)
4. "Set up in full SillyTavern": Azure OpenAI, Vertex AI, Cloudflare Workers AI, Pollinations. SiliconFlow, MiniMax and Z.AI get the form and keep their saved endpoint (slice 1)
5. `apiConnection` sends `chatSource` / `textType` (`type` is the message's own field) and each option's setup, so the app keeps no per-source table (slice 1)
6. "Not checked" shows the hint "Use Test Message to check it works." (user, 2026-11-29)
7. Connect waits for SillyTavern's check to finish (its Connect button's loading class), not for the first status change (slice 2, Bridge step 5)
8. A Connect the session lease refuses shows no inline error: the parked scrim already says why (slice 2)
9. The status line is SillyTavern's current connection, even while the form shows another API, source or type; the model row says "Connect to load models" / "Connect to see the loaded model" until that setup is the connected one (slice 2)
10. The model list is its own full-screen route (`api-connections/models`) with its own ViewModel; the list row opens it only once that setup is the connected one. A failed pick stays on the list with "Couldn't change the model. Try again." (slice 3)
11. Test Message and Connect share one row (tonal, filled) under the status line; the line under both reads "Test Message sends a short message to the model. Your provider may charge for it." so it names the button it is about. Test Message also waits while Connect runs, and Connect while Test Message runs. Test Message tests SillyTavern's current connection, the one the status line names (slice 3)
12. A new inline error scrolls the form back to the top, so the banner is never out of view (slice 3)
13. A model pick the session lease refuses shows no error on the list, as Connect (decision 8): the scrim explains (slice 3 reviewer)
14. While the form has unsaved changes, Test Message is disabled and "Connect first to test your changes." shows under the buttons (user, 2026-11-29, after slice 3)
15. `selectProfile` takes the profile's id and the bridge passes its exact name to `/profile`, so a fuzzy match can never apply another profile (slice 4)
16. Picking a profile drops the form's unsaved edits: the form follows what SillyTavern applied. A profile action the lease refuses closes its dialog without an error (as decision 8); a failed one shows "Couldn't update the profile." (slice 4)
17. The profile row, its sheet, ⋮ and the delete dialog's Delete button (never its Cancel: the dialog can always be closed) wait while a reply generates, Connect or Test Message runs, or another profile action runs; Connect, Test Message, the model list and the form's fields wait for a running profile action. Picking a profile clears a typed key, so it can never be saved to the applied profile's source (slice 4, reviewer)
18. New profile and Save current settings are disabled while the form has unsaved changes (they would save SillyTavern's older settings); the "Connect first…" line also shows when profiles are available, connected or not: "…to test your changes." while connected, "…to use your changes." while not (user, 2026-11-29). Rename and Delete stay available (user, 2026-11-29, slice 4 reviewer question)
19. The user-facing name of the full SillyTavern page is "full SillyTavern", never "Advanced" (no screen or row is called Advanced any more): "Set up {name} in full SillyTavern." gets an **Open full SillyTavern** button to the same screen as the Settings row; the other app texts that said "in Advanced" changed with it (user, 2026-11-30, before merge)
20. The Settings tab's bottom-bar icon is the Material Symbols gear ("settings": outlined when unselected, filled when selected), replacing the person icon left from "Me" (user, 2026-11-30, before merge)

## References

- @context/coding-standards.md
- @context/specs/phase1-8-settings-advanced-spec.md (Settings row, Advanced)
- @context/specs/phase1-9-personas-spec.md (`ConfirmDeleteDialog`, slash-command callbacks)
- @context/specs/session-lease-app-spec.md (A3, A7, D33)
- TravelingTavern-Extension `context/specs/ext-0.2-session-lease-spec.md` (E8, E10, E11)
- SillyTavern 1.19.1: `public/script.js` (`generateRaw`), `public/scripts/slash-commands.js`, `secrets.js`, `openai.js`, `textgen-settings.js`, `RossAscends-mods.js`, `extensions/connection-manager/index.js`, `src/endpoints/secrets.js`, `src/endpoints/backends/chat-completions.js`
