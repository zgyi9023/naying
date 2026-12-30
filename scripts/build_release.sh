#!/usr/bin/env bash
# SeedHub 一键发版脚本 (v4.0)
# 用法: scripts/build_release.sh [versionName]
# 作用: 锁 JDK21 -> clean -> assembleRelease -> 验签/debuggable/体积 -> 归档到根目录 SeedHub-v<ver>-release.apk
set -euo pipefail

cd "$(dirname "$0")/.."
ROOT="$(pwd)"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
GRADLE="${GRADLE:-$HOME/gradle-dist/gradle-8.7/bin/gradle}"
VER="${1:-4.0}"

echo "== JDK =="; "$JAVA_HOME/bin/java" -version
echo "== clean =="; "$GRADLE" clean --console=plain
echo "== assembleRelease =="; "$GRADLE" :app:assembleRelease --console=plain

APK="app/build/outputs/apk/release/app-release.apk"
[ -f "$APK" ] || { echo "release apk 未生成"; exit 1; }

BT="$ANDROID_HOME/build-tools/34.0.0"
echo "== 验签 =="; "$BT/apksigner" verify --print-certs "$APK" | head -5
echo "== 元信息 =="; "$BT/aapt2" dump badging "$APK" | grep -E "package:|application-label" | head -3
SIZE=$(du -h "$APK" | cut -f1)
echo "== 体积 =="; echo "$SIZE"

OUT="$ROOT/SeedHub-v${VER}-release.apk"
cp -f "$APK" "$OUT"
echo "== 已归档 =="; echo "$OUT ($SIZE)"
