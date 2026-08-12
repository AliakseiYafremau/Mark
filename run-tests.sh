#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TMP_DIR="$ROOT_DIR/tmp-gradle"
GRADLE_HOME_DIR="$ROOT_DIR/.gradle-local"
JAVA_HOME_DIR="${JAVA_HOME:-/opt/android-studio/jbr}"

mkdir -p "$TMP_DIR" "$GRADLE_HOME_DIR"

JAVA_HOME="$JAVA_HOME_DIR" \
TMPDIR="$TMP_DIR" \
GRADLE_USER_HOME="$GRADLE_HOME_DIR" \
  "$ROOT_DIR"/gradlew \
  -Djava.io.tmpdir="$TMP_DIR" \
  --no-daemon \
  testDebugUnitTest \
  testReleaseUnitTest
