# TravelingTavern

An Android companion app for a self-hosted SillyTavern. The phone is a clean, native shell around the user's desktop SillyTavern (reached over Tailscale), plus native features a browser can't do well: notifications, reminders, voice notes, selfies, and calls.

SillyTavern is the brain. This app never re-implements prompt building, never writes chat files, and never stores chats itself.

## Context Files

Read the following at the start of every session:

- @docs/coding-standards.md
- @docs/ui-guidelines.md

The owner's working notes live in `context/`, which is local only (gitignored) and missing from a fresh clone. When present, also read:

- @context/ai-guidelines.md
- @context/current-feature.md
- @context/project-schema.md

## Commands

```bash
git submodule update --init  # if extension/ is empty; the build needs extension/session-lease.js
./gradlew build              # full project build — run before every commit
./gradlew assembleDebug      # build debug APK
./gradlew test               # run unit tests and, without an emulator, the Compose UI tests
./gradlew connectedDebugAndroidTest  # run Compose UI tests on a connected emulator/device
node --test "app/src/test/js/*.test.cjs"  # test the page scripts (Node 22 or newer, nothing to install)
./gradlew lint               # run lint checks
```

## Stack

- **Kotlin** with **Jetpack Compose** (Material 3)
- **Hilt** for dependency injection
- **Jetpack Navigation Compose** for navigation
- **AndroidX WebKit** (`androidx.webkit`) for the WebView and JS bridge
- **DataStore** (Preferences) for settings; **Tink** (with the Android Keystore) encrypts the server login
- **Room** for app-owned data only (added when a feature needs it)
- **OkHttp** for direct HTTP calls; **Coil** for images
- **Kotlin Serialization** for JSON (bridge messages, lease files, SillyTavern API requests)
- **Coroutines** and `StateFlow` for async work and UI state
- **JUnit 4**, **MockK** and `kotlinx-coroutines-test` for unit tests; Compose UI tests in `androidTest/`, which **Robolectric** also runs without an emulator
- AGP 9 with its built-in Kotlin, Java 17
- Min SDK 31 (Android 12), Target SDK 37, Compile SDK 37.2

## Versioning

Semantic versioning, pre-1.0 while the app is under construction. Both values live in `app/build.gradle.kts`.

- `versionName` = `0.<phase>.<increment>` — `0.1.x` during Phase 1. Bump the last number for each completed sub-feature or fix within a phase
- `versionCode` increments by 1 for every build that gets installed or shared; it never goes down
- `1.0.0` is reserved for when Phase 1 is complete and the app is usable day-to-day
- After `1.0.0` (user decision, 2026-11-29): each phase is a minor bump (lorebook linking, the first feature after `1.0.0`, is `1.1.0`; Memory Books = `1.2.0`; the character creator, together with starting Memory Books summaries and importing character cards = `1.3.0`; Continue in a new chat = `1.4.0`; the Scene panel = `1.5.0`; Appearance = `1.6.0`; Real time = `1.7.0`; Presets = `1.8.0`; voice notes = `1.9.0`; image generation = `1.10.0`; the gallery = `1.11.0`; visual novel mode, which starts with Chat display as a page = `1.12.0`; its second part, the Expressions page = `1.13.0`; its third part, the mode itself = `1.14.0`; its fourth part, emotions = `1.15.0`; the chat redesign = `1.16.0`; a chat's own background = `1.17.0`; Phase 2 Vibes takes a later number). `1.3.0` to `1.9.0` weren't released on their own: everything after `1.2.0` ships as `1.10.0` (user decision, 2026-12-26); fixes and sub-features bump the patch number; a major bump (`2.0.0`) is only for a change that breaks existing setups (for example a new minimum SillyTavern or extension version, or settings that don't carry over)

## Architecture

MVVM + Clean Architecture. Features are organized into three layers:

- `ui/` — Composables and ViewModels, organized by feature
- `domain/` — Use cases, repository interfaces, and domain models (pure Kotlin)
- `data/` — Repository implementations, DataStore, WebView/bridge plumbing, network, mappers

Hilt modules live in `di/`.

All navigation routes are defined in `ui/navigation/Routes.kt`.

Injected web assets (JS bridge script, clean-theme CSS) live in `app/src/main/assets/web/`; `session-lease.js` is copied there from the `extension/` submodule at build time (generated assets).

## Related Repos

- **[TravelingTavern-Extension](https://github.com/Tiffany-Warner/TravelingTavern-Extension)** — the session lease (one active SillyTavern page per user) for every SillyTavern page. Source of `session-lease.js`, which this app bundles through a git submodule at `extension/`, pinned to a release tag
- **TravelingTavern-Bridge** — SillyTavern server plugin on the desktop (push events, media, reminders, card writes). In Phase 8 it also drives a headless SillyTavern page that generates proactive messages and reminders in the main chat, running this repo's `bridge.js`

Changes needed on the desktop side go in that repo, not here.
