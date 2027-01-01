# DeutschPath Architecture & Deliverables

Offline-first native Android German learning app (Kotlin, Jetpack Compose, Material 3 Expressive, Navigation 3, Room 2.8, Hilt 2.59, WorkManager 2.12, on-device speech & AI with deterministic offline fallbacks).

---

## 1. Project Structure & Architecture Diagram

Seven focused Gradle modules under package root `com.deutschpath`:

```mermaid
flowchart TD
    app[":app<br/>Navigation 3, adaptive UI, ViewModels, R8, AAB splits"]
    ui[":core:ui<br/>Material 3 Expressive theme, gender pills, tables, waveform"]
    data[":core:data<br/>Room 2.8 (v5), DataStore 1.3, WorkManager 2.12, 7 JSON packs"]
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

## 2. Key Data Models & Room Schema (v5)

Schema snapshots are exported under `core/data/schemas/com.deutschpath.core.data.db.DeutschPathDatabase/` (`1.json` through `5.json`) with explicit migrations `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`, and `MIGRATION_4_5` (no destructive fallback). `MigrationTest` updates a filled database of every older version.

- **Curriculum & media tables**: `sections`, `units` (with optional `radioId`, `videoId`, `roleplayId`), `lessons`, `exercises` (polymorphic `Exercise` sealed interface JSON), `vocabulary` (`der`/`die`/`das` enum, plural, IPA, example sentence), `grammar_guides`, `stories`, `radio_episodes`, `video_lessons`.
- **Progress, SRS & call memory tables**: `lesson_completions`, `story_completions`, `radio_completions`, `video_completions`, `roleplay_completions`, `quest_claims`, `daily_activity`, `achievements`, `user_stats` (including `matchBlitzBestScore`, `streakFreezeAvailable`, `streakFreezeUsedEpochDaysCsv`, and `lastNewLessonId`, the lesson that the learner last finished for the first time, [ADR 0004](adr/0004-continue-follows-the-learner.md)), `srs_cards` (unique index on `vocabId`, query index on `nextReviewEpochDay`), `call_sessions`, `learner_memory_facts`.
- **Modular packs**: `content_packs` tracks pack version, validated asset file name (`^[a-z0-9_]+\.json$`), SHA-256 checksum, `installState`, and `progressPercent`. A corrected pack gets a higher `version` in its JSON file and in `DatabaseSeeder.CATALOG`, and an installed pack is then replaced at the next start. Review cards take over the corrected text and keep their schedule. A rating therefore writes only the schedule of its card, in one transaction with the day's XP and review count, and restoring a backup refreshes the text again. An upgrade that failed is tried again.
- **Preferences**: `DataStore<Preferences>` (`themeMode`, `useDynamicColor`, `dailyXpGoal`, `dailyReminderEnabled`, `dailyReminderHour`, `heartsEnabled`, `defaultTtsSpeed`, `aiEnginePreference`, `sttEnginePreference`, `hapticsEnabled`, `soundEffectsEnabled`, `streakFreezeAvailable`, `streakFreezeUsedEpochDays`). Screens show the defaults while the settings cannot be read. Work that the defaults would harm (the export and the reminder) reads `savedPreferences()`, which fails instead.
- **Permissions**: `RECORD_AUDIO` for speaking drills, calls and roleplay, and `POST_NOTIFICATIONS` for the daily reminder. Each is asked for when the learner first uses the feature, and every speaking task can be skipped or typed. `INTERNET` is removed ([ADR 0002](adr/0002-remove-internet-permission.md)).
- **Backup & security**: Versioned `DeutschPathBackup` (`schemaVersion = 3`, backward-compatible with v1 and v2 imports; fields added later, such as the finished roleplays and `lastNewLessonId`, are optional and keep the number, because an older app refuses a higher one but ignores fields it does not know) serialized to JSON via Storage Access Framework offloaded to `Dispatchers.IO` with bounded streaming reads, `BackupSanitizer` (5 MB DoS cap, at most 32 levels of nesting, field clamping, finite ease-factor bounds, pack ID allowlist), and transactional Room restore. When the progress is restored but its settings or one of its content packs cannot be, the import still succeeds. `BackupImport` says which of the two is missing, and Profile shows it. The packs are then installed in the background, and one that fails shows that on its own card in Profile, with Retry. Room uses `JournalMode.TRUNCATE` so `deutschpath.db` is a single self-contained file compatible with Android Auto Backup (`data_extraction_rules.xml`, `backup_rules.xml`). The app has no `INTERNET` permission: the manifest removes the one that ML Kit merges in, together with its usage-upload service ([ADR 0002](adr/0002-remove-internet-permission.md)). `network_security_config.xml` also disallows cleartext traffic.

---

## 3. Core Screens & Navigation 3 Flow

Routes are `@Serializable sealed interface AppRoute : NavKey` rendered with `NavDisplay` + `rememberNavBackStack` + `rememberViewModelStoreNavEntryDecorator` + predictive back (`android:enableOnBackInvokedCallback="true"`).

Rules that every screen follows:
- **One back stack**: Back goes from a tab to Path and then leaves the app. `DeutschPathNavDisplay` keeps the other tabs decorated, so each tab keeps its scroll, search and filters.
- **One screen per tap**: `pushFrom` opens a screen only while its source is on top, so a double tap cannot open it twice.
- **Audio stops on `ON_PAUSE` only**: the speech engines are shared, and Navigation 3 disposes the old screen about 700 ms after the next one starts. A stop in `onDispose` or `onCleared()` would silence the next screen. A rotation is an exception: a radio show plays on through it, and a video starts again at the same place.
- **Nothing fails silently**: a failed load offers a retry, a failed save can be repeated, and missing content offers a way back. Profile and Practice show their numbers only once they are loaded, so a zero is a real zero. A denied microphone offers the system settings. The learner reads plain sentences, and exception texts and error codes go to the log. One failure stays silent on purpose: a call that could not be saved in the background is saved again when it ends or when the app is left once more.
- **Start and system bars**: the launch screen stays until the saved theme is loaded and the first page is composed, so no empty page shows. Pages draw edge to edge. A tab page leaves the inset on the side of the navigation bar or rail to that bar and consumes it, and the lesson's verdict sheet fills the area behind the gesture bar.

Top-level adaptive shell uses `NavigationSuiteScaffold` (navigation bar on phones, navigation rail on wider windows):
- **Path (`AppRoute.Path`)**: Visual staggered roadmap across CEFR sections (`A1` → `C1`), daily quests, streak freeze status, and adaptive two-pane layout at `maxWidth >= 700.dp`. It opens at the learner's place: `currentLesson` (`:core:domain`) continues in the unit of the lesson that was last finished for the first time, so a learner who starts at B1 is not sent back to Unit 1 ([ADR 0004](adr/0004-continue-follows-the-learner.md)). `PathUiState.currentLesson` is the single source for the Continue button, which also names the unit and the lesson, the START bubble, the jump button and the open unit. A unit opened by hand stays open until the place moves to another unit. `LearningUnit.stepState` is the one lock rule for lessons, stories, radio and video. A roleplay follows it too, but says "Open" instead of "Not started" while there is no record of it, because roleplays finished before schema 5 were never stored. When every installed lesson is done, the Continue button becomes "Get the next pack", or "Review" when no pack is left. Guidebooks are always open.
- **Review (`AppRoute.Review`)**: SM-2 flip-card review queue with session progress + searchable offline German dictionary with gender filters and one-tap addition to the review deck. A card rated "Again" comes back at the end of the same session. The next card can be rated while the last one is still being saved. A rated card is hidden until its new schedule is stored, so one schedule never counts twice. The buttons under a card scroll into view with each new card and answer, so a review works on a phone held sideways. Where the question and its button do not both fit, which happens there at double text size, the whole question stays. On a low page the dictionary's search field scrolls with the words, so that the list keeps its room. A lost rating is named until its card is saved. The search finds `Küche` for `küche`, `kueche` and `kuche`.
- **Practice (`AppRoute.Practice`)**: Speaking & Shadowing Lab, Klara & Bruno Voice/Video Calls, Reading Stories, Roleplay scenarios (finished stories and roleplays carry a check), DeutschRadio episodes, Video Lessons with interactive subtitles, 60s Match Blitz, Alphabet & Phonics Lab, and Mastery & Fluency Lab.
- **Profile (`AppRoute.Profile`)**: CEFR readiness card, 14-day study analytics, call streaks and Klara/Bruno offline memory inspector, achievements, offline content pack installer, on-device AI and memory card with the model catalog (SAF import + SHA-256 verification), daily reminder scheduling, settings, and JSON Export/Import. Every action that deletes something asks first. An export is read back and compared before it is reported as saved. The import dialog compares the backup with the progress on the device, and a file that is not a backup is refused before anything is replaced.

Full-screen destinations (navigation chrome hidden):
- `LessonPlayer(unitId, lessonId)`: 6 exercise types (`MultipleChoice`, `FillInTheBlank` + `GermanUmlautToolbar`, `WordMatch`, `SentenceBuild`, `ListeningComprehension`, `SpeakingDrill`) plus **Explain My Answer**. The loop lives in `LessonSession` (`:core:domain`):
  - The learner picks an answer, can change it, and then taps **Check**. A sheet shows the verdict, the right answer and the reason, with a sound and a haptic for each. Matching has no **Check**: every pair is answered at once with its own sound and haptic.
  - A missed exercise returns at the end until it is right. Accuracy counts first attempts only.
  - Speaking allows three tries. The button shows "Scoring…" until the result is there, for 20 seconds at most. Speaking and listening can be skipped without a penalty.
  - Audio that contains the answer is offered only after the check.
  - The session is saved in `SavedStateHandle`, so a lesson continues after process death. Leaving a started lesson asks first.
- `UnitGuidebook(unitId)`: Learning objectives, paradigm charts, tappable TTS examples and vocabulary.
- `StoryReader(storyId)`: the story can be completed once every comprehension question is answered. The first pick is final and shows the right answer, with the same sound and haptic as in a lesson. The last page shows the XP that the save really paid, which is less for a repeat, and nothing plays behind it. It celebrates like the end of a lesson, with confetti, a chime and a haptic, once and according to the settings. It comes back when Android ends the app while it is shown. If that happens in the moment between the save and the page, the completion and its XP are kept and the story opens again, marked as completed. Radio and video do the same.
- `RoleplaySession(scenarioId)`: the second line of the title counts the learner's replies, with a bar where there is room. After five it stores the roleplay as finished, shows a summary and gives 15 XP, also when the learner leaves before the last answer. The keyboard closes for the summary, unless the learner is already typing on. This happens once per opened session: a session carries the count from the moment it was opened, like a lesson, so it is not paid again when Android ends the app during the save. The free tutor has no bar and no such count, so there the next reply after such an end pays again. The chat stays open and is still there after process death. A very long one then keeps its newest messages. In a low window (held sideways, or with the keyboard open) the suggested replies and the umlaut keys scroll with the chat, so that the chat and the text field keep their room.
- `MatchBlitz(unitId)`: leaving mid-round keeps the score. The board is closed while a round is being saved.
- `RadioEpisode(episodeId)`, `VideoLesson(videoId)`: both pay their XP only once they were played, also for a repeat ([ADR 0005](adr/0005-media-counts-once-played.md)).
  - A line of a show counts when it was read to its end, in any order. A video counts when nine tenths of its whole seconds ran on the screen (`WatchedSeconds`). What a jump skips does not count. Both are kept through a rotation and process death.
  - One line in the player card says what is left. The button at the end of the page plays from the first missing part, or leads to an open quiz. When nothing is missing, a bar at the bottom offers to finish.
  - When the phone cannot play the clip or read the show, the learner can finish without it for the full XP. Another app that takes the sound for a moment is no such failure.
  - A show that was heard to its end starts again at its first line. The page follows the line being read until the learner scrolls away from it. A rotation does not end this. When the show is paused, the page keeps its place. The play button moves to the top bar when it scrolls away.
  - The clip takes at most two fifths of the height of the window, so its controls stay on the screen of a phone held sideways. When a phone's hardware decoder fails on a clip, the video screen starts it again once with Android's software decoder. If that fails too, it says so, and every subtitle line can still be heard.
- `VoiceVideoCall(personaName, topicId)`: Klara & Bruno, drawn and animated with Compose, blind-listening blur-to-reveal transcript, real-time voice interaction with corrections, offline learner memory facts, and call streaks. Ending a call, going back and leaving the app all save it, always as the same call ([ADR 0003](adr/0003-save-a-call-more-than-once.md)). What the learner said counts from the moment it was checked, also when the answer is still being prepared. Hands-Free listens again twice after silence and then pauses with a message. It also pauses when another app takes the audio. A turn that was sent just before the app was paused is still answered, and a partner line that was cut off is spoken again. The screen stays on during a call. Each new sentence of the partner scrolls into view, also with the keyboard open or the phone held sideways. The recap offers one review card for each mistake that the tutor can correct reliably, and asks before it deletes a remembered fact.
- `AlphabetLab` & `MasteryLab`: Interactive German alphabet/phonics drills (`ä/ö/ü/ß`, `ich`/`ach`-Laut), idioms, gender signals, and 90-day fluency drills.

---

## 4. Offline Speech Pipeline (TinyASR Native JNI + ML Kit GenAI + Fallbacks)

- **TTS (`:core:speech`)**:
  1. `MlKitGenAiTtsAdapter` (`com.google.mlkit:genai-text-to-speech:1.0.0-alpha2`) when a German voice is `FeatureStatus.AVAILABLE` (with `AudioTrack.STATE_INITIALIZED` check before playback). A line starts with its first sound and ends when its last sound has left the buffer. When ML Kit returns no sound at all, the system voice reads the line.
  2. `AndroidSystemTtsAdapter` fallback locking `Locale.GERMANY`, using only offline voices that are installed (`!isNetworkConnectionRequired`, no `KEY_FEATURE_NOT_INSTALLED`), adjustable speed (`0.7x / 1.0x / 1.15x`), and word range callbacks. When no voice app or no German voice is installed, the error on the screen says which, and when an installed voice app does not connect it asks for another tap. The next tap tries a fresh engine.
  3. Both paths hold transient audio focus (`SpeechAudioFocus`) so other apps lower their volume, and stop when a call or another player takes over.
  4. Both paths have a time limit, because a voice can stay silent without reporting an error. A line that has not started after 15 s, or has not ended 15 s plus its reading time (250 ms per character at normal speed) after its start, ends with an error and can be tapped again. Each voice that is asked has this time for itself: when ML Kit reports late that it cannot read the line, the system voice starts with a new limit, and the error can come that much later. The next line then gets a fresh system engine. When ML Kit was the one that hung, it is left alone: the system voice reads the next lines until it has failed too and the blocked calls of ML Kit have come back.
- **STT (`:core:speech`)**:
  1. `TinyAsrSttAdapter` (preferred when optional local `fr-de.tzf.gz` + `silero_vad.onnx` packs are imported via Profile; word timestamps, estimated 46 MB peak RAM in `ModelCatalog`, Silero VAD, unified shadowing capture). Backed by vendored Apache-2.0 `dkaraush/tinyasr` (`c2e03f26442ab2e4b9e14c3919a85eede2f86d84`, zero crates.io deps) compiled as a Rust `staticlib` (`tinyasr_static`) + C JNI glue (`tinyasr_jni.c`) into `libtinyasr_jni.so` across all 4 ABIs (`arm64-v8a`, `armeabi-v7a` with `HWCAP_NEON` runtime guard, `x86_64`, `x86`). Version-scripted to export strictly `JNI_OnLoad` + the 8 `TinyAsrJniBridge_*` symbols, linked with 16 KB ELF alignment, strict UTF-16→UTF-8 JNI string decoding, `nativeVersion() == 10` handshake in `ensureLoaded()`, bounded gzip decompression (`copyBounded`), and stale `tinyasr_*.bin` startup cleanup.
  2. `MlKitGenAiSttAdapter` (`com.google.mlkit:genai-speech-recognition:1.0.0-beta1`) probing `MODE_ADVANCED` → `MODE_BASIC` for `Locale.GERMANY`.
  3. `AndroidOfflineSttAdapter` fallback dispatched on `Dispatchers.Main`. It uses the on-device recognizer on API 31+ when there is one that knows German. Otherwise it uses the phone's default recognizer with `EXTRA_PREFER_OFFLINE = true`, which is a request and not a guarantee.
  4. `finishListening()` ends a take and delivers what was heard. `stopListening()` and `reset()` throw it away. When a TinyASR take is finished, the speech from before the tap that still waits in the recorder is read first, up to 4 s. The take ends at the first tap on Stop, to the sample. A tap that comes before a recognizer has started opens no microphone. TinyASR also ends a take after 3.2 s without new words and frees its model after 120 s idle.
- **Feedback sounds**: `FeedbackSoundPlayer` synthesises three short chimes in memory (correct, incorrect, lesson complete), so there are no audio assets. The **Sound Effects** setting turns them off.
- **Shadowing Recorder & Scorer**: `LocalPcmAudioRecorder` records 16 kHz mono 16-bit PCM WAV to cache (accepting PCM ingested from TinyASR). All screens share it, so each take has an id, a TinyASR result names the take it kept, and Practice offers only the take of the phrase on the screen for replay. `GermanPronunciationScorer` + `GermanTextNormalizer` align words with German phonetic keys for 0–100 feedback.

---

## 5. SM-2 Spaced Repetition & Progress Tracking

`Sm2Scheduler` implements deterministic SM-2 (`AGAIN -> q=1`, `HARD -> q=3`, `GOOD -> q=4`, `EASY -> q=5`, intervals `1d -> 6d -> round(interval * easeFactor)`, ease floor `1.3`). `AGAIN` keeps the card due today, and a first `EASY` starts at 4 days. Repeated `AGAIN` ratings on a card that is being relearned count as one lapse and lower its ease once. Only a card that is remembered counts towards XP and the daily review quest. Cards with `intervalDays >= 21` count as mastered in `CefrEstimator` (`Pre-A1` through `C1`). [ADR 0001](adr/0001-keep-sm2-scheduling.md) explains why the app keeps SM-2.

`CompleteLessonUseCase` feeds the queue: the words of a finished lesson are first due the next day, and the words missed in it are due today. Replaying a lesson gives 5 XP. A completion that carries `completedCountAtStart`, the count from the moment the lesson was opened, is recorded once: a repeated call saves nothing and returns the same XP, with the streak of the day on which it is called. The streak banner and the new achievements at the end compare with the moment the lesson was opened, because a speaking drill inside it already counts as activity.

`EvaluateExerciseAnswerUseCase.gradeText` returns `CORRECT`, `TYPO` or `WRONG`. `ae`, `oe`, `ue` and `ss` count as correct spellings of `ä`, `ö`, `ü` and `ß`. A single slip in a consonant counts as a typo: the answer is accepted and the right spelling is shown. A slip in a vowel, an umlaut or the ending is wrong, because it changes the grammar. When only an umlaut is missing, the sheet says so. A noun typed without its capital is accepted and shown with it.

Daily offline reminders run via `StudyReminderWorker` (WorkManager) and reschedule on startup and timezone/time changes. Reminder changes in Profile are saved one after another, and each reports its result before the next one starts, so the message on screen is about the last change. While Android blocks the notifications, Profile says so, and the switch keeps showing the saved setting so that it can be turned off.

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

`ContentPackAndBackupTest` also holds the content rules: a sentence to build shows one English sentence, nothing that plays before **Check** contains the answer, a word hint does not spell the answer, and a hint about a sound names a word of its own sentence.

Totals verified by `ContentPackAndBackupTest`: **7 sections, 24 units, 72 lessons, ≥360 exercises, ≥425 vocab entries, 24 grammar guides, 28 stories, 21 radio episodes, and 16 video lessons**.

---

## 7. Memory / Performance & On-Device Model Management (6 GB RAM)

`ModelMemoryGovernor` enforces hard guardrails probed via `ActivityManager.MemoryInfo`:
- **Budget cap**: `<= 2048 MB` peak RAM on `<= 6656 MB` devices (`1024 MB` on low-RAM / `<= 4.2 GB` devices), tightened 25% for 7 days after Android killed the app for memory while it was in use (`ApplicationExitInfo`, API 30+). Kills of the idle background app do not count, unless Android names its `MemoryLimiter` as the reason. Only the last five exits are read, so the effect can end before the 7 days.
- **Headroom, single-model slot & eviction**: requires `availableRamMb >= estimatedPeakRamMb + 512 MB`; auto-unloads after `120s` idle and on `onTrimMemory(level >= 10)` (also unloads TinyASR).
- **Guaranteed offline AI fallback chain**: ML Kit GenAI Prompt (Gemini Nano / AICore) → `LiteRtLocalModelAdapter` seam → `RuleBasedGermanTutor`, which needs no model. It knows only common patterns, so its result says that it found no mistake and never that a sentence is right. For a sentence correction the model is told what the rules found, so that its tip does not contradict them.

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
| Release | `DEUTSCHPATH_VERSION_CODE` / `deutschpath.versionCode` | `1` | Play Store version code, higher for every upload |
| Native | `ANDROID_HOME` / `ANDROID_SDK_ROOT` | `sdk.dir` in `local.properties` | Android SDK root |
| Native | `ANDROID_NDK_HOME` / `ANDROID_NDK_ROOT` | Highest `r27+` under `$sdk_root/ndk/*` | Android NDK `r27+` (`< r27` rejected) |
| Native | `JAVA_HOME` | `/usr/lib/jvm/java-21-openjdk-amd64` (`--host`) | JDK providing `include/jni.h` |
| Native | `CARGO_BIN` | `cargo` on `PATH`, then `$HOME/.cargo/bin/cargo` | Cargo executable path |
| Native | `CARGO_TARGET_DIR` | `core/speech/build/tinyasr-cargo-target` | Cargo output dir (CI-cached) |
| Native | `TINYASR_ABIS` | `arm64-v8a,armeabi-v7a,x86_64,x86` | Target ABIs (positional arg 2 overrides) |
| Native | `CC` | `cc` | Host C compiler for `--host` JNI builds |
| Tests | `-Ddeutschpath.runHostJniTest` | unset (skipped) | `true` enables `TinyAsrHostJniTest` |
| Tests | `-Djava.library.path` | unset | Host `libtinyasr_jni.so` dir (`PathSensitivity.NAME_ONLY`) |
| Tests | `robolectric.graphicsMode` | `NATIVE` (set in `app/build.gradle.kts`) | UI tests run with real text sizes and shapes. The simulated graphics lose taps inside shapes with unequal corners, such as the feedback sheet and the segmented buttons |

- **Baseline Profile**: `app/src/main/baseline-prof.txt` + `androidx.profileinstaller`. The rules are written by hand: package wildcards for navigation, Path and `:core:ui`, and single methods for the rest. The effect on start time has not been measured.
- **Core versions**: Compose BOM `2026.09.00`, Material 3 Expressive `1.5.0`, Navigation 3 `1.0.0`, Hilt `2.59.2`, Room `2.8.5`, DataStore `1.3.0`, WorkManager `2.12.0`, Kotlinx Serialization `1.10.0`.
