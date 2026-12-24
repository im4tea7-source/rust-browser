#!/usr/bin/env bash
# Full APK build: Rust core + Gradle.
# Requires: JDK 17, Android SDK (Platform 35, Build-Tools 35), NDK r27+.
set -euo pipefail
cd "$(dirname "$0")/.."

./scripts/build-rust.sh

cd android
# Generate Gradle wrapper if missing (requires Gradle 8.11+ installed once)
if [ ! -f gradlew ]; then
  gradle wrapper --gradle-version 8.11
fi
chmod +x gradlew
./gradlew assembleDebug

echo "==> APK built:"
ls -lh app/build/outputs/apk/debug/*.apk
