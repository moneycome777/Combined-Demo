#!/usr/bin/env bash
# Terminates GoldPayDemo. Pass --shutdown (or GOLDPAY_SHUTDOWN_SIMULATOR=1)
# to also shut down the simulator.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RUN_DIR="$ROOT_DIR/.run"
UDID_FILE="$RUN_DIR/ios-simulator.udid"
BUNDLE_ID="com.goldpay.demo"
SHUTDOWN=0

for arg in "$@"; do
  case "$arg" in
    --shutdown) SHUTDOWN=1 ;;
    *) echo "Unknown option: $arg" >&2; exit 2 ;;
  esac
done
if [[ "${GOLDPAY_SHUTDOWN_SIMULATOR:-0}" == "1" ]]; then
  SHUTDOWN=1
fi

UDID=""
if [[ -f "$UDID_FILE" ]]; then
  UDID="$(cat "$UDID_FILE")"
fi

if [[ -z "$UDID" ]]; then
  UDID="$(xcrun simctl list devices available -j | python3 -c '
import json, sys
data = json.load(sys.stdin)
booted = [
    device
    for runtime in data.get("devices", {}).values()
    for device in runtime
    if device.get("isAvailable", True) and device.get("state") == "Booted"
]
print(booted[0]["udid"] if booted else "")
')"
fi

if [[ -z "$UDID" ]]; then
  echo "No booted simulator found; nothing to stop."
  exit 0
fi

xcrun simctl terminate "$UDID" "$BUNDLE_ID" 2>/dev/null || true
echo "Terminated $BUNDLE_ID on simulator $UDID."

if [[ "$SHUTDOWN" == "1" ]]; then
  xcrun simctl shutdown "$UDID" 2>/dev/null || true
  echo "Shut down simulator $UDID."
fi
