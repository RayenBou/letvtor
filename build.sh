#!/usr/bin/env bash
# Usage: ./build.sh [debug|release] [major|minor|patch|none] [install]
set -euo pipefail
cd "$(dirname "$0")"

MODE="${1:-release}"
BUMP="${2:-patch}"
INSTALL="${3:-}"
DEVICE="${TV_DEVICE:-192.168.1.7:5555}"

CURRENT=$(grep -oE '^appVersion=.*' gradle.properties | cut -d= -f2)
IFS='.' read -r MAJOR MINOR PATCH <<< "$CURRENT"
case "$BUMP" in
  major) MAJOR=$((MAJOR + 1)); MINOR=0; PATCH=0 ;;
  minor) MINOR=$((MINOR + 1)); PATCH=0 ;;
  patch) PATCH=$((PATCH + 1)) ;;
  none) ;;
  *) echo "Unknown bump: $BUMP" >&2; exit 1 ;;
esac
VERSION="$MAJOR.$MINOR.$PATCH"
sed -i "s/^appVersion=.*/appVersion=$VERSION/" gradle.properties

case "$MODE" in
  debug) TASK=assembleDebug ;;
  release) TASK=assembleRelease ;;
  *) echo "Unknown mode: $MODE" >&2; exit 1 ;;
esac

./gradlew ":app:$TASK" -q
APK=$(ls app/build/outputs/apk/"$MODE"/*.apk | head -1)
echo "==> v$VERSION $(du -h "$APK" | cut -f1) $APK"

if [ "$INSTALL" = "install" ]; then
  adb connect "$DEVICE" >/dev/null
  adb -s "$DEVICE" install -r "$APK"
  adb -s "$DEVICE" shell monkey -p com.letvtor -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null
fi
