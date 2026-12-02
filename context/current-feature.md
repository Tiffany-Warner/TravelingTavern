# Current Feature

Fix: audit findings — `0.1.38`–`0.1.44` (branch `fix/audit-findings`) — **In progress**

## Status

**In progress (2026-12-02):** slice 1 done (wrong chat after opening one during another chat's reply). Slice 2 (the four Medium findings, one commit each) in progress: all four fixes done (Back asking before discarding edits, the deep link, one-shot events, the release build in CI), plus two follow-ups: a lorebook opening on return, and one shared discard dialog. Audit reports stay local (`context/audits/`, gitignored).

## Goal

Fix what the 2026-12-01 app audit found, one slice at a time; each fix is described here once it's made, with its own patch version. `versionCode` 72.

- **Slice 1, wrong chat after opening one during another chat's reply:** SillyTavern ignores a character switch while a reply generates or a chat saves, and Chat showed the page anyway, so its name could sit over another character's chat where Send or Restart chat would act. Chat now reveals the page only when it shows this character; while another chat's reply generates it shows a cover ("Another chat is still writing a reply. This chat opens when it's done.", Stop that reply, Open full SillyTavern) and opens when the reply ends. The bridge switches only once SillyTavern would accept it, and every chat write names the screen's character, refused (`stale`) when the page shows another. Details in the 1.7 spec's Notes
- **Slice 2, Back asks before discarding edits (`0.1.39`):** the lorebook entry editor and the persona editor left at once on Back, throwing away whatever was typed. Back (top bar or system) with unsaved changes now asks "Discard changes?" (or "Discard this entry / persona?" for a new one) with Discard / Keep editing, like Create character; nothing changed, or a save already on its way, still just leaves. One shared `DiscardChangesDialog`
- **Slice 2, deep link (`0.1.40`):** the chat deep link was `BROWSABLE`, so a link on any web page could open the app into a chosen chat, switching the chat SillyTavern has open; it no longer is. A link (or a back-stack Chat) for a character SillyTavern doesn't have now says "This character no longer exists." with Back, instead of "Couldn't open this chat." with a Retry that reloads the page for nothing. Details in the 1.7 spec's Deep link section
- **Slice 2, one-shot events (`0.1.41`):** most screens got "saved", "close" and "failed" through a `SharedFlow`, which drops what is sent while nothing collects, so a save that finished during a rotation could leave the editor open with Save spinning. Those ViewModels (and Chat's tap results, such as Copy) now use a buffered `Channel`, as Create character and API connections already did; Chat's reply notices and tab reselect keep `SharedFlow` on purpose (`coding-standards.md` → Coroutines). Every screen closed by such an event pops only while it is still on top, so a second close (Back during a save, then the save's own close) can't also close the screen underneath
- **Slice 2, release build (`0.1.42`):** CI built, tested and linted only debug, so problems that show only in the release build 1.0.0 ships would first appear on release day. CI now also runs `assembleRelease lintRelease`. Release signing reads the gitignored `keystore.properties` and builds unsigned without it (CI). Minify stays off, now as a stated choice. The 1.0.0 end-to-end test runs on the signed release build
- **Slice 2, lorebook opening on return (`0.1.43`):** with the one-shot events kept until a screen collects them, a lorebook created just before leaving the Lorebooks tab opened when you came back. The new lorebook now opens only while the Lorebooks screen is showing; leaving it (another tab or screen, not a rotation) drops it
- **Slice 2, one discard dialog (`0.1.44`):** Create character, Edit character and API connections use the shared `DiscardChangesDialog` instead of their own copies; text and behavior are unchanged

## Known limits

- Not checked on the Pixel 8
- One-shot events: an event handed to the screen in the very frame a rotation cancels its collector can still be lost (the same narrow window Create character and API connections already had)

## History

- **Slice 1, wrong chat during another chat's reply (`0.1.38`):** Chat reveals the page only once it shows the screen's character; a cover with Stop while another chat's reply generates; the bridge waits until SillyTavern would switch and refuses chat writes for another character (`stale`). Cause: SillyTavern ignores a switch while `is_send_press` or `isChatSaving` is set, also right at a reply's end. Not verified: Pixel 8
- **Back asks before discarding edits (`0.1.39`):** lorebook entry and persona editors ask "Discard changes?" on Back with unsaved changes; new shared `DiscardChangesDialog`. Not verified: Pixel 8
- **Deep link (`0.1.40`):** removed `BROWSABLE` from the chat deep link; new Chat state `NotFound` ("This character no longer exists." + Back) when an open fails and the loaded library lacks the id. Not verified: Pixel 8
- **One-shot events (`0.1.41`):** editors, Personas, Lorebooks, lorebook detail, Chats, Characters, Connect and Chat's tap results send one-shot events through a buffered `Channel`; `popIfTop` in the NavHost for every screen a `Channel` closes (replaces Edit character's `dropUnlessResumed`, which could drop a close arriving before the entry is resumed after a rotation). The rotation race itself is covered by unit tests only (too narrow to hit by hand). Not verified: Pixel 8
- **Release build (`0.1.42`):** CI step `assembleRelease lintRelease`; release `signingConfig` from `keystore.properties` (unsigned without it); minify off by choice. Checked: unsigned without the file, signed with a throwaway keystore (`apksigner verify`). Not installed or run: it can't replace the debug install without uninstalling it
- **Lorebook opening on return (`0.1.43`):** `LorebooksViewModel` sends the new lorebook only while the screen is showing (`onScreenShown` / `onScreenLeft` from a `DisposableEffect`, ignoring a configuration change) and drops a queued one on leaving. Not verified: Pixel 8
- **One discard dialog (`0.1.44`):** the private discard dialogs in Create character and API connections replaced by `DiscardChangesDialog` (identical text, buttons and dismissal); their six now-unused strings deleted. Checked on the emulator: Back with changes on Create, Edit character and API connections. Not verified: Pixel 8
