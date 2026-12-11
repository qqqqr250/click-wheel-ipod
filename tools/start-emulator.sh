#!/usr/bin/env bash
# Start the API 30 emulator with a window (uses the local toolchain, no root).
set -euo pipefail
cd "$(dirname "$0")/.."
source ./env.sh

AVD="${1:-ipod30}"

exec "$ANDROID_HOME/emulator/emulator" -avd "$AVD" \
  -no-snapshot \
  -no-audio \
  -gpu swiftshader_indirect \
  -memory 1536 \
  -cores 2
