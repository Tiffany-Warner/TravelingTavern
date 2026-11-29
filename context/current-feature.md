# Current Feature

Latest message row redesign — `0.1.23` (branch `fix/latest-actions-layout`)

## Status

**Built and checked on the emulator, not committed.** The 0.1.22 row (icons on their own line under the name and swipe counter) didn't work on the Pixel. New layout, user decision 2026-11-29 ("A"): one action line right under the latest message's card, Regenerate / Continue on the left and SillyTavern's swipe arrows and counter on the right (‹ 2/2 ›), the name on its own line below. Spec: `context/specs/phase1-7-chat-screen-spec.md` → Swipes, Latest message actions (Look), and the redesign note under the 2026-11-29 decision.

After the commit the branch is pushed unmerged; the merge into `dev` waits for the code review.

Next version numbers: 1.8, 1.10 and 1.11 each take the next free number when they start (`0.1.24` on).

## Items

- [x] Inspect SillyTavern's swipe elements on the live page (test install); findings in the 1.7 spec
- [x] `clean-theme.css` only: `.last_mes` grid (icons | space | ‹ | counter | ›), `.swipeRightBlock` as `display: contents`, fixed 48px arrow slots, message shrinks to its card (max 85%), name on row 3; your own message: only Regenerate at the right edge
- [x] Spacing about 8px card → action line, about 14px action line → name; the name never overlaps the icons and takes its own taps (opens the sheet)
- [x] Unchanged: older messages, 48 × 48 targets, icon size and color, no labels, clean mode only, hidden while generating / editing / hidden from AI, the tap re-check, swipes never generate
- [x] Version `0.1.23`, `versionCode` 51
- [x] Device check on the emulator (API 37) against the test install
- [ ] Commit (ask first), push the branch unmerged; merge after the code review

## Decisions while building

1. The right arrow on the last reply stays `display: none`: SillyTavern's swipe gesture checks jQuery `:visible`, which counts `visibility: hidden` as visible, so hiding it that way would let the gesture generate. The slot is kept by a fixed 48px grid column instead
2. `.swipeRightBlock` becomes `display: contents`, so SillyTavern's own right arrow and counter sit on the message's grid (moved by CSS, never cloned)
3. The latest character message shrinks to its card (`fit-content`, max 85%), so the swipes end at the card's right edge; with a short card they end at the action line's own width
4. Spacing: the action line is drawn 6px higher (over the card's bottom padding, so a tap at the card's very bottom edge can hit an icon) and the name 6px, to the targets' bottom edge (no overlap); the name is a real element (`.tt-latest-name`) so a tap on it opens the sheet (decision 11)
5. On your own message the name moves up only while Regenerate shows; with an empty action line (hidden from AI, editing, generating) it stays 4px under the card like older messages
6. Long names wrap (`overflow-wrap: anywhere`)
7. `bridge.js` already keeps the row inside the latest `.mes`; its changes are the background fix (10) and the name element (11)
8. Reviewer findings: `0.1.23` was still claimed by 1.11 in the schema and its spec (now "next free number"); the character's name was checked not to slide into the card while generating, editing or hidden from AI (the left arrow's box keeps the line open); arrows and counter get `z-index: 1` so the 6px overlap with the card swipes; the icons' grid placement is scoped to `.last_mes`
9. Swipe arrows and counter at full opacity on the latest message (SillyTavern dims them to 0.3, the counter to 0.7 on the last reply: dark gray on black; user request). Hidden arrows stay hidden (SillyTavern's `opacity: 0 !important`)
10. SillyTavern's transparent placeholder background counts as no background (user decision, option A, own commit): its gray scrim gave 2.9:1 in light mode. The flag now reads #bg1's inline value, since the computed one lags during SillyTavern's 0.375s fade
11. A tap on the name never reaches Regenerate / Continue (user request, own commit): the name no longer overlaps the targets, and on the latest message it's a real element (`.tt-latest-name`, added by `bridge.js`). The `::after` name wasn't a tap target, so Chrome's touch adjustment moved taps on its top half to the button above even with `pointer-events: none` off

## History

### 2026-11-29 — Latest message row redesign — `0.1.23`
- Latest message: one action line under the card (Regenerate / Continue left, SillyTavern's ‹ counter › right, ending at the card's edge), name below; your own message: Regenerate at the right edge. CSS only (user decision "A" after testing 0.1.22 on the Pixel)
- SillyTavern's real arrows and counter moved onto the message grid (`.swipeRightBlock` → `display: contents`), fixed 48px arrow slots so the counter never moves, at full opacity (SillyTavern's 0.3 / 0.7 was hard to read on dark); the last reply's right arrow stays `display: none` because the swipe gesture's jQuery `:visible` check counts `visibility: hidden` as visible
- SillyTavern's transparent placeholder background (`__transparent.png`) counts as no background: light theme without a picture is off-white, no longer a gray scrim (2.9:1 → 5.0:1); the background flag also no longer lags one change behind #bg1's fade
- A tap on the name opens the sheet, never Regenerate / Continue: the name sits under the targets (about 14px gap) and is a real element on the latest message, since Chrome's touch adjustment moved taps on the `::after` name to the button above. Gotcha: the action line overlaps the card's bottom 6px of padding
- Verified on an emulator (API 37) against the test install: 1, 2 and 4 swipes, gesture, taps on the name (top, middle, bottom; character and your own), long name, your own message, untouched greeting, light and dark, picture background; not verified: Pixel 8. `versionCode` 51
