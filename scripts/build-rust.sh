#!/usr/bin/env bash
# Build the Rust core for Android ABIs and copy .so files into jniLibs.
# Requires: Rust 1.80+, Android NDK r27+, cargo-ndk.
set -euo pipefail
cd "$(dirname "$0")/.."

echo "==> Adding Android targets"
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android || true

echo "==> Installing cargo-ndk (if needed)"
command -v cargo-ndk >/dev/null 2>&1 || cargo install cargo-ndk

export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-${ANDROID_HOME:-$HOME/Android/Sdk}/ndk/27.2.12479018}"
echo "ANDROID_NDK_HOME=$ANDROID_NDK_HOME"

OUT="android/app/src/main/jniLibs"
mkdir -p "$OUT"

echo "==> Building ferris_core for Android"
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o "$OUT" build --release -p ferris_core

echo "==> Done. .so files:"
find "$OUT" -name "*.so" -exec ls -lh {} \;
