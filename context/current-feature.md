# Current Feature

Roadmap update for the 2026-11-29 decisions — docs only, no version bump (branch `docs/phase2-vibes`)

## Status

**In progress.** Docs only: no code, no version change. Pushed unmerged for review; no merge into `dev`.

Next version numbers: 1.8, 1.10 and 1.11 each take the next free number when they start (`0.1.24` on).

## Decisions written in (user, 2026-11-29)

1. **Texting style deferred**, very low priority: a character can already be set up for dialogue only, so a separate texting style may not be needed. Kept under Later in the schema; its spec stays, marked deferred
2. **New Phase 2 = Vibes** (roadmap level, not specced): a SillyTavern connection profile plus a name, icon, chips and description kept on the phone. Vibe chip next to the Persona chip → Vibes screen; per-vibe Response length, Creativity, Custom instruction; one preset copy per vibe; six shipped drink-themed vibes. Open for the spec: where the Custom instruction is saved in SillyTavern
3. **Voice notes in Phase 4**, before voice calls: you send voice notes (on-device speech-to-text), replies as voice-note bubbles read by SillyTavern's or Android's TTS, no-narration prompt, cleanup and fallback. Proactive voice notes stay in Phase 8
4. **Chat break** (idea, needs planning) under Later
5. **Versioning after 1.0.0:** each phase a minor bump (Phase 2 Vibes = 1.1.0), fixes and sub-features the patch number, 2.0.0 only for a change that breaks existing setups

## Items

- [x] `project-schema.md`: Phase 2 Vibes, Settings live in SillyTavern, Phase 4, Phase 8 heartbeat, Later
- [x] `phase2-texting-style-spec.md`: deferred banner only
- [x] `coding-standards.md`, `ui-guidelines.md` (Tuning lives elsewhere, Navigation, Screen Map)
- [x] Texting-style references in the 1.7, 1.8 and stale-page specs
- [x] `CLAUDE.md` Versioning, `README.md` roadmap sentence
- [ ] `./gradlew build`, privacy scan, commit (ask first), push the branch unmerged (ask first)
