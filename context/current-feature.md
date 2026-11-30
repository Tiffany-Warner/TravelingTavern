# Current Feature

1.8b Settings redesign — `0.1.26` (branch `feature/settings-redesign`)

## Status

**In progress.** Spec: `context/specs/phase1-8b-settings-redesign-spec.md`. Four slices (plan OK'd by the user, 2026-11-29).

## Slices

1. [x] Rename and uninstall plumbing: `Protection…` code names, S11 wording, status model (S7, "Off on this phone" first, extension version), `uninstallExtension` in `bridge.js` / `BridgeClient` / `ExtensionRepository` (30 s; `200` reloads and marks the prompt shown), version `0.1.26`
2. [x] Settings list and footer: icon rows with status lines, Server opens Connect, footer (licenses, source code, version), `SettingsContentTest`
3. [x] Protection page: full-screen route, status, explanation, actions (S8), uninstall confirm and result dialogs, `ProtectionContentTest`
4. [ ] Device pass on the test install and emulator (S14), spec Notes for the **(verify)** item, history entry

## Decisions while building

1. "Off on this phone" page text splits: Turn off protection → "Off on this phone. Turn it back on from the banner."; Continue without protection (no button on its banner) → "Off on this phone until the app restarts." Row status "Off on this phone" for both (user, 2026-11-29)
2. Personas row says "Checking SillyTavern…" until SillyTavern reports the persona list (user, 2026-11-29)
3. "Off on this phone" wins even over Checking; turned off in the page wins over Continue without protection (spec decision 7, slice 1 reviewer)
4. Spec decision dates corrected to 2026-11-29; the user's first name in the 1.8b spec replaced with "the user" (user, 2026-11-29)
5. Install / update failure texts name no device: "in SillyTavern's Extensions panel" (user, 2026-11-29)
6. `ProtectionRow.kt` moved (not deleted) to `ui/protection/components/ProtectionStatusSection.kt` and became the page's status (slices 2–3)
7. Install / Update / Uninstall share `ExtensionActions`; uninstall is optional there so the one-time dialog never offers it (slice 3)

## History
