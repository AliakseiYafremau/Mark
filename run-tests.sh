#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT_DIR="${TMPDIR:-/tmp}/mark-foundation-tests"

rm -rf "$OUT_DIR"
mkdir -p "$OUT_DIR"

kotlinc \
  "$ROOT_DIR"/src/domain \
  "$ROOT_DIR"/src/application \
  "$ROOT_DIR"/src/adapters \
  "$ROOT_DIR"/src/app \
  "$ROOT_DIR"/src/presentation/Strings.kt \
  "$ROOT_DIR"/src/presentation/NotePresentation.kt \
  "$ROOT_DIR"/tests \
  -include-runtime \
  -d "$OUT_DIR"/tests.jar

kotlin -classpath "$OUT_DIR"/tests.jar tests.TestMainKt
