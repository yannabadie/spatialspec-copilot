#!/bin/bash
# Build and verify the signed jury release APK.
# The keystore lives OUTSIDE the repository; its password is read from macOS Keychain
# and only passed to Gradle through process environment variables (never logged).
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT_DIR"

if [ -f "$ROOT_DIR/.pico-tooling/env-634.sh" ]; then
  # shellcheck disable=SC1091
  source "$ROOT_DIR/.pico-tooling/env-634.sh"
fi

KEYSTORE="${SPATIALSPEC_KEYSTORE:-$HOME/Library/Application Support/SpatialSpecCopilot/keys/spatialspec-jury-release.jks}"
KEY_ALIAS="${SPATIALSPEC_KEY_ALIAS:-spatialspec-jury}"
SERVICE="${SPATIALSPEC_KEYCHAIN_SERVICE:-spatialspec-jury-release-keystore}"
ACCOUNT="${SPATIALSPEC_KEYCHAIN_ACCOUNT:-${USER:-$(id -un)}}"

if [ ! -f "$KEYSTORE" ]; then
  echo "Keystore not found: $KEYSTORE" >&2
  exit 2
fi

PASS="$(security find-generic-password -a "$ACCOUNT" -s "$SERVICE" -w)"
trap 'unset PASS SPATIALSPEC_KEYSTORE_PASS || true' EXIT

export SPATIALSPEC_KEYSTORE="$KEYSTORE"
export SPATIALSPEC_KEYSTORE_PASS="$PASS"
export SPATIALSPEC_KEY_ALIAS="$KEY_ALIAS"
export ANDROID_USER_HOME="${ANDROID_USER_HOME:-$ROOT_DIR/.pico-tooling/android-user-home}"
export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$ROOT_DIR/.pico-tooling/gradle-home}"

if [ "${SPATIALSPEC_LOCK_HELD:-0}" = "1" ]; then
  ./gradlew assembleRelease --no-daemon
elif command -v python3 >/dev/null 2>&1 && [ -f "$ROOT_DIR/.pico-tooling/with-lock.py" ]; then
  python3 "$ROOT_DIR/.pico-tooling/with-lock.py" ./gradlew assembleRelease --no-daemon
else
  ./gradlew assembleRelease --no-daemon
fi
unset SPATIALSPEC_KEYSTORE_PASS PASS

APK="$ROOT_DIR/app/build/outputs/apk/release/app-release.apk"
if [ ! -f "$APK" ]; then
  APK="$ROOT_DIR/app/build/outputs/apk/release/app-release-unsigned.apk"
  echo "Expected signed app-release.apk; found only $APK" >&2
  exit 3
fi

APKSIGNER="$(find "${ANDROID_HOME:-$HOME/Library/Android/sdk}/build-tools" -name apksigner -type f 2>/dev/null | sort | tail -1)"
"$APKSIGNER" verify --verbose --print-certs "$APK"
shasum -a 256 "$APK"
