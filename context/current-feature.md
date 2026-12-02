# Current Feature

Fix: audit findings — `0.1.38` (branch `fix/audit-findings`) — **In progress**

## Status

**In progress (2026-12-01):** slice 1 done (wrong chat after opening one during another chat's reply). Slice 2 next. Audit reports stay local (`context/audits/`, gitignored).

## Goal

Fix what the 2026-12-01 app audit found, one slice at a time; each fix is described here once it's made. `versionCode` 66.

- **Slice 1, wrong chat after opening one during another chat's reply:** SillyTavern ignores a character switch while a reply generates or a chat saves, and Chat showed the page anyway, so its name could sit over another character's chat where Send or Restart chat would act. Chat now reveals the page only when it shows this character; while another chat's reply generates it shows a cover ("Another chat is still writing a reply. This chat opens when it's done.", Stop that reply, Open full SillyTavern) and opens when the reply ends. The bridge switches only once SillyTavern would accept it, and every chat write names the screen's character, refused (`stale`) when the page shows another. Details in the 1.7 spec's Notes

## Known limits

- Not checked on the Pixel 8

## History

- **Slice 1, wrong chat during another chat's reply (`0.1.38`):** Chat reveals the page only once it shows the screen's character; a cover with Stop while another chat's reply generates; the bridge waits until SillyTavern would switch and refuses chat writes for another character (`stale`). Cause: SillyTavern ignores a switch while `is_send_press` or `isChatSaving` is set, also right at a reply's end. Not verified: Pixel 8
