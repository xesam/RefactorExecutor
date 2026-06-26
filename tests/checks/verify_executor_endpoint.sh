#!/usr/bin/env bash
set -euo pipefail

PLAN_PATH=""
HOST="127.0.0.1"
PORT="17321"
MODE="preview"
OUTPUT_FILE="/tmp/refactor-executor-e2e-result.json"
STRICT="false"
AUTO_PLAN_FILE=""

usage() {
  cat <<'EOF'
Run executor CLI against IDE bridge endpoint for end-to-end verification.

Usage:
  tests/checks/verify_executor_endpoint.sh [options]

Options:
  --plan <path>         Refactor plan path (default: auto-generate convert_java_to_kotlin preview plan from sandbox FeedViewModel.java)
  --host <host>         endpoint host (default: 127.0.0.1)
  --port <port>         endpoint port (default: 17321)
  --mode <mode>         executor mode: preview|apply (default: preview)
  --output <path>       executor output file (default: /tmp/refactor-executor-e2e-result.json)
  --strict              fail when python deps or executor run is unavailable
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --plan)
      PLAN_PATH="$2"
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
    --mode)
      MODE="$2"
      shift 2
      ;;
    --output)
      OUTPUT_FILE="$2"
      shift 2
      ;;
    --strict)
      STRICT="true"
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

if [[ ! -f "$PLAN_PATH" ]]; then
  if [[ -n "$PLAN_PATH" ]]; then
    echo "Plan not found: $PLAN_PATH" >&2
    exit 2
  fi
fi

if ! python3 -c "import jsonschema" >/dev/null 2>&1; then
  msg="Skip executor E2E: python package 'jsonschema' is not installed."
  if [[ "$STRICT" == "true" ]]; then
    echo "$msg" >&2
    exit 1
  fi
  echo "$msg"
  exit 0
fi

mkdir -p "$(dirname "$OUTPUT_FILE")"

if [[ -z "$PLAN_PATH" ]]; then
  FEED_VM_FILE="$(rg --files android-refactor-sandbox/app/src/main/java | rg 'FeedViewModel\.java$' | head -n 1 || true)"
  if [[ -z "$FEED_VM_FILE" ]]; then
    msg="Skip executor E2E: cannot find FeedViewModel.java in sandbox."
    if [[ "$STRICT" == "true" ]]; then
      echo "$msg" >&2
      exit 1
    fi
    echo "$msg"
    exit 0
  fi

  PACKAGE_LINE="$(rg -n '^package ' "$FEED_VM_FILE" | head -n 1 | cut -d: -f2- || true)"
  if [[ -z "$PACKAGE_LINE" ]]; then
    msg="Skip executor E2E: cannot parse package from $FEED_VM_FILE."
    if [[ "$STRICT" == "true" ]]; then
      echo "$msg" >&2
      exit 1
    fi
    echo "$msg"
    exit 0
  fi

  PACKAGE_NAME="$(echo "$PACKAGE_LINE" | sed -E 's/^package[[:space:]]+([^;]+);$/\1/' | tr -d '[:space:]')"
  CLASS_NAME="$(basename "$FEED_VM_FILE" .java)"
  CLASS_FQN="${PACKAGE_NAME}.${CLASS_NAME}"
  AUTO_PLAN_FILE="/tmp/refactor-executor-auto-preview-plan.json"

  python3 - <<'PY' "$AUTO_PLAN_FILE" "$CLASS_FQN"
import json
import sys
from pathlib import Path

plan_file = Path(sys.argv[1])
class_fqn = sys.argv[2]

plan = {
    "version": "1.0",
    "plan_id": "plan_auto_convert_java_to_kotlin_preview_smoke",
    "project": "android-refactor-sandbox",
    "operations": [
        {
            "id": "op1",
            "type": "convert_java_to_kotlin",
            "engine": "psi",
            "module": "app",
            "safety_level": "medium",
            "params": {
                "class_fqn": class_fqn,
            },
        }
    ],
}
plan_file.write_text(json.dumps(plan, ensure_ascii=True, indent=2), encoding="utf-8")
PY

  PLAN_PATH="$AUTO_PLAN_FILE"
fi

python3 executor/cli.py "$PLAN_PATH" \
  --mode "$MODE" \
  --psi-adapter jetbrains \
  --resource-adapter jetbrains \
  --jetbrains-endpoint-host "$HOST" \
  --jetbrains-endpoint-port "$PORT" \
  --output "$OUTPUT_FILE" >/dev/null

python3 - <<'PY' "$OUTPUT_FILE"
import json
import sys
from pathlib import Path

path = Path(sys.argv[1])
if not path.exists():
    print(f"Executor output not found: {path}", file=sys.stderr)
    raise SystemExit(1)

data = json.loads(path.read_text(encoding="utf-8"))
status = data.get("status")
if status != "succeeded":
    print(f"Executor E2E failed, status={status}, output={data}", file=sys.stderr)
    raise SystemExit(1)

operations = data.get("operations") or []
if len(operations) != 1:
    print(f"Executor E2E expected exactly one operation, output={data}", file=sys.stderr)
    raise SystemExit(1)

operation = operations[0]
if operation.get("type") != "convert_java_to_kotlin":
    print(f"Executor E2E ran unexpected operation type={operation.get('type')}, output={data}", file=sys.stderr)
    raise SystemExit(1)

diff_summary = operation.get("diff_summary") or []
if not any("Convert Java class to Kotlin:" in item for item in diff_summary):
    print(f"Executor E2E missing convert_java_to_kotlin preview summary, output={data}", file=sys.stderr)
    raise SystemExit(1)

print(f"Executor E2E passed: {path}")
PY

if [[ -n "$AUTO_PLAN_FILE" ]]; then
  rm -f "$AUTO_PLAN_FILE"
fi
