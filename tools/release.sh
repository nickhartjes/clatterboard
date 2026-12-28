#!/usr/bin/env bash
# Publishes the committed code as a new version. TVs pick it up by themselves.
#
#   1. raise appVersion in gradle.properties and commit
#   2. tools/release.sh "What changed"
set -euo pipefail
cd "$(dirname "$0")/.."

version=$(sed -n 's/^appVersion=//p' gradle.properties)
notes=${1:?usage: tools/release.sh "What changed"}
apk=app/build/outputs/apk/release/app-release.apk

[ -z "$(git status --porcelain)" ] || { echo "Commit your changes first." >&2; exit 1; }
[ -f ~/.android/split-flap/signing.properties ] || { echo "The release key is missing." >&2; exit 1; }
! gh release view "v$version" >/dev/null 2>&1 || { echo "v$version is already published." >&2; exit 1; }

./gradlew -q :app:testDebugUnitTest :app:assembleRelease
# Always the same name: the Downloader code points at releases/latest/download/split-flap.apk.
mkdir -p build
cp "$apk" build/split-flap.apk
git push origin HEAD
gh release create "v$version" build/split-flap.apk \
    --target "$(git rev-parse HEAD)" --title "Split Flap $version" --notes "$notes"
