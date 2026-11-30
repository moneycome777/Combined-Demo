#!/usr/bin/env bash
# Builds and launches GoldPayDemo in an iOS Simulator.
# Override the device with GOLDPAY_SIMULATOR="iPhone 17 Pro Max".
# Point the app at another backend for this launch with:
#   GOLDPAY_ENV=server                    # use the URL saved for the Server environment
#   GOLDPAY_BASE_URL=https://host[:port]  # explicit override (wins over GOLDPAY_ENV)
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
IOS_DIR="$ROOT_DIR/ios"
PROJECT="$IOS_DIR/GoldPayDemo.xcodeproj"
SCHEME="GoldPayDemo"
BUNDLE_ID="com.goldpay.demo"
DERIVED_DATA="$IOS_DIR/.build"
RUN_DIR="$ROOT_DIR/.run"
UDID_FILE="$RUN_DIR/ios-simulator.udid"
SIM_NAME="${GOLDPAY_SIMULATOR:-iPhone 17 Pro}"
PORT="${GOLDPAY_BACKEND_PORT:-8080}"

command -v xcodebuild >/dev/null 2>&1 || { echo "xcodebuild not found. Install Xcode." >&2; exit 1; }
command -v xcrun >/dev/null 2>&1 || { echo "xcrun not found. Install Xcode." >&2; exit 1; }

UDID="$(xcrun simctl list devices available -j | python3 -c '
import json, sys
name = sys.argv[1].strip()
data = json.load(sys.stdin)
devices = [
    device
    for runtime in data.get("devices", {}).values()
    for device in runtime
    if device.get("isAvailable", True)
]
iphones = [device for device in devices if device.get("name", "").startswith("iPhone")]
booted = [device for device in iphones if device.get("state") == "Booted"]
exact = [device for device in iphones if name and device.get("name") == name]
pick = (exact or booted or iphones or devices or [None])[0]
print(pick.get("udid", "") if pick else "")
' "$SIM_NAME")"

if [[ -z "$UDID" ]]; then
  echo "No available iPhone simulator found. Install an iOS Simulator runtime in Xcode." >&2
  exit 1
fi

echo "Using simulator: $SIM_NAME ($UDID)"
xcrun simctl boot "$UDID" 2>/dev/null || true
open -a Simulator --args -CurrentDeviceUDID "$UDID" >/dev/null 2>&1 || true
xcrun simctl bootstatus "$UDID" -b

echo "Building GoldPayDemo ..."
xcodebuild \
  -project "$PROJECT" \
  -scheme "$SCHEME" \
  -configuration Debug \
  -destination "platform=iOS Simulator,id=$UDID" \
  -derivedDataPath "$DERIVED_DATA" \
  -quiet build

APP_PATH="$DERIVED_DATA/Build/Products/Debug-iphonesimulator/GoldPayDemo.app"
if [[ ! -d "$APP_PATH" ]]; then
  echo "Build output not found at $APP_PATH" >&2
  exit 1
fi

echo "Installing and launching $BUNDLE_ID ..."
xcrun simctl install "$UDID" "$APP_PATH"
xcrun simctl terminate "$UDID" "$BUNDLE_ID" 2>/dev/null || true

LAUNCH_ARGS=()
if [[ -n "${GOLDPAY_ENV:-}" ]]; then
  LAUNCH_ARGS+=("-env" "$GOLDPAY_ENV")
fi
if [[ -n "${GOLDPAY_BASE_URL:-}" ]]; then
  LAUNCH_ARGS+=("-baseURL" "$GOLDPAY_BASE_URL")
fi
if [[ ${#LAUNCH_ARGS[@]} -gt 0 ]]; then
  xcrun simctl launch "$UDID" "$BUNDLE_ID" "${LAUNCH_ARGS[@]}"
else
  xcrun simctl launch "$UDID" "$BUNDLE_ID"
fi

mkdir -p "$RUN_DIR"
echo "$UDID" > "$UDID_FILE"

HEALTH_URL="${GOLDPAY_BASE_URL:-http://127.0.0.1:$PORT}"
if curl -fsS "$HEALTH_URL/actuator/health" >/dev/null 2>&1; then
  echo "Backend reachable at $HEALTH_URL"
elif [[ -n "${GOLDPAY_BASE_URL:-}" ]]; then
  echo "Note: $HEALTH_URL/actuator/health is not reachable from this Mac."
  echo "      Check the deployed backend before signing in."
elif [[ -n "${GOLDPAY_ENV:-}" ]]; then
  echo "Using the app's saved '$GOLDPAY_ENV' environment; the launch-time health check skips the local port."
else
  echo "Note: GoldPay backend is not reachable at http://127.0.0.1:$PORT"
  echo "      Start it with scripts/start-backend.sh before logging in."
fi
