# Phase 1.6d — Lorebook Pictures

> In `1.0.0` (user, 2026-12-01: the Lorebooks screen is too plain): after Delete character (`0.1.35`), before the 1.0.0 end-to-end test. Version `0.1.36`, built in two slices (see First cut). Decisions at the bottom.

## Overview

Give each lorebook an optional picture, shown as its cover on the Lorebooks grid, so books are easy to tell apart. A picture is either **a character's picture** (nothing uploaded) or **a photo from the phone**. A lorebook with no picture keeps today's neutral book tile.

App only: SillyTavern 1.19.1 has no lorebook picture. It does have a free per-file `extensions` object in each lorebook file (see Notes), which this feature uses so the picture follows the lorebook to every device.

This reverses one 1.6b decision ("no character art on covers", spec 1.6b and `ui-guidelines.md` → Item grids). Both get a line when this is built.

## Requirements

Numbers are append-only: a dropped requirement keeps its number and is marked *Dropped*.

### Where it's stored

- **LP1** The choice is saved in the lorebook file, under `extensions.travelingtavern.picture`, through SillyTavern's own load and save (`loadWorldInfo` / `saveWorldInfo`) via the bridge. The app never writes the lorebook file itself
- **LP2** Two kinds:

| Kind | Saved as | Shown from |
|---|---|---|
| Character | `{ "type": "character", "avatar": "Bob.png" }`, with an optional framing `"crop": { "left", "top", "right", "bottom" }` (LP21) | That character's picture (same versioned address as the Characters grid) |
| Photo | `{ "type": "image", "path": "user/images/tt-lorebooks/<file>" }` | The uploaded file |

- **LP3** Photos are uploaded with SillyTavern's own `POST /api/images/upload` into one folder, `tt-lorebooks` (not a character's name, so it doesn't show up in a character's Gallery)
- **LP4** Every write (upload, save, delete a file) goes through `BridgeClient.run()`, so the session lease's pre-check applies
- **LP18** One key only: the app reads and writes only `extensions.travelingtavern`. Every save is read, change, write on the freshly loaded lorebook, keeping every other top-level field and every other key in `extensions` exactly as it was. Nothing is installed on the desktop; desktop SillyTavern and other extensions ignore the key. If something else wipes it, the lorebook just falls back to the book tile (LP11)

### Choosing a picture

