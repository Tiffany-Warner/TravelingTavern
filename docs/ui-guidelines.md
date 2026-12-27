# UI Guidelines

The look is **quiet and simple**: neutral surfaces, one accent color, and the characters' avatars supply the color. No glows, particles, or multi-colored cards.

## Principles

- **Characters are the color.** The UI is neutral so avatars and portraits stand out
- **One accent color**, used sparingly: the selected tab, primary buttons, unread dots, toggles. Never for decoration
    - Exception: the user's own message cards in Chat use the accent container (`primaryContainer`) so your messages stand apart (1.7, user decision 2026-11-19)
    - Exception: the small Primary label on a lorebook's Tied to row uses the accent container, so a link saved in the card stands apart from Additional ones (1.1.0, approved mockup 2026-12-05)
    - Exception: a chat's lorebook sheet shows the chat's current book on the accent container, so it stands apart from the books to pick (1.1.0, approved mockup 4, 2026-12-05)
    - Exception: the line above a character's instructions for the AI, which warns that they replace the ones in the preset (1.3.0, approved mockup)
    - Exception: a character's secret thought in a message (Mind read) has a line in the accent color on its left, in italics, so it reads apart from what is said (1.5.0, approved design)
    - Exception: the dot in the recording bar is the accent color while it records (1.9.0, approved mockup)
    - Exception: the moving bar in the card of a picture that is being made (1.10.0, approved mockup)
    - Exception: the button Make selfie or Make picture under a reply uses the accent container (1.10.0, approved mockup)
- **Few things per screen.** If a screen needs explaining, it has too much on it
- **Phone-first.** Large touch targets (min 48dp), thumb-reachable actions at the bottom, no hover-only affordances
- **Tuning lives elsewhere.** SillyTavern settings stay in SillyTavern (full SillyTavern) — the app only shows what a phone user needs
    - Connecting a model is in the app (API connections, 1.11), and so is importing, picking or renaming a preset (Presets, 1.8.0); editing or deleting one, with its samplers and prompts, stays in SillyTavern (full SillyTavern)
    - Vibes (Phase 2) adds Response length, Creativity and a Custom instruction per vibe, saved in SillyTavern; everything else stays in full SillyTavern

## Color

- The app follows the phone's dark mode unless **Appearance** (Settings) says Light or Dark (1.6.0). It covers the whole app and the clean chat; full SillyTavern keeps its own colors
- Dark theme: near-black background, slightly lighter surfaces for cards and sheets, high-contrast white text, muted gray secondary text
- Light theme: off-white background, white surfaces, near-black text; secondary text `#616161`, the strongest container (message field, chips) `#E6E6E6`
    - That container is the same color as `surfaceVariant`, so a `Surface` on it needs its `contentColor` spelled out, or Material picks the secondary text color
    - In a light chat, links, quotes, code, lines and table borders take the app's colors instead of SillyTavern's, which are made for a dark page. On the user's own message card, links have the text's color and an underline: the accent is hard to read there
- Accent: warm amber (one tone, plus its container variant for selected states)
- Status colors (ok, error, warning) only for actual status — never decoration
- No gradients, glows, particles, or colored card borders
- Dynamic color (Material You) is **off**. A "Use wallpaper colors" toggle isn't built; it is a later nice-to-have for Appearance

## Typography

- One sans-serif family (Inter, bundled), Material 3 type scale
- Screen titles: `titleLarge`; list item names: `titleMedium`; previews and timestamps: `bodyMedium` / `labelMedium` in secondary color
- No decorative logo type in the app bar — plain text title or nothing

## Shape and Spacing

- Corner radius: 16dp cards and sheets, 12dp buttons and inputs, fully round avatars and chips
- 16dp screen padding, 8dp spacing grid
- Elevation: tonal surface color, not shadows

## Navigation

