# Voice & Video Calls + Super DeutschPath Design Spec

- **Branch**: `feat/voice-video-calls-super` (PR #5)
- **Base**: `main` (`e63ac43`)
- **Date**: 2026-12-30
- **Status**: Approved by user

## Intent & Goals
Bring the expressive live-call, guided coaching, blind-listening, cross-session memory, and "Explain My Answer" mechanics of 2025–2026 Super Duolingo (Video Call with Lily + Falstaff Guided Calls) to **DeutschPath**, 100% offline-first and optimized for 6 GB RAM Android devices (minSdk 26, compileSdk/targetSdk 37).

### Approved Product Decisions
- **Approach A**: Native 60fps Jetpack Compose `Canvas` animated character renderer with zero APK video bloat.
- **Dual Original Personas**:
  - **Klara** (*Berlin spontaneous video call*, dry wit): defaults to **`CaptionVisibilityMode.BLURRED_GERMAN`** (German hidden behind blur + API 26–37 frosted scrim, tap to peek per turn). Reply suggestions tucked behind an optional `Hint` toggle.
  - **Bruno** (*Munich guided coach call*, warm & encouraging): defaults to **`CaptionVisibilityMode.GERMAN_ONLY`** (German visible, English hidden) with 3 CEFR-matched scaffolding chips rendered directly.
- **Cross-Session Learner Memory**: Local Room table (`learner_memory_facts`, capped at 30 recent facts) storing facts extracted deterministically from user turns (name, city, job, hobby, pet, favorite food/drink), woven into future openings/replies, and fully inspectable & deletable in Profile.
- **Non-Interrupting Post-Call Scorecard**: Live turns stay conversational with a subtle badge counting saved grammar tips. On **End Call** or after the persona's **Closer** turn (`targetTurns = 5`), show XP earned, Call Streak, newly unlocked milestones, Avg Pronunciation %, Blind Listening badge, newly learned facts (deletable), full tap-to-replay transcript with inline `"You said → Natural German"` corrections, and 1-tap Save corrections to SRS.
- **Radio Blind Listening**: `Hide DE` / `Show DE` toggle with blurred + frosted tap-to-peek lines, `TtsEvent.sessionId` filtering via `speakTracked()`, `ON_PAUSE` cleanup, and `BLIND_LISTENER` achievement.
- **Explain My Answer**: Expandable structured breakdown card (`Rule`, `Why`, `Example`, `Memory Tip`) in `LessonPlayerScreen` for both right and wrong answers, powered by Gemini Nano / LiteRT with deterministic `ExplainMyAnswerUseCase` fallback.
- **Call Streaks & Milestones**: Track `callStreakDays`, `longestCallStreakDays`, `totalCallsCompleted`, `blindCallsCompleted`, `totalCallMinutes` plus 5 new achievements (25 total): `FIRST_VIDEO_CALL`, `CALL_STREAK_3`, `CALL_STREAK_7`, `BLIND_LISTENER`, `TEN_CALLS`.

## Non-Goals & Anti-Goals
- No cloud API dependencies or telemetry.
- No large bundled `.mp4` avatar clips (0 MB added media assets).
- No mid-sentence grammar interruption during live calls.
- Never rely on `Modifier.blur()` alone on API 26–30; always pair with an opaque/frosted tap-to-peek scrim overlay.

## Approaches Considered
1. **Approach A — Native Compose Animated Video-Call Stage + Offline Dual-Persona Engine (Selected)**: 60fps reactive Canvas avatar driven by TTS pulse & mic `rmsDb`, zero APK bloat, 100% offline, instant responsiveness.
2. **Approach B — Looping Pre-Rendered `.mp4` Clips via Media3**: 15–30 MB asset bloat, higher battery/decoder contention during simultaneous mic + STT + TTS, visible loop seams.
3. **Approach C — Audio-Only Roleplay Polish**: Misses expressive video-call presence, dual Klara/Bruno personalities, and cross-session memory.

## Persistence & Compatibility
- Room schema **v2 → v3** (`MIGRATION_2_3`): adds `call_sessions` (index `epochDay`) and `learner_memory_facts` (unique index `factKey`), verified line-by-line against exported `schemas/.../3.json`.
- Backup schema **v3** (`CURRENT_SCHEMA_VERSION = 3`): adds `callSessions` and `learnerMemoryFacts` with full backward compatibility for v1 & v2 JSON imports and strict sanitization/clamping.
- Every audio/STT screen (`VoiceVideoCall`, `RadioEpisode`, `RoleplaySession`) stops its audio on `ON_PAUSE` only. The speech engines are shared, and Navigation 3 disposes the old screen about 700 ms after the next one starts, so a stop in `onDispose` or `onCleared()` would cut off the next screen.
