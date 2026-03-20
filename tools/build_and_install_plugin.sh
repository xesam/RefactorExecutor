#!/usr/bin/env bash
set -euo pipefail

BUMP_PART="patch"
SET_VERSION=""
NO_BUMP="false"
PLUGINS_DIR=""
PLUGIN_FOLDER_NAME=""
GRADLE_USER_HOME_VALUE="${GRADLE_USER_HOME:-$HOME/.gradle}"
DRY_RUN="false"

usage() {
  cat <<'EOF'
Build and install IDE bridge plugin into Android Studio plugin directory.

Usage:
  tools/build_and_install_plugin.sh [options]

Options:
  --no-bump                    Do not update pluginVersion.
  --part <major|minor|patch>   Version part to bump (default: patch).
  --set-version <x.y.z>        Set pluginVersion explicitly.
  --plugins-dir <path>         Override Android Studio plugins directory.
  --plugin-folder-name <name>  Override extracted plugin root folder name.
  --gradle-user-home <path>    Override GRADLE_USER_HOME (default: ~/.gradle or current env).
  --dry-run                    Print actions only.
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --no-bump)
      NO_BUMP="true"
      shift
      ;;
    --part)
      BUMP_PART="$2"
      shift 2
      ;;
    --set-version)
      SET_VERSION="$2"
      shift 2
      ;;
    --plugins-dir)
      PLUGINS_DIR="$2"
      shift 2
      ;;
    --plugin-folder-name)
      PLUGIN_FOLDER_NAME="$2"
      shift 2
      ;;
    --gradle-user-home)
      GRADLE_USER_HOME_VALUE="$2"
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

if [[ "$NO_BUMP" == "true" && -n "$SET_VERSION" ]]; then
  echo "--no-bump and --set-version cannot be used together." >&2
  exit 2
fi

if [[ "$NO_BUMP" == "true" ]]; then
  VERSION="$(python3 tools/bump_plugin_version.py --print-current)"
elif [[ -n "$SET_VERSION" ]]; then
  if [[ "$DRY_RUN" == "true" ]]; then
    VERSION="$(python3 tools/bump_plugin_version.py --set "$SET_VERSION" --next-only)"
  else
    VERSION="$(python3 tools/bump_plugin_version.py --set "$SET_VERSION" --quiet)"
  fi
else
  if [[ "$DRY_RUN" == "true" ]]; then
    VERSION="$(python3 tools/bump_plugin_version.py --part "$BUMP_PART" --next-only)"
  else
    VERSION="$(python3 tools/bump_plugin_version.py --part "$BUMP_PART" --quiet)"
  fi
fi

ZIP_PATH="refactor-bridge-plugin/build/distributions/refactor-executor-bridge-plugin-${VERSION}.zip"

echo "Using pluginVersion: $VERSION"
echo "Building plugin with GRADLE_USER_HOME=$GRADLE_USER_HOME_VALUE"

if [[ "$DRY_RUN" != "true" ]]; then
  GRADLE_USER_HOME="$GRADLE_USER_HOME_VALUE" ./refactor-bridge-plugin/gradlew -p refactor-bridge-plugin buildPlugin
fi

INSTALL_ARGS=(--zip "$ZIP_PATH")
if [[ -n "$PLUGINS_DIR" ]]; then
  INSTALL_ARGS+=(--plugins-dir "$PLUGINS_DIR")
fi
if [[ -n "$PLUGIN_FOLDER_NAME" ]]; then
  INSTALL_ARGS+=(--plugin-folder-name "$PLUGIN_FOLDER_NAME")
fi
if [[ "$DRY_RUN" == "true" ]]; then
  INSTALL_ARGS+=(--dry-run)
fi

tools/install_plugin_to_as.sh "${INSTALL_ARGS[@]}"
