#!/usr/bin/env bash
set -euo pipefail

mkdir -p out/test
IBRAHIM_PKG="$(cat out/application-id.txt)"
REF_PKG="$(cat out/reference-application-id.txt)"

run_startup_test() {
  local label="$1"
  local apk="$2"
  local pkg="$3"
  local log="out/test/$label-logcat.txt"

  adb uninstall "$pkg" >/dev/null 2>&1 || true
  adb install -r "$apk"
  adb logcat -c
  adb shell monkey -p "$pkg" 1
  sleep 25
  adb logcat -d -v threadtime > "$log"

  local pid
  pid="$(adb shell pidof "$pkg" 2>/dev/null | tr -d '\r' || true)"
  if [[ -z "$pid" ]]; then
    echo "$label: process exited after launch"
    tail -n 300 "$log"
    return 1
  fi

  if grep -E "FATAL EXCEPTION|VerifyError|Verifier rejected class" "$log"; then
    echo "$label: fatal startup/verifier error detected"
    tail -n 300 "$log"
    return 1
  fi

  adb shell dumpsys activity activities > "out/test/$label-activities.txt"
  echo "$label STARTUP PASS (pid=$pid package=$pkg)" | tee -a out/test/report.txt
  adb shell am force-stop "$pkg"
  adb uninstall "$pkg" >/dev/null
}

run_startup_test "morphe-reference" "out/morphe-reference-v21.35.448-arm64.apk" "$REF_PKG"
run_startup_test "ibrahim" "out/ibrahim-youtube-21.35.448-arm64.apk" "$IBRAHIM_PKG"
