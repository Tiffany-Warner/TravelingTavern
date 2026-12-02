# Current Feature

Chore: folder reorganization and the full SillyTavern rename — `0.1.37` (branch `chore/folder-reorg`, merged) — **Completed**

## Status

**Completed (2026-12-01):** five commits merged into `dev`. Checked on the emulator against the test install; the Personas change in light and dark.

## Goal

Reorganize the app's folders so each feature has one home, and rename the "Advanced" screen to full SillyTavern in code. A pure refactor with no behavior change, except the Characters empty state (its own commit). `versionCode` 65.

- **ui/:** Characters splits into `ui/characters/list/` and `ui/characters/create/` (shared by Create and Edit). `ui/apimodels/` folds into `ui/apiconnections/models/`. Licenses moves to `ui/settings/licenses/` (Settings is its only entry point). Lease and Protection move to `ui/session/lease/` and `ui/session/protection/`. The shared WebView host moves to `ui/webview/`, and the delete dialogs and sheet to `ui/components/dialogs/`
- **Settings rule (owner, 2026-12-01):** a screen lives under `ui/settings/` only if Settings is its only entry point. Full SillyTavern (also opened from Chat's error state and API connections) and API connections (also opened from Chat's model banner) stay top-level. Protection goes to `ui/session/protection/` with its one-time prompt (owner, 2026-12-01)
- **Rename:** Advanced → FullSillyTavern for the screen, ViewModel, banner store and flag, route (`full-sillytavern`), DataStore key (`full_sillytavern_banner_seen`), callbacks (`onOpenFullSillyTavern`) and string keys (`full_sillytavern_*`). No other users before 1.0.0, so the owner's dismissed banner shows once more
- **data/:** `data/bridge/` keeps the page channel only. Lease code and `PersonaSyncSwitch` move to `data/session/`. Mappers move to `data/bridge/mappers/`, and `ReplyServiceController` moves to `data/service/` next to its implementation
- **domain/:** `usecase/` and `model/` get feature sub-folders. `PageState` and `PhotoCrop` stay at the top
- **Characters empty state (separate commit):** the text becomes "No characters yet." and its button "Create a character", which opens Create a character, instead of Open full SillyTavern. The now-unused callback is removed
- **Personas (separate commit):** the two lines of explanatory text above the list ("Who you are in your chats…" and the "Set a default…" hint) are removed, with their strings, the hint flag (`suggestDefault`) and its Compose tests (owner, 2026-12-01). The list gets 8dp of top padding so the first card doesn't touch the bar
- Doc paths in specs and context files follow the moves. History entries keep the old paths

## Known limits

- Nothing new. This is a refactor
- `BridgeClient` and `BridgeRepository` still depend on `data/session` (`project-schema.md` → Later)

## History

- **Chore: folder reorganization (`0.1.37`, completed 2026-12-01):** feature and per-screen folders in `ui/`, `data/` and `domain/`; session lease code in `session/` folders; Settings-only screens under `ui/settings/`. Advanced renamed to FullSillyTavern (route, DataStore key and string keys too, so the banner showed once more). The Characters empty state now says "No characters yet." with a Create a character button; Personas lost its two lines of explanatory text. Moves were scripted (package lines, FQNs, imports); a missed extension-function import showed up only in the build. Not verified: sending a chat message (real API) and the Characters empty state on a device (its Compose test compiles, not run). `versionCode` 65
