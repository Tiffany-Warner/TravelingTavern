# Current Feature

Chore: final code sweep before 1.0.0 — `0.1.45` (branch `chore/final-code-sweep`) — **In progress**

## Status

**In progress (2026-12-02):** comments done; timeouts as `Duration` done; annotation target done; WebView feature checks done. Emulator smoke test next.

## Goal

Four cleanups before 1.0.0, one commit each, with no behavior change. `versionCode` 73.

- **Comments without doc references:** every KDoc and code comment in `app/src` (Kotlin, `bridge.js`, `st-selectors.js`, `clean-theme.css`, XML) and `app/build.gradle.kts` says what the code does and why. Spec and phase numbers, requirement and decision ids, review and slice names, doc file names and decision dates go; SillyTavern versions, function names and source files the code mirrors stay (`coding-standards.md` → Quality)
- **Timeouts as `Duration`:** every Long-millisecond timeout or delay constant and its `withTimeout` / `withTimeoutOrNull` / `delay` becomes a `kotlin.time.Duration` with the same value, without the `_MS` suffix. APIs that take only a Long get `.inWholeMilliseconds` at the call. Added to `coding-standards.md`
- **Annotation target warning (KT-73255):** `-Xannotation-default-target=param-property` once in the app's Kotlin compiler options, so Hilt qualifiers such as `@ApplicationContext` on constructor properties stop warning
- **WebView feature-check lint warnings:** each `WebViewCompat` feature call sits behind a `WebViewFeature.isFeatureSupported(...)` check lint can see, in the same function

## Known limits

## History
