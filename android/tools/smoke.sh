#!/usr/bin/env bash
# Installs the test build on the running emulator or phone, uses the app the way a person would (SmokeTest.kt), looks
# at the countdown and the widgets (GlanceTest.kt) and keeps the pictures in out/shots. Fails when a step does.
set -euo pipefail
cd "$(dirname "$0")/.."
apks="${1:-out}"
app="$(find "$apks" -name '*-debug.apk' | head -1)"
tests="$(find "$apks" -name '*-debug-androidTest.apk' | head -1)"
package="$(sed -n 's/^keepsky.applicationId=//p' gradle.properties).debug"

# A slow emulator's own launcher may stop answering; its dialog must not cover the app.
adb shell settings put global hide_error_dialogs 1
adb install -r -g "$app"
adb install -r -g "$tests"
mkdir -p out/shots
# The sky page of this same commit, where it was built; otherwise the app takes the one that is online.
sky=()
if [ -f "$apks/web/index.html" ]; then
  python3 tools/serve_web.py "$apks/web" 8098 &
  serving=$!
  trap 'kill "$serving" 2>/dev/null || true' EXIT
  adb reverse tcp:8098 tcp:8098
  sky=(-e sky http://localhost:8098/sky)
fi
: > out/smoke.txt
adb logcat -c
# What the phone said until its last moment, should the emulator stop.
adb logcat -v time > out/logcat.txt 2>/dev/null &

# One class at a time, each with its pictures fetched at once: an emulator that drops off later can't take them along.
# It sometimes does, for reasons of its own, and then the class gets one more try after a restart.
run() {
  # Pictures are also fetched while the test runs: when the emulator stops, the last one shows where.
  ( while timeout 20 adb shell true 2>/dev/null; do timeout 20 adb pull "/sdcard/Android/data/$package/files/shots/." out/shots >/dev/null 2>&1; sleep 4; done ) &
  local fetching=$!
  timeout 600 adb shell am instrument -w "${sky[@]}" -e class "app.keepsky.$1" "$package.test/androidx.test.runner.AndroidJUnitRunner" | tee "out/$1.txt" || true
  kill "$fetching" 2>/dev/null || true
  timeout 60 adb pull "/sdcard/Android/data/$package/files/shots/." out/shots || true
}
for class in GlanceTest SmokeTest; do
  run "$class"
  if ! timeout 20 adb shell true; then
    echo "The emulator went offline during $class; trying once more. Its last words:"
    grep -v "chatty" out/logcat.txt | tail -60 || true
    ls -t out/shots | head -3; free -m; pgrep -af qemu | cut -c1-200 || true; sudo dmesg 2>/dev/null | tail -8 || true
    timeout 20 adb reconnect offline || true
    # Only if it is still there: a stopped emulator can't be waited for.
    if timeout 60 adb wait-for-device; then run "$class"; fi
  fi
  cat "out/$class.txt" >> out/smoke.txt
done
timeout 30 adb logcat -d -b crash > out/shots/crash.txt || true
head -80 out/shots/crash.txt
# `am instrument` ends with success even when a test failed, so its words decide.
[ "$(grep -c '^OK (' out/smoke.txt)" = 2 ]
