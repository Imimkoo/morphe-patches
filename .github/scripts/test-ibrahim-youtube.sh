#!/usr/bin/env bash
set -euo pipefail

mkdir -p out/test
APK="out/ibrahim-youtube-21.35.448-arm64.apk"
PKG="$(cat out/application-id.txt)"
LOG="out/test/ibrahim-logcat.txt"

test -s "$APK"
test -n "$PKG"

adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install -r "$APK"
adb logcat -c

# Open the app's actual launcher activity instead of launching through the system launcher.
COMPONENT="$(adb shell cmd package resolve-activity --brief --user 0 "$PKG" 2>/dev/null | tr -d '\r' | tail -n 1)"
if [[ -z "$COMPONENT" || "$COMPONENT" != */* ]]; then
  echo "Could not resolve the Ibrahim launcher activity for $PKG"
  adb shell dumpsys package "$PKG" > out/test/package-dump.txt
  exit 1
fi

echo "Resolved launcher activity: $COMPONENT" | tee out/test/report.txt
adb shell am start -W -n "$COMPONENT" | tee out/test/activity-start.txt

# Let the app complete Activity/Application initialization before checking process state.
sleep 20
PID="$(adb shell pidof "$PKG" 2>/dev/null | tr -d '\r' || true)"
adb logcat -d -v threadtime > "$LOG"
if [[ -z "$PID" ]]; then
  echo "Ibrahim process exited after launch"
  grep -E "$PKG|FATAL EXCEPTION|AndroidRuntime|VerifyError|Verifier rejected class" "$LOG" | tail -n 250 || true
  exit 1
fi

APP_LOG="out/test/ibrahim-app-logcat.txt"
adb logcat -d -v threadtime --pid="$PID" > "$APP_LOG"
if grep -E "FATAL EXCEPTION|VerifyError|Verifier rejected class" "$APP_LOG"; then
  echo "Ibrahim startup/verifier error detected"
  tail -n 250 "$APP_LOG"
  exit 1
fi

adb shell dumpsys activity activities > out/test/ibrahim-activities.txt
echo "IBRAHIM STARTUP PASS (pid=$PID package=$PKG component=$COMPONENT)" | tee -a out/test/report.txt
adb shell am force-stop "$PKG"
adb uninstall "$PKG" >/dev/null
