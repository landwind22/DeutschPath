# DeutschPath

Offline-first native Android German learning app (Kotlin, Jetpack Compose, Material 3 Expressive, Navigation 3, Room v4, Hilt, WorkManager, TinyASR native JNI + ML Kit GenAI + deterministic offline fallbacks).

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for architecture, Room schema, CEFR A1–C1 curriculum packs, speech pipeline, 6 GB RAM governance, and release notes.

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

## Signed Release Build

Set all four environment variables (or matching `deutschpath.*` Gradle properties) before running `:app:bundleRelease` or `:app:assembleRelease`:

```bash
export DEUTSCHPATH_KEYSTORE_PATH=/path/to/upload-keystore.jks
export DEUTSCHPATH_KEYSTORE_PASSWORD=...
export DEUTSCHPATH_KEY_ALIAS=...
export DEUTSCHPATH_KEY_PASSWORD=...
./gradlew :app:bundleRelease
```

When unset, release builds remain unsigned for local and CI verification. Setting `DEUTSCHPATH_KEYSTORE_PATH` without all three credential variables fails fast.
