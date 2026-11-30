#!/usr/bin/env bash
# Streams the GoldPay iOS app's behavior logs — including the Alipay+ client
# SDK's internal logs (IAPTinyLogger) — live from the booted iOS Simulator.
#
# Usage:
#   ./scripts/watch-ios-logs.sh            # stream everything (default)
#   ./scripts/watch-ios-logs.sh sdk        # only SDK lines
#   ./scripts/watch-ios-logs.sh decode     # grep for decode/flow lines only
#
# Alternatively use Console.app: filter "com.goldpay.demo" or search "GoldPay".
set -euo pipefail

# Pick the first booted simulator.
UDID="$(xcrun simctl list devices | grep -m1 "Booted" | grep -oE '[A-F0-9-]{36}')"
if [[ -z "$UDID" ]]; then
  echo "No booted iOS Simulator found. Open Simulator.app (or run ./scripts/start-ios.sh) first." >&2
  exit 1
fi

PREDICATE='subsystem == "com.goldpay.demo" OR processImagePath CONTAINS "GoldPayDemo"'

case "${1:-all}" in
  sdk)
    PREDICATE='subsystem == "com.goldpay.demo" AND category == "SDK"'
    ;;
  decode)
    echo "Waiting for [FLOW]/[SDK] decode lines… (Ctrl+C to stop)"
    xcrun simctl spawn "$UDID" log stream --style compact --predicate "$PREDICATE" \
      | grep --line-buffered -i "decode\|FLOW\|process-qr\|scanQRPayment"
    exit 0
    ;;
esac

echo "Streaming logs from simulator $UDID … (Ctrl+C to stop)"
echo "Tip: the app writes lines like [GoldPay][SDK] [SDK] name=… for SDK internals."
exec xcrun simctl spawn "$UDID" log stream --style compact --predicate "$PREDICATE"
