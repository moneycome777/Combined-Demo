#!/usr/bin/env bash
# Starts the GoldPay Spring Boot backend on JDK 17.
# Set GOLDPAY_BACKEND_PORT=8081 to run on another port.
#
# The repository's .mvn/maven.config contains Docker-only options, so the
# sources are synced to a scratch directory outside the repo and started there.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RUN_DIR="$ROOT_DIR/.run"
PID_FILE="$RUN_DIR/backend.pid"
LOG_FILE="$RUN_DIR/backend.log"
BACKEND_DIR="${GOLDPAY_BACKEND_DIR:-/tmp/goldpay-backend}"
PORT="${GOLDPAY_BACKEND_PORT:-8080}"
HEALTH_URL="http://127.0.0.1:$PORT/actuator/health"
# application.properties uses ${PORT:8080}; Maven must inherit it for a custom port.
export PORT

mkdir -p "$RUN_DIR"

listener_pid() {
  lsof -tiTCP:"$PORT" -sTCP:LISTEN 2>/dev/null | head -n 1 || true
}

if curl -fsS "$HEALTH_URL" >/dev/null 2>&1; then
  echo "GoldPay backend is already healthy at $HEALTH_URL"
  pid="$(listener_pid)"
  if [[ -n "$pid" ]]; then
    echo "$pid" > "$PID_FILE"
  fi
  exit 0
fi

if [[ -f "$PID_FILE" ]]; then
  old_pid="$(cat "$PID_FILE")"
  if kill -0 "$old_pid" 2>/dev/null; then
    echo "Backend Maven process $old_pid is already starting."
    echo "Watch $LOG_FILE, or stop it with scripts/stop-backend.sh"
    exit 1
  fi
  rm -f "$PID_FILE"
fi

if [[ -n "$(listener_pid)" ]]; then
  echo "Port $PORT is already in use by PID $(listener_pid), but $HEALTH_URL is not healthy." >&2
  echo "Stop that process or set GOLDPAY_BACKEND_PORT." >&2
  exit 1
fi

JAVA_HOME_17="$(/usr/libexec/java_home -v 17 2>/dev/null || true)"
if [[ -z "$JAVA_HOME_17" ]]; then
  echo "JDK 17 not found. Install Temurin 17 (or set JAVA_HOME to a JDK 17)." >&2
  echo "Homebrew Maven may pick JDK 25, which breaks Lombok 1.18.30." >&2
  exit 1
fi
export JAVA_HOME="$JAVA_HOME_17"
export PATH="$JAVA_HOME/bin:$PATH"

MVN_BIN="$(command -v mvn || true)"
if [[ -z "$MVN_BIN" ]]; then
  echo "Maven (mvn) was not found in PATH." >&2
  exit 1
fi

echo "Using Java: $("$JAVA_HOME/bin/java" -version 2>&1 | head -n 1)"
echo "Syncing backend sources to $BACKEND_DIR ..."
mkdir -p "$BACKEND_DIR"
rsync -a --delete \
  --exclude '.git' \
  --exclude '.mvn' \
  --exclude 'target' \
  --exclude '.run' \
  --exclude 'ios' \
  --exclude 'iOS_MPPAlipayPlusClient_1.11.0' \
  --exclude 'logs' \
  --exclude '.codefuseone' \
  --exclude '.DS_Store' \
  "$ROOT_DIR/" "$BACKEND_DIR/"

echo "Starting Spring Boot on port $PORT ..."
# Keep the application log next to the repo even though Maven runs from
# $BACKEND_DIR, so there is always one predictable path to look at.
export LOG_DIR="$ROOT_DIR/logs"
# H2 stores its file here (see spring.datasource.url). An absolute path keeps
# wallet balances inside the repository instead of $BACKEND_DIR/data, which is
# re-synced on every start.
export GOLDPAY_DATA_DIR="$ROOT_DIR/data"
mkdir -p "$GOLDPAY_DATA_DIR"
(
  cd "$BACKEND_DIR"
  nohup "$MVN_BIN" -q spring-boot:run >"$LOG_FILE" 2>&1 &
  echo $! >"$PID_FILE"
)
MVN_PID="$(cat "$PID_FILE")"
echo "Maven PID: $MVN_PID"
echo "Launch log: $LOG_FILE"
echo "App log:    $LOG_DIR/goldpay.log"

for _ in $(seq 1 120); do
  if curl -fsS "$HEALTH_URL" >/dev/null 2>&1; then
    pid="$(listener_pid)"
    if [[ -n "$pid" ]]; then
      echo "$pid" > "$PID_FILE"
    fi
    echo "GoldPay backend is up: $HEALTH_URL"
    exit 0
  fi

  if ! kill -0 "$MVN_PID" 2>/dev/null; then
    echo "Backend exited during startup. Last log lines:" >&2
    tail -n 40 "$LOG_FILE" >&2 || true
    rm -f "$PID_FILE"
    exit 1
  fi
  sleep 1
done

echo "Timed out waiting for $HEALTH_URL. Last log lines:" >&2
tail -n 40 "$LOG_FILE" >&2 || true
exit 1
