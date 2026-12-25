#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")" && pwd)"
if [ -n "${ADB:-}" ]; then
  :
elif [ -n "${ANDROID_HOME:-}" ] && [ -x "$ANDROID_HOME/platform-tools/adb" ]; then
  ADB="$ANDROID_HOME/platform-tools/adb"
elif [ -n "${ANDROID_SDK_ROOT:-}" ] && [ -x "$ANDROID_SDK_ROOT/platform-tools/adb" ]; then
  ADB="$ANDROID_SDK_ROOT/platform-tools/adb"
elif command -v adb >/dev/null 2>&1; then
  ADB="$(command -v adb)"
else
  ADB="$HOME/Library/Android/sdk/platform-tools/adb"
fi
APK="$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk"

cd "$ROOT_DIR"
./gradlew assembleDebug --no-daemon

if [ ! -x "$ADB" ]; then
  echo "找不到 adb: $ADB" >&2
  exit 1
fi

DEVICES="$("$ADB" devices | awk 'NR>1 && $2=="device" {print $1}')"
if [ -z "$DEVICES" ]; then
  echo "未检测到已授权的 adb 设备，请确认 USB 调试与授权弹窗" >&2
  exit 1
fi

COUNT="$(printf '%s\n' "$DEVICES" | wc -l | tr -d ' ')"
if [ "$COUNT" -gt 1 ] && [ -z "${ANDROID_SERIAL:-}" ]; then
  echo "检测到 $COUNT 台设备，请设置 ANDROID_SERIAL 后重试：" >&2
  printf '%s\n' "$DEVICES" >&2
  exit 1
fi

SERIAL="${ANDROID_SERIAL:-$DEVICES}"
"$ADB" -s "$SERIAL" install -r "$APK"
echo "已安装 $APK -> $SERIAL"
