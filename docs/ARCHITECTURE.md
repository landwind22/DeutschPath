# DeutschPath Architecture & Deliverables

Offline-first native Android German learning app (Kotlin, Jetpack Compose, Material 3 Expressive, Navigation 3, Room 2.8, Hilt 2.59, WorkManager 2.12, on-device speech & AI with deterministic offline fallbacks).

---

## 1. Project Structure & Architecture Diagram

Seven focused Gradle modules under package root `com.deutschpath`:

```mermaid
flowchart TD
    app[":app<br/>Navigation 3, adaptive UI, ViewModels, R8"]
    ui[":core:ui<br/>Material 3 Expressive theme, gender pills, tables, waveform"]
    data[":core:data<br/>Room 2.8, DataStore 1.3, WorkManager 2.12, JSON packs"]
    speech[":core:speech<br/>ML Kit GenAI TTS/STT + Android Offline TTS/STT + PCM WAV"]
    ai[":core:ai<br/>ModelMemoryGovernor (6 GB RAM) + Gemini Nano + LiteRT seam"]
    domain[":core:domain<br/>SM-2, CEFR estimator, pronunciation scorer, rule-based tutor, use cases"]
    model[":core:model<br/>Immutable Kotlinx-serializable domain & backup models"]

    app --> ui
    app --> data
    app --> speech
    app --> ai
    app --> domain
    app --> model
    ui --> model
    data --> domain
    data --> model
    speech --> domain
    speech --> model
    ai --> domain
    ai --> model
    domain --> model
```

Unidirectional data flow: UI reads reactive `StateFlow` / `Flow` sourced strictly from local Room/DataStore repositories. Network/model downloads and content pack installs run asynchronously in `WorkManager`.

---

## 2. Key Data Models & Room Schema

Schema is exported under `core/data/schemas/com.deutschpath.core.data.db.DeutschPathDatabase/1.json`.

- **Curriculum tables**: `sections`, `units`, `lessons`, `exercises` (polymorphic `Exercise` sealed interface JSON), `vocabulary` (with `der`/`die`/`das` enum, plural, IPA, example sentence), `grammar_guides`, `stories`.
- **Progress & SRS tables**: `lesson_completions`, `story_completions`, `daily_activity`, `achievements`, `user_stats`, `srs_cards` (unique index on `vocabId`, query index on `nextReviewEpochDay`).
- **Modular packs**: `content_packs` tracks pack version, validated asset file name (`^[a-z0-9_]+\.json$`), SHA-256 checksum, `installState`, and `progressPercent`.
- **Preferences**: `DataStore<Preferences>` (`themeMode`, `useDynamicColor`, `dailyXpGoal`, `heartsEnabled`, `defaultTtsSpeed`, `aiEnginePreference`, `sttEnginePreference`, `hapticsEnabled`, `streakFreezeAvailable`).
- **Backup & security**: Versioned `DeutschPathBackup` (`schemaVersion = 1`) serialized to JSON via Storage Access Framework (`CreateDocument` / `OpenDocument`) offloaded to `Dispatchers.IO` with bounded streaming reads, `BackupSanitizer` (5 MB DoS cap via zero-allocation UTF-8 length, lower+upper field clamping, finite ease-factor bounds, pack ID allowlist), and transactional Room restore. Room uses `JournalMode.TRUNCATE` so `deutschpath.db` is a single self-contained file with no `-wal`/`-shm` sidecars omitted by Android Auto Backup (`data_extraction_rules.xml`, `backup_rules.xml`). The app declares zero `INTERNET` permission in its manifest and makes zero network requests (note: ML Kit transitively merges `INTERNET` for its optional transport service, which stays untouched to avoid breaking Play Services/AICore integration), and `network_security_config.xml` disallows cleartext traffic.

---

## 3. Core Screens & Navigation 3 Flow

Routes are `@Serializable sealed interface AppRoute : NavKey` rendered with `NavDisplay` + `rememberNavBackStack` + `rememberViewModelStoreNavEntryDecorator` + predictive back (`android:enableOnBackInvokedCallback="true"`).

