#!/usr/bin/env bash
# Captures the ATrace sections emitted by the native audio callback.
# Usage: ./tools/capture_perfetto.sh [output-file]
set -euo pipefail

OUT="${1:-/tmp/sfz-player.perfetto-trace}"
REMOTE="/data/misc/perfetto-traces/sfz-player.perfetto-trace"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

if ! command -v adb >/dev/null 2>&1; then
  echo "adb is not installed or not in PATH" >&2
  exit 1
fi

if ! adb get-state >/dev/null 2>&1; then
  echo "No Android device or emulator connected" >&2
  exit 1
fi

echo "Capturing 15 seconds of Perfetto data..."
adb shell rm -f "$REMOTE" || true
adb shell perfetto --txt -c - -o "$REMOTE" < "$ROOT/tools/perfetto_sfz.cfg"
adb pull "$REMOTE" "$OUT"
adb shell rm -f "$REMOTE" || true
echo "Trace saved to $OUT"
echo "Open it at https://ui.perfetto.dev and look for sfz.audio.* slices."
