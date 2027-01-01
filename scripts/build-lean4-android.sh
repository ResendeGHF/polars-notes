#!/usr/bin/env bash
# Build the bundled on-device Lean 4 arm64-v8a runtime from the polars-lean4-android submodule.
# Usage: scripts/build-lean4-android.sh [--install-to app] [--ndk PATH] [--host-toolchain PATH]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PROJECT="$ROOT/polars-lean4-android"
if [ ! -x "$PROJECT/scripts/build-release.sh" ]; then
  echo "polars-lean4-android submodule is missing." >&2
  echo "Add it with: git submodule add https://github.com/ResendeGHF/polars-lean4-android.git polars-lean4-android" >&2
  exit 1
fi

INSTALL="$ROOT/app"
args=(--install-to "$INSTALL")
while [ $# -gt 0 ]; do
  case "$1" in
    --install-to) INSTALL="$2"; args=("--install-to" "$INSTALL"); shift 2 ;;
    *) args+=("$1"); shift ;;
  esac
done

exec "$PROJECT/scripts/build-release.sh" "${args[@]}"
