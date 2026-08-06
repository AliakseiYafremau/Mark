#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

cat <<EOF
This project is now an Android application.

Open the project in Android Studio and run the 'app' configuration,
or use a local Gradle installation:

  gradle installDebug

Manifest:
  $ROOT_DIR/android/AndroidManifest.xml
EOF
