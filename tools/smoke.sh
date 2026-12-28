#!/usr/bin/env bash
# Starts the built app on a TV emulator, walks through every mode, the panel and the screensaver, and
# fails if it crashes. Uses a running emulator, or starts the one named in CLATTERBOARD_AVD.
set -euo pipefail
cd "$(dirname "$0")/.."

apk=${1:-app/build/outputs/apk/release/app-release.apk}
app=io.github.nickhartjes.clatterboard
sdk=${ANDROID_HOME:-$HOME/Android/Sdk}
avd=${CLATTERBOARD_AVD:-splitflap-tv}
# Not "adb" from the PATH: only this one is sure to belong to the SDK. And never a real TV.
adb=$sdk/platform-tools/adb
device() { "$adb" devices | awk '/^emulator-.*device$/ { print $1; exit }'; }

serial=$(device)
if [ -z "$serial" ]; then
    echo "Starting emulator $avd"
    nohup "$sdk/emulator/emulator" -avd "$avd" -no-window -no-snapshot-save >/dev/null 2>&1 &
    for _ in {1..90}; do
        serial=$(device)
        [ -n "$serial" ] && [ "$("$adb" -s "$serial" shell getprop sys.boot_completed)" = 1 ] && break
        sleep 2
    done
fi
[ -n "$serial" ] || { echo "No TV emulator to test on." >&2; exit 1; }
tv() { "$adb" -s "$serial" "$@"; }
key() { tv shell input keyevent "$@"; }
fail() {
    echo "Smoke test failed: $1" >&2
    tv logcat -d -b crash | tail -40 >&2
    exit 1
}
# The same process from start to end means that nothing crashed in between.
alive() { [ "$(tv shell pidof "$app" || true)" = "$pid" ] || fail "the app stopped $1"; }

tv install -r "$apk" >/dev/null
tv logcat -c -b all
tv shell am force-stop "$app"
tv shell input keyevent WAKEUP
grep -q 'Status: ok' <<<"$(tv shell am start -W -n "$app/.MainActivity")" || fail "the app did not start"
sleep 4
pid=$(tv shell pidof "$app" || true)
[ -n "$pid" ] || fail "the app stopped at start"

for _ in {1..16}; do
    key DPAD_RIGHT
    sleep 1.5
done
alive "while going through the modes"

key DPAD_CENTER
sleep 2
key DPAD_DOWN DPAD_DOWN DPAD_UP
key BACK
sleep 1
alive "in the panel"

# The screensaver starts the way it does on a real TV: by leaving it alone.
put() { # namespace, name, value; "null" is how Android prints a setting that is not there
    if [ "$3" = null ]; then tv shell settings delete "$1" "$2"; else tv shell settings put "$1" "$2" "$3"; fi
} >/dev/null
saver=$(tv shell settings get secure screensaver_components)
idle=$(tv shell settings get system screen_off_timeout)
stay=$(tv shell settings get global stay_on_while_plugged_in)
restore() {
    put secure screensaver_components "$saver"
    put system screen_off_timeout "$idle"
    put global stay_on_while_plugged_in "$stay"
    key WAKEUP
}
trap restore EXIT
key HOME
put secure screensaver_components "$app/.FlapDreamService"
put system screen_off_timeout 5000
put global stay_on_while_plugged_in 0
dreaming=
for _ in {1..40}; do
    if grep -q 'mCurrentDream=DreamRecord' <<<"$(tv shell dumpsys dreams)"; then
        dreaming=1
        break
    fi
    sleep 1
done
[ -n "$dreaming" ] || fail "the screensaver did not start"
sleep 5
alive "in the screensaver"
key WAKEUP
sleep 2
alive "when leaving the screensaver"
[ -z "$(tv logcat -d -b crash | grep "$app" || true)" ] || fail "a crash was logged"
echo "Smoke test passed on $serial"
