# Current Feature

1.6d Lorebook pictures — `0.1.36` (branch `feature/lorebook-pictures`)

## Status

**In progress: slices 1–4 committed (character pictures, photos, the lorebook detail Retry fix, the entry editor's re-read), each checked on the emulator against the test install; slice 5 (Browse files, below) built and checked on the emulator against the test install, not committed yet.** Then the user checks pictures and photos on the Pixel 8 before the merge.

## Goal

An optional picture per lorebook, shown as its cover on the Lorebooks grid: a character's picture or a photo from the phone. No picture keeps today's neutral book tile. App only; nothing is installed on the desktop. In 1.0.0 (user decision, 2026-12-01: the Lorebooks screen is too plain). `versionCode` 64.

Spec: `context/specs/phase1-6d-lorebook-pictures-spec.md` (LP1–LP19; Decisions Q1: in the lorebook file, Q2: a picture only when chosen, Q3: no detail banner, Q4: 1.0.0 / `0.1.36`, Q5: one version, two slices, plus the detail Retry fix as slice 3, Q7, the entry editor's re-read as slice 4, Q8, and Browse files as slice 5, Q9).

- **Storage:** `extensions.travelingtavern.picture` in the lorebook file: `{ type: "character", avatar }` or `{ type: "image", path }`. One key only: read, change, write on the freshly loaded lorebook through SillyTavern's own `loadWorldInfo` / `saveWorldInfo`; every other field stays as it was
- **Reading:** the bridge's `lorebooks` message carries each lorebook's stored `picture`; the app checks it (`LorebookPictureMapper`). Missing, malformed or unknown → no picture
- **Showing:** grid cover 4:3: a character picture cropped from the top (top-center), a photo center-cropped; a character picture uses the Characters grid's versioned address; a missing character or a file that won't load → the book tile
- **Choosing:** lorebook detail ⋮ → Picture → sheet: Choose photo (slice 2) / Browse files (slice 5) / Use a character's picture (attached characters first) / Remove picture (only when set, always after `ConfirmDeleteDialog`)
- **Writes:** bridge `setLorebookPicture` through `BridgeClient.run()` (lease pre-check); `ok` only once a re-read shows the new value; a lorebook deleted elsewhere answers `notFound` and isn't recreated. Failures: a snackbar, the old picture stays
- **Slice 2 (photos):** Android photo picker, shrink to 1024 px JPEG, `POST /api/images/upload` into `tt-lorebooks`, replace deletes the old file after the new one is saved, deleting a lorebook deletes its photo ("Its picture is deleted too")
- **Slice 3 (Retry fix):** the lorebook detail screen reads its entries again each time a fresh page reports ready (never on the ready flag's current value), keeping loaded entries on screen meanwhile (also when only that re-read fails). Retry reloads the page and shows Loading; the read comes from that fresh ready, bounded by the 15 s page-ready limit (then "Couldn't load this lorebook." again). The ready signal reaches the screen through `LorebookRepository`. No lease, extension, `bridge.js` or other-screen changes; other screens with the same pattern are listed in the 1.6b spec's Notes
- **Slice 4 (entry editor re-read):** the lorebook entry editor reads its entry again when a fresh page reports ready, only while it shows "Couldn't load this entry." (never while editing, so typing is never overwritten). Same branch and version (user, 2026-12-01). The persona editor, Edit character and API models get the same later (`project-schema.md` → Later)
- **Slice 5 (Browse files, LP19):** the photo picker shows only photos and screenshots, so images in Downloads, Documents or other folders couldn't be chosen. "Browse files" next to Choose photo opens the system file browser (`ACTION_OPEN_DOCUMENT`, `image/*`, no new permission) and goes through the same shrink and upload. The persona editor gets a Browse files button next to Change picture through the same shared helper (`ui/components/ImagePickers.kt`). Same branch and version (user, 2026-12-01)

## Known limits

- Deleting a lorebook outside the app's Lorebooks screen (desktop or full SillyTavern) leaves its photo in `user/images/tt-lorebooks` (`project-schema.md` → Later: clean up unused lorebook photos)
- If the page becomes ready while an entry read is still running and that read fails, the entry editor waits for Retry

## History

- **Slice 5 (Browse files):** the photo picker shows only photos and screenshots; Browse files (`ACTION_OPEN_DOCUMENT`, images only) in the Picture sheet and the persona editor, through a shared `rememberImagePickers` helper, reaches Downloads and other folders, same shrink and upload. Checked on the emulator with an image in Download (spec → Device pass). Create / Edit character keep the photo picker only (`project-schema.md` → Later)
- **Slice 4 (entry editor re-read):** the lorebook entry editor reads its entry again on a fresh page ready, only while showing its load error, so a load that failed while parked recovers after Use here; typing is never replaced. Checked on the emulator with a Chrome tab holding the lease (a parked restore, and typed text through a takeover). The persona editor, Edit character and API models: `project-schema.md` → Later
- **Slice 3 (Retry fix):** the lorebook detail screen stuck on "Couldn't load this lorebook." after Use here: the first load ran while the page was parked (no ready, 10 s timeout), nothing read again after Use here, and Retry asked the page being replaced (the ready flag stays true until the reload starts). Now it reads again on every fresh page ready, and Retry waits for the new page (15 s bound). Checked on the emulator with a Chrome tab holding the lease; other screens' findings in the 1.6b spec's Notes
- **Slice 2 (photos):** Choose photo (photo picker, 1024 px JPEG through the persona encoder), upload into `tt-lorebooks`, replace / remove / switch to a character delete the old photo after the save, deleting a lorebook deletes its photo. Only paths in the app's own folder are shown or deleted, and a photo another lorebook still shows is kept (spec → Slice 2 check). Checked on the emulator against the test install, light and dark (spec → Device pass)
- **Slice 1 (character pictures):** storage, reading, grid cover, Picture sheet without Choose photo, Remove with its dialog, tests. Checked on the emulator against the test install (spec → Device pass). Kept across an app entry edit, a desktop entry edit, a desktop rename and an export / import
