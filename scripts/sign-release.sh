#!/usr/bin/env bash
# Builds the release APK and signs it with the release key, into build/material-island-<version>.apk.
# The key is not in this repository. MATERIAL_ISLAND_KEYS is the folder that has it:
#   release.p12   the key
#   password.txt  its password
#   lineage       proof that this key replaces the debug key 1.4 and older were signed with,
#                 without which phones that have one of those refuse the update
set -euo pipefail
cd "$(dirname "$0")/.."
export MSYS_NO_PATHCONV=1 # Or Git Bash rewrites the arguments on Windows.

keys="${MATERIAL_ISLAND_KEYS:-$HOME/.android-signing/material-island}"
sdk="${ANDROID_HOME:-${LOCALAPPDATA:-$HOME}/Android/Sdk}"
if command -v cygpath > /dev/null; then keys="$(cygpath -m "$keys")"; sdk="$(cygpath -m "$sdk")"; fi
apksigner="$(ls -d "$sdk"/build-tools/*/ | sort -V | tail -1)lib/apksigner.jar"
version="$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)"
out="build/material-island-$version.apk"

./gradlew :app:assembleRelease
mkdir -p build
# Every phone this runs on knows about replaced keys, so the older kinds of signature are not needed.
java -jar "$apksigner" sign \
  --ks "$keys/release.p12" --ks-pass "file:$keys/password.txt" \
  --lineage "$keys/lineage" --rotation-min-sdk-version 28 \
  --v1-signing-enabled false --v2-signing-enabled false --v3-signing-enabled true --v4-signing-enabled false \
  --out "$out" app/build/outputs/apk/release/app-release.apk
java -jar "$apksigner" verify --print-certs "$out"
echo "$out"
