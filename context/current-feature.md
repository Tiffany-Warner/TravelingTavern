# Current Feature

Latest message actions — `0.1.22` (branch `feature/latest-message-actions`)

## Status

**Done: committed on `feature/latest-message-actions` and merged into `dev`.** A follow-up to 1.7: Regenerate and Continue move out of the message actions sheet and become two small icons under the latest message. Everything else in the sheet (Copy, Edit, Branch, Hide / Show, Delete) stays. Spec: `context/specs/phase1-7-chat-screen-spec.md` → Latest message actions, and its 2026-11-29 decision in Notes.

Next version numbers: 1.8, 1.10 and 1.11 each take the next free number when they start (`0.1.23` on).

## Items

- [x] `bridge.js`: a row of `<button>`s inside the latest `.mes`, refreshed by `refreshChatDecorations()`; posts `latestActionTapped { messageId, sendDate, action }`; clean mode only (also refreshed when clean mode is switched); removed while generating
- [x] `clean-theme.css`: on the message's side, on its own line right under the name and swipe counter (moved up 8px, icon at the top of its 48 × 48 target, arrows stacked above the row); hidden when hidden from AI or open in the editor (CSS: SillyTavern fires no event for either)
- [x] Kotlin: `BridgeMessage.LatestActionTapped` (unknown action / malformed → dropped and logged), `ChatSessionRepository.latestActionTaps`, `runAction(messageId, sendDate, action)`, `ChatViewModel` runs it through the existing action path; taps ignored while one is in flight and, after an ok answer, until the generation starts (at most 3 s)
- [x] `GetMessageActionsUseCase`: no Regenerate / Continue; `canRegenerate` / `canContinue` removed from `TappedMessage` and `messageTapped` (no reader left)
- [x] Tests: `GetMessageActionsUseCaseTest`, `ChatViewModelTest`, `BridgeMessageParserTest`, `ChatSessionRepositoryImplTest`, `ChatContentTest` (sheet)
- [x] Spec updated; version `0.1.22`, `versionCode` 50
- [x] Device check on the emulator (API 37) against the test install
- [x] Commit, push, merge into `dev`

## Decisions while building

1. Row inside the latest `.mes`, not a sibling: swipes re-render the message in place, delete mode removes sibling `div`s after a message, and SillyTavern finds messages by `.mes` / `[mesid]`
2. Hidden-from-AI and editing handled in CSS (`[is_system="true"]`, `:has(#curEditTextarea)`), not new events: SillyTavern emits none when hiding or opening the editor
3. `runAction` takes `messageId` + `sendDate` instead of a `TappedMessage`, so a tap on an icon doesn't need a fake sheet message
4. After an ok answer, the app also waits for the generation to start (max 3 s) before taking another tap: on the emulator a second tap in the ~0.8 s between answer and `generationState` reached the page (SillyTavern's own guard dropped it, but it answered "ok")
5. The bridge renders the row only in clean mode: `clean-theme.css` (which hides it otherwise) is only injected by the app, so Phase 8's headless page would show bare buttons
6. The gap under the name line (user feedback): the line is 48px tall (the left arrow's target, kept by hidden arrows too) with the name centered, and each icon was centered in its 48px target, about 28px in all, no margins. Fixed with `margin-top: -8px` and the icon at the top of its target (about 6px gap); arrows and counter get `z-index: 1` so the 8px overlap stays tappable on the arrow
7. Names stay in clean mode (user decision 2026-11-29)
8. The page re-checks a tap (still the latest message, not hidden, action allowed) before posting, so a row left on a changed message can't generate (reviewer finding; checked on the emulator)

## History

### 2026-11-29 — Latest message actions — `0.1.22`
- Regenerate and Continue are icons under the latest message (page buttons added by `bridge.js`, clean mode only) instead of sheet items; a tap runs the sheet's old `messageAction` path (stale check, N3 snackbar). The sheet keeps Copy, Edit, Branch, Hide / Show, Delete; `canRegenerate` / `canContinue` removed
- Row inside the latest `.mes`; hidden-from-AI and editing hidden by CSS (no SillyTavern events); one tap = one generation (taps wait for the answer and the generation start, max 3 s)
- Gotchas: the name line is 48px tall from the arrows' targets, so the row is pulled up 8px with arrows stacked above; after Write for me SillyTavern leaves the swipe counter hidden (theirs)
- Verified on an emulator (API 37) against the test install with the mock model (layout, swipes, every show / hide rule, not connected, light and dark); not verified: TalkBack reading the icons (names checked in the accessibility tree only), Pixel 8, the rare case where taps are ignored for up to 3 s (a generation that starts and fails before the app sees it). `versionCode` 50