Top-level adaptive shell uses `NavigationSuiteScaffold` (bottom navigation bar on phone, navigation rail on medium/foldable, drawer on expanded tablet):
- **Path (`AppRoute.Path`)**: Visual staggered roadmap grouped by CEFR Section. Expands into an adaptive **two-pane layout** at `maxWidth >= 700.dp` (node roadmap left, unit objectives & lessons pane right).
- **Review (`AppRoute.Review`)**: Segmented SM-2 flip-card review queue + searchable offline German dictionary with gender filter chips and one-tap SRS addition.
- **Practice (`AppRoute.Practice`)**: Speaking & Shadowing Lab (live PCM recording + replay + pronunciation feedback), Reading Stories, 5 Roleplay scenarios, and Sentence Grammar Checker.
- **Profile (`AppRoute.Profile`)**: CEFR readiness card, XP/Level/Streak metrics, Achievements, Offline Content Packs installer (WorkManager), 6 GB RAM & AI Model Governor telemetry/catalog, Theme/Goal/Hearts/Speed settings, JSON Export/Import.

Full-screen learning destinations (navigation chrome hidden):
- `LessonPlayer(unitId, lessonId)`: 6 exercise types (`MultipleChoice`, `FillInTheBlank` + `GermanUmlautToolbar`, `WordMatch`, `SentenceBuild`, `ListeningComprehension`, `SpeakingDrill`) with deterministic option shuffling per exercise ID, active-listening STT gating, and double-tap evaluation/completion guards.
- `UnitGuidebook(unitId)`: Learning objectives, explicit grammar explanations, scrollable paradigm tables, tappable TTS examples & vocabulary.
- `StoryReader(storyId)`: Interactive speaker bubbles, TTS playback, translation toggle, grammar notes, comprehension questions.
- `RoleplaySession(scenarioId)`: Multi-turn offline German chat + inline grammar corrections + `"free_tutor"` mode.

---

## 4. Offline Speech Pipeline (TTS + STT + Shadowing)

- **TTS (`:core:speech`)**:
  1. `MlKitGenAiTtsAdapter` (`com.google.mlkit:genai-text-to-speech:1.0.0-alpha2`) when a German voice is `FeatureStatus.AVAILABLE`.
  2. `AndroidSystemTtsAdapter` universal fallback locking `Locale.GERMANY`, preferring offline voices (`!isNetworkConnectionRequired`), adjustable speed (`0.7x / 1.0x / 1.15x`), and word range callbacks.
- **STT (`:core:speech`)**:
  1. `MlKitGenAiSttAdapter` (`com.google.mlkit:genai-speech-recognition:1.0.0-beta1`) configured with `Locale.GERMANY` and `MODE_ADVANCED`.
  2. `AndroidOfflineSttAdapter` universal fallback dispatched on `Dispatchers.Main` with `EXTRA_PREFER_OFFLINE = true` and partial results streaming.
- **Shadowing Recorder**: `LocalPcmAudioRecorder` records 16 kHz mono 16-bit PCM WAV to app cache with live RMS metering and local playback comparison.
- **Pronunciation Scorer (`:core:domain`)**: `GermanTextNormalizer` (`ß`↔`ss`, digits 0–20↔words) + DP word alignment + German phonetic key (`ei`/`ie`, umlauts, `ch`, `w`, `z`, `sch`, final devoicing) yielding 0–100 scores and English-speaker tips.

---

## 5. SM-2 Spaced Repetition & Progress Tracking

`Sm2Scheduler` implements SM-2 deterministically:
- `AGAIN -> q=1` (resets repetitions to `0`, interval `1d`, increments `lapses`).
- `HARD -> q=3`, `GOOD -> q=4`, `EASY -> q=5`.
- Successful intervals: `rep 0 -> 1d`, `rep 1 -> 6d`, `rep >= 2 -> round(interval * easeFactor)`.
- Ease factor floor: `1.3`.
- Cards with `intervalDays >= 6` count as mastered in `CefrEstimator` (`Pre-A1`, `A1.1`, `A1.2`, `A1–A2`, `A2-Ready`).

---

## 6. Sample A1–A2 Curriculum & Grammar Explainers

