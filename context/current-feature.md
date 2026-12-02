# Current Feature

Chore: final code sweep before 1.0.0 — `0.1.45` (branch `chore/final-code-sweep`) — **Completed**

## Status

**Completed (2026-12-02):** all four cleanups done, one commit each; checked on the emulator against the test install.

## Goal

Four cleanups before 1.0.0, one commit each, with no behavior change. `versionCode` 73.

- **Comments without doc references:** every KDoc and code comment in `app/src` (Kotlin, `bridge.js`, `st-selectors.js`, `clean-theme.css`, XML) and `app/build.gradle.kts` says what the code does and why. Spec and phase numbers, requirement and decision ids, review and slice names, doc file names and decision dates go; SillyTavern versions, function names and source files the code mirrors stay (`coding-standards.md` → Quality)
- **Timeouts as `Duration`:** every Long-millisecond timeout or delay constant and its `withTimeout` / `withTimeoutOrNull` / `delay` becomes a `kotlin.time.Duration` with the same value, without the `_MS` suffix. APIs that take only a Long get `.inWholeMilliseconds` at the call. Added to `coding-standards.md`
- **Annotation target warning (KT-73255):** `-Xannotation-default-target=param-property` once in the app's Kotlin compiler options, so Hilt qualifiers such as `@ApplicationContext` on constructor properties stop warning
- **WebView feature-check lint warnings:** each `WebViewCompat` feature call sits behind a `WebViewFeature.isFeatureSupported(...)` check lint can see, in the same function

## Known limits

- Not checked on the Pixel 8

## History

- **Final code sweep (`0.1.45`):** comments in `app/src`, `clean-theme.css`, XML and `build.gradle.kts` say what the code does, without spec numbers, ids, review names or decision dates (SillyTavern, extension and library versions kept); every Long-millisecond timeout and delay is a `Duration` (same values; rule added to `coding-standards.md`); `-Xannotation-default-target=param-property` cleared the 20 annotation-target warnings; `BridgeInstaller.registerListener` checks `WEB_MESSAGE_LISTENER` inline, so lint's `RequiresFeature` is gone in debug and release. Checked on the emulator (test install, mock model): connect, open a chat, send one message (reply saved in that chat only), Delete and restart. Not verified: Pixel 8
