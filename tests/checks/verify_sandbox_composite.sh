#!/usr/bin/env bash
set -euo pipefail

HOST="127.0.0.1"
PORT="17321"
GRADLE_USER_HOME_VALUE="${GRADLE_USER_HOME:-/tmp/gradle-home}"
APPLY_PLAN="docs/examples/plan-sandbox-composite-phase.json"
RECOVER_PLAN="docs/examples/plan-sandbox-composite-recover.json"

usage() {
  cat <<'EOF'
Verify composite refactor flow on android-refactor-sandbox:
preview -> apply -> build -> recover -> build.

Usage:
  tests/checks/verify_sandbox_composite.sh [options]

Options:
  --host <host>                 bridge endpoint host (default: 127.0.0.1)
  --port <port>                 bridge endpoint port (default: 17321)
  --gradle-user-home <path>     GRADLE_USER_HOME for sandbox build
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --host)
      HOST="$2"
      shift 2
      ;;
    --port)
      PORT="$2"
      shift 2
      ;;
    --gradle-user-home)
      GRADLE_USER_HOME_VALUE="$2"
      shift 2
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

for plan in "$APPLY_PLAN" "$RECOVER_PLAN"; do
  if [[ ! -f "$plan" ]]; then
    echo "Plan not found: $plan" >&2
    exit 2
  fi
done

echo "[composite] preview"
python3 executor/cli.py "$APPLY_PLAN" \
  --mode preview \
  --psi-adapter jetbrains \
  --resource-adapter jetbrains \
  --jetbrains-endpoint-host "$HOST" \
  --jetbrains-endpoint-port "$PORT" \
  --output /tmp/refactor-executor-composite.preview.json >/dev/null
cat /tmp/refactor-executor-composite.preview.json

echo "[composite] apply"
python3 executor/cli.py "$APPLY_PLAN" \
  --mode apply \
  --psi-adapter jetbrains \
  --resource-adapter jetbrains \
  --jetbrains-endpoint-host "$HOST" \
  --jetbrains-endpoint-port "$PORT" \
  --output /tmp/refactor-executor-composite.apply.json >/dev/null
cat /tmp/refactor-executor-composite.apply.json

echo "[composite] build after apply"
GRADLE_USER_HOME="$GRADLE_USER_HOME_VALUE" ./android-refactor-sandbox/gradlew -p android-refactor-sandbox :app:assembleDebug

echo "[composite] recover"
python3 executor/cli.py "$RECOVER_PLAN" \
  --mode apply \
  --psi-adapter jetbrains \
  --resource-adapter jetbrains \
  --jetbrains-endpoint-host "$HOST" \
  --jetbrains-endpoint-port "$PORT" \
  --output /tmp/refactor-executor-composite.recover.json >/dev/null
cat /tmp/refactor-executor-composite.recover.json

echo "[composite] build after recover"
GRADLE_USER_HOME="$GRADLE_USER_HOME_VALUE" ./android-refactor-sandbox/gradlew -p android-refactor-sandbox :app:assembleDebug

echo "[composite] done"
