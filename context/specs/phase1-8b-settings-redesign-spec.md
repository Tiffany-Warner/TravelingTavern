# Phase 1.8b — Settings Tab Redesign

Status: **completed** (`0.1.26`), merged into `dev`. Built after 1.10 (Create a character), before 1.11 (API connections).
Version: `0.1.26` (versionCode 54).

## Overview

The Settings tab today is one long column of sections (Personas, Server, a protection card, Advanced, About). It reads as a form, not a settings screen. 1.8b turns it into a short list of large rows, like Android's own Settings: each row has an icon, a name and one status line, and opens its own full-screen page. A quiet footer holds the licenses, source link and version.

It also renames "Desktop protection" (the lease protects every device, not only computers) and adds **Uninstall** next to Install and Update (user, 2026-11-29).

Nothing new on the SillyTavern side except one more call to SillyTavern's own extension endpoint (Uninstall). No extension-repo change is needed (see Extension side).

## Requirements

### Settings list

S1. The tab shows the rows in three groups, in this order (decision 9). Each row: a 24dp icon, the name (`titleMedium`), one status line (`bodyMedium`, secondary color), at least 64dp tall, the whole row is the tap target. No cards, no dividers (`ui-guidelines.md` → Lists). *(Update 2026-11-30, fix `0.1.28`: was one list with no section headers, Personas, API connections, Server, Overwrite protection, Open full SillyTavern.)*

| Header | Rows |
|---|---|
| You | Personas |
| Connection | API connections, Server |
| SillyTavern | Overwrite protection, Open full SillyTavern |

Headers: `labelLarge`, `onSurfaceVariant` (no accent), 16dp start padding, 16dp above (none above the first), 8dp below, marked as headings (`semantics { heading() }`) so TalkBack can jump between groups. Never "Advanced" (say "full SillyTavern"). The footer (S4) is unchanged.

| Row | Icon (Material Symbols, vector drawable) | Status line | Opens |
|---|---|---|---|
| Personas | person | "Default: {name}" or "No default persona" | the 1.9 Personas screen (unchanged) |
| API connections | cable | "Connected · {model}" / "Not checked · {model}" / "Not connected" (1.11 spec) | 1.11's screen; **row added by 1.11** (S2) |
| Server | dns | the saved address (host and port), plus " · Login saved" when a username is saved | Connect (S3) |
| Overwrite protection (decision 2) | shield | see S7 | the protection page (S5) |
| Open full SillyTavern (decision 1) | tune | "Presets, extensions and everything else" | Advanced (unchanged; its screen title stays "Full SillyTavern") |

S2. **API connections row (decision 3):** not added in 1.8b. 1.11 adds it in the position above, with its status line. Reason: no placeholder rows (same rule as tabs), and 1.11's spec already owns the row. The list layout leaves the slot defined, so 1.11 adds one row and nothing moves.

S3. **Server row opens Connect directly (decision 4).** Connect already is the server page (saved address shown, login switch, the keep-password hints, decisions 3 and 9 of 1.8). No separate Server page in between. The old "Change server" row goes away.

