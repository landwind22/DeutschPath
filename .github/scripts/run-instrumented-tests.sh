#!/usr/bin/env bash
# Runs the instrumented tests on the connected device and keeps the log, screenshot and crash buffer.
set -euo pipefail

out=build/emulator-results
mkdir -p "$out"

adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c

adb shell am instrument -w -r com.deutschpath.app.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/instrumentation.txt" || true

adb exec-out screencap -p > "$out/last-screen.png" || true
adb logcat -d -b main,system,crash > "$out/logcat.txt" || true

# `am instrument` exits 0 even when tests fail, so the verdict comes from its output.
if ! grep -q '^OK (' "$out/instrumentation.txt"; then
  echo "Instrumented tests failed"
  exit 1
fi
