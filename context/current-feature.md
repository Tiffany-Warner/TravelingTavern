# Current Feature

Fix: audit findings — `0.1.38`–`0.1.40` (branch `fix/audit-findings`) — **In progress**

## Status

**In progress (2026-12-02):** slice 1 done (wrong chat after opening one during another chat's reply). Slice 2 (the four Medium findings, one commit each) in progress: Back asking before discarding edits and the deep link done. Audit reports stay local (`context/audits/`, gitignored).

## Goal

Fix what the 2026-12-01 app audit found, one slice at a time; each fix is described here once it's made, with its own patch version. `versionCode` 68.

- **Slice 1, wrong chat after opening one during another chat's reply:** SillyTavern ignores a character switch while a reply generates or a chat saves, and Chat showed the page anyway, so its name could sit over another character's chat where Send or Restart chat would act. Chat now reveals the page only when it shows this character; while another chat's reply generates it shows a cover ("Another chat is still writing a reply. This chat opens when it's done.", Stop that reply, Open full SillyTavern) and opens when the reply ends. The bridge switches only once SillyTavern would accept it, and every chat write names the screen's character, refused (`stale`) when the page shows another. Details in the 1.7 spec's Notes
- **Slice 2, Back asks before discarding edits (`0.1.39`):** the lorebook entry editor and the persona editor left at once on Back, throwing away whatever was typed. Back (top bar or system) with unsaved changes now asks "Discard changes?" (or "Discard this entry / persona?" for a new one) with Discard / Keep editing, like Create character; nothing changed, or a save already on its way, still just leaves. One shared `DiscardChangesDialog`
- **Slice 2, deep link (`0.1.40`):** the chat deep link was `BROWSABLE`, so a link on any web page could open the app into a chosen chat, switching the chat SillyTavern has open; it no longer is. A link (or a back-stack Chat) for a character SillyTavern doesn't have now says "This character no longer exists." with Back, instead of "Couldn't open this chat." with a Retry that reloads the page for nothing. Details in the 1.7 spec's Deep link section

## Known limits

- Not checked on the Pixel 8

## History

- **Slice 1, wrong chat during another chat's reply (`0.1.38`):** Chat reveals the page only once it shows the screen's character; a cover with Stop while another chat's reply generates; the bridge waits until SillyTavern would switch and refuses chat writes for another character (`stale`). Cause: SillyTavern ignores a switch while `is_send_press` or `isChatSaving` is set, also right at a reply's end. Not verified: Pixel 8
- **Back asks before discarding edits (`0.1.39`):** lorebook entry and persona editors ask "Discard changes?" on Back with unsaved changes; new shared `DiscardChangesDialog` (Create character and API connections still have their own copies). Not verified: Pixel 8
- **Deep link (`0.1.40`):** removed `BROWSABLE` from the chat deep link; new Chat state `NotFound` ("This character no longer exists." + Back) when an open fails and the loaded library lacks the id. Not verified: Pixel 8