S4. **Footer** under the list, small and quiet (`labelMedium`, secondary color, centered): "Open-source licenses" (→ the existing Licenses screen), "Source code" (→ the app's GitHub page in the browser, `ProjectLinks.APP_SOURCE_URL`), and the app version ("Version 0.1.26"). Links are text buttons at least 48dp tall. The About section goes away; its contents are all here.

### Protection page

S5. Full-screen page (bottom bar hidden, back arrow, title "Overwrite protection"). From top to bottom:
1. **Status** (`titleLarge`): one of S7's states, plus the extension version when installed ("Extension 0.2.0"), and the untested-SillyTavern line when it applies (as today)
2. **Explanation** (two short paragraphs, `bodyMedium`): "Only one device saves to SillyTavern at a time. When you switch, the other device shows Use here, so an old copy can't overwrite newer chats, personas or settings." / "This app has protection built in. Computers and other browsers need the TravelingTavern extension in SillyTavern. Install it once for your SillyTavern user."
3. **Actions** at the bottom (thumb reach), per S8

S6. The one-time install dialog after connecting (A8) is unchanged, apart from wording (S11).

S7. **Status** (row status line and page title), first match wins, except that "Off on this phone" wins even over "Not known yet": Continue without protection loads SillyTavern without the lease, so no `leaseInfo` ever comes (decision 7):

| Case | Row status line | Page status |
|---|---|---|
| Not known yet (no `leaseInfo` or bridge not ready) | Checking SillyTavern… | Checking SillyTavern… |
| This phone runs unprotected (Turn off protection or Continue without protection) | Off on this phone | Turn off protection: "Off on this phone. Turn it back on from the banner." Continue without protection (its banner has no button): "Off on this phone until the app restarts." (decision 5) |
| `extensionLeaseVersion` null | Not installed | Not installed |
| extension older than the app | Update available · extension {version} | Update available |
| extension newer than the app | Update TravelingTavern | Update TravelingTavern (the app is older than the extension) |
| same lease version | On · extension {version} | On |

`{version}` is `leaseInfo.extensionVersion` (already parsed, not shown today). If it is null, the version part is left out.

S8. **Actions** per case (filled button = the primary, at most one; others tonal or text):

| Case | Primary | Other |
|---|---|---|
| Checking, Off on this phone | none | none |
| Not installed | Install | none |
| Update available | Update | Uninstall (text button) |
| Update TravelingTavern | Get the update (app releases page) | Uninstall (text button) |
| On | none | Uninstall (text button) |

Install and Update keep A8's flow, dialogs and failure texts exactly (confirm, call, `clearCache(true)`, reload, "Reload SillyTavern on your computer…" reworded per S11).

### Uninstall

S9. **Uninstall flow:**
1. **Confirm every time** (dialog, no "don't ask again"): title "Uninstall the TravelingTavern extension?", text "Your other devices and browsers will no longer be protected: they can save over newer changes from this phone, and this phone over theirs. Your chats and settings are not touched. SillyTavern on this phone then reloads." Buttons: **Uninstall** (error color text button), Cancel
2. **Call** SillyTavern's own extension endpoint through the bridge, exactly like Install and Update (`bridge.js` command with SillyTavern's request headers, gated by the Kotlin pre-check and the page's lease, so the phone must hold the session): `POST /api/extensions/delete` `{ "extensionName": "TravelingTavern-Extension" }`, per user (no `global`)
3. **Answer:** `200` → uninstalled. `404` → not in this user's extensions folder (installed for all users, or already gone). `403` or anything else, or no answer within 30 s → failed
4. **After success:** `WebView.clearCache(true)` (never cookies or web storage, A2), reload the page; the page's new `leaseInfo` then reports no extension and the row says "Not installed". Message: "Extension uninstalled. Reload SillyTavern on your other devices to finish." Mark the one-time install dialog as shown, so it never comes back after a deliberate uninstall
5. **After `404`:** "The extension isn't installed for your user. If it was installed for all users, an admin can remove it in Manage extensions in full SillyTavern." *(Update 2026-11-30, 1.11: was "…in SillyTavern's Manage extensions (Advanced).")* No reload
6. **After a failure:** "Couldn't uninstall the extension. It may be partly removed. Finish in Manage extensions in full SillyTavern: delete TravelingTavern." *(Update 2026-11-30, 1.11: was "…in SillyTavern's Manage extensions (Advanced): …")* No reload

**Why the endpoint, not SillyTavern's `deleteExtension()`** (checked in SillyTavern 1.19.1, `public/scripts/extensions.js` and `src/endpoints/extensions.js`): `deleteExtension()` runs the extension's `delete` / `clean` hooks, posts to the same endpoint, then `saveSettings()` and `location.reload()`. It never checks the answer, so a `403` or `404` still shows "deleted" and reloads. The TravelingTavern extension's `manifest.json` declares no hooks, so calling the endpoint does everything `deleteExtension()` would, and the app gets a real answer. If the extension ever adds hooks, revisit (Notes). The server does the deletion with `fs.promises.rm` on the user's own extension folder; the app never deletes files itself.

**What happens to the session lease (no lockout):**

- **This phone keeps its protection.** The lease is bundled in the app and injected at document start (A2), so the phone runs it with or without the extension
- **The lease files stay.** `tt-session-lease.json` and `tt-session-release.json` are still used by the app's own lease, and deleting SillyTavern data is off limits anyway. The app never removes them
- **Open desktop tabs** keep the extension's code in memory until they reload. A parked tab still shows Use here, and Use here still works: it claims and reloads, and after the reload the tab has no extension and loads normally, unprotected. A tab holding the session goes on as holder until it reloads
- **The phone after a desktop Use here:** a parked tab that takes over after the uninstall writes the lease once, so the phone parks ("In use on another device") at its next write or return to the foreground. Use here on the phone works (the desktop no longer contests it). Never stuck, but one extra tap. Known limit
- **Persona re-read** comes back automatically (it runs while `leaseInfo` reports no extension)
- Uninstall is offered only while this phone holds the session; while parked, the scrim covers everything anyway

### Name

S10. Rename "Desktop protection" to **Overwrite protection** (decision 2). Options considered:

| Name | For | Against |
|---|---|---|
| **Overwrite protection** (chosen) | Says exactly what it stops; fits every device; matches the one-time dialog ("Keep your devices from overwriting each other") | Slightly technical |
| Data protection | The user's own phrase; plain | Reads like privacy (GDPR, encryption) |
| Chat protection | Plainest | Too narrow: it also guards personas, lorebooks and settings |
| Sync protection | Short | Wrong: nothing syncs (real-time sync is out of scope) |

S11. **Where the old name and computer-only wording change** (the label lives in one string, `protection_title`):

| Place | Change |
|---|---|
| `strings.xml` `protection_title` | the new name |
| `strings.xml` `protection_not_installed_detail`, `protection_prompt_text`, `protection_reload_computer` | "your computer" / "a tab on your computer" → "your other devices" / "other browsers" |
| Code names | `DesktopProtection`, `DesktopProtectionRow`, `DesktopProtectionRules` → neutral `Protection…` names (like `ui/session/protection/` and the `protection_*` strings), so a future rename is one string (same idea as 1.8 decision 2) |
| App `README.md` | the one "Desktop protection" mention |
| `session-lease-app-spec.md` A8, `phase1-8-settings-advanced-spec.md`, `fix-stale-page-overwrites-spec.md` | current text uses the new name; dated decisions keep the old one with "(Update: renamed …)", as done for Me → Settings |
| Extension repo | nothing: it never uses "Desktop protection" (its overlay says "Protection is off in this tab") |

### Tests

S12. Unit: status (S7) for each case incl. "Off on this phone" winning over the extension state and a null `extensionVersion`; actions (S8); uninstall answers (`200`, `404`, `403`, no answer, refused by the pre-check), `clearCache` + reload only on `200`, the prompt marked shown; uninstall body has no `global`.
S13. Compose UI (`SettingsContentTest`, new `ProtectionContentTest`): each row's text and status and its callback; footer links; each protection state's buttons; the uninstall dialog (confirm calls, Cancel doesn't).
S14. Manual, `leaseTest` build on the test install only: install → On · extension 0.2.0 → Uninstall (confirm) → reload → Not installed, the folder gone from the test install, the lease files still there; a desktop tab parked before the uninstall → Use here works and loads without the extension; the phone then parks and its Use here works; Install again → On; uninstall with the extension installed for all users → the `404` text; light and dark; TalkBack reads icon rows as one item.

### Status icons (fix `0.1.28`)

S15. **Status icon (decision 9):** the Overwrite protection and API connections rows end with an optional 20dp status icon (Material Icons Outlined, before the end padding). Each kind has its own shape, so color is never the only signal; red only for states the user has to fix. The icon has no content description (the status line already says the state; TalkBack reads the row as one item). No icon while the status is Checking or not reported yet; the other rows have none.

| Kind | Icon | Color |
|---|---|---|
| Ok | `check_circle` | `statusOk` (theme extended color): light `#2E7D32` (5.1:1 on `#FFFFFF`), dark `#81C784` (9.5:1 on `#0F0F0F`) |
| Off | `do_not_disturb_on` | `onSurfaceVariant` |
| Problem | `error` | `colorScheme.error` |

| Row | State | Kind |
|---|---|---|
| Overwrite protection | Installed | Ok |
| Overwrite protection | Update available (still protected; the line says an update is available) | Ok |
| Overwrite protection | Off on this phone (either cause) | Off |
| Overwrite protection | Not installed, App update needed | Problem |
| API connections | Connected | Ok |
| API connections | Not checked, Not connected (not a failure; the line says it) | Off |

Tests: unit tests for `protectionIcon` and `apiIcon` (every state, Checking → no icon); `SettingsContentTest`: the headers in order above their rows, as headings.

## Extension Side

No change needed. The uninstall is a SillyTavern endpoint call; the lease contract (E11) is untouched; `LEASE_VERSION` stays 1. If the open question on a `delete` hook (below) is answered yes, that is extension-repo work, done there and re-pinned, never inside the app's `extension/` submodule.

## Optional (not in scope; recommendation for each)

| Item | Recommendation |
|---|---|
| Turn protection back on button on the protection page (duplicates the banner) | No: the banner already has it |
| Uninstall also removes the lease files | No: the app's own lease uses them, and it would be deleting SillyTavern data |
| An extension `delete` hook that releases the lease before the folder goes | No for now: the known limit costs one tap, and it adds extension work and a re-pin |
| Icons for the footer links | No: quiet text is the point |

## Notes

- Fix `0.1.28` (emulator API 35, debug build, SillyTavern test install with extension 0.2.0, mock model): headers You / Connection / SillyTavern in order above their rows, no space above the first, light and dark. Protection On → green check. API connections: Connected → green check; the mock model stopped and Connect pressed → "Not checked · mock-model" (Custom has no Bypass, 1.11 decision 3) with the grey bar; mock back and Connect → green again. The accessibility tree has one clickable 64dp node per row and non-clickable header texts; the heading flag isn't in a uiautomator dump, so it rests on `SettingsContentTest`. Protection: the lease file truncated (backup first) → the damaged park → Turn off protection → "Off on this phone" with the grey bar (API connections then "Not connected", also grey, the mock being down); the file restored → Turn protection back on → Use here → "On · extension 0.2.0" with the green check. Not checked on the device (user, unit tests and previews cover it): Not installed / App update needed (Problem); TalkBack's spoken output
- Checked in SillyTavern 1.19.1: `POST /api/extensions/delete` takes `extensionName` (sanitized) and `global`; `global` without admin → `403`; missing folder → `404`; else `fs.promises.rm(path, { recursive: true })`, `200` with a text body. Client `deleteExtension()` ignores the answer (see S9)
- On Windows, `rm` can fail partway (a locked file); the folder may then be half there. SillyTavern skips an extension it can't load, and the app's own lease doesn't depend on it, so this can't lock anyone out; the failure text points to Manage extensions
- Slice 4 (device pass, emulator API 37, leaseTest build, SillyTavern 1.19.1 test install with extension 0.2.0): S14 done. Settings rows and statuses, light and dark; Back from every row's page (Personas, Connect, the protection page by system Back and by its back arrow, Full SillyTavern, Licenses) and from the browser after Source code. Uninstall: Cancel leaves the folder; confirm → `200`, "Extension uninstalled", reload, "Not installed" with Install, the folder gone, both lease files kept, no one-time dialog afterwards. A desktop page (headless Chrome) parked before the uninstall: Use here reloaded it without the extension, loading normally, unprotected; the phone then parked on its next foreground and its Use here worked. Install again → `200`, "On · extension 0.2.0". Extension moved to the all-users folder → Uninstall answered `404` with its text, no reload; moved back afterwards. TalkBack: the accessibility tree has one clickable 64dp node per row (icon without a description); TalkBack itself couldn't be driven over adb (its speech wasn't ready, and simulated taps activated rows), so its spoken output is unverified. All 142 Compose UI tests pass (two new Settings tests first failed on a duplicate "Checking SillyTavern…" text, a test bug, fixed)
- Slice 3: the page (`ui/session/protection/ProtectionScreen.kt`, route `protection`) shows the status (`titleLarge`), then in the secondary color the extension version ("Extension 0.2.0"), what the state means (the existing not installed / update available / app older detail lines) and the untested line; the two explanation paragraphs; the actions in the bottom bar (filled button full width, Uninstall a text button under it). The old Settings card (`ProtectionRow.kt`) became `ui/session/protection/components/ProtectionStatusSection.kt`. `ExtensionActions` takes an optional uninstall (the one-time dialog has none); `ExtensionDialog.Working` names its call (`ExtensionWork`) so uninstall shows "Uninstalling the extension…". The confirm's Uninstall is an error-colored text button, Cancel a plain one
- Slice 2: icons are Material Icons Outlined vector drawables (`ic_person_outline`, `ic_dns`, `ic_shield`, `ic_tune`; Apache 2.0, already covered by the licenses screen's Apache entry, "Material Icons"), copied from Android Studio's bundled icon set. The Personas row reads SillyTavern's persona list, which `bridge.js` posts on its own once SillyTavern is ready (no extra request).
- Slice 1: uninstall results are dialogs like install / update ("Extension uninstalled" + "Reload SillyTavern on your other devices to finish."; the `404` text with no title; "Couldn't uninstall" + the failure text). `protection_reload_computer` is now `protection_reload_other_devices`. The install / update failure texts now name no device: "Use Install extension in SillyTavern's Extensions panel with this address:" and "…update it in SillyTavern's Extensions panel (Manage extensions)." (decision 8)
- Known limit (slice 1): an uninstall that succeeds on the server but answers after 30 s shows the failure text and doesn't mark the one-time prompt shown, so the prompt can come back on a later load if it was never shown before
- Known limit (slice 3): the call runs in the page's ViewModel. The working dialog blocks Back, but it hides under the parked scrim; if another device takes over mid-uninstall and the page is left, SillyTavern still deletes the folder while the app skips marking the prompt shown and the cache-clearing reload (same effect as the late-answer limit)
- **(verified, slice 4, from the lease source, extension `v0.2.0`)** `leaseInfo` is still reported while protection is turned off: `installOff` reads SillyTavern's version and posts `leaseInfo` (again on `tt-extension-ready`). Under Continue without protection the app's lease isn't loaded, so only an installed extension's lease reports it. S7 doesn't depend on either (decision 7). Turned off in the page wasn't reached on the device (it is only offered in the rare unreadable / damaged park)

## Decisions

1. The Advanced row is labelled **Open full SillyTavern** on the list, not "Advanced": more obvious (user, 2026-11-29). Code names keep Advanced (`AdvancedScreen`, the route); renamed to FullSillyTavern (`FullSillyTavernScreen`, route `full-sillytavern`) in 0.1.37
2. "Desktop protection" is renamed **Overwrite protection**: the lease protects every device, not only computers (user, 2026-11-29). One string (`protection_title`); code names become neutral `Protection…`
3. 1.11 adds the API connections row, in the slot S1 defines; 1.8b ships no placeholder row (user, 2026-11-29)
4. The Server row opens Connect directly; no Server page in between (user, 2026-11-29)
5. "Off on this phone" page text splits by cause: Turn off protection → "… Turn it back on from the banner."; Continue without protection → "Off on this phone until the app restarts." (its "Not protected" banner has no button). Row status line the same for both (user, 2026-11-29)
6. The Personas row says "Checking SillyTavern…" until SillyTavern reports the persona list (user, 2026-11-29)
7. "Off on this phone" wins even over "Not known yet": without the extension, Continue without protection never gets a `leaseInfo`. With the extension installed it does (the extension's own lease reports it), and the status still says Off, matching the "Not protected" banner. Turned off in the page wins over Continue without protection, as the banners do (slice 1, reviewer)
8. The install and update failure texts say where to finish without naming a device ("in SillyTavern's Extensions panel") (user, 2026-11-29)
9. Settings groups and status icons (fix `0.1.28`): rows ordered by how often they're used (Personas, then the model, set-once rows lower, Open full SillyTavern last, like Android's own settings), under three headers (You, Connection, SillyTavern); the header says "SillyTavern", not "Advanced". Status icons: grey for off on purpose and not connected, red only for problems, a different shape per kind (user, 2026-11-30)

## References

- `context/specs/phase1-8-settings-advanced-spec.md`, `session-lease-app-spec.md` (A2, A3, A8), `phase1-11-api-connections-spec.md`, `ui-guidelines.md`
- SillyTavern 1.19.1: `src/endpoints/extensions.js` (`/delete`), `public/scripts/extensions.js` (`deleteExtension`, `onDeleteClick`, hooks)
