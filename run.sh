#!/usr/bin/env bash
# Build the debug APK and install it on the connected Android device / emulator.
set -euo pipefail
cd "$(dirname "$0")"
source ./env.sh

"$GRADLE" --no-daemon :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.ipod.player/.MainActivity
