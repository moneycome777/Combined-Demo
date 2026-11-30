#!/usr/bin/env bash
# Stops the iOS app and then the backend. Pass --shutdown to stop the simulator too.
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
"$SCRIPT_DIR/stop-ios.sh" "$@"
"$SCRIPT_DIR/stop-backend.sh"