- **Bottom navigation bar** with four tabs: **Chats**, **Characters**, **Lorebooks**, **Settings** (Settings stays last)
- Never ship a placeholder tab
- Icons with short labels, labels always shown
- Bottom bar is hidden on full-screen destinations: Chat, Scene prompts and Time prompts and their editors, Where does … live? (Real time's cities), Continue in a new chat, Review memory, Review summaries, Memories, Make a summary and the memory editor, Memory Books settings, its Profiles and the profile editor, Memory prompts and the prompt editor, Side prompts and the side prompt editor, full SillyTavern, Connect, Personas, the persona editor, API connections and its model list, Presets and a preset's Text rules, Voice with its Character voices, voice lists, Your voice notes and Voice note prompt, Image generation with its profile editor, model list and prompt editors, a picture of the chat shown large, a character's Picture settings with Looks in pictures, Create a character and Edit character (with their Other greetings and Example chats, and Draft with AI's Choose what to keep), a character's Lorebooks, a lorebook and its entry editor, Overwrite protection, Open-source licenses (and later creator flows, and the Vibes screen in Phase 2)
- Tab state is preserved when switching tabs (scroll position, search text)

## Common Patterns

- **Lists:** avatar (48dp, round) + name + one line of secondary text + trailing timestamp or dot. No dividers; spacing separates rows
    - Entry lists (a lorebook's entries) use cards: 16dp corners, no border, 8dp apart. People lists keep no dividers, spacing only
- **Settings groups:** a short header (`labelLarge`, secondary color, a TalkBack heading) above each group of rows; no dividers, no cards
- **Status icons** (a trailing 20dp icon on a Settings row): a different shape per state (check, bar, exclamation) so color is never the only signal; Ok uses the theme's `statusOk` green, Off the secondary color, Problem `error`. Red only for something the user has to fix
- **Grids:** portrait cards (2 columns, 3:4 ratio), name over a subtle bottom scrim
- **Item grids** (things without a portrait, e.g. lorebooks): 2 columns, surface card with 16dp corners and no border, a 4:3 cover: the lorebook's picture if it has one, else a neutral tile with an icon (1.6d), then name and one or two lines of secondary text below. One tap target per card
- **Filter chips:** single-select row under the app bar; the selected chip uses the accent container. Filters and search text survive tab switches
- **Primary action per screen:** one FAB or one filled button, never both
- **Empty states:** one short sentence + one action button, no illustrations for now
- **Errors:** inline banner at the top of the content ("Can't reach your server — Retry"), not dialogs. Connection status is not shown at all when things are working
- **Sheets over dialogs** for choices (e.g. a chat's Hide / Delete)
    - Exception: deleting a whole chat (Delete in Chats, Restart chat) confirms in an alert dialog (`ConfirmDeleteChatDialog`: red delete icon, a bold red first line "This also deletes the chat on your SillyTavern.", red button) so it can't be mistaken for the Start new chat sheet (1.6c, user decision 2026-11-19). Deleting a persona uses the same dialog (`ConfirmDeleteDialog`, 1.9, user decision 2026-11-20), and so does Delete character (1.10c, user rule 2026-12-01: every delete asks first)
    - Exception: deleting a greeting or an example chat from the character form asks in a plain dialog with a red Delete, since only text on the form goes; one that is empty goes without asking (1.3.0, approved mockup)
- **Pictures:** a screen with a picture (a lorebook's cover, a persona's picture, a character's portrait with a pencil in its corner) shows it, and a tap on it (or its one "Change picture" button) opens the shared Picture sheet (`PictureSheet`): Choose from photos, Browse files, Use a character's picture (lorebooks only), and Remove picture in red only when one is set, always after its confirmation dialog (never for personas or characters, which always have a picture; Create a character instead shows Use default picture once one is picked, with no dialog, since nothing is saved). No separate buttons per source, and no second way in from a menu. A picked photo then goes through the crop screen with the picture's own frame: 4:3 for lorebook covers, 2:3 for characters; Cancel keeps the current picture. The lorebook detail screen shows its cover small (120dp wide, 4:3) at the top, the book tile when none; without a button under it, TalkBack reads it as a "Change picture" button (1.6d, user decisions 2026-12-01)
- **Info icons:** a circled i right after a label (`InfoIcon`, `TextWithInfo`, or `SwitchRow`'s `info`), centered on its line, opens a small sheet (`InfoSheet`: title, a few plain sentences, an optional quiet last line). Its 48dp touch area doesn't push the lines around it apart; each has its own TalkBack label. For something a new user can't know, not for every setting (1.3.0)
- **Overflow menus:** a ⋮ (or a persona card's horizontal ⋯) opens a dropdown anchored under it, not a sheet
- **Motion:** Material defaults only; no custom animations until a later polish pass

## Screen Map

Where each core feature lives in the app:

| Feature | Where it lives |
|---|---|
| Recent conversations | **Chats** tab (default) |
| Character library | **Characters** tab — one library, since characters live in SillyTavern |
| Lorebooks (World Info) | **Lorebooks** tab — browse, filter, create and delete lorebooks; edit entries |
| Tie a lorebook to a character | Lorebooks tab → a lorebook → Tied to (1.1.0) |
| A character's lorebooks | Edit character → ⋮ → Lorebooks (1.1.0, in the menu since 1.10.0): Primary at a glance, Additional list, Add lorebooks |
| A chat's lorebook | Chat → ⋮ → Lorebook (1.1.0): one book per chat; replace warns, remove confirms |
| Real time | Chat → ⋮ → Real time (1.7.0): a sheet with a switch per character, saved in the character's card. While it's on, a card shows the character's day and time, and a second switch, Notices when you're away, tells them how long you were gone after 3 hours or more. An info icon on each. Where they live opens Where does … live?: a full-screen list with a search box, Same time as you, the cities their description names, and the countries: one with several cities opens to show them, one with a single city is picked at once. Each city has the time there now; a tap saves and goes back to the sheet |
| Time prompts | Chat → ⋮ → Real time → Edit prompts, while Knows the real time is on (1.7.0): what the app tells the AI to do with the time, the same for all characters. The same list and editor as Scene prompts, with a row for Knows the real time and Notices when you're away; above the field a card shows an example of what the app fills in |
| Clock line | Chat's top bar, under the character's name (1.7.0): "1:12 AM in Tokyo", while Real time is on and their clock differs from yours. A tap opens the Real time sheet. Hidden above font scale 1.3, where two lines don't fit |
| Review a memory | Opens over Chat when Memory Books shows its preview (1.2.0) |
| Review summaries | Opens over Chat when Memory Books shows its consolidation preview (Arc, Chapter …): one card per summary, Keep or Write again on each, a line before every tap that asks the model (1.2.0) |
| Scene | Chat → the Scene chip next to the Persona chip (1.5.0; in the accent container while Mind read is on): a sheet with Mind read, a switch saved in the chat (while it's on, every other reply, or as often as you pick, shows what the character secretly thinks), and three rows that close the sheet and write at once: Stir things up (a reply where something unexpected happens), Their side (the last scene retold the way the character saw it, in an outlined card under "…'s side of the scene"; the AI doesn't read it until you tap Show on it) and Voice note (1.9.0: the next reply as a voice note; opens Settings → Voice while no character voices are set up). Picture (1.10.0) closes it too and opens the Picture sheet |
| A picture in the chat | Chat → the Scene chip → Picture (1.10.0): a sheet with A selfie, The scene and I'll describe it (a text field and "… is in it"), the picture profile for this one picture, Make picture, and a line that says who may charge for it. A line above the button says when the model can't be given the portrait, and to fill in Looks first while that is empty. Without a profile only Set up pictures shows, which opens Settings → Image generation. While it's made, a card at the end of the chat shows a bar and Stop; what went wrong shows in the same card, with Try again. One picture at a time, and leaving the chat doesn't stop it. The picture is a message without a card around it: 250dp wide at most, 16dp corners, the name under it. The AI reads what a selfie shows, and nothing of the other two ("hidden from AI"). Its message actions have no Edit |
| Who sets up a selfie | Settings → Image generation → Who sets up a selfie? (1.10.0): My chat AI, My chat AI, and I check it, or I do it myself, saved at the tap. The last two open the sheet Your selfie before the picture is made: Outfit, Scene, and Looks and Position folded under them. Closing it makes no picture |
| A picture, large | Chat → a tap on a picture (1.10.0): the full screen, with two fingers to zoom. Turned sideways it still shows whole. Save in the bar puts it in the phone's photos, ⋮ has Copy and Delete, after the red dialog. Under the picture What it shows and Change it, a sheet to edit that and make another, which is added to the same message. With several, arrows and "2 of 3" on the picture, in the chat too |
| Ask for a picture in the chat | Under the character's reply, when you asked for one (1.10.0): Make selfie or Make picture, with what it may cost. Only while Send pictures when I ask is on for that character |
| A character's settings | Edit character → ⋮ (1.10.0; TalkBack: "…'s settings"): what is saved apart from the form, with an icon each: Lorebooks; Picture settings, once there is a picture profile; Real time, the same sheet as Chat → ⋮ → Real time; Voice, once character voices are set up, a list of voices with Play and Save. Off while the form is being saved. What is typed in the form stays. New character has no such menu |
| Picture settings | Edit character → ⋮ → Picture settings (1.10.0): Send pictures when I ask, off at first and saved at the tap, and Looks in pictures |
| Looks in pictures | Edit character → ⋮ → Picture settings → Looks in pictures (1.10.0): what never changes about how they look, 1,000 characters, added to every picture and to nothing else. Write it for me sends one request to the connected AI and puts the answer in the field, unsaved; it asks first when there is a text, and has Stop. What went wrong shows above it. Nothing is kept before Save |
| A character's voice note | In the chat (1.9.0): a message card with Play, a wave, its length and an arrow that shows the text. The first Play makes the audio and saves it in SillyTavern, later ones play the saved file. One plays at a time, and it stops when you leave the chat or the app. When it can't be made the card shows the text, what went wrong and Try again. While it's written, the "…" card shows |
| Your own voice note | Chat → the Voice note chip next to Scene (1.9.0; off while a reply is written): a tap records at once, and the message box becomes a bar with X, a dot in the accent color, the time, a live wave and Send. Two minutes at most. After Send the phone turns it into text, and the bar shows Sending… with X; what went wrong shows in the bar with Try again, and nothing is sent without words. The message is a voice note card in the user's own color, with the text behind its arrow. The typed text stays. The permission for the microphone is asked at the first tap |
| Fix a voice note | Under the text of your own voice note, once its arrow is open (1.9.0): Fix the text, and Record again on the latest one. Fix the text opens a sheet with the words: Get a new reply saves them and adds a swipe to the reply (or asks for one when there is none), Only save the text leaves the reply as it is, and is the only button on an older note. Record again first asks in the red dialog, then deletes the reply and the voice note and records at once |
| Unsent text | The message box keeps what you typed when you leave a chat, and shows it again in that chat only, until the app is closed (1.9.0) |
| Chips under the message box | Chat (1.9.0): Persona (picture and name; TalkBack: "Chatting as …"), Scene and Voice note. When they don't fit, the persona's name gets shorter first, then the row scrolls sideways |
| Scene prompts | Chat → the Scene chip → Edit prompts (1.5.0): what the app asks the AI for, the same for all chats. A row each for Mind read, Stir things up and Their side, with Original or Edited; the editor has the prompt, an info icon that says where the text goes, for Mind read How often (Every reply, Every other, Every third), and ⋮ → Reset to original, which saves right away after a plain dialog |
| Memory jobs | The Memory jobs icon in the Chats and Chat top bars (shown only while there are jobs) → a sheet: making, ready to review, queued, failed with Retry; a notice in Chat while one is being made (1.2.0). The screen stays on meanwhile, 30 minutes at most (1.3.0) |
| A chat's memories | Chat → ⋮ → Memories: the chat's Memory Book, with Make a memory and Choose messages at the bottom (1.2.0). Memories of other chats in the same book follow under From other chats, newest first (1.4.0) |
| Continue in a new chat | Chat → ⋮ → Continue in a new chat (1.4.0): you write the character's first message, or start from a greeting, a card says which memories come along, with Make a memory first for messages that aren't in one yet (its review opens over the screen) and Choose a lorebook for a chat without a Memory Book. Start new chat copies the chat's Memory Book, saves the new chat and opens it; while a memory is being made or waits for its review it asks first. The old chat and its book stay as they are; nothing but Make a memory first sends anything to the model |
| Edit or delete a memory | Memories → a memory → the memory editor (its number is a fixed label); ⋮ → Delete, after the red dialog (1.2.0) |
| Choose messages for a memory | Chat → ⋮ → Make a memory from messages, or Memories → Choose messages: tap the first and last message in the chat, then Make memory (1.2.0) |
| Make a summary | Memories → Make a summary (1.3.0): pick the kind (Arc, Chapter …) and the memories or summaries it is made from, whether to review it first and whether to turn off the originals; one button starts it |
| Chat display | Chat → ⋮ → Chat display: a sheet of switches saved in SillyTavern (Memory Books' line, jump button and Clip button) (1.2.0) |
| Add a character | + on Characters → a small sheet (1.3.0): Make a new one, or Import a character card (off while a reply is written) |
| Import a character card | + on Characters → Import a character card (1.3.0): Android's file browser, then the same sheet shows Importing… with Cancel, or what went wrong with Choose a file. The character then opens in Edit character; when its card holds a lorebook, a sheet over it asks to add and link it (Add the lorebook / Not now), only this once |
| Create a character | + on Characters → Make a new one → New character (1.10): picture and name, description, how the chat starts, Other greetings and Example chats behind a row each (a list of cards to add, edit and delete, with Done), then the rarely used fields folded under More options, whose line names what is filled in; token counts per field and, above Save, for what is sent with every message. An unsaved one is kept on the phone: opening New character again asks Continue or Start over (1.3.0) |
| Draft with AI | New character or Edit character → Draft with AI (1.3.0): a sheet with your idea and the parts to write; Draft sends one request to the connected AI. Then Choose what to keep, in place of the form: a card per part to turn off, and what is on goes in the form, unsaved. An answer that can't be split shows as one text with Copy all. Failures stay in the sheet, above Draft |
| Delete a character | Long-press a Characters card → Delete character, after a confirmation dialog (1.10c) |
| Edit a character | Chat's ⋮ → Edit character, or long-press a Characters card → Edit character: the same screen, filled in (1.10b), with a ⋮ menu for the character's settings (1.10.0); the name can be changed too (1.3.0). Nothing in its lists is saved before the form's Save |
| Settings (and profile) | **Settings** tab — one list of large rows (icon, name, one status line), each opening its own page: Personas, API connections (1.11), Presets (1.8.0), Voice (1.9.0), Image generation (1.10.0), Server (opens Connect), Memory Books (1.2.0, only while it's on), Overwrite protection, Open full SillyTavern, and Appearance (1.6.0), which opens a sheet instead of a page; a quiet footer with licenses, source code and version (1.8b). Notifications return with Phase 8; "Use wallpaper colors" is later |
| Character voices | Settings tab → Voice (1.9.0) → Character voices: None, This phone or A voice service as chips. None saves at once, This phone needs Use this phone. A voice service has a Service box, which opens a sheet with ElevenLabs, Kokoro, OpenRouter and Other (alphabetical, Other last, none preselected); the page then shows what that service needs (key, address, model, quality) and one Connect button, with Cancel while it runs and what went wrong above it. Info icons on API key and Address. Then Voice for everyone: a list of voices with Play; when a sample uses credits, a line above the list says so. The phone's voices are picked per phone; a service's voices, and whether characters have one, are saved in SillyTavern |
| Your voice notes | Settings tab → Voice → Your voice notes (1.9.0): who turns your recordings into text. This phone (the default) is saved at once; A voice service opens a page with ElevenLabs, Groq, Mistral and OpenAI, a key field and Use this service, which saves without a request |
| Voice note prompt | Settings tab → Voice → Voice note prompt (1.9.0): what the app asks for when a character answers with a voice note. The same editor as Scene prompts, with Reset to original |
| Picture profiles | Settings tab → Image generation (1.10.0), whose row names the profile used by default: a card per profile, 20 at most, and New profile. On a SillyTavern older than 1.19.1 only a text shows. The editor has Name and Service, then the service's key, model, Shape and Art style, with an info icon where a new user needs one; ⋮ → Use by default, Duplicate (a copy to save) and Delete, after the red dialog. Service opens a sheet with OpenRouter, Google AI Studio and Set up in full SillyTavern, none preselected; the last has no key, model, shape or style here, only a line and Open full SillyTavern. Who describes the moment is My chat AI or one of SillyTavern's connection profiles; one that is gone is said under it |
| Picture prompts | Settings → Image generation → Prompts (1.10.0): Selfie prompt, Scene prompt and Moment prompt, each with Original or Edited. The same editor as Scene prompts, with Reset to original. Under the first two the chips + Looks and + Moment put in where the app fills those in |
| A picture profile's model | The profile editor → Model (1.10.0): a full page with a search box and two groups, Can be given the portrait and Only reads words. A tap picks one, Save takes it to the editor |
| Light or dark | Settings tab → Appearance (1.6.0), in the last group, This app: a sheet with Same as phone (the default), Light and Dark. A pick applies at once, without a restart, and is kept on this phone only. It works without SillyTavern too |
| Memory Books settings | Settings tab → Memory Books (shown while Memory Books is on, 1.2.0): the phone-sized settings; Setup → Profiles (new, duplicate, make default, delete after the red dialog) and the profile editor. Everything else stays in full SillyTavern |
| Memory prompts | Settings tab → Memory Books → Memory prompts (1.2.0): Memory Books' summary prompts; New prompt (a copy of one you pick), the prompt editor, Duplicate, Use in a profile, Delete or Reset to original; saving reloads SillyTavern once nothing would be lost. A banner offers Restore from the phone's copy when Memory Books has reset its prompts |
| Side prompts | Settings tab → Memory Books → Side prompts (1.2.0): Memory Books' side prompts, with an on/off switch on those that run by themselves, and an editor for the name, prompt and response format; triggers, the lorebook entry and sets stay in full SillyTavern. The same Restore banner as Memory prompts |
| Choose and connect a model | Settings tab → API connections screen (1.11). Saved in SillyTavern, so the desktop uses the same connection |
| Pick a preset | Settings tab → Presets (1.8.0): SillyTavern's Chat Completion presets, the one in use marked; a tap uses another, for all chats, and never changes the API or model. Settings that were changed and not saved to a preset are asked about first, in a sheet (Save a copy and switch, Switch without saving). ⋮ → Rename on each. The Settings row names the one in use, or says None in use when that preset is gone (1.9.0). An info icon says what a preset is. With another API connected: one text and Open full SillyTavern |
| Import a preset | Settings tab → Presets → Import a preset (1.8.0): Android's file browser, then a sheet with the name, the switch Use its text rules when the file has any (off), Add and use it, and Only add it. Always adds, never replaces. What is wrong with a file shows in the same sheet, with Choose a file |
| A preset's text rules | The import's sheet → See the N rules, or Settings → Presets → ⋮ → Text rules (1.8.0): one switch for all of them, and a card per rule with what it does in plain words; Show exact rule unfolds the rule itself, with a Copy button for what it finds and what it replaces it with (1.9.0). A row in Presets says how many a preset has and whether they are on |
| Choose a vibe | Chat → Vibe chip next to the Persona chip → Vibes screen (Phase 2) |
| Connection status | Nothing when connected; a banner only when disconnected |