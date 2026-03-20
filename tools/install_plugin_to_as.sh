#!/usr/bin/env bash
set -euo pipefail

ZIP_PATH=""
PLUGINS_DIR=""
PLUGIN_FOLDER_NAME=""
DRY_RUN="false"

usage() {
  cat <<'EOF'
Install built plugin zip into Android Studio plugin directory.

Usage:
  tools/install_plugin_to_as.sh [--zip <path>] [--plugins-dir <path>] [--plugin-folder-name <name>] [--dry-run]

Notes:
  - If --plugins-dir is omitted, script auto-detects latest Android Studio config dir.
  - Requires IDE restart to load new plugin binaries.
EOF
}

detect_plugins_dir() {
  local os_name
  os_name="$(uname -s)"
  local candidate=""

  if [[ "$os_name" == "Darwin" ]]; then
    local base="$HOME/Library/Application Support/Google"
    candidate="$(ls -dt "$base"/AndroidStudio* 2>/dev/null | head -n 1 || true)"
  elif [[ "$os_name" == "Linux" ]]; then
    local base="$HOME/.local/share/Google"
    candidate="$(ls -dt "$base"/AndroidStudio* 2>/dev/null | head -n 1 || true)"
  else
    echo "Unsupported OS for auto-detection: $os_name" >&2
    echo "Please pass --plugins-dir manually." >&2
    return 2
  fi

  if [[ -z "$candidate" ]]; then
    echo "No Android Studio config directory found. Please pass --plugins-dir manually." >&2
    return 2
  fi

  echo "$candidate/plugins"
}

detect_zip_path() {
  local latest
  latest="$(ls -t refactor-bridge-plugin/build/distributions/refactor-executor-bridge-plugin-*.zip 2>/dev/null | head -n 1 || true)"
  if [[ -z "$latest" ]]; then
    echo "No built plugin zip found. Run build first." >&2
    return 2
  fi
  echo "$latest"
}

detect_plugin_folder_name() {
  local zip_path="$1"
  local top_level
  top_level="$(zipinfo -1 "$zip_path" | head -n 1 | cut -d'/' -f1)"
  if [[ -z "$top_level" ]]; then
    echo "Unable to detect plugin folder name from zip: $zip_path" >&2
    return 2
  fi
  echo "$top_level"
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --zip)
      ZIP_PATH="$2"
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

if [[ -z "$ZIP_PATH" ]]; then
  ZIP_PATH="$(detect_zip_path)"
fi
if [[ -z "$PLUGINS_DIR" ]]; then
  PLUGINS_DIR="$(detect_plugins_dir)"
fi
if [[ -z "$PLUGIN_FOLDER_NAME" ]]; then
  if [[ -f "$ZIP_PATH" ]]; then
    PLUGIN_FOLDER_NAME="$(detect_plugin_folder_name "$ZIP_PATH")"
  else
    PLUGIN_FOLDER_NAME="refactor-executor-bridge-plugin"
  fi
fi

if [[ "$DRY_RUN" != "true" && ! -f "$ZIP_PATH" ]]; then
  echo "Zip not found: $ZIP_PATH" >&2
  exit 2
fi

if [[ "$DRY_RUN" == "true" ]]; then
  echo "[dry-run] zip: $ZIP_PATH"
  echo "[dry-run] plugins dir: $PLUGINS_DIR"
  echo "[dry-run] plugin folder: $PLUGIN_FOLDER_NAME"
  exit 0
fi

mkdir -p "$PLUGINS_DIR"
rm -rf "$PLUGINS_DIR/$PLUGIN_FOLDER_NAME"
unzip -oq "$ZIP_PATH" -d "$PLUGINS_DIR"

echo "Installed plugin to: $PLUGINS_DIR/$PLUGIN_FOLDER_NAME"
echo "Please restart Android Studio to load this build."
