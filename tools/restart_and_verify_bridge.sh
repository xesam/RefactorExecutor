#!/usr/bin/env bash
set -euo pipefail

APP_NAME="Android Studio"
HOST="127.0.0.1"
PORT="17321"
WAIT_SECONDS="20"
RETRIES="40"
DRY_RUN="false"
PROJECT_PATH="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/android-refactor-sandbox"

SMOKE_CLASS_FQN="io.github.xesam.android.refactordemo.domain.feed3.FeedViewModel"

usage() {
  cat <<'EOF'
Restart Android Studio and verify bridge daemon endpoint.

Usage:
  tools/restart_and_verify_bridge.sh [options]

Options:
  --app-name <name>         macOS app name for open -a (default: Android Studio)
  --host <host>             bridge host (default: 127.0.0.1)
  --port <port>             bridge port (default: 17321)
  --wait-seconds <seconds>  initial wait after IDE launch (default: 20)
  --retries <count>         connect retries after wait (default: 40)
  --project-path <path>     project to open before smoke check (default: ./android-refactor-sandbox)
  --dry-run                 print planned actions only
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --app-name)
      APP_NAME="$2"
      shift 2
      ;;
    --host)
      HOST="$2"
      shift 2
      ;;
    --port)
      PORT="$2"
      shift 2
      ;;
    --wait-seconds)
      WAIT_SECONDS="$2"
      shift 2
      ;;
    --retries)
      RETRIES="$2"
      shift 2
      ;;
    --project-path)
      PROJECT_PATH="$2"
      shift 2
      ;;
    --dry-run)
      DRY_RUN="true"
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "Unknown argument: $1" >&2
      usage
      exit 2
      ;;
  esac
done

echo "App: $APP_NAME"
echo "Bridge endpoint: $HOST:$PORT"
echo "Wait seconds: $WAIT_SECONDS"
echo "Retries: $RETRIES"
echo "Project path: $PROJECT_PATH"

if [[ "$DRY_RUN" == "true" ]]; then
  echo "[dry-run] would quit + reopen IDE, then validate daemon."
  exit 0
fi

# Try graceful quit first. If blocked by dialog, fallback to pkill.
osascript -e "tell application \"$APP_NAME\" to quit" >/dev/null 2>&1 || true
sleep 2
pkill -f "$APP_NAME" >/dev/null 2>&1 || true
sleep 1
open -a "$APP_NAME"
if [[ -d "$PROJECT_PATH" ]]; then
  sleep 2
  open -a "$APP_NAME" "$PROJECT_PATH"
fi

sleep "$WAIT_SECONDS"

attempt=1
while true; do
  if nc -z "$HOST" "$PORT" >/dev/null 2>&1; then
    break
  fi
  if [[ "$attempt" -ge "$RETRIES" ]]; then
    echo "Bridge daemon endpoint is not reachable after restart: $HOST:$PORT" >&2
    exit 1
  fi
  attempt=$((attempt + 1))
  sleep 1
done

request="$(cat <<EOF
{"version":"1.0","action":"execute_operation","mode":"preview","operation":{"id":"smoke","type":"convert_java_to_kotlin","engine":"psi","params":{"class_fqn":"$SMOKE_CLASS_FQN"}}}
EOF
)"

attempt=1
while true; do
  response="$(printf '%s\n' "$request" | nc "$HOST" "$PORT" | tr -d '\r')"
  echo "Smoke response: $response"
  if python3 - <<'PY' "$response"
import json
import sys

raw = sys.argv[1].strip()
if not raw:
    print("Empty daemon response", file=sys.stderr)
    raise SystemExit(1)

try:
    data = json.loads(raw)
except json.JSONDecodeError as exc:
    print(f"Invalid daemon JSON: {exc}", file=sys.stderr)
    raise SystemExit(1)

status = data.get("status")
if status != "succeeded":
    print(f"Daemon smoke failed, status={status}, payload={data}", file=sys.stderr)
    raise SystemExit(1)

diff_summary = data.get("diff_summary") or []
if not any("Convert Java class to Kotlin:" in item for item in diff_summary):
    print(f"Daemon smoke did not exercise convert_java_to_kotlin preview, payload={data}", file=sys.stderr)
    raise SystemExit(1)

print("Bridge daemon smoke check passed.")
PY
  then
    break
  fi

  if [[ "$attempt" -ge "$RETRIES" ]]; then
    echo "Bridge daemon smoke did not pass after retries." >&2
    exit 1
  fi
  attempt=$((attempt + 1))
  sleep 2
done
