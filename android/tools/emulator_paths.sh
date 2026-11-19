#!/usr/bin/env bash
# Spec C 9e E-A1 and E-A2 on an Android emulator or phone that is already running.
# Usage: tools/emulator_paths.sh <adb serial>   (build first: ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest)
# Env: ADB (default: adb on PATH), ADB_PORT (default 5037).
set -u
SERIAL="${1:?give the adb serial, for example emulator-5580}"
ADB="${ADB:-adb}"
A=("$ADB" -P "${ADB_PORT:-5037}" -s "$SERIAL")
PKG=com.midknightltd.chalkticket
RUNNER="$PKG.test/androidx.test.runner.AndroidJUnitRunner"
cd "$(dirname "$0")/.."
"${A[@]}" uninstall "$PKG" >/dev/null 2>&1
"${A[@]}" uninstall "$PKG.test" >/dev/null 2>&1
"${A[@]}" install -r app/build/outputs/apk/debug/app-debug.apk >/dev/null || exit 2
"${A[@]}" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >/dev/null || exit 2

fail=0
run() { # $1 = class or class#method
  out=$("${A[@]}" shell am instrument -w -e class "$PKG.ui.$1" "$RUNNER" 2>&1)
  echo "$out" | grep -E "^OK|^FAILURES|Tests run|^[0-9]+\) |AssertionError|Exception:" | head -40
  echo "$out" | grep -q "^OK (" || fail=1
}
echo "== E-A1 happy path"; run EmulatorHappyTest
echo "== E-A2 bad path"; run EmulatorBadTest
echo "== E-A2 process death: type the note, kill the app, open it again"
run "EmulatorProcessDeathTest#step1TypeTheNote"
"${A[@]}" shell am force-stop "$PKG"
pid=$("${A[@]}" shell pidof "$PKG" | tr -d '\r')
[ -z "$pid" ] && echo "the app process is gone" || { echo "the app process is still alive: $pid"; fail=1; }
run "EmulatorProcessDeathTest#step2TheNoteIsStillThere"
[ $fail = 0 ] && echo "ALL PASSED" || echo "SOME FAILED"
exit $fail
