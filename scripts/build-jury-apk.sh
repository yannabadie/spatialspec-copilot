#!/bin/bash
# Build and verify the signed jury release APK.
# Signing material is supplied only through environment variables; no keystore path,
# Keychain service name or password is stored in the repository.
#   SPATIALSPEC_KEYSTORE         path to the keystore outside the repository (required)
#   SPATIALSPEC_KEYSTORE_PASS    keystore/key password (or set SPATIALSPEC_KEYCHAIN_SERVICE)
#   SPATIALSPEC_KEYCHAIN_SERVICE macOS Keychain service used only if PASS is unset
#   SPATIALSPEC_KEYCHAIN_ACCOUNT optional Keychain account (defaults to current user)
#   SPATIALSPEC_KEY_ALIAS        optional key alias (defaults to spatialspec-jury)
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT_DIR"

if [ -z "${SPATIALSPEC_KEYSTORE:-}" ]; then
  echo "SPATIALSPEC_KEYSTORE is not set (path to the keystore outside the repository)." >&2
  exit 2
fi
KEYSTORE="$SPATIALSPEC_KEYSTORE"

if [ ! -f "$KEYSTORE" ]; then
  echo "Keystore not found: $KEYSTORE" >&2
  exit 2
fi

if [ -z "${SPATIALSPEC_KEYSTORE_PASS:-}" ]; then
  if [ -z "${SPATIALSPEC_KEYCHAIN_SERVICE:-}" ]; then
    echo "Set SPATIALSPEC_KEYSTORE_PASS or SPATIALSPEC_KEYCHAIN_SERVICE." >&2
    exit 2
  fi
  ACCOUNT="${SPATIALSPEC_KEYCHAIN_ACCOUNT:-$(id -un)}"
  PASS="$(security find-generic-password -a "$ACCOUNT" -s "$SPATIALSPEC_KEYCHAIN_SERVICE" -w)"
  trap 'unset PASS SPATIALSPEC_KEYSTORE_PASS || true' EXIT
  export SPATIALSPEC_KEYSTORE_PASS="$PASS"
fi

export SPATIALSPEC_KEYSTORE="$KEYSTORE"
export SPATIALSPEC_KEY_ALIAS="${SPATIALSPEC_KEY_ALIAS:-spatialspec-jury}"

./gradlew assembleRelease --no-daemon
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