- **LP5** Lorebook detail: a tap on the picture at the top (LP12) opens the shared Picture sheet (LP22); since slice 9 it's the only way in (⋮ has only Delete lorebook, Q13): **Choose from photos**, **Browse files** (LP19), **Use a character's picture**, and **Remove picture** in red (only when it has one)
- **LP6** Choose from photos: Android's photo picker (no permission needed). The app shrinks it (longest side 1024 px, JPEG) before uploading
- **LP7** Use a character's picture: a sheet of characters, the ones this lorebook is attached to listed first
- **LP8** **Remove picture** always asks first with a confirmation dialog (user rule: every delete or remove action). Removing a photo also deletes its file (`POST /api/images/delete`); a character picture has nothing to delete
- **LP9** Replacing a photo deletes the old file after the new one is saved
- **LP19** **Browse files**, next to Choose from photos: the system file browser (`ACTION_OPEN_DOCUMENT`, images only, no new permission), for pictures in Downloads, Documents or any other folder (the photo picker shows only photos and screenshots). Same shrink and upload as LP6. The persona editor gets the same option through the same shared helper (Q9); since slice 8 it's a row in the shared Picture sheet, not a second button (LP22, Q12)
- **LP20** **Crop step** for photos (Choose from photos and Browse files): after picking, a full-screen crop screen shows the photo under a fixed 4:3 frame (the cover's shape); drag to move, pinch to zoom (1× to 5×). **Use** saves only the framed part, so the uploaded JPEG is already 4:3 (long edge at most 1024 px, never enlarged); **Cancel** or Back returns to the Picture sheet and uploads nothing. Light and dark, and the position survives a rotation. Character pictures are framed the same way, without a copy (LP21). The screen takes any frame shape: Create / Edit character use it with a 2:3 frame, where Cancel or Back just keeps the current picture (LP23)
- **LP21** **Framing a character's picture:** after a tap on a character (LP7), the same crop screen (LP20) opens on the character's picture, starting at the top (where the automatic crop is). **Use** saves only the framing, as fractions of the picture, next to the character reference: `{ type: "character", avatar, crop: { left, top, right, bottom } }`. Nothing is uploaded, so the cover still follows the character's picture (LP14). No framing stored, or malformed values (not four numbers from 0 to 1 with left < right and top < bottom), means the automatic top crop, so existing lorebooks look the same. If the character's picture changes shape, the framing keeps its center and is zoomed and moved just enough to stay inside the picture. **Cancel** and Back save nothing (Q11)
- **LP22** **One picture pattern** (slice 8, Q12): a screen with a picture shows it, and a tap on it (or its one Change picture button) opens the same shared Picture sheet (`ui/components/PictureSheet.kt`): **Choose from photos**, **Browse files**, **Use a character's picture** (lorebooks only), **Remove picture** in red (only when one is set, always after its confirmation dialog). The persona editor's Change picture and Browse files buttons become one **Change picture** that opens this sheet, without the character and remove rows (a persona always has a picture in SillyTavern); a picked picture still only fills the form until Save
- **LP23** **Character pictures** (slice 9, Q13): Create a character and Edit character open the shared Picture sheet (Choose from photos, Browse files; no Remove, a character always has a picture), then the same crop screen with a 2:3 frame (the card's shape). **Use** saves only the framed part, scaled to SillyTavern's 512 × 768 (`CardCrop`, replacing its automatic center crop); **Cancel** or Back keeps the current picture. The round avatar on the screen shows the framed part. The 1.10 and 1.10b specs point here. In Create only, once a picture is picked, the sheet also has **Use default picture**: it drops the unsaved pick, back to SillyTavern's default avatar, with no dialog (nothing is saved or deleted) (Q14)

### Showing it

- **LP10** Grid cover (4:3): the picture, cropped to fill: a character's picture as framed (LP21), else from the top (top-center, so the face stays in), a photo center-cropped (Q6). Same card, name, entry count and status line as today
- **LP11** No picture, a missing character, or a file that won't load → the neutral book tile (never an error on the card)
- **LP12** The detail screen shows the same cover small at the top (120 dp wide, 4:3, centered, as on the grid: framed, top or center crop, the book tile when none); a tap opens the Picture sheet (slice 8, Q12; was not built under Q3). TalkBack reads it as a "Change picture" button (slice 9, Q13)

### Lifecycle

- **LP13** Deleting a lorebook also deletes its uploaded photo (unless another lorebook still shows it, see Notes); the existing delete sheet says so ("Its picture is deleted too")
- **LP14** A character picture follows the character: a new avatar shows after a pull to refresh; a deleted character falls back to the book tile (LP11)
- **LP15** Renaming in full SillyTavern keeps the picture (SillyTavern copies the whole file). A lorebook exported and imported elsewhere keeps the field; a photo path that doesn't exist there falls back (LP11)

### Tests

- **LP16** Unit tests: picture parsing (each kind, missing, malformed, unknown `type` → none), the ViewModel's choose / remove / replace. Compose UI tests: grid card with and without a picture, the Picture sheet, the remove dialog. Slice 8: the detail screen's cover state (ViewModel), its header (book tile, a tap calls back), the shared Picture options without the character and Remove rows, and the persona editor without a Browse files button. Slice 9: `CardCrop` with a framed part (exact cuts, odd sizes stay inside), the repository passing the framing to the encoder, the ViewModel's picture with its framing, the picture field's one button, the detail menu without Picture and the detail picture as a "Change picture" button
- **LP17** Manual, on the test install only: set each kind, then edit the lorebook in full SillyTavern and confirm the picture survives; rename and delete from the desktop; desktop and phone both see it

## First cut

One version, `0.1.36`, built in two slices with a stop-point between (Q5), plus a third for a lorebook bug found meanwhile (Q7), a fourth for the same gap in the entry editor (Q8), a fifth for pictures outside the photo library (Q9), a sixth for cropping photos (Q10), a seventh for framing a character's picture (Q11), an eighth for one picture pattern (Q12), and a ninth for character pictures (Q13):

| Slice | Contains | Why |
|---|---|---|
| 1 | Character pictures: LP1, LP2 (character kind), LP4, LP5 without Choose photo, LP7, LP8, LP10, LP11, LP14–LP18 | Nothing uploaded or deleted on the server; one small field in the lorebook file |
| 2 | Photos: LP3, LP6, LP9, LP13 and Choose photo | Adds the upload, file deletes and the photo picker |
| 3 | Lorebook detail Retry fix: read again on each fresh page ready; Retry waits for the new page (15 s bound). Findings in the 1.6b spec's Notes ("Detail Retry after Use here") | The detail screen stayed on "Couldn't load this lorebook." after Use here; it touches the same screen, so it ships before the merge |
| 4 | Lorebook entry editor: read again on a fresh page ready, only while it shows its load error (never while editing). Findings in the 1.6b spec's Notes | Same gap as slice 3 on the next screen down; a load that failed while parked now recovers after Use here |
| 5 | Browse files: LP19, in the Picture sheet and the persona editor | The photo picker can't reach images in Downloads, Documents or other folders |
| 6 | Crop step: LP20, for lorebook photos only | A photo was center-cropped on the grid with no say in which part shows |
| 7 | Framing a character's picture: LP21 | A character's picture was always cropped from the top; now it can be framed like a photo, without a copy |
| 8 | One picture pattern: LP22, LP12 (small picture on the detail screen), the persona editor's sheet | The lorebook picture hid behind ⋮ and the persona editor used two buttons; one pattern for every picture |
| 9 | Character pictures: LP23 (sheet and 2:3 crop for Create / Edit character); ⋮ → Picture removed, the detail picture a "Change picture" button for TalkBack | Character pictures were center-cropped with no say, and only from the photo picker; the lorebook picture had two ways in |

## Options for where the picture lives

| Option | Good | Bad |
|---|---|---|
| A. Phone only (DataStore) | Simplest; touches nothing in SillyTavern | Lost on reinstall (settings aren't backed up, by design since 0.1.14); not on a second phone |
| **B. In the lorebook file (recommended)** | Every device sees it; uses a slot SillyTavern 1.19.1 already returns; character pictures need no upload | One small field in the user's lorebook files; photos are files in SillyTavern's `user/images` |
| C. App-side file on the server (one JSON for all books) | Lorebook files untouched | A second file to keep in step with renames and deletes from the desktop; two pages could overwrite it |

## Notes (SillyTavern 1.19.1 source, checked 2026-12-01)

- No lorebook image or picture field anywhere in SillyTavern
- `POST /api/worldinfo/list` returns, per file, `{ file_id, name, extensions }`, with `extensions` read from the file's top level (`src/endpoints/worldinfo.js`). Nothing in SillyTavern's own UI uses it; it's a slot for add-ons, like a character card's `data.extensions`
- `/api/worldinfo/edit` writes the whole object it's given; SillyTavern's editor saves the whole loaded object back (`saveWorldInfo` → `_save`), and rename saves the same data under the new name, so a top-level field survives desktop edits. **(verify on the test install)** that the app bridge's own entry save also keeps it
- `/api/worldinfo/import` writes the uploaded JSON as is (the field survives an import)
- `/api/images/upload` takes `{ image (base64), format, filename?, ch_name? }` and saves to `user/images/<ch_name>/<filename>`, answering `{ path }` (exact naming and the answered path's shape: see Slice 2 check). `/api/images/delete` takes `{ path }` and only deletes under `user/images`
- Request body limit is 500 MB; LP6's shrinking keeps uploads small anyway

### Slice 1 check (2026-12-01, SillyTavern 1.19.1 source and the test install)

- **(verify) done:** the app bridge's entry save keeps the top-level `extensions` field. `saveLorebookEntry` changes the loaded object and saves all of it; on the test install, an entry edit in the app left `extensions` (the app's key and a foreign add-on key) and a foreign top-level field exactly as they were
- `loadWorldInfo` returns the server's file as is (`/api/worldinfo/get` parses the whole file) and caches it; `saveWorldInfo(name, data, true)` posts the whole object to `/api/worldinfo/edit`, which writes it as is. `_save` **doesn't check the response**, so the bridge re-reads the lorebook from the server after saving and answers `ok` only when the stored picture matches
- `/api/worldinfo/get` answers `{ entries: {} }` for a **missing file**, and a save would then recreate it. The bridge re-reads the list (`updateWorldInfoList`) and checks the name before loading, so a lorebook deleted elsewhere answers `notFound` and isn't recreated (checked on the test install)
- Desktop: an entry edit in SillyTavern's own editor saves the whole loaded object; Rename (`renameWorldInfo`) saves the same object under the new name, then deletes the old file; Export downloads `JSON.stringify` of the loaded object; Import writes the uploaded JSON as is. All four kept the picture on the test install
- Showing: a character picture uses the character's `portraitUrl` (the Characters grid's versioned full-size address, `tt_v`)
- Write shape: the bridge writes only `{ type: "character", avatar }` (other fields dropped); an empty `travelingtavern` object is removed. If `extensions` holds something that isn't an object (`null` included), the bridge refuses (`failed`) and leaves it alone. A `travelingtavern` value that isn't an object is the app's own key: a set replaces it with `{ picture }`, a remove deletes it
- Bound: 15 s for the whole write (four round trips). No answer in time shows the failure snackbar, but the save may still land; the grid then corrects itself on the next `lorebooks` post

### Slice 2 check (2026-12-01, SillyTavern 1.19.1 source and the test install)

- `/api/images/upload` answers `path` with a leading `/` (`clientRelativePath`); the bridge stores it without it (`user/images/tt-lorebooks/<file>`). Formats are checked against `MEDIA_EXTENSIONS` (`jpg` is one); `filename` loses its extension and gets `.<format>`; `ch_name` and the file name go through `sanitize`. The app names files `tt-<time>-<random>`, so a replace never reuses a name and the cover needs no version in its address
- Shrinking: the photo goes through the persona picture's encoder (`PictureShape.Original`: longest side 1024 px, JPEG 90). On the test install, 2000 × 1500 became 1024 × 768 and 1200 × 2000 became 614 × 1024
- **Only the app's own photos are shown or deleted.** The bridge accepts a stored photo only when its path is `user/images/tt-lorebooks/` plus one plain file name (letters, digits, `.`, `_`, `-`, not starting with `.`). Only then does it add the photo's address (`url`, resolved against the page, so always the server's own origin). Anything else is treated as no picture, and a `url` stored in the file is never passed on (the bridge sends only the fields it writes, and the app takes a photo only when its address ends with its own path). Why: a lorebook file from elsewhere could hold `../` or an outside address, and the app's image loader sends the server login. Checked: a `../` path to another file in `user/images` and an `http://` address both showed the book tile, and deleting those lorebooks left the other file alone. A file with an app-folder-looking `url` stored next to a foreign path also showed the book tile
- **A photo another lorebook still shows is kept.** Before deleting a photo (on replace, remove, switching to a character, or deleting the lorebook), the bridge re-reads every other lorebook and keeps the file if any of them stores the same path (an export / import on the same server copies the field). A lorebook it can't read counts as using it. Checked: with a same-server copy, deleting the original kept the file and the copy still showed it; deleting the copy then deleted it. The delete sheet still says "Its picture is deleted too." in that case (it can't know without reading every lorebook)
- Order: the bridge checks the lorebook exists before uploading (nothing is uploaded for one deleted elsewhere: `notFound`), uploads, then saves as in slice 1. It answers first and deletes files after: the old photo only once the re-read shows the new value; the new file only when the re-read shows it wasn't saved (a failed re-read keeps it, since it may have landed). A delete failure is only logged (a stray file, never a lost picture)
- **Known limit:** deleting a lorebook outside the app's Lorebooks screen (desktop or full SillyTavern) leaves its photo in `user/images/tt-lorebooks`. Cleaning up unused lorebook photos is a later item (`project-schema.md` → Later)
- Bound: 30 s for a photo (an upload plus the four round trips). Deleting a lorebook reads its picture first, deletes it with SillyTavern's own code as before, then its photo

### Slice 4 (entry editor re-read)

- The load error now says "Couldn't load this entry." (it said "lorebook")
- **Known limit:** if the page becomes ready while an entry read is still running and that read fails, the editor waits for Retry

## Decisions

| # | Question | Decision |
|---|---|---|
| 1 | Where does the picture live (A, B or C)? | B, in the lorebook file (user, 2026-12-01) |
| 2 | A book attached to one character: show that character's picture automatically, or only when chosen? | Only when chosen: keeps the grid calm, and the status line already shows the avatar |
| 3 | Banner on the detail screen too (LP12)? | No for this version (LP12 not built); the grid is where it helps. **Replaced by Q12:** a small picture at the top, not a banner |
| 4 | When? | In `1.0.0`, `0.1.36`, before the end-to-end test (user, 2026-12-01) |
| 5 | One version or two (First cut)? | One version `0.1.36`, built in two slices (character pictures, then photos) with a stop-point between |
| 6 | How is a character picture cropped to 4:3? | From the top (top-center): a center crop of a 2:3 portrait cut through the face on the test install. Photos stay center-cropped (user, 2026-12-01) |
| 7 | The lorebook detail Retry bug (Retry never recovered after Use here): separate branch or here? | Here, as slice 3 of this branch and version `0.1.36`, before the merge (user, 2026-12-01) |
| 8 | The other screens with the same gap (slice 3's survey)? | The entry editor here, as slice 4, same `0.1.36`; the persona editor, Edit character and API models go to `project-schema.md` → Later (user, 2026-12-01) |
| 9 | Pictures outside the photo library (the photo picker shows only photos and screenshots)? | Browse files (LP19) next to Choose photo, as slice 5, same `0.1.36`; the persona editor gets it too through a shared helper (user, 2026-12-01). In the persona editor it's a second text button beside Change picture, not a sheet, so picking a photo stays one tap. Create / Edit character keep the photo picker only for now (`project-schema.md` → Later). **The two-button choice is replaced by Q12** |
| 10 | Crop for lorebook photos? | Slice 6, same `0.1.36`: a native Compose crop screen (no library), fixed 4:3 frame, drag and pinch, Use / Cancel, Back = Cancel; lorebook photos only (user, 2026-12-01). It opens as a full-screen dialog over the lorebook screen, takes the frame shape as a parameter and returns the framed part as fractions of the photo, so Create / Edit character can reuse it later (`project-schema.md` → Later). Character pictures keep the automatic top crop |
| 11 | Framing a character's picture: save a cropped copy, or the framing? | Save the framing, not a copy (user, 2026-12-01): only `crop` (fractions) next to `avatar`, nothing uploaded, so the cover follows the character's picture. The bridge keeps `crop` only when it's four numbers from 0 to 1 with left < right and top < bottom, rounded to 4 decimals so a save and its re-read compare equal; the app reads anything else as no framing. The crop screen starts at the top, like the automatic crop |
| 12 | One way to change a picture everywhere? | Slice 8, same `0.1.36` (user, 2026-12-01): every picture opens one shared Picture sheet (LP22), replacing Q9's two persona buttons. The lorebook detail screen shows its picture small at the top (book tile when none) and a tap opens the sheet; ⋮ → Picture still works. Rows: Choose from photos, Browse files, Use a character's picture (lorebooks only), Remove picture in red only when one is set (keeps its dialog). The persona editor has one Change picture button (and the picture itself) opening the sheet with the two photo rows; picking closes the sheet at once, since nothing is saved until Save. Create / Edit character adopt it with their Later items (`project-schema.md` → Later) |
| 13 | Character pictures, and the ⋮ → Picture item? | Slice 9, same `0.1.36` (user, 2026-12-01): Create and Edit character use the shared Picture sheet (Choose from photos, Browse files; no Remove, a character always has a picture) and then the crop screen with a 2:3 frame, replacing `CardCrop`'s automatic center crop; Cancel keeps the current picture (LP23). Both Later items leave `project-schema.md`. Picture leaves the lorebook detail ⋮ menu: the picture at the top is the only way in, so TalkBack reads it as a "Change picture" button (was an image with a "Change picture" action). Replaces Q12's "⋮ → Picture still works" |
| 14 | With no Remove, how does Create get back to SillyTavern's default avatar after a pick? | A **Use default picture** row in the Picture sheet, in Create only and only after a picture was picked (user, 2026-12-01). It clears the unsaved pick; no dialog, since nothing is saved or deleted. Not in Edit: a saved character always keeps a picture, and `/char-update` can't reset to the default avatar |

## Device pass

### Slice 1: character pictures (2026-12-01, emulator, debug build, test install, throwaway "Zz Picture Test" lorebooks)

- Picture sheet: Use a character's picture only, with no picture set; Remove picture added once one is set. The character list shows every character, sorted by name (none attached to the throwaway lorebook)
- Set a character picture: saved under `extensions.travelingtavern.picture`; a foreign `extensions` key and a foreign top-level field unchanged; the grid shows the cover (first center-cropped, which cut through the face; now top-center, Q6)
- Kept after an entry edit in the app, an entry edit in full SillyTavern on the desktop, a desktop rename and an export / import (a new name, both covers shown on the phone after a refresh)
- Remove picture: the dialog's Cancel changes nothing; Remove takes out only the app's key; the grid goes back to the book tile
- A missing character and a malformed stored value (a string): the book tile, the list loads normally
- An unknown lorebook name: `notFound`, no file created. A photo-kind value from the app is refused in slice 1 (`failed`)
- The phone losing the lease with the Remove dialog open: Remove parks the app (scrim), nothing written
- Top-center crop (Q6): the character's face is in the cover (another throwaway lorebook)
- Cleanup: the throwaway lorebooks deleted; the test install's own lorebook was never given a picture
- Not checked live: the failure snackbar on its own (unit-tested). A lease refusal parks the app; a snackbar is also posted, under the scrim, as for the other lorebook actions. Dark mode (checked in slice 2)

### Slice 2: photos (2026-12-01, emulator, debug build, test install, throwaway "Zz …" lorebooks, two generated test images)

- Picture sheet: Choose photo, Use a character's picture, and Remove picture once one is set. Choose photo opens Android's photo picker (no permission prompt); the sheet greys out while it saves, then closes
- Choose photo: the shrunk JPEG lands in `user/images/tt-lorebooks/`; the lorebook stores `{ type: "image", path }`; a foreign `extensions` key and a foreign top-level field unchanged; the grid shows the photo center-cropped
- Replace (LP9): photo → another photo deletes the old file once the new one is saved; photo → a character's picture deletes the photo
- Remove (LP8): the dialog says the photo is deleted; Cancel changes nothing; Remove deletes the file and only the app's key
- Delete lorebook (LP13): the sheet adds "Its picture is deleted too."; the lorebook and its photo are deleted. The shared-copy and foreign-path cases above (Slice 2 check)
- Deleted elsewhere: a photo chosen for a lorebook deleted on the PC while its detail was open shows the failure snackbar; nothing uploaded, no lorebook file created
- Dark mode: the grid with photo covers, the Picture sheet, the Remove dialog and the delete sheet
- Cleanup: every throwaway lorebook deleted; `user/images/tt-lorebooks` empty; the test images removed from the emulator; the test install's own lorebook never given a picture
- Not re-run for photos: desktop edit, rename and export / import (slice 1 showed they keep the whole `extensions` field, whatever the picture's kind). Not checked live: a 30 s timeout; a lease refusal during an upload (`BridgeClient.run()`'s pre-check, as for every lorebook write); the delete sheet's photo line has no Compose test (checked on the device only); Choose photo on the Pixel 8 (with the Pixel 8 check before the merge)

### Slice 5: Browse files (2026-12-01, emulator, debug build, test install, a throwaway "Zz Browse Test" lorebook, one generated 800×600 PNG in Download)

- Picture sheet: Choose photo, Browse files, Use a character's picture. Browse files opens the system file browser with no permission prompt; in Downloads only images are listed (the PDFs, CSVs and text files there are hidden)
- Picking the PNG from Downloads (not Recent): the sheet greys out, then closes; the lorebook stores `{ type: "image", path }` under `tt-lorebooks`; the file is a JPEG, 800×600 (smaller than 1024 px, so not resized); the grid shows it as the cover
- Persona editor: Browse files sits next to Change picture; picking the same PNG shows it in the picture box. Backed out without saving (the save uses the same encoder as the lorebook photo above)
- Cleanup: the lorebook deleted in the app ("Its picture is deleted too."); `tt-lorebooks` empty; the test image removed from the emulator
- Not checked live: Browse files in dark mode; a non-decodable image type (for example SVG) picked through Browse files (it goes through the same encoder, which returns no picture, so the save fails with the failure snackbar); on the Pixel 8 (with the Pixel 8 check before the merge)

### Slice 6: crop step (2026-12-01, emulator, debug build, test install, a throwaway "Zz Crop Test" lorebook, one generated 600×800 PNG with red, green and blue bands in Download)

- Browse files → the PNG → the crop screen: a centered 4:3 frame over the middle of the photo, the rest dimmed; Use enabled once it shows
- Cancel and Back: back to the Picture sheet; nothing uploaded, the lorebook file unchanged
- Drag down to frame the top, then rotate to landscape and back: the same framing both ways. Use: a 600×450 JPEG whose rows match the frame (top 37 % red, the rest green, no blue); the grid shows exactly the framed part
- Dark mode (switched with the crop screen open): it stays open at the same framing; dark surface, light frame and status bar icons. Replace (LP9): the earlier photo's file deleted once the new one was saved; the grid's dark cover
- Review fix: a gesture applies its step to the latest position (not the one from the last recomposition), so quick steps aren't lost; drag rechecked after it
- Found and fixed: the crop dialog draws behind the system bars in its own window, whose status bar icons were white on the light surface; it now sets the icons from the theme (checked in light and dark)
- Cleanup: the lorebook deleted in the app ("Its picture is deleted too."), its photos gone from `tt-lorebooks` (the files already there before were left alone), the test image removed from the emulator
- EXIF rotation: Coil (API 29+) decodes with `ImageDecoder`, the same decoder as the encoder, and both apply the EXIF orientation, so the crop's fractions refer to the same upright picture. Checked with a JPEG stored 800×600 with EXIF orientation 6: the crop screen shows it upright (600×800); Use saved a 600×450 JPEG, upright, matching the frame (red 36 % on screen and in the file)
- Pinch zoom: checked by the user on the Pixel 8 (2026-12-01), works
- Not checked live (a real camera photo is in the 1.0.0 end-to-end test, `project-schema.md`): the crop screen's load error (Compose-tested), on the Pixel 8 (with the Pixel 8 check before the merge)

### Slice 7: framing a character's picture (2026-12-01, emulator, debug build, test install, a throwaway "Zz Frame Test" lorebook, Seraphina's picture)

- Use a character's picture → Seraphina: the crop screen ("Crop picture") opens at the top of her picture. Cancel and Back: back to the character list, the lorebook file unchanged
- Drag, then Use: the file stores `{ type: "character", avatar, crop: { left: 0, top: 0.1584, right: 1, bottom: 0.6584 } }`; nothing uploaded (the photo folder unchanged by it); the grid shows the framed part
- Found and fixed: the framed cover first drew past its 4:3 box over the card's text; it is now clipped to the box
- Framing removed from the file, then malformed values (`right` 1.7, `bottom` "x"): both show the automatic top crop after a refresh
- A framing that no longer fits (a thin strip at the bottom right, as after a change of shape): the cover stays filled, zoomed and moved inside the picture
- Dark mode: the crop screen on her picture and the grid's framed cover
- Cleanup: the lorebook deleted in the app; no files left by the check
- Not checked live: a real change of a character's picture (the clamp is unit-tested, CropFrameTest, and checked above with a stored framing that doesn't fit); on the Pixel 8

### Slice 8: one picture pattern (2026-12-01, emulator, debug build, test install, Eldoria, Castle Vaelthorne, a throwaway "Zz Slice 8" lorebook, the Aria Solenne persona)

- Lorebook detail, light: Eldoria and Castle Vaelthorne show their photo covers small and centered at the top. A tap on it opens the Picture sheet: Choose from photos, Browse files, Use a character's picture, Remove picture in red. Remove → the confirmation dialog (Cancel only, nothing changed). ⋮ → Picture opens the same sheet
- "Zz Slice 8", dark: the book tile at the top; the sheet has no Remove row; Browse files opens the file browser (Back: nothing changed); Use a character's picture → Seraphina → crop screen → Use: the header shows the framed picture; Remove → its dialog → Remove: the Remove row is gone again. Then deleted in the app
- Persona editor (Aria Solenne), dark and light: one Change picture button; it and the picture open the sheet with only Choose from photos and Browse files; Choose from photos opens the photo picker and the sheet closes; Back: nothing changed, left without saving
- Not checked live: TalkBack on the detail picture ("Picture", "double tap to change picture"); on the Pixel 8

### Slices 7 and 8 on the Pixel 8 (2026-12-01, the user, debug build `f4fc7e4`)

- Passed: a lorebook picture set from the detail picture and from ⋮ → Picture; framing a character's picture; the persona editor's Change picture sheet

### Slice 9: character pictures (2026-12-01, emulator, debug build, test install, a throwaway "Zz Slice 9" character, one generated 900 × 600 PNG in red / green / blue thirds in Download)

- Create a character, light: Choose picture opens the sheet with only Choose from photos and Browse files. Browse files → the PNG → the crop screen with a 2:3 frame. Cancel: the placeholder stays. Again, dragged to the left edge, Use: the round avatar shows red with a sliver of green (the framed part). Saved: the card file is 512 × 768, red for the first three quarters, then green (the framed 400 × 600 part, exact)
- Edit character (long-press → Edit), dark: the sheet, the picker, the crop screen. Cancel keeps the current picture and Save stays disabled. Dragged to the right edge, Use, Save: the card file is 512 × 768, green for the first quarter, then blue
- Deleted in the app (its confirmation dialog); no card file left; the PNG removed from Download
- Lorebook detail, dark: ⋮ shows only Delete lorebook. The picture's clickable node carries "Change picture" and the Button role (UI dump: merged from its children; the Compose test checks the merged node)
- Use default picture (Q14), Create, light: not in the sheet before a pick; after a pick it's the third row; a tap closes the sheet, the placeholder and "Choose picture" return, and Back then leaves without the Discard dialog (nothing left to lose). Hidden in Edit by the screen's condition, not opened live
- Not checked live: TalkBack's spoken output on the detail picture; Choose from photos for a character (same picker and crop step as Browse files); on the Pixel 8

### Slice 9 on the Pixel 8 (2026-12-01, the user, debug build `de25342`)

- Passed: TalkBack reads the lorebook detail picture as "Change picture, button"; Choose from photos works for a character; Use default picture doesn't show in Edit
