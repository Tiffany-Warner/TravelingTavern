# Coding Standards

## Kotlin
- Idiomatic: `val`, data/sealed classes, extension functions, `object` singletons, `when` over if/else chains
- Explicit nullability, no platform types
- Named args when params share a type
- No `@Suppress` without a comment why

## Compose
- Compose only, no XML
- One job per composable; extract reusable UI
- Hoist state; keep composables stateless; no business logic (use ViewModel)
- Use `remember`/`derivedStateOf` to avoid recomputation; use effects correctly, not for logic
- Preview every composable (WebView host: preview loading/error states only)

## Architecture
- MVVM + clean layers. Feature code lives in its layer's folder:
  - `ui/`: composables and ViewModels, one folder per feature (`[Feature]Screen.kt`, `[Feature]ViewModel.kt`, `components/`). A feature with several screens gets a sub-folder per screen, each with its own `components/` (`ui/characters/list/`, `ui/characters/create/`, `ui/apiconnections/models/`)
    - Screens whose only entry point is Settings live under `ui/settings/` (`ui/settings/licenses/`). A screen with any other way in (Chat, a banner, an error state, first run) keeps its own top-level folder
    - Shared UI in `ui/components/` (delete, discard and plain confirm dialogs and the delete sheet in `ui/components/dialogs/`); the shared WebView host in `ui/webview/`; theme in `ui/theme/`
  - `domain/`: `model/` and `usecase/` with feature sub-folders (`model/characters/`, `usecase/lorebooks/`, …); types several features share (`PageState`, `PhotoCrop`) stay at the top of `model/`. `repository/` (interfaces). Pure Kotlin
  - `data/`: repository impls, sources, mappers; one folder per concern (e.g. `bridge/`, `session/`, `webview/`, `settings/`, `remote/`, `service/`, `repository/`). `bridge/` holds only the page channel (client, messages, parser, requests, script, installer, repository, page stores), with its DTO mappers in `bridge/mappers/`
  - Session lease code lives in `session/` folders in every layer (`ui/session/`, `data/session/`, `domain/model/session/`)
  - `di/`: Hilt modules. Hilt only, no service locators or manual DI
- Injected JS/CSS only in `app/src/main/assets/web/`, plus `session-lease.js`, copied from the `extension/` submodule into the generated assets at build time
- One ViewModel per screen; exposes `StateFlow<UiState>` (sealed/data class), never mutable state
- Use cases: single responsibility, testable
    - Only where they add logic; a ViewModel may call a repository directly. No pass-through use cases (existing ones stay)

