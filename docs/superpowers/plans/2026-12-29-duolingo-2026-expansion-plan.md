# DeutschPath 2026 Expansion Implementation Plan

> **For agentic workers:** Execute phase-by-phase on `feat/duolingo-2026-expansion`, gating each phase with full unit tests, lint, and review before starting the next phase.

**Goal:** Expand DeutschPath to 5 CEFR sections, 18 units, 5 offline modular packs, 22 stories, 15 DeutschRadio episodes, 12 offline Media3 video lessons, 15 roleplays, Daily Quests, DeutschPath Score (0–130), Match Blitz, and a Duolingo-inspired Material 3 Expressive UI.

**Architecture:** Additive schema/model updates with Room `MIGRATION_1_2`, Backup v1→v2 backward compatibility, standalone `packId`-scoped media rows for bonus Pack 5, and Compose-native Media3 `1.11.2` (`PlayerSurface`) playback for locally bundled MP4 clips.

**Tech Stack:** Kotlin 2.2.10, Jetpack Compose (BOM 2026.09.00), Material 3 Expressive 1.5.0, Navigation 3, Room 2.8.5, Hilt 2.59.2, WorkManager 2.12.0, Kotlinx Serialization 1.10.0, AndroidX Media3 1.11.2.

**Spec:** [2026-12-29-duolingo-2026-expansion-design.md](../specs/2026-12-29-duolingo-2026-expansion-design.md)

## Global Constraints
- `minSdk = 26`, `compileSdk = 37`, `targetSdk = 37`.
- Preserve `unit_1`..`unit_6` IDs, existing 5 roleplay scenario IDs, and existing test assertions.
- Room `JournalMode.TRUNCATE` and explicit `MIGRATION_1_2` matching exported `2.json` schema.
- Total JSON across all 5 packs must stay under 1 MB.
- Zero Kotlin warnings, `No issues found.` in lintDebug, and independent `comment-sicko` + `poteto-agent` verification before PR merge.

## Review Focus
1. Room v1→v2 upgrade preserves existing completions, stories, daily activities, and SRS cards while populating defaults for `radioId`, `videoId`, `roleplayId`, `stories.packId`, and `user_stats.matchBlitzBestScore`.
2. Installing or removing `pack_immersion_media` adds/deletes only Pack 5's stories/radio/video rows without touching Pack 1–4 units.
3. Backup v1 JSON payloads import cleanly into schema v2 with empty defaults for new fields; hostile v2 payloads clamp `matchBlitzBestScore` and deduplicate media/quest IDs.
4. `DatabaseSeeder` re-ingests already-installed packs when catalog `version` increments (`pack_a1_core` v1→v2, `pack_a2_bridge` v1→v2) without clearing user progress tables.
5. `CefrEstimator` keeps A1/A2-Ready results accurate for both 6-unit (core-only) and 18-unit (all packs installed) trees and clamps `duolingoStyleScore` strictly to `0..130`.

---

### Phase 1: Data, Domain, Room v2 & 5 Full Offline Curriculum Packs
- [ ] Create branch `feat/duolingo-2026-expansion` and save design + plan docs.
- [ ] Expand `:core:model` (`CefrLevel.A2`/`B1`, `MediaAndQuestModels.kt`, `LearningUnit` media fields, `StoryDialogue.packId`, `ContentPackPayload` radio/video lists, `AchievementId`, `CefrEstimate.duolingoStyleScore`, `UserProgress` media/game stats, Backup v2).
- [ ] Expand `:core:domain` (`CefrEstimator` 0–130 score + A2/B1 tiers, `RuleBasedGermanTutor` 160+ nouns + dative/`weil` hints + 15 scenarios, `Repositories`, `ComputeDailyQuestsUseCase`, `EvaluateAchievementsUseCase`).
- [ ] Upgrade `:core:data` (Room v2 entities, `MIGRATION_1_2`, DAOs, `ContentPackIngestor`, `DatabaseSeeder` 5-pack catalog + version re-ingest, `RepositoryImpls`, `BackupSanitizer` v1/v2, `DataModule`).
- [ ] Generate all 5 full packs (`pack_a1_core.json`, `pack_a2_bridge.json`, `pack_a2_navigator.json`, `pack_b1_champion.json`, `pack_immersion_media.json`) with strict integrity validation and update `CATALOG` `sizeKb`.
- [ ] Expand unit tests (`ContentPackAndBackupTest`, `CefrEstimatorTest`, `UseCasesTest`, `RuleBasedGermanTutorTest`, `LearningLoopViewModelTest`), verify full Gradle build/tests/lint + `2.json` schema match, and commit Phase 1.

### Phase 2: Duolingo-Inspired Material 3 Expressive Path & Quests UI
- [ ] Section color themes across all 5 CEFR sections (`sec_1`..`sec_5`).
- [ ] Winding stepping-stone S-curve node path with mixed node types (Lesson, Story, Radio, Video, Roleplay, Trophy).
- [ ] Section Switcher sheet, DeutschPath Score (0–130) HUD pill, Daily Quests card with XP claim, and Profile 5-pack management.

### Phase 3: Offline Video Lessons (Media3 1.11.2) & DeutschRadio
- [ ] Add `media3-exoplayer` and `media3-ui-compose` (`1.11.2`) dependencies.
- [ ] Generate 12 compact offline H.264 `.mp4` lesson clips on `Pixel_7` and wire into assets/pack delivery.
- [ ] Build `VideoLessonScreen` (PlayerSurface, bilingual clickable subtitles, speed toggle, checkpoints) and `RadioEpisodeScreen` (host intro, dialogue turns, listening checks).

### Phase 4: Match Blitz, Voice-Call Roleplay, Practice Hub 2.0 & Verification
- [ ] Build `MatchBlitzScreen` (60s rapid pair matching) and Voice-Call mode in `RoleplaySessionScreen`.
- [ ] Upgrade Practice Hub 2.0 (20 shadowing drills, Mistakes Lab, Video/Radio/Story/Adventure shelves).
- [ ] Add Robolectric + live `Pixel_7` emulator regression/fuzz/perf tests, run `comment-sicko` + independent `poteto-agent` audits, open PR #4, verify checks, and merge to `main`.
