#!/usr/bin/env bash
# Stops the GoldPay Spring Boot backend started by start-backend.sh.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PID_FILE="$ROOT_DIR/.run/backend.pid"
PORT="${GOLDPAY_BACKEND_PORT:-8080}"
HEALTH_URL="http://127.0.0.1:$PORT/actuator/health"

terminate_pid() {
  local pid="$1"
  local label="$2"
  if ! kill -0 "$pid" 2>/dev/null; then
    return 0
  fi

  echo "Stopping $label (PID $pid) ..."
  kill "$pid" 2>/dev/null || true
  for _ in $(seq 1 15); do
    if ! kill -0 "$pid" 2>/dev/null; then
      return 0
    fi
    sleep 1
  done

  echo "$label did not exit after 15s; sending SIGKILL."
  kill -9 "$pid" 2>/dev/null || true
}

if [[ -f "$PID_FILE" ]]; then
  PID="$(cat "$PID_FILE")"
  terminate_pid "$PID" "recorded backend process"
  rm -f "$PID_FILE"
fi

# spring-boot:run may leave a child JVM behind, so also clear the port.
LISTENERS="$(lsof -tiTCP:"$PORT" -sTCP:LISTEN 2>/dev/null || true)"
for pid in $LISTENERS; do
  COMMAND="$(ps -p "$pid" -o command= 2>/dev/null || true)"
  case "$COMMAND" in
    *GoldpayApplication*|*com.wallet.goldpay*|*goldpay-backend*|*spring-boot*)
      terminate_pid "$pid" "backend JVM"
      ;;
    *)
      echo "Leaving PID $pid on port $PORT alone (not a GoldPay process):"
      echo "  $COMMAND"
      ;;
  esac
done

if curl -fsS "$HEALTH_URL" >/dev/null 2>&1; then
  echo "Backend still responds at $HEALTH_URL. Stop it manually if needed." >&2
  exit 1
fi

echo "GoldPay backend stopped."