- **Bundled Core (`pack_a1_core.json`, Sections 1–2, 5 units, 15 lessons, 75 exercises, 85 vocab entries, 5 guides, 5 stories)**:
  - Unit 1 (*Hallo & Willkommen*): Greetings, `Sie`/`du`, umlauts/pronunciation rules, `sein` conjugation paradigm.
  - Unit 2 (*Zahlen, Familie & haben*): Numbers 0–20, family, `der/die/das` + plurals, `haben` conjugation paradigm.
  - Unit 3 (*Im Café*): `möchten` paradigm, café adjectives, first masculine accusative (`einen Kaffee`).
  - Unit 4 (*Auf dem Markt & Verneinung*): Nominative vs Accusative chart, `kein` vs `nicht`, regular `-en` verb endings.
  - Unit 5 (*Wege, Wetter & Hobbys*): V2 word order & inversion chart, W-questions, vowel-changing verbs (`fahren`, `sprechen`, `lesen`, `essen`).
- **Modular Expansion Pack (`pack_a2_bridge.json`, Section 3, Unit 6, 3 lessons, 15 exercises, 18 vocab entries, 1 guide, 1 story)**:
  - Unit 6 (*Alltag, Zeit & Perfekt*): Separable verbs (`Satzklammer`), telling time (`halb`, `Viertel nach/vor`), Perfekt (`haben` vs `sein` + `Partizip II`).

---

## 7. Memory / Performance & On-Device Model Management (6 GB RAM)

`ModelMemoryGovernor` enforces hard guardrails probed via `ActivityManager.MemoryInfo`:
- **Budget cap**: `<= 2048 MB` peak RAM on devices with `<= 6656 MB` RAM (`1024 MB` on low-RAM / `<= 4.2 GB` devices). On Android 11+ (`API 30+`), `ApplicationExitInfo` inspects recent low-memory/excessive-resource exits and tightens the safe budget by 25% (`2048 MB -> 1536 MB`) to prevent repeat OOM kills.
- **Headroom & concurrency**: refuses load unless `availableRamMb >= estimatedPeakRamMb + 512 MB`; governor state is guarded with `synchronized(stateLock)` with `onUnloadCallback()` invoked outside the lock to prevent lock inversion.
- **Single-model slot**: loading a new model evicts the previous one immediately.
- **Idle & trim eviction**: auto-unloads after `120s` inactivity and responds to foreground low-memory and background trim pressure (`level >= 10`, covering API 26–33 `RUNNING_LOW`/`RUNNING_CRITICAL` and API 34+ `UI_HIDDEN`/`BACKGROUND`), offloading native model closes to `Dispatchers.IO`.
- **Guaranteed offline fallback chain**:
  1. ML Kit GenAI Prompt (`Gemini Nano` via AICore, 0 MB APK bloat)
  2. `LiteRtLocalModelAdapter` seam for downloaded quantized models (`Gemma 4 E2B`, `Llama 3.2 1B`, `Qwen 2.5 1.5B`)
  3. `RuleBasedGermanTutor` (0 ms latency, 0 MB RAM, checks noun capitalization, `sein`/`haben` conjugation, gender articles, accusative masculine, `kein` negation, and V2 word order).

---

## 8. Build Configuration Notes (December 2026 Standards)

- **Gradle 9.6.0 / AGP 9.5.3 / built-in Kotlin**: Android modules omit `org.jetbrains.kotlin.android` and use `KSP 2.3.10` exclusively (no `kapt`).
- **SDK levels**: `compileSdk = 37`, `targetSdk = 37`, `minSdk = 26`.
- **Startup & rendering optimization**: Bundled Baseline Profile (`app/src/main/baseline-prof.txt`) + `androidx.profileinstaller:profileinstaller:1.4.1`, Material 3 Expressive `1.5.0` `LinearWavyProgressIndicator` / `LoadingIndicator` with `rememberReduceMotion()` fallback to `MotionScheme.standard()` and static bars when `ANIMATOR_DURATION_SCALE == 0`.
- **16 KB page size readiness**: `packaging { jniLibs { useLegacyPackaging = false } }` verified via `zipalign -c -P 16 -v 4`.
- **Release shrinking**: `isMinifyEnabled = true`, `isShrinkResources = true`, with targeted keep rules for Kotlinx Serialization, Navigation 3 route keys, Room, Hilt WorkManager workers, and optional ML Kit GenAI classes.
- **Core versions**: Compose BOM `2026.09.00` (Compose `1.12.x`) + Material 3 Expressive `1.5.0` (`MaterialExpressiveTheme`, `material3-adaptive-navigation-suite:1.5.0`), Navigation 3 `1.0.0`, Hilt `2.59.2`, Room `2.8.5`, DataStore `1.3.0`, WorkManager `2.12.0`, Kotlinx Serialization `1.10.0`.
