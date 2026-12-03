# TravelingTavern

Take your SillyTavern companions with you. TravelingTavern is a native Android app for your self-hosted [SillyTavern](https://github.com/SillyTavern/SillyTavern): a clean phone interface for your chats and characters, with companion features on the way — proactive messages, reminders, voice notes, selfies, and calls.

**SillyTavern keeps running on your own computer.** The app connects to it over your network. It never re-implements prompt building, never writes chat files, and never stores chats itself, so everything stays in sync with SillyTavern on your desktop.

> **Status: under construction.** Phase 1 (foundation and clean shell) is in progress. See [`context/project-schema.md`](context/project-schema.md) for the full roadmap.

## What It Does Today

- **Chats tab** — your recent conversations, one row per chat, newest first, with avatars and message previews. Long press a chat to hide it from the list (app only) or delete it in SillyTavern
- **Characters tab** — your character library as a portrait grid, with search
- **Lorebooks tab** — browse, create and delete lorebooks, and edit their entries
- **Story chat** — SillyTavern's chat as message cards over its background, without the desktop menus. Tap a message for SillyTavern's own actions (regenerate, continue, copy, edit, branch, hide, delete); a native input bar with Write for me; start a new chat or delete and restart from the ⋮ menu
- **Personas** — a "Chatting as {name}" chip under the message box shows who you're chatting as. Tap it to switch persona (the pick sticks to that chat), create, edit and delete personas, or set the default for new chats
- **Settings tab** — your personas, your server (change it without retyping a saved password), Overwrite protection (install, update or uninstall the TravelingTavern extension), the full SillyTavern UI for everything else (Open full SillyTavern), the app version and open-source licenses
- **Connect screen** — enter your server address and tap Connect

Protection against old copies overwriting your changes (with the TravelingTavern extension) is done. Coming next: creating a character and connecting to a model in the app, then the first full release. After that, Vibes (pick how a chat feels, like gentle or gritty), the character creator, voice notes and selfies, and the rest of the roadmap, with proactive messages and reminders as the final phase.

## How It Works

```
Your phone (TravelingTavern)  ──── network (e.g. Tailscale) ────  Your computer (SillyTavern)
  native screens + SillyTavern                                     characters, chats, prompts,
  in a built-in web view                                           extensions, your API keys
```

The app shows your real SillyTavern inside it and reads data like the character list straight from the page. Your characters, chats, settings and extensions all live in SillyTavern, exactly as on desktop.

## Before You Start

You need:

1. **SillyTavern running on your computer.** Tested with SillyTavern 1.19.0. The computer has to be on and SillyTavern running whenever you use the app.
2. **A way for your phone to reach SillyTavern by URL.** Any of these works — the app only needs an address:
    - **[Tailscale](https://tailscale.com/) (recommended)** — a free private network between your devices. Works at home and away, nothing exposed to the internet. → **[Tailscale setup guide](docs/tailscale-setup.md)**
    - **Same Wi-Fi only** — use your computer's local address (e.g. `http://192.168.1.50:8000`). Only works at home
    - **Your own setup** (reverse proxy, tunnel, etc.) — fine if you know how, but keep SillyTavern behind a login: it holds your API keys
3. **SillyTavern set to accept connections from your phone.** By default it only answers on the computer itself. Edit `config.yaml` in the SillyTavern folder (the [setup guide](docs/tailscale-setup.md#2-let-sillytavern-accept-connections) walks through it):
    - `listen: true`, plus a choice: **only your Tailscale devices** can connect (more locked down), or devices on the same Wi-Fi as your computer can too (simpler)
    - Add your phone to `whitelist` (and your computer too, if you open SillyTavern there through its Tailscale address), or turn the whitelist off and use SillyTavern's login instead
    - **Logins:** SillyTavern's basic login (`basicAuthMode`) is entered on the app's Connect screen. With SillyTavern's user accounts (`enableUserAccounts`), the app asks you to sign in once in full SillyTavern; character pictures may not load in the app's lists with accounts yet
4. **An Android phone running Android 12 or newer.**

## Install

There are no prebuilt releases yet, so build it yourself:

1. Install [Android Studio](https://developer.android.com/studio)
2. Clone this repo with `git clone --recurse-submodules https://github.com/Tiffany-Warner/TravelingTavern.git`, then open it in Android Studio.
   If you already cloned it without `--recurse-submodules`, run `git submodule update --init` in the repo folder.
3. Connect your phone (USB debugging on) and press **Run**, or build an APK with `./gradlew assembleDebug` (it lands in `app/build/outputs/apk/debug/`)

## First Launch

1. Open TravelingTavern. The **Connect** screen appears
2. Enter your SillyTavern address, e.g. `http://100.64.0.2:8000` (Tailscale) or `http://192.168.1.50:8000` (home Wi-Fi). A bare `host:port` works too
3. Tap **Connect**. If the server answers, the app saves it and opens your chats; if not, it tells you what went wrong and keeps what you typed
4. Tap a chat to keep chatting

**Can't connect?** Check that SillyTavern is running, the computer is awake, and (if you use Tailscale) Tailscale is connected on the phone. More in the [setup guide's troubleshooting](docs/tailscale-setup.md#troubleshooting).

## SillyTavern Extensions

Install these in SillyTavern on your computer. The app shows your own SillyTavern, so it can only use what's installed there.

### Needed for App Features

Without these the matching parts of the app are simply missing — the app isn't broken.

| Extension | Type | Needed for | When |
|---|---|---|---|
| TravelingTavern Extension | Extension (Extensions panel → Install extension; the app offers a one-tap install) | Protects changes made on your phone: stops a SillyTavern tab left open on your computer from saving an old copy of your settings, lorebooks, chats or characters over them. The app protects its own side without it | Strongly recommended |
| TravelingTavern-Bridge | Server plugin | Proactive messages and reminders (generated by SillyTavern on your computer), push notifications, media, card writes | From Phase 8 (final phase); some media and card features may need it earlier |

### Recommended for the Best Experience

Not required by the app, but it makes phone chatting much better. Install it from SillyTavern's Extensions panel (**Install extension** → paste the link).

| Extension | What it does | Why it helps on the phone |
|---|---|---|
| [Memory Books](https://github.com/aikohanasaki/SillyTavern-MemoryBooks) | Turns stretches of a chat into memory entries in a lorebook, so characters recall past events | Long companion chats keep their history without huge context. The memories live in lorebooks, which the Lorebooks tab lets you browse and edit. It works on SillyTavern's main chat, which is the app's only conversation |

## Build

```bash
./gradlew build                      # full project build
./gradlew assembleDebug              # build debug APK
./gradlew test                       # run unit tests
./gradlew connectedDebugAndroidTest  # run Compose UI tests on a connected emulator/device
./gradlew lint                       # run lint checks
```

## Stack

- Kotlin + Jetpack Compose (Material 3)
- Hilt, Jetpack Navigation Compose
- AndroidX WebKit (WebView + JS bridge)
- DataStore, Room, OkHttp, Coil, Kotlin Serialization

Min SDK 31 (Android 12), Target SDK 37.

## Project Docs

- [`docs/tailscale-setup.md`](docs/tailscale-setup.md) — connecting your phone to SillyTavern with Tailscale
- [`CLAUDE.md`](CLAUDE.md) — project overview and conventions
- [`context/project-schema.md`](context/project-schema.md) — roadmap and phases
- [`context/coding-standards.md`](context/coding-standards.md) — architecture and style rules

## License

Copyright (C) 2026 Tiffany Warner

Licensed under the GNU Affero General Public License v3.0 only (AGPL-3.0-only), the same license as SillyTavern. See [LICENSE](LICENSE).

Third-party parts keep their own licenses: the Inter font (SIL Open Font License 1.1, [`licenses/Inter-OFL.txt`](licenses/Inter-OFL.txt)), code ported from the Aegis wrapper (ISC, notice in `TavernWebChromeClient.kt`) and Material Icons (Apache 2.0).
