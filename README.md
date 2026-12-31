# DeutschPath

Offline-first native Android German learning app (Kotlin, Jetpack Compose, Material 3 Expressive, Navigation 3, Room v4, Hilt, WorkManager, TinyASR native JNI + ML Kit GenAI + deterministic offline fallbacks).

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for architecture, Room schema, CEFR A1–C1 curriculum packs, speech pipeline, 6 GB RAM governance, and release notes. Decisions and their reasons are in [docs/adr](docs/adr/README.md).

## Quick Verification & Build

Requirements: JDK 21 (plus JDK 17 for JVM toolchain modules), Android SDK 37, Android NDK r27+, and Rust (`aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`, `i686-linux-android` targets).

```bash
# Rust bridge lint & unit tests
CARGO_TARGET_DIR=core/speech/build/tinyasr-cargo-target \
  cargo clippy --manifest-path core/speech/native/tinyasr_static/Cargo.toml --no-deps --all-targets --locked -- -D warnings
CARGO_TARGET_DIR=core/speech/build/tinyasr-cargo-target \
  cargo test --manifest-path core/speech/native/tinyasr_static/Cargo.toml --locked

# Build host JNI library and run full test, lint, APK, and Play AAB gate
core/speech/native/build_android_jni.sh --host core/speech/build/host-jni
./gradlew testDebugUnitTest :core:domain:test :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:bundleRelease \
  -Djava.library.path="$PWD/core/speech/build/host-jni" \
  -Ddeutschpath.runHostJniTest=true
```

CI also runs the journey in `app/src/androidTest` on an API 34 emulator. To run it on a device or emulator of your own:

```bash
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
.github/scripts/run-instrumented-tests.sh
```

The script installs the app with every runtime permission granted and writes its log and a screenshot to `build/emulator-results/`.

## Configuration Variables

Never commit passwords, keystores, or `.env` files to the repository.

### Release Signing (`app/build.gradle.kts`)

A non-blank environment variable always takes precedence over its matching Gradle property; blank values are treated as unset. Relative keystore paths resolve against the repository root. When `DEUTSCHPATH_KEYSTORE_PATH` / `deutschpath.keystorePath` is unset, release builds remain unsigned for local and CI verification; setting it without all three credential variables fails fast.

| Environment variable | Gradle property | Purpose |
| :--- | :--- | :--- |
| `DEUTSCHPATH_KEYSTORE_PATH` | `deutschpath.keystorePath` | Path to release keystore (`.jks` / PKCS12) |
| `DEUTSCHPATH_KEYSTORE_PASSWORD` | `deutschpath.keystorePassword` | Keystore password |
| `DEUTSCHPATH_KEY_ALIAS` | `deutschpath.keyAlias` | Signing key alias |
| `DEUTSCHPATH_KEY_PASSWORD` | `deutschpath.keyPassword` | Private key password |

### App Version (`app/build.gradle.kts`)

| Environment variable | Gradle property | Default | Purpose |
| :--- | :--- | :--- | :--- |
| `DEUTSCHPATH_VERSION_CODE` | `deutschpath.versionCode` | `1` | Play Store version code. Every upload needs a higher number than the last one |

### Native Build & Toolchain (`core/speech/native/build_android_jni.sh`, CI)

| Variable | Default / fallback | Purpose |
| :--- | :--- | :--- |
| `ANDROID_HOME` / `ANDROID_SDK_ROOT` | `sdk.dir` in `local.properties` | Android SDK root (used to locate NDK and CI tools) |
| `ANDROID_NDK_HOME` / `ANDROID_NDK_ROOT` | Highest valid `r27+` under `$sdk_root/ndk/*` | Android NDK `r27+` directory (older NDKs `< r27` are rejected) |
| `JAVA_HOME` | `/usr/lib/jvm/java-21-openjdk-amd64` (host JNI) | JDK containing `include/jni.h` for `--host` JNI builds |
| `CARGO_BIN` | `cargo` on `PATH`, then `$HOME/.cargo/bin/cargo` | Path to Cargo executable |
| `CARGO_TARGET_DIR` | `core/speech/build/tinyasr-cargo-target` | Cargo build output directory (matches CI cache path) |
| `TINYASR_ABIS` | `arm64-v8a,armeabi-v7a,x86_64,x86` | Comma-separated ABIs for direct script runs (Gradle always passes all four) |
| `CC` | `cc` | Host C compiler used by `build_android_jni.sh --host` |

### Host JNI Test JVM Properties (`core/speech/build.gradle.kts`)

| Property | Default | Purpose |
| :--- | :--- | :--- |
| `-Ddeutschpath.runHostJniTest` | unset (skipped) | Set to `true` to run `TinyAsrHostJniTest` against host `libtinyasr_jni.so` |
| `-Djava.library.path` | unset | Directory containing host `libtinyasr_jni.so` (relative entries resolve from repo root; tracked with `PathSensitivity.NAME_ONLY`) |

## Signed Release Build

Local signing credentials live outside the repository in owner-only (`0600`) files under `~/.config/deutschpath/` (directory `0700`):

- Env file: `~/.config/deutschpath/release-signing.env` (exports all four `DEUTSCHPATH_*` variables; never committed)
- Keystore: `~/.config/deutschpath/deutschpath-release.jks` (PKCS12, RSA-4096, `SHA384withRSA`, 10,000-day validity)
- Key alias: `deutschpath-upload`
- Public certificate SHA-256 digest: `f2ccc30501971f2062f1a9c60720589c059916168e93c776547e9b139dc25bc6`

Build and verify the signed APK and Play App Bundle:

```bash
source ~/.config/deutschpath/release-signing.env
export DEUTSCHPATH_VERSION_CODE=2 # higher than the last upload
./gradlew :app:assembleRelease :app:bundleRelease
apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
jarsigner -verify app/build/outputs/bundle/release/app-release.aab
```

Back up `~/.config/deutschpath/deutschpath-release.jks` and `~/.config/deutschpath/release-signing.env` in a password manager or encrypted backup; future app updates require the same signing key (or Play App Signing upload key).
