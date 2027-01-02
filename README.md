<div align="center">

<img src="docs/brand/travelingtavern_logo_wine.svg" alt="TravelingTavern logo" width="120">

# TravelingTavern

**Take your SillyTavern companions with you.**

A native Android app for your self-hosted [SillyTavern](https://github.com/SillyTavern/SillyTavern): a clean phone interface for your chats, characters and lorebooks.

[![Latest release](https://img.shields.io/github/v/release/Tiffany-Warner/TravelingTavern?label=release)](https://github.com/Tiffany-Warner/TravelingTavern/releases/latest)
[![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)](#-what-you-need)
[![SillyTavern 1.19 and 1.20.1](https://img.shields.io/badge/SillyTavern-1.19%20and%201.20.1-8A2BE2)](https://github.com/SillyTavern/SillyTavern)
[![License: AGPL-3.0-only](https://img.shields.io/badge/license-AGPL--3.0--only-blue)](LICENSE)

**[📥 Download](https://github.com/Tiffany-Warner/TravelingTavern/releases/latest)** · **[🚀 Get started](#-getting-started)** · **[🐛 Report a bug](https://github.com/Tiffany-Warner/TravelingTavern/issues)**

</div>

<table align="center">
  <tr>
    <td align="center" width="33%">
      <img src="docs/media/chats.gif" alt="Chats tab and opening a chat" width="220"><br>
      <b>Chat on the go</b><br>
      Pick up a recent chat and keep talking
    </td>
    <td align="center" width="33%">
      <img src="docs/media/selfie.gif" alt="Getting a selfie from a character" width="220"><br>
      <b>Get a selfie</b><br>
      Your character sends a picture that fits the moment
    </td>
    <td align="center" width="33%">
      <img src="docs/media/voice-note.gif" alt="Sending a voice note and getting one back" width="220"><br>
      <b>Send a voice note</b><br>
      Tap the microphone and talk. They can answer with one too
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="docs/media/lorebooks.gif" alt="Importing a lorebook and opening an entry" width="220"><br>
      <b>Bring your lorebooks</b><br>
      Import one from a file, or make your own, and edit entries
    </td>
    <td align="center" width="33%">
      <img src="docs/media/create-character.gif" alt="Creating a character with Draft with AI" width="220"><br>
      <b>Create a character</b><br>
      Start from one idea and let your AI draft the rest
    </td>
    <td align="center" width="33%">
      <img src="docs/media/full-sillytavern.gif" alt="Opening full SillyTavern from Settings" width="220"><br>
      <b>Full SillyTavern, one tap away</b><br>
      Every SillyTavern menu and setting, right in the app
    </td>
  </tr>
</table>

## 📖 Contents

- [💬 Why TravelingTavern?](#-why-travelingtavern)
- [✨ Features](#-features)
- [🔌 How it works](#-how-it-works)
- [🚀 Getting started](#-getting-started)
  - [What you need](#-what-you-need)
  - [Install](#-install)
  - [First launch](#-first-launch)
- [🧩 SillyTavern extensions](#-sillytavern-extensions)
- [🐛 Bugs and ideas](#-bugs-and-ideas)
- [🔧 For developers](#-for-developers)
- [📄 License](#-license)

## 💬 Why TravelingTavern?

TravelingTavern is just my personal project. I much prefer to use my phone, and when I looked on GitHub for a mobile app for SillyTavern, I couldn't find one with all the features I really wanted. So I decided to make my own, and I figured I would share it in case someone else wanted something similar.

That being said, there is only ONE tester for this app right now, and that is yours truly. I'm doing my best to hammer out the bugs, but I'm sure a few will slip past. I'm pretty new to SillyTavern and haven't even explored half of what it can do.

Enough about me. Let's talk about what TravelingTavern does and what's still planned!

## ✨ Features

✅ in the app now · 🔜 planned, roughly in this order

| | Feature | What it does |
|:-:|---|---|
| ✅ | **Chats** | Your recent conversations, newest first, with avatars and previews. Long press to give a chat a name or hide it (both only in the app), or to delete it, and its lorebook too if you like (only when nothing else uses it) |
| ✅ | **Chat** | Message cards over the chat's background. Regenerate, Continue and swipes under the latest message; tap any message to copy, edit, branch, hide or delete. The wand in the message box writes a message as you. Coming back to the app leaves you where you were reading. Pick the text size, or a background picture for each character, in **⋮ → Chat display** |
| ✅ | **Visual novel mode** | Tap the smiley in a chat, and the character's picture fills the screen behind it. Add pictures for their emotions in **Edit character → ⋮ → Expressions**, one by one or from a ZIP file, and their expression changes with the mood of each reply. SillyTavern works out the mood on your computer, so it costs nothing (the first time, it downloads about 70 MB). Pick how it looks in **⋮ → Chat display** |
| ✅ | **Characters** | Your library as a portrait grid, with search. Tap **+** to create or import a character; long press to edit or delete one |
| ✅ | **Character creator** | Every part of a character on one form, with token estimates and Draft with AI. Or import a character card |
| ✅ | **Personas** | Tap the chip with your persona's name under the message box to switch persona for that chat, or create, edit and delete personas |
| ✅ | **Lorebooks** | Search, filter, create, import, clear and delete lorebooks, edit their entries, and tie a lorebook to a character or a chat |
| ✅ | **Memory Books** | Make, review and edit memories, sum up several of them in one shorter entry, and set up how they're made. Needs the [Memory Books extension](#recommended) |
| ✅ | **Continue in a new chat** | Start a fresh chat with a first message you write, or one of their greetings. The character keeps the memories from the old one, which stays as it is. The memories need the [Memory Books extension](#recommended) |
| ✅ | **Real time** | Characters who know the real day and time, in the city where they live, and how long you've been away: **Chat → ⋮ → Real time**, one switch per character. You can edit what they do with it |
| ✅ | **Scene** | Tap **Scene** under a chat. **Mind read** shows what the character is secretly thinking, **Stir things up** makes something unexpected happen, and **Their side** retells the last scene the way the character saw it. You can edit all three prompts |
| ✅ | **Voice notes** | Tap the microphone next to the message box to send one, and listen to it before you send it. Set up character voices in **Settings → Voice** and get one back with **Scene → Voice note**, or turn on **Auto voice notes** in the chat's ⋮ menu and they answer yours with one. Works free with your phone's own voices and speech recognition (which may use the internet), free with Kokoro on your computer, or with a service like ElevenLabs. The chat AI only gets the text, never your recording. If you pick a voice service to turn your recordings into text, that service gets them |
| ✅ | **Voices that act** | Voice notes are tuned for ElevenLabs' Eleven v4 model. Your chat AI adds directions that fit the scene, like [softly], [teasing] or [laughs], and the voice acts them out. You hear them, but they stay out of the chat, unless you turn on **Show added emotions** in **Settings → Voice**. Choose ElevenLabs with **Most natural** to get this. Some OpenRouter voices can do it too; phone voices, Kokoro and the rest just read the words |
| ✅ | **Pictures** | Tap the picture icon at the top of a chat, then **Make a picture**: a selfie, the scene, or one you describe. With **Auto-offer pictures** on in the chat's ⋮ menu, a button shows up when you ask for one in the chat. Tap a picture to see it large, save it, or change it and make another. Set it up in **Settings → Image generation** with OpenRouter, Google AI Studio, or whatever SillyTavern's Image Generation uses. The service may charge for each picture. Needs SillyTavern 1.19.1 or newer |
| ✅ | **Portraits** | Make a character's own picture: describe it, or have your chat AI write that for you, then crop it like a photo |
| ✅ | **Gallery** | All pictures of a character in one place: the picture icon at the top of a chat, or **Edit character → ⋮ → Gallery**. Tap one to see it large, swipe to the next, save, copy or delete it |
| ✅ | **API connections** | Pick a source, add your key, choose a model and connect. Save setups as connection profiles |
| ✅ | **Presets** | Import a preset, switch between yours, and rename them. Chat Completion only: Text Completion presets are in full SillyTavern |
| ✅ | **Full SillyTavern** | **Settings → Open full SillyTavern** shows SillyTavern's own interface for everything the app doesn't have a screen for yet |
| ✅ | **Overwrite protection** | Stops an old SillyTavern tab from saving over your changes. Your computer needs the TravelingTavern Extension for it ([more below](#-sillytavern-extensions)) |
| ✅ | **Lighter chat saving** | Long chats are compressed when they save, so sending a message is faster on slow mobile data. Nothing to set up |
| ✅ | **More than one server** | Switch between SillyTavern servers anytime in **Settings → Server** |
| ✅ | **Appearance** | Light, dark or the same as your phone, in **Settings → Appearance** |
| 🔜 | **Group chats** | Chat with several characters at once |
| 🔜 | **Vibes** | Pick how a chat feels (gentle, cozy, gritty…) without knowing what a model or preset is |
| 🔜 | **Proactive messages and reminders** | Characters reach out when the app is closed |
| 🔜 | **Voice calls** | Hands-free calls with your characters |

<p align="right"><a href="#travelingtavern">↑ Back to top</a></p>

## 🔌 How it works

```
Your phone (TravelingTavern)  ──── your network ────  Your computer (SillyTavern)
  native screens + SillyTavern                         characters, chats, prompts,
  in a built-in web view                               extensions, your API keys
```

The app shows your real SillyTavern inside it. Your characters, chats, settings and extensions all stay in SillyTavern. SillyTavern still puts together the prompt for your replies and saves your chats, and the app never keeps its own copy of them.

Some features do add to what the AI gets. **Scene**, **Real time**, **Voice notes** and the wand add a hidden note to the prompt, and **Draft with AI** and **Pictures** send their own requests through SillyTavern. They only do that when you use them, and you can edit the prompts for Scene, Real time, the wand, voice notes and pictures in the app.

SillyTavern keeps running on your computer, so the computer has to be on whenever you use the app.

You don't HAVE to use Tailscale. It's just how I choose to connect, and it's what I recommend. Any way your phone can reach your SillyTavern over a network will work: the app just needs an address (IP and port, or a domain name) and access.

## 🚀 Getting started

### ✅ What you need

- [ ] **SillyTavern running on your computer** (tested with 1.19.0, 1.19.1 and 1.20.1)
- [ ] **An Android phone** running Android 12 or newer
- [ ] **A way for your phone to reach SillyTavern.** Any of these works:
  - **[Tailscale](https://tailscale.com/) (recommended):** a free private network between your devices. Works at home and away, and nothing is exposed to the internet. See the **[Tailscale setup guide](docs/tailscale-setup.md)**
  - **Same Wi-Fi only:** your computer's local address (e.g. `http://192.168.1.50:8000`). Only works at home. On Android 17 and later the app asks to access nearby devices; allow it, or it can't connect
  - **Your own setup** (reverse proxy, tunnel, etc.): fine if you know how, but keep SillyTavern behind a login, since it holds your API keys
- [ ] **SillyTavern set to accept connections from your phone.** Out of the box it only answers on the computer itself. In `config.yaml` in your SillyTavern folder (the [setup guide](docs/tailscale-setup.md#2-let-sillytavern-accept-connections) walks through it):
  - Set `listen: true`, and choose whether **only your Tailscale devices** can connect (more locked down) or devices on the same Wi-Fi can too (simpler)
  - Add your phone to `whitelist` (and your computer too, if you open SillyTavern there through its Tailscale address), or turn the whitelist off and use SillyTavern's login instead

### 📥 Install

1. On your phone, download the latest `.apk` from **[Releases](https://github.com/Tiffany-Warner/TravelingTavern/releases/latest)**
2. Open it. Android asks you to allow your browser (or file manager) to install apps: allow it, then tap **Install**
3. To update later, install the new `.apk` over the old one. Your settings stay

> [!NOTE]
> Android may warn that the app isn't from the Play Store. That's expected for an app installed from GitHub.

### 📱 First launch

<img src="docs/media/connect.png" alt="Connect screen" width="220" align="right">

1. Open TravelingTavern. The **Connect** screen appears
2. Enter your SillyTavern address, e.g. `http://100.64.0.2:8000` (Tailscale) or `http://192.168.1.50:8000` (home Wi-Fi). A bare `host:port` works too. If you use SillyTavern's login, turn on **Server requires authentication** and enter it
3. Tap **Connect**. If the server answers, the app saves it and opens your chats. If not, it tells you what went wrong and keeps what you typed
4. The app offers to install the [TravelingTavern Extension](#travelingtavern-extension-strongly-recommended). Tap **Install** (recommended) or **Not now**
5. No model connected yet? Go to **Settings → API connections**

> [!TIP]
> **Can't connect?** Check that SillyTavern is running, the computer is awake, and (if you use Tailscale) Tailscale is on on your phone. More in the [setup guide's troubleshooting](docs/tailscale-setup.md#troubleshooting).

<br clear="right">

<p align="right"><a href="#travelingtavern">↑ Back to top</a></p>

## 🧩 SillyTavern extensions

Extensions live in your SillyTavern, not in the app, so the app can only use what's installed there.

### TravelingTavern Extension (strongly recommended)

SillyTavern saves whole files from whatever each open page has loaded. So a SillyTavern tab left open on your computer can save its older copy of your settings, lorebooks, chats or characters right over the changes you made on your phone. It can happen the other way around too.

The app has its protection built in, but your computer needs it too. That's what the [TravelingTavern Extension](https://github.com/Tiffany-Warner/TravelingTavern-Extension) is for: only one page writes at a time, and any other page waits behind a **Use here** button until you switch to it. Install it once for your SillyTavern user and it covers every browser you use. The app offers to install it right after you first connect, or you can do it anytime in **Settings → Overwrite protection**, which also shows when an update is available.

### Recommended

Not required by the app, but it makes SillyTavern a whole lot better.

| Extension | What it does | Why it helps on the phone |
|---|---|---|
| [Memory Books](https://github.com/aikohanasaki/SillyTavern-MemoryBooks) | Turns stretches of a chat into lorebook entries, so characters remember past events | Long chats keep their history without a huge context. The app has its own screens for it: review and edit memories and summaries before they're saved, pick the messages for a memory yourself, browse a chat's memories, make a summary (an Arc, a Chapter and higher) from them, and edit prompts, side prompts and profiles. Works with Memory Books 9.4 to 9.7 (side prompts need 9.6 or 9.7). Its job queue, and the app's Memory jobs icon and sheet, also need [Chat Top Bar](https://github.com/SillyTavern/Extension-TopInfoBar) |

> [!IMPORTANT]
> The app can only install its own extension. Install others in full SillyTavern: on your computer, or in the app with **Settings → Open full SillyTavern**. Open the Extensions panel, tap **Install extension** and paste the link.

## 🐛 Bugs and ideas

Found a bug, or have a cool feature you'd like to see? [Open an issue](https://github.com/Tiffany-Warner/TravelingTavern/issues). I'm open!

## 🔧 For developers

<details>
<summary><b>Build from source, commands, stack and project docs</b></summary>

### Build from source

1. Install [Android Studio](https://developer.android.com/studio)
2. Clone with submodules, then open the folder in Android Studio:
   ```bash
   git clone --recurse-submodules https://github.com/Tiffany-Warner/TravelingTavern.git
   ```
   Already cloned without them? Run `git submodule update --init` in the repo folder
3. Connect your phone (USB debugging on) and press **Run**, or run `./gradlew assembleDebug` (the APK lands in `app/build/outputs/apk/debug/`)

### Commands

```bash
./gradlew build                      # full project build
./gradlew assembleDebug              # build debug APK
./gradlew test                       # run unit tests and, without an emulator, the Compose UI tests
./gradlew connectedDebugAndroidTest  # run the Compose UI tests on a connected emulator/device
./gradlew lint                       # run lint checks
node --test "app/src/test/js/*.test.cjs"  # test the page scripts (Node 22 or newer)
```

### Stack

Kotlin + Jetpack Compose (Material 3), Hilt, Jetpack Navigation Compose, AndroidX WebKit (WebView + JS bridge), DataStore, Tink, OkHttp, Coil, Kotlin Serialization. Min SDK 31 (Android 12), Target SDK 37.

### Project docs

- [`docs/tailscale-setup.md`](docs/tailscale-setup.md): connecting your phone to SillyTavern with Tailscale
- [`CLAUDE.md`](CLAUDE.md): project overview and conventions
- [`docs/coding-standards.md`](docs/coding-standards.md): architecture and style rules
- [`docs/ui-guidelines.md`](docs/ui-guidelines.md): visual style and UI patterns

</details>

## 📄 License

Copyright (C) 2026 Tiffany Warner

Licensed under the GNU Affero General Public License v3.0 only (AGPL-3.0-only), the same license as SillyTavern. See [LICENSE](LICENSE).

Third-party parts keep their own licenses: the Inter font (SIL Open Font License 1.1, [`licenses/Inter-OFL.txt`](licenses/Inter-OFL.txt)), code ported from the Aegis wrapper (ISC, notice in `TavernWebChromeClient.kt`) and Material Icons (Apache 2.0). The full list is in the app, in **Settings → Open-source licenses**.

<p align="right"><a href="#travelingtavern">↑ Back to top</a></p>
