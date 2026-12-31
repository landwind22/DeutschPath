# DeutschPath Architecture & Deliverables

Offline-first native Android German learning app (Kotlin, Jetpack Compose, Material 3 Expressive, Navigation 3, Room 2.8, Hilt 2.59, WorkManager 2.12, on-device speech & AI with deterministic offline fallbacks).

---

## 1. Project Structure & Architecture Diagram

Seven focused Gradle modules under package root `com.deutschpath`:

```mermaid
flowchart TD
    app[":app<br/>Navigation 3, adaptive UI, ViewModels, R8, AAB splits"]
    ui[":core:ui<br/>Material 3 Expressive theme, gender pills, tables, waveform"]
    data[":core:data<br/>Room 2.8 (v4), DataStore 1.3, WorkManager 2.12, 7 JSON packs"]
    speech[":core:speech<br/>TinyASR Rust+C JNI (4 ABIs, 16 KB) + ML Kit GenAI + Android Offline"]
    ai[":core:ai<br/>ModelMemoryGovernor (6 GB RAM) + Gemini Nano + LiteRT seam"]
    domain[":core:domain<br/>SM-2, CEFR estimator, pronunciation scorer, voice call engine, tutor"]
    model[":core:model<br/>Immutable Kotlinx-serializable domain, call & backup models"]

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

Unidirectional data flow: UI reads reactive `StateFlow` / `Flow` sourced strictly from local Room and DataStore repositories. Content pack installs and daily offline study reminders run asynchronously in `WorkManager`.

---

## 2. Key Data Models & Room Schema (v4)

Schema snapshots are exported under `core/data/schemas/com.deutschpath.core.data.db.DeutschPathDatabase/` (`1.json` through `4.json`) with explicit migrations `MIGRATION_1_2`, `MIGRATION_2_3`, and `MIGRATION_3_4` (no destructive fallback).

- **Curriculum & media tables**: `sections`, `units` (with optional `radioId`, `videoId`, `roleplayId`), `lessons`, `exercises` (polymorphic `Exercise` sealed interface JSON), `vocabulary` (`der`/`die`/`das` enum, plural, IPA, example sentence), `grammar_guides`, `stories`, `radio_episodes`, `video_lessons`.
- **Progress, SRS & call memory tables**: `lesson_completions`, `story_completions`, `radio_completions`, `video_completions`, `quest_claims`, `daily_activity`, `achievements`, `user_stats` (including `matchBlitzBestScore`, `streakFreezeAvailable`, `streakFreezeUsedEpochDaysCsv`), `srs_cards` (unique index on `vocabId`, query index on `nextReviewEpochDay`), `call_sessions`, `learner_memory_facts`.
- **Modular packs**: `content_packs` tracks pack version, validated asset file name (`^[a-z0-9_]+\.json$`), SHA-256 checksum, `installState`, and `progressPercent`. A corrected pack gets a higher `version` in its JSON file and in `DatabaseSeeder.CATALOG`, and an installed pack is then replaced at the next start. Review cards take over the corrected text and keep their schedule. A rating therefore writes only the schedule, and restoring a backup refreshes the text again. An upgrade that failed is tried again.
- **Preferences**: `DataStore<Preferences>` (`themeMode`, `useDynamicColor`, `dailyXpGoal`, `dailyReminderEnabled`, `dailyReminderHour`, `heartsEnabled`, `defaultTtsSpeed`, `aiEnginePreference`, `sttEnginePreference`, `hapticsEnabled`, `streakFreezeAvailable`, `streakFreezeUsedEpochDays`).
- **Backup & security**: Versioned `DeutschPathBackup` (`schemaVersion = 2`, backward-compatible with v1 imports) serialized to JSON via Storage Access Framework offloaded to `Dispatchers.IO` with bounded streaming reads, `BackupSanitizer` (5 MB DoS cap, field clamping, finite ease-factor bounds, pack ID allowlist), and transactional Room restore. Room uses `JournalMode.TRUNCATE` so `deutschpath.db` is a single self-contained file compatible with Android Auto Backup (`data_extraction_rules.xml`, `backup_rules.xml`). The app declares zero `INTERNET` permission in its manifest (ML Kit transitively merges `INTERNET` for its optional transport service), and `network_security_config.xml` disallows cleartext traffic.

---

## 3. Core Screens & Navigation 3 Flow

Routes are `@Serializable sealed interface AppRoute : NavKey` rendered with `NavDisplay` + `rememberNavBackStack` + `rememberViewModelStoreNavEntryDecorator` + predictive back (`android:enableOnBackInvokedCallback="true"`).

Top-level adaptive shell uses `NavigationSuiteScaffold` (bottom navigation bar on phone, rail on medium/foldable, drawer on expanded tablet):
- **Path (`AppRoute.Path`)**: Visual staggered roadmap across CEFR sections (`A1` → `C1`), daily quests, streak freeze status, and adaptive two-pane layout at `maxWidth >= 700.dp`.
- **Review (`AppRoute.Review`)**: SM-2 flip-card review queue + searchable offline German dictionary with gender filters and one-tap SRS addition.
- **Practice (`AppRoute.Practice`)**: Speaking & Shadowing Lab, Klara & Bruno Voice/Video Calls, Reading Stories, Roleplay scenarios, DeutschRadio episodes, Video Lessons with interactive subtitles, 60s Match Blitz, Alphabet & Phonics Lab, and Mastery & Fluency Lab.
- **Profile (`AppRoute.Profile`)**: CEFR readiness card, 14-day study analytics, call streaks and Klara/Bruno offline memory inspector, achievements, offline content pack installer, 6 GB RAM & AI Model Governor catalog (with SAF import + SHA-256 verification), daily reminder scheduling, settings, and JSON Export/Import.

Full-screen destinations (navigation chrome hidden):
- `LessonPlayer(unitId, lessonId)`: 6 exercise types (`MultipleChoice`, `FillInTheBlank` + `GermanUmlautToolbar`, `WordMatch`, `SentenceBuild`, `ListeningComprehension`, `SpeakingDrill`) plus **Explain My Answer**.
- `UnitGuidebook(unitId)`: Learning objectives, paradigm charts, tappable TTS examples and vocabulary.
- `StoryReader(storyId)`, `RoleplaySession(scenarioId)`, `RadioEpisode(episodeId)`, `VideoLesson(videoId)`, `MatchBlitz(unitId)`.
- `VoiceVideoCall(personaName, topicId)`: Native 60fps Compose animated Klara & Bruno personas, blind-listening blur-to-reveal transcript, real-time voice interaction with corrections, offline learner memory facts, and call streaks.
- `AlphabetLab` & `MasteryLab`: Interactive German alphabet/phonics drills (`ä/ö/ü/ß`, `ich`/`ach`-Laut), idioms, gender signals, and 90-day fluency drills.

---

## 4. Offline Speech Pipeline (TinyASR Native JNI + ML Kit GenAI + Fallbacks)

- **TTS (`:core:speech`)**:
  1. `MlKitGenAiTtsAdapter` (`com.google.mlkit:genai-text-to-speech:1.0.0-alpha2`) when a German voice is `FeatureStatus.AVAILABLE` (with `AudioTrack.STATE_INITIALIZED` check before playback).
  2. `AndroidSystemTtsAdapter` fallback locking `Locale.GERMANY`, preferring offline voices (`!isNetworkConnectionRequired`), adjustable speed (`0.7x / 1.0x / 1.15x`), and word range callbacks.
- **STT (`:core:speech`)**:
  1. `TinyAsrSttAdapter` (preferred when optional local `fr-de.tzf.gz` + `silero_vad.onnx` packs are imported via Profile; ~46 MB RAM, word timestamps, Silero VAD, unified shadowing capture). Backed by vendored Apache-2.0 `dkaraush/tinyasr` (`c2e03f26442ab2e4b9e14c3919a85eede2f86d84`, zero crates.io deps) compiled as a Rust `staticlib` (`tinyasr_static`) + C JNI glue (`tinyasr_jni.c`) into `libtinyasr_jni.so` across all 4 ABIs (`arm64-v8a`, `armeabi-v7a` with `HWCAP_NEON` runtime guard, `x86_64`, `x86`). Version-scripted to export strictly `JNI_OnLoad` + the 8 `TinyAsrJniBridge_*` symbols, linked with 16 KB ELF alignment, strict UTF-16→UTF-8 JNI string decoding, `nativeVersion() == 10` handshake in `ensureLoaded()`, bounded gzip decompression (`copyBounded`), and stale `tinyasr_*.bin` startup cleanup.
  2. `MlKitGenAiSttAdapter` (`com.google.mlkit:genai-speech-recognition:1.0.0-beta1`) probing `MODE_ADVANCED` → `MODE_BASIC` for `Locale.GERMANY`.
  3. `AndroidOfflineSttAdapter` fallback dispatched on `Dispatchers.Main` with `EXTRA_PREFER_OFFLINE = true`.
- **Shadowing Recorder & Scorer**: `LocalPcmAudioRecorder` records 16 kHz mono 16-bit PCM WAV to cache (accepting PCM ingested from TinyASR); `GermanPronunciationScorer` + `GermanTextNormalizer` align words with German phonetic keys for 0–100 feedback.

---

## 5. SM-2 Spaced Repetition & Progress Tracking

`Sm2Scheduler` implements deterministic SM-2 (`AGAIN -> q=1`, `HARD -> q=3`, `GOOD -> q=4`, `EASY -> q=5`, intervals `1d -> 6d -> round(interval * easeFactor)`, ease floor `1.3`). Cards with `intervalDays >= 6` count as mastered in `CefrEstimator` (`Pre-A1` through `C1`). Daily offline reminders run via `StudyReminderWorker` (WorkManager) and reschedule on startup and timezone/time changes.

---

## 6. Modular CEFR Curriculum (A1 → C1)

Seven content packs under `core/data/src/main/assets/packs/` (< 1 MB total JSON) plus 12 local MP4 clips (5.01 MB total) under `app/src/main/assets/videos/`:
- `pack_a1_core.json` (bundled core): 8 units
- `pack_a2_bridge.json`: 3 units
- `pack_a2_navigator.json`: 4 units
- `pack_b1_champion.json`: 3 units
- `pack_b2_vanguard.json`: 3 units
- `pack_c1_master.json`: 3 units
- `pack_immersion_media.json`: immersion stories, radio episodes, and video lessons

Totals verified by `ContentPackAndBackupTest`: **7 sections, 24 units, 72 lessons, ≥360 exercises, ≥425 vocab entries, 24 grammar guides, 28 stories, 21 radio episodes, and 16 video lessons**.

---

## 7. Memory / Performance & On-Device Model Management (6 GB RAM)

`ModelMemoryGovernor` enforces hard guardrails probed via `ActivityManager.MemoryInfo`:
- **Budget cap**: `<= 2048 MB` peak RAM on `<= 6656 MB` devices (`1024 MB` on low-RAM / `<= 4.2 GB` devices), tightened 25% after recent `ApplicationExitInfo` low-memory/excessive-resource exits (API 30+).
- **Headroom, single-model slot & eviction**: requires `availableRamMb >= estimatedPeakRamMb + 512 MB`; auto-unloads after `120s` idle and on `onTrimMemory(level >= 10)` (also unloads TinyASR).
- **Guaranteed offline AI fallback chain**: ML Kit GenAI Prompt (Gemini Nano / AICore) → `LiteRtLocalModelAdapter` seam → `RuleBasedGermanTutor` (0 ms, 0 MB RAM).

---

## 8. Build, Signing & Release Configuration

- **Toolchain**: Gradle `9.6.0`, AGP `9.5.3` (built-in Kotlin, `KSP 2.3.10`), `compileSdk = 37`, `targetSdk = 37`, `minSdk = 26`, Rust `staticlib` + Android NDK `r27+` (`build_android_jni.sh` rejects NDK `< r27`).
- **Play App Bundle & Shrinking**: `bundle { abi { enableSplit = true }; density { enableSplit = true }; language { enableSplit = false } }`, `isMinifyEnabled = true`, `isShrinkResources = true`, `lint { checkReleaseBuilds = true; abortOnError = true }`, `useLegacyPackaging = false` (all `.so` entries `PT_LOAD >= 0x4000`).
- **Release Signing**: Leave credentials unset for unsigned local/CI verification builds, or supply all four via environment variables (`DEUTSCHPATH_KEYSTORE_PATH`, `DEUTSCHPATH_KEYSTORE_PASSWORD`, `DEUTSCHPATH_KEY_ALIAS`, `DEUTSCHPATH_KEY_PASSWORD`) or matching Gradle properties (`deutschpath.keystorePath`, `deutschpath.keystorePassword`, `deutschpath.keyAlias`, `deutschpath.keyPassword`). Non-blank env vars override Gradle properties, blank values are treated as unset, relative keystore paths resolve against the repository root, and partial credentials fail fast.
- **Local Signing Convention (Non-Secret Metadata)**: Credentials are stored outside the repository under `~/.config/deutschpath/` (`0700` dir, `0600` files): `release-signing.env` and `deutschpath-release.jks` (PKCS12, RSA-4096, `SHA384withRSA`, 10,000 days, alias `deutschpath-upload`, public certificate SHA-256 `f2ccc30501971f2062f1a9c60720589c059916168e93c776547e9b139dc25bc6`). Never commit keystores or passwords.

### Environment Variables & Build Properties

| Scope | Variable / Property | Default / Fallback | Purpose |
| :--- | :--- | :--- | :--- |
| Signing | `DEUTSCHPATH_KEYSTORE_PATH` / `deutschpath.keystorePath` | unset (unsigned release) | Keystore path (relative paths resolve from repo root) |
| Signing | `DEUTSCHPATH_KEYSTORE_PASSWORD` / `deutschpath.keystorePassword` | unset | Keystore password |
| Signing | `DEUTSCHPATH_KEY_ALIAS` / `deutschpath.keyAlias` | unset | Signing key alias |
| Signing | `DEUTSCHPATH_KEY_PASSWORD` / `deutschpath.keyPassword` | unset | Private key password |
| Native | `ANDROID_HOME` / `ANDROID_SDK_ROOT` | `sdk.dir` in `local.properties` | Android SDK root |
| Native | `ANDROID_NDK_HOME` / `ANDROID_NDK_ROOT` | Highest `r27+` under `$sdk_root/ndk/*` | Android NDK `r27+` (`< r27` rejected) |
| Native | `JAVA_HOME` | `/usr/lib/jvm/java-21-openjdk-amd64` (`--host`) | JDK providing `include/jni.h` |
| Native | `CARGO_BIN` | `cargo` on `PATH`, then `$HOME/.cargo/bin/cargo` | Cargo executable path |
| Native | `CARGO_TARGET_DIR` | `core/speech/build/tinyasr-cargo-target` | Cargo output dir (CI-cached) |
| Native | `TINYASR_ABIS` | `arm64-v8a,armeabi-v7a,x86_64,x86` | Target ABIs (positional arg 2 overrides) |
| Native | `CC` | `cc` | Host C compiler for `--host` JNI builds |
| Tests | `-Ddeutschpath.runHostJniTest` | unset (skipped) | `true` enables `TinyAsrHostJniTest` |
| Tests | `-Djava.library.path` | unset | Host `libtinyasr_jni.so` dir (`PathSensitivity.NAME_ONLY`) |

- **Baseline Profile**: `app/src/main/baseline-prof.txt` + `androidx.profileinstaller` matching current DEX signatures including `TinyAsrJniBridge.ensureLoaded()` and `SpeechRecognizerEngineImpl.refreshAvailability()`.
- **Core versions**: Compose BOM `2026.09.00`, Material 3 Expressive `1.5.0`, Navigation 3 `1.0.0`, Hilt `2.59.2`, Room `2.8.5`, DataStore `1.3.0`, WorkManager `2.12.0`, Kotlinx Serialization `1.10.0`.