## SillyTavern boundary (hard rules)
- ST is source of truth for characters, chats, prompts, extensions
- Never write ST chat/character files; never re-implement prompt assembly
- A character card is imported by ST itself, under a free file name; never send `preserved_name`, which replaces an existing character. An import that got no answer is never sent again: compare the characters before and after
- An import makes the card's own lorebook the character's Primary, after the user says so: the one place the app sets a Primary. Elsewhere it only adds Additional lorebooks
- All ST reads and actions (select character, send, generate) go through JS bridge (later: TravelingTavern-Bridge endpoints for reads)
- `bridge.js` must work in any ST page: without `TravelingTavern` port it still hooks events and runs commands; only `post()` no-ops (the final phase also runs it in a headless SillyTavern page on the desktop)
- Chats keyed by ST's avatar file + chat file name; times from `send_date`. No app chat IDs or copies
- Anything in a page script that can end in a save of the open chat asks `chatIncomplete` right before it
- When the app comes back, `chat-place.js` compares the open chat's file on the server with the chat in the page (SillyTavern's own export of a chat, which changes nothing). Only a chat that is the same in every message and in its own data is left as it is (apart from what SillyTavern itself fills in as it opens or draws a chat); any doubt has it read again, as another page may have written it. Until the answer is there `chatIncomplete` is true, so nothing is sent or saved from an old copy
- Where the user is reading (`chatPlace`: a message's number and send date, never its text) is kept with the Chat screen, for a chat that has to load again. A chat opened from a list starts at its end, as in SillyTavern, unless the page still shows it: then nothing loads and it stays where it was
- SillyTavern drops a save of its own that has to wait more than a second for another one, and never repeats one that failed. So a change to a message (edit, hide, show, delete) is followed until a save asked for after it has worked, and saved once more when none did (`saveChange`); a chat whose last save failed is saved again before another one opens (`savedBeforeLeaving`). When that fails too it stays open, and only the user's Open anyway leaves it
- SillyTavern reads the message box, or what to answer again, only after its check of the server, in whichever chat is open then: until it has, no other chat opens (`isRequestUnread`). A message it never took goes back to the app (`sendState`), also when the page is loaded again meanwhile, and is never sent again by itself
- `compress-saves.js` changes only how SillyTavern's own chat save travels (gzip), never its content. It runs before `session-lease.js` in the same document-start script, so the lease still checks the plain save. A save the server refused with 415 is sent once more, plain, but not when protection is off and a newer save has already left; nothing else is ever sent again. What watches for a save's end in `bridge.js` asks it when that save was asked for
- Text typed in a chat and not sent is kept in memory only, per server, character and chat file (`UnsentTextRepository`): never on disk, never logged, and gone with the chat or character
- Visual novel mode (`VisualNovelRepository`) is kept on the phone, for all characters: on or off, the two choices on Chat display, and whether its sheet was shown. It only changes how the chat looks. The picture is drawn by the app, under the see-through page (`ui/chat/visualnovel/`); the page gets a class per look and the place where messages begin (`visual-novel.js`, `clean-theme.css`), sent again with every page load. One half-clear layer lies over the picture (`PictureShade.kt`), and no mask over the whole list while it is scrolled (Full screen has one only at rest and as it fades): more of either made scrolling slow. While the keyboard is open the picture is a smaller copy with faded edges over a blurred one (`LoadedPicture.kt`); both are made once per picture, and nothing is blurred or masked live
- The font size of messages (`ChatDisplayRepository`) is kept on the phone and only changes how the page looks: a factor in `clean-theme.css` (`--tt-text-scale`), sent again with every page load before a chat is drawn. Standard is 1 and changes nothing
- While SillyTavern's message editor is open the page says so (`editState`), and the app's bar taps SillyTavern's own check mark or cross (`finishEdit`), which the clean chat hides. A save is refused, with the editor left open, while `chatIncomplete`. An editor the app opens by itself (Fix the text) isn't told of
- The user's own names for chats (`ChatNamesRepository`) are kept on the phone and only shown: the chat file in SillyTavern keeps its name. A name belongs to the chat's `integrity`, which stays when the file or the character is renamed; an old chat without one goes by avatar file + chat file name. Never logged
- Anything affecting generation is saved in ST, never WebView-session-only. Exception: a deferred texting/story style, if it returns, is stored per chat in the app. Vibes (Phase 2) keep generation settings in ST (profile + preset copy); only name, icon, chips and description live on the phone
- Mind read keeps its note to the model in the chat's own metadata, under one of two entries of SillyTavern's `script_injects` (`tt-mind-read` while on, `tt-mind-read-off` once turned off). Turning it on also adds one display-only regex script to SillyTavern, which keeps the line after a thought out of its quote; it never changes a message or a prompt
- Stir things up and Their side (Chat's Scene sheet) add their note to one request and take it away again; it is never saved. A retelling is an ordinary reply that `scene.js` hides from the AI (`is_system`) and marks (`extra.travelingtavern.side`) in the page, before SillyTavern's own save of that reply; the app never saves the chat for it
- Write for me (the wand) is SillyTavern's own impersonate. `scene.js` adds one line at the very end of that request, after the preset's own Impersonation prompt, that says to write as the user, and `real-time.js` leaves its note about the character out. The line is never saved, and SillyTavern's settings and the preset stay as they are. Chat Completion only. In a desktop browser, impersonate has no such line
- The Scene sheet's prompts and How often are saved in SillyTavern's settings, under `extensionSettings.travelingtavern.scene` (with a version, `v`). Real time's two prompts are saved the same way, for all characters, under `extensionSettings.travelingtavern.realTime` (not the setting in the card, below). Only what differs from the app's own texts in `scene.js` and `real-time.js` is saved, so an unedited prompt follows later versions of the app; other keys under `travelingtavern` stay, and settings with a higher `v` are never written over. `app-prompts.js` reads and saves both, and the voice settings below, with the voice note prompt and the Tone prompt. After a voice note, `scene.js` adds a fixed line to a typed reply's request, decided from the chat each time and never saved
- A character's voice note is an ordinary reply that `voice.js` marks (`extra.travelingtavern.voice`, with a version, `v`) in the page, on the message and its current swipe, before SillyTavern's own save of that reply. Its note to the model is added to one request and taken away again. With a voice that can act (one table in `voice-services.js`), the model also marks laughs and moods in square brackets; `voice.js` takes those marks out of the reply's text before the same save and keeps the full wording in the mark (`spoken`), only on a reply that was asked for as a voice note. `spoken` counts only while taking its marks out gives the message's text. The mark also holds what tells its text from another one (`of`: the length, a hash and the message's date, never the text), as SillyTavern in a browser keeps the mark when the reply is changed there: another text of the same date is a voice note without audio, one of another date an ordinary message. A file that another swipe names is never deleted. The note asks the model to leave out trackers and status blocks; one that comes all the same stays in the message and is never sent to a voice (`voice-words.js`), which goes by its form (folded or tagged blocks, code, blocks in square brackets, lines with fields), never by one tracker's words. The audio is made at the first Play, never by itself, and is a file in SillyTavern's user files (`tt-voice-….m4a`, or mp3, wav, ogg, flac or aac, as the voice service sent it), named in the mark; the app then has SillyTavern save the chat it is in. Which kind of voice characters have is saved in SillyTavern's settings, under `extensionSettings.travelingtavern.voice` (with a version, `v`; a higher one is never written over). The phone's own voices are picked and kept on each phone. Which characters answer the user's voice note with one is saved there too (`answersInVoice`, by avatar file; off unless the user turned it on), and goes along when the character is renamed and with the character when it is deleted. Default voice, picked for a character, is saved as a choice too (`tt-default`, never sent to a voice service), so the app doesn't ask again. In a desktop browser a voice note is plain text
- The user's own voice note is an ordinary message sent through SillyTavern's own Send by `voice-own.js`, with the same mark (`from: "user"`), set as soon as the message is in the chat, so SillyTavern's own save of it has the mark. The recording is a file in SillyTavern's user files, uploaded before the message is sent. The phone's own speech recognition, or the service the user picked, turns it into text, at the first tap on Show text or on Send and never before, and only that text goes to the model, never the audio. Its hidden note to the model is added to each request that answers it and taken away again. What was heard is never logged, and the recording is deleted from the phone once it was sent or thrown away. Deleting the message in the app deletes its file after the message is gone, unless another message or a branch still uses it
- Fix the text and Record again (`voice-fix.js`) work only through SillyTavern's own edit, swipe, generate and delete. The text is saved before a new reply is asked for, and nothing is asked for when that save failed. The mark and the recording stay as they are. Which message it is, and what follows it, is checked again at the tap. Record again deletes the reply first, then the voice note, then its file, only after the red dialog; a delete that failed stops there and nothing is recorded
- Who turns the user's recordings into text is saved in `extensionSettings.travelingtavern.voice` too (`toText`). A service gets the recording from the page (`voice-to-text.js`), as a WAV file, through SillyTavern's own endpoints, and only after the user tapped Show text, Send or Try again. Choosing a service only saves it
- Voice services (ElevenLabs, Kokoro, OpenRouter, Other) are reached by `voice-services.js` through SillyTavern's own endpoints only: the ElevenLabs ones, and the custom speech endpoint for the other three. Which service, its fields and its voices are saved in `extensionSettings.travelingtavern.voice` too. Connect makes the test request first and saves only when it worked; nothing is asked for without a tap or tried twice
- Picture profiles are saved in SillyTavern's settings, under `extensionSettings.travelingtavern.pictures` (with a version, `v`; a higher one is never written over), by `picture-services.js`. A profile keeps its id for good; its name is only a label. Fields and profiles this version of the app doesn't know stay as they are. SillyTavern's version is read in one place there (`sillyTavernVersion`), which everything about pictures asks; pictures need 1.19.1
- A picture in the chat (`pictures.js`, requests in `picture-request.js`) is a message of the character's, added at the end and saved by SillyTavern's own chat save, never while a reply is written or the chat is read again. Its file is in SillyTavern's user images, in `extra.media` under a type of our own, `tt-picture`: under SillyTavern's own type `image` it would go to the chat AI. It is marked `extra.travelingtavern.picture` (with a version, `v`). A selfie's text goes to the AI; the scene and what the user described are hidden from it (`is_system`), but not a picture the user asked the character for in the chat
- One message can have up to 20 pictures (`picture-view.js`). Which one shows (`media_index`), the message's text and the picture's `title` always change together: the AI reads the text. Each change finds the message again by chat and send date first. Delete saves the chat first and deletes the file after it, unless another message or a branch still uses it; a save that failed deletes nothing
- The three picture prompts (Selfie, Scene, Moment) are saved like the Scene sheet's, under `extensionSettings.travelingtavern.pictures`: only what differs from the app's own texts in `picture-request.js`. A character's Looks is there too, by avatar file; it goes along when the character is renamed, goes with the character when it is deleted, and is sent only with pictures
- What a picture takes besides the two services goes through `picture-routes.js`. A moment described by one of SillyTavern's connection profiles uses SillyTavern's own `ConnectionManagerRequestService`, so the chat's connection never changes; a profile that is gone stops the picture, and the chat's AI is never asked in its place. A picture made with full SillyTavern's own setup is its `/sd` command, called through the command object and never as typed text, with whole sentences only (a lone word like "Face" makes SillyTavern ask the chat AI). The settings that command changes while it runs are put back at once
- The button Make selfie or Make picture under a reply (`picture-offer.js`) is worked out from the last two messages each time the chat is drawn, on the phone, without the AI, and is never saved. It only shows a button and sends nothing. It is off until the user turns on Auto-offer pictures I ask for on a character. What counts as asking is one pure function (`picture-ask.js`), which says no when in doubt
- A character's own picture (`picture-own.js`) is one request to the picture service, through the same code as the chat's (`picture-maker.js`), with only what the page Generate a picture has in its fields: no portrait, no chat, no Looks. The picture goes to the app in pieces and stays on the phone until the character is saved; only full SillyTavern's own setup keeps a file of it. The page and the chat never make a picture at the same time
- A character's gallery (`gallery.js`) only lists and deletes files in SillyTavern's user images. It never reads, changes or saves a chat; a message whose picture is gone keeps everything and shows Picture deleted. One folder that can't be read fails the whole list, so a part is never shown as all. An app rename keeps the old name under `extensionSettings.travelingtavern.pictures.oldNames`, by avatar file (5 at most), so that its folder is still found; a save of it that failed never fails the rename. Folders, file names and paths are never logged
- A character's expression pictures (`expressions.js`) are SillyTavern's own: files named after an emotion, in the folder its Expressions extension uses, which is worked out in one function (the override, else the name). Files with other names are never shown, changed or deleted
    - Nothing is replaced unless the user was told: the list is read again right before each upload, and a picture nobody knew of stops it. An upload is one tap, sent once, and begins only while the app is in front (the service that keeps it alive can't start in the background); after an error or no answer SillyTavern's list tells whether it arrived. An empty list right after some were shown is asked for twice, as SillyTavern says "none" too when it couldn't look
    - A CHARX card brings its own, and SillyTavern puts them in the folder with the character's name, over those that are there. So the app looks into the file first (`CharxReader`), and when that folder has pictures, or the app can't look into the file, nothing is sent before the user says Import anyway
    - A ZIP file is a stranger's (`ZipFiles`): read as a stream with every byte counted, never by the sizes, folders or names in it, and SillyTavern's own ZIP upload isn't used, since it replaces without saying so
    - An app rename keeps the old folder through SillyTavern's own setting for it (`expressionOverrides`), like the gallery's old names; when that fails the rename still counts
    - Names, folders, file names and paths are never logged
- The emotion of the newest reply (`emotions.js`) is worked out by SillyTavern's own small model on the user's computer, through `/api/extra/classify` only: never by an AI service, never with a SillyTavern function that may ask the chat's AI, whatever is picked for Character Expressions there. The app sends that request by itself, without a tap
    - Only while visual novel mode is on, the chat is on view, the character has expression pictures and no reply is written. Nothing in the chat waits for the answer
    - Each text is asked for once: it counts as asked before it is sent, in the page's `sessionStorage`, as a number and never as text. One request at a time in a page: SillyTavern downloads its model at the first one, and a second one meanwhile would download it again
    - Which servers have the model is kept on the phone. A connection that was cut isn't a failed download
    - The other expression pictures load ahead on Wi-Fi only. The text of a message, its emotion, names and paths are never logged
- A picture in the chat that doesn't load is asked for once more, only to learn its status: "Picture deleted" is said for a 404 and for nothing else. Retry is a tap
- Saving a picture to the phone uses MediaStore, without a permission. Copy hands out one file from the app's cache through a FileProvider that knows only that folder; the picture is loaded with the app's own signed-in client, from the saved server only
- One tap on Make picture is at most two requests: one to the connected model, or to the connection profile picked for it, which describes the moment (SillyTavern's quiet prompt, with Draft with AI's checks; not for I'll describe it), and one to the picture service, through SillyTavern's own endpoints or its `/sd` command. Neither is ever sent again without a tap, also not after a reload. Nothing of the chat's preset is in the second one. OpenRouter is asked through the chat endpoint from SillyTavern 1.20.1 on and through the picture endpoint before; never both. A picture that arrived is never thrown away: what is still to do is remembered in the page's `sessionStorage` and done when its chat is open
- A page script's request to a service (a voice, a text, a picture) runs inside `kit.whileAsking`. The app then keeps the reply service on (`serviceRequest`): Android 15 cuts the connections of an app that is left, and the WebView would send the request again on return. Requests to SillyTavern's generate endpoints have this through the session lease. Android 12 and 13 have no such service and don't cut them
- Prompts, descriptions, pictures, their paths and what a picture service said are never logged; the service's words are shown as plain text
- Real time is saved in the character's card, under `data.extensions.travelingtavern.realTime` (with a version, `v`), through SillyTavern's own merge; other keys stay, and a setting with a higher `v` is never written over. `real-time.js` adds the note with the time to each reply's request as it starts and takes it away again; it is never saved, and background requests (Memory Books) don't get it, nor a reply put together at the same time as one. A reply written in a desktop browser has no note
- A preset picked in the app never changes the connection (API, model, address, key). What counts as connection comes from SillyTavern's own list (`settingsToUpdate`), never one of ours, and the user's setting for binding presets to the connection is back as soon as the preset is applied (`presets.js`)
- Renaming a preset removes its old file only after the new one was read back equal and SillyTavern's settings are saved; any doubt before that keeps both
- Importing a preset always adds one, under a free name; it never replaces one. The file is checked on the phone, what counts as connection (`settingsToUpdate` again) is taken out before SillyTavern saves it, and if that list can't be read nothing is saved. An import that got no answer is never sent again: compare SillyTavern's list before and after
- Deleting a chat can take its lorebook along (`delete-chat-lorebook.js`), only after the user checked the box for it in the delete dialog, which is off each time. The box is there only when nothing else uses the lorebook: no character (Primary, Additional or Memory Books' lock), persona, all chats or other chat, group chats too. Every chat's link comes from SillyTavern's recent chats, asked for without a limit. The chat goes first; then all of that is checked again, and the lorebook goes only if the answer is still no. What can't be read, or a memory being made, keeps the lorebook
- Right before a lorebook is deleted, its file is read with `savedLorebook` (`bridge.js`), never through SillyTavern's own loader: from 1.20 on that one converts old entries and saves them a second later, which brings the deleted lorebook back
- Importing a lorebook (`lorebook-import.js`) always adds one, under a free name; it never replaces one. SillyTavern's own import does it, but asks in a pop-up before it replaces one, and its server replaces without asking. So right before the call the name must be free in the server's list and in the page's; if either can't be read, nothing is sent. SillyTavern doesn't say how it went: only reading the lorebook back with all its entries counts as added. It is never sent again without a tap: after no answer, the server's list tells
    - While a new lorebook is being sent, its name counts as taken in the page: a cancelled import can still arrive, and would land on a lorebook made meanwhile. Anything that saves a new lorebook does it inside `whileOnTheWay` and picks its name with `takenLorebookNames` (`bridge.js`)
    - SillyTavern has one timer for unsaved changes in its lorebook editor, for all lorebooks. The import waits until it has run out, or showing the new lorebook would drop a change in another one
- A preset's own text rules (SillyTavern: regex scripts) run only after the user turned them on, in the import's sheet or under Text rules. They are a stranger's text: shown as plain text, never as HTML, never run by the app and never logged
- Code never makes generation calls to the connected model on the user's behalf: every generation starts from a user tap; no automatic retries or regenerates (user rule, 2026-11-22)
    - Named exceptions (user decisions): the extension's automatic Connect press after a takeover; Memory Books' own automatic memories, turned on only by the user's **Make memories automatically** switch (Settings → Memory Books, "When on, Memory Books sends requests to the model it is set up with, on its own."; 2026-12-18); and Memory Books' side prompts that run by themselves (after each memory or every N messages), turned on only by the user's switch on that side prompt (Settings → Memory Books → Side prompts, the same line under it; 2026-12-20). Memory Books makes them in the page; the app never starts one

## WebView
- Exactly one instance, owned by `@Singleton` `data/webview/WebViewHolder`
    - Built on `MutableContextWrapper(appContext)`; swap in Activity context on attach, back on detach (no leaks)
    - Screens attach/detach it; switching screens/tabs never reloads ST
- `setWebContentsDebuggingEnabled(BuildConfig.DEBUG)`
- `WebChromeClient` file chooser/permissions ported from Aegis (ISC): keep its copyright/permission notice in ported files

## JS bridge
- Never answer that something was saved, created or deleted before the server has it: most of SillyTavern's own functions (`saveWorldInfo`, `saveSettingsDebounced`, `/persona-create`, `/persona-update`, …) don't say when the server refused. Watch the request (`watchUpload`, `saveLorebook`, `__ttSaveSettings`) or read it back. Exception: a switch or a choice in SillyTavern's settings, which stays in the page and goes along with its next save
- An editor's save goes on when its screen is left: the repository runs it in `LastingSaves`, on the app's scope, and one that fails later is told in a snackbar on whatever screen shows then. Back never waits
- A lorebook entry or memory is saved or deleted only while the server's version is the one the editor opened (`loaded`); else the answer is `changed`, nothing is written, and the user is asked. The same goes for Memory Books' prompts
- The app's changes to lorebooks run one after the other (`changeLorebook`). Each reads the server's file, but only once the server has what the page has (`evictSaved`): SillyTavern saves a lorebook whole, so reading it while Memory Books saves it would lose that memory
- `WebViewCompat.addWebMessageListener`, allowed origin = configured server origin only. Never `addJavascriptInterface`
- If `WEB_MESSAGE_LISTENER` unsupported, show error state
- Messages: JSON with `v` and `type`, parsed (Kotlin Serialization) into sealed `BridgeMessage`. Unknown types: log and ignore, never crash
- Kotlin→JS only via `BridgeClient` (wraps `evaluateJavascript`); no JS strings in ViewModels
- ST/extension selectors and globals that JS reads only in `assets/web/st-selectors.js`; `clean-theme.css` lists its own selectors in its header. SillyTavern argument and option names in new `bridge.js` code also go in `st-selectors.js`; existing spelled-out ones move when that code is next touched

## Navigation
- Navigation Compose; routes as `const val` strings in `ui/navigation/Routes.kt`
- Pass only primitive IDs; destination ViewModel fetches data
- No composable-to-composable navigation

## Data
- DataStore (Preferences) for settings
- Android's backup is off (`allowBackup`), and `data_extraction_rules.xml` leaves out everything for a move to a new phone, which some phones do all the same. A new place to store something needs no rule of its own
- Room only for app-owned data (notification history, reminder cache), never ST chats/cards. DAOs return `Flow`. Always migrate, never `fallbackToDestructiveMigration` in prod
- A new character the user hasn't saved yet is app-owned data, not a stored card: one file and a copy of its picture in the app's private files (`unsaved-character/`), left out of backups, deleted as soon as the character exists in ST or the user discards it. When only its picture didn't get there, that file stays until New character is opened again
- Unsaved text in the editors for lorebook entries, memories, Memory Books' prompts and its profiles is kept in the screen's saved state (`EditorDraft`), with what it was typed over, so it survives Android closing the app
- OkHttp for direct HTTP (connection test, images); Retrofit + Kotlin Serialization for TravelingTavern-Bridge APIs later
- One `@Singleton` `OkHttpClient` adds auth; Coil shares it
- One repository per feature domain; map to domain models, no DTOs/bridge messages in UI

## Security
- Basic-auth credentials encrypted (Tink + Keystore), never plain DataStore
- Never log credentials, cookies, credentialed URLs or message content at INFO+
- A voice service's key goes from the field straight into SillyTavern's own secret store and is never kept, logged or sent back. An empty field never writes one (an empty text deletes the key)
    - OpenRouter and Other share one key slot, and SillyTavern sends its active key to whatever address it is given. So the settings remember the id of the key each was connected with, and nothing is sent while another key is active. The keys are read from the server right before: a read that failed never counts as "no key". Keys the app saves are named `TravelingTavern: …`; only when one of those is active in place of the right one (a Connect that was cut off) does the app put the right one back. A changed address for Other asks for its key again. Other without a key gets a stand-in (`TravelingTavern: no key`), so another service's key isn't sent there
    - Groq, Mistral and OpenAI turn recordings into text with the same key the chats use. A new one replaces the active one there, and the key's info sheet says so
    - Kokoro's requests carry that key too, so Kokoro may only be on the user's own computer or network
    - OpenRouter and Google AI Studio make pictures with the same key the chats use, written the way API connections writes it; the key's info sheet says so
    - These requests go straight to a service, without a key or login: OpenRouter's public lists of speech models and of picture models (from the page) and ElevenLabs' free voice samples (from the phone)
- From SillyTavern 1.20 on, a picked Custom profile ties the connection to one key and its address (`tiedKey` in `st-selectors.js`). Connect then ties the new key, or the old one to a new address. SillyTavern asks in a pop-up before a tied key goes to an `http://` address: the app asks that itself first, before anything is saved, and answers the pop-up only after the user's yes
- Cleartext HTTP allowed app-wide (tailnet `http://`), documented in `network_security_config.xml`
- A server on the phone's own network (`192.168.x.x`, `mypc.local`) needs `ACCESS_LOCAL_NETWORK` from Android 17 on; the WebView needs it too. It is asked for on Connect, only for such an address, never for a Tailscale one. Refused or missing, the app says so with Allow access (`PageError.LocalNetworkBlocked`)

## Coroutines
- `viewModelScope`; never `GlobalScope`
- `IO` for disk/network, `Default` for CPU; WebView calls (`evaluateJavascript`, attach/detach) on `Main`
- Timeouts and delays are `kotlin.time.Duration` (`15.seconds`), never a Long in milliseconds or seconds. An API that takes only a Long converts at the call (`.inWholeMilliseconds`, `.inWholeNanoseconds`)
- One-shot events (close, saved, failed) through a buffered `Channel` (`receiveAsFlow()`): an event sent during a rotation waits for the screen instead of being dropped. `SharedFlow` only for events meant to drop while nobody listens (Chat's reply notices) or with several listeners (tab reselect). State: collect with `collectAsStateWithLifecycle()`
- A navigation event (opens another screen) acts only while the screen that started it is showing: leaving it (another tab or screen; not a rotation or the app going to the background) drops the event

## Naming
- `PascalCase`: classes, interfaces, composables. `camelCase`: functions, vars. `SCREAMING_SNAKE_CASE`: constants. `snake_case`: resource IDs
- Files match primary class
- Injected CSS classes/DOM ids prefixed `tt-` (`tt-clean`, `tt-style-text`)

## Theming
- Material 3; colors and dynamic color: ui-guidelines.md
- All colors/type/shapes via `MaterialTheme`; no hardcoded colors or px (use `dp`/`sp`)
- Light + dark
- Edge-to-edge with correct IME insets on every screen

## Errors
- `Result<T>` for async
- Surface via UiState, never crash silently; friendly messages, log details
- Every server-facing screen handles: loading, unreachable (likely Tailscale off), auth failed, empty

## Testing
- Unit (mockk, coroutines-test): ViewModels, use cases, `BridgeMessage` parsing incl. unknown/malformed
- Compose UI tests (`androidTest/`, `createComposeRule`) for new/changed native screens/components with behavior worth guarding:
    - Test stateless `…Content` with fixed `UiState` + fake callbacks (no Hilt/ViewModel/server)
    - Cover each state (loading/error/empty/content), taps → right callback, enabled/disabled buttons
    - Find by text/content description; `testTag` only if neither works
    - Skip layout-only composables and WebView host
    - When they run: with every feature and on GitHub, together with the unit tests and without an emulator (`./gradlew test`, also part of `./gradlew build`); before a release also on an emulator (`./gradlew connectedDebugAndroidTest`)
    - Without an emulator they run in Robolectric, which has no real keyboard. Every test class needs `@RunWith(AndroidJUnit4::class)`. Its settings, with the screen size, are in `app/src/test/resources`; a dialog with a text field that ends in `AppNotIdleException` needs the small screen, set for its package there. A test that only a real Android can pass skips itself (`assumeFalse(Build.FINGERPRINT == "robolectric")`)
- A command in `BridgeClient` gets a line in `BridgeClientCommandsTest`: exactly what is written into the page, with a different value for every argument
- Page scripts (`assets/web/*.js`): `node --test "app/src/test/js/*.test.cjs"` (Node 22 or newer, nothing to install; GitHub runs it too). `contract.test.cjs` compares the calls and messages of the app with those of the page
    - `page.cjs` runs a script in an empty stand-in for SillyTavern's page, so parts that only work something out (what a text means, what a request holds) are tested there. What needs a drawn chat stays with the manual check
    - `sillytavern.cjs` is a stand-in for SillyTavern itself: a server, the page's copies, the functions `bridge.js` calls, and time that only passes when a test says so. Use it for anything in `bridge.js` that saves, deletes, opens a chat or asks the model: tap as the app does, then look at what the server has. `server.down` makes requests fail, `server.slow` makes them slow. When SillyTavern changes a function the bridge calls, change it there too
    - A bug that is known and not fixed yet is a test marked `todo`: it doesn't fail the run, and the mark goes with the fix
- WebView/bridge: verify manually on a device or emulator against a separate SillyTavern test install, never the server in daily use; note what was checked

## Quality
- No unused imports/vars; no unexplained commented-out code
- No dead code, harmless or not: a change that leaves a function, class, parameter, field, text or picture without a user removes it too, on both sides of the bridge. Lint fails on unused resources (`UnusedResources`); for code nothing does, so look for it in the diff
- Functions ≲40 lines; extract well-named helpers freely
- Self-documenting; KDoc for public APIs and non-obvious logic
- KDoc and comments say what the code does. No spec decision numbers, requirement IDs (EC…) or phase tags (1.10b); name a document only when it's critical to understanding what the code does or uses (e.g. a SillyTavern behavior verified in a spec's Notes)

## License
- This repo is AGPL-3.0-only (matches SillyTavern and the extension). No per-file license headers
- New dependencies and copied code must use a license that can be combined with AGPL v3 (Apache 2.0, MIT, ISC, BSD, LGPL, GPL-3.0, AGPL-3.0; fonts under OFL). Ask me before anything else. Copied code keeps its own notice
