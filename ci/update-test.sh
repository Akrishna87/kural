#!/usr/bin/env bash
# Runs inside the Android emulator job, before the other tests: checks that this build installs
# over the published one as an update. Given a build signed with only the old public key too,
# checks that it can no longer replace this one.
# Usage: update-test.sh <apk> <published apk> [old key apk]
set -euo pipefail

APK="$1"
PREVIOUS="$2"
OLD_KEY="${3:-}"
PKG=io.github.akrishna87.podcasts
fail() { echo "UPDATE TEST FAILED: $*"; exit 1; }
first_install() { adb shell dumpsys package "$PKG" | grep -m1 firstInstallTime; }

[ -f "$PREVIOUS" ] || { echo "No published build to update from"; exit 0; }
adb wait-for-device
adb install "$PREVIOUS"
installed=$(first_install)
sleep 2
adb install -r "$APK" || fail "this build doesn't install over the published one"
[ "$(first_install)" = "$installed" ] || fail "the app was installed afresh instead of updated"
echo "PASS: installs over the published build"

if [ -f "$OLD_KEY" ]; then
  said=$(adb install -r "$OLD_KEY" 2>&1) && fail "an APK signed with the old public key still installs over this one"
  grep -q INSTALL_FAILED_UPDATE_INCOMPATIBLE <<< "$said" || fail "the old-key APK was refused for another reason: $said"
  echo "PASS: refuses an update signed with the old public key"
fi
adb uninstall "$PKG"
