# DeutschPath 2026 Duolingo-Inspired Expansion Design

**Date:** 2026-12-29
**Status:** Approved (phased delivery)
**Branch:** `feat/duolingo-2026-expansion`

## Intent & Goals
Expand DeutschPath from a 3-section, 6-unit, 2-pack A1 prototype into a comprehensive, offline-first, Duolingo-inspired German curriculum aligned with Goethe-Institut CEFR A1–B1 standards and December 2026 Android standards (Material 3 Expressive, Navigation 3, Room v2, Media3 `1.11.2` Compose).

- **Curriculum:** 5 CEFR-aligned sections, 18 units, 54 lessons, 270+ exercises, 300+ IPA-annotated vocabulary items, 18 grammar guidebooks, 22 interactive reading stories, 15 DeutschRadio audio episodes, 12 VideoLesson entries with bilingual subtitles and mid-video checkpoints, and 15 real-life roleplay adventures.
- **Modular offline packs (5):** Bundled Core (`pack_a1_core` v2: Sections 1–2, Units 1–8), Traveler Bridge (`pack_a2_bridge` v2: Section 3, Units 9–11), Navigator A2 (`pack_a2_navigator` v1: Section 4, Units 12–15), Champion B1 (`pack_b1_champion` v1: Section 5, Units 16–18), and Bonus Immersion Media (`pack_immersion_media` v1: standalone stories, radio, and cultural videos).
- **Engagement & Scoring:** DeutschPath Score (0–130) alongside CEFR readiness, Daily Quests (3 goals/day with atomic XP claim), 18 achievements, Match Blitz timed matching game, Mistakes Lab, Voice-Call roleplay mode, and expanded 20-drill Speaking & Shadowing Lab.
- **Offline Video:** Compact, locally bundled H.264 `.mp4` clips played via AndroidX Media3 `1.11.2` (`media3-exoplayer` + `media3-ui-compose` `PlayerSurface`) with synchronized tap-to-translate subtitles, 0.75×/1×/1.25× speed, and checkpoint questions.

## Non-Goals & Constraints
- No external streaming servers or mandatory cloud dependencies; core learning and media work fully offline on 6 GB RAM phones (`minSdk 26`, `compileSdk 37`, `targetSdk 37`).
- Preserve all existing unit IDs (`unit_1`..`unit_6`), lesson IDs, story IDs, roleplay scenario IDs, Room v1 user data via explicit `MIGRATION_1_2`, and Backup v1 import compatibility.
- Keep `pack_a1_core` and optional JSON packs compact (< 1 MB total JSON) and retain `JournalMode.TRUNCATE` for Auto Backup single-file safety.

## Approaches Considered
1. **Self-contained offline packs + local Media3 video clips (Selected):** Zero backend dependency, instant offline playback, predictable RAM/APK footprint, full Room migration and backup integrity.
2. **Remote-streamed video packs with download caching:** Enables longer live-action media but requires external hosting, breaks offline-first UX before download, and complicates privacy/offline guarantees.

## Architecture (4 Phases)
- **Phase 1 — Foundation & Content:** `:core:model`, `:core:domain`, `:core:data` (Room v1→v2, Backup v2, 5 full curriculum packs, Score 0–130, Quests, 15 roleplays, A2/B1 grammar tutor rules) + unit tests.
- **Phase 2 — Expressive Path & Quests UI:** Winding stepping-stone S-curve path, 5 section color palettes, Section Switcher sheet, Score 0–130 HUD, Daily Quests card, Profile 5-pack manager.
- **Phase 3 — Offline Video & DeutschRadio:** Media3 `1.11.2` Compose `VideoLessonScreen`, compact local `.mp4` clips generated via on-device `MediaCodec`/`MediaMuxer`, and `RadioEpisodeScreen` audio show player.
- **Phase 4 — Practice Hub 2.0, Games & Release Verification:** `MatchBlitzScreen`, Voice-Call roleplay mode, 20 shadowing drills, Mistakes Lab, Robolectric + live `Pixel_7` emulator regression/fuzz/perf tests, `comment-sicko` + independent `poteto-agent` audits, and PR merge to `main`.
