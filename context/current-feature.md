# Current Feature

1.6d Lorebook pictures — `0.1.36` (branch `feature/lorebook-pictures`)

## Status

**In progress: slice 1 (character pictures) and slice 2 (photos) committed and checked on the emulator against the test install.** Next: slice 3, the lorebook detail Retry fix (see Known bugs), then the user checks pictures and photos on the Pixel 8 before the merge.

## Goal

An optional picture per lorebook, shown as its cover on the Lorebooks grid: a character's picture or a photo from the phone. No picture keeps today's neutral book tile. App only; nothing is installed on the desktop. In 1.0.0 (user decision, 2026-12-01: the Lorebooks screen is too plain). `versionCode` 64.

Spec: `context/specs/phase1-6d-lorebook-pictures-spec.md` (LP1–LP18; Decisions Q1: in the lorebook file, Q2: a picture only when chosen, Q3: no detail banner, Q4: 1.0.0 / `0.1.36`, Q5: one version, two slices).

- **Storage:** `extensions.travelingtavern.picture` in the lorebook file: `{ type: "character", avatar }` or `{ type: "image", path }`. One key only: read, change, write on the freshly loaded lorebook through SillyTavern's own `loadWorldInfo` / `saveWorldInfo`; every other field stays as it was
- **Reading:** the bridge's `lorebooks` message carries each lorebook's stored `picture`; the app checks it (`LorebookPictureMapper`). Missing, malformed or unknown → no picture
- **Showing:** grid cover 4:3: a character picture cropped from the top (top-center), a photo center-cropped; a character picture uses the Characters grid's versioned address; a missing character or a file that won't load → the book tile
- **Choosing:** lorebook detail ⋮ → Picture → sheet: Choose photo (slice 2) / Use a character's picture (attached characters first) / Remove picture (only when set, always after `ConfirmDeleteDialog`)
- **Writes:** bridge `setLorebookPicture` through `BridgeClient.run()` (lease pre-check); `ok` only once a re-read shows the new value; a lorebook deleted elsewhere answers `notFound` and isn't recreated. Failures: a snackbar, the old picture stays
- **Slice 2 (photos):** Android photo picker, shrink to 1024 px JPEG, `POST /api/images/upload` into `tt-lorebooks`, replace deletes the old file after the new one is saved, deleting a lorebook deletes its photo ("Its picture is deleted too")

## Known bugs

- Lorebook detail Retry after Use here asks for entries before the page is ready, so it never recovers; Back and reopen works. Not caused by 1.6d; fixed as slice 3 of this branch, before the merge (user, 2026-12-01)

## History

- **Slice 2 (photos):** Choose photo (photo picker, 1024 px JPEG through the persona encoder), upload into `tt-lorebooks`, replace / remove / switch to a character delete the old photo after the save, deleting a lorebook deletes its photo. Only paths in the app's own folder are shown or deleted, and a photo another lorebook still shows is kept (spec → Slice 2 check). Checked on the emulator against the test install, light and dark (spec → Device pass)
- **Slice 1 (character pictures):** storage, reading, grid cover, Picture sheet without Choose photo, Remove with its dialog, tests. Checked on the emulator against the test install (spec → Device pass). Kept across an app entry edit, a desktop entry edit, a desktop rename and an export / import
