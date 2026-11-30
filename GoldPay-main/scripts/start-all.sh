#!/usr/bin/env bash
# Starts the GoldPay backend, then builds and launches the iOS app.
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
"$SCRIPT_DIR/start-backend.sh"
"$SCRIPT_DIR/start-ios.sh"
