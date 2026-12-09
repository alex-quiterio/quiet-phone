#!/usr/bin/env bash
# Installs quiet.apk on the running emulator, walks through the main
# screens, saves a screenshot of each into shots/, and fails if the app
# crashed. Run by the smoke job in .github/workflows/release.yml.
set -euo pipefail

mkdir -p shots
shot() { sleep 2; adb exec-out screencap -p > "shots/$1.png"; }
home() { adb shell am start -W -n dev.quiet.phone/.ui.HomeActivity > /dev/null; }

adb install -r quiet.apk
# The emulator has a hardware keyboard and hides the on-screen one. A phone
# does not, so show it here too.
adb shell settings put secure show_ime_with_hard_keyboard 1
adb logcat -c

home
sleep 3
shot 1-home

# Swipe up: the app list.
adb shell input swipe 540 1800 540 600 200
shot 2-apps

# Hold the first app: its menu.
adb shell input swipe 400 520 400 520 1000
shot 3-app-menu
adb shell input keyevent KEYCODE_BACK

# Hold the home screen: the options.
home
adb shell input swipe 540 2000 540 2000 1000
shot 4-options
adb shell input keyevent KEYCODE_BACK

# The pause screen, opened the way the launcher opens it.
adb shell am start -W -n dev.quiet.phone/.ui.HomeActivity > /dev/null
shot 5-home-again

if adb logcat -d | grep -A 12 "FATAL EXCEPTION"; then
  echo "The app crashed."
  exit 1
fi
adb shell pidof dev.quiet.phone > /dev/null || { echo "The app is not running."; exit 1; }
echo "Smoke test passed."
