#!/usr/bin/env bash
set -euo pipefail

SKIP_BUILD_INSTALL="false"
WITH_EXECUTOR="true"
STRICT_EXECUTOR="false"
WITH_SANDBOX_COMPOSITE="false"
RESTART_DRY_RUN="false"
PASS_THROUGH_ARGS=()

usage() {
  cat <<'EOF'
Build+install plugin, restart Android Studio, and verify bridge daemon in one command.

Usage:
  tools/update_plugin_and_verify.sh [--skip-build-install] [--without-executor] [--strict-executor] [--with-sandbox-composite] [restart_and_verify_bridge args...]

Examples:
  tools/update_plugin_and_verify.sh
  tools/update_plugin_and_verify.sh --skip-build-install --wait-seconds 10
  tools/update_plugin_and_verify.sh --skip-build-install --with-sandbox-composite
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --skip-build-install)
      SKIP_BUILD_INSTALL="true"
      shift
      ;;
    --without-executor)
      WITH_EXECUTOR="false"
      shift
      ;;
    --strict-executor)
      STRICT_EXECUTOR="true"
      shift
      ;;
    --with-sandbox-composite)
      WITH_SANDBOX_COMPOSITE="true"
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      if [[ "$1" == "--dry-run" ]]; then
        RESTART_DRY_RUN="true"
      fi
      PASS_THROUGH_ARGS+=("$1")
      shift
      ;;
  esac
done

if [[ "$SKIP_BUILD_INSTALL" != "true" ]]; then
  tools/build_and_install_plugin.sh
fi

if [[ ${#PASS_THROUGH_ARGS[@]} -gt 0 ]]; then
  tools/restart_and_verify_bridge.sh "${PASS_THROUGH_ARGS[@]}"
else
  tools/restart_and_verify_bridge.sh
fi

if [[ "$WITH_EXECUTOR" == "true" && "$RESTART_DRY_RUN" != "true" ]]; then
  EXECUTOR_ARGS=()
  if [[ "$STRICT_EXECUTOR" == "true" ]]; then
    EXECUTOR_ARGS+=(--strict)
  fi
  if [[ ${#EXECUTOR_ARGS[@]} -gt 0 ]]; then
    tests/checks/verify_executor_endpoint.sh "${EXECUTOR_ARGS[@]}"
  else
    tests/checks/verify_executor_endpoint.sh
  fi
fi

if [[ "$WITH_SANDBOX_COMPOSITE" == "true" && "$RESTART_DRY_RUN" != "true" ]]; then
  tests/checks/verify_sandbox_composite.sh
fi
