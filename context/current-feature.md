# Current Feature

1.11 API connections — `0.1.27` (branch `feature/api-connections`)

## Status

**Completed.** Merged into `dev`, branch `feature/api-connections` deleted. Spec: `context/specs/phase1-11-api-connections-spec.md`. Five slices (plan OK'd by the user, 2026-11-29).

## Slices

1. [x] Live-page checks and read side: every **(verify)** item checked on the test install and recorded in spec Notes; names in `st-selectors.js`; `apiConnection` state message (`bridge.js`, parser, `ApiConnectionRepository` read side); version `0.1.27`
2. [x] API connections page, setup and Connect: route and Settings row; API / source / type form (key, address, free-text model, "Set up in full SillyTavern"); secure key field and "Key saved"; `connectApi` (15 s wait, 20 s bound); status line incl. Not checked; inline errors; Discard changes; Auto-connect switch
3. [x] Model list and Test Message: `requestApiModels`, full-screen searchable list, exact `setModel`; `testMessage` (user tap only, answer never sent to Kotlin); disabled while generating
4. [x] Connection profiles: section (hidden without Connection Manager), profile sheet, ⋮ New / Save current settings / Rename / Delete (always confirmed), bridge steps for rename and delete
5. [x] Lease and Connect links, device pass: A7 banner "Couldn't connect." with API connections, N3 snackbar action, `session-lease-app-spec.md` A3 / A7; Verify on Device on the test install and emulator (live Connect / Test Message on Horde or a Custom endpoint, the user picks; no OpenRouter key on the test install); history entry

## Decisions while building

1. No OpenRouter key on the test install (deliberate): the live Connect and Test Message checks use Horde or a Custom endpoint (the user picks at slice 5); the "key never in logcat" check uses whichever key the user enters (user, 2026-11-29)
2. From the live page (slice 1): Text Generation WebUI and Generic have free-text model fields like Custom, so they get the free-text model (saved on Connect, `connectApi` step 3); only KoboldCpp and Hugging Face show the server's loaded model. llama.cpp has a model list (the spec had it as server-loaded)
3. Custom's key is optional (SillyTavern's `keyless`), and Custom has no Bypass checkbox: a failed check always shows "Not checked". Detected with SillyTavern's own `translate('Status check bypassed')`
4. "Set up in full SillyTavern" sources: Azure OpenAI, Vertex AI, Cloudflare Workers AI, Pollinations. SiliconFlow, MiniMax and Z.AI get the form and keep their saved endpoint
5. `apiConnection` uses `chatSource` / `textType` (`type` is the message's own field) and carries each source's / type's setup (key rule, saved key label, address, model kind), so the app needs no per-source table of its own
6. "Not checked" adds the hint "Use Test Message to check it works." (user, 2026-11-29)
7. Connect waits for SillyTavern's check to finish (its Connect button's loading class), not the first status change, which would report a stale status (slice 2)
8. A Connect refused by the session lease shows no inline error; the scrim explains (slice 2)
9. The status line is SillyTavern's current connection even while the form shows another selection (slice 2)
10. Known limit for the history entry: a page parked at load sends no `apiConnection`, so the Settings row stays "Checking SillyTavern…" and the page spins until Use here (as Personas); Back always works (slice 2 reviewer)
11. Model list: its own route and ViewModel; opens only once the list setup is the connected one; exact-value pick (slice 3)
12. Test Message shares a row with Connect; the cost line names Test Message; each waits for the other (slice 3)
13. A new inline error scrolls the form to the top (slice 3)
14. Test Message tests SillyTavern's current connection; a refused model pick shows no error (slice 3 reviewer)
15. Unsaved changes disable Test Message with "Connect first to test your changes." (user, after slice 3)
16. Profiles: select by id (exact name to `/profile`); picking drops the form's edits; refused actions close silently; one action at a time (slice 4)
17. Connect, Test Message, the model list and the form wait while a profile action runs; picking a profile clears a typed key (slice 4 reviewer)
18. New profile and Save current settings wait for unsaved changes, as Test Message; not connected, the line says "Connect first to use your changes." (user, slice 4)
19. Show / hide eye on the key field: only while something is typed, masked again after Connect, an emptied field and leaving view; never shows a saved key (user, before merge)
20. "full SillyTavern" instead of "Advanced" in every app text; "Set up {name} in full SillyTavern." gets an Open full SillyTavern button (user, before merge)
21. The Settings tab icon is the Material Symbols gear, outlined / filled (user, before merge)

## History

- **1.11 API connections (`0.1.27`):** a native API connections screen (Settings row): API / source / type form with a secure key field, Connect through SillyTavern's own code, the model list, Test Message (a user tap only), the Auto-connect switch and connection profiles (rename and delete repeat SillyTavern's own steps). The chat's A7 banner says "Couldn't connect." with API connections, and N3's snackbar gets that action
- Decisions: the status line is SillyTavern's current connection; unsaved changes disable Test Message, New and Save to profile ("Connect first…"); everything waits while a reply generates; profiles are picked by id (exact name to `/profile`). Custom has no Bypass, so a failed check shows "Not checked"
- Known limit: a page parked at load sends no `apiConnection`, so the Settings row stays "Checking SillyTavern…" and the screen spins until Use here; Back always works (decision 10)
- Gotchas: the mock ignores `max_tokens` (Test Message at 500 ms per token goes past the 20 s bound); the emulator keyboard mangles quick key bursts
- Not verified (spec Notes, Device pass; all but the parked Connect are on the 1.0.0 end-to-end list): server down mid-Connect, OpenRouter, a Text Completion local type, Connect with only a saved key, a Connect refused while parked, the desktop tab after Use here, the Pixel 8
